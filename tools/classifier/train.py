"""Trains the small payee model and writes it where the app and its tests expect it.

    python fetch_names.py     # once, downloads the shop names
    python train.py           # about a minute

The model is logistic regression over 2 to 5 letter pieces of the name. The confidence cutoff is chosen on
three cities the model has not seen, the result is measured on Hyderabad, and only then is the shipped
model trained on every city with that cutoff.
"""
import pathlib
import re
import struct

import numpy as np
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression

import names
import people

APP = names.HERE.parent.parent / "app" / "src"
MODEL = APP / "main" / "assets" / "payee_model.bin"
CASES = APP / "test" / "resources" / "payee_model_cases.tsv"

TUNING = ("pune", "lucknow", "kochi")
TEST = "hyderabad"
PRECISION = 0.95  # of the payments Pace files without asking, how many must be right
FEATURES = 20_000
PEOPLE = 4_000


def keyword_rules() -> tuple[list, list]:
    """The app's own brand and keyword lists, read from Category.kt so there is one copy of them."""
    source = (APP / "main/java/com/rags/pace/core/Category.kt").read_text()

    def block(start: str) -> list[tuple[str, list[str]]]:
        text = source[source.index(start):]
        text = text[:text.index("\n    )\n")]
        return [(c, re.findall(r'"([^"]+)"', body))
                for c, body in re.findall(r"Category\.([A-Z]+) to listOf\((.*?)\n        \)", text, re.S)]
    return block("val brands"), block("val rules")


BRANDS, RULES = keyword_rules()
LONGEST = sorted(((name, c) for c, listed in BRANDS for name in listed), key=lambda pair: -len(pair[0]))


def keyword(name: str) -> str | None:
    """Categorizer.match, for measuring the whole pipeline."""
    words = name.split()

    def has(key: str, inside_from: int) -> bool:
        if f" {key} " in f" {name} ":
            return True
        whole = key.replace(" ", "")
        return len(key) >= inside_from and (any(whole in w for w in words) or any(
            "".join(words[i:j]) == whole for i in range(len(words)) for j in range(i + 2, len(words) + 1)))
    for key, category in LONGEST:
        if has(key, 6):
            return category
    return next((c for c, keys in RULES if any(has(key, 5) for key in keys)), None)


def squash(name: str) -> str:
    return name.replace(" ", "")


def without(shops: dict[str, str], *seen: dict[str, str]) -> dict[str, str]:
    used = {squash(n) for group in seen for n in group}
    return {n: c for n, c in shops.items() if squash(n) not in used}


class Model:
    def __init__(self, shops: dict[str, str]) -> None:
        text = list(shops) + people.people(PEOPLE, seed=1, held_out=False)
        labels = list(shops.values()) + ["OTHER"] * PEOPLE
        self.vector = TfidfVectorizer(analyzer="char_wb", ngram_range=(2, 5), min_df=2, sublinear_tf=True,
                                      max_features=FEATURES, dtype=np.float32)
        fitted = LogisticRegression(C=8, max_iter=300).fit(self.vector.fit_transform(text), labels)
        self.labels = [str(c) for c in fitted.classes_]
        self.bias = fitted.intercept_.astype(np.float32)
        # One byte per weight, with a scale for each category. Everything below uses these rounded weights.
        self.scale = (np.abs(fitted.coef_).max(axis=1) / 127).astype(np.float32)
        self.weights = np.round(fitted.coef_ / self.scale[:, None]).astype(np.int8)

    def probabilities(self, text: list[str]) -> np.ndarray:
        scores = self.vector.transform(text) @ (self.weights * self.scale[:, None]).T + self.bias
        exp = np.exp(scores - scores.max(axis=1, keepdims=True))
        return exp / exp.sum(axis=1, keepdims=True)

    def write(self, path: pathlib.Path, cutoff: float) -> None:
        """Big-endian, read by PayeeModel.load: header, labels, cutoff, bias, scale, then every piece in order."""
        pieces = sorted(self.vector.vocabulary_, key=self.vector.vocabulary_.get)
        out = bytearray(b"PACE1") + struct.pack(">BH", len(self.labels), len(pieces))
        for label in self.labels:
            out += struct.pack(">B", len(label)) + label.encode()
        out += struct.pack(">f", cutoff) + self.bias.astype(">f4").tobytes() + self.scale.astype(">f4").tobytes()
        for i, piece in enumerate(pieces):
            out += struct.pack(">B", len(piece)) + piece.encode()
            out += struct.pack(">f", self.vector.idf_[i]) + self.weights[:, i].tobytes()
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(out)


class Outcome:
    """What the pipeline does with names: keywords first, then the model when it is sure enough."""

    def __init__(self, model: Model, text: list[str]) -> None:
        self.words = [keyword(n) for n in text]
        self.known = np.array([w is not None for w in self.words])
        chance = model.probabilities(text)
        self.sure = chance.max(axis=1)
        self.best = np.array(model.labels)[chance.argmax(axis=1)]
        self.ranked = np.array(model.labels)[np.argsort(-chance, axis=1)]
        self.answer = np.array([w or b for w, b in zip(self.words, self.best)])

    def filed(self, cutoff: float) -> np.ndarray:
        return self.known | ((self.sure >= cutoff) & (self.best != "OTHER"))


def pick_cutoff(outcome: Outcome, truth: np.ndarray) -> float:
    for cutoff in np.arange(0.40, 0.99, 0.01):
        filed = outcome.filed(cutoff)
        if (outcome.answer[filed] == truth[filed]).mean() >= PRECISION:
            return round(float(cutoff), 2)
    return 0.99


def report(title: str, outcome: Outcome, truth: np.ndarray, cutoff: float) -> None:
    filed = outcome.filed(cutoff)
    by_model = filed & ~outcome.known
    asked = ~filed
    in_two = np.mean([t in r[:2] for t, r in zip(truth[asked], outcome.ranked[asked])])
    print(f"{title}: {len(truth)} names, cutoff {cutoff:.2f}")
    print(f"  best guess right           {(outcome.answer == truth).mean():.1%}")
    print(f"  keywords alone answer      {outcome.known.mean():.1%}, right {(outcome.answer[outcome.known] == truth[outcome.known]).mean():.1%}")
    print(f"  filed without asking       {filed.mean():.1%}, right {(outcome.answer[filed] == truth[filed]).mean():.1%}")
    print(f"    of those, by the model   {by_model.mean():.1%}, right {(outcome.answer[by_model] == truth[by_model]).mean():.1%}")
    print(f"  asked, answer in the two offered {in_two:.1%}")


def main() -> None:
    shops = {c: names.city(c) for c in names.cities()}
    test = shops[TEST]
    tuning = without({n: c for t in TUNING for n, c in shops[t].items()}, test)
    training = without({n: c for t in shops if t != TEST and t not in TUNING for n, c in shops[t].items()}, test, tuning)

    model = Model(training)
    truth = np.array(list(tuning.values()))
    outcome = Outcome(model, list(tuning))
    cutoff = pick_cutoff(outcome, truth)
    report(f"Tuning cities (trained on {len(training)} other names)", outcome, truth, cutoff)

    model = Model({**training, **tuning})
    report("Hyderabad, never used above", Outcome(model, list(test)), np.array(list(test.values())), cutoff)
    strangers = people.people(1500, seed=3, held_out=True)
    print(f"Made-up people filed as shops: {Outcome(model, strangers).filed(cutoff).mean():.1%}")

    everything = {n: c for t in shops for n, c in shops[t].items()}
    shipped = Model(everything)
    shipped.write(MODEL, cutoff)
    print(f"Shipped model: {len(everything)} names, {MODEL.stat().st_size / 1024:.0f} KB")

    # Names and expected answers for PayeeModelTest, so the Kotlin copy of the maths cannot drift.
    sample = sorted(test)[::17] + strangers[::50] + ["paytmqr", "a", "zzzz qqqq", "sri sai sri sai sri sai"]
    lines = []
    for name, chance in zip(sample, shipped.probabilities(sample)):
        lines.append(f"{name}\t{shipped.labels[chance.argmax()]}\t{chance.max():.5f}")
    CASES.parent.mkdir(parents=True, exist_ok=True)
    CASES.write_text("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()

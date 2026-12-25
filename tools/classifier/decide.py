"""The app's own decision steps in Python, for measuring them. Needs nothing beyond Python itself.

    python3 decide.py     # rewrites the cases that hold the Kotlin and Python copies together

Mirrors Classifier.kt for a payee Pace has never seen: brands and keywords, then the payee model, then ask.
"""
from __future__ import annotations

import collections
import math
import pathlib
import re
import struct

APP = pathlib.Path(__file__).resolve().parent.parent.parent / "app" / "src"
MODEL = APP / "main" / "assets" / "payee_model.bin"
MODEL_CASES = APP / "test" / "resources" / "payee_model_cases.tsv"
CASES = APP / "test" / "resources" / "classifier_cases.tsv"

UPI_ID = re.compile(r"[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]+")
COUNTER_ID = re.compile(r"(?i)(paytmqr|paytm|bharatpe|gpay|phonepe|q)[-.]?[0-9a-z]*[0-9]{4,}[0-9a-z]*")

# Names that go through the less common steps, added to the shop and people names in the model's cases.
TRICKY = """BUNDL TECHNOLOGIES|ANI Technologies Pvt Ltd|Swiggy Instamart|Tata 1mg|Domino's Pizza|Med Plus Kukatpally
Yamini Soni|Govind Anekar|paradisebiryani|srisaimedicals@okaxis|ramesh.k-2@okicici|paytmqr281005050101@paytm
q512093847@ybl|9876543210@ybl|BHARATPE.90012345678@fbpe|gpay-11223344556@okbizaxis|Raju Pan Shop|9|₹₹₹
Krishna Enterprises|SVS Bike Service Centre|Naveen Hair Salon|Balaji Garments|RAMESH KUMAR""".replace("\n", "|").split("|")

Guess = collections.namedtuple("Guess", "category source options")


def normalise(text: str) -> str:
    return re.sub(r"[^a-z0-9]+", " ", text.lower()).strip()


def keyword_rules() -> tuple[list, list]:
    """The app's own brand and keyword lists, read from Category.kt so there is one copy of them."""
    source = (APP / "main/java/com/rags/pace/core/Category.kt").read_text(encoding="utf-8")

    def block(start: str) -> list[tuple[str, list[str]]]:
        text = source[source.index(start):]
        text = text[:text.index("\n    )\n")]
        return [(c, re.findall(r'"([^"]+)"', body))
                for c, body in re.findall(r"Category\.([A-Z]+) to listOf\((.*?)\n        \)", text, re.S)]
    return block("val brands"), block("val rules")


BRANDS, RULES = keyword_rules()
LONGEST = sorted(((name, c) for c, listed in BRANDS for name in listed), key=lambda pair: -len(pair[0]))


def keyword(name: str) -> str | None:
    """Categorizer.match, for a name that has been through normalise."""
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


class ShippedModel:
    """Reads and runs the file inside the app, as PayeeModel.kt does."""

    def __init__(self, path: pathlib.Path = MODEL) -> None:
        data, at = path.read_bytes(), 0

        def take(form: str) -> tuple:
            nonlocal at
            values = struct.unpack_from(">" + form, data, at)
            at += struct.calcsize(">" + form)
            return values

        def text() -> str:
            return take(f"{take('B')[0]}s")[0].decode("ascii")
        if take("5s")[0] != b"PACE1":
            raise ValueError("Not a payee model")
        labels, pieces = take("BH")
        self.labels = [text() for _ in range(labels)]
        self.cutoff = take("f")[0]
        self.bias, self.scale = take(f"{labels}f"), take(f"{labels}f")
        self.pieces = {}
        for _ in range(pieces):
            piece = text()
            self.pieces[piece] = take("f") + take(f"{labels}b")

    def rank(self, name: str) -> list[tuple[str, float]]:
        counts = collections.Counter()
        for word in normalise(name).split():
            padded = f" {word} "
            for size in range(2, 6):
                counts.update(padded[i:i + size] for i in range(max(1, len(padded) - size + 1)))
                if len(padded) <= size:
                    break
        scores, squares = [0.0] * len(self.labels), 0.0
        for piece, count in counts.items():
            if piece in self.pieces:
                rarity, *weights = self.pieces[piece]
                value = (1 + math.log(count)) * rarity
                squares += value * value
                scores = [s + value * w for s, w in zip(scores, weights)]
        length = math.sqrt(squares) or 1.0
        scores = [s * k / length + b for s, k, b in zip(scores, self.scale, self.bias)]
        powers = [math.exp(s - max(scores)) for s in scores]
        return sorted(((c, p / sum(powers)) for c, p in zip(self.labels, powers)), key=lambda pair: -pair[1])


def readable(payee: str) -> str:
    """Classifier.readable: drops bank handles, and IDs that say nothing about the shop."""
    if not UPI_ID.fullmatch(payee.strip()):
        return payee
    name = payee.strip().split("@")[0]
    return "" if COUNTER_ID.fullmatch(name) or not any(c.isalpha() for c in name) else name


def decide(payee: str, model: ShippedModel) -> Guess:
    found = keyword(normalise(payee))
    if found:
        return Guess(found, "NAME", [])
    ranking = model.rank(readable(payee))
    best, sure = ranking[0]
    if sure >= model.cutoff and best != "OTHER":
        return Guess(best, "MODEL", [])
    return Guess("OTHER", "UNSURE", [c for c, _ in ranking[:2]])


def write_cases() -> None:
    model = ShippedModel()
    payees = [line.split("\t")[0] for line in MODEL_CASES.read_text(encoding="utf-8").splitlines()] + TRICKY
    lines = [f"{p}\t{g.category}\t{g.source}\t{','.join(g.options)}" for p in payees for g in [decide(p, model)]]
    CASES.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Wrote {len(lines)} cases to {CASES.name}")


if __name__ == "__main__":
    write_cases()

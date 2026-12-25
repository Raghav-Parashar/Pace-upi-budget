"""Scores Pace's categories on your own bank messages or Google Pay history. Everything stays on this computer.

    python3 real_payments.py                      # finds an SMS backup or Takeout in Downloads
    python3 real_payments.py "path/to/export"     # SMS backup (.xml), bank messages or emails in a .txt, or Takeout
    python3 real_payments.py --score              # only the totals, no names

You press a key for what each payee was really for, without seeing Pace's guess. Answers are saved after
every key, in data/real/answers.csv, which git ignores. Run it again to carry on.
"""
from __future__ import annotations

import collections
import csv
import datetime
import html
import math
import pathlib
import random
import re
import sys
import termios
import tty
import zipfile

import decide

HERE = pathlib.Path(__file__).resolve().parent
ANSWERS = HERE / "data" / "real" / "answers.csv"
MISTAKES = ANSWERS.with_name("mistakes.csv")
PAYEES = 200
FIELDS = ["payee", "times", "smallest", "largest", "last", "answer"]
SKIP = "SKIP"
KEYS = {"1": "FOOD", "2": "TRAVEL", "3": "GROCERIES", "4": "SHOPPING", "5": "BILLS", "6": "FUN", "7": "HEALTH", "8": "OTHER"}

# Both follow GPayImport in Category.kt.
ENTRY = re.compile(r'(Paid|Sent|Received) ₹ ?([0-9][0-9,]*(?:\.[0-9]{1,2})?)(?: (?:to|from) ([^\n"]+?))?(?= using |"|\n|$)')
DATE = re.compile(r"(?P<y>\d{4})-(?P<m>\d{2})-\d{2}T|(?P<mon>[A-Z][a-z]{2})[a-z]* \d{1,2}, (?P<y2>\d{4})|\d{1,2} (?P<mon2>[A-Z][a-z]{2})[a-z]* (?P<y3>\d{4})")
# These follow CaptureParser.kt, which reads the same messages in the app.
AMOUNT = re.compile(r"(?i)(?<![A-Za-z])(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)")
CREDIT = re.compile(r"(?i)\b(credited|received|paid you|sent you|refund(?:ed)?)\b")
DEBIT = re.compile(r"(?i)\b(debited|you paid|paid|sent|spent|withdrawn|payment of)\b")
NOT_A_PAYMENT = re.compile(r"(?i)\b(otp|one time password|requested|request from|(?:will|to) be (?:debited|credited|refunded)|is due|due on)\b")
PAYEE = re.compile(r"(?i)\b(?:to|towards|at)\s+(?:VPA\s+)?((?!(?:inform|your?|VPA)\b)[A-Za-z0-9][A-Za-z0-9 .&@_'*-]{1,39}?)(?=\s+(?:on|via|ref|rrn|upi|using|from|for|thru|through)\b|\s*[,;:|(]|\.(?:\s|$)|\s*$)")
NAME_AFTER_VPA = re.compile(r"(?i)\b(?:to|towards)\s+VPA\s+[A-Za-z0-9.*_-]+@[A-Za-z0-9]+\s+(?:\(([^()\n]{1,80})\)|(?!on\b)([^()\n]{1,80}?)(?=\s+on\b))")
REF = re.compile(r"(?i)(?:upi(?:\s*ref(?:erence)?(?:\s*no)?)?|ref(?:erence)?(?:\s*(?:no|id))?|rrn|utr)\.?[:\s-]*([0-9]{9,14})")
BANK_WORDS = re.compile(r"(?i)\b(debited|credited|upi|a/c|acct|account|txn|transaction)\b")
MESSAGE_DATE = re.compile(r"(?i)\b(?:on|date)\s+(\d{1,2})[-/](\d{1,2}|[a-z]{3})[-/](\d{2,4})\b")

MONTHS = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split()


def read_export(path: pathlib.Path) -> list[str]:
    """The text of every activity file in a zip, a folder, or the file itself."""
    def wanted(name: str) -> bool:
        return name.lower().endswith((".html", ".json")) and "activity" in name.lower().rsplit("/", 1)[-1]
    if path.is_dir():
        return [f.read_text(encoding="utf-8", errors="replace") for f in sorted(path.rglob("*")) if f.is_file() and wanted(f.name)]
    if zipfile.is_zipfile(path):
        with zipfile.ZipFile(path) as z:
            return [z.read(n).decode("utf-8", "replace") for n in z.namelist() if wanted(n)]
    return [path.read_text(encoding="utf-8", errors="replace")]


def payments(raw: str) -> list[tuple[str, float, tuple[int, int]]]:
    """(payee, rupees, (year, month)) for each payment made. Money received is left out."""
    text = raw
    for old, new in (("\\u20b9", "₹"), ("\\u202f", " "), ("\\u00a0", " "), ("&nbsp;", " "), ("&#8239;", " "),
                     ("&#39;", "'"), ("&amp;", "&"), ("\u202f", " "), ("\u00a0", " ")):
        text = text.replace(old, new)
    text = re.sub(r"<[^>]+>", "\n", text)
    found = []
    for m in ENTRY.finditer(text):
        date = DATE.search(text, m.end(), m.end() + 400)
        rupees = float(m[2].replace(",", ""))
        if m[1] == "Received" or not date or rupees <= 0:
            continue
        month = date["mon"] or date["mon2"]
        if month and month not in MONTHS:
            continue
        when = (int(date["y"] or date["y2"] or date["y3"]), MONTHS.index(month) + 1 if month else int(date["m"]))
        found.append(((m[3] or "").strip(), rupees, when))
    return found


def parse_message(text: str) -> tuple | None:
    """CaptureParser.parse: (rupees, is_debit, payee, ref), or None when it is not a payment."""
    amount = AMOUNT.search(text)
    if NOT_A_PAYMENT.search(text) or not amount:
        return None
    rupees = float(amount[1].replace(",", ""))
    debit, credit = DEBIT.search(text), CREDIT.search(text)
    if rupees <= 0 or not (debit or credit):
        return None
    named, payee, ref = NAME_AFTER_VPA.search(text), PAYEE.search(text), REF.search(text)
    name = (named[1] or named[2] if named else "") or (payee[1] if payee else "")
    return (rupees, bool(debit and (not credit or debit.start() < credit.start())),
            name.strip(), ref[1] if ref else None)


def messages(raw: str) -> list[tuple[str, tuple[int, int] | None]]:
    """(text, (year, month)) from an SMS Backup & Restore file, or from pasted messages with a blank line between them."""
    if "<sms " not in raw:
        # Pace's own capture log starts each message with a line saying what it did, which is not part of the message.
        raw = re.sub(r"(?m)^\[[\w.]+\] \(.*\)$", "", raw.replace("\r", ""))
        return [(text, None) for text in re.split(r"\n\s*\n", raw)]
    found = []
    for tag in re.findall(r"<sms\s(?:[^>\"']|\"[^\"]*\"|'[^']*')*>", raw):
        field = {k: html.unescape(a or b) for k, a, b in re.findall(r"([\w-]+)=(?:\"([^\"]*)\"|'([^']*)')", tag)}
        # Banks write from a name such as VM-HDFCBK. Messages from phone numbers are personal and are not looked at.
        if field.get("type", "1") == "1" and re.search(r"[A-Za-z]", field.get("address", "")):
            when = datetime.datetime.fromtimestamp(int(field.get("date", "0")) / 1000)
            found.append((field.get("body", ""), (when.year, when.month)))
    return found


def message_payments(raw: str) -> list[tuple[str, float, tuple[int, int]]]:
    """The same as payments(), from bank messages. A payment reported twice counts once."""
    found, seen = [], set()
    for text, when in messages(raw):
        parsed = parse_message(text) if BANK_WORDS.search(text) else None
        if not parsed or not parsed[1] or (parsed[3] and parsed[3] in seen):
            continue
        seen.add(parsed[3])
        date = MESSAGE_DATE.search(text)
        if date and not when:
            month = date[2].capitalize()
            number = MONTHS.index(month) + 1 if month in MONTHS else int(month) if month.isdigit() else 1
            when = (int(date[3][-2:]) + 2000, min(max(number, 1), 12))
        today = datetime.date.today()
        found.append((parsed[2], parsed[0], when or (today.year, today.month)))
    return found


def make_sheet(source: pathlib.Path) -> list[dict]:
    made = [p for text in read_export(source) for p in payments(text) or message_payments(text)]
    named = collections.defaultdict(list)
    for payee, rupees, when in made:
        if payee:
            named[payee.lower()].append((when, rupees, payee))
    if not named:
        sys.exit(f"No payments found in {source}.\nChoose an SMS backup, a text file of bank messages, or a Google Takeout zip with My Activity in it.")
    # A fixed shuffle, so stopping part way still leaves a fair sample.
    chosen = random.Random(1).sample(sorted(named), min(PAYEES, len(named)))
    print(f"Read {len(made)} payments to {len(named)} payees. {len(made) - sum(map(len, named.values()))} had no name, so they can't be tested.")
    sheet = []
    for key in chosen:
        times = sorted(named[key])
        (year, month), _, payee = times[-1]
        amounts = [rupees for _, rupees, _ in times]
        sheet.append(dict(payee=payee, times=str(len(times)), smallest=f"{min(amounts):.0f}", largest=f"{max(amounts):.0f}",
                          last=f"{MONTHS[month - 1]} {year}", answer=""))
    return sheet


def save(sheet: list[dict]) -> None:
    ANSWERS.parent.mkdir(parents=True, exist_ok=True)
    fresh = ANSWERS.with_suffix(".tmp")
    with fresh.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, FIELDS)
        writer.writeheader()
        writer.writerows(sheet)
    fresh.replace(ANSWERS)


def load() -> list[dict]:
    with ANSWERS.open(newline="", encoding="utf-8-sig") as f:
        return list(csv.DictReader(f))


def key_press() -> str:
    """One key without Return where the terminal allows it, otherwise the first of a typed line."""
    try:
        before = termios.tcgetattr(sys.stdin)
    except termios.error:
        return (sys.stdin.readline() or "q")[0].lower()
    try:
        tty.setcbreak(sys.stdin)
        return sys.stdin.read(1).lower() or "q"
    finally:
        termios.tcsetattr(sys.stdin, termios.TCSADRAIN, before)


def label(sheet: list[dict]) -> None:
    print("\nPress the key for what each payee was USUALLY for. If a person is your chai seller, that is Food.")
    print("  1 Food   2 Travel   3 Groceries   4 Shopping   5 Bills, rent, recharge, subscriptions")
    print("  6 Fun    7 Health, gym    8 Other, such as a friend")
    print("  space = can't remember    b = go back    q = stop for now (answers are saved)\n")
    at = next((i for i, row in enumerate(sheet) if not row["answer"]), len(sheet))
    while at < len(sheet):
        row = sheet[at]
        amount = f"₹{row['smallest']}" if row["smallest"] == row["largest"] else f"₹{row['smallest']} to ₹{row['largest']}"
        times = "once" if row["times"] == "1" else f"{row['times']} times"
        print(f"{at + 1:3} of {len(sheet)}  {row['payee']}   (paid {times}, {amount}, last in {row['last']})  ", end="", flush=True)
        key = key_press()
        if key in ("q", "\x04"):
            print("stopped")
            return
        if key == "b":
            print("back")
            at = max(0, at - 1)
        elif key == " " or key in KEYS:
            row["answer"] = KEYS.get(key, SKIP)
            print("skipped" if key == " " else row["answer"].capitalize())
            save(sheet)
            at += 1
        else:
            print("use 1 to 8, space, b or q")


def share(part: int, whole: int) -> str:
    return f"{part / whole:6.1%}  ({part} of {whole})" if whole else "   none"


def likely(part: int, whole: int) -> str:
    """The range the true share is probably in (Wilson, 95%)."""
    p, z = part / whole, 1.96
    middle, spread = p + z * z / (2 * whole), z * math.sqrt(p * (1 - p) / whole + z * z / (4 * whole * whole))
    low, high = (middle - spread) / (1 + z * z / whole), (middle + spread) / (1 + z * z / whole)
    return f"likely between {low:.0%} and {high:.0%}"


def score(sheet: list[dict]) -> None:
    """Prints totals only. The names Pace got wrong go to a file, not to the screen."""
    answers = {row["payee"]: row["answer"].strip().upper() for row in sheet}
    unknown = {a for a in answers.values() if a and a != SKIP and a not in KEYS.values()}
    if unknown:
        sys.exit(f"These answers in {ANSWERS} are not categories: {', '.join(sorted(unknown))}")
    model = decide.ShippedModel()
    rows = [(row, answers[row["payee"]], decide.decide(row["payee"], model)) for row in sheet if answers[row["payee"]] not in ("", SKIP)]
    if not rows:
        print("\nNothing answered yet, so there is nothing to score.")
        return
    filed = [r for r in rows if r[2].source != "UNSURE"]
    right = [r for r in filed if r[2].category == r[1]]
    asked = [r for r in rows if r[2].source == "UNSURE"]
    offered = [r for r in asked if r[1] in r[2].options]
    skipped = sum(a == SKIP for a in answers.values())
    print(f"\nPace on your payments: {len(rows)} payees answered, {skipped} skipped, {len(sheet) - len(rows) - skipped} to go")
    print(f"  Filed without asking            {share(len(filed), len(rows))}")
    print(f"  Of those, right                 {share(len(right), len(filed))}" + (f", {likely(len(right), len(filed))}" if filed else ""))
    for source, name in (("NAME", "by a brand or keyword"), ("MODEL", "by the model")):
        some = [r for r in filed if r[2].source == source]
        print(f"    {name:29} {share(sum(r[2].category == r[1] for r in some), len(some))}")
    print("  When it asks, right answer is")
    print(f"  one of the two buttons          {share(len(offered), len(asked))}")
    paid = sum(int(r[0]["times"]) for r in rows)
    print(f"  Counting every payment instead of every payee, filed {share(sum(int(r[0]['times']) for r in filed), paid).strip()}")
    wrong = collections.Counter((r[1], r[2].category) for r in filed if r[2].category != r[1])
    if wrong:
        print("  Wrongly filed: " + ", ".join(f"{t.capitalize()} as {g.capitalize()} {n}" for (t, g), n in wrong.most_common()))
    if len(rows) < 100:
        print("  Fewer than 100 answers: treat these numbers as a rough idea.")
    with MISTAKES.open("w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        writer.writerow(["payee", "really", "pace_said", "decided_by", "buttons_offered"])
        for row, truth, guess in rows:
            asks = guess.source == "UNSURE"
            if truth not in (guess.options if asks else [guess.category]):
                writer.writerow([row["payee"], truth, "asked" if asks else guess.category, guess.source, " or ".join(guess.options)])
    print(f"  The names it got wrong are in {MISTAKES}")


def find_export() -> pathlib.Path:
    downloads = pathlib.Path.home() / "Downloads"
    found = [p for p in downloads.glob("*") if p.name.lower().startswith("sms") and p.suffix == ".xml"]
    found = found or [p for p in downloads.glob("*") if p.name.lower().startswith("takeout") and (p.is_dir() or p.suffix == ".zip")]
    if not found:
        sys.exit("No SMS backup or Takeout found in Downloads. Give its path:\n  python3 real_payments.py \"path/to/sms.xml\"")
    return max(found, key=lambda p: p.stat().st_mtime)


def main() -> None:
    given = [a for a in sys.argv[1:] if a != "--score"]
    if ANSWERS.exists():
        sheet = load()
        if given:
            print(f"Carrying on with the answers you already started. To start over, delete {ANSWERS}")
    elif "--score" in sys.argv:
        sys.exit("No answers yet. Run this without --score first.")
    else:
        source = pathlib.Path(given[0]).expanduser() if given else find_export()
        if not source.exists():
            sys.exit(f"There is no file at {source}")
        print(f"Reading {source}")
        sheet = make_sheet(source)
        save(sheet)
    if "--score" not in sys.argv:
        label(sheet)
    score(sheet)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        sys.exit("\nStopped. Your answers so far are saved.")

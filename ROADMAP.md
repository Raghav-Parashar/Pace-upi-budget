# Pace roadmap

Each version has one theme. A version ships only when the one before it has been
used on a real phone, because capture behaviour differs by bank and device.

## v1 Pacing (shipped)

Safe to spend today, buckets, outing mode with a cap, equal bill splits, top-ups,
automatic capture from notifications, widget, tile, morning brief, insights, CSV export.

## v2 Pay through Pace (shipped, needs testing on a phone)

- Scan a UPI code in Pace, see what the payment does to the budget, then hand it
  to Google Pay. The spend is logged from Google Pay's result, with its reference.
- Remembers the bucket per payee, so repeat payments need no choice.
- Edit an entry's amount and note.
- Unequal splits: set any friend's share to an exact amount.

Open questions for testing: does Google Pay accept the handed-over link for shop
codes and for personal codes, and does it report a result back?

## v2.1 Capture tuned to the real messages

Needs the capture log from a week of use.

- Parsers for DCB Bank SMS and email formats and Google Pay notification text.
- Smarter duplicate merging using the bank reference across sources.
- A "capture health" line: when the last payment was seen from each source.

## v3 Plans and reviews

- Planned costs with dates (recharge on the 28th), reserved before the daily number.
- Weekly check: enter the bank balance, Pace lists the gap to find missed payments.
- Month-end review: what happened, and a suggested split for next month based on
  actual spending instead of a guess.
- Statement import (Google Pay and bank PDF or CSV) to backfill history.
- Proper database migrations and a backup file, so no update ever loses data.

## v4 Intelligence on the phone

- Learns payee to bucket from past choices, including new payees with similar names.
- Notices an outing starting (several payments away from the usual places) and
  offers to start outing mode.
- Forecast for the rest of the month with a range, not a single date.
- Ask in plain words: "how much did I spend on food this week?"

## v5 Together

Needs a small server, so it comes after everything local is solid.

- Shared pot for a trip or an outing: everyone adds bills, Pace works out who owes whom.
- Friends settle from a link without installing anything.
- Optional encrypted backup and restore across phones.

## v6 For other students

- First-run setup that asks three questions and builds the budget.
- Other UPI apps and more banks.
- Hindi and Telugu.
- Release on Google Play under the money-management SMS exception.

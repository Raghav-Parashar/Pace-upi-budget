# Pace roadmap

Each version has one theme. Later versions depend on how the earlier ones behave on
a real phone, because capture differs by bank and device.

## v1 Pacing (shipped)

Safe to spend today, buckets, outing mode with a cap, equal bill splits, top-ups,
automatic capture from notifications, widget, tile, morning brief, insights, CSV export.

## v2 Pay through Pace (shipped)

Scan a UPI code, see the effect on the budget, pay with Google Pay, log from the
result. Remembered bucket per payee, entry editing, exact split shares.

## v3 Look and insight (shipped)

- iOS-style interface: large titles, inset grouped lists, a tab bar with the add
  button in the middle.
- Five selectable looks: Classic, Midnight, Money, Crimson, Garnet.
- Spending categories, guessed from the payee and corrected with one tap; the
  correction applies to every entry from that payee.
- Where-it-went ring chart, category breakdown, search and category filter.
- Google Pay history import from a Google Takeout export.

## v3.1 In-app updates (shipped)

Pace checks its GitHub release on start, shows "Update available" on Today, and
downloads and installs the new build from Settings.

## v3.2 Capture tuned to the real messages

Needs the capture log from a week of use.

- Parsers for DCB Bank SMS and email formats and Google Pay notification text.
- Duplicate merging by bank reference across sources.
- Capture health: when each source last reported a payment.

## v4 Plans and reviews (shipped)

- Planned costs with dates, set aside in the Fixed bucket, with a reminder the day before.
- Balance check: type the bank balance, Pace reports any gap and can log it.
- Last-cycle review with a suggested split based on actual spending.
- Category limits with a warning in the payment notification from 80%.
- Backup to a file and restore from it.

Still open from this theme: importing the PDF statement from Google Pay's "Get
statement" and bank statements.

## v5 Intelligence on the phone (shipped)

- A new payee takes the category you gave a payee with a similar name.
- A cluster of payments in a few hours prompts "Out somewhere?" and one tap starts
  an outing that includes them.
- Forecast of where Daily money will end the cycle, as a range.
- Ask in plain words on the Insights tab: totals, counts, biggest and averages by
  category, payee and period. Answered on the phone.
- The home-screen widget wears the selected look.

## v6 Together

Needs a small server, so it comes after everything local is solid.

- Shared pot for a trip: everyone adds bills, Pace works out who owes whom.
- Friends settle from a link without installing anything.
- Encrypted backup and restore across phones.

## v7 For other students

- Three-question first-run setup that builds the budget.
- Other UPI apps and more banks.
- Hindi and Telugu.
- Release on Google Play.

## Known gaps today

- Nothing has been confirmed on a real device yet: capture, scan and pay, and the
  layout all need a first run.
- Splits are per bill; there are no running balances per friend.
- Looks change colour only. Icons and fonts are the same in every look.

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

## v6 Friends and first run (shipped)

- Running total per friend across all unpaid shares, one reminder for the total,
  and "Paid" settles everything from that friend.
- Friends from earlier splits appear as chips, so names are tapped, not typed.
- First-run setup: three questions build the budget on a fresh install.
- Scan and pay works with Google Pay, PhonePe, Paytm, or asks each time.
- Capture also reads PhonePe, Paytm and BHIM notifications.

## v6.1 Glass and a payment fix (shipped)

- Scan and pay now opens the UPI app to pay inside it, then asks for the outcome.
  Handing the payment over directly was being declined after the PIN.
- Glass looks: Glass, Crimson Glass and Emerald Glass, with translucent panels over
  a coloured backdrop.
- Floating tab bar that blurs what scrolls beneath it, in every look.

## v7 The redesign (shipped)

- Five Today layouts to switch between: Tank (default), Bento, Receipt, Grid and Signal.
- Twelve colour palettes worked out in OKLCH, each usable with any layout.
- Three-tab glass capsule with a separate add button; Settings moved to the top-right icon.
- Full-screen keypad for adding a spend, with the budget impact shown as you type.
- Drawn line icons and monogram tiles in place of emoji; bundled Space Grotesk, Bricolage Grotesque and JetBrains Mono.
- Press, roll and grow-in motion, and a small set of haptics.

## v7.1 Automatic categories (shipped)

- One decision path: your choice, a payee with nearly the same name, the QR code's type of
  business, brands and keywords, then a 335 KB on-phone model trained on 55,000 shop names.
- When nothing is sure enough, the payment notification offers the two likeliest categories.
- Choices are remembered by UPI ID as well as by name.
- Each payment records how it was filed, and Settings shows how many you changed.
- Database changes now upgrade in place instead of wiping the history.

## Next, in the order I would build them

- Measure categories on about 200 real, hand-labelled payees
  (`tools/classifier/real_payments.py`), then add the amount and
  time of day as clues if they help.
- Capture tuned to DCB Bank's and Google Pay's real messages. Needs the capture
  log from a week of use.
- PDF statement import from Google Pay's "Get statement" and from bank statements.
- Hindi and Telugu.

## Needs a decision from the owner first

- Shared trip pots that friends can add to, settle-by-link pages, and backup
  across phones all need a small server and an account to run it.
- Release on Google Play needs a developer account and a private signing key in
  place of the debug key in this repository.

## Known gaps today

- Nothing has been confirmed on a real device yet: capture, scan and pay, and the
  layout all need a first run.
- Looks change colour only. Icons and fonts are the same in every look.

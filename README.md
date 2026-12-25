# Pace

An Android app that paces a fixed monthly allowance. It answers one question:
how much can I spend today?

## Why it is built this way

- A daily number is easier to act on than a monthly one, so the app leads with
  "safe to spend today".
- Showing only "what is left" can invite spending it. Pace shows what unspent
  money turns into: a higher number tomorrow and a banked amount ahead of pace.
- Overspending happens during outings, so an outing gets its own cap, set before
  leaving, and a live notification while it runs.
- Every spend is previewed before it is saved: what it leaves for today, what it
  does to the bucket, and how many days of normal spending it equals.
- A shared bill counts only your share. The rest is tracked as money owed to you.

## Features

- Buckets: Daily, Outing, Fixed (optional) and Buffer. An overrun in Outing or
  Fixed eats the Buffer first, then the Daily money.
- Safe to spend today, with rollover in both directions.
- Outing mode with a cap, live progress and an end-of-outing summary.
- Scan and pay: scan a UPI code in Pace, see the effect on the budget, then pay
  with Google Pay. The spend is logged from the result.
- Bill splitting without accounts: equal or exact shares, a ready-made request
  message with a UPI link, and automatic settling when a matching amount arrives.
- Top-ups go to the Buffer so extra money does not quietly raise the daily number.
- Automatic capture from notifications of Google Pay, Messages (bank SMS), Gmail
  (bank email alerts) and the bank app. Duplicates are merged. Personal messages
  are never stored.
- Notifications after each payment with one-tap bucket fixes, plus a morning brief.
- Home-screen widget and a quick-settings tile for one-tap entry.
- Categories filed automatically: your past choices first, then the type of business in the
  shop's QR code, known brands and words, and a small model that runs on the phone. When it
  is not sure, the payment notification asks with two buttons and remembers the answer.
- A chart of where the money went, search and filters.
- Google Pay history import from a Google Takeout export.
- Five Today layouts (Tank, Bento, Receipt, Grid, Signal) and twelve colour palettes, chosen independently in Settings.
- Insights: 14-day chart, biggest payees, past outings.
- CSV export. All data stays on the phone. No server, no account.

## Install

1. Open the repository's Releases page and download `pace.apk` from "Latest build".
2. Install it (allow installs from your browser when asked).
3. In Pace, open Settings and tap "Notification access". If Android says
   the setting is restricted: App info for Pace, three-dot menu, "Allow restricted
   settings", then turn notification access on.
4. Add the Pace widget to the home screen, and the "Add spend" tile to quick settings.

See [ROADMAP.md](ROADMAP.md) for what comes next.

## Build

Every push to `main` runs unit tests and builds a debug APK with GitHub Actions.
Locally: `./gradlew testDebugUnitTest assembleDebug` (JDK 17).

## Layout

- `core/` budget maths and notification text parsing, plain Kotlin with unit tests
- `data/` Room database, settings, repository
- `capture/` notification listener and quick-settings tile
- `ui/` Compose screens, sheets, charts and notifications
- `widget/` Glance home-screen widget
- `tools/classifier/` trains the payee model (Python, not part of the app). Shop names
  © OpenStreetMap contributors, ODbL

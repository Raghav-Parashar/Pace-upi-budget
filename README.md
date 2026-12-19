# Pace

An Android app that paces a fixed monthly allowance. It answers one question:
how much can I spend today?

## What it does now (phase 1)

- Monthly budget split into three buckets: Daily, Outing and Buffer.
- "Safe to spend today": daily money spread over the days left. Underspending
  rolls forward; overspending lowers the coming days.
- An outing overrun eats the Buffer first, then the Daily money.
- Add a spend from the app, the home-screen widget or a quick-settings tile.
- Automatic capture from notifications of Google Pay, Messages (bank SMS),
  Gmail (bank email alerts) and the bank app. Duplicates are merged.
- A notification after each payment: amount, left today, left for the month.
- A capture log showing what each notification was parsed as, for tuning.

All data stays on the phone. There is no server and no account.

## Install

1. Open the repository's Releases page and download `pace.apk` from "Latest build".
2. Install it (allow installs from your browser when asked).
3. In Pace, open Setup and tap "Open notification access". If Android says the
   setting is restricted: App info for Pace, three-dot menu, "Allow restricted
   settings", then turn notification access on.
4. Add the Pace widget to the home screen, and the "Add spend" tile to quick settings.

## Build

Every push to `main` runs unit tests and builds a debug APK with GitHub Actions.
Locally: `./gradlew testDebugUnitTest assembleDebug` (JDK 17).

## Layout

- `core/` budget maths and notification text parsing, plain Kotlin with unit tests
- `data/` Room database, settings, repository
- `capture/` notification listener and quick-settings tile
- `ui/` Compose screens and notifications
- `widget/` Glance home-screen widget

## Next

Outing mode with a cap, bill splitting with UPI request links, scan-and-pay.

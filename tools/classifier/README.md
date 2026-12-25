# Payee model

Builds `app/src/main/assets/payee_model.bin`, the small model that guesses a category from a payee's name.

    pip install numpy scikit-learn
    python fetch_names.py    # shop names for the cities in cities.txt, into data/ (not committed)
    python train.py          # about a minute; prints accuracy, writes the model and the test cases

- `names.py` maps OpenStreetMap shop types to Pace categories.
- `people.py` makes up Indian people's names, so the model learns that a person is not a shop.
- `train.py` reads the brand and keyword lists from `Category.kt`, so accuracy is measured on the same
  steps the app uses. It also writes `payee_model_cases.tsv`; a unit test checks that Kotlin agrees.

Run `train.py` again after changing the brand or keyword lists: they affect the confidence cutoff.

## Score it on your own payments

    python3 real_payments.py            # needs only Python 3 on a Mac or Linux, no packages

1. Best: your bank messages, because those are what the app reads. Export them with SMS Backup & Restore on the
   phone, or save them in a .txt file with a blank line between messages. Only messages from named senders such as
   VM-HDFCBK are looked at, and only payments are kept.
   Or get your Google Pay history from https://takeout.google.com: deselect all, tick Google Pay, create the
   export and download it. The script looks in Downloads, or give it the path of the zip or the folder.
2. Up to 200 payees come up in random order. Press a key for what each was usually for. Pace's guess is hidden.
   Stop whenever you like; answers are saved after every key and it carries on from there next time.
3. It prints how many Pace would have filed, how many of those were right, and how often the right answer was one
   of the two buttons. `--score` prints the totals again, without names.

Each payee counts once, because Pace remembers a payee after the first answer. Your history and answers stay in
`data/real/`, which git ignores. Use them only for measuring: a model trained on them can no longer be scored on
them. Neither source has shop QR codes, so this tests names only.

`decide.py` holds the app's decision steps in Python, for this and for `train.py`. A unit test checks that Kotlin
decides the same. After changing the brand or keyword lists, run `train.py`, or `python3 decide.py` if that test
is all you need to refresh.

## Accuracy on Hyderabad shop names, which the measured model never saw (25 December 2026)

| | |
|---|---|
| Filed without asking | 78.5% |
| Of those, right | 95.4% |
| Right answer among the two offered when it asks | 82.7% |
| Made-up people's names wrongly filed as shops | 2.2% |

These are names from a map. UPI often shows the owner's name instead of the shop's, so expect lower numbers on
real payments. Settings in the app counts how many payments were filed and how many you changed.

Shop names (c) OpenStreetMap contributors, Open Database License: https://www.openstreetmap.org/copyright

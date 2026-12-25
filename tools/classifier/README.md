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

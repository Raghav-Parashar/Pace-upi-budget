"""Reads the downloaded shop names and turns OpenStreetMap types into Pace categories."""
import collections
import csv
import pathlib
import re

HERE = pathlib.Path(__file__).parent


def _each(words: str, category: str) -> dict[str, str]:
    return dict.fromkeys(words.split(), category)


SHOP = {
    **_each("bakery confectionery pastry tea coffee beverages sweets juice", "FOOD"),
    **_each("supermarket convenience greengrocer grocery dairy butcher seafood general farm spices", "GROCERIES"),
    **_each("clothes shoes electronics mobile_phone jewelry jewellery books stationery gift department_store mall "
            "furniture sports toys hardware cosmetics boutique bag watches computer fashion fashion_accessories "
            "houseware tailor fabric variety_store interior_decoration perfumery copyshop photo music bed appliance",
            "SHOPPING"),
    **_each("chemist medical_supply", "HEALTH"),
    **_each("laundry dry_cleaning", "BILLS"),
    **_each("travel_agency", "TRAVEL"),
}
AMENITY = {
    **_each("restaurant cafe fast_food food_court ice_cream bar pub", "FOOD"),
    **_each("pharmacy hospital clinic doctors dentist", "HEALTH"),
    **_each("cinema nightclub", "FUN"),
    **_each("fuel bus_station taxi", "TRAVEL"),
}
LEISURE = {**_each("fitness_centre", "HEALTH"), **_each("bowling_alley amusement_arcade sports_centre", "FUN")}


def normalise(text: str) -> str:
    """Must match PayeeModel.normalise in the app."""
    return re.sub(r"[^a-z0-9]+", " ", text.lower()).strip()


def city(name: str, folder: pathlib.Path = HERE / "data") -> dict[str, str]:
    """Shop name to category for one city. A name used by several kinds of shop takes the commonest."""
    seen: dict[str, collections.Counter] = collections.defaultdict(collections.Counter)
    with open(folder / f"{name}.csv", encoding="utf8") as file:
        for row in csv.DictReader(file, delimiter="|"):
            label = (row["name:en"] or row["name"] or "").strip()
            category = AMENITY.get(row["amenity"]) or SHOP.get(row["shop"]) or LEISURE.get(row["leisure"])
            if category and label.isascii() and len(normalise(label)) >= 3:
                seen[normalise(label)][category] += 1
    return {label: counts.most_common(1)[0][0] for label, counts in seen.items()}


def cities() -> list[str]:
    lines = (HERE / "cities.txt").read_text().splitlines()
    return [line.split()[0] for line in lines if line and not line.startswith("#")]

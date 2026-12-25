"""Downloads shop names and their types from OpenStreetMap into data/, one file per city in cities.txt.

Data (c) OpenStreetMap contributors, Open Database License (ODbL). Usage: python fetch_names.py
"""
import pathlib
import time
import urllib.parse
import urllib.request

HERE = pathlib.Path(__file__).parent
SERVER = "https://overpass-api.de/api/interpreter"
AMENITY = "restaurant|cafe|fast_food|food_court|ice_cream|bar|pub|pharmacy|hospital|clinic|doctors|dentist|cinema|fuel|nightclub|bus_station|taxi"
LEISURE = "fitness_centre|bowling_alley|amusement_arcade|sports_centre"


def query(box: str) -> str:
    return (
        '[out:csv(::type,::id,name,"name:en",shop,amenity,leisure,healthcare,brand;true;"|")][timeout:45];('
        f'nwr["name"]["shop"]({box});nwr["name"]["amenity"~"^({AMENITY})$"]({box});'
        f'nwr["name"]["leisure"~"^({LEISURE})$"]({box}););out;'
    )


def main() -> None:
    (HERE / "data").mkdir(exist_ok=True)
    for line in (HERE / "cities.txt").read_text().splitlines():
        if not line or line.startswith("#"):
            continue
        city, *box = line.split()
        target = HERE / "data" / f"{city}.csv"
        if target.exists():
            continue
        for attempt in range(3):
            try:
                body = urllib.parse.urlencode({"data": query(",".join(box))}).encode()
                request = urllib.request.Request(SERVER, body, {"User-Agent": "shop-name-research"})
                target.write_bytes(urllib.request.urlopen(request, timeout=60).read())
                print(city, "ok")
                break
            except OSError as problem:
                print(city, "failed:", problem)
                time.sleep(10 * (attempt + 1))


if __name__ == "__main__":
    main()

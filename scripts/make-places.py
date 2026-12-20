#!/usr/bin/env python3
"""Builds engine/src/main/resources/knowledge/places.json from the "indian-cities-geodata" list (Apache-2.0):
Indian cities over 1,00,000 people (Census 2011), based on github.com/sandeepbaid/indian-cities-states-list.
Usage: python3 scripts/make-places.py <path to src/cities.csv>"""
import csv, json, sys, os
rows = list(csv.DictReader(open(sys.argv[1], encoding="utf-8")))
cities, districts = {}, {}
for r in rows:
    cities.setdefault(r["city"].strip(), r["state"].strip())
    for d in r["district"].split(";"):
        districts.setdefault(d.strip(), r["state"].strip())
states = sorted({r["state"].strip() for r in rows})
out = {
    "note": "Indian cities (population over 1,00,000, Census 2011), their districts and states. From indian-cities-geodata, Apache-2.0; see places-NOTICE.txt. "
            "'aliases' are well-known other names, added by hand.",
    "states": states,
    "cities": dict(sorted(cities.items())),
    "districts": dict(sorted(districts.items())),
    "aliases": {"Bangalore": "Bengaluru", "Bombay": "Mumbai", "Madras": "Chennai", "Calcutta": "Kolkata", "Gurugram": "Gurgaon",
                "Trivandrum": "Thiruvananthapuram", "Vizag": "Visakhapatnam", "Poona": "Pune", "Mysuru": "Mysore", "Baroda": "Vadodara",
                "Cochin": "Kochi", "Pondicherry": "Puducherry", "Benares": "Varanasi", "Prayagraj": "Allahabad", "Navi Mumbai": "Navi Mumbai"},
    "alias_states": {"Navi Mumbai": "Maharashtra"},
}
here = os.path.join(os.path.dirname(__file__), "..", "engine", "src", "main", "resources", "knowledge")
json.dump(out, open(os.path.join(here, "places.json"), "w", encoding="utf-8"), indent=1, ensure_ascii=False)
print(len(cities), "cities,", len(districts), "districts,", len(states), "states")

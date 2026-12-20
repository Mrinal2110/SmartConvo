#!/usr/bin/env python3
"""Made-up look-alikes of public Indian education tables (long tables keyed by several columns, and institute
scorecards named by short forms). Every name and number here is invented. Run: python3 scripts/make-multikey-lookalikes.py"""
import csv, random, os
random.seed(7)
out = os.path.join(os.path.dirname(__file__), "..", "testdata", "tables-multikey")
states = ["Avalon", "Bellmora", "Corvana", "Dunmere", "Eastlake", "Fairhaven", "Glenrock", "Harrowgate"]
levels = ["Ph.D.", "Post Graduate", "Under Graduate", "PG Diploma", "Diploma", "Certificate"]
with open(os.path.join(out, "graduates-by-region.csv"), "w", newline="") as f:
    w = csv.writer(f); w.writerow(["region", "level", "gender", "out_turn"])
    for s in states:
        for l in levels:
            m, fe = random.randint(100, 90000), random.randint(100, 90000)
            w.writerows([[s, l, "Male", m], [s, l, "Female", fe], [s, l, "Total", m + fe]])
programs = ["Engineering and Technology", "Management", "Pharmacy", "Hotel and Catering"]
with open(os.path.join(out, "intake-panel.csv"), "w", newline="") as f:
    w = csv.writer(f); w.writerow(["program", "level", "year", "approved_intake", "enrolled", "placed", "girls", "boys"])
    for p in programs:
        for lv in ["UG", "PG"]:
            for y in range(2015, 2024):
                a = random.randint(5000, 900000); e = a * random.randint(50, 90) // 100
                girls = "" if y < 2018 else e * random.randint(20, 45) // 100
                w.writerow([p, lv, f"{y}-{str(y + 1)[2:]}", a, e, e * random.randint(20, 60) // 100, girls, "" if girls == "" else e - girls])
kinds = [("RIT", "Royal Institute Of Technology"), ("NCS", "National College Of Science"), ("RIIT", "Royal Institute Of Information Technology")]
towns = ["Riverton", "Ashford", "Millbrook", "Stonebridge", "Westfield", "Oakham", "Kingsbury", "Elmstead"]
with open(os.path.join(out, "institute-scorecards.csv"), "w", newline="") as f:
    w = csv.writer(f); w.writerow(["inst_type", "institute_name", "region", "ranked_top_100", "placement_rate_pct", "median_salary_lakh"])
    for k, full in kinds:
        for i, t in enumerate(towns):
            mid = " Northern" if k == "NCS" and i % 3 == 0 else ""
            w.writerow([k, f"{full}{mid} {t}", random.choice(states), random.choice(["Yes", "No"]), round(random.uniform(60, 100), 1), round(random.uniform(5, 30), 2)])

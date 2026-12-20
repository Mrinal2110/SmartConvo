"""Made-up data tables for the row-lookup rules (RowLookup.kt). Every name and number is invented.
Run: python3 scripts/make-table-lookalikes.py  -> testdata/tables-lookalike/*.csv"""
import csv, random, os
random.seed(7)
out = os.path.join(os.path.dirname(__file__), "..", "testdata", "tables-lookalike")
first = ["Asha", "Ravi", "Meena", "Arjun", "Fatima", "Joseph", "Lakshmi", "Vikram", "Neha", "Imran", "Divya", "Suresh"]
last = ["Rao", "Iyer", "Khan", "Patil", "Das", "Nair", "Singh", "Mehta", "Reddy", "Thomas"]
cities = ["Pune", "Chennai", "Kochi", "Indore", "Mysuru", "Nagpur"]
with open(os.path.join(out, "health-policies.csv"), "w", newline="") as f:
    w = csv.writer(f)
    w.writerow(["Policy_No", "Insured_Name", "City", "Plan_Type", "Sum_Insured", "Annual_Premium", "Co_Pay_Pct", "Room_Rent_Limit", "Claim_Made", "Renewal_Date"])
    for i in range(1, 41):
        w.writerow([f"HP{7000 + i}", f"{random.choice(first)} {random.choice(last)}", random.choice(cities), random.choice(["Individual", "Family Floater", "Senior Citizen"]),
                    random.choice([300000, 500000, 1000000]), round(random.uniform(6000, 32000), 2), random.choice([0, 10, 20]), random.choice([3000, 5000, 7500]),
                    random.choice(["Y", "N"]), f"{random.randint(1, 28):02d}/{random.randint(1, 12):02d}/2027"])

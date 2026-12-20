"""Made-up medical look-alike documents for testdata/medical-dev (no real person, hospital or policy).

The same kinds of facts are printed in deliberately different layouts and wordings (tables, label lines,
dot leaders, prose, Indian short forms), so the engine is tested on medical terms rather than on one
hospital's layout. Run: python3 scripts/make-medical-lookalikes.py
"""
import os
from reportlab.lib.pagesizes import A4
from reportlab.platypus import SimpleDocTemplate, Paragraph, Table, Spacer
from reportlab.lib.styles import getSampleStyleSheet

OUT = os.path.join(os.path.dirname(__file__), "..", "testdata", "medical-dev")
os.makedirs(OUT, exist_ok=True)
ss = getSampleStyleSheet()


def pdf(name, parts):
    doc = SimpleDocTemplate(os.path.join(OUT, name), pagesize=A4)
    flow = []
    for p in parts:
        if isinstance(p, list):
            flow.append(Table(p))
        elif p.startswith("# "):
            flow.append(Paragraph(p[2:], ss["Heading2"]))
        else:
            flow.append(Paragraph(p, ss["Normal"]))
        flow.append(Spacer(1, 6))
    doc.build(flow)


def txt(name, text):
    with open(os.path.join(OUT, name), "w") as f:
        f.write(text.strip() + "\n")


# 1. Discharge summary: two-column table, Indian short forms (DOA, DOD, IP No.).
pdf("Discharge-Lakeshore.pdf", [
    "# LAKESHORE MULTISPECIALITY HOSPITAL",
    "# DISCHARGE SUMMARY",
    [["Patient", "Mrs. Meena Iyer"], ["Age / Sex", "52 Y / F"], ["IP No.", "LMH-IP-20931"], ["MRD No.", "LMH-118842"],
     ["DOA", "05/03/2026"], ["DOD", "09/03/2026"], ["Treating Consultant", "Dr. Kavitha Rao (General Medicine)"]],
    "# Final Diagnosis",
    "Acute pyelonephritis (left). Type 2 diabetes mellitus.",
    "# Procedure Performed",
    "Nil. Managed conservatively with IV antibiotics.",
    "# Course in Hospital",
    "Admitted with high grade fever and left flank pain. Urine culture grew E. coli. Treated with IV Ceftriaxone. Afebrile from day 3.",
    "# Condition at Discharge",
    "Stable, afebrile, tolerating oral diet.",
    "# Discharge Medications",
    [["Medicine", "Dose", "Frequency", "Duration"],
     ["Tab. Cefixime 200 mg", "1 tab", "BD", "7 days"],
     ["Tab. Metformin 500 mg", "1 tab", "BD after food", "to continue"],
     ["Tab. Pantoprazole 40 mg", "1 tab", "OD before breakfast", "7 days"],
     ["Tab. Paracetamol 650 mg", "1 tab", "SOS for fever", "-"]],
    "# Advice on Discharge",
    "Drink plenty of fluids. Diabetic diet. Review in OPD on 16/03/2026 with urine routine report.",
    "Return immediately if fever above 101 F, vomiting, or reduced urine output.",
])

# 2. Lab report: plain text with dot leaders and flags, older Indian units (gm%, lakhs/cumm).
txt("Lab-Pinecrest-03Mar.txt", """
PINECREST DIAGNOSTICS - NABL accredited laboratory
Patient: Mrs. Meena Iyer    Age/Sex: 52/F    Lab No: PD-77120
Sample collected on: 03-Mar-2026    Referred by: Dr. Kavitha Rao

HAEMATOLOGY
Hb ........................ 10.2 gm%      (12.0 - 15.0)   L
Total WBC count ........... 11,800 /cumm  (4000 - 11000)  H
Platelets ................. 1.9 lakhs/cumm (1.5 - 4.5)
ESR ....................... 48 mm/hr     (0 - 20)        H

BIOCHEMISTRY
Fasting blood sugar (FBS) . 132 mg/dl     (70 - 110)      H
HbA1c ..................... 7.4 %         (4.0 - 5.6)     H
Serum creatinine .......... 1.1 mg/dl     (0.6 - 1.2)
TSH ....................... 6.8 uIU/ml    (0.4 - 4.2)     H

Signed: Dr. Anil Menon, MD (Pathology)
""")

# 3. A later lab report from another lab: a table with columns in another order and other test names.
pdf("Lab-Northgate-10Apr.pdf", [
    "# NORTHGATE LABS",
    "Patient Name: Meena Iyer   Sample Collected: 10/04/2026   Report ID: NG-5521",
    [["Investigation", "Observed Value", "Unit", "Biological Reference Interval"],
     ["Hemoglobin", "11.1", "g/dL", "12 - 15"],
     ["WBC Count", "8,900", "cells/uL", "4000 - 11000"],
     ["Platelet Count", "2.4", "lakh/uL", "1.5 - 4.1"],
     ["Glucose, Fasting", "118", "mg/dL", "70 - 100"],
     ["Creatinine", "0.9", "mg/dL", "0.5 - 1.1"]],
    "Pathologist: Dr. Farah Siddiqui",
])

# 4. OPD prescription written as clinical shorthand prose.
txt("OPD-Prescription-20Mar.txt", """
Dr. Kavitha Rao, MD (General Medicine) - Lakeshore Multispeciality Hospital OPD
Date: 20/03/2026
Mrs. Meena Iyer, 52 F, came with c/o fever x 3 days and burning micturition.
O/E: Temp 100.4 F, PR 92/min, BP 130/84 mm Hg, SpO2 97% on RA, Wt 64 kg.
Imp: UTI, recurrent. K/c/o T2DM.
Rx:
1) Cap. Doxycycline 100 mg BD x 5 days
2) Tab. Dolo 650 mg SOS
3) Syp. Alkasol 10 ml TDS x 5 days
Adv: Urine C/S. Review after 1 week.
""")

# 5. Hospital bill: particulars table and payer split.
pdf("Bill-Lakeshore.pdf", [
    "# LAKESHORE MULTISPECIALITY HOSPITAL - FINAL BILL",
    "Bill No: LMH/FB/2026/0442   IP No: LMH-IP-20931   Bill Date: 09/03/2026",
    [["Particulars", "Qty", "Rate", "Amount (Rs)"],
     ["Room charges (twin sharing)", "4", "3,500.00", "14,000.00"],
     ["Consultant visits", "6", "800.00", "4,800.00"],
     ["Pharmacy and consumables", "1", "18,250.00", "18,250.00"],
     ["Laboratory", "1", "6,400.00", "6,400.00"],
     ["Nursing charges", "4", "600.00", "2,400.00"]],
    [["Gross Amount", "45,850.00"], ["Less: Approved by TPA", "38,000.00"], ["Advance Paid", "5,000.00"], ["Patient Payable", "2,850.00"]],
])

# 6. Pre-authorisation approval written as a letter, amounts inside sentences.
txt("Approval-Sunrise-TPA.txt", """
SUNRISE HEALTH TPA PVT LTD
Claim ID: SH-2026-44817                         Date: 06/03/2026
To: The Insurance Desk, Lakeshore Multispeciality Hospital
Sub: Cashless approval for Mrs. Meena Iyer, Policy No. SUN/HL/77/2025/00918

We are pleased to approve an initial amount of Rs. 38,000/- (Rupees Thirty Eight Thousand only) towards the hospitalisation of the above patient for acute pyelonephritis.
A co-payment of 10% is applicable as per policy terms. Room rent eligibility is Rs. 4,000 per day.
Insurer: Sterling General Insurance Co. Ltd.
Please send the final bill and discharge summary for final settlement.
""")

# 7. Insurer query, lettered list.
txt("Query-Sunrise-TPA.txt", """
SUNRISE HEALTH TPA PVT LTD
Claim ID: SH-2026-44817                         Date: 07/03/2026
QUERY LETTER
The following are required to process the cashless request:
(a) Urine culture and sensitivity report.
(b) Daily progress notes from admission.
(c) Indoor case papers with temperature chart.
Kindly reply within 48 hours, failing which the request will be closed.
""")
print("written to", os.path.normpath(OUT))

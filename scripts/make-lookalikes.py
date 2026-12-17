"""Makes the made-up look-alike documents in testdata/lookalike/.

They copy the *layouts* that broke on real phones (two-column pages, typed form values,
value-over-label grids, statements with wrapped rows, side-by-side price tables, slides),
with invented names and numbers, so private documents never need to be committed.
Run: python3 scripts/make-lookalikes.py   (needs reportlab)
"""
import os
import sys
import random
from reportlab.lib.pagesizes import A4, letter
from reportlab.pdfgen import canvas
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont

OUT = os.path.join(os.path.dirname(__file__), "..", "testdata", "lookalike")
pdfmetrics.registerFont(TTFont("Sans", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"))
pdfmetrics.registerFont(TTFont("SansBold", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"))


def text(c, x, y, s, font="Helvetica", size=10, right=False, center=False, space=0):
    c.setFont(font, size)
    if space:
        c.saveState(); t = c.beginText(x, y); t.setFont(font, size); t.setCharSpace(space); t.textOut(s); c.drawText(t); c.restoreState()
    elif right:
        c.drawRightString(x, y, s)
    elif center:
        c.drawCentredString(x, y, s)
    else:
        c.drawString(x, y, s)


def para(c, x, y, lines, font="Helvetica", size=9, lead=11.5):
    for l in lines:
        text(c, x, y, l, font, size); y -= lead
    return y


def form_line(c, x, y, parts, size=9):
    """Draws a form line: plain template text, and typed values (tuples) on an underlined blank."""
    for part in parts:
        if isinstance(part, tuple):
            value, blank = part[0], part[1]
            space = part[2] if len(part) > 2 else 0
            w = pdfmetrics.stringWidth(value, "Courier-Bold", size) + space * len(value)
            gap = max(blank, w + 12)
            text(c, x + (gap - w) / 2, y, value, "Courier-Bold", size, space=space)
            c.line(x, y - 2, x + gap, y - 2)
            x += gap + 3
        else:
            text(c, x, y, part, "Helvetica", size)
            x += pdfmetrics.stringWidth(part, "Helvetica", size) + 3
    return y - 12


def money(v):
    return f"{v:,.2f}"


# ----------------------------------------------------------------------------- invoice
def invoice():
    c = canvas.Canvas(os.path.join(OUT, "Invoice-QX42ZP7B.pdf"), pagesize=letter)
    W, H = letter
    text(c, 50, H - 60, "Invoice", "Helvetica-Bold", 22)
    y = H - 95
    for label, value in [("Invoice number", "QX42ZP7B‑0007"), ("Date of issue", "March 1, 2026"), ("Date due", "March 15, 2026")]:
        text(c, 50, y, label, "Helvetica-Bold", 10); text(c, 150, y, value, "Sans", 10); y -= 15
    y -= 20
    text(c, 50, y, "Nimbus Cloud, Inc.", "Helvetica-Bold", 10); text(c, 300, y, "Bill to", "Helvetica-Bold", 10)
    left = ["410 Harbor Avenue", "Suite 1200", "Seattle, Washington 98104", "United States", "billing@nimbus.example"]
    right = ["PRIYA NAIR", "22 Lakeview Road", "Apt 7B", "Austin, Texas 78701", "United States", "priya.nair@mail.example"]
    for i in range(max(len(left), len(right))):
        y -= 14
        if i < len(left): text(c, 50, y, left[i])
        if i < len(right): text(c, 300, y, right[i])
    y -= 40
    text(c, 50, y, "$48.00 USD due March 15, 2026", "Helvetica-Bold", 14)
    y -= 40
    cols = [(50, "Description", False), (380, "Qty", True), (470, "Unit price", True), (560, "Amount", True)]
    for x, h, r in cols: text(c, x, y, h, "Helvetica", 9, right=r)
    c.line(50, y - 5, 560, y - 5)
    items = [("Pro plan", 1, 30.0, "Mar 1 – Mar 31, 2026"), ("Extra storage (100 GB)", 2, 6.0, None), ("Priority support add-on", 1, 6.0, None)]
    for name, q, p, sub in items:
        y -= 20
        text(c, 50, y, name); text(c, 380, y, str(q), right=True); text(c, 470, y, f"${p:.2f}", right=True); text(c, 560, y, f"${q * p:.2f}", right=True)
        if sub: y -= 12; text(c, 50, y, sub, "Helvetica", 8)
    y -= 30
    for label, v in [("Subtotal", "$48.00"), ("Total", "$48.00"), ("Amount due", "$48.00 USD")]:
        text(c, 380, y, label); text(c, 560, y, v, right=True); y -= 16
    text(c, 50, 40, "QX42ZP7B‑0007 · $48.00 USD due March 15, 2026", "Sans", 8); text(c, 560, 40, "Page 1 of 1", "Helvetica", 8, right=True)
    c.save()


# ----------------------------------------------------------------------------- wallet-bank statement
def wallet_statement():
    rnd = random.Random(7)
    payees = ["Fresh Basket Stores", "Ravi Teja", "Metro Fuel Station", "Sunrise Medicals", "City Broadband", "Anil Kumar", "Kiran Tiffins"]
    opening = 12500.00
    rows, bal = [], opening
    for day in range(1, 11):
        for k in range(rnd.choice([1, 2, 3, 4])):
            hour = 8 + k * 3
            t = f"{hour if hour <= 12 else hour - 12}:{rnd.randint(10, 59)} {'AM' if hour < 12 else 'PM'}"
            if day == 3 and k == 0:
                kind, amt, who = "Interest Received", 12.00, None
            elif rnd.random() < 0.2:
                kind, amt, who = "Money Received using UPI", float(rnd.choice([1000, 2500, 5000])), "SURESH REDDY"
            elif rnd.random() < 0.25:
                kind, amt, who = "Paid using your Bank Account", float(rnd.choice([99, 150, 240])), "Wallet Top Up"
            else:
                kind, amt, who = "Money Sent using UPI", float(rnd.choice([45, 120, 349, 560, 1200, 2050])), rnd.choice(payees)
            credit = kind.startswith(("Money Received", "Interest"))
            bal = round(bal + amt if credit else bal - amt, 2)
            ref = str(rnd.randint(300000000000, 399999999999))
            rows.append(dict(date=f"{day:02d} Mar 2024", time=t, kind=kind, amt=amt, credit=credit, bal=bal, who=who, ref=ref,
                             vpa=(f"{who.split()[0].lower()}{rnd.randint(10, 99)}@okbank" if who and kind.startswith("Money") else None),
                             txn=f"S{rnd.randint(10000000, 99999999)}"))
    deposits = sum(r["amt"] for r in rows if r["credit"]); withdrawals = sum(r["amt"] for r in rows if not r["credit"])
    c = canvas.Canvas(os.path.join(OUT, "Statement-Mar-24-wallet.pdf"), pagesize=A4)
    W, H = A4
    pages = [rows[:9], rows[9:20], rows[20:]]
    for pi, chunk in enumerate(pages):
        y = H - 50
        if pi == 0:
            text(c, W - 40, y, "Kavya Reddy", "Helvetica-Bold", 11, right=True)
            addr_r = ["# 14-2-77, GREEN PARK COLONY,", "MADHAPUR, HYDERABAD,", "TELANGANA, INDIA, 500081", "9845012345 , kavya.reddy@mail.example"]
            addr_l = ["SNPB Pune branch, Tower B, Baner Road, Pune-", "Maharashtra, India", "GSTIN - 27ABCDE1234F1Z5"]
            for i in range(4):
                y -= 13
                if i < len(addr_l): text(c, 40, y, addr_l[i], size=8)
                text(c, W - 40, y, addr_r[i], size=8, right=True)
            y -= 30
            text(c, 40, y, "Account statement for: 01 Mar 2024 to 10 Mar 2024", size=9); text(c, W - 40, y, "ACCOUNT OPENED ON: 5th Jun 2019", size=9, right=True)
            y -= 40
            xs = [50, 185, 320, 455]
            for x, v in zip(xs, [opening, deposits, withdrawals, bal]): text(c, x, y, f"Rs. {money(v)}", "Helvetica-Bold", 11)
            y -= 14
            for x, l in zip(xs, ["OPENING BALANCE", "TOTAL DEPOSIT", "TOTAL WITHDRAWAL", "CLOSING BALANCE"]): text(c, x, y, l, size=8)
            y -= 35
            xs2 = [50, 150, 230, 320, 400, 480]
            for x, l in zip(xs2, ["ACCOUNT NUMBER", "ACCOUNT TYPE", "IFSC", "MICR", "INTEREST RATE", "NOMINEE"]): text(c, x, y, l, size=7)
            y -= 14
            for x, v in zip(xs2, ["919845012345", "SAVINGS", "SNPB0001234", "500766002", "2.5% p.a.", "LATHA"]): text(c, x, y, v, size=8)
            y -= 40
        text(c, 40, y, "DATE & TIME", "Helvetica-Bold", 8); text(c, 140, y, "TRANSACTION DETAILS", "Helvetica-Bold", 8)
        text(c, 440, y, "AMOUNT", "Helvetica-Bold", 8, right=True); text(c, W - 40, y, "AVAILABLE BALANCE", "Helvetica-Bold", 8, right=True)
        c.line(40, y - 6, W - 40, y - 6)
        y -= 26
        for r in chunk:
            text(c, 40, y, r["date"], size=9); text(c, 140, y, r["kind"], size=9)
            text(c, 440, y, f"{'+' if r['credit'] else '-'} Rs.{money(r['amt'])}", size=9, right=True); text(c, W - 40, y, f"Rs.{money(r['bal'])}", size=9, right=True)
            yy = y
            details = []
            if r["kind"] == "Interest Received": details = ["Received for the period 01-02-2024 to 29-02-2024"]
            elif r["who"] and r["kind"].startswith("Money Sent"): details = [f"Sent to: {r['who']}", f"VPA: {r['vpa']}", f"Transaction ID: {r['txn']}", f"Reference Number: {r['ref']}"]
            elif r["who"] and r["kind"].startswith("Money Received"): details = [f"Received from: {r['who']}", f"VPA: {r['vpa']}", f"Transaction ID: {r['txn']}", f"Reference Number: {r['ref']}"]
            else: details = [f"Paid successfully at {r['who']}", "From Account Number 919845012345"]
            for i, d in enumerate(details):
                yy -= 11; text(c, 140, yy, d, size=8)
                if i == 0: text(c, 40, yy, r["time"], size=8)
            y = yy - 16
        text(c, 40, 60, f"Page {pi + 1} This statement contains transactions upto System End of Day 10 March 2024.", size=7)
        text(c, 40, 48, "Need Help? Visit http://help.snpb.example", size=7)
        text(c, 40, 36, "**** THIS IS COMPUTER GENERATED DOCUMENT WHICH REQUIRES NO SIGNATURE ****", size=7)
        c.showPage()
    c.save()
    return rows, opening, deposits, withdrawals


# ----------------------------------------------------------------------------- bank statement with debit / credit columns
def bank_statement():
    rnd = random.Random(11)
    c = canvas.Canvas(os.path.join(OUT, "Statement-Apr-24-bank.pdf"), pagesize=A4)
    W, H = A4
    y = H - 50
    text(c, 40, y, "STATE NATIONAL BANK", "Helvetica-Bold", 14)
    y -= 22
    for l in ["Account Name : Mr. Arjun Mehta", "Address : 5-9-88, Hill Street, Secunderabad, Telangana - 500003",
              "Account Number : 00000039876543210", "IFSC Code : SNBK0004521", "Branch : Secunderabad Main",
              "Statement Period : 01/04/2024 to 30/04/2024", "Opening Balance : 25,000.00"]:
        text(c, 40, y, l, size=9); y -= 13
    y -= 12
    cols = [(40, "Txn Date"), (95, "Value Date"), (150, "Description"), (330, "Ref No./Cheque No."), (450, "Debit"), (500, "Credit"), (555, "Balance")]
    def header(yh):
        for x, h in cols: text(c, x, yh, h, "Helvetica-Bold", 7.5, right=h in ("Debit", "Credit", "Balance"))
        c.line(40, yh - 4, W - 30, yh - 4)
    header(y); y -= 18
    descs = ["UPI/DR/Swiggy", "UPI/DR/Rapido", "UPI/CR/Rohan Das", "ATM WDL/SECUNDERABAD", "BIL/ELECTRICITY TSSPDCL", "UPI/DR/BigMart"]
    fixed, bal = [], 25000.0
    for i in range(34):
        d = 1 + i * 29 // 34
        vd = d if i % 5 else min(d + 1, 30)
        if i == 3: desc = "NEFT/CR/ACME TECH SALARY"
        elif i == 6: desc = "IMPS/DR/Rent April"
        else: desc = descs[rnd.randrange(len(descs))]
        credit = "/CR/" in desc
        amt = {"NEFT/CR/ACME TECH SALARY": 85000.0, "IMPS/DR/Rent April": 22000.0, "UPI/CR/Rohan Das": 1500.0}.get(desc, float(rnd.choice([150, 260, 499, 1200, 2000, 3500])))
        bal = round(bal + amt if credit else bal - amt, 2)
        fixed.append((f"{d:02d}/04/2024", f"{vd:02d}/04/2024", desc, str(rnd.randint(400000000000, 499999999999)), amt, credit, bal))
    for i, (td, vd, desc, ref, amt, credit, b) in enumerate(fixed):
        if i == 22:
            text(c, 40, 40, "Page 1 of 2", size=7); c.showPage(); y = H - 50  # continues without a repeated header
        text(c, 40, y, td, size=7.5); text(c, 95, y, vd, size=7.5); text(c, 150, y, desc, size=7.5); text(c, 330, y, ref, size=7.5)
        text(c, 450, y, "" if credit else money(amt), size=7.5, right=True); text(c, 500, y, money(amt) if credit else "", size=7.5, right=True)
        text(c, 555, y, money(b), size=7.5, right=True); y -= 15
    y -= 10
    dr = sum(r[4] for r in fixed if not r[5]); cr = sum(r[4] for r in fixed if r[5])
    for l in [f"Total Debits : {money(dr)}", f"Total Credits : {money(cr)}", f"Closing Balance : {money(bal)}"]:
        text(c, 40, y, l, "Helvetica-Bold", 9); y -= 13
    text(c, 40, 40, "Page 2 of 2", size=7)
    c.save()
    return fixed


# ----------------------------------------------------------------------------- lease bundle
def lease():
    c = canvas.Canvas(os.path.join(OUT, "Lease-Maple-Court.pdf"), pagesize=(612, 1008))
    W, H = 612, 1008
    T = "Courier-Bold"
    def footer(n, of):
        text(c, 40, 30, "© 2025, Model Housing Forms Inc. - 03/2025, Telangana", "Sans", 7); text(c, W - 40, 30, f"Page {n} of {of}", size=7, right=True)
    L, R = 40, 320
    # page 1: two columns with typed values on underlined blanks
    text(c, W / 2, H - 50, "APARTMENT LEASE CONTRACT", "Helvetica-Bold", 14, center=True)
    form_line(c, L, H - 80, ["Date of Lease Contract:", ("January 12, 2026", 120, 1.6)])
    text(c, L + 20, H - 92, "(when the Lease Contract is filled out)", size=7)
    y = H - 120
    y = para(c, L, y, ["1. PARTIES. This Lease Contract is between you, the", "resident(s) (list all people signing the Lease Contract):"])
    text(c, L + 10, y, "Rahul Verma, Sneha Iyer,", T, 9); y -= 12; text(c, L + 10, y, "Farhan Qureshi", T, 9); y -= 16
    y = form_line(c, L, y, ["and us, the owner:", ("Maple Court Residences", 140)])
    y = para(c, L, y, ["(name of apartment community or title holder). You've"])
    y = form_line(c, L, y, ["agreed to rent Apartment No.", ("412", 50), ", at"])
    y = form_line(c, L, y, [("77 Lakeshore Drive #412", 200)])
    y = form_line(c, L, y, ["(street address) in", ("Hyderabad", 110)])
    y = form_line(c, L, y, ["(city), Telangana,", ("500032", 60), "(PIN code)."])
    y -= 6
    y = para(c, L, y, ["Owner's address for notices is"])
    y = form_line(c, L, y, [("12 Park Lane, Hyderabad, Telangana 500016", 250)])
    y -= 6
    y = para(c, L, y, ["2. OCCUPANTS. No one else may occupy the apartment."])
    form_line(c, L, y, ["Guests may not stay more than", ("5", 30), "days without consent."])
    y = H - 120
    y = para(c, R, y, ["3. LEASE TERM. The initial term of the Lease Contract"])
    y = form_line(c, R, y, ["begins on the", ("1st", 30), "day of", ("February", 70, 2.4), ", 2026 , and"])
    y = form_line(c, R, y, ["ends at 11:59 p.m. the", ("31st", 30), "day of", ("January", 60, 2.4), ", 2027 ."])
    y -= 4
    y = para(c, R, y, ["This Lease Contract will automatically renew month-to-"])
    y = form_line(c, R, y, ["month unless either party gives at least", ("45", 30)])
    y = para(c, R, y, ["days' written notice of termination."])
    y -= 8
    y = para(c, R, y, ["4. SECURITY DEPOSIT. The total security deposit at the", "time of execution of this Lease Contract is"])
    y = form_line(c, R, y, ["Rs", ("50000.00", 80), ", due on signing."])
    y -= 8
    y = form_line(c, R, y, ["5. RENT AND CHARGES. You will pay Rs", ("25000.00", 80)])
    y = para(c, R, y, ["per month for rent, payable in advance and without", "demand."])
    y = form_line(c, R, y, ["If you don't pay all rent on or before the", ("5th", 30)])
    y = form_line(c, R, y, ["day of the month, you'll pay a late charge of", ("10", 26), "%"])
    para(c, R, y, ["of your total monthly rent payment."])
    footer(1, 3); c.showPage()
    # page 2: running text, two columns
    y1 = para(c, L, H - 60, ["6. UTILITIES. You'll pay for all utilities, services and", "charges, if any, made by the utility provider.", "", "7. PETS. No animal is allowed anywhere in the", "apartment without our written permission."])
    para(c, L, y1 - 14, ["10. AMENITIES. Residents assume all risks related to", "their use of the amenities at the community. Only", "residents and guests may use the recreational", "facilities and amenities in the community, including,", "without limitation, the gym, rooftop garden, swimming", "pool, children's play area and party hall, if any", "(together, \"Facilities\")."])
    para(c, R, H - 60, ["8. MOVE-OUT NOTICE. Before moving out, you must give", "our representative advance written move-out notice", "as provided below."])
    footer(2, 3); c.showPage()
    para(c, L, H - 60, ["9. SIGNATURES. This Lease Contract is signed by all", "residents and the owner."])
    footer(3, 3); c.showPage()
    # addendum: chart of charges with side-by-side tables (restarts page numbering)
    text(c, W / 2, H - 50, "Resident Chart of Charges Addendum", "Helvetica-Bold", 13, center=True)
    text(c, L, H - 80, "Unit Number: 412", size=9); text(c, W - 40, H - 80, "Move-in Date: 02/01/2026", size=9, right=True)
    text(c, W / 2, H - 110, "CLEANING", "Helvetica-Bold", 10, center=True)
    text(c, 60, H - 128, "Kitchen Cleaning", "Helvetica-Bold", 9); text(c, 330, H - 128, "General Cleaning", "Helvetica-Bold", 9)
    left = [("Oven/Stove Top", "Rs 800 - Rs 1,200"), ("Refrigerator", "Rs 500"), ("Floors", "Rs 300"), ("Kitchen Cabinets", "Rs 400 - Rs 900")]
    right = [("Blinds", "Rs 100 / each"), ("Windows", "Rs 150 / each"), ("Ceiling Fan", "Rs 250 / each"), ("***Minimum Cleaning Charges***", "Rs 2,000")]
    y = H - 145
    for (a, av), (b, bv) in zip(left, right):
        text(c, 60, y, a, size=9); text(c, 290, y, av, size=9, right=True); text(c, 330, y, b, size=9); text(c, 570, y, bv, size=9, right=True); y -= 14
    y -= 10; text(c, W / 2, y, "REPLACEMENT/REPAIR FEES", "Helvetica-Bold", 10, center=True); y -= 18
    fees = [("Door", "Interior", "Rs 3,500"), ("", "Exterior", "Rs 12,000 & up"), ("", "Sliding Glass Door", "Rs 9,000"), ("Kitchen", "Stove Replace", "At Cost"), ("", "Oven Racks", "Rs 600 - Rs 900")]
    for g, item, v in fees:
        if g: text(c, 60, y, g, size=9)
        text(c, 140, y, item, size=9); text(c, 330, y, v, size=9, right=True); y -= 14
    text(c, W - 40, 30, "Page 1 of 2", size=7, right=True); c.showPage()
    text(c, W / 2, H - 50, "UTILITY AND SERVICES ADDENDUM", "Helvetica-Bold", 13, center=True)
    para(c, L, H - 80, ["a) Water service to your dwelling will be paid by you at a flat rate of"])
    text(c, 400, H - 80, "350.00", T, 9); text(c, 450, H - 80, "per month.", size=9)
    text(c, W - 40, 30, "Page 2 of 2", size=7, right=True); c.showPage()
    # e-sign audit page, borderless table
    text(c, L, H - 50, "Signature Details", "Helvetica-Bold", 11)
    ys = H - 75
    for x, h in [(L, "Signer"), (200, "IP Address"), (330, "Date Signed")]: text(c, x, ys, h, "Helvetica-Bold", 9)
    for i, (n, ip, d) in enumerate([("Rahul Verma", "10.12.4.7", "01/12/2026 09:14:02 AM"), ("Sneha Iyer", "10.44.1.9", "01/12/2026 11:02:45 AM"),
                                     ("Farhan Qureshi", "10.8.77.3", "01/13/2026 06:40:10 PM"), ("Meera Shah", "10.1.1.20", "01/13/2026 07:05:31 PM")]):
        ys -= 16; text(c, L, ys, f"{i + 1} {n}", size=9); text(c, 200, ys, ip, size=9); text(c, 330, ys, d, size=9)
    c.showPage(); c.save()


# ----------------------------------------------------------------------------- slide deck
def deck():
    W, H = 960, 540
    c = canvas.Canvas(os.path.join(OUT, "TrailMate-Pitch.pdf"), pagesize=(W, H))
    def foot(topic, n):
        text(c, 40, 20, f"TrailMate — {topic}", size=9); text(c, W - 40, 20, f"{n:02d}", size=9, right=True)
    text(c, 60, 420, "TrailMate:", "Helvetica-Bold", 36); text(c, 60, 380, "Adventures, Planned Together", "Helvetica-Bold", 26)
    text(c, 60, 340, "A group-trip planner that books stays, splits costs and shares live routes in one app.", size=13)
    for x, h in [(60, "Presenter"), (330, "Location"), (600, "Contact")]: text(c, x, 270, h, "Helvetica-Bold", 11)
    text(c, 60, 245, "Ananya Kulkarni", size=12); text(c, 330, 245, "Pune, India", size=12)
    text(c, 600, 255, "ananya@trailmate.example", size=11); text(c, 600, 238, "98220 45678", size=11)
    text(c, 60, 40, "www.trailmate.example", size=10); text(c, W - 60, 40, "Pitch Deck 2026", size=10, right=True)
    c.showPage()
    text(c, 60, 480, "Core Features", "Helvetica-Bold", 26)
    feats = [("1", "Shared Itinerary", ["Everyone edits one day-by-day plan;", "changes sync instantly."]),
             ("2", "Cost Splitter", ["Track every expense and settle up", "with one UPI request."]),
             ("3", "Live Route Share", ["See where the group is on the", "map, even with weak signal."])]
    for i, (n, t, body) in enumerate(feats):
        x = 60 + i * 290
        text(c, x, 400, n, "Helvetica-Bold", 18); text(c, x, 370, t, "Helvetica-Bold", 14); para(c, x, 348, body, size=11, lead=14)
    foot("Product", 2); c.showPage()
    text(c, 60, 480, "Founder & Team", "Helvetica-Bold", 26)
    text(c, 60, 420, "Ananya Kulkarni", "Helvetica-Bold", 16); text(c, 60, 400, "Founder & CEO, TrailMate", size=12)
    para(c, 60, 370, ["• 8 years planning group treks across the Western Ghats.", "• Former product manager at a travel startup."], size=11, lead=16)
    text(c, 620, 420, "Actively Hiring:", "Helvetica-Bold", 13)
    text(c, 620, 390, "Android Lead", "Helvetica-Bold", 12); text(c, 620, 374, "Own the mobile app and offline maps.", size=10)
    text(c, 620, 344, "Community Manager", "Helvetica-Bold", 12); text(c, 620, 328, "Grow trekking clubs and partner hostels.", size=10)
    foot("Team", 3); c.showPage()
    text(c, 60, 480, "Pricing", "Helvetica-Bold", 26)
    plans = [("Free", "₹0", "per month", ["Up to 5 travellers", "Shared itinerary"]),
             ("Pro", "₹499", "per month", ["Up to 20 travellers", "Cost splitter", "Live route share"]),
             ("Team", "₹1,999", "per month", ["Unlimited travellers", "Everything in Pro", "Priority support"])]
    for i, (name, price, per, fs) in enumerate(plans):
        x = 60 + i * 290
        c.rect(x - 10, 150, 250, 280)
        text(c, x, 400, name, "SansBold", 16); text(c, x, 365, price, "SansBold", 26); text(c, x + 110, 365, per, "Sans", 11)
        para(c, x, 330, fs, "Sans", 11, 16)
    foot("Revenue", 4); c.showPage()
    text(c, 60, 480, "The Funding Requirement", "Helvetica-Bold", 26)
    text(c, 60, 420, "₹50,00,000 Ask", "SansBold", 22); text(c, 60, 395, "SAFE (Post-Money) · 18-Month Runway", "Sans", 12)
    para(c, 60, 340, ["Product & Engineering: 40% (₹20,00,000)", "Marketing: 30% (₹15,00,000)", "Operations: 20% (₹10,00,000)", "Contingency: 10% (₹5,00,000)"], "Sans", 12, 20)
    text(c, 560, 420, "18-Month Milestones", "Helvetica-Bold", 14)
    para(c, 560, 395, ["Launch in 3 cities (Mo. 0–6)", "10,000 paying groups (Mo. 6–18)"], size=11, lead=16)
    foot("Funding", 5); c.showPage()
    text(c, W / 2, 300, "Thank You", "Helvetica-Bold", 30, center=True)
    text(c, W / 2, 260, "Ananya Kulkarni — Founder & CEO", size=13, center=True)
    text(c, W / 2, 240, "ananya@trailmate.example · www.trailmate.example", size=12, center=True)
    foot("Investor Pitch", 6); c.showPage()
    c.save()


# ----------------------------------------------------------------------------- phone-format (story) brochure
def brochure():
    """Made-up lakeside camp brochure in a 1080x1920 story format: price panels beside a prose panel,
    letter-spaced and shadowed titles, an icon grid with two-line labels, a two-column menu with times,
    an activities price list whose second lines hold capacities, a photo-only page and an unlabeled phone."""
    W, H = 1080, 1920
    c = canvas.Canvas(os.path.join(OUT, "Lakeview-Camp-Brochure.pdf"), pagesize=(W, H))
    for dx in (3, 0):  # shadowed title: the same words drawn twice
        text(c, 60 + dx, 1700 - dx, "WAKE UP BY THE LAKE", "Helvetica-Bold", 70)
    text(c, 60, 1600, "LAKEVIEW CAMP", "Helvetica-Bold", 40, space=8)
    c.setFillColorRGB(0.15, 0.2, 0.25); c.rect(0, 300, 360, 600, fill=1, stroke=0); c.setFillColorRGB(0, 0, 0)
    c.setFillColorRGB(1, 1, 1)
    text(c, 20, 860, "Dome Tent", size=24); text(c, 20, 830, "(Occ: 2 people)", size=20)
    text(c, 20, 790, "Rs. 1,800", "Helvetica-Bold", 34); text(c, 190, 790, "/Person*", size=20)
    text(c, 20, 760, "*Sundays from Rs. 2,200/-", size=14)
    text(c, 20, 690, "Cottage with Attached", size=24); text(c, 20, 660, "Washroom (Occ: 3 people)", size=20)
    text(c, 20, 620, "Rs. 3,100", "Helvetica-Bold", 34); text(c, 190, 620, "/Person*", size=20)
    text(c, 20, 590, "*Sundays from Rs. 3,600/-", size=14)
    text(c, 20, 520, "*Prices exclusive of GST", size=14)
    text(c, 20, 490, "*Prices include evening snacks, dinner and breakfast.", size=12)
    text(c, 20, 440, "Timings:", size=14); text(c, 20, 415, "Check-in - 2 PM", size=14); text(c, 200, 415, "Check-out - 10 AM", size=14)
    c.setFillColorRGB(0, 0, 0)
    for i, l in enumerate(["Wake to birdsong, paddle across still", "water and end the day around a fire", "at our quiet lakeside camp!"]):
        text(c, 720, 860 - i * 34, l, size=26, center=True)
    text(c, 720, 700, "KOLAVAI LAKE, YELAGIRI", "Helvetica-Bold", 22, center=True)
    text(c, 720, 600, "Call us to book", size=26, center=True); text(c, 720, 560, "+91 9000012345", "Helvetica-Bold", 30, center=True)
    c.showPage()
    text(c, W / 2, 1800, "EXPERIENCES", "Helvetica-Bold", 50, center=True)
    icons = [("Campfire", ""), ("Lakeside", "Camping"), ("Night", "Walk"), ("Bird", "Watching"), ("Herb", "Garden"), ("Cycle", "Trails")]
    for i, (a, b) in enumerate(icons):
        x = 200 + (i % 3) * 340; y = 1600 - (i // 3) * 220
        c.circle(x, y + 70, 30); text(c, x, y, a, size=26, center=True)
        if b: text(c, x, y - 32, b, size=26, center=True)
    c.showPage()
    text(c, W / 2, 1800, "MEALS", "Helvetica-Bold", 50, center=True)
    for x, title, times, items in [(140, "SNACKS", "(4 PM - 5 PM)", ["Tea", "Coffee", "Onion Pakoda"]),
                                   (600, "DINNER", "(8 PM - 10 PM)", ["Paneer Curry", "Chicken Curry", "Rice", "Chapati"])]:
        text(c, x, 1650, title, "Helvetica-Bold", 28); text(c, x, 1615, times, size=24)
        for k, it in enumerate(items): text(c, x, 1560 - k * 40, it, size=26)
    text(c, 140, 1330, "BREAKFAST", "Helvetica-Bold", 28); text(c, 140, 1295, "(7 AM - 9 AM)", size=24)
    for k, it in enumerate(["Upma", "Poori", "Tea"]): text(c, 140, 1240 - k * 40, it, size=26)
    text(c, 140, 1000, "Private Grill Setup: Rs. 1500/-", "Helvetica-Bold", 30)
    text(c, 140, 960, "Extra firewood: Rs. 700/-", size=26)
    c.showPage()
    c.setFillColorRGB(0.5, 0.7, 0.5); c.rect(0, 0, W, H, fill=1, stroke=0); c.setFillColorRGB(0, 0, 0)  # a "photo" page: no words
    c.showPage()
    text(c, W / 2, 1800, "WATER ACTIVITIES", "Helvetica-Bold", 44, center=True)
    acts = [("Solo Kayak", "Rs. 400/- for 30 min", None), ("Tandem Kayak", "Rs. 700/- for 30 min", None),
            ("Speed Boat", "Rs. 1800/- for 15 min", "(Max Occ: 5 People)"), ("Canoe", "Rs. 900/- for 30 min", "(Max Occ: 2 People)"),
            ("Paddle Board", "Rs. 450/- for 30 min", None), ("Fishing", "Free", None)]
    y = 1680
    for name, price, cap in acts:
        text(c, 330, y, name, size=28, center=True); text(c, 780, y, price, size=28, center=True)
        if cap: text(c, 780, y - 30, cap, size=20, center=True)
        y -= 100
    c.showPage()
    text(c, W / 2, 1000, "Call us to book", size=30, center=True); text(c, W / 2, 950, "+91 9000012345", "Helvetica-Bold", 34, center=True)
    text(c, W / 2, 880, "Survey No. 12, Kolavai Lake Road,", size=26, center=True)
    text(c, W / 2, 846, "Punganur Village, Yelagiri Hills,", size=26, center=True)
    text(c, W / 2, 812, "Vellore - 635853, Tamil Nadu", size=26, center=True)
    c.showPage(); c.save()


# ----------------------------------------------------------------------------- letter with unlabeled contacts
def letter_doc():
    c = canvas.Canvas(os.path.join(OUT, "Letter-Gulf-Coast.pdf"), pagesize=letter)
    W, H = letter
    text(c, 50, H - 60, "Gulf Coast Plumbing Co.", "Helvetica-Bold", 16)
    for i, l in enumerate(["915 Bayfront Road, Mobile, AL 36602", "(251) 555-0147", "service@gulfcoastplumbing.example"]):
        text(c, 50, H - 78 - i * 13, l, size=9)
    text(c, 50, H - 140, "February 20, 2026", size=10)
    y = para(c, 50, H - 170, ["Dear Mr. Okafor,", "", "Thank you for choosing us. Your water heater was replaced on February 18, 2026.",
                               "The total charge was $1,240.00, which includes parts and two hours of labour.",
                               "The new heater has a 6 year warranty on the tank and 1 year on parts.", "",
                               "Sincerely,", "Dana Whitfield", "Service Manager"], size=10, lead=14)
    text(c, 50, y - 10, "Invoice ref 88213 · Customer ID 4521-77", size=8)
    c.save()

# ----------------------------------------------------------------------------- two-page offer letter
def sup_text(c, x, y, parts, size=10):
    """Draws text with raised ordinal suffixes: parts = [("August 11", False), ("th", True), (", 2026", False)]."""
    for s, up in parts:
        f = size * 0.62 if up else size
        c.setFont("Helvetica", f); c.drawString(x, y + (size * 0.38 if up else 0), s); x += pdfmetrics.stringWidth(s, "Helvetica", f)


def offer_letter():
    c = canvas.Canvas(os.path.join(OUT, "Offer-Letter-Harborline.pdf"), pagesize=letter)
    W, H = letter
    sup_text(c, 400, H - 60, [("Date: 3", False), ("rd", True), (" March 2026", False)])
    text(c, 400, H - 74, "Ref: HR/HF-US/26-14/07-2", size=10)
    text(c, 50, H - 110, "Subject: Internship with Harborline Foundation is confirmed.", size=10)
    y = para(c, 50, H - 140, ["To", "Priya Raman,", "priya.raman@example.com", "+1(312) 555 0188"], size=10, lead=13)
    sup_text(c, 50, y - 14, [("You will be starting your internship with us from 3", False), ("rd", True),
                             (" of March, 2026 for a duration of 6 (Six) months.", False)])
    y = para(c, 50, y - 40, ["Please see below for the specific details of the internship position:"], size=10, lead=13)
    rows = ["\u2022 Organization Name: Harborline Foundation", "\u2022 Office Address: 42 Dockside Lane Duluth MN 55802",
            "\u2022 Intern Job Title: Data Analyst", "\u2022 Work Location: Suite 5, 120 Lakewalk Avenue, Duluth - 55805 Minnesota",
            "\u2022 Duties and Responsibilities:"]
    y = para(c, 50, y - 6, rows, size=10, lead=15)
    duties = ["Build weekly dashboards for the outreach team", "Clean and merge survey data", "Write short monthly impact reports",
              "Support the grant reporting process", "Take part in the Data Quality Council meetings"]
    for d in duties[:3]:
        text(c, 70, y, "\u25cf " + d, size=10); y -= 15
    c.showPage()
    y = H - 70
    for d in duties[3:]:
        text(c, 70, y, "\u25cf " + d, size=10); y -= 15
    y = para(c, 50, y - 6, ["\u2022 Number of hours per week: 15/hrs per week"], size=10, lead=15)
    sup_text(c, 50, y, [("\u2022 Start Date and End Date: March 3", False), ("rd", True), (", 2026 to September 2", False), ("nd", True), (", 2026", False)]); y -= 15
    y = para(c, 50, y, ["\u2022 Stipend: None. This is an unpaid internship with a nonprofit organization",
                        "\u2022 Supervisor's name: Tomas Lindqvist", "\u2022 Supervisor's Job Title: Director of Programs",
                        "\u2022 Supervisor's Contact Information: tomas.lindqvist@harborline.example/ 218 555 0142"], size=10, lead=15)
    y = para(c, 50, y - 30, ["With best wishes,", "", "Elena Brooks", "Head of People", "Harborline Foundation."], size=10, lead=13)
    c.save()

# ----------------------------------------------------------------------------- statute with numbered sections
def statute():
    """Made-up act: contents table, running title glued to "Section: N", definitions, sub-clauses, amendment marks."""
    c = canvas.Canvas(os.path.join(OUT, "Model-Leave-Benefit-Act.pdf"), pagesize=A4)
    W, H = A4
    title = "Model Leave Benefit Act, 1981"
    text(c, 60, H - 60, title, "Times-Bold", 14)
    text(c, 60, H - 90, "SECTION", "Helvetica-Bold", 10); text(c, 130, H - 90, "CONTENT", "Helvetica-Bold", 10)
    toc = [("1", "Short title and extent"), ("2", "Definitions"), ("3", "Payment of leave benefit"), ("4", "Time for payment"), ("5", "Penalties")]
    for i, (n, t) in enumerate(toc):
        text(c, 75, H - 108 - i * 16, n, size=10); text(c, 130, H - 108 - i * 16, t, size=10)
    c.showPage()
    pages = [
        [("Section: 1", True), ("Short title and extent.", False), ("(1) This Act may be called the Model Leave Benefit Act, 1981.", False),
         ("(2) It applies to every workshop in which twelve or more persons are employed.", False),
         ("Section: 2", True), ("Definitions.", False), ("In this Act, unless the context otherwise requires, -", False),
         ('(a) "worker" means any person (other than a trainee) employed on wages in a workshop;', False),
         ('(b) "owner" means the person who has the ultimate control over the affairs of the workshop;', False),
         ('(c) "wages" means all earnings paid to a worker while on duty, but does not include any bonus.', False)],
        [("Section: 3", True), ("Payment of leave benefit.", False),
         ("(1) A leave benefit shall be payable to a worker who has rendered service for not less than four years, -", False),
         ("(a) on his retirement, or", False), ("(b) on his resignation:", False),
         ("Provided that four years of service shall not be necessary where the worker dies.", False),
         ("(2) For every completed year of service the owner shall pay ten days wages.", False),
         ("(3) The leave benefit shall not exceed [7] [two lakhs and twenty thousand] rupees.", False),
         ("Section: 4", True), ("Time for payment.", False),
         ("The owner shall pay the leave benefit within forty-five days, failing which simple interest shall be payable.", False),
         ("Section: 5", True), ("Penalties.", False),
         ("An owner who fails to pay the leave benefit shall be punishable with imprisonment for a term which shall", False),
         ("not be less than three months but which may extend to one year.", False)],
    ]
    for pg in pages:
        y = H - 60
        for i, (line, sec) in enumerate(pg):
            if i == 0:   # running title and the first section label share the top line
                text(c, 60, y, title, "Times-Bold", 11); text(c, 60 + pdfmetrics.stringWidth(title, "Times-Bold", 11), y, line, "Times-Bold", 11)
            else:
                if sec: y -= 10
                text(c, 60, y, line, "Times-Bold" if sec else "Times-Roman", 11)
            y -= 18
        c.showPage()
    c.save()


# ----------------------------------------------------------------------------- product specifications
def phone_datasheet():
    """Two-column key/value spec table in grouped sections, units, a feature tick list and footnotes."""
    c = canvas.Canvas(os.path.join(OUT, "Nimbus-X5-Datasheet.pdf"), pagesize=A4)
    W, H = A4
    text(c, 50, H - 60, "Nimbus X5", "SansBold", 22)
    text(c, 50, H - 80, "Technical specifications", "Sans", 11)
    sections = [
        ("Display", [("Size", "6.7 inch AMOLED"), ("Resolution", "2400 x 1080 pixels"), ("Refresh rate", "120 Hz"), ("Peak brightness", "1,800 nits¹")]),
        ("Performance", [("Processor", "Octa-core 2.8 GHz"), ("RAM", "8 GB"), ("Storage", "128 GB / 256 GB"), ("Expandable", "No")]),
        ("Battery", [("Capacity", "5,000 mAh"), ("Fast charging", "45 W wired"), ("Wireless charging", "15 W")]),
        ("Camera", [("Rear", "50 MP main + 12 MP ultra-wide"), ("Front", "16 MP")]),
        ("Dimensions & weight", [("Height", "163.4 mm"), ("Width", "75.1 mm"), ("Thickness", "7.9 mm"), ("Weight", "0.198 kg")]),
        ("Durability", [("Water and dust", "IP68²"), ("Glass", "Toughened glass front")]),
    ]
    y = H - 120
    for title, rows in sections:
        c.setFillGray(0.92); c.rect(50, y - 4, W - 100, 16, fill=1, stroke=0); c.setFillGray(0)
        text(c, 56, y, title, "SansBold", 10); y -= 18
        for k, v in rows:
            text(c, 60, y, k, "Sans", 9); text(c, 230, y, v, "Sans", 9); y -= 14
        y -= 6
    text(c, 50, y, "Features", "SansBold", 10); y -= 16
    for f, ok in [("5G", True), ("NFC", True), ("Headphone jack", False), ("Dual SIM", True), ("FM radio", False)]:
        text(c, 60, y, ("✓ " if ok else "✕ ") + f, "Sans", 9); y -= 13
    y -= 8
    text(c, 50, y, "Price: Rs 24,999 (8 GB + 128 GB), Rs 27,999 (8 GB + 256 GB)", "Sans", 9); y -= 22
    text(c, 50, y, "¹ Measured in high brightness mode.", "Sans", 7); y -= 10
    text(c, 50, y, "² Tested under controlled conditions; depth up to 1.5 m for 30 minutes.", "Sans", 7)
    c.showPage(); c.save()


def fridge_comparison():
    """One table, three models as columns, rows of specs with units and yes/no."""
    c = canvas.Canvas(os.path.join(OUT, "FrostLine-Refrigerators-Compare.pdf"), pagesize=landscape_a4())
    W, H = landscape_a4()
    text(c, 40, H - 50, "FrostLine double-door refrigerators: compare models", "SansBold", 16)
    cols = ["Specification", "FL-240", "FL-310", "FL-415"]
    xs = [40, 300, 470, 640]
    rows = [
        ("Capacity", "240 L", "310 L", "415 L"),
        ("Energy rating", "3 star", "4 star", "5 star"),
        ("Annual energy use", "212 kWh", "188 kWh", "176 kWh"),
        ("Inverter compressor", "No", "Yes", "Yes"),
        ("Frost free", "Yes", "Yes", "Yes"),
        ("Convertible freezer", "No", "No", "Yes"),
        ("Height", "1,520 mm", "1,640 mm", "1,780 mm"),
        ("Weight", "48 kg", "56 kg", "67 kg"),
        ("Warranty", "1 year", "1 year", "2 years"),
        ("Price", "Rs 24,490", "Rs 31,990", "Rs 42,500"),
    ]
    y = H - 90
    for i, h in enumerate(cols):
        text(c, xs[i], y, h, "SansBold", 10)
    c.line(40, y - 5, W - 40, y - 5); y -= 20
    for r in rows:
        for i, v in enumerate(r):
            text(c, xs[i], y, v, "Sans", 10)
        y -= 18
    text(c, 40, y - 10, "Prices include GST. Energy use as per BEE test conditions.", "Sans", 8)
    c.showPage(); c.save()


def landscape_a4():
    return (A4[1], A4[0])


def fan_brochure():
    """Brochure-style: marketing paragraphs with specs inside sentences and a small spec strip."""
    c = canvas.Canvas(os.path.join(OUT, "Breeze-Air-Pro-Fan-Brochure.pdf"), pagesize=A4)
    W, H = A4
    text(c, 50, H - 70, "Breeze Air Pro", "SansBold", 26)
    text(c, 50, H - 92, "The quiet BLDC ceiling fan for Indian summers", "Sans", 12)
    y = para(c, 50, H - 130, [
        "Breeze Air Pro moves 230 cubic metres of air every minute while using only 28 W at top speed,",
        "about 65% less power than a regular 75 W fan. Its 1200 mm blades run at up to 370 RPM.",
        "Control it with the included remote: five speeds, a sleep mode and a 1, 2 or 4 hour timer.",
        "It runs on inverter backup for longer and starts reliably even at 140 V.",
    ], "Sans", 10, 14)
    y -= 14
    text(c, 50, y, "At a glance", "SansBold", 12); y -= 18
    strip = [("Sweep", "1200 mm"), ("Power", "28 W"), ("Air delivery", "230 CMM"), ("Speed", "370 RPM"), ("Warranty", "5 years")]
    x = 50
    for k, v in strip:
        text(c, x, y, v, "SansBold", 12); text(c, x, y - 14, k, "Sans", 8); x += 100
    y -= 44
    para(c, 50, y, ["Colours: Pearl White, Matte Black, Wood Finish.", "Price: Rs 3,799 (remote included).", "Not suitable for outdoor use."], "Sans", 10, 14)
    c.showPage(); c.save()


def _receipt_image():
    from PIL import Image, ImageDraw, ImageFont
    W, H = 1240, 1754  # A4 at 150 dpi
    img = Image.new("L", (W, H), 238)
    d = ImageDraw.Draw(img)
    big = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 44)
    f = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 30)
    y = 120
    d.text((100, y), "CITY HARDWARE STORE", font=big, fill=20); y += 90
    for k, v in [("Receipt No:", "CH-88213"), ("Date:", "04 Dec 2026"), ("Customer:", "Anil Kapoor")]:
        d.text((100, y), k, font=f, fill=25); d.text((420, y), v, font=f, fill=25); y += 50
    y += 30
    for a, b, c in [("Item", "Qty", "Amount"), ("Cordless drill", "1", "Rs 4,250.00"), ("Drill bits set", "2", "Rs 980.00"), ("Safety goggles", "1", "Rs 320.00")]:
        d.text((100, y), a, font=f, fill=25); d.text((620, y), b, font=f, fill=25); d.text((800, y), c, font=f, fill=25); y += 50
    d.line((100, y + 5, 1140, y + 5), fill=60, width=2); y += 25
    d.text((100, y), "Total", font=f, fill=20); d.text((800, y), "Rs 5,550.00", font=f, fill=20); y += 90
    d.text((100, y), "Goods once sold can be exchanged within 7 days with this receipt.", font=f, fill=30)
    return img


def _image_pdf(img, name):
    from reportlab.lib.utils import ImageReader
    c = canvas.Canvas(os.path.join(os.path.dirname(OUT), "scanned", name), pagesize=A4)
    c.drawImage(ImageReader(img.convert("L")), 0, 0, width=A4[0], height=A4[1])
    c.showPage(); c.save()


def _shade(img, strength, faint):
    """Uneven light (darker to the right and bottom, like a phone's shadow) and washed-out ink."""
    from PIL import Image
    W, H = img.size
    grad = Image.linear_gradient("L").rotate(90).resize((W, H))  # dark on the right
    px = img.load(); g = grad.load()
    out = Image.new("L", (W, H))
    o = out.load()
    for yy in range(H):
        for xx in range(W):
            v = px[xx, yy]
            v = 255 - (255 - v) * faint                      # faint ink
            shade = 1.0 - strength * (g[xx, yy] / 255.0) * (0.6 + 0.4 * yy / H)
            o[xx, yy] = int(max(0, min(255, v * shade)))
    return out


def scanned_receipt():
    """Image-only PDFs (no text layer) for on-device OCR: a clean scan, a tilted and shadowed scan, a phone
    photo of the page on a desk, and a page in Tamil (a script the bundled reader does not cover)."""
    from PIL import Image, ImageFilter, ImageDraw, ImageFont
    os.makedirs(os.path.join(os.path.dirname(OUT), "scanned"), exist_ok=True)
    base = _receipt_image()
    _image_pdf(base.filter(ImageFilter.GaussianBlur(0.6)), "Scanned-Receipt.pdf")
    tilted = _shade(base, 0.55, 0.55).rotate(4, resample=Image.BICUBIC, fillcolor=230).filter(ImageFilter.GaussianBlur(0.8))
    _image_pdf(tilted, "Scanned-Receipt-Tilted.pdf")
    # Photo: the page smaller on a dark desk, turned the other way, with a shadow and soft focus.
    desk = Image.new("L", base.size, 70)
    page = _shade(base, 0.45, 0.6).resize((int(base.size[0] * 0.8), int(base.size[1] * 0.8)), Image.BICUBIC)
    page = page.rotate(-3, resample=Image.BICUBIC, expand=True, fillcolor=70)
    desk.paste(page, ((base.size[0] - page.size[0]) // 2, (base.size[1] - page.size[1]) // 2))
    _image_pdf(desk.filter(ImageFilter.GaussianBlur(1.0)), "Scanned-Receipt-Photo.pdf")
    tamil_font = os.environ.get("TAMIL_FONT")
    if tamil_font and os.path.exists(tamil_font):
        img = Image.new("L", base.size, 240)
        d = ImageDraw.Draw(img)
        f = ImageFont.truetype(tamil_font, 40)
        lines = ["\u0bb0\u0b9a\u0bc0\u0ba4\u0bc1 \u0b8e\u0ba3\u0bcd", "\u0bb5\u0bbe\u0b9f\u0bbf\u0b95\u0bcd\u0b95\u0bc8\u0baf\u0bbe\u0bb3\u0bb0\u0bcd \u0baa\u0bc6\u0baf\u0bb0\u0bcd",
                 "\u0bae\u0bca\u0ba4\u0bcd\u0ba4 \u0ba4\u0bca\u0b95\u0bc8", "\u0ba8\u0ba9\u0bcd\u0bb1\u0bbf, \u0bae\u0bc0\u0ba3\u0bcd\u0b9f\u0bc1\u0bae\u0bcd \u0bb5\u0bb0\u0bc1\u0b95"] * 4
        for i, t in enumerate(lines):
            d.text((100, 140 + i * 80), t, font=f, fill=25)
        _image_pdf(img, "Scanned-Tamil-Note.pdf")


# ----------------------------------------------------------------------------- résumé with bracketed dates
def resume_brackets():
    """Made-up résumé in the style that broke phone test 2: "Role | Company" on the left with a right-aligned
    bracketed date on the same baseline, degree lines split by "|", "o" sub-bullets, a zero-width space."""
    c = canvas.Canvas(os.path.join(OUT, "Resume-Brackets.pdf"), pagesize=letter)
    W, H = letter
    L, R = 50, W - 50
    text(c, W / 2, H - 55, "ARJUN MEHTA", "Helvetica-Bold", 18, center=True)
    text(c, W / 2, H - 72, "Pune, India | +91 98000 11223 | arjun.mehta@mail.example | linkedin.com/in/arjun-mehta-demo", "Sans", 8.5, center=True)
    y = H - 100
    def heading(t):
        nonlocal y
        text(c, L, y, t, "Helvetica-Bold", 11); c.line(L, y - 3, R, y - 3); y -= 17
    def role(left, date):
        nonlocal y
        text(c, L, y, left, "SansBold", 10); text(c, R, y, date, "Sans", 9.5, right=True); y -= 13
    def bullet(t, sub=False):
        nonlocal y
        x = L + (24 if sub else 10)
        text(c, x, y, "o" if sub else "•", "Sans", 9); text(c, x + 10, y, t, "Sans", 9); y -= 12
    heading("PROFESSIONAL SUMMARY")
    y = para(c, L, y, ["Data analyst with 6+ years of experience in reporting, SQL and dashboard design for retail and",
                       "logistics teams. Comfortable with Python, Power BI and stakeholder​ communication."], "Sans", 9, 12) - 6
    heading("EXPERIENCE")
    role("Senior Data Analyst | Kestrel Retail", "[Aug 2023 – Present]")
    bullet("Built weekly sales dashboards for 40 stores: o Power BI o SQL Server")
    bullet("Cut report preparation time from 2 days to 3 hours.")
    y -= 4
    role("Data Analyst | Orbit Logistics", "[Mar 2020 – Jul 2023]")
    bullet("Tracked delivery delays across 12 hubs.")
    bullet("Tools used:"); bullet("Python (pandas)", sub=True); bullet("Tableau", sub=True)
    y -= 4
    role("Junior Analyst | Northwind Traders", "[Jun 2018 – Feb 2020]")
    bullet("Cleaned monthly order data and prepared Excel summaries.")
    y -= 4
    role("Data Intern | Bluebell Foods", "[Jan 2018 – May 2018]")
    bullet("Helped build a stock-level report.")
    y -= 6
    heading("PROJECTS")
    role("Store Footfall Forecast [In Development]", "")
    bullet("Weekly footfall forecast from billing data.")
    y -= 6
    heading("EDUCATION")
    role("Master of Science | Business Analytics", "[2016 – 2018]")
    text(c, L, y, "Lakeshore University, Canada", "Sans", 9); y -= 14
    role("Bachelor of Technology | Computer Science", "[2012 – 2016]")
    text(c, L, y, "Deccan Institute of Technology, India", "Sans", 9); y -= 16
    heading("SKILLS")
    y = para(c, L, y, ["SQL | Python | Power BI | Tableau | Excel | Statistics | Forecasting | Data Cleaning | Stakeholder",
                       "Management | A/B Testing | ETL Pipelines"], "Sans", 9, 12)
    c.save()


# ----------------------------------------------------------------------------- invoice: parties
def invoice_parties():
    """Made-up tax invoice: unlabelled sender block on top, "Bill to" / "Ship to" headings with the party
    name on the next line, an items table and a "Payment due" line."""
    c = canvas.Canvas(os.path.join(OUT, "Invoice-Parties.pdf"), pagesize=A4)
    W, H = A4
    text(c, 50, H - 60, "Copperleaf Studio, LLP", "Helvetica-Bold", 14)
    para(c, 50, H - 76, ["14 Residency Road", "Bengaluru, Karnataka 560025", "GSTIN 29ABCDE1234F1Z5", "accounts@copperleaf.example"], "Helvetica", 9, 12)
    text(c, W - 50, H - 60, "TAX INVOICE", "Helvetica-Bold", 16, right=True)
    y = H - 80
    for label, value in [("Invoice no.", "CLS/2026/0193"), ("Invoice date", "05 Feb 2026"), ("Payment due", "20 Feb 2026")]:
        text(c, W - 200, y, label, "Helvetica", 9); text(c, W - 50, y, value, "Helvetica-Bold", 9, right=True); y -= 13
    y = H - 160
    text(c, 50, y, "Bill to", "Helvetica-Bold", 10); text(c, 300, y, "Ship to", "Helvetica-Bold", 10)
    left = ["Meera Kapoor", "Kapoor Interiors", "7 MG Road", "Mysuru, Karnataka 570001"]
    right = ["Kapoor Interiors Warehouse", "Plot 22, Hebbal Industrial Area", "Mysuru, Karnataka 570016"]
    for i in range(max(len(left), len(right))):
        y -= 13
        if i < len(left): text(c, 50, y, left[i], "Helvetica", 9)
        if i < len(right): text(c, 300, y, right[i], "Helvetica", 9)
    y -= 35
    cols = [(50, "Item", False), (330, "Qty", True), (420, "Rate", True), (545, "Amount", True)]
    for x, h, r in cols: text(c, x, y, h, "Helvetica-Bold", 9, right=r)
    c.line(50, y - 5, 545, y - 5)
    items = [("Logo design", 1, 18000.0), ("Brand style guide", 1, 12000.0), ("Business card layout", 2, 2500.0)]
    sub = 0.0
    for name, q, p in items:
        y -= 18; sub += q * p
        text(c, 50, y, name, "Helvetica", 9); text(c, 330, y, str(q), "Helvetica", 9, right=True)
        text(c, 420, y, money(p), "Helvetica", 9, right=True); text(c, 545, y, money(q * p), "Helvetica", 9, right=True)
    y -= 26
    gst = sub * 0.18
    for label, v in [("Subtotal", money(sub)), ("GST 18%", money(gst)), ("Total (INR)", money(sub + gst))]:
        text(c, 380, y, label, "Helvetica", 9); text(c, 545, y, v, "Helvetica-Bold" if "Total" in label else "Helvetica", 9, right=True); y -= 14
    y -= 20
    text(c, 50, y, "Pay by bank transfer to Copperleaf Studio, LLP · IFSC HDFC0001234 · A/c 50200011223344", "Sans", 8.5)
    text(c, 50, 40, "Thank you for your business.", "Helvetica", 8); text(c, W - 50, 40, "Page 1 of 1", "Helvetica", 8, right=True)
    c.save()


# ----------------------------------------------------------------------------- stress: dates, bullets, invisible marks
STRESS = os.path.join(os.path.dirname(OUT), "stress")


def resume_dates_stress():
    """Made-up résumé mixing every date style seen on real CVs: a right-aligned bracketed range, "03/2021 to
    06/2025" on its own line, a hyphen range in parentheses on the title line, an em dash range, plus mixed
    bullet marks (▪ - 1. o ‣), a zero-width space and a soft hyphen inside words, and doubled spaces."""
    os.makedirs(STRESS, exist_ok=True)
    c = canvas.Canvas(os.path.join(STRESS, "Resume-Dates-Stress.pdf"), pagesize=A4)
    W, H = A4
    L, R = 48, W - 48
    text(c, L, H - 56, "KAVYA RAO", "SansBold", 17)
    text(c, L, H - 72, "Product Manager  ·  Hyderabad  ·  kavya.rao@mail.example  ·  +91 90000 44556", "Sans", 8.5)
    y = H - 100
    def heading(t):
        nonlocal y
        text(c, L, y, t, "SansBold", 10.5); c.line(L, y - 3, R, y - 3); y -= 17
    def line(t, font="Sans", size=9.5, x=L):
        nonlocal y
        text(c, x, y, t, font, size); y -= 13
    def mark(m, t, indent=10):
        nonlocal y
        text(c, L + indent, y, m, "Sans", 9); text(c, L + indent + 12, y, t, "Sans", 9); y -= 12
    heading("WORK EXPERIENCE")
    text(c, L, y, "Product Manager  |  Lumen Health", "SansBold", 10); text(c, R, y, "[Jul 2025 – Present]", "Sans", 9.5, right=True); y -= 13
    mark("▪", "Owns the patient booking app used by 1.2 lakh people a month.")
    mark("▪", "Launched video consults in 9 cities.")
    y -= 4
    line("Associate Product Manager, Tidewater Bank", "SansBold", 10)
    line("03/2021 to 06/2025", "Sans", 9)
    mark("-", "Ran the credit​card rewards revamp (3 squads).")
    mark("-", "Cut loan appli­cation drop-off by 18%.")
    y -= 4
    line("Business Analyst – Greyfield Consulting (Aug 2019 - Feb 2021)", "SansBold", 10)
    mark("1.", "Built pricing models for retail clients.")
    mark("2.", "Tools:"); mark("o", "Excel", 24); mark("o", "SQL", 24)
    y -= 4
    text(c, L, y, "Analyst Intern  ·  Pinecrest Labs", "SansBold", 10); text(c, R, y, "Jan 2019 — Jun 2019", "Sans", 9.5, right=True); y -= 13
    mark("‣", "Cleaned survey data for a market study.")
    y -= 8
    heading("EDUCATION")
    text(c, L, y, "M.B.A. (Marketing)  —  Westbrook School of Business", "SansBold", 10); text(c, R, y, "(2017-2019)", "Sans", 9.5, right=True); y -= 13
    text(c, L, y, "B.Sc. (Physics), Riverside College", "SansBold", 10); text(c, R, y, "2014 – 2017", "Sans", 9.5, right=True); y -= 13
    text(c, L, y, "Class XII (CBSE), Lakeview Public School", "Sans", 9.5); text(c, R, y, "2014", "Sans", 9.5, right=True); y -= 18
    heading("SKILLS")
    line("Roadmaps  |  A/B testing  |  SQL  |  Figma  |  Jira  |  User research")
    heading("LANGUAGES")
    line("English, Hindi, Telugu")
    c.save()


def resume_text_stress():
    """Made-up plain-text résumé: "Since Jan 2020", apostrophe years, "Sept", no spaces around dashes, "till
    date", tabs, pipes and asterisk bullets."""
    os.makedirs(STRESS, exist_ok=True)
    lines = [
        "ROHAN IYER",
        "Chennai | rohan.iyer@mail.example | +91 91111 22334",
        "",
        "EXPERIENCE",
        "Lead Engineer\tHarbourline Systems\tSince Jan 2020",
        "* Leads a team of 7 building the payments API.",
        "* Moved services to Kubernetes.",
        "",
        "Software Engineer | Quillstack Pvt Ltd | Apr '16 - Dec '19",
        "* Wrote the invoicing module in Java.",
        "",
        "Trainee Developer, Bytefield Technologies, Sept 2014–Mar 2016",
        "* Fixed bugs in the HR portal.",
        "",
        "EDUCATION",
        "B.E. Computer Science | Anna Valley Engineering College | 2010 - 2014",
        "",
        "CERTIFICATIONS",
        "AWS Solutions Architect – Associate (2021 – till date)",
        "",
        "SKILLS",
        "Java | Go | PostgreSQL | Kubernetes | AWS",
    ]
    with open(os.path.join(STRESS, "Resume-Plain.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


def invoice_text_stress():
    """Made-up plain-text bill: "Sold By" / "Billed To" labels, a pipe table with a header row, a bullet note
    list, a zero-width space in a name, a non-breaking space in an amount and doubled spaces."""
    os.makedirs(STRESS, exist_ok=True)
    lines = [
        "RETAIL INVOICE",
        "Invoice No: MT-88412        Date: 14/03/2026",
        "Sold By: Marigold  Traders, 22 Market Street, Indore 452001",
        "GSTIN: 23AAKFM4455Q1Z9",
        "Billed To: Neha Ver​ma, Flat 4B, Palm Residency, Indore",
        "",
        "| Item | Qty | Rate | Amount |",
        "|------|-----|------|--------|",
        "| Steel water bottle | 3 | 450.00 | 1,350.00 |",
        "| Cotton bedsheet (double) | 2 | 899.00 | 1,798.00 |",
        "| LED desk lamp | 1 | 1,250.00 | 1,250.00 |",
        "",
        "Subtotal: Rs 4,398.00",
        "GST @ 12%: Rs 527.76",
        "Grand Total: Rs 4,925.76",
        "Payment Due By: 28/03/2026",
        "",
        "Notes:",
        "• Goods once sold can be exchanged within 7 days.",
        "• Payment by UPI to marigold@upi or cash.",
    ]
    with open(os.path.join(STRESS, "Invoice-Plain.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


# ----------------------------------------------------------------------------- property tax demand bill
def property_tax_bill():
    """Made-up municipal property tax demand bill: header fields, two owners on one line, a dues summary row,
    and a "pay by" table (one row per month, early-payment rebate on the first row, interest growing after)."""
    c = canvas.Canvas(os.path.join(OUT, "Property-Tax-Bill.pdf"), pagesize=A4)
    W, H = A4
    text(c, W / 2, H - 50, "RIVERBEND MUNICIPAL CORPORATION", "Helvetica-Bold", 15, center=True)
    text(c, W / 2, H - 68, "PROPERTY TAX DEMAND BILL 2026-2027", "Helvetica-Bold", 12, center=True)
    text(c, W / 2, H - 82, "(ISSUED UNDER SEC 212(1) OF THE RMC ACT, 1961)", "Helvetica", 8, center=True)
    left = [("Bill No.", "418260"), ("PTI No.", "3390127745"), ("Name", "1 KOTHARI ANAND RAO 2. KOTHARI MEENA"), ("Door No.", "7-2-114/B/9"), ("Locality Name", "Lakeview Colony")]
    right = [("Docket No.", "2207"), ("Circle No/Name", "14 Hillside"), ("Phone No.", "90000 12345"), ("PIN Code", "500777")]
    y = H - 110
    for k, v in left:
        text(c, 50, y, k, "Helvetica", 9); text(c, 140, y, ": " + v, "Helvetica-Bold", 9); y -= 14
    y = H - 110
    for k, v in right:
        text(c, 360, y, k, "Helvetica", 9); text(c, 450, y, ": " + v, "Helvetica-Bold", 9); y -= 14
    y = H - 200
    heads = ["Current Property Tax", "Current Interest", "Arrears", "Interest on Arrears", "Total", "Adjustments", "Net Total"]
    vals = ["3120", "120", "3120", "780", "7140", "0", "7140"]
    xs = [50, 130, 205, 270, 355, 420, 495]
    for x, h in zip(xs, heads): text(c, x, y, h, "Helvetica-Bold", 7.5)
    c.line(50, y - 5, 545, y - 5)
    for x, v in zip(xs, vals): text(c, x, y - 18, v, "Helvetica", 9)
    y -= 55
    text(c, W / 2, y, "NET AMOUNT PAYABLE WITH INTEREST", "Helvetica-Bold", 10, center=True); y -= 20
    cols = [(50, "If paid before"), (170, "Arrears"), (250, "Arrears Interest"), (350, "Current"), (420, "Current Interest"), (505, "Total")]
    for x, h in cols: text(c, x, y, h, "Helvetica-Bold", 8.5)
    c.line(50, y - 5, 545, y - 5)
    months = ["April-30th (5% Rebate)", "May-31st", "June-30th", "July-31st", "Aug-31st", "Sep-30th", "Oct-31st", "Nov-30th", "Dec-31st", "Jan-31st", "Feb-28th", "Mar-31st"]
    arrears, cur = 3120, 3120
    for i, m in enumerate(months):
        ai = 420 + 60 * i
        ci = 0 if i < 3 else 30 * (i - 2)
        cur_due = cur - 156 if i == 0 else cur
        total = arrears + ai + cur_due + ci
        y -= 16
        for (x, _), v in zip(cols, [m, str(arrears), str(ai), str(cur_due), str(ci), str(total)]): text(c, x, y, v, "Helvetica", 9)
    y -= 30
    notes = ["1. Property Tax shall be paid by 30th June for first half year and 31st December for second half year to avoid penal interest.",
             "2. If payment of Property tax for the year 2026-27 is already made, please ignore this bill.",
             "3. Interest of 2% p.m. is chargeable on 1st half-year from 01-07-2026 and on 2nd half-year from 01-01-2027.",
             "4. On arrears, 2% simple interest will be charged for every month of default, till arrears are paid."]
    for n in notes:
        text(c, 50, y, n, "Helvetica", 7.5); y -= 12
    text(c, W - 50, y - 20, "Assessing Authority", "Helvetica-Bold", 9, right=True)
    c.save()


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    if sys.argv[1:]:
        for name in sys.argv[1:]: globals()[name]()
        sys.exit(0)
    invoice(); r, o, d, w = wallet_statement(); bank_statement(); lease(); deck(); letter_doc(); brochure(); offer_letter(); statute()
    phone_datasheet(); fridge_comparison(); fan_brochure(); scanned_receipt()
    resume_brackets(); invoice_parties(); property_tax_bill()
    print("wallet rows", len(r), "opening", o, "deposits", round(d, 2), "withdrawals", round(w, 2), "closing", r[-1]["bal"])

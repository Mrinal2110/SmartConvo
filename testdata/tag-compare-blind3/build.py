"""Third blind set (all made up): wedding halls, broadband offers, electricity bills, two CVs. Usage: python3 build.py <output folder>"""
import sys, os
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import getSampleStyleSheet
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, Table, TableStyle
from docx import Document
out = sys.argv[1]; S = getSampleStyleSheet(); P = lambda t, s='BodyText': Paragraph(t, S[s])
def pdf(name, flow): SimpleDocTemplate(os.path.join(out, name), pagesize=A4, invariant=1).build(flow)
def hall(name, h, seats, rent, adv, park, food, cancel):
    pdf(name, [P(h, 'Title'), P('Hall booking terms', 'Heading2'), P(f'The hall seats {seats} guests.'), P(f'The hire charge is Rs {rent} for one day.'), P(f'An advance of Rs {adv} confirms the booking.'),
        P(f'There is parking for {park} cars.'), P(food), P(f'If you cancel {cancel} before the event, the advance is returned.')])
hall('Lotus-Hall.pdf', 'Lotus Banquet Hall', '400', '1,20,000', '30,000', '80', 'Outside caterers are not allowed.', '30 days')
hall('Garden-Hall.pdf', 'Garden Court', '650', '1,75,000', '50,000', '150', 'You may bring your own caterer.', '45 days')
def net(name, co, plan, speed, price, setup, lock):
    d = Document(); d.add_heading(f'{co} home broadband', 0); t = d.add_table(rows=0, cols=2)
    for a, b in [('Plan', plan), ('Speed', speed), ('Monthly price', price), ('Installation charge', setup), ('Minimum stay', lock)]: r = t.add_row().cells; r[0].text = a; r[1].text = b
    d.add_paragraph('Prices include tax. The router stays the property of the company.'); d.save(os.path.join(out, name))
net('Fibrely.docx', 'Fibrely', 'Swift 200', '200 Mbps', 'Rs 799', 'Rs 500', '6 months'); net('Netnest.docx', 'Netnest', 'Max 300', '300 Mbps', 'Rs 999', 'Rs 0', '12 months')
def power(name, month, units, charge, fixed, due):
    t = Table([['Item', 'Amount (Rs)'], ['Energy charge', f'{charge:,}'], ['Fixed charge', f'{fixed:,}'], ['Total payable', f'{charge+fixed:,}']], colWidths=[220, 110]); t.setStyle(TableStyle([('GRID', (0, 0), (-1, -1), 0.5, 'black')]))
    pdf(name, [P('City Power Supply', 'Title'), P(f'Electricity bill for {month}', 'Heading2'), P('Consumer number: 5504 2291'), P(f'Units used: {units}'), P(f'Pay by: {due}'), Spacer(1, 6), t])
power('Power-June.pdf', 'June 2026', 312, 2184, 150, '18 July 2026'); power('Power-July.pdf', 'July 2026', 268, 1876, 150, '17 August 2026')
def cv(name, who, city, job, yrs, degree, skills):
    open(os.path.join(out, name), 'w').write(f'''{who.upper()}
{city}

SUMMARY
{job} with {yrs} years of experience.

EDUCATION
{degree}

SKILLS
{skills}
''')
cv('CV-Neel.txt', 'Neel Chawla', 'Surat', 'Accountant', '6', 'B.Com, Gujarat University, 2018', 'Tally, GST returns, payroll'); cv('CV-Pia.txt', 'Pia Thomas', 'Kochi', 'Accountant', '9', 'M.Com, Kerala University, 2015', 'Tally, audits, Excel')

"""Held-out files (all made up) in other layouts than testdata/tag-compare. Usage: python3 build.py <output folder>"""
import sys, os
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import getSampleStyleSheet
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, Table, TableStyle
from docx import Document
out = sys.argv[1]; S = getSampleStyleSheet()
def pdf(name, flow): SimpleDocTemplate(os.path.join(out, name), pagesize=A4, invariant=1).build(flow)
P = lambda t, s='BodyText': Paragraph(t, S[s])

def lease(name, d, owner, tenant, place, rent, dep, term, notice, lock):
    pdf(name, [P('DEED OF LEASE', 'Title'), P(f'THIS LEASE DEED is executed at Pune on {d} BETWEEN'), Spacer(1, 6),
      P(f'Mr. {owner}, aged 52 years, residing at Model Colony, Pune, hereinafter called the LESSOR, and Ms. {tenant}, aged 29 years, hereinafter called the LESSEE.'), Spacer(1, 6),
      P(f'1. The Lessor agrees to let out {place} to the Lessee for a period of {term}.'),
      P(f'2. The Lessee shall pay a rent of Rs. {rent}/- per month in advance.'),
      P(f'3. The Lessee has deposited a sum of Rs. {dep}/- as interest free security deposit, refundable on vacating.'),
      P(f'4. The lease may be terminated by either party with {notice} notice in writing.'),
      P(f'5. The lock-in period shall be {lock}.')])
lease('scan_0012.pdf', '3rd March 2026', 'Vikram Joshi', 'Tara Bose', 'Shop No. 7, Aundh Plaza', '45,000', '3,00,000', '36 months commencing from 1st April 2026', '3 (three) months', '12 months')
lease('scan_0044.pdf', '9th May 2026', 'Nilesh Patil', 'Tara Bose', 'Shop No. 2, Baner Square', '52,000', '2,60,000', '24 months commencing from 1st June 2026', '2 (two) months', '6 months')

def invoice(name, no, date, seller, buyer, items, due):
    total = sum(q * r for _, q, r in items)
    rows = [['Description', 'Qty', 'Rate', 'Amount']] + [[n, str(q), f'{r:,}.00', f'{q*r:,}.00'] for n, q, r in items] + [['Total', '', '', f'Rs {total:,}.00']]
    t = Table(rows, colWidths=[220, 50, 90, 110]); t.setStyle(TableStyle([('GRID', (0, 0), (-1, -1), 0.5, 'black')]))
    pdf(name, [P('TAX INVOICE', 'Title'), P(seller, 'Heading3'), P(f'Invoice No: {no}'), P(f'Invoice Date: {date}'), P(f'Due Date: {due}'), P(f'Bill To: {buyer}'), Spacer(1, 10), t])
invoice('Invoice-March.pdf', 'KT-310', '4 March 2026', 'Kaveri Traders', 'Orchid Stores', [('Rice bags', 20, 1200), ('Oil tins', 5, 1800)], '18 March 2026')
invoice('Invoice-April.pdf', 'KT-355', '6 April 2026', 'Kaveri Traders', 'Orchid Stores', [('Rice bags', 25, 1250), ('Sugar sacks', 4, 2100)], '20 April 2026')

def policy(name, company, wfh, sick, leave, exp):
    d = Document(); d.add_heading(f'{company} Employee Handbook', 0)
    d.add_heading('Working from home', 1); d.add_paragraph(f'Employees may work from home up to {wfh} days a week with their manager\'s approval.')
    d.add_heading('Sick leave', 1); d.add_paragraph(f'Each employee is entitled to {sick} days of paid sick leave a year. A doctor\'s note is needed after two days.')
    d.add_heading('Parental leave', 1); d.add_paragraph(f'New parents receive {leave} weeks of paid leave.')
    d.add_heading('Expenses', 1); d.add_paragraph(exp)
    d.save(os.path.join(out, name))
policy('Handbook-Alder.docx', 'Alder', 'three', 10, 16, 'Travel claims must be filed within 30 days of the trip.')
policy('Handbook-Birch.docx', 'Birch', 'two', 14, 12, 'Claims for travel are accepted for 45 days after the trip.')

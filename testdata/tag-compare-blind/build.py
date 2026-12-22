"""Blind files (all made up): policies, quotations, payslips and two house agreements. Usage: python3 build.py <output folder>"""
import sys, os
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import getSampleStyleSheet
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, Table, TableStyle
from docx import Document
out = sys.argv[1]; S = getSampleStyleSheet()
P = lambda t, s='BodyText': Paragraph(t, S[s])
def pdf(name, flow): SimpleDocTemplate(os.path.join(out, name), pagesize=A4, invariant=1).build(flow)
def grid(rows, widths):
    t = Table(rows, colWidths=widths); t.setStyle(TableStyle([('GRID', (0, 0), (-1, -1), 0.5, 'black'), ('FONTNAME', (0, 0), (-1, 0), 'Helvetica-Bold')])); return t

def plan(name, title, sum_, prem, wait, room, age, net):
    d = Document(); d.add_heading(title, 0)
    d.add_heading('What you get', 1)
    d.add_paragraph(f'The sum insured is Rs {sum_} for the whole family.'); d.add_paragraph(f'The yearly premium is Rs {prem}, including tax.')
    d.add_heading('Waiting period', 1); d.add_paragraph(f'Existing illnesses are covered after a waiting period of {wait}.')
    d.add_heading('Hospital room', 1); d.add_paragraph(room)
    d.add_heading('Joining', 1); d.add_paragraph(f'A person can join up to the age of {age} years.')
    d.add_heading('Hospitals', 1); d.add_paragraph(f'Cashless treatment is available in {net} hospitals.')
    d.save(os.path.join(out, name))
plan('Shield-Plan.docx', 'Shield Family Health Plan', '10,00,000', '24,500', '36 months', 'A single private room is paid for in full.', 60, '7,500')
plan('Carefirst-Plan.docx', 'Carefirst Family Health Plan', '15,00,000', '31,200', '24 months', 'Room charges are paid up to Rs 8,000 a day.', 65, '9,200')

def quote(name, firm, no, items, deliver, warranty, valid):
    total = sum(q * r for _, q, r in items)
    pdf(name, [P('QUOTATION', 'Title'), P(firm, 'Heading2'), P(f'Quotation No: {no}'), P('Prepared for: Maple Clinic'), Spacer(1, 8),
        grid([['Item', 'Quantity', 'Unit price', 'Amount']] + [[n, str(q), f'{r:,}', f'{q*r:,}'] for n, q, r in items] + [['Total', '', '', f'{total:,}']], [200, 70, 90, 100]), Spacer(1, 8),
        P(f'Delivery: within {deliver} of the order.'), P(f'Warranty: {warranty} on all items.'), P(f'This quotation is valid for {valid}.')])
quote('Quote-Bansal.pdf', 'Bansal Furniture', 'BF-118', [('Waiting chair', 12, 2400), ('Reception desk', 1, 18500)], '10 days', '1 year', '30 days')
quote('Quote-Deccan.pdf', 'Deccan Interiors', 'DI-2207', [('Waiting chair', 12, 2150), ('Reception desk', 1, 21000)], '21 days', '2 years', '15 days')
quote('Quote-Vertex.pdf', 'Vertex Office Works', 'VX-91', [('Waiting chair', 12, 2650), ('Reception desk', 1, 16800)], '7 days', '3 years', '45 days')

def slip(name, month, basic, hra, pf, tax):
    gross = basic + hra; ded = pf + tax
    pdf(name, [P('Lotus Software Services', 'Title'), P(f'Payslip for {month}', 'Heading2'), P('Employee Name: Nisha Pillai'), P('Employee ID: LS-0442'), Spacer(1, 8),
        grid([['Earnings', 'Amount', 'Deductions', 'Amount'], ['Basic', f'{basic:,}', 'Provident fund', f'{pf:,}'], ['House rent allowance', f'{hra:,}', 'Income tax', f'{tax:,}'], ['Gross pay', f'{gross:,}', 'Total deductions', f'{ded:,}']], [150, 80, 150, 80]),
        Spacer(1, 8), P(f'Net pay: Rs {gross - ded:,}')])
slip('Payslip-Aug.pdf', 'August 2026', 42000, 16800, 5040, 3100)
slip('Payslip-Sep.pdf', 'September 2026', 45000, 18000, 5400, 3900)

def house(name, owner, tenant, addr, rent, dep, notice, term, pets):
    open(os.path.join(out, name), 'w').write(f'''HOUSE RENT AGREEMENT

This agreement is between {owner} (Landlord) and {tenant} (Tenant) for the house at {addr}.

The rent is Rs {rent} every month and must reach the landlord by the 7th.
A refundable deposit of Rs {dep} has been paid by the tenant.
This agreement runs for {term}.
Either side can end the agreement with {notice} notice.
{pets}
''')
house('House-A.txt', 'Farida Khan', 'Dev Menon', '14 Lake Road, Mysuru', '19,000', '95,000', "one month's", '11 months from 1 May 2026', 'Pets are not allowed.')
house('House-B.txt', 'George Mathew', 'Dev Menon', '3 Hill View, Coorg', '16,500', '66,000', "three months'", '24 months from 1 July 2026', 'One small pet is allowed.')

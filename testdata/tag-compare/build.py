"""Makes the made-up files of this set (names, places and amounts are invented). Usage: python3 build.py <output folder>"""
import sys, os
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import getSampleStyleSheet
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, PageBreak

out = sys.argv[1]
S = getSampleStyleSheet()

def pdf(name, title, parts):
    flow = [Paragraph(title, S['Title']), Spacer(1, 10)]
    for p in parts:
        if p == '---': flow.append(PageBreak()); continue
        style = S['Heading2'] if p.startswith('#') else S['BodyText']
        flow += [Paragraph(p.lstrip('# '), style), Spacer(1, 6)]
    SimpleDocTemplate(os.path.join(out, name), pagesize=A4, title=title, invariant=1).build(flow)

def rent(name, date, owner, tenant, flat, amount, deposit, months, start, end, notice, late, pets, maint):
    pdf(name, 'RENTAL AGREEMENT', [
        f'This rental agreement is made on {date} between {owner} (the owner) and {tenant} (the tenant).',
        f'The property let out is {flat}.',
        '# 1. Rent and deposit',
        f'The monthly rent is Rs {amount}, payable on or before the 5th of each month.',
        f'The tenant has paid a refundable security deposit of Rs {deposit}.',
        maint, late,
        '# 2. Term',
        f'The agreement is for {months} months, from {start} to {end}.',
        '---',
        '# 3. Ending the agreement',
        f'Either side may end this agreement by giving {notice} written notice.',
        '# 4. Use of the property',
        pets,
        'The tenant shall not sublet the property without the written consent of the owner.',
        f'Signed by {owner} and {tenant}.',
    ])

rent('Rent-Indiranagar.pdf', '1 April 2026', 'Leela Menon', 'Rohan Iyer', 'Flat 3B, Palm Grove, Indiranagar, Bengaluru 560038',
     '28,000', '1,50,000', 11, '1 April 2026', '28 February 2027', "two months'", 'A late fee of Rs 500 applies if the rent is paid after the 10th.',
     'Pets are not allowed in the property.', 'Maintenance of Rs 2,500 a month is paid by the tenant.')
rent('Rent-Whitefield.pdf', '15 June 2026', 'Farah Qureshi', 'Rohan Iyer', 'Flat 1204, Lake Towers, Whitefield, Bengaluru 560066',
     '34,500', '2,00,000', 24, '15 June 2026', '14 June 2028', "one month's", 'Interest of 2% a month is charged on rent paid late.',
     'One small pet is allowed with the consent of the owner.', 'Maintenance is included in the rent.')

def offer(name, company, role, salary, leave, probation, notice, join):
    open(os.path.join(out, name), 'w').write(f"""OFFER LETTER
{company}

Dear Kavya Nair,

We are pleased to offer you the position of {role}.

Annual salary: Rs {salary}
Joining date: {join}
Annual leave: {leave} days
Probation period: {probation} months

After probation, either side may end the employment with {notice} days of notice.
""")
offer('Offer-Zenith.txt', 'Zenith Analytics', 'Data Analyst', '9,60,000', 18, 6, 60, '4 January 2027')
offer('Offer-Harbour.txt', 'Harbour Labs', 'Senior Analyst', '11,40,000', 24, 3, 90, '18 January 2027')
offer('Offer-Quill.txt', 'Quill Systems', 'Data Analyst', '8,75,000', 21, 6, 30, '11 January 2027')

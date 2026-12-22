"""Second blind set (all made up): school circulars, loan letters, gym contracts and three phone data sheets. Usage: python3 build.py <output folder>"""
import sys, os
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import getSampleStyleSheet
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, Table, TableStyle
from docx import Document
out = sys.argv[1]; S = getSampleStyleSheet(); P = lambda t, s='BodyText': Paragraph(t, S[s])
def pdf(name, flow): SimpleDocTemplate(os.path.join(out, name), pagesize=A4, invariant=1).build(flow)

def school(name, sch, cls, fee, bus, last, uniform, hours):
    d = Document(); d.add_heading(f'{sch} - Admission circular', 0)
    d.add_paragraph(f'Admissions to {cls} are open for the year 2027-28.')
    d.add_heading('Fees', 1); d.add_paragraph(f'The tuition fee is Rs {fee} a year, paid in three parts.'); d.add_paragraph(f'The school bus costs Rs {bus} a month.')
    d.add_heading('Dates', 1); d.add_paragraph(f'The last date to apply is {last}.')
    d.add_heading('School hours', 1); d.add_paragraph(f'Classes run from {hours}.')
    d.add_heading('Uniform', 1); d.add_paragraph(uniform); d.save(os.path.join(out, name))
school('Sunrise-School.docx', 'Sunrise Public School', 'Class 1', '84,000', '2,200', '15 January 2027', 'The uniform is a white shirt with navy trousers or skirt.', '8:00 am to 2:30 pm')
school('Riverbank-School.docx', 'Riverbank Academy', 'Class 1', '96,500', '1,800', '31 January 2027', 'Children may wear any plain clothes on Fridays.', '8:45 am to 3:15 pm')

def loan(name, bank, person, amount, rate, months, emi, fee):
    pdf(name, [P(bank, 'Title'), P('Loan sanction letter', 'Heading2'), P(f'Dear {person},'), Spacer(1, 6), P(f'We are happy to offer you a personal loan of Rs {amount}.'),
        P(f'Interest will be charged at {rate}% a year. The loan is to be repaid in {months} monthly instalments of Rs {emi} each.'),
        P(f'A processing fee of Rs {fee} will be taken from the loan amount.'), P('Paying the loan off early is ' + ('free after 12 instalments.' if fee == '4,999' else 'charged at 3% of what is left.')), Spacer(1, 10), P('Yours sincerely,'), P('Branch Manager')])
loan('Loan-Northfield.pdf', 'Northfield Bank', 'Gopal Reddy', '5,00,000', '11.5', '48', '13,045', '4,999')
loan('Loan-Eastgate.pdf', 'Eastgate Finance', 'Gopal Reddy', '5,00,000', '12.75', '36', '16,786', '2,500')

def sheet(name, phone, rows):
    t = Table([['Feature', 'Details']] + rows, colWidths=[150, 260]); t.setStyle(TableStyle([('GRID', (0, 0), (-1, -1), 0.5, 'black')]))
    pdf(name, [P(phone, 'Title'), Spacer(1, 8), t])
sheet('Aero-5.pdf', 'Aero 5', [['Battery', '5,000 mAh'], ['Weight', '189 g'], ['Screen size', '6.5 inches'], ['Storage', '128 GB'], ['Price', 'Rs 18,999'], ['Warranty', '1 year']])
sheet('Bolt-X.pdf', 'Bolt X', [['Battery', '5,500 mAh'], ['Weight', '204 g'], ['Screen size', '6.7 inches'], ['Storage', '256 GB'], ['Price', 'Rs 22,499'], ['Warranty', '2 years']])
sheet('Cedar-Mini.pdf', 'Cedar Mini', [['Battery', '4,200 mAh'], ['Weight', '162 g'], ['Screen size', '6.1 inches'], ['Storage', '128 GB'], ['Price', 'Rs 20,990'], ['Warranty', '1 year']])

def gym(name, g, fee, term, freeze, cancel):
    open(os.path.join(out, name), 'w').write(f'''{g} membership contract

Member: Latha Kumar
Monthly fee: Rs {fee}
Contract length: {term}

You can freeze your membership for up to {freeze} a year.
To cancel, write to us {cancel} before the next payment.
''')
gym('Gym-Ironworks.txt', 'Ironworks Gym', '1,499', '12 months', '30 days', '15 days'); gym('Gym-Pulse.txt', 'Pulse Fitness', '1,899', '6 months', '60 days', '7 days')

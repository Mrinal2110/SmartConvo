"""PDFs with typed text and pictures that hold words (all made up). Usage: python3 build.py <output folder>"""
import io, os, sys, random
from PIL import Image, ImageDraw, ImageFont, ImageFilter
from reportlab.lib.pagesizes import A4
from reportlab.lib.utils import ImageReader
from reportlab.pdfgen import canvas
out = sys.argv[1]; W, H = A4; random.seed(7)
def font(s, bold=False): return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans' + ('-Bold' if bold else '') + '.ttf', s)
def poster(w, h, rows, bg='white', fg='black'):
    im = Image.new('RGB', (w, h), bg); d = ImageDraw.Draw(im)
    for x, y, s, bold, t in rows: d.text((x, y), t, font=font(s, bold), fill=fg)
    b = io.BytesIO(); im.save(b, 'JPEG', quality=82); b.seek(0); return ImageReader(b)
def photo(w, h):
    im = Image.effect_noise((w // 8, h // 8), 90).resize((w, h)).filter(ImageFilter.GaussianBlur(6)).convert('RGB')
    b = io.BytesIO(); im.save(b, 'JPEG', quality=70); b.seek(0); return ImageReader(b)
def text(c, y, lines, size=11):
    c.setFont('Helvetica', size)
    for l in lines: c.drawString(60, y, l); y -= size * 1.45
    return y

# 1. A typed notice with a poster in the middle.
c = canvas.Canvas(os.path.join(out, 'Water-Notice.pdf'), A4, invariant=1)
c.setFont('Helvetica-Bold', 18); c.drawString(60, H - 80, 'Water supply notice')
text(c, H - 115, ['Residents of Palm Court are asked to store water for the days below.', 'The tank will be cleaned by Clearwell Services.'])
c.drawImage(poster(1000, 460, [(40, 30, 46, True, 'NO WATER SUPPLY'), (40, 120, 34, False, 'From 14 May to 16 May 2026'), (40, 190, 34, False, 'Helpline: 1800 555 0142'), (40, 260, 34, False, 'Tanker timing: 7 am to 9 am'), (40, 330, 34, False, 'Contact person: Suresh Naik')], '#e8f1fb', '#10243a'), 60, H - 420, 420, 193)
text(c, H - 450, ['Please close all taps before leaving home.', 'The next cleaning is planned for November 2026.'])
c.showPage(); c.save()

# 2. A brochure: the same logo on every page, a photo without words, and a price list that is a picture.
logo = poster(420, 110, [(14, 24, 48, True, 'GREENLEAF')], '#1d5b3a', 'white')
price = poster(1100, 520, [(40, 30, 40, True, 'Plan'), (460, 30, 40, True, 'Classes'), (800, 30, 40, True, 'Price')] + [(x, 120 + i * 90, 36, False, t) for i, r in enumerate([('Starter', '8', 'Rs 1,500'), ('Regular', '16', 'Rs 2,700'), ('Family', '24', 'Rs 3,900')]) for x, t in zip((40, 460, 800), r)])
c = canvas.Canvas(os.path.join(out, 'Yoga-Brochure.pdf'), A4, invariant=1)
pages = [['Greenleaf Yoga Studio', 'Morning and evening classes for every age.', 'Our teachers have more than ten years of practice.'], ['Plans', 'Choose the plan that suits you. All plans run for one month.'], ['Visit us', 'We are open on all days except Monday.', 'Bring your own mat, or rent one for Rs 50.']]
for i, p in enumerate(pages):
    c.drawImage(logo, W - 170, H - 70, 110, 29)
    c.setFont('Helvetica-Bold', 17); c.drawString(60, H - 110, p[0]); text(c, H - 140, p[1:])
    if i == 0: c.drawImage(photo(900, 600), 60, H - 480, 420, 280)
    if i == 1: c.drawImage(price, 60, H - 400, 420, 199)
    c.showPage()
c.save()

# 3. A scan that is searchable already: a full-page picture with invisible text over it.
rows = ['MEMBERSHIP RECEIPT', 'Receipt number: MR-5521', 'Received from: Tina Rao', 'Amount: Rs 4,250', 'Paid on: 3 June 2026', 'Payment by: UPI']
c = canvas.Canvas(os.path.join(out, 'Receipt-Searchable.pdf'), A4, invariant=1)
c.drawImage(poster(1240, 1754, [(130, 160 + i * 90, 38, i == 0, r) for i, r in enumerate(rows)]), 0, 0, W, H)
t = c.beginText(); t.setTextRenderMode(3); t.setFont('Helvetica', 17)
for i, r in enumerate(rows): t.setTextOrigin(130 * W / 1240, H - (160 + i * 90 + 36) * H / 1754); t.textOut(r)
c.drawText(t); c.showPage(); c.save()

# 4. A report: a typed heading and caption printed over and beside a screenshot, cut into two strips as scanners do.
shot = Image.new('RGB', (1000, 500), '#ffffff'); d = ImageDraw.Draw(shot)
for y, s, b, tx in [(40, 40, True, 'Order status'), (130, 32, False, 'Order ID: HX-70418'), (200, 32, False, 'Courier: Swift Parcel'), (290, 32, False, 'Tracking code: SP99213X'), (360, 32, False, 'Expected on: 22 July 2026')]: d.text((40, y), tx, font=font(s, b), fill='#222222')
c = canvas.Canvas(os.path.join(out, 'Complaint-Letter.pdf'), A4, invariant=1)
c.setFont('Helvetica-Bold', 16); c.drawString(60, H - 80, 'Complaint about a late parcel')
text(c, H - 110, ['Dear Sir or Madam,', 'My parcel has not come. The seller is Oakridge Books and I paid Rs 1,340.', 'The picture below shows what the app says.'])
for k in range(2):
    b = io.BytesIO(); shot.crop((0, k * 250, 1000, k * 250 + 250)).save(b, 'PNG'); b.seek(0)
    c.drawImage(ImageReader(b), 60, H - 290 - k * 105, 420, 105)
text(c, H - 430, ['Please send the parcel or return my money within 7 days.', 'Yours faithfully,', 'Anil Deshpande'])
c.showPage(); c.save()

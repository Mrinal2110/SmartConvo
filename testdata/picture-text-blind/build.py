"""Blind set for words in pictures (all made up). Usage: python3 build.py <output folder>"""
import io, os, sys
from PIL import Image, ImageDraw, ImageFont
from reportlab.lib.pagesizes import A4, landscape
from reportlab.lib.utils import ImageReader
from reportlab.pdfgen import canvas
out = sys.argv[1]; W, H = A4
def font(s, bold=False): return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans' + ('-Bold' if bold else '') + '.ttf', s)
def pic(w, h, rows, bg='white', fg='black', turn=0):
    im = Image.new('RGB', (w, h), bg); d = ImageDraw.Draw(im)
    for x, y, s, bold, t in rows: d.text((x, y), t, font=font(s, bold), fill=fg)
    if turn: im = im.rotate(turn, expand=True)
    b = io.BytesIO(); im.save(b, 'PNG'); b.seek(0); return ImageReader(b)
def text(c, x, y, lines, size=11):
    c.setFont('Helvetica', size)
    for l in lines: c.drawString(x, y, l); y -= size * 1.45

# 1. A slide: a full-page background picture that holds words, with typed text on top of it.
c = canvas.Canvas(os.path.join(out, 'Trek-Slide.pdf'), landscape(A4), invariant=1); LW, LH = landscape(A4)
c.drawImage(pic(1684, 1190, [(80, 860, 40, True, 'Base camp: Lohajung'), (80, 930, 40, False, 'Trek leader: Kiran Bisht'), (80, 1000, 40, False, 'Highest point: 3,850 m')], '#dfe9e2', '#1b2f22'), 0, 0, LW, LH)
c.setFont('Helvetica-Bold', 30); c.drawString(50, LH - 80, 'Brahmatal winter trek'); text(c, 50, LH - 130, ['Six days in the snow, for walkers with some experience.', 'The cost is Rs 9,800 for each person, with food and tents.'], 16)
c.showPage(); c.save()

# 2. A page turned on its side, with a picture beside typed text.
c = canvas.Canvas(os.path.join(out, 'Lab-Visit.pdf'), A4, invariant=1); c.setPageRotation(90)
c.translate(W, 0); c.rotate(90)
c.setFont('Helvetica-Bold', 16); c.drawString(50, W - 60, 'Visit to the soil laboratory'); text(c, 50, W - 90, ['Samples were collected on 9 October 2026.', 'The visit was led by Dr Meena Kurup.'])
c.drawImage(pic(900, 400, [(30, 30, 36, True, 'Sample results'), (30, 110, 32, False, 'Soil pH: 6.8'), (30, 180, 32, False, 'Moisture: 21%'), (30, 250, 32, False, 'Sample code: SL-4471')]), 380, W - 330, 360, 160)
c.showPage(); c.save()

# 3. A bill pasted as a picture into a typed cover note; a sign with very few letters; a small icon.
c = canvas.Canvas(os.path.join(out, 'Repair-Claim.pdf'), A4, invariant=1)
c.setFont('Helvetica-Bold', 16); c.drawString(60, H - 80, 'Claim for a washing machine repair'); text(c, 60, H - 110, ['Claim reference: CL-2093', 'Please pay back the bill copied below. The machine was bought in March 2025.'])
cols = (30, 560, 800); items = [('Drum belt', '1', 'Rs 850'), ('Water pump', '1', 'Rs 1,450'), ('Labour', '2', 'Rs 1,200')]
c.drawImage(pic(1100, 640, [(30, 20, 38, True, 'Speedy Appliance Care'), (30, 80, 30, False, 'Bill number: SAC-778')] + [(x, 160, 32, True, t) for x, t in zip(cols, ('Part', 'Qty', 'Amount'))] + [(x, 230 + i * 70, 30, False, t) for i, r in enumerate(items) for x, t in zip(cols, r)] + [(30, 450, 32, True, 'Total'), (800, 450, 32, True, 'Rs 3,500')]), 60, H - 420, 440, 256)
c.drawImage(pic(400, 120, [(20, 30, 52, True, 'URGENT')], '#b3261e', 'white'), 60, H - 500, 160, 48); c.drawImage(pic(60, 60, [(10, 5, 40, True, 'i')]), 300, H - 480, 12, 12)
text(c, 60, H - 540, ['Signed: Farhan Sheikh'])
c.showPage(); c.save()

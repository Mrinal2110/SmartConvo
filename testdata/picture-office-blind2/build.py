"""Second blind set for pictures inside Word and PowerPoint files (all made up). Usage: python3 build.py <output folder>"""
import os, sys, zipfile
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'picture-office'))
from docx import Document
from docx.shared import Inches
from pptx import Presentation
from pptx.util import Inches as I
from pics import pic, grid
out = sys.argv[1]
# 1. A report with a numbered heading, two pictures side by side in one paragraph, and a screenshot of a table.
d = Document(); d.add_heading('Library monthly report', 0); d.add_paragraph('Prepared by: Nisha Verghese'); d.add_heading('1. Visitors', 1)
d.add_paragraph('The number of visitors rose this month.')
r = d.add_paragraph().add_run(); r.add_picture(pic(600, 240, [(20, 30, 34, True, 'October'), (20, 110, 32, False, 'Visitors in October: 1,204')]), width=Inches(2.9)); r.add_picture(pic(600, 240, [(20, 30, 34, True, 'November'), (20, 110, 32, False, 'Visitors in November: 1,388')]), width=Inches(2.9))
d.add_heading('2. New books', 1)
d.add_picture(pic(1100, 330, grid((30, 560, 900), [('Title', 'Author', 'Copies'), ('River of Salt', 'Jaya Nair', '4'), ('The Clock Maker', 'Tom Ellery', '2'), ('Quiet Hills', 'Rehan Baig', '6')])), width=Inches(6))
d.add_heading('3. Repairs', 1); d.add_paragraph('The roof was repaired on 21 November 2026.'); d.save(os.path.join(out, 'Library-Report.docx'))
# 2. A letter whose only details are in a scanned-looking stamp and an address card.
d = Document(); d.add_paragraph('Dear parents,'); d.add_paragraph('The school trip is planned for next month. Please see the card for the details.')
d.add_picture(pic(1000, 380, [(30, 30, 36, True, 'Trip card'), (30, 100, 32, False, 'Place: Marble Caves'), (30, 160, 32, False, 'Bus leaves at: 7:15 am'), (30, 220, 32, False, 'Cost per child: Rs 650'), (30, 280, 32, False, 'Contact: Mrs Pinto, 98450 11223')], '#eef5ff', '#102a5c', kind='JPEG'), width=Inches(5))
d.add_paragraph('Yours sincerely,'); d.add_paragraph('Anil Kamath, Principal'); d.save(os.path.join(out, 'Trip-Letter.docx'))
# 3. Slides: text and a picture beside it, a picture upside down in the file and turned back, the same logo on each slide.
p = Presentation(); logo = lambda s: s.shapes.add_picture(pic(400, 120, [(20, 30, 48, True, 'NOVACYCLE')], '#113322', 'white'), I(8), I(0.1), width=I(1.8))
s = p.slides.add_slide(p.slide_layouts[1]); s.shapes.title.text = 'New electric cycle'; s.placeholders[1].text = 'Launch date: 9 February 2027\nMade in Pune'; logo(s)
s.shapes.add_picture(pic(900, 330, [(20, 30, 34, True, 'Specifications'), (20, 100, 32, False, 'Range: 70 km'), (20, 160, 32, False, 'Weight: 19 kg'), (20, 220, 32, False, 'Charging time: 4 hours')]), I(4), I(4), width=I(5.5))
s = p.slides.add_slide(p.slide_layouts[5]); s.shapes.title.text = 'Offer'; logo(s)
q = s.shapes.add_picture(pic(900, 280, [(20, 30, 34, True, 'Launch offer'), (20, 100, 32, False, 'Launch price: Rs 42,500'), (20, 160, 32, False, 'Free gift: Helmet')], turn=180), I(1), I(2.5), width=I(6)); q.rotation = 180
p.save(os.path.join(out, 'Cycle-Launch.pptx'))

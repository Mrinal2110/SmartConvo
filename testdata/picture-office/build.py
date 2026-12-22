"""Pictures with words inside Word and PowerPoint files (all made up). Usage: python3 build.py <output folder>"""
import os, sys
from docx import Document
from docx.shared import Inches
from pptx import Presentation
from pptx.util import Inches as I
from pics import pic, grid
out = sys.argv[1]
# 1. A Word notice: typed text, a poster as a picture, a price list as a picture, the same logo twice.
d = Document(); logo = lambda: pic(300, 100, [(10, 20, 48, True, 'KALAKAR')], '#224466', 'white')
d.add_picture(logo(), width=Inches(1.5)); d.add_heading('Pottery studio notice', 0); d.add_paragraph('The studio reopens on 12 January 2027 after repairs.')
d.add_heading('New classes', 1); d.add_paragraph('The poster below has the details of the weekend class.')
d.add_picture(pic(900, 420, [(30, 30, 44, True, 'Weekend wheel class'), (30, 120, 34, False, 'Teacher: Leela Bose'), (30, 190, 34, False, 'Class fee: Rs 1,800'), (30, 260, 34, False, 'Batch size: 8 people')], '#fff3d6'), width=Inches(5))
d.add_heading('Materials', 1); d.add_paragraph('Clay and glaze can be bought at the desk.')
d.add_picture(pic(900, 330, grid((30, 420, 640), [('Item', 'Size', 'Price'), ('Red clay', '5 kg', 'Rs 240'), ('White clay', '5 kg', 'Rs 310'), ('Clear glaze', '500 ml', 'Rs 450')])), width=Inches(5))
d.add_paragraph('Questions go to the front desk, open until 6 pm.'); d.add_picture(logo(), width=Inches(1.5))
d.save(os.path.join(out, 'Pottery-Notice.docx'))
# 2. A Word file that is nothing but a picture.
d = Document(); d.add_picture(pic(1000, 420, [(30, 30, 40, True, 'Parking pass'), (30, 110, 34, False, 'Pass number: PK-3318'), (30, 180, 34, False, 'Vehicle: KA 05 MN 4471'), (30, 250, 34, False, 'Valid until: 30 June 2027')]), width=Inches(5)); d.save(os.path.join(out, 'Parking-Pass.docx'))
# 3. Slides: a typed slide with a chart as a picture, a slide that is only a picture, a turned picture, a cropped picture.
p = Presentation(); blank = p.slide_layouts[6]
s = p.slides.add_slide(p.slide_layouts[5]); s.shapes.title.text = 'Tree planting drive'; t = s.shapes.add_textbox(I(0.6), I(1.5), I(8), I(1)); t.text_frame.text = 'Volunteers planted trees in three parks.'
s.shapes.add_picture(pic(900, 330, grid((30, 420, 640), [('Park', 'Trees', 'Volunteers'), ('Lakeside', '140', '35'), ('Hilltop', '95', '22'), ('Old Fort', '210', '48')])), I(0.6), I(3), width=I(6))
s = p.slides.add_slide(blank); s.shapes.add_picture(pic(1280, 720, [(80, 80, 60, True, 'Next drive'), (80, 220, 44, False, 'Meeting point: Gate 4'), (80, 310, 44, False, 'Coordinator: Arif Khan')], '#e4f2e4', kind='JPEG'), 0, 0, width=p.slide_width)
s = p.slides.add_slide(p.slide_layouts[5]); s.shapes.title.text = 'Budget'
q = s.shapes.add_picture(pic(800, 300, [(30, 30, 36, True, 'Approved budget'), (30, 110, 34, False, 'Saplings: Rs 36,000'), (30, 180, 34, False, 'Water tanker: Rs 7,500')], turn=90), I(3), I(1.5), height=I(5)); q.rotation = 90
q = s.shapes.add_picture(pic(800, 400, [(30, 40, 34, False, 'Sponsor: Greenleaf Trust'), (30, 300, 34, False, 'Old sponsor: Bluebird Foods')]), I(5), I(5.4), width=I(4)); q.crop_bottom = 0.5
p.save(os.path.join(out, 'Tree-Drive.pptx'))

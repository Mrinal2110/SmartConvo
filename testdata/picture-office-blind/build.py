"""Blind set for pictures inside Word and PowerPoint files (all made up). Usage: python3 build.py <output folder>"""
import copy, os, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'picture-office'))
from docx import Document
from docx.shared import Inches
from pptx import Presentation
from pptx.util import Inches as I, Pt
from pptx.dml.color import RGBColor
from pics import pic, grid
out = sys.argv[1]
# 1. A picture inside a table cell, a page break, and a bill as a picture on page 2.
d = Document(); d.add_heading('Travel claim', 0); d.add_paragraph('Employee: Hema Rao'); d.add_paragraph('Trip dates: 3 to 5 November 2026')
t = d.add_table(rows=2, cols=2); t.cell(0, 0).text = 'Ticket'; t.cell(0, 1).text = 'Notes'; t.cell(1, 1).text = 'Booked by the office'
t.cell(1, 0).paragraphs[0].add_run().add_picture(pic(700, 260, [(20, 20, 32, True, 'Train ticket'), (20, 90, 30, False, 'PNR: 4417702385'), (20, 160, 30, False, 'Coach: B2')]), width=Inches(2.8))
d.add_page_break(); d.add_heading('Hotel bill', 1); d.add_paragraph('The bill from the hotel is copied here.')
d.add_picture(pic(1000, 480, [(30, 20, 38, True, 'Hotel Meridian Park')] + grid((30, 700), [('Charge', 'Amount'), ('Room, 2 nights', 'Rs 6,400'), ('Breakfast', 'Rs 700'), ('Total', 'Rs 7,100')], y=110, step=75), kind='JPEG'), width=Inches(5.5))
d.add_paragraph('Approved by: Sunil Mathew'); d.save(os.path.join(out, 'Travel-Claim.docx'))
# 2. Slides: white words on a see-through picture over a dark slide, two pictures in a group, a photo without words, a small icon.
p = Presentation(); s = p.slides.add_slide(p.slide_layouts[5]); s.background.fill.solid(); s.background.fill.fore_color.rgb = RGBColor(20, 30, 60); s.shapes.title.text = 'Science fair'
s.shapes.add_picture(pic(900, 300, [(20, 30, 40, True, 'Hall: North Block'), (20, 130, 40, False, 'Chief guest: Dr Omar Farooqi')], (0, 0, 0, 0), 'white', mode='RGBA'), I(0.6), I(2.5), width=I(6))
s = p.slides.add_slide(p.slide_layouts[5]); s.shapes.title.text = 'Winners'; b = s.shapes.add_textbox(I(0.6), I(1.4), I(8), I(0.6)); b.text_frame.text = 'Results were announced on 14 December 2026.'
g = s.shapes.add_group_shape(); g.shapes.add_picture(pic(700, 220, [(20, 30, 34, True, 'First prize: Solar cooker'), (20, 110, 34, False, 'Team: Riya and Dev')]), I(0.6), I(2.4), width=I(4)); g.shapes.add_picture(pic(700, 220, [(20, 30, 34, True, 'Second prize: Rain alarm'), (20, 110, 34, False, 'Team: Joel and Asha')]), I(5), I(2.4), width=I(4))
s = p.slides.add_slide(p.slide_layouts[5]); s.shapes.title.text = 'Thank you'; b = s.shapes.add_textbox(I(0.6), I(1.4), I(8), I(0.6)); b.text_frame.text = 'Next fair: December 2027'
s.shapes.add_picture(pic(600, 400, [], '#88aa66'), I(1), I(2.5), width=I(4)); s.shapes.add_picture(pic(64, 64, [(16, 6, 44, True, 'i')]), I(8), I(6), width=I(0.15))
p.save(os.path.join(out, 'Science-Fair.pptx'))

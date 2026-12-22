"""Two meal plans and two repair bills (all made up), from misses another check found. Usage: python3 build.py <output folder>"""
import os, sys
from docx import Document
out = sys.argv[1]
def doc(name, title, lines):
    d = Document(); d.add_heading(title, 0)
    for l in lines: d.add_paragraph(l)
    d.save(os.path.join(out, name))
doc('Annapurna-Meals.docx', 'Annapurna Meal Plan', ['Monthly price: Rs 3,200', 'Security deposit: Rs 500', 'Delivery days: Monday to Saturday', 'Meals per day: 2', 'You can pause the plan by calling one day before.'])
doc('Tiffin-Tree.docx', 'Tiffin Tree Meal Plan', ['Monthly price: Rs 3,900', 'Security deposit: Rs 1,000', 'Delivery days: every day', 'Meals per day: 3', 'You can pause the plan in the app.'])
doc('Repair-March.docx', 'Quick Fix Garage: repair bill', ['Owner: Imran Sheikh', 'Vehicle: Hatchback', 'Received on: 4 March 2026', 'Brake pads: Rs 1,800', 'Labour: Rs 600', 'Total: Rs 2,400'])
doc('Repair-August.docx', 'City Motors: repair bill', ['Owner: Imran Sheikh', 'Vehicle: Hatchback', 'Received on: 19 August 2026', 'Battery: Rs 4,100', 'Labour: Rs 450', 'Total: Rs 4,550'])

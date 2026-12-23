"""Makes deck.pptx, the slides the app's tests draw: pip install python-pptx pillow, then python build.py here."""
from pptx import Presentation
from pptx.util import Inches as I, Pt
from pptx.dml.color import RGBColor as C
from pptx.enum.shapes import MSO_SHAPE as S, MSO_CONNECTOR as K
from pptx.enum.text import PP_ALIGN as A, MSO_ANCHOR as M
from pptx.chart.data import CategoryChartData, XyChartData
from pptx.enum.chart import XL_CHART_TYPE as X, XL_LEGEND_POSITION as L
from pptx.enum.dml import MSO_THEME_COLOR as T
from PIL import Image, ImageDraw
im=Image.new('RGB',(1200,800))
d=ImageDraw.Draw(im)
for y in range(800): d.line([(0,y),(1200,y)],fill=(255-y//6,150+y//10,90+y//6))
d.ellipse((800,120,960,280),fill=(255,240,190)); d.polygon([(0,800),(420,330),(760,800)],fill=(60,70,110)); d.polygon([(480,800),(860,430),(1200,800)],fill=(40,48,84)); im.save('/tmp/p.jpg')
p=Presentation(); p.slide_width=I(13.333); p.slide_height=I(7.5); b=p.slide_layouts[6]
def bg(s,c): s.background.fill.solid(); s.background.fill.fore_color.rgb=C.from_string(c)
def tx(s,x,y,w,h,t,sz,c='1F2937',bold=False,al=None,f=None):
    q=s.shapes.add_textbox(I(x),I(y),I(w),I(h)).text_frame; q.word_wrap=True
    for i,l in enumerate(t.split('\n')):
        g=q.paragraphs[0] if i==0 else q.add_paragraph(); r=g.add_run(); r.text=l; r.font.size=Pt(sz); r.font.bold=bold; r.font.color.rgb=C.from_string(c)
        if al: g.alignment=al
        if f: r.font.name=f
def sh(s,k,x,y,w,h,c,t='',sz=16,tc='FFFFFF'):
    q=s.shapes.add_shape(k,I(x),I(y),I(w),I(h)); q.fill.solid(); q.fill.fore_color.rgb=C.from_string(c); q.line.fill.background()
    if t: q.text_frame.text=t; r=q.text_frame.paragraphs[0].runs[0]; r.font.size=Pt(sz); r.font.color.rgb=C.from_string(tc); q.text_frame.paragraphs[0].alignment=A.CENTER; q.text_frame.vertical_anchor=M.MIDDLE
    return q
s=p.slides.add_slide(b); bg(s,'0F172A'); q=s.shapes.add_picture('/tmp/p.jpg',I(7.3),0,I(6.033),I(7.5)); q.crop_left=.2; q.crop_right=.264
sh(s,S.RECTANGLE,.8,2.2,.12,1.9,'F59E0B'); tx(s,1.1,2.1,6,2,'A quieter way\nto share work',48,'FFFFFF',True); tx(s,1.1,4.3,5.6,1,'Seed deck, December 2026',22,'94A3B8')
s=p.slides.add_slide(b); tx(s,.8,.5,11,1,'Three steps',40,bold=True,f='Georgia')
for i,(c,t) in enumerate([('2563EB','Post'),('7C3AED','Find'),('DB2777','Keep')]):
    g=sh(s,S.ROUNDED_RECTANGLE,.8+i*4.1,2,3.6,3.6,c); g.fill.gradient(); g.fill.gradient_angle=45; g.fill.gradient_stops[0].color.rgb=C.from_string(c); g.fill.gradient_stops[1].color.rgb=C.from_string('0F172A')
    sh(s,S.OVAL,2.1+i*4.1,2.4,1,1,'FFFFFF',str(i+1),28,c); tx(s,.8+i*4.1,3.7,3.6,.7,t,28,'FFFFFF',True,A.CENTER); tx(s,1.1+i*4.1,4.4,3,1,'One short line that says what happens here',14,'E5E7EB',False,A.CENTER)
for i in range(2):
    k=s.shapes.add_connector(K.STRAIGHT,I(4.45+i*4.1),I(3.8),I(4.85+i*4.1),I(3.8)); k.line.width=Pt(3); k.line.color.rgb=C.from_string('9CA3AF')
s=p.slides.add_slide(p.slide_layouts[1]); s.shapes.title.text='What we learned'; t=s.placeholders[1].text_frame; t.text='People post files, not selfies'
for l,x in [(1,'Stories, comics and lecture notes came first'),(1,'Slides came next'),(0,'Hashtags bring them back'),(2,'Two of three returned in a week')]:
    g=t.add_paragraph(); g.text=x; g.level=l
def ch(s,k,x,y,w,h,ser,cats,leg=True,lab=False,title=None):
    d=CategoryChartData(); d.categories=cats
    for n,v in ser: d.add_series(n,v)
    c=s.shapes.add_chart(k,I(x),I(y),I(w),I(h),d).chart; c.has_legend=leg
    if leg: c.legend.position=L.BOTTOM; c.legend.include_in_layout=False
    if title: c.has_title=True; c.chart_title.text_frame.text=title
    if lab: c.plots[0].has_data_labels=True; c.plots[0].data_labels.show_value=True
    return c
s=p.slides.add_slide(b); Q=['Q1','Q2','Q3','Q4']; E=[('Posts',(12,19,31,45)),('Saves',(5,9,22,38))]
ch(s,X.COLUMN_CLUSTERED,.4,.4,6,3.3,E,Q,lab=True,title='Growth'); ch(s,X.LINE_MARKERS,6.8,.4,6,3.3,E,Q); ch(s,X.COLUMN_STACKED,.4,3.9,4,3.3,E,Q); ch(s,X.DOUGHNUT,4.6,3.9,4,3.3,[('Kinds',(45,30,15,10))],['Stories','Comics','Notes','Slides']); ch(s,X.AREA_STACKED,8.8,3.9,4.2,3.3,E,Q)
s=p.slides.add_slide(b); g=s.shapes.add_table(4,4,I(.8),I(1.5),I(11.7),I(2.6)).table
for r,row in enumerate([['Plan','Price','Files','Who it is for'],['Free','₹0','20','Anyone trying it out'],['Maker','₹199','Unlimited','People who post every week and want room to grow'],['Team','₹999','Unlimited','Classes and clubs']]):
    for c,v in enumerate(row): g.cell(r,c).text=v
tx(s,.8,.4,8,.9,'Pricing',36,bold=True)
sh(s,S.RECTANGULAR_CALLOUT,1,4.8,3,1.2,'FDE68A','Most people pick this',16,'78350F'); sh(s,S.CHEVRON,5,4.8,2,1.2,'10B981','Next'); sh(s,S.PENTAGON,7.2,4.8,2,1.2,'0EA5E9','Go'); sh(s,S.STAR_5_POINT,10,4.6,1.6,1.6,'F59E0B'); sh(s,S.CLOUD,11.7,4.8,1.5,1.1,'CBD5E1')
s=p.slides.add_slide(b); ks=[S.HEART,S.CAN,S.CUBE,S.DONUT,S.BLOCK_ARC,S.CROSS,S.HEXAGON,S.OCTAGON,S.LIGHTNING_BOLT,S.MOON,S.SUN,S.TEAR,S.FRAME,S.LEFT_BRACE,S.RIGHT_BRACKET,S.BENT_ARROW,S.QUAD_ARROW,S.UP_DOWN_ARROW,S.WAVE,S.FOLDED_CORNER,S.TRAPEZOID,S.PARALLELOGRAM,S.NO_SYMBOL,S.OVAL_CALLOUT,S.ROUNDED_RECTANGULAR_CALLOUT,S.FLOWCHART_DOCUMENT,S.FLOWCHART_DECISION,S.MATH_MULTIPLY,S.STAR_8_POINT,S.PIE,S.CHORD,S.ARC,S.CIRCULAR_ARROW,S.U_TURN_ARROW,S.UP_RIBBON,S.GEAR_6]
for i,k in enumerate(ks): q=s.shapes.add_shape(k,I(.3+(i%9)*1.44),I(.3+i//9*1.8),I(1.2),I(1.4))
p.save('deck.pptx')

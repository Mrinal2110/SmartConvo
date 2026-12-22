"""Draws made-up papers: rows of (x, text[, size[, bold]]) and scans of them."""
import io,random,os,sys
from reportlab.pdfgen import canvas
from reportlab.lib.utils import ImageReader
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
D='/usr/share/fonts/truetype/dejavu/'
pdfmetrics.registerFont(TTFont('N',D+'DejaVuSans.ttf')); pdfmetrics.registerFont(TTFont('B',D+'DejaVuSans-Bold.ttf'))
def pdf(path,rows,scan=False,lead=17):
    b=io.BytesIO(); c=canvas.Canvas(b,pagesize=(595,842)); y=800
    for r in rows:
        if r is None: y-=9; continue
        if r=='---': c.setLineWidth(.6); c.line(40,y+6,555,y+6); y-=9; continue
        if r=='PAGE': c.showPage(); y=800; continue
        if isinstance(r,str): r=[(45,r)]
        for t in r:
            s=t[2] if len(t)>2 else 9.5
            c.setFont('B' if len(t)>3 and t[3] else 'N',s); c.drawString(t[0],y,t[1])
        y-=max(lead,max((t[2] if len(t)>2 else 9.5) for t in r)*1.5)
        if y<50: c.showPage(); y=800
    c.save()
    if not scan: open(path,'wb').write(b.getvalue()); return
    from PIL import Image,ImageFilter
    import subprocess
    open('/tmp/_s.pdf','wb').write(b.getvalue()); subprocess.run(['pdftoppm','-r','170','-gray','-png','/tmp/_s.pdf','/tmp/_s'],check=True)
    import glob
    c=canvas.Canvas(path,pagesize=(595,842)); rnd=random.Random(3)
    for p in sorted(glob.glob('/tmp/_s*.png')):
        im=Image.open(p).convert('L').rotate(rnd.uniform(-.5,.5),fillcolor=250,resample=Image.BICUBIC).filter(ImageFilter.GaussianBlur(.6))
        n=Image.effect_noise(im.size,18); im=Image.blend(im,n,.06); j=io.BytesIO(); im.save(j,'JPEG',quality=60); os.remove(p)
        c.drawImage(ImageReader(io.BytesIO(j.getvalue())),0,0,595,842); c.showPage()
    c.save()
def write(name,docs):
    O='/tmp/work/bench/'+name; os.makedirs(O,exist_ok=True); q=[]
    for k,(rows,qs,*o) in docs.items():
        ext=o[0] if o else 'pdf'
        if ext=='txt': p=f'{O}/{k}.txt'; open(p,'w').write('\n'.join('' if r in(None,'---') else r if isinstance(r,str) else '   '.join(t[1] for t in r) for r in rows))
        else: p=f'{O}/{k}.pdf'; pdf(p,rows,ext=='scan')
        for i,l in enumerate(x for x in qs.strip().split('\n') if x.strip()):
            kind,qq,e=[x.strip() for x in l.split('|',2)]; q.append((f'{k}-{i:02}',p,qq,kind,e))
    B='/tmp/work/bench/'+name
    open(B+'.key.tsv','w').write('\n'.join('\t'.join(r) for r in q)+'\n'); open(B+'.q.tsv','w').write('\n'.join('\t'.join(r[:3]) for r in q)+'\n'); print(name,len(docs),len(q))

import sys; sys.path.insert(0,'/home/user/logo')
from gen import CORE,TAILS
INK,IVORY,DARK,IVD,RED,REDD="#1C1A17","#FAF8F3","#141414","#F2F0EA","#B4202F","#E8636B"
D=("M84 84 C 78 72, 62 70, 50 74 C 36 80, 28 94, 30 106 C 32 122, 56 126, 72 112 C 82 102, 88 84, 94 60 "
   "C 100 36, 102 16, 94 12 C 84 8, 80 22, 82 40 C 84 64, 84 100, 92 116 ")
def mono(d,c,w,extra=''): return f'<path fill="none" stroke="{c}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" d="{d}"{extra}/>'
def nib(d,c,n=16,dx=6,dy=-4,w=1.4):
    return ''.join(f'<path fill="none" stroke="{c}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" transform="translate({dx*i/(n-1)-dx/2:.2f} {dy*i/(n-1)-dy/2:.2f})" d="{d}"/>' for i in range(n))
# concept -> wordmark drawer, icon drawer
SPLIT=len(CORE)
def word(concept,c,tail=None):
    tail=tail or c
    if concept=='thread':
        # two-tone: word in c, thread tail in tail colour (tail drawn from e exit)
        return mono(CORE+TAILS['thread'],c,5) if tail==c else mono(CORE,c,5)+mono("M272 118 "+TAILS['thread'],tail,5)
    if concept=='knot':
        return mono(CORE+TAILS['knot'],c,5) if tail==c else mono(CORE,c,5)+mono("M272 118 "+TAILS['knot'],tail,5)
    if concept=='under':
        return mono(CORE+TAILS['under'],c,7) if tail==c else mono(CORE,c,7)+mono("M272 118 "+TAILS['under'],tail,7)
    if concept=='nib': return nib(CORE+TAILS['calli'],c)
ICON_TAIL={'thread':"C 98 126, 120 124, 140 108 C 160 92, 180 100, 220 96",
 'knot':"C 100 126, 118 124, 128 136 C 140 154, 104 162, 106 140 C 108 120, 140 112, 220 114",
 'under':"C 98 126, 124 120, 124 132 C 124 146, 70 148, -40 140",
 'nib':"C 98 126, 108 122, 114 116"}
ICON_T={'thread':"translate(20 13) scale(.56)",'knot':"translate(20 6) scale(.56)",'under':"translate(17 6) scale(.56)",'nib':"translate(17 15) scale(.58)"}
def icon_inner(concept,c):
    if concept=='nib': return f'<g transform="{ICON_T[concept]}">{nib(D+ICON_TAIL["nib"],c,n=18,dx=13,dy=-8,w=2)}</g>'
    if concept=='word':
        return f'<g transform="translate(4 30) scale(.29)">{mono(CORE+TAILS["thread"],c,11)}</g>'
    return f'<g transform="{ICON_T[concept]}">{mono(D+ICON_TAIL[concept],c,11 if concept!="under" else 12)}</g>'
def icon(concept,bg,fg,px,rx=24):
    cid=f"c{abs(hash((concept,bg,fg,px)))%10**8}"
    return (f'<svg width="{px}" height="{px}" viewBox="0 0 108 108" role="img" aria-label="dore icon"><defs><clipPath id="{cid}"><rect width="108" height="108" rx="{rx}"/></clipPath></defs>'
            f'<g clip-path="url(#{cid})"><rect width="108" height="108" fill="{bg}"/>{icon_inner(concept,fg)}</g></svg>')
def wsvg(concept,c,w,tail=None,vb="0 0 360 160"):
    h=round(w*float(vb.split()[3])/float(vb.split()[2]))
    return f'<svg width="{w}" height="{h}" viewBox="{vb}" role="img" aria-label="dore">{word(concept,c,tail)}</svg>'

def close(s):
    import re
    return re.sub(r'<(path|rect)([^>]*?)/>', r'<\1\2></\1>', s)
def icon2(concept,bg,fg,px):
    rad=round(px*24/108)
    return close(f'<svg width="{px}" height="{px}" viewBox="0 0 108 108" role="img" aria-label="dore app icon" style="display:block;border-radius:{rad}px;overflow:hidden;background:{bg};flex:none;box-shadow:0 0 0 1px #1C1A1714">{icon_inner(concept,fg)}</svg>')
def word2(concept,c,w,tail=None,fluid=False):
    s=wsvg(concept,c,w,tail)
    if fluid: s=s.replace(f'width="{w}" height="{round(w*160/360)}"','style="display:block;width:100%;height:auto"')
    else: s=s.replace('<svg ','<svg style="display:block" ')
    return close(s)

from lib import *
import json
HEAD='''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>{title}</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600&amp;family=Instrument+Serif&amp;display=swap" rel="stylesheet">
<style>
body{{margin:0}}
a{{color:#8A6A2B}}a:hover{{color:#1C1A17}}
</style>
</helmet>
'''
FOOT='''</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":{w},"height":{h}}}}}'>
class Component extends DCLogic {{
renderVals() {{
return {{}};
}}
}}
</script>
</body>
</html>
'''
SANS="font-family: Inter, system-ui, sans-serif"
SERIF="font-family: 'Instrument Serif', Georgia, serif"
def lab(t,c="#5E5D59"): return f'<p style="margin: 0; {SANS}; font-size: 12px; font-weight: 500; letter-spacing: 0.08em; text-transform: uppercase; color: {c}">{t}</p>'
def panel(bg,inner,label,lc="#5E5D59"):
    return f'<div style="background: {bg}; border-radius: 16px; padding: 20px; display: flex; flex-direction: column; gap: 12px; border: 1px solid #1C1A1714">{lab(label,lc)}{inner}</div>'

CONCEPTS={
 'thread':("1","Red thread","One unbroken line writes the name, then keeps going as a loose thread. The thread is where the red lives.","Recommended"),
 'knot':("2","Knot","The same line ties a small loop below the baseline before it runs out, like a thread knotted off.",""),
 'under':("3","Signature","A heavier doodle line that writes the name and swings back underneath, so the word underlines itself.",""),
 'nib':("4","Nib","The same letters drawn with a broad pen nib, so strokes swell and thin. The most formal of the four; pairs with the serif.",""),
}
def concept_board(k,W=1200,H=1060):
    n,name,idea,flag=CONCEPTS[k]
    tag=f'<span style="{SANS}; font-size: 12px; font-weight: 600; color: #FAF8F3; background: #B4202F; border-radius: 999px; padding: 4px 10px">{flag}</span>' if flag else ''
    twotone = word2(k,INK,250,RED,True) if k!='nib' else word2(k,RED,250,None,True)
    darkw = word2(k,IVD,250,REDD,True) if k!='nib' else word2(k,REDD,250,None,True)
    words=''.join([panel(IVORY,word2(k,INK,250,None,True),"Ink on ivory"),panel(IVORY,word2(k,RED,250,None,True),"Red on ivory"),
                   panel(IVORY,twotone,"Ink, red thread" if k!='nib' else "Red on ivory, accent use"),panel(DARK,darkw,"On dark","#9A978F")])
    def irow(bg,fg,label):
        sizes=[120,64,48,32,16]
        cells=''.join(f'<div style="display: flex; flex-direction: column; align-items: center; gap: 8px">{icon2(k,bg,fg,s)}<span style="{SANS}; font-size: 11px; color: #5E5D59">{s}px</span></div>' for s in sizes)
        return f'<div style="display: grid; grid-template-columns: 160px 1fr; align-items: end; gap: 24px">{lab(label)}<div style="display: flex; align-items: flex-end; gap: 28px">{cells}</div></div>'
    icons=irow(IVORY,INK,"Icon, ivory")+irow(RED,IVORY,"Icon, red")+irow(DARK,REDD,"Icon, dark")
    header=f'''<div style="background: #FFFDF8; border: 1px solid #1C1A1714; border-radius: 16px; height: 64px; display: flex; align-items: center; justify-content: space-between; padding: 0 20px">{word2(k,INK,96,RED if k!='nib' else None)}<span style="{SANS}; font-size: 14px; color: #5E5D59">Chat header, 34 sp</span></div>'''
    return HEAD.format(title=f"Concept {n}: {name}")+f'''<div style="width: {W}px; height: {H}px; box-sizing: border-box; padding: 48px; background: #F3F0E8; display: flex; flex-direction: column; gap: 28px; color: #1C1A17">
<div style="display: flex; flex-direction: column; gap: 8px">
<div style="display: flex; align-items: center; gap: 12px">{lab("Concept "+n)}{tag}</div>
<h1 style="margin: 0; {SERIF}; font-weight: 400; font-size: 48px; line-height: 52px">{name}</h1>
<p style="margin: 0; {SANS}; font-size: 16px; line-height: 26px; color: #5E5D59; max-width: 760px">{idea}</p>
</div>
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 16px">{words}</div>
<div style="display: flex; flex-direction: column; gap: 24px; background: #FAF8F3; border-radius: 16px; padding: 24px; border: 1px solid #1C1A1714">{icons}</div>
{header}
</div>
'''+FOOT.format(w=W,h=H)

def main_board(W=1200,H=1280):
    sw=lambda c,name,use,txt="#FAF8F3": f'<div style="display: flex; flex-direction: column; gap: 8px"><div style="height: 72px; border-radius: 12px; background: {c}; border: 1px solid #1C1A1714"></div><p style="margin: 0; {SANS}; font-size: 14px; font-weight: 600">{name}</p><p style="margin: 0; {SANS}; font-size: 12px; line-height: 18px; color: #5E5D59">{c}<br>{use}</p></div>'
    swatches=''.join([sw(INK,"Ink","Wordmark, text"),sw(IVORY,"Ivory","Canvas"),sw(RED,"Thread red","Mark, icon, 1 accent. 6.2:1 on ivory"),sw(REDD,"Thread red, dark","Same role on dark. 5.6:1"),sw("#A8843A","Gold (retire)","Replaced by thread red"),sw("#A8423D","Danger (keep)","Errors only, always with icon + text")])
    thumbs=''.join(f'<div style="background: #FAF8F3; border: 1px solid #1C1A1714; border-radius: 16px; padding: 16px; display: flex; flex-direction: column; gap: 10px">{lab(CONCEPTS[k][0]+". "+CONCEPTS[k][1])}<div style="display: flex; align-items: center; gap: 12px">{word2(k,INK,170,RED if k!="nib" else None)}{icon2(k,RED,IVORY,48)}</div></div>' for k in CONCEPTS)
    return HEAD.format(title="dore wordmark overview")+f'''<div style="width: {W}px; height: {H}px; box-sizing: border-box; padding: 56px; background: #FAF8F3; display: flex; flex-direction: column; gap: 32px; color: #1C1A17">
<div style="display: flex; flex-direction: column; gap: 10px">
{lab("Brand mark, round 1")}
<h1 style="margin: 0; {SERIF}; font-weight: 400; font-size: 56px; line-height: 60px">One line that writes dore</h1>
<p style="margin: 0; {SANS}; font-size: 16px; line-height: 26px; color: #5E5D59; max-width: 820px">Four directions, all drawn by hand as a single continuous stroke, always lowercase. No font is used, so the mark is ours alone and has no licence attached. Each one works in black and in red, on ivory and on dark, and has an app icon built from its d.</p>
</div>
<div style="display: grid; grid-template-columns: 3fr 2fr; gap: 24px; align-items: stretch">
<div style="background: #F3F0E8; border-radius: 24px; padding: 40px; display: flex; flex-direction: column; justify-content: space-between; gap: 24px; border: 1px solid #1C1A1714">
<div style="display: flex; align-items: center; gap: 12px">{lab("Recommended")}<span style="{SANS}; font-size: 12px; font-weight: 600; color: #FAF8F3; background: #B4202F; border-radius: 999px; padding: 4px 10px">1. Red thread</span></div>
{word2("thread",INK,560,RED)}
<p style="margin: 0; {SANS}; font-size: 15px; line-height: 24px; color: #5E5D59">The name is written in ink and the line runs on as a red thread, a quiet nod to the red thread that connects people. It reads cleanly at 34 sp in the chat header, and its d makes the strongest icon at 48 px and below.</p>
</div>
<div style="background: #141414; border-radius: 24px; padding: 32px; display: flex; flex-direction: column; justify-content: space-between; gap: 20px">
{lab("App icon","#9A978F")}
<div style="display: flex; align-items: flex-end; gap: 16px">{icon2("thread",RED,IVORY,132)}{icon2("thread",IVORY,INK,64)}{icon2("thread",DARK,REDD,48)}<div style="border: 1px solid #F2F0EA1A; border-radius: 6px">{icon2("thread",RED,IVORY,16)}</div></div>
<p style="margin: 0; {SANS}; font-size: 14px; line-height: 22px; color: #9A978F">The thread runs off the edge of the tile, so it reads as part of a longer line.</p>
</div>
</div>
<div style="display: flex; flex-direction: column; gap: 14px">
{lab("How red fits: it replaces gold")}
<div style="display: grid; grid-template-columns: repeat(6, minmax(0, 1fr)); gap: 16px">{swatches}</div>
<p style="margin: 0; {SANS}; font-size: 14px; line-height: 22px; color: #5E5D59; max-width: 980px">Thread red takes over every place gold is used today, under the same rule of 5% coverage or less and never behind text. It is a cool crimson, so it stays distinct from the warm brick of the danger colour, which keeps its job for errors only.</p>
</div>
<div style="display: flex; flex-direction: column; gap: 14px">
{lab("All four directions")}
<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 16px">{thumbs}</div>
</div>
</div>
'''+FOOT.format(w=W,h=H)

def tile_board(W=1200,H=520):
    sizes=[120,64,48,32,16]
    def row(bg,fg,label):
        cells=''.join(f'<div style="display: flex; flex-direction: column; align-items: center; gap: 8px">{icon2("word",bg,fg,s)}<span style="{SANS}; font-size: 11px; color: #5E5D59">{s}px</span></div>' for s in sizes)
        return f'<div style="display: flex; flex-direction: column; gap: 12px">{lab(label)}<div style="display: flex; align-items: flex-end; gap: 20px">{cells}</div></div>'
    return HEAD.format(title="Word on a tile")+f'''<div style="width: {W}px; height: {H}px; box-sizing: border-box; padding: 48px; background: #F3F0E8; display: flex; flex-direction: column; gap: 28px; color: #1C1A17">
<div style="display: flex; flex-direction: column; gap: 8px">
{lab("Option, tile style")}
<h1 style="margin: 0; {SERIF}; font-weight: 400; font-size: 48px; line-height: 52px">The whole word on a tile</h1>
<p style="margin: 0; {SANS}; font-size: 16px; line-height: 26px; color: #5E5D59; max-width: 820px">The logo.surf approach, with our hand-drawn line in place of a font. Lovely at 120 px, but the word turns into a smudge at 32 px and below, so it suits a splash screen or a store banner, not the launcher icon or favicon.</p>
</div>
<div style="display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 24px; background: #FAF8F3; border-radius: 16px; padding: 24px; border: 1px solid #1C1A1714">{row(IVORY,INK,"Ivory")}{row(RED,IVORY,"Red")}{row(DARK,REDD,"Dark")}</div>
</div>
'''+FOOT.format(w=W,h=H)

files={'Main.dc.html':(main_board(),1200,1280)}
for k in CONCEPTS: files[f'Concept-{k}.dc.html']=(concept_board(k),1200,1060)
files['Word-tile.dc.html']=(tile_board(),1200,520)
for f,(src,w,h) in files.items(): open('board/project/'+f,'w').write(src)
# layout: Main left, concepts in 2x2 grid right, tile below main
pos={'Main.dc.html':(0,0),'Concept-thread.dc.html':(1280,0),'Concept-knot.dc.html':(2560,0),'Concept-under.dc.html':(1280,1180),'Concept-nib.dc.html':(2560,1180),'Word-tile.dc.html':(0,1400)}
titles={'Main.dc.html':'Overview and pick','Concept-thread.dc.html':'1. Red thread','Concept-knot.dc.html':'2. Knot','Concept-under.dc.html':'3. Signature','Concept-nib.dc.html':'4. Nib','Word-tile.dc.html':'Word on a tile'}
idx={"v":3,"createdOnFiles":{"v":1,"at":"2026-12-15T05:40:00Z"},"title":"dore wordmark and icon concepts","launch":{"view":"canvas"},"pages":[],
 "boards":{f:{"x":pos[f][0],"y":pos[f][1],"w":files[f][1],"h":files[f][2],"title":titles[f]} for f in files},"order":list(files),"notes":{},"designSystems":[]}
json.dump(idx,open('board/project/canvas.json','w'),indent=1)
# also quick local preview
for f,(src,w,h) in files.items():
    open('board/prev_'+f+'.html','w').write(src.replace('<x-dc>','').replace('</x-dc>','').replace('<helmet>','').replace('</helmet>',''))

"""Draws small made-up pictures with words in them."""
import io
from PIL import Image, ImageDraw, ImageFont
def font(s, bold=False): return ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans' + ('-Bold' if bold else '') + '.ttf', s)
def pic(w, h, rows, bg='white', fg='black', turn=0, kind='PNG', mode='RGB'):
    im = Image.new(mode, (w, h), bg); d = ImageDraw.Draw(im)
    for x, y, s, bold, t in rows: d.text((x, y), t, font=font(s, bold), fill=fg)
    if turn: im = im.rotate(turn, expand=True)
    b = io.BytesIO(); im.save(b, kind); b.seek(0); return b
def grid(cols, rows, y=30, step=60, size=30): return [(x, y + i * step, size, i == 0, t) for i, r in enumerate(rows) for x, t in zip(cols, r)]

"""Gera o ícone do launcher (mipmap-*/ic_launcher.png).

    python3 tools/make_icon.py                         → ícone do C4 em app/res
    python3 tools/make_icon.py ONIX "" <pasta res>     → ícone de outra edição (sem o de notificação)
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
APP = os.path.join(HERE, "..", "app")
FONT = os.path.join(APP, "assets", "fonts", "Saira-Bold.ttf")
ACCENT = (63, 169, 245)
S = 1024

img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
d = ImageDraw.Draw(img)
pad = 60
d.rounded_rectangle([pad, pad, S - pad, S - pad], radius=200, fill=(14, 19, 25), outline=(45, 56, 68), width=10)

# Arco de velocímetro (270°) com trecho "aceso" na cor de destaque
box = [190, 190, S - 190, S - 190]
d.arc(box, start=135, end=405, fill=(40, 50, 61), width=46)
d.arc(box, start=135, end=320, fill=ACCENT, width=46)

text = sys.argv[1] if len(sys.argv) > 1 else "C4"
t2 = sys.argv[2] if len(sys.argv) > 2 else "LOUNGE"
RES = sys.argv[3] if len(sys.argv) > 3 else os.path.join(APP, "res")
size = 300
while d.textlength(text, font=ImageFont.truetype(FONT, size)) > (560 if t2 else 470):
    size -= 10
font = ImageFont.truetype(FONT, size)
w = d.textlength(text, font=font)
d.text(((S - w) / 2, 330 + (300 - size) * 0.55 + (0 if t2 else 40)), text, font=font, fill=(242, 245, 248))
if t2:
    small = ImageFont.truetype(FONT, 84)
    w2 = d.textlength(t2, font=small)
    d.text(((S - w2) / 2, 690), t2, font=small, fill=ACCENT)

for name, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
    out = os.path.join(RES, f"mipmap-{name}")
    os.makedirs(out, exist_ok=True)
    img.resize((px, px), Image.LANCZOS).save(os.path.join(out, "ic_launcher.png"), optimize=True)
print("ok")
if len(sys.argv) > 3:
    sys.exit(0)

# Ícone da notificação do OBD2: branco sobre transparente (o Android pinta)
for name, px in {"mdpi": 24, "hdpi": 36, "xhdpi": 48, "xxhdpi": 72, "xxxhdpi": 96}.items():
    n = Image.new("RGBA", (480, 480), (0, 0, 0, 0))
    nd = ImageDraw.Draw(n)
    nd.arc([40, 40, 440, 440], start=135, end=405, fill=(255, 255, 255, 255), width=56)
    nd.line([240, 240, 360, 140], fill=(255, 255, 255, 255), width=56)
    nd.ellipse([200, 200, 280, 280], fill=(255, 255, 255, 255))
    out = os.path.join(APP, "res", f"drawable-{name}")
    os.makedirs(out, exist_ok=True)
    n.resize((px, px), Image.LANCZOS).save(os.path.join(out, "ic_stat_obd.png"), optimize=True)
print("ok notificação")

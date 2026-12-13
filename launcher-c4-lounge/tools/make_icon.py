"""Gera o ícone do launcher (mipmap-*/ic_launcher.png). Uso: python3 tools/make_icon.py"""
import os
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

font = ImageFont.truetype(FONT, 300)
text = "C4"
w = d.textlength(text, font=font)
d.text(((S - w) / 2, 330), text, font=font, fill=(242, 245, 248))
small = ImageFont.truetype(FONT, 84)
t2 = "LOUNGE"
w2 = d.textlength(t2, font=small)
d.text(((S - w2) / 2, 690), t2, font=small, fill=ACCENT)

for name, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
    out = os.path.join(APP, "res", f"mipmap-{name}")
    os.makedirs(out, exist_ok=True)
    img.resize((px, px), Image.LANCZOS).save(os.path.join(out, "ic_launcher.png"), optimize=True)
print("ok")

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

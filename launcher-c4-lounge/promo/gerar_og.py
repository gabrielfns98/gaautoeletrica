"""Imagem de prévia do link (1200x630) da página de venda: loja/img/og.jpg.
Uso: python3 promo/gerar_og.py   (rodar de launcher-c4-lounge/)
     python3 promo/gerar_og.py onix   → loja-onix/img/og.jpg (sem preço: vai em grupo do Facebook)"""
import sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter
ONIX = len(sys.argv) > 1 and sys.argv[1] == 'onix'

FD = '/usr/share/fonts/opentype/inter/'
def font(n, s): return ImageFont.truetype(FD + n, s)

W, H = 1200, 630
src = Image.open('app/edicoes/onix/res/drawable-nodpi/garage_render_on.jpg' if ONIX else 'app/res/drawable-nodpi/garage_render_on.jpg').convert('RGB')
bg = src.getpixel((20, 360))
img = Image.new('RGB', (W, H), bg)
k = 0.78
car = src.resize((int(src.width * k), int(src.height * k)), Image.LANCZOS)
# bordas do render somem no fundo
m = Image.new('L', car.size, 255)
md = ImageDraw.Draw(m)
md.rectangle((0, 0, car.width, car.height), outline=0, width=40)
m = m.filter(ImageFilter.GaussianBlur(30))
img.paste(car, (W - car.width + 20, (H - car.height) // 2 + 30), m)
# escurece a esquerda para o texto
grad = Image.linear_gradient('L').rotate(90, expand=True).resize((W, H)).point(lambda v: min(255, int(v * 1.5)))
img = Image.composite(img, Image.new('RGB', (W, H), (6, 9, 13)), grad)
d = ImageDraw.Draw(img)
x = 64
d.text((x, 150), 'ONIX LAUNCHER' if ONIX else 'C4 LOUNGE LAUNCHER', font=font('Inter-Bold.otf', 22), fill=(110, 165, 255), spacing=0)
d.text((x, 186), 'Feito para', font=font('InterDisplay-Black.otf', 72), fill=(240, 244, 250))
d.text((x, 262), 'o Onix' if ONIX else 'o C4 Lounge', font=font('InterDisplay-Black.otf', 72), fill=(240, 244, 250))
d.text((x, 360), 'Launcher para a central Android', font=font('Inter-Medium.otf', 26), fill=(165, 178, 198))
if ONIX:
    img.save('loja-onix/img/og.jpg', quality=88)
    sys.exit(0)
# botão com o preço
f = font('Inter-SemiBold.otf', 26)
t = 'R$ 49,90 · Pix ou cartão'
tw = d.textlength(t, font=f)
bx, by, bh = x, 426, 62
d.rounded_rectangle((bx, by, bx + tw + 56, by + bh), radius=bh // 2, fill=(61, 133, 255))
d.text((bx + 28, by + 15), t, font=f, fill=(255, 255, 255))
img.save('loja/img/og.jpg', quality=88)
print(img.size)

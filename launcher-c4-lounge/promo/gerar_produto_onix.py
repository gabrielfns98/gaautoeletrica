#!/usr/bin/env python3
"""Imagens dos produtos do Onix na Kiwify (600x500, como a do C4), sem preço.

    python3 promo/gerar_produto_onix.py <pasta dos recortes do Onix> <pasta de saída>

Saída: kiwify-onix.jpg (tela deitada) e kiwify-onix-em-pe.jpg (tela em pé).
"""
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

sys.path.insert(0, __file__.rsplit('/', 2)[0] + '/tools')
from cores_render import pinta  # noqa: E402

W, H = 600, 500
F = '/usr/share/fonts/opentype/inter/'


def fundo():
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    r = np.sqrt(((xx - W / 2) / W) ** 2 + ((yy - 330) / H) ** 2)
    g = np.clip(1 - r * 1.6, 0, 1) ** 1.6
    base = np.array([6, 8, 13], np.float32)
    glow = np.array([22, 52, 120], np.float32)
    im = base + glow * g[..., None]
    return Image.fromarray(np.clip(im, 0, 255).astype(np.uint8)).convert('RGBA')


def carro(cut, modelo, cor, largura):
    im = pinta(cut, modelo, cor)
    im = im.crop(im.getbbox())
    h = round(im.height * largura / im.width)
    return im.resize((largura, h), Image.LANCZOS)


def sombra(bg, x, y, w):
    sh = Image.new('L', (W, H), 0)
    ImageDraw.Draw(sh).ellipse((x + w * 0.04, y - 16, x + w * 0.96, y + 16), fill=200)
    sh = sh.filter(ImageFilter.GaussianBlur(14))
    preto = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    preto.putalpha(sh)
    bg.alpha_composite(preto)


def texto(bg, sub):
    d = ImageDraw.Draw(bg)
    k = ImageFont.truetype(F + 'Inter-Bold.otf', 20)
    t = ImageFont.truetype(F + 'InterDisplay-Black.otf', 54)
    s = 'O N I X'
    d.text((W / 2, 46), s, font=k, fill=(110, 165, 255), anchor='mm')
    d.text((W / 2, 98), 'Launcher', font=t, fill=(240, 244, 250), anchor='mm')
    if sub:
        f = ImageFont.truetype(F + 'Inter-Bold.otf', 17)
        tw = d.textlength(sub, font=f)
        x0, y0 = W / 2 - tw / 2 - 16, 138
        d.rounded_rectangle((x0, y0, x0 + tw + 32, y0 + 32), 16, outline=(106, 163, 255), width=2,
                            fill=(20, 40, 80))
        d.text((W / 2, y0 + 16), sub, font=f, fill=(235, 242, 255), anchor='mm')


def main(cut, out):
    # deitada: hatch e sedã juntos
    bg = fundo()
    hb = carro(f'{cut}/hatch.png', 'hatch', 'branco', 380)
    pl = carro(f'{cut}/plus.png', 'plus', 'vermelho', 430)
    sombra(bg, 8, 432, 380)
    sombra(bg, 160, 468, 430)
    bg.alpha_composite(hb, (8, 432 - hb.height))
    bg.alpha_composite(pl, (160, 468 - pl.height))
    texto(bg, None)
    bg.convert('RGB').save(f'{out}/kiwify-onix.jpg', quality=92)

    # em pé: sedã + tela em pé
    bg = fundo()
    pl = carro(f'{cut}/plus.png', 'plus', 'azul', 470)
    sombra(bg, 20, 470, 470)
    bg.alpha_composite(pl, (20, 470 - pl.height))
    texto(bg, 'Tela em pé · estilo Tesla')
    bg.convert('RGB').save(f'{out}/kiwify-onix-em-pe.jpg', quality=92)


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])

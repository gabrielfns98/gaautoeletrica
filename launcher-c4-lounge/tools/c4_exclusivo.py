#!/usr/bin/env python3
"""Render da edição exclusiva (./build.sh c4-exclusivo): o C4 Lounge 2013 a 2016 de um cliente.

Preto como na foto de cima do carro dele: rodas pretas e as neblinas sem a moldura cromada, com as capas
dos retrovisores vermelhas e a borda vermelha só na parte da frente do lip (os cantos do lip ficam pretos).

    python3 tools/c4_exclusivo.py <saída.jpg> [recorte_pintado.png]

Parte do mesmo recorte do C4 Lounge 2013 a 2016 (tools/recortes/c4l1/sedan.png), pintado de preto pelas
máscaras de cores_render.py, e é montado no estúdio do app como os outros carros (carros_render.py).
Coordenadas em pixels do render 1280x720 original.
"""
import os
import sys
import tempfile

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

sys.path.insert(0, __file__.rsplit('/', 1)[0])
from cores_render import DENTRO, pinta, sm  # noqa: E402
from onix_estudio import monta  # noqa: E402

AQUI = os.path.dirname(os.path.abspath(__file__))
RECORTE = os.path.join(AQUI, "recortes", "c4l1", "sedan.png")
# mesmo carro, largura e placa do C4 Lounge 2013 a 2016 em carros_render.py
LARGURA = 820
PLACA = ([(280, 452.5), (412.5, 456), (412.5, 494.5), (280, 489)], "C4 LOUNGE")

# Borda de baixo da parte da frente do lip (embaixo da grade inferior, do canto de lá até antes da neblina),
# medida no recorte.
LIP = [(224, 568), (229, 570), (260, 571), (291, 572.5), (330, 576), (376, 579), (421, 582.5), (445, 584),
       (465, 586), (490, 589), (518, 591)]
# Face das rodas (dentro do pneu): frente e trás.
RODAS = [(817, 530, 41, 86), (1150, 488, 25, 62)]
# Moldura cromada em L da neblina de cá (no carro dele a caixa da neblina é toda preta).
NEBLINA = [(656, 477), (672, 476), (676, 495), (677, 520), (675, 537), (669, 546), (640, 548), (600, 551),
           (560, 554), (534, 556), (532, 551), (535, 548), (560, 545), (600, 541), (620, 538), (640, 536),
           (657, 530), (655, 515), (653, 495)]
VERMELHO = np.array([0.60, 0.035, 0.045], np.float32)
SS = 4  # supersampling dos frisos


def friso(size, borda, h0, h1, inset=0.4):
    """Máscara (0..1) de uma faixa logo acima da borda de baixo, com altura h0 → h1 da esquerda para a direita."""
    w, h = size
    mk = Image.new("L", (w * SS, h * SS), 0)
    d = ImageDraw.Draw(mk)
    n = len(borda)
    top, bot = [], []
    for i, (x, y) in enumerate(borda):
        t = i / (n - 1)
        hh = h0 + (h1 - h0) * t
        bot.append((x * SS, (y - inset) * SS))
        top.append((x * SS, (y - inset - hh) * SS))
    d.polygon(top + bot[::-1], fill=255)
    mk = mk.resize((w, h), Image.LANCZOS)
    return np.asarray(mk).astype(np.float32) / 255


def elipse_mask(size, cx, cy, rx, ry, blur=1.2):
    mk = Image.new("L", size, 0)
    ImageDraw.Draw(mk).ellipse((cx - rx, cy - ry, cx + rx, cy + ry), fill=255)
    return np.asarray(mk.filter(ImageFilter.GaussianBlur(blur))).astype(np.float32) / 255


def exclusivo():
    base = np.asarray(pinta(RECORTE, "c4l1", "preto")).astype(np.float32) / 255
    red = np.asarray(pinta(RECORTE, "c4l1", "vermelho")).astype(np.float32) / 255
    orig = np.asarray(Image.open(RECORTE).convert("RGBA")).astype(np.float32) / 255
    size = (base.shape[1], base.shape[0])
    rgb, al = base[..., :3].copy(), base[..., 3]
    L0 = orig[..., :3] @ np.array([.2126, .7152, .0722], np.float32)

    # capas dos retrovisores vermelhas (o polígono do retrovisor das máscaras)
    mk = Image.new("L", size, 0)
    for p in DENTRO["c4l1"]:
        ImageDraw.Draw(mk).polygon(p, fill=255)
    m = (np.asarray(mk.filter(ImageFilter.GaussianBlur(0.8))).astype(np.float32) / 255)[..., None]
    rgb = rgb * (1 - m) + red[..., :3] * m

    # rodas pretas brilhantes: os raios ficam pretos com um pouco do reflexo do render original
    preto = np.array([0.97, 0.99, 1.03], np.float32)
    for cx, cy, rx, ry in RODAS:
        e = elipse_mask(size, cx, cy, rx, ry)[..., None]
        raio = sm(0.12, 0.42, L0)
        brilho = sm(0.70, 0.97, L0)
        roda = (0.025 + 0.14 * raio + 0.42 * brilho)[..., None] * preto
        rgb = rgb * (1 - e) + roda * e

    # neblina sem a moldura cromada: vira plástico preto
    mk = Image.new("L", size, 0)
    ImageDraw.Draw(mk).polygon(NEBLINA, fill=255)
    n = (np.asarray(mk.filter(ImageFilter.GaussianBlur(0.8))).astype(np.float32) / 255)[..., None]
    plastico = (0.025 + 0.06 * sm(0.5, 1.0, L0))[..., None] * preto
    rgb = rgb * (1 - n) + plastico * n

    # borda vermelha só na parte da frente do lip, seguindo o sombreado do plástico
    f = friso(size, LIP, 5.0, 6.5)[..., None]
    tom = np.clip(0.85 + 2.5 * (L0 - 0.08), 0.75, 1.5)[..., None]
    cor = np.clip(VERMELHO * tom, 0, 1)
    rgb = rgb * (1 - f) + cor * f

    out = np.concatenate([np.clip(rgb, 0, 1), al[..., None]], 2)
    return Image.fromarray((out * 255 + .5).astype(np.uint8), "RGBA")


def main(saida, recorte=None):
    im = exclusivo()
    tmp = recorte or os.path.join(tempfile.mkdtemp(), "exclusivo.png")
    im.save(tmp)
    quad, texto = PLACA
    monta(tmp, False, quad, LARGURA, texto, bandeira=True).save(saida, quality=88, optimize=True)
    print(saida, "ok")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)

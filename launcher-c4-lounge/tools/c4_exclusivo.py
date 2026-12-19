#!/usr/bin/env python3
"""Render da edição exclusiva (./build.sh c4-exclusivo): o C4 Lounge 2013 a 2016 de um cliente.

Preto, com as capas dos retrovisores vermelhas, o lip dianteiro com friso vermelho embaixo, um friso
vermelho na saia lateral e rodas diamantadas (face dos raios usinada, fundo preto).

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

# Borda de baixo do lip dianteiro (do canto esquerdo até a roda) e da saia lateral, medidas no recorte.
LIP = [(212, 556), (216, 562), (222, 567), (229, 570), (260, 571), (291, 572.5), (330, 576), (376, 579),
       (421, 582.5), (445, 584), (465, 586), (490, 589), (520, 591), (560, 592), (600, 593), (650, 593),
       (700, 594), (706, 594)]
SAIA = [(866, 568.5), (880, 565), (900, 561), (920, 557), (940, 553), (960, 549), (980, 545), (1000, 541),
        (1020, 537), (1040, 533), (1060, 530), (1072, 527.5)]
# Face das rodas (dentro do pneu): frente e trás.
RODAS = [(817, 530, 41, 86), (1150, 488, 25, 62)]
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

    # rodas diamantadas: a face dos raios (e a borda do aro) fica prata usinada, o fundo fica preto
    for cx, cy, rx, ry in RODAS:
        e = elipse_mask(size, cx, cy, rx, ry)[..., None]
        t = sm(0.09, 0.20, L0)[..., None]
        prata = np.clip(0.62 + 1.5 * (L0 - 0.12), 0.48, 0.95)[..., None] * np.array([0.97, 0.99, 1.02], np.float32)
        fundo = orig[..., :3] * 0.45
        roda = fundo * (1 - t) + prata * t
        rgb = rgb * (1 - e) + roda * e

    # frisos vermelhos: embaixo do lip dianteiro e na saia lateral, seguindo o sombreado do plástico
    for borda, h0, h1 in ((LIP, 3.2, 5.0), (SAIA, 2.4, 3.0)):
        f = friso(size, borda, h0, h1)[..., None]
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

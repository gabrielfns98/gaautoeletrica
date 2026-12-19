#!/usr/bin/env python3
"""Render da edição exclusiva (./build.sh c4-exclusivo): o C4 Lounge 2013 a 2016 de um cliente.

O carro dele é preto e tem um spoiler embaixo do para-choque com a borda da frente vermelha no meio, capas
dos retrovisores vermelhas, rodas diamantadas e vidros escuros. Pintar o spoiler por cima do render comum
ficava com cara de linha desenhada, então o carro dele é um render próprio, gerado já assim (mesmo modelo e
mesmo enquadramento do render do C4 Lounge 2013 a 2016 de carros_render.py) e recortado em
tools/recortes/c4l1/exclusivo.png. Aqui só se arruma o que o gerador inventou e se monta o carro no estúdio
do app, com a placa "C4 LOUNGE":

  * o painel vermelho em volta da placa vira preto (a placa do app vai por cima);
  * os vidros ficam escuros como os do carro dele (o gerador mostrou o interior bege);
  * a borda vermelha do spoiler fica mais viva, para não sumir na luz mais escura de baixo do estúdio;
  * o farol de neblina, que saiu borrado, vira uma lente redonda limpa;
  * a seta do farol, que saiu laranja, fica transparente como a do carro dele.

    python3 tools/c4_exclusivo.py <saída.jpg> [recorte_arrumado.png]

Coordenadas em pixels do render 1280x720 original.
"""
import os
import sys
import tempfile

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

sys.path.insert(0, __file__.rsplit('/', 1)[0])
from cores_render import sm  # noqa: E402
from onix_estudio import monta  # noqa: E402

AQUI = os.path.dirname(os.path.abspath(__file__))
RECORTE = os.path.join(AQUI, "recortes", "c4l1", "exclusivo.png")
LARGURA = 820  # a mesma largura do C4 Lounge 2013 a 2016 em carros_render.py
PLACA = ([(180, 402.5), (303, 406), (303, 446.5), (180, 442)], "C4 LOUNGE")

# o painel vermelho que o gerador pôs atrás da placa e um pontinho vermelho no alto do para-brisa
PAINEL = [(174, 390), (310, 393), (310, 454), (174, 452)]
PONTO = [(530, 172), (560, 172), (560, 188), (530, 188)]
# para-brisa, vidro da porta da frente e vidros de trás
VIDROS = [
    [(392, 264), (430, 245), (470, 222), (505, 198), (537, 181), (593, 169), (660, 165), (740, 168), (713, 197),
     (687, 223), (667, 246), (652, 262)],
    [(745, 172), (836, 175), (846, 262), (800, 268), (760, 268), (735, 262), (728, 235), (733, 205)],
    [(856, 170), (950, 196), (1000, 236), (953, 258), (875, 263), (852, 262)],
]
# a borda vermelha do spoiler
LIP = [(150, 494), (335, 506), (335, 532), (150, 520)]
# o farol de neblina de cá (centro e raios)
NEBLINA = (450, 467, 8.6, 12.6)
# a seta laranja do farol (a faixa de baixo e a ponta que sobe por fora)
SETA = [(436, 358), (500, 354), (510, 338), (518, 324), (528, 319), (547, 321), (541, 366), (514, 380), (437, 381)]
FRIO = np.array([0.97, 0.99, 1.03], np.float32)


def poligono(size, pts, blur=1.0):
    mk = Image.new("L", size, 0)
    ImageDraw.Draw(mk).polygon(pts, fill=255)
    return np.asarray(mk.filter(ImageFilter.GaussianBlur(blur))).astype(np.float32) / 255


def exclusivo():
    im = Image.open(RECORTE).convert("RGBA")
    size = im.size
    a = np.asarray(im).astype(np.float32) / 255
    rgb, al = a[..., :3].copy(), a[..., 3]
    luma = np.array([.2126, .7152, .0722], np.float32)
    L = rgb @ luma
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    vermelho = sm(0.25, 0.6, (r - np.maximum(g, b)) / np.maximum(r, 1e-3)) * (r > 0.08)

    # painel da placa preto brilhante, seguindo o sombreado
    m = (poligono(size, PAINEL, 0.8) * vermelho)[..., None]
    rgb = rgb * (1 - m) + (0.02 + 0.55 * L)[..., None] * np.array([0.95, 0.98, 1.05], np.float32) * m
    m = (poligono(size, PONTO, 0.5) * vermelho)[..., None]
    rgb = rgb * (1 - m) + L[..., None] * 0.6 * m

    # vidros escuros: o interior some, os reflexos ficam (nunca no retrovisor vermelho)
    L2 = rgb @ luma
    v = np.zeros(L.shape, np.float32)
    for p in VIDROS:
        v = np.maximum(v, poligono(size, p, 1.5))
    v = (v * (1 - vermelho))[..., None]
    cinza = L2[..., None] + (rgb - L2[..., None]) * 0.35
    escuro = cinza * (0.32 + 0.45 * sm(0.6, 0.95, L2))[..., None] * np.array([0.96, 0.99, 1.05], np.float32)
    rgb = rgb * (1 - v) + escuro * v

    # borda vermelha do spoiler mais viva
    m = (poligono(size, LIP, 0.6) * vermelho)[..., None]
    viva = np.stack([np.clip(0.25 + 1.6 * rgb[..., 0], 0, 1), rgb[..., 1] * 1.2, rgb[..., 2] * 1.2], -1)
    rgb = rgb * (1 - m) + viva * m

    # farol de neblina: lente redonda com refletor e um brilho em cima
    cx, cy, rx, ry = NEBLINA
    yy, xx = np.mgrid[0:size[1], 0:size[0]].astype(np.float32)
    d = np.sqrt(((xx - cx) / rx) ** 2 + ((yy - cy) / ry) ** 2)
    contorno = [(cx + rx * np.cos(t), cy + ry * np.sin(t)) for t in np.linspace(0, 6.283, 48)]
    lente = poligono(size, contorno, 0.6)[..., None]
    luz = 0.16 + 0.30 * np.exp(-(d / 0.5) ** 2) + 0.30 * sm(0.7, 0.88, d) * (1 - sm(0.9, 1.0, d))
    luz += 0.65 * np.exp(-(((xx - cx + 2.5) / 2.0) ** 2 + ((yy - cy + 4.5) / 3.0) ** 2))
    rgb = rgb * (1 - lente) + luz[..., None] * FRIO * lente

    # seta do farol transparente: tira o laranja e deixa o brilho da lente e do refletor
    sat = (rgb[..., 0] - rgb[..., 2]) / np.maximum(rgb[..., 0], 1e-3)
    m = (poligono(size, SETA, 0.6) * sm(0.08, 0.3, sat))[..., None]
    rgb = rgb * (1 - m) + np.clip((rgb @ luma)[..., None] * 1.2 * FRIO, 0, 1) * m

    out = np.concatenate([np.clip(rgb, 0, 1), al[..., None]], 2)
    return Image.fromarray((out * 255 + .5).astype(np.uint8), "RGBA")


def main(saida, recorte=None):
    tmp = recorte or os.path.join(tempfile.mkdtemp(), "exclusivo.png")
    exclusivo().save(tmp)
    quad, texto = PLACA
    monta(tmp, False, quad, LARGURA, texto, bandeira=True).save(saida, quality=88, optimize=True)
    print(saida, "ok")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)

#!/usr/bin/env python3
"""Pinta o recorte do Onix (hatch ou sedã) em outra cor, sem tingir vidros, faróis e frisos.

    python3 tools/onix_cores.py <recorte.png> <hatch|plus> <cor> <saida.png>

A cor nova segue o sombreado do render original: luminância borrada vira o tom da lataria e os
reflexos fortes continuam brancos. Vidros, faróis, DRL e o friso cromado ficam de fora por polígonos
medidos em cada render (coordenadas do render 1280x720 original).
"""
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

# cor: (rgb base, curva do sombreado, força do reflexo, reflexo suave em cores escuras)
CORES = {
    "branco":   ((0.93, 0.93, 0.92), 0.9, 0.5, 0.0),
    "prata":    ((0.72, 0.73, 0.75), 1.1, 0.8, 0.0),
    "cinza":    ((0.36, 0.37, 0.39), 1.3, 0.8, 0.10),
    "preto":    ((0.035, 0.037, 0.042), 1.6, 0.75, 0.16),
    "vermelho": ((0.56, 0.05, 0.06), 1.25, 0.8, 0.04),
    "azul":     ((0.06, 0.13, 0.32), 1.35, 0.8, 0.08),
}

FORA = {
    "hatch": [
        [(645, 310), (700, 280), (770, 236), (975, 228), (955, 262), (928, 308)],   # para-brisa
        [(958, 236), (1032, 230), (1054, 308), (958, 317)],                           # janela dianteira
        [(1034, 231), (1092, 244), (1124, 301), (1054, 308)],                          # janela traseira
        [(730, 381), (760, 372), (800, 362), (840, 355), (879, 349), (876, 362), (866, 381),
         (842, 396), (810, 400), (780, 401), (752, 394), (730, 390)],                  # farol
        [(497, 362), (512, 358), (522, 375), (522, 392), (497, 392)],                              # farol esq.
        [(520, 387), (700, 390), (735, 386), (740, 390), (712, 401), (520, 398)],      # friso cromado
        [(705, 392), (725, 377), (733, 380), (714, 399)],
        [(733, 497), (735, 488), (790, 476), (805, 440), (812, 431), (834, 433), (838, 450),
         (836, 480), (830, 486), (760, 497)],                                          # moldura do DRL
    ],
    "plus": [
        [(603, 330), (650, 305), (720, 259), (765, 250), (922, 248), (891, 327)],   # para-brisa
        [(918, 258), (991, 249), (1021, 327), (890, 336)],                            # janela dianteira
        [(991, 250), (1066, 264), (1109, 323), (1020, 327)],                           # janela traseira
        [(664, 380), (700, 372), (760, 364), (803, 360), (800, 368), (790, 388), (772, 401),
         (730, 404), (680, 403), (662, 392)],                                          # farol
        [(463, 379), (490, 379), (493, 402), (463, 402)],                              # farol esq.
        [(505, 398), (650, 397), (668, 385), (678, 378), (682, 381), (672, 392), (655, 403),
         (505, 404)],                                                                   # friso cromado
        [(668, 481), (700, 476), (735, 470), (742, 433), (766, 433), (774, 450), (766, 478),
         (745, 483), (700, 489), (668, 490)],                                          # moldura do DRL
    ],
}
# DRL do canto esquerdo: só o filete aceso (bem claro) sai da pintura
LUZ = {
    "hatch": [[(489, 440), (507, 440), (507, 482), (489, 482)]],
    "plus": [[(455, 449), (473, 449), (473, 481), (455, 481)]],
}
# o retrovisor do sedã é da cor do carro: volta para a pintura
DENTRO = {"plus": [[(912, 302), (986, 300), (986, 338), (912, 340)]], "hatch": []}


def sm(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def poli(size, polys, blur):
    mk = Image.new("L", size, 0)
    d = ImageDraw.Draw(mk)
    for p in polys:
        d.polygon(p, fill=255)
    return np.asarray(mk.filter(ImageFilter.GaussianBlur(blur))).astype(np.float32) / 255


def pinta(src, modelo, cor):
    im = Image.open(src).convert("RGBA")
    a = np.asarray(im).astype(np.float32) / 255
    rgb, al = a[..., :3], a[..., 3]
    L = rgb @ np.array([.2126, .7152, .0722], np.float32)
    sat = rgb.max(2) - rgb.min(2)
    paint = al * sm(0.20, 0.38, L) * (1 - sm(0.06, 0.14, sat))
    fora = poli(im.size, FORA[modelo], 1.2)
    dentro = poli(im.size, DENTRO[modelo], 1.5) if DENTRO[modelo] else 0
    luz = poli(im.size, LUZ[modelo], 1) * sm(0.78, 0.90, L)
    fora = np.maximum(fora, luz)
    paint = paint * np.maximum(1 - fora, dentro)
    c, g, spec, soft = CORES[cor]
    c = np.array(c, np.float32)
    Lb = np.asarray(Image.fromarray((L * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1.5)))
    Lb = Lb.astype(np.float32) / 255
    ref = np.median(L[paint > 0.8])
    shade = np.clip((Lb / ref) ** g, 0, 2.2)[..., None]
    body = c[None, None, :] * shade
    body = body + soft * np.clip(Lb / ref - 0.75, 0, 1.5)[..., None]
    hl = sm(0.80, 0.98, L)[..., None] * spec
    out = np.clip(body + hl, 0, 1)
    m = paint[..., None]
    res = rgb * (1 - m) + out * m
    o = np.concatenate([res, al[..., None]], 2)
    return Image.fromarray((o * 255 + .5).astype(np.uint8), "RGBA")


if __name__ == "__main__":
    pinta(sys.argv[1], sys.argv[2], sys.argv[3]).save(sys.argv[4])

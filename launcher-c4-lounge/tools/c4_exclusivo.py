#!/usr/bin/env python3
"""Render da edição exclusiva (./build.sh c4-exclusivo): o C4 Lounge 2013 a 2016 de um cliente.

Preto como na foto de cima do carro dele: rodas diamantadas (fundo preto, face dos raios e borda do aro em
prata usinada, calota preta com o logo prata), neblinas sem a moldura cromada, capas dos retrovisores
vermelhas e o spoiler que ele pôs embaixo do para-choque: uma peça preta brilhante com a borda da frente
vermelha no meio e preta nas pontas. O spoiler é desenhado depois de montar o carro no estúdio, já nas
cores finais da imagem.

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
from onix_estudio import CAR_BOTTOM, CAR_CX, monta  # noqa: E402

AQUI = os.path.dirname(os.path.abspath(__file__))
RECORTE = os.path.join(AQUI, "recortes", "c4l1", "sedan.png")
# mesmo carro, largura e placa do C4 Lounge 2013 a 2016 em carros_render.py
LARGURA = 820
PLACA = ([(280, 452.5), (412.5, 456), (412.5, 494.5), (280, 489)], "C4 LOUNGE")

# Borda de baixo do para-choque, onde o spoiler encaixa (do canto de lá até a caixa de roda), medida no recorte.
PARACHOQUE = [(216, 567), (225, 568.5), (240, 570.5), (260, 571.2), (280, 572.5), (300, 574), (330, 576),
              (360, 578), (400, 580.5), (440, 583.5), (470, 587.3), (500, 590.3), (540, 591.6), (580, 592.6),
              (620, 593.4), (660, 593.8), (700, 593.8), (736, 591.5)]
# A borda vermelha vai do canto de lá até um pouco antes do fim do friso cromado em U, como nas fotos.
VERMELHO_DE, VERMELHO_ATE = 224, 470
# Perfil do spoiler de cima para baixo, em pixels do recorte a partir da borda do para-choque: a fresta, o tampo
# preto da peça e a borda (chanfro, quina com brilho, face da frente e quina de baixo); depois a sombra.
FRESTA, TAMPO, BORDA = 0.7, 4.5, 10.8
SOMBRA = 6.0
# Cor da borda ao longo da altura (0 = em cima, 1 = embaixo): vermelho no meio, preto brilhante nas pontas.
BORDA_V = [0.0, 0.12, 0.2, 0.3, 0.85, 1.0]
BORDA_VERMELHA = [(0.55, 0.10, 0.11), (0.80, 0.22, 0.23), (0.92, 0.42, 0.42), (0.68, 0.06, 0.07),
                  (0.32, 0.018, 0.024), (0.14, 0.008, 0.01)]
BORDA_PRETA = [(0.10, 0.10, 0.11), (0.20, 0.205, 0.22), (0.42, 0.43, 0.46), (0.10, 0.10, 0.115),
               (0.035, 0.035, 0.04), (0.012, 0.012, 0.015)]
# Face das rodas (dentro do pneu) e a calota do centro: frente e trás.
RODAS = [(817, 530, 41, 86), (1150, 488, 25, 62)]
CALOTAS = [(808, 531, 6, 11), (1147, 487, 5, 11)]
# Moldura cromada em L da neblina de cá (no carro dele a caixa da neblina é toda preta).
NEBLINA = [(656, 477), (672, 476), (676, 495), (677, 520), (675, 537), (669, 546), (640, 548), (600, 551),
           (560, 554), (534, 556), (532, 551), (535, 548), (560, 545), (600, 541), (620, 538), (640, 536),
           (657, 530), (655, 515), (653, 495)]
SS = 4  # supersampling do spoiler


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

    # rodas diamantadas: a face dos raios e a borda do aro ficam em prata usinada, o fundo e as laterais dos
    # raios ficam pretos e a calota do centro fica preta com o logo prata
    preto = np.array([0.97, 0.99, 1.03], np.float32)
    Ls = np.asarray(Image.fromarray((L0 * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(0.6)))
    Ls = Ls.astype(np.float32) / 255
    for (cx, cy, rx, ry), (hx, hy, hrx, hry) in zip(RODAS, CALOTAS):
        e = elipse_mask(size, cx, cy, rx, ry)[..., None]
        t = sm(0.10, 0.26, Ls)[..., None]
        prata = np.clip(0.64 + 0.9 * (Ls - 0.15), 0.55, 0.95)[..., None] * preto
        fundo = np.minimum(orig[..., :3] * 0.30, 0.05)
        roda = fundo * (1 - t) + prata * t
        # a borda do aro é usinada em volta toda
        aro = np.clip(e[..., 0] - elipse_mask(size, cx, cy, rx * 0.93, ry * 0.93, blur=0.7), 0, 1)[..., None]
        roda = roda * (1 - aro) + np.clip(0.62 + 0.8 * (Ls - 0.2), 0.55, 0.85)[..., None] * preto * aro
        c = elipse_mask(size, hx, hy, hrx, hry, blur=0.6)[..., None]
        calota = (0.035 + 0.75 * sm(0.22, 0.65, L0))[..., None] * preto
        roda = roda * (1 - c) + calota * c
        # o anel prata em volta da calota
        anel = np.clip(c[..., 0] - elipse_mask(size, hx, hy, hrx * 0.72, hry * 0.8, blur=0.6), 0, 1)[..., None]
        roda = roda * (1 - anel) + np.clip(0.55 + 0.6 * (L0 - 0.3), 0.5, 0.85)[..., None] * preto * anel
        rgb = rgb * (1 - e) + roda * e

    # neblina sem a moldura cromada: vira plástico preto
    mk = Image.new("L", size, 0)
    ImageDraw.Draw(mk).polygon(NEBLINA, fill=255)
    n = (np.asarray(mk.filter(ImageFilter.GaussianBlur(0.8))).astype(np.float32) / 255)[..., None]
    plastico = (0.025 + 0.06 * sm(0.5, 1.0, L0))[..., None] * preto
    rgb = rgb * (1 - n) + plastico * n

    out = np.concatenate([np.clip(rgb, 0, 1), al[..., None]], 2)
    return Image.fromarray((out * 255 + .5).astype(np.uint8), "RGBA")


def para_final(recorte):
    """Leva um ponto do recorte para a imagem final, com a mesma escala e posição que monta() usa."""
    a = np.asarray(recorte)[..., 3]
    sh, sw = a.shape
    ys, xs = np.where(a > 127)
    x0, x1, y1 = xs.min(), xs.max(), ys.max()
    s = LARGURA / (x1 - x0)
    nw, nh = round(sw * s), round(sh * s)
    ox = round(CAR_CX - (x0 + x1) / 2 * s)
    oy = round(CAR_BOTTOM - y1 * s)
    return ox, oy, nw / sw, nh / sh


def spoiler(final, transf):
    """Desenha o spoiler na imagem final (RGB), já nas cores do estúdio."""
    ox, oy, fx, fy = transf
    img = np.asarray(final).astype(np.float32) / 255
    px, py = zip(*PARACHOQUE)
    # área da imagem final que o spoiler e a sombra ocupam
    X0, X1 = int(ox + px[0] * fx) - 2, int(ox + px[-1] * fx) + 3
    Y0, Y1 = int(oy + min(py) * fy) - 2, int(oy + (max(py) + TAMPO + 2 + BORDA + SOMBRA + 2) * fy) + 3
    gy, gx = np.mgrid[Y0 * SS:Y1 * SS, X0 * SS:X1 * SS].astype(np.float32)
    gx, gy = (gx + 0.5) / SS, (gy + 0.5) / SS
    x = (gx - ox) / fx  # de volta para o recorte
    y = (gy - oy) / fy
    base = np.interp(x, px, py)
    t = np.clip((x - px[0]) / (px[-1] - px[0]), 0, 1)
    esp = (0.9 + 0.2 * t) * np.clip(0.55 + 0.45 * (x - px[0]) / 8, 0.55, 1)  # perspectiva e a ponta de lá
    u = (y - base) / esp
    dentro = (x >= px[0]) & (x <= px[-1])
    # a ponta preta de cá avança um pouco mais (degrau no fim da borda vermelha, como nas fotos)
    degrau = 2.0 * sm(VERMELHO_ATE, VERMELHO_ATE + 60, x)
    v = (u - TAMPO - degrau) / BORDA  # 0..1 dentro da borda
    # o fim da borda vermelha é cortado em diagonal
    corte = VERMELHO_ATE - 0.4 * BORDA * np.clip(v, 0, 1)
    verm = ((x >= VERMELHO_DE) & (x <= corte)).astype(np.float32)[..., None]
    brilho = (1 + 0.10 * np.sin(x / 90 * 6.283 + 0.7) + 0.06 * np.sin(x / 37 * 6.283)
              + 0.12 * np.exp(-((x - 400) / 35) ** 2))[..., None]
    reflexo = (1 + 0.25 * np.sin(x / 55 * 6.283 + 1.3))[..., None]  # o tampo preto brilhante reflete o estúdio

    def perfil(cores):
        c = np.array(cores, np.float32)
        vv = np.clip(v, 0, 1)
        return np.stack([np.interp(vv, BORDA_V, c[:, i]) for i in range(3)], -1)

    borda = verm * np.clip(perfil(BORDA_VERMELHA) * brilho, 0, 1) + (1 - verm) * perfil(BORDA_PRETA)
    k = np.clip((u - FRESTA) / (TAMPO + degrau - FRESTA), 0, 1)[..., None]
    tampo = (0.04 + 0.16 * k ** 1.6) * reflexo * np.array([0.95, 0.98, 1.06], np.float32)
    rgb = np.where((u < FRESTA)[..., None], np.float32(0.010), np.where((v < 0)[..., None], tampo, borda))
    # a emenda entre a borda vermelha e a ponta preta
    emenda = np.exp(-((x - corte) / 0.7) ** 2)[..., None] * ((v >= 0) & (v < 1))[..., None]
    rgb = rgb * (1 - 0.85 * emenda)
    cob = ((u >= -0.3) & (v < 1) & dentro).astype(np.float32)[..., None]
    longe = (v - 1) * BORDA / SOMBRA
    som = (np.clip(1 - longe, 0, 1) ** 1.5 * ((v >= 1) & dentro))[..., None] * 0.7

    def reduz(a):
        return a.reshape(a.shape[0] // SS, SS, a.shape[1] // SS, SS, -1).mean((1, 3))

    rgb, cob, som = reduz(rgb * cob), reduz(cob), reduz(som)
    reg = img[Y0:Y1, X0:X1]
    reg = reg * (1 - som)
    reg = reg * (1 - cob) + rgb
    img[Y0:Y1, X0:X1] = reg
    return Image.fromarray((np.clip(img, 0, 1) * 255 + .5).astype(np.uint8))


def main(saida, recorte=None):
    im = exclusivo()
    tmp = recorte or os.path.join(tempfile.mkdtemp(), "exclusivo.png")
    im.save(tmp)
    quad, texto = PLACA
    final = monta(tmp, False, quad, LARGURA, texto, bandeira=True)
    spoiler(final, para_final(im)).save(saida, quality=88, optimize=True)
    print(saida, "ok")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)

#!/usr/bin/env python3
"""Monta as imagens do Onix (edição ./build.sh onix) no mesmo estúdio escuro do render do C4.

Entrada: recortes PNG (fundo transparente) de fotos com licença livre, um por geração.
Os recortes saem do rembg (modelo birefnet-general); os créditos estão em
app/edicoes/onix/CREDITOS.txt.

    python3 tools/onix_estudio.py <pasta dos recortes> <pasta de saída>

Saída: garage_render_on.jpg / garage_render_off.jpg (a primeira geração) e
garage_render_on_<chave>.jpg / garage_render_off_<chave>.jpg das outras. Sem faróis
acesos/apagados: on e off são a mesma imagem.
"""
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

sys.path.insert(0, __file__.rsplit('/', 1)[0])
W, H = 1280, 720
CAR_W = 820
CAR_CX, CAR_BOTTOM = 798, 586

# chave, arquivo, espelhar (o carro olha para a esquerda, como o C4), placa (4 cantos no recorte
# já espelhado: sup.esq, sup.dir, inf.dir, inf.esq), largura na tela (de lado parece menor)
CARROS = [
    ("g2", "g2.png", True, [(17, 283), (57, 287), (57, 321), (17, 319)], 880),
    ("g2plus", "g2plus.png", False, [(22, 392), (91, 414), (89, 476), (22, 454)], 700),
    ("g3plus", "g3plus.png", False, [(65, 321), (110, 337), (107, 394), (64, 377)], 740),
    ("g1", "g1.png", True, [(64, 368), (140, 371), (136, 416), (64, 410)], 800),
    ("g1b", "g1b.png", False, [(36, 458), (94, 458), (94, 498), (36, 498)], 820),
]
PRIMEIRO = "g2"

FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"


def placa(texto="ONIX", w=520, h=160, bandeira=False):
    """Placa Mercosul com o nome do carro (nunca uma placa real). Texto largo é estreitado para caber."""
    im = Image.new("RGB", (w, h), (246, 246, 246))
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, w, int(h * 0.24)), fill=(18, 56, 160))
    f1 = ImageFont.truetype(FONT, int(h * 0.15))
    d.text((w / 2, h * 0.12), "BRASIL", font=f1, fill="white", anchor="mm")
    if bandeira:
        bx0, by0, bx1, by1 = w * 0.86, h * 0.035, w * 0.955, h * 0.205
        d.rectangle((bx0, by0, bx1, by1), fill=(0, 146, 63))
        mx, my = (bx0 + bx1) / 2, (by0 + by1) / 2
        d.polygon([(bx0 + 3, my), (mx, by0 + 2), (bx1 - 3, my), (mx, by1 - 2)], fill=(254, 221, 0))
        rr = (by1 - by0) * 0.26
        d.ellipse((mx - rr, my - rr, mx + rr, my + rr), fill=(0, 39, 118))
    f2 = ImageFont.truetype(FONT, int(h * 0.56))
    tw = d.textlength(texto, font=f2)
    if tw <= w * 0.86:
        d.text((w / 2, h * 0.62), texto, font=f2, fill=(20, 20, 20), anchor="mm")
    else:
        # como o setTextScaleX do app: a mesma altura, mais estreito
        lay = Image.new("L", (int(tw) + 20, h), 0)
        ImageDraw.Draw(lay).text((lay.width / 2, h * 0.62), texto, font=f2, fill=255, anchor="mm")
        lay = lay.resize((int(w * 0.86), h), Image.LANCZOS)
        im.paste((20, 20, 20), (int(w * 0.07), 0), lay)
    d.rectangle((0, 0, w - 1, h - 1), outline=(30, 30, 30), width=6)
    return im


def coeffs(dst, src):
    """Coeficientes de Image.transform(PERSPECTIVE) que levam o quadrilátero dst ao src."""
    A, b = [], []
    for (x, y), (u, v) in zip(dst, src):
        A += [[x, y, 1, 0, 0, 0, -u * x, -u * y], [0, 0, 0, x, y, 1, -v * x, -v * y]]
        b += [u, v]
    return np.linalg.solve(np.array(A, float), np.array(b, float)).tolist()


def studio():
    gy, gx = np.mgrid[0:H, 0:W].astype(np.float32)
    r = np.sqrt((gx - CAR_CX) ** 2 + (gy - 432) ** 2) / 960
    c0, c1, c2 = [np.array(c, np.float32) / 255 for c in ((0x16, 0x21, 0x2B), (0x0C, 0x12, 0x18), (0x06, 0x09, 0x0C))]
    t1 = np.clip(r / 0.5, 0, 1)[..., None]
    t2 = np.clip((r - 0.5) / 0.5, 0, 1)[..., None]
    bg = np.where(r[..., None] < 0.5, c0 * (1 - t1) + c1 * t1, c1 * (1 - t2) + c2 * t2)
    spot = np.clip(1 - np.sqrt(((gx - CAR_CX) / 540) ** 2 + ((gy - 400) / 240) ** 2), 0, 1) ** 1.6
    bg = bg + spot[..., None] * np.array([0.62, 0.85, 1.0], np.float32) * 0.11
    floor = np.clip(1 - np.sqrt(((gx - CAR_CX) / 600) ** 2 + ((gy - CAR_BOTTOM) / 70) ** 2), 0, 1) ** 1.4
    bg = bg + floor[..., None] * np.array([0.47, 0.67, 0.82], np.float32) * 0.10
    return bg


def monta(src, mirror, quad, car_w, texto="ONIX", bandeira=False):
    im = Image.open(src).convert("RGBA")
    if mirror:
        im = im.transpose(Image.FLIP_LEFT_RIGHT)
    if quad:
        pl = placa(texto, bandeira=bandeira).convert("RGBA")
        pw, ph = pl.size
        c = coeffs(quad, [(0, 0), (pw, 0), (pw, ph), (0, ph)])
        warped = pl.transform(im.size, Image.PERSPECTIVE, c, Image.BICUBIC)
        a = np.asarray(warped).astype(np.float32) / 255
        rgb = a[..., :3] * 0.82  # a placa não pode brilhar mais que a lataria
        mk = Image.new("L", im.size, 0)
        ImageDraw.Draw(mk).polygon(quad, fill=255)
        mk = np.asarray(mk.filter(ImageFilter.GaussianBlur(0.7))).astype(np.float32)[..., None] / 255
        base = np.asarray(im).astype(np.float32) / 255
        base[..., :3] = base[..., :3] * (1 - mk) + rgb * mk
        im = Image.fromarray((base * 255 + .5).astype(np.uint8), "RGBA")
    a = np.asarray(im).astype(np.float32) / 255
    rgb, m = a[..., :3], a[..., 3]
    sh, sw = m.shape
    ys, xs = np.where(m > 0.5)
    # Luz de estúdio: um pouco mais escuro e frio que a foto de rua, com o baixo do carro mais escuro.
    lum = rgb @ np.array([0.2126, 0.7152, 0.0722], np.float32)
    rgb = rgb * 0.9
    rgb = rgb * np.array([0.96, 0.99, 1.04], np.float32)
    yy = np.mgrid[0:sh, 0:sw][0].astype(np.float32)
    y0, y1 = ys.min(), ys.max()
    low = np.clip((yy - (y0 + 0.62 * (y1 - y0))) / (0.38 * (y1 - y0)), 0, 1)[..., None]
    rgb = rgb * (1 - 0.35 * low)
    rgb = np.clip((rgb - 0.5) * 1.06 + 0.5, 0, 1)

    x0, x1 = xs.min(), xs.max()
    s = car_w / (x1 - x0)
    nw, nh = round(sw * s), round(sh * s)
    ox = round(CAR_CX - (x0 + x1) / 2 * s)
    oy = round(CAR_BOTTOM - y1 * s)
    bg = studio()
    shadow = Image.new("L", (W, H), 0)
    ImageDraw.Draw(shadow).ellipse((CAR_CX - car_w * 0.47, CAR_BOTTOM - 24, CAR_CX + car_w * 0.47, CAR_BOTTOM + 12), fill=235)
    sa = np.asarray(shadow.filter(ImageFilter.GaussianBlur(16))).astype(np.float32)[..., None] / 255
    bg = bg * (1 - sa * 0.9)

    car = Image.fromarray((rgb * 255 + .5).astype(np.uint8)).resize((nw, nh), Image.LANCZOS)
    mk = Image.fromarray((m * 255 + .5).astype(np.uint8)).resize((nw, nh), Image.LANCZOS)
    cc = Image.new("RGB", (W, H)); cc.paste(car, (ox, oy))
    mc = Image.new("L", (W, H), 0); mc.paste(mk, (ox, oy))
    mm = np.asarray(mc).astype(np.float32)[..., None] / 255
    out = bg * (1 - mm) + np.asarray(cc).astype(np.float32) / 255 * mm
    return Image.fromarray((np.clip(out, 0, 1) * 255 + .5).astype(np.uint8))


def main(srcdir, outdir):
    for key, f, mirror, quad, car_w in CARROS:
        im = monta(f"{srcdir}/{f}", mirror, quad, car_w)
        names = ["garage_render_on", "garage_render_off"] if key == PRIMEIRO else [f"garage_render_on_{key}", f"garage_render_off_{key}"]
        for n in names:
            im.save(f"{outdir}/{n}.jpg", quality=88, optimize=True)
        print(key, "ok")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])

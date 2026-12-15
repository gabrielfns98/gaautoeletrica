"""Camadas de personalização do render do carro (PNG com transparência, 1280×720).

Uso: python3 acessorios.py render_on_fonte.png mascara.png luzes.json render_off.jpg render_on.jpg saida/

O app desenha as camadas por cima do render (qualquer cor da pintura), porque elas só cobrem
peças que não foram pintadas: cromados, vidros, rodas e faróis de milha.
  car_mod_cromo_off/on.png   cromados da frente em preto brilhante
  car_mod_rodas_prata.png    rodas diamantadas (o render vem com as rodas pretas)
  car_mod_vidro.png          vidro escuro (insulfilm)
  car_mod_led.png            faixa de LED nos faróis de milha (só com os faróis acesos)
  car_mod_teto.png           teto solar (vidro escuro na frente do teto, acima do para-brisa)
"""
import sys, json, os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 1280, 720
CAR_W, CAR_CX, CAR_BOTTOM = 820, 798, 586   # os mesmos de ../render_farois.py


def smooth(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def lum(a):
    return a @ np.array([0.2126, 0.7152, 0.0722], np.float32)


def poly_mask(polys, blur=0.0):
    im = Image.new("L", (W, H), 0)
    d = ImageDraw.Draw(im)
    for p in polys:
        d.polygon(p, fill=255)
    if blur:
        im = im.filter(ImageFilter.GaussianBlur(blur))
    return np.asarray(im).astype(np.float32) / 255


def save(rgb, alpha, path):
    alpha = np.clip(alpha, 0, 1)
    alpha = np.where(alpha < 1.5 / 255, 0, alpha)
    rgb = np.clip(rgb, 0, 1) * (alpha > 0)[..., None]   # fora da peça: zero (o PNG fica pequeno)
    out = np.dstack([rgb, alpha])
    Image.fromarray((out * 255 + .5).astype(np.uint8), "RGBA").save(path, optimize=True)


def main(src, maskp, lightsp, offp, onp, outdir):
    os.makedirs(outdir, exist_ok=True)
    off = np.asarray(Image.open(offp).convert("RGB")).astype(np.float32) / 255
    on = np.asarray(Image.open(onp).convert("RGB")).astype(np.float32) / 255

    # --- cromados da frente (medidos no render de 1280×720)
    region = poly_mask([
        # friso de cima + duplo chevron + friso de baixo (para antes do farol, que acende)
        [(444, 368), (540, 366), (563, 357), (588, 357), (602, 367), (700, 366),
         (702, 384), (694, 401), (600, 403), (575, 401), (555, 403), (444, 403)],
        # moldura do farol de milha direito (anel: sem a lente)
        [(704, 448), (745, 441), (812, 436), (823, 442), (826, 500), (816, 509), (735, 511), (704, 508)],
        # moldura do farol de milha esquerdo
        [(390, 440), (402, 446), (420, 455), (432, 470), (434, 505), (420, 507), (392, 503)],
        # friso fino embaixo da grade
        [(440, 413), (700, 409), (712, 417), (700, 428), (440, 429)],
        # friso do para-choque de baixo
        [(428, 508), (560, 507), (690, 512), (700, 524), (690, 530), (430, 531)],
    ], 0.8)
    lens = poly_mask([
        [(728, 456), (790, 449), (806, 449), (808, 494), (737, 498), (726, 488)],
        [(392, 452), (416, 458), (418, 490), (393, 492)],
    ], 1.2)
    region = region * (1 - lens)

    def black_chrome(a):
        L = lum(a)
        w = region * smooth(0.15, 0.34, L)
        # preto brilhante: escuro, mas o reflexo continua desenhando a peça
        rgb = (0.025 + 0.20 * L ** 1.25)[..., None] * np.array([1.0, 1.02, 1.06], np.float32)
        return rgb, w

    for name, a in (("off", off), ("on", on)):
        rgb, w = black_chrome(a)
        save(rgb, w, os.path.join(outdir, f"car_mod_cromo_{name}.png"))

    # --- posição do render fonte na tela (a mesma conta de ../render_farois.py)
    im = Image.open(src).convert("RGB")
    sw, sh = im.size
    a = np.asarray(im).astype(np.float32) / 255
    m = np.asarray(Image.open(maskp).convert("RGBA").getchannel("A")).astype(np.float32) / 255
    mi = Image.fromarray((m * 255).astype(np.uint8)).filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(0.8))
    m = np.minimum(m, np.asarray(mi).astype(np.float32) / 255)
    ys, xs = np.where(m > 0.5)
    x0, x1, y1 = xs.min(), xs.max(), ys.max()
    s = CAR_W / (x1 - x0)
    nw, nh = round(sw * s), round(sh * s)
    ox = round(CAR_CX - (x0 + x1) / 2 * s)
    oy = round(CAR_BOTTOM - y1 * s)

    def to_screen(x, y):
        return (ox + x * s, oy + y * s)

    # --- rodas diamantadas: o render fonte, sem o escurecimento, dentro do aro
    spec = json.load(open(lightsp))
    big = Image.fromarray((a * 255 + .5).astype(np.uint8)).resize((nw, nh), Image.LANCZOS)
    canvas = Image.new("RGB", (W, H))
    canvas.paste(big, (ox, oy))
    srcs = np.asarray(canvas).astype(np.float32) / 255
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    wa = np.zeros((H, W), np.float32)
    for R in spec.get("rodas", []):
        cx, cy = to_screen(R["x"], R["y"])
        d = np.sqrt(((xx - cx) / (R["rx"] * s)) ** 2 + ((yy - cy) / (R["ry"] * s)) ** 2)
        wa = np.maximum(wa, 1 - smooth(0.85, 1.05, d))
    save(srcs, wa, os.path.join(outdir, "car_mod_rodas_prata.png"))

    # --- vidros (polígonos de pintar_render.py, em coordenadas da metade do render fonte)
    half = [
        [(183, 138), (235, 88), (300, 52), (440, 40), (562, 40), (548, 66), (522, 104), (506, 141), (380, 139), (260, 141)],
        [(548, 70), (592, 46), (690, 50), (742, 95), (744, 126), (655, 134), (560, 146)],
    ]
    gpolys = [[to_screen(x * 2, y * 2) for x, y in p] for p in half]
    g = poly_mask(gpolys, 2.0)
    # só o vidro em si (escuro e sem cor); a moldura e a carroceria ficam
    L = lum(off)
    sat = off.max(2) - off.min(2)
    g = g * (sat < 0.12) * (1 - smooth(0.45, 0.7, L))
    save(np.zeros((H, W, 3), np.float32), g * 0.62, os.path.join(outdir, "car_mod_vidro.png"))

    # --- faixa de LED nos faróis de milha (por baixo e subindo pela lateral)
    core = Image.new("L", (W, H), 0)
    d = ImageDraw.Draw(core)
    right = [(733, 503), (770, 502), (800, 500), (812, 495), (816, 482), (817, 462), (815, 446)]
    left = [(395, 498), (410, 499), (424, 497), (428, 488), (429, 470)]
    for line in (right, left):
        d.line(line, fill=255, width=3, joint="curve")
    c = np.asarray(core.filter(ImageFilter.GaussianBlur(0.7))).astype(np.float32) / 255
    halo = np.asarray(core.filter(ImageFilter.GaussianBlur(7))).astype(np.float32) / 255
    alpha = np.clip(c * 1.0 + halo * 1.6, 0, 1)
    rgb = np.ones((H, W, 3), np.float32) * np.array([0.92, 0.96, 1.0], np.float32)
    save(rgb, alpha, os.path.join(outdir, "car_mod_led.png"))

    # --- teto solar: neste ângulo o teto aparece de lado, numa faixa de ~8 px acima do
    # para-brisa (a largura do carro é a horizontal, o comprimento sobe na imagem).
    # O vidro fica na frente do teto, centrado, ocupando ~60% da largura.
    big = 8
    tm = Image.new("L", (W * big, H * big), 0)
    td = ImageDraw.Draw(tm)
    quad = [(793, 204.2), (904, 203.2), (899, 198.6), (802, 199.6)]
    td.polygon([(x * big, y * big) for x, y in quad], fill=255)
    tm = tm.resize((W, H), Image.LANCZOS).filter(ImageFilter.GaussianBlur(0.35))
    t = np.asarray(tm).astype(np.float32) / 255
    # vidro escuro, com o reflexo do céu mais claro na parte de trás (em cima)
    v = np.clip((204.2 - yy) / 5.6, 0, 1)
    glass = (0.05 + 0.20 * v ** 2.2)[..., None] * np.array([0.92, 1.0, 1.1], np.float32)
    # borracha da moldura: contorno escuro em volta do vidro
    edge = np.asarray(tm.filter(ImageFilter.MaxFilter(3))).astype(np.float32) / 255
    alpha = np.maximum(t, edge * 0.55)
    rgb = glass * (t / np.maximum(alpha, 1e-3))[..., None] + 0.02 * (1 - t / np.maximum(alpha, 1e-3))[..., None]
    save(rgb, alpha, os.path.join(outdir, "car_mod_teto.png"))
    print("ok", s, ox, oy)


if __name__ == "__main__":
    main(*sys.argv[1:7])

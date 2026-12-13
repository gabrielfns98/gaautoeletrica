"""Monta as imagens do visual "render 3D" com faróis acesos e apagados.

Uso: python3 render_farois.py render.jpg mascara.png luzes.json saida_dir java_out

- render.jpg: o render do carro em fundo preto (qualquer tamanho).
- mascara.png: máscara do carro (canal alfa), do mesmo tamanho (rembg).
- luzes.json: {"luzes": [{"x":..,"y":..,"rx":..,"ry":..,"glow":..,"forca":..}],
               "rodas": [{"x":..,"y":..,"rx":..,"ry":..}]} em pixels do render.
  As rodas viram preto brilhante (como as do carro de verdade), mantendo os reflexos.
Gera saida_dir/garage_render_on.jpg e garage_render_off.jpg (1280×720, alinhadas)
e o RenderSpec.java com a área do carro e o centro de cada luz na grade 1280×720.
"""
import json, sys
import numpy as np
from PIL import Image, ImageFilter

W, H = 1280, 720
# O carro fica à direita, livre: os cartões vão numa coluna à esquerda (x até ~330)
# e a barra de apps começa em y = 602.
CAR_W = 820
CAR_CX, CAR_BOTTOM = 798, 586


def smooth(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def main(src, maskp, lightsp, outdir, javap):
    im = Image.open(src).convert("RGB")
    sw, sh = im.size
    a = np.asarray(im).astype(np.float32) / 255
    m = np.asarray(Image.open(maskp).convert("RGBA").getchannel("A")).astype(np.float32) / 255
    # Fundo do render (branco ou preto): tira a cor dele das bordas semitransparentes,
    # senão sobra um contorno claro em volta do carro no fundo escuro.
    border = np.concatenate([a[:8].reshape(-1, 3), a[-8:].reshape(-1, 3), a[:, :8].reshape(-1, 3), a[:, -8:].reshape(-1, 3)])
    bgc = np.median(border, axis=0)
    mi = Image.fromarray((m * 255).astype(np.uint8)).filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(0.8))
    m = np.minimum(m, np.asarray(mi).astype(np.float32) / 255)
    am = np.clip(m, 1e-3, 1)[..., None]
    edge = ((m > 0.02) & (m < 0.98))[..., None]
    a = np.where(edge, np.clip((a - (1 - am) * bgc) / am, 0, 1), a)

    spec = json.load(open(lightsp))
    lights = spec["luzes"] if isinstance(spec, dict) else spec
    wheels = spec.get("rodas", []) if isinstance(spec, dict) else []

    # --- rodas pretas: dentro do aro, o prateado vira preto brilhante.
    lum0 = a @ np.array([0.2126, 0.7152, 0.0722], np.float32)
    yy0, xx0 = np.mgrid[0:sh, 0:sw].astype(np.float32)
    for R in wheels:
        d = np.sqrt(((xx0 - R["x"]) / R["rx"]) ** 2 + ((yy0 - R["y"]) / R["ry"]) ** 2)
        wgt = (1 - smooth(0.85, 1.05, d))[..., None]
        black = (0.04 + 0.42 * lum0 ** 2.2)[..., None] * np.array([1.0, 1.02, 1.06], np.float32)
        a = a * (1 - wgt) + np.minimum(a, black) * wgt

    # --- versão apagada: dentro de cada luz, as partes claras viram vidro escuro.
    lum = a @ np.array([0.2126, 0.7152, 0.0722], np.float32)
    yy, xx = np.mgrid[0:sh, 0:sw].astype(np.float32)
    off = a.copy()
    glass = np.array([0.085, 0.095, 0.11], np.float32)
    for L in lights:
        d = np.sqrt(((xx - L["x"]) / L["rx"]) ** 2 + ((yy - L["y"]) / L["ry"]) ** 2)
        wgt = 1 - smooth(0.75, 1.15, d)                       # dentro da elipse da lâmpada
        hi = smooth(0.18, 0.75, lum) * wgt                     # só o que está aceso
        k = (hi * 0.92)[..., None]
        off = off * (1 - k) + (glass * (0.6 + 0.8 * off.mean(axis=2, keepdims=True))) * k
        # brilho espalhado em volta (para-choque, chão): tira o azulado
        g = L.get("glow", 0)
        if g:
            dg = np.sqrt(((xx - L["x"]) / (L["rx"] * g)) ** 2 + ((yy - L["y"]) / (L["ry"] * g)) ** 2)
            halo = (1 - smooth(0.3, 1.0, dg)) * (1 - wgt) * smooth(0.12, 0.5, lum)
            off = off * (1 - 0.55 * halo[..., None])

    # --- posição na tela
    ys, xs = np.where(m > 0.5)
    x0, x1, y0, y1 = xs.min(), xs.max(), ys.min(), ys.max()
    s = CAR_W / (x1 - x0)
    nw, nh = round(sw * s), round(sh * s)
    ox = round(CAR_CX - (x0 + x1) / 2 * s)
    oy = round(CAR_BOTTOM - y1 * s)

    # --- fundo de estúdio (o mesmo do visual recortado)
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
    # sombra embaixo do carro
    sh_img = Image.new("L", (W, H), 0)
    from PIL import ImageDraw
    ImageDraw.Draw(sh_img).ellipse((CAR_CX - CAR_W * 0.47, CAR_BOTTOM - 22, CAR_CX + CAR_W * 0.47, CAR_BOTTOM + 14), fill=235)
    sh_a = np.asarray(sh_img.filter(ImageFilter.GaussianBlur(16))).astype(np.float32)[..., None] / 255
    bg = bg * (1 - sh_a * 0.9)

    def place(arr):
        big = Image.fromarray((np.clip(arr, 0, 1) * 255 + .5).astype(np.uint8)).resize((nw, nh), Image.LANCZOS)
        canvas = Image.new("RGB", (W, H))
        canvas.paste(big, (ox, oy))
        return np.asarray(canvas).astype(np.float32) / 255

    mk = Image.fromarray((m * 255).astype(np.uint8)).resize((nw, nh), Image.LANCZOS)
    mcan = Image.new("L", (W, H), 0)
    mcan.paste(mk, (ox, oy))
    mm = np.asarray(mcan.filter(ImageFilter.GaussianBlur(0.6))).astype(np.float32)[..., None] / 255

    for name, arr in (("on", a), ("off", off)):
        car = place(arr)
        out = bg * (1 - mm) + car * mm
        Image.fromarray((np.clip(out, 0, 1) * 255 + .5).astype(np.uint8)).save(
            f"{outdir}/garage_render_{name}.jpg", quality=90, optimize=True)

    def tx(x): return ox + x * s
    def ty(y): return oy + y * s
    box = (tx(x0) - 10, ty(y0) - 10, tx(x1) + 10, ty(y1) + 10)
    ls = []
    for L in lights:
        ls.append("%.1ff, %.1ff, %.1ff, %.2ff" % (tx(L["x"]), ty(L["y"]), max(L["rx"], L["ry"]) * s * L.get("bloom", 2.4), L.get("forca", 1.0)))
    java = f"""package br.com.gaautoeletrica.c4launcher;

/** Gerado por tools/render_farois.py: posições no render 3D, na grade de 1280×720. */
final class RenderSpec {{
    private RenderSpec() {{}}

    /** Área do carro (toque acende/apaga os faróis). */
    static final float CAR_L = {box[0]:.1f}f, CAR_T = {box[1]:.1f}f, CAR_R = {box[2]:.1f}f, CAR_B = {box[3]:.1f}f;

    /** Cada luz: x, y, raio do brilho, força (0–1). */
    static final float[] LIGHTS = {{
            {(",\n            ").join(ls)},
    }};
}}
"""
    open(javap, "w").write(java)
    print("carro na tela:", [round(v) for v in box], "escala", round(s, 3))


if __name__ == "__main__":
    main(*sys.argv[1:6])

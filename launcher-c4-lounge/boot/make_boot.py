"""
Gera a tela de inicialização da central no visual do launcher:
  - logo parado (logo-1280x720.png/.jpg/.bmp), para centrais que aceitam trocar o logo
  - bootanimation.zip (animação de boot do Android; precisa de root para instalar)
  - preview.mp4 (só para ver como fica)

Uso: python3 boot/make_boot.py [--cor 3FA9F5] [--largura 1280 --altura 720]
Precisa de Pillow; o vídeo de prévia precisa do ffmpeg.
"""
import argparse
import math
import os
import shutil
import subprocess
import tempfile
import zipfile

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
FONTS = os.path.join(HERE, "..", "app", "assets", "fonts")

ap = argparse.ArgumentParser()
ap.add_argument("--cor", default="3FA9F5", help="cor de destaque em hexadecimal (padrão: azul do launcher)")
ap.add_argument("--largura", type=int, default=1280)
ap.add_argument("--altura", type=int, default=720)
ap.add_argument("--fps", type=int, default=30)
args = ap.parse_args()

W, H, FPS = args.largura, args.altura, args.fps
SS = 2  # supersampling para bordas suaves
ACCENT = tuple(int(args.cor[i:i + 2], 16) for i in (0, 2, 4))
BG_TOP, BG_BOTTOM = (12, 16, 21), (5, 7, 10)
TEXT, DIM, FAINT, TRACK = (242, 245, 248), (139, 151, 163), (86, 97, 108), (36, 45, 55)

k = min(W / 1280, H / 720)  # escala para outras resoluções
CX, CY, R = W / 2, H * 0.455, 205 * k
START, SWEEP = 135, 270  # mostrador de 270°, aberto embaixo


def font(name, size):
    return ImageFont.truetype(os.path.join(FONTS, name), int(size * SS))


F_BIG = font("Saira-Bold.ttf", 150 * k)
F_MODEL = font("Saira-Bold.ttf", 34 * k)
F_SMALL = font("Saira-Light.ttf", 20 * k)


def background():
    g = Image.new("RGB", (1, H * SS))
    for y in range(H * SS):
        t = y / (H * SS - 1)
        g.putpixel((0, y), tuple(int(BG_TOP[i] + (BG_BOTTOM[i] - BG_TOP[i]) * t) for i in range(3)))
    img = g.resize((W * SS, H * SS))
    d = ImageDraw.Draw(img)
    for y in range(0, H * SS, 4 * SS):  # textura de linhas, igual ao launcher
        d.line([(0, y), (W * SS, y)], fill=(16, 20, 26))
    return img


BG = background()


def ease_out(t):
    return 1 - (1 - t) ** 3


def ease_in_out(t):
    return 3 * t * t - 2 * t * t * t


def clamp(t):
    return max(0.0, min(1.0, t))


def text_center(d, xy, s, f, fill, spacing=0.0):
    """Texto centralizado com espaçamento entre letras (em fração do tamanho da fonte)."""
    if spacing == 0:
        w = d.textlength(s, font=f)
        d.text((xy[0] - w / 2, xy[1]), s, font=f, fill=fill)
        return
    extra = f.size * spacing
    widths = [d.textlength(c, font=f) for c in s]
    total = sum(widths) + extra * (len(s) - 1)
    x = xy[0] - total / 2
    for c, cw in zip(s, widths):
        d.text((x, xy[1]), c, font=f, fill=fill)
        x += cw + extra


def mix(c, a):
    """Cor c com opacidade a sobre o fundo escuro (aproximação para texto)."""
    return tuple(int(BG_TOP[i] + (c[i] - BG_TOP[i]) * a) for i in range(3))


def frame(level, text_alpha, sub_alpha, glow, fade):
    """level: 0..1 do ponteiro; text_alpha: C4/LOUNGE; sub_alpha: TENDANCE; glow: brilho; fade: entrada do preto."""
    img = BG.copy()
    s = SS
    cx, cy, r = CX * s, CY * s, R * s
    box = [cx - r, cy - r, cx + r, cy + r]
    width = int(22 * k * s)

    # brilho atrás do arco aceso
    if glow > 0 and level > 0:
        layer = Image.new("RGB", img.size, (0, 0, 0))
        ld = ImageDraw.Draw(layer)
        ld.arc(box, START, START + SWEEP * level, fill=tuple(int(c * glow) for c in ACCENT), width=width * 3)
        layer = layer.filter(ImageFilter.GaussianBlur(28 * k * s))
        img = ImageChops.screen(img, layer.point(lambda v: int(v * 0.55)))

    d = ImageDraw.Draw(img)
    d.arc(box, START, START + SWEEP, fill=TRACK, width=width)
    if level > 0:
        d.arc(box, START, START + SWEEP * level, fill=ACCENT, width=width)

    # marcações do mostrador
    for i in range(28):
        a = math.radians(START + SWEEP * i / 27)
        big = i % 3 == 0
        r1 = r - width * 1.1
        r2 = r1 - (18 if big else 9) * k * s
        lit = i / 27 <= level + 1e-6 and level > 0
        col = ACCENT if lit else ((70, 82, 95) if big else (46, 56, 67))
        d.line([(cx + math.cos(a) * r1, cy + math.sin(a) * r1), (cx + math.cos(a) * r2, cy + math.sin(a) * r2)],
               fill=col, width=int((3 if big else 2) * k * s))

    # ponta do ponteiro: um ponto claro na ponta do arco aceso
    if level > 0:
        a = math.radians(START + SWEEP * level)
        px, py = cx + math.cos(a) * r, cy + math.sin(a) * r
        pr = width * 0.75
        d.ellipse([px - pr, py - pr, px + pr, py + pr], fill=(255, 255, 255))

    if text_alpha > 0:
        text_center(d, (cx, cy - 105 * k * s), "C4", F_BIG, mix(TEXT, text_alpha))
        text_center(d, (cx, cy + 92 * k * s), "LOUNGE", F_MODEL, mix(ACCENT, text_alpha), spacing=0.32)
    if sub_alpha > 0:
        text_center(d, (cx, cy + r + 62 * k * s), "TENDANCE  ·  2014", F_SMALL, mix(DIM, sub_alpha), spacing=0.45)

    img = img.resize((W, H), Image.LANCZOS)
    if fade < 1:
        img = Image.blend(Image.new("RGB", (W, H), (0, 0, 0)), img, fade)
    return img


def intro(t):
    """Parte 1 (toca uma vez, 3 s): entra, varre até o fim, volta, nome aparece."""
    fade = ease_out(clamp(t / 0.35))
    if t < 0.3:
        level = 0
    elif t < 1.2:
        level = ease_in_out((t - 0.3) / 0.9)          # sobe até o fim
    elif t < 1.45:
        level = 1
    elif t < 2.25:
        level = 1 - ease_in_out((t - 1.45) / 0.8) * 0.82  # volta e para em 18%
    else:
        level = 0.18
    text_alpha = ease_out(clamp((t - 1.5) / 0.6))
    sub_alpha = ease_out(clamp((t - 2.0) / 0.6))
    return frame(level, text_alpha, sub_alpha, glow=1.0, fade=fade)


def loop(t, period=1.6):
    """Parte 2 (repete até o Android terminar de carregar): brilho pulsando."""
    p = 0.5 - 0.5 * math.cos(2 * math.pi * t / period)
    return frame(0.18, 1, 1, glow=0.35 + 0.65 * p, fade=1)


def main():
    out = HERE
    work = tempfile.mkdtemp()
    try:
        n_intro, n_loop = int(3.0 * FPS), int(1.6 * FPS)
        for part, n, fn in (("part0", n_intro, intro), ("part1", n_loop, loop)):
            os.makedirs(os.path.join(work, part))
            for i in range(n):
                fn(i / FPS).save(os.path.join(work, part, f"{i:03d}.png"), optimize=True)
            print(part, n, "quadros")

        with open(os.path.join(work, "desc.txt"), "w", newline="\n") as f:
            # largura altura fps / p <repetições> <pausa> <pasta>; 0 = repete até o boot terminar
            f.write(f"{W} {H} {FPS}\np 1 0 part0\np 0 0 part1\n")

        # O Android exige o zip SEM compressão.
        zpath = os.path.join(out, "bootanimation.zip")
        with zipfile.ZipFile(zpath, "w", zipfile.ZIP_STORED) as z:
            z.write(os.path.join(work, "desc.txt"), "desc.txt")
            for part in ("part0", "part1"):
                for name in sorted(os.listdir(os.path.join(work, part))):
                    z.write(os.path.join(work, part, name), f"{part}/{name}")
        print("bootanimation.zip", os.path.getsize(zpath) // 1024, "KB")

        logo = frame(0.18, 1, 1, glow=0.7, fade=1)
        base = os.path.join(out, f"logo-{W}x{H}")
        logo.save(base + ".png", optimize=True)
        logo.save(base + ".jpg", quality=95)
        logo.save(base + ".bmp")  # BMP 24 bits: formato que algumas centrais pedem
        print("logos ok")

        if shutil.which("ffmpeg"):
            seq = os.path.join(work, "seq")
            os.makedirs(seq)
            i = 0
            for part, reps in (("part0", 1), ("part1", 2)):
                names = sorted(os.listdir(os.path.join(work, part)))
                for _ in range(reps):
                    for name in names:
                        shutil.copy(os.path.join(work, part, name), os.path.join(seq, f"{i:04d}.png"))
                        i += 1
            subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-framerate", str(FPS),
                            "-i", os.path.join(seq, "%04d.png"), "-pix_fmt", "yuv420p",
                            "-vcodec", "libx264", "-crf", "20", os.path.join(out, "preview.mp4")], check=True)
            print("preview.mp4 ok")
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    main()

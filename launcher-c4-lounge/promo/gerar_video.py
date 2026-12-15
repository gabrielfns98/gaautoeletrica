#!/usr/bin/env python3
# Promo vertical 1080x1920 do C4 Lounge Launcher. Uso: make.py <repo_launcher_dir> <out.mp4> [frame_preview_seconds...]
import sys, math, subprocess
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageChops

ROOT = sys.argv[1]; OUT = sys.argv[2]
PREVIEW = [float(x) for x in sys.argv[3:]]
W, H, FPS = 1080, 1920, 30
ACC = (77, 150, 255)
FD = '/usr/share/fonts/opentype/inter/'
def F(name, size): return ImageFont.truetype(FD + name, size)
f_kick = F('Inter-Bold.otf', 30)
f_head = F('InterDisplay-Bold.otf', 76)
f_big = F('InterDisplay-ExtraBold.otf', 104)
f_sub = F('Inter-Medium.otf', 38)
f_small = F('Inter-Medium.otf', 27)
f_chip = F('Inter-SemiBold.otf', 30)
f_item = F('Inter-SemiBold.otf', 40)

def ease(t): t = max(0., min(1., t)); return 1 - (1 - t) ** 3
def ease_io(t): t = max(0., min(1., t)); return t * t * (3 - 2 * t)
def clamp01(t): return max(0., min(1., t))

def load(p, size=None):
    im = Image.open(ROOT + '/' + p).convert('RGB')
    if size: im = im.resize(size, Image.LANCZOS)
    return im

# ---------- telas (base 2560x1440) ----------
HI = (2560, 1440)
SCR = {
 'painel': load('telas/previa-estilos/painel-atual-2.9.17.png', HI),
 'nav': load('telas/previa-estilos/painel-navegando.png', HI),
 'obd': load('telas/04-computador-de-bordo.png', HI),
 'hist': load('telas/05-historico.png', HI),
 'abast': load('telas/06-abasteci.png', HI),
 'classic': load('telas/01-tela-inicial.png', HI),
 'apps': load('telas/02-todos-os-apps.png', HI),
}
D = 'app/res/drawable-nodpi/'
CARS = [('Preto', load(D + 'garage_render_off.jpg')), ('Preto · faróis', load(D + 'garage_render_on.jpg')),
        ('Vermelho', load(D + 'garage_render_on_vermelho.jpg')), ('Azul', load(D + 'garage_render_on_azul.jpg')),
        ('Branco', load(D + 'garage_render_on_branco.jpg')), ('Prata', load(D + 'garage_render_on_prata.jpg')),
        ('Grafite', load(D + 'garage_render_on_grafite.jpg'))]

# ---------- central (aparelho) ----------
SW, SH = 920, 518          # tela
BZ = 18                    # moldura
DW, DH = SW + 2 * BZ, SH + 2 * BZ
DX, DY = (W - DW) // 2, 610
SX, SY = DX + BZ, DY + BZ
SMALL = {k: v.resize((SW, SH), Image.LANCZOS) for k, v in SCR.items()}

def rr_mask(size, r):
    m = Image.new('L', size, 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), r, fill=255); return m

def make_device():
    dev = Image.new('RGBA', (DW, DH), (0, 0, 0, 0))
    g = Image.new('RGB', (DW, DH))
    gd = ImageDraw.Draw(g)
    for y in range(DH):
        c = int(26 - 12 * y / DH); gd.line((0, y, DW, y), fill=(c, c, c + 2))
    dev.paste(g, (0, 0), rr_mask((DW, DH), 30))
    d = ImageDraw.Draw(dev)
    d.rounded_rectangle((0, 0, DW - 1, DH - 1), 30, outline=(70, 72, 78, 255), width=2)
    d.rounded_rectangle((3, 3, DW - 4, DH - 4), 28, outline=(10, 10, 12, 255), width=2)
    return dev
DEVICE = make_device()
SCR_MASK = rr_mask((SW, SH), 10)
# reflexo diagonal
GLARE = Image.new('L', (SW, SH), 0)
gd = ImageDraw.Draw(GLARE)
gd.polygon([(0, 0), (int(SW * .55), 0), (int(SW * .30), SH), (0, SH)], fill=16)
GLARE = GLARE.filter(ImageFilter.GaussianBlur(30))

# ---------- fundo + painel do carro ----------
def make_bg():
    bg = Image.new('RGB', (W, H))
    d = ImageDraw.Draw(bg)
    for y in range(H):
        t = y / H
        d.line((0, y, W, y), fill=(int(5 + 5 * t), int(8 + 6 * t), int(13 + 10 * t)))
    glow = Image.new('L', (W, H), 0)
    ImageDraw.Draw(glow).ellipse((-150, 420, W + 150, 1340), fill=70)
    glow = glow.filter(ImageFilter.GaussianBlur(160))
    bg = Image.composite(Image.new('RGB', (W, H), (25, 70, 150)), bg, glow)
    plain = bg.copy()
    # superfície do painel (curva) atrás da central
    dash = Image.new('L', (W, H), 0)
    ImageDraw.Draw(dash).ellipse((-700, 1110, W + 700, 2900), fill=255)
    tex = Image.new('RGB', (W, H))
    td = ImageDraw.Draw(tex)
    for y in range(1110, H):
        t = (y - 1110) / (H - 1110)
        c = int(20 - 14 * t); td.line((0, y, W, y), fill=(c, c, c + 1))
    bg.paste(tex, (0, 0), dash)
    hl = Image.new('L', (W, H), 0)
    ImageDraw.Draw(hl).arc((-700, 1110, W + 700, 2900), 225, 315, fill=120, width=3)
    hl = hl.filter(ImageFilter.GaussianBlur(2))
    bg = Image.composite(Image.new('RGB', (W, H), (90, 110, 140)), bg, hl)
    # painel do ar-condicionado (genérico) abaixo da central
    d = ImageDraw.Draw(bg)
    px0, py0, px1, py1 = 150, 1215, W - 150, 1335
    d.rounded_rectangle((px0, py0, px1, py1), 26, fill=(14, 15, 18), outline=(48, 50, 56), width=2)
    for cx in (px0 + 80, px1 - 80):
        d.ellipse((cx - 46, py0 + 14, cx + 46, py0 + 106), fill=(22, 23, 27), outline=(60, 62, 70), width=3)
        d.arc((cx - 38, py0 + 22, cx + 38, py0 + 98), 140, 400, fill=(60, 120, 220), width=3)
        d.ellipse((cx - 22, py0 + 38, cx + 22, py0 + 82), fill=(30, 31, 36))
    for i in range(5):
        bx = px0 + 190 + i * 86
        d.rounded_rectangle((bx, py0 + 38, bx + 66, py0 + 82), 10, fill=(24, 25, 29), outline=(54, 56, 62), width=2)
        d.rounded_rectangle((bx + 26, py0 + 46, bx + 40, py0 + 50), 2, fill=(70, 140, 255) if i in (1, 3) else (55, 57, 63))
    # sombra da central
    sh = Image.new('L', (W, H), 0)
    ImageDraw.Draw(sh).rounded_rectangle((DX + 10, DY + 30, DX + DW - 10, DY + DH + 34), 30, fill=200)
    sh = sh.filter(ImageFilter.GaussianBlur(28))
    return bg, sh, plain
BG, SHADOW, BG_NODEV = make_bg()
BLACK = Image.new('RGB', (W, H), (0, 0, 0))

# ---------- texto ----------
def wrap(text, font, maxw):
    words = text.split(' '); lines = []; cur = ''
    for w_ in words:
        t = (cur + ' ' + w_).strip()
        if font.getlength(t) <= maxw or not cur: cur = t
        else: lines.append(cur); cur = w_
    if cur: lines.append(cur)
    return lines

def text_block(img, x, y, text, font, fill, alpha, maxw=960, spacing=1.12, center=True, dy=0):
    if alpha <= 0: return y
    lines = wrap(text, font, maxw)
    lh = int(font.size * spacing)
    layer = Image.new('RGBA', (W, lh * len(lines) + 20), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for i, l in enumerate(lines):
        lw = font.getlength(l)
        lx = (W - lw) / 2 if center else x
        d.text((lx, i * lh), l, font=font, fill=fill + (255,))
    if alpha < 1:
        a = layer.getchannel('A').point(lambda v: int(v * alpha)); layer.putalpha(a)
    img.paste(layer, (0, int(y + dy)), layer)
    return y + lh * len(lines)

def reveal(t, start, dur=0.45):
    k = ease((t - start) / dur); return k, (1 - k) * 40

# ---------- cenas ----------
# (inicio, fim, tela, popout_rect_em_2560x1440 ou 'cars' ou None, kicker, titulo, sub)
SC = [
 (0.0, 3.4, None, None, '', '', ''),
 (3.4, 7.4, 'painel', None, 'C4 LOUNGE LAUNCHER', 'A tela inicial que a sua central merecia', 'Mapa, carro, música e consumo numa tela só.'),
 (7.4, 11.6, 'nav', (60, 110, 1440, 880), 'NAVEGAÇÃO', 'Waze e Maps no mapa da tela inicial', 'Seta, distância e chegada sem trocar de tela.'),
 (11.6, 16.4, 'nav', 'cars', 'SEU CARRO NA TELA', 'Um C4 igual ao seu', 'Cor, cromado preto, LED, rodas e até a placa.'),
 (16.4, 21.0, 'obd', (72, 248, 1740, 1160), 'COMPUTADOR DE BORDO · OBD2', 'Consumo real, em km/L', 'Autonomia, custo por km e motor ao vivo.'),
 (21.0, 24.8, 'hist', (0, 120, 2560, 1150), 'HISTÓRICO', 'Cada viagem anotada', 'Km, litros, média e quanto custou em reais.'),
 (24.8, 28.6, 'abast', (660, 306, 1900, 1134), 'ABASTECI', 'Gasolina ou etanol?', 'Informe os litros e o app se ajusta sozinho.'),
 (28.6, 32.2, 'painel', (1472, 720, 2520, 1200), 'MÚSICA', 'Toca de qualquer app', 'Spotify, Deezer ou o Bluetooth do celular.'),
 (32.2, 35.6, 'classic', None, 'DO SEU JEITO', 'Atalhos e visual que você escolhe', 'Dois visuais: Painel e Clássico.'),
 (35.6, 40.2, 'painel', 'list', 'TUDO ISSO', 'Na central que você já tem', ''),
 (40.2, 45.0, None, None, '', '', ''),
]
TOTAL = SC[-1][1]
CHECKS = ['Rota do Waze e Maps na tela', 'Seu C4 em 3D, na sua cor', 'Consumo real pelo OBD2', 'Histórico e custo das viagens',
          'Música de qualquer app', 'Atualização fácil por link']

def scene_at(t):
    for i, s in enumerate(SC):
        if s[0] <= t < s[1]: return i
    return len(SC) - 1

def screen_img(name, t, scene_start, prev):
    cur = SMALL[name]
    if name == 'classic' and t - scene_start > 1.7:
        k = clamp01((t - scene_start - 1.7) / 0.35)
        cur = Image.blend(cur, SMALL['apps'], k) if k < 1 else SMALL['apps']
    if prev and prev != name:
        k = clamp01((t - scene_start) / 0.4)
        if k < 1: return Image.blend(SMALL[prev], cur, ease_io(k))
    return cur

def draw_device(img, scr, alpha=1.0, dy=0.0, scale=1.0):
    dev = DEVICE.copy()
    s = scr.copy()
    white = Image.new('RGB', (SW, SH), (255, 255, 255))
    s = Image.composite(white, s, GLARE)
    dev.paste(s, (BZ, BZ), SCR_MASK)
    if scale != 1.0:
        dev = dev.resize((int(DW * scale), int(DH * scale)), Image.LANCZOS)
    x = int(W / 2 - dev.width / 2); y = int(DY + DH / 2 - dev.height / 2 + dy)
    sha = SHADOW.point(lambda v: int(v * alpha * 0.9))
    shimg = Image.new('RGB', (W, H), (0, 0, 0))
    img.paste(shimg, (0, int(dy)), sha) if dy == 0 else img.paste(shimg, (0, 0), ImageChops.offset(sha, 0, int(dy)))
    if alpha < 1:
        a = dev.getchannel('A').point(lambda v: int(v * alpha)); dev.putalpha(a)
    img.paste(dev, (x, y), dev)

def map_rect(r):
    fx = SW / 2560; fy = SH / 1440
    return (SX + r[0] * fx, SY + r[1] * fy, SX + r[2] * fx, SY + r[3] * fy)

def lerp(a, b, k): return a + (b - a) * k

def popout(img, content, src_rect_screen, t_local, dur_scene, tw=960, maxh=560, ty=1170):
    k = ease((t_local - 0.55) / 0.6)
    if t_local < 0.55: return
    out = clamp01((dur_scene - t_local) / 0.3)
    cw, ch = content.size
    s = min(tw / cw, maxh / ch); fw, fh = cw * s, ch * s
    fx0 = (W - fw) / 2; fy0 = ty + (maxh - fh) / 2
    x0 = lerp(src_rect_screen[0], fx0, k); y0 = lerp(src_rect_screen[1], fy0, k)
    x1 = lerp(src_rect_screen[2], fx0 + fw, k); y1 = lerp(src_rect_screen[3], fy0 + fh, k)
    w_, h_ = max(2, int(x1 - x0)), max(2, int(y1 - y0))
    # destaque na tela
    hl = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    hd = ImageDraw.Draw(hl)
    a_hl = int(220 * clamp01((t_local - 0.3) / 0.3) * out)
    hd.rounded_rectangle(src_rect_screen, 8, outline=ACC + (a_hl,), width=3)
    img.paste(hl, (0, 0), hl)
    # sombra
    shl = Image.new('L', (W, H), 0)
    ImageDraw.Draw(shl).rounded_rectangle((x0, y0 + 18, x0 + w_, y0 + h_ + 18), 22, fill=int(210 * k * out))
    shl = shl.filter(ImageFilter.GaussianBlur(24))
    img.paste((0, 0, 0), (0, 0), shl)
    c = content.resize((w_, h_), Image.LANCZOS)
    m = rr_mask((w_, h_), int(10 + 12 * k))
    if out < 1 or k < 0.15:
        m = m.point(lambda v: int(v * out * min(1, k / 0.15 if k < 0.15 else 1)))
    img.paste(c, (int(x0), int(y0)), m)
    bd = Image.new('RGBA', (w_ + 4, h_ + 4), (0, 0, 0, 0))
    ImageDraw.Draw(bd).rounded_rectangle((1, 1, w_ + 2, h_ + 2), int(10 + 12 * k), outline=(120, 170, 255, int(140 * k * out)), width=2)
    img.paste(bd, (int(x0) - 2, int(y0) - 2), bd)

def crop_kb(src, r, t_local, dur):
    # leve aproximação (ken burns) dentro do recorte
    z = 0.06 * ease_io(clamp01((t_local - 1.1) / max(0.1, dur - 1.4)))
    x0, y0, x1, y1 = r; cw, ch = x1 - x0, y1 - y0
    return src.crop((int(x0 + cw * z / 2), int(y0 + ch * z / 2), int(x1 - cw * z / 2), int(y1 - ch * z / 2)))

def cars_content(t_local):
    seq_t = max(0., t_local - 0.9)
    step = 0.62
    i = min(len(CARS) - 1, int(seq_t / step)); f = (seq_t - i * step) / 0.22
    name, im = CARS[i]
    if i + 0 > 0 and f < 1:
        im = Image.blend(CARS[i - 1][1], im, ease_io(f))
    im = im.crop((150, 40, 1280, 676)).copy()
    d = ImageDraw.Draw(im)
    cw = f_chip.getlength(name) + 56
    d.rounded_rectangle((40, 40, 40 + cw, 100), 30, fill=(15, 22, 34), outline=(70, 130, 230), width=2)
    d.text((68, 52), name, font=f_chip, fill=(230, 238, 250))
    return im

def check_list(img, t_local):
    y0 = 1165
    card = Image.new('RGBA', (W, 560), (0, 0, 0, 0))
    k0 = ease(t_local / 0.4)
    ImageDraw.Draw(card).rounded_rectangle((60, 0, W - 60, 548), 28, fill=(12, 17, 26, int(235 * k0)), outline=(60, 100, 170, int(200 * k0)), width=2)
    img.paste(card, (0, y0), card)
    for i, txt in enumerate(CHECKS):
        k = ease((t_local - 0.35 - i * 0.28) / 0.35)
        if k <= 0: continue
        lay = Image.new('RGBA', (W, 90), (0, 0, 0, 0))
        d = ImageDraw.Draw(lay)
        cx, cy = 140, 45
        d.ellipse((cx - 26, cy - 26, cx + 26, cy + 26), fill=ACC + (255,))
        d.line((cx - 12, cy + 1, cx - 3, cy + 10, cx + 13, cy - 9), fill=(255, 255, 255, 255), width=6, joint='curve')
        d.text((190, cy - 25), txt, font=f_item, fill=(235, 240, 250, 255))
        lay.putalpha(lay.getchannel('A').point(lambda v: int(v * k)))
        img.paste(lay, (int(-30 * (1 - k)), y0 + 22 + i * 86), lay)

def footer(img, t):
    if t < 3.4 or t > 40.2: return
    d = ImageDraw.Draw(img)
    d.text((70, 1820), 'C4 LOUNGE LAUNCHER', font=f_kick, fill=(120, 135, 160))
    s = 'para centrais Android'
    d.text((W - 70 - f_small.getlength(s), 1822), s, font=f_small, fill=(90, 105, 130))

def headline(img, t, sc):
    t0, t1, _, _, kick, title, sub = sc
    tl = t - t0; out = clamp01((t1 - t) / 0.3)
    y = 215
    if kick:
        k, dy = reveal(tl, 0.05)
        lay = Image.new('RGBA', (W, 60), (0, 0, 0, 0)); d = ImageDraw.Draw(lay)
        kw = f_kick.getlength(kick) + 50
        d.rounded_rectangle(((W - kw) / 2, 0, (W + kw) / 2, 54), 27, outline=ACC + (255,), width=2)
        d.text(((W - f_kick.getlength(kick)) / 2, 10), kick, font=f_kick, fill=ACC + (255,))
        lay.putalpha(lay.getchannel('A').point(lambda v: int(v * k * out)))
        img.paste(lay, (0, int(y + dy)), lay)
    y += 90
    k, dy = reveal(tl, 0.2)
    y = text_block(img, 0, y, title, f_head, (245, 248, 255), k * out, maxw=940, dy=dy)
    k, dy = reveal(tl, 0.4)
    if sub: text_block(img, 0, y + 22, sub, f_sub, (160, 175, 200), k * out, maxw=900, dy=dy)

def frame(t):
    i = scene_at(t); sc = SC[i]; t0, t1 = sc[0], sc[1]; tl = t - t0
    if i == 0:
        img = BG_NODEV.copy()
        # carro + frase
        k = ease(tl / 1.0)
        car = CARS[1][1]
        z = 1.0 + 0.06 * tl / 3.4
        car = car.crop((300, 110, 1280, 680))
        cw = int(1060 * z); chh = int(cw * car.height / car.width)
        c = car.resize((cw, chh), Image.LANCZOS)
        m = Image.new('L', (cw, chh), 0)
        ImageDraw.Draw(m).ellipse((cw * 0.04, chh * 0.04, cw * 0.96, chh * 0.96), fill=255)
        m = m.filter(ImageFilter.GaussianBlur(60))
        out = clamp01((t1 - t) / 0.45)
        m = m.point(lambda v: int(v * k * out))
        img.paste(c, (int(W / 2 - cw / 2), 1000 - chh // 2), m)
        k1, dy = reveal(tl, 0.5, 0.6)
        y = text_block(img, 0, 330, 'Seu C4 Lounge', f_big, (245, 248, 255), k1 * out, dy=dy)
        k2, dy = reveal(tl, 0.9, 0.6)
        text_block(img, 0, y + 10, 'merece uma central de outro nível.', f_sub, (165, 180, 205), k2 * out, dy=dy)
        return img
    if i == len(SC) - 1:
        img = BG_NODEV.copy()
        k = ease(tl / 0.5)
        draw_device(img, SMALL['painel'], alpha=1 - k * 0.75, dy=0, scale=1 - 0.06 * k)
        veil = Image.new('L', (W, H), int(150 * k)); img.paste((4, 6, 10), (0, 0), veil)
        k1, dy = reveal(tl, 0.35, 0.5)
        y = text_block(img, 0, 520, 'Quer na sua', f_big, (245, 248, 255), k1, dy=dy)
        y = text_block(img, 0, y, 'central?', f_big, ACC, k1, dy=dy)
        k2, dy = reveal(tl, 0.8, 0.5)
        # botão
        if k2 > 0:
            lay = Image.new('RGBA', (W, 140), (0, 0, 0, 0)); d = ImageDraw.Draw(lay)
            txt = 'Chama no privado'; tw = f_head.getlength(txt)
            d.rounded_rectangle(((W - tw) / 2 - 50, 10, (W + tw) / 2 + 50, 130), 60, fill=ACC + (255,))
            d.text(((W - tw) / 2, 26), txt, font=f_head, fill=(255, 255, 255, 255))
            lay.putalpha(lay.getchannel('A').point(lambda v: int(v * k2)))
            img.paste(lay, (0, int(y + 70 + dy)), lay)
        k3, dy = reveal(tl, 1.2, 0.5)
        yy = text_block(img, 0, 1240, 'Instalação simples · atualizações por link', f_sub, (170, 185, 210), k3, dy=dy)
        yy = text_block(img, 0, yy + 14, 'Testado em central Android 10, tela 1280×720', f_small, (120, 135, 160), k3, dy=dy)
        yy = text_block(img, 0, yy + 6, 'Computador de bordo usa adaptador OBD2 Bluetooth (ELM327)', f_small, (120, 135, 160), k3, dy=dy)
        k4, dy = reveal(tl, 1.6, 0.5)
        text_block(img, 0, 1700, 'G.A AUTO ELÉTRICA', f_kick, (200, 210, 230), k4, dy=dy)
        return img

    img = BG.copy()
    prev = SC[i - 1][2] if i > 1 else None
    scr = screen_img(sc[2], t, t0, prev)
    # entrada da central na cena 1
    if i == 1:
        k = ease(tl / 0.8)
        dark = Image.new('RGB', (SW, SH), (0, 0, 0))
        on = ease((tl - 0.45) / 0.5)
        scr = Image.blend(dark, scr, on)
        draw_device(img, scr, alpha=k, dy=(1 - k) * 160, scale=0.92 + 0.08 * k)
        # painel do ar some no começo para não ficar estranho? fica.
    else:
        draw_device(img, scr)
    pr = sc[3]
    if isinstance(pr, tuple):
        src = SCR[sc[2]]
        popout(img, crop_kb(src, pr, tl, t1 - t0), map_rect(pr), tl, t1 - t0)
    elif pr == 'cars':
        r = (1473, 96, 2520, 695)
        popout(img, cars_content(tl), map_rect(r), tl, t1 - t0)
    elif pr == 'list':
        check_list(img, tl - 0.4)
    headline(img, t, sc)
    footer(img, t)
    # fade de entrada geral
    return img

def fade(img, t):
    a = min(clamp01(t / 0.5), clamp01((TOTAL - t) / 0.6))
    return img if a >= 1 else Image.blend(BLACK, img, a)

if PREVIEW:
    for s in PREVIEW:
        fade(frame(s), s).save(OUT.replace('.mp4', '') + '_%05.1f.jpg' % s, quality=88)
    sys.exit(0)

n = int(TOTAL * FPS)
p = subprocess.Popen(['ffmpeg', '-y', '-loglevel', 'error', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', '%dx%d' % (W, H), '-r', str(FPS), '-i', '-',
                      '-c:v', 'libx264', '-preset', 'slow', '-crf', '21', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', OUT], stdin=subprocess.PIPE)
for f_ in range(n):
    t = f_ / FPS
    p.stdin.write(fade(frame(t), t).tobytes())
    if f_ % 150 == 0: print('frame', f_, '/', n, flush=True)
p.stdin.close(); p.wait()
print('ok', OUT)

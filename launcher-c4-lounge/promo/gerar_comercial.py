#!/usr/bin/env python3
# Comercial 16:9 do C4 Lounge Launcher. Uso: film.py <launcher_dir> <alpha.npy> <out.mp4> [segundos para prévia...]
import sys, math, subprocess
import numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont

ROOT, ALPHA, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
PREVIEW = [float(x) for x in sys.argv[4:]]
W, H, FPS = 1920, 1080, 30
BAR = 92
RNG = np.random.default_rng(7)

def clamp01(t): return max(0., min(1., t))
def ease(t): t = clamp01(t); return 1 - (1 - t) ** 3
def ease_io(t): t = clamp01(t); return t * t * (3 - 2 * t)
def ease_in(t): t = clamp01(t); return t ** 3
def lerp(a, b, k): return a + (b - a) * k

def imread(p):
    return np.asarray(Image.open(ROOT + '/' + p).convert('RGB'), dtype=np.float32) / 255.

# ---------------- recursos ----------------
D = 'app/res/drawable-nodpi/'
CA = np.load(ALPHA).astype(np.float32)            # 720x1280
CX0, CY0, CX1, CY1 = 380, 180, 1230, 600           # recorte do carro no render
def car_rgba(name):
    rgb = imread(D + name)[CY0:CY1, CX0:CX1]
    a = CA[CY0:CY1, CX0:CX1]
    return rgb, a
CAR_OFF = car_rgba('garage_render_off.jpg')
CAR_ON = car_rgba('garage_render_on.jpg')
COLORS = [('PRETO', CAR_ON)] + [(n.upper(), car_rgba('garage_render_on_%s.jpg' % f)) for n, f in
          [('Vermelho', 'vermelho'), ('Azul', 'azul'), ('Branco', 'branco'), ('Prata', 'prata'), ('Grafite', 'grafite'), ('Marrom', 'marrom')]]
# faróis (coordenadas no recorte)
LIGHTS = [(800 - CX0, 380 - CY0, 1.0), (420 - CX0, 386 - CY0, 0.8), (790 - CX0, 470 - CY0, 0.7), (405 - CX0, 470 - CY0, 0.6)]

SCR = {
 'painel': imread('telas/previa-estilos/painel-atual-2.9.17.png'),
 'garagem': imread('telas/previa-estilos/garagem-render.png'),
 'nav': imread('telas/previa-estilos/painel-navegando.png'),
 'obd': cv2.resize(imread('telas/04-computador-de-bordo.png'), (2560, 1440), interpolation=cv2.INTER_CUBIC),
 'hist': cv2.resize(imread('telas/05-historico.png'), (2560, 1440), interpolation=cv2.INTER_CUBIC),
 'abast': cv2.resize(imread('telas/06-abasteci.png'), (2560, 1440), interpolation=cv2.INTER_CUBIC),
 'classic': cv2.resize(imread('telas/01-tela-inicial.png'), (2560, 1440), interpolation=cv2.INTER_CUBIC),
 'apps': cv2.resize(imread('telas/02-todos-os-apps.png'), (2560, 1440), interpolation=cv2.INTER_CUBIC),
}

# central: tela + moldura (RGBA) em duas resoluções
def device(scr, bz=44, r=46):
    h, w = scr.shape[:2]
    DW, DH = w + 2 * bz, h + 2 * bz
    rgb = np.zeros((DH, DW, 3), np.float32)
    g = np.linspace(0.12, 0.05, DH, dtype=np.float32)[:, None, None]
    rgb[:] = g
    a = np.zeros((DH, DW), np.uint8)
    cv2.rectangle(a, (r, 0), (DW - r, DH), 255, -1); cv2.rectangle(a, (0, r), (DW, DH - r), 255, -1)
    for cx, cy in [(r, r), (DW - r, r), (r, DH - r), (DW - r, DH - r)]: cv2.circle(a, (cx, cy), r, 255, -1, cv2.LINE_AA)
    a = a.astype(np.float32) / 255
    edge = cv2.Canny((a * 255).astype(np.uint8), 50, 150).astype(np.float32) / 255
    edge = cv2.GaussianBlur(edge, (0, 0), 1.2) * 1.6
    rgb += edge[..., None] * np.array([0.35, 0.38, 0.45], np.float32)
    rgb[bz:bz + h, bz:bz + w] = scr
    return rgb, a, bz

DEV_CACHE = {}
def dev_img(name, level):
    k = (name, level)
    if k not in DEV_CACHE:
        s = SCR[name] if level == 0 else cv2.resize(SCR[name], (1280, 720), interpolation=cv2.INTER_AREA)
        DEV_CACHE[k] = device(s, 44 if level == 0 else 22, 46 if level == 0 else 23)
    return DEV_CACHE[k]

# ---------------- fundo de estúdio ----------------
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
def studio(horizon=0.62, tint=(0.10, 0.28, 0.65)):
    bg = np.zeros((H, W, 3), np.float32)
    hz = H * horizon
    # parede
    wall = np.exp(-((yy - hz) / (H * 0.28)) ** 2) * np.exp(-((xx - W / 2) / (W * 0.45)) ** 2)
    bg += wall[..., None] * np.array(tint, np.float32) * 0.55
    # faixa de luz no horizonte
    strip = np.exp(-((yy - hz) / 5.0) ** 2) * np.exp(-((xx - W / 2) / (W * 0.33)) ** 2)
    bg += strip[..., None] * np.array([0.45, 0.65, 1.0], np.float32) * 0.6
    # piso
    floor = (yy > hz).astype(np.float32) * np.exp(-((xx - W / 2) / (W * 0.5)) ** 2) * np.exp(-(yy - hz) / (H * 0.25))
    bg += floor[..., None] * np.array(tint, np.float32) * 0.25
    bg += 0.012
    return bg
BG_CAR = studio(0.66)
BG_DEV = studio(0.70, (0.08, 0.22, 0.55))

# bokeh
def make_bokeh(n=70, w=W * 2, h=H):
    b = np.zeros((h, w, 3), np.float32)
    for _ in range(n):
        x, y = RNG.uniform(0, w), RNG.uniform(h * 0.05, h * 0.75)
        r = RNG.uniform(8, 38)
        c = [0.35, 0.6, 1.0] if RNG.random() < 0.7 else [1.0, 0.65, 0.3]
        cv2.circle(b, (int(x), int(y)), int(r), [ci * RNG.uniform(0.15, 0.4) for ci in c], -1, cv2.LINE_AA)
    return cv2.GaussianBlur(b, (0, 0), 3)
BOKEH = make_bokeh()

VIG = (1 - 0.55 * (((xx - W / 2) / (W * 0.62)) ** 2 + ((yy - H / 2) / (H * 0.75)) ** 2)).clip(0.25, 1)[..., None]
GRAIN = [RNG.normal(0, 0.018, (H // 2, W // 2, 1)).astype(np.float32) for _ in range(6)]

# ---------------- composição ----------------
def over(dst, rgb, a, x, y):
    h, w = a.shape
    x0, y0 = max(0, x), max(0, y); x1, y1 = min(W, x + w), min(H, y + h)
    if x1 <= x0 or y1 <= y0: return
    sa = a[y0 - y:y1 - y, x0 - x:x1 - x][..., None]
    dst[y0:y1, x0:x1] = dst[y0:y1, x0:x1] * (1 - sa) + rgb[y0 - y:y1 - y, x0 - x:x1 - x] * sa

def place_car(frame, car, cx, cy, width, reflect=True, expo=1.0):
    rgb, a = car
    s = width / rgb.shape[1]
    w, h = int(rgb.shape[1] * s), int(rgb.shape[0] * s)
    r = cv2.resize(rgb, (w, h), interpolation=cv2.INTER_CUBIC if s > 1 else cv2.INTER_AREA)
    al = cv2.resize(a, (w, h), interpolation=cv2.INTER_LINEAR)
    if s > 1:  # nitidez
        r = np.clip(r * 1.5 - cv2.GaussianBlur(r, (0, 0), 1.6) * 0.5, 0, 1)
    r = r * expo
    x, y = int(cx - w / 2), int(cy - h / 2)
    if reflect:
        rr = r[::-1]; ra = al[::-1].copy()
        # o reflexo começa na base do carro
        base = np.where(al.max(1) > 0.5)[0].max()
        fade = np.clip(1 - np.arange(h, dtype=np.float32) / (h * 0.45), 0, 1) ** 2 * 0.22
        ra = ra * fade[:, None]
        over(frame, rr, ra, x, y + 2 * base - h + 4)
    # sombra de contato
    sh = np.zeros((H, W), np.float32)
    base_y = y + int(np.where(al.max(1) > 0.5)[0].max())
    cv2.ellipse(sh, (int(cx), base_y), (int(w * 0.42), int(h * 0.06)), 0, 0, 360, 0.85, -1)
    sh = cv2.GaussianBlur(sh, (0, 0), 18)
    frame *= (1 - sh[..., None])
    over(frame, r, al, x, y)
    return x, y, s, al

def sweep(frame, al_full, pos, width=160, strength=0.9, angle=0.35):
    band = np.exp(-(((xx - pos) - (yy - H / 2) * angle) / width) ** 2)
    m = band * al_full
    frame += m[..., None] * np.array([0.55, 0.7, 1.0], np.float32) * strength * (0.35 + frame.mean(2, keepdims=True) * 2)

def flare(frame, x, y, k, color=(0.75, 0.85, 1.0)):
    if k <= 0: return
    g = np.exp(-((xx - x) ** 2 + (yy - y) ** 2) / (2 * 22 ** 2))
    g2 = np.exp(-((xx - x) ** 2 + (yy - y) ** 2) / (2 * 90 ** 2)) * 0.35
    st = np.exp(-((yy - y) / 3.0) ** 2) * np.exp(-np.abs(xx - x) / 420) * 0.6
    frame += (g + g2 + st)[..., None] * np.array(color, np.float32) * k

def bloom(frame, thr=0.78, k=0.5):
    small = cv2.resize(frame, (W // 4, H // 4), interpolation=cv2.INTER_AREA)
    b = np.clip(small - thr, 0, None)
    b = cv2.GaussianBlur(b, (0, 0), 6) + cv2.GaussianBlur(b, (0, 0), 18)
    frame += cv2.resize(b, (W, H), interpolation=cv2.INTER_LINEAR) * k

def full_alpha(al, x, y):
    m = np.zeros((H, W), np.float32)
    h, w = al.shape
    x0, y0 = max(0, x), max(0, y); x1, y1 = min(W, x + w), min(H, y + h)
    if x1 > x0 and y1 > y0: m[y0:y1, x0:x1] = al[y0 - y:y1 - y, x0 - x:x1 - x]
    return m

# --- painel 3D ---
F = 1600.
def project(w, h, cx, cy, z, yaw, pitch, roll=0.):
    pts = np.array([[-w / 2, -h / 2, 0], [w / 2, -h / 2, 0], [w / 2, h / 2, 0], [-w / 2, h / 2, 0]], np.float32)
    cy_, sy_ = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
    cr, sr = math.cos(math.radians(roll)), math.sin(math.radians(roll))
    Ry = np.array([[cy_, 0, sy_], [0, 1, 0], [-sy_, 0, cy_]]); Rx = np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]])
    Rz = np.array([[cr, -sr, 0], [sr, cr, 0], [0, 0, 1]])
    P = pts @ (Ry @ Rx @ Rz).T
    P[:, 2] += z
    out = np.stack([W / 2 + cx + F * P[:, 0] / P[:, 2], H / 2 + cy + F * P[:, 1] / P[:, 2]], 1)
    return out.astype(np.float32)

def warp_panel(frame, rgb, a, quad, reflect=0.18, glow=0.0):
    h, w = a.shape
    src = np.float32([[0, 0], [w, 0], [w, h], [0, h]])
    M = cv2.getPerspectiveTransform(src, quad)
    wr = cv2.warpPerspective(rgb, M, (W, H), flags=cv2.INTER_LINEAR)
    wa = cv2.warpPerspective(a, M, (W, H), flags=cv2.INTER_LINEAR)
    if glow > 0:
        gl = cv2.GaussianBlur(cv2.resize(wa, (W // 4, H // 4)), (0, 0), 14)
        frame += cv2.resize(gl, (W, H))[..., None] * np.array([0.15, 0.35, 0.9], np.float32) * glow
    if reflect > 0:
        bottom = int(quad[:, 1].max())
        if bottom < H:
            fr = wr[::-1]; fa = wa[::-1]
            sh = 2 * bottom - H + 10
            fr = np.roll(fr, sh, 0); fa = np.roll(fa, sh, 0)
            fade = np.clip(1 - (yy[:, :1] - bottom) / 260, 0, 1) * (yy[:, :1] > bottom)
            fa = fa * fade[:, 0][:, None] * reflect
            fa[:max(0, bottom)] = 0
            frame[:] = frame * (1 - fa[..., None]) + fr * fa[..., None]
    frame[:] = frame * (1 - wa[..., None]) + wr * wa[..., None]
    return wa

def screen_with(name, sheen=None, boot=1.0, level=0, swap=None, swap_k=0.):
    rgb, a, bz = dev_img(name, level)
    if boot < 1 or sheen is not None or swap is not None:
        rgb = rgb.copy()
        s = rgb[bz:-bz, bz:-bz]
        if swap is not None and swap_k > 0:
            s2 = dev_img(swap, level)[0][bz:-bz, bz:-bz]
            s[:] = s * (1 - swap_k) + s2 * swap_k
        if boot < 1:
            hh, ww = s.shape[:2]
            gy, gx = np.mgrid[0:hh, 0:ww].astype(np.float32)
            glow = np.exp(-(((gx - ww / 2) / (ww * 0.35)) ** 2 + ((gy - hh / 2) / (hh * 0.35)) ** 2))[..., None] * np.array([0.1, 0.25, 0.6], np.float32)
            k1 = ease((boot - 0.0) / 0.45); k2 = ease((boot - 0.4) / 0.6)
            s[:] = glow * k1 * (1 - k2) + s * k2
        if sheen is not None:
            hh, ww = s.shape[:2]
            gy, gx = np.mgrid[0:hh, 0:ww].astype(np.float32)
            band = np.exp(-(((gx - sheen * ww * 1.6 + ww * 0.3) + gy * 0.6) / (ww * 0.07)) ** 2)
            s += band[..., None] * 0.10
    return rgb, a

def dof(frame, fx, fy, radius, k=1.0):
    small = cv2.resize(frame, (W // 3, H // 3), interpolation=cv2.INTER_AREA)
    bl = cv2.resize(cv2.GaussianBlur(small, (0, 0), 4), (W, H))
    m = np.clip((np.sqrt(((xx - fx) / 1.0) ** 2 + ((yy - fy) * 1.6) ** 2) - radius) / (radius * 0.9), 0, 1)[..., None] * k
    frame[:] = frame * (1 - m) + bl * m

# ---------------- texto ----------------
FD = '/usr/share/fonts/opentype/inter/'
def font(n, s): return ImageFont.truetype(FD + n, s)
T_BIG = font('InterDisplay-Black.otf', 112)
T_MID = font('InterDisplay-ExtraBold.otf', 76)
T_SUB = font('Inter-Medium.otf', 36)
T_KICK = font('Inter-Bold.otf', 24)
T_FINE = font('Inter-Regular.otf', 22)
TXT_CACHE = {}
def text_img(s, f, color=(1, 1, 1), tracking=0):
    k = (s, f.path, f.size, color, tracking)
    if k in TXT_CACHE: return TXT_CACHE[k]
    w = int(f.getlength(s) + tracking * len(s) + 20); h = int(f.size * 1.35)
    im = Image.new('L', (w, h), 0); d = ImageDraw.Draw(im)
    if tracking:
        x = 0
        for ch in s:
            d.text((x, 0), ch, font=f, fill=255); x += f.getlength(ch) + tracking
    else:
        d.text((0, 0), s, font=f, fill=255)
    a = np.asarray(im, np.float32) / 255
    rgb = np.ones(a.shape + (3,), np.float32) * np.array(color, np.float32)
    TXT_CACHE[k] = (rgb, a); return rgb, a

def put_text(frame, s, f, x, y, t, start, color=(1, 1, 1), dur=0.55, out_t=None, align='left', tracking=0):
    # revelação com máscara: o texto sobe de dentro de uma "janela"
    k = ease((t - start) / dur)
    if k <= 0: return
    a_out = 1.0 if out_t is None else 1 - ease((t - out_t) / 0.3)
    if a_out <= 0: return
    rgb, a = text_img(s, f, color, tracking)
    h, w = a.shape
    if align == 'center': x = int(x - w / 2)
    elif align == 'right': x = int(x - w)
    off = int((1 - k) * h * 0.9)
    clip = np.zeros_like(a); clip[:h - off] = a[off:] if off > 0 else a
    over(frame, rgb, clip * a_out * min(1, k * 1.5), x, int(y))

def kicker(frame, s, x, y, t, start, out_t=None):
    k = ease((t - start) / 0.5)
    if k <= 0: return
    a_out = 1.0 if out_t is None else 1 - ease((t - out_t) / 0.3)
    lw = int(70 * k)
    frame[int(y) + 14:int(y) + 17, x:x + lw] = frame[int(y) + 14:int(y) + 17, x:x + lw] * (1 - a_out) + np.array([0.3, 0.6, 1.0]) * a_out
    put_text(frame, s, T_KICK, x + 90, y, t, start + 0.1, (0.45, 0.68, 1.0), out_t=out_t, tracking=4)

def finish(frame, t, bars=True, fade_in=0., fade_out=0.):
    frame *= VIG
    g = GRAIN[int(t * FPS) % len(GRAIN)]
    frame += cv2.resize(g, (W, H))[..., None] if g.ndim == 2 else cv2.resize(g, (W, H))[..., None]
    if bars:
        frame[:BAR] = 0; frame[H - BAR:] = 0
    k = 1.0
    if fade_in: k *= fade_in
    if fade_out: k *= fade_out
    if k < 1: frame *= k
    return frame

# ---------------- cenas ----------------
def bg_with_bokeh(base, t, par=30, k=1.0):
    f = base.copy()
    off = int((t * par) % W)
    f += BOKEH[:, off:off + W] * k
    return f

def s_reveal(t, tl, d):
    f = bg_with_bokeh(BG_CAR, t, k=0.4) * (0.25 + 0.75 * ease(tl / 1.6))
    width = lerp(1180, 1260, ease_io(tl / d))
    expo = 0.10 + 0.55 * ease((tl - 0.3) / 2.2)
    x, y, s, al = place_car(f, CAR_OFF, W / 2 + 40, 560, width, expo=expo)
    pos = lerp(-300, W + 500, ease_io((tl - 0.2) / 2.4))
    sweep(f, full_alpha(al, x, y), pos, width=110, strength=0.75)
    put_text(f, 'C4 LOUNGE', T_KICK, W / 2, 860, tl, 1.5, (0.75, 0.82, 0.95), align='center', tracking=18, out_t=d - 0.35)
    return f

def s_ignite(t, tl, d):
    f = bg_with_bokeh(BG_CAR, t, k=0.5)
    width = lerp(1700, 1820, ease_io(tl / d))
    cx, cy = W / 2 - 780, 600
    on = ease((tl - 0.45) / 0.25)
    car = CAR_OFF if on <= 0 else (CAR_ON if on >= 1 else (CAR_OFF[0] * (1 - on) + CAR_ON[0] * on, CAR_ON[1]))
    x, y, s, al = place_car(f, car, cx, cy, width, expo=0.75 + 0.25 * on)
    flash = math.exp(-max(0, tl - 0.5) * 3.2) * (tl > 0.45)
    for lx, ly, w_ in LIGHTS:
        flare(f, x + lx * s, y + ly * s, (0.25 + 1.1 * flash) * w_ * on)
    f *= (1 - 0.8 * np.clip((xx - W * 0.6) / (W * 0.2), 0, 1) * np.clip((560 - yy) / 200, 0, 1))[..., None]
    put_text(f, 'Seu C4 Lounge.', T_BIG, 1800, 250, tl, 1.0, align='right')
    put_text(f, 'Tela inicial nova para a central Android.', T_SUB, 1800, 400, tl, 1.35, (0.7, 0.78, 0.9), align='right')
    return f

def s_boot(t, tl, d):
    f = bg_with_bokeh(BG_DEV, t, k=0.6)
    k = ease_io(tl / 2.2)
    yaw = lerp(-38, -6, k); pitch = lerp(10, 3, k)
    z = lerp(2300, 1850, ease_io(tl / d))
    rgb, a = screen_with('painel', boot=clamp01((tl - 0.7) / 1.3), level=1, sheen=clamp01((tl - 1.2) / 1.6))
    q = project(1320 * 1.25, 764 * 1.25, 0, -95, z * 1.12, yaw, pitch)
    warp_panel(f, rgb, a, q, reflect=0.2, glow=0.5 * ease((tl - 0.8) / 1.0))
    put_text(f, 'Mapa, consumo e música na mesma tela.', T_MID, W / 2, 862, tl, 1.7, align='center')
    return f

def feature(name, focus, yaw0, yaw1, pitch, z0, z1, title, sub, kick, side='left', swap=None, swap_at=None, pan=(0, 0, 0, 0)):
    def fn(t, tl, d):
        f = bg_with_bokeh(BG_DEV, t, par=60, k=0.45)
        k = ease_io(tl / d)
        sw_k = 0. if swap is None else ease_io((tl - swap_at) / 0.4)
        rgb, a = screen_with(name, sheen=clamp01(tl / d), level=0, swap=swap, swap_k=sw_k)
        fx, fy = focus  # ponto da tela (0-1) que fica no centro
        h, w = a.shape
        z = lerp(z0, z1, k)
        yaw = lerp(yaw0, yaw1, k)
        # desloca a central para o ponto de foco ficar na posição alvo
        tx = (0.5 - fx) * w * F / z * 1.0 + lerp(pan[0], pan[2], k)
        ty = (0.5 - fy) * h * F / z * 1.0 + lerp(pan[1], pan[3], k)
        q = project(w, h, 0, 0, z, yaw, pitch)
        q[:, 0] += tx + (W * 0.21 if side == 'left' else -W * 0.21)
        q[:, 1] += ty
        warp_panel(f, rgb, a, q, reflect=0.0)
        dof(f, W / 2 + (W * 0.21 if side == 'left' else -W * 0.21), H / 2, 560, 0.9)
        # escurece o lado do texto
        side_m = np.clip(((W * 0.56 - xx) if side == 'left' else (xx - W * 0.44)) / (W * 0.22), 0, 1)[..., None] ** 0.7
        f *= (1 - 0.94 * side_m)
        X = 140 if side == 'left' else 1100
        kicker(f, kick, X, 330, tl, 0.25, out_t=d - 0.3)
        tf = T_BIG if T_BIG.getlength(title) <= 760 else T_MID
        put_text(f, title, tf, X, 380 if tf is T_BIG else 405, tl, 0.4, out_t=d - 0.3)
        y = 530
        for i, line in enumerate(sub):
            put_text(f, line, T_SUB, X, y + i * 50, tl, 0.65 + 0.12 * i, (0.72, 0.8, 0.92), out_t=d - 0.3)
        return f
    return fn

def s_colors(t, tl, d):
    f = bg_with_bokeh(BG_CAR, t, k=0.4)
    step = (d - 0.4) / len(COLORS)
    i = min(len(COLORS) - 1, int(tl / step))
    name, car = COLORS[i]
    lt = tl - i * step
    width = lerp(1240, 1300, lt / step)
    x, y, s, al = place_car(f, car, W / 2 + 420, 600, width * 0.9, expo=0.9 if name in ('BRANCO', 'PRATA') else 1.0)
    flash = math.exp(-lt * 9) * (i > 0)
    sweep(f, full_alpha(al, x, y), lerp(400, 1900, lt / step), width=100, strength=0.35)
    for lx, ly, w_ in LIGHTS[:2]: flare(f, x + lx * s, y + ly * s, 0.25 * w_)
    f += flash * 0.6
    put_text(f, 'Seu carro na tela.', T_MID, 140, 370, tl, 0.2, out_t=d - 0.3)
    put_text(f, '7 cores, cromado preto, LED', T_SUB, 140, 480, tl, 0.45, (0.72, 0.8, 0.92), out_t=d - 0.3)
    put_text(f, 'e placa personalizada.', T_SUB, 140, 530, tl, 0.55, (0.72, 0.8, 0.92), out_t=d - 0.3)
    rgb, a = text_img(name, T_KICK, (0.45, 0.68, 1.0), 10)
    over(f, rgb, a, 140, 640)
    return f

WALL = ['nav', 'obd', 'painel', 'hist', 'classic', 'abast', 'apps', 'painel', 'obd']
def s_wall(t, tl, d):
    f = bg_with_bokeh(BG_DEV, t, k=0.5)
    k = ease_io(tl / d)
    z = lerp(1500, 3400, k)
    yaw = lerp(-22, -12, k); pitch = lerp(8, 4, k)
    gw, gh = 1320, 764
    for i, nm in enumerate(WALL):
        r_, c_ = divmod(i, 3)
        rgb, a = screen_with(nm, level=1)
        ox, oy = (c_ - 1) * (gw + 70), (r_ - 1) * (gh + 70)
        cy_, sy_ = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
        # posição 3D do centro de cada tela
        X, Y = ox, oy
        Zc = z + (-X * sy_)
        Xc = X * cy_
        q = project(gw, gh, F * Xc / Zc, F * Y / Zc - 40, Zc, yaw, pitch)
        delay = clamp01((tl - i * 0.05) / 0.4)
        if delay <= 0: continue
        warp_panel(f, rgb, a * delay, q, reflect=0.0)
    f *= (0.55 + 0.45 * (1 - k))
    f *= (1 - 0.7 * np.exp(-(((xx - W / 2) / 700) ** 2 + ((yy - 530) / 160) ** 2)))[..., None]
    put_text(f, 'Sem trocar a central.', T_BIG, W / 2, 470, tl, 0.9, align='center')
    return f

def s_end(t, tl, d):
    f = bg_with_bokeh(BG_CAR, t, k=0.35) * 0.8
    x, y, s, al = place_car(f, CAR_ON, W / 2 + 420, 610, 1120, expo=0.9)
    for lx, ly, w_ in LIGHTS: flare(f, x + lx * s, y + ly * s, 0.35 * w_)
    sweep(f, full_alpha(al, x, y), lerp(500, 2100, ease_io(tl / 2.0)), width=120, strength=0.8)
    f *= np.clip((xx / W) * 1.6, 0.25, 1)[..., None]
    put_text(f, 'C4 LOUNGE', T_KICK, 140, 300, tl, 0.2, (0.45, 0.68, 1.0), tracking=12)
    put_text(f, 'Launcher', T_BIG, 140, 335, tl, 0.35)
    put_text(f, 'Para centrais Android do C4 Lounge.', T_SUB, 140, 490, tl, 0.6, (0.72, 0.8, 0.92))
    # botão
    k = ease((tl - 1.0) / 0.5)
    if k > 0:
        rgb, a = text_img('Chama no privado', T_SUB, (1, 1, 1))
        bw, bh = a.shape[1] + 70, 84
        pill = np.zeros((bh, bw), np.uint8)
        cv2.rectangle(pill, (bh // 2, 0), (bw - bh // 2, bh), 255, -1)
        cv2.circle(pill, (bh // 2, bh // 2), bh // 2, 255, -1, cv2.LINE_AA); cv2.circle(pill, (bw - bh // 2, bh // 2), bh // 2, 255, -1, cv2.LINE_AA)
        pa = pill.astype(np.float32) / 255 * k
        over(f, np.ones((bh, bw, 3), np.float32) * np.array([0.24, 0.52, 1.0], np.float32), pa, 140, int(600 + (1 - k) * 20))
        over(f, rgb, a * k, 140 + 35, int(600 + (1 - k) * 20 + 18))
    put_text(f, 'Computador de bordo usa adaptador OBD2 Bluetooth (ELM327). Testado em central Android 10, tela 1280×720.', T_FINE, 140, 930, tl, 1.6, (0.45, 0.5, 0.6))
    return f

SHOTS = [
 (2.8, s_reveal),
 (2.9, s_ignite),
 (3.6, s_boot),
 (3.2, feature('nav', (0.30, 0.32), 24, 14, 6, 1500, 1250, 'Waze e Maps.', ['A rota aparece no mapa', 'da tela inicial.'], 'NAVEGAÇÃO')),
 (3.4, s_colors),
 (3.2, feature('obd', (0.10, 0.31), -22, -12, 5, 1750, 1500, 'Consumo em km/L.', ['Lido do carro por um', 'adaptador OBD2.'], 'COMPUTADOR DE BORDO', side='right')),
 (2.8, feature('hist', (0.5, 0.45), 18, 10, 14, 1500, 1350, 'Histórico.', ['Km, litros, média e gasto', 'em R$ de cada viagem.'], 'HISTÓRICO', pan=(0, 60, 0, -60))),
 (2.8, feature('abast', (0.50, 0.50), -20, -12, 4, 2000, 1800, 'Abasteci.', ['Gasolina ou etanol. Informe', 'os litros e o cálculo se ajusta.'], 'ABASTECI', side='right')),
 (2.8, feature('painel', (0.80, 0.66), 22, 12, 5, 1300, 1120, 'Música.', ['Spotify, Deezer ou', 'Bluetooth do celular.'], 'MÚSICA')),
 (2.6, feature('classic', (0.5, 0.5), -18, -10, 4, 1700, 1500, 'Dois visuais.', ['Painel ou Clássico, com', 'os atalhos que você quiser.'], 'VISUAL', side='right', swap='apps', swap_at=1.2)),
 (3.0, s_wall),
 (5.2, s_end),
]
STARTS = np.cumsum([0] + [s[0] for s in SHOTS])
TOTAL = float(STARTS[-1])

def render(t):
    i = int(np.searchsorted(STARTS, t, side='right') - 1); i = min(i, len(SHOTS) - 1)
    d, fn = SHOTS[i]; tl = t - STARTS[i]
    f = fn(t, tl, d)
    bloom(f)
    # transição: clarão curto + desfoque de movimento na entrada de cada corte
    if i > 0 and tl < 0.18:
        k = 1 - tl / 0.18
        ks = int(1 + 60 * k) | 1
        kern = np.zeros((1, ks), np.float32); kern[0, :] = 1 / ks
        f[:] = cv2.filter2D(f, -1, kern)
        f += 0.25 * k
    fi = clamp01(t / 0.6); fo = clamp01((TOTAL - t) / 0.8)
    f = finish(f, t, fade_in=fi, fade_out=fo)
    return (np.clip(f, 0, 1) * 255).astype(np.uint8)

if PREVIEW:
    for s in PREVIEW:
        Image.fromarray(render(s)).save(OUT.replace('.mp4', '') + '_%05.2f.jpg' % s, quality=88)
    sys.exit(0)

n = int(TOTAL * FPS)
p = subprocess.Popen(['ffmpeg', '-y', '-loglevel', 'error', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', '%dx%d' % (W, H), '-r', str(FPS), '-i', '-',
                      '-c:v', 'libx264', '-preset', 'slow', '-crf', '19', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', OUT], stdin=subprocess.PIPE)
for fi_ in range(n):
    p.stdin.write(render(fi_ / FPS).tobytes())
    if fi_ % 150 == 0: print('frame', fi_, '/', n, flush=True)
p.stdin.close(); p.wait(); print('ok', OUT, TOTAL)

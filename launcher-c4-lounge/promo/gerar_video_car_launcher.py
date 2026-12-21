# Vídeo promocional do Car Launcher: central Android numa cabine à noite, telas reais do app.
# uso: python3 make_video.py preview t1,t2,...   (quadros em out/prev_*.jpg)
#      python3 make_video.py render              (out/video_mudo.mp4)
import sys, os, math, subprocess
import numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont, ImageFilter

S = '/tmp/claude-0/s/108103777404/scratchpad'
V = S + '/vid3'
CAP = S + '/shot/out'
OUT = V + '/out'
os.makedirs(OUT, exist_ok=True)
W, H, FPS = 1080, 1350, 30
DUR = 38.0
BEAT = 0.5
FONT = '/usr/share/fonts/opentype/inter/'
ACCENT = (90, 176, 255)

cv2.setNumThreads(int(os.environ.get('CVT', '4')))


def clamp(x, a=0.0, b=1.0):
    return a if x < a else b if x > b else x


def e_io(t):
    t = clamp(t); return t * t * (3 - 2 * t)


def e_io5(t):
    t = clamp(t); return t * t * t * (t * (6 * t - 15) + 10)


def e_out(t):
    t = clamp(t); return 1 - (1 - t) ** 3


def e_in(t):
    t = clamp(t); return t ** 3


def lerp(a, b, t):
    return a + (b - a) * t


def load_rgb(p):
    return np.asarray(Image.open(p).convert('RGB'))


def f32(a):
    return a.astype(np.float32) / 255.0


def rrect_mask(w, h, r, feather=1.0):
    m = np.zeros((h, w), np.uint8)
    cv2.rectangle(m, (r, 0), (w - 1 - r, h - 1), 255, -1)
    cv2.rectangle(m, (0, r), (w - 1, h - 1 - r), 255, -1)
    for cx, cy in ((r, r), (w - 1 - r, r), (r, h - 1 - r), (w - 1 - r, h - 1 - r)):
        cv2.circle(m, (cx, cy), r, 255, -1, cv2.LINE_AA)
    m = f32(m)
    if feather > 0:
        m = cv2.GaussianBlur(m, (0, 0), feather)
    return m


def poly_mask(shape, polys, feather):
    m = np.zeros(shape, np.uint8)
    for p in polys:
        cv2.fillPoly(m, [np.array(p, np.int32)], 255, cv2.LINE_AA)
    m = f32(m)
    if feather > 0:
        m = cv2.GaussianBlur(m, (0, 0), feather)
    return m


# ---------------------------------------------------------------- cabines
class Cabin:
    def __init__(self, path, active, glass, glass_r, unit, ws_poly, mirror_polys, vp, aspect_app):
        self.img = f32(load_rgb(path))
        self.h, self.w = self.img.shape[:2]
        self.active = np.array(active, np.float32)          # TL, TR, BR, BL (fonte)
        self.vp = vp
        sh = (self.h, self.w)
        gx0, gy0, gx1, gy1 = glass
        self.glass = poly_mask(sh, [], 0)
        gm = rrect_mask(gx1 - gx0, gy1 - gy0, glass_r, 0.8)
        self.glass[gy0:gy1, gx0:gx1] = gm
        ux0, uy0, ux1, uy1 = unit
        self.unit = np.zeros(sh, np.float32)
        self.unit[uy0:uy1, ux0:ux1] = rrect_mask(ux1 - ux0, uy1 - uy0, glass_r + 4, 1.5)
        mir = poly_mask(sh, mirror_polys, 1.2)
        self.ws = np.clip(poly_mask(sh, [ws_poly], 5) - mir, 0, 1)
        # placa sem o retrovisor (para o fundo que "anda")
        mm = (poly_mask(sh, mirror_polys, 0) > 0.01).astype(np.uint8) * 255
        mm = cv2.dilate(mm, np.ones((9, 9), np.uint8))
        u8 = (self.img * 255).astype(np.uint8)
        plate = cv2.inpaint(u8, mm, 9, cv2.INPAINT_TELEA)
        plate = cv2.GaussianBlur(plate, (0, 0), 3)
        self.plate = f32(plate)
        ys = np.where(self.ws.max(1) > 0)[0]
        self.wy0, self.wy1 = int(ys.min()), int(ys.max()) + 1
        # luz que sai da tela (espalhada no painel)
        sm = np.zeros(sh, np.float32)
        q = self.active.astype(np.int32)
        cv2.fillPoly(sm, [q], 1.0)
        spill = cv2.GaussianBlur(sm, (0, 0), 55) * 1.0 + cv2.GaussianBlur(sm, (0, 0), 16) * 0.6
        self.spill = (spill * (1 - self.glass))[..., None]
        lum = self.img.mean(2, keepdims=True)
        self.refl = np.clip(lum * 1.6 + 0.04, 0, 1)            # quanto cada superfície reflete
        yy, xx = np.mgrid[0:self.h, 0:self.w].astype(np.float32)
        self.yn = yy / self.h
        self.xn = xx / self.w
        self.not_ws = (1 - self.ws)[..., None] * (1 - self.glass)[..., None]

    def frame(self, t, screen_col, on, sweeps=True):
        img = self.img.copy()
        # vidro da frente: duas cópias que crescem a partir do ponto de fuga = carro andando
        y0, y1 = self.wy0, self.wy1
        reg = self.plate
        T = 2.6
        ph = (t / T) % 1.0
        acc = np.zeros((y1 - y0, self.w, 3), np.float32); wsum = 0
        for k in (0.0, 0.5):
            f = (ph + k) % 1.0
            s = 1.0 + 0.16 * f
            wk = math.sin(math.pi * f) + 1e-3
            M = np.float32([[s, 0, self.vp[0] * (1 - s)], [0, s, self.vp[1] * (1 - s) - y0 * 1.0]])
            # mapeia a placa inteira e recorta a faixa do vidro
            M2 = np.float32([[s, 0, self.vp[0] * (1 - s)], [0, s, self.vp[1] * (1 - s)]])
            z = cv2.warpAffine(reg, M2, (self.w, y1), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT)[y0:y1]
            acc += z * wk; wsum += wk
        anim = acc / wsum
        m = self.ws[y0:y1, :, None]
        img[y0:y1] = img[y0:y1] * (1 - m) + anim * m
        if sweeps:
            # postes passando: faixa de luz laranja que desce pelo painel e bancos
            P = 1.75
            k = math.floor(t / P)
            for j in (k - 1, k):
                tt = (t - j * P) / 1.1
                if tt < 0 or tt > 1.25:
                    continue
                side = 1 if j % 2 == 0 else -1
                pos = lerp(-0.15, 1.25, tt)
                band = np.exp(-((self.yn - pos + side * 0.25 * (self.xn - 0.5)) / 0.11) ** 2)
                bias = np.clip(0.55 + side * (self.xn - 0.5) * 0.9, 0.15, 1.0)
                amp = 0.16 * math.sin(math.pi * clamp(tt / 1.25))
                light = (band * bias * amp)[..., None] * np.float32([1.0, 0.63, 0.34])
                img += light * self.refl * self.not_ws
        if on > 0:
            img += self.spill * self.refl * (np.float32(screen_col) * 0.55 * on)
        return img


CAB_H = dict(
    path=V + '/src/cab2.jpg',
    active=[(443, 607), (889, 607), (889, 858), (443, 858)],
    glass=(389, 604, 906, 860), glass_r=9, unit=(381, 598, 913, 866),
    ws_poly=[(0, 128), (380, 140), (560, 150), (720, 150), (900, 140), (1280, 128),
             (1280, 546), (1100, 545), (640, 547), (250, 551), (0, 553)],
    mirror_polys=[[(430, 222), (470, 211), (800, 211), (822, 222), (834, 250), (834, 300), (822, 319),
                   (780, 327), (645, 331), (628, 339), (598, 339), (588, 331), (470, 327), (430, 319),
                   (416, 300), (416, 250)],
                  [(560, 140), (710, 140), (694, 216), (576, 216)]],
    vp=(640, 400), aspect_app=16 / 9)

CAB_V = dict(
    path=V + '/src/cabv1.jpg',
    active=[(492, 499), (810, 499), (803, 1076), (486, 1074)],
    glass=(480, 492, 816, 1084), glass_r=12, unit=(474, 486, 822, 1090),
    ws_poly=[(0, 150), (420, 150), (500, 140), (800, 140), (870, 150), (1280, 150),
             (1280, 488), (820, 486), (640, 486), (470, 488), (0, 500)],
    mirror_polys=[[(478, 205), (500, 193), (790, 193), (806, 205), (806, 250), (790, 266),
                   (500, 266), (478, 250)],
                  [(560, 120), (725, 120), (712, 196), (575, 196)]],
    vp=(640, 330), aspect_app=9 / 16)


# ---------------------------------------------------------------- telas do app
class Screens:
    def __init__(self):
        self.raw = {}
        self.col = {}

    def get(self, key):
        if key not in self.raw:
            a = load_rgb(CAP + '/' + key + '.png')
            self.raw[key] = a
            sm = cv2.resize(a, (32, 32), interpolation=cv2.INTER_AREA).astype(np.float32) / 255
            self.col[key] = sm.reshape(-1, 3).mean(0) * 1.3 + 0.05
        return self.raw[key]


SCR = Screens()


# ---------------------------------------------------------------- texto
class TextLine:
    cache = {}

    def __init__(self, text, style):
        k = (text, style)
        if k not in TextLine.cache:
            TextLine.cache[k] = render_line(text, style)
        self.img, self.ox, self.oy = TextLine.cache[k]


STYLES = {
    'eyebrow': ('Inter-SemiBold.otf', 27, ACCENT, 5),
    'head': ('InterDisplay-Bold.otf', 78, (255, 255, 255), 0),
    'head2': ('InterDisplay-Bold.otf', 96, (255, 255, 255), 0),
    'sub': ('Inter-Medium.otf', 37, (206, 216, 230), 0),
    'big': ('InterDisplay-Bold.otf', 118, (255, 255, 255), 0),
    'endsub': ('Inter-Medium.otf', 38, (214, 222, 235), 0),
    'small': ('Inter-Medium.otf', 29, (170, 184, 204), 0),
    'tag': ('Inter-SemiBold.otf', 34, (255, 255, 255), 2),
}


def render_line(text, style):
    fn, size, color, track = STYLES[style]
    font = ImageFont.truetype(FONT + fn, size)
    # largura com espaçamento entre letras
    widths = [font.getlength(ch) for ch in text]
    tw = int(sum(widths) + track * max(0, len(text) - 1)) + 4
    asc, desc = font.getmetrics()
    th = asc + desc
    pad = 24
    im = Image.new('RGBA', (tw + 2 * pad, th + 2 * pad), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    x = pad
    if track:
        for ch, wch in zip(text, widths):
            d.text((x, pad), ch, font=font, fill=color + (255,))
            x += wch + track
    else:
        d.text((x, pad), text, font=font, fill=color + (255,))
    a = np.asarray(im).astype(np.float32) / 255
    # sombra suave para ler em cima das luzes da rua
    sh = cv2.GaussianBlur(a[..., 3], (0, 0), 7) * 0.75
    rgb = a[..., :3] * a[..., 3:4]
    alpha = np.clip(a[..., 3] + sh * (1 - a[..., 3]), 0, 1)
    return (np.dstack([rgb, alpha]), pad, pad)


def blit(out, img, x, y, opacity=1.0):
    """img: premultiplicada RGBA float."""
    h, w = img.shape[:2]
    x0, y0 = int(round(x)), int(round(y))
    X0, Y0 = max(0, x0), max(0, y0)
    X1, Y1 = min(W, x0 + w), min(H, y0 + h)
    if X1 <= X0 or Y1 <= Y0 or opacity <= 0:
        return
    sub = img[Y0 - y0:Y1 - y0, X0 - x0:X1 - x0]
    a = sub[..., 3:4] * opacity
    out[Y0:Y1, X0:X1] = out[Y0:Y1, X0:X1] * (1 - a) + sub[..., :3] * opacity


def text_block(out, t, t_in, t_out, lines, x=72, y=150, align='left', stagger=0.09, dy=38):
    """lines: [(texto, estilo, gap_antes)]; entra subindo, sai subindo e sumindo."""
    if t < t_in - 0.01 or t > t_out + 0.01:
        return
    yy = y
    for i, (txt, st, gap) in enumerate(lines):
        yy += gap
        L = TextLine(txt, st)
        pin = e_out((t - t_in - i * stagger) / 0.45)
        pout = e_in((t - (t_out - 0.28)) / 0.28)
        a = pin * (1 - pout)
        off = (1 - pin) * dy - pout * 18
        h = L.img.shape[0] - 2 * L.oy
        if align == 'center':
            xx = W / 2 - (L.img.shape[1] - 2 * L.ox) / 2
        else:
            xx = x
        blit(out, L.img, xx - L.ox, yy - L.oy + off, a)
        yy += h


# ---------------------------------------------------------------- linha do tempo
# câmera: (z, cx, cy, rot_graus) na imagem da cabine
def cam_close(z=2.0, sy=760):
    return (z, 666, 732 - (sy - H / 2) / z, 0.0)


WIDE = (0.87, 640, 800, 0.0)
MED = (1.32, 666, 768, 0.0)

CARS = [('v_g_01', 'Onix'), ('v_g_02', 'HB20'), ('v_g_03', 'Corolla'), ('v_g_04', 'Strada'),
        ('v_g_05', 'Civic'), ('v_g_06', 'Hilux'), ('v_g_07', 'Gol'), ('v_g_08', 'Peugeot 2008'),
        ('v_g_09', 'Peugeot 408'), ('v_g_10', 'C4 Lounge'), ('v_g_11', 'Onix Plus'), ('v_g_12', 'C3'),
        ('v_g_13', 'Peugeot 207'), ('v_g_14', 'C4 Pallas'), ('v_g_15', 'HB20S'), ('v_g_16', 'C4 Hatch')]
COLORS = [('v_g_01', 'branco'), ('v_c_1', 'prata'), ('v_c_2', 'cinza'), ('v_c_3', 'preto'),
          ('v_c_4', 'vermelho'), ('v_c_5', 'azul')]

# conteúdo da tela: (t0, t1, chave, fade de entrada em s)
SCREEN = [(2.0, 6.0, 'v_g_01', 0.0), (6.0, 8.0, 'v_lista', 0.18)]
t = 8.0
for k, _ in CARS[:4]:
    SCREEN.append((t, t + 0.5, k, 0.0)); t += 0.5
for k, _ in CARS[4:]:
    SCREEN.append((t, t + 1 / 6, k, 0.0)); t += 1 / 6
for k, _ in COLORS:
    SCREEN.append((t, t + 1 / 3, k, 0.0)); t += 1 / 3
SCREEN += [(14.0, 15.3, 'v_p_rotas', 0.0), (15.3, 18.0, 'v_p_nav', 0.15),
           (18.0, 20.0, 'v_obd', 0.0), (20.0, 22.0, 'v_gauge', 0.0),
           (22.0, 22.75, 'v_obd', 0.0), (22.75, 26.0, 'v_abast', 0.15),
           (26.0, 27.33, 'v_g_01', 0.0), (27.33, 28.67, 'v_p_nav', 0.12), (28.67, 30.0, 'v_classico', 0.12),
           (30.0, 32.0, 'v_vg', 0.0), (32.0, 34.0, 'v_vp', 0.15),
           (34.0, 38.5, 'v_g_01', 0.0)]

# toques na tela (t, chave, x, y em pixels da captura)
TAPS = [(7.25, 'v_lista', 1100, 352), (15.0, 'v_p_rotas', 277, 1077), (22.45, 'v_obd', 2357, 380),
        (27.05, 'v_g_01', 2347, 1269), (28.4, 'v_p_nav', 2037, 1307)]

# tomadas da câmera: (t0, t1, cabine, cam0, cam1, ease)
def cam_at(z, sy, cx=666, r=0.0):
    """tela deitada com o centro na altura sy da saída"""
    return (z, cx, 732.5 - (sy - H / 2) / z, r)


SHOTS = [
    (0.0, 2.0, 'h', (0.875, 640, 812, 0.4), (0.93, 648, 790, 0.0), 'io'),
    (2.0, 6.0, 'h', (0.93, 648, 790, 0.0), cam_at(1.5, 700), 'io5'),
    (6.0, 8.0, 'h', cam_at(1.76, 760), cam_at(1.9, 760), 'io'),
    (8.0, 14.0, 'h', cam_at(1.82, 760), cam_at(1.9, 760), 'io'),
    (14.0, 18.0, 'h', cam_at(1.45, 700, 690, -0.6), cam_at(1.85, 770), 'io5'),
    (18.0, 20.0, 'h', cam_at(1.95, 770), cam_at(1.82, 760), 'io'),
    (20.0, 22.0, 'h', cam_at(1.6, 720, 650, 0.5), cam_at(1.8, 760), 'io'),
    (22.0, 26.0, 'h', cam_at(1.82, 760), (3.2, 666, 632, 0.0), 'io5'),
    (26.0, 30.0, 'h', cam_at(1.3, 690), cam_at(1.6, 740), 'io'),
    (30.0, 34.0, 'v', (0.9, 645, 768, 0.0), (1.42, 648, 664, 0.0), 'io5'),
    (34.0, 38.5, 'h', (1.15, 666, 760, 0.0), (1.05, 660, 770, 0.0), 'io'),
]

# textos: (t_in, t_out, linhas, kw)
TEXTS = [
    (0.25, 1.95, [('CENTRAL ANDROID', 'eyebrow', 0), ('Sua central pode', 'head', 14), ('ficar assim', 'head', 0)], {}),
    (2.45, 5.85, [('CAR LAUNCHER', 'eyebrow', 0), ('Tela inicial nova', 'head', 14),
                  ('com o seu carro no meio da tela', 'sub', 16)], {}),
    (6.15, 7.9, [('ESCOLHA O SEU', 'eyebrow', 0), ('Tem vários carros', 'head', 14),
                 ('hatch, sedã, SUV e picape', 'sub', 16)], {}),
    (12.0, 13.92, [('14 carros', 'head2', 10), ('e 6 cores pra cada um', 'sub', 18)], {}),
    (14.2, 17.85, [('MAPA', 'eyebrow', 0), ('Mapa e rota', 'head', 14), ('na tela inicial', 'head', 0),
                   ('e o Waze ou o Maps a um toque', 'sub', 16)], {}),
    (18.15, 19.9, [('OBD2', 'eyebrow', 0), ('Consumo médio', 'head', 14), ('enquanto você dirige', 'head', 0)], {}),
    (20.1, 21.9, [('OBD2', 'eyebrow', 0), ('Rotação, motor', 'head', 14), ('e bateria', 'head', 0)], {}),
    (22.2, 25.85, [('ABASTECEU?', 'eyebrow', 0), ('Álcool ou gasolina?', 'head', 14),
                   ('Ele faz a conta com o consumo', 'sub', 16), ('do seu carro', 'sub', 0)], {}),
    (26.15, 29.9, [('VISUAL', 'eyebrow', 0), ('3 visuais pra', 'head', 14), ('escolher', 'head', 0)], {}),
    (30.2, 33.85, [('TELA EM PÉ', 'eyebrow', 0), ('Também pra', 'head', 14), ('central modelo Tesla', 'head', 0)], {}),
]
VIS_TAGS = [(26.0, 27.33, 'Garagem'), (27.33, 28.67, 'Painel'), (28.67, 30.0, 'Clássico')]

CUTS_WHIP = [14.0, 18.0, 22.0, 26.0, 30.0, 34.0]
GROOVE = [(2.0, 34.0)]


def shot_at(t):
    for s in SHOTS:
        if s[0] <= t < s[1]:
            return s
    return SHOTS[-1]


def camera(t):
    s = shot_at(t)
    p = (t - s[0]) / (s[1] - s[0])
    e = {'io': e_io, 'io5': e_io5}[s[5]](p)
    z, cx, cy, r = [lerp(a, b, e) for a, b in zip(s[3], s[4])]
    # empurrão no tempo da música
    if 2.0 <= t < 34.0:
        tb = t - math.floor(t / BEAT) * BEAT
        z *= 1 + 0.012 * math.exp(-tb * 9)
    # câmera na mão
    cx += 1.4 * math.sin(t * 1.3) + 0.8 * math.sin(t * 2.9 + 1)
    cy += 1.1 * math.sin(t * 1.7 + 2) + 0.6 * math.sin(t * 3.7)
    r += 0.12 * math.sin(t * 0.9 + 0.5)
    return s[2], z, cx, cy, r


def affine(z, cx, cy, rdeg, ox=0.0, oy=0.0):
    r = math.radians(rdeg)
    c, s = math.cos(r) * z, math.sin(r) * z
    return np.float32([[c, -s, W / 2 + ox - (c * cx - s * cy)], [s, c, H / 2 + oy - (s * cx + c * cy)]])


def screen_state(t):
    """[(chave, peso)], toque ativo."""
    cur = None
    for i, (a, b, k, fd) in enumerate(SCREEN):
        if a <= t < b:
            cur = i
            break
    if cur is None:
        return []
    a, b, k, fd = SCREEN[cur]
    if fd > 0 and t < a + fd and cur > 0:
        w = e_io((t - a) / fd)
        return [(SCREEN[cur - 1][2], 1 - w), (k, w)]
    return [(k, 1.0)]


CABS = {}


def cab(name):
    if name not in CABS:
        CABS[name] = Cabin(**(CAB_H if name == 'h' else CAB_V))
    return CABS[name]


VIG = None
GRAIN = None


def post_maps():
    global VIG, GRAIN
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    d = np.sqrt(((xx - W / 2) / (W * 0.62)) ** 2 + ((yy - H / 2) / (H * 0.62)) ** 2)
    VIG = (1 - 0.42 * np.clip(d - 0.35, 0, 1) ** 1.6)[..., None]
    rng = np.random.default_rng(3)
    GRAIN = [cv2.GaussianBlur(rng.normal(0, 1, (H, W)).astype(np.float32), (0, 0), 0.6) * 0.022 for _ in range(6)]


def render(t, fi=0):
    cname, z, cx, cy, r = camera(t)
    C = cab(cname)
    # chicote (whip) nas trocas de cena
    ox = 0.0; mb = 0
    for ct in CUTS_WHIP:
        d = t - ct
        if -0.12 < d < 0.12:
            k = 1 - abs(d) / 0.12
            ox += (-1 if d < 0 else 1) * 170 * k * k
            mb = max(mb, int(90 * k * k))
    A = affine(z, cx, cy, r, ox)
    st = screen_state(t)
    on = 0.0
    if st:
        on = 1.0
        a0 = SCREEN[0][0]
        if t < a0 + 0.35:
            on = e_out((t - a0) / 0.35)
    scol = np.zeros(3, np.float32)
    for k, w in st:
        SCR.get(k); scol += SCR.col[k] * w
    src = C.frame(t, scol, on)
    if cname == 'h' and t >= 34.0:
        pass
    bg = cv2.warpAffine(src, A, (W, H), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT)
    um = cv2.warpAffine(C.unit, A, (W, H), flags=cv2.INTER_LINEAR)[..., None]
    dof = clamp((z - 1.15) * 5.5, 0, 7.5)
    if t >= 34.0:
        dof = 10.0
    if dof > 0.3:
        bl = cv2.GaussianBlur(bg, (0, 0), dof)
        keep = um if t < 34.0 else 0
        bg = bg * keep + bl * (1 - keep)
    out = bg
    # tela
    if st and on > 0:
        q = np.hstack([C.active, np.ones((4, 1), np.float32)]) @ A.T
        tw = int(math.hypot(*(q[1] - q[0]))) + 2
        th = int(math.hypot(*(q[3] - q[0]))) + 2
        lay = None
        for k, w in st:
            im = cv2.resize(SCR.get(k), (tw, th), interpolation=cv2.INTER_AREA).astype(np.float32) / 255
            lay = im * w if lay is None else lay + im * w
        lay = draw_taps(lay, t, tw, th)
        Hm = cv2.getPerspectiveTransform(np.float32([[0, 0], [tw, 0], [tw, th], [0, th]]), q.astype(np.float32))
        scr = cv2.warpPerspective(lay, Hm, (W, H), flags=cv2.INTER_LINEAR)
        rad = max(2, int(0.012 * tw))
        mk = cv2.warpPerspective(rrect_mask(tw, th, rad, 0.7), Hm, (W, H), flags=cv2.INTER_LINEAR)[..., None]
        bright = 0.93 * on
        flash = 0.0
        a0 = SCREEN[0][0]
        if a0 <= t < a0 + 0.45:
            flash = 0.55 * (1 - (t - a0) / 0.45) ** 2
        # trocas rápidas dos carros: piscada leve
        for a, b, k, fd in SCREEN:
            if 8.0 <= a < 14.0 and 0 <= t - a < 0.07:
                flash = max(flash, 0.10)
        scr = scr * bright + flash * mk
        glass = out
        comp = 1 - (1 - glass * 0.85) * (1 - np.clip(scr, 0, 1))
        out = out * (1 - mk) + comp * mk
        # brilho do vidro (reflexo diagonal)
        sheen = sheen_map(q)
        out += sheen * mk * 0.035
        # bloom
        small = cv2.resize(np.clip(scr * mk, 0, 1), (W // 4, H // 4), interpolation=cv2.INTER_AREA)
        bl = cv2.GaussianBlur(small, (0, 0), 7)
        bl = cv2.resize(bl, (W, H), interpolation=cv2.INTER_LINEAR)
        out += bl * 0.22 * on
    if mb > 2:
        kern = np.ones((1, mb), np.float32) / mb
        out = cv2.filter2D(out, -1, kern)
    # final: desfoca e escurece para o cartão final
    if t >= 34.0:
        k = e_io((t - 34.0) / 0.7)
        if k > 0.02:
            out = cv2.GaussianBlur(out, (0, 0), 0.5 + 16 * k)
        out = out * (1 - 0.6 * k)
    # degradê de cima para o texto
    out = top_gradient(out, t)
    overlay_text(out, t)
    # grade + vinheta + grão
    out = out * VIG
    lum = out.mean(2, keepdims=True)
    out = out + (np.float32([-0.012, 0.0, 0.018]) * (1 - lum) ** 2)
    out = np.clip(out, 0, 1) ** 0.96
    out = out + GRAIN[fi % len(GRAIN)][..., None]
    # entrada do preto e saída
    if t < 0.35:
        out = out * e_io(t / 0.35)
    if t > DUR - 0.6:
        out = out * e_io((DUR - t) / 0.6)
    return (np.clip(out, 0, 1) * 255 + 0.5).astype(np.uint8)


_SHEEN = {}


_YY, _XX = None, None


def sheen_map(q):
    global _YY, _XX
    if _YY is None:
        _YY, _XX = np.mgrid[0:H, 0:W].astype(np.float32)
    x0, y0 = q[:, 0].min(), q[:, 1].min()
    x1, y1 = q[:, 0].max(), q[:, 1].max()
    u = ((_XX - x0) / max(1, x1 - x0) + (_YY - y0) / max(1, y1 - y0) * 0.6)
    s = np.exp(-((u - 0.55) / 0.10) ** 2) * 0.8 + np.exp(-((u - 0.78) / 0.04) ** 2) * 0.5
    return s[..., None]


def draw_taps(lay, t, tw, th):
    for (tt, key, x, y) in TAPS:
        d = t - tt
        if 0 <= d < 0.5:
            p = d / 0.5
            sx, sy = tw / 2560.0, th / 1440.0
            if key.startswith('v_v'):
                sx, sy = tw / 1440.0, th / 2560.0
            cxp, cyp = x * sx, y * sy
            ov = lay.copy()
            rr = (16 + 70 * e_out(p)) * sx * 2
            cv2.circle(ov, (int(cxp), int(cyp)), int(rr), (1, 1, 1), -1, cv2.LINE_AA)
            a = 0.28 * (1 - p)
            lay = lay * (1 - a) + ov * a
            ov2 = lay.copy()
            cv2.circle(ov2, (int(cxp), int(cyp)), int(rr * 1.15), (1, 1, 1), max(1, int(4 * sx * 2)), cv2.LINE_AA)
            a2 = 0.7 * (1 - p)
            lay = lay * (1 - a2) + ov2 * a2
    return lay


_GRAD = None


def top_gradient(out, t):
    global _GRAD
    if _GRAD is None:
        yy = np.arange(H, dtype=np.float32)[:, None, None]
        _GRAD = np.clip(1 - yy / 560.0, 0, 1) ** 1.4
    k = 0.62
    if t >= 34.0:
        k = 0.0
    return out * (1 - _GRAD * k)


def overlay_text(out, t):
    for (a, b, lines, kw) in TEXTS:
        text_block(out, t, a, b, lines, **kw)
    # nomes dos carros na troca rápida
    for a, b, k, fd in SCREEN:
        if 8.0 <= a < 12.0 - 1e-6 and a <= t < b:
            name = dict(CARS)[k]
            fast = (b - a) < 0.3
            L1 = TextLine('CARROS', 'eyebrow')
            blit(out, L1.img, 72 - L1.ox, 150 - L1.oy, e_out((t - 8.0) / 0.3) if t < 12 else 1)
            L = TextLine(name, 'head2')
            pin = 1.0 if fast else e_out((t - a) / 0.16)
            blit(out, L.img, 72 - L.ox, 196 - L.oy + (1 - pin) * 26, pin)
            cnt = TextLine('%d de 14' % (min(14, [c for c, _ in CARS].index(k) + 1)), 'sub')
            if not fast:
                pass
    # 6 cores: nome da cor
    for a, b, k, fd in SCREEN:
        if 12.0 <= a < 14.0 and a <= t < b:
            nm = dict(COLORS)[k]
            L = TextLine(nm.upper(), 'tag')
            pin = e_out((t - a) / 0.12)
            x = W - 72 - (L.img.shape[1] - 2 * L.ox)
            blit(out, L.img, x - L.ox, 1085 - L.oy + (1 - pin) * 14, pin * (1 - e_in((t - 13.75) / 0.17)))
    for a, b, nm in VIS_TAGS:
        if a <= t < b:
            L = TextLine(nm.upper(), 'tag')
            pin = e_out((t - a) / 0.18)
            pout = e_in((t - (b - 0.12)) / 0.12) if b < 30 else e_in((t - (b - 0.25)) / 0.25)
            x = W - 72 - (L.img.shape[1] - 2 * L.ox)
            blit(out, L.img, x - L.ox, 1070 - L.oy + (1 - pin) * 14, pin * (1 - pout))
    # cartão final
    if t >= 34.2:
        p = t - 34.2
        cy = 470
        items = [('Car Launcher', 'big', 0), ('Tela inicial pra central Android', 'endsub', 26)]
        text_block(out, t, 34.25, 40.0, items, y=cy, align='center', stagger=0.12)
        names1 = 'Onix · HB20 · Gol · Strada · Corolla · Civic · Hilux'
        names2 = 'C3 · C4 Lounge · C4 Hatch · C4 Pallas · 207 · 2008 · 408'
        text_block(out, t, 34.75, 40.0, [('14 CARROS', 'eyebrow', 0), (names1, 'small', 18), (names2, 'small', 6)],
                   y=cy + 250, align='center', stagger=0.1)
        text_block(out, t, 35.3, 40.0, [('Tela deitada ou em pé  ·  consumo pelo OBD2', 'small', 0)],
                   y=cy + 470, align='center')


def main():
    post_maps()
    mode = sys.argv[1]
    if mode == 'preview':
        for s in sys.argv[2].split(','):
            t = float(s)
            fr = render(t, int(t * FPS))
            Image.fromarray(fr).save(OUT + '/prev_%05.2f.jpg' % t, quality=90)
            print('ok', t)
        return
    n = int(DUR * FPS)
    tmp = sys.argv[4] if len(sys.argv) > 4 else OUT + '/video_mudo.mp4'
    p = subprocess.Popen(['ffmpeg', '-y', '-loglevel', 'error', '-f', 'rawvideo', '-pix_fmt', 'rgb24',
                          '-s', '%dx%d' % (W, H), '-r', str(FPS), '-i', '-', '-c:v', 'libx264', '-preset', 'medium',
                          '-crf', '17', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', tmp], stdin=subprocess.PIPE)
    a = int(sys.argv[2]) if len(sys.argv) > 2 else 0
    b = int(sys.argv[3]) if len(sys.argv) > 3 else n
    for i in range(a, b):
        t = i / FPS
        p.stdin.write(render(t, i).tobytes())
        if i % 60 == 0:
            print('frame', i, flush=True)
    p.stdin.close(); p.wait()
    print('ok', tmp)


if __name__ == '__main__':
    main()

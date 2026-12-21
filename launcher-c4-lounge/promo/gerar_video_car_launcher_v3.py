# Vídeo do Car Launcher, versão 3: tomadas de cinema dentro da cabine, tela ligada desde o começo.
# 3.1: o C4 Lounge prata abre o vídeo e é o carro principal (antes era o Onix).
# Câmera lenta e estável (sem tranco na batida), profundidade 2.5D com mapa de profundidade,
# foco de lente, luzes de rua passando e reflexo no vidro da tela.
# uso: python3 gerar_video_car_launcher_v3.py preview t1,t2,...   (quadros em out/prev_*.jpg)
#      python3 gerar_video_car_launcher_v3.py sheet t1,t2,...     (folha de contato out/sheet.jpg)
#      python3 gerar_video_car_launcher_v3.py render A B saida.mp4
# Arquivos das cabines no repositório (promo/video-cabines/): b1 = cabine-motorista-a.jpg,
# b2 = cabine-motorista-b.jpg, c1 = cabine-macro-a.jpg, c2 = cabine-macro-b.jpg, cab2 = cabine-tela-deitada.jpg,
# cabv1 = cabine-tela-em-pe.jpg. Os mapas de profundidade saem de profundidade_cabines.py.
# Música (fora deste script): "Arpent", de Kevin MacLeod, domínio público (CC0), do acervo do FreePD.
import sys, os, math, subprocess
import numpy as np, cv2
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
S = '/tmp/claude-0/s/108103777404/scratchpad'
sys.path.insert(0, HERE)
sys.path.insert(0, S + '/vid3')
try:
    import make_video as mv
except ImportError:
    import gerar_video_car_launcher as mv

SRC = S + '/vid3/src'
DEP = S + '/vid3/depthmaps'
OUT = S + '/vid4/out'
os.makedirs(OUT, exist_ok=True)
W, H, FPS = mv.W, mv.H, mv.FPS
DUR = 38.0
clamp, e_io, e_out, e_in, lerp = mv.clamp, mv.e_io, mv.e_out, mv.e_in, mv.lerp
cv2.setNumThreads(int(os.environ.get('CVT', '4')))

XX, YY = np.meshgrid(np.arange(W, dtype=np.float32), np.arange(H, dtype=np.float32))


def soft(p):
    """quase linear, com começo e fim macios (câmera de cinema, sem tranco)"""
    p = clamp(p)
    return 0.5 * p + 0.5 * p * p * (3 - 2 * p)


def warp_rrect(quad, hw, r_frac=0.025, feather=1.0):
    q = np.float32(quad)
    we = (np.linalg.norm(q[1] - q[0]) + np.linalg.norm(q[2] - q[3])) / 2
    he = (np.linalg.norm(q[3] - q[0]) + np.linalg.norm(q[2] - q[1])) / 2
    GW = 800
    GH = max(60, int(GW * he / we))
    m = mv.rrect_mask(GW, GH, max(2, int(r_frac * GW)), 0.0)
    Hm = cv2.getPerspectiveTransform(np.float32([[0, 0], [GW, 0], [GW, GH], [0, GH]]), q)
    o = cv2.warpPerspective(m, Hm, (hw[1], hw[0]), flags=cv2.INTER_LINEAR)
    return cv2.GaussianBlur(o, (0, 0), feather) if feather > 0 else o


# ---------------------------------------------------------------- cenas (fotos de cabine + profundidade)
CFG = {
    'c1': dict(quad=[(298, 370), (1124, 351), (985, 950), (252, 828)], asp='h',
               inset=(0.03, 0.04, 0.03, 0.045), refl=0.15, vp=(560, 150)),
    'c2': dict(quad=[(243, 320), (1092, 285), (1056, 848), (170, 800)], asp='h',
               inset=(0.03, 0.045, 0.03, 0.045), refl=0.15, vp=(640, 150)),
    'b1': dict(quad=[(410, 521), (1046, 549), (992, 1029), (362, 975)], asp='q',
               inset=(0.025, 0.03, 0.025, 0.03), refl=0.15, vp=(760, 300)),
    'b2': dict(quad=[(432, 522), (1048, 528), (1069, 992), (436, 1018)], asp='q',
               inset=(0.025, 0.03, 0.025, 0.03), refl=0.15, vp=(700, 260)),
    'cab2': dict(quad=[(389, 604), (906, 604), (906, 860), (389, 860)], asp='h',
                 active=[(443, 607), (889, 607), (889, 858), (443, 858)], refl=0.45, vp=(640, 400), rr=0.02),
    'cabv1': dict(quad=[(480, 492), (816, 492), (816, 1084), (480, 1084)], asp='v',
                  active=[(492, 499), (810, 499), (803, 1076), (486, 1074)], refl=0.45, vp=(640, 330), rr=0.035),
}


class Scene:
    def __init__(self, name, quad, asp, inset=(0.03, 0.04, 0.03, 0.04), active=None, refl=0.5, paint=(),
                 vp=(640, 300), rr=0.03):
        bgr = cv2.imread(SRC + '/' + name + '.jpg')
        for (x0, y0, x1, y1) in paint:
            m = np.zeros(bgr.shape[:2], np.uint8)
            m[y0:y1, x0:x1] = 255
            bgr = cv2.inpaint(bgr, m, 6, cv2.INPAINT_TELEA)
        self.img = cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB).astype(np.float32) / 255
        self.h, self.w = self.img.shape[:2]
        sh = (self.h, self.w)
        d = np.load(DEP + '/' + name + '.npy').astype(np.float32)
        self.quad = np.float32(quad)
        self.asp, self.refl_glass, self.vp = asp, refl, vp
        self.glass = warp_rrect(self.quad, sh, rr, 1.0)
        yy, xx = np.mgrid[0:self.h, 0:self.w].astype(np.float32)
        inner = cv2.erode((self.glass > 0.5).astype(np.uint8), np.ones((31, 31), np.uint8)) > 0
        A = np.c_[xx[inner], yy[inner], np.ones(int(inner.sum()), np.float32)].astype(np.float64)
        self.plane = np.linalg.lstsq(A, d[inner].astype(np.float64), rcond=None)[0]
        plane = (self.plane[0] * xx + self.plane[1] * yy + self.plane[2]).astype(np.float32)
        gd = cv2.dilate((self.glass > 0.3).astype(np.uint8), np.ones((11, 11), np.uint8)).astype(np.float32)
        gd = cv2.GaussianBlur(gd, (0, 0), 3)
        self.d = d * (1 - gd) + plane * gd
        dd = cv2.GaussianBlur(cv2.dilate(d, np.ones((13, 13), np.uint8)), (0, 0), 5)
        self.dd = dd * (1 - gd) + plane * gd
        if active is None:
            l, t, r, b = inset
            Hg = cv2.getPerspectiveTransform(np.float32([[0, 0], [1, 0], [1, 1], [0, 1]]), self.quad)
            active = cv2.perspectiveTransform(np.float32([[[l, t], [1 - r, t], [1 - r, 1 - b], [l, 1 - b]]]), Hg)[0]
        self.active = np.float32(active)
        c = self.active.mean(0)
        self.dscreen = float(self.plane[0] * c[0] + self.plane[1] * c[1] + self.plane[2])
        am = np.zeros(sh, np.float32)
        cv2.fillPoly(am, [self.active.astype(np.int32)], 1.0)
        gdil = cv2.dilate((self.glass > 0.1).astype(np.uint8), np.ones((17, 17), np.uint8)).astype(np.float32)
        self.spill = (cv2.GaussianBlur(am, (0, 0), 70) + cv2.GaussianBlur(am, (0, 0), 22) * 0.55) * (1 - gdil)
        lum = self.img.mean(2)
        self.reflect = np.clip(lum * 1.5 + 0.05, 0, 1)
        far = np.clip((0.15 - self.d) / 0.09, 0, 1)
        self.far = cv2.GaussianBlur(far, (0, 0), 3)
        # fundo que "anda": só as cores da rua, estendidas por convolução normalizada
        m = (self.far > 0.6).astype(np.float32)
        num = cv2.GaussianBlur(self.img * m[..., None], (0, 0), 25)
        den = cv2.GaussianBlur(m, (0, 0), 25)[..., None]
        fill = num / np.maximum(den, 1e-3)
        self.plate = cv2.GaussianBlur(self.img * m[..., None] + fill * (1 - m[..., None]), (0, 0), 1.5)

    def fwd(self, pts, cam):
        pts = np.float32(pts)
        dp = (self.plane[0] * pts[:, 0] + self.plane[1] * pts[:, 1] + self.plane[2]).astype(np.float32)[:, None]
        c = np.float32([cam['cx'], cam['cy']])
        T = np.float32([cam['tx'], cam['ty']])
        return c + (pts - c + T * dp) / (1 - cam['tz'] * dp)

    def back_map(self, cam):
        z, cx, cy = cam['z'], cam['cx'], cam['cy']
        r = math.radians(cam.get('rot', 0.0))
        cs, sn = math.cos(r), math.sin(r)
        ox = (XX - W / 2) / z
        oy = (YY - H / 2) / z
        qx = cx + cs * ox + sn * oy
        qy = cy - sn * ox + cs * oy
        tx, ty, tz = cam['tx'], cam['ty'], cam['tz']
        px, py = qx, qy
        if abs(tx) + abs(ty) + abs(tz) * 100 > 1e-3:
            for _ in range(3):
                dd = cv2.remap(self.dd, px, py, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
                k = 1 - tz * dd
                px = cx + (qx - cx) * k - tx * dd
                py = cy + (qy - cy) * k - ty * dd
        return px.astype(np.float32), py.astype(np.float32)


def to_out(P, cam):
    r = math.radians(cam.get('rot', 0.0))
    cs, sn = math.cos(r), math.sin(r)
    d = P - np.float32([cam['cx'], cam['cy']])
    x = cam['z'] * (cs * d[:, 0] - sn * d[:, 1]) + W / 2
    y = cam['z'] * (sn * d[:, 0] + cs * d[:, 1]) + H / 2
    return np.stack([x, y], 1).astype(np.float32)


SCN = {}


def scene(n):
    if n not in SCN:
        SCN[n] = Scene(n, **CFG[n])
    return SCN[n]


# ---------------------------------------------------------------- tomadas
def C(z, cx, cy, tx=0.0, ty=0.0, tz=0.0, rot=0.0):
    return dict(z=z, cx=cx, cy=cy, tx=tx, ty=ty, tz=tz, rot=rot)


# foco: lista de (t, valor); 'S' = plano da tela. A = abertura (px de desfoque por unidade de profundidade)
SHOTS = [
    dict(t0=0.0, t1=6.0, sc='b1', c0=C(1.00, 690, 762, -14, 0, 0.0), c1=C(1.12, 705, 755, 12, 0, 0.035),
         focus=[(0, 'S')], A=20, side='top'),
    dict(t0=6.0, t1=8.0, sc='c2', c0=C(1.02, 640, 690, 10, 0, 0.0), c1=C(1.08, 636, 682, -6, 0, 0.03),
         focus=[(0, 'S')], A=20, side='bottom'),
    dict(t0=8.0, t1=12.0, sc='b2', c0=C(1.06, 735, 790, -14, 0, 0.0), c1=C(1.14, 745, 785, 12, 0, 0.03),
         focus=[(0, 'S')], A=20, side='top'),
    dict(t0=12.0, t1=14.0, sc='c1', c0=C(1.00, 660, 760, 12, 0, 0.0), c1=C(1.06, 650, 755, -8, 0, 0.03),
         focus=[(0, 'S')], A=20, side='bottom'),
    dict(t0=14.0, t1=18.0, sc='cab2', c0=C(1.28, 652, 765, 0, 0, 0.0), c1=C(1.60, 666, 732, 0, 0, 0.07),
         focus=[(0, 'S')], A=16, side='top'),
    dict(t0=18.0, t1=22.0, sc='b1', c0=C(1.08, 700, 715, 10, 0, 0.0), c1=C(1.14, 705, 712, -8, 0, 0.03),
         focus=[(0, 'S')], A=20, side='top'),
    dict(t0=22.0, t1=26.0, sc='c2', c0=C(1.06, 640, 680, -8, 0, 0.0), c1=C(1.22, 640, 670, 6, 0, 0.03),
         focus=[(0, 'S')], A=20, side='bottom'),
    dict(t0=26.0, t1=30.0, sc='c1', c0=C(1.12, 655, 760, -10, 0, 0.0), c1=C(1.20, 650, 760, 8, 0, 0.03),
         focus=[(0, 'S')], A=20, side='bottom'),
    dict(t0=30.0, t1=34.0, sc='cabv1', c0=C(0.98, 646, 760, 0, 0, 0.0), c1=C(1.40, 648, 690, 0, 0, 0.07),
         focus=[(0, 'S')], A=16, side='top'),
    dict(t0=34.0, t1=38.5, sc='c2', c0=C(1.05, 640, 600, 0, 0, 0.0), c1=C(1.12, 640, 600, 0, 0, 0.02),
         focus=[(0, 'S')], A=20, side='none'),
]


def shot_at(t):
    for s in SHOTS:
        if s['t0'] <= t < s['t1']:
            return s
    return SHOTS[-1]


def focus_at(s, t, sc):
    ks = [(s['t0'] + a, sc.dscreen if v == 'S' else v) for a, v in s['focus']]
    if t <= ks[0][0]:
        return ks[0][1]
    for (a, va), (b, vb) in zip(ks, ks[1:]):
        if a <= t < b:
            return lerp(va, vb, e_io((t - a) / (b - a)))
    return ks[-1][1]


# ---------------------------------------------------------------- telas
# O C4 Lounge prata é o carro principal: abre e fecha o vídeo, aparece nas cores, no mapa e nos
# visuais (v_c4: captura 16:9; v43_c4: 4:3). O Onix e os outros continuam na troca de carros.
C4Q = os.environ.get('C4Q', 'v43_c4')
HERO = {'v_g_01': 'v_c4', 'v_p_nav': 'v_p_nav_c4', 'v_p_rotas': 'v_p_rotas_c4', 'v_lista': 'v_lista_c4'}
C4_CORES = [('v_c4', 'prata'), ('v_c4c_3', 'branco'), ('v_c4c_2', 'cinza'), ('v_c4c_0', 'preto'),
            ('v_c4c_4', 'vermelho'), ('v_c4c_5', 'azul')]


def _hero(x):
    a, b, k, fd = x
    if 8.0 <= a < 12.0 - 1e-6:      # troca de carros: fica como está (começa no Onix, tocado na lista)
        return x
    if 12.0 <= a < 14.0 - 1e-6:     # cores: as do C4 Lounge
        return (a, b, C4_CORES[int(round((a - 12.0) * 3))][0], fd)
    return (a, b, HERO.get(k, k), fd)


SCREEN = [(0.0, 6.0, 'v_c4', 0.0)] + [_hero(x) for x in mv.SCREEN if x[0] >= 6.0]


def key_for(k, asp):
    if asp == 'q':
        if k == 'v_c4':
            return C4Q
        if k.startswith('v_g_'):
            return 'v43_g_' + k[4:]
        return {'v_obd': 'v43_obd', 'v_gauge': 'v43_gauge', 'v_p_nav': 'v43_nav', 'v_p_rotas': 'v43_rotas'}.get(k, k)
    return k


def screen_state(t):
    cur = None
    for i, (a, b, k, fd) in enumerate(SCREEN):
        if a <= t < b:
            cur = i
            break
    if cur is None:
        return [(SCREEN[-1][2], 1.0)]
    a, b, k, fd = SCREEN[cur]
    if fd > 0 and t < a + fd and cur > 0:
        w = e_io((t - a) / fd)
        return [(SCREEN[cur - 1][2], 1 - w), (k, w)]
    return [(k, 1.0)]


def screen_on(t):
    return 1.0


# ---------------------------------------------------------------- luz
def sweeps(t, xn, yn):
    """postes passando: faixa de luz quente que atravessa a cabine"""
    P = 2.3
    k = math.floor(t / P)
    acc = None
    for j in (k - 1, k):
        tt = (t - j * P) / 1.5
        if tt < 0 or tt > 1.0:
            continue
        side = 1 if j % 2 == 0 else -1
        pos = lerp(-0.35, 1.35, tt)
        u = yn * 0.85 + side * (xn - 0.5) * 0.5
        band = np.exp(-((u - pos) / 0.16) ** 2)
        amp = 0.13 * math.sin(math.pi * tt)
        b = band * amp
        acc = b if acc is None else acc + b
    return acc


def glass_sheen(t, xn, yn, cam):
    """reflexo comprido no vidro que desliza com a câmera e com os postes"""
    u = xn * 0.8 + yn * 0.6 + cam['tx'] * 0.004 + cam['cx'] * 0.0004
    s = np.exp(-((u - 0.95) / 0.06) ** 2) * 0.5 + np.exp(-((u - 1.12) / 0.025) ** 2) * 0.35
    P = 2.3
    tt = ((t / P) % 1.0) / (1.5 / P)
    if tt <= 1.0:
        pos = lerp(-0.2, 1.8, tt)
        s = s + np.exp(-((u - pos) / 0.05) ** 2) * 0.9 * math.sin(math.pi * tt)
    return s


# ---------------------------------------------------------------- desfoque de lente
DOF_S = [0.0, 1.2, 2.5, 5.0, 10.0, 20.0]


def dof(img, coc):
    lv = [img, cv2.GaussianBlur(img, (0, 0), 1.2), cv2.GaussianBlur(img, (0, 0), 2.5)]
    for f in (2, 4, 8):
        sm = cv2.resize(img, (W // f, H // f), interpolation=cv2.INTER_AREA)
        sm = cv2.GaussianBlur(sm, (0, 0), 2.5)
        lv.append(cv2.resize(sm, (W, H), interpolation=cv2.INTER_LINEAR))
    out = np.zeros_like(img)
    c = np.clip(coc, 0, DOF_S[-1])
    for i, L in enumerate(lv):
        s = DOF_S[i]
        w = np.zeros_like(c)
        if i > 0:
            a = DOF_S[i - 1]
            m = (c >= a) & (c <= s)
            w[m] = (c[m] - a) / (s - a)
        if i < len(lv) - 1:
            b = DOF_S[i + 1]
            m = (c > s) & (c < b)
            w[m] = (b - c[m]) / (b - s)
        if i == 0:
            w[c <= 0] = 1.0
        out += L * w[..., None]
    return out


# ---------------------------------------------------------------- texto
TEXTS = [(a, b, lines) for (a, b, lines, kw) in mv.TEXTS if a not in (18.15, 20.1)] + [
    (18.15, 19.9, [('COM LEITOR OBD2', 'eyebrow', 0), ('Consumo médio', 'head', 14), ('em tempo real', 'head', 0),
                   ('precisa de um leitor OBD2 Bluetooth (ELM327)', 'sub', 16)]),
    (20.1, 21.9, [('COM LEITOR OBD2', 'eyebrow', 0), ('Rotação, motor', 'head', 14), ('e bateria', 'head', 0),
                  ('ligado na entrada OBD do carro', 'sub', 16)]),
]
_GT = None
_GB = None


def grads():
    global _GT, _GB
    if _GT is None:
        yy = np.arange(H, dtype=np.float32)[:, None, None]
        _GT = np.clip(1 - yy / 560.0, 0, 1) ** 1.4
        _GB = np.clip(1 - (H - yy) / 700.0, 0, 1) ** 1.3
    return _GT, _GB


def block_h(lines):
    h = 0
    for txt, st, gap in lines:
        L = mv.TextLine(txt, st)
        h += gap + L.img.shape[0] - 2 * L.oy
    return h


def text_y(lines, side):
    if side == 'bottom':
        return H - 92 - block_h(lines)
    return 150


def overlay_text(out, t):
    s = shot_at(t)
    side = s['side']
    for (a, b, lines) in TEXTS:
        if a - 0.01 <= t <= b + 0.01:
            mv.text_block(out, t, a, b, lines, y=text_y(lines, shot_at((a + b) / 2)['side']))
    # nomes dos carros na troca rápida
    for a, b, k, fd in SCREEN:
        if 8.0 <= a < 12.0 - 1e-6 and a <= t < b:
            name = dict(mv.CARS)[k]
            fast = (b - a) < 0.3
            L1 = mv.TextLine('CARROS', 'eyebrow')
            mv.blit(out, L1.img, 72 - L1.ox, 150 - L1.oy, e_out((t - 8.0) / 0.3))
            L = mv.TextLine(name, 'head2')
            pin = 1.0 if fast else e_out((t - a) / 0.16)
            mv.blit(out, L.img, 72 - L.ox, 196 - L.oy + (1 - pin) * 26, pin)
    # cores
    for a, b, k, fd in SCREEN:
        if 12.0 <= a < 14.0 and a <= t < b:
            nm = dict(C4_CORES)[k]
            L = mv.TextLine(nm.upper(), 'tag')
            pin = e_out((t - a) / 0.12)
            lines = [l for (aa, bb, l) in TEXTS if aa == 12.0][0]
            y0 = text_y(lines, 'bottom')
            x = W - 72 - (L.img.shape[1] - 2 * L.ox)
            mv.blit(out, L.img, x - L.ox, y0 + 40 - L.oy + (1 - pin) * 14, pin * (1 - e_in((t - 13.75) / 0.17)))
    for a, b, nm in mv.VIS_TAGS:
        if a <= t < b:
            L = mv.TextLine(nm.upper(), 'tag')
            pin = e_out((t - a) / 0.18)
            pout = e_in((t - (b - 0.12)) / 0.12) if b < 30 else e_in((t - (b - 0.25)) / 0.25)
            x = W - 72 - (L.img.shape[1] - 2 * L.ox)
            mv.blit(out, L.img, x - L.ox, H - 200 - L.oy + (1 - pin) * 14, pin * (1 - pout))
    if t >= 34.2:
        cy = 470
        items = [('Car Launcher', 'big', 0), ('Tela inicial pra central Android', 'endsub', 26)]
        mv.text_block(out, t, 34.25, 40.0, items, y=cy, align='center', stagger=0.12)
        names1 = 'C4 Lounge · Onix · HB20 · Gol · Strada · Corolla · Civic'
        names2 = 'Hilux · C3 · C4 Hatch · C4 Pallas · 207 · 2008 · 408'
        mv.text_block(out, t, 34.75, 40.0, [('14 CARROS', 'eyebrow', 0), (names1, 'small', 18), (names2, 'small', 6)],
                      y=cy + 250, align='center', stagger=0.1)
        mv.text_block(out, t, 35.3, 40.0, [('Tela deitada ou em pé', 'small', 0),
                                           ('Consumo e dados do motor em tempo real', 'small', 22),
                                           ('precisam de um leitor OBD2 Bluetooth (ELM327)', 'small', 4)],
                      y=cy + 450, align='center', stagger=0.1)


# ---------------------------------------------------------------- quadro
def render(t, fi=0):
    s = shot_at(t)
    sc = scene(s['sc'])
    e = soft((t - s['t0']) / (s['t1'] - s['t0']))
    cam = {k: lerp(s['c0'][k], s['c1'][k], e) for k in s['c0']}
    px, py = sc.back_map(cam)
    bg = cv2.remap(sc.img, px, py, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT)
    dmap = cv2.remap(sc.d, px, py, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
    far = cv2.remap(sc.far, px, py, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)[..., None]
    refl = cv2.remap(sc.reflect, px, py, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)[..., None]
    glass = cv2.remap(sc.glass, px, py, cv2.INTER_LINEAR, borderMode=cv2.BORDER_CONSTANT)[..., None]
    # rua passando pelo para-brisa
    T = 3.6
    ph = (t / T) % 1.0
    acc = 0
    ws = 0
    for k in (0.0, 0.5):
        f = (ph + k) % 1.0
        z = 1.0 + 0.11 * f
        wk = math.sin(math.pi * f) + 1e-3
        fx = sc.vp[0] + (px - sc.vp[0]) / z
        fy = sc.vp[1] + (py - sc.vp[1]) / z
        acc = acc + cv2.remap(sc.plate, fx, fy, cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT) * wk
        ws += wk
    bg = bg * (1 - far) + (acc / ws) * far
    xn, yn = px / sc.w, py / sc.h
    st = screen_state(t)
    on = screen_on(t) if st else 0.0
    scol = np.zeros(3, np.float32)
    for k, w in st:
        kk = key_for(k, sc.asp)
        mv.SCR.get(kk)
        scol += mv.SCR.col[kk] * w
    if on > 0:
        spill = cv2.remap(sc.spill, px, py, cv2.INTER_LINEAR, borderMode=cv2.BORDER_CONSTANT)[..., None]
        bg = bg + spill * refl * (scol * 0.5 * on)
    sw = sweeps(t, xn, yn)
    if sw is not None:
        bg = bg + (sw[..., None] * np.float32([1.0, 0.6, 0.3])) * refl * (1 - far) * (1 - glass * 0.85)
    out = bg
    if st and on > 0:
        q = to_out(sc.fwd(sc.active, cam), cam)
        tw = int(max(np.linalg.norm(q[1] - q[0]), np.linalg.norm(q[2] - q[3]))) + 2
        th = int(max(np.linalg.norm(q[3] - q[0]), np.linalg.norm(q[2] - q[1]))) + 2
        lay = None
        for k, w in st:
            im = cv2.resize(mv.SCR.get(key_for(k, sc.asp)), (tw, th), interpolation=cv2.INTER_AREA).astype(np.float32) / 255
            lay = im * w if lay is None else lay + im * w
        lay = mv.draw_taps(lay, t, tw, th)
        Hm = cv2.getPerspectiveTransform(np.float32([[0, 0], [tw, 0], [tw, th], [0, th]]), q)
        scr = cv2.warpPerspective(lay, Hm, (W, H), flags=cv2.INTER_LINEAR)
        rad = max(2, int(0.012 * tw))
        mk = cv2.warpPerspective(mv.rrect_mask(tw, th, rad, 0.7), Hm, (W, H), flags=cv2.INTER_LINEAR)[..., None]
        scr = scr * (0.92 * on)
        comp = 1 - (1 - out * sc.refl_glass) * (1 - np.clip(scr, 0, 1))
        out = out * (1 - mk) + comp * mk + mk * (0.012 * on)
        small = cv2.resize(np.clip(scr * mk, 0, 1), (W // 4, H // 4), interpolation=cv2.INTER_AREA)
        bl = cv2.resize(cv2.GaussianBlur(small, (0, 0), 7), (W, H), interpolation=cv2.INTER_LINEAR)
        out = out + bl * 0.20 * on
    # reflexo no vidro (sempre, mais forte com a tela apagada)
    out = out + glass_sheen(t, xn, yn, cam)[..., None] * glass * 0.03
    # foco de lente
    fz = focus_at(s, t, sc)
    coc = np.maximum(np.abs(dmap - fz) * s['A'] - 0.35, 0)
    near = np.where(dmap > fz, coc, 0).astype(np.float32)
    near = cv2.GaussianBlur(cv2.dilate(near, np.ones((15, 15), np.uint8)), (0, 0), 6)
    coc = np.maximum(coc, near * 0.9)
    if t >= 34.0:
        coc = coc + 14 * e_io((t - 34.0) / 0.8)
    out = dof(out, coc)
    # brilho (halation) e riscos anamórficos nas luzes fortes
    lum = out.mean(2, keepdims=True)
    hi = np.clip((lum - 0.6) / 0.4, 0, 1) ** 2 * out
    sm = cv2.resize(hi, (W // 4, H // 4), interpolation=cv2.INTER_AREA)
    glow = cv2.GaussianBlur(sm, (0, 0), 5) + cv2.GaussianBlur(sm, (0, 0), 16) * 0.7
    out = out + cv2.resize(glow, (W, H)) * np.float32([0.30, 0.24, 0.18])
    hi2 = np.clip((lum - 0.78) / 0.22, 0, 1) ** 2
    sm2 = cv2.resize(hi2, (W // 4, H // 4), interpolation=cv2.INTER_AREA)
    streak = cv2.blur(sm2, (71, 1))
    streak = cv2.resize(cv2.GaussianBlur(streak, (0, 0), 1.0), (W, H))[..., None]
    out = out + streak * np.float32([0.10, 0.20, 0.42])
    if t >= 34.0:
        out = out * (1 - 0.55 * e_io((t - 34.0) / 0.8))
    # degradê para o texto
    GT, GB = grads()
    if s['side'] == 'top':
        out = out * (1 - GT * 0.6)
    elif s['side'] == 'bottom':
        out = out * (1 - GB * 0.82)
    overlay_text(out, t)
    # cor de cinema: sombras frias, luzes quentes, curva em S suave
    lum = out.mean(2, keepdims=True)
    out = out + np.float32([-0.010, 0.002, 0.020]) * (1 - lum) ** 2 + np.float32([0.012, 0.004, -0.010]) * lum ** 2
    out = np.clip(out, 0, 1)
    out = out * 0.8 + (out * out * (3 - 2 * out)) * 0.2
    out = out * mv.VIG
    out = out + mv.GRAIN[fi % len(mv.GRAIN)][..., None] * 0.8
    if t < 0.5:
        out = out * e_io(t / 0.5)
    if t > DUR - 0.6:
        out = out * e_io((DUR - t) / 0.6)
    return (np.clip(out, 0, 1) * 255 + 0.5).astype(np.uint8)


def main():
    mv.post_maps()
    mode = sys.argv[1]
    if mode in ('preview', 'sheet'):
        ts = [float(x) for x in sys.argv[2].split(',')]
        frs = []
        for t in ts:
            fr = render(t, int(t * FPS))
            if mode == 'preview':
                Image.fromarray(fr).save(OUT + '/prev_%05.2f.jpg' % t, quality=90)
            frs.append(cv2.resize(fr, (W // 3, H // 3), interpolation=cv2.INTER_AREA))
            print('ok', t, flush=True)
        if mode == 'sheet':
            n = len(frs)
            cols = 4
            rows = (n + cols - 1) // cols
            sheet = np.zeros((rows * (H // 3), cols * (W // 3), 3), np.uint8)
            for i, f in enumerate(frs):
                r, c = divmod(i, cols)
                sheet[r * (H // 3):(r + 1) * (H // 3), c * (W // 3):(c + 1) * (W // 3)] = f
            Image.fromarray(sheet).save(OUT + '/' + (sys.argv[3] if len(sys.argv) > 3 else 'sheet.jpg'), quality=88)
        return
    n = int(DUR * FPS)
    a = int(sys.argv[2]) if len(sys.argv) > 2 else 0
    b = int(sys.argv[3]) if len(sys.argv) > 3 else n
    tmp = sys.argv[4] if len(sys.argv) > 4 else OUT + '/video_mudo.mp4'
    p = subprocess.Popen(['ffmpeg', '-y', '-loglevel', 'error', '-f', 'rawvideo', '-pix_fmt', 'rgb24',
                          '-s', '%dx%d' % (W, H), '-r', str(FPS), '-i', '-', '-c:v', 'libx264', '-preset', 'medium',
                          '-crf', '17', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', tmp], stdin=subprocess.PIPE)
    for i in range(a, b):
        p.stdin.write(render(i / FPS, i).tobytes())
        if i % 60 == 0:
            print('frame', i, flush=True)
    p.stdin.close()
    p.wait()
    print('ok', tmp)


if __name__ == '__main__':
    main()

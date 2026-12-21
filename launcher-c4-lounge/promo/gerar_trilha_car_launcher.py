# Trilha original para o vídeo (120 BPM, lá menor), sintetizada aqui: sem direitos de terceiros.
import numpy as np, wave, math

SR = 44100
DUR = 38.5
N = int(DUR * SR)
BEAT = 0.5
BAR = 2.0
rng = np.random.default_rng(11)
OUT = '/tmp/claude-0/s/108103777404/scratchpad/vid3/out/trilha.wav'

L = np.zeros(N); R = np.zeros(N)
RL = np.zeros(N); RR = np.zeros(N)       # envio para o reverb


def mf(m):
    return 440.0 * 2 ** ((m - 69) / 12.0)


def add(start, sig, g=1.0, pan=0.0, rev=0.0):
    i0 = int(round(start * SR))
    if sig.ndim == 1:
        sl, sr_ = sig, sig
    else:
        sl, sr_ = sig[0], sig[1]
    if i0 < 0:
        sl, sr_ = sl[-i0:], sr_[-i0:]; i0 = 0
    n = min(len(sl), N - i0)
    if n <= 0:
        return
    gl = g * math.cos((pan + 1) * math.pi / 4) * math.sqrt(2)
    gr = g * math.sin((pan + 1) * math.pi / 4) * math.sqrt(2)
    L[i0:i0 + n] += sl[:n] * gl; R[i0:i0 + n] += sr_[:n] * gr
    if rev > 0:
        RL[i0:i0 + n] += sl[:n] * gl * rev; RR[i0:i0 + n] += sr_[:n] * gr * rev


def fft_filter(x, lo=None, hi=None, order=2):
    X = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    h = np.ones_like(f)
    if hi:
        h *= 1 / np.sqrt(1 + (f / hi) ** (2 * order))
    if lo:
        h *= 1 / np.sqrt(1 + (lo / np.maximum(f, 1e-3)) ** (2 * order))
    return np.fft.irfft(X * h, len(x))


def tt(d):
    return np.arange(int(d * SR)) / SR


def in_gap(t, gaps):
    return any(a <= t < b for a, b in gaps)


GAPS = [(0, 2.0), (13.5, 14.0), (25.5, 26.0), (33.0, 40)]

# ------------------------------------------------------------------ bateria
def kick():
    t = tt(0.5)
    f = 44 + 115 * np.exp(-t * 30)
    ph = 2 * np.pi * np.cumsum(f) / SR
    s = np.sin(ph) * np.exp(-t * 6.5)
    click = fft_filter(rng.normal(0, 1, len(t)), lo=1500) * np.exp(-t * 400) * 0.25
    return np.tanh((s + click) * 1.6) / np.tanh(1.6)


HAT_NOISE = fft_filter(rng.normal(0, 1, SR), lo=7000, order=3)


def hat(d=0.06, dec=55):
    t = tt(d)
    return HAT_NOISE[:len(t)] * np.exp(-t * dec)


def clap():
    t = tt(0.45)
    n = fft_filter(rng.normal(0, 1, len(t)), lo=900, hi=4200)
    env = np.zeros_like(t)
    for o in (0.0, 0.009, 0.018):
        m = t >= o
        env[m] += np.exp(-(t[m] - o) * 140)
    env += np.exp(-np.maximum(t - 0.02, 0) * 16) * (t >= 0.02) * 0.55
    return n * env * 0.5


K, C = kick(), clap()
beats = np.arange(0, 34.0, BEAT)
for b in beats:
    if in_gap(b, GAPS):
        continue
    add(b, K, 0.55)
    # palma no 2 e no 4, a partir dos 6 s
    if b >= 6.0 and int(round(b / BEAT)) % 2 == 1:
        add(b, C, 0.75, pan=0.05, rev=0.35)
    # chimbal no contratempo
    add(b + 0.25, hat(), 0.32, pan=0.25)
    if 8.0 <= b < 13.5 or 26.0 <= b < 33.0:
        add(b + 0.125, hat(0.04, 80), 0.15, pan=-0.3)
        add(b + 0.375, hat(0.04, 80), 0.15, pan=-0.3)
# virada antes do 14 s
for i in range(16):
    tb = 13.0 + i * (1.0 / 16)
    add(tb, C, 0.2 + 0.5 * (i / 15) ** 1.5, pan=(-1) ** i * 0.2, rev=0.25)

# ------------------------------------------------------------------ harmonia
CHORDS = [  # lá menor, fá, dó, sol
    (45, [57, 60, 64]),
    (41, [57, 60, 65]),
    (48, [55, 60, 64]),
    (43, [55, 59, 62]),
]


def saw_note(f, d, bright, det=(-8, 0, 8), nh=12):
    t = tt(d)
    out = np.zeros((2, len(t)))
    for i, c in enumerate(det):
        ff = f * 2 ** (c / 1200)
        ph = rng.uniform(0, 2 * np.pi)
        s = np.zeros(len(t))
        for n in range(1, nh + 1):
            if ff * n > 9000:
                break
            s += (1 / n) * math.exp(-(n - 1) / bright) * np.sin(2 * np.pi * ff * n * t + ph * n)
        if i == 0:
            out[0] += s
        elif i == 2:
            out[1] += s
        else:
            out += s * 0.7
    return out


for bar in range(19):
    t0 = bar * BAR
    root, notes = CHORDS[bar % 4]
    bright = 2.2 if t0 < 2 else (3.6 if t0 >= 34 else 5.0)
    d = BAR + 0.9
    t = tt(d)
    env = np.minimum(1, t / 0.32) * np.where(t > BAR, np.exp(-(t - BAR) / 0.35), 1.0)
    if t0 >= 34:
        env = np.minimum(1, t / 0.5) * np.exp(-np.maximum(t - 1.0, 0) / 1.6)
    pad = np.zeros((2, len(t)))
    for m in notes:
        pad += saw_note(mf(m), d, bright)
    pad += saw_note(mf(root), d, bright * 0.8, det=(-4, 0, 4), nh=8) * 0.8
    # pulsação de sidechain com o bumbo
    tb = (t + t0) % BEAT
    duck = np.ones_like(t)
    if 2.0 <= t0 < 34.0:
        duck = 1 - 0.45 * np.exp(-tb * 9)
    add(t0, pad * env * duck, 0.12, rev=0.35)

# baixo: contratempo + sub
def bass_pluck(f, d=0.24):
    t = tt(d)
    s = np.zeros(len(t))
    for n in range(1, 11):
        s += (1 / n) * np.sin(2 * np.pi * f * n * t) * np.exp(-t * (6 + n * 2.5))
    return s * np.minimum(1, t / 0.004)


for b in beats:
    if in_gap(b, GAPS):
        continue
    bar = int(b // BAR)
    root = CHORDS[bar % 4][0]
    f = mf(root - 12)
    add(b + 0.25, bass_pluck(mf(root)), 0.5)
    t = tt(BEAT)
    sub = np.sin(2 * np.pi * f * t) * (1 - np.exp(-t * 60)) * (1 - 0.9 * np.exp(-t * 7)) * np.exp(-np.maximum(t - 0.4, 0) * 30)
    add(b, sub, 0.15)

# arpejo (semicolcheias) com eco pingue-pongue
def pluck(f, d=0.32):
    t = tt(d)
    s = np.zeros(len(t))
    for n in range(1, 9):
        s += (1 / n) * np.sin(2 * np.pi * f * n * t) * np.exp(-t * (9 + n * 6))
    return s * np.minimum(1, t / 0.002)


ORDER = [0, 1, 2, 3, 2, 1, 2, 3]
for i in range(int((34.0 - 8.0) / 0.125)):
    tn = 8.0 + i * 0.125
    if in_gap(tn, [(13.5, 14.0), (25.5, 26.0)]):
        continue
    bar = int(tn // BAR)
    root, notes = CHORDS[bar % 4]
    tones = [notes[0] + 12, notes[1] + 12, notes[2] + 12, notes[0] + 24]
    m = tones[ORDER[i % 8]]
    acc = 1.0 if i % 4 == 0 else 0.7
    p = pluck(mf(m))
    add(tn, p, 0.17 * acc, pan=-0.25, rev=0.25)
    for k, (dl, g, pn) in enumerate([(0.375, 0.45, 0.6), (0.75, 0.25, -0.5), (1.125, 0.13, 0.5)]):
        add(tn + dl, p, 0.17 * acc * g, pan=pn)

# ------------------------------------------------------------------ efeitos
def riser(d, peak=1.0):
    t = tt(d)
    u = t / d
    base = rng.normal(0, 1, len(t))
    cuts = [500, 1100, 2400, 5000, 10000]
    vers = [fft_filter(base, hi=c, lo=200) for c in cuts]
    pos = u * (len(cuts) - 1)
    s = np.zeros(len(t))
    for k in range(len(cuts)):
        w = np.clip(1 - np.abs(pos - k), 0, 1)
        s += vers[k] * w
    s *= u ** 2.2
    glide = np.sin(2 * np.pi * np.cumsum(220 * 2 ** (u * 2.5)) / SR) * u ** 3 * 0.35
    out = (s * 0.5 + glide) * peak
    out[-int(0.01 * SR):] *= np.linspace(1, 0, int(0.01 * SR))
    return out


def impact(big=1.0):
    t = tt(2.5)
    f = 30 + 42 * np.exp(-t * 3)
    boom = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 2.0)
    crash = fft_filter(rng.normal(0, 1, len(t)), lo=300, hi=6000) * np.exp(-t * 3.5) * 0.35
    return (boom + crash) * big


def whoosh(d=0.4):
    t = tt(d)
    u = t / d
    base = rng.normal(0, 1, len(t))
    a = fft_filter(base, lo=300, hi=1500)
    b_ = fft_filter(base, lo=1500, hi=7000)
    w = np.sin(np.pi * u)
    s = a * (1 - w) + b_ * w
    env = np.sin(np.pi * u) ** 2
    return np.vstack([s * env * (1 - u * 0.8), s * env * (0.2 + u * 0.8)])


def blip(f=1900):
    t = tt(0.08)
    return np.sin(2 * np.pi * f * t) * np.exp(-t * 70) + fft_filter(rng.normal(0, 1, len(t)), lo=3000) * np.exp(-t * 250) * 0.2


def shimmer():
    t = tt(1.6)
    s = np.zeros(len(t))
    for m, dl in ((76, 0.0), (81, 0.05), (84, 0.1), (88, 0.16)):
        tt2 = np.maximum(t - dl, 0)
        s += np.sin(2 * np.pi * mf(m) * tt2) * np.exp(-tt2 * 3.2) * (t >= dl) * np.minimum(1, tt2 / 0.01)
    return s


add(0.0, riser(2.0), 0.28, rev=0.2)
add(12.7, riser(1.3), 0.22, rev=0.2)
add(25.0, riser(1.0), 0.2, rev=0.2)
add(32.4, riser(1.6), 0.26, rev=0.2)
add(2.0, impact(1.0), 0.75, rev=0.45)
add(2.0, shimmer(), 0.06, rev=0.6)
add(14.0, impact(0.6), 0.6, rev=0.35)
add(26.0, impact(0.45), 0.55, rev=0.3)
add(34.0, impact(1.0), 0.8, rev=0.5)
for c in (14.0, 18.0, 22.0, 26.0, 30.0, 34.0):
    add(c - 0.2, whoosh(0.4), 0.16, rev=0.15)
for tp in (7.25, 15.0, 22.45, 27.05, 28.4):
    add(tp, blip(), 0.12, rev=0.2)
# troca rápida dos carros: tique leve em cada carro
for i in range(12):
    add(10.0 + i / 6, hat(0.03, 120), 0.10, pan=(-1) ** i * 0.4)

# ------------------------------------------------------------------ reverb e master
def ir(d=2.2):
    t = tt(d)
    a = rng.normal(0, 1, len(t)) * np.exp(-t * 3.0)
    b = rng.normal(0, 1, len(t)) * np.exp(-t * 3.0)
    a = fft_filter(a, hi=6000, lo=150); b = fft_filter(b, hi=6000, lo=150)
    a[:int(0.012 * SR)] = 0; b[:int(0.015 * SR)] = 0
    return a / np.sqrt((a ** 2).sum()), b / np.sqrt((b ** 2).sum())


def conv(x, h):
    n = len(x) + len(h)
    nf = 1 << (n - 1).bit_length()
    return np.fft.irfft(np.fft.rfft(x, nf) * np.fft.rfft(h, nf), nf)[:len(x)]


ia, ib = ir()
L += conv(RL, ia) * 0.9
R += conv(RR, ib) * 0.9
L = fft_filter(L, lo=28); R = fft_filter(R, lo=28)
# fim suave
t = np.arange(N) / SR
fade = np.clip((DUR - 0.3 - t) / 2.2, 0, 1)
L *= fade; R *= fade
mx = max(np.abs(L).max(), np.abs(R).max())
L /= mx; R /= mx
L = np.tanh(L * 1.5) / np.tanh(1.5); R = np.tanh(R * 1.5) / np.tanh(1.5)
mx = max(np.abs(L).max(), np.abs(R).max())
g = 0.89 / mx
L *= g; R *= g
rms = math.sqrt(((L ** 2 + R ** 2) / 2).mean())
print('rms dBFS %.1f' % (20 * math.log10(rms)))
st = np.empty(2 * N, np.int16)
st[0::2] = (L * 32767).astype(np.int16); st[1::2] = (R * 32767).astype(np.int16)
with wave.open(OUT, 'wb') as w:
    w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
    w.writeframes(st.tobytes())
print('ok', OUT)

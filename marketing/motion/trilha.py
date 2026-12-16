#!/usr/bin/env python3
"""Trilha leve do vídeo completo do Safra LIMS.

Sintetizada do zero com numpy, sem amostras nem música de terceiros:
pad de acordes, piano elétrico por FM, baixo macio, um sininho de melodia
em algumas partes e um shaker bem baixo, com reverb por convolução.
84 BPM, Ré maior. As partes acompanham o vídeo: abertura só com o pad,
o fluxo com o piano, a bancada com outra harmonia e melodia, a gestão do
laboratório mais calma e um acorde final que se apaga com a tela de fim.

Uso:
  python3 marketing/motion/trilha.py [duração em s] [saída.f32]

Sai em float32 estéreo, 48 kHz, sem cabeçalho (ffmpeg -f f32le -ar 48000
-ac 2). A loudness final é ajustada depois, ao juntar com o vídeo.
"""
import sys

import numpy as np

SR = 48_000
BPM = 84
BEAT = 60 / BPM
BAR = 4 * BEAT
rng = np.random.default_rng(1110)

DUR = float(sys.argv[1]) if len(sys.argv) > 1 else 340.0
SAIDA = sys.argv[2] if len(sys.argv) > 2 else 'saida/trilha.f32'
N = int(round(DUR * SR))
COMPASSOS = int(np.ceil(DUR / BAR))
FINAL = 116                      # compasso do acorde final (≈ 331 s)


def hz(m):
    return 440.0 * 2 ** ((m - 69) / 12)


def quando(compasso, tempo=0.0):
    return compasso * BAR + tempo * BEAT


def pan(p):
    """Pan de potência constante: -1 esquerda, +1 direita."""
    a = (p + 1) * np.pi / 4
    return np.cos(a), np.sin(a)


seco = np.zeros((2, N))
envio = np.zeros((2, N))          # vai para o reverb


def somar(t0, sinal, ganho, p=0.0, reverb=0.3):
    i0 = int(round(t0 * SR))
    if i0 < 0:                    # começa antes do zero: corta a cabeça
        sinal, i0 = sinal[-i0:], 0
    if i0 >= N or len(sinal) == 0:
        return
    s = sinal[: N - i0] * ganho
    gl, gr = pan(p)
    seco[0, i0:i0 + len(s)] += s * gl
    seco[1, i0:i0 + len(s)] += s * gr
    envio[0, i0:i0 + len(s)] += s * gl * reverb
    envio[1, i0:i0 + len(s)] += s * gr * reverb


# ---------------------------------------------------------------- forma

def secao(c):
    if c < 8:
        return 'intro'
    if c < 24:
        return 'A1'
    if c < 44:
        return 'A2'
    if c < 64:
        return 'B'
    if c < 96:
        return 'A3'
    if c < 108:
        return 'C'
    if c < FINAL:
        return 'saida'
    return 'final'


PROG_A = ['D', 'Bm', 'G', 'A']
PROG_B = ['G', 'A', 'F#m', 'Bm']


def acorde(c):
    s = secao(c)
    if s == 'final':
        return 'Dmaj9'
    return (PROG_B if s == 'B' else PROG_A)[c % 4]


PAD = {'D': [50, 57, 61, 66], 'Bm': [47, 54, 57, 62], 'G': [43, 50, 54, 59],
       'A': [45, 52, 57, 61], 'F#m': [42, 49, 52, 57], 'Dmaj9': [50, 57, 61, 64, 66]}
PIANO = {'D': [62, 66, 69, 73, 76], 'Bm': [59, 62, 66, 69, 73], 'G': [55, 59, 62, 66, 69],
         'A': [57, 61, 64, 69, 71], 'F#m': [54, 57, 61, 64, 69], 'Dmaj9': [62, 66, 69, 73, 76]}
BAIXO = {'D': 38, 'Bm': 35, 'G': 31, 'A': 33, 'F#m': 30, 'Dmaj9': 38}


# ---------------------------------------------------------------- vozes

def pad(m, dur, ataque=0.7, soltura=1.8):
    n = int((dur + soltura) * SR)
    t = np.arange(n) / SR
    env = np.minimum(1, t / ataque)
    env = 0.5 - 0.5 * np.cos(np.pi * env)
    env *= np.clip((dur + soltura - t) / soltura, 0, 1) ** 1.5
    env *= 1 + 0.07 * np.sin(2 * np.pi * 0.13 * t + rng.uniform(0, 6.28))
    vozes = []
    for cents in (-6, 0, 6):
        f = hz(m) * 2 ** (cents / 1200)
        fase = rng.uniform(0, 2 * np.pi)
        osc = np.zeros(n)
        for k in range(1, 7):
            if f * k > 5000:
                break
            osc += np.sin(2 * np.pi * f * k * t + fase * k) / k ** 2
        vozes.append(osc * env)
    return vozes


def piano(m, vel, dur=2.4):
    n = int(dur * SR)
    t = np.arange(n) / SR
    f = hz(m)
    indice = (1.5 * vel + 0.4) * np.exp(-t / 0.32) + 0.12
    sinal = np.sin(2 * np.pi * f * t + indice * np.sin(2 * np.pi * f * t))
    if f * 14 < 16_000:
        sinal += 0.07 * vel * np.sin(2 * np.pi * f * 14 * t) * np.exp(-t / 0.018)
    env = (1 - np.exp(-t / 0.004)) * (0.65 * np.exp(-t / 0.85) + 0.35 * np.exp(-t / 2.6))
    env *= np.clip((dur - t) / 0.35, 0, 1)
    return sinal * env * vel


def sino(m, vel, dur=2.6):
    n = int(dur * SR)
    t = np.arange(n) / SR
    f = hz(m)
    indice = 1.1 * np.exp(-t / 0.22) + 0.2
    sinal = np.sin(2 * np.pi * f * t + indice * np.sin(2 * np.pi * 4 * f * t))
    env = (1 - np.exp(-t / 0.002)) * np.exp(-t / 0.75) * np.clip((dur - t) / 0.3, 0, 1)
    return sinal * env * vel


def baixo(m, dur, vel):
    n = int((dur + 0.3) * SR)
    t = np.arange(n) / SR
    f = hz(m)
    sinal = np.sin(2 * np.pi * f * t) + 0.45 * np.sin(4 * np.pi * f * t) + 0.16 * np.sin(6 * np.pi * f * t)
    env = (1 - np.exp(-t / 0.015)) * np.exp(-t / 3.0) * np.clip((dur + 0.3 - t) / 0.3, 0, 1)
    return sinal * env * vel


def shaker():
    n = int(0.1 * SR)
    t = np.arange(n) / SR
    ruido = rng.standard_normal(n)
    espectro = np.fft.rfft(ruido)
    freq = np.fft.rfftfreq(n, 1 / SR)
    ruido = np.fft.irfft(espectro * np.exp(-((freq - 8000) / 2600) ** 2), n)
    sinal = ruido * (1 - np.exp(-t / 0.005)) * np.exp(-t / 0.024)
    return sinal / np.abs(sinal).max()


SHAKER = shaker()


def humano(vel, desvio=0.08):
    return vel * (1 + rng.uniform(-desvio, desvio))


# ---------------------------------------------------------------- partes

# Pad: um acorde por compasso, com sobreposição; o último fica até o fim.
for c in range(COMPASSOS):
    s = secao(c)
    if s == 'final' and c > FINAL:
        continue
    nome = acorde(c)
    if s == 'final':
        dur = DUR - quando(c) - 1.0
        soltura = 1.0
    else:
        dur, soltura = BAR + 0.15, 1.8
    ganho = {'intro': 0.12, 'C': 0.095, 'saida': 0.09, 'final': 0.11}.get(s, 0.082)
    for i, m in enumerate(PAD[nome]):
        vozes = pad(m, dur, soltura=soltura)
        for v, p in zip(vozes, (-0.55, 0.0, 0.55)):
            somar(quando(c) - 0.05, v, ganho / len(PAD[nome]) * 1.6, p=p, reverb=0.45)

# Piano elétrico: arpejos em colcheias, com um pouco de swing.
PADROES = {
    'esparso': [(0, 0, 0.9), (3, 2, 0.6), (4, 1, 0.7), (6, 3, 0.6)],
    'cheio': [(0, 0, 0.9), (2, 2, 0.6), (3, 3, 0.55), (4, 1, 0.75), (6, 2, 0.6), (7, 4, 0.5)],
    'B': [(0, 1, 0.8), (3, 3, 0.6), (5, 2, 0.6)],
    'intro': [(0, 2, 0.6), (4, 3, 0.5)],
    'saida': [(0, 0, 0.7), (4, 2, 0.55)],
}
for c in range(min(COMPASSOS, FINAL)):
    s = secao(c)
    if s == 'intro' and c < 4:
        continue
    padrao = {'intro': 'intro', 'A1': 'esparso', 'A2': 'cheio', 'B': 'B', 'A3': 'cheio',
              'C': 'esparso', 'saida': 'esparso' if c < 112 else 'saida'}[s]
    notas = PIANO[acorde(c)]
    troca = (c // 4) % 2 == 1        # frase sim, frase não, troca a ordem do meio
    for colcheia, idx, vel in PADROES[padrao]:
        if troca and idx in (2, 3):
            idx = 5 - idx
        t = quando(c, colcheia / 2) + (0.03 * BEAT if colcheia % 2 else 0) + rng.uniform(-0.006, 0.006)
        m = notas[idx]
        ganho = 0.25 * (0.8 if s in ('C', 'saida') else 1.0)
        somar(t, piano(m, humano(vel)), ganho, p=(m - 66) / 28, reverb=0.35)

# Acorde final dedilhado.
for i, m in enumerate(PIANO['Dmaj9']):
    somar(quando(FINAL) + i * 0.07, piano(m, 0.6 - i * 0.05, dur=6.0), 0.24, p=(m - 66) / 28, reverb=0.5)

# Baixo.
for c in range(min(COMPASSOS, FINAL)):
    s = secao(c)
    m = BAIXO[acorde(c)]
    if s == 'intro':
        if c >= 4:
            somar(quando(c), baixo(m, 3.6 * BEAT, 0.55), 0.18, reverb=0.05)
    elif s in ('A1', 'A2', 'A3'):
        somar(quando(c), baixo(m, 1.4 * BEAT, humano(1.0, 0.05)), 0.18, reverb=0.05)
        somar(quando(c, 2.5), baixo(m, 1.2 * BEAT, humano(0.72, 0.05)), 0.18, reverb=0.05)
    else:
        somar(quando(c), baixo(m, 3.7 * BEAT, 0.85 if s == 'B' else 0.7), 0.18, reverb=0.05)
somar(quando(FINAL), baixo(BAIXO['Dmaj9'], DUR - quando(FINAL) - 0.5, 0.7), 0.18, reverb=0.05)

# Melodia de sino: na bancada (B) e em dois trechos da volta do tema (A3).
FRASES = {
    ('G', 'A'): [(0, 74), (1.5, 76), (2, 78), (4, 76), (6, 73)],
    ('F#m', 'Bm'): [(0, 73), (1.5, 69), (2, 71), (4, 74), (5.5, 73), (6, 71)],
    ('D', 'Bm'): [(0, 81), (1, 78), (2, 76), (4, 74), (6, 78)],
}
for c in range(0, min(COMPASSOS, FINAL), 2):
    s = secao(c)
    if not ((s == 'B' and c >= 48) or (s == 'A3' and (72 <= c < 80 or 88 <= c < 96))):
        continue
    par = (acorde(c), acorde(c + 1))
    frase = FRASES.get(par)
    if frase is None:
        continue
    for tempo, m in frase:
        somar(quando(c, tempo) + rng.uniform(-0.005, 0.005), sino(m, humano(0.8)), 0.075,
              p=0.25, reverb=0.55)

# Shaker bem baixo nas partes mais andadas.
for c in range(min(COMPASSOS, FINAL)):
    if secao(c) not in ('A2', 'A3'):
        continue
    for colcheia in range(8):
        t = quando(c, colcheia / 2) + (0.03 * BEAT if colcheia % 2 else 0) + rng.uniform(-0.004, 0.004)
        somar(t, SHAKER, 0.03 * humano(0.85 if colcheia % 2 else 0.5, 0.15), p=0.35, reverb=0.15)


# ---------------------------------------------------------------- reverb

def resposta(rt60=2.3, pre=0.022):
    n = int(rt60 * 1.15 * SR)
    t = np.arange(n) / SR
    freq = np.fft.rfftfreq(n, 1 / SR)
    canais = []
    for _ in range(2):
        espectro = np.fft.rfft(rng.standard_normal(n))
        graves = np.fft.irfft(espectro / (1 + (freq / 1800) ** 2), n)
        medios = np.fft.irfft(espectro * (freq / 1800) ** 2 / (1 + (freq / 1800) ** 2) / (1 + (freq / 6000) ** 2), n)
        agudos = np.fft.irfft(espectro * (freq / 6000) ** 2 / (1 + (freq / 6000) ** 2), n)
        ir = (graves * np.exp(-6.91 * t / rt60) + medios * np.exp(-6.91 * t / (rt60 * 0.65))
              + agudos * np.exp(-6.91 * t / (rt60 * 0.3)))
        ir *= 1 - np.exp(-t / 0.008)
        ir = np.concatenate([np.zeros(int(pre * SR)), ir])
        canais.append(ir / np.sqrt(np.sum(ir ** 2)))
    return canais


tam = 1 << int(np.ceil(np.log2(N + int(2.3 * 1.15 * SR) + int(0.03 * SR))))
molhado = np.zeros((2, N))
for k, ir in enumerate(resposta()):
    molhado[k] = np.fft.irfft(np.fft.rfft(envio[k], tam) * np.fft.rfft(ir, tam), tam)[:N]

mix = seco + 0.9 * molhado

# Entrada suave e saída junto com a última tela.
t = np.arange(N) / SR
mix *= np.clip(t / 2.5, 0, 1) ** 2
mix *= np.clip((DUR - t) / 6.0, 0, 1) ** 1.5

mix /= np.abs(mix).max() / 10 ** (-3 / 20)
mix.T.astype('<f4').tofile(SAIDA)
print(f'{SAIDA}: {DUR:.2f} s, {COMPASSOS} compassos, pico -3 dBFS')

"""Música da abertura do TCL Glass, sintetizada do zero e presa aos tempos do desenho (intro.frag).
0,50 a lente nasce | 0,91 ela se abre | 1,00 a 1,50 as letras sobem | 1,72 o mergulho | 2,64 a tela inicial"""
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve
SR = 48000; N = int(4.6 * SR); T = np.arange(N) / SR; rng = np.random.default_rng(7)
BEAT = 0.4067; hit = lambda n: .5 + BEAT * n                    # 0,50 0,91 1,31 1,72 2,13 2,53
midi = lambda n: 440 * 2 ** ((n - 69) / 12)
out = {k: np.zeros((N, 2)) for k in ('dry', 'wet', 'bass')}
def put(bus, at, x, pan=0., g=1.):
    if x.ndim == 1: a = (pan + 1) * np.pi / 4; x = np.stack([x * np.cos(a), x * np.sin(a)], 1) * 1.414
    i = int(at * SR); n = min(len(x), N - i); out[bus][i:i + n] += x[:n] * g
def filt(x, kind, f, order=2): return sosfilt(butter(order, f, kind, fs=SR, output='sos'), x, axis=0)
def env(n, a, d): t = np.arange(n) / SR; return (1 - np.exp(-t / a)) * np.exp(-t / d)
def sweep(x, f0, f1, q=.9, curve=1.):
    """Filtro que se move: variável de estado, amostra a amostra."""
    n = len(x); f = f0 * (f1 / f0) ** (np.linspace(0, 1, n) ** curve) if np.isscalar(f1) else f1
    g = np.tan(np.pi * np.minimum(f, SR * .45) / SR); k = 1 / q; lo = np.empty(n); bd = np.empty(n); a = b = 0.
    for i in range(n):
        h = (x[i] - (k + g[i]) * a - b) / (1 + k * g[i] + g[i] * g[i]); v = g[i] * h + a; a = v + g[i] * h; w = g[i] * v + b; b = w + g[i] * v; lo[i] = w; bd[i] = v
    return lo, bd
def glass(note, d=.35, bright=1.):                              # sino de vidro: toque fino, sem estalo
    n = int(d * 5 * SR); t = np.arange(n) / SR; f = midi(note)
    x = np.sin(2 * np.pi * f * t + bright * 1.6 * np.exp(-t / .05) * np.sin(2 * np.pi * f * 3.01 * t)) + .35 * np.sin(2 * np.pi * f * 2.76 * t) * np.exp(-t / .09)
    return x * env(n, .0015, d)
def pluck(note, d=.22):                                         # voz do refrão
    n = int(1.2 * SR); t = np.arange(n) / SR; f = midi(note); x = sum(((t * f * c + p) % 1) * 2 - 1 for c, p in ((1, 0), (1.006, .3), (.994, .7), (2.003, .1)))
    lo, _ = sweep(x, None, 700 + 7000 * np.exp(-t / .10), 1.4); return lo * env(n, .003, d) * .5
def kick(f1, d, g=1.):                                          # grave redondo: ataque de 6 ms, sem clique
    n = int(d * 4 * SR); t = np.arange(n) / SR; ph = 2 * np.pi * (f1 * t + 70 * .045 * (1 - np.exp(-t / .045)))
    return np.tanh(1.5 * np.sin(ph)) * env(n, .006, d) * g

# 1. Arcos se acendendo: sopro que cresce e toques de vidro em semicolcheias, do centro para as bordas
n = int(1.68 * SR); noise = rng.standard_normal(n); _, b = sweep(noise, 300, 7000, 1.6, 1.3)
put('wet', 0, b * np.linspace(0, 1, n) ** 2.2 * np.minimum(1, (n - np.arange(n)) / (.09 * SR)) ** 2 * .11)
scale = [74, 77, 81, 84, 86, 89, 93, 96]; arp = [0, 3, 1, 4, 2, 5, 3, 6, 4, 7, 5, 3, 6, 4, 7, 6]
for i, k in enumerate(arp):
    at = .0937 + i * BEAT / 4
    if at < 1.62: put('wet', at, glass(scale[k], .10 + .004 * i), pan=(-1) ** i * min(.85, .15 + i * .06), g=.050 + .0035 * i)
# 2. Batidas: a lente nasce, abre e segura
put('bass', hit(0), kick(46, .15), g=.40); put('wet', hit(0), glass(74, .5, .6), g=.20); put('wet', .72, glass(81, .3, .5), .3, .10)
put('bass', hit(1), kick(46, .16), g=.48); put('wet', hit(1), glass(77, .5, .6), g=.18)
put('bass', hit(2), kick(46, .16), g=.55)
# 3. Refrão: ré, fá, lá, dó… respira… e resolve no mergulho
hook = [(1, 74), (1.5, 77), (2, 81), (2.5, 79), (3, 86), (4, 84), (4.5, 81), (5, 86)]
for b_, note in hook:
    g = .30 if b_ < 3 else .36; put('wet', hit(b_), pluck(note), -.12, g); put('wet', hit(b_) + .012, pluck(note - 12, .28), .2, g * .55)
    for r in (1, 2, 3): put('wet', hit(b_) + r * BEAT * .75, pluck(note, .12), (-1) ** r * .7, g * .26 / r)      # eco de um lado para o outro
# 4. Subida ao contrário e um respiro antes do mergulho
n = int(.62 * SR); t = np.arange(n) / SR; ch = sum(((t * midi(m) * c) % 1) * 2 - 1 for m in (62, 69, 74, 77) for c in (.996, 1.004)); lo, _ = sweep(ch, 250, 4200, 1.1)
put('wet', hit(3) - .66, lo * (t / t[-1]) ** 3 * np.minimum(1, (t[-1] - t) / .06) * .07)
# 5. Mergulho: grave que floresce (sem estalo), com harmônicos para sair também em TV sem subwoofer
n = int(2.75 * SR); t = np.arange(n) / SR; f = midi(38) * (1 + .5 * np.exp(-t / .055))
ph = np.cumsum(f) / SR; saw = sum(((ph * c + p) % 1) * 2 - 1 for c, p in ((1, 0), (1.007, .4), (.993, .8), (.5, .2)))
cut = 90 + 1500 * np.exp(-((t - .20) / .17) ** 2) + 420 * np.exp(-((t - .92) / .22) ** 2) + 60 * np.exp(-t / .8)
lo, _ = sweep(saw, None, cut, 1.5); body = (1 - np.exp(-t / .022)) * np.exp(-np.maximum(0, t - .55) / .62)
put('bass', hit(3), np.tanh(lo * 1.15) * body, g=.62)
sub = np.sin(2 * np.pi * np.cumsum(midi(26) * (1 + .9 * np.exp(-t / .06))) / SR); put('bass', hit(3), sub * (1 - np.exp(-t / .03)) * np.exp(-t / .85), g=.80)
put('bass', hit(3), kick(44, .30), g=.95); put('bass', hit(5), kick(46, .22), g=.6)
n2 = int(2.6 * SR); t2 = np.arange(n2) / SR                                                                        # acorde largo
for side in (-1, 1):
    x = sum(((t2 * midi(m) * (1 + side * d) + rng.random()) % 1) * 2 - 1 for m in (50, 57, 62, 65, 69, 76) for d in (.002, .005, -.004)); lo, _ = sweep(x, 5200, 260, .8, .55)
    put('wet', hit(3), lo * (1 - np.exp(-t2 / .012)) * np.exp(-t2 / .75), side * .85, .052)
n = int(.95 * SR); w = rng.standard_normal((n, 2)); u = np.linspace(0, 1, n)                                          # vento da passagem pelo vidro
w = np.stack([sweep(w[:, c], None, 500 + 5200 * np.sin(np.pi * u ** .8) ** 2, 1.2)[1] for c in (0, 1)], 1); put('wet', hit(3), w * (np.sin(np.pi * u) ** 1.5)[:, None] * .13)
# 6. Chegada: a tela inicial brilha
for i, m in enumerate((74, 81, 86, 89, 93)): put('wet', 2.64 + i * .028, glass(m, .75, .5), (-.6, .5, -.2, .7, 0)[i], .085)

# Mistura: o grave abre espaço para si a cada batida
duck = np.ones(N)
for h, a, d in ((0, .25, .10), (1, .3, .10), (2, .35, .11), (3, .55, .20), (5, .35, .14)): i = int(hit(h) * SR); duck[i:] *= 1 - a * np.exp(-(T[:N - i]) / d)
ir = rng.standard_normal((int(1.9 * SR), 2)); ti = np.arange(len(ir)) / SR; ir = filt(ir * (np.exp(-ti / .42) * np.minimum(1, ti / .012))[:, None], 'bandpass', (260, 7500)); ir /= np.sqrt((ir ** 2).sum(0))
wet = out['wet'] * duck[:, None]; rev = np.stack([fftconvolve(wet[:, c], ir[:, c])[:N] for c in (0, 1)], 1)
high = filt(wet + .42 * rev, 'highpass', 150); low = out['bass']
mid = low.mean(1, keepdims=True); low = filt(mid.repeat(2, 1), 'highpass', 27) + .0
grit = filt(np.tanh(filt(low, 'bandpass', (60, 220)) * 3.2), 'bandpass', (110, 900)) * .22                              # harmônicos do grave
m = high * 1.0 + low * .82 + grit; m = np.tanh(m * 1.12)
m *= np.minimum(1, T / .01)[:, None] * np.minimum(1, (T[-1] - T) / .9)[:, None] ** 1.5; m *= .89 / np.abs(m).max()
from scipy.io import wavfile
wavfile.write('abertura.wav', SR, (m * 32767).astype(np.int16))
rms = lambda a, b: 20 * np.log10(np.sqrt((m[int(a * SR):int(b * SR)] ** 2).mean()) + 1e-9)
print('volume (dB):', {k: round(rms(*k), 1) for k in ((0, .5), (.5, .9), (.9, 1.3), (1.3, 1.65), (1.66, 1.715), (1.72, 2.2), (2.2, 2.64), (2.64, 3.4), (3.8, 4.5))})
jump = np.abs(np.diff(m.mean(1))); print('maior salto entre amostras', round(jump.max(), 3), 'em', round(jump.argmax() / SR, 3), 's; no mergulho', round(jump[int(1.715 * SR):int(1.74 * SR)].max(), 3))
S = np.abs(np.fft.rfft(m[int(1.72 * SR):int(2.4 * SR)].mean(1))) ** 2; F = np.fft.rfftfreq(int(2.4 * SR) - int(1.72 * SR), 1 / SR)
print('mergulho %:', {k: round(100 * S[(F >= k[0]) & (F < k[1])].sum() / S.sum(), 1) for k in ((20, 60), (60, 120), (120, 400), (400, 2000), (2000, 12000))})

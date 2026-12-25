"""Makes every sound of Zemra from scratch (no samples of others). Run: python3 make_sounds.py OUTDIR

Needs numpy, scipy, numba, soundfile. Writes FLAC files plus sounds.json, which tells the
app which pitch each file was made at.
"""
import json
import os
import sys

import numpy as np
import soundfile as sf
from numba import njit
from scipy.signal import butter, iirpeak, lfilter, sosfilt

SR = 44100
rng = np.random.default_rng(7)
OUT = sys.argv[1] if len(sys.argv) > 1 else "out"
os.makedirs(OUT, exist_ok=True)
index = {}


def hz(m):
    return 440.0 * 2 ** ((m - 69) / 12)


def t_(sec):
    return np.arange(int(sec * SR)) / SR


def filt(x, kind, f, order=2):
    return sosfilt(butter(order, np.clip(np.asarray(f) / (SR / 2), 1e-4, 0.99), kind, output="sos"), x)


def peak(x, f, q, gain):
    b, a = iirpeak(f / (SR / 2), q)
    return x + (gain - 1) * lfilter(b, a, x)


def noise(n):
    return rng.standard_normal(n)


def exp(t, tau):
    return np.exp(-t / tau)


def ramp_in(x, ms):
    n = max(1, int(ms * SR / 1000))
    x = x.copy()
    x[:n] *= (np.linspace(0, 1, n) if x.ndim == 1 else np.linspace(0, 1, n)[:, None])
    return x


def fade_out(x, ms):
    n = min(len(x), int(ms * SR / 1000))
    w = np.cos(np.linspace(0, np.pi / 2, n)) ** 2
    x = x.copy()
    x[-n:] *= w if x.ndim == 1 else w[:, None]
    return x


def sweep(f):
    return np.sin(2 * np.pi * np.cumsum(f) / SR)


def save(name, x, level, note=None):
    x = np.asarray(x, dtype=np.float64)
    x = x - x.mean(axis=0)
    x = fade_out(ramp_in(x, 0.3), 12)
    x = x / np.max(np.abs(x)) * level
    sf.write(os.path.join(OUT, name + ".flac"), x, SR, subtype="PCM_16")
    if note is not None:
        index.setdefault(name.rsplit("_", 1)[0], []).append(note)


# ---------------------------------------------------------------- drums
def kick(top, low, drop, tau, click, drive, length=0.6, body=0.0):
    t = t_(length)
    f = low + (top - low) * exp(t, drop) + (top * 3) * exp(t, 0.0022)
    x = sweep(f) * (exp(t, tau) * 0.85 + exp(t, tau * 0.25) * 0.35)
    if body:
        x += body * np.sin(2 * np.pi * low * 2.02 * t) * exp(t, tau * 0.45)
    c = filt(noise(len(t)), "bandpass", [1800, 7500]) * exp(t, 0.0035)
    x = np.tanh((x + click * c) * drive)
    return filt(x, "highpass", 26)


save("kick_trap", kick(190, 47, 0.030, 0.22, 0.35, 2.2, body=0.18), 0.95)
save("kick_afro", kick(210, 58, 0.022, 0.13, 0.45, 2.0, 0.45, body=0.3), 0.95)
save("kick_house", kick(230, 51, 0.026, 0.17, 0.5, 2.4, 0.5, body=0.22), 0.95)
save("kick_dembow", kick(180, 62, 0.018, 0.12, 0.4, 1.9, 0.4, body=0.35), 0.95)


def clap(tail, low=900, high=4200, bursts=(0, 0.011, 0.021, 0.030), length=0.5):
    t = t_(length)
    e = np.zeros_like(t)
    for i, b in enumerate(bursts):
        on = t >= b
        e[on] += exp(t[on] - b, 0.0055 if i < len(bursts) - 1 else tail) * (0.7 + 0.1 * i)
    x = filt(noise(len(t)), "bandpass", [low, high]) * e
    x = peak(x, 1250, 2.2, 2.6)
    x += 0.25 * filt(noise(len(t)), "highpass", 5500) * e
    return np.tanh(x * 1.6)


def snare(f1, f2, tone, ntau, low, length=0.4, snap=0.6):
    t = t_(length)
    b = sweep(f1 * (1 + 0.9 * exp(t, 0.010))) * exp(t, 0.055) + 0.6 * sweep(f2 * (1 + 0.5 * exp(t, 0.008))) * exp(t, 0.035)
    n = filt(noise(len(t)), "highpass", low) * (exp(t, ntau) + snap * exp(t, 0.008))
    return np.tanh((tone * b + 0.75 * n) * 1.7)


save("clap", clap(0.075), 0.85)
save("snare_drill", snare(205, 345, 0.9, 0.055, 2300), 0.85)
save("snare_dembow", snare(262, 430, 1.2, 0.038, 1700, 0.3, 0.9), 0.85)
big = clap(0.16, 700, 5200, (0, 0.009, 0.017, 0.026, 0.037), 0.9)
s2 = snare(185, 320, 0.8, 0.12, 1800, 0.9)
save("snare_big", np.tanh(big * 0.9 + s2 * 0.8), 0.88)
t = t_(0.12)
save("rim", np.tanh((np.sin(2 * np.pi * 1720 * t) * exp(t, 0.006) + 0.8 * np.sin(2 * np.pi * 485 * t) * exp(t, 0.012)
                     + 0.3 * filt(noise(len(t)), "highpass", 3000) * exp(t, 0.004)) * 1.6), 0.7)


def metal(length, tau, hp, bright=1.0):
    t = t_(length)
    fs = [205.3, 304.4, 369.6, 522.7, 540.0, 800.0]
    x = sum(np.sign(np.sin(2 * np.pi * f * 1.52 * t + i)) for i, f in enumerate(fs)) / 6
    x = filt(x, "bandpass", [6800, 11500]) * 2.2 + 0.35 * bright * filt(noise(len(t)), "highpass", 8500)
    return filt(x, "highpass", hp) * exp(t, tau)


save("hat", metal(0.12, 0.021, 7000), 0.6)
save("hat_soft", filt(noise(int(0.1 * SR)), "highpass", 7800) * exp(t_(0.1), 0.016), 0.55)
save("hat_open", metal(0.55, 0.13, 6500), 0.55)
t = t_(0.14)
save("shaker", filt(filt(noise(len(t)), "highpass", 5200), "lowpass", 12000) * np.sin(np.pi * np.clip(t / 0.085, 0, 1)) ** 1.6, 0.5)


def skin(f, tau, slap, bend=0.35, length=0.5, modes=((1, 1), (1.59, .35), (2.14, .22), (2.65, .12))):
    t = t_(length)
    x = sum(a * sweep(f * r * (1 + bend * exp(t, 0.016))) * exp(t, tau / r ** 0.9) for r, a in modes)
    x += slap * filt(noise(len(t)), "bandpass", [1400, 6000]) * exp(t, 0.007)
    return np.tanh(x * 1.3)


save("drum_low", skin(98, 0.16, 0.3, 0.5, 0.7), 0.9)      # the deep side of a tupan
save("drum_high", skin(262, 0.075, 0.5), 0.75)
save("drum_slap", skin(410, 0.035, 1.3, 0.2, 0.25), 0.7)

t = t_(2.8)
save("crash", (metal(2.8, 0.75, 3500, 2.2) + 0.7 * filt(noise(len(t)), "bandpass", [3000, 14000]) * exp(t, 0.55)), 0.6)
t = t_(4.0)
up = np.clip(t / 4.0, 0, 1)
r = np.zeros_like(t)
src = noise(len(t))
step = 2048
for i in range(0, len(t), step):                          # noise through a rising band
    c = 300 * (30 ** up[i])
    lo = max(0, i - 4096)
    r[i:i + step] = filt(src[lo:i + step], "bandpass", [c * 0.7, min(c * 1.5, 18000)])[i - lo:]
r = r * up ** 2 + 0.16 * up ** 2 * sweep(180 * 6 ** up) * (0.6 + 0.4 * np.sin(2 * np.pi * np.cumsum(4 + 14 * up) / SR))
save("riser", r, 0.6)
t = t_(3.2)
boom = sweep(34 + 90 * exp(t, 0.07)) * exp(t, 0.7) + 0.35 * filt(noise(len(t)), "lowpass", 1400) * exp(t, 0.28) + 0.18 * filt(noise(len(t)), "highpass", 2500) * exp(t, 0.5)
save("impact", np.tanh(boom * 2.0), 0.9)

# A heartbeat. The overtones make it audible on a phone's small speaker.
for name, f, tau in (("heart_lub", 50, 0.085), ("heart_dub", 64, 0.060)):
    t = t_(0.5)
    x = sweep(f * (1 + 1.3 * exp(t, 0.02))) * exp(t, tau) * np.clip(t / 0.006, 0, 1)
    x = np.tanh(x * 5) + 0.5 * filt(np.tanh(x * 12), "bandpass", [140, 600]) + 0.25 * filt(noise(len(t)), "bandpass", [120, 420]) * exp(t, 0.03)
    save(name, filt(x, "lowpass", 1100), 0.9)

# ---------------------------------------------------------------- bass
t = t_(3.6)
f0 = hz(33)
f = f0 * (1 + 2.6 * exp(t, 0.011) + 0.25 * exp(t, 0.05))
x = sweep(f) * (0.35 * exp(t, 0.12) + 0.8 * exp(t, 1.25))
x = np.tanh(x * 2.6) + 0.55 * filt(np.tanh(sweep(f) * 9), "bandpass", [140, 1100]) * exp(t, 0.6)   # audible on small speakers
x = filt(x, "lowpass", 3000) + 0.3 * filt(noise(len(t)), "bandpass", [1500, 5000]) * exp(t, 0.003)
save("b808_33", x, 0.95, 33)
for m in (33, 40):
    t = t_(1.0)
    ph = np.cumsum(np.full(len(t), hz(m))) / SR
    saw = 2 * (ph % 1) - 1
    sq = np.sign(np.sin(2 * np.pi * ph))
    raw = 0.55 * saw + 0.45 * sq
    lp1, lp2 = filt(raw, "lowpass", 220, 2), filt(raw, "lowpass", 1100, 2)
    x = lp1 * 0.9 + lp2 * 1.15 * exp(t, 0.11) + 0.8 * np.sin(2 * np.pi * ph)
    x = np.tanh(x * 1.5) * np.clip(t / 0.003, 0, 1) * (0.25 * exp(t, 0.1) + 0.9 * exp(t, 0.55))
    save(f"bhouse_{m}", x, 0.95, m)


# ---------------------------------------------------------------- melody
@njit(cache=False)
def string(exc, period, damp, bright, n):
    size = int(period) + 3
    buf = np.zeros(size)
    out = np.zeros(n)
    w = 0
    last = 0.0
    frac = period - 0.5 * (1 - bright)                       # the loop filter delays a little, too
    whole = int(np.floor(frac))
    fr = frac - whole
    for i in range(n):
        a = buf[(w - whole) % size]
        b = buf[(w - whole - 1) % size]
        y = a * (1 - fr) + b * fr
        s = damp * (bright * y + (1 - bright) * 0.5 * (y + last))
        last = y
        v = s + (exc[i] if i < len(exc) else 0.0)
        buf[w] = v
        out[i] = v
        w = (w + 1) % size
    return out


def pluck(m, sec, bright, t60, pick=0.13, soft=9000):
    f = hz(m)
    p = SR / f
    n = int(sec * SR)
    e = filt(noise(int(p) + 1), "lowpass", soft)
    e -= e.mean()
    k = max(1, int(p * pick))
    ex = np.zeros(len(e) + k)
    ex[:len(e)] += e
    ex[k:] -= e                                              # where the string is plucked
    return string(ex, p, 10 ** (-3 / (t60 * f)), bright, n)


def ciftelia(m):
    """Two steel strings struck together, a small wooden body, the drone string ringing along."""
    n = 1.9
    a = pluck(m, n, 0.80, 1.7)
    b = pluck(m + 0.055, n, 0.78, 1.5, 0.11)
    d = pluck(m - 12, n, 0.55, 1.1, 0.2, 5000) if m >= 66 else pluck(m, n, 0.5, 1.0, 0.2, 5000)
    x = a + 0.8 * np.roll(b, int(0.0035 * SR)) + 0.20 * d
    t = t_(n)[:len(x)]
    x += 0.5 * np.std(x[:4000]) * filt(noise(len(x)), "bandpass", [2200, 7000]) * exp(t, 0.004)
    x = filt(x, "highpass", 140)
    for f, q, g in ((310, 3, 1.7), (640, 3, 1.9), (1350, 2.5, 1.5), (3100, 2, 1.7)):
        x = peak(x, f, q, g)
    return np.tanh(x / np.max(np.abs(x)) * 1.5) * exp(t, 1.3)


def klarinet(m):
    """Odd overtones, a scoop into the note, late vibrato and breath: a wedding clarinet."""
    n = 2.6
    t = t_(n)
    vib = np.clip((t - 0.22) / 0.35, 0, 1) * np.sin(2 * np.pi * 5.6 * t + 0.4)
    f = hz(m) * 2 ** ((-0.9 * exp(t, 0.035) + 0.20 * vib) / 12)
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = np.zeros_like(t)
    for h in range(1, 24):
        if hz(m) * h > 15000:
            break
        odd = h % 2 == 1
        a = (1.0 if odd else 0.16 + 0.03 * h) / h ** (0.95 if odd else 1.0)
        a *= 1 / (1 + (hz(m) * h / 3600) ** 2.2)
        x += a * np.sin(h * ph + h * 0.7) * (1 - 0.55 * exp(t, 0.03 + 0.006 * h))
    x *= 1 + 0.10 * vib
    x += 0.028 * filt(noise(len(t)), "bandpass", [900, 6500]) * (1 + 3 * exp(t, 0.03))
    x = peak(np.tanh(x * 1.2), 1500, 1.4, 1.5)
    return x * np.clip(t / 0.028, 0, 1) ** 0.8


def bell(m):
    t = t_(2.2)
    f = hz(m)
    x = np.sin(2 * np.pi * f * t + 2.4 * exp(t, 0.22) * np.sin(2 * np.pi * f * 3.51 * t)) * exp(t, 0.62)
    x += 0.35 * np.sin(2 * np.pi * f * 2.003 * t + 1.2 * exp(t, 0.1) * np.sin(2 * np.pi * f * 7.1 * t)) * exp(t, 0.3)
    x += 0.4 * np.sin(2 * np.pi * f * 0.5 * t) * exp(t, 0.5)
    return x


def mallet(m):
    t = t_(1.0)
    f = hz(m)
    x = np.sin(2 * np.pi * f * t) * exp(t, 0.24) + 0.32 * np.sin(2 * np.pi * f * 3.93 * t) * exp(t, 0.055) + 0.14 * np.sin(2 * np.pi * f * 9.2 * t) * exp(t, 0.02)
    x += 0.3 * sum(np.sin(2 * np.pi * f * (1 + d) * t) for d in (-0.004, 0.004)) * exp(t, 0.16)
    x += 0.12 * filt(noise(len(t)), "bandpass", [1500, 5000]) * exp(t, 0.004)
    return np.tanh(x * 1.1)


def saws(m, sec, n, spread, f_hi, f_lo, tau, att):
    """Stereo stack of detuned saws; the filter closes from f_hi to f_lo."""
    t = t_(sec)
    out = np.zeros((len(t), 2))
    for i in range(n):
        d = spread * (2 * i / (n - 1) - 1)
        ph = np.cumsum(np.full(len(t), hz(m + d))) / SR + rng.random()
        s = np.zeros_like(t)
        h, f = 1, hz(m + d)
        while f * h < 14000 and h < 60:                    # band-limited
            s += np.sin(2 * np.pi * h * ph) / h
            h += 1
        pan = 0.5 + 0.5 * (2 * i / (n - 1) - 1) * (1 if i % 2 else -1) * 0.9
        out[:, 0] += s * np.sqrt(1 - pan)
        out[:, 1] += s * np.sqrt(pan)
    env = exp(t, tau)[:, None]
    hi, lo = (np.stack([filt(out[:, c], "lowpass", f, 2) for c in (0, 1)], 1) for f in (f_hi, f_lo))
    x = lo + (hi - lo) * env
    return x * np.clip(t / att, 0, 1)[:, None]


def rhodes(m):
    t = t_(2.6)
    f = hz(m)
    amp = exp(t, 1.15 if m < 60 else 0.9)
    out = []
    for det in (-0.02, 0.02):
        g = hz(m + det)
        body = np.sin(2 * np.pi * g * t + (0.9 * exp(t, 0.5) + 0.25) * np.sin(2 * np.pi * g * t))
        tine = np.sin(2 * np.pi * g * t + 0.9 * exp(t, 0.09) * np.sin(2 * np.pi * g * 14 * t))
        out.append(np.tanh((body + 0.45 * tine) * 0.9) * amp)
    x = np.stack(out, 1)
    return x * np.clip(t / 0.003, 0, 1)[:, None]


for m in range(57, 85, 3):
    save(f"ciftelia_{m}", ciftelia(m), 0.8, m)
for m in range(57, 88, 3):
    save(f"klarinet_{m}", klarinet(m), 0.7, m)
for m in range(56, 89, 4):
    save(f"bell_{m}", bell(m), 0.75, m)
    save(f"mallet_{m}", mallet(m), 0.8, m)
for m in range(54, 87, 4):
    x = saws(m, 1.5, 7, 0.16, 9000, 1500, 0.35, 0.004)
    save(f"lead_{m}", np.tanh(x / np.max(np.abs(x)) * 1.6), 0.75, m)
for m in range(45, 80, 4):
    save(f"rhodes_{m}", rhodes(m), 0.75, m)
for m in range(45, 80, 5):
    x = saws(m, 5.0, 5, 0.11, 1500, 1000, 1.2, 0.35)
    save(f"pad_{m}", x, 0.6, m)

# ---------------------------------------------------------------- room
t = t_(2.4)
ir = np.stack([noise(len(t)), noise(len(t))], 1)
wet = np.zeros_like(ir)
for (a, b), tau in (((180, 900), 0.55), ((900, 3500), 0.42), ((3500, 9000), 0.22)):
    for c in (0, 1):
        wet[:, c] += filt(ir[:, c], "bandpass", [a, b]) * exp(t, tau)
wet *= np.clip((t - 0.012) / 0.02, 0, 1)[:, None]
save("room", wet, 0.5)

json.dump(index, open(os.path.join(OUT, "sounds.json"), "w"))
print(len(os.listdir(OUT)), "files", sum(os.path.getsize(os.path.join(OUT, f)) for f in os.listdir(OUT)) // 1024, "KB")

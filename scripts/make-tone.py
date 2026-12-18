"""
Makes the daily total notification sound (D98, D127): an original cash register "bell and coins"
(a register bell, the drawer's thunk, then coins jingling), synthesised here so no third-party
audio is used. The owner picked it on 2026-12-18 from five candidates (drawer, crank, bell and
coins, classic ka-ching, bright ka-ching); it replaced the first "ka-ching".

    python3 scripts/make-tone.py kotlin-app/app/src/main/res/raw

writes `snapspend_cash_coins.wav` (16-bit mono, 44.1 kHz, 1.5 s). Changing the sound needs a new
file name and a new channel id in DailyTotalNotifier.kt (Android fixes a channel's sound once it
exists).
"""
import sys, wave
import numpy as np

SR = 44100
out = sys.argv[1]

# The random state the chosen candidate started from, so this rebuilds exactly the tone the owner
# heard (the candidates script drew other sounds from seed 11 first).
rng = np.random.default_rng()
rng.bit_generator.state = {
    "bit_generator": "PCG64",
    "state": {"state": 68676852984415355698177786288358709677, "inc": 7937318808080196428804369945471644491},
    "has_uint32": 0,
    "uinteger": 0,
}


def band(x, lo, hi):
    X = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    X[(f < lo) | (f > hi)] = 0
    return np.fft.irfft(X, len(x))


def add(dst, src, start):
    i = int(start * SR)
    n = min(len(src), len(dst) - i)
    dst[i:i + n] += src[:n]


def bell(freq, dur, decay, partials):
    t = np.arange(int(dur * SR)) / SR
    x = sum(a * np.sin(2 * np.pi * freq * r * t + rng.uniform(0, 6)) * np.exp(-decay * r ** 0.6 * t) for r, a in partials)
    return x * np.minimum(1, t / 0.002)  # 2 ms attack, no click


REG_BELL = ((1, 1.0), (2.32, 0.6), (4.25, 0.35), (6.63, 0.2), (9.38, 0.08))  # struck metal dome


def clack(dur, lo, hi, amp=1.0):
    t = np.arange(int(dur * SR)) / SR
    return amp * band(rng.standard_normal(len(t)), lo, hi) * np.exp(-140 * t)


def thunk(amp=1.0):
    t = np.arange(int(0.12 * SR)) / SR
    body = np.sin(2 * np.pi * 110 * t) * np.exp(-35 * t)
    return amp * (body + 0.6 * clack(0.12, 300, 2500))


def write(name, x):
    fade = int(0.06 * SR)
    x[-fade:] *= np.linspace(1, 0, fade)
    x = x / np.max(np.abs(x)) * 0.7  # about -3 dBFS
    with wave.open(f"{out}/{name}.wav", "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype("<i2").tobytes())


# Bell and coins: a register bell, the drawer's thunk, then coins jingle in the drawer.
x = np.zeros(int(1.5 * SR))
add(x, bell(1975, 1.3, 4.2, REG_BELL), 0.0)
add(x, thunk(.5), 0.28)
for i in range(9):
    f = rng.uniform(4200, 7800)
    add(x, bell(f, 0.12, 40, ((1, 1), (1.47, .5), (2.1, .3))) * rng.uniform(.15, .35), 0.32 + rng.uniform(0, 0.38))
write("snapspend_cash_coins", x)

"""
Makes the daily total notification sound (D98): an original "ka-ching" (a short metallic tick,
then two high bell notes), synthesised here so no third-party audio is used.

    python3 modules/daily-total/tools/make_tone.py modules/daily-total/android/src/main/res/raw

writes `snapspend_ka_ching.wav` (16-bit mono, 44.1 kHz, about 1.2 s). Changing the sound needs a
new channel id in DailyTotalNotifier.kt (Android fixes a channel's sound once it exists).
"""
import sys, wave
import numpy as np

SR = 44100
out = sys.argv[1]

def bell(freq, dur, start, total, amp=1.0, decay=4.0, partials=((1, 1.0), (2.0, 0.35), (3.01, 0.15), (4.2, 0.08))):
    t = np.arange(int(total * SR)) / SR
    x = np.zeros_like(t)
    m = t >= start
    tt = t[m] - start
    env = np.exp(-decay * tt) * np.minimum(1, tt / 0.004)  # 4 ms attack, no click
    for ratio, a in partials:
        x[m] += a * np.sin(2 * np.pi * freq * ratio * tt) * np.exp(-decay * (ratio ** 0.5 - 1) * tt)
    x[m] *= env
    x[m & (t > start + dur)] *= 1  # natural decay
    return amp * x

def write(name, x):
    fade = int(0.08 * SR)
    x[-fade:] *= np.linspace(1, 0, fade)
    x = x / np.max(np.abs(x)) * 0.7  # about -3 dBFS
    with wave.open(f"{out}/{name}.wav", "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype("<i2").tobytes())

# 3. Ka-ching: a short metallic tick, then two high bell notes.
T = 1.2
t = np.arange(int(T * SR)) / SR
rng = np.random.default_rng(7)
tick = rng.standard_normal(len(t)) * np.exp(-90 * t) * 0.5
tick = np.convolve(tick, np.ones(3) / 3, mode="same")
metal = ((1, 1.0), (2.76, 0.5), (5.4, 0.25), (8.9, 0.1))
write("snapspend_ka_ching", tick + bell(2093, .2, .07, T, amp=.8, decay=7, partials=metal)
      + bell(2637, .5, .17, T, amp=1.0, decay=4.5, partials=metal))

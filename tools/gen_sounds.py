"""Synthesises Glint's UI sounds (no third-party audio). Run: python3 tools/gen_sounds.py"""
import numpy as np, wave, os
SR = 44100
OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "app/src/main/res/raw")

def save(name, x, gain):
    x = x / (np.max(np.abs(x)) + 1e-9) * gain
    fade = int(SR * 0.004)
    x[:fade] *= np.linspace(0, 1, fade); x[-fade:] *= np.linspace(1, 0, fade)
    with wave.open(os.path.join(OUT, name + ".wav"), "w") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype(np.int16).tobytes())

def t(sec): return np.arange(int(SR * sec)) / SR

# Lock: a tiny glass tap — two inharmonic partials, very fast decay.
tt = t(0.07)
lock = (np.sin(2*np.pi*2350*tt) + 0.5*np.sin(2*np.pi*3710*tt) + 0.25*np.sin(2*np.pi*5900*tt)) * np.exp(-tt*85)
save("glint_lock", lock, 0.35)

# Capture: soft airy whoomp — a downward sine sweep with a breath of filtered noise.
tt = t(0.22)
f = 900 * np.exp(-tt * 4.5) + 320
phase = 2*np.pi*np.cumsum(f)/SR
noise = np.convolve(np.random.default_rng(7).standard_normal(len(tt)), np.ones(24)/24, "same")
cap = (np.sin(phase) * 0.9 + noise * 0.35) * np.exp(-tt*16) * (1 - np.exp(-tt*400))
save("glint_capture", cap, 0.45)

# Verdict: a two-note bell chime (E6 -> B6) with bell-like partials.
def bell(freq, dur, start, total):
    out = np.zeros(int(SR*total)); tt = t(dur)
    tone = sum(a*np.sin(2*np.pi*freq*r*tt) * np.exp(-tt*d) for r, a, d in [(1, 1, 5), (2.76, .35, 9), (5.4, .12, 14), (2, .2, 7)])
    s = int(SR*start); out[s:s+len(tone)] += tone * (1 - np.exp(-tt*600))
    return out
chime = bell(1318.5, 0.75, 0, 0.95) + 0.85*bell(1975.5, 0.75, 0.11, 0.95)
save("glint_verdict", chime, 0.4)
print(sorted(os.listdir(OUT)))

"""Vehicle sounds, synthesised (no recordings): steam locomotive chuffs, whistle and brake squeal, rail joint
clicks, a truck engine loop, a ship's engine thrum and horn, and a wooden wagon creak. Mono 44.1 kHz Ogg Vorbis
into assets/octocraft/sounds/vehicle/ (Minecraft positions mono sounds in the world). Needs numpy and ffmpeg.

    python tools/gen_sounds.py
"""
import os
import shutil
import subprocess
import tempfile
import wave

import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "sounds", "vehicle")
rng = np.random.default_rng(1944)


def t_(sec):
    return np.arange(int(SR * sec)) / SR


def lowpass(x, cut):
    """one-pole low-pass, run twice"""
    a = np.exp(-2 * np.pi * cut / SR)
    for _ in range(2):
        y = np.empty_like(x)
        s = 0.0
        for i in range(len(x)):
            s = (1 - a) * x[i] + a * s
            y[i] = s
        x = y
    return x


def bandpass(x, lo, hi):
    return lowpass(x, hi) - lowpass(x, lo)


def env(n, attack, release, total=None):
    e = np.ones(n)
    a, r = int(attack * SR), int(release * SR)
    if a:
        e[:a] = np.linspace(0, 1, a)
    if r:
        e[-r:] *= np.linspace(1, 0, r) ** 2
    return e


def norm(x, peak=0.9):
    return x / (np.max(np.abs(x)) + 1e-9) * peak


def chuff(seed, pitch=1.0):
    """an exhaust beat: a burst of steam through the blast pipe, a thump and a hiss"""
    r = np.random.default_rng(seed)
    n = int(SR * 0.42)
    noise = r.standard_normal(n)
    body = bandpass(noise, 120 * pitch, 1400 * pitch) * np.exp(-t_(0.42) * 9)
    hiss = bandpass(noise, 2500, 7000) * np.exp(-t_(0.42) * 14) * 0.35
    thump = np.sin(2 * np.pi * 55 * pitch * t_(0.42)) * np.exp(-t_(0.42) * 22) * 0.8
    x = body + hiss + thump
    x *= env(n, 0.006, 0.12)
    return norm(x, 0.85)


def whistle():
    """a chime whistle: three notes together, breathy, with a little rise at the start"""
    T = t_(2.2)
    f = np.array([370.0, 440.0, 554.0])
    rise = 1 - 0.035 * np.exp(-T * 8)
    x = sum(np.sin(2 * np.pi * fi * np.cumsum(rise) / SR) * (1 / (k + 1)) for k, fi in enumerate(f))
    x += sum(0.25 * np.sin(2 * np.pi * 2 * fi * np.cumsum(rise) / SR) for fi in f)
    breath = bandpass(rng.standard_normal(len(T)), 300, 3000) * 0.35
    x = x + breath
    x *= env(len(T), 0.08, 0.45)
    return norm(x, 0.8)


def brake():
    """brake blocks on the tyres: a wavering squeal over grinding"""
    T = t_(2.6)
    wob = 1 + 0.012 * np.sin(2 * np.pi * 5.5 * T) + 0.02 * np.sin(2 * np.pi * 0.7 * T)
    ph = 2 * np.pi * 2350 * np.cumsum(wob) / SR
    sq = np.sin(ph) + 0.4 * np.sin(2 * ph) + 0.15 * np.sin(3 * ph)
    sq *= (0.5 + 0.5 * np.clip(np.sin(np.pi * T / 2.6), 0, 1)) * 0.5
    grind = bandpass(rng.standard_normal(len(T)), 200, 2500) * 0.45
    x = (sq + grind) * env(len(T), 0.25, 0.6)
    return norm(x, 0.7)


def clack():
    """a bogie over a rail joint: two quick metallic knocks"""
    n = int(SR * 0.5)
    x = np.zeros(n)
    for start, amp in ((0.0, 1.0), (0.2, 0.8)):
        s = int(start * SR)
        m = int(0.12 * SR)
        T = t_(0.12)
        k = (bandpass(rng.standard_normal(m), 400, 4000) * 0.6 + np.sin(2 * np.pi * 180 * T) * 0.5) * np.exp(-T * 60) * amp
        x[s:s + m] += k
    return norm(x, 0.75)


def engine_loop(f0, sec, cyl, rough, bright, seed):
    """a seamless engine loop: firing pulses at f0 (an exact whole number of cycles in the loop), rumble, rasp"""
    T = t_(sec)
    cycles = max(1, round(f0 * sec))
    f0 = cycles / sec
    r = np.random.default_rng(seed)
    ph = 2 * np.pi * f0 * T
    x = np.zeros_like(T)
    for h in range(1, 9):
        x += np.sin(h * ph + r.random() * 6.28) / h ** (1.2 - bright * 0.5)
    pulses = (0.5 + 0.5 * np.cos(ph * cyl / 2)) ** 6
    noise = r.standard_normal(len(T))
    noise = np.concatenate([noise, noise[:2000]])
    noise = lowpass(noise, 900 + bright * 2500)[2000:]
    x = x * (0.6 + 0.4 * pulses) + noise * rough * (0.4 + 0.6 * pulses)
    # loop seam: cross-fade the end into the start
    fade = int(0.05 * SR)
    x[:fade] = x[:fade] * np.linspace(0, 1, fade) + x[-fade:] * np.linspace(1, 0, fade)
    return norm(x[:len(x) - fade], 0.75)


def horn():
    """a ship's steam horn: deep, two notes, swelling"""
    T = t_(3.6)
    x = np.zeros_like(T)
    for f, a in ((98.0, 1.0), (123.5, 0.7)):
        for h in range(1, 10):
            x += a * np.sin(2 * np.pi * f * h * T) / h ** 0.9
    x += bandpass(rng.standard_normal(len(T)), 80, 1500) * 0.6
    x *= env(len(T), 0.35, 0.8)
    return norm(x, 0.85)


def creak(seed):
    """a wooden wagon body and axle working: a short, scraping creak"""
    r = np.random.default_rng(seed)
    T = t_(0.7)
    f = 160 + 90 * np.sin(np.pi * T / 0.7) + r.random() * 40
    ph = 2 * np.pi * np.cumsum(f) / SR
    stick = (np.sin(ph * 0.5) > 0.6).astype(float)
    x = np.sin(ph) * 0.4 + np.sign(np.sin(ph)) * 0.2 * stick
    x = bandpass(x + r.standard_normal(len(T)) * 0.1, 150, 2500)
    x *= np.sin(np.pi * T / 0.7) ** 2
    return norm(x, 0.5)


def write(name, x):
    os.makedirs(OUT, exist_ok=True)
    pcm = (np.clip(x, -1, 1) * 32767).astype("<i2")
    with tempfile.TemporaryDirectory() as d:
        wav = os.path.join(d, name + ".wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(pcm.tobytes())
        subprocess.run([shutil.which("ffmpeg"), "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "5",
                        os.path.join(OUT, name + ".ogg")], check=True)


def main():
    sounds = {
        "chuff1": chuff(1), "chuff2": chuff(2, 0.95), "chuff3": chuff(3, 1.05), "chuff4": chuff(4, 0.9),
        "whistle": whistle(), "brake": brake(), "clack": clack(),
        "truck_engine": engine_loop(32, 2.0, 4, 0.35, 0.5, 7),
        "ship_engine": engine_loop(9, 3.0, 3, 0.5, 0.0, 8),
        "ship_horn": horn(),
        "creak1": creak(11), "creak2": creak(12),
    }
    for k, v in sounds.items():
        write(k, v)
    print(f"{len(sounds)} sounds -> {os.path.normpath(OUT)}")


if __name__ == "__main__":
    main()

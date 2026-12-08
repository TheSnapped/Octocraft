"""Combat vehicle sounds, synthesised (no recordings): tank engine and track clatter loops, turret traverse whine,
tank gun, machine-gun and aircraft cannon bursts, light car and half-track engines, radial and inline aero
engines, the drone of a multi-engined bomber, a dive siren, a falling bomb's whistle and the explosion. Mono
44.1 kHz Ogg Vorbis into assets/octocraft/sounds/combat/, registered in sounds.json as octocraft:combat.<name>.
Needs numpy and ffmpeg.

    python tools/gen_combat_sounds.py
"""
import json
import os

import numpy as np

import gen_sounds
from gen_sounds import SR, t_, lowpass, bandpass, env, norm, engine_loop

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "sounds", "combat")
SOUNDS_JSON = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "sounds.json")
rng = np.random.default_rng(1943)


def seam(x, fade_s=0.05):
    """make a loop seamless: cross-fade its end into its start"""
    fade = int(fade_s * SR)
    x = x.copy()
    x[:fade] = x[:fade] * np.linspace(0, 1, fade) + x[-fade:] * np.linspace(1, 0, fade)
    return x[:len(x) - fade]


def tracks(sec=2.0, rate=7.0, seed=31):
    """track links over sprockets and road wheels: regular metallic clanks with a squeal underneath"""
    r = np.random.default_rng(seed)
    n = int(SR * sec)
    beats = max(1, round(rate * sec))
    x = np.zeros(n + SR)
    for i in range(beats):
        s = int(i * n / beats)
        m = int(0.09 * SR)
        T = t_(0.09)
        k = bandpass(r.standard_normal(m), 600, 5000) * 0.5 + np.sin(2 * np.pi * (240 + r.random() * 60) * T) * 0.4
        x[s:s + m] += k * np.exp(-T * 45) * (0.7 + r.random() * 0.4)
    x = x[:n] + x[n:2 * n] if len(x) >= 2 * n else x[:n]
    T = t_(sec)
    sq = np.sin(2 * np.pi * 1900 * T + 3 * np.sin(2 * np.pi * 0.5 * T)) * 0.04
    rumble = lowpass(r.standard_normal(n), 120) * 1.5
    return norm(seam(x + sq + rumble), 0.75)


def gun(seed, big=True):
    """a tank gun: the blast (a low thump and a sharp crack), then the report rolling away"""
    r = np.random.default_rng(seed)
    sec = 3.0 if big else 1.6
    T = t_(sec)
    n = len(T)
    crack = bandpass(r.standard_normal(n), 800, 8000) * np.exp(-T * 60)
    thump = np.sin(2 * np.pi * (48 if big else 70) * T * (1 - 0.3 * T / sec)) * np.exp(-T * 9) * 1.4
    body = lowpass(r.standard_normal(n), 400) * np.exp(-T * 4) * 3
    tail = lowpass(r.standard_normal(n), 900) * np.exp(-T * 1.6) * 0.8 * (T > 0.15)
    x = crack + thump + body + tail
    x *= env(n, 0.001, 0.4)
    return norm(x, 0.95)


def burst(rounds, rate, f_body, seed, crack=1.0):
    """an automatic weapon: `rounds` shots at `rate` per second"""
    r = np.random.default_rng(seed)
    sec = rounds / rate + 0.6
    n = int(SR * sec)
    x = np.zeros(n)
    for i in range(rounds):
        s = int(i * SR / rate * (1 + (r.random() - 0.5) * 0.06))
        m = int(0.12 * SR)
        T = t_(0.12)
        shot = bandpass(r.standard_normal(m), 500, 7000) * np.exp(-T * 70) * crack \
            + np.sin(2 * np.pi * f_body * T) * np.exp(-T * 40) * 0.7
        x[s:s + m] += shot[:max(0, min(m, n - s))]
    tail = lowpass(r.standard_normal(n), 600) * 0.15 * np.exp(-np.maximum(0, t_(sec) - rounds / rate) * 6)
    return norm(x + tail, 0.9)


def whine(sec=1.0):
    """an electric/hydraulic turret traverse motor with gear chatter"""
    T = t_(sec)
    f = 400.0
    x = sum(np.sin(2 * np.pi * f * h * T) / h ** 1.4 for h in range(1, 6)) * 0.5
    gear = bandpass(rng.standard_normal(len(T)), 1500, 6000) * (0.5 + 0.5 * np.sin(2 * np.pi * 50 * T)) * 0.25
    return norm(seam(x + gear), 0.5)


def radial(seed):
    """a radial aero engine: deep, lumpy, uneven firing of nine cylinders"""
    base = engine_loop(22, 2.0, 9, 0.55, 0.45, seed)
    T = t_(len(base) / SR)
    lump = 1 + 0.18 * np.sin(2 * np.pi * 3.5 * T) * np.sin(2 * np.pi * 0.5 * T)
    return norm(base * lump, 0.8)


def drone():
    """a formation's worth of engines: two detuned radials beating against each other"""
    a = engine_loop(10, 2.0, 9, 0.5, 0.35, 41)
    b = engine_loop(10.5, 2.0, 9, 0.5, 0.35, 42)
    n = min(len(a), len(b))
    hum = np.sin(2 * np.pi * 60 * t_(n / SR)) * 0.2
    return norm(a[:n] + b[:n] + hum, 0.8)


def siren(sec=5.0):
    """a dive siren driven by the slipstream: rising as the dive steepens"""
    T = t_(sec)
    f = 280 + 620 * (1 - np.exp(-T * 0.9))
    ph = 2 * np.pi * np.cumsum(f * (1 + 0.006 * np.sin(2 * np.pi * 7 * T))) / SR
    x = np.sin(ph) + 0.5 * np.sin(2 * ph) + 0.25 * np.sin(3 * ph) + 0.12 * np.sin(5 * ph)
    x += bandpass(rng.standard_normal(len(T)), 400, 3000) * 0.3
    x *= env(len(T), 0.6, 0.3)
    return norm(x, 0.8)


def bomb_whistle(sec=2.6):
    T = t_(sec)
    f = 1500 - 900 * (T / sec) ** 1.3
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = np.sin(ph) * 0.8 + bandpass(rng.standard_normal(len(T)), 700, 4000) * 0.25
    x *= env(len(T), 0.3, 0.05) * (0.4 + 0.6 * T / sec)
    return norm(x, 0.7)


def shell_whistle(seed, sec=1.9, f0=2300, f1=1100):
    """an artillery or naval shell coming in: a tearing, rushing shriek (not a bomb's pure tone) that drops in pitch
    and swells to the moment of impact; the end is cut, the burst follows"""
    r = np.random.default_rng(seed)
    T = t_(sec)
    u = T / sec
    f = f0 - (f0 - f1) * u ** 1.6
    f = f * (1 + 0.012 * np.sin(2 * np.pi * 6.5 * T))                  # the shell's wobble
    ph = 2 * np.pi * np.cumsum(f) / SR
    tone = np.sin(ph) * 0.55 + np.sin(2 * ph) * 0.12
    rush = bandpass(r.standard_normal(len(T)), 500, 5000) * (0.35 + 0.5 * u)   # air torn apart
    tear = bandpass(r.standard_normal(len(T)), 1500, 3500) * np.abs(np.sin(ph * 0.5)) * 0.25
    x = (tone + rush + tear) * (0.15 + 0.85 * u ** 2.2)
    x *= env(len(T), 0.25, 0.01)
    return norm(x, 0.75)


def explosion(seed, sec=3.5):
    r = np.random.default_rng(seed)
    T = t_(sec)
    n = len(T)
    blast = bandpass(r.standard_normal(n), 60, 3500) * np.exp(-T * 7) * 2
    boom = np.sin(2 * np.pi * 34 * T * (1 - 0.25 * T / sec)) * np.exp(-T * 3.5) * 1.6
    rumble = lowpass(r.standard_normal(n), 180) * np.exp(-T * 1.1) * 6
    debris = np.zeros(n)
    for _ in range(25):
        s = int((0.4 + r.random() * 2.2) * SR)
        m = int(0.05 * SR)
        if s + m < n:
            debris[s:s + m] += bandpass(r.standard_normal(m), 1500, 6000) * np.exp(-t_(0.05) * 60) * 0.25 * r.random()
    x = blast + boom + rumble + debris
    x *= env(n, 0.002, 0.8)
    return norm(x, 0.98)


def reload(seed, sec=3.2):
    """the loader at work after a shot: a quiet second, the spent case rings out, a round slides home and the
    breech block slams shut"""
    r = np.random.default_rng(seed)
    n = int(SR * sec)
    x = np.zeros(n)

    def clank(at, f, dur, amp, noise=0.4):
        s0 = int(at * SR); m = int(dur * SR); T = t_(dur)
        k = sum(np.sin(2 * np.pi * f * h * T) / h for h in (1, 2.76, 5.4)) * 0.6             + bandpass(r.standard_normal(m), 1500, 7000) * noise
        x[s0:s0 + m] += (k * np.exp(-T * 30) * amp)[:max(0, min(m, n - s0))]
    clank(1.1, 900, 0.35, 0.5)             # the case hits the floor
    clank(1.3, 1150, 0.25, 0.3)
    slide = bandpass(r.standard_normal(int(0.4 * SR)), 300, 2500) * np.linspace(0.1, 0.5, int(0.4 * SR))
    s0 = int(1.9 * SR); x[s0:s0 + len(slide)] += slide
    clank(2.32, 320, 0.4, 1.0, 0.8)        # breech closes
    return norm(x, 0.7)


def ricochet(seed, sec=0.9):
    """a bullet glancing off armour: a sharp ping that whines away"""
    r = np.random.default_rng(seed)
    T = t_(sec)
    f = (2600 + r.random() * 900) * np.exp(-T * 1.2)
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = np.sin(ph) * np.exp(-T * 5) * 0.6 + bandpass(r.standard_normal(len(T)), 2000, 9000) * np.exp(-T * 80)
    return norm(x, 0.6)


def engine_start(seed, cyl=6, base=24, sec=2.6):
    """the starter grinding the engine round until it catches and settles to idle"""
    r = np.random.default_rng(seed)
    T = t_(sec)
    crank = (T < 1.0) * (0.5 + 0.5 * np.sign(np.sin(2 * np.pi * 6 * T))) * bandpass(r.standard_normal(len(T)), 200, 2500) * 0.5
    f = np.where(T < 1.0, 6 * cyl / 2, base * cyl / 2 * (1 + 0.8 * np.exp(-(T - 1.0) * 3)))
    ph = 2 * np.pi * np.cumsum(f) / SR
    fire = (T > 0.95) * (np.sign(np.sin(ph)) * 0.3 + lowpass(r.standard_normal(len(T)), 300) * 2)
    x = crank + fire * env(len(T), 0.05, 0.4)
    return norm(lowpass(x, 3000), 0.75)


def shot(seed, body=110, crack=1.0, boom=1.0, sec=1.4):
    """one small-arms round: the supersonic crack, the muzzle blast's thump and the report off the land"""
    r = np.random.default_rng(seed)
    T = t_(sec)
    n = len(T)
    c = bandpass(r.standard_normal(n), 1500, 9000) * np.exp(-T * 180) * crack
    b = np.sin(2 * np.pi * body * T * (1 - 0.25 * T)) * np.exp(-T * 35) * 0.9 * boom
    m = bandpass(r.standard_normal(n), 300, 2500) * np.exp(-T * 22) * 0.8
    tail = lowpass(r.standard_normal(n), 700) * np.exp(-T * 3.5) * 0.35 * (T > 0.05) * boom
    return norm(c + b + m + tail, 0.95)


def mech(seed, parts, sec=0.8):
    """gun mechanics: (time, pitch, length, loudness, noise) clicks and scrapes"""
    r = np.random.default_rng(seed)
    n = int(SR * sec)
    x = np.zeros(n)
    for at, f, dur, amp, noise in parts:
        s0 = int(at * SR); m = int(dur * SR); T = t_(dur)
        k = sum(np.sin(2 * np.pi * f * h * T) / h for h in (1, 2.4, 4.1)) * 0.5 + bandpass(r.standard_normal(m), 1200, 8000) * noise
        x[s0:s0 + m] += (k * np.exp(-T * 45) * amp)[:max(0, min(m, n - s0))]
    return norm(x, 0.6)


def flame(sec=1.5, seed=7):
    r = np.random.default_rng(seed)
    T = t_(sec)
    n = len(T)
    roar = lowpass(r.standard_normal(n), 500) * 1.2 + bandpass(r.standard_normal(n), 800, 3000) * 0.3
    return norm(roar * env(n, 0.05, 0.3), 0.8)


SOUNDS = {    # event: (files, subtitle, stream)
    "rifle": (["rifle1", "rifle2", "rifle3"], "Rifle fires", False),
    "smg": (["smg1", "smg2", "smg3"], "Submachine gun fires", False),
    "lmg": (["lmg1", "lmg2", "lmg3"], "Machine gun fires", False),
    "bolt": (["bolt1", "bolt2"], "Bolt worked", False),
    "mag_out": (["mag_out"], "Magazine out", False),
    "mag_in": (["mag_in"], "Magazine in", False),
    "dry_fire": (["dry_fire"], "Gun clicks empty", False),
    "flame": (["flame"], "Flamethrower roars", False),
    "tank_engine": (["tank_engine"], "Tank engine runs", False),
    "tank_tracks": (["tank_tracks"], "Tracks clank", False),
    "turret": (["turret"], "Turret traverses", False),
    "tank_gun": (["tank_gun1", "tank_gun2"], "Tank gun fires", False),
    "small_gun": (["small_gun1", "small_gun2"], "Light gun fires", False),
    "mg": (["mg1", "mg2"], "Machine gun fires", False),
    "cannon": (["cannon1", "cannon2"], "Aircraft cannon fires", False),
    "jeep_engine": (["jeep_engine"], "Car engine runs", False),
    "apc_engine": (["apc_engine"], "Half-track engine runs", False),
    "radial_engine": (["radial_engine"], "Radial engine drones", False),
    "inline_engine": (["inline_engine"], "Aero engine roars", False),
    "bomber_drone": (["bomber_drone"], "Bombers drone overhead", False),
    "dive_siren": (["dive_siren"], "Dive siren wails", False),
    "bomb_whistle": (["bomb_whistle"], "Bomb whistles down", False),
    "shell_whistle": (["shell_whistle1", "shell_whistle2", "shell_whistle3"], "Shell incoming", False),
    "explosion": (["explosion1", "explosion2"], "Explosion", False),
    "reload": (["reload1", "reload2"], "Gun reloaded", False),
    "ricochet": (["ricochet1", "ricochet2", "ricochet3"], "Bullet ricochets", False),
    "engine_start": (["engine_start1", "engine_start2"], "Engine starts", False),
}


def build():
    files = {
        "tank_engine": norm(engine_loop(16, 2.0, 12, 0.6, 0.25, 21), 0.8),
        "tank_tracks": tracks(),
        "turret": whine(),
        "tank_gun1": gun(51), "tank_gun2": gun(52),
        "small_gun1": gun(53, big=False), "small_gun2": gun(54, big=False),
        "mg1": burst(10, 15, 160, 61), "mg2": burst(7, 15, 150, 62),
        "cannon1": burst(6, 9, 90, 63, crack=1.4), "cannon2": burst(8, 9, 85, 64, crack=1.4),
        "jeep_engine": engine_loop(40, 1.5, 4, 0.3, 0.6, 22),
        "apc_engine": engine_loop(26, 2.0, 6, 0.45, 0.4, 23),
        "radial_engine": radial(24),
        "inline_engine": norm(engine_loop(34, 2.0, 12, 0.35, 0.85, 25), 0.8),
        "bomber_drone": drone(),
        "dive_siren": siren(),
        "bomb_whistle": bomb_whistle(),
        "explosion1": explosion(71), "explosion2": explosion(72),
        "reload1": reload(81), "reload2": reload(82),
        "ricochet1": ricochet(91), "ricochet2": ricochet(92), "ricochet3": ricochet(93),
        "engine_start1": engine_start(101), "engine_start2": engine_start(102, cyl=4, base=30),
        "rifle1": shot(201), "rifle2": shot(202, body=100), "rifle3": shot(203, body=118),
        "smg1": shot(211, body=150, crack=0.5, boom=0.6, sec=0.7), "smg2": shot(212, body=160, crack=0.5, boom=0.6, sec=0.7),
        "smg3": shot(213, body=140, crack=0.5, boom=0.6, sec=0.7),
        "lmg1": shot(221, body=105, sec=0.9), "lmg2": shot(222, body=112, sec=0.9), "lmg3": shot(223, body=98, sec=0.9),
        "bolt1": mech(231, [(0.0, 1800, 0.05, 0.6, 0.5), (0.12, 900, 0.12, 0.5, 0.9), (0.3, 1000, 0.1, 0.5, 0.9), (0.42, 2100, 0.06, 0.8, 0.5)]),
        "bolt2": mech(232, [(0.0, 1700, 0.05, 0.6, 0.5), (0.14, 950, 0.12, 0.5, 0.9), (0.33, 1050, 0.1, 0.5, 0.9), (0.45, 2000, 0.06, 0.8, 0.5)]),
        "mag_out": mech(241, [(0.0, 1300, 0.06, 0.7, 0.6), (0.1, 600, 0.15, 0.4, 0.8)], sec=0.5),
        "mag_in": mech(242, [(0.0, 700, 0.1, 0.5, 0.8), (0.18, 1600, 0.06, 1.0, 0.6)], sec=0.5),
        "dry_fire": mech(251, [(0.0, 2500, 0.04, 1.0, 0.3)], sec=0.2),
        "flame": flame(),
        "shell_whistle1": shell_whistle(301), "shell_whistle2": shell_whistle(302, 1.7, 2500, 1250),
        "shell_whistle3": shell_whistle(303, 2.1, 2100, 950),
    }
    gen_sounds.OUT = OUT
    for k, v in files.items():
        gen_sounds.write(k, v)
    with open(SOUNDS_JSON) as f:
        sj = json.load(f)
    for ev, (names, sub, stream) in SOUNDS.items():
        sj["combat." + ev] = {"subtitle": "subtitles.octocraft.combat." + ev,
                              "sounds": [{"name": "octocraft:combat/" + n, "stream": stream} for n in names]}
    with open(SOUNDS_JSON, "w") as f:
        json.dump(sj, f, indent=2)
    print(f"{len(files)} combat sounds -> {os.path.normpath(OUT)}")
    return files


if __name__ == "__main__":
    build()

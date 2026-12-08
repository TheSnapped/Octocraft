"""Tiling finishes for the warships (tools/blender_warships.py maps one tile to 4 m): textures/train/nav_<finish>.png.
Hull plating with seams and weathering, teak and steel decks, the flight deck, red bottom paint and the rest.

    python tools/gen_naval_textures.py
"""
import os, random
from PIL import Image
from gen_weapon_textures import periodic_noise, clamp, N, OUT


def plating(base, seed, seam=0.82, streak=0.1, rows=4, cols=2):
    img = Image.new("RGB", (N, N)); px = img.load()
    f = periodic_noise(3, seed); g = periodic_noise(5, seed + 1)
    r = random.Random(seed)
    streaks = [(r.randrange(N), r.uniform(0.3, 1)) for _ in range(14)]
    for y in range(N):
        for x in range(N):
            k = 1 + f(x, y) * 0.025 + g(x, y) * 0.012
            if y % (N // rows) == 0 or x % (N // cols) == 0: k *= seam        # plate seams
            for sx, a in streaks:                                             # rust and soot runs down the side
                if abs(x - sx) < 2 and (y * 7 + sx) % N < N * a: k *= 1 - streak * 0.5
            px[x, y] = tuple(clamp(v * k) for v in base)
    return img


def planks(base, seed, n=16):
    img = Image.new("RGB", (N, N)); px = img.load()
    r = random.Random(seed); f = periodic_noise(4, seed)
    tone = [r.uniform(0.9, 1.08) for _ in range(n)]
    for y in range(N):
        p = y * n // N
        for x in range(N):
            k = tone[p] * (1 + f(x * 3 % N, y) * 0.03)
            if y % (N // n) == 0: k *= 0.55                                   # caulking between planks
            if (x + p * 37) % 128 == 0: k *= 0.7                              # butt joints
            px[x, y] = tuple(clamp(v * k) for v in base)
    return img


def flat(base, seed, amount=0.05):
    img = Image.new("RGB", (N, N)); px = img.load()
    f = periodic_noise(4, seed); r = random.Random(seed)
    for y in range(N):
        for x in range(N):
            k = 1 + f(x, y) * amount + r.uniform(-0.015, 0.015)
            px[x, y] = tuple(clamp(v * k) for v in base)
    return img


def tread(base, seed):
    img = flat(base, seed, 0.04); px = img.load()
    for y in range(0, N, 8):
        for x in range(0, N, 8):
            for d in range(3):
                c = px[(x + d + (y // 8) % 2 * 4) % N, (y + d) % N]
                px[(x + d + (y // 8) % 2 * 4) % N, (y + d) % N] = tuple(clamp(v * 1.18) for v in c)
    return img


TEX = {
    "hull": lambda: plating((128, 134, 140), 3),
    "hull_light": lambda: plating((158, 164, 170), 5, seam=0.88),
    "hull_dark": lambda: plating((72, 76, 80), 7, seam=0.85),
    "deck_teak": lambda: planks((172, 142, 104), 9),
    "deck_steel": lambda: tread((96, 100, 104), 11),
    "deck_flight": lambda: planks((92, 88, 80), 13, n=24),
    "bottom": lambda: plating((128, 48, 40), 15, seam=0.9, streak=0.05),
    "boot": lambda: plating((38, 38, 40), 17, seam=0.9),
    "glass": lambda: flat((40, 52, 60), 19, 0.08),
    "dark": lambda: flat((30, 30, 32), 21),
    "steel": lambda: flat((110, 114, 118), 23),
    "white": lambda: flat((226, 226, 220), 25, 0.03),
    "boat": lambda: flat((150, 156, 160), 27),
    "bronze": lambda: flat((170, 128, 64), 29),
    "plane": lambda: flat((108, 120, 128), 31),
    "olive": lambda: flat((92, 98, 62), 33),
}

if __name__ == "__main__":
    for k, fn in TEX.items():
        fn().save(os.path.join(OUT, "nav_" + k + ".png"))
    print(len(TEX), "naval textures")

"""Tiling finishes for the hand-held weapons (tools/blender_guns.py maps them at four tiles a metre):
textures/train/wpn_<finish>.png, 256 px, seamless. Wood has grain running along u (the gun's length) with
figure and pores; steels have fine brushing, wear and pitting; bakelite is mottled.

    python tools/gen_weapon_textures.py
"""
import math, os, random
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "textures", "train")
N = 256
rnd = random.Random(11)


def periodic_noise(octaves, seed):
    """a seamless value field: sums of sines with whole-number frequencies across the tile"""
    r = random.Random(seed)
    waves = []
    for o in range(octaves):
        for _ in range(4):
            fx, fy = r.randint(1, 2 + o * 3), r.randint(0, 2 + o * 3)
            waves.append((fx * r.choice((-1, 1)), fy, r.uniform(0, 6.283), 1.0 / (1 + o)))
    def f(x, y):
        s = 0.0
        for fx, fy, ph, a in waves:
            s += a * math.sin(2 * math.pi * (fx * x + fy * y) / N + ph)
        return s
    return f


def clamp(v): return max(0, min(255, int(v)))


def wood(base, dark, seed, rings=9.0, figure=0.6):
    img = Image.new("RGB", (N, N))
    px = img.load()
    warp = periodic_noise(3, seed)
    fine = periodic_noise(5, seed + 1)
    r = random.Random(seed + 2)
    pores = {(r.randrange(N), r.randrange(N)) for _ in range(900)}
    for y in range(N):
        for x in range(N):
            # rings run along x (the gun's length): bands across y, warped
            # oiled gunstock wood: close, straight grain with gentle contrast (bold rings read as cartoon zebra
            # stripes at arm's length), a faint long figure and fine streaks
            t = y / N * rings + warp(x, y) * 0.05 * figure + fine(x, y) * 0.015
            g = 0.5 + 0.5 * math.sin(2 * math.pi * t)
            g = g ** 3.0
            streak = math.sin(2 * math.pi * (y / N * rings * 3.1 + fine(x, y) * 0.02)) * 0.025
            n = fine(x, y) * 0.03 + streak
            k = 0.9 + 0.1 * (1 - g) + n
            c = [base[i] * k + (dark[i] - base[i]) * g * 0.3 for i in range(3)]
            if (x, y) in pores or ((x + 1) % N, y) in pores:
                c = [v * 0.75 for v in c]
            px[x, y] = tuple(clamp(v) for v in c)
    return img


def metal(base, seed, brush=0.06, speck=0.05, wear=0.0):
    img = Image.new("RGB", (N, N))
    px = img.load()
    big = periodic_noise(4, seed)
    r = random.Random(seed)
    lines = [r.uniform(-1, 1) for _ in range(N)]
    for y in range(N):
        for x in range(N):
            k = 1 + lines[y] * brush + big(x, y) * 0.015
            if r.random() < speck: k *= r.uniform(0.85, 1.12)
            c = [v * k for v in base]
            if wear and big(x, y) > 1.6:                    # a little worn bright here and there
                c = [v + (150 - v) * wear * min(1, big(x, y) - 1.6) for v in c]
            px[x, y] = tuple(clamp(v) for v in c)
    return img


def mottled(base, seed, amount=0.12):
    img = Image.new("RGB", (N, N))
    px = img.load()
    f = periodic_noise(4, seed)
    r = random.Random(seed)
    for y in range(N):
        for x in range(N):
            k = 1 + f(x, y) * amount + r.uniform(-0.02, 0.02)
            px[x, y] = tuple(clamp(v * k) for v in base)
    return img


TEX = {
    "walnut": lambda: wood((118, 72, 42), (70, 40, 22), 3, rings=24),
    "beech": lambda: wood((160, 104, 60), (118, 70, 36), 5, rings=28),
    "birch": lambda: wood((176, 128, 74), (130, 86, 46), 7, rings=30, figure=0.5),
    "blued": lambda: metal((40, 44, 52), 9, brush=0.035, speck=0.03),           # even blueing: no blotchy wear patches
    "park": lambda: metal((78, 82, 74), 13, brush=0.015, speck=0.12),
    "bright": lambda: metal((150, 154, 158), 17, brush=0.09),
    "bakelite": lambda: mottled((84, 44, 28), 19, 0.15),
    "brass": lambda: metal((176, 140, 62), 23, brush=0.06),
    "rubber": lambda: mottled((28, 28, 28), 29, 0.08),
    "bore": lambda: mottled((10, 10, 10), 31, 0.05),
    "leather": lambda: mottled((96, 62, 36), 37, 0.12),
    "canvas": lambda: mottled((112, 108, 78), 41, 0.1),
    # painted steel and crate wood for the utility items (tools/blender_props.py)
    "olive": lambda: metal((74, 78, 52), 43, brush=0.02, speck=0.08, wear=0.15),     # olive drab
    "fieldgrey": lambda: metal((70, 74, 72), 47, brush=0.02, speck=0.08, wear=0.15),  # Wehrmacht dark grey
    "black": lambda: metal((30, 30, 30), 53, brush=0.02, speck=0.05),
    "white": lambda: mottled((214, 210, 196), 59, 0.05),
    "red": lambda: mottled((150, 38, 30), 61, 0.06),
    "pine": lambda: wood((196, 160, 104), (150, 112, 66), 67, rings=14, figure=0.4),
}

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for k, fn in TEX.items():
        fn().save(os.path.join(OUT, "wpn_" + k + ".png"))
        print("wpn_" + k)

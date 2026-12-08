"""16x16 item icons for the strategic materials (vanilla-like pixel art, outlined, lit from the top left).

    python tools/gen_item_textures.py
"""
import math
import os
import random

from gen_textures import png, ROOT

OUT = os.path.join(ROOT, "item")
CLEAR = (0, 0, 0, 0)


def blank():
    return [[CLEAR] * 16 for _ in range(16)]


def outline(px, col=(30, 26, 24, 255)):
    """dark 1px outline around every opaque pixel"""
    out = [row[:] for row in px]
    for y in range(16):
        for x in range(16):
            if px[y][x][3] == 0 and any(0 <= y + dy < 16 and 0 <= x + dx < 16 and px[y + dy][x + dx][3]
                                        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out[y][x] = col
    return out


def lit(c, x, y, k=0.18):
    """simple top-left light"""
    f = 1 + k * (1 - (x + y) / 15.0) - k / 2
    return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (255,)


def ingot(base, hi):
    px = blank()
    for y in range(6, 11):
        for x in range(2 + (10 - y) // 2, 14 - (y - 6) // 2):
            px[y][x] = lit(base, x, y)
    for x in range(5, 12):
        px[6][x] = hi
    return outline(px)


def lumps(base, seed, spots=None):
    r = random.Random(seed)
    px = blank()
    for (cx, cy, rad) in ((6, 9, 4), (10, 7, 3.4), (9, 11, 3)):
        for y in range(16):
            for x in range(16):
                if (x - cx) ** 2 + (y - cy) ** 2 <= rad * rad:
                    v = r.uniform(0.8, 1.15)
                    px[y][x] = lit(tuple(int(c * v) for c in base), x, y, 0.35)
    if spots:
        for _ in range(10):
            x, y = r.randint(3, 12), r.randint(4, 13)
            if px[y][x][3]:
                px[y][x] = spots
    return outline(px)


def barrel(body, band, label=None):
    px = blank()
    for y in range(2, 15):
        w = 5 if y in (2, 14) else 6
        for x in range(8 - w, 8 + w):
            px[y][x] = lit(body, x, y, 0.3)
    for y in (5, 11):
        for x in range(2, 14):
            px[y][x] = band
    if label:
        for y in range(7, 10):
            for x in range(5, 11):
                px[y][x] = label
    return outline(px)


def jerrycan():
    px = blank()
    green = (78, 92, 52)
    for y in range(4, 15):
        for x in range(3, 13):
            px[y][x] = lit(green, x, y, 0.3)
    for x in range(5, 11):                                  # the X pressing
        px[7 + abs(x - 8) // 2][x] = (60, 72, 40, 255)
    for y in range(1, 4):                                   # handles
        px[y][4] = px[y][7] = (60, 72, 40, 255)
    px[1][5] = px[1][6] = (60, 72, 40, 255)
    px[2][11] = px[3][11] = (180, 160, 60, 255)             # spout cap
    return outline(px)


def sack(base, mark):
    px = blank()
    for y in range(4, 15):
        w = 4 + min(y - 4, 2)
        for x in range(8 - w, 8 + w):
            px[y][x] = lit(base, x, y, 0.25)
    for x in range(6, 10):
        px[3][x] = (150, 130, 100, 255)
    for y in range(8, 12):
        for x in range(6, 10):
            if (x + y) % 2:
                px[y][x] = mark
    return outline(px)


def bucket_latex():
    px = blank()
    for y in range(5, 15):
        for x in range(3 + (y - 5) // 4, 13 - (y - 5) // 4):
            px[y][x] = lit((150, 150, 156), x, y, 0.25)
    for x in range(4, 12):
        px[5][x] = (246, 244, 232, 255)                     # latex
        px[6][x] = (232, 228, 210, 255)
    for x in range(4, 12):
        px[2 + abs(x - 8) // 3][x] = (90, 90, 96, 255) if x in (4, 11) or abs(x - 8) > 2 else px[2][x]
    return outline(px)


def rubber_bale():
    px = blank()
    for y in range(4, 14):
        for x in range(2, 14):
            px[y][x] = lit((44, 40, 38), x, y, 0.4)
    for y in (6, 9, 12):
        for x in range(2, 14):
            px[y][x] = (62, 58, 54, 255)
    for x in range(2, 14):
        px[4][x] = (84, 78, 70, 255)
    return outline(px)


ITEMS = {
    "coke": lambda: lumps((92, 92, 96), 3, spots=(140, 140, 146, 255)),
    "steel_ingot": lambda: ingot((112, 122, 136), (190, 200, 214, 255)),
    "aluminium_ingot": lambda: ingot((196, 200, 206), (244, 246, 250, 255)),
    "bauxite": lambda: lumps((168, 82, 48), 7, spots=(214, 150, 96, 255)),
    "alumina": lambda: sack((214, 204, 176), (250, 250, 250, 255)),
    "crude_oil": lambda: barrel((36, 34, 34), (90, 86, 80, 255)),
    "fuel": jerrycan,
    "latex": bucket_latex,
    "rubber": rubber_bale,
    "wolframite": lambda: lumps((52, 50, 56), 11, spots=(214, 210, 200, 255)),
    "tungsten": lambda: ingot((96, 98, 110), (168, 170, 184, 255)),
}

if __name__ == "__main__":
    for name, fn in ITEMS.items():
        png(os.path.join(OUT, name + ".png"), fn())
    print(f"{len(ITEMS)} item textures written")

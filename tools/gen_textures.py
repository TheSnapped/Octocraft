"""Generates Octocraft's 16x16 block/item textures (vanilla-like pixel art, WW2 supply look).

    python tools/gen_textures.py
"""
import os
import random
import struct
import zlib

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "textures")


def png(path, px):
    h, w = len(px), len(px[0])
    raw = b"".join(b"\x00" + bytes(c for p in row for c in p) for row in px)

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)

    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (c[3] if len(c) > 3 else 255,)


def grid(c):
    return [[c for _ in range(16)] for _ in range(16)]


def planks(base, seed, horizontal=True):
    r = random.Random(seed)
    px = grid(base)
    for y in range(16):
        for x in range(16):
            a, b = (y, x) if horizontal else (x, y)
            f = 0.92 + r.random() * 0.12
            if a % 4 == 3:
                f = 0.62                                    # gap between boards
            elif (b + (a // 4) * 5) % 16 == 0:
                f = 0.72                                    # board ends
            px[y][x] = shade(base, f)
    return px


OLIVE = (92, 98, 52, 255)
WOOD = (122, 96, 60, 255)
DARK = (66, 45, 28, 255)
STENCIL = (226, 214, 170, 255)


def crate_side():
    px = planks(OLIVE, 3)
    for i in range(16):                                     # frame
        for j in (0, 15):
            px[i][j] = shade(OLIVE, 0.55)
            px[j][i] = shade(OLIVE, 0.55)
    for i in range(1, 15):                                  # diagonal brace
        px[i][i] = shade(OLIVE, 0.7)
        px[i][min(15, i + 1)] = shade(OLIVE, 0.8)
    # stencilled block arrow (supply marking)
    for y, xs in ((5, (7, 8)), (6, (6, 7, 8, 9)), (7, (5, 6, 7, 8, 9, 10)), (8, (7, 8)), (9, (7, 8)), (10, (7, 8))):
        for x in xs:
            px[y][x] = STENCIL
    return px


def crate_top():
    px = planks(OLIVE, 4, horizontal=False)
    for i in range(16):
        for j in (0, 15):
            px[i][j] = shade(OLIVE, 0.55)
            px[j][i] = shade(OLIVE, 0.55)
    for x in range(4, 12):                                 # rope handle
        px[7][x] = (176, 150, 100, 255)
    return px


def registry_top():
    px = planks(DARK, 5)
    for x in range(1, 15):                                 # green leather inlay
        for y in range(2, 14):
            if 1 < x < 14:
                px[y][x] = shade((52, 82, 54, 255), 0.95 + ((x * 7 + y * 3) % 5) * 0.02)
    for x in range(2, 14):
        px[2][x] = (170, 140, 70, 255)
        px[13][x] = (170, 140, 70, 255)
    return px


def registry_front():
    px = planks(DARK, 6, horizontal=False)
    for x in range(3, 13):                                 # drawer
        for y in (3, 8):
            px[y][x] = shade(DARK, 0.6)
    for y in range(3, 9):
        px[y][3] = shade(DARK, 0.6)
        px[y][12] = shade(DARK, 0.6)
    px[5][7] = px[5][8] = (190, 160, 80, 255)              # brass pull
    return px


def paper():
    px = grid((232, 222, 190, 255))
    for y in (3, 5, 7, 9, 11):
        for x in range(2, 14):
            if (x + y) % 5:
                px[y][x] = (120, 110, 100, 255)
    for y in range(11, 15):                                # red stamp
        for x in range(10, 14):
            px[y][x] = (170, 40, 36, 255)
    return px


if __name__ == "__main__":
    png(os.path.join(ROOT, "block", "supply_crate_side.png"), crate_side())
    png(os.path.join(ROOT, "block", "supply_crate_top.png"), crate_top())
    png(os.path.join(ROOT, "block", "town_registry_top.png"), registry_top())
    png(os.path.join(ROOT, "block", "town_registry_front.png"), registry_front())
    png(os.path.join(ROOT, "block", "registry_paper.png"), paper())
    print("textures written")

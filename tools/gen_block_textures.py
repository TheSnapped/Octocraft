"""16x16 textures for the deposit surface blocks (oil seep, bauxite earth). Vanilla-like noise, tileable.

    python tools/gen_block_textures.py
"""
import os
import random

from gen_textures import png, ROOT

OUT = os.path.join(ROOT, "block")


def clamp(c):
    return tuple(max(0, min(255, int(v))) for v in c) + (255,)


def oil_seep():
    """tar: near-black with brown-purple depth and a few glossy highlights"""
    r = random.Random(11)
    px = [[None] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            v = r.uniform(0.75, 1.2)
            px[y][x] = clamp((24 * v, 20 * v, 26 * v))
    for _ in range(14):                                     # brownish swirls
        x, y = r.randrange(16), r.randrange(16)
        for dx in range(r.randint(1, 3)):
            px[y][(x + dx) % 16] = clamp((48, 36, 34))
    for _ in range(6):                                      # sheen
        x, y = r.randrange(16), r.randrange(16)
        px[y][x] = clamp((92, 86, 104))
        px[y][(x + 1) % 16] = clamp((60, 56, 70))
    return px


def bauxite_earth():
    """red-brown earth with orange pisolites (the round nodules typical of bauxite) and dark specks"""
    r = random.Random(5)
    px = [[None] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            v = r.uniform(0.85, 1.12)
            px[y][x] = clamp((150 * v, 72 * v, 44 * v))
    for _ in range(9):
        x, y = r.randrange(16), r.randrange(16)
        px[y][x] = clamp((214, 128, 70))
        px[y][(x + 1) % 16] = clamp((186, 100, 56))
        px[(y + 1) % 16][x] = clamp((176, 92, 52))
    for _ in range(10):
        x, y = r.randrange(16), r.randrange(16)
        px[y][x] = clamp((92, 40, 28))
    return px


if __name__ == "__main__":
    png(os.path.join(OUT, "oil_seep.png"), oil_seep())
    png(os.path.join(OUT, "bauxite_earth.png"), bauxite_earth())
    print("block textures written")

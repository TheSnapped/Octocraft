"""Preview of the deposit surface signs (same rules as world/DepositMarks.java), rendered with render_structures.

    python tools/preview_deposits.py <out dir>
"""
import math
import os
import random
import sys

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(__file__))
import render_structures as R  # noqa: E402
from structlib import B  # noqa: E402

N = 32


def terrain(seed, ground="grass_block"):
    b = B(N, 14, N)
    r = random.Random(seed)
    h = {}
    for x in range(N):
        for z in range(N):
            h[(x, z)] = 3 + int(1.6 * math.sin(x / 6.0 + seed) + 1.3 * math.cos(z / 5.0 + seed * 2))
            for y in range(0, h[(x, z)]):
                b.set(x, y, z, "dirt" if y >= h[(x, z)] - 3 else "stone")
            b.set(x, h[(x, z)], z, ground)
            if ground == "grass_block" and r.random() < 0.08:
                b.set(x, h[(x, z)] + 1, z, "short_grass")
    return b, h


def disc(cx, cz, rad):
    for x in range(cx - rad - 1, cx + rad + 2):
        for z in range(cz - rad - 1, cz + rad + 2):
            d = math.hypot(x - cx, z - cz)
            if 0 <= x < N and 0 <= z < N and d <= rad + 0.4:
                yield x, z, d


def surface(b, h, x, z, name):
    b.set(x, h[(x, z)], z, name)
    b.blocks.pop((x, h[(x, z)] + 1, z), None)


def oil(b, h, r, chunks):
    for _ in range(chunks * 2):
        cx, cz, rad = r.randrange(3, N - 3), r.randrange(3, N - 3), r.randint(1, 2)
        for x, z, d in disc(cx, cz, rad + 1):
            if d <= rad:
                surface(b, h, x, z, "octocraft:oil_seep")
            elif r.random() < 0.6:
                surface(b, h, x, z, "coarse_dirt")
                if r.random() < 0.25:
                    b.set(x, h[(x, z)] + 1, z, "dead_bush")


def bauxite(b, h, r, chunks):
    for _ in range(chunks * 2):
        cx, cz, rad = r.randrange(3, N - 3), r.randrange(3, N - 3), r.randint(2, 4)
        for x, z, d in disc(cx, cz, rad):
            if d <= rad - 0.5 or r.random() < 0.5:
                surface(b, h, x, z, "octocraft:bauxite_earth" if r.random() < 0.82 else "coarse_dirt")


def coal(b, h, r, chunks):
    """bare-rock exposures with coal seams, an outcrop standing a block or two proud of the turf"""
    for _ in range(chunks * 2):
        cx, cz, rad = r.randrange(3, N - 3), r.randrange(3, N - 3), r.randint(1, 2)
        for x, z, d in disc(cx, cz, rad + 1):
            if d <= rad:
                surface(b, h, x, z, "coal_ore" if r.random() < 0.55 else "stone")
            elif r.random() < 0.5:
                surface(b, h, x, z, "gravel")
        for y in range(1, r.randint(1, 2) + 1):
            b.set(cx, h[(cx, cz)] + y, cz, "coal_ore" if y == 1 else "stone")


def rubber(b, h, r, chunks):
    for _ in range(chunks * 2):
        cx, cz = r.randrange(3, N - 3), r.randrange(3, N - 3)
        top = h[(cx, cz)] + r.randint(5, 7)
        for y in range(h[(cx, cz)] + 1, top + 1):
            b.set(cx, y, cz, "jungle_log", axis="y")
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                for dy in (0, 1):
                    if abs(dx) + abs(dz) <= (3 if dy == 0 else 2) and (dx, dz, dy) != (0, 0, 0):
                        b.set(cx + dx, top + dy, cz + dz, "jungle_leaves", persistent=True, distance=1, waterlogged=False)


SCENES = [("Oil field (Ploiesti)", oil, 1), ("Bauxite district (Provence)", bauxite, 2),
          ("Coalfield (Ruhr)", coal, 3), ("Rubber region (Malaya)", rubber, 4)]

if __name__ == "__main__":
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    R.T = R.Textures()
    imgs = []
    for title, fn, seed in SCENES:
        b, h = terrain(seed)
        fn(b, h, random.Random(seed * 7), 4)
        im = R.render(b)
        bg = Image.new("RGBA", (im.width + 24, im.height + 40), (236, 232, 220, 255))
        bg.alpha_composite(im, (12, 12))
        ImageDraw.Draw(bg).text((12, bg.height - 22), title, fill=(40, 40, 40, 255))
        imgs.append(bg)
    W = sum(i.width for i in imgs[:2]); H = max(i.height for i in imgs)
    sheet = Image.new("RGBA", (W, H * 2), (236, 232, 220, 255))
    for k, im in enumerate(imgs):
        sheet.alpha_composite(im, ((k % 2) * imgs[0].width, (k // 2) * H))
    # the two block textures, big
    tex = Image.new("RGBA", (300, 170), (236, 232, 220, 255))
    d = ImageDraw.Draw(tex)
    for k, n in enumerate(("oil_seep", "bauxite_earth")):
        t = R.T.get(n).resize((128, 128), Image.NEAREST)
        tex.alpha_composite(t, (12 + k * 150, 10))
        d.text((12 + k * 150, 146), n, fill=(40, 40, 40, 255))
    sheet.save(os.path.join(out, "deposit_signs.png"))
    tex.save(os.path.join(out, "deposit_blocks.png"))
    print("written")

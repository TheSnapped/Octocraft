"""Textures for the combat vehicles (tools/combat.py): each culture's armour paint and camouflage, aircraft upper
and under surfaces, tank tracks, road wheels, sprockets, guns, canopies, glazed noses, radial engine faces and
propeller blades. 16 px per block like the train textures (camouflage 32 px for finer blotches), written to
assets/octocraft/textures/train/.

    python tools/gen_combat_textures.py
"""
import math
import os
import random
import zlib

from PIL import Image

from gen_train_textures import OUT, hexc, vary, noise, paint, canvas

# culture: armour base colour and camouflage blotches (None = plain), as the armies painted them c. 1942-43
ARMOUR = {
    "central_european": ("#a08a56", "#4b5a3a", "#6b4a33"),     # dark yellow, olive green and red-brown
    "eastern_european": ("#4b5a2f", None, None),               # 4BO green
    "french": ("#6b6b45", "#8a6e45", "#3a4632"),               # three-tone with dark lines
    "low_countries": ("#5e5c40", "#7a6a48", None),
    "mediterranean": ("#c2ad7f", "#8d8b5b", None),             # sand with green mottle
    "anglo_american": ("#4b5320", None, None),                 # olive drab
    "east_asian": ("#6e6142", "#3f4a33", "#b7a37a"),            # brown, green and a yellow band
    "nordic": ("#4f5b44", "#6b5a40", "#2e3328"),               # Swedish splinter-ish three tone
    "north_african": ("#c9b48a", "#8a7f66", None),             # light stone and slate
    "south_american": ("#556045", None, None),
}

# culture: aircraft upper surface base, mottle (or None), under surface
WINGS = {
    "central_european": ("#4b5543", "#3a4436", "#9eb1c0"),     # RLM 71/70 over 65
    "eastern_european": ("#4f5d3a", "#2f3a2c", "#8ea6b7"),
    "french": ("#6e6a4b", "#4b5240", "#a3a9a4"),
    "low_countries": ("#6b6340", "#4a5038", "#a7a89c"),
    "mediterranean": ("#b39a6d", "#5c6644", "#a7a59e"),        # nocciola with green mottle
    "anglo_american": ("#4f5233", None, "#8b8f8e"),            # olive drab over neutral grey
    "east_asian": ("#3f4a33", "#2f3828", "#a9a98f"),
    "nordic": ("#4a503a", None, "#9aa2a6"),
    "north_african": ("#8c6b44", "#b59968", "#7d9cbc"),        # dark earth and mid stone over azure
    "south_american": ("#5a5e45", None, "#a8aaa4"),
}


def camo(base, c1, c2, seed, size=48):
    """painted armour with soft-edged blotches that wrap round the tile, and faint weld seams"""
    r = random.Random(seed)
    im = noise(hexc(base), seed, 0.05, size)
    blobs = []
    for col in (c1, c2):
        if col is None:
            continue
        for _ in range(3):
            blobs.append((r.random() * size, r.random() * size, size * (0.1 + r.random() * 0.1),
                          size * (0.05 + r.random() * 0.06), r.random() * math.pi, hexc(col)))
    for y in range(size):
        for x in range(size):
            for cx, cy, a, b, th, col in blobs:
                best = 9
                for ox in (-size, 0, size):
                    for oy in (-size, 0, size):
                        dx, dy = x + 0.5 - cx - ox, y + 0.5 - cy - oy
                        u = (dx * math.cos(th) + dy * math.sin(th)) / a
                        v = (-dx * math.sin(th) + dy * math.cos(th)) / b
                        best = min(best, u * u + v * v)
                wob = 0.15 * math.sin(x * 1.7 + y * 0.9 + seed)
                if best < 1 + wob:
                    im.putpixel((x, y), vary(col, 0.95 + r.random() * 0.1) + (255,))
    seam = vary(hexc(base), 0.78)
    for x in range(size):
        if x % 3:
            im.putpixel((x, size - 1), seam + (255,))
    return im


def track(seed):
    """steel track links across the width: 4 links per tile (the model maps one tile to 0.6 m), with grousers"""
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            k = x % 4
            g = 52 + int(r.random() * 10)
            if k == 0:
                g = 30                                        # gap between links
            elif k == 1:
                g += 22                                       # worn grouser edge
            if 6 <= y <= 9 and k in (2, 3):
                g += 14                                       # guide horn
            im.putpixel((x, y), (g, g - 2, g - 6, 255))
    return im


def road_wheel(paint_hex, size=32):
    """a pressed-steel road wheel: rubber tyre, painted dish, hub cap with bolts"""
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    c = hexc(paint_hex)
    for y in range(size):
        for x in range(size):
            d = math.hypot(x + 0.5 - size / 2, y + 0.5 - size / 2) / (size / 2)
            a = math.atan2(y + 0.5 - size / 2, x + 0.5 - size / 2)
            if d > 1.0:
                continue
            if d > 0.82:
                col = (34, 33, 31)
            elif d > 0.76:
                col = vary(c, 0.7)
            elif d > 0.3:
                col = vary(c, 1.0 - 0.15 * (d - 0.3))
                if abs(math.sin(a * 4)) < 0.12 and d < 0.6:
                    col = vary(c, 0.8)
            elif d > 0.22:
                col = vary(c, 0.75)
            else:
                col = vary(c, 1.1)
                if abs(d - 0.12) < 0.04 and abs(math.sin(a * 3)) > 0.85:
                    col = (40, 40, 38)
            im.putpixel((x, y), col + (255,))
    return im


def sprocket(size=32):
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    for y in range(size):
        for x in range(size):
            d = math.hypot(x + 0.5 - size / 2, y + 0.5 - size / 2) / (size / 2)
            a = math.atan2(y + 0.5 - size / 2, x + 0.5 - size / 2)
            tooth = 0.86 + 0.14 * (math.cos(a * 13) > 0.2)
            if d > tooth:
                continue
            g = 46 if d > 0.78 else 64 if d > 0.3 else 52
            if 0.4 < d < 0.62 and math.cos(a * 6) > 0.6:
                g = 24                                        # lightening holes
            im.putpixel((x, y), (g, g - 1, g - 4, 255))
    return im


def radial_face(size=32):
    """a radial engine seen through its cowling: dark cylinders round the crankcase"""
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    for y in range(size):
        for x in range(size):
            d = math.hypot(x + 0.5 - size / 2, y + 0.5 - size / 2) / (size / 2)
            a = math.atan2(y + 0.5 - size / 2, x + 0.5 - size / 2)
            if d > 1:
                continue
            if d > 0.9:
                g = (28, 28, 28)
            elif d > 0.35:
                fin = 0.5 + 0.5 * math.cos(a * 9)
                g = tuple(int(c * (0.5 + 0.6 * fin)) for c in (70, 70, 68))
                if int(d * 30) % 2 == 0:
                    g = tuple(int(c * 0.8) for c in g)
            else:
                g = (88, 86, 80)
            im.putpixel((x, y), g + (255,))
    return im


def framed_glass(frame, every, seed, size=16):
    """canopy or nose glazing: blue-grey glass with reflections, framed every `every` pixels"""
    r = random.Random(seed)
    im = Image.new("RGBA", (size, size))
    fc = hexc(frame)
    for y in range(size):
        for x in range(size):
            if x % every == 0 or y % every == 0:
                im.putpixel((x, y), vary(fc, 0.95 + r.random() * 0.1) + (255,))
            else:
                g = 96 + int(30 * math.sin((x + y) * 0.5)) + int(r.random() * 8)
                im.putpixel((x, y), (int(g * 0.8), int(g * 0.92), g + 18, 255))
    return im


def blade():
    """propeller blade: black, yellow tips (u runs root to tip over one tile)"""
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), (214, 180, 40, 255) if x >= 14 else (24, 24, 24, 255))
    return im


def vents(base):
    """an engine deck: armoured louvres"""
    c = hexc(base)
    im = noise(c, 7, 0.05)
    for y in range(16):
        for x in range(16):
            if y % 4 in (1, 2) and 1 < x < 15:
                im.putpixel((x, y), vary(c, 0.55 if y % 4 == 1 else 0.75) + (255,))
    return im


MATERIALS = {
    "track_link": lambda: track(901),
    "sprocket": sprocket,
    "gun_steel": lambda: noise(hexc("#2c2d2b"), 902, 0.06),
    "vision": lambda: noise(hexc("#15171a"), 903, 0.05),
    "canopy": lambda: framed_glass("#3f453c", 8, 904),
    "glazing": lambda: framed_glass("#3a3d38", 4, 905),
    "radial_face": radial_face,
    "prop_blade": blade,
    "exhaust": lambda: noise(hexc("#5a3a26"), 906, 0.12),
    "cockpit": lambda: noise(hexc("#3a3c36"), 907, 0.08),
    "interior": lambda: paint("#9a9584", 908),
    "bomb": lambda: paint("#4b5320", 909),
    "spinner_black": lambda: paint("#1d1d1d", 910),
}
for _c, (_b, _c1, _c2) in ARMOUR.items():
    _s = zlib.crc32(("armour" + _c).encode()) & 0xFFFF
    MATERIALS["armour_" + _c] = (lambda b=_b, c1=_c1, c2=_c2, sd=_s: camo(b, c1, c2, sd))
    MATERIALS["armour_plain_" + _c] = (lambda b=_b, sd=_s: paint(b, sd + 1, seam=True))
    MATERIALS["road_wheel_" + _c] = (lambda b=_b: road_wheel(b))
    MATERIALS["deck_vents_" + _c] = (lambda b=_b: vents(b))
for _c, (_t, _m, _u) in WINGS.items():
    _s = zlib.crc32(("wing" + _c).encode()) & 0xFFFF
    MATERIALS["plane_top_" + _c] = (lambda b=_t, m=_m, sd=_s: camo(b, m, None, sd))
    MATERIALS["plane_under_" + _c] = (lambda b=_u, sd=_s: paint(b, sd + 1))


def build():
    os.makedirs(OUT, exist_ok=True)
    for name, fn in MATERIALS.items():
        fn().save(os.path.join(OUT, name + ".png"))
    print(f"{len(MATERIALS)} combat textures -> {os.path.normpath(OUT)}")


if __name__ == "__main__":
    build()

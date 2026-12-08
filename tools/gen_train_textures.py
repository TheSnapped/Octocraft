"""Textures for the trains and track (assets/octocraft/textures/train/<material>.png).

16 px per block like vanilla; textures repeat across faces (UVs are in blocks). Disc materials (wheels) are
one image per wheel face. Colours follow 1940s Deutsche Reichsbahn practice: black locomotives with red
frames and wheels, red-brown goods wagons, bottle-green coaches.

    python tools/gen_train_textures.py
"""
import math
import zlib
import os
import random

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "textures", "train")

TAU = 2 * math.pi


def hexc(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def vary(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c)


def noise(base, seed, amount=0.08, size=16):
    r = random.Random(seed)
    im = Image.new("RGBA", (size, size))
    for y in range(size):
        for x in range(size):
            im.putpixel((x, y), vary(base, 1 - amount + r.random() * amount * 2) + (255,))
    return im


def paint(base, seed, seam=None):
    """Painted steel: faint noise, optional rivet seam rows."""
    im = noise(hexc(base), seed, 0.05)
    if seam:
        for x in range(16):
            im.putpixel((x, 0), vary(hexc(base), 0.8) + (255,))
        for x in range(1, 16, 3):
            im.putpixel((x, 1), vary(hexc(base), 1.25) + (255,))
    return im


def boards(base, seed, vertical=True, width=4):
    """Timber boards: a dark seam every `width` px, each board a slightly different shade."""
    r = random.Random(seed)
    c = hexc(base)
    im = Image.new("RGBA", (16, 16))
    shades = [0.9 + r.random() * 0.2 for _ in range(8)]
    for y in range(16):
        for x in range(16):
            a = x if vertical else y
            f = shades[a // width] * (0.96 + r.random() * 0.08)
            if a % width == width - 1:
                f *= 0.68
            im.putpixel((x, y), vary(c, f) + (255,))
    return im


def door(base, seed):
    """Sliding door boards with a darker Z brace."""
    im = boards(base, seed)
    c = vary(hexc(base), 0.6) + (255,)
    for i in range(16):
        im.putpixel((i, 15 - i), c)
        if i < 15:
            im.putpixel((i + 1, 15 - i), c)
    for x in range(16):
        im.putpixel((x, 0), c)
        im.putpixel((x, 15), c)
    return im


def ribbed(base, seed, every=4):
    """Steel wagon side with vertical stakes."""
    im = paint(base, seed)
    for y in range(16):
        for x in range(0, 16, every):
            im.putpixel((x, y), vary(hexc(base), 0.7) + (255,))
            im.putpixel((x + 1, y), vary(hexc(base), 1.15) + (255,))
    return im


def lumps(base, seed, hi, lo):
    r = random.Random(seed)
    im = noise(hexc(base), seed, 0.1)
    for _ in range(22):
        x, y = r.randrange(16), r.randrange(16)
        im.putpixel((x, y), hexc(hi) + (255,))
        im.putpixel(((x + 1) % 16, (y + 1) % 16), hexc(lo) + (255,))
    return im


def glass(seed):
    im = noise(hexc("#2c3a46"), seed, 0.06)
    for i in range(5, 11):
        im.putpixel((i, 15 - i), hexc("#7d93a3") + (255,))
        im.putpixel((i + 1, 15 - i), hexc("#5c7080") + (255,))
    for x in range(16):
        for y in (0, 15):
            im.putpixel((x, y), hexc("#1a1a1a") + (255,))
    for y in range(16):
        for x in (0, 15):
            im.putpixel((x, y), hexc("#1a1a1a") + (255,))
    return im


def wheel(spokes, rim="#1d1d1d", body="#8a1c1a", size=32, boss=True):
    """A spoked wheel face: steel tyre, red centre with spokes, hub (and crank boss on drivers)."""
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    c = (size - 1) / 2
    R = size / 2
    for y in range(size):
        for x in range(size):
            dx, dy = x - c, y - c
            d = math.hypot(dx, dy)
            if d > R:
                im.putpixel((x, y), hexc(rim) + (255,))
                continue
            if d > R * 0.82:
                col = vary(hexc(rim), 1.0 + (0.25 if d > R * 0.95 else 0))
            elif d < R * 0.22:
                col = vary(hexc(body), 0.85)
            else:
                ang = math.atan2(dy, dx) % (2 * math.pi / spokes)
                spoke = abs(ang - math.pi / spokes) < 0.22 * (R / max(d, 1)) + 0.12
                col = hexc(body) if spoke or d > R * 0.74 else vary(hexc(body), 0.35)
            im.putpixel((x, y), col + (255,))
    if boss:
        for y in range(size):
            for x in range(size):
                if math.hypot(x - c - size * 0.18, y - c) < size * 0.1:
                    im.putpixel((x, y), hexc("#5a1210") + (255,))
    return im


def star_door():
    """Smokebox door with a red five-pointed star (Soviet locomotives)."""
    im = disc("#2e2f31", 13, rim="#1a1a1a")
    pts = []
    for k in range(10):
        r = 10.5 if k % 2 == 0 else 4.3
        a = -math.pi / 2 + k * math.pi / 5
        pts.append((15.5 + r * math.cos(a), 15.5 + r * math.sin(a)))
    from PIL import ImageDraw
    ImageDraw.Draw(im).polygon(pts, fill=hexc("#c0201c") + (255,))
    return im


def slats(base, seed):
    """Cowcatcher bars: horizontal slats with dark gaps."""
    im = noise(hexc(base), seed, 0.06)
    for y in range(16):
        if y % 4 == 3:
            for x in range(16):
                im.putpixel((x, y), (20, 16, 14, 255))
    return im


def bark(seed):
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            f = 0.8 + r.random() * 0.3 - (0.25 if x % 5 == 0 else 0)
            im.putpixel((x, y), vary(hexc("#5a4330"), f) + (255,))
    return im


def log_end(seed):
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    for y in range(32):
        for x in range(32):
            d = math.hypot(x - 15.5, y - 15.5)
            col = hexc("#5a4330") if d > 13 else vary(hexc("#b89464"), 0.85 + 0.15 * math.cos(d * 1.4))
            im.putpixel((x, y), col + (255,))
    return im


def disc(base, seed, rim=None):
    """A plain disc face (smokebox door, buffer heads, tank ends)."""
    im = noise(hexc(base), seed, 0.05, 32)
    if rim:
        for y in range(32):
            for x in range(32):
                if math.hypot(x - 15.5, y - 15.5) > 13.5:
                    im.putpixel((x, y), hexc(rim) + (255,))
    return im


def sleeper(seed):
    r = random.Random(seed)
    im = boards("#3b2a1c", seed, vertical=False, width=16)
    for _ in range(10):
        x, y = r.randrange(16), r.randrange(16)
        im.putpixel((x, y), hexc("#2a1e14") + (255,))
    return im


def ballast(seed):
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    pal = ["#6b665e", "#7c776d", "#5a554e", "#8a857a", "#4e4a44", "#6e5f50"]
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), hexc(r.choice(pal)) + (255,))
    return im


def figure(part):
    """Scale figure: a 1.8 m soldier in field grey (only for samples and the track preview)."""
    c = {"skin": "#c8a07a", "uniform": "#5b6150", "boots": "#2a2420", "helmet": "#4d5245"}[part]
    return noise(hexc(c), zlib.crc32(part.encode()) & 0xFFFF, 0.06)


def spoked(spokes, wood="#66685a", iron="#2b2b2b", size=32):
    """A wooden spoked cart wheel face, see-through between the spokes: iron tyre, felloe, spokes, hub."""
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    c = (size - 1) / 2
    R = size / 2
    for y in range(size):
        for x in range(size):
            dx, dy = x - c, y - c
            d = math.hypot(dx, dy)
            if d > R:
                continue
            if d > R * 0.9:
                col = hexc(iron)
            elif d > R * 0.74:
                col = vary(hexc(wood), 0.95)
            elif d < R * 0.2:
                col = vary(hexc(wood), 0.8) if d > R * 0.1 else hexc(iron)
            else:
                a = (math.atan2(dy, dx) % (TAU / spokes)) - TAU / spokes / 2
                if abs(a) * d > 1.1:
                    continue
                col = vary(hexc(wood), 1.05)
            im.putpixel((x, y), col + (255,))
    return im


def truck_wheel(body, size=32):
    """A pressed-steel truck wheel face: black tyre ring, painted disc, hub with nuts."""
    im = Image.new("RGBA", (size, size))
    c = (size - 1) / 2
    R = size / 2
    r = random.Random(77)
    for y in range(size):
        for x in range(size):
            d = math.hypot(x - c, y - c)
            if d > R * 0.66:
                col = vary(hexc("#1c1c1c"), 0.9 + r.random() * 0.2)
            elif d > R * 0.6:
                col = vary(hexc(body), 0.7)
            elif d < R * 0.22:
                col = vary(hexc("#3a3a36"), 1.0)
            else:
                col = vary(hexc(body), 0.92 + r.random() * 0.1)
            im.putpixel((x, y), col + (255,))
    for k in range(6):
        a = TAU * k / 6
        im.putpixel((int(c + math.cos(a) * R * 0.32), int(c + math.sin(a) * R * 0.32)), hexc("#a0a098") + (255,))
    return im


def grille(base="#2a2b28", bar="#6a6c66", vertical=True):
    im = noise(hexc(base), 90, 0.05)
    for y in range(16):
        for x in range(16):
            a = x if vertical else y
            if a % 3 == 0:
                im.putpixel((x, y), vary(hexc(bar), 0.95 + (y % 4) * 0.02) + (255,))
    return im


def glass():
    im = noise(hexc("#2c3640"), 91, 0.04)
    for i in range(16):
        for w in (0, 1):
            x = (i + 3 + w) % 16
            im.putpixel((x, 15 - i), vary(hexc("#6b7d8c"), 1.0) + (255,))
    return im


def canvas(base, seed):
    im = noise(hexc(base), seed, 0.07)
    for x in range(0, 16, 5):
        for y in range(16):
            im.putpixel((x, y), vary(hexc(base), 0.85) + (255,))
    return im


def coat(base, seed):
    """horse hair: fine vertical streaks"""
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    cols = [0.9 + r.random() * 0.2 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), vary(hexc(base), cols[x] * (0.96 + r.random() * 0.08)) + (255,))
    return im


TRUCK_PAINT = {   # culture: (body paint, canvas)
    "central_european": ("#4a4f45", "#5c5f4c"),
    "eastern_european": ("#4b5a2f", "#5d6243"),
    "french": ("#55573a", "#6b6a4b"),
    "low_countries": ("#5c5a3e", "#6c6a4e"),
    "mediterranean": ("#b8a274", "#c4b48e"),
    "anglo_american": ("#4b5320", "#5f6338"),
    "east_asian": ("#6e6142", "#7a7055"),
    "nordic": ("#4f5b44", "#606a55"),
    "north_african": ("#c2ad7f", "#cdbf98"),
    "south_american": ("#556045", "#666e53"),
}
UNIFORM = {
    "central_european": "#5d6150", "eastern_european": "#6b6a45", "french": "#8a7d55", "low_countries": "#6e6748",
    "mediterranean": "#6c6b55", "anglo_american": "#5a5238", "east_asian": "#7b6a40", "nordic": "#5f6460",
    "north_african": "#b59e6e", "south_american": "#6d6b4a",
}


MATERIALS = {
    # locomotive
    "loco_black": lambda: paint("#1d1e20", 1, seam=True),
    "boiler": lambda: paint("#202123", 2),
    "smokebox": lambda: noise(hexc("#2e2f31"), 3, 0.12),
    "frame_red": lambda: paint("#7e1a18", 4),
    "steel": lambda: noise(hexc("#3d4044"), 5, 0.1),
    "bright_steel": lambda: noise(hexc("#9ea3a8"), 6, 0.08),
    "brass": lambda: noise(hexc("#a88536"), 7, 0.1),
    "glass": lambda: glass(8),
    "lamp": lambda: noise(hexc("#f2e3a6"), 9, 0.05),
    "coal": lambda: lumps("#1a1a1a", 10, "#3c3c40", "#0c0c0c"),
    "driver_wheel": lambda: wheel(16),
    "small_wheel": lambda: wheel(10, boss=False),
    "driver_wheel_black": lambda: wheel(16, rim="#c8c8c0", body="#1d1e20"),
    "small_wheel_black": lambda: wheel(10, rim="#c8c8c0", body="#1d1e20", boss=False),
    "driver_wheel_green": lambda: wheel(16, body="#2f4a2c"),
    "body_green_nl": lambda: paint("#1f3d2b", 14, seam=True),
    "body_green_fr": lambda: paint("#23392c", 15, seam=True),
    "body_green_su": lambda: paint("#2e4a2b", 16, seam=True),
    "body_green_af": lambda: paint("#203528", 17, seam=True),
    "smokebox_door_star": star_door,
    "pilot": lambda: slats("#8a1c1a", 18),
    "plough": lambda: paint("#2a2b2d", 19, seam=True),
    "log_bark": lambda: bark(36),
    "log_end": lambda: log_end(37),
    "wagon_wheel": lambda: wheel(8, body="#2a2a2a", boss=False),
    "smokebox_door": lambda: disc("#2e2f31", 11, rim="#1a1a1a"),
    "buffer_head": lambda: disc("#9ea3a8", 12, rim="#5a5d61"),
    # wagons
    "wagon_brown": lambda: boards("#6b2f22", 20),
    "wagon_door": lambda: door("#6b2f22", 21),
    "wagon_roof": lambda: noise(hexc("#6e6d68"), 22, 0.06),
    "wagon_frame": lambda: paint("#1f1f1f", 23),
    "open_side": lambda: ribbed("#5e2a1f", 24),
    "tank_black": lambda: paint("#18191a", 25, seam=True),
    "tank_end": lambda: disc("#18191a", 26, rim="#0f0f0f"),
    "deck": lambda: boards("#7a6448", 27, vertical=False),
    "tarp": lambda: noise(hexc("#4d5335"), 28, 0.1),
    "coach_green": lambda: paint("#2d4630", 29, seam=True),
    "coach_roof": lambda: noise(hexc("#58595a"), 30, 0.06),
    "load_coal": lambda: lumps("#151515", 31, "#38383c", "#050505"),
    "load_ore": lambda: lumps("#6a3a26", 32, "#8c5236", "#3e2216"),
    "load_stone": lambda: lumps("#7d7b76", 33, "#a09d96", "#5a5853"),
    "load_sand": lambda: lumps("#d8c58e", 34, "#e8d8a6", "#b8a470"),
    "crate": lambda: boards("#9a7a4a", 35, vertical=False),
    # track
    "sleeper": lambda: sleeper(40),
    "rail": lambda: noise(hexc("#5b4636"), 41, 0.1),
    "rail_top": lambda: noise(hexc("#b4b8bc"), 42, 0.06),
    "ballast": lambda: ballast(43),
    # scale figure
    "fig_skin": lambda: figure("skin"),
    "fig_uniform": lambda: figure("uniform"),
    "fig_boots": lambda: figure("boots"),
    "fig_helmet": lambda: figure("helmet"),
}

# road vehicles (tools/road_vehicles.py)
MATERIALS.update({
    "tyre": lambda: noise(hexc("#1e1e1e"), 80, 0.08),
    "grille": lambda: grille(),
    "grille_h": lambda: grille(vertical=False),
    "chrome": lambda: noise(hexc("#b9bcbc"), 81, 0.05),
    "glass": glass,
    "lamp": lambda: disc("#d8d6c0", 82, rim="#3a3a36"),
    "chassis": lambda: noise(hexc("#222320"), 83, 0.08),
    "bed_wood": lambda: boards("#6f6650", 84, vertical=False),
    "sacks": lambda: canvas("#a08f6a", 85),
    "wagon_wood": lambda: boards("#66685a", 86, vertical=False),
    "iron": lambda: noise(hexc("#2b2b2b"), 87, 0.08),
    "spoke_wheel_big": lambda: spoked(14),
    "spoke_wheel_small": lambda: spoked(12),
    "horse_bay": lambda: coat("#6b3e22", 88),
    "horse_dark": lambda: coat("#3e2a1c", 89),
    "mane": lambda: coat("#1d1510", 92),
    "hoof": lambda: noise(hexc("#2a2522"), 93, 0.06),
    "harness": lambda: noise(hexc("#3b2a1a"), 94, 0.08),
    "collar": lambda: noise(hexc("#2a1d12"), 95, 0.06),
    "road_dirt": lambda: noise(hexc("#8a7556"), 96, 0.12),
    "grass": lambda: noise(hexc("#6f8f45"), 97, 0.14),
    "smoke": lambda: noise(hexc("#7c7c7c"), 98, 0.1),
    "smoke_dark": lambda: noise(hexc("#4a4a4a"), 99, 0.1),
    "depot_wall": lambda: boards("#8b6b48", 100),
    "depot_roof": lambda: noise(hexc("#5a3b2e"), 101, 0.08),
})
for _c, (_p, _cv) in TRUCK_PAINT.items():
    MATERIALS["truck_" + _c] = (lambda p=_p, c=_c: paint(p, zlib.crc32(c.encode()) & 0xFFFF))
    MATERIALS["canvas_" + _c] = (lambda p=_cv, c=_c: canvas(p, zlib.crc32((c + "c").encode()) & 0xFFFF))
    MATERIALS["truck_wheel_" + _c] = (lambda p=_p: truck_wheel(p))
    MATERIALS["uni_" + _c] = (lambda p=UNIFORM[_c], c=_c: noise(hexc(p), zlib.crc32((c + "u").encode()) & 0xFFFF, 0.06))

# ships (tools/ships.py): culture -> (hull, house, funnel, funnel band); wartime grey where the navies painted
# their merchantmen, company colours where they mostly stayed
SHIP_PAINT = {
    "anglo_american": ("#6b7176", "#7a8085", "#6b7176", "#1b1b1b"),
    "north_african": ("#6e7479", "#7c8287", "#1b1b1b", "#1b1b1b"),
    "central_european": ("#1f2022", "#d8d2c2", "#b5893a", "#1b1b1b"),
    "east_asian": ("#5a6064", "#6c7276", "#1b1b1b", "#a5241f"),
    "eastern_european": ("#1f2022", "#d8d2c2", "#1b1b1b", "#a5241f"),
    "french": ("#1f2022", "#d8d2c2", "#a5241f", "#1b1b1b"),
    "low_countries": ("#20262a", "#d8d2c2", "#1b1b1b", "#e0dcd0"),
    "mediterranean": ("#767876", "#d6d0c2", "#d0c8b8", "#1b1b1b"),
    "nordic": ("#5d6266", "#d8d2c2", "#1b1b1b", "#24467a"),
    "south_american": ("#1f2022", "#d8d2c2", "#b8955a", "#1b1b1b"),
}


def plating(base, seed):
    """hull plating: strakes with butt seams and rivet lines"""
    im = noise(hexc(base), seed, 0.05)
    c = hexc(base)
    for x in range(16):
        im.putpixel((x, 7), vary(c, 0.82) + (255,))
        im.putpixel((x, 15), vary(c, 0.82) + (255,))
    for y in range(16):
        im.putpixel((5, y), vary(c, 0.88) + (255,))
    return im


def portholes():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for cx in (4, 12):
        for y in range(16):
            for x in range(16):
                d = math.hypot(x + 0.5 - cx, y + 0.5 - 8)
                if d < 2.2:
                    im.putpixel((x, y), (28, 34, 40, 255))
                elif d < 3.0:
                    im.putpixel((x, y), (150, 130, 80, 255))
    return im


def wheelhouse_windows():
    im = Image.new("RGBA", (16, 16), (60, 60, 58, 255))
    for y in range(2, 14):
        for x in range(16):
            if x % 8 not in (0, 7):
                g = 40 + (x * 3 + y * 5) % 22
                im.putpixel((x, y), (g, g + 8, g + 16, 255))
    return im


def tarp(seed):
    im = noise(hexc("#3f4636"), seed, 0.1)
    for x in range(16):
        im.putpixel((x, 0), (34, 30, 24, 255))         # battens across the hatch
    return im


def sea(seed):
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            w = 0.5 + 0.5 * math.sin((x + y * 0.4) * TAU / 16 * 2 + r.random() * 0.6)
            im.putpixel((x, y), (int(28 + 18 * w), int(62 + 22 * w), int(86 + 26 * w), 255))
    return im


MATERIALS.update({
    "ship_bottom": lambda: plating("#7a2a22", 120),
    "boot_top": lambda: plating("#1a1a1a", 121),
    "ship_deck": lambda: boards("#8a7656", 122, vertical=False),
    "ship_bulwark": lambda: paint("#9c9a92", 123),
    "hatch_tarp": lambda: tarp(124),
    "portholes": portholes,
    "ship_windows": wheelhouse_windows,
    "lifeboat": lambda: paint("#e8e4d8", 125),
    "lifeboat_cover": lambda: canvas("#b9b29a", 126),
    "mast": lambda: paint("#b49a6a", 127),
    "rigging": lambda: noise(hexc("#2a2a2a"), 128, 0.05),
    "propeller": lambda: noise(hexc("#9a7a3a"), 129, 0.1),
    "anchor": lambda: noise(hexc("#1a1a1a"), 130, 0.08),
    "funnel_top": lambda: noise(hexc("#151515"), 131, 0.06),
    "sea": lambda: sea(132),
    "foam": lambda: noise(hexc("#e4ecef"), 133, 0.08),
})
for _c, (_h, _ho, _f, _b) in SHIP_PAINT.items():
    _s = zlib.crc32(("ship" + _c).encode()) & 0xFFFF
    MATERIALS["hull_" + _c] = (lambda p=_h, sd=_s: plating(p, sd))
    MATERIALS["ship_house_" + _c] = (lambda p=_ho, sd=_s: paint(p, sd + 1))
    MATERIALS["funnel_" + _c] = (lambda p=_f, sd=_s: paint(p, sd + 2))
    MATERIALS["funnel_band_" + _c] = (lambda p=_b, sd=_s: paint(p, sd + 3))

# materials whose UVs cover a whole disc face instead of tiling per block
DISC = {"driver_wheel", "small_wheel", "wagon_wheel", "smokebox_door", "buffer_head", "tank_end", "driver_wheel_black",
        "small_wheel_black", "driver_wheel_green", "smokebox_door_star", "log_end", "lamp", "spoke_wheel_big",
        "spoke_wheel_small"} | {"truck_wheel_" + c for c in TRUCK_PAINT} \
    | {"road_wheel_" + c for c in TRUCK_PAINT} | {"sprocket", "radial_face"}     # combat vehicles (gen_combat_textures.py)


def build():
    os.makedirs(OUT, exist_ok=True)
    for name, fn in MATERIALS.items():
        fn().save(os.path.join(OUT, name + ".png"))
    print(f"{len(MATERIALS)} train textures -> {os.path.normpath(OUT)}")


if __name__ == "__main__":
    build()

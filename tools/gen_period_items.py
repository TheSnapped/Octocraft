"""16x16 icons for the 1830s goods (same pixel style as gen_item_textures.py: outlined, lit from the top left).

    python tools/gen_period_items.py
"""
import os
import random

from gen_textures import png
from gen_item_textures import OUT, blank, outline, lit, sack, ingot, lumps, barrel

DARK = (30, 26, 24, 255)


def put(px, x, y, c):
    if 0 <= x < 16 and 0 <= y < 16:
        px[y][x] = c if len(c) == 4 else c + (255,)


def disc(px, cx, cy, r, base, k=0.35, jitter=None, seed=1):
    rnd = random.Random(seed)
    for y in range(16):
        for x in range(16):
            if (x - cx) ** 2 + (y - cy) ** 2 <= r * r:
                c = base
                if jitter:
                    v = rnd.uniform(1 - jitter, 1 + jitter)
                    c = tuple(min(255, int(a * v)) for a in base)
                px[y][x] = lit(c, x, y, k)


def cotton():
    px = blank()
    for (x, y) in ((7, 13), (8, 13), (7, 12), (8, 12), (6, 11), (9, 11)):      # the brown bur
        put(px, x, y, (112, 76, 44))
    for (cx, cy, r) in ((5.5, 7.5, 3.2), (10.5, 7.5, 3.2), (8, 5, 3.4), (8, 9.5, 3)):
        disc(px, cx, cy, r, (244, 242, 234), 0.2, 0.04, int(cx * 10))
    for (x, y) in ((8, 8), (6, 6), (10, 6)):
        put(px, x, y, (214, 210, 200))
    return outline(px)


def leaf(base, vein, seed):
    px = blank()
    for y in range(1, 15):
        t = (y - 1) / 13
        w = int(round(5.2 * (1 - abs(t - 0.45) * 1.7)))
        cx = 8 + (y - 8) // 5
        for x in range(cx - max(w, 0), cx + max(w, 0) + 1):
            px[y][x] = lit(base, x, y, 0.3)
    for y in range(2, 15):
        put(px, 8 + (y - 8) // 5, y, vein)
    for y in (5, 8, 11):
        for k in range(1, 4):
            put(px, 8 + (y - 8) // 5 - k, y - k // 2, vein)
            put(px, 8 + (y - 8) // 5 + k, y - k // 2, vein)
    return outline(px)


def opium():
    px = blank()
    disc(px, 7.5, 8.5, 5.4, (92, 52, 30), 0.4, 0.06, 3)                      # a cake of opium in its poppy-leaf wrap
    for (x, y) in ((4, 6), (5, 5), (10, 5), (11, 7), (3, 9)):
        put(px, x, y, (128, 120, 60))
    for x in range(5, 11):
        put(px, x, 4, (150, 138, 70))
    put(px, 7, 3, (196, 60, 90)), put(px, 8, 3, (196, 60, 90)), put(px, 8, 2, (90, 120, 50))
    return outline(px)


def beans(base, hi, seed):
    px = blank()                                            # separate roasted beans, each with its seam
    for (cx, cy) in ((4, 11), (8, 12), (12, 11), (6, 7), (10, 7), (8, 3)):
        for dy in (-2, -1, 0, 1, 2):
            for dx in (-1, 0, 1):
                if abs(dy) == 2 and dx != 0:
                    continue
                put(px, cx + dx, cy + dy, lit(base, cx + dx, cy + dy, 0.35))
        for dy in (-1, 0, 1):
            put(px, cx, cy + dy, hi)
    return outline(px)


def tea():
    px = blank()                                            # a tea chest with a red Canton label
    wood = (150, 104, 60)
    for y in range(4, 15):
        for x in range(2, 14):
            px[y][x] = lit(wood, x, y, 0.3)
    for x in range(2, 14):
        px[4][x] = (186, 140, 90, 255)
    for y in range(7, 12):
        for x in range(5, 11):
            px[y][x] = (178, 40, 34, 255)
    for (x, y) in ((7, 8), (8, 8), (7, 10), (8, 9), (6, 9), (9, 10)):
        put(px, x, y, (230, 190, 70))
    for y in range(4, 15):
        put(px, 2, y, (110, 74, 40)), put(px, 13, y, (110, 74, 40))
    return outline(px)


def spices():
    px = sack((196, 170, 120), (200, 80, 40, 255))
    for (x, y, c) in ((6, 3, (200, 90, 40)), (7, 2, (170, 60, 30)), (8, 3, (210, 120, 40)), (9, 2, (120, 70, 40))):
        put(px, x, y, c)                                    # pepper, clove, nutmeg heaped at the mouth
    return outline([[c if c != DARK else (0, 0, 0, 0) for c in row] for row in px])


def indigo():
    px = blank()                                            # cakes of indigo dye
    for (x0, y0) in ((2, 7), (8, 8), (5, 3)):
        for y in range(y0, y0 + 5):
            for x in range(x0, x0 + 6):
                px[y][x] = lit((46, 58, 140), x, y, 0.45)
        for x in range(x0, x0 + 6):
            put(px, x, y0, (92, 110, 196))
    return outline(px)


def raw_silk():
    px = blank()                                            # a twisted skein of raw silk
    for y in range(3, 14):
        for x in range(4, 12):
            if abs(x - 8 - (y - 8) * 0.25) < 3.2:
                v = (236, 222, 176) if (x + y) % 3 else (214, 196, 140)
                px[y][x] = lit(v, x, y, 0.25)
    for x in range(5, 11):
        put(px, x, 8, (190, 160, 90))
    return outline(px)


def rice():
    px = sack((214, 200, 160), (240, 236, 220, 255))
    for (x, y) in ((6, 2), (7, 2), (8, 2), (9, 2), (7, 1), (8, 1)):
        put(px, x, y, (246, 242, 226))
    return outline([[c if c != DARK else (0, 0, 0, 0) for c in row] for row in px])


def maize():
    px = blank()
    for y in range(2, 13):                                  # the cob
        for x in range(6, 11):
            if not (y in (2, 12) and x in (6, 10)):
                px[y][x] = lit((236, 190, 40) if (x + y) % 2 else (214, 160, 30), x, y, 0.3)
    for y in range(8, 15):                                  # husk leaves
        put(px, 5 - (y - 8) // 3, y, (110, 150, 60)), put(px, 11 + (y - 8) // 3, y, (96, 134, 52))
        put(px, 6, y, (130, 170, 70)) if y > 10 else None
        put(px, 10, y, (120, 160, 64)) if y > 10 else None
    for y in range(12, 15):
        for x in range(7, 10):
            put(px, x, y, (140, 176, 76))
    return outline(px)


def flax():
    px = blank()                                            # a sheaf of flax with its blue flowers
    for x in range(4, 12):
        for y in range(4, 15):
            if (x + y) % 2 == 0 or y > 8:
                px[y][x] = lit((196, 170, 110), x, y, 0.25)
    for x in range(4, 12):
        put(px, x, 9, (130, 96, 50))
    for (x, y) in ((4, 3), (6, 2), (8, 3), (10, 2), (11, 4), (5, 4), (9, 1)):
        put(px, x, y, (96, 130, 220))
    return outline(px)


def bottle(glass, fill, seal):
    px = blank()
    for y in range(6, 15):
        for x in range(5, 11):
            px[y][x] = lit(glass, x, y, 0.35)
    for y in range(2, 6):
        for x in range(7, 9):
            px[y][x] = lit(glass, x, y, 0.35)
    for y in range(9, 13):
        for x in range(5, 11):
            px[y][x] = fill + (255,)
    put(px, 7, 1, seal), put(px, 8, 1, seal)
    put(px, 6, 7, (230, 230, 220))
    return outline(px)


def cloth():
    px = blank()                                            # a bolt of cloth
    for y in range(5, 13):
        for x in range(1, 15):
            px[y][x] = lit((214, 200, 170) if (y % 2) else (196, 182, 150), x, y, 0.25)
    for y in range(5, 13):
        put(px, 12, y, (160, 140, 110)), put(px, 13, y, (180, 160, 128))
    for x in range(1, 15):
        put(px, x, 4, (230, 218, 190))
    return outline(px)


ICONS = {
    'cotton': cotton,
    'tobacco': lambda: leaf((168, 120, 52), (120, 82, 34, 255), 1),
    'opium': opium,
    'coffee': lambda: beans((98, 60, 34), (60, 36, 20, 255), 2),
    'tea': tea,
    'spices': spices,
    'indigo': indigo,
    'raw_silk': raw_silk,
    'rice': rice,
    'maize': maize,
    'flax': flax,
    'wine': lambda: bottle((40, 70, 40), (120, 20, 50), (150, 40, 40)),
    'rum': lambda: bottle((120, 84, 40), (170, 100, 30), (90, 60, 30)),
    'cloth': cloth,
}

# ---------------------------------------------------------------- raw materials and manufactured goods
def unout(px):
    return [[c if c != DARK else (0, 0, 0, 0) for c in row] for row in px]


def sack2(base, mark):
    return outline(unout(sack(base, mark)))


def sheaf(stalk, ear, seed=1):
    px = blank()                                            # a tied sheaf of grain
    for y in range(3, 15):
        spread = 1 + (abs(y - 9) if y < 9 else (y - 9)) // 2 + (2 if y < 7 else 0)
        for x in range(8 - spread, 8 + spread + 1):
            if (x + y) % 2 == 0 or y >= 7:
                px[y][x] = lit(stalk, x, y, 0.25)
    for x in range(4, 13):
        for y in range(1, 6):
            if (x * 3 + y + seed) % 4 == 0:
                put(px, x, y, lit(ear, x, y, 0.2))
    for x in range(6, 11):
        put(px, x, 9, (120, 80, 40))
    return outline(px)


def cones(base, seed=1):
    px = blank()                                            # hop cones on a bine
    for (cx, cy) in ((5, 6), (10, 5), (8, 10), (4, 11), (11, 11)):
        for dy in range(-2, 3):
            for dx in range(-1, 2):
                if abs(dx) + abs(dy) < 3:
                    put(px, cx + dx, cy + dy, lit(base, cx + dx, cy + dy, 0.35) if (dx + dy) % 2 else lit(tuple(int(c * 0.8) for c in base), cx, cy, 0.3))
    for y in range(1, 6):
        put(px, 8, y, (90, 110, 50))
    return outline(px)


def bundle(base, tie, seed=1):
    px = blank()                                            # a bundle of fibre or roots, tied
    for y in range(2, 15):
        for x in range(4 + (y % 3 == 0), 12 - (y % 4 == 0)):
            if (x + seed) % 2 or y in (2, 14):
                px[y][x] = lit(base, x, y, 0.3)
            else:
                px[y][x] = lit(tuple(int(c * 0.82) for c in base), x, y, 0.3)
    for x in range(4, 12):
        put(px, x, 6, tie), put(px, x, 11, tie)
    return outline(px)


def coil():
    px = blank()                                            # a coil of rope
    for y in range(16):
        for x in range(16):
            r = ((x - 7.5) ** 2 + (y - 8.5) ** 2) ** 0.5
            if 2 < r < 6.6:
                px[y][x] = lit((196, 160, 100) if int(r * 1.5) % 2 else (160, 124, 70), x, y, 0.3)
    return outline(px)


def logs(bark, wood):
    px = blank()                                            # squared timber, end grain showing
    for (y0, x0) in ((9, 1), (4, 3)):
        for y in range(y0, y0 + 5):
            for x in range(x0, x0 + 11):
                px[y][x] = lit(bark, x, y, 0.3)
        for y in range(y0, y0 + 5):
            for x in range(x0 + 11, x0 + 13):
                put(px, x, y, wood)
    return outline(px)


def tusk():
    px = blank()
    for i in range(13):
        x, y = 2 + i, 13 - int(i * 0.55 + (i * i) * 0.03)
        for w in range(0, max(1, 3 - i // 5)):
            put(px, x, y - w, lit((238, 230, 206), x, y, 0.25))
    return outline(px)


def pelt():
    px = blank()                                            # a stretched beaver pelt
    disc(px, 8, 8.5, 6, (122, 84, 52), 0.35, 0.08, 5)
    for (x, y) in ((2, 8), (14, 8), (8, 2), (8, 15)):
        put(px, x, y, (100, 68, 40))
    for x in range(6, 11):
        put(px, x, 8, (150, 110, 74))
    return outline(px)


def goblet():
    px = blank()
    glass = (190, 220, 230)
    for y in range(2, 8):
        for x in range(4 + (y - 2) // 3, 12 - (y - 2) // 3):
            px[y][x] = lit(glass, x, y, 0.3)
    for y in range(8, 13):
        put(px, 8, y, glass), put(px, 7, y, glass)
    for x in range(4, 12):
        put(px, x, 13, glass)
    put(px, 5, 3, (250, 250, 250))
    return outline(px)


def mug(drink, froth):
    px = blank()                                            # a pewter tankard of beer
    for y in range(4, 15):
        for x in range(3, 11):
            px[y][x] = lit((150, 150, 156), x, y, 0.3)
    for x in range(3, 11):
        put(px, x, 3, froth), put(px, x, 4, froth)
    for y in range(6, 12):
        put(px, 12, y, (120, 120, 126))
    put(px, 11, 6, (120, 120, 126)), put(px, 11, 11, (120, 120, 126))
    for y in range(7, 13):
        put(px, 4, y, drink)
    return outline(px)


def engine():
    px = blank()                                            # a beam engine: cylinder, beam and flywheel
    for y in range(6, 15):
        for x in range(2, 6):
            px[y][x] = lit((80, 80, 90), x, y, 0.3)
    for x in range(2, 14):
        put(px, x, 4, (110, 70, 40)), put(px, x, 5, (130, 86, 50))
    for y in range(16):
        for x in range(16):
            r = ((x - 10.5) ** 2 + (y - 10.5) ** 2) ** 0.5
            if 2.6 < r < 4.2 or r < 1.2:
                put(px, x, y, lit((60, 60, 66), x, y, 0.3))
    for x in range(7, 9):
        put(px, x, 6, (200, 170, 60))
    return outline(px)


def rails():
    px = blank()
    for y in range(3, 14, 3):                              # sleepers
        for x in range(2, 14):
            put(px, x, y, (110, 74, 42))
    for y in range(1, 15):
        for x in (4, 5, 10, 11):
            put(px, x, y, lit((120, 124, 132), x, y, 0.3))
    return outline(px)


def bars(base):
    px = blank()                                            # cakes of soap or a chocolate bar
    for (x0, y0) in ((2, 8), (8, 4)):
        for y in range(y0, y0 + 6):
            for x in range(x0, x0 + 6):
                px[y][x] = lit(base, x, y, 0.35)
        for x in range(x0, x0 + 6):
            put(px, x, y0, lit(tuple(min(255, int(c * 1.2)) for c in base), x, y0, 0.2))
    return outline(px)


def choc():
    px = blank()
    for y in range(3, 14):
        for x in range(3, 13):
            px[y][x] = lit((92, 54, 32), x, y, 0.3)
    for y in (6, 10):
        for x in range(3, 13):
            put(px, x, y, (64, 36, 20))
    for y in range(3, 14):
        put(px, 8, y, (64, 36, 20))
    for y in range(9, 14):                                  # the paper wrapper
        for x in range(3, 13):
            put(px, x, y, (200, 40, 40) if y != 9 else (230, 200, 80))
    return outline(px)


def cigars():
    px = blank()
    for i, y0 in enumerate((4, 7, 10)):
        for k in range(11):
            x, y = 2 + k, y0 + k // 4
            put(px, x, y, lit((120, 76, 40), x, y, 0.3)), put(px, x, y + 1, lit((100, 62, 32), x, y, 0.3))
        put(px, 8, y0 + 1, (200, 160, 60)), put(px, 8, y0 + 2, (200, 160, 60))
    return outline(px)


def musket():
    px = blank()
    for i in range(14):                                     # barrel along the diagonal, stock at the bottom left
        x, y = 1 + i, 14 - i
        put(px, x, y, lit((90, 92, 100), x, y, 0.3) if i > 4 else lit((120, 76, 40), x, y, 0.3))
        if i <= 5:
            put(px, x, y + 1, lit((104, 64, 34), x, y, 0.3))
        if i <= 2:
            put(px, x, y + 2, lit((104, 64, 34), x, y, 0.3))
    put(px, 7, 9, (180, 150, 70)), put(px, 6, 10, (60, 60, 66))   # brass furniture, the lock
    return outline(px)


def cannon():
    px = blank()
    for i in range(12):                                     # barrel
        x = 2 + i
        for y in range(5 + i // 6, 10 - i // 6):
            put(px, x, y, lit((70, 72, 78), x, y, 0.35))
    for y in range(16):                                     # carriage wheel
        for x in range(16):
            r = ((x - 6) ** 2 + (y - 11) ** 2) ** 0.5
            if 2.2 < r < 3.8 or r < 0.9:
                put(px, x, y, lit((120, 80, 44), x, y, 0.3))
    return outline(px)


def vase():
    px = blank()                                            # blue and white porcelain
    for y in range(2, 15):
        w = [2, 2, 3, 4, 5, 5, 5, 5, 4, 4, 3, 3, 3][y - 2]
        for x in range(8 - w, 8 + w):
            px[y][x] = lit((240, 240, 236), x, y, 0.25)
    for (x, y) in ((6, 7), (7, 8), (9, 7), (8, 9), (10, 9), (5, 9), (8, 6)):
        put(px, x, y, (40, 70, 170))
    for x in range(4, 12):
        put(px, x, 11, (40, 70, 170))
    return outline(px)


def strips(base):
    px = blank()                                            # strips of dried meat
    for i, x0 in enumerate((3, 7, 11)):
        for y in range(2 + i, 14):
            put(px, x0 + (y % 3 == 0), y, lit(base, x0, y, 0.35)), put(px, x0 + 1 + (y % 3 == 0), y, lit(tuple(int(c * 0.8) for c in base), x0, y, 0.3))
    return outline(px)


def bolt(col):
    px = cloth()
    for y in range(16):
        for x in range(16):
            c = px[y][x]
            if c[3] and c != DARK and not (x in (12, 13)):
                px[y][x] = lit(col if (y % 2) else tuple(int(v * 0.86) for v in col), x, y, 0.25)
    return px


ICONS.update({
    'raw_silver': lambda: lumps((150, 150, 156), 21, spots=(236, 238, 244, 255)),
    'silver_ingot': lambda: ingot((186, 190, 198), (244, 246, 252, 255)),
    'raw_tin': lambda: lumps((70, 66, 62), 22, spots=(190, 180, 160, 255)),
    'tin_ingot': lambda: ingot((176, 176, 170), (226, 226, 220, 255)),
    'raw_lead': lambda: lumps((90, 94, 108), 23, spots=(150, 156, 172, 255)),
    'lead_ingot': lambda: ingot((86, 90, 104), (140, 146, 162, 255)),
    'zinc': lambda: ingot((150, 168, 174), (206, 220, 224, 255)),
    'bronze_ingot': lambda: ingot((176, 110, 54), (226, 164, 100, 255)),
    'brass_ingot': lambda: ingot((200, 170, 70), (244, 220, 130, 255)),
    'sulphur': lambda: lumps((220, 200, 60), 24, spots=(250, 240, 140, 255)),
    'saltpetre': lambda: sack2((226, 220, 200), (250, 250, 250, 255)),
    'salt': lambda: sack2((206, 196, 170), (244, 244, 244, 255)),
    'kaolin': lambda: lumps((232, 226, 214), 25, spots=(250, 250, 246, 255)),
    'porcelain': vase,
    'oats': lambda: sheaf((200, 186, 120), (226, 214, 160)),
    'barley': lambda: sheaf((206, 170, 80), (236, 200, 100), 2),
    'hops': lambda: cones((134, 176, 70)),
    'rye': lambda: sheaf((170, 156, 110), (130, 120, 90), 3),
    'olive_oil': lambda: bottle((120, 140, 60), (200, 180, 60), (90, 70, 40)),
    'jerked_beef': lambda: strips((128, 52, 36)),
    'salted_provisions': lambda: barrel((150, 104, 60), (80, 80, 86, 255), (236, 236, 236, 255)),
    'jute': lambda: bundle((196, 164, 96), (120, 84, 40, 255), 1),
    'hemp': lambda: bundle((150, 160, 90), (110, 80, 40, 255), 2),
    'rope': coil,
    'palm_oil': lambda: barrel((150, 104, 60), (80, 80, 86, 255), (220, 140, 30, 255)),
    'cochineal': lambda: sack2((196, 176, 140), (176, 26, 54, 255)),
    'madder': lambda: bundle((170, 70, 50), (100, 70, 40, 255), 3),
    'logwood': lambda: logs((80, 44, 60), (150, 60, 90, 255)),
    'quinine': lambda: lumps((160, 96, 56), 26, spots=(200, 140, 90, 255)),
    'gum_arabic': lambda: lumps((214, 170, 80), 27, spots=(244, 210, 130, 255)),
    'camphor': lambda: lumps((214, 226, 208), 28, spots=(250, 252, 246, 255)),
    'naval_timber': lambda: logs((96, 70, 44), (200, 160, 100, 255)),
    'tar': lambda: barrel((40, 36, 32), (90, 86, 80, 255)),
    'furs': pelt,
    'whale_oil': lambda: barrel((150, 104, 60), (80, 80, 86, 255), (230, 214, 150, 255)),
    'guano': lambda: sack2((190, 176, 130), (226, 220, 190, 255)),
    'ivory': tusk,
    'steam_engine': engine,
    'rails': rails,
    'glassware': goblet,
    'soap': lambda: bars((228, 214, 170)),
    'beer': lambda: mug((200, 140, 40), (250, 246, 230)),
    'spirits': lambda: bottle((200, 220, 220), (226, 214, 180), (120, 80, 40)),
    'cigars': cigars,
    'chocolate': choc,
    'fine_cloth': lambda: bolt((170, 30, 40)),
    'musket': musket,
    'cannon': cannon,
})


# ---------------------------------------------------------------- dishes
def bowl(food, bits=None, seed=1):
    px = blank()
    wood = (130, 86, 48)
    for y in range(8, 14):                                  # the bowl
        for x in range(2 + (y - 8) // 2, 14 - (y - 8) // 2):
            px[y][x] = lit(wood, x, y, 0.3)
    for y in range(5, 9):                                   # what's in it, heaped
        for x in range(3 + max(0, 6 - y), 13 - max(0, 6 - y)):
            px[y][x] = lit(food, x, y, 0.3)
    if bits:
        r = random.Random(seed)
        for _ in range(6):
            put(px, r.randint(4, 11), r.randint(5, 8), bits)
    return outline(px)


def loaf(crust, crumb, slashes=True):
    px = blank()
    for y in range(5, 13):
        w = 6 - max(0, 7 - y) - max(0, y - 11)
        for x in range(8 - w, 8 + w):
            px[y][x] = lit(crust, x, y, 0.35)
    if slashes:
        for (x, y) in ((5, 6), (6, 7), (8, 6), (9, 7), (11, 6), (12, 7)):
            put(px, x, y, crumb)
    return outline(px)


def flat(col, spots, seed=1):
    px = blank()
    disc(px, 8, 8, 6.2, col, 0.25, 0.05, seed)
    r = random.Random(seed)
    for _ in range(9):
        put(px, r.randint(4, 12), r.randint(4, 12), spots)
    return outline(px)


def biscuit():
    px = blank()
    for y in range(3, 13):
        for x in range(3, 13):
            px[y][x] = lit((214, 186, 130), x, y, 0.3)
    for y in range(5, 12, 3):
        for x in range(5, 12, 3):
            put(px, x, y, (150, 116, 70))
    return outline(px)


def bun():
    px = blank()
    for (cx, cy) in ((5.5, 10), (10.5, 10), (8, 6)):
        disc(px, cx, cy, 3.4, (240, 236, 224), 0.25)
        put(px, int(cx), int(cy) - 2, (200, 190, 170))
    return outline(px)


def pie():
    px = blank()
    for y in range(6, 13):
        for x in range(2 + (y - 6) // 3, 14 - (y - 6) // 3):
            px[y][x] = lit((196, 140, 70), x, y, 0.3)
    for x in range(3, 13):
        put(px, x, 6, (226, 180, 100))
    for (x, y) in ((6, 8), (9, 8), (8, 10)):
        put(px, x, y, (120, 60, 40))
    return outline(px)


def sausages():
    px = blank()
    for (y0, x0) in ((4, 2), (8, 4), (12, 2)):
        for x in range(x0, x0 + 10):
            put(px, x, y0, lit((150, 70, 50), x, y0, 0.3)), put(px, x, y0 + 1, lit((120, 50, 36), x, y0, 0.3))
    return outline(px)


def cheese():
    px = blank()
    for y in range(4, 14):
        for x in range(2, 2 + (y - 3) + 2):
            if x < 15:
                px[y][x] = lit((232, 200, 90), x, y, 0.3)
    for (x, y) in ((4, 10), (7, 12), (9, 9), (5, 7)):
        put(px, x, y, (196, 160, 60))
    return outline(px)


def rice_ball():
    px = blank()
    for y in range(3, 14):
        w = (y - 3) * 0.6 + 1
        for x in range(int(8 - w), int(8 + w) + 1):
            if 2 <= x <= 13:
                px[y][x] = lit((244, 242, 234), x, y, 0.2)
    for y in range(10, 14):
        for x in range(5, 11):
            put(px, x, y, (40, 60, 40))
    return outline(px)


def fish(col, belly):
    px = blank()
    for x in range(2, 13):
        h = 3 - abs(x - 7) // 2
        for y in range(8 - h, 8 + h + 1):
            px[y][x] = lit(col if y < 8 else belly, x, y, 0.3)
    for (x, y) in ((13, 6), (13, 10), (14, 5), (14, 11), (13, 8)):
        put(px, x, y, col)
    put(px, 4, 7, DARK)
    return outline(px)


def pasta():
    px = bowl((236, 214, 130), (200, 50, 40, 255), 3)
    for x in range(4, 12, 2):
        for y in range(3, 6):
            put(px, x, y, (236, 214, 130))
    return outline(unout(px))


def roast_cob():
    px = maize()
    return [[(c[0] * 3 // 4, c[1] * 3 // 5, c[2] // 2, 255) if c[3] and c != DARK and c[1] > c[2] + 40 else c for c in row] for row in px]


ICONS.update({
    'hardtack': biscuit,
    'rye_bread': lambda: loaf((110, 70, 40), (150, 110, 70, 255)),
    'porridge': lambda: bowl((224, 210, 170), (180, 160, 110, 255), 2),
    'cornbread': lambda: loaf((214, 170, 60), (240, 200, 90, 255), False),
    'tortilla': lambda: flat((232, 214, 160), (170, 130, 80, 255), 4),
    'rice_bowl': lambda: bowl((244, 242, 234), (220, 218, 206, 255), 5),
    'onigiri': rice_ball,
    'baozi': bun,
    'curry': lambda: bowl((200, 130, 40), (240, 236, 226, 255), 6),
    'naan': lambda: flat((226, 196, 130), (150, 100, 50, 255), 7),
    'flatbread': lambda: flat((222, 196, 140), (190, 150, 90, 255), 8),
    'couscous': lambda: bowl((226, 196, 110), (150, 80, 50, 255), 9),
    'pasta': pasta,
    'borscht': lambda: bowl((150, 30, 50), (240, 240, 230, 255), 10),
    'pickled_herring': lambda: fish((150, 160, 170), (220, 226, 230)),
    'meat_pie': pie,
    'stew': lambda: bowl((130, 70, 40), (220, 120, 60, 255), 11),
    'sausage': sausages,
    'cheese': cheese,
    'empanada': lambda: loaf((214, 160, 80), (180, 120, 60, 255), False),
    'pemmican': lambda: bars((100, 56, 40)),
    'salt_pork': lambda: bars((226, 170, 160)),
    'roast_maize': roast_cob,
    'dried_fish': lambda: fish((150, 110, 70), (200, 170, 120)),
})



# ---- 1850-1880 ships and military equipment (replacing the 20th-century icons)

def hull_px(px, x0, x1, y0, y1, col, band=None, ports=False):
    for x in range(x0, x1 + 1):
        taper = 1 if x in (x0, x1) else 0
        for y in range(y0, y1 + 1 - taper):
            put(px, x, y, lit(col, x, y, 0.3))
        if band:
            put(px, x, y0, band)
            if ports and x % 2 == 0 and x0 < x < x1:
                put(px, x, y0, DARK)


def sails(px, xs, top, bottom, cloth=(236, 230, 210)):
    for mx in xs:
        for y in range(top, bottom + 1):
            put(px, mx, y, (92, 64, 40))
        for y in range(top + 1, bottom):
            w = 2 if (y - top) % 3 != 0 else 1
            for x in range(mx - w, mx + w + 1):
                if x != mx:
                    put(px, x, y, lit(cloth, x, y, 0.2))


def clipper():
    px = blank()
    sails(px, (4, 8, 12), 2, 10)
    for i in range(4):
        put(px, 13 + i // 2, 9 - i, (92, 64, 40))                     # the bowsprit
    hull_px(px, 2, 14, 11, 13, (36, 34, 34), band=(190, 160, 70))
    return outline(px)


def steam_clipper():
    px = blank()
    sails(px, (4, 12), 2, 10)
    for y in range(5, 11):                                            # the funnel between the masts
        for x in (7, 8):
            put(px, x, y, lit((40, 38, 38), x, y, 0.3))
    put(px, 7, 4, (130, 130, 130)), put(px, 8, 3, (160, 160, 160))   # smoke
    hull_px(px, 2, 14, 11, 13, (36, 34, 34), band=(200, 196, 186))
    return outline(px)


def man_of_war():
    px = blank()
    sails(px, (4, 8, 12), 1, 8)
    hull_px(px, 1, 14, 9, 14, (40, 34, 30))
    for x in range(2, 14):                                             # two ochre strakes, the gun ports chequered in them
        for y in (10, 12):
            put(px, x, y, DARK if x % 2 == 0 else (204, 160, 70))
    return outline(px)


def ironclad():
    px = blank()
    for y in range(4, 10):                                             # a pole mast and the funnel
        put(px, 9, y, (92, 64, 40))
    for y in range(7, 11):
        put(px, 6, y, (40, 38, 38)), put(px, 7, y, (198, 162, 100))
    for x in range(10, 14):                                            # the turret
        for y in range(9, 11):
            put(px, x, y, lit((60, 60, 64), x, y, 0.3))
    for x in range(3, 6):
        for y in range(9, 11):
            put(px, x, y, lit((60, 60, 64), x, y, 0.3))
    put(px, 14, 9, DARK), put(px, 2, 9, DARK)
    hull_px(px, 1, 15, 11, 13, (34, 34, 38))
    return outline(px)


def long_gun(wood, metal, scope=False, short=False):
    px = blank()
    n = 11 if short else 14
    for i in range(n):
        x, y = 1 + i, 14 - i
        put(px, x, y, lit(metal, x, y, 0.3) if i > 5 else lit(wood, x, y, 0.3))
        if 2 < i <= 9:                                                 # the fore-end under the barrel
            put(px, x + 1, y, lit(wood, x, y, 0.3))
        if i <= 3:
            put(px, x, y + 1, lit(wood, x, y, 0.3))
    put(px, 7, 9, (170, 150, 80))                                      # the breech lever / brass
    if scope:
        for i in range(6):
            put(px, 6 + i, 7 - i, (170, 140, 60))
    return outline(px)


def gatling():
    px = blank()
    for i in range(10):                                                # the barrel cluster
        for d in (0, 1, 2):
            x, y = 3 + i, 7 + d - i // 4
            put(px, x, y, lit((96, 98, 104) if d != 1 else (60, 62, 66), x, y, 0.3))
    for x in range(2, 6):
        for y in range(6, 10):
            put(px, x, y, lit((170, 140, 60), x, y, 0.3))               # the brass breech casing
    put(px, 1, 8, DARK), put(px, 1, 9, DARK)                          # the crank
    for y in range(16):                                                # the carriage wheel
        for x in range(16):
            r = ((x - 6) ** 2 + (y - 12) ** 2) ** 0.5
            if 2 < r < 3.5 or r < 0.9:
                put(px, x, y, lit((120, 80, 44), x, y, 0.3))
    return outline(px)


def wagon():
    px = blank()
    for x in range(2, 14):                                             # the canvas tilt over hoops
        h = 3 - abs(x - 8) // 3
        for y in range(7 - h, 9):
            put(px, x, y, lit((226, 218, 196), x, y, 0.2))
    for x in range(2, 14):
        put(px, x, 9, lit((120, 80, 44), x, 9, 0.3)), put(px, x, 10, lit((100, 66, 36), x, 10, 0.3))
    for cx in (4, 11):
        for y in range(16):
            for x in range(16):
                r = ((x - cx) ** 2 + (y - 12) ** 2) ** 0.5
                if 1.6 < r < 2.8 or r < 0.7:
                    put(px, x, y, (90, 60, 34))
    return outline(px)


def telegraph():
    px = blank()
    for x in range(3, 13):
        for y in range(10, 13):
            put(px, x, y, lit((120, 80, 44), x, y, 0.3))                # the base board
    for x in range(5, 12):
        put(px, x, 8, lit((170, 140, 60), x, 8, 0.3))                   # the brass key lever
    put(px, 11, 7, DARK), put(px, 11, 6, DARK)                          # its knob
    for x in range(1, 4):
        put(px, x, 9 - x, (60, 60, 66))                                 # the wire
    return outline(px)


def cartridges():
    px = blank()
    for x in range(3, 13):
        for y in range(7, 14):
            put(px, x, y, lit((196, 170, 120), x, y, 0.25))              # the paper packet
    for i, x in enumerate(range(4, 12, 2)):                             # rounds standing out of it
        for y in range(3, 7):
            put(px, x, y, lit((176, 140, 60) if y > 4 else (120, 120, 126), x, y, 0.3))
    for x in range(3, 13):
        put(px, x, 10, (150, 40, 34))                                   # the band
    return outline(px)


def round_shot():
    px = blank()
    for (cx, cy) in ((5, 11), (10, 11), (7.5, 7)):
        disc(px, cx, cy, 2.8, (50, 50, 56), 0.45)
    return outline(px)


def tunic(coat, facing):
    px = blank()
    for y in range(3, 14):
        for x in range(4, 12):
            put(px, x, y, lit(coat, x, y, 0.25))
    for y in range(3, 10):                                              # the sleeves
        for x in (2, 3, 12, 13):
            put(px, x, y, lit(coat, x, y, 0.25))
    for x in range(5, 11):
        put(px, x, 3, facing)                                           # the collar
    for y in range(5, 13, 2):
        put(px, 8, y, (220, 196, 90))                                   # buttons
    for x in range(4, 12):
        put(px, x, 10, (236, 232, 220))                                 # the white belt
    return outline(px)


def coehorn():
    px = blank()
    for x in range(3, 13):
        for y in range(11, 14):
            put(px, x, y, lit((120, 80, 44), x, y, 0.3))                # the wooden bed
    for i in range(6):                                                  # the stubby bronze tube, cocked up
        for d in range(4):
            put(px, 5 + i, 10 - i + d - 2, lit((170, 128, 64), 5 + i, 10 - i, 0.35))
    return outline(px)


ICONS.update({
    'clipper': clipper, 'steam_clipper': steam_clipper, 'man_of_war': man_of_war, 'ironclad': ironclad,
    'rifle': lambda: long_gun((130, 80, 40), (80, 82, 90)),
    'submachine_gun': lambda: long_gun((130, 80, 40), (80, 82, 90), short=True),
    'marksman_rifle': lambda: long_gun((110, 66, 34), (70, 72, 80), scope=True),
    'machine_gun': gatling, 'truck': wagon, 'radio_set': telegraph, 'small_arms_ammo': cartridges,
    'artillery_shells': round_shot, 'field_gun': cannon, 'uniform': lambda: tunic((60, 70, 120), (180, 40, 36)),
    'mortar': coehorn,
})

def maxim():
    px = blank()                                            # the fat water jacket on three legs
    for x in range(1, 11):
        for y in range(4, 8): put(px, x, y, lit((96, 102, 78), x, y, 0.35))
    for x in range(10, 15):
        for y in range(4, 9): put(px, x, y, lit((70, 72, 78), x, y, 0.3))
    put(px, 0, 5, (50, 52, 58)); put(px, 0, 6, (50, 52, 58))
    for k in range(6):
        put(px, 8 - k, 8 + k, (84, 88, 66)); put(px, 9 + k, 8 + k, (84, 88, 66)); put(px, 8, 8 + k, (72, 76, 58))
    for y in (9, 10, 11): put(px, 12, y, (196, 160, 80))
    return outline(px)


def shielded(heavy):
    px = blank()                                            # a steel gun behind its shield
    n, w = (10, 4) if heavy else (11, 2)
    for i in range(n):
        for y in range(w): put(px, 13 - i, (2 + i * 2 // 3 if heavy else 5) + y, lit((92, 98, 78), 13 - i, y, 0.35))
    for y in range(3, 12): put(px, 8, y, lit((118, 124, 98), 8, y, 0.3)); put(px, 7, y, lit((104, 110, 86), 7, y, 0.3))
    for i in range(6): put(px, 5 - i, 10 + i // 2, (84, 88, 66)); put(px, 5 - i, 11 + i // 2, (70, 74, 56))
    for y in range(16):
        for x in range(16):
            r = ((x - 8) ** 2 + (y - 11) ** 2) ** 0.5
            if 2.4 < r < 4 or r < 0.9: put(px, x, y, lit((120, 80, 44), x, y, 0.3))
    return outline(px)


def stokes():
    px = blank()                                            # a pipe, a plate and two legs
    for i in range(11):
        for d in range(3): put(px, 4 + i // 2 + d, 13 - i, lit((92, 98, 78), 4 + i // 2 + d, 13 - i, 0.4))
    for x in range(2, 9): put(px, x, 14, (70, 74, 56))
    for k in range(7): put(px, 9 + k // 2, 7 + k, (84, 88, 66))
    return outline(px)


ICONS.update({'machine_gun': maxim, 'trench_mortar': stokes, 'qf_gun': lambda: shielded(False), 'heavy_howitzer': lambda: shielded(True)})

if __name__ == '__main__':
    for k, f in ICONS.items():
        png(os.path.join(OUT, k + '.png'), f())
    print(len(ICONS), 'icons')

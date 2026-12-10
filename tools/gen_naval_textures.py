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
    # the cultures' paint (blender_warships.CULTURES): deck blue, linoleum (brass-stripped), buff funnels, stripes
    "deck_blue": lambda: tread((62, 70, 86), 35),
    "deck_lino": lambda: planks((128, 86, 60), 37, n=8),
    "buff": lambda: flat((198, 162, 100), 39),
    "red": lambda: flat((172, 42, 36), 41, 0.03),
    "hull_dark_british": lambda: plating((44, 50, 62), 43, seam=0.88),
}

# hull sides and superstructure per culture: (hull, superstructure)
CULTURE_PAINT = {
    "british": ((64, 74, 94), (72, 84, 104)),           # Measure 21: navy blue
    "german": ((152, 155, 155), (172, 175, 175)),    # Hellgrau 50 and 51
    "east_asian": ((92, 96, 96), (108, 112, 112)),             # Kure grey
    "french": ((124, 136, 150), (148, 158, 170)),              # gris-bleu
    "italian": ((150, 153, 158), (178, 180, 184)),       # grigio chiaro
    "russian": ((106, 116, 108), (126, 136, 128)),    # grey-green
    "swedish": ((162, 168, 172), (186, 190, 192)),              # pale grey
    "dutch": ((116, 124, 132), (140, 146, 152)),
    "ottoman": ((206, 202, 190), (224, 222, 212)),       # colonial white
    "south_american": ((134, 137, 135), (156, 159, 157)),
}
for i, (c, (h, l)) in enumerate(CULTURE_PAINT.items()):
    TEX["hull_" + c] = (lambda h=h, i=i: plating(h, 101 + i * 2))
    TEX["hull_light_" + c] = (lambda l=l, i=i: plating(l, 102 + i * 2, seam=0.88))

# ---- 1850-1880: wooden and iron ships, sails, spars, copper sheathing and the ensigns (one 256 px tile = one 4 m flag)
from PIL import ImageDraw


def canvas(base, seed):
    img = flat(base, seed, 0.04); px = img.load()
    for y in range(N):
        for x in range(N):
            k = 1.0
            if x % (N // 8) == 0: k *= 0.86                                  # the seams between the cloths
            if y % (N // 4) == 0: k *= 0.8                                   # the reef bands
            if k < 1: px[x, y] = tuple(clamp(v * k) for v in px[x, y])
    return img


def flag(draw):
    img = Image.new("RGB", (N, N), (255, 255, 255))
    d = ImageDraw.Draw(img)
    draw(d)
    return img.transpose(Image.FLIP_LEFT_RIGHT)          # the hoist is toward the bow: the right of the tile


def bands(cols, vertical=False, weights=None):
    weights = weights or [1] * len(cols)
    tot = sum(weights)
    def f(d):
        a = 0
        for c, w in zip(cols, weights):
            b = a + N * w / tot
            d.rectangle((a, 0, b, N) if vertical else (0, a, N, b), fill=c)
            a = b
    return f


def canton(field, cfill, extra=None):
    def f(d):
        field(d)
        d.rectangle((0, 0, N // 2, N // 2), fill=cfill)
        if extra: extra(d)
    return f


RED, WHITE, BLUE, NAVY, BLACK, YELLOW, GREEN = (200, 30, 40), (245, 245, 240), (0, 85, 164), (20, 40, 110), (20, 20, 20), (250, 200, 20), (0, 140, 70)


def union(d):                                            # the Union flag in the canton, simplified
    h = N // 2
    d.rectangle((0, 0, h, h), fill=NAVY)
    d.line((0, 0, h, h), fill=WHITE, width=18); d.line((0, h, h, 0), fill=WHITE, width=18)
    d.line((0, 0, h, h), fill=RED, width=6); d.line((0, h, h, 0), fill=RED, width=6)
    d.rectangle((h // 2 - 14, 0, h // 2 + 14, h), fill=WHITE); d.rectangle((0, h // 2 - 14, h, h // 2 + 14), fill=WHITE)
    d.rectangle((h // 2 - 8, 0, h // 2 + 8, h), fill=RED); d.rectangle((0, h // 2 - 8, h, h // 2 + 8), fill=RED)


def stars_stripes(d):
    for i in range(13):
        d.rectangle((0, i * N / 13, N, (i + 1) * N / 13), fill=RED if i % 2 == 0 else WHITE)
    d.rectangle((0, 0, N * 0.45, N * 7 / 13), fill=NAVY)
    for r in range(5):
        for c in range(6):
            x, y = 12 + c * 18, 12 + r * 24
            d.ellipse((x - 3, y - 3, x + 3, y + 3), fill=WHITE)


def saltire(d):
    d.rectangle((0, 0, N, N), fill=WHITE)
    d.line((0, 0, N, N), fill=BLUE, width=40); d.line((0, N, N, 0), fill=BLUE, width=40)


def nordic(field, cross):
    def f(d):
        d.rectangle((0, 0, N, N), fill=field)
        d.rectangle((80, 0, 120, N), fill=cross); d.rectangle((0, 108, N, 148), fill=cross)
    return f


def crescent(d):
    d.rectangle((0, 0, N, N), fill=RED)
    d.ellipse((60, 70, 176, 186), fill=WHITE); d.ellipse((84, 78, 188, 178), fill=RED)
    d.regular_polygon((176, 128, 20), 5, fill=WHITE)


def sun(field, disc):
    def f(d):
        d.rectangle((0, 0, N, N), fill=field)
        d.ellipse((128 - 56, 128 - 56, 128 + 56, 128 + 56), fill=disc)
    return f


def dragon(d):
    d.rectangle((0, 0, N, N), fill=YELLOW)
    d.arc((50, 60, 200, 200), 200, 520, fill=BLUE, width=22)
    d.ellipse((24, 24, 64, 64), fill=RED)


def italy(d):
    bands([GREEN, WHITE, RED], vertical=True)(d)
    d.rectangle((108, 100, 148, 150), fill=RED); d.rectangle((122, 100, 134, 150), fill=WHITE); d.rectangle((108, 119, 148, 131), fill=WHITE)


FLAGS = {
    "british": canton(lambda d: d.rectangle((0, 0, N, N), fill=RED), NAVY, union),           # the Red Ensign
    "american": stars_stripes,
    "french": bands([BLUE, WHITE, RED], vertical=True),
    "german": bands([BLACK, WHITE, RED]),                                                  # the North German / Imperial colours
    "austrian": bands([RED, WHITE, RED]),
    "italian": italy,
    "spanish": bands([RED, YELLOW, RED], weights=[1, 2, 1]),
    "russian": saltire,                                                                    # St Andrew's ensign
    "swedish": nordic(BLUE, YELLOW),
    "dutch": bands([RED, WHITE, BLUE]),
    "ottoman": crescent,
    "south_american": bands([(116, 172, 223), WHITE, (116, 172, 223)]),
    "japanese": sun(WHITE, RED),
    "chinese": dragon,
    "indian": sun((0, 100, 60), (230, 170, 30)),
}
for c, f in FLAGS.items():
    TEX["flag_" + c] = (lambda f=f: flag(f))

TEX.update({
    "wood_black": lambda: planks((40, 38, 36), 201, n=16),
    "wood_ochre": lambda: planks((206, 162, 74), 203, n=16),
    "wood_white": lambda: planks((222, 218, 206), 205, n=16),
    "wood_red": lambda: planks((150, 44, 36), 207, n=16),
    "wood_green": lambda: planks((52, 84, 60), 209, n=16),
    "wood_bright": lambda: planks((150, 108, 64), 211, n=16),
    "copper": lambda: plating((176, 112, 62), 213, seam=0.86, streak=0.12, rows=8, cols=4),
    "copper_green": lambda: plating((92, 140, 116), 215, seam=0.86, streak=0.1, rows=8, cols=4),
    "iron_black": lambda: plating((36, 36, 40), 217, seam=0.8),
    "bore": lambda: plating((14, 14, 16), 218, seam=0.9),
    "sail": lambda: canvas((232, 226, 206), 219),
    "spar": lambda: flat((92, 66, 42), 221, 0.06),
    "rope": lambda: flat((70, 58, 44), 223, 0.05),
})


if __name__ == "__main__":
    for k, fn in TEX.items():
        fn().save(os.path.join(OUT, "nav_" + k + ".png"))
    print(len(TEX), "naval textures")

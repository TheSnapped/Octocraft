"""Trenches of 1864 to 1918 (docs/TECH_TREE.md, "Trench lines and great forts"), after photographs of the time (the list is
in octocraft_refs/trenches/SOURCES.md; design reference only). Enemy to the north (-z); the east end is cut open to show the section.

    python -E tools/bld_trench.py <out dir>      the block textures, then a picture of each and one sheet of all

Stage 3 and 4 dig these shapes along the line the player draws; here each is a sample piece, to settle the look.
"""
import math
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from structlib import B  # noqa: E402

TEX = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "octocraft", "textures", "block")
O = "octocraft:"
BAG, IRON, DUCK, WIRE, PLANK, WATTLE = (O + n for n in ("sandbags", "corrugated_iron", "duckboard", "barbed_wire", "trench_planks", "wattle"))


# ------------------------------------------------------------------------------------------------ textures
def textures():
    from gen_textures import png

    def c(rgb, v):
        return tuple(max(0, min(255, int(k * v))) for k in rgb) + (255,)

    r = random.Random(1916)
    out = {}
    px = [[None] * 16 for _ in range(16)]                          # sandbags: four staggered courses of filled bags
    for y in range(16):
        row, fy = y // 4, y % 4
        for x in range(16):
            fx = (x + (4 if row % 2 else 0)) % 8
            v = r.uniform(0.94, 1.06) * (1.1 if fy == 0 else 0.98 if fy < 3 else 0.62)
            if fx == 0: v *= 0.68
            if fx == 7: v *= 0.86
            px[y][x] = c([(168, 150, 110), (158, 141, 102), (174, 158, 120), (152, 137, 103)][(row * 3 + (x + (4 if row % 2 else 0)) // 8) % 4], v)
    out["sandbags"] = px
    px = [[None] * 16 for _ in range(16)]                          # corrugated iron: upright flutes, rust, a lap half way up
    rust = [(r.randrange(16), r.randrange(16), r.randint(1, 3)) for _ in range(9)]
    for y in range(16):
        for x in range(16):
            v = (1.12, 1.0, 0.8, 0.94)[x % 4] * r.uniform(0.96, 1.04) * (0.7 if y == 8 else 1)
            near = any(abs(x - a) + abs(y - b) <= s for a, b, s in rust)
            px[y][x] = c((128, 92, 66) if near else (124, 128, 126), v)
    out["corrugated_iron"] = px
    px = [[(0, 0, 0, 0)] * 16 for _ in range(16)]                  # duckboard: slats across two runners, mud between
    for y in range(16):
        for x in range(16):
            if y % 4 != 3:
                px[y][x] = c((138, 112, 78), r.uniform(0.86, 1.08) * (0.82 if y % 4 == 2 else 1) * (0.6 if x in (3, 12) and y % 4 == 1 else 1))
            elif x in (2, 3, 12, 13):
                px[y][x] = c((96, 76, 52), 0.9)
            else:
                px[y][x] = c((62, 50, 38), r.uniform(0.9, 1.1))
    out["duckboard"] = px
    px = [[(0, 0, 0, 0)] * 16 for _ in range(16)]                  # barbed wire: loose coils and barbs
    for k, (cx, cy, rad) in enumerate(((3, 8, 5), (8, 9, 5.5), (13, 8, 5))):
        for t in range(60):
            a = t / 60 * 2 * math.pi
            x, y = int(round(cx + rad * math.cos(a))), int(round(cy + rad * math.sin(a)))
            if 0 <= x < 16 and 0 <= y < 16:
                px[y][x] = c((92, 84, 76), r.uniform(0.75, 1.1))
                if t % 12 == 0 and y > 0: px[y - 1][x] = c((60, 54, 50), 1)
    for x in range(16): px[5 + (x // 5) % 2][x] = c((84, 78, 72), 1)
    out["barbed_wire"] = px
    px = [[None] * 16 for _ in range(16)]                          # planks laid flat behind two posts
    for y in range(16):
        for x in range(16):
            post = x in (1, 2, 3, 12, 13, 14)
            v = r.uniform(0.9, 1.06) * (0.62 if y % 5 == 4 and not post else 1) * (0.72 if x in (3, 14) else 1)
            px[y][x] = c((104, 80, 54) if post else (136, 110, 76), v)
    out["trench_planks"] = px
    px = [[None] * 16 for _ in range(16)]                          # wattle: withies woven round stakes
    for y in range(16):
        for x in range(16):
            over = (x // 4 + y // 2) % 2 == 0
            v = r.uniform(0.86, 1.08) * (1.1 if over else 0.74) * (0.8 if y % 2 else 1)
            px[y][x] = c((122, 94, 60) if x % 4 else (86, 66, 44), v)
    out["wattle"] = px
    for n, p in out.items():
        png(os.path.join(TEX, n + ".png"), p)


# ------------------------------------------------------------------------------------------------ the ground and the spade
class Site(B):
    """a piece of ground: G layers of it, the surface the top of y = G - 1"""

    def __init__(self, w, d, under, over, soil="coarse_dirt", deep="dirt", grass=0.85, seed=0):
        super().__init__(w, under + over, d)
        self.G, self.w, self.d, self.r, self.soil = under, w, d, random.Random(seed), soil
        self.open_air = True
        self.dug = {}
        for x in range(w):
            for z in range(d):
                for y in range(under):
                    self.set(x, y, z, soil if y < under - 1 and y >= under - 3 else deep)
                self.set(x, under - 1, z, "grass_block" if self.r.random() < grass else "coarse_dirt")

    def cut(self, x, z, depth, floor=None):
        if not (0 <= x < self.w and 0 <= z < self.d) or self.dug.get((x, z), 0) >= depth: return
        self.dug[(x, z)] = depth
        for y in range(self.G - depth, self.G + 2): self.set(x, y, z, "air")
        self.set(x, self.G - depth - 1, z, floor or self.r.choice(["mud", "mud", "packed_mud", "coarse_dirt"]))

    def board(self, x, z):
        if (x, z) in self.dug: self.set(x, self.G - self.dug[(x, z)], z, DUCK)

    def line(self, kinds, top=None):
        """the walls: kinds is what each course is made of from the bottom up, or a function of x"""
        for (x, z), dep in list(self.dug.items()):
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                n = (x + dx, z + dz)
                if not (0 <= n[0] < self.w and 0 <= n[1] < self.d): continue
                for y in range(self.G - dep, self.G - self.dug.get(n, 0)):
                    ks = kinds(*n) if callable(kinds) else kinds
                    k = ks[min(len(ks) - 1, y - (self.G - dep))]
                    if k: self.set(n[0], y, n[1], k)

    def parapet(self, x, z, h=1, mat=BAG, ragged=0.0):
        """h courses on the lip; ragged: the chance of one more or less"""
        if (x, z) in self.dug or not (0 <= x < self.w and 0 <= z < self.d): return
        if self.r.random() < ragged: h += self.r.choice([-1, 1])
        for y in range(h): self.set(x, self.G + y, z, mat)

    def spoil(self, cells, p=0.5):
        for x, z in cells:
            if (x, z) in self.dug or not (0 <= x < self.w and 0 <= z < self.d): continue
            q = self.r.random()
            if q < p: self.set(x, self.G, z, self.r.choice([self.soil, "coarse_dirt"]))
            elif q < p + 0.2: self.set(x, self.G, z, self.r.choice(["short_grass", "dead_bush"]))

    def wire(self, z0, z1, gap=None, every=4):
        for z in range(z0, z1 + 1):
            for x in range(self.w):
                if gap and gap[0] <= x <= gap[1] or (x, z) in self.dug: continue
                if (x + z * 2) % every == 0: self.set(x, self.G, z, "spruce_fence"); self.set(x, self.G + 1, z, "spruce_fence") if (x + z) % 3 == 0 else None
                elif self.r.random() < 0.92: self.set(x, self.G, z, WIRE)

    def crater(self, cx, cz, rad, water=False):
        for x in range(int(cx - rad - 1), int(cx + rad + 2)):
            for z in range(int(cz - rad - 1), int(cz + rad + 2)):
                q = math.hypot(x - cx, z - cz)
                if not (0 <= x < self.w and 0 <= z < self.d) or (x, z) in self.dug: continue
                if q <= rad:
                    dep = max(1, int(round((rad - q) * 0.75 + 0.4)))
                    for y in range(self.G - dep, self.G + 2): self.set(x, y, z, "air")
                    self.set(x, self.G - dep - 1, z, "coarse_dirt" if q > rad * 0.6 else "mud")
                    if water and dep >= 2: self.set(x, self.G - 2, z, "water")
                elif q <= rad + 1 and self.r.random() < 0.45: self.set(x, self.G, z, "coarse_dirt")


def bays(w, z, bay=9, trav=3, back=3):
    """the fire trench: straight bays with a traverse of earth between them, so a shell only sweeps one. -> (bay cells, step cells,
    traverse passage cells); each bay is a fire step at z and a floor two wide behind it"""
    floor, step, behind = set(), set(), set()
    for x in range(w):
        k = x % (bay + trav)
        if k < bay:
            step.add((x, z)); floor |= {(x, z + 1), (x, z + 2)}
            if k in (0, 1, bay - 2, bay - 1): behind |= {(x, z + 2 + i) for i in range(1, back + 1)}
        else:
            behind |= {(x, z + back + 1), (x, z + back + 2)}
    return floor, step, behind


# ------------------------------------------------------------------------------------------------ the pieces
def rifle_trench():
    """1864, Petersburg: one ditch, waist deep, the earth thrown forward, logs along the top and a gap to fire through"""
    b = Site(22, 13, 4, 4, seed=3)
    for x in range(22):
        z = 6 + (1 if 8 <= x <= 14 else 0)
        b.cut(x, z, 2, "coarse_dirt"); b.cut(x, z + 1, 2, "packed_mud")
        for i, h in ((1, 1), (2, 1), (3, 0)):
            b.parapet(x, z - i, h, "coarse_dirt", 0.12 if i > 1 else 0)
        b.set(x, b.G + 1, z - 1, "spruce_log", axis="x")
    for x in (3, 10, 17):
        b.set(x, b.G, 12, "barrel", facing="up", open=False)
    b.line([None]); b.spoil([(x, z) for x in range(22) for z in (9, 10)], 0.12)
    return b


def british():
    """Flanders: traversed bays, sandbags above, corrugated iron held by stakes below, duckboards over mud"""
    b = Site(30, 22, 6, 5, seed=5)
    fl, st, be = bays(30, 8)
    for c in fl | be: b.cut(*c, 4)
    for c in st: b.cut(*c, 3, "spruce_planks")
    b.line(lambda x, z: [IRON, IRON, BAG, BAG] if (x // 5) % 3 else [PLANK, PLANK, BAG, BAG])
    for x, z in fl | be:
        if (x, z - 1) in fl or (x, z) in be: b.board(x, z)
    for x in range(30):
        in_bay = (x, 8) in st
        for z in ((7, 6) if in_bay else (7, 8, 9, 10)):
            b.parapet(x, z, 2 if z == 7 and (x % 4 or not in_bay) else 1, BAG)
        b.parapet(x, 14 if not in_bay else 11 if (x, 11) not in b.dug else 14, 1, BAG, 0.2)
    b.spoil([(x, z) for x in range(30) for z in (4, 5, 15, 16, 17)], 0.35)
    b.wire(0, 2, gap=(13, 15))
    for x in (5, 17): b.set(x, b.G - 4, 10, "ladder", facing="north")
    b.set(20, b.G - 3, 8, "barrel", facing="up", open=False); b.set(3, b.G - 3, 8, "barrel", facing="up", open=False)
    return b


def german():
    """dug to last: deeper, walled in planks and wattle, a concrete machine-gun post, and stairs to rooms far below the shells"""
    b = Site(30, 22, 13, 5, soil="calcite", deep="dripstone_block", seed=7)
    fl, st, be = bays(30, 10)
    for c in fl | be: b.cut(*c, 4)
    for c in st: b.cut(*c, 3, "spruce_planks")
    b.line(lambda x, z: [PLANK, PLANK, PLANK, WATTLE] if (x // 6) % 2 else [WATTLE, WATTLE, WATTLE, PLANK])
    for c in fl | be: b.board(*c)
    for x in range(30):
        in_bay = (x, 10) in st
        for z in ((9, 8) if in_bay else (9, 10, 11, 12)): b.parapet(x, z, 1 if z != 9 else 2 if x % 5 else 1, BAG)
        b.parapet(x, 16, 1, "calcite", 0.4)
    G = b.G                                                         # the machine-gun post of concrete over the second bay
    b.fill(13, G - 3, 6, 19, G + 2, 10, "light_gray_concrete"); b.air(14, G - 2, 7, 18, G + 1, 10)
    b.fill(13, G + 2, 6, 19, G + 2, 10, "smooth_stone"); b.fill(14, G + 1, 6, 18, G + 1, 6, "air")
    for x0 in (29,):                                                # the dugout in section at the cut end: stairs north, two rooms
        b.air(27, G - 11, 1, 29, G - 9, 4); b.air(27, G - 11, 6, 29, G - 9, 8)
        for y, z in ((G - 12, 0), (G - 12, 5)): pass
        for z in range(1, 9): b.fill(27, G - 8, z, 29, G - 8, z, "spruce_log", axis="x"); b.fill(27, G - 12, z, 29, G - 12, z, "spruce_planks")
        b.fill(27, G - 11, 5, 29, G - 9, 5, "spruce_planks"); b.air(28, G - 11, 5, 29, G - 10, 5)
        for i in range(7):                                          # the stair from the trench floor down to the rooms
            z, y = 11 - i // 1, G - 5 - i
            if z < 8: break
            b.air(28, y, z, 29, y + 3, z); b.fill(28, y - 1, z, 29, y - 1, z, "spruce_planks")
        b.air(28, G - 11, 8, 29, G - 8, 9); b.fill(28, G - 12, 8, 29, G - 12, 9, "spruce_planks")
        for z in (1, 3): b.set(27, G - 11, z, "spruce_slab", type="top"); b.set(27, G - 10, z, "spruce_slab", type="top")
        b.set(29, G - 9, 2, "lantern", hanging=True); b.set(29, G - 9, 7, "lantern", hanging=True); b.set(28, G - 11, 7, "barrel", facing="up", open=False)
    b.wire(0, 4, every=5)
    return b


def breastwork():
    """Dixmude, the Trench of Death: the ground is too wet to dig, so the wall is built up of sandbags, course on course"""
    b = Site(30, 16, 3, 6, soil="mud", deep="mud", grass=0.6, seed=11)
    G = b.G
    for x in range(30):
        wob = 1 if 11 <= x <= 18 else 0
        z = 6 + wob
        b.cut(x, z + 1, 1); b.cut(x, z + 2, 1); b.board(x, z + 1); b.board(x, z + 2)
        for y in range(4):                                          # the wall, thicker at the foot, loopholes near the top
            for i in range(3 - (y + 1) // 2):
                if not (y == 2 and x % 6 == 3): b.set(x, G + y, z - i, BAG)
        b.set(x, G, z + 1, "air")
        if not (x % 6 == 3): b.set(x, G - 1, z + 1, "spruce_planks")
        b.set(x, G, z + 4, BAG); b.set(x, G + 1, z + 4, BAG) if x % 7 else None; b.set(x, G, z + 3, "air")
    for x, z in ((4, 2), (5, 2), (5, 3), (22, 1), (23, 1), (23, 2), (24, 2), (4, 3), (12, 14), (13, 14), (13, 13)): b.set(x, G - 1, z, "water")
    for x in range(20, 26):                                         # a shelter roofed with iron sheet
        for z in (8, 9, 10): b.set(x, G + 2, z, O + "corrugated_sheet")
        b.set(x, G, 10, BAG); b.set(x, G + 1, 10, BAG)
    return b


def communication():
    """the way up: narrow, deep, never straight for more than a few steps, so nobody can fire along it"""
    b = Site(18, 26, 5, 3, soil="coarse_dirt", seed=13)
    x = 5
    for z in range(26):
        k = z % 10
        x = 5 + (k if k < 5 else 10 - k)
        for i in (0, 1): b.cut(x + i, z, 4)
        b.cut(x + 2, z, 4) if k in (4, 5) else None
    b.line(lambda x, z: [WATTLE, WATTLE, None, None] if z % 10 < 5 else [None, PLANK, None, None])
    for (x, z) in list(b.dug): b.board(x, z)
    b.spoil([(x + dx, z) for (x, z) in list(b.dug) for dx in (-2, -1, 1, 2)], 0.55)
    return b


def wire_and_sap():
    """the belt of wire in front, on wooden stakes and iron pickets, a gap left for patrols, and a sap run out to a listening post"""
    b = Site(28, 20, 4, 4, seed=17)
    b.crater(6, 14, 2.6); b.crater(22, 5, 3.2, True); b.crater(12, 16, 1.8); b.crater(24, 15, 2)
    for z in range(8, 20): b.cut(16 + (z // 4) % 2, z, 3)
    for x in (15, 16, 17, 18):
        for z in (6, 7): b.cut(x, z, 3)
    b.line([None, WATTLE, None])
    for x in range(14, 20): b.parapet(x, 5, 1, BAG); 
    for z in (6, 7): b.parapet(14, z, 1); b.parapet(19, z, 1)
    b.wire(1, 3, gap=(9, 10)); b.wire(10, 12, gap=(9, 10))
    return b


def pillbox():
    """1917: concrete a yard and a half thick, slits for two machine guns, earth banked against it"""
    b = Site(19, 17, 3, 7, grass=0.35, seed=19)
    G = b.G
    b.fill(4, G - 1, 4, 14, G + 3, 12, "light_gray_concrete"); b.air(6, G, 6, 12, G + 2, 10)
    b.fill(4, G + 4, 5, 14, G + 4, 12, "smooth_stone"); b.fill(5, G + 4, 4, 13, G + 4, 4, "stone_slab", type="bottom")
    for x0 in (6, 10): b.air(x0, G + 2, 4, x0 + 2, G + 2, 5)
    b.air(14, G + 2, 7, 13, G + 2, 9); b.air(9, G, 11, 9, G + 1, 12)
    for x in (4, 14):
        for z in (4, 12): b.set(x, G + 3, z, "air"); b.set(x, G + 4, z, "air")
    for x in range(3, 16): b.parapet(x, 3, 1 + (x % 3 > 0), "coarse_dirt")
    for z in range(3, 12): b.parapet(3, z, 1 + (z % 2), "coarse_dirt"); b.parapet(15, z, 1, "coarse_dirt", 0.3)
    for x in (6, 7, 11, 12): b.parapet(x, 13, 2, BAG)
    b.crater(16, 14, 1.8)
    return b


def light_railway():
    """the narrow line on sleepers that brought shells up by night, and the dump beside it"""
    b = Site(26, 14, 2, 4, grass=0.5, seed=23)
    G = b.G
    for x in range(26):
        z = 6 + int(round(1.2 * math.sin(x / 5)))
        for i in (-1, 0, 1): b.set(x, G - 1, z + i, "gravel")
        b.set(x, G, z, "rail", shape="east_west")
    for x in range(3, 10):
        for z in (10, 11): b.set(x, G, z, O + "supply_crate" if (x + z) % 2 else "barrel", **({} if (x + z) % 2 else {"facing": "up", "open": False}))
    for x in range(4, 8): b.set(x, G + 1, 10, O + "supply_crate")
    for x in range(14, 22): b.set(x, G, 10, BAG); b.set(x, G + 1, 10, BAG); b.set(x, G + 2, 11, O + "corrugated_sheet"); b.set(x, G + 2, 12, O + "corrugated_sheet")
    for x in (14, 21): b.set(x, G, 12, "spruce_fence"); b.set(x, G + 1, 12, "spruce_fence")
    return b


def system():
    """a stretch of front of 1916-17: wire, fire trench, support trench, reserve trench, joined by winding communication trenches"""
    b = Site(84, 84, 6, 5, grass=0.7, seed=29)
    rows = (20, 42, 66)
    for n, z0 in enumerate(rows):
        fl, st, be = bays(84, z0)
        for c in fl | be: b.cut(*c, 4)
        for c in st: b.cut(*c, 3, "spruce_planks")
    for cx, phase in ((10, 0), (46, 3), (70, 1)):                    # the communication trenches
        for z in range(22, 84):
            k = (z + phase) % 12
            x = cx + (k if k < 6 else 12 - k) // 1
            b.cut(x, z, 4); b.cut(x + 1, z, 4)
    for z in range(10, 20): b.cut(34 + (z // 3) % 2, z, 3)            # a sap
    for x in (33, 34, 35, 36): b.cut(x, 9, 3)
    b.line(lambda x, z: [IRON, IRON, BAG] if z < 36 and (x // 6) % 2 else [PLANK, PLANK, BAG] if z < 60 else [WATTLE, WATTLE, None])
    for c in list(b.dug): b.board(*c) if b.dug[c] == 4 else None
    for n, z0 in enumerate(rows):
        for x in range(84):
            bay = x % 12 < 9
            for z in ((z0 - 1, z0 - 2) if bay else range(z0 - 1, z0 + 3)): b.parapet(x, z, 2 if n == 0 and z == z0 - 1 and x % 4 else 1, BAG if n < 2 else "coarse_dirt")
        b.spoil([(x, z) for x in range(84) for z in (z0 - 4, z0 - 3, z0 + 7, z0 + 8)], 0.35)
    r = random.Random(4)
    for _ in range(26):                                             # the shells fall thickest in front
        z = int(r.triangular(0, 60, 4)); b.crater(r.randrange(84), z, r.uniform(1.4, 3.6), r.random() < 0.4)
    b.wire(12, 15, gap=(50, 52)); b.wire(5, 7, gap=(20, 22)); b.wire(36, 37, gap=(50, 52))
    G = b.G
    for px, pz in ((58, 32), (22, 56)):                              # two pillboxes between the lines
        b.fill(px, G - 1, pz, px + 6, G + 2, pz + 5, "light_gray_concrete"); b.fill(px, G + 3, pz, px + 6, G + 3, pz + 5, "smooth_stone")
        b.air(px + 1, G, pz + 1, px + 5, G + 2, pz + 4); b.air(px + 1, G + 1, pz, px + 5, G + 1, pz)
    for x in range(84):                                             # the light railway behind
        if (x, 79) not in b.dug:
            b.set(x, G - 1, 79, "gravel"); b.set(x, G, 79, "rail", shape="east_west")
        else: b.set(x, G - 1, 79, "spruce_planks"); b.set(x, G, 79, "rail", shape="east_west")
    for x in list(range(26, 32)) + list(range(56, 62)): b.set(x, G, 76, O + "supply_crate"); b.set(x, G, 77, "barrel", facing="up", open=False)
    for tx, tz in ((8, 6), (40, 3), (74, 9), (30, 52), (79, 55), (5, 60)):  # shattered trees
        if (tx, tz) not in b.dug:
            for y in range(r.randint(2, 4)): b.set(tx, G + y, tz, "stripped_spruce_log", axis="y")
    return b


PIECES = [("Rifle trench, 1864 to 1914", rifle_trench), ("British fire trench, 1916", british), ("German deep trench with dugout, 1916", german),
          ("Breastwork on wet ground (Dixmude)", breastwork), ("Communication trench", communication), ("Wire belt and listening sap", wire_and_sap),
          ("Concrete pillbox, 1917", pillbox), ("Light railway and shell dump", light_railway)]


def pictures(out):
    import render_structures as rs
    from PIL import Image, ImageDraw, ImageFont
    os.makedirs(out, exist_ok=True)
    rs.T = rs.Textures()
    shape0, faces0 = rs.shape, rs.faces
    rs.shape = lambda n, p: {"duckboard": (0, 0, 0, 1, 0.12, 1), "corrugated_sheet": (0, 0, 0, 1, 0.1, 1), "barbed_wire": (0, 0, 0.35, 1, 0.9, 0.65)}.get(n) or shape0(n, p)
    rs.faces = lambda n: {"corrugated_sheet": ("corrugated_iron",) * 2, "duckboard": ("duckboard", "spruce_planks"), "supply_crate": ("supply_crate_top", "supply_crate_side")}.get(n) or faces0(n)
    big, small = ImageFont.truetype("arialbd.ttf", 30), ImageFont.truetype("arialbd.ttf", 22)
    bg = (222, 224, 220)
    ims = []
    for name, fn in PIECES + [("A whole trench system, 1916 to 1917", system)]:
        a = rs.render(fn())
        im = Image.new("RGB", (a.width + 40, a.height + 70), bg)
        im.paste(a, (20, 50), a)
        ImageDraw.Draw(im).text((16, 12), name, font=big, fill=(40, 40, 40))
        im.save(os.path.join(out, name.split(",")[0].split(" (")[0].lower().replace(" ", "_") + ".png"))
        ims.append((name, a))
    W, H, cols = 760, 560, 3
    rows = math.ceil((len(ims) - 1) / cols)
    k = min(1, (W * cols - 40) / ims[-1][1].width)
    last = ims[-1][1].resize((int(ims[-1][1].width * k), int(ims[-1][1].height * k)), Image.LANCZOS)
    sh = Image.new("RGB", (W * cols, rows * H + last.height + 130), bg)
    d = ImageDraw.Draw(sh)
    d.text((16, 12), "Octocraft: trenches, after photographs of 1914 to 1918", font=big, fill=(40, 40, 40))
    for i, (n, a) in enumerate(ims[:-1]):
        a = a.copy(); a.thumbnail((W - 30, H - 50), Image.LANCZOS)
        x, y = i % cols * W, 60 + i // cols * H
        sh.paste(a, (x + (W - a.width) // 2, y + 34 + (H - 50 - a.height) // 2), a); d.text((x + W // 2, y + 18), n, font=small, fill=(40, 40, 40), anchor="mm")
    y = 60 + rows * H
    d.text((W * cols // 2, y + 20), ims[-1][0], font=small, fill=(40, 40, 40), anchor="mm")
    sh.paste(last, ((W * cols - last.width) // 2, y + 45), last)
    sh.save(os.path.join(out, "ALL_TRENCHES.png"))
    print(sh.size)


if __name__ == "__main__":
    textures()
    pictures(sys.argv[1])

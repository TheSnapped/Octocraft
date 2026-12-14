"""Style kits: one shared townhouse/civic engine, dressed differently per style.

A Kit holds a style's materials and facade habits (window surrounds, shutters, balconies, bands, cornices,
roof forms). `townhouse` builds one house of a row: walls, storeys, ladder, interior, facade and top.
Bigger buildings (school, clinic, town hall...) are wide townhouses with their own ground floor and props.

Geometry of a townhouse (all relative to the building's template):
  x0..x1 = x0+w-1, back wall z=zb, front wall z=zf=zb+d-1 (front faces south, +Z)
  storey k occupies y 4k+1 .. 4k+3, its floor is y=4k; walls run y=1..H with H=4*floors
  pitched tops start at y=H+1 (attic floor at H); flat tops put a parapet at H+1
"""
import copy

from structlib import (B, pane, door, stairs, slab, full, hang_lantern, stand_lantern, ladder, table, chair,
                       bed, wall_banner, stair_ring, pyramid, gable_roof, gable_roof_z, solid_at, lamp_post, hip_roof)


class Kit:
    def __init__(self, name, walls, base, trim, trim_mat, roof, floor="spruce", pave="stone_bricks",
                 door_wood="dark_oak", window="lintel", shutters=None, balcony=None, band=True, cornice=False,
                 glass="glass_pane", awning=("white", "blue"), lamp="dark_oak_fence", sign="white", feat=None):
        self.name = name
        self.feat = feat or {}        # default facade features of the style (see townhouse)
        self.walls = walls            # colour -> wall block
        self.base = base              # plinth / ground-storey block
        self.trim = trim              # full trim block
        self.trim_mat = trim_mat      # stairs/slab material of the trim
        self.roof = roof              # stairs/slab material of the roof
        self.floor = floor            # wood for floors, interiors
        self.pave = pave
        self.door_wood = door_wood
        self.window = window          # "lintel", "surround", "frame" or "timber"
        self.shutters = shutters      # trapdoor block or None
        self.balcony = balcony        # railing block or None
        self.band = band              # trim band at every floor level
        self.cornice = cornice        # upside-down trim stairs under the eaves / parapet
        self.glass = glass
        self.awning = awning          # banner colours for shop awnings
        self.lamp = lamp
        self.sign = sign

    def wall(self, colour):
        return self.walls.get(colour, next(iter(self.walls.values())))


# Amsterdam / Bruges / Ghent: red and brown brick canal houses with white window frames and hoist beams under
# stepped, bell and neck gables; Amsterdam School blocks under orange tiles; whitewashed Flemish cottages
LOW_COUNTRIES = Kit(
    "dutch",
    walls={"brick": "bricks", "dark": "deepslate_bricks", "brown": "mud_bricks", "white": "white_terracotta",
           "grey": "stone_bricks", "red": "red_terracotta"},
    base="stone_bricks", trim="quartz_block", trim_mat="quartz", roof="deepslate_tile", floor="spruce",
    pave="stone_bricks", door_wood="dark_oak", window="frame", band=False, cornice=False,
    awning=("white", "green"), lamp="dark_oak_fence", sign="orange", feat={"hoist": True})

# Paris: Haussmann limestone blocks, iron balconies, zinc mansards; the provinces: rendered houses with louvred
# shutters under hipped slate roofs; Normandy stone rows
FRENCH = Kit(
    "french",
    walls={"cream": "white_terracotta", "stone": "calcite", "sand": "smooth_sandstone", "grey": "polished_diorite",
           "pink": "pink_terracotta", "rubble": "andesite"},
    base="stone_bricks", trim="smooth_quartz", trim_mat="smooth_quartz", roof="deepslate_tile", floor="oak",
    pave="smooth_stone", door_wood="dark_oak", window="surround", balcony="iron", band=True, cornice=True,
    awning=("red", "white"), lamp="polished_blackstone_wall", sign="blue", feat={"chimney": "bricks"})

# German lands, 1830s-1880s: half-timbered houses (dark or red timber on white) with jettied floors, plastered
# burgher houses with shutters, Gruenderzeit tenements, Rundbogenstil brick civic buildings; steep red tile roofs
CENTRAL_EUROPEAN = Kit(
    "german",
    walls={"white": "white_concrete", "red": "red_terracotta", "ochre": "yellow_terracotta", "grey": "light_gray_concrete",
           "blue": "light_blue_terracotta", "green": "lime_terracotta", "pink": "pink_terracotta", "cream": "white_terracotta",
           "brick": "bricks"},
    base="polished_andesite", trim="smooth_sandstone", trim_mat="smooth_sandstone", roof="brick", floor="spruce",
    pave="polished_andesite", door_wood="spruce", window="surround", band=True, cornice=False,
    awning=("white", "blue"), lamp="spruce_fence", sign="red", feat={"chimney": "bricks"})

# Italy, Risorgimento era: ochre, sienna and salmon stuccoed palazzi with green persiane, stone cornices and loggias
# under low terracotta roofs; Ligurian painted fronts; whitewashed southern village houses
MEDITERRANEAN = Kit(
    "italian",
    walls={"ochre": "yellow_terracotta", "sienna": "orange_terracotta", "salmon": "pink_terracotta",
           "white": "white_concrete", "cream": "smooth_sandstone", "stone": "stone_bricks", "red": "red_terracotta"},
    base="smooth_stone", trim="smooth_quartz", trim_mat="smooth_quartz", roof="granite", floor="oak",
    pave="smooth_stone", door_wood="spruce", window="surround", shutters="warped_trapdoor", balcony=None,
    band=True, cornice=True, awning=("white", "lime"), lamp="iron_bars", sign="lime")

# United States, 1830s-1880s: white clapboard New England villages, Federal and Greek Revival brick and white
# temple fronts, Italianate brownstones
ANGLO_AMERICAN = Kit(
    "american",
    walls={"cream": "birch_planks", "white": "white_concrete", "red": "mangrove_planks", "grey": "light_gray_terracotta",
           "tan": "oak_planks", "brown": "brown_terracotta", "brick": "bricks"},
    base="stone_bricks", trim="quartz_block", trim_mat="quartz", roof="dark_oak", floor="spruce",
    pave="smooth_stone", door_wood="dark_oak", window="frame", band=False, cornice=True,
    awning=("red", "white"), lamp="iron_bars", sign="red")

EAST_ASIAN = Kit(
    "japanese",
    walls={"plaster": "calcite", "board": "dark_oak_planks", "white": "white_concrete", "earth": "packed_mud"},
    base="dark_oak_planks", trim="stripped_dark_oak_log", trim_mat="dark_oak", roof="deepslate_tile", floor="spruce",
    pave="smooth_stone", door_wood="spruce", window="timber", band=True, cornice=False,
    awning=("red", "red"), lamp="stone_brick_wall", sign="red")

# Imperial Russia, 1830s-1880s: Empire-style stucco (yellow, cream, salmon) with white pilasters and porticoes under
# green-painted iron roofs, half-stone merchant houses (stone below, logs above), log izbas with carved nalichniki
EASTERN_EUROPEAN = Kit(
    "russian",
    walls={"cream": "smooth_sandstone", "salmon": "pink_terracotta", "grey": "light_gray_concrete",
           "white": "white_terracotta", "yellow": "yellow_terracotta"},
    base="polished_granite", trim="smooth_quartz", trim_mat="smooth_quartz", roof="oxidized_cut_copper", floor="spruce",
    pave="polished_andesite", door_wood="dark_oak", window="surround", balcony=None, band=True, cornice=True,
    awning=("white", "red"), lamp="iron_bars", sign="red")

# Sweden, Norway, Finland: painted clapboard houses (cream, yellow, white, falu red) with white corner boards,
# gables to the street and red tile roofs; Gustavian stuccoed civic buildings (pale yellow, grey) under hipped
# and broken saeteri roofs
NORDIC = Kit(
    "swedish",
    walls={"red": "mangrove_planks", "cream": "birch_planks", "yellow": "bamboo_planks", "ochre": "oak_planks",
           "white": "white_concrete", "brick": "bricks", "plaster": "light_gray_concrete", "gustav": "yellow_terracotta"},
    base="polished_andesite", trim="quartz_block", trim_mat="quartz", roof="waxed_cut_copper", floor="spruce",
    pave="polished_andesite", door_wood="spruce", window="frame", band=False, cornice=False,
    awning=("white", "blue"), lamp="spruce_fence", sign="blue", feat={"corner": "quartz_block", "chimney": "bricks"})

# Ottoman Empire, Tanzimat era (Istanbul, Bursa, Safranbolu, Plovdiv): konak houses with a stone ground floor and
# painted timber upper floors (oxblood, ochre, cream) that overhang on brackets, cumba bay windows, deep eaves under
# hipped red-tile roofs; whitewashed stone for mosques, hans and hamams
NORTH_AFRICAN = Kit(
    "ottoman",
    walls={"white": "white_terracotta", "sand": "smooth_sandstone", "ochre": "yellow_terracotta",
           "oxblood": "mangrove_planks", "pale": "birch_planks", "timber": "spruce_planks", "stone": "stone_bricks",
           "lime": "white_concrete", "blue": "light_blue_terracotta", "earth": "packed_mud"},
    base="stone_bricks", trim="stripped_spruce_log", trim_mat="spruce", roof="brick", floor="spruce",
    pave="cobblestone", door_wood="spruce", window="frame", shutters=None, band=True, cornice=False,
    awning=("red", "white"), lamp="iron_bars", sign="red")

# Spanish and Portuguese colonial: bright stucco, big dark-wood balconies, barred windows, arcaded portales,
# low clay-tile roofs; Buenos Aires apartment blocks with iron balconies
SOUTH_AMERICAN = Kit(
    "south_american",
    walls={"yellow": "yellow_terracotta", "blue": "light_blue_terracotta", "pink": "pink_terracotta", "white": "white_concrete",
           "green": "lime_terracotta", "orange": "orange_terracotta", "cream": "smooth_sandstone"},
    base="stone_bricks", trim="smooth_quartz", trim_mat="smooth_quartz", roof="granite", floor="oak",
    pave="smooth_stone", door_wood="dark_oak", window="surround", balcony=None, band=True, cornice=False,
    awning=("white", "yellow"), lamp="iron_bars", sign="yellow", feat={"grille_ground": True})

# Qing China (Beijing hutongs, Huizhou, Suzhou, Canton): grey brick, white plaster with black-capped gables, red
# lacquered timber, lattice windows, grey tiled roofs with upturned eaves
CHINESE = Kit(
    "chinese",
    walls={"grey": "tuff_bricks", "white": "white_concrete", "red": "red_terracotta", "board": "dark_oak_planks",
           "plaster": "calcite"},
    base="stone_bricks", trim="stripped_dark_oak_log", trim_mat="dark_oak", roof="deepslate_tile", floor="spruce",
    pave="stone_bricks", door_wood="crimson", window="timber", band=True, cornice=False,
    awning=("red", "red"), lamp="stone_brick_wall", sign="red")

# Mughal and Rajput India (Jaipur, Jaisalmer, Delhi's Chandni Chowk, Lucknow), Calcutta and Madras: carved buff and
# red sandstone, whitewash and lime plaster in blue, pink and ochre, jali screens, jharokha balconies, flat roofs
INDIAN = Kit(
    "indian",
    walls={"sandstone": "smooth_sandstone", "red": "smooth_red_sandstone", "white": "white_concrete",
           "blue": "light_blue_terracotta", "pink": "pink_terracotta", "ochre": "yellow_terracotta"},
    base="cut_red_sandstone", trim="cut_sandstone", trim_mat="smooth_sandstone", roof="smooth_sandstone", floor="acacia",
    pave="smooth_sandstone", door_wood="dark_oak", window="grille", band=True, cornice=True,
    awning=("orange", "white"), lamp="iron_bars", sign="orange")

# Britain: Georgian and early Victorian brick terraces with white sash frames and stone dressings, stucco Regency
# crescents with iron balconies, slate roofs, chimney stacks on every party wall
BRITISH = Kit(
    "british",
    walls={"brick": "bricks", "yellow": "smooth_sandstone", "stucco": "white_terracotta", "stone": "calcite",
           "dark": "brown_terracotta", "grey": "stone_bricks"},
    base="stone_bricks", trim="smooth_quartz", trim_mat="smooth_quartz", roof="deepslate_tile", floor="oak",
    pave="stone_bricks", door_wood="dark_oak", window="frame", band=False, cornice=True,
    awning=("green", "white"), lamp="polished_blackstone_wall", sign="red", feat={"chimney": "bricks"})

# Habsburg lands (Vienna, Prague, Budapest, Salzburg, Graz): Schoenbrunn-yellow and white render with white
# window surrounds and green shutters, baroque burgher gables, steep tiled roofs; whitewashed Hungarian village houses
AUSTRIAN = Kit(
    "austrian",
    walls={"yellow": "yellow_terracotta", "white": "white_terracotta", "pink": "pink_terracotta", "cream": "smooth_sandstone",
           "green": "lime_terracotta", "lime": "white_concrete", "grey": "light_gray_concrete"},
    base="polished_andesite", trim="smooth_quartz", trim_mat="smooth_quartz", roof="deepslate_tile", floor="oak",
    pave="polished_andesite", door_wood="dark_oak", window="surround", shutters="warped_trapdoor", band=True,
    cornice=True, awning=("red", "white"), lamp="polished_blackstone_wall", sign="red", feat={"chimney": "bricks"})

# Spain: whitewashed Andalusian houses with iron rejas and flower balconies, Madrid ochre and red tenements with iron
# balconies on every floor, Castilian arcaded plazas in brick and stone; low terracotta roofs
SPANISH = Kit(
    "spanish",
    walls={"white": "white_concrete", "ochre": "yellow_terracotta", "red": "red_terracotta", "brick": "bricks",
           "stone": "smooth_sandstone", "sienna": "orange_terracotta"},
    base="smooth_sandstone", trim="smooth_quartz", trim_mat="smooth_quartz", roof="granite", floor="oak",
    pave="smooth_sandstone", door_wood="dark_oak", window="surround", balcony="iron", band=True, cornice=True,
    awning=("red", "yellow"), lamp="iron_bars", sign="yellow", feat={"grille_ground": True})

KITS = {k.name: k for k in (LOW_COUNTRIES, FRENCH, CENTRAL_EUROPEAN, MEDITERRANEAN, ANGLO_AMERICAN, EAST_ASIAN,
                            EASTERN_EUROPEAN, NORDIC, NORTH_AFRICAN, SOUTH_AMERICAN, CHINESE, INDIAN, BRITISH,
                            AUSTRIAN, SPANISH)}


def bays(w):
    """Window columns (offsets from x0) for a facade of width w."""
    fixed = {4: [1, 2], 5: [2], 6: [2, 3], 7: [2, 4], 8: [2, 5], 9: [2, 4, 6], 10: [2, 4, 5, 7], 11: [2, 4, 6, 8]}
    if w in fixed:
        return fixed[w]
    n = (w - 3) // 2
    start = (w - (2 * n - 1)) // 2
    return [start + 2 * i for i in range(n)]


# ---------------------------------------------------------------- facade pieces

def window(b, kit, x, y, z, out=1, tall=2, side=None, kind=None, frame=None, frame_mat=None):
    """A window at (x, y..y+tall-1, z) in a wall whose outside is at z+out (out=+1 front, -1 back).
    kind: lintel / frame / surround (lintel + sill), arched (a little arch of trim stairs outside), carved (Russian
    nalichnik: sill, side boards and a pointed cap, in `frame`), grille (iron bars in front), plain."""
    kind = kind or kit.window
    frame = frame or kit.trim
    fmat = frame_mat or kit.trim_mat
    for k in range(tall):
        b.set(x, y + k, z, kit.glass)
    face = "south" if out > 0 else "north"
    if kind in ("frame", "surround", "grille"):
        b.set(x, y + tall, z, frame)                                        # lintel
    if kind in ("surround", "frame", "grille"):
        slab(b, x, y - 1, z + out, fmat, top=True)                          # sill
    if kind == "grille":
        for k in range(tall):
            b.set(x, y + k, z + out, "iron_bars")
    if kind == "arched":
        b.set(x, y + tall, z, frame)
        stairs(b, x - 1, y + tall, z + out, fmat, "east", half="top")
        stairs(b, x + 1, y + tall, z + out, fmat, "west", half="top")
        slab(b, x, y + tall, z + out, fmat, top=True)
        slab(b, x, y - 1, z + out, fmat, top=True)
    if kind == "carved":
        slab(b, x, y - 1, z + out, fmat, top=True)
        if fmat in WOOD_SET:
            for k in range(tall):
                for sx, f in ((x - 1, "west"), (x + 1, "east")):
                    b.set(sx, y + k, z + out, fmat + "_trapdoor", facing=f, half="bottom", open=True, powered=False,
                          waterlogged=False)
        stairs(b, x - 1, y + tall, z + out, fmat, "east")
        stairs(b, x + 1, y + tall, z + out, fmat, "west")
        b.set(x, y + tall, z + out, full(fmat))
        slab(b, x, y + tall + 1, z + out, fmat)


WOOD_SET = ("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "crimson", "warped")


def side_window(b, kit, x, y, z, out=1, tall=2):
    """A window in a side wall at x (outside at x+out)."""
    for k in range(tall):
        b.set(x, y + k, z, kit.glass)
    if kit.window in ("frame", "surround"):
        b.set(x, y + tall, z, kit.trim)


def shop_front(b, kit, x0, x1, zf, door_x, awning=True):
    """Ground-floor shop: a glazed front across the bays, a door, a banner awning above."""
    for x in range(x0 + 1, x1):
        if x == door_x:
            continue
        b.set(x, 1, zf, kit.base)
        b.set(x, 2, zf, kit.glass)
        b.set(x, 3, zf, kit.glass)
    if awning:
        cols = kit.awning
        y = 3 if kit.name == "japanese" else 4                       # noren hang under the pent roof
        for i, x in enumerate(range(x0 + 1, x1)):
            wall_banner(b, x, y, zf + 1, cols[i % 2], "south")


# ---------------------------------------------------------------- tops

def top_flat(b, kit, x0, x1, zb, zf, H, colour, terrace=True):
    """Flat roof with a parapet, a cornice and (optionally) a roof terrace with plants."""
    for x in range(x0 + 1, x1):
        for z in range(zb + 1, zf):
            b.set(x, H, z, "smooth_stone")
    for x in range(x0, x1 + 1):
        for z in (zb, zf):
            b.set(x, H + 1, z, kit.trim)
    for z in range(zb, zf + 1):
        b.set(x0, H + 1, z, kit.trim)
        b.set(x1, H + 1, z, kit.trim)
    if kit.cornice:
        for x in range(x0, x1 + 1):
            stairs(b, x, H, zf + 1, kit.trim_mat, "north", half="top")
    if terrace:
        for x in range(x0 + 1, x1, 2):
            b.set(x, H + 2, zf, "potted_red_tulip" if x % 4 == 1 else "potted_fern")
        b.set(x1 - 1, H + 1, zb + 1, "brick_wall")
        b.set(x1 - 1, H + 2, zb + 1, "brick_wall")


def top_mansard(b, kit, x0, x1, zb, zf, H, colour, dormers=None):
    """French mansard: a steep stair ring, a set-back slate ring with dormer windows, an upper ring, a flat cap."""
    m = kit.roof
    stair_ring(b, x0, x1, zb, zf, H + 1, m)
    for x in range(x0 + 1, x1):
        for z in (zb + 1, zf - 1):
            b.set(x, H + 2, z, full(m))
    for z in range(zb + 1, zf):
        b.set(x0 + 1, H + 2, z, full(m))
        b.set(x1 - 1, H + 2, z, full(m))
    stair_ring(b, x0 + 2, x1 - 2, zb + 2, zf - 2, H + 3, m)
    for x in range(x0 + 3, x1 - 2):
        for z in range(zb + 3, zf - 2):
            slab(b, x, H + 4, z, m)
    if x1 - x0 < 6:
        for x in range(x0 + 3, x1 - 2):
            for z in range(zb + 3, zf - 2):
                b.set(x, H + 3, z, full(m))
    for x in (dormers if dormers is not None else bays(x1 - x0 + 1)):
        for z, f in ((zf - 1, "north"), (zb + 1, "south")):
            b.set(x0 + x, H + 2, z, kit.glass)
            stairs(b, x0 + x, H + 3, z, kit.trim_mat, f)
    # chimney stacks on the side walls
    for xc in (x0, x1):
        zc = (zb + zf) // 2
        for y in range(H + 1, H + 5):
            b.set(xc, y, zc, "bricks")
        b.set(xc, H + 5, zc, "brick_slab", type="bottom", waterlogged=False)


def top_eaves(b, kit, x0, x1, zb, zf, H, colour, dormers=True, mat=None):
    """Pitched roof with the ridge along the street, eaves overhanging front and back, optional dormers."""
    m = mat or kit.roof
    wallb = kit.wall(colour)
    gable_roof(b, x0, x1, zb - 1, zf + 1, H + 1, mat=m, gable=wallb)
    w = x1 - x0 + 1
    if dormers and w >= 7:
        xs = [x0 + w // 2] if w < 12 else [x0 + 3, x1 - 3]
        for x in xs:
            for xx in (x - 1, x + 1):
                b.set(xx, H + 2, zf, kit.trim)
            b.set(x, H + 2, zf, kit.glass)
            for xx in (x - 1, x, x + 1):
                slab(b, xx, H + 3, zf, m)
    # attic window in the gable ends is left out: row houses touch their neighbours there


def top_gable_front(b, kit, x0, x1, zb, zf, H, colour, gable="step"):
    """Street-facing gable (Low Countries step/bell gable, or a plain front gable). The front wall rises
    above the roof behind it."""
    m = kit.roof
    wallb = kit.wall(colour)
    w = x1 - x0 + 1
    rows = (w + 1) // 2
    if gable == "plain":
        gable_roof_z(b, x0, x1, zb, zf + 1, H + 1, mat=m, gable=wallb)
        c = x0 + w // 2
        if w % 2 == 1 and rows >= 3:
            b.set(c, H + 2, zf, kit.glass)
            b.set(c, H + 3, zf, kit.trim)
        return
    gable_roof_z(b, x0, x1, zb, zf - 1, H + 1, mat=m, gable=wallb)
    if gable == "step":
        inset = lambda i: 2 * (i // 2)                          # noqa: E731
    else:                                                       # bell / neck gable: shoulders, then a neck
        inset = lambda i: 0 if i < 2 else min(2, (w - 3) // 2)  # noqa: E731
    top_row = rows
    for i in range(top_row + 1):
        a, c = x0 + inset(i), x1 - inset(i)
        if a > c:
            break
        for x in range(a, c + 1):
            b.set(x, H + 1 + i, zf, wallb)
    if gable == "step":
        for i in range(top_row + 1):
            a, c = x0 + inset(i), x1 - inset(i)
            na, nc = x0 + inset(i + 1), x1 - inset(i + 1)
            if a > c:
                break
            if i == top_row or na > a:
                for x in list(range(a, min(na, c + 1))) + list(range(max(nc + 1, a), c + 1)):
                    slab(b, x, H + 2 + i, zf, kit.trim_mat)
                if i == top_row:
                    for x in range(max(a, na), min(c, nc) + 1):
                        slab(b, x, H + 2 + i, zf, kit.trim_mat)
    else:
        n = min(2, (w - 3) // 2)
        for x, f in ((x0, "east"), (x0 + 1, "east"), (x1, "west"), (x1 - 1, "west")):
            if x0 + n > x or x > x1 - n:
                stairs(b, x, H + 3, zf, kit.trim_mat, f)
        a, c = x0 + n, x1 - n
        yt = H + 2 + top_row
        stairs(b, a, yt, zf, kit.trim_mat, "east")
        stairs(b, c, yt, zf, kit.trim_mat, "west")
        for x in range(a + 1, c):
            b.set(x, yt, zf, kit.trim)
        if c - a >= 2:
            slab(b, (a + c) // 2, yt + 1, zf, kit.trim_mat)
    # attic window(s) in the gable
    if top_row >= 3:
        cx = x0 + w // 2
        for x in ([cx] if w % 2 else [cx - 1, cx]):
            b.set(x, H + 2, zf, kit.glass)


def top_hip(b, kit, x0, x1, zb, zf, H, mat=None):
    """Hipped roof over the whole house, overhanging one block all round."""
    sx = b.size[0]
    hip_roof(b, x0 - 1 if x0 > 0 else x0, x1 + 1 if x1 + 1 < sx else x1, zb - 1, zf + 1, H + 1, mat=mat or kit.roof)


def top_low(b, kit, x0, x1, zb, zf, H, mat=None):
    """Low-pitched tile roof (Mediterranean, colonial): an overhanging ring of tiles and a nearly flat field."""
    m = mat or kit.roof
    sx = b.size[0]
    stair_ring(b, x0 - 1 if x0 > 0 else x0, x1 + 1 if x1 + 1 < sx else x1, zb - 1, zf + 1, H + 1, m)
    for x in range(x0, x1 + 1):
        for z in range(zb, zf + 1):
            slab(b, x, H + 1, z, m)
    for x in range(x0 + 1, x1):
        for z in range(zb + 1, zf):
            slab(b, x, H + 1, z, m, top=False)
    if x1 - x0 >= 4 and zf - zb >= 4:
        for x in range(x0 + 2, x1 - 1):
            for z in range(zb + 2, zf - 1):
                slab(b, x, H + 2, z, m)
        stair_ring(b, x0 + 1, x1 - 1, zb + 1, zf - 1, H + 1, m)


TOPS = {"flat": top_flat, "mansard": top_mansard, "eaves": top_eaves}


def top_height(top, w, d):
    """Extra template height a top needs above H."""
    if top in ("flat", "terrace"):
        return 3
    if top == "mansard":
        return 6
    if top == "eaves":
        return (d + 2) // 2 + 2
    if top == "hip":
        return (min(w, d) + 2) // 2 + 3
    if top == "low":
        return 4
    return (w + 1) // 2 + 4


# ---------------------------------------------------------------- the engine

KIT_ATTRS = ("base", "trim", "trim_mat", "roof", "floor", "pave", "door_wood", "window", "shutters", "balcony", "band",
             "cornice", "glass", "awning", "lamp", "sign")


def dress(kit, f):
    """The kit with a building's feature overrides applied (roof, trim, window, shutters...)."""
    if not any(k in f for k in KIT_ATTRS):
        return kit
    k2 = copy.copy(kit)
    for a in KIT_ATTRS:
        if a in f:
            setattr(k2, a, f[a])
    return k2


def _replace(b, x, y, z, old, new, **props):
    e = b.blocks.get((x, y, z))
    if e is not None and e[0] == "minecraft:" + old:
        b.set(x, y, z, new, **props)


def townhouse(b, kit, x0, w, zb, d, floors, colour, top="eaves", ground="door", door_at=None, interior="home",
              seed=0, wall_override=None, feat=None):
    """One house of a row. Returns (H, door_x).

    feat: facade features on top of the kit's own (kit.feat), from period photos of each culture:
      wall: wall block            logs: log block (log walls, corner posts in log_corner)
      rustic: ground-floor block  pilasters: block between the bays     corner: corner-post block
      timber / timber_mat: half-timbering (posts, beams, jetty course; timber_upper: upper floors only)
      win: window kind (lintel, frame, surround, arched, carved, grille, plain), win_frame / win_frame_mat,
           win_tall, ribbon (continuous strip windows on the upper floors), grille_ground (bars downstairs)
      balcony: iron / wood (covered wooden gallery) / mashrabiya, balcony_floors, balcony_mat
      arcade: column block (an arcade in front of the ground floor with a deck above)
      hoist (Dutch hoist beam), chimney (block), canopy (door canopy material), cumba (Ottoman bay window)
      and any kit attribute (roof, trim, shutters, base, window, door_wood, band, cornice, ...)
    """
    f = dict(kit.feat)
    f.update(feat or {})
    kit = dress(kit, f)
    x1, zf = x0 + w - 1, zb + d - 1
    H = 4 * floors
    wallb = wall_override or f.get("wall") or f.get("logs") or kit.wall(colour)
    if wallb != kit.wall(colour):               # gables and tops use the same wall
        kit = copy.copy(kit)
        kit.walls = dict(kit.walls, **{colour: wallb})
    cols = f.get("cols") or bays(w)
    # shell
    if f.get("logs"):
        lg = f["logs"]
        for y in range(1, H + 1):
            b.fill(x0, y, zb, x1, y, zb, lg, axis="x")
            b.fill(x0, y, zf, x1, y, zf, lg, axis="x")
            b.fill(x0, y, zb, x0, y, zf, lg, axis="z")
            b.fill(x1, y, zb, x1, y, zf, lg, axis="z")
        for (x, z) in ((x0, zb), (x1, zb), (x0, zf), (x1, zf)):
            b.fill(x, 1, z, x, H, z, f.get("log_corner", lg), axis="y")
        wallb = lg
    else:
        b.walls(x0, 1, zb, x1, H, zf, wallb)
    b.walls(x0, 1, zb, x1, 1, zf, kit.base)
    if f.get("rustic"):
        b.walls(x0, 1, zb, x1, 3, zf, f["rustic"])
    if kit.name == "japanese":
        b.walls(x0, 1, zb, x1, 3, zf, kit.walls["board"])
    b.air(x0 + 1, 1, zb + 1, x1 - 1, H - 1, zf - 1)
    b.fill(x0 + 1, 0, zb + 1, x1 - 1, 0, zf - 1, full(kit.floor))
    for k in range(1, floors + 1):
        b.fill(x0 + 1, 4 * k, zb + 1, x1 - 1, 4 * k, zf - 1, full(kit.floor))
    # floor bands, corner posts, pilasters
    if kit.band and not f.get("timber"):
        for k in range(1, floors):
            for x in range(x0, x1 + 1):
                b.set(x, 4 * k, zf, kit.trim)
    if f.get("rustic") and not kit.band:
        for x in range(x0, x1 + 1):
            b.set(x, 4, zf, kit.trim)
    if kit.name == "british" and wallb.endswith("_planks"):     # white corner boards on clapboard only
        for x in (x0, x1):
            b.fill(x, 2, zf, x, H, zf, kit.trim)
    if f.get("corner"):
        for x in (x0, x1):
            b.fill(x, 2, zf, x, H, zf, f["corner"])
            b.fill(x, 2, zb, x, H, zb, f["corner"])
    if f.get("pilasters"):
        y0 = 5 if (ground == "shop" or f.get("rustic") or f.get("arcade")) else 2
        mids = [x0 + (cols[i] + cols[i + 1]) // 2 for i in range(len(cols) - 1) if cols[i + 1] - cols[i] >= 2]
        for x in [x0, x1] + mids[::2]:
            b.fill(x, y0, zf, x, H - 1, zf, f["pilasters"])
    tb = f.get("timber")
    if tb:
        start = 5 if f.get("timber_upper") else 1
        mids = [x0 + (cols[i] + cols[i + 1]) // 2 for i in range(len(cols) - 1) if cols[i + 1] - cols[i] >= 2]
        for zz in (zf, zb):
            for x in [x0, x1] + mids:
                b.fill(x, start, zz, x, H, zz, tb, axis="y")
            for k in range(1, floors + 1):
                if 4 * k >= start - 1:
                    b.fill(x0, 4 * k, zz, x1, 4 * k, zz, tb, axis="x")
        for xx in (x0, x1):
            b.fill(xx, start, (zb + zf) // 2, xx, H, (zb + zf) // 2, tb, axis="y")
            for k in range(1, floors + 1):
                if 4 * k >= start - 1:
                    b.fill(xx, 4 * k, zb, xx, 4 * k, zf, tb, axis="z")
        for k in range(1 if start == 1 else 2, floors):           # the jetty: a beam course standing out
            for x in range(x0, x1 + 1):
                stairs(b, x, 4 * k, zf + 1, f.get("timber_mat", "dark_oak"), "north", half="top")
    # ladder in the back corner, with openings in the floors
    lx, lz = x1 - 1, zb + 1
    for k in range(1, floors):
        b.set(lx, 4 * k, lz, "air")
    ladder(b, lx, 1, H - 1, lz, "south")
    if top not in ("flat", "terrace", "low"):
        b.set(lx, H, lz, "air")
        ladder(b, lx, H, H, lz, "south")
    # windows
    door_x = x0 + (door_at if door_at is not None else (1 if w <= 6 else cols[0] - 1 if cols[0] > 1 else 1))
    if door_x in [x0 + c for c in cols]:
        door_x = x0 + 1
    if f.get("door_side"):                      # door in the east side wall (izba, farmhouse): none in front
        door_x = -10
    bal = f.get("balcony", "iron" if kit.balcony else None)
    bal_floors = f.get("balcony_floors") or ([1, floors - 1] if floors >= 3 else [1] if bal in ("wood", "mashrabiya") and floors >= 2 else [])
    tall = f.get("win_tall", 2)
    frame = f.get("win_frame") or tb
    fmat = f.get("win_frame_mat") or (f.get("timber_mat", "dark_oak") if tb else None)
    for k in range(floors):
        y = 4 * k + 2
        if f.get("ribbon") and (k > 0 or ground != "shop"):
            for x in range(x0 + 1, x1):
                if k == 0 and abs(x - door_x) < 2:
                    continue
                for t in range(2):
                    b.set(x, y + t, zf, kit.glass)
                    b.set(x, y + t, zb, kit.glass)
            for x in range(x0, x1 + 1):
                slab(b, x, y - 1, zf + 1, kit.trim_mat, top=True)
            continue
        for c in cols:
            x = x0 + c
            if k == 0 and ground == "shop":
                continue
            if k == 0 and abs(x - door_x) < 1:
                continue
            sides = None
            if kit.shutters:
                sides = [sx for sx in (x - 1, x + 1) if sx - x0 not in cols and x0 < sx < x1 and not (k == 0 and sx == door_x)]
            kind = "grille" if (k == 0 and f.get("grille_ground")) else None
            if bal in ("iron", "wood") and k in bal_floors and (kit.name == "french" or bal == "wood"):
                for kk in range(3):
                    b.set(x, 4 * k + 1 + kk, zf, kit.glass)
            else:
                window(b, kit, x, 4 * k + 1 if tall >= 3 else y, zf, out=1, tall=min(tall, 3), side=sides, kind=kind,
                       frame=frame, frame_mat=fmat)
            window(b, kit, x, y, zb, out=-1, frame=frame, frame_mat=fmat,
                   kind="frame" if (kind or kit.window) in ("carved", "arched", "grille") else None)
        if bal == "iron" and k in bal_floors:
            xs = range(x0, x1 + 1) if kit.name in ("french", "russian") else [x0 + c for c in cols]
            for x in xs:
                slab(b, x, 4 * k, zf + 1, kit.trim_mat, top=True)
                b.set(x, 4 * k + 1, zf + 1, "iron_bars")
        if bal == "wood" and k in bal_floors:
            bm = f.get("balcony_mat", "dark_oak")
            for x in range(x0, x1 + 1):
                slab(b, x, 4 * k, zf + 1, bm, top=True)
                b.set(x, 4 * k + 1, zf + 1, bm + "_fence")
                if 4 * k + 4 <= H:
                    stairs(b, x, 4 * k + 4, zf + 1, kit.roof, "north")
            for x in (x0, x1):
                b.fill(x, 4 * k + 2, zf + 1, x, 4 * k + 3, zf + 1, bm + "_fence")
        if bal == "mashrabiya" and k in bal_floors:
            bm = f.get("balcony_mat", "spruce")
            for c in cols[len(cols) // 2: len(cols) // 2 + 1]:
                x = x0 + c
                for xx in (x - 1, x, x + 1):
                    slab(b, xx, 4 * k + 1, zf + 1, bm, top=True)
                    b.set(xx, 4 * k + 2, zf + 1, bm + "_fence")
                    b.set(xx, 4 * k + 3, zf + 1, bm + "_fence")
                    slab(b, xx, 4 * k + 4, zf + 1, bm)
    # Ottoman cumba: a closed timber bay window on brackets, centred on the upper floors, its own little tiled roof
    if f.get("cumba") and floors >= 2:
        cmat = f.get("cumba_mat", "spruce")
        cx = x0 + w // 2
        for k in range(1, floors):
            yb = 4 * k
            for x in (cx - 1, cx, cx + 1):
                stairs(b, x, yb, zf + 1, cmat, "north", half="top")
                b.set(x, yb + 1, zf + 1, full(cmat))
                for t in (2, 3):
                    if x == cx:
                        b.set(x, yb + t, zf + 1, kit.glass)
                    else:
                        b.set(x, yb + t, zf + 1, "stripped_" + cmat + "_log", axis="y")
                stairs(b, x, yb + 4, zf + 1, kit.roof, "north")
            b.set(cx, yb + 2, zf, kit.glass)
            b.set(cx, yb + 3, zf, kit.glass)
    # Japanese: a tiled pent roof over the ground floor, lattice in front of the upper windows
    if kit.name == "japanese" and floors >= 2:
        for x in range(x0, x1 + 1):
            stairs(b, x, 4, zf + 1, kit.roof, "north")
        for k in range(1, floors):
            for c in cols:
                b.set(x0 + c, 4 * k + 2, zf + 1, "spruce_fence")
    # ground floor
    if ground == "shop":
        shop_front(b, kit, x0, x1, zf, door_x, awning=not f.get("arcade"))
    if f.get("door_side"):
        door(b, x1, 1, zf - 2, facing="east", wood=kit.door_wood)
        if f.get("canopy"):
            for z in (zf - 3, zf - 2, zf - 1):
                stairs(b, x1 + 1, 3, z, f["canopy"], "west")
    else:
        door(b, door_x, 1, zf, facing="south", wood=kit.door_wood)
        if kit.window != "timber":
            b.set(door_x, 3, zf, kit.glass)
    if f.get("canopy") and not f.get("door_side"):
        for x in (door_x - 1, door_x, door_x + 1):
            stairs(b, x, 3, zf + 1, f["canopy"], "north")
    if f.get("arcade"):
        col = f["arcade"]
        am = f.get("arcade_mat", kit.trim_mat)
        zc = zf + 2
        posts = sorted({x0, x1} | set(range(x0, x1 + 1, 3)))
        for x in range(x0, x1 + 1):
            if x in posts:
                b.fill(x, 1, zc, x, 3, zc, col)
            elif x - 1 in posts:
                stairs(b, x, 3, zc, am, "west", half="top")
            elif x + 1 in posts:
                stairs(b, x, 3, zc, am, "east", half="top")
            else:
                slab(b, x, 3, zc, am, top=True)
            b.set(x, 4, zf + 1, full(am))
            b.set(x, 4, zc, full(am))
            slab(b, x, 5, zc, am)
    # top
    if top == "flat" or top == "terrace":
        top_flat(b, kit, x0, x1, zb, zf, H, colour, terrace=(top == "terrace"))
    elif top == "mansard":
        top_mansard(b, kit, x0, x1, zb, zf, H, colour)
    elif top == "eaves":
        top_eaves(b, kit, x0, x1, zb, zf, H, colour, dormers=(kit.name != "japanese" and f.get("dormers", True)))
    elif top == "hip":
        top_hip(b, kit, x0, x1, zb, zf, H)
    elif top == "low":
        top_low(b, kit, x0, x1, zb, zf, H)
    elif top in ("step", "bell", "plain"):
        top_gable_front(b, kit, x0, x1, zb, zf, H, colour, gable=top)
    if kit.cornice and top in ("step", "bell", "plain", "mansard", "hip") and kit.name != "dutch":
        for x in range(x0, x1 + 1):
            stairs(b, x, H, zf + 1, kit.trim_mat, "north", half="top")
    # half-timbered gable: king post and collar beam
    if tb and top == "plain":
        cx = x0 + w // 2
        for y in range(H + 1, H + 2 + (w + 1) // 2):
            _replace(b, cx, y, zf, wallb, tb, axis="y")
        for x in range(x0, x1 + 1):
            _replace(b, x, H + 2, zf, wallb, tb, axis="x")
    if f.get("hoist") and top in ("step", "bell", "plain"):
        cx = x0 + w // 2
        yh = H + (w + 1) // 2
        b.set(cx, yh, zf + 1, "dark_oak_fence")
        b.set(cx, yh - 1, zf + 1, "chain", axis="y", waterlogged=False)
    if f.get("chimney") and top not in ("flat", "terrace"):
        cx, cz = x1 - 1 if w > 4 else x1, zb + 1
        ytop = max([y for y in range(H + 1, b.size[1]) if solid_at(b, cx, y, cz)] or [H])
        for y in range(H + 1, min(ytop + 3, b.size[1])):
            b.set(cx, y, cz, f["chimney"])
    # declare the rooms for the leak check
    b.room(x0 + 1, 1, zb + 1, x1 - 1, H - 1, zf - 1)
    if top not in ("flat", "terrace", "low"):
        b.attic(x0 + 1, x1 - 1, zb + 1, zf - 1, H + 1)
    # interior
    if interior == "home":
        furnish_home(b, kit, x0, x1, zb, zf, floors, door_x, seed)
    return H, door_x


def furnish_home(b, kit, x0, x1, zb, zf, floors, door_x, seed):
    wood = kit.floor
    for k in range(floors):
        y = 4 * k + 1
        cx = (x0 + x1) // 2
        cz = (zb + zf) // 2
        if k == 0:
            b.set(x0 + 1, y, zb + 1, "barrel", facing="up", open=False)
            b.set(x0 + 1, y, zb + 2, "crafting_table")
            table(b, cx, y, cz, wood)
            chair(b, cx, y, cz + 1, "south", wood)
        else:
            if (k + seed) % 2:
                bed(b, x0 + 1, y, zb + 2, "north", ["white", "light_gray", "brown", "red"][(k + seed) % 4])
                b.set(x0 + 2, y, zb + 1, "bookshelf") if x0 + 2 < x1 - 1 else None
            else:
                b.set(x0 + 1, y, zb + 1, "bookshelf")
                b.set(x0 + 1, y, zb + 2, "bookshelf")
                table(b, cx, y, cz, wood)
            b.set(cx, y, zf - 1, ["brown_carpet", "red_carpet", "gray_carpet", "green_carpet"][(k + seed) % 4])
        hang_lantern(b, cx, 4 * k + 3, cz + (1 if cz + 1 < zf else 0))


def pavement(b, kit, x0, x1, z0, z1):
    b.fill(x0, 0, z0, x1, 0, z1, kit.pave)


def ground_fill(b, block="grass_block"):
    """Fill every empty foundation cell (y=0) so placing the building never digs holes."""
    sx, _, sz = b.size
    for x in range(sx):
        for z in range(sz):
            if not solid_at(b, x, 0, z):
                b.set(x, 0, z, block)


def row(kit, units, d=10, ground_kinds=None, front=2, seed=0):
    """A row of townhouses. units: list of (width, floors, colour, top[, ground[, features]])."""
    W = sum(u[1] if u[0] == "gap" else u[0] for u in units)
    hmax = max(4 * u[1] + top_height(u[3], u[0], d) for u in units if u[0] != "gap")
    b = B(W, hmax + 1, 1 + d + front)
    zb = 1
    pavement(b, kit, 0, W - 1, 0, d + front)
    x = 0
    for i, u in enumerate(units):
        if u[0] == "gap":                       # a yard between detached houses: picket fence and a tree
            gw = u[1]
            for xx in range(x, x + gw):
                b.fill(xx, 0, zb, xx, 0, zb + d - 1, "grass_block")
                b.set(xx, 1, zb + d - 1, u[2] if len(u) > 2 else "spruce_fence")
            x += gw
            continue
        w, floors, colour, top = u[:4]
        ground = u[4] if len(u) > 4 and u[4] else "door"
        townhouse(b, kit, x, w, zb, d, floors, colour, top, ground=ground, seed=seed + i, feat=u[5] if len(u) > 5 else None)
        x += w
    # street furniture in front
    lamp_post(b, 0, 1, d + front, post=kit.lamp) if kit.lamp != "iron_bars" else None
    ground_fill(b, kit.pave)
    return b

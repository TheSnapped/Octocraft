"""Native dwellings of the mid-19th century, one style per people or region, from ethnographic photographs and
museum reconstructions (Desktop/OCTOCRAFT MAIN/references; nothing copied). Each style has a town hall (the
council house or chief's lodge, with the town registry and the store) and three dwellings.

  plains      Lakota, Cheyenne, Comanche: painted hide tipis, a great council tipi, drying racks
  woodland    Anishinaabe and Algonquian wigwams of birch bark; the Haudenosaunee longhouse as the council house
  northwest   Haida and Tlingit cedar plank houses with carved and painted house posts (totem poles)
  pueblo      Hopi and Rio Grande pueblos: terraced adobe with ladders and vigas, a round kiva
  southeast   Seminole chickees: thatched platforms on posts, open-sided
  arctic      Inuit snow houses with entrance tunnels; a skin summer tent
  zulu        beehive huts (iqhugwane) round a cattle kraal (isibaya)
  maasai      loaf-shaped manyatta houses of mud and dung inside a thorn boma
  maori       whare with carved bargeboards, the wharenui as the meeting house, a palisaded pa
  amazon      the maloca, the great communal house thatched to the ground; small palm huts
  mapuche     the ruka: an oval thatched house, its door to the east
  polynesian  the Samoan fale: a domed oval thatch on posts over a stone platform, open sides
  sami        the turf goahti and the lavvu tent; a storehouse on a post (njalla)
  mongol      the ger: felt over a lattice wall, an orange door, the roof ring
  desert      the Bedouin black goat-hair tent and the Tuareg leather tent
  ainu        the chise: walls and roof of reed thatch, the east window for the gods
  dayak       the Borneo longhouse on stilts with its long gallery and notched-log ladder
  indian      the hill and forest peoples of India: Bengal mud huts under curved thatch, a headman's house, a granary

Front = south (+Z).
"""
import math
from structlib import B, stairs, slab, ladder, fence_x
from kits import ground_fill

STYLES = ["plains", "woodland", "northwest", "pueblo", "southeast", "arctic", "zulu", "maasai", "maori", "amazon",
          "mapuche", "polynesian", "sami", "mongol", "desert", "ainu", "dayak"]


# ---------------------------------------------------------------- shapes

def shell(b, x0, x1, y0, y1, z0, z1, inside, mat, floor=None):
    """the skin of a solid: every cell inside the shape with a neighbour outside it (sideways or above)"""
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                if not inside(x, y, z):
                    continue
                edge = any(not inside(x + dx, y + dy, z + dz) for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, 1, 0)))
                if edge:
                    b.set(x, y, z, mat(x, y, z) if callable(mat) else mat)
    if floor:
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if inside(x, y0, z):
                    b.set(x, y0 - 1, z, floor)


def cone(b, cx, cz, y0, r, h, mat, floor=None):
    """a cone (a tipi, a lavvu, a goahti): radius r at y0 to a point h higher"""
    def inside(x, y, z):
        if y < y0 or y >= y0 + h: return False
        rr = r * (1 - (y - y0) / h) + 0.35
        return math.hypot(x - cx, z - cz) <= rr
    shell(b, cx - r - 1, cx + r + 1, y0, y0 + h, cz - r - 1, cz + r + 1, inside, mat, floor)


def dome(b, cx, cz, y0, rx, rz, h, mat, floor=None, wall=0):
    """a dome over an ellipse (a wigwam, an igloo, a beehive hut, a maloca); wall: straight sides first"""
    def inside(x, y, z):
        if y < y0: return False
        t = max(0.0, (y - y0 - wall) / max(1, h - wall))
        if t > 1: return False
        k = math.sqrt(max(0.0, 1 - t * t))
        return ((x - cx) / (rx * k + 0.45)) ** 2 + ((z - cz) / (rz * k + 0.45)) ** 2 <= 1
    shell(b, int(cx - rx - 2), int(cx + rx + 2), y0, y0 + h + 1, int(cz - rz - 2), int(cz + rz + 2), inside, mat, floor)


def door_cut(b, x, y, z, h=2, w=1, depth=3):
    """an opening in a shell at the front: at least two high (a player can't crawl), and cut a few blocks
    inward too, so a curved or thick wall (a dome's shoulder, a tunnel) doesn't close it again behind
    (entrancecheck.py walks every building)"""
    h = max(h, 2)
    sx, _, sz = b.size
    along_z = min(z, sz - 1 - z) <= min(x, sx - 1 - x)
    step = (-1 if z >= sz / 2 else 1) if along_z else (-1 if x >= sx / 2 else 1)
    for k in range(depth):
        for dx in range(w):
            for dy in range(h):
                if along_z:
                    b.set(x + dx, y + dy, z + k * step, "air")
                else:
                    b.set(x + k * step, y + dy, z + dx, "air")
    b.opening(x, y, z, x + w - 1, y + h - 1, z)


def fire(b, x, z, y=1):
    b.set(x, y, z, "campfire", lit=True, facing="north", signal_fire=False, waterlogged=False)


def post(b, x, z, y0, y1, mat="stripped_spruce_log"):
    if "log" in mat or "wood" in mat or "stem" in mat:
        b.fill(x, y0, z, x, y1, z, mat, axis="y")
    else:
        b.fill(x, y0, z, x, y1, z, mat)


def rack(b, x0, x1, z, y=1, wood="spruce"):
    """a drying rack: two posts, a pole, hides or fish hung on it"""
    post(b, x0, z, y, y + 1, wood + "_fence")
    post(b, x1, z, y, y + 1, wood + "_fence")
    fence_x(b, x0, x1, y + 2, z, wood + "_fence")


def palisade(b, x0, x1, z0, z1, h=3, mat="stripped_spruce_log", gate=None):
    for x in range(x0, x1 + 1):
        for z in (z0, z1):
            if gate and z == z1 and abs(x - gate) <= 1:
                continue
            post(b, x, z, 1, h, mat)
    for z in range(z0, z1 + 1):
        for x in (x0, x1):
            post(b, x, z, 1, h, mat)


def ground(b, mat="grass_block", inner=None, box=None):
    if inner and box:
        x0, z0, x1, z1 = box
        b.fill(x0, 0, z0, x1, 0, z1, inner)
    ground_fill(b, mat)


def registry(b, x, y, z, crate_dx=2):
    """the council house's desk and store"""
    b.set(x, y, z, "octocraft:town_registry", facing="south")
    b.set(x + crate_dx, y, z, "octocraft:supply_crate")


def new(sx, sy, sz):
    b = B(sx, sy, sz)
    b.open_air = True              # tents and huts: open doorways, smoke holes, open sides
    return b


# ---------------------------------------------------------------- plains: tipis

def tipi(b, cx, cz, r, h, hide="white_terracotta", band=None, poles="spruce_fence"):
    def mat(x, y, z):
        if band and y in band[0]:
            return band[1]
        return hide
    cone(b, cx, cz, 1, r, h, mat, floor=None)
    for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):                 # the pole tips out of the smoke hole
        b.fill(cx + dx * 0, h + 1, cz + dz * 0, cx, h + 2, cz, poles)
    door_cut(b, cx, 1, cz + r, h=2)
    b.set(cx, 1, cz + r - 1, "air")
    fire(b, cx, cz)
    return b


def plains(kind):
    if kind == "hall":
        b = new(17, 15, 17)
        ground(b, inner="coarse_dirt", box=(2, 2, 14, 14))
        tipi(b, 8, 8, 6, 12, band=(range(2, 4), "red_terracotta"))
        registry(b, 6, 1, 6)
        return b
    b = new(11, 11, 13)
    ground(b)
    if kind == 0:
        tipi(b, 5, 5, 4, 8)
    elif kind == 1:
        tipi(b, 5, 5, 4, 8, hide="white_terracotta", band=(range(2, 3), "yellow_terracotta"))
    else:
        tipi(b, 5, 5, 4, 8, hide="light_gray_terracotta", band=(range(1, 2), "black_terracotta"))
    rack(b, 1, 6, 11)
    return b


# ---------------------------------------------------------------- woodland: wigwams, the longhouse

def woodland(kind):
    if kind == "hall":                                          # the Haudenosaunee longhouse: a barrel roof of bark
        b = new(11, 9, 25)
        ground(b, inner="coarse_dirt", box=(1, 1, 9, 23))
        def inside(x, y, z):
            if z < 2 or z > 22 or y < 1: return False
            return ((x - 5) / 4.4) ** 2 + ((y - 1) / 6.2) ** 2 <= 1
        shell(b, 0, 10, 1, 8, 2, 22, inside, lambda x, y, z: "stripped_birch_wood" if (z + y) % 4 else "birch_wood")
        door_cut(b, 5, 1, 22, h=3)
        door_cut(b, 5, 1, 2, h=3)
        for z in (7, 12, 17):
            fire(b, 5, z)
            b.set(5, 7, z, "air")                                  # smoke holes
        registry(b, 3, 1, 14)
        return b
    b = new(11, 7, 11)
    ground(b)
    rx, rz = (3.5, 3.5) if kind != 2 else (4.5, 3)
    dome(b, 5, 5, 1, rx, rz, 4, lambda x, y, z: "stripped_birch_wood" if (x + y) % 3 else "brown_mushroom_block")
    door_cut(b, 5, 1, int(5 + rz + 0.5))
    fire(b, 5, 5)
    b.set(5, 5, 5, "air")
    if kind == 1:
        rack(b, 1, 4, 10, wood="birch")
    return b


# ---------------------------------------------------------------- northwest: plank houses and poles

def totem(b, x, z, h=8):
    cols = ["stripped_spruce_log", "red_terracotta", "stripped_spruce_log", "black_terracotta", "stripped_spruce_log",
            "cyan_terracotta", "stripped_spruce_log", "red_terracotta", "stripped_spruce_log"]
    for i in range(h):
        b.set(x, 1 + i, z, cols[i % len(cols)])
    b.set(x - 1, h - 1, z, "spruce_trapdoor", facing="west", half="top", open=True, powered=False, waterlogged=False)
    b.set(x + 1, h - 1, z, "spruce_trapdoor", facing="east", half="top", open=True, powered=False, waterlogged=False)


def plank_house(b, x0, z0, w, d, H=3):
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "spruce_planks")
    b.walls(x0, 1, z0, x1, H, z1, "spruce_planks")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    from structlib import gable_roof_z
    gable_roof_z(b, x0 - 1, x1 + 1, z0, z1, H + 1, mat="spruce", gable="spruce_planks")
    cx = (x0 + x1) // 2
    door_cut(b, cx, 1, z1, h=2)
    for x in range(x0 + 1, x1, 3):                                  # painted crest across the front
        b.set(x, H, z1, "red_terracotta" if x % 2 else "black_terracotta")
    fire(b, cx, (z0 + z1) // 2)
    return cx, z1


def northwest(kind):
    if kind == "hall":
        b = new(19, 14, 19)
        ground(b, inner="gravel", box=(0, 16, 18, 18))
        cx, z1 = plank_house(b, 2, 2, 15, 13, H=4)
        totem(b, cx - 3, z1 + 2, 10)
        totem(b, cx + 3, z1 + 2, 9)
        registry(b, 4, 1, 5)
        return b
    w, d = [(11, 9), (13, 10), (9, 9)][kind]
    b = new(w + 4, 12, d + 6)
    ground(b)
    cx, z1 = plank_house(b, 2, 1, w, d)
    totem(b, cx, z1 + 2, 6 + kind)
    return b


# ---------------------------------------------------------------- pueblo: terraced adobe, the kiva

ADOBE = "terracotta"


def block_room(b, x0, z0, w, d, y0, h=3):
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, y0, z0, x1, y0 + h - 1, z1, ADOBE)
    b.fill(x0, y0 + h, z0, x1, y0 + h, z1, "smooth_sandstone")
    for x in range(x0, x1 + 1, 2):                                  # the vigas, beam ends through the wall
        b.set(x, y0 + h - 1, z1 + 1, "spruce_fence")


def pueblo(kind):
    if kind == "hall":                                            # the kiva: round, half sunk, entered by its ladder
        b = new(15, 9, 15)
        ground(b, inner="smooth_sandstone", box=(1, 1, 13, 13))
        for x in range(15):
            for z in range(15):
                d = math.hypot(x - 7, z - 7)
                if d <= 6:
                    b.set(x, 1, z, ADOBE if d > 5 else "air")
                    b.set(x, 2, z, ADOBE if d > 5 else ("smooth_sandstone" if d > 1 else "air"))
        b.fill(7, 1, 6, 7, 5, 6, "stripped_spruce_log", axis="y")       # the ladder out of the roof hatch, on its pole
        b.fill(7, 2, 7, 7, 5, 7, "ladder", facing="south", waterlogged=False)
        b.fill(7, 1, 7, 7, 1, 7, "smooth_sandstone")
        registry(b, 3, 2, 3)
        block_room(b, 0, 0, 3, 3, 1, 2)
        return b
    b = new(15, 12, 13)
    ground(b, inner="smooth_sandstone", box=(0, 0, 14, 12))
    # terraces: each storey set back from the one below
    block_room(b, 1, 1, 13, 10, 1)
    block_room(b, 1, 1, 13 if kind != 2 else 9, 6, 4)
    if kind != 1:
        block_room(b, 3, 1, 7, 3, 7)
    for i in range(2):                                              # doorways and ladders up the terraces
        door_cut(b, 4 + i * 5, 1, 10, h=2)
    for y0, z in ((1, 11), (4, 7)):
        for k in range(3):
            b.set(7, y0 + k, z, "ladder", facing="south", waterlogged=False)
    return b


# ---------------------------------------------------------------- southeast: chickees

def chickee(b, x0, z0, w, d, H=2):
    x1, z1 = x0 + w - 1, z0 + d - 1
    for x in (x0, x1):
        for z in (z0, z1, (z0 + z1) // 2):
            post(b, x, z, 1, H + 3, "stripped_jungle_log")
    b.fill(x0, H + 1, z0, x1, H + 1, z1, "jungle_planks")             # the raised floor
    from structlib import gable_roof
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 4, mat="bamboo_mosaic", gable="air")
    post(b, x0 + 1, z1, 1, H, "stripped_jungle_log")                  # the notched log up to the floor
    for k in range(H):
        b.set(x0 + 1, 1 + k, z1 + 1, "ladder", facing="south", waterlogged=False)


def southeast(kind):
    if kind == "hall":
        b = new(17, 12, 15)
        ground(b, inner="coarse_dirt", box=(1, 1, 15, 13))
        chickee(b, 2, 2, 13, 9, H=2)
        fire(b, 8, 13)
        registry(b, 4, 4, 4)
        return b
    w, d = [(7, 5), (9, 6), (6, 5)][kind]
    b = new(w + 4, 11, d + 5)
    ground(b)
    chickee(b, 2, 1, w, d)
    fire(b, 2 + w // 2, d + 3)
    return b


# ---------------------------------------------------------------- arctic: snow houses, the summer tent

def igloo(b, cx, cz, r, h):
    dome(b, cx, cz, 1, r, r, h, "snow_block", floor=None)
    for k in range(1, 3):                                         # the entrance tunnel (walk-in height)
        b.fill(cx - 1, 1, cz + r + k - 1, cx + 1, 3, cz + r + k - 1, "snow_block")
        b.fill(cx, 1, cz + r + k - 1, cx, 2, cz + r + k - 1, "air")
    door_cut(b, cx, 1, cz + r, h=2)
    b.set(cx, 2, cz - r + 1, "ice")                               # the ice window
    b.set(cx, 1, cz, "white_carpet")


def arctic(kind):
    if kind == "hall":
        b = new(17, 8, 17)
        ground(b, "snow_block")
        igloo(b, 8, 7, 5, 5)
        igloo(b, 3, 3, 2, 3)
        registry(b, 6, 1, 6)
        return b
    b = new(11, 7, 12)
    ground(b, "snow_block")
    if kind == 2:                                                 # the skin summer tent
        cone(b, 5, 5, 1, 3, 5, "brown_terracotta")
        door_cut(b, 5, 1, 8)
    else:
        igloo(b, 5, 5, 3 + kind, 3 + kind)
    return b


# ---------------------------------------------------------------- zulu: beehive huts, the kraal

def beehive(b, cx, cz, r, h, door=True):
    dome(b, cx, cz, 1, r, r, h, "hay_block")
    if door:
        door_cut(b, cx, 1, cz + r, h=1)
    b.set(cx, 0, cz, "coarse_dirt")
    b.set(cx, 1, cz, "brown_carpet")


def kraal(b, cx, cz, r, mat="oak_fence"):
    for a in range(0, 360, 6):
        x, z = round(cx + r * math.cos(math.radians(a))), round(cz + r * math.sin(math.radians(a)))
        if not (a > 75 and a < 105):                              # the gate toward the front
            b.set(x, 1, z, mat)


def zulu(kind):
    if kind == "hall":                                            # the umuzi: huts round the cattle kraal
        b = new(23, 8, 23)
        ground(b)
        kraal(b, 11, 11, 4)
        for a in range(200, 341, 35):
            beehive(b, round(11 + 8.5 * math.cos(math.radians(a))), round(11 + 8.5 * math.sin(math.radians(a))), 2, 3)
        beehive(b, 11, 3, 3, 4)                                   # the great hut at the head
        registry(b, 10, 1, 3, crate_dx=1)
        return b
    b = new(11, 7, 11)
    ground(b, inner="coarse_dirt", box=(1, 1, 9, 9))
    beehive(b, 5, 5, 3 + (kind == 1), 4)
    if kind == 2:
        beehive(b, 2, 2, 1, 2, door=False)                         # a grain store
    return b


# ---------------------------------------------------------------- maasai: manyatta inside the boma

def manyatta(b, cx, cz, rx, rz, h=3):
    dome(b, cx, cz, 1, rx, rz, h, "packed_mud", wall=1)
    door_cut(b, cx, 1, int(cz + rz + 0.5), h=1)


def maasai(kind):
    if kind == "hall":
        b = new(23, 7, 23)
        ground(b)
        for a in range(0, 360, 4):                                # the thorn fence ring
            x, z = round(11 + 10 * math.cos(math.radians(a))), round(11 + 10 * math.sin(math.radians(a)))
            if not (80 < a < 100):
                b.set(x, 1, z, "dead_bush" if a % 8 else "acacia_fence")
                if a % 8: b.set(x, 0, z, "coarse_dirt")
        for i, a in enumerate(range(210, 331, 40)):
            manyatta(b, round(11 + 6 * math.cos(math.radians(a))), round(11 + 6 * math.sin(math.radians(a))), 2.5, 1.6)
        registry(b, 10, 1, 12, crate_dx=1)
        return b
    b = new(11, 6, 9)
    ground(b, inner="coarse_dirt", box=(0, 0, 10, 8))
    manyatta(b, 5, 4, 4 + (kind == 1), 2.5)
    return b


# ---------------------------------------------------------------- maori: whare, wharenui, pa

def whare(b, x0, z0, w, d, H=2, carved=True):
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "packed_mud")
    b.walls(x0, 1, z0, x1, H, z1 - 1, "stripped_dark_oak_wood")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 2)
    from structlib import gable_roof_z
    gable_roof_z(b, x0 - 1, x1 + 1, z0 - 1, z1, H + 1, mat="dark_oak", gable="stripped_dark_oak_wood")
    cx = (x0 + x1) // 2
    if carved:                                                    # the maihi bargeboards, red ochre
        half = (w + 2) // 2
        for i in range(half):
            b.set(x0 - 1 + i, H + 1 + i, z1 + 1, "red_terracotta")
            b.set(x1 + 1 - i, H + 1 + i, z1 + 1, "red_terracotta")
        b.set(cx, H + half + 1, z1 + 1, "red_terracotta")
        post(b, x0, z1, 1, H, "red_terracotta"); post(b, x1, z1, 1, H, "red_terracotta")
    door_cut(b, cx, 1, z1 - 1, h=2)
    return cx


def maori(kind):
    if kind == "hall":
        b = new(21, 13, 23)
        ground(b)
        palisade(b, 0, 20, 0, 22, h=3, gate=10)
        whare(b, 4, 3, 13, 14, H=3)
        registry(b, 7, 1, 6)
        return b
    w, d = [(7, 9), (9, 10), (6, 7)][kind]
    b = new(w + 4, 9, d + 3)
    ground(b)
    whare(b, 2, 1, w, d, carved=kind != 2)
    if kind == 2:                                                 # a pataka, the storehouse on a post
        post(b, w + 2, d + 1, 1, 2, "stripped_dark_oak_log")
    return b


# ---------------------------------------------------------------- amazon: the maloca, palm huts

def amazon(kind):
    if kind == "hall":                                            # the maloca, thatched to the ground
        b = new(23, 14, 21)
        ground(b, inner="coarse_dirt", box=(2, 2, 20, 18))
        dome(b, 11, 10, 1, 9.5, 7.5, 11, lambda x, y, z: "hay_block" if (x + z) % 5 else "bamboo_block", wall=0)
        door_cut(b, 11, 1, 18, h=3, w=1)
        door_cut(b, 11, 1, 2, h=3, w=1)
        for x in (7, 15):
            post(b, x, 10, 1, 8, "stripped_jungle_log")
        fire(b, 11, 10)
        registry(b, 8, 1, 7)
        return b
    b = new(11, 8, 11)
    ground(b)
    for x in (2, 8):
        for z in (2, 7):
            post(b, x, z, 1, 3, "stripped_jungle_log")
    from structlib import gable_roof
    gable_roof(b, 1, 9, 1, 8, 4, mat="bamboo_mosaic", gable="air")
    if kind == 1:
        b.fill(3, 1, 2, 7, 2, 2, "bamboo_block")
    b.set(5, 1, 5, "white_wool") if kind == 2 else fire(b, 5, 5)
    return b


# ---------------------------------------------------------------- mapuche: the ruka

def mapuche(kind):
    if kind == "hall":
        b = new(21, 10, 15)
        ground(b)
        dome(b, 10, 7, 1, 8.5, 5, 7, "hay_block", wall=1)
        door_cut(b, 18, 1, 7, h=2)                                # the door to the east
        b.set(18, 1, 7, "air"); b.set(19, 1, 7, "air")
        fire(b, 10, 7)
        registry(b, 6, 1, 5)
        return b
    b = new(15, 8, 11)
    ground(b)
    dome(b, 7, 5, 1, 5.5 + kind * 0.5, 3.5, 5, "hay_block", wall=1)
    door_cut(b, 13, 1, 5, h=2, depth=4)                          # the door to the east, through the thick thatch
    fire(b, 7, 5)
    if kind == 2:
        rack(b, 1, 4, 10, wood="oak")
    return b


# ---------------------------------------------------------------- polynesian: fale

def fale(b, cx, cz, rx, rz, H=3, roof=4):
    b.fill(int(cx - rx - 1), 1, int(cz - rz - 1), int(cx + rx + 1), 1, int(cz + rz + 1), "cobblestone")       # the stone platform
    for a in range(0, 360, 45):
        x, z = round(cx + rx * math.cos(math.radians(a))), round(cz + rz * math.sin(math.radians(a)))
        post(b, x, z, 2, H + 1, "stripped_oak_log")
    def inside(x, y, z):
        if y < H + 2: return False
        t = (y - H - 2) / roof
        if t > 1: return False
        k = 1 - t ** 1.4
        return ((x - cx) / (rx * k + 1.4)) ** 2 + ((z - cz) / (rz * k + 1.4)) ** 2 <= 1
    shell(b, int(cx - rx - 3), int(cx + rx + 3), H + 2, H + 2 + roof, int(cz - rz - 3), int(cz + rz + 3), inside, "hay_block")
    b.fill(cx, 2, cz, cx, H + 2, cz, "stripped_oak_log", axis="y")   # the centre post


def polynesian(kind):
    if kind == "hall":                                            # the fale tele, the guest and council house
        b = new(19, 12, 17)
        ground(b)
        fale(b, 9, 8, 6, 5, H=3, roof=5)
        registry(b, 6, 2, 6)
        return b
    b = new(13, 10, 11)
    ground(b)
    fale(b, 6, 5, 3 + kind % 2, 2 + kind // 2, H=2, roof=4)
    return b


# ---------------------------------------------------------------- sami: goahti, lavvu, njalla

def sami(kind):
    if kind == "hall":
        b = new(15, 10, 15)
        ground(b)
        cone(b, 7, 7, 1, 5, 7, lambda x, y, z: "moss_block" if y < 4 else "rooted_dirt")
        door_cut(b, 7, 1, 12, h=2)
        b.set(7, 1, 11, "air")
        fire(b, 7, 7)
        registry(b, 5, 1, 6)
        b.set(7, 7, 7, "air")
        return b
    b = new(11, 9, 11)
    ground(b)
    if kind == 0:                                                 # the turf goahti
        cone(b, 5, 5, 1, 3, 5, lambda x, y, z: "moss_block" if y < 3 else "rooted_dirt")
    else:                                                         # the lavvu, the reindeer-herder's tent
        cone(b, 5, 5, 1, 3, 6, "light_gray_terracotta")
        b.fill(5, 7, 5, 5, 8, 5, "spruce_fence")
    door_cut(b, 5, 1, 8)
    fire(b, 5, 5)
    if kind == 2:                                                 # the njalla, a storehouse on one post
        post(b, 9, 9, 1, 2, "stripped_spruce_log")
        b.fill(8, 3, 8, 10, 4, 10, "spruce_planks")
    return b


# ---------------------------------------------------------------- mongol: the ger

def ger(b, cx, cz, r, h=2, roof=2):
    for x in range(cx - r - 1, cx + r + 2):
        for z in range(cz - r - 1, cz + r + 2):
            d = math.hypot(x - cx, z - cz)
            if r - 0.6 <= d <= r + 0.4:
                b.fill(x, 1, z, x, h, z, "white_wool")
            for k in range(roof):
                rr = r - k * r / (roof + 0.5)
                if d <= rr + 0.4 and d >= rr - 1.3:
                    b.set(x, h + 1 + k, z, "white_wool" if k < roof - 1 else "light_gray_wool")
    b.set(cx, h + roof + 1, cz, "oak_trapdoor", half="bottom", open=False, facing="north", powered=False, waterlogged=False)
    b.fill(cx, h + 1 + roof - 1, cz, cx, h + roof, cz, "light_gray_wool")
    b.set(cx, 1, cz + r, "orange_wool")                           # the painted door
    b.set(cx, 2, cz + r, "orange_wool")
    door_cut(b, cx, 1, cz + r, h=2)
    b.set(cx - 1, 1, cz + r, "orange_terracotta")


def mongol(kind):
    if kind == "hall":
        b = new(17, 9, 17)
        ground(b)
        ger(b, 8, 8, 6, h=3, roof=3)
        registry(b, 6, 1, 6)
        return b
    b = new(11, 7, 11)
    ground(b)
    ger(b, 5, 5, 3 + (kind == 1))
    if kind == 2:
        b.set(1, 1, 9, "white_wool"); b.set(1, 2, 9, "white_wool")
    return b


# ---------------------------------------------------------------- desert: black tent, leather tent

def black_tent(b, x0, z0, w, d, H=2):
    x1, z1 = x0 + w - 1, z0 + d - 1
    for x in range(x0, x1 + 1, 3):
        for z in (z0, (z0 + z1) // 2, z1):
            post(b, x, z, 1, H if z != (z0 + z1) // 2 else H + 1, "stripped_oak_log")
    zm = (z0 + z1) // 2
    for x in range(x0, x1 + 1):                                   # the goat-hair roof, peaked over the middle poles
        for z in range(z0, z1 + 1):
            b.set(x, H + 1, z, "black_wool")
        b.set(x, H + 2, zm, "black_wool")
    b.fill(x0, 1, z0, x1, H, z0, "black_wool")                    # the back wall
    for x in range(x0 + 1, x1):
        b.set(x, 1, (z0 + z1) // 2, "red_carpet")


def desert(kind):
    if kind == "hall":
        b = new(19, 8, 11)
        ground(b, "sand")
        black_tent(b, 1, 1, 17, 8)
        registry(b, 4, 1, 3)
        fire(b, 9, 10)
        return b
    b = new(13, 7, 10)
    ground(b, "sand")
    if kind == 2:                                                 # a Tuareg leather tent
        dome(b, 6, 5, 1, 4, 3, 3, "brown_terracotta")
        door_cut(b, 6, 1, 8, h=1)
    else:
        black_tent(b, 1, 1, 10 + kind, 7)
    return b


# ---------------------------------------------------------------- ainu: chise

def chise(b, x0, z0, w, d, H=2):
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.walls(x0, 1, z0, x1, H, z1, "hay_block")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    from structlib import hip_roof
    hip_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat="bamboo_mosaic", fill="hay_block")
    door_cut(b, x0 + 1, 1, z1, h=2)
    b.set(x1, 2, (z0 + z1) // 2, "air")                            # the god window to the east
    fire(b, (x0 + x1) // 2, (z0 + z1) // 2)


def ainu(kind):
    if kind == "hall":
        b = new(17, 12, 13)
        ground(b)
        chise(b, 2, 2, 13, 9, H=3)
        registry(b, 4, 1, 4)
        for x in (1, 3, 5):                                        # the inau prayer sticks
            b.set(x, 1, 12, "birch_fence")
        return b
    w, d = [(9, 7), (11, 7), (7, 6)][kind]
    b = new(w + 4, 9, d + 4)
    ground(b)
    chise(b, 2, 1, w, d)
    if kind == 2:                                                  # a raised storehouse (pu)
        for x in (w + 2, w + 3):
            post(b, x, d + 2, 1, 2, "birch_fence")
    return b


# ---------------------------------------------------------------- dayak: the longhouse on stilts

def dayak(kind):
    L = {"hall": 27, 0: 15, 1: 19, 2: 11}[kind]
    b = new(11, 12, L + 4)
    ground(b)
    H = 3
    z0, z1 = 2, L + 1
    for z in range(z0, z1 + 1, 3):
        for x in (1, 5, 9):
            post(b, x, z, 1, H, "stripped_jungle_log")
    b.fill(1, H + 1, z0, 9, H + 1, z1, "bamboo_planks")              # the floor: gallery in front, rooms behind
    b.walls(1, H + 2, z0, 5, H + 4, z1, "bamboo_block")
    b.air(2, H + 2, z0 + 1, 4, H + 4, z1 - 1)
    for z in range(z0 + 3, z1, 4):
        b.set(5, H + 2, z, "air"); b.set(5, H + 3, z, "air")
        b.fill(2, H + 2, z + 1, 4, H + 4, z + 1, "bamboo_block")       # the partitions between families
    for z in range(z0, z1 + 1, 2):
        b.set(9, H + 2, z, "bamboo_fence")
    from structlib import gable_roof_z
    gable_roof_z(b, 0, 10, z0 - 1, z1 + 1, H + 5, mat="dark_oak", gable="bamboo_block")
    post(b, 9, z1, 1, H, "stripped_jungle_log")
    for k in range(H):                                              # the notched-log ladder
        b.set(9, 1 + k, z1 + 1, "ladder", facing="south", waterlogged=False)
    b.set(9, H + 1, z1 + 1, "bamboo_planks")
    if kind == "hall":
        registry(b, 3, H + 2, 6, crate_dx=1)
    return b


# ---------------------------------------------------------------- indian: the hill and forest peoples' villages

def indian(kind):
    """The village of the Indian subcontinent's tribal peoples (Bhil, Gond, Santal, Munda...): mud-walled huts under
    curved thatch (the Bengal village of bld_indian), a headman's house and a granary."""
    from bld_indian import bangla_hut
    if kind == "hall":                                              # the headman's house, a byre, a granary
        b = B(19, 10, 14)
        b.fill(0, 0, 0, 18, 0, 13, "grass_block")
        bangla_hut(b, 2, 2, w=9, d=7)
        registry(b, 5, 1, 3)
        bangla_hut(b, 13, 4, w=5, d=4)
        for x in (14, 16):                                          # the granary: a stack of sheaves on a mud plinth
            b.set(x, 0, 12, "mud_bricks")
            b.set(x, 1, 12, "hay_block", axis="y")
        b.open_air = True
        return b
    w, d = [(7, 6), (8, 6), (6, 5)][kind]
    b = B(w + 5, 9, d + 4)
    b.fill(0, 0, 0, w + 4, 0, d + 3, "grass_block")
    bangla_hut(b, 2, 2 if kind != 2 else 1, w=w, d=d)
    if kind == 2:                                                   # a sheaf stack by the door
        b.set(w + 3, 1, d + 2, "hay_block", axis="y")
    b.open_air = True
    return b


STYLES.append("indian")
ALL = {s: globals()[s] for s in STYLES}


def buildings():
    """style/building -> builder, for gen_structures"""
    out = {}
    for s, fn in ALL.items():
        st = "native_" + s
        out[f"{st}/town_hall"] = (lambda fn=fn: fn("hall"))
        for k in range(3):
            out[f"{st}/housing_{k}"] = (lambda fn=fn, k=k: fn(k))
    return out

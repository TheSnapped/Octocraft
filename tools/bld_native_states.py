"""Native architecture added 2026-12-13 for the native states and peoples outside Europe (tools/natives.py), in the
manner of bld_native.py: a council house (with the town registry and the store), three dwellings and, for these
styles, a house of worship (the "church" building of a village of town or city size).

  sahel        Djenne, Timbuktu, Kano, Sokoto: flat-roofed mud-brick houses with pinnacles and toron beams, conical
               granaries, the great mud mosque with its three towers
  ethiopian    Gondar, Adwa, Ankober: round tukuls of wattle and mud under conical thatch inside stone compound walls;
               the round church with its veranda, sanctuary and cross
  persian      Isfahan, Yazd, Bukhara, Herat: mud-brick courtyard houses with little domes and a wind tower (badgir), the
               iwan, the blue-domed mosque between two minarets
  seasian      Siam, Burma, Laos, the Malay sultanates, Java: teak houses on stilts under steep gables, a raised granary,
               the wat: the ordination hall under tiered red roofs and a white chedi with a gilded spire
  westafrican  Kumasi, Abomey, Oyo: courtyard compounds of red earth and whitewash under steep thatch, the shrine house
               with its relief-patterned walls and a sacred tree

Front = south (+Z).
"""
import math

from structlib import gable_roof, gable_roof_z, tree, stairs
from bld_native import new, ground, registry, door_cut, cone, dome, fire, post, shell
from bld_plantation import thatch

MUD, MUDB = "packed_mud", "mud_bricks"


def ring(b, cx, cz, y0, y1, r, mat):
    """an upright ring wall of radius r"""
    for x in range(int(cx - r - 1), int(cx + r + 2)):
        for z in range(int(cz - r - 1), int(cz + r + 2)):
            if abs(math.hypot(x - cx, z - cz) - r) < 0.5:
                b.fill(x, y0, z, x, y1, z, mat)


def disk(b, cx, cz, y, r, mat):
    for x in range(int(cx - r - 1), int(cx + r + 2)):
        for z in range(int(cz - r - 1), int(cz + r + 2)):
            if math.hypot(x - cx, z - cz) <= r + 0.3:
                b.set(x, y, z, mat)


# ---------------------------------------------------------------- sahel: mud brick

def sahel_house(b, x0, z0, w, d, H=3, door_x=None, beams=True):
    """a flat-roofed mud-brick house: a parapet with pinnacles at the corners and over the door, toron beams"""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, MUD)
    b.walls(x0, 1, z0, x1, H, z1, MUD)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    b.fill(x0, H + 1, z0, x1, H + 1, z1, MUDB)
    for x in range(x0, x1 + 1):
        for z in (z0, z1):
            if (x - x0) % 2:
                b.set(x, H + 2, z, "mud_brick_slab", type="bottom", waterlogged=False)
            else:
                b.set(x, H + 2, z, "mud_brick_wall")
    for z in range(z0 + 1, z1):
        for x in (x0, x1):
            b.set(x, H + 2, z, "mud_brick_slab", type="bottom", waterlogged=False)
    dx = door_x if door_x is not None else (x0 + x1) // 2
    door_cut(b, dx, 1, z1, h=2)
    b.set(dx, H + 2, z1, MUDB)                                  # the pinnacle over the door
    b.set(dx, H + 3, z1, "mud_brick_wall")
    if beams:
        for x in range(x0 + 1, x1, 3):                           # toron: palm beams left in the wall for the replasterers
            if x != dx:
                b.set(x, H, z1 + 1, "stripped_jungle_log", axis="z")
    b.set(x0 + 1, 1, z0 + 1, "decorated_pot", facing="south", waterlogged=False, cracked=False)
    b.set(x1 - 1, 1, z0 + 1, "brown_carpet")
    return x1, z1


def granary(b, cx, cz):
    """a round mud granary on stones under a thatch cone"""
    ring(b, cx, cz, 1, 2, 1, MUD)
    b.set(cx, 1, cz, MUD)
    b.set(cx, 2, cz, "hay_block", axis="y")
    cone(b, cx, cz, 3, 2, 3, "hay_block")


def sahel(kind):
    if kind == "hall":                                          # the chief's (emir's) house behind its court wall
        b = new(21, 12, 19)
        ground(b, "sand", inner="packed_mud", box=(1, 1, 19, 17))
        sahel_house(b, 3, 2, 15, 8, H=5, door_x=10)
        for x in (3, 17):                                        # the tower buttresses of the facade
            b.fill(x, 6, 9, x, 8, 9, MUD)
            b.set(x, 9, 9, "mud_brick_wall")
        for x in range(1, 20):                                   # the court wall
            if abs(x - 10) > 1:
                b.fill(x, 1, 17, x, 2, 17, MUD)
        for z in range(11, 18):
            b.fill(1, 1, z, 1, 2, z, MUD)
            b.fill(19, 1, z, 19, 2, z, MUD)
        granary(b, 4, 14)
        granary(b, 16, 14)
        registry(b, 6, 1, 4)
        return b
    if kind == "church":                                        # the great mud mosque (Djenne, Timbuktu's Djinguereber)
        b = new(23, 16, 21)
        ground(b, "sand", inner="packed_mud", box=(0, 0, 22, 20))
        x0, x1, z0, z1, H = 2, 20, 3, 17, 6
        b.fill(x0, 0, z0, x1, 0, z1, MUDB)
        b.walls(x0, 1, z0, x1, H, z1, MUD)
        b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
        for x in range(x0 + 3, x1 - 1, 3):                       # the forest of pillars under the roof
            for z in range(z0 + 3, z1 - 1, 3):
                b.fill(x, 1, z, x, H, z, MUDB)
        b.fill(x0, H + 1, z0, x1, H + 1, z1, MUDB)
        for x in range(x0, x1 + 1, 2):                           # pinnacles all round the parapet
            for z in (z0, z1):
                b.set(x, H + 2, z, "mud_brick_wall")
        for z in range(z0, z1 + 1, 2):
            for x in (x0, x1):
                b.set(x, H + 2, z, "mud_brick_wall")
        for tx in (x0 + 2, 11, x1 - 2):                          # the three towers of the front, torons sticking out
            top = H + (7 if tx == 11 else 5)
            b.fill(tx - 1, 1, z1, tx + 1, top, z1, MUD)
            b.fill(tx - 1, 1, z1 + 1, tx + 1, top - 1, z1 + 1, MUD)
            b.set(tx, top + 1, z1, "mud_brick_wall")
            b.set(tx, top + 2, z1, "bone_block", axis="y")          # the ostrich egg on the pinnacle
            for y in range(3, top, 2):
                b.set(tx, y, z1 + 2, "stripped_jungle_log", axis="z")
        door_cut(b, 6, 1, z1, h=3, depth=3)
        door_cut(b, 16, 1, z1, h=3, depth=3)
        b.opening(6, 1, z1 + 1, 6, 3, z1 + 1)
        b.fill(x0 + 1, 0, z1 + 2, x1 - 1, 0, z1 + 3, MUDB)       # the raised forecourt
        return b
    w, d = [(9, 7), (11, 8), (7, 7)][kind]
    b = new(w + 5, 9, d + 5)
    ground(b, "sand")
    sahel_house(b, 1, 1, w, d, H=3 if kind != 1 else 4)
    if kind == 2:
        granary(b, w + 3, 3)
    return b


# ---------------------------------------------------------------- ethiopian: tukuls and the round church

def tukul(b, cx, cz, r, wall=3, mat=MUD, roof="hay_block"):
    """a round house: a wall of wattle and mud, a cone of thatch running out over it"""
    disk(b, cx, cz, 0, r, "packed_mud")
    ring(b, cx, cz, 1, wall, r, mat)
    cone(b, cx, cz, wall + 1, r + 1, r + 3, roof)
    door_cut(b, cx, 1, cz + r, h=2, depth=2)
    b.set(cx, wall + r + 3, cz, "stripped_spruce_log", axis="y")   # the finial post through the thatch tip


def ethiopian(kind):
    if kind == "hall":                                          # a noble's compound: the great tukul, two small, a stone wall
        b = new(25, 12, 25)
        ground(b)
        for a in range(0, 360, 3):
            x, z = round(12 + 11 * math.cos(math.radians(a))), round(12 + 11 * math.sin(math.radians(a)))
            if not 80 < a < 100:
                b.fill(x, 1, z, x, 2, z, "cobblestone")
        tukul(b, 12, 9, 5, wall=3)
        tukul(b, 5, 15, 2, wall=2)
        tukul(b, 19, 15, 2, wall=2)
        registry(b, 10, 1, 7, crate_dx=3)
        return b
    if kind == "church":                                        # the round church: veranda, wall, sanctuary, cross
        b = new(23, 18, 23)
        ground(b)
        cx = cz = 11
        disk(b, cx, cz, 0, 9, "cobblestone")
        for a in range(0, 360, 30):                              # the veranda posts
            x, z = round(cx + 9 * math.cos(math.radians(a))), round(cz + 9 * math.sin(math.radians(a)))
            post(b, x, z, 1, 3, "stripped_spruce_log")
        ring(b, cx, cz, 1, 4, 6, "white_terracotta")             # the wall of the qene mahlet
        b.fill(cx - 2, 1, cz - 2, cx + 2, 4, cz + 2, "stone_bricks")   # the maqdas (the sanctuary) in the middle
        b.air(cx - 1, 1, cz - 1, cx + 1, 3, cz + 1)
        door_cut(b, cx, 1, cz + 2, h=2, depth=1)
        door_cut(b, cx, 1, cz + 6, h=3, depth=1)
        b.opening(cx, 1, cz + 6, cx, 3, cz + 6)
        cone(b, cx, cz, 4, 10, 9, lambda x, y, z: "hay_block" if y < 11 else "dark_oak_planks")
        top = 4 + 9
        b.fill(cx, top, cz, cx, top + 3, cz, "gold_block")      # the processional cross on the roof
        b.set(cx - 1, top + 2, cz, "gold_block")
        b.set(cx + 1, top + 2, cz, "gold_block")
        return b
    r = [3, 4, 3][kind]
    b = new(13, 11, 13)
    ground(b)
    tukul(b, 6, 6, r, wall=2 + (kind == 1))
    if kind == 2:                                               # a pen of stones for the goats
        for x in range(0, 4):
            b.set(x, 1, 0, "cobblestone")
    return b


# ---------------------------------------------------------------- persian: courtyard houses, domes, the badgir

def court_house(b, x0, z0, w, d, H=4, wall=MUDB, domes=MUD):
    """rooms round a courtyard open to the sky with a little pool, small domes over the corner rooms, a flat roof"""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "smooth_sandstone")
    b.walls(x0, 1, z0, x1, H, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    for x in range(x0, x1 + 1):                                  # the roof round the court
        for z in range(z0, z1 + 1):
            if x <= x0 + 2 or x >= x1 - 2 or z <= z0 + 2 or z >= z1 - 2:
                b.set(x, H + 1, z, wall)
    for x in range(x0 + 3, x1 - 2):                              # the court's inner walls, an arch on every side
        for z in (z0 + 3, z1 - 3):
            b.fill(x, 1, z, x, H, z, wall)
    for z in range(z0 + 3, z1 - 2):
        for x in (x0 + 3, x1 - 3):
            b.fill(x, 1, z, x, H, z, wall)
    mx, mz = (x0 + x1) // 2, (z0 + z1) // 2
    for (x, z) in ((mx, z0 + 3), (mx, z1 - 3), (x0 + 3, mz), (x1 - 3, mz)):
        b.fill(x, 1, z, x, 3, z, "air")
        b.opening(x, 1, z, x, 3, z)
    b.set(mx, 0, mz, "water")                                    # the pool in the court
    for (x, z) in ((x0 + 1, z0 + 1), (x1 - 1, z0 + 1)):
        dome(b, x, z, H + 2, 1, 1, 2, domes)
    door_cut(b, mx, 1, z1, h=3, depth=3)
    return x1, z1


def badgir(b, x, z, y0, h):
    """a wind tower: a square shaft with slots at the top"""
    b.fill(x - 1, y0, z - 1, x + 1, y0 + h, z + 1, MUDB)
    for (dx, dz) in ((-1, 0), (1, 0), (0, -1), (0, 1)):
        b.set(x + dx, y0 + h - 1, z + dz, "air")
    b.set(x, y0 + h - 1, z, MUDB)
    b.fill(x - 1, y0 + h + 1, z - 1, x + 1, y0 + h + 1, z + 1, "mud_brick_slab", type="bottom", waterlogged=False)


def minaret(b, x, z, h, mat="smooth_sandstone", band="light_blue_concrete"):
    for y in range(1, h + 1):
        b.set(x, y, z, band if y in (h - 3, h - 2) else mat)
    b.set(x, h + 1, z, "light_blue_concrete")
    b.set(x, h + 2, z, "end_rod", facing="up")


def persian(kind):
    if kind == "hall":                                          # the governor's house: an iwan and a turquoise dome
        b = new(21, 16, 21)
        ground(b, "sand")
        court_house(b, 1, 1, 19, 17, H=5)
        for x in range(8, 13):                                   # the iwan: a tall vaulted porch on the front
            b.fill(x, 1, 18, x, 7, 18, MUDB)
        b.fill(9, 1, 18, 11, 5, 18, "air")
        b.opening(9, 1, 18, 11, 5, 18)
        b.fill(9, 6, 18, 11, 6, 18, "cyan_concrete")
        dome(b, 10, 4, 7, 2, 2, 4, "cyan_concrete")
        badgir(b, 17, 15, 7, 4)
        registry(b, 4, 1, 4)
        return b
    if kind == "church":                                        # the mosque: court, iwan, blue dome, two minarets
        b = new(23, 20, 25)
        ground(b, "sand")
        x0, x1 = 2, 20
        b.fill(x0, 0, 2, x1, 0, 23, "smooth_sandstone")
        b.walls(x0, 1, 2, x1, 6, 12, MUDB)                       # the domed sanctuary at the back
        b.air(x0 + 1, 1, 3, x1 - 1, 6, 11)
        b.fill(x0, 7, 2, x1, 7, 12, MUDB)
        dome(b, 11, 7, 8, 5, 4, 7, lambda x, y, z: "cyan_concrete" if y < 10 else "light_blue_concrete")
        for x in range(8, 15):                                   # the iwan into the sanctuary, taller than the walls
            b.fill(x, 1, 12, x, 10, 12, "smooth_sandstone")
        b.fill(9, 1, 12, 13, 7, 12, "air")
        b.fill(9, 8, 12, 13, 8, 12, "light_blue_concrete")
        b.opening(9, 1, 12, 13, 7, 12)
        minaret(b, 7, 12, 15)
        minaret(b, 15, 12, 15)
        for z in range(13, 24):                                  # the court's wall
            b.fill(x0, 1, z, x0, 3, z, MUDB)
            b.fill(x1, 1, z, x1, 3, z, MUDB)
        for x in range(x0, x1 + 1):
            if abs(x - 11) > 1:
                b.fill(x, 1, 23, x, 3, 23, MUDB)
        b.fill(10, 0, 16, 12, 0, 18, "water")                    # the ablution pool
        b.walls(9, 0, 15, 13, 0, 19, "smooth_sandstone")
        return b
    w, d = [(11, 11), (13, 11), (9, 9)][kind]
    b = new(w + 4, 13, d + 4)
    ground(b, "sand")
    court_house(b, 2, 1, w, d, H=4)
    if kind != 2:
        badgir(b, 3, 2, 5, 4)
    return b


# ---------------------------------------------------------------- seasian: stilt houses and the wat

def stilt_house(b, x0, z0, w, d, H=3, roof="dark_oak", wall="jungle_planks", veranda=2):
    """a teak house on posts: the veranda in front, the rooms behind, a steep gable, a ladder down"""
    x1, z1 = x0 + w - 1, z0 + d - 1
    zf = z1 + veranda
    for x in range(x0, x1 + 1, 3 if w > 7 else 2):
        for z in (z0, z1, zf):
            post(b, x, z, 1, H, "stripped_jungle_log")
    for z in (z0, z1, zf):
        post(b, x1, z, 1, H, "stripped_jungle_log")
    b.fill(x0, H + 1, z0, x1, H + 1, zf, "jungle_planks")
    b.walls(x0, H + 2, z0, x1, H + 4, z1, wall)
    b.air(x0 + 1, H + 2, z0 + 1, x1 - 1, H + 4, z1 - 1)
    mx = (x0 + x1) // 2
    b.set(mx, H + 2, z1, "air")
    b.set(mx, H + 3, z1, "air")
    b.opening(mx, H + 2, z1, mx, H + 3, z1)
    for x in range(x0, x1 + 1):                                 # the veranda rail
        if x != mx:
            b.set(x, H + 2, zf, "jungle_fence")
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 5, mat=roof, gable=wall)
    for k in range(H):                                           # the ladder up to the veranda
        b.set(mx, 1 + k, zf + 1, "ladder", facing="south", waterlogged=False)
    post(b, mx, zf, 1, H, "stripped_jungle_log")
    b.set(mx, H + 1, zf + 1, "jungle_planks")
    return H + 2


def chedi(b, cx, cz, base=3):
    """a white chedi (stupa): a stepped base, the bell, the rings, a gilded spire"""
    y = 1
    for r in (base, base, base - 1):
        for x in range(cx - r, cx + r + 1):
            for z in range(cz - r, cz + r + 1):
                b.set(x, y, z, "smooth_quartz")
        y += 1
    for r in (2.4, 2.4, 2.0, 1.4):
        disk(b, cx, cz, y, r, "quartz_block")
        y += 1
    for k in range(3):
        b.set(cx, y + k, cz, "quartz_block" if k == 0 else "gold_block")
    b.set(cx, y + 3, cz, "end_rod", facing="up")


def seasian(kind):
    if kind == "hall":                                          # the headman's (the governor's) house and a raised granary
        b = new(21, 15, 17)
        ground(b)
        y = stilt_house(b, 2, 2, 13, 8, H=3, roof="mangrove")
        registry(b, 4, y, 4, crate_dx=2)
        for x in (17, 19):                                       # the granary on posts
            for z in (4, 7):
                post(b, x, z, 1, 2, "stripped_jungle_log")
        b.fill(17, 3, 4, 19, 3, 7, "bamboo_planks")
        b.fill(17, 4, 4, 19, 5, 7, "bamboo_block", axis="y")
        b.fill(16, 6, 3, 20, 6, 8, "hay_block", axis="y")
        return b
    if kind == "church":                                        # the wat: the ordination hall under tiered roofs, a chedi
        b = new(25, 18, 23)
        ground(b)
        x0, x1, z0, z1 = 2, 14, 3, 19
        b.fill(x0 - 1, 0, z0 - 1, x1 + 1, 1, z1 + 1, "smooth_quartz")
        for x in range(6, 11):
            stairs(b, x, 1, z1 + 2, "smooth_quartz", "north")
        b.walls(x0, 2, z0, x1, 6, z1, "white_concrete")
        b.air(x0 + 1, 2, z0 + 1, x1 - 1, 6, z1 - 1)
        for z in range(z0 + 2, z1 - 1, 3):                       # tall narrow windows with gilt frames
            for x in (x0, x1):
                b.set(x, 3, z, "air"); b.set(x, 4, z, "air")
                b.opening(x, 3, z, x, 4, z)
        b.fill(7, 2, z1, 9, 4, z1, "air")
        b.opening(7, 2, z1, 9, 4, z1)
        b.fill(7, 5, z1, 9, 5, z1, "gold_block")
        b.set(8, 2, z0 + 2, "gold_block")                        # the Buddha's seat
        b.set(8, 3, z0 + 2, "gold_block")
        gable_roof_z(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 7, mat="red_nether_brick", gable="orange_terracotta")
        gable_roof_z(b, x0 + 1, x1 - 1, z0 + 2, z1 - 2, 10, mat="red_nether_brick", gable="gold_block")
        chedi(b, 20, 8, base=3)
        return b
    w, d = [(7, 5), (9, 6), (7, 5)][kind]
    b = new(w + 4, 14, d + 7)
    ground(b)
    stilt_house(b, 2, 1, w, d, H=2 + (kind == 1), roof="dark_oak" if kind != 2 else "mangrove",
                wall="jungle_planks" if kind != 1 else "bamboo_block")
    return b


# ---------------------------------------------------------------- westafrican: courtyard compounds under thatch

def earth_house(b, x0, z0, w, d, H=3, door=True):
    """an Asante or Yoruba house: red earth to the sill, whitewash above, a steep thatch"""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, MUD)
    b.walls(x0, 1, z0, x1, 1, z1, "red_terracotta")
    b.walls(x0, 2, z0, x1, H, z1, "white_terracotta")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    for x in range(x0 + 1, x1, 2):                               # the relief pattern along the front
        b.set(x, 2, z1, "red_terracotta")
    thatch(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1)
    if door:
        door_cut(b, (x0 + x1) // 2, 1, z1, h=2, depth=2)
    return x1, z1


def westafrican(kind):
    if kind == "hall":                                          # the chief's compound: four houses round a court
        b = new(23, 12, 23)
        ground(b, inner="packed_mud", box=(2, 2, 20, 20))
        earth_house(b, 4, 2, 15, 6, H=4)                         # the chief's house at the head of the court
        b.set(11, 1, 7, "air"); b.set(11, 2, 7, "air")
        earth_house(b, 2, 10, 5, 8, door=False)
        earth_house(b, 16, 10, 5, 8, door=False)
        for (x, z) in ((6, 13), (16, 13)):                       # doors from the court
            xx = x if x == 6 else 16
            b.set(xx, 1, z, "air"); b.set(xx, 2, z, "air")
            b.opening(xx, 1, z, xx, 2, z)
        for x in range(2, 21):                                   # the court wall with its gate
            if abs(x - 11) > 1:
                b.fill(x, 1, 20, x, 2, 20, "red_terracotta")
        tree(b, 11, 1, 14, kind="jungle", height=4, radius=2, top=2)
        registry(b, 7, 1, 4)
        return b
    if kind == "church":                                        # the shrine house: patterned walls, the altar, a sacred tree
        b = new(21, 12, 21)
        ground(b, inner="packed_mud", box=(1, 1, 19, 19))
        earth_house(b, 3, 2, 15, 6, H=4)
        for x in range(4, 17, 2):                                # the relief panels, red on white
            b.set(x, 3, 7, "red_terracotta")
        b.set(10, 1, 4, "decorated_pot", facing="south", waterlogged=False, cracked=False)
        b.set(9, 1, 4, "candle", candles=3, lit=False, waterlogged=False)
        b.set(9, 0, 4, MUD)
        b.set(11, 1, 4, "white_carpet")
        tree(b, 10, 1, 14, kind="jungle", height=5, radius=3, top=2)
        b.fill(8, 0, 12, 12, 0, 16, "coarse_dirt")
        return b
    w, d = [(8, 6), (10, 6), (7, 6)][kind]
    b = new(w + 5, 10, d + 6)
    ground(b)
    earth_house(b, 2, 1, w, d)
    if kind == 1:                                                # a cooking shelter in the yard
        for x in (1, 4):
            post(b, x, d + 3, 1, 2, "stripped_oak_log")
        b.fill(1, 3, d + 3, 4, 3, d + 3, "hay_block", axis="x")
    if kind == 2:
        fire(b, w + 3, d + 3)
    return b


STYLES = ["sahel", "ethiopian", "persian", "seasian", "westafrican"]
ALL = {s: globals()[s] for s in STYLES}


def buildings():
    """style/building -> builder, for gen_structures: the council house, three dwellings and the church"""
    out = {}
    for s, fn in ALL.items():
        st = "native_" + s
        out[f"{st}/town_hall"] = (lambda fn=fn: fn("hall"))
        for k in range(3):
            out[f"{st}/housing_{k}"] = (lambda fn=fn, k=k: fn(k))
        out[f"{st}/church"] = (lambda fn=fn: fn("church"))
    return out

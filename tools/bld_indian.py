"""Indian buildings of the 1830s from period references (Desktop/OCTOCRAFT MAIN/references: Rajasthani havelis,
Daniell-style views of Calcutta, Bengal village huts, Hindu temples, the Jama Masjid): a carved sandstone haveli
with jharokha balconies round a court, a bazaar street of whitewashed and colour-washed shop-houses with deep
verandas, a Bengal village of curved-roof (bangla) huts; a durbar hall, a dharamshala eating house and a temple
with a curved shikhara tower. Front = south (+Z).
"""
from structlib import (B, door, stairs, slab, gable_roof, hip_roof, hang_lantern, stand_lantern, table, chair, bed,
                       tree, fence_x, ladder, pane)
from kits import KITS, ground_fill
from bld_plantation import thatch, mud_house
import civic

KIT = KITS["indian"]
SAND = "smooth_sandstone"
RED = "smooth_red_sandstone"
CUT = "cut_sandstone"
WHITE = "white_concrete"


def jali(b, x, y, z, axis_x=True):
    """A pierced stone screen window."""
    b.set(x, y, z, "iron_bars" if (x + y) % 2 else "sandstone_wall", **({} if (x + y) % 2 else {}))


def jharokha(b, x, y, z1, mat=CUT, roof="sandstone"):
    """A jharokha: a projecting balcony window on brackets, screened, under a little curved roof."""
    b.set(x - 1, y - 1, z1 + 1, roof + "_stairs", facing="north", half="top", shape="straight", waterlogged=False)
    b.set(x, y - 1, z1 + 1, roof + "_slab", type="top", waterlogged=False)
    b.set(x + 1, y - 1, z1 + 1, roof + "_stairs", facing="north", half="top", shape="straight", waterlogged=False)
    for dx in (-1, 0, 1):
        b.set(x + dx, y, z1 + 1, "sandstone_wall" if dx else "iron_bars")
        b.set(x + dx, y + 1, z1 + 1, "iron_bars" if dx == 0 else "sandstone_wall")
    for dx in (-1, 0, 1):
        b.set(x + dx, y + 2, z1 + 1, roof + "_slab", type="bottom", waterlogged=False)
    b.set(x, y + 2, z1 + 1, CUT)
    b.set(x, y + 3, z1 + 1, roof + "_slab", type="bottom", waterlogged=False)
    for yy in (y, y + 1):
        b.set(x, yy, z1, "air")
    b.opening(x, y, z1, x, y + 1, z1)


def chhatri(b, cx, y, cz, mat=SAND):
    """A chhatri: four slim columns carrying a small dome (a roof kiosk)."""
    for (dx, dz) in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        b.set(cx + dx, y, cz + dz, "sandstone_wall")
        b.set(cx + dx, y + 1, cz + dz, "sandstone_wall")
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            b.set(cx + dx, y + 2, cz + dz, mat + "_slab", type="bottom", waterlogged=False) if (dx and dz) else \
                b.set(cx + dx, y + 2, cz + dz, mat)
    b.set(cx, y + 3, cz, mat)
    b.set(cx, y + 4, cz, "end_rod", facing="up")


def parapet(b, x0, x1, z0, z1, y, mat="sandstone_wall"):
    for x in range(x0, x1 + 1):
        for z in (z0, z1):
            b.set(x, y, z, mat)
    for z in range(z0, z1 + 1):
        for x in (x0, x1):
            b.set(x, y, z, mat)


def block(b, x0, z0, w, d, floors, wall, door_x=None, door_wood="dark_oak", arched=True):
    """A flat-roofed masonry block of `floors` storeys with a ladder, windows and a roof terrace."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    H = 4 * floors
    b.fill(x0, 0, z0, x1, 0, z1, CUT)
    b.walls(x0, 1, z0, x1, H, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    for k in range(1, floors):
        b.fill(x0 + 1, 4 * k, z0 + 1, x1 - 1, 4 * k, z1 - 1, "acacia_planks")
        b.set(x0 + 1, 4 * k, z0 + 1, "air")
    b.fill(x0, H + 1, z0, x1, H + 1, z1, wall)
    b.set(x0 + 1, H + 1, z0 + 1, "spruce_trapdoor", facing="south", half="top", open=False, powered=False, waterlogged=False)
    ladder(b, x0 + 1, 1, H, z0 + 1, "south")
    for k in range(floors):
        b.room(x0 + 1, 4 * k + 1, z0 + 1, x1 - 1, 4 * k + 3, z1 - 1)
    b.room(x0 + 1, H, z0 + 1, x1 - 1, H, z1 - 1)
    parapet(b, x0, x1, z0, z1, H + 2)
    dx = door_x if door_x is not None else x0 + w // 2
    door(b, dx, 1, z1, "south", wood=door_wood)
    if arched:
        b.set(dx, 3, z1, CUT)
    for k in range(floors):
        for x in range(x0 + 2, x1 - 1, 3):
            if k == 0 and abs(x - dx) < 2:
                continue
            b.set(x, 4 * k + 2, z1, "iron_bars")
            b.set(x, 4 * k + 2, z0, "iron_bars")
    return x1, z1, H


def housing():
    """A Rajasthani haveli (Jaisalmer, Shekhawati, Jaipur): three storeys of carved buff sandstone round an inner
    court, rows of jharokhas on the street front, a carved gateway, chhatris on the roof."""
    b = B(17, 20, 15)
    b.fill(0, 0, 0, 16, 0, 14, SAND)
    x1, z1, H = block(b, 1, 1, 15, 11, 3, SAND, door_x=8)
    b.air(6, 1, 4, 10, H + 1, 7)                              # the inner court (open to the sky)
    for k in range(3):
        b.fill(6, 4 * k + 4, 4, 10, 4 * k + 4, 7, "air") if k < 2 else None
    for x in range(5, 12):
        for z in (3, 8):
            for y in range(1, H + 1):
                b.set(x, y, z, SAND) if not (y % 4 in (1, 2) and x % 2 == 0) else b.set(x, y, z, "air")
    for z in range(3, 9):
        for x in (5, 11):
            for y in range(1, H + 1):
                b.set(x, y, z, SAND)
    b.fill(6, 0, 4, 10, 0, 7, "smooth_red_sandstone")
    b.set(8, 1, 5, "water_cauldron", level=3)
    b.opening(6, 1, 4, 10, H + 2, 7)
    for k in (1, 2):                                          # the jharokhas
        for x in (3, 8, 13):
            jharokha(b, x, 4 * k + 1, z1)
    for x in (7, 8, 9):                                       # the gateway's carved frame
        b.set(x, 3, z1, CUT)
    b.set(7, 1, z1, CUT)
    b.set(7, 2, z1, CUT)
    b.set(9, 1, z1, CUT)
    b.set(9, 2, z1, CUT)
    chhatri(b, 3, H + 2, 3)
    chhatri(b, 13, H + 2, 3)
    bed(b, 3, 5, 3, "north", "orange")                            # beside the ladder hole, not over it
    return b


def bazaar_shop(b, x0, z0, w, wall, floors=2):
    """A bazaar shop-house: a deep veranda on posts in front of the open shop, the family rooms above with a
    screened balcony, a flat roof."""
    d = 8
    x1, z1, H = block(b, x0, z0, w, d, floors, wall, door_x=x0 + w // 2)
    for x in range(x0 + 1, x1):                                # open shop front
        if x != x0 + w // 2:
            b.set(x, 1, z1, "air")
            b.set(x, 2, z1, "air")
    b.opening(x0 + 1, 1, z1, x1 - 1, 2, z1)
    for x in range(x0, x1 + 1):                                # veranda
        b.set(x, 0, z1 + 1, CUT)
        b.set(x, 0, z1 + 2, CUT)
        b.set(x, 3, z1 + 2, "acacia_slab", type="top", waterlogged=False)
        b.set(x, 3, z1 + 1, "acacia_slab", type="top", waterlogged=False)
    for x in (x0, x1):
        b.fill(x, 1, z1 + 2, x, 2, z1 + 2, "acacia_fence")
    b.set(x0 + 1, 1, z1 - 2, "barrel", facing="up", open=False)
    b.set(x1 - 1, 1, z1 - 2, "orange_wool")
    fence_x(b, x0, x1, 5, z1 + 1, "dark_oak_fence")
    b.fill(x0, 4, z1 + 1, x1, 4, z1 + 1, "acacia_slab", type="top", waterlogged=False)


def housing_bazaar():
    """A bazaar street (Chandni Chowk, Jodhpur's blue city, Benares): colour-washed shop-houses."""
    b = B(26, 14, 14)
    b.fill(0, 0, 0, 25, 0, 13, SAND)
    bazaar_shop(b, 1, 1, 7, "light_blue_terracotta")
    bazaar_shop(b, 9, 1, 8, WHITE, floors=3)
    bazaar_shop(b, 18, 1, 7, "pink_terracotta")
    return b


def bangla_hut(b, x0, z0, w=7, d=6):
    """A Bengal hut: mud and bamboo walls on a raised plinth under a thatched roof whose eaves curve down at the
    corners (the 'bangla' roof that Mughal builders copied in stone)."""
    mud_house(b, x0, z0, w=w, d=d)
    x1, z1 = x0 + w - 1, z0 + d - 1
    for (x, z) in ((x0 - 1, z0 - 1), (x1 + 1, z0 - 1), (x0 - 1, z1 + 1), (x1 + 1, z1 + 1)):
        b.set(x, 3, z, "hay_block", axis="y")


def housing_village():
    """A Bengal village (the Hooghly, the Ganges delta): bangla huts round a tank of water, a palm."""
    b = B(26, 12, 22)
    b.fill(0, 0, 0, 25, 0, 21, "grass_block")
    bangla_hut(b, 2, 2)
    bangla_hut(b, 15, 2)
    bangla_hut(b, 2, 13, w=6, d=5)
    for x in range(14, 23):
        for z in (13, 14, 15, 16, 17, 18):
            b.set(x, 0, z, "water" if 14 < x < 22 and 13 < z < 18 else "mud_bricks")
    from bld_plantation import palm
    palm(b, 12, 11)
    b.open_air = True
    return b


def town_hall():
    """A durbar hall / kacheri (court house): a raised arcaded hall of cusped arches in white plaster and red
    sandstone, chhatris on the corners, a flagstaff."""
    b = B(21, 18, 17)
    b.fill(0, 0, 0, 20, 0, 16, SAND)
    x0, x1, z0, z1 = 2, 18, 2, 11
    b.fill(x0, 1, z0, x1, 1, z1 + 2, RED)
    for x in range(8, 13):
        stairs(b, x, 1, z1 + 3, "smooth_red_sandstone", "north")
    b.walls(x0, 2, z0, x1, 7, z1, WHITE)
    b.air(x0 + 1, 2, z0 + 1, x1 - 1, 7, z1 - 1)
    b.room(x0 + 1, 2, z0 + 1, x1 - 1, 7, z1 - 1)
    for x in range(x0, x1 + 1, 2):                            # the arcade, its middle bay three wide (the door's)
        if x != 10:
            b.fill(x, 2, z1 + 2, x, 6, z1 + 2, "quartz_pillar", axis="y")
    for x in range(x0 + 1, x1, 2):
        if x in (9, 11):
            continue
        b.set(x, 6, z1 + 2, "smooth_quartz_stairs", facing="east" if x % 4 == 1 else "west", half="top",
              shape="straight", waterlogged=False)
    b.fill(9, 6, z1 + 2, 11, 6, z1 + 2, "smooth_quartz")
    b.fill(x0, 7, z1 + 1, x1, 7, z1 + 2, "smooth_quartz")
    for x in range(x0 + 2, x1 - 1, 3):
        b.set(x, 3, z1, "iron_bars")
        b.set(x, 4, z1, "iron_bars")
    door(b, 10, 2, z1, "south", wood="dark_oak")
    b.fill(x0, 8, z0, x1, 8, z1 + 2, WHITE)
    parapet(b, x0, x1, z0, z1 + 2, 9)
    for (x, z) in ((x0 + 1, z0 + 1), (x1 - 1, z0 + 1), (x0 + 1, z1 + 1), (x1 - 1, z1 + 1)):
        chhatri(b, x, 9, z)
    b.fill(10, 9, 6, 10, 14, 6, "iron_bars")
    b.set(11, 14, 6, "orange_wool")
    b.set(11, 13, 6, "white_wool")
    b.set(10, 2, z0 + 1, "octocraft:town_registry", facing="south")
    b.set(16, 2, z0 + 1, "octocraft:supply_crate")
    hang_lantern(b, 6, 7, 6)
    hang_lantern(b, 14, 7, 6)
    return b


def canteen():
    """A dharamshala and eating house: rooms round an arcaded court, a kitchen hearth, low tables."""
    b = B(17, 12, 15)
    b.fill(0, 0, 0, 16, 0, 14, SAND)
    x1, z1, H = block(b, 1, 1, 15, 11, 1, "yellow_terracotta", door_x=8)
    b.air(5, 1, 4, 11, H + 1, 7)
    b.opening(5, 1, 4, 11, H + 2, 7)
    for x in range(5, 12, 2):
        b.fill(x, 1, 4, x, 3, 4, "sandstone_wall")
        b.fill(x, 1, 7, x, 3, 7, "sandstone_wall")
    b.fill(5, 4, 4, 11, 4, 4, CUT)
    b.fill(5, 4, 7, 11, 4, 7, CUT)
    b.set(2, 1, 2, "smoker", facing="south", lit=True)
    b.set(3, 1, 2, "cauldron")
    for x in (3, 13):
        table(b, x, 1, 9, "acacia")
    jharokha(b, 4, 2, z1)
    jharokha(b, 12, 2, z1)
    return b


def church():
    """A Hindu temple (nagara style, as at Benares and Khajuraho): a raised plinth, the pillared mandapa porch, and
    the curved shikhara tower rising over the sanctum, topped by the amalaka and a pennant."""
    b = B(17, 26, 21)
    b.fill(0, 0, 0, 16, 0, 20, SAND)
    b.fill(2, 1, 2, 14, 1, 17, RED)
    for x in range(6, 11):
        stairs(b, x, 1, 18, "smooth_red_sandstone", "north")
    # sanctum and its tower
    cx, cz = 8, 6
    r0 = 4
    b.walls(cx - r0, 2, cz - r0, cx + r0, 6, cz + r0, SAND)
    b.air(cx - r0 + 1, 2, cz - r0 + 1, cx + r0 - 1, 6, cz + r0 - 1)
    b.room(cx - r0 + 1, 2, cz - r0 + 1, cx + r0 - 1, 6, cz + r0 - 1)
    y = 7
    for k, r in enumerate((4, 4, 4, 3, 3, 3, 2, 2, 2, 1, 1)):   # the curved shikhara
        for x in range(cx - r, cx + r + 1):
            for z in range(cz - r, cz + r + 1):
                edge = x in (cx - r, cx + r) or z in (cz - r, cz + r)
                b.set(x, y + k, z, ("chiseled_sandstone" if (x + z + k) % 3 == 0 else CUT) if edge else SAND)
    top = y + 11
    for dx in (-1, 0, 1):                                     # the amalaka
        for dz in (-1, 0, 1):
            b.set(cx + dx, top, cz + dz, "sandstone_slab", type="bottom", waterlogged=False) if (dx or dz) else \
                b.set(cx, top, cz, "gold_block")
    b.set(cx, top + 1, cz, "lightning_rod", facing="up", powered=False, waterlogged=False)
    b.set(cx + 1, top + 1, cz, "orange_wool")
    # the mandapa porch on pillars
    for x in (4, 7, 9, 12):
        for z in (12, 16):
            b.fill(x, 2, z, x, 5, z, "sandstone_wall")
    b.fill(3, 6, 11, 13, 6, 17, SAND)
    hip_roof(b, 3, 13, 11, 17, 7, mat="sandstone")
    b.air(cx - 1, 2, cz + r0, cx + 1, 4, cz + r0)
    b.opening(cx - 1, 2, cz + r0, cx + 1, 4, cz + r0)
    b.set(cx, 2, cz, "gold_block")
    b.set(cx - 1, 2, cz + 1, "candle", candles=2, lit=True, waterlogged=False)
    b.set(cx + 1, 2, cz + 1, "candle", candles=2, lit=True, waterlogged=False)
    b.set(cx, 2, 14, "orange_carpet")
    hang_lantern(b, cx, 5, 14)
    return b


def school():
    return civic.school(KIT)


def bazaar():
    """The Bazaar (Chandni Chowk, Lahore's Anarkali, Lucknow's Aminabad): a row of colour-washed shop-houses on a
    lane of stalls under cloth awnings, the weavers' looms in the shade."""
    b = B(28, 14, 22)
    b.fill(0, 0, 0, 27, 0, 21, SAND)
    bazaar_shop(b, 1, 1, 8, "light_blue_terracotta")
    bazaar_shop(b, 10, 1, 8, WHITE, floors=3)
    bazaar_shop(b, 19, 1, 8, "pink_terracotta")
    for x0, cloth in ((2, "orange_wool"), (10, "white_wool"), (18, "red_wool")):   # the stalls of the lane
        for x in (x0, x0 + 6):
            b.fill(x, 1, 15, x, 3, 15, "acacia_fence")
            b.fill(x, 1, 19, x, 3, 19, "acacia_fence")
        for x in range(x0, x0 + 7):
            for z in range(15, 20):
                b.set(x, 4, z, cloth)
        b.set(x0 + 2, 1, 17, "barrel", facing="up", open=False)
        b.set(x0 + 3, 1, 17, "loom", facing="south")
        b.set(x0 + 4, 1, 17, "yellow_carpet")
    b.open_air = True
    return b


def taj_mahal():
    """The Taj Mahal at Agra (1632-1653): the white marble tomb on its square plinth, the great onion dome on its drum,
    four chhatris, the four minarets at the plinth's corners, and the charbagh garden with its long water channel and
    cypresses in front. Front = south, toward the garden."""
    import math
    W, D = 33, 45
    b = B(W, 34, D)
    b.fill(0, 0, 0, W - 1, 0, D - 1, "grass_block")
    MAR = "smooth_quartz"
    # the plinth
    px0, px1, pz0, pz1 = 3, 29, 2, 28
    b.fill(px0, 1, pz0, px1, 2, pz1, MAR)
    for x in range(14, 19):
        stairs(b, x, 1, pz1 + 1, "smooth_quartz", "north")
        stairs(b, x, 2, pz1, "smooth_quartz", "north")
    # the tomb: a square with chamfered corners
    tx0, tx1, tz0, tz1, H = 8, 24, 7, 23, 12
    cx, cz = 16, 15
    for x in range(tx0, tx1 + 1):
        for z in range(tz0, tz1 + 1):
            cham = min(x - tx0, tx1 - x) + min(z - tz0, tz1 - z) < 3
            if cham:
                continue
            edge = x in (tx0, tx1) or z in (tz0, tz1) or min(x - tx0, tx1 - x) + min(z - tz0, tz1 - z) == 3
            for y in range(3, H + 1):
                b.set(x, y, z, MAR if edge else "air")
            b.set(x, H + 1, z, MAR)
    for (fx, fz, ax) in ((cx, tz1, "z"), (cx, tz0, "z"), (tx0, cz, "x"), (tx1, cz, "x")):   # the four great iwans
        for k in (-2, -1, 0, 1, 2):
            for y in range(3, 10):
                x, z = (fx + k, fz) if ax == "z" else (fx, fz + k)
                if abs(k) < 2 and y < 9 - abs(k):
                    b.set(x, y, z, "air")
                elif abs(k) == 2:
                    b.set(x, y, z, "quartz_pillar", axis="y")
        b.opening(*(((fx - 1, 3, fz, fx + 1, 8, fz)) if ax == "z" else ((fx, 3, fz - 1, fx, 8, fz + 1))))
    b.set(cx, 3, cz, "quartz_block")                                    # the cenotaph
    b.set(cx, 4, cz, "smooth_quartz_slab", type="bottom", waterlogged=False)
    b.set(cx - 1, 3, cz, "candle", candles=1, lit=True, waterlogged=False)
    # the drum and the onion dome
    for y in range(H + 2, H + 5):
        for x in range(cx - 6, cx + 7):
            for z in range(cz - 6, cz + 7):
                d = math.hypot(x - cx, z - cz)
                if d <= 5.4:
                    b.set(x, y, z, MAR if d > 4.4 else "air")
    y0 = H + 5

    def onion(x, y, z):
        t = (y - y0) / 12.0                                         # the onion: swelling past the drum, then the point
        if t < 0 or t > 1:
            return False
        if t < 0.4:
            r = 5.4 + 1.3 * math.sin(t / 0.4 * math.pi / 2)
        else:
            r = 6.7 * math.cos((t - 0.4) / 0.6 * math.pi / 2) ** 0.75
        return math.hypot(x - cx, z - cz) <= max(0.6, r)
    from bld_native import shell
    shell(b, cx - 8, cx + 8, y0, y0 + 12, cz - 8, cz + 8, onion, MAR)
    for k in range(3):                                                  # the finial
        b.set(cx, y0 + 12 + k, cz, "gold_block")
    b.set(cx, y0 + 15, cz, "lightning_rod", facing="up", powered=False, waterlogged=False)
    for (x, z) in ((tx0 + 3, tz0 + 3), (tx1 - 3, tz0 + 3), (tx0 + 3, tz1 - 3), (tx1 - 3, tz1 - 3)):
        chhatri(b, x, H + 2, z, mat="smooth_quartz")
    # the minarets at the plinth's corners
    for (x, z) in ((px0 + 1, pz0 + 1), (px1 - 1, pz0 + 1), (px0 + 1, pz1 - 1), (px1 - 1, pz1 - 1)):
        for y in range(3, 22):
            b.set(x, y, z, "quartz_pillar", axis="y")
        for y in (9, 15, 21):                                           # the balconies
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    if dx or dz:
                        b.set(x + dx, y, z + dz, "smooth_quartz_slab", type="top", waterlogged=False)
        chhatri(b, x, 22, z, mat="smooth_quartz")
    # the charbagh: the water channel, its walk, the cypresses and the flower beds
    for z in range(pz1 + 3, D - 1):
        for x in range(13, 20):
            if x in (13, 19):
                b.set(x, 0, z, MAR)
            elif x in (15, 16, 17):
                b.set(x, 0, z, "water")
            else:
                b.set(x, 0, z, "smooth_quartz")
    for z in range(pz1 + 4, D - 2, 4):
        for x in (11, 21):
            b.fill(x, 1, z, x, 2, z, "spruce_log", axis="y")
            b.fill(x, 3, z, x, 5, z, "spruce_leaves", persistent=True, distance=1, waterlogged=False)
        for x in (4, 7, 25, 28):
            b.set(x, 1, z, "poppy" if (x + z) % 2 else "dandelion")
    b.open_air = True
    return b

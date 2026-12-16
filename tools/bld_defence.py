"""City defences: the works a town digs and pours round itself, each manned by its own garrison of townsmen
(vehicle/Garrisons.java). The enemy side of every work is north (-z) as built; the town turns it with the building.

Each builder returns the structure and registers where its men stand, what gun it mounts and where its
searchlight is, in GARRISON; `python tools/gen_structures.py` writes them to data/octocraft/garrison.json, which
the server reads. Posts are (x, y, z, facing, arm): x, z block-centre coordinates in the template, y the block the
man's feet are in, facing in Minecraft degrees (180 = north, toward the enemy), arm rifle / smg / musket.

Template y = 0 is the ground's own top layer: a trench is dug by putting air there.
"""
import json
import os

from structlib import B, bed, chair, door, hang_lantern, ladder, table

GARRISON = {}

N, E, S, W = 180, 270, 0, 90          # facings
S_ = S


def _men(name, crew, posts, gun=None, light=None, kind="infantry", guns=None):
    GARRISON[name] = {"crew": crew, "kind": kind, "posts": [list(p) for p in posts],
                      "gun": gun, "light": light}
    if guns: GARRISON[name]["guns"] = guns


def _sandbags(b, x0, z0, x1, z1, y=1, gaps=()):
    """a ring of sandbags (mud-brick walls) round a pit, open where the gaps are"""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if x in (x0, x1) or z in (z0, z1):
                if (x, z) not in gaps:
                    b.set(x, y, z, "mud_brick_wall")


def _round_pit(b, cx, cz, r, gaps=()):
    for dx in range(-r - 1, r + 2):
        for dz in range(-r - 1, r + 2):
            d = (dx * dx + dz * dz) ** 0.5
            if r - 0.5 <= d < r + 0.5 and (cx + dx, cz + dz) not in gaps:
                b.set(cx + dx, 1, cz + dz, "mud_brick_wall")
            elif d < r - 0.5:
                b.set(cx + dx, 0, cz + dz, "packed_mud")


# ---------------------------------------------------------------- anti-aircraft

def heavy_flak_position():
    """One heavy anti-aircraft gun in a round sandbagged pit, ready-use lockers in the wall, a crew dugout at the
    back. The gun is a real piece (the 8.8 cm Flak's class) the crew lays and fires at enemy aircraft with
    time-fuzed shells; it shoots only while enough men are posted to it."""
    b = B(13, 4, 13)
    b.fill(0, 0, 0, 12, 0, 12, "coarse_dirt")
    _round_pit(b, 6, 6, 5, gaps=((6, 11), (6, 12)))
    for x, z in ((2, 4), (2, 8), (10, 4), (10, 8)):
        b.set(x, 1, z, "barrel", facing="up", open=False)                    # ready-use shells
    # the dugout, roofed with logs and earth
    b.fill(4, 1, 12, 8, 1, 12, "spruce_log", axis="x")
    b.set(6, 1, 12, "air")
    _men("heavy_flak_position", 6, [
        (4.5, 1, 6.5, N, "rifle"), (8.5, 1, 6.5, N, "rifle"),             # layers
        (6.5, 1, 9.5, N, "rifle"), (5.5, 1, 9.5, N, "rifle"),              # loaders
        (3.5, 1, 8.5, N, "rifle"), (9.5, 1, 4.5, N, "rifle")],             # fuze setter, ammunition
        gun={"model": "heavy_aa", "x": 6.5, "y": 1, "z": 6.5, "face": N, "min": 4}, kind="aa")
    return b


def light_flak_position():
    """A light anti-aircraft gun (the town's own 20, 37 or 40 mm) in a square sandbagged pit: quick-firing, for
    low raiders and fighter-bombers."""
    b = B(9, 3, 9)
    b.fill(0, 0, 0, 8, 0, 8, "coarse_dirt")
    b.fill(1, 0, 1, 7, 0, 7, "packed_mud")
    _sandbags(b, 1, 1, 7, 7, gaps=((4, 7),))
    b.set(2, 1, 6, "barrel", facing="up", open=False)
    b.set(6, 1, 6, "barrel", facing="up", open=False)
    _men("light_flak_position", 4, [
        (3.5, 1, 5.5, N, "rifle"), (5.5, 1, 5.5, N, "rifle"), (2.5, 1, 4.5, N, "rifle"), (6.5, 1, 4.5, N, "rifle")],
        gun={"model": "light_aa", "x": 4.5, "y": 1, "z": 4.0, "face": N, "min": 2}, kind="aa")
    return b


def searchlight_post():
    """A 150 cm searchlight on a sandbagged emplacement with its generator: at night its crew sweeps the sky and
    holds any raider it catches in the beam, for the guns."""
    b = B(9, 3, 9)
    b.fill(0, 0, 0, 8, 0, 8, "coarse_dirt")
    _round_pit(b, 4, 4, 3, gaps=((4, 7), (4, 8)))
    b.set(4, 1, 4, "octocraft:searchlight")
    b.set(1, 1, 7, "iron_block")                                             # the generator
    b.set(2, 1, 7, "barrel", facing="up", open=False)
    _men("searchlight_post", 3, [(3.5, 1, 5.5, N, "rifle"), (5.5, 1, 5.5, N, "rifle"), (4.5, 1, 6.5, N, "rifle")],
         light={"x": 4, "y": 1, "z": 4}, kind="light")
    return b


# ---------------------------------------------------------------- bunkers

def _gabions(b, x0, z0, x1, z1, y=1, gaps=()):
    """a ring of gabions (wicker baskets of earth: packed mud capped with a mud-brick wall) round a work"""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x in (x0, x1) or z in (z0, z1)) and (x, z) not in gaps:
                b.set(x, y, z, "packed_mud")
                b.set(x, y + 1, z, "mud_brick_wall")


def blockhouse():
    """A blockhouse: squared logs a foot thick, loopholed on every face, the upper storey jutting out so the
    garrison can fire down on anyone at the walls (the American frontier and the Cape, 1850-1880). Four riflemen."""
    b = B(9, 8, 9)
    b.fill(0, 0, 0, 8, 0, 8, "coarse_dirt")
    b.fill(1, 0, 1, 7, 0, 7, "spruce_planks")
    b.walls(1, 1, 1, 7, 3, 7, "stripped_spruce_log", axis="y")
    b.air(2, 1, 2, 6, 3, 6)
    b.fill(0, 4, 0, 8, 4, 8, "spruce_planks")                                   # the overhanging upper floor
    b.walls(0, 5, 0, 8, 6, 8, "stripped_spruce_log", axis="y")
    b.air(1, 5, 1, 7, 6, 7)
    b.fill(1, 4, 1, 7, 4, 7, "spruce_planks")
    for k in range(5):                                                         # the pyramid roof of shakes
        b.fill(k, 7 + k // 2, k, 8 - k, 7 + k // 2, 8 - k, "spruce_slab" if k % 2 == 0 else "spruce_planks",
               **({"type": "bottom", "waterlogged": False} if k % 2 == 0 else {}))
    for x in (2, 4, 6):                                                        # loopholes, ground floor
        b.set(x, 2, 1, "air"); b.opening(x, 2, 1, x, 2, 1)
        b.set(1, 2, x, "air"); b.opening(1, 2, x, 1, 2, x)
        b.set(7, 2, x, "air"); b.opening(7, 2, x, 7, 2, x)
    for x in (2, 4, 6):                                                        # upper loopholes
        b.set(x, 6, 0, "air"); b.opening(x, 6, 0, x, 6, 0)
    door(b, 4, 1, 7, facing="south", wood="spruce")
    ladder(b, 6, 1, 4, 6, "north")
    hang_lantern(b, 4, 3, 4)
    _men("blockhouse", 4, [(2.5, 1, 2.5, N, "rifle"), (4.5, 1, 2.5, N, "musket"), (6.5, 1, 2.5, N, "rifle"),
                          (2.5, 1, 4.5, W, "musket")], kind="bunker")
    return b


def gun_battery():
    """A field battery's emplacement: an earthen epaulement of gabions with an embrasure, the nation's field gun
    laid across the approach, its ammunition in a covered magazine behind. The gun fires shell and solid shot at
    whatever comes within range; four gunners serve it."""
    b = B(9, 4, 9)
    b.fill(0, 0, 0, 8, 0, 8, "coarse_dirt")
    for x in range(9):
        for z in (0, 1):
            if not 3 <= x <= 5:                                               # the embrasure
                b.set(x, 1, z, "packed_mud"); b.set(x, 2, z, "mud_brick_wall" if z == 0 else "packed_mud")
    for z in range(2, 6):                                                      # the cheeks
        for x in (0, 8):
            b.set(x, 1, z, "packed_mud"); b.set(x, 2, z, "mud_brick_wall")
    b.opening(3, 1, 0, 5, 2, 1)
    b.fill(1, 1, 7, 3, 1, 8, "spruce_planks")                                  # the expense magazine
    b.fill(1, 2, 7, 3, 2, 8, "coarse_dirt")
    b.set(2, 1, 7, "barrel", facing="up", open=False)
    _men("gun_battery", 4, [(2.5, 1, 4.5, N, "rifle"), (6.5, 1, 4.5, N, "rifle"), (3.5, 1, 6.5, N, "rifle"),
                          (5.5, 1, 6.5, N, "musket")],
         gun={"model": "at", "x": 4.5, "y": 1, "z": 3.6, "face": N, "min": 2}, kind="at")
    return b


def rifle_pits():
    """Rifle pits: a trench a section holds, dug a block deep, a parapet of gabions to fire over, traverses so a
    shell can't sweep it (Sevastopol, Petersburg). Eight riflemen."""
    b = B(15, 3, 5)
    b.fill(0, 0, 0, 14, 0, 4, "coarse_dirt")
    b.air(0, 0, 2, 14, 0, 3)
    b.open_foundation = True
    for x in range(15):
        b.set(x, 1, 1, "packed_mud" if x % 2 else "mud_brick_slab", **({} if x % 2 else {"type": "bottom", "waterlogged": False}))
        b.set(x, 1, 4, "coarse_dirt")
    for x in (4, 10):
        b.set(x, 0, 2, "coarse_dirt")
    posts = [(x + 0.5, 0, 2.5, N, "rifle" if k % 2 == 0 else "musket") for k, x in enumerate((1, 3, 6, 8, 12, 13))]
    _men("rifle_pits", 8, posts + [(2.5, 0, 3.5, N, "rifle"), (11.5, 0, 3.5, N, "musket")], kind="infantry")
    return b


def redan():
    """A redan: a small V of earth thrown up with its point to the enemy, three riflemen behind it."""
    b = B(7, 3, 5)
    b.fill(0, 0, 0, 6, 0, 4, "coarse_dirt")
    for x, z in ((3, 0), (2, 1), (4, 1), (1, 2), (5, 2), (0, 3), (6, 3)):
        b.set(x, 1, z, "packed_mud")
        b.set(x, 2, z, "mud_brick_wall")
    _men("redan", 3, [(3.5, 1, 1.5, N, "rifle"), (2.5, 1, 2.5, N, "musket"), (4.5, 1, 2.5, N, "rifle")], kind="infantry")
    return b


def mortar_pit():
    """A coehorn battery: the little mortar in a round pit of gabions, lobbing shells over the parapet onto any
    enemy the town's men can see within its reach."""
    b = B(7, 3, 7)
    b.fill(0, 0, 0, 6, 0, 6, "coarse_dirt")
    _round_pit(b, 3, 3, 2, gaps=((3, 5),))
    b.set(1, 1, 5, "barrel", facing="up", open=False)
    _men("mortar_pit", 3, [(2.5, 1, 4.5, N, "rifle"), (4.5, 1, 4.5, N, "rifle"), (3.5, 1, 5.5, N, "musket")],
         gun={"model": "mortar", "x": 3.5, "y": 1, "z": 3.0, "face": N, "min": 2}, kind="mortar")
    return b


# ---------------------------------------------------------------- obstacles

def chevaux_de_frise():
    """Chevaux-de-frise: logs bristling with sharpened stakes, chained end to end across the approach. Horses
    won't face them; men must climb through slowly."""
    b = B(15, 3, 3)
    b.fill(0, 0, 0, 14, 0, 2, "coarse_dirt")
    for x in range(15):
        b.set(x, 1, 1, "stripped_oak_log", axis="x")
        if x % 2 == 0:
            b.set(x, 2, 1, "oak_fence")
            b.set(x, 1, 0, "oak_fence")
            b.set(x, 1, 2, "oak_fence")
    _men("chevaux_de_frise", 0, [], kind="obstacle")
    return b


def abatis():
    """An abatis: felled trees laid with their sharpened branches toward the enemy, men caught in it under fire."""
    b = B(15, 3, 4)
    b.fill(0, 0, 0, 14, 0, 3, "coarse_dirt")
    for x in range(0, 15, 3):
        b.set(x, 1, 2, "oak_log", axis="z")
        b.set(x, 1, 3, "oak_log", axis="z")
        for dx in (-1, 0, 1):
            if 0 <= x + dx < 15:
                b.set(x + dx, 1, 1, "oak_leaves", persistent=True, distance=7, waterlogged=False)
                b.set(x + dx, 1, 0, "cobweb" if dx == 0 else "oak_leaves", **({} if dx == 0 else {"persistent": True, "distance": 7, "waterlogged": False}))
        b.set(x, 2, 2, "oak_leaves", persistent=True, distance=7, waterlogged=False)
    _men("abatis", 0, [], kind="obstacle")
    return b


def _minefield(kind):
    b = B(15, 2, 15)
    b.fill(0, 0, 0, 14, 0, 14, "dirt")
    for x in range(15):
        for z in range(15):
            if (x + 2 * z) % 3 == 0:
                b.set(x, 1, z, "octocraft:" + kind)
    for x in (0, 7, 14):
        b.set(x, 1, 14, "oak_fence")
    return b


def torpedo_field():
    """A torpedo field: loaded shells buried with friction primers (Yorktown, 1862), set off by anyone of another
    nation stepping on one; the friendly side's pickets mark it."""
    _men("torpedo_field", 0, [], kind="obstacle")
    return _minefield("ap_mine")


def martello_tower():
    """A Martello tower: a squat round tower of masonry, walls a block and more thick, the door high on the landward
    side up a ladder, a gun on the roof on its traversing platform behind the parapet. Four riflemen and the gun."""
    b = B(11, 10, 11)
    b.fill(0, 0, 0, 10, 0, 10, "coarse_dirt")
    c = 5
    for x in range(11):
        for z in range(11):
            d = ((x - c) ** 2 + (z - c) ** 2) ** 0.5
            if d <= 5.2:
                b.set(x, 0, z, "stone_bricks")
                for y in range(1, 8):
                    if d >= 3.6 or y in (1, 4, 7):
                        b.set(x, y, z, "stone_bricks" if y < 7 else "smooth_stone")
                if d >= 4.4:
                    b.set(x, 8, z, "stone_brick_wall")                         # the parapet
            if d <= 3.5:
                for y in (2, 3, 5, 6):
                    b.set(x, y, z, "air")
    for y in (5, 6):                                                           # the door high up, landward (south)
        b.set(c, y, 9, "air"); b.set(c, y, 10, "air")
    b.opening(c, 5, 9, c, 6, 10)
    b.set(c, 5, 10, "air")
    ladder(b, c, 1, 4, 10, "south")                                             # the ladder up to it, on the wall face
    for x in (3, 7):                                                           # loopholes, seaward
        b.set(x, 6, 1, "air"); b.opening(x, 6, 1, x, 6, 1)
    ladder(b, c, 2, 7, 2, "south")                                             # up the inside of the north wall
    b.opening(c, 2, 2, c, 7, 2)                                                # its hatch onto the roof
    hang_lantern(b, 3, 6, 5)
    _men("martello_tower", 4, [(3.5, 8, 2.5, N, "rifle"), (7.5, 8, 2.5, N, "rifle"), (2.5, 8, 6.5, W, "musket"),
                               (8.5, 8, 6.5, E, "musket")],
         gun={"model": "at", "x": 5.5, "y": 8, "z": 4.0, "face": N, "min": 2}, kind="at")
    return b


def star_fort():
    """A star fort: an earthen square redoubt with a bastion at each corner, a ditch round it, a gun in the
    salient bastion facing the enemy and the garrison along the ramparts. Twelve men and the gun."""
    S = 23
    b = B(S, 4, S)
    b.open_air = True
    b.fill(0, 0, 0, S - 1, 0, S - 1, "coarse_dirt")
    lo, hi = 4, S - 5
    def rampart(x, z):
        b.set(x, 1, z, "packed_mud"); b.set(x, 2, z, "packed_mud"); b.set(x, 3, z, "mud_brick_wall")
    for i in range(lo, hi + 1):                                                # the curtain walls
        for x, z in ((i, lo), (i, hi), (lo, i), (hi, i)):
            rampart(x, z)
    for cx, cz in ((lo, lo), (hi, lo), (lo, hi), (hi, hi)):                    # the bastions: diamonds at the corners
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                if abs(dx) + abs(dz) == 4:
                    rampart(cx + dx, cz + dz)
                elif abs(dx) + abs(dz) < 4:
                    b.set(cx + dx, 1, cz + dz, "packed_mud"); b.set(cx + dx, 2, cz + dz, "packed_mud")
    for i in range(lo + 4, hi - 3):                                            # the banquette behind the curtains
        for x, z in ((i, lo + 1), (i, hi - 1), (lo + 1, i), (hi - 1, i)):
            b.set(x, 1, z, "packed_mud")
    mid = S // 2
    for y in (1, 2, 3):                                                        # the gate, at the back
        b.set(mid, y, hi, "air")
    b.opening(mid, 1, hi, mid, 3, hi)
    b.fill(mid - 2, 1, mid - 2, mid + 2, 1, mid + 2, "spruce_planks")          # the magazine in the middle
    b.fill(mid - 2, 2, mid - 2, mid + 2, 2, mid + 2, "coarse_dirt")
    b.set(mid, 1, mid + 2, "air"); b.set(mid, 2, mid + 2, "air")
    b.set(mid, 1, mid, "barrel", facing="up", open=False)
    posts = []
    for x in (7, 9, 13, 15):
        posts.append((x + 0.5, 2, lo + 1.5, N, "rifle" if x % 4 == 1 else "musket"))
    for z in (8, 12):
        posts.append((lo + 1.5, 2, z + 0.5, W, "rifle")); posts.append((hi - 0.5, 2, z + 0.5, E, "rifle"))
    for x in (8, 14):
        posts.append((x + 0.5, 2, hi - 0.5, S_, "musket"))
    posts += [(lo + 0.5, 3, lo + 2.5, W, "marksman"), (hi + 0.5, 3, lo + 2.5, E, "marksman")]
    _men("star_fort", 12, posts, gun={"model": "at", "x": lo + 0.5, "y": 3, "z": lo - 1.5, "face": N, "min": 2}, kind="at")
    return b


def ring_fort():
    """A ring fort of the Brialmont kind, 1885: a block of concrete sunk behind an earthen glacis, two steel gun cupolas and an
    observation cupola on its roof, a barrack gallery inside, the door at the back. Sixteen men."""
    b = B(31, 8, 25)
    C, D = "light_gray_concrete", "gray_concrete"
    b.fill(0, 0, 0, 30, 0, 24, "coarse_dirt")
    x0, x1, z0, z1 = 4, 26, 5, 19
    for x in range(31):                                                        # the glacis: earth banked up on three sides
        for z in range(z1 + 1):
            k = max(x0 - x, x - x1, z0 - z)
            if k <= 0: continue
            top = 5 - k
            for y in range(1, top + 1): b.set(x, y, z, "grass_block" if y == top else "dirt", **({"snowy": False} if y == top else {}))
            if top >= 1 or k > 0: b.set(x, 0, z, "dirt" if top >= 1 else "grass_block", **({} if top >= 1 else {"snowy": False}))
    b.fill(x0, 0, z0, x1, 5, z1, C)                                            # the concrete block
    for x in range(x0, x1 + 1): b.set(x, 5, z1, D); b.set(x, 5, z0, D)
    for z in range(z0, z1 + 1): b.set(x0, 5, z, D); b.set(x1, 5, z, D)
    b.air(7, 1, 8, 12, 3, 16); b.air(18, 1, 8, 23, 3, 16); b.air(14, 1, 8, 16, 3, 16)   # barrack, store, gallery
    b.fill(7, 0, 8, 12, 0, 16, "spruce_planks"); b.fill(18, 0, 8, 23, 0, 16, "spruce_planks"); b.fill(14, 0, 8, 16, 0, z1, "stone_bricks")
    for x in (13, 17): b.air(x, 1, 13, x, 2, 13)                               # doorways off the gallery
    b.air(15, 1, 17, 15, 2, z1); door(b, 15, 1, z1 - 1, facing="north", wood="spruce"); b.set(15, 3, z1, "chiseled_stone_bricks")
    for z in (8, 10, 12): bed(b, 8, 1, z, facing="west", color="gray")
    for z in (15, 16):
        for x in (7, 8): b.set(x, 1, z, "barrel", facing="up", open=False)
    table(b, 11, 1, 10); chair(b, 11, 1, 11, "south")
    for x in range(19, 24):                                                    # shells and stores
        for z in (8, 9): b.set(x, 1, z, "barrel", facing="up", open=False)
    b.set(23, 1, 15, "iron_block"); b.set(23, 1, 16, "crafting_table"); b.set(22, 2, 9, "barrel", facing="up", open=False)
    for x, z in ((10, 13), (20, 13), (15, 15)): hang_lantern(b, x, 3, z)
    ladder(b, 15, 1, 5, 8, "south"); b.opening(15, 1, 8, 15, 6, 8)             # up to the roof
    b.set(15, 6, 8, "air")
    for x in range(x0, x1 + 1):                                                # the parapet
        b.set(x, 6, z0, C)
        if x % 3 == 0: b.set(x, 6, z0, "air")
    for z in range(z0, z1 + 1): b.set(x0, 6, z, C if z % 3 else "air"); b.set(x1, 6, z, C if z % 3 else "air")
    for cx in (9, 21):                                                         # the cupolas' collars of steel and concrete
        for x in range(cx - 3, cx + 4):
            for z in range(8, 15):
                r = ((x - cx) ** 2 + (z - 11) ** 2) ** 0.5
                if r < 2.6: b.set(x, 5, z, "polished_andesite")
                elif r < 3.5: b.set(x, 6, z, "smooth_stone_slab", type="bottom", waterlogged=False)
    for x, z in ((14, 12), (15, 12), (16, 12), (15, 11), (15, 13)): b.set(x, 6, z, "iron_block" if (x, z) == (15, 12) else "smooth_stone_slab", **({} if (x, z) == (15, 12) else {"type": "bottom", "waterlogged": False}))
    b.set(15, 7, 12, "heavy_weighted_pressure_plate", power=0)                 # the lookout's steel cap
    posts = [(x + 0.5, 6, z0 + 1.5, N, "rifle" if i % 2 else "marksman") for i, x in enumerate((6, 12, 13, 17, 18, 24))]
    posts += [(x0 + 1.5, 6, 15.5, W, "rifle"), (x1 - 0.5, 6, 15.5, E, "rifle"), (7.5, 6, z1 - 0.5, S_, "rifle"), (23.5, 6, z1 - 0.5, S_, "rifle"), (13.5, 1, 21.5, S_, "rifle"), (17.5, 1, 21.5, S_, "rifle")]
    _men("ring_fort", 16, posts, guns=[{"model": "cupola", "x": x + 0.5, "y": 6, "z": 11.5, "face": N, "min": 6} for x in (9, 21)], kind="cupola")
    return b


def _pick(x, y, z, *choices):
    """a weathered mix that comes out the same every time: choices are (block, share)"""
    h = ((x * 73856093) ^ (y * 19349663) ^ (z * 83492791)) & 0xFFFF
    h = ((h * 40503) >> 4) % 100
    for name, share in choices:
        if h < share:
            return name
        h -= share
    return choices[0][0]


def bastion_fort():
    """The star fort: a square fort after Vauban with four pointed bastions, 69 blocks across. Brick scarps on a stone
    footing with stone quoins and cordon, turfed parapets cut by embrasures, a dry ditch crossed by a bridge to the
    gate in the south curtain, vaulted casemates round the parade, a powder magazine, a sentry turret on each salient."""
    import math
    S, c = 69, 34
    b = B(S, 11, S)
    b.open_air = True
    b.open_foundation = True
    top = 4                                                                    # the terreplein's surface
    q = [(30, -30), (27, -14), (19, -12), (19, 12), (27, 14), (30, 30)]        # the east front; the others are it turned
    poly = []
    for _ in range(4):
        poly += q[:-1]
        q = [(-z, x) for x, z in q]
    edges = list(zip(poly, poly[1:] + poly[:1]))

    def inside(x, z):
        r = False
        for (ax, az), (bx, bz) in edges:
            if (az > z) != (bz > z) and x < (bx - ax) * (z - az) / (bz - az) + ax:
                r = not r
        return r

    def edge(x, z):
        """distance to the trace, how far along that side, the side's length"""
        best = (1e9, 0, 0)
        for (ax, az), (bx, bz) in edges:
            L = math.hypot(bx - ax, bz - az)
            t = max(0, min(L, ((x - ax) * (bx - ax) + (z - az) * (bz - az)) / L))
            d = math.hypot(x - ax - (bx - ax) * t / L, z - az - (bz - az) * t / L)
            if d < best[0]:
                best = (d, t, L)
        return best

    def footing(x, y, z):
        return _pick(x, y, z, ("stone_bricks", 62), ("mossy_stone_bricks", 14), ("cracked_stone_bricks", 12), ("andesite", 12))

    for X in range(S):
        for Z in range(S):
            x, z = X - c, Z - c
            m = max(abs(x), abs(z))
            d, t, L = edge(x, z)
            if not inside(x, z) and d > 0.5:
                if d <= 3.6:
                    b.set(X, 0, Z, "air")                                      # the ditch
                elif d <= 4.6:
                    b.set(X, 0, Z, _pick(X, 0, Z, ("cobblestone", 70), ("mossy_cobblestone", 30)))     # the counterscarp
                else:
                    b.set(X, 0, Z, "grass_block", snowy=False)
                continue
            if m < 12:                                                         # the parade
                b.set(X, 0, Z, "cobblestone" if abs(x) <= 1 or abs(z) <= 1 else
                      _pick(X, 0, Z, ("gravel", 50), ("coarse_dirt", 35), ("cobblestone", 15)))
                continue
            quoin = min(t, L - t) < 1.6 and L > 10
            b.set(X, 0, Z, footing(X, 0, Z))
            if d <= 1.3:                                                       # the scarp: footing, brick, cordon, parapet
                b.set(X, 1, Z, footing(X, 1, Z))
                for y in (2, 3):
                    b.set(X, y, Z, "stone_bricks" if quoin else "bricks")
                b.set(X, top, Z, "polished_andesite")
                b.set(X, top + 1, Z, "stone_bricks" if quoin else "bricks")
            elif m == 12:                                                      # the parade wall
                for y in (1, 2, 3):
                    b.set(X, y, Z, footing(X, y, Z) if y == 1 else "bricks")
                b.set(X, top, Z, "polished_andesite")
            else:
                for y in (1, 2, 3):
                    b.set(X, y, Z, "dirt")
                if d <= 3.2:
                    b.set(X, top, Z, "dirt")
                    b.set(X, top + 1, Z, "grass_block", snowy=False)
                else:
                    b.set(X, top, Z, _pick(X, top, Z, ("coarse_dirt", 45), ("packed_mud", 30), ("grass_block", 25)))
            if d <= 3.2 and L > 10 and 4 <= t <= L - 4 and abs((t - L / 2) / 6 - round((t - L / 2) / 6)) * 6 < 0.6:
                b.set(X, top + 1, Z, "air")                                    # an embrasure, paved
                b.set(X, top, Z, "polished_andesite")
            elif 3.2 < d <= 6.2 and m > 12 and L > 10 and 3 <= t <= L - 3 and abs((t - L / 2) / 6 - round((t - L / 2) / 6)) * 6 < 1.6:
                b.set(X, top, Z, "spruce_planks")                              # the gun platform behind it

    def at(side, along, deep):
        """a spot of the north, east or west curtain: along it, and deep from the parade wall outwards"""
        return {"n": (c + along, c - 12 - deep), "e": (c + 12 + deep, c + along), "w": (c - 12 - deep, c - along)}[side]

    for side in "new":                                                         # the casemates
        for k in (-7, 0, 7):
            for a in range(-3, 4):
                for deep in range(1, 5):
                    X, Z = at(side, k + a, deep)
                    wall = abs(a) == 3 or deep == 4
                    b.set(X, 0, Z, "spruce_planks" if not wall else "stone_bricks")
                    for y in (1, 2, 3):
                        b.set(X, y, Z, ("bricks" if y > 1 else "stone_bricks") if wall else "air")
                    b.set(X, top, Z, "stone_bricks")
            for a in (-1, 0, 1):                                               # the arch to the parade
                X, Z = at(side, k + a, 0)
                for y in (1, 2, 3):
                    b.set(X, y, Z, "air")
            up = {"n": ("west", "east"), "e": ("north", "south"), "w": ("south", "north")}[side]
            for a, f in ((-1, up[0]), (1, up[1])):
                X, Z = at(side, k + a, 0)
                b.set(X, 3, Z, "brick_stairs", facing=f, half="top", shape="straight", waterlogged=False)
            X, Z = at(side, k, 2)
            hang_lantern(b, X, 3, Z)
            for a, deep, what in ((-2, 3, "barrel"), (-1, 3, "barrel"), (2, 3, "hay_block"), (2, 2, "hay_block" if k else "barrel")):
                X, Z = at(side, k + a, deep)
                b.set(X, 1, Z, what, **({"facing": "up", "open": False} if what == "barrel" else {"axis": "y"}))

    # the gate, through the south curtain, with its bridge over the ditch
    for Z in range(c + 12, S):
        for a in range(-2, 3):
            inner = abs(a) <= 1
            if Z <= c + 19:
                b.set(c + a, 0, Z, "cobblestone" if inner else "stone_bricks")
                for y in (1, 2, 3):
                    b.set(c + a, y, Z, "air" if inner else "stone_bricks")
                b.set(c + a, top, Z, "stone_bricks")
                if Z >= c + 16:
                    b.set(c + a, top + 1, Z, "stone_bricks")
            elif inner:
                b.set(c + a, 0, Z, "spruce_planks" if Z <= c + 23 else "cobblestone")
    for a in (-2, -1, 0, 1, 2):                                                # its front: a stone pediment
        b.set(c + a, top + 2, c + 19, "stone_brick_slab", type="bottom", waterlogged=False)
    b.set(c, top + 2, c + 19, "chiseled_stone_bricks")
    for Z in (c + 12, c + 19):
        b.opening(c - 1, 1, Z, c + 1, 3, Z)
        for a, f in ((-1, "west"), (1, "east")):
            b.set(c + a, 3, Z, "stone_brick_stairs", facing=f, half="top", shape="straight", waterlogged=False)
    hang_lantern(b, c, 3, c + 15)
    for a in (-2, 2):                                                          # the bridge's rails
        for Z in range(c + 20, c + 24):
            b.set(c + a, 0, Z, "spruce_planks")
            b.set(c + a, 1, Z, "spruce_fence")

    for sx in (-1, 1):                                                         # stairs up to the ramparts, both sides of the gate
        for k in range(4):
            for Z in (c + 10, c + 11):
                X = c + sx * (4 + k)
                for y in range(1, k + 1):
                    b.set(X, y, Z, "stone_bricks")
                b.set(X, k + 1, Z, "stone_brick_stairs", facing="east" if sx > 0 else "west", half="bottom", shape="straight", waterlogged=False)
        for X in (c + sx * 8, c + sx * 9):
            for Z in (c + 10, c + 11):
                for y in (1, 2, 3):
                    b.set(X, y, Z, "stone_bricks")
                b.set(X, top, Z, "polished_andesite")

    # the powder magazine in the middle of the parade: thick walls, buttresses, a steep stone roof
    x0, x1, z0, z1 = c - 3, c + 3, c - 4, c + 2
    b.fill(x0, 0, z0, x1, 0, z1, "stone_bricks")
    b.walls(x0, 1, z0, x1, 3, z1, "bricks")
    for X in (x0, x1):
        for Z in (z0, z1):
            for y in (1, 2, 3):
                b.set(X, y, Z, "stone_bricks")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    for i in range(4):
        for Z in range(z0, z1 + 1):
            if i == 3:
                b.set(c, 4 + i, Z, "deepslate_tile_slab", type="bottom", waterlogged=False)
            else:
                b.set(x0 + i, 4 + i, Z, "deepslate_tile_stairs", facing="east", half="bottom", shape="straight", waterlogged=False)
                b.set(x1 - i, 4 + i, Z, "deepslate_tile_stairs", facing="west", half="bottom", shape="straight", waterlogged=False)
        for X in range(x0 + i + 1, x1 - i):
            for Z in (z0, z1):
                b.set(X, 4 + i, Z, "bricks")
    b.fill(x0 + 1, 4, z0 + 1, x1 - 1, 4, z1 - 1, "spruce_planks")
    door(b, c, 1, z1, facing="south", wood="spruce")
    for X, Z in ((x0 + 1, z0 + 1), (x0 + 2, z0 + 1), (x1 - 1, z0 + 1), (x1 - 1, z0 + 2), (x0 + 1, z0 + 2)):
        b.set(X, 1, Z, "barrel", facing="up", open=False)
    hang_lantern(b, c, 3, c - 1)

    for sx, sz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        # a sentry turret on each salient
        X, Z = c + sx * 27, c + sz * 27
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                b.set(X + dx, top, Z + dz, "polished_andesite")
                for y in (5, 6, 7):
                    b.set(X + dx, y, Z + dz, "air" if dx == dz == 0 else "stone_bricks" if dx and dz else "bricks")
                b.set(X + dx, 8, Z + dz, "deepslate_tile_slab" if (dx or dz) else "deepslate_tiles",
                      **({"type": "bottom", "waterlogged": False} if (dx or dz) else {}))
        b.set(X, 9, Z, "stone_brick_wall")
        for dx, dz in ((sx, 0), (0, sz)):
            b.set(X + dx, 6, Z + dz, "air")                                    # the slits
        for y in (5, 6):
            b.set(X - sx, y, Z, "air")                                         # the way in
        # lamps on the bastions and the parade
        for X, Z, y in ((c + sx * 21, c + sz * 21, top + 1), (c + sx * 9, c + sz * 5, 1)):
            b.set(X, y, Z, "spruce_fence")
            b.set(X, y + 1, Z, "lantern", hanging=False, waterlogged=False)

    f = top + 1
    posts = []
    for a in (-9, -3, 3, 9):
        posts.append((c + a + 0.5, f, c - 14.5, N, "rifle" if a % 2 == 0 else "musket"))
        posts.append((c + 15.5, f, c + a + 0.5, E, "rifle"))
        posts.append((c - 14.5, f, c + a + 0.5, W, "musket"))
    for a in (-6, 6):
        posts.append((c + a + 0.5, f, c + 15.5, S_, "rifle"))
    for sx in (-1, 1):                                                         # the bastions
        posts.append((c + sx * 20 + 0.5, f, c - 23.5, N, "rifle"))
        posts.append((c + sx * 24 + 0.5, f, c - 19.5, E if sx > 0 else W, "rifle"))
        posts.append((c + sx * 20 + 0.5, f, c + 24.5, S_, "musket"))
        posts.append((c + sx * 24 + 0.5, f, c + 20.5, E if sx > 0 else W, "rifle"))
    posts += [(c - 0.5, 1, c + 10.5, S_, "musket"), (c + 1.5, 1, c + 10.5, S_, "musket")]
    # the men by the gun come first: a half-filled garrison still works it
    _men("bastion_fort", 24, posts, gun={"model": "at", "x": c + 0.5, "y": f, "z": c - 14.6, "face": N, "min": 2}, kind="at")
    return b


ALL = ["ring_fort", "blockhouse", "gun_battery", "rifle_pits", "redan", "martello_tower", "star_fort", "bastion_fort"]


def write_garrison(root):
    for n in ALL:
        if n not in GARRISON:
            globals()[n]()
    p = os.path.join(root, "data", "octocraft", "garrison.json")
    with open(p, "w") as f:
        json.dump({n: GARRISON[n] for n in ALL}, f, indent=1)

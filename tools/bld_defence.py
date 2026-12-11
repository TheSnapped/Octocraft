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

from structlib import B, door, hang_lantern, ladder

GARRISON = {}

N, E, S, W = 180, 270, 0, 90          # facings
S_ = S


def _men(name, crew, posts, gun=None, light=None, kind="infantry"):
    GARRISON[name] = {"crew": crew, "kind": kind, "posts": [list(p) for p in posts],
                      "gun": gun, "light": light}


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


ALL = ["blockhouse", "gun_battery", "rifle_pits", "redan", "martello_tower", "star_fort"]


def write_garrison(root):
    for n in ALL:
        if n not in GARRISON:
            globals()[n]()
    p = os.path.join(root, "data", "octocraft", "garrison.json")
    with open(p, "w") as f:
        json.dump({n: GARRISON[n] for n in ALL}, f, indent=1)

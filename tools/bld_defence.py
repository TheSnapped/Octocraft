"""City defences: the works a town digs and pours round itself, each manned by its own garrison of townsmen
(vehicle/Garrisons.java). The enemy side of every work is north (-z) as built; the town turns it with the building.

Each builder returns the structure and registers where its men stand, what gun it mounts and where its
searchlight is, in GARRISON; `python tools/gen_structures.py` writes them to data/octocraft/garrison.json, which
the server reads. Posts are (x, y, z, facing, arm): x, z block-centre coordinates in the template, y the block the
man's feet are in, facing in Minecraft degrees (180 = north, toward the enemy), arm rifle / smg / lmg.

Template y = 0 is the ground's own top layer: a trench is dug by putting air there.
"""
import json
import os

from structlib import B, door, hang_lantern

GARRISON = {}

N, E, S, W = 180, 270, 0, 90          # facings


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

def mg_bunker():
    """A concrete machine-gun pillbox: walls a block thick, a roof of two, a long slit to the front and one to
    each side, the door at the back. Two machine guns and a rifleman."""
    b = B(7, 5, 7)
    b.fill(0, 0, 0, 6, 0, 6, "gray_concrete")
    b.walls(0, 1, 0, 6, 3, 6, "gray_concrete")
    b.air(1, 1, 1, 5, 3, 5)
    b.fill(0, 4, 0, 6, 4, 6, "gray_concrete")
    b.air(1, 2, 0, 5, 2, 0)                                                   # the front slit
    b.set(0, 2, 2, "air")                                                      # side slits
    b.set(6, 2, 2, "air")
    b.opening(1, 2, 0, 5, 2, 0)
    b.opening(0, 2, 2, 0, 2, 2)
    b.opening(6, 2, 2, 6, 2, 2)
    door(b, 3, 1, 6, facing="south", wood="spruce")
    hang_lantern(b, 3, 3, 4)
    _men("mg_bunker", 3, [(2.5, 1, 1.5, N, "lmg"), (4.5, 1, 1.5, N, "lmg"), (5.5, 1, 2.5, E, "rifle")], kind="bunker")
    return b


def at_bunker():
    """An anti-tank casemate: thick concrete with a wide embrasure, the town's anti-tank gun inside laid across
    the approach; its crew fires armour-piercing at enemy vehicles in its arc."""
    b = B(9, 5, 9)
    b.fill(0, 0, 0, 8, 0, 8, "gray_concrete")
    b.walls(0, 1, 0, 8, 3, 8, "gray_concrete")
    b.air(1, 1, 1, 7, 3, 7)
    b.fill(0, 4, 0, 8, 4, 8, "gray_concrete")
    b.air(2, 1, 0, 6, 2, 0)                                                   # the embrasure
    b.opening(2, 1, 0, 6, 2, 0)
    door(b, 4, 1, 8, facing="south", wood="spruce")
    b.set(1, 1, 6, "barrel", facing="up", open=False)
    b.set(7, 1, 6, "barrel", facing="up", open=False)
    hang_lantern(b, 4, 3, 6)
    _men("at_bunker", 4, [(3.5, 1, 5.5, N, "rifle"), (5.5, 1, 5.5, N, "rifle"), (2.5, 1, 6.5, N, "rifle"),
                          (6.5, 1, 6.5, N, "smg")],
         gun={"model": "at", "x": 4.5, "y": 1, "z": 3.2, "face": N, "min": 2}, kind="at")
    return b


# ---------------------------------------------------------------- infantry works

def rifle_trench():
    """A fire trench a section holds: dug a block deep, a half-height sandbag parapet to fire over, traverses
    every few yards so one shell can't sweep it. Six riflemen and two light machine guns."""
    b = B(15, 3, 5)
    b.fill(0, 0, 0, 14, 0, 4, "coarse_dirt")
    b.air(0, 0, 2, 14, 0, 3)                                                   # the trench
    b.open_foundation = True                                                   # dug on purpose
    for x in range(15):
        b.set(x, 1, 1, "mud_brick_slab", type="bottom", waterlogged=False)    # the parapet
        b.set(x, 1, 4, "coarse_dirt")                                          # the parados, the spoil behind
    for x in (4, 10):                                                          # traverses
        b.set(x, 0, 2, "coarse_dirt")
    posts = [(x + 0.5, 0, 2.5, N, "rifle") for x in (1, 3, 6, 8, 12, 13)]
    posts[2] = (6.5, 0, 2.5, N, "lmg")
    posts[5] = (13.5, 0, 2.5, N, "lmg")
    _men("rifle_trench", 8, posts + [(2.5, 0, 3.5, N, "rifle"), (11.5, 0, 3.5, N, "rifle")], kind="infantry")
    return b


def mg_nest():
    """A machine-gun nest: a horseshoe of sandbags open to the rear, the gun and its number two."""
    b = B(5, 2, 5)
    b.fill(0, 0, 0, 4, 0, 4, "coarse_dirt")
    for x, z in ((0, 1), (1, 0), (2, 0), (3, 0), (4, 1), (0, 2), (4, 2), (0, 3), (4, 3)):
        b.set(x, 1, z, "mud_brick_wall")
    _men("mg_nest", 2, [(2.5, 1, 1.5, N, "lmg"), (2.5, 1, 2.5, N, "rifle")], kind="infantry")
    return b


def mortar_pit():
    """A mortar dug in behind the line: its crew bombs any enemy the town's men can see within its reach."""
    b = B(7, 2, 7)
    b.fill(0, 0, 0, 6, 0, 6, "coarse_dirt")
    _round_pit(b, 3, 3, 2, gaps=((3, 5),))
    b.set(1, 1, 5, "barrel", facing="up", open=False)
    _men("mortar_pit", 3, [(2.5, 1, 4.5, N, "rifle"), (4.5, 1, 4.5, N, "rifle"), (3.5, 1, 5.5, N, "rifle")],
         gun={"model": "mortar", "x": 3.5, "y": 1, "z": 3.0, "face": N, "min": 2}, kind="mortar")
    return b


# ---------------------------------------------------------------- obstacles

def dragons_teeth():
    """Concrete dragon's teeth, three staggered rows: a tank can neither climb nor squeeze between them; men
    walk through."""
    b = B(15, 3, 5)
    b.fill(0, 0, 0, 14, 0, 4, "coarse_dirt")
    for row, z in enumerate((0, 2, 4)):
        for x in range(row % 2, 15, 2):
            b.set(x, 1, z, "smooth_stone")
            b.set(x, 2, z, "smooth_stone_slab", type="bottom", waterlogged=False)
    _men("dragons_teeth", 0, [], kind="obstacle")
    return b


def barbed_wire():
    """Two belts of barbed wire on pickets: men get hung up in it under fire; any vehicle drives it flat."""
    b = B(15, 2, 4)
    b.fill(0, 0, 0, 14, 0, 3, "coarse_dirt")
    for z in (0, 3):
        for x in range(15):
            b.set(x, 1, z, "oak_fence" if x % 3 == 0 else "cobweb")
    for x in range(1, 15, 4):
        b.set(x, 1, 1, "cobweb")
        b.set(x + 2, 1, 2, "cobweb")
    _men("barbed_wire", 0, [], kind="obstacle")
    return b


def _minefield(kind):
    b = B(15, 2, 15)
    b.fill(0, 0, 0, 14, 0, 14, "dirt")                                         # dug over and raked back
    for x in range(15):
        for z in range(15):
            # a staggered pattern a man or a tank can't find a straight way through
            if (x + 2 * z) % 3 == 0 and (kind == "ap_mine" or (x + z) % 2 == 0):
                b.set(x, 1, z, "octocraft:" + kind)
    for x in (0, 7, 14):                                                       # the friendly side's warning pickets
        b.set(x, 1, 14, "oak_fence")
    return b


def ap_minefield():
    """Anti-personnel mines sown in a staggered pattern: set off by anyone of another nation stepping on one."""
    _men("ap_minefield", 0, [], kind="obstacle")
    return _minefield("ap_mine")


def at_minefield():
    """Anti-tank mines: only a vehicle's weight sets one off, and it blows the tracks or the belly in."""
    _men("at_minefield", 0, [], kind="obstacle")
    return _minefield("at_mine")


ALL = ["heavy_flak_position", "light_flak_position", "searchlight_post", "mg_bunker", "at_bunker", "rifle_trench",
       "mg_nest", "mortar_pit", "dragons_teeth", "barbed_wire", "ap_minefield", "at_minefield"]


def write_garrison(root):
    for n in ALL:
        if n not in GARRISON:
            globals()[n]()
    p = os.path.join(root, "data", "octocraft", "garrison.json")
    with open(p, "w") as f:
        json.dump({n: GARRISON[n] for n in ALL}, f, indent=1)

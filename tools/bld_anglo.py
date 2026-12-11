"""Anglo-American style of the 1830s: New England clapboard houses, Federal brick rows, Georgian terraces, a Greek
Revival civic hall, a coaching inn."""
from structlib import hang_lantern, B, pane, door, stairs, slab, fence_x, gable_roof, gable_roof_z, flat_roof  # noqa: F401

SIDING = "birch_planks"        # clapboard
TRIM = "quartz_block"          # white trim and corner boards
PILLAR = "quartz_pillar"
BASE = "stone_bricks"


def iron_fence(b, x0, x1, y, z, skip=()):
    for x in range(x0, x1 + 1):
        if x in skip:
            continue
        b.set(x, y, z, "iron_bars", east=x < x1 and x + 1 not in skip, west=x > x0 and x - 1 not in skip,
              north=False, south=False, waterlogged=False)


def housing():
    """Two San Francisco row houses: a three-storey Italianate with a bay window and a gabled Victorian with a
    porch, arches and a balcony."""
    b = B(15, 16, 13)
    b.fill(0, 0, 0, 14, 0, 12, "smooth_stone")                      # lot and pavement

    # ---- House A: Italianate, x 0..6, storeys at y2-4, y6-8, y10-12 ----
    b.fill(0, 1, 1, 6, 1, 9, BASE)                                  # raised basement
    b.walls(0, 2, 1, 6, 12, 9, SIDING)
    for x in (0, 6):
        for z in (1, 9):
            b.fill(x, 2, z, x, 12, z, TRIM)                          # corner boards
    b.air(1, 2, 2, 5, 12, 8)
    for y in (5, 9):
        b.fill(1, y, 2, 5, y, 8, "spruce_planks")
    b.fill(1, 1, 2, 5, 1, 8, "spruce_planks")
    # bay window: x1..4 projecting to z10
    b.fill(1, 1, 10, 4, 1, 10, BASE)
    for y in range(2, 13):
        b.set(1, y, 10, TRIM)
        b.set(4, y, 10, TRIM)
        for x in (2, 3):
            if y % 4 in (3, 0):                                     # y3-4, y7-8, y11-12 glass
                pane(b, x, y, 10)
            else:
                b.set(x, y, 10, SIDING)
    b.air(2, 2, 9, 3, 12, 9)                                         # bay opens into the rooms
    for y in (5, 9):
        b.set(2, y, 9, "spruce_planks"), b.set(3, y, 9, "spruce_planks")
    b.fill(1, 13, 10, 4, 13, 10, "quartz_slab", type="bottom", waterlogged=False)
    # door, transom and stoop at x5
    door(b, 5, 2, 9, wood="dark_oak")
    pane(b, 5, 4, 9)
    b.set(5, 1, 10, BASE)
    b.set(6, 1, 10, BASE)
    stairs(b, 5, 1, 11, "stone_brick", "north")
    for y in (7, 11):
        pane(b, 5, y, 9), pane(b, 5, y + 1, 9)
    # side windows
    for z in (3, 6):
        for y0 in (3, 7, 11):
            pane(b, 0, y0, z, axis_x=False), pane(b, 0, y0 + 1, z, axis_x=False)
    # cornice and flat roof
    for x in (0, 5, 6):
        stairs(b, x, 13, 10, "quartz", "north", half="top")
    for x in range(0, 7):
        b.set(x, 13, 9, TRIM)
        b.set(x, 13, 1, TRIM)
    b.fill(0, 13, 2, 0, 13, 8, TRIM)
    b.fill(6, 13, 2, 6, 13, 8, TRIM)
    b.fill(1, 13, 2, 5, 13, 8, "smooth_stone_slab", type="bottom", waterlogged=False)
    fence_x(b, 0, 6, 14, 9, name="birch_fence")

    # ---- House B: gabled Victorian, x 8..14, storeys y2-4 and y6-8 ----
    b.fill(8, 1, 1, 14, 1, 9, BASE)
    b.walls(8, 2, 1, 14, 8, 9, SIDING)
    for x in (8, 14):
        for z in (1, 9):
            b.fill(x, 2, z, x, 8, z, TRIM)
    b.air(9, 2, 2, 13, 8, 8)
    b.fill(9, 1, 2, 13, 1, 8, "spruce_planks")
    b.fill(9, 5, 2, 13, 5, 8, "spruce_planks")
    gable_roof_z(b, 8, 14, 1, 10, 9, mat="dark_oak", gable=SIDING)
    pane(b, 11, 10, 9)                                               # round gable window (oculus)
    b.set(11, 11, 9, TRIM), b.set(10, 10, 9, TRIM), b.set(12, 10, 9, TRIM)
    door(b, 11, 2, 9, wood="dark_oak")
    for x in (9, 13):
        pane(b, x, 3, 9), pane(b, x, 4, 9)
        pane(b, x, 6, 9), pane(b, x, 7, 9)
    pane(b, 11, 6, 9), pane(b, 11, 7, 9)
    for z in (3, 6):
        pane(b, 14, 3, z, axis_x=False), pane(b, 14, 4, z, axis_x=False)
        pane(b, 14, 6, z, axis_x=False), pane(b, 14, 7, z, axis_x=False)
    # porch: floor, posts, arches, balcony above
    b.fill(8, 1, 10, 14, 1, 11, BASE)
    for x in (8, 11, 14):
        b.fill(x, 2, 11, x, 4, 11, PILLAR, axis="y")
    for x in (9, 12):
        stairs(b, x, 4, 11, "quartz", "east", half="top")
    for x in (10, 13):
        stairs(b, x, 4, 11, "quartz", "west", half="top")
    b.fill(8, 5, 10, 14, 5, 11, "birch_slab", type="bottom", waterlogged=False)
    fence_x(b, 8, 14, 6, 11, name="birch_fence")
    stairs(b, 11, 1, 12, "stone_brick", "north")
    # front railings and lanterns
    iron_fence(b, 0, 14, 1, 12, skip=(5, 11))
    b.set(8, 2, 12, "stone_brick_wall", up=True, east="none", west="none", north="none", south="none", waterlogged=False)
    b.set(8, 3, 12, "lantern", hanging=False, waterlogged=False)
    hang_lantern(b, 3, 4, 5)
    hang_lantern(b, 11, 4, 5)
    return b


def town_hall():
    """Greek Revival town hall: white portico, clapboard body, slate roof, cupola with flagpole."""
    b = B(15, 19, 14)
    b.fill(0, 0, 0, 14, 0, 13, BASE)
    b.walls(1, 1, 1, 13, 8, 9, SIDING)
    for x in (1, 13):
        for z in (1, 9):
            b.fill(x, 1, z, x, 8, z, TRIM)
    b.fill(1, 8, 1, 13, 8, 9, TRIM)                                  # frieze band
    b.air(2, 1, 2, 12, 7, 8)
    b.fill(2, 0, 2, 12, 0, 8, "spruce_planks")
    b.fill(2, 4, 2, 12, 4, 8, "spruce_planks")
    b.fill(2, 4, 5, 3, 4, 7, "air")                                  # stairwell
    for i, z in enumerate((7, 6, 5)):
        stairs(b, 2, 1 + i, z, "spruce", "north")
    # tall windows
    for x in (3, 5, 9, 11):
        for y in (2, 5):
            pane(b, x, y, 9), pane(b, x, y + 1, 9)
            pane(b, x, y, 1), pane(b, x, y + 1, 1)
    for z in (3, 5, 7):
        for y in (2, 5):
            pane(b, 1, y, z, axis_x=False), pane(b, 1, y + 1, z, axis_x=False)
            pane(b, 13, y, z, axis_x=False), pane(b, 13, y + 1, z, axis_x=False)
    door(b, 7, 1, 9, wood="dark_oak")
    pane(b, 7, 3, 9)
    # portico: a floor level with the hall's (the door opens straight onto it), paired columns either side of a
    # three-wide middle bay, entablature, pediment; a quartz walk out to the street
    b.fill(4, 0, 10, 10, 0, 11, "smooth_quartz")
    b.fill(6, 0, 12, 8, 0, 13, "smooth_quartz")
    for x in (4, 5, 9, 10):
        b.fill(x, 1, 11, x, 7, 11, PILLAR, axis="y")
    b.fill(4, 8, 10, 10, 8, 11, TRIM)
    gable_roof_z(b, 4, 10, 10, 11, 9, mat="quartz", gable="smooth_quartz")
    # main roof (slate) and cupola
    gable_roof(b, 0, 14, 0, 9, 9, mat="deepslate_tile", gable=SIDING)
    b.fill(6, 14, 4, 8, 14, 6, TRIM)
    for (x, z) in ((6, 4), (8, 4), (6, 6), (8, 6)):
        b.set(x, 15, z, PILLAR, axis="y")
    for (x, z, ax) in ((7, 4, True), (7, 6, True), (6, 5, False), (8, 5, False)):
        pane(b, x, 15, z, axis_x=ax)
    b.fill(6, 16, 4, 8, 16, 6, "quartz_slab", type="bottom", waterlogged=False)
    b.fill(7, 16, 5, 7, 18, 5, "iron_bars", east=False, west=False, north=False, south=False, waterlogged=False)
    b.set(7, 18, 6, "blue_wool"), b.set(7, 17, 6, "white_wool")
    # interior
    b.set(7, 1, 3, "octocraft:town_registry", facing="south")
    b.set(11, 1, 2, "octocraft:supply_crate")
    b.set(12, 1, 2, "barrel", facing="up", open=False)
    for x in (9, 10, 11, 12):
        b.set(x, 1, 8, "spruce_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    b.fill(3, 1, 2, 5, 1, 2, "bookshelf")
    b.fill(7, 1, 4, 7, 1, 8, "blue_carpet")
    for x in (4, 10):
        hang_lantern(b, x, 3, 5)
    return b


def diner():
    """1940s roadside diner: red and white enamel, big windows, a sign on the roof, counter and stools."""
    b = B(11, 9, 9)
    b.fill(0, 0, 0, 10, 0, 8, "smooth_stone")
    for x in range(1, 10):                                          # checkered floor
        for z in range(1, 8):
            b.set(x, 0, z, "black_concrete" if (x + z) % 2 else "white_concrete")
    b.walls(0, 1, 1, 10, 1, 7, "red_concrete")
    b.walls(0, 2, 1, 10, 3, 7, "white_concrete")
    b.walls(0, 4, 1, 10, 4, 7, "red_concrete")
    for (x, z) in ((0, 1), (10, 1), (0, 7), (10, 7)):
        b.fill(x, 1, z, x, 4, z, "white_concrete")
    for x in range(1, 10):                                          # long window band
        if x != 5:
            pane(b, x, 2, 7), pane(b, x, 3, 7)
            pane(b, x, 2, 1), pane(b, x, 3, 1)
    for z in range(2, 7):
        pane(b, 0, 2, z, axis_x=False), pane(b, 0, 3, z, axis_x=False)
        pane(b, 10, 2, z, axis_x=False), pane(b, 10, 3, z, axis_x=False)
    b.air(1, 1, 2, 9, 3, 6)
    door(b, 5, 1, 7, wood="birch")
    flat_roof(b, 0, 10, 1, 7, 5, edge="smooth_quartz_slab", inner="smooth_stone_slab")
    for x in range(0, 11):                                          # front canopy
        slab(b, x, 4, 8, "smooth_quartz", top=True)
    b.fill(2, 6, 6, 8, 7, 6, "red_concrete")                        # rooftop sign
    b.fill(1, 6, 6, 1, 7, 6, "white_concrete")
    b.fill(9, 6, 6, 9, 7, 6, "white_concrete")
    b.fill(1, 8, 6, 9, 8, 6, "white_concrete")
    b.set(5, 5, 6, "white_concrete")
    # counter, stools, kitchen
    b.fill(2, 1, 3, 8, 1, 3, "quartz_block")
    for x in (3, 5, 7):
        b.set(x, 1, 5, "iron_bars", east=False, west=False, north=False, south=False, waterlogged=False)
        b.set(x, 2, 5, "red_carpet")
    b.set(2, 1, 2, "smoker", facing="south", lit=True)
    b.set(3, 1, 2, "furnace", facing="south", lit=False)
    b.set(8, 1, 2, "barrel", facing="up", open=False)
    b.set(5, 4, 4, "glowstone")
    return b


# ---------------------------------------------------------------- variants and civic buildings (kit engine)
from kits import ANGLO_AMERICAN as KIT, row  # noqa: E402
import civic  # noqa: E402


def housing_brownstone():
    """Brownstone row houses: brown stone fronts, bracketed cornices, raised doors."""
    return row(KIT, [(7, 4, "brown", "flat"), (7, 4, "brick", "flat", "shop")], seed=1)


TERRACE = {"chimney": "bricks", "roof": "deepslate_tile", "window": "frame", "canopy": "dark_oak", "dormers": False}


def housing_painted():  # superseded by the British table in bld_europe
    """British terraced street (two-up two-down): red brick, white sash frames, door canopies, a chimney stack on
    every party wall, one slate roof along the row; one house painted cream."""
    return row(KIT, [(5, 2, "brick", "eaves", None, TERRACE), (5, 2, "brick", "eaves", None, TERRACE),
                     (5, 2, "cream", "eaves", None, dict(TERRACE, wall="white_terracotta")),
                     (5, 2, "brick", "eaves", "shop", TERRACE)], seed=2)


def church():
    """Parish church: pale clapboard nave and tower under slate, a tall slender spire."""
    return civic.church(KIT, colour="cream")


NEW_ENGLAND = {"chimney": "bricks", "roof": "dark_oak", "window": "frame", "shutters": "dark_oak_trapdoor", "dormers": False}


def housing_new_england():
    """New England and Upstate New York village houses (Greek Revival and Federal): white and pale clapboard, black
    shutters, gable ends to the street, centre chimneys."""
    return row(KIT, [(7, 2, "cream", "plain", None, NEW_ENGLAND), ("gap", 2), (8, 2, "tan", "eaves", None, NEW_ENGLAND),
                     ("gap", 2), (7, 2, "cream", "plain", "shop", NEW_ENGLAND)], seed=3)


FEDERAL = {"chimney": "bricks", "roof": "deepslate_tile", "window": "frame", "canopy": None, "dormers": True}


def housing_federal():
    """Federal rowhouses (Boston's Beacon Hill, Philadelphia, New York before the brownstones): red brick, white
    sash windows and fanlit doors, dormers in steep slate roofs."""
    return row(KIT, [(6, 3, "brick", "eaves", None, FEDERAL), (6, 3, "brick", "eaves", "shop", FEDERAL),
                     (6, 3, "brick", "eaves", None, FEDERAL)], seed=4)


def coaching_inn(kit=None):
    """A coaching inn: a long two-storey brick inn with a sign and a carriage arch to the stable yard."""
    KIT = kit or globals()["KIT"]
    b, x0, x1, zb, zf, H, door_x = civic.detached(KIT, 13, 9, 2, colour="brick", top="eaves", ground="shop",
                                                   door_centre=False)
    for x in range(x0 + 1, x1 - 1, 3):
        civic.table(b, x, 1, zb + 3, "spruce")
    b.set(x1 - 2, 1, zb + 1, "barrel", facing="south", open=False)
    civic.wall_banner(b, (x0 + x1) // 2, 6, zf + 1, "red", "south")
    return civic.finish(b, KIT)

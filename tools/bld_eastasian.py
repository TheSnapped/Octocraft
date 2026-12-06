"""East Asian (Japanese, 1930s-40s) style: machiya shop-houses after the reference photo, a timber town office
with a tiled hip roof, and a small canteen with a red noren."""
from structlib import hang_lantern, B, pane, door, stairs, slab, fence_x, gable_roof, gable_roof_z, hip_roof  # noqa: F401

TIMBER = "stripped_dark_oak_log"
PLASTER = "calcite"
BOARD = "dark_oak_planks"
TILE = "deepslate_tile"


def post(b, x, z, y0, y1):
    b.fill(x, y0, z, x, y1, z, TIMBER, axis="y")


def housing():
    """Two joined machiya: glazed lattice shop fronts, a lower tiled eave, a railing and signboard on the upper
    floor, plaster walls, and a long tiled roof."""
    b = B(13, 13, 10)
    b.fill(0, 0, 0, 12, 0, 9, "smooth_stone")
    b.fill(1, 0, 2, 11, 0, 7, "packed_mud")                          # earthen shop floor (doma)
    b.walls(0, 1, 1, 12, 3, 8, BOARD)
    b.walls(0, 4, 1, 12, 7, 8, PLASTER)
    for x in (0, 6, 12):
        for z in (1, 8):
            post(b, x, z, 1, 7)
    b.air(1, 1, 2, 5, 3, 7), b.air(7, 1, 2, 11, 3, 7)
    b.fill(6, 1, 2, 6, 7, 7, BOARD)                                  # party wall
    # glazed lattice shop fronts with sliding-door look
    for x in list(range(1, 6)) + list(range(7, 12)):
        if x in (3, 9):
            continue
        pane(b, x, 1, 8), pane(b, x, 2, 8)
    door(b, 3, 1, 8, wood="spruce")
    door(b, 9, 1, 8, wood="spruce")
    fence_x(b, 1, 5, 3, 8, name="dark_oak_fence")                   # transom lattice
    fence_x(b, 7, 11, 3, 8, name="dark_oak_fence")
    # lower eave over the shop fronts
    for x in range(0, 13):
        stairs(b, x, 4, 9, TILE, "north")
    # upper floor: tatami-like floor, latticed windows, railing, signboards
    b.fill(1, 4, 2, 5, 4, 7, "bamboo_mosaic")
    b.fill(7, 4, 2, 11, 4, 7, "bamboo_mosaic")
    b.air(1, 5, 2, 5, 7, 7), b.air(7, 5, 2, 11, 7, 7)
    for x in (1, 2, 4, 5, 7, 8, 10, 11):
        pane(b, x, 5, 8), pane(b, x, 6, 8)
    for x0 in (1, 7):
        fence_x(b, x0, x0 + 4, 5, 9, name="spruce_fence")
    for x0 in (2, 8):                                                # signboards in front of the upper floor
        b.fill(x0, 6, 9, x0 + 2, 6, 9, "birch_planks")
        b.set(x0 - 1, 6, 9, BOARD), b.set(x0 + 3, 6, 9, BOARD)
        b.fill(x0 - 1, 7, 9, x0 + 3, 7, 9, BOARD)
    for z in (3, 6):
        pane(b, 0, 5, z, axis_x=False), pane(b, 12, 5, z, axis_x=False)
    # main roof
    gable_roof(b, 0, 12, 0, 9, 8, mat=TILE, gable=PLASTER)
    # interior: barrels, hatch, lanterns, ladders to the upper floor
    for x0 in (1, 7):
        b.set(x0 + 1, 1, 3, "barrel", facing="up", open=False)
        b.set(x0 + 3, 5, 4, "spruce_trapdoor", facing="north", half="bottom", open=False, powered=False, waterlogged=False)
        hang_lantern(b, x0 + 2, 7, 5)
        for y in range(1, 5):
            b.set(x0 + 4, y, 6, "ladder", facing="west", waterlogged=False)
    return b


def town_hall():
    """Town office (yakuba): two storeys of plaster and dark timber, tiled hip roof, gabled entrance porch,
    stone lanterns."""
    b = B(17, 14, 14)
    b.fill(0, 0, 0, 16, 0, 13, "smooth_stone")
    b.walls(1, 1, 1, 15, 7, 10, PLASTER)
    b.walls(1, 1, 1, 15, 1, 10, BOARD)                               # wainscot
    b.walls(1, 4, 1, 15, 4, 10, BOARD)                               # floor band
    for x in (1, 4, 8, 12, 15):
        for z in (1, 10):
            post(b, x, z, 1, 7)
    for z in (4, 7):
        post(b, 1, z, 1, 7), post(b, 15, z, 1, 7)
    b.air(2, 1, 2, 14, 7, 9)
    b.fill(2, 0, 2, 14, 0, 9, "spruce_planks")
    b.fill(2, 4, 2, 14, 4, 9, "bamboo_mosaic")
    b.fill(2, 4, 7, 3, 4, 9, "air")
    for i, z in enumerate((9, 8, 7)):
        stairs(b, 2, 1 + i, z, "spruce", "north")
    for x in (2, 3, 5, 6, 10, 11, 13, 14):                          # windows
        for y in (2, 5):
            pane(b, x, y, 10), pane(b, x, y + 1, 10)
            pane(b, x, y, 1), pane(b, x, y + 1, 1)
    for z in (2, 3, 5, 6, 8, 9):
        pane(b, 1, 5, z, axis_x=False), pane(b, 1, 6, z, axis_x=False)
        pane(b, 15, 5, z, axis_x=False), pane(b, 15, 6, z, axis_x=False)
    # entrance porch with its own gable
    door(b, 7, 1, 10, wood="spruce", hinge="left")
    door(b, 9, 1, 10, wood="spruce", hinge="right")
    b.set(8, 1, 10, BOARD), b.set(8, 2, 10, BOARD)
    b.fill(6, 0, 11, 10, 0, 12, "polished_andesite")
    for x in (6, 10):
        post(b, x, 12, 1, 4)
    b.fill(6, 4, 12, 10, 4, 12, BOARD)
    gable_roof_z(b, 5, 11, 11, 13, 5, mat=TILE, gable=BOARD)
    # main hip roof
    hip_roof(b, 0, 16, 0, 11, 8, mat=TILE)
    # stone lanterns (toro) flanking the entrance
    for x in (3, 13):
        b.set(x, 1, 12, "stone_brick_wall", up=True, east="none", west="none", north="none", south="none", waterlogged=False)
        b.set(x, 2, 12, "lantern", hanging=False, waterlogged=False)
    # interior
    b.set(8, 1, 4, "octocraft:town_registry", facing="south")
    b.set(14, 1, 2, "octocraft:supply_crate")
    b.set(13, 1, 2, "barrel", facing="up", open=False)
    b.fill(3, 1, 2, 5, 1, 2, "bookshelf")
    for x in (5, 11):
        hang_lantern(b, x, 3, 6)
        hang_lantern(b, x, 7, 6)
    return b


def canteen():
    """Shokudo: plaster and timber canteen with a red noren over the door and hanging lanterns."""
    b = B(11, 9, 9)
    b.fill(0, 0, 0, 10, 0, 8, "smooth_stone")
    b.fill(1, 0, 2, 9, 0, 6, "spruce_planks")
    b.walls(0, 1, 1, 10, 1, 7, BOARD)
    b.walls(0, 2, 1, 10, 3, 7, PLASTER)
    for x in (0, 5, 10):
        for z in (1, 7):
            post(b, x, z, 1, 3)
    b.air(1, 1, 2, 9, 3, 6)
    for x in (1, 2, 3, 7, 8, 9):
        pane(b, x, 2, 7)
    door(b, 5, 1, 7, wood="spruce")
    b.set(5, 3, 7, BOARD)
    for x in (4, 5, 6):                                              # noren
        b.set(x, 3, 8, "red_wall_banner", facing="south")
    for x in (1, 9):
        hang_lantern(b, x, 3, 8)
    gable_roof(b, 0, 10, 0, 8, 4, mat=TILE, gable=PLASTER)
    # counter, tables, kitchen
    b.fill(2, 1, 3, 8, 1, 3, "spruce_planks")
    b.set(2, 1, 2, "smoker", facing="south", lit=True)
    b.set(3, 1, 2, "barrel", facing="up", open=False)
    for x in (3, 7):
        b.set(x, 1, 5, "dark_oak_fence", east=False, west=False, north=False, south=False, waterlogged=False)
        b.set(x, 2, 5, "spruce_pressure_plate", powered=False)
    hang_lantern(b, 5, 3, 4)
    return b


# ---------------------------------------------------------------- variants and civic buildings (kit engine)
from kits import EAST_ASIAN as KIT, row, ground_fill  # noqa: E402
from structlib import hip_roof, stand_lantern, lamp_post, chair, table  # noqa: E402


def housing_nagaya():
    """Nagaya: a row of three narrow two-storey dwellings under one long tiled roof line."""
    return row(KIT, [(6, 2, "plaster", "eaves", "shop"), (6, 2, "plaster", "eaves"), (6, 2, "earth", "eaves")], seed=4)


def housing_shophouse():
    """A two-storey shop-house next to a three-storey merchant house."""
    return row(KIT, [(7, 2, "plaster", "eaves", "shop"), (7, 3, "white", "eaves")], seed=5)


def temple():
    """A Buddhist temple hall on a stone base under a big hip roof, red pillars, a torii gate and lanterns."""
    W, D = 17, 21
    b = B(W, 16, D)
    b.fill(0, 0, 0, W - 1, 0, D - 1, "smooth_stone")
    x0, x1, z0, z1 = 3, 13, 2, 10
    b.fill(x0 - 1, 1, z0 - 1, x1 + 1, 1, z1 + 1, "stone_bricks")                 # raised base
    for x in range(7, 10):
        b.set(x, 1, z1 + 2, "stone_brick_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    b.fill(x0, 2, z0, x1, 2, z1, "dark_oak_planks")
    b.walls(x0, 3, z0, x1, 6, z1, "dark_oak_planks")
    for x in range(x0, x1 + 1, 2):
        b.fill(x, 3, z1, x, 6, z1, "stripped_mangrove_log", axis="y")
        b.fill(x, 3, z0, x, 6, z0, "stripped_mangrove_log", axis="y")
    for z in range(z0, z1 + 1, 2):
        b.fill(x0, 3, z, x0, 6, z, "stripped_mangrove_log", axis="y")
        b.fill(x1, 3, z, x1, 6, z, "stripped_mangrove_log", axis="y")
    b.air(x0 + 1, 3, z0 + 1, x1 - 1, 6, z1 - 1)
    b.room(x0 + 1, 3, z0 + 1, x1 - 1, 6, z1 - 1)
    for x in range(x0 + 1, x1):
        if x % 2 == 0:
            b.set(x, 4, z1, "white_stained_glass_pane"), b.set(x, 5, z1, "white_stained_glass_pane")
    door(b, 8, 3, z1, facing="south", wood="spruce")
    b.fill(x0, 7, z0, x1, 7, z1, "dark_oak_planks")
    hip_roof(b, x0 - 2, x1 + 2, z0 - 2, z1 + 2, 7, mat="deepslate_tile")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 8)
    b.fill(x0 - 1, 7, z0 - 1, x1 + 1, 7, z0 - 1, "dark_oak_planks")
    b.fill(x0 - 1, 7, z1 + 1, x1 + 1, 7, z1 + 1, "dark_oak_planks")
    b.fill(x0 - 1, 7, z0, x0 - 1, 7, z1, "dark_oak_planks")
    b.fill(x1 + 1, 7, z0, x1 + 1, 7, z1, "dark_oak_planks")
    # altar and incense
    b.set(8, 3, z0 + 1, "gold_block")
    b.set(7, 3, z0 + 1, "candle", candles=2, lit=True, waterlogged=False)
    b.set(7, 3, z0 + 2, "red_carpet"), b.set(9, 3, z0 + 2, "red_carpet")
    hang_lantern(b, 6, 6, 6), hang_lantern(b, 10, 6, 6)
    # torii gate on the path
    tz = D - 3
    for x in (6, 10):
        b.fill(x, 1, tz, x, 5, tz, "red_concrete")
    b.fill(6, 4, tz, 10, 4, tz, "red_concrete")
    b.fill(5, 6, tz, 11, 6, tz, "polished_blackstone_slab", type="bottom", waterlogged=False)
    b.fill(6, 6, tz, 10, 6, tz, "polished_blackstone")
    b.set(8, 5, tz, "red_concrete")
    b.fill(7, 0, 11, 9, 0, D - 1, "gravel")
    for x in (4, 12):
        b.set(x, 1, 15, "stone_brick_wall"), b.set(x, 2, 15, "stone_bricks")
        stand_lantern(b, x, 3, 15)
    return b


def school():
    return civic.school(KIT)


import civic  # noqa: E402,F811

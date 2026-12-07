"""National infrastructure blueprints: built by a town's crews anywhere in its nation's territory
(town_building JSON "national": true). Front = south (+Z)."""
from structlib import B, fence_x, lamp_post, slab
from bld_industry import hall, gate


def airfield():
    """A 1940s grass-and-gravel field: one 60x5 runway along X, an apron, a hangar and a watch office.
    Runway side is north (z 1..7), buildings south."""
    b = B(66, 11, 24)
    b.open_air = True
    b.fill(0, 0, 0, 65, 0, 23, "grass_block")
    # runway: packed gravel with a smooth-stone centre line and threshold bars at both ends
    b.fill(2, 0, 2, 63, 0, 6, "gravel")
    for x in range(6, 60, 6):
        b.fill(x, 0, 4, x + 2, 0, 4, "smooth_stone")
    for x in (2, 3, 62, 63):
        for z in (2, 4, 6):
            b.set(x, 0, z, "white_concrete")
    # taxiway and apron
    b.fill(30, 0, 7, 34, 0, 10, "gravel")
    b.fill(4, 0, 10, 46, 0, 12, "gray_concrete_powder")
    # hangar: steel hall, big gate facing the apron (north)
    hall(b, 6, 20, 13, 22, 6, wall="iron_block", pier="gray_concrete", roof="flat", windows=False,
         floor="gray_concrete")
    gate(b, 8, 18, 13, 5, lintel="gray_concrete")
    # watch office: small brick tower with a lookout
    hall(b, 26, 31, 15, 20, 4, wall="bricks", pier="bricks", roof="flat", window_y=(2,))
    gate(b, 28, 29, 15, 2, lintel="bricks")
    b.fill(27, 5, 16, 30, 5, 19, "bricks")
    fence_x(b, 27, 30, 6, 16, "iron_bars")
    fence_x(b, 27, 30, 6, 19, "iron_bars")
    # fuel dump and windsock
    for x in (36, 38, 40):
        b.set(x, 1, 16, "barrel", facing="up")
        b.set(x, 1, 18, "barrel", facing="up")
    b.fill(44, 1, 14, 44, 4, 14, "spruce_fence")
    b.set(44, 5, 14, "orange_wool")
    for x in (24, 34, 48):
        lamp_post(b, x, 1, 12)
    return b


def port():
    """A small harbour: stone quay and warehouse on land (north half), three piers out over the water (south).
    Pier columns are filled down to the sea bed by the groundwork; the water between them stays open."""
    b = B(42, 9, 34)
    b.open_air = True
    b.open_foundation = True
    b.fill(0, 0, 0, 41, 0, 13, "stone_bricks")          # quay apron
    b.fill(0, 0, 13, 41, 0, 13, "polished_andesite")    # quay edge
    for x in range(1, 41, 4):                           # bollards along the edge
        b.set(x, 1, 13, "stone_brick_wall")
    # warehouse
    hall(b, 3, 20, 1, 9, 5, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick")
    gate(b, 9, 14, 9, 3)
    # harbour office
    hall(b, 26, 33, 2, 8, 4, wall="bricks", pier="bricks", roof="flat", window_y=(2,))
    gate(b, 29, 30, 8, 2, lintel="bricks")
    # piers
    for x0 in (4, 19, 34):
        b.fill(x0, 0, 14, x0 + 3, 0, 32, "spruce_planks")
        for z in range(16, 33, 4):
            b.set(x0, 1, z, "spruce_fence")
            b.set(x0 + 3, 1, z, "spruce_fence")
    # a dockside crane on the middle pier root
    b.fill(23, 1, 14, 23, 6, 14, "iron_bars")
    b.fill(23, 7, 14, 23, 7, 18, "dark_oak_planks")
    b.set(23, 6, 18, "chain")
    b.set(23, 5, 18, "chain")
    for x in (2, 17, 32, 39):
        lamp_post(b, x, 1, 11)
    return b


def timber_cottages():
    """Starter housing a new settlement can build from gathered wood and stone alone: two log cabins on a
    stone footing, shuttered (no glass), sharing a yard. Front = south."""
    from structlib import door, gable_roof
    b = B(17, 8, 10)
    b.fill(0, 0, 0, 16, 0, 9, "coarse_dirt")
    for x0 in (0, 9):
        x1 = x0 + 7
        b.fill(x0, 0, 1, x1, 0, 7, "cobblestone")
        b.walls(x0, 1, 1, x1, 3, 7, "spruce_planks")
        for x, z in ((x0, 1), (x1, 1), (x0, 7), (x1, 7)):
            b.fill(x, 1, z, x, 3, z, "spruce_log")
        b.air(x0 + 1, 1, 2, x1 - 1, 3, 6)
        b.room(x0 + 1, 1, 2, x1 - 1, 3, 6)
        gable_roof(b, x0, x1, 1, 7, 4, mat="spruce", gable="spruce_planks")
        b.attic(x0 + 1, x1 - 1, 2, 6, 4)
        door(b, x0 + 3, 1, 7, facing="south", wood="spruce")
        for z in (3, 5):                                   # shutters: trapdoors as closed windows
            b.set(x0, 2, z, "spruce_trapdoor", facing="west", half="top", open=False, powered=False, waterlogged=False)
            b.set(x1, 2, z, "spruce_trapdoor", facing="east", half="top", open=False, powered=False, waterlogged=False)
        b.set(x0 + 1, 1, 2, "crafting_table")
        b.set(x0 + 6, 1, 2, "barrel", facing="up")
    b.fill(8, 1, 3, 8, 1, 8, "spruce_fence")
    return b


def railway_station():
    """A brick goods station: booking office and goods shed on the north side, a raised platform with a
    canopy on cast posts along the south (track) side, a loading crane and crates. Place it beside a railway.
    Front = south (the platform edge)."""
    from structlib import door, gable_roof, clock, bench, hang_lantern
    b = B(28, 11, 14)
    b.open_air = True
    b.fill(0, 0, 0, 27, 0, 13, "stone_bricks")
    # booking office (west) with a clock gable
    hall(b, 1, 9, 1, 7, 4, wall="bricks", pier="stone_bricks", roof="gable_z", roof_mat="dark_oak", window_y=(2, 3))
    door(b, 5, 1, 7, facing="south", wood="dark_oak")
    clock(b, 5, 6, 8, facing="south")
    b.set(3, 1, 2, "lectern", facing="south")
    b.set(7, 1, 2, "barrel", facing="up", open=False)
    hang_lantern(b, 5, 3, 4)
    # goods shed (east) with a wide gate onto the platform
    hall(b, 11, 26, 1, 7, 5, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick", pier_step=5)
    gate(b, 15, 21, 7, 3, lintel="stone_bricks")
    for x in range(12, 26, 2):
        b.set(x, 1, 2, "barrel", facing="up", open=False)
        if x % 4 == 0:
            b.set(x, 2, 2, "barrel", facing="up", open=False)
    for x in (13, 24):
        b.set(x, 1, 5, "octocraft:supply_crate")
    hang_lantern(b, 18, 4, 4)
    # platform: raised edge along the track side with a canopy on posts
    b.fill(0, 0, 8, 27, 0, 12, "smooth_stone")
    b.fill(0, 0, 12, 27, 0, 12, "polished_andesite")
    for x in range(2, 27, 5):
        b.fill(x, 1, 10, x, 3, 10, "dark_oak_fence")
    for x in range(0, 28):
        for z in (9, 10, 11):
            slab(b, x, 4, z, "dark_oak", top=False)
    bench(b, 4, 6, 1, 9, "north")
    bench(b, 9, 10, 1, 9, "north")
    # hand crane and crates at the shed gate
    b.fill(23, 1, 11, 23, 3, 11, "iron_bars")
    b.set(23, 4, 11, "iron_block")
    for (x, z) in ((25, 9), (26, 9), (25, 10)):
        b.set(x, 1, z, "barrel", facing="up", open=False)
    lamp_post(b, 0, 1, 13)
    lamp_post(b, 27, 1, 13)
    return b

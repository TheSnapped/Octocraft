"""National infrastructure blueprints: built by a town's crews anywhere in its nation's territory
(town_building JSON "national": true). Front = south (+Z)."""
from structlib import B, fence_x, lamp_post, slab
from bld_industry import hall, gate


def airfield():
    """A 1940s grass-and-gravel field: one 96x5 runway along X (long enough for a loaded bomber to land from a
    shallow approach), an apron, a hangar and a watch office. Runway side is north (z 1..7), buildings south."""
    b = B(100, 11, 24)
    b.open_air = True
    b.fill(0, 0, 0, 99, 0, 23, "grass_block")
    # runway: packed gravel with a smooth-stone centre line and threshold bars at both ends
    b.fill(2, 0, 2, 97, 0, 6, "gravel")
    for x in range(6, 94, 6):
        b.fill(x, 0, 4, x + 2, 0, 4, "smooth_stone")
    for x in (2, 3, 96, 97):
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


def naval_dockyard():
    """A naval dockyard on the shore: a building slip running down into the water with a wooden hull in frame on the stocks
    (keel blocks, shores along her sides), a tall travelling gantry crane over the slip, a fitting-out quay to the
    east with a hammerhead crane, and a plate shop and drawing office on land (north). Front (the slip) = south."""
    b = B(48, 22, 40)
    b.open_air = True
    b.open_foundation = True
    b.fill(0, 0, 0, 47, 0, 15, "stone_bricks")                     # yard apron
    b.fill(0, 0, 15, 47, 0, 15, "polished_andesite")               # quay edge
    for x in range(30, 47, 4):
        b.set(x, 1, 15, "stone_brick_wall")                        # bollards on the fitting-out quay
    # plate shop and drawing office
    hall(b, 2, 17, 1, 10, 6, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick")
    gate(b, 8, 11, 10, 4)
    hall(b, 33, 44, 2, 9, 4, wall="bricks", pier="bricks", roof="flat", window_y=(2,))
    gate(b, 38, 39, 9, 2, lintel="bricks")
    # the slip: a concrete ramp from the yard down into the water, between two walls
    for z in range(12, 40):
        y = 0 if z < 18 else -1
        b.fill(19, y, z, 29, y, z, "smooth_stone")
        b.set(18, y + 1, z, "stone_brick_wall")
        b.set(30, y + 1, z, "stone_brick_wall")
    # the hull on the stocks: keel blocks, a grey hull with a raked bow toward the sea, shores on her sides
    for z in range(8, 30, 3):
        b.set(24, 1, z, "spruce_planks")                            # keel blocks
    for z in range(8, 30):
        half = 3 if z < 26 else max(0, 3 - (z - 25))               # the bow narrows to the stem
        for x in range(24 - half, 24 + half + 1):
            b.set(x, 2, z, "spruce_planks")
            if abs(x - 24) == half:
                b.set(x, 3, z, "oak_planks")                         # planked up to the wale
                b.set(x, 4, z, "stripped_oak_log" if z % 2 == 0 else "air", **({"axis": "y"} if z % 2 == 0 else {}))   # the frames above, not yet planked
        b.set(24, 2, z, "dark_oak_planks")                          # the keel
        if z % 3 == 0 and half >= 3:
            b.set(24 - half - 1, 1, z, "stripped_spruce_log")       # shores
            b.set(24 + half + 1, 1, z, "stripped_spruce_log")
        if half > 0:
            b.fill(24 - half + 1, 3, z, 24 + half - 1, 3, z, "air")
            b.fill(24 - half + 1, 4, z, 24 + half - 1, 4, z, "air")
    for x in range(21, 28):
        b.set(x, 5, 8, "spruce_slab", type="bottom", waterlogged=False)   # the stern's half-laid deck
    # gantry crane over the slip: legs on both walls, a girder across, a hoist hanging
    for z in (10, 20):
        for x in (18, 30):
            b.fill(x, 2, z, x, 16, z, "stripped_spruce_log", axis="y")
            b.set(x, 1, z, "polished_andesite")
        b.fill(18, 17, z, 30, 17, z, "dark_oak_planks")
    b.fill(24, 17, 10, 24, 17, 20, "dark_oak_planks")
    for y in range(9, 17):
        b.set(24, y, 15, "chain")
    b.set(24, 8, 15, "anvil", facing="east")
    # hammerhead crane on the fitting-out quay
    b.fill(40, 1, 13, 40, 18, 13, "stripped_spruce_log", axis="y")
    b.set(40, 0, 13, "polished_andesite")
    b.fill(34, 19, 13, 46, 19, 13, "dark_oak_planks")
    for y in range(14, 19):
        b.set(45, y, 13, "chain")
    b.set(45, 13, 13, "anvil", facing="north")
    # plate stacks and lamp posts
    for x, z in ((20, 3), (21, 3), (26, 3), (27, 3)):
        b.fill(x, 1, z, x, 2, z, "iron_block")
    for x in (1, 16, 32, 46):
        lamp_post(b, x, 1, 13)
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

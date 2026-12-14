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
    b = B(42, 12, 34)
    b.open_air = True
    b.open_foundation = True
    b.fill(0, 0, 0, 41, 0, 13, "stone_bricks")          # quay apron
    b.fill(0, 0, 13, 41, 0, 13, "polished_andesite")    # quay edge
    for x in range(1, 41, 4):                           # bollards along the edge
        b.set(x, 1, 13, "stone_brick_wall")
    # warehouse
    hall(b, 3, 20, 1, 9, 5, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick")
    gate(b, 9, 14, 9, 3)
    # harbour master's office and custom house: stone-dressed brick under a hipped slate roof, a flagstaff
    from structlib import hip_roof, door
    hall(b, 26, 33, 2, 8, 4, wall="bricks", pier="stone_bricks", roof="none", window_y=(2, 3))
    hip_roof(b, 25, 34, 1, 9, 5, mat="deepslate_tile")
    b.attic(27, 32, 3, 7, 5)
    door(b, 29, 1, 8, facing="south", hinge="left", wood="dark_oak")
    door(b, 30, 1, 8, facing="south", hinge="right", wood="dark_oak")
    b.fill(36, 1, 3, 36, 9, 3, "spruce_fence")
    b.set(36, 10, 3, "blue_banner", rotation=0)
    # stone steps down to the water at the quay ends, and a stack of cargo
    for (x, z) in ((14, 11), (15, 11), (14, 12), (27, 11), (28, 11)):
        b.set(x, 1, z, "barrel", facing="up", open=False)
    b.set(14, 2, 11, "barrel", facing="up", open=False)
    b.set(16, 1, 11, "hay_block", axis="x"), b.set(16, 1, 12, "octocraft:supply_crate")
    # piers
    for x0 in (4, 19, 34):
        b.fill(x0, 0, 14, x0 + 3, 0, 32, "spruce_planks")
        for z in range(16, 33, 4):
            b.set(x0, 1, z, "spruce_fence")
            b.set(x0 + 3, 1, z, "spruce_fence")
    # a timber treadwheel-era quay crane on the middle pier root: a post, a raking jib, the fall with a hook
    b.fill(23, 1, 14, 23, 7, 14, "stripped_spruce_log", axis="y")
    for (x, z, f) in ((22, 14, "east"), (24, 14, "west"), (23, 15, "north")):
        b.set(x, 1, z, "spruce_stairs", facing=f, half="bottom", shape="straight", waterlogged=False)
    b.set(23, 6, 15, "spruce_fence"), b.set(23, 7, 16, "spruce_fence")
    b.fill(23, 8, 14, 23, 8, 18, "stripped_spruce_log", axis="z")
    for y in range(4, 8):
        b.set(23, y, 18, "chain", axis="y", waterlogged=False)
    b.set(23, 3, 18, "barrel", facing="up", open=False)
    # the warehouse's hoist beam over the cart door
    b.set(11, 5, 10, "stripped_dark_oak_log", axis="z")
    b.set(11, 4, 10, "chain", axis="y", waterlogged=False)
    for x in (2, 17, 32, 39):
        lamp_post(b, x, 1, 11)
    return b


def naval_dockyard():
    """A naval dockyard on the shore: a building slip running down into the water with a wooden hull in frame on the stocks
    (keel blocks, shores along her sides), a tall travelling gantry crane over the slip, a fitting-out quay to the
    east with masting sheers, and a plate shop and a slate-roofed drawing office on land (north). Front (the slip) = south."""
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
    from structlib import hip_roof, door as _door
    hall(b, 33, 44, 2, 9, 4, wall="bricks", pier="stone_bricks", roof="none", window_y=(2, 3))
    hip_roof(b, 32, 45, 1, 10, 5, mat="deepslate_tile")
    b.attic(34, 43, 3, 8, 5)
    _door(b, 38, 1, 9, facing="south", hinge="left", wood="dark_oak")
    _door(b, 39, 1, 9, facing="south", hinge="right", wood="dark_oak")
    # the slip: granite ways from the yard down into the water, between two walls, timber launching ways on top
    for z in range(12, 40):
        y = 0 if z < 18 else -1
        b.fill(19, y, z, 29, y, z, "polished_granite" if z % 4 else "stone_bricks")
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
    # masting sheers on the fitting-out quay: two raking timber legs meeting over the water's edge, a tackle
    prev = {}
    for y in range(1, 15):
        for side, xs in (("w", 36), ("e", 44)):
            k = (y - 1) * 4 // 13
            x = xs + k if side == "w" else xs - k
            b.set(x, y, 13, "stripped_spruce_log", axis="y")
            if side in prev and prev[side] != x:
                b.set(prev[side], y, 13, "stripped_spruce_log", axis="y")
            prev[side] = x
    b.fill(39, 15, 13, 41, 15, 13, "stripped_spruce_log", axis="x")
    b.set(40, 15, 14, "stripped_spruce_log", axis="z")
    for y in range(10, 15):
        b.set(40, y, 14, "chain", axis="y", waterlogged=False)
    b.set(40, 9, 14, "anvil", facing="north")
    # timber stacks for the next hull, an anchor and lamp posts
    for x, z in ((20, 3), (21, 3), (26, 3), (27, 3)):
        b.fill(x, 1, z, x, 2, z, "stripped_oak_log", axis="z")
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
    """A station of the 1840s-70s (Euston, Gare de l'Est, Hamburg in miniature): a brick head house with stone
    quoins, round-arched windows and a slate hipped roof, a clock turret over the booking hall, and a cast-iron
    and glass arched train shed on iron columns over the platform. Booking hall (west) and goods shed (east)
    open onto the platform. Place it beside a railway. Front = south (the platform edge)."""
    from structlib import door, clock, bench, hang_lantern, hip_roof, stair_ring
    W, D = 28, 16
    b = B(W, 22, D)
    b.open_air = True
    b.fill(0, 0, 0, W - 1, 0, D - 1, "stone_bricks")
    # ---- head house: brick, stone plinth and quoins, arched windows, slate roof
    x0, x1, z0, z1, H = 1, 26, 1, 6, 6
    b.fill(x0, 0, z0, x1, 0, z1, "polished_andesite")
    b.walls(x0, 1, z0, x1, H, z1, "bricks")
    b.walls(x0, 1, z0, x1, 1, z1, "stone_bricks")
    for x in (x0, 13, x1):                                     # quoins at the corners and the party wall
        for z in (z0, z1):
            for y in range(2, H):
                b.set(x, y, z, "smooth_sandstone" if y % 2 else "bricks")
    b.walls(x0, H, z0, x1, H, z1, "smooth_sandstone")          # stone cornice course
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H - 1, z1 - 1)
    b.fill(13, 1, z0 + 1, 13, H - 1, z1 - 1, "bricks")         # wall between booking hall and goods shed
    b.air(13, 1, 3, 13, 2, 4)
    b.fill(x0 + 1, H, z0 + 1, x1 - 1, H, z1 - 1, "spruce_planks")
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, H - 1, z1 - 1)
    for x in list(range(3, 13, 3)) + list(range(16, 26, 3)):   # round-arched windows, front and back
        for z, out in ((z0, -1), (z1, 1)):
            b.set(x, 2, z, "glass_pane", east=True, west=True)
            b.set(x, 3, z, "glass_pane", east=True, west=True)
            b.set(x, 4, z, "smooth_sandstone")
    hip_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat="deepslate_tile")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    # clock turret over the booking hall, rising through the roof
    tx0, tx1, tz0, tz1 = 5, 9, 2, 6
    for y in range(H + 1, H + 10):
        for x in range(tx0, tx1 + 1):
            for z in range(tz0, tz1 + 1):
                if x in (tx0, tx1) or z in (tz0, tz1):
                    b.set(x, y, z, "smooth_sandstone" if (x in (tx0, tx1) and z in (tz0, tz1)) else "bricks")
                else:
                    b.set(x, y, z, "spruce_planks" if y == H + 1 else "air")
    clock(b, 7, H + 7, tz1, face="smooth_quartz", facing="south")
    for z in (tz0, tz1):                                          # belfry slits under the clock
        b.set(7, H + 4, z, "iron_bars")
    stair_ring(b, tx0 - 1, tx1 + 1, tz0 - 1, tz1 + 1, H + 10, "smooth_sandstone", half="top")
    b.fill(tx0, H + 10, tz0, tx1, H + 10, tz1, "smooth_sandstone")
    stair_ring(b, tx0, tx1, tz0, tz1, H + 11, "deepslate_tile")
    b.fill(tx0 + 1, H + 11, tz0 + 1, tx1 - 1, H + 11, tz1 - 1, "deepslate_tiles")
    stair_ring(b, tx0 + 1, tx1 - 1, tz0 + 1, tz1 - 1, H + 12, "deepslate_tile")
    b.set(7, H + 12, 4, "deepslate_tiles")
    b.set(7, H + 13, 4, "gold_block")
    b.set(7, H + 14, 4, "lightning_rod", facing="up", powered=False, waterlogged=False)
    # doors onto the platform: the booking hall's double door, the goods shed's wide gate
    door(b, 6, 1, z1, facing="south", hinge="left", wood="dark_oak")
    door(b, 7, 1, z1, facing="south", hinge="right", wood="dark_oak")
    gate(b, 18, 22, z1, 3, lintel="smooth_sandstone")
    door(b, 11, 1, z0, facing="north", wood="dark_oak")         # the street door at the back
    # booking hall: ticket counter, waiting benches, stove
    for x in range(2, 5):
        b.set(x, 1, 3, "dark_oak_planks")
    b.set(3, 2, 3, "lectern", facing="south", has_book=False, powered=False)
    b.set(2, 1, 2, "barrel", facing="up", open=False)
    bench(b, 9, 10, 1, 2, "north", wood="dark_oak")
    b.set(12, 1, 5, "blast_furnace", facing="west", lit=False)
    hang_lantern(b, 7, 4, 4)
    # goods shed: barrels, bales and the supply crates
    for x in range(15, 26, 2):
        b.set(x, 1, 2, "barrel", facing="up", open=False)
        if x % 4 == 3:
            b.set(x, 2, 2, "barrel", facing="up", open=False)
    for x in (15, 25):
        b.set(x, 1, 4, "octocraft:supply_crate")
    b.set(24, 1, 4, "hay_block", axis="x")
    hang_lantern(b, 19, 4, 4), hang_lantern(b, 23, 4, 4)
    # ---- the train shed: segmental arch of iron ribs and glass, on cast-iron columns along the platform edge
    b.fill(0, 0, 7, W - 1, 0, D - 1, "smooth_stone")
    b.fill(0, 0, D - 1, W - 1, 0, D - 1, "polished_andesite")    # platform edge stones
    prof = {7: 7, 8: 8, 9: 9, 10: 9, 11: 9, 12: 8, 13: 7, 14: 6, 15: 6}
    for x in range(0, W):
        rib = x % 4 == 1
        for z, h in prof.items():
            b.set(x, h, z, "polished_blackstone" if (rib or z == 15) else "glass")
            for nz in (z - 1, z + 1):                              # risers between steps of the arch
                if nz in prof and prof[nz] > h + 1:
                    for y in range(h + 1, prof[nz]):
                        b.set(x, y, z, "polished_blackstone" if rib else "glass")
    for x in range(1, W, 4):                                      # cast-iron columns and brackets
        b.fill(x, 1, 15, x, 5, 15, "polished_blackstone_wall")
        b.set(x, 5, 14, "polished_blackstone_stairs", facing="south", half="top", shape="straight", waterlogged=False)
    for x in range(0, W):                                         # valance board along the eaves
        if x % 4 != 1:
            b.set(x, 5, 15, "dark_oak_trapdoor", facing="south", half="top", open=True, powered=False,
                  waterlogged=False)
    # platform furniture: benches, lamps, luggage, a water crane for the engines
    bench(b, 3, 4, 1, 8, "north", wood="dark_oak")
    bench(b, 10, 11, 1, 8, "north", wood="dark_oak")
    for x in (3, 11, 19):
        hang_lantern(b, x, 5, 11)
    for (x, z) in ((24, 9), (25, 9), (24, 10)):
        b.set(x, 1, z, "barrel", facing="up", open=False)
    b.set(15, 1, 9, "octocraft:supply_crate")
    b.fill(26, 1, 13, 26, 3, 13, "polished_blackstone_wall")     # water crane for the engines
    b.set(26, 4, 13, "cauldron")
    b.set(26, 4, 14, "polished_blackstone_stairs", facing="north", half="top", shape="straight", waterlogged=False)
    return b

"""Food: wheat farm, livestock farm, bakery, fishery. Style-neutral countryside buildings of the 1930s-40s.
Front = south (+Z). Farms are open sites (fields, pastures), so the leak check is skipped; buildings inside are
still built closed."""
from structlib import B, fence_x, lamp_post, door, gable_roof, gable_roof_z
from bld_industry import hall, gate, stack


def field(b, x0, z0, x1, z1, crop="wheat", age=7):
    """Ploughed field: rows of a crop on farmland with an irrigation ditch every 9 rows."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (z - z0) % 9 == 4:
                b.set(x, 0, z, "water")
                continue
            b.set(x, 0, z, "farmland", moisture=7)
            b.set(x, 1, z, crop, age=age)


def wheat_farm():
    """A farmstead: fields of ripe wheat with irrigation ditches, a timber barn with a stone base, haystacks and a
    track to the road."""
    b = B(26, 10, 22)
    b.open_air = True
    b.fill(0, 0, 0, 25, 0, 21, "grass_block")
    field(b, 1, 1, 16, 18)
    fence_x(b, 0, 17, 1, 0, "spruce_fence")
    for z in range(0, 20):
        b.set(0, 1, z, "spruce_fence")
        b.set(17, 1, z, "spruce_fence")
    b.set(17, 1, 19, "air")                                  # gate gap toward the yard
    # barn
    b.fill(19, 0, 2, 25, 0, 12, "cobblestone")
    b.walls(19, 1, 2, 25, 1, 12, "cobblestone")
    b.walls(19, 2, 2, 25, 4, 12, "spruce_planks")
    for (x, z) in ((19, 2), (25, 2), (19, 12), (25, 12)):
        b.fill(x, 1, z, x, 4, z, "stripped_spruce_log", axis="y")
    b.air(20, 1, 3, 24, 4, 11)
    b.room(20, 1, 3, 24, 4, 11)
    gable_roof_z(b, 18, 25, 1, 13, 5, mat="dark_oak", gable="spruce_planks")
    b.fill(21, 1, 12, 23, 3, 12, "air")                      # big barn doors on the front
    for z in (4, 6, 8):
        b.set(20, 1, z, "hay_block", axis="y")
        b.set(20, 2, z, "hay_block", axis="x")
    b.set(24, 1, 4, "composter", level=3)
    b.set(24, 1, 10, "barrel", facing="up", open=False)
    # haystacks and the track
    for (x, z) in ((20, 15), (23, 15)):
        b.fill(x, 1, z, x + 1, 1, z + 1, "hay_block", axis="y")
        b.set(x, 2, z, "hay_block", axis="y")
    b.fill(18, 0, 13, 25, 0, 21, "coarse_dirt")
    b.fill(21, 0, 13, 23, 0, 21, "dirt_path")
    lamp_post(b, 19, 1, 20, post="spruce_fence")
    return b


def livestock_farm():
    """Cattle farm: a fenced pasture with a water trough and hay rack, a long cow byre with a hayloft."""
    b = B(26, 10, 22)
    b.open_air = True
    b.fill(0, 0, 0, 25, 0, 21, "grass_block")
    for x in range(0, 17):
        b.set(x, 1, 0, "oak_fence")
        b.set(x, 1, 21, "oak_fence")
    for z in range(0, 22):
        b.set(0, 1, z, "oak_fence")
        b.set(16, 1, z, "oak_fence")
    b.set(16, 1, 18, "oak_fence_gate", facing="east", open=False, in_wall=False, powered=False)
    b.fill(6, 0, 9, 9, 0, 10, "water")                       # trough / pond
    b.walls(5, 0, 8, 10, 0, 11, "cobblestone")
    b.fill(6, 0, 9, 9, 0, 10, "water")
    b.set(3, 1, 4, "hay_block", axis="y")
    b.set(12, 1, 16, "hay_block", axis="y")
    for (x, z) in ((3, 15), (12, 4)):
        b.set(x, 1, z, "oak_leaves", persistent=True, distance=1, waterlogged=False)
    # byre
    b.fill(18, 0, 1, 25, 0, 16, "cobblestone")
    b.walls(18, 1, 1, 25, 2, 16, "bricks")
    b.walls(18, 3, 1, 25, 4, 16, "oak_planks")
    b.air(19, 1, 2, 24, 4, 15)
    b.room(19, 1, 2, 24, 4, 15)
    for z in range(3, 15, 3):
        b.set(18, 2, z, "glass_pane")
        b.set(25, 2, z, "glass_pane")
    for z in range(3, 15, 2):
        b.set(19, 1, z, "hay_block", axis="y")
    b.fill(19, 3, 2, 24, 3, 15, "spruce_planks")             # hayloft
    b.fill(20, 4, 3, 23, 4, 14, "hay_block", axis="x")
    gable_roof_z(b, 17, 25, 0, 17, 5, mat="spruce", gable="oak_planks")
    b.fill(21, 1, 16, 22, 2, 16, "air")
    b.fill(17, 0, 17, 25, 0, 21, "coarse_dirt")
    b.fill(21, 0, 17, 22, 0, 21, "dirt_path")
    return b


def bakery():
    """Town bakery: brick bakehouse with a wood-fired oven and chimney, flour store, bread racks."""
    b = B(13, 11, 12)
    b.fill(0, 0, 0, 12, 0, 11, "stone_bricks")
    hall(b, 1, 11, 1, 9, 4, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="brick")
    gate(b, 5, 7, 9, 2, lintel="stone_bricks")
    b.fill(2, 1, 2, 4, 2, 3, "bricks")                       # oven
    b.set(3, 1, 4, "furnace", facing="south", lit=True)
    b.set(2, 1, 4, "smoker", facing="south", lit=True)
    stack(b, 3, 2, 3, 9, mat="bricks")
    for x in range(7, 11):
        b.set(x, 1, 2, "barrel", facing="up", open=False)     # flour
    b.set(9, 1, 5, "crafting_table")
    b.set(10, 1, 5, "spruce_slab", type="top", waterlogged=False)
    b.fill(1, 0, 10, 11, 0, 11, "smooth_stone")
    lamp_post(b, 1, 1, 11)
    return b


def fishery():
    """Fishing station: net shed and smokehouse on a stone quay (north half), a timber jetty with moored boats
    out over the water (south half). Turn it so the front faces the water."""
    b = B(20, 9, 22)
    b.open_air = True
    b.open_foundation = True
    b.fill(0, 0, 0, 19, 0, 9, "stone_bricks")
    b.fill(0, 0, 9, 19, 0, 9, "polished_andesite")
    hall(b, 1, 9, 1, 7, 3, wall="spruce_planks", pier="stripped_spruce_log", roof="gable", roof_mat="spruce")
    gate(b, 4, 5, 7, 2, lintel="spruce_planks")
    for x in (2, 3, 6, 7):
        b.set(x, 1, 2, "barrel", facing="up", open=False)
    hall(b, 12, 18, 1, 7, 3, wall="bricks", pier="bricks", roof="gable", roof_mat="brick")      # smokehouse
    gate(b, 15, 15, 7, 2, lintel="bricks")
    b.set(14, 1, 3, "campfire", lit=True, signal_fire=False, waterlogged=False, facing="north")
    stack(b, 17, 2, 6, 7, mat="bricks")
    # jetty
    b.fill(8, 0, 10, 11, 0, 21, "spruce_planks")
    for z in range(11, 22, 3):
        b.set(8, 1, z, "spruce_fence")
        b.set(11, 1, z, "spruce_fence")
    for x in (1, 4, 15, 18):
        b.set(x, 1, 9, "stone_brick_wall")
    lamp_post(b, 9, 1, 21, post="spruce_fence")
    b.set(10, 1, 14, "barrel", facing="up", open=False)
    return b


ALL = ["wheat_farm", "livestock_farm", "bakery", "fishery"]

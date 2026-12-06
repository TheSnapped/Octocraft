"""Style-neutral war industry: brick factory halls with sawtooth roofs."""
from structlib import B, pane, door, stairs, slab, fence_x, sawtooth_roof  # noqa: F401


def small_arms_works():
    """Small arms works: brick hall, sawtooth roof, workbenches in rows, a chimney."""
    b = B(15, 11, 13)
    b.fill(0, 0, 0, 14, 0, 12, "stone_bricks")
    b.fill(1, 0, 1, 13, 0, 11, "polished_andesite")
    b.walls(0, 1, 0, 14, 5, 12, "bricks")
    for x in (0, 4, 10, 14):
        b.fill(x, 1, 0, x, 5, 0, "stone_bricks")
        b.fill(x, 1, 12, x, 5, 12, "stone_bricks")
    b.walls(0, 5, 0, 14, 5, 12, "stone_bricks")
    b.air(1, 1, 1, 13, 5, 11)
    for z in (2, 3, 5, 6, 8, 9):
        for y in (2, 3, 4):
            pane(b, 0, y, z, axis_x=False), pane(b, 14, y, z, axis_x=False)
    for x in (2, 3, 11, 12):
        for y in (2, 3, 4):
            pane(b, x, y, 12)
    b.air(6, 1, 12, 8, 3, 12)                                        # loading door
    b.fill(6, 4, 12, 8, 4, 12, "stone_bricks")
    sawtooth_roof(b, 0, 14, 0, 12, 6, mat="stone_brick")
    b.fill(1, 1, 1, 1, 10, 1, "bricks")                             # chimney
    # work lines
    for z in (3, 6, 9):
        for x in (3, 5, 9, 11):
            b.set(x, 1, z, ["crafting_table", "smithing_table", "grindstone", "fletching_table"][(x + z) % 4],
                  **({"face": "floor", "facing": "north"} if (x + z) % 4 == 2 else {}))
    for x in (2, 12):
        b.set(x, 1, 11, "barrel", facing="up", open=False)
        b.set(x, 2, 11, "barrel", facing="up", open=False)
    b.set(13, 1, 2, "anvil", facing="north")
    for x in (4, 10):
        b.set(x, 4, 6, "lantern", hanging=True, waterlogged=False)
    return b


def tank_works():
    """Tank works: large brick and steel assembly hall with sawtooth roof, gantry crane and two hulls on the
    line."""
    b = B(25, 13, 17)
    b.fill(0, 0, 0, 24, 0, 16, "polished_andesite")
    b.walls(0, 1, 0, 24, 8, 16, "bricks")
    for x in (0, 6, 12, 18, 24):
        b.fill(x, 1, 0, x, 8, 0, "stone_bricks")
        b.fill(x, 1, 16, x, 8, 16, "stone_bricks")
    for z in (0, 4, 8, 12, 16):
        b.fill(0, 1, z, 0, 8, z, "stone_bricks")
        b.fill(24, 1, z, 24, 8, z, "stone_bricks")
    b.walls(0, 8, 0, 24, 8, 16, "stone_bricks")
    b.air(1, 1, 1, 23, 8, 15)
    for z in range(1, 16):                                           # long side windows
        if z % 4:
            for y in (4, 5, 6):
                pane(b, 0, y, z, axis_x=False), pane(b, 24, y, z, axis_x=False)
    b.air(8, 1, 16, 16, 6, 16)                                       # main gate
    b.fill(8, 7, 16, 16, 7, 16, "iron_block")
    sawtooth_roof(b, 0, 24, 0, 16, 9, mat="stone_brick")
    # gantry crane: rails along X, a bridge, a hook carrying a turret
    for z in (2, 14):
        for x in range(1, 24):
            b.set(x, 7, z, "iron_bars", east=x < 23, west=x > 1, north=False, south=False, waterlogged=False)
    for z in range(2, 15):
        b.set(12, 7, z, "iron_block")
    for y in (5, 6):
        b.set(12, y, 8, "chain", axis="y", waterlogged=False)
    b.fill(11, 4, 7, 13, 4, 9, "green_terracotta")
    # two hulls on the line: tracks, hull, turret
    for (x0, turret) in ((3, True), (17, False)):
        b.fill(x0, 1, 4, x0, 1, 12, "polished_blackstone")
        b.fill(x0 + 4, 1, 4, x0 + 4, 1, 12, "polished_blackstone")
        b.fill(x0 + 1, 1, 4, x0 + 3, 2, 12, "green_terracotta")
        b.fill(x0, 2, 5, x0 + 4, 2, 11, "green_terracotta")
        if turret:
            b.fill(x0 + 1, 3, 7, x0 + 3, 3, 9, "green_terracotta")
            b.fill(x0 + 2, 3, 10, x0 + 2, 3, 13, "polished_blackstone_wall", up=False, east="none", west="none",
                   north="tall", south="tall", waterlogged=False)
    # parts racks and lighting
    for x in range(2, 23, 4):
        b.set(x, 1, 15, "barrel", facing="up", open=False)
        b.set(x + 1, 1, 15, "smithing_table")
    for x in (6, 18):
        for z in (5, 11):
            b.set(x, 7, z, "lantern", hanging=True, waterlogged=False)
    return b

"""Military buildings, style-neutral like industry: barracks in three sizes (the soldiers they house is the
`soldiers` effect in data/octocraft/town_building/*barracks*.json). Front = south."""
from structlib import B, door, bed, hang_lantern, lamp_post, table, chair
from bld_industry import hall, gate


def _flagpole(b, x, z, h=7, colour="red"):
    b.set(x, 1, z, "stone_brick_wall")
    for y in range(2, h + 1):
        b.set(x, y, z, "spruce_fence")
    b.set(x, h + 1, z, colour + "_banner", rotation=0)


def _parade(b, x0, x1, z0, z1):
    b.fill(x0, 0, z0, x1, 0, z1, "gravel")
    for x in range(x0, x1 + 1):
        b.set(x, 0, z0, "stone_bricks")
        b.set(x, 0, z1, "stone_bricks")


def _frontispiece(b, cx, zf, H):
    """The centre bay of a Georgian/early-Victorian barrack block: stone pilasters, a stone door surround and a
    pediment with the regimental clock in it, standing in front of the eaves."""
    for x in (cx - 3, cx + 3):
        b.fill(x, 1, zf, x, H, zf, "smooth_sandstone")
    for x in range(cx - 3, cx + 4):
        b.set(x, H, zf, "smooth_sandstone")
    for x in (cx - 1, cx + 1):
        b.fill(x, 1, zf, x, 3, zf, "smooth_sandstone")
    b.set(cx, 3, zf, "smooth_sandstone")
    for i in range(4):                                       # the pediment, one block proud of the eaves
        a, c = cx - 3 + i, cx + 3 - i
        for x in range(a, c + 1):
            b.set(x, H + 1 + i, zf + 1, "smooth_sandstone")
        if i:
            b.set(a - 1, H + 1 + i, zf + 1, "smooth_sandstone_stairs", facing="east", half="bottom", shape="straight",
                  waterlogged=False)
            b.set(c + 1, H + 1 + i, zf + 1, "smooth_sandstone_stairs", facing="west", half="bottom", shape="straight",
                  waterlogged=False)
    from structlib import clock
    clock(b, cx, H + 2, zf + 1, face="smooth_quartz", facing="south")


def _sentry_box(b, x, z):
    """A stone guardhouse with a slate pyramid roof, open to the front."""
    from structlib import stair_ring
    b.walls(x, 1, z, x + 2, 3, z + 2, "stone_bricks")
    b.air(x + 1, 1, z + 1, x + 1, 2, z + 1)
    b.room(x + 1, 1, z + 1, x + 1, 2, z + 1)
    b.fill(x, 4, z, x + 2, 4, z + 2, "smooth_sandstone")
    stair_ring(b, x - 1, x + 3, z - 1, z + 3, 4, "deepslate_tile")
    b.set(x + 1, 5, z + 1, "deepslate_tile_slab", type="bottom", waterlogged=False)
    b.set(x + 1, 1, z + 2, "air"), b.set(x + 1, 2, z + 2, "air")
    b.opening(x + 1, 1, z + 2, x + 1, 2, z + 2)


def small_barracks():
    """A timber hut on a stone footing: two rows of bunks, a stove, a rifle rack; a small parade yard. 32 men."""
    b = B(15, 11, 15)
    b.fill(0, 0, 0, 14, 0, 14, "coarse_dirt")
    x0, x1, z0, z1 = 1, 13, 1, 7
    hall(b, x0, x1, z0, z1, 3, wall="spruce_planks", pier="stripped_spruce_log", roof="gable", roof_mat="spruce",
         gable="spruce_planks", floor="spruce_planks", pier_step=4, window_y=(2,))
    door(b, 7, 1, z1, facing="south", wood="spruce")
    for x in range(x0 + 1, x1, 2):
        if x == 7:
            continue
        bed(b, x, 1, z0 + 1, facing="north", color="green")
    b.set(x0 + 1, 1, z1 - 1, "blast_furnace", facing="east", lit=False)      # the stove
    for x in (x1 - 1, x1 - 2):
        b.set(x, 1, z1 - 1, "barrel", facing="up", open=False)
    hang_lantern(b, 4, 2, 4), hang_lantern(b, 10, 2, 4)
    _parade(b, 2, 12, 9, 13)
    _flagpole(b, 1, 11, h=6)
    return b


def barracks():
    """A two-storey brick barrack block with a mess on the ground floor, dormitories above; a parade ground
    with a flagpole and a guard hut at the gate. 96 men."""
    b = B(23, 17, 21)
    b.fill(0, 0, 0, 22, 0, 20, "coarse_dirt")
    x0, x1, z0, z1 = 1, 21, 1, 9
    hall(b, x0, x1, z0, z1, 8, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="deepslate_tile",
         gable="bricks", floor="spruce_planks", pier_step=4, window_y=(2, 3, 6, 7))
    b.fill(x0 + 1, 4, z0 + 1, x1 - 1, 4, z1 - 1, "spruce_planks")         # the upper floor
    b.fill(x0 + 2, 4, z0 + 2, x0 + 2, 4, z0 + 3, "air")                   # stairwell
    for i in range(3):
        b.set(x0 + 2, 1 + i, z0 + 4 - i, "spruce_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    b.room(x0 + 1, 5, z0 + 1, x1 - 1, 7, z1 - 1)
    _frontispiece(b, 11, z1, 8)
    door(b, 11, 1, z1, facing="south", wood="dark_oak")
    # mess hall
    for x in range(x0 + 5, x1 - 2, 4):
        for z in (z0 + 3, z0 + 5):
            table(b, x, 1, z)
            chair(b, x - 1, 1, z, "east")
            chair(b, x + 1, 1, z, "west")
    b.set(x1 - 1, 1, z0 + 1, "smoker", facing="south", lit=False)
    b.set(x1 - 2, 1, z0 + 1, "barrel", facing="up", open=False)
    # dormitory
    for x in range(x0 + 4, x1, 2):
        bed(b, x, 5, z0 + 1, facing="north", color="green")
        bed(b, x, 5, z1 - 1, facing="south", color="green")
    for x in (6, 12, 18):
        hang_lantern(b, x, 3, 5)
        hang_lantern(b, x, 7, 5)
    _parade(b, 3, 19, 12, 19)
    _flagpole(b, 11, 16, h=9)
    # guardhouse at the south-east corner, a low wall with gate piers round the parade
    _sentry_box(b, 19, 16)
    for x in range(1, 18):
        if x not in (9, 10, 11, 12, 13):
            b.set(x, 1, 20, "stone_brick_wall")
    for x in (8, 14):
        b.fill(x, 1, 20, x, 2, 20, "stone_bricks")
        b.set(x, 3, 20, "lantern", hanging=False, waterlogged=False)
    lamp_post(b, 2, 1, 19)
    return b


def large_barracks():
    """A garrison: two barrack blocks facing each other across a large parade ground, an armoury and a
    vehicle shed at the back, a flagpole in the middle. 192 men."""
    b = B(33, 19, 33)
    b.fill(0, 0, 0, 32, 0, 32, "coarse_dirt")
    for (x0, x1) in ((1, 13), (19, 31)):                     # two blocks, gables to the parade ground
        z0, z1 = 1, 21
        hall(b, x0, x1, z0, z1, 8, wall="bricks", pier="stone_bricks", roof="gable_z", roof_mat="deepslate_tile",
             gable="bricks", floor="spruce_planks", pier_step=4, window_y=(2, 3, 6, 7))
        m = (x0 + x1) // 2                                   # stone coping up the gable, a clock in it
        for i in range(7):
            for x in (x0 - 1 + i, x1 + 1 - i):
                e = b.blocks.get((x, 9 + i, z1 + 1))
                if e and e[0].endswith("_stairs"):
                    b.set(x, 9 + i, z1 + 1, "smooth_sandstone_stairs", facing=e[1]["facing"], half="bottom",
                          shape="straight", waterlogged=False)
        from structlib import clock
        clock(b, m, 11, z1 + 1, face="smooth_quartz", facing="south")
        for x in (x0, x1):
            b.fill(x, 1, z1, x, 8, z1, "smooth_sandstone")
        b.fill(x0 + 1, 4, z0 + 1, x1 - 1, 4, z1 - 1, "spruce_planks")
        b.fill(x0 + 2, 4, z1 - 3, x0 + 3, 4, z1 - 3, "air")
        for i in range(3):
            b.set(x0 + 2 + 0, 1 + i, z1 - 6 + i, "spruce_stairs", facing="south", half="bottom", shape="straight", waterlogged=False)
        b.room(x0 + 1, 5, z0 + 1, x1 - 1, 7, z1 - 1)
        mid = (x0 + x1) // 2
        door(b, mid, 1, z1, facing="south", wood="dark_oak")
        for z in range(z0 + 2, z1 - 2, 2):
            bed(b, x0 + 2, 5, z, facing="west", color="green")
            bed(b, x1 - 2, 5, z, facing="east", color="green")
        for z in range(z0 + 3, z1 - 3, 4):
            table(b, mid, 1, z)
            chair(b, mid - 1, 1, z, "east")
            chair(b, mid + 1, 1, z, "west")
        for z in (5, 11, 17):
            hang_lantern(b, mid, 3, z)
            hang_lantern(b, mid, 7, z)
        b.set(x0 + 1, 1, z0 + 1, "barrel", facing="up", open=False)
        b.set(x1 - 1, 1, z0 + 1, "smithing_table")
    _parade(b, 2, 30, 23, 31)
    _flagpole(b, 16, 27, h=10)
    # armoury between the blocks at the back
    b.walls(14, 1, 1, 18, 4, 6, "stone_bricks")
    b.air(15, 1, 2, 17, 3, 5)
    b.room(15, 1, 2, 17, 3, 5)
    b.fill(14, 5, 1, 18, 5, 6, "stone_bricks")
    from structlib import hip_roof
    hip_roof(b, 14, 18, 1, 6, 6, mat="deepslate_tile", fill="deepslate_tiles")
    door(b, 16, 1, 6, facing="south", wood="dark_oak")
    for z in (2, 3, 4):
        b.set(15, 1, z, "barrel", facing="up", open=False)
        b.set(17, 1, z, "barrel", facing="up", open=False)
    lamp_post(b, 1, 1, 22)
    lamp_post(b, 31, 1, 22)
    return b


def _gun_pit(b, cx, cz):
    """a sandbagged gun pit (a ring of mud-brick walls) with a heavy flak gun: a grey pedestal, a cradle and a long
    barrel of lightning rods pointing up and out; ammunition lockers inside the ring"""
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            r = (dx * dx + dz * dz) ** 0.5
            if 2.5 <= r < 3.5:
                b.set(cx + dx, 1, cz + dz, "mud_brick_wall")
            elif r < 2.5:
                b.set(cx + dx, 0, cz + dz, "packed_mud")
    b.set(cx, 1, cz, "polished_andesite")                                     # pedestal
    b.set(cx, 2, cz, "anvil", facing="east")                                  # cradle
    b.set(cx + 1, 1, cz, "polished_andesite")                                 # the mount under the breech
    b.set(cx + 1, 2, cz, "polished_andesite_slab", type="top", waterlogged=False)
    b.set(cx + 1, 3, cz, "lightning_rod", facing="up", powered=False, waterlogged=False)   # the barrel, raised
    b.set(cx + 1, 4, cz, "lightning_rod", facing="up", powered=False, waterlogged=False)
    b.set(cx - 2, 1, cz + 1, "barrel", facing="up", open=False)               # ready-use lockers
    b.set(cx - 2, 1, cz - 1, "barrel", facing="up", open=False)
    b.set(cx + 3, 1, cz, "air")                                               # the gap in the sandbags


def flak_battery():
    """An anti-aircraft battery: four sandbagged gun pits round a concrete command post with a rangefinder on its
    roof; a sandbag path between them. Shoots at enemy aircraft raiding its town (effect `anti_air`)."""
    b = B(19, 9, 19)
    b.fill(0, 0, 0, 18, 0, 18, "coarse_dirt")
    b.fill(9, 0, 1, 9, 0, 17, "gravel")
    b.fill(1, 0, 9, 17, 0, 9, "gravel")
    for cx, cz in ((4, 4), (14, 4), (4, 14), (14, 14)):
        _gun_pit(b, cx, cz)
    # command post
    b.walls(7, 1, 7, 11, 3, 11, "gray_concrete")
    b.air(8, 1, 8, 10, 2, 10)
    b.fill(7, 4, 7, 11, 4, 11, "smooth_stone_slab", type="bottom", waterlogged=False)
    door(b, 9, 1, 11, facing="south", wood="spruce")
    b.set(8, 1, 8, "cartography_table")
    b.set(10, 1, 8, "barrel", facing="up", open=False)
    b.set(9, 5, 9, "iron_bars")                                               # the rangefinder post
    b.set(8, 6, 9, "polished_andesite_slab", type="bottom", waterlogged=False)
    b.set(9, 6, 9, "polished_andesite_slab", type="bottom", waterlogged=False)
    b.set(10, 6, 9, "polished_andesite_slab", type="bottom", waterlogged=False)
    hang_lantern(b, 9, 2, 9)
    _flagpole(b, 1, 17, h=5)
    return b


ALL = ["small_barracks", "barracks", "large_barracks"]

"""Works of 1870 to 1913, one design each, from photographs of the time: Drake's and the Oil City wells in Pennsylvania and the
timber derricks of Baku and Ploiesti; the kerosene stills of Cleveland and Batum; Edison's Pearl Street and the brick power houses
of Deptford and Berlin; the pot rooms of Neuhausen, Froges and Pittsburgh. Front = south (+Z).
"""
from structlib import door, gable_roof, pane, ladder, stand_lantern, fence_x, flat_roof
from bld_plantation import plot
from bld_works import house, chimney, round_tower


def derrick(b, x0, z0, n=9, h=20):
    """A timber derrick: four legs leaning in, girts and cross braces, a crown block on top, ladder up the back."""
    top = (n - 3) // 2
    old = 0
    for y in range(1, h + 1):
        s = min(top, (y - 1) * (top + 1) // h)
        for t in {s, old}:                                        # both places where a leg steps in, so it stays one piece
            a, c, d, e = x0 + t, x0 + n - 1 - t, z0 + t, z0 + n - 1 - t
            for (x, z) in ((a, d), (c, d), (a, e), (c, e)):
                b.set(x, y, z, "stripped_spruce_log", axis="y")
        if y % 4 == 0 or s != old:                                # a ring of girts
            for x in range(a + 1, c):
                b.set(x, y, d, "stripped_spruce_log", axis="x"); b.set(x, y, e, "stripped_spruce_log", axis="x")
            for z in range(d + 1, e):
                b.set(a, y, z, "stripped_spruce_log", axis="z"); b.set(c, y, z, "stripped_spruce_log", axis="z")
        elif y > 4:                                               # thin braces between the rings
            m = (y % 4) - 2
            for zz in (d, e):
                b.set((a + c) // 2 + m, y, zz, "spruce_fence", east=True, west=True, north=False, south=False, waterlogged=False)
            for xx in (a, c):
                b.set(xx, y, (d + e) // 2 + m, "spruce_fence", east=False, west=False, north=True, south=True, waterlogged=False)
        old = s
    s = top
    b.fill(x0 + s, h + 1, z0 + s, x0 + n - 1 - s, h + 1, z0 + n - 1 - s, "spruce_planks")
    b.set(x0 + n // 2, h + 2, z0 + n // 2, "grindstone", face="floor", facing="east")
    for y in range(2, h + 1):                                    # the drill line down to the well head
        b.set(x0 + n // 2, y, z0 + n // 2, "chain", axis="y", waterlogged=False)
    b.set(x0 + n // 2, 1, z0 + n // 2, "cauldron")


def tank(b, cx, cz, r, h, mat="spruce_planks", hoop="dark_oak_planks"):
    """A wooden or iron storage tank with hoops and a flat lid."""
    for y in range(1, h + 1):
        round_tower(b, cx, cz, r, y, y, hoop if y in (2, h) else mat, hollow=False)
    for x in range(cx - r, cx + r + 1):
        for z in range(cz - r, cz + r + 1):
            if (x - cx) ** 2 + (z - cz) ** 2 <= r * r + r * 0.6:
                b.set(x, h + 1, z, "spruce_slab" if mat == "spruce_planks" else "stone_slab", type="bottom", waterlogged=False)


def barrels(b, x0, z0, w, d):
    for x in range(x0, x0 + w):
        for z in range(z0, z0 + d):
            b.set(x, 1, z, "barrel", facing="up", open=False)
            if (x + z) % 3 == 0:
                b.set(x, 2, z, "barrel", facing="up", open=False)


def oil_well():
    """The well: derrick, the walking beam that pumps it, its engine house, wooden tanks and barrels ready to go."""
    b = plot(26, 24, ground="coarse_dirt", h=26)
    derrick(b, 2, 3)
    for x in (5, 6, 7):
        for z in (6, 7, 8):
            b.set(x, 0, z, "spruce_planks")
    b.fill(13, 1, 7, 13, 4, 7, "stripped_oak_log", axis="y")        # samson post and beam
    b.fill(8, 5, 7, 17, 5, 7, "stripped_oak_log", axis="x")
    b.fill(17, 1, 7, 17, 4, 7, "spruce_fence")
    house(b, 18, 3, 7, 8, H=3, wall="spruce_planks", roof="spruce", axis="z", windows=3)
    chimney(b, 23, 4, 1, 9)
    tank(b, 6, 18, 3, 4)
    tank(b, 14, 18, 3, 4)
    barrels(b, 19, 15, 5, 3)
    return b


def oil_refinery():
    """A kerosene refinery: a battery of brick-set stills under their own chimney, the condenser box, the treating house and
    iron tanks in their bund."""
    b = plot(34, 28, ground="gravel", h=22)
    b.fill(3, 1, 4, 18, 2, 8, "bricks")                            # the still setting with four boilers on it
    for i in range(4):
        x = 4 + i * 4
        b.set(x, 1, 8, "furnace", facing="south", lit=False)
        b.set(x + 1, 1, 8, "furnace", facing="south", lit=False)
        b.fill(x, 3, 4, x + 1, 4, 8, "polished_deepslate")
        b.fill(x, 5, 6, x, 6, 6, "copper_block")
    b.fill(4, 7, 6, 20, 7, 6, "cut_copper")                        # the vapour main to the condenser
    b.fill(20, 4, 6, 20, 6, 6, "cut_copper")
    chimney(b, 1, 5, 1, 16, big=True)
    b.fill(19, 1, 4, 23, 3, 9, "spruce_planks")                    # the condenser: a worm in a box of water
    b.fill(20, 3, 5, 22, 3, 8, "water")
    house(b, 4, 14, 14, 9, H=5, wall="bricks", roof="deepslate_tile", windows=3, wide_door=True, quoins="stone_bricks")
    b.fill(22, 1, 13, 33, 1, 13, "cobblestone_slab", type="bottom", waterlogged=False)        # the bund
    b.fill(22, 1, 25, 33, 1, 25, "cobblestone_slab", type="bottom", waterlogged=False)
    tank(b, 25, 19, 3, 6, "light_gray_concrete", "gray_concrete")
    tank(b, 31, 20, 2, 5, "light_gray_concrete", "gray_concrete")
    barrels(b, 27, 4, 5, 4)
    return b


def power_station():
    """A power house: the turbine hall with tall arched windows and a lantern along the roof, the boiler house beside it with its
    two chimneys, coal in the yard."""
    b = plot(34, 30, ground="cobblestone", h=32)
    x0, z0, x1, z1, H = 2, 12, 31, 25, 9                          # turbine hall
    b.fill(x0, 0, z0, x1, 0, z1, "smooth_stone")
    b.walls(x0, 1, z0, x1, H, z1, "bricks")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    for x in range(x0, x1 + 1, 4):                                # piers
        b.fill(x, 1, z1, x, H, z1, "stone_bricks")
        b.fill(x, 1, z0, x, H, z0, "stone_bricks")
    b.fill(x0, H, z1, x1, H, z1, "stone_bricks")
    for x in range(x0 + 2, x1 - 1, 4):
        for zz in (z1, z0):
            if zz == z1 and x == 16:
                continue
            for y in range(3, 8):
                pane(b, x, y, zz)
                if y < 7:
                    pane(b, x - 1, y, zz) if x - 1 > x0 and (x - 1 - x0) % 4 else None
                    pane(b, x + 1, y, zz) if (x + 1 - x0) % 4 else None
    b.air(15, 1, z1, 17, 4, z1)
    b.opening(15, 1, z1, 17, 4, z1)
    b.fill(15, 5, z1, 17, 5, z1, "stone_bricks")
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    for x in (6, 12, 21, 27):                                     # four dynamos with their flywheels
        b.fill(x - 1, 1, 16, x + 1, 1, 20, "stone_bricks")
        b.fill(x - 1, 2, 17, x, 3, 19, "iron_block")
        b.fill(x + 1, 2, 17, x + 1, 3, 19, "waxed_copper_block")
        b.set(x, 4, 18, "lightning_rod", facing="up", powered=False, waterlogged=False)
    b.fill(4, 1, 13, 29, 2, 13, "polished_blackstone")            # the switchboard
    for x in range(5, 29, 3):
        b.set(x, 2, 14, "lever", face="wall", facing="south", powered=False)
    for x in (8, 16, 24):
        b.fill(x, H, 13, x, H, 24, "stripped_dark_oak_log", axis="z")
        b.set(x, H - 1, 18, "chain", axis="y", waterlogged=False)
        b.set(x, H - 2, 18, "lantern", hanging=True, waterlogged=False)
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat="deepslate_tile", gable="bricks")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    house(b, 5, 2, 18, 9, H=6, wall="bricks", roof="deepslate_tile", windows=3)          # boilers
    for x in (8, 12, 16, 20):
        b.set(x, 1, 4, "blast_furnace", facing="south", lit=False)
        b.set(x, 2, 4, "blast_furnace", facing="south", lit=False)
    chimney(b, 1, 4, 1, 27, big=True)
    chimney(b, 25, 4, 1, 27, big=True)
    for x in range(28, 33):                                       # the coal heap
        for z in range(3, 9):
            h = 3 - max(abs(x - 30), abs(z - 5) - 1)
            for y in range(1, h + 1):
                b.set(x, y, z, "coal_block")
    return b


def aluminium_smelter():
    """A pot room: a long low hall with a row of electric furnaces and their bus bars, ingots stacked at the door."""
    b = plot(32, 22, ground="cobblestone", h=18)
    house(b, 2, 4, 28, 12, H=6, wall="bricks", roof="deepslate_tile", windows=3, wide_door=True, quoins="stone_bricks")
    for x in range(5, 28, 4):
        b.fill(x, 1, 6, x + 1, 1, 7, "blast_furnace", facing="south", lit=False)
        b.fill(x, 5, 6, x + 1, 5, 6, "waxed_copper_block")
    b.fill(4, 6, 6, 27, 6, 6, "waxed_cut_copper")
    for x in range(5, 28, 4):
        b.fill(x, 2, 6, x, 4, 6, "waxed_copper_block")
    chimney(b, 4, 1, 1, 14, big=False)
    b.fill(22, 1, 18, 25, 1, 19, "iron_block")
    b.fill(23, 2, 18, 24, 2, 19, "iron_block")
    return b


def canvas_hangar(b, x0, z0, w=13, d=13):
    """A Bessonneau hangar: timber frames with canvas laced over them, open to the field, curtains tied back at the sides."""
    x1, z1, m = x0 + w - 1, z0 + d - 1, (w - 1) // 2
    b.fill(x0, 0, z0, x1, 0, z1, "coarse_dirt")
    b.air(x0 + 1, 1, z0, x1 - 1, 4, z1)
    top = lambda i: 4 + (0 if i == 0 else 1 if i < 3 else 2 if i < 5 else 3)
    for x in range(x0, x1 + 1):
        i = min(x - x0, x1 - x)
        for z in range(z0, z1 + 1):
            frame = (z - z0) % 4 == 0
            if i == 0:
                for y in range(1, 5):
                    b.set(x, y, z, "stripped_spruce_log" if frame else "white_wool", **({"axis": "y"} if frame else {}))
            y = top(i)
            b.set(x, y, z, "white_wool")
            if i and top(i - 1) < y - 1:
                b.set(x, y - 1, z, "white_wool")
            if frame and i:                                       # the truss under the canvas
                b.set(x, y - 1, z, "spruce_fence", east=True, west=True, north=False, south=False, waterlogged=False)
        for y in range(1, top(i)):                                # the back wall
            b.set(x, y, z0, "light_gray_wool")
    for x in (x0 + 1, x1 - 1):
        b.fill(x, 1, z1, x, 4, z1, "light_gray_wool")
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    b.opening(x0 + 2, 1, z1, x1 - 2, 3, z1)
    b.fill(x0 + 2, 1, z0 + 1, x0 + 4, 1, z0 + 1, "barrel", facing="up", open=False)       # the fitters' corner
    b.set(x1 - 2, 1, z0 + 1, "crafting_table"); b.set(x1 - 3, 1, z0 + 1, "smithing_table")


def airfield():
    """A flying ground of 1909 to 1918: a mown field with a rolled strip marked in lime, three canvas hangars in a row, the
    squadron's timber office with its lookout, a hut for the pilots, petrol and bombs in the open behind a bank."""
    b = plot(80, 50, h=16)
    b.fill(3, 0, 31, 76, 0, 43, "moss_block")                     # the rolled strip
    for x in range(4, 76, 6):
        for z in (30, 44):
            b.fill(x, 0, z, x + 2, 0, z, "white_concrete_powder")
    for x in (3, 76):
        b.fill(x, 0, 30, x, 0, 44, "white_concrete_powder")
    b.fill(4, 0, 18, 76, 0, 20, "dirt_path")                       # the track before the hangars, down to the strip
    for x0 in (4, 20, 36):
        canvas_hangar(b, x0, 4)
        b.fill(x0 + 4, 0, 21, x0 + 8, 0, 30, "dirt_path")
    house(b, 53, 5, 11, 9, H=4, wall="spruce_planks", roof="dark_oak", windows=2)             # the office
    b.fill(57, 0, 14, 59, 0, 17, "dirt_path")
    for (x, z) in ((51, 19), (51, 22), (54, 19), (54, 22)):       # the lookout on four posts
        b.fill(x, 1, z, x, 6, z, "stripped_spruce_log", axis="y")
    b.fill(50, 7, 18, 55, 7, 23, "spruce_planks")
    b.set(52, 7, 20, "air")
    for x in range(50, 56):
        for z in (18, 23):
            b.set(x, 8, z, "spruce_fence", east=x < 55, west=x > 50, north=z == 23 and x in (50, 55), south=z == 18 and x in (50, 55), waterlogged=False)
    for z in range(19, 23):
        for x in (50, 55):
            b.set(x, 8, z, "spruce_fence", east=False, west=False, north=True, south=True, waterlogged=False)
    b.fill(52, 1, 19, 52, 7, 19, "spruce_planks")
    ladder(b, 52, 1, 7, 20, "south")
    house(b, 67, 5, 10, 8, H=3, wall="spruce_planks", roof="spruce", windows=2)               # the pilots' hut
    b.fill(71, 0, 13, 72, 0, 17, "dirt_path")
    b.fill(63, 1, 22, 76, 1, 22, "coarse_dirt")                    # the dump behind its bank
    b.fill(63, 1, 28, 76, 1, 28, "coarse_dirt")
    b.fill(76, 1, 22, 76, 1, 28, "coarse_dirt")
    barrels(b, 65, 24, 4, 3)
    b.fill(71, 1, 24, 74, 1, 26, "spruce_planks")
    for x in (71, 73):
        for z in (24, 26):
            b.set(x, 2, z, "polished_deepslate_slab", type="bottom", waterlogged=False)
    return b


ALL = {"airfield": airfield, "oil_well": oil_well, "oil_refinery": oil_refinery, "power_station": power_station, "aluminium_smelter": aluminium_smelter}

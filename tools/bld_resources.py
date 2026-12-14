"""Strategic resources and heavy industry: extraction on real deposits (coal, oil, bauxite, rubber), processing
(coke, steel, refining, alumina, aluminium, rubber, synthetics) and power. Coke ovens and steelworks are 1860s-70s.
Front = south (+Z). All are open sites (yards, towers, tanks), so the leak check is skipped; halls inside are
still built closed."""
from structlib import B, fence_x, lamp_post, slab, stairs, gable_roof, solid_at
from bld_industry import hall, gate, stack


def cyl(b, cx, cz, r, y0, y1, mat, cap=None, hollow=False):
    """A round tank/tower of radius r (blocks), optionally capped."""
    for x in range(cx - r, cx + r + 1):
        for z in range(cz - r, cz + r + 1):
            d2 = (x - cx) ** 2 + (z - cz) ** 2
            if d2 > r * r + r * 0.8:
                continue
            edge = d2 > (r - 1) * (r - 1) + (r - 1) * 0.8
            for y in range(y0, y1 + 1):
                if not hollow or edge:
                    b.set(x, y, z, mat)
            if cap:
                b.set(x, y1 + 1, z, cap)


def yard(b, mat="gravel"):
    sx, _, sz = b.size
    b.fill(0, 0, 0, sx - 1, 0, sz - 1, mat)
    b.open_air = True


def pipe_x(b, x0, x1, y, z, mat="iron_bars"):
    """A pipe run on posts (posts every 4 blocks down to the ground)."""
    for x in range(x0, x1 + 1):
        b.set(x, y, z, mat)
        if (x - x0) % 4 == 0 or x == x1:
            for yy in range(1, y):
                b.set(x, yy, z, "iron_bars")


def pipe_z(b, z0, z1, y, x, mat="iron_bars"):
    for z in range(z0, z1 + 1):
        b.set(x, y, z, mat)
        if (z - z0) % 4 == 0 or z == z1:
            for yy in range(1, y):
                b.set(x, yy, z, "iron_bars")


def transformer(b, x, z):
    """A small substation: transformer box, insulators, fenced."""
    b.fill(x, 1, z, x + 2, 2, z + 1, "iron_block")
    for dx in (0, 2):
        b.set(x + dx, 3, z, "lightning_rod")
    fence_x(b, x - 1, x + 3, 1, z + 3, "iron_bars")


# ---------------------------------------------------------------- extraction (on deposits)

def coal_mine():
    """Pithead: steel headframe with winding wheels over the shaft, brick winding house with chimney, spoil heap,
    coal loading on a siding."""
    b = B(21, 20, 17)
    yard(b, "coarse_dirt")
    # headframe: four legs up to the wheel platform, raking strut toward the winding house
    for x, z in ((4, 5), (8, 5), (4, 9), (8, 9)):
        b.fill(x, 1, z, x, 15, z, "polished_blackstone_wall")
    b.fill(4, 16, 5, 8, 16, 9, "iron_block")
    for z in (6, 8):
        b.fill(5, 17, z, 7, 17, z, "iron_trapdoor", facing="north", half="bottom", open=True, powered=False, waterlogged=False)
    for i in range(0, 12):
        b.set(9 + i // 2, 15 - i, 7, "polished_blackstone_wall")
    b.fill(5, 1, 6, 7, 1, 8, "cobbled_deepslate")              # shaft collar
    b.set(6, 1, 7, "black_concrete")
    # winding house
    hall(b, 12, 19, 4, 10, 5, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick", pier_step=7)
    gate(b, 15, 16, 10, 2, lintel="stone_bricks")
    stack(b, 18, 5, 1, 15)
    # spoil heap (stepped)
    for i, h in enumerate((5, 4, 3, 2, 1)):
        b.fill(0 + i // 2, 1, 11 + i // 2, 4 - i // 3, h, 16 - i // 2, "gravel" if i % 2 else "cobbled_deepslate")
    # coal on the loading siding
    b.fill(9, 0, 13, 20, 0, 13, "gravel")
    for x in range(9, 21):
        b.set(x, 1, 13, "rail", shape="east_west", waterlogged=False)
    b.fill(10, 1, 15, 13, 2, 16, "coal_block")
    lamp_post(b, 9, 1, 11)
    return b


def oil_well():
    """1930s oil lease: a timber-and-steel derrick over the well, a pump jack, a battery of storage tanks."""
    b = B(17, 22, 15)
    yard(b, "coarse_dirt")
    # derrick: four tapering legs
    legs = [(1, 1), (7, 1), (1, 7), (7, 7)]
    for (x, z) in legs:
        for y in range(1, 19):
            for t in {y // 6, (y - 1) // 6}:                   # overlap at each step so the leg stays joined
                px = x + (t if x < 4 else -t)
                pz = z + (t if z < 4 else -t)
                b.set(px, y, pz, "spruce_fence")
                if t and y % 6 == 0:                           # knee: a post on the inner diagonal neighbour
                    b.set(px - (1 if x < 4 else -1), y, pz, "spruce_fence")
    for y in (6, 12):
        t = y // 6
        b.fill(1 + t, y, 1 + t, 7 - t, y, 1 + t, "spruce_slab", type="bottom", waterlogged=False)
        b.fill(1 + t, y, 7 - t, 7 - t, y, 7 - t, "spruce_slab", type="bottom", waterlogged=False)
    b.fill(3, 19, 3, 5, 19, 5, "iron_block")                   # crown block
    for y in range(2, 19):
        b.set(4, y, 4, "chain", axis="y", waterlogged=False)
    b.fill(1, 1, 1, 7, 1, 7, "spruce_planks")                  # derrick floor
    b.set(4, 1, 4, "black_concrete")                           # wellhead
    # pump jack (nodding donkey) beside it
    b.fill(10, 1, 8, 10, 3, 8, "iron_bars")
    b.fill(8, 4, 8, 12, 4, 8, "black_concrete")
    b.set(8, 3, 8, "iron_block")
    b.fill(11, 1, 8, 12, 2, 8, "iron_block")
    # storage tanks
    for cz in (2, 7, 12):                                     # tank battery along the east side
        cyl(b, 14, cz, 2, 1, 4, "black_concrete", cap="smooth_stone_slab")
    pipe_x(b, 4, 11, 2, 11)
    b.fill(1, 1, 11, 3, 1, 13, "barrel", facing="up", open=False)
    lamp_post(b, 9, 1, 13)
    return b


def bauxite_mine():
    """Open-cast bauxite pit: red-brown benches, a belt conveyor up to a loading bin, a site office."""
    b = B(21, 12, 17)
    yard(b, "red_sand")
    ore = ["red_terracotta", "terracotta", "brown_terracotta", "orange_terracotta"]
    # benches stepping up around the pit (pit floor at y=0 in the middle)
    for z in range(0, 17):
        for x in range(0, 12):
            d = min(x, 11 - x, z, 16 - z)
            for y in range(1, 5 - d):                          # rim 4 high, stepping down into the pit
                b.set(x, y, z, ore[(x + y * 2 + z) % 4])
            if d >= 4:
                b.set(x, 0, z, ore[(x + z) % 4])
    # conveyor on posts from the pit to the bin
    for i, x in enumerate(range(6, 16)):
        y = 1 + i // 2
        b.set(x, y + 1, 8, "smooth_stone_slab", type="bottom", waterlogged=False)
        for yy in range(1, y + 1):
            if i % 3 == 0:
                b.set(x, yy, 8, "spruce_fence")
    b.fill(15, 1, 7, 15, 5, 7, "spruce_log", axis="y")
    b.fill(15, 1, 9, 15, 5, 9, "spruce_log", axis="y")
    b.fill(16, 6, 7, 18, 6, 9, "spruce_planks")                # loading bin
    b.fill(16, 1, 7, 16, 5, 7, "spruce_log", axis="y")
    b.fill(18, 1, 7, 18, 5, 7, "spruce_log", axis="y")
    b.fill(16, 1, 9, 16, 5, 9, "spruce_log", axis="y")
    b.fill(18, 1, 9, 18, 5, 9, "spruce_log", axis="y")
    b.fill(16, 7, 7, 18, 7, 9, "red_terracotta")
    # site office
    hall(b, 14, 19, 12, 16, 3, wall="spruce_planks", pier="spruce_log", roof="gable", roof_mat="spruce", pier_step=5,
         window_y=(2,))
    gate(b, 16, 16, 12, 2, lintel="spruce_log")
    return b


def rubber_plantation():
    """Rubber estate: rows of tapped rubber trees, a tapping shed with latex vats, drying racks."""
    b = B(21, 10, 19)
    yard(b, "podzol")
    for x in range(2, 21, 4):
        for z in range(2, 11, 4):
            b.fill(x, 1, z, x, 4, z, "jungle_log", axis="y")
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    for y in (5, 6):
                        if y == 6 and dx and dz:
                            continue
                        b.set(x + dx, y, z + dz, "jungle_leaves", persistent=True, distance=1, waterlogged=False)
    # tapping shed (open sided), vats
    for (x, z) in ((2, 13), (10, 13), (2, 18), (10, 18)):
        b.fill(x, 1, z, x, 3, z, "bamboo_block", axis="y")
    b.fill(2, 4, 13, 10, 4, 18, "bamboo_planks")
    for x in (4, 6, 8):
        b.set(x, 1, 15, "cauldron")
        b.set(x, 1, 17, "barrel", facing="up", open=False)
    # drying racks: rubber sheets hung on a frame
    for x in range(13, 20):
        b.set(x, 1, 14, "spruce_fence")
        b.set(x, 1, 17, "spruce_fence")
        b.set(x, 2, 14, "white_wool")
        b.set(x, 2, 17, "white_wool")
    return b


# ---------------------------------------------------------------- processing

def coke_ovens():
    """A battery of brick coke ovens with iron doors, a coal tower feeding the top, a quench tower."""
    b = B(21, 16, 11)
    yard(b, "gravel")
    b.fill(2, 1, 3, 16, 4, 7, "bricks")                        # the battery
    for x in range(3, 16, 2):
        b.set(x, 2, 7, "iron_trapdoor", facing="south", half="bottom", open=True, powered=False, waterlogged=False)
        b.set(x, 5, 5, "iron_bars")
    b.fill(2, 5, 3, 16, 5, 3, "stone_brick_wall")
    b.fill(17, 1, 3, 19, 10, 6, "stone_bricks")                # coal tower
    b.fill(17, 11, 3, 19, 11, 6, "iron_block")
    cyl(b, 3, 9, 1, 1, 9, "bricks")                            # quench tower
    stack(b, 9, 1, 1, 14)
    b.fill(4, 1, 9, 8, 1, 10, "coal_block")
    return b


def steelworks():
    """Bessemer steelworks of the 1860s-70s (Sheffield, Essen, Pittsburgh): a masonry blast furnace (a square
    stone base tapering to an iron-banded brick stack) with its charging gallery and a timber charging bridge,
    round Cowper hot-blast stoves, the Bessemer converter shed of brick under a slate roof with a louvred ridge,
    a tall chimney stack, ore and coke heaps."""
    b = B(25, 24, 17)
    yard(b, "gravel")
    # blast furnace: stone base, brick stack with iron bands, charging gallery with a rail
    cx, cz = 5, 6
    b.fill(cx - 2, 1, cz - 2, cx + 2, 6, cz + 2, "stone_bricks")
    for (x, z) in ((cx - 2, cz - 2), (cx + 2, cz - 2), (cx - 2, cz + 2), (cx + 2, cz + 2)):
        b.fill(x, 1, z, x, 6, z, "polished_andesite")
    b.set(cx, 1, cz + 2, "blast_furnace", facing="south", lit=True)            # the tap hole
    b.set(cx, 2, cz + 2, "iron_bars")
    cyl(b, cx, cz, 2, 7, 13, "bricks")
    for y in (9, 12):
        cyl(b, cx, cz, 2, y, y, "iron_block", hollow=True)
    cyl(b, cx, cz, 1, 14, 16, "bricks")
    b.fill(cx - 2, 14, cz - 2, cx + 2, 14, cz + 2, "spruce_planks")              # the charging gallery
    b.fill(cx - 1, 14, cz - 1, cx + 1, 14, cz + 1, "bricks")
    for x in range(cx - 2, cx + 3):
        for z in (cz - 2, cz + 2):
            b.set(x, 15, z, "iron_bars")
    for z in range(cz - 1, cz + 2):
        b.set(cx - 2, 15, z, "iron_bars")
    b.set(cx, 17, cz, "iron_bars")
    # timber charging bridge from the stock yard up to the gallery, on trestles
    for x in range(cx + 3, cx + 9):
        b.set(x, 14, cz, "spruce_planks")
        if (x - cx) % 3 == 0:
            b.fill(x, 1, cz, x, 13, cz, "stripped_spruce_log", axis="y")
    # Cowper stoves: round brick towers with domed tops, the hot-blast main to the furnace
    for sx in (11, 14, 17):
        cyl(b, sx, 3, 1, 1, 11, "bricks")
        b.set(sx, 12, 3, "brick_slab", type="bottom", waterlogged=False)
    b.fill(cx + 3, 6, cz - 3, 17, 6, cz - 3, "iron_block")
    # Bessemer converter shed: brick, round-arched windows, slate roof with a ridge louvre
    hall(b, 8, 22, 9, 15, 7, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="deepslate_tile",
         pier_step=3, floor="polished_andesite", window_y=(2, 3, 4, 5))
    gate(b, 13, 17, 15, 5, lintel="stone_bricks")
    ry = max(y for y in range(8, 20) if solid_at(b, 15, y, 12))
    for x in range(10, 21, 2):
        b.set(x, ry + 1, 12, "iron_bars")
        slab(b, x, ry + 2, 12, "deepslate_tile")
    for x in (11, 18):                                         # converters (cauldrons on trunnions), a ladle
        b.set(x, 1, 11, "stone_bricks"), b.set(x, 2, 11, "cauldron")
        b.set(x - 1, 2, 11, "iron_bars"), b.set(x + 1, 2, 11, "iron_bars")
    b.set(15, 1, 11, "blast_furnace", facing="south", lit=True)
    stack(b, 21, 3, 1, 21)
    b.fill(1, 1, 12, 4, 2, 15, "raw_iron_block")
    b.fill(1, 1, 10, 3, 1, 11, "coal_block")
    return b


def oil_refinery():
    """Distillation columns with platforms, cracking unit, a tank farm and a flare stack."""
    b = B(23, 24, 17)
    yard(b, "gray_concrete_powder")
    for (cx, cz, h) in ((4, 4, 18), (8, 4, 14), (12, 4, 11)):
        cyl(b, cx, cz, 1, 1, h, "iron_block", cap="iron_bars")
        for y in range(4, h, 4):
            b.set(cx, y, cz + 2, "iron_trapdoor", facing="north", half="top", open=False, powered=False, waterlogged=False)
    hall(b, 15, 21, 2, 7, 5, wall="light_gray_concrete", pier="iron_block", roof="flat", pier_step=6)
    gate(b, 17, 18, 7, 2, lintel="iron_block")
    for cx in (3, 9, 15, 20):                                  # tank farm
        cyl(b, cx, 13, 2, 1, 4, "white_concrete", cap="smooth_stone_slab")
    pipe_x(b, 3, 20, 6, 9)
    for y in range(1, 21):                                     # flare stack
        b.set(21, y, 10, "iron_bars")
    b.set(21, 21, 10, "iron_block")
    b.set(21, 22, 10, "campfire", lit=True, facing="north", signal_fire=False, waterlogged=False)
    return b


def synthetic_fuel_plant():
    """Coal hydrogenation works: coal store, high-pressure reactor hall, gasometer, tall chimneys."""
    b = B(25, 22, 17)
    yard(b, "gravel")
    b.fill(1, 1, 12, 6, 3, 16, "coal_block")
    hall(b, 8, 20, 2, 9, 7, wall="bricks", pier="stone_bricks", roof="sawtooth", roof_mat="stone_brick", pier_step=6)
    gate(b, 13, 15, 9, 4, lintel="stone_bricks")
    for cx in (10, 14, 18):                                    # reactor towers through the yard
        cyl(b, cx, 12, 1, 1, 13, "iron_block", cap="iron_bars")
    cyl(b, 4, 5, 3, 1, 9, "gray_concrete", cap="smooth_stone_slab")   # gasometer
    stack(b, 22, 3, 1, 19)
    stack(b, 22, 7, 1, 17)
    pipe_x(b, 7, 21, 10, 11)
    return b


def alumina_works():
    """Bayer process: digester hall, white alumina silos, and the red-mud lagoon."""
    b = B(23, 16, 17)
    yard(b, "gravel")
    hall(b, 2, 12, 2, 9, 6, wall="light_gray_concrete", pier="stone_bricks", roof="gable", roof_mat="stone_brick",
         pier_step=5)
    gate(b, 6, 8, 9, 3, lintel="stone_bricks")
    for cx in (15, 19):
        cyl(b, cx, 4, 2, 1, 11, "white_concrete", cap="smooth_stone_slab")
    pipe_x(b, 12, 19, 8, 7)
    # red-mud lagoon behind a low bund
    b.fill(2, 1, 12, 20, 1, 16, "terracotta")
    b.fill(3, 1, 13, 19, 1, 15, "red_concrete_powder")
    return b


def aluminium_smelter():
    """Hall-Heroult potlines: two long low cell rooms, a carbon (anode) plant chimney, a big substation."""
    b = B(27, 14, 17)
    yard(b, "gray_concrete_powder")
    for z0 in (1, 7):
        hall(b, 1, 21, z0, z0 + 4, 4, wall="light_gray_concrete", pier="iron_block", roof="flat", pier_step=5)
        for x in range(3, 21, 5):
            b.set(x, 5, z0 + 2, "iron_bars")                   # roof vents
    gate(b, 10, 12, 11, 2, lintel="iron_block")
    gate(b, 10, 12, 5, 2, lintel="iron_block")
    stack(b, 24, 2, 1, 12)
    transformer(b, 22, 7)
    b.fill(2, 1, 14, 8, 1, 15, "iron_block")                   # ingots waiting
    return b


def rubber_works():
    """Latex to sheet and crepe rubber: coagulating tanks, a mangle hall, a smokehouse."""
    b = B(19, 12, 15)
    yard(b, "gravel")
    hall(b, 2, 13, 2, 8, 5, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick", pier_step=6)
    gate(b, 6, 8, 8, 3, lintel="stone_bricks")
    for x in (2, 5, 8, 11):
        b.fill(x, 1, 11, x + 1, 1, 12, "white_concrete")       # coagulating tanks
    hall(b, 15, 18, 3, 7, 4, wall="bricks", pier="bricks", roof="flat", pier_step=4, window_y=(2,))   # smokehouse
    gate(b, 16, 16, 7, 2, lintel="bricks")
    stack(b, 17, 9, 1, 9)
    return b


def synthetic_rubber_plant():
    """Buna works: carbide furnaces (coal + lime) with their chimney, acetylene/butadiene towers, a polymer hall."""
    b = B(25, 20, 17)
    yard(b, "gravel")
    hall(b, 1, 9, 2, 9, 6, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick", pier_step=4)
    gate(b, 4, 6, 9, 3, lintel="stone_bricks")
    stack(b, 10, 2, 1, 18)
    for cx in (14, 17, 20):
        cyl(b, cx, 4, 1, 1, 12, "iron_block", cap="iron_bars")
    hall(b, 12, 23, 9, 15, 5, wall="light_gray_concrete", pier="iron_block", roof="flat", pier_step=6)
    gate(b, 16, 18, 15, 3, lintel="iron_block")
    pipe_x(b, 9, 20, 8, 7)
    b.fill(1, 1, 12, 5, 2, 15, "coal_block")
    b.fill(6, 1, 12, 9, 2, 15, "calcite")                      # limestone
    return b


# ---------------------------------------------------------------- power

def power_station():
    """Coal-fired power station: turbine hall, boiler house, two tall chimneys, coal yard, outdoor switchgear."""
    b = B(25, 26, 17)
    yard(b, "gravel")
    hall(b, 1, 13, 2, 10, 8, wall="bricks", pier="stone_bricks", roof="flat", pier_step=4)
    gate(b, 6, 8, 10, 4, lintel="stone_bricks")
    hall(b, 14, 21, 2, 10, 10, wall="bricks", pier="stone_bricks", roof="flat", pier_step=4)
    stack(b, 16, 4, 11, 24)
    stack(b, 19, 4, 11, 24)
    b.fill(15, 1, 12, 23, 3, 16, "coal_block")
    transformer(b, 2, 13)
    transformer(b, 8, 13)
    return b


def hydro_dam():
    """Run-of-river hydro plant: a concrete weir across the water with sluice gates, and the powerhouse on the bank.
    Placed with the weir (front) over the river; the weir is filled down to the river bed."""
    b = B(31, 12, 17)
    b.open_air = True
    b.open_foundation = True
    b.fill(0, 0, 0, 30, 0, 7, "smooth_stone")                  # bank apron
    hall(b, 2, 14, 1, 7, 8, wall="light_gray_concrete", pier="stone_bricks", roof="flat", pier_step=4,
         floor="smooth_stone")
    gate(b, 7, 9, 7, 3, lintel="stone_bricks")
    transformer(b, 18, 2)
    # weir across the river: z 8..16 at the front, with gate piers
    b.fill(0, 0, 11, 30, 0, 13, "light_gray_concrete")
    b.fill(0, 1, 11, 30, 2, 13, "light_gray_concrete")
    for x in range(0, 31, 6):
        b.fill(x, 3, 11, x, 6, 13, "light_gray_concrete")
        b.fill(x, 7, 11, x + 5 if x + 5 <= 30 else 30, 7, 13, "light_gray_concrete")
    for x in range(1, 31, 6):
        for dx in range(0, 5):
            if x + dx <= 30:
                b.set(x + dx, 3, 12, "iron_bars")              # sluice gates
    # penstocks from the weir to the powerhouse
    for x in (4, 10):
        b.fill(x, 0, 8, x, 0, 10, "gray_concrete")
        b.fill(x, 1, 8, x, 1, 10, "iron_block")
    return b


ALL = ["coal_mine", "oil_well", "bauxite_mine", "rubber_plantation", "coke_ovens", "steelworks", "oil_refinery",
       "synthetic_fuel_plant", "alumina_works", "aluminium_smelter", "rubber_works", "synthetic_rubber_plant",
       "power_station", "hydro_dam"]

"""1830s mines and works, one design each, from period references (Desktop/OCTOCRAFT MAIN/references/industry:
Cornish engine houses, Staffordshire bottle kilns, glass cones, Derbyshire cotton mills, Kent oasts, Chatham's
ropery, Faversham powder mills, the Saline Royale, Swansea copper works, Mexican haciendas de beneficio, Sicilian
calcaroni). Front = south (+Z). Sites with yards are open (leak check skipped); the buildings are closed.
"""
from structlib import (B, fence_x, lamp_post, door, gable_roof, gable_roof_z, hip_roof, slab, stairs, pane, ladder,
                       stand_lantern, hang_lantern, table, chair, full, clock, wall_banner, tree)
from bld_plantation import plot, track, cabin, thatch, mud_house, adobe, rail_fence, boiling_house, windmill_tower


# ---------------------------------------------------------------- parts

def house(b, x0, z0, w, d, H=4, wall="cobblestone", roof="spruce", gable=None, axis="x", floor="stone_bricks",
          door_x=None, door_wood="spruce", windows=2, glass="glass_pane", quoins=None, wide_door=False, storeys=1,
          hip=False):
    """A plain masonry or timber works building: walls, windows every `windows` blocks, a door (or a cart door),
    a gable roof (ridge along `axis`) or a hipped one. Storeys of 4 blocks with a ladder."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    H = 4 * storeys if storeys > 1 else H
    b.fill(x0, 0, z0, x1, 0, z1, floor)
    b.walls(x0, 1, z0, x1, H, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    if quoins:
        for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
            b.fill(x, 1, z, x, H, z, quoins)
    for s in range(storeys):
        y = 4 * s + 2 if storeys > 1 else 2
        if s:
            b.fill(x0 + 1, 4 * s, z0 + 1, x1 - 1, 4 * s, z1 - 1, "spruce_planks")
            b.set(x0 + 1, 4 * s, z0 + 1, "air")
        if windows:
            for x in range(x0 + 2, x1 - 1, windows):
                for zz in (z0, z1):
                    b.set(x, y, zz, glass, east=True, west=True, north=False, south=False, waterlogged=False)
                    if H - y >= 2 and storeys == 1:
                        b.set(x, y + 1, zz, glass, east=True, west=True, north=False, south=False, waterlogged=False)
            for z in range(z0 + 2, z1 - 1, windows):
                for xx in (x0, x1):
                    b.set(xx, y, z, glass, east=False, west=False, north=True, south=True, waterlogged=False)
    if storeys > 1:
        ladder(b, x0 + 1, 1, H - 1, z0 + 1, "south")
    for s in range(storeys):
        b.room(x0 + 1, 4 * s + 1 if storeys > 1 else 1, z0 + 1, x1 - 1, 4 * s + 3 if storeys > 1 else H, z1 - 1)
    dx = door_x if door_x is not None else x0 + w // 2
    if wide_door:
        b.air(dx - 1, 1, z1, dx + 1, 3, z1)
        b.fill(dx - 1, 4, z1, dx + 1, 4, z1, "stripped_spruce_log", axis="x") if H > 4 else None
        b.opening(dx - 1, 1, z1, dx + 1, 3, z1)
    else:
        door(b, dx, 1, z1, "south", wood=door_wood)
    g = gable or wall
    if hip:
        hip_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat=roof)
    elif axis == "x":
        gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat=roof, gable=g)
    else:
        gable_roof_z(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat=roof, gable=g)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    return x1, z1


def chimney(b, x, z, y0, y1, mat="bricks", big=False, cap="stone_brick_wall"):
    """A works chimney: 1x1 or 2x2, with a capping."""
    n = 2 if big else 1
    for y in range(y0, y1 + 1):
        for dx in range(n):
            for dz in range(n):
                b.set(x + dx, y, z + dz, mat)
    for dx in range(n):
        for dz in range(n):
            b.set(x + dx, y1 + 1, z + dz, cap)


def round_tower(b, cx, cz, r, y0, y1, mat, taper=0, hollow=True):
    """A round tower or kiln wall; `taper` shrinks the radius by 1 every `taper` blocks."""
    for y in range(y0, y1 + 1):
        rr = r - ((y - y0) // taper if taper else 0)
        if rr < 1:
            rr = 1
        for x in range(cx - rr, cx + rr + 1):
            for z in range(cz - rr, cz + rr + 1):
                d2 = (x - cx) ** 2 + (z - cz) ** 2
                if d2 <= rr * rr + rr * 0.6:
                    edge = d2 > (rr - 1) ** 2 + (rr - 1) * 0.6
                    b.set(x, y, z, mat if (edge or not hollow or rr <= 1) else "air")


def cone(b, cx, cz, r, y0, mat="bricks", neck=2, neck_h=3):
    """A glass cone or a kiln cone: a hollow cone stepping in until the neck, then a short open neck."""
    y = y0
    rr = r
    while rr > neck:
        round_tower(b, cx, cz, rr, y, y + 1, mat)
        y += 2
        rr -= 1
    round_tower(b, cx, cz, neck, y, y + neck_h - 1, mat)
    return y + neck_h


def bottle_kiln(b, cx, cz, y0=1, mat="bricks"):
    """A Staffordshire bottle kiln: a bulging hovel, stepping in to a neck."""
    round_tower(b, cx, cz, 3, y0, y0 + 3, mat)
    round_tower(b, cx, cz, 3, y0 + 4, y0 + 4, mat)
    round_tower(b, cx, cz, 2, y0 + 5, y0 + 6, mat)
    round_tower(b, cx, cz, 1, y0 + 7, y0 + 9, mat)
    b.set(cx, y0, cz + 3, "air")
    b.set(cx, y0 + 1, cz + 3, "air")
    b.opening(cx, y0, cz + 3, cx, y0 + 1, cz + 3)
    b.room(cx - 1, y0, cz - 1, cx + 1, y0 + 3, cz + 1)


def waterwheel(b, x, z0, y_axle, r=3, axis="z", leat=True):
    """An undershot/breast waterwheel turning in a stone wheel pit beside a wall, with a leat of water under it.
    The wheel lies in the YZ plane at column x (axis along X)."""
    for dz in range(-r, r + 1):
        for dy in range(-r, r + 1):
            d2 = dz * dz + dy * dy
            if r * r - r <= d2 <= r * r + r:
                y = y_axle + dy
                if y >= 1:
                    b.set(x, y, z0 + dz, "stripped_spruce_log", axis="x")
            elif d2 <= 1 and (dz == 0 or dy == 0):
                if y_axle + dy >= 1:
                    b.set(x, y_axle + dy, z0 + dz, "spruce_planks")
    for k in range(1, r):
        for (dz, dy) in ((k, 0), (-k, 0), (0, k), (0, -k)):
            if y_axle + dy >= 1:
                b.set(x, y_axle + dy, z0 + dz, "spruce_fence")
    if leat:
        for z in range(z0 - r - 1, z0 + r + 2):
            b.set(x, 0, z, "water")
            b.set(x - 1, 0, z, "stone_bricks")
            b.set(x + 1, 0, z, "stone_bricks")


def headframe(b, x, z, h=7, wood="spruce"):
    """A timber headframe (shear legs) over a shaft with a pulley wheel."""
    b.fill(x - 1, 0, z - 1, x + 1, 0, z + 1, "spruce_planks")
    b.set(x, 0, z, "iron_trapdoor", facing="north", half="top", open=False, powered=False, waterlogged=False)
    for (dx, dz) in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        b.fill(x + dx, 1, z + dz, x + dx, h - 1, z + dz, wood + "_fence")
    b.fill(x - 1, h, z - 1, x + 1, h, z + 1, wood + "_slab", type="bottom", waterlogged=False)
    b.set(x, h - 1, z, "chain", axis="y", waterlogged=False)
    for y in range(1, h - 1):
        b.set(x, y, z, "chain", axis="y", waterlogged=False)


def horse_whim(b, cx, cz, r=3):
    """A horse gin (whim): a drum on a post, the horse-walk ring of trodden earth around it."""
    for x in range(cx - r, cx + r + 1):
        for z in range(cz - r, cz + r + 1):
            d2 = (x - cx) ** 2 + (z - cz) ** 2
            if r * r - r <= d2 <= r * r + r:
                b.set(x, 0, z, "dirt_path")
    b.set(cx, 1, cz, "stripped_oak_log", axis="y")
    b.set(cx, 2, cz, "barrel", facing="up", open=False)
    b.set(cx, 3, cz, "stripped_oak_log", axis="y")
    b.fill(cx - r + 1, 3, cz, cx - 1, 3, cz, "oak_fence")


def engine_house(b, x0, z0, wall="cobblestone", quoin="stone_bricks"):
    """A Cornish engine house: a tall narrow stone house for the beam engine, the bob wall facing the shaft with
    the beam sticking out, the round-topped chimney on one corner."""
    w, d, H = 5, 7, 10
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "stone_bricks")
    b.walls(x0, 1, z0, x1, H, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
        b.fill(x, 1, z, x, H, z, quoin)
    for y in (3, 7):
        b.set(x0 + 2, y, z0, "air")
        b.set(x0 + 2, y + 1, z0, "air")
        b.set(x0 + 2, y, z0, "glass_pane", east=True, west=True, north=False, south=False, waterlogged=False)
        b.set(x0 + 2, y + 1, z0, "glass_pane", east=True, west=True, north=False, south=False, waterlogged=False)
    b.fill(x0 + 1, 1, z1, x0 + 3, 3, z1, "air")
    b.opening(x0 + 1, 1, z1, x0 + 3, 3, z1)
    b.set(x0 + 2, H - 1, z1 + 1, "stripped_spruce_log", axis="z")       # the bob (beam) out over the shaft
    b.set(x0 + 2, H - 1, z1 + 2, "stripped_spruce_log", axis="z")
    b.set(x0 + 2, H - 1, z1, "stripped_spruce_log", axis="z")
    for y in range(1, H - 1):
        b.set(x0 + 2, y, z1 + 2, "chain", axis="y", waterlogged=False)
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat="deepslate_tile", gable=wall)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    round_tower(b, x1 + 1, z0, 1, 1, H + 6, "cobblestone", hollow=False)
    for y in range(H + 3, H + 7):
        b.set(x1 + 1, y, z0, "bricks")
    return x0 + 2, z1 + 2


def heap(b, x0, z0, w, d, mat, h=2):
    """A spoil or ore heap: a low stepped mound."""
    for y in range(1, h + 1):
        k = y - 1
        for x in range(x0 + k, x0 + w - k):
            for z in range(z0 + k, z0 + d - k):
                b.set(x, y, z, mat)


def yard_wall(b, x0, z0, x1, z1, mat="cobblestone_wall", gate_x=None, h=1):
    for x in range(x0, x1 + 1):
        for z in (z0, z1):
            for y in range(1, h + 1):
                b.set(x, y, z, mat)
    for z in range(z0, z1 + 1):
        for x in (x0, x1):
            for y in range(1, h + 1):
                b.set(x, y, z, mat)
    if gate_x is not None:
        for y in range(1, h + 1):
            b.set(gate_x, y, z1, "air")
            b.set(gate_x + 1, y, z1, "air")
        b.opening(gate_x, 1, z1, gate_x + 1, h, z1)


def wagon(b, x, z):
    """An ore wagon on rails (a box of planks on a short length of track)."""
    b.set(x, 0, z, "gravel")
    b.set(x + 1, 0, z, "gravel")
    b.set(x, 1, z, "rail", shape="east_west", waterlogged=False)
    b.set(x + 1, 1, z, "rail", shape="east_west", waterlogged=False)


# ---------------------------------------------------------------- mines and diggings

def coal_mine():
    """A colliery (the Northumberland and Durham coalfield, the Ruhr, the Borinage, Pennsylvania): a timber
    headframe over the shaft, the brick winding-engine house with its chimney, the screens and coal heaps, the
    pit-head waggonway."""
    b = plot(28, 24, ground="coarse_dirt", h=18)
    headframe(b, 8, 8, h=9)
    x1, _ = house(b, 12, 4, 8, 6, H=6, wall="bricks", roof="deepslate_tile", door_wood="spruce")
    chimney(b, 20, 5, 1, 14, big=True)
    heap(b, 2, 14, 8, 6, "coal_block", h=2)
    heap(b, 14, 15, 10, 6, "blackstone", h=3)
    for x in range(0, 28):
        b.set(x, 0, 12, "gravel")
        b.set(x, 1, 12, "rail", shape="east_west", waterlogged=False)
    return b


def iron_mine():
    """Ironstone and haematite workings (Cumberland, the Siegerland, Sweden's Bergslagen, Elba): open drifts in the
    hill with timbered adit mouths, the calcining kiln that roasts the ore, ore heaps and carts."""
    b = plot(28, 24, ground="coarse_dirt", h=14)
    for x in range(0, 28):
        for z in range(0, 9):
            hh = 6 - z // 2
            for y in range(1, hh + 1):
                b.set(x, y, z, "stone" if y < hh else "grass_block")
    for ax in (6, 18):                                        # adits
        b.air(ax, 1, 5, ax + 2, 3, 8)
        b.opening(ax, 1, 8, ax + 2, 3, 8)
        b.room(ax, 1, 5, ax + 2, 3, 7)
        b.fill(ax, 4, 8, ax + 2, 4, 8, "stripped_oak_log", axis="x")
        for x in (ax - 1, ax + 3):
            b.fill(x, 1, 8, x, 3, 8, "stripped_oak_log", axis="y")
        for z in range(9, 13):
            b.set(ax + 1, 0, z, "gravel")
            b.set(ax + 1, 1, z, "rail", shape="north_south", waterlogged=False)
    round_tower(b, 13, 16, 2, 1, 5, "cobblestone", hollow=True)       # calcining kiln
    b.set(13, 1, 18, "air")
    b.opening(13, 1, 18, 13, 1, 18)
    heap(b, 19, 15, 7, 6, "raw_iron_block", h=2)
    heap(b, 2, 15, 7, 6, "gravel", h=2)
    return b


def copper_mine():
    """A copper mine (Cornwall's Gwennap, Anglesey's Parys Mountain, Chile's Copiapó): the Cornish engine house
    pumping the shaft, the count house, the dressing floors with heaps of picked ore."""
    b = plot(28, 24, ground="coarse_dirt", h=18)
    sx, sz = engine_house(b, 3, 2)
    house(b, 14, 3, 9, 6, wall="cobblestone", roof="deepslate_tile", quoins="stone_bricks")     # count house
    heap(b, 14, 14, 10, 7, "raw_copper_block", h=2)
    heap(b, 2, 15, 8, 6, "tuff", h=2)
    return b


def tin_mine():
    """A Cornish tin mine (Camborne, St Just) or a Malay tin field: engine house on the lode, stamps thundering in
    their shed, buddles where the crushed tin is washed out."""
    b = plot(28, 24, ground="coarse_dirt", h=18)
    engine_house(b, 3, 2, wall="cobblestone")
    house(b, 14, 3, 10, 6, wall="spruce_planks", roof="spruce", wide_door=True)       # stamps
    for x in range(16, 23, 2):
        b.fill(x, 1, 5, x, 3, 5, "stripped_spruce_log", axis="y")
    for (cx, cz) in ((16, 16), (22, 16)):                     # round buddles
        round_tower(b, cx, cz, 2, 0, 0, "stone_bricks", hollow=True)
        b.set(cx, 0, cz, "stone_bricks")
        for x in range(cx - 1, cx + 2):
            for z in range(cz - 1, cz + 2):
                if (x, z) != (cx, cz):
                    b.set(x, 0, z, "water")
    heap(b, 2, 15, 8, 6, "tuff", h=2)
    return b


def lead_mine():
    """Lead (the North Pennines, Linares, Galena): adits in the fellside, the smelt mill with its ore hearths and
    the long flue climbing the hill to a chimney, bouse teams and the washing floor."""
    b = plot(30, 24, ground="grass_block", h=18)
    for x in range(0, 30):
        for z in range(0, 8):
            hh = 8 - z
            for y in range(1, hh + 1):
                b.set(x, y, z, "stone" if y < hh else "grass_block")
    house(b, 4, 12, 10, 6, wall="cobblestone", roof="deepslate_tile", wide_door=True)
    for z in range(3, 12):                                    # the flue up the hill
        y = 9 - z
        b.set(9, max(1, y + 1), z, "cobblestone")
        b.set(9, max(1, y + 2), z, "cobblestone_slab", type="bottom", waterlogged=False)
    chimney(b, 9, 1, 8, 13, mat="cobblestone")
    b.air(20, 1, 5, 22, 3, 7)
    b.opening(20, 1, 7, 22, 3, 7)
    b.room(20, 1, 5, 22, 3, 6)
    b.fill(20, 4, 7, 22, 4, 7, "stripped_oak_log", axis="x")
    for x in (19, 23):
        b.fill(x, 1, 7, x, 3, 7, "stripped_oak_log", axis="y")
    heap(b, 18, 14, 9, 6, "gray_concrete_powder", h=2)
    return b


def gold_mine():
    """Gold (Minas Gerais, the Urals, Dahlonega): a stamp mill crushing quartz beside the stream, sluices and
    long toms for washing the gravel, the shaft with its whim."""
    b = plot(30, 26, h=16)
    for x in range(30):
        for z in (20, 21, 22):
            b.set(x, 0, z, "water")
    for z in range(13, 20):                                   # sluice boxes down to the stream
        b.set(8, 1, z, "spruce_slab", type="bottom", waterlogged=False)
        b.set(14, 1, z, "spruce_slab", type="bottom", waterlogged=False)
    house(b, 3, 3, 9, 7, H=5, wall="spruce_planks", roof="spruce", wide_door=True)
    for x in range(5, 10, 2):
        b.fill(x, 1, 5, x, 4, 5, "stripped_spruce_log", axis="y")
    horse_whim(b, 21, 7, r=3)
    headframe(b, 26, 7, h=6)
    heap(b, 18, 13, 8, 5, "gravel", h=2)
    return b


def silver_mine():
    """A Mexican or Andean silver mine (Zacatecas, Guanajuato, Potosí): the malacate (horse whim) over the shaft,
    and the walled hacienda de beneficio with its patio where ore, mercury and salt are trodden by mules."""
    b = plot(32, 28, ground="coarse_dirt", h=16)
    yard_wall(b, 1, 1, 30, 26, mat="mud_bricks", gate_x=15, h=3)
    for x in range(3, 20):                                    # the patio
        for z in range(12, 24):
            b.set(x, 0, z, "smooth_stone")
            if (x + z) % 4 == 0:
                b.set(x, 1, z, "gray_carpet")
    adobe(b, 3, 3, w=13, d=6, wall="white_terracotta")       # the casa and offices
    horse_whim(b, 25, 8, r=4)
    headframe(b, 25, 17, h=6)
    heap(b, 21, 20, 7, 4, "raw_iron_block", h=1)
    return b


def zinc_mine():
    """Calamine pits (Upper Silesia, Vieille-Montagne at Moresnet): shallow open pits, windlasses, washing troughs,
    and the drying sheds."""
    b = plot(28, 24, h=12)
    for (x0, z0) in ((3, 12), (14, 12)):
        for x in range(x0, x0 + 8):
            for z in range(z0, z0 + 7):
                b.set(x, 0, z, "gravel")
        b.fill(x0 + 3, 1, z0 + 3, x0 + 3, 2, z0 + 3, "spruce_fence")
        b.fill(x0 + 5, 1, z0 + 3, x0 + 5, 2, z0 + 3, "spruce_fence")
        b.fill(x0 + 3, 3, z0 + 3, x0 + 5, 3, z0 + 3, "stripped_spruce_log", axis="x")
    house(b, 4, 2, 10, 5, wall="spruce_planks", roof="spruce", windows=0, wide_door=True)
    heap(b, 18, 2, 7, 6, "tuff", h=2)
    return b


def sulphur_works():
    """Sicilian sulphur (Caltanissetta, Agrigento): the calcaroni: round open kilns of stacked ore burned so the
    sulphur melts and runs out at the foot, cast in moulds into yellow loaves; the miners' track up from the pit."""
    b = plot(28, 24, ground="coarse_dirt", h=12)
    for (cx, cz) in ((7, 8), (19, 8)):
        round_tower(b, cx, cz, 4, 1, 2, "cobblestone", hollow=True)
        for x in range(cx - 3, cx + 4):
            for z in range(cz - 3, cz + 4):
                if (x - cx) ** 2 + (z - cz) ** 2 <= 9:
                    b.set(x, 1, z, "tuff")
                    if (x - cx) ** 2 + (z - cz) ** 2 <= 5:
                        b.set(x, 2, z, "yellow_concrete_powder")
        b.set(cx, 1, cz + 4, "air")
        b.opening(cx, 1, cz + 4, cx, 1, cz + 4)
    for x in range(4, 24):
        for z in (17, 18):
            if x % 2:
                b.set(x, 1, z, "yellow_concrete")
    return b


def saltpetre_works():
    """A saltpetre (nitre) works (Bihar's nuniyas, French and Prussian nitre beds): leaching tubs of earth under a
    thatched roof, the liquor run off into channels and boiled in pans, the crystals drying."""
    b = plot(28, 24, h=12)
    sx, sz = 2, 2
    for x in range(sx, sx + 14, 3):                           # leaching tubs
        b.set(x, 1, sz + 2, "composter", level=7)
        b.set(x + 1, 1, sz + 2, "composter", level=7)
    for x in (sx - 1, sx + 14):
        for z in (sz, sz + 5):
            b.fill(x, 1, z, x, 2, z, "bamboo_fence")
    thatch(b, sx - 2, sx + 15, sz - 1, sz + 6, 3)
    for x in range(sx, sx + 14):
        b.set(x, 0, sz + 4, "water")
    boiling_house(b, 4, 13, w=10, d=6, chimney_h=8)
    for x in range(18, 26):
        for z in range(14, 20):
            b.set(x, 0, z, "smooth_stone")
            if (x + z) % 2:
                b.set(x, 1, z, "white_carpet")
    return b


def salt_works():
    """Salt (Cheshire's wych-houses, Lorraine, the Biscay salt marshes, Zigong's brine wells): brine pans boiled
    over furnaces in a long low house under steam vents, evaporation pans outside, the salt in heaps and sacks."""
    b = plot(30, 26, h=14)
    for (x0, z0) in ((2, 14), (9, 14), (16, 14), (23, 14), (2, 20), (9, 20), (16, 20), (23, 20)):
        for x in range(x0, x0 + 6):
            for z in range(z0, z0 + 5):
                edge = x in (x0, x0 + 5) or z in (z0, z0 + 4)
                b.set(x, 0, z, "mud" if edge else ("water" if (x + z) % 3 else "white_concrete_powder"))
    x1, z1 = house(b, 3, 2, 16, 7, H=4, wall="bricks", roof="spruce", windows=4)
    for x in range(5, 18, 3):                                 # the pans
        b.set(x, 1, 4, "cauldron")
    for x in range(6, 17, 5):                                 # steam vents on the ridge
        b.set(x, 9, 5, "spruce_slab", type="bottom", waterlogged=False)
    chimney(b, 20, 4, 1, 10)
    heap(b, 22, 3, 6, 5, "white_concrete_powder", h=2)
    return b


def clay_pit():
    """China clay (St Austell, Jingdezhen's Gaoling, Limoges): a white open pit worked in benches, the settling
    tanks where the clay slurry thickens, the long drying shed (the 'dry') with its fire."""
    b = plot(30, 26, h=12)
    for x in range(2, 16):
        for z in range(12, 24):
            depth = min(x - 2, 15 - x, z - 12, 23 - z, 2)
            b.set(x, 0, z, "white_concrete_powder" if depth < 2 else "calcite")
    for (x0, z0) in ((18, 13), (24, 13)):
        b.fill(x0, 0, z0, x0 + 4, 0, z0 + 4, "stone_bricks")
        b.fill(x0 + 1, 0, z0 + 1, x0 + 3, 0, z0 + 3, "water")
    house(b, 3, 2, 18, 6, H=3, wall="cobblestone", roof="deepslate_tile", windows=0)
    chimney(b, 22, 3, 1, 9)
    return b


def guano_shed():
    return None


# ---------------------------------------------------------------- food works

def bakery():
    """A bakehouse: a brick house with the domed bread oven built out at the back and a flue."""
    b = plot(16, 14, ground="stone_bricks", h=12)
    house(b, 2, 3, 11, 7, wall="bricks", roof="deepslate_tile", quoins="stone_bricks")
    for x in (4, 5, 6):
        b.set(x, 1, 2, "bricks")
        b.set(x, 2, 2, "brick_slab", type="bottom", waterlogged=False)
    b.set(5, 1, 4, "furnace", facing="south", lit=False)
    b.set(7, 1, 4, "smoker", facing="south", lit=False)
    chimney(b, 9, 3, 6, 11)
    table(b, 8, 1, 7)
    return b


def cookhouse():
    """A town cookhouse / eating house: a two-storey house with a big kitchen hearth, a sign and a bench outside."""
    b = plot(16, 14, ground="stone_bricks", h=14)
    house(b, 2, 2, 11, 8, wall="stone_bricks", roof="deepslate_tile", storeys=2, quoins="polished_andesite")
    b.set(4, 1, 3, "smoker", facing="south", lit=False)
    b.set(5, 1, 3, "furnace", facing="south", lit=False)
    b.set(6, 1, 3, "cauldron")
    chimney(b, 5, 2, 9, 13)
    table(b, 8, 1, 6)
    chair(b, 9, 1, 6, "east")
    b.set(4, 3, 10, "oak_wall_sign", facing="south", waterlogged=False)
    from structlib import bench
    bench(b, 9, 10, 1, 11, "north")
    return b


def dairy():
    """A dairy farm: the cow byre and the cool stone dairy with its cheese room, north-facing slatted windows."""
    b = plot(28, 22, h=12)
    rail_fence(b, 1, 14, 1, 18, post="oak_fence", gap=6)
    b.set(6, 1, 8, "water_cauldron", level=3)
    house(b, 17, 2, 9, 7, wall="cobblestone", roof="deepslate_tile", wide_door=True)
    house(b, 17, 12, 8, 6, wall="white_terracotta", roof="deepslate_tile", glass="iron_bars")
    for x in range(18, 24):
        b.set(x, 1, 13, "yellow_terracotta") if x % 2 else b.set(x, 1, 13, "barrel", facing="up", open=False)
    return b


def smokehouse():
    """A smokehouse and fish cellar: a squat log smokehouse with smoke seeping from its eaves, drying racks for
    fish and a salting shed."""
    b = plot(22, 18, h=12)
    house(b, 2, 2, 6, 6, H=4, wall="spruce_log", roof="spruce", windows=0)
    b.set(4, 1, 4, "campfire", lit=False, signal_fire=False, facing="south", waterlogged=False)
    for x in range(10, 20, 3):
        b.fill(x, 1, 4, x, 3, 4, "spruce_fence")
        b.fill(x, 1, 8, x, 3, 8, "spruce_fence")
    for x in range(10, 20):
        b.set(x, 3, 4, "spruce_fence")
        b.set(x, 3, 8, "spruce_fence")
    house(b, 10, 11, 9, 5, wall="spruce_planks", roof="spruce", windows=0)
    for x in range(11, 18, 2):
        b.set(x, 1, 12, "barrel", facing="up", open=False)
    return b


def fishery():
    """A fishing station: a stone quay, net lofts, a fish house with a salting floor, boats drawn up."""
    b = plot(26, 22, h=16)
    for x in range(26):
        for z in range(14, 22):
            b.set(x, 0, z, "water")
    b.fill(8, 0, 14, 17, 0, 18, "stone_bricks")
    house(b, 3, 3, 10, 7, wall="cobblestone", roof="deepslate_tile", storeys=2, windows=3)
    house(b, 16, 4, 7, 6, wall="spruce_planks", roof="spruce", wide_door=True)
    for x in range(10, 16):
        b.set(x, 1, 16, "oak_slab", type="bottom", waterlogged=False)
    b.set(9, 1, 16, "oak_stairs", facing="east", half="bottom", shape="straight", waterlogged=False)
    b.set(16, 1, 16, "oak_stairs", facing="west", half="bottom", shape="straight", waterlogged=False)
    for (x, z) in ((5, 12), (7, 12)):
        b.fill(x, 1, z, x, 2, z, "spruce_fence")
    b.set(6, 2, 12, "cobweb")
    return b


# ---------------------------------------------------------------- processing works

def brewery():
    """A tower brewery and maltings (Burton, London, Munich, Pilsen): the malt kiln with its pyramid roof and
    cowl, the brewhouse, casks in the yard."""
    b = plot(24, 20, ground="cobblestone", h=18)
    house(b, 2, 3, 10, 8, wall="bricks", roof="deepslate_tile", storeys=2, quoins="stone_bricks")
    kx, kz = 14, 4
    b.fill(kx, 0, kz, kx + 5, 0, kz + 5, "bricks")
    b.walls(kx, 1, kz, kx + 5, 7, kz + 5, "bricks")
    b.air(kx + 1, 1, kz + 1, kx + 4, 7, kz + 4)
    b.room(kx + 1, 1, kz + 1, kx + 4, 7, kz + 4)
    door(b, kx + 2, 1, kz + 5, "south", wood="spruce")
    from structlib import pyramid
    pyramid(b, kx, kx + 5, kz, kz + 5, 8, "deepslate_tile", tip=None)
    b.attic(kx + 1, kx + 4, kz + 1, kz + 4, 8)
    b.set(kx + 2, 11, kz + 2, "white_concrete")
    b.set(kx + 3, 11, kz + 3, "white_concrete")
    b.set(kx + 2, 11, kz + 3, "white_concrete")
    b.set(kx + 3, 11, kz + 2, "white_concrete")
    for x in range(3, 11, 2):
        b.set(x, 1, 4, "cauldron")
    for x in range(2, 20, 2):
        b.set(x, 1, 16, "barrel", facing="east", open=False)
    return b


def distillery():
    """A distillery (the Highlands' Glenlivet, Dublin, Plymouth gin, a Russian vodka works): the still house with
    copper pot stills, the malt floor, the bonded warehouse, the chimney."""
    b = plot(24, 20, ground="cobblestone", h=16)
    house(b, 2, 3, 9, 7, wall="white_terracotta", roof="deepslate_tile")
    for (x, z) in ((4, 5), (7, 5)):
        b.set(x, 1, z, "copper_block")
        b.set(x, 2, z, "cut_copper_slab", type="bottom", waterlogged=False)
        b.set(x, 3, z, "lightning_rod", facing="up", powered=False, waterlogged=False)
    chimney(b, 11, 4, 1, 12)
    house(b, 14, 3, 8, 12, wall="stone_bricks", roof="deepslate_tile", axis="z", windows=3)
    for z in range(4, 14, 2):
        b.set(15, 1, z, "barrel", facing="east", open=False)
        b.set(20, 1, z, "barrel", facing="west", open=False)
    return b


def ropewalk():
    """A ropewalk (Chatham, Portsmouth, Rochefort, Boston's Charlestown): a very long, narrow, low shed where the
    yarn is laid out and twisted along its length, with the hatchelling house at one end."""
    b = plot(44, 12, ground="cobblestone", h=10)
    house(b, 1, 3, 42, 5, H=3, wall="bricks", roof="deepslate_tile", windows=4)
    for x in range(3, 41, 4):
        b.fill(x, 1, 5, x, 2, 5, "spruce_fence")
    for x in range(3, 41):
        b.set(x, 2, 5, "spruce_fence") if (x - 3) % 4 else None
    b.set(3, 1, 5, "grindstone", face="floor", facing="east")
    return b


def textile_mill():
    """A cotton or woollen mill (Masson and Cromford, Lowell, Ghent, Mulhouse): a long multi-storey brick mill with
    rows of small windows, a waterwheel in its wheel house fed by the leat, a stair tower and a bell."""
    b = plot(30, 22, h=24)
    house(b, 3, 3, 20, 8, wall="bricks", roof="deepslate_tile", storeys=4, windows=2, quoins="stone_bricks")
    for z in range(0, 22):                                    # the leat along the east side
        b.set(26, 0, z, "water")
        b.set(27, 0, z, "stone_bricks")
        b.set(25, 0, z, "stone_bricks")
    waterwheel(b, 24, 7, 4, r=3, leat=False)
    b.fill(24, 0, 3, 24, 0, 11, "water")
    for x in range(4, 23, 3):
        for y in (1, 2):
            b.set(x, y, 6, "loom", facing="south") if y == 1 else None
    # the stair tower on the front, rising above the eaves under a slate pyramid with a bell louvre
    tx0, tx1, tz1 = 11, 14, 13
    for y in range(1, 21):
        for x in range(tx0, tx1 + 1):
            for z in range(11, tz1 + 1):
                edge = x in (tx0, tx1) or z == tz1
                b.set(x, y, z, ("stone_bricks" if (x in (tx0, tx1) and z == tz1) or y in (1, 20) else "bricks")
                      if edge or y == 20 else "air")
    b.air(13, 1, 10, 13, 2, 10)                                # through to the mill's own door
    door(b, 13, 1, 10, "south", wood="spruce")
    for y in (5, 9, 13):
        for x in (12, 13):
            b.set(x, y, tz1, "glass_pane", east=True, west=True, north=False, south=False, waterlogged=False)
            b.set(x, y + 1, tz1, "glass_pane", east=True, west=True, north=False, south=False, waterlogged=False)
    for x in (12, 13):
        b.set(x, 18, tz1, "iron_bars")
    for z in (11, 12):
        b.set(tx0, 18, z, "iron_bars"), b.set(tx1, 18, z, "iron_bars")
    b.air(12, 1, 13, 12, 2, 13)
    door(b, 12, 1, 13, "south", wood="dark_oak")
    b.room(12, 1, 11, 13, 19, 12)
    hip_roof(b, tx0 - 1, tx1 + 1, 10, tz1 + 1, 21, mat="deepslate_tile", fill="deepslate_tiles")
    # the engine house and its tall chimney (steam supplements the wheel from the 1840s)
    house(b, 1, 14, 6, 5, H=4, wall="bricks", roof="deepslate_tile", windows=2, quoins="stone_bricks")
    chimney(b, 8, 17, 1, 21, big=True)
    return b


def sugar_mill():
    """A sugar mill and rum distillery (Jamaica, Barbados, Cuba's Matanzas): the tower windmill or cattle mill
    crushing cane, the boiling house with its train of coppers, the curing house, the still house."""
    b = plot(28, 20, h=18)
    windmill_tower(b, 5, 7, r=2, h=8)
    boiling_house(b, 11, 3, w=11, d=6)
    house(b, 11, 12, 11, 6, wall="smooth_sandstone", roof="spruce", windows=3)
    for x in range(12, 21, 2):
        b.set(x, 1, 13, "barrel", facing="up", open=False)
    return b


def powder_mill():
    """A gunpowder works (Faversham, Waltham Abbey, the Brandywine): small mill houses set far apart behind earth
    traverses so one explosion does not set off the next, each with light walls and a heavy back, a waterwheel
    driving the incorporating stones, the magazine."""
    b = plot(34, 24, h=12)
    for z in range(0, 24):
        b.set(1, 0, z, "water")
    for i, x0 in enumerate((4, 15, 26)):
        house(b, x0, 4, 5, 5, H=3, wall="spruce_planks", roof="spruce", windows=0)
        b.fill(x0, 1, 4, x0 + 4, 3, 4, "cobblestone")          # the heavy back wall
        b.set(x0 + 2, 1, 6, "grindstone", face="floor", facing="north")
        for x in range(x0 - 1, x0 + 6):                       # earth traverse in front
            b.set(x, 1, 13, "coarse_dirt")
            b.set(x, 2, 13, "grass_block")
    house(b, 12, 16, 9, 5, H=3, wall="bricks", roof="deepslate_tile", windows=0)   # magazine
    for x in range(10, 23):
        b.set(x, 1, 22, "coarse_dirt")
    return b


def smelter():
    """A smelting works (Swansea's copper works, Freiberg, the Harz): reverberatory furnaces in a long shed, each
    with its own tall chimney, slag tipped in heaps, the ore yard."""
    b = plot(30, 22, ground="coarse_dirt", h=18)
    house(b, 2, 3, 20, 7, H=5, wall="bricks", roof="deepslate_tile", windows=4, wide_door=True)
    for x in range(4, 21, 4):
        b.fill(x, 1, 4, x + 1, 2, 5, "bricks")
        b.set(x, 1, 6, "blast_furnace", facing="south", lit=False)
        chimney(b, x, 2, 1, 14)
    heap(b, 3, 14, 10, 6, "blackstone", h=2)
    heap(b, 16, 14, 10, 6, "raw_copper_block", h=1)
    return b


def mint():
    """A mint (the Royal Mint on Tower Hill, the Paris Monnaie, Philadelphia): a classical stone front with a
    pediment and columns, the coining presses behind, a strong room."""
    b = plot(24, 20, ground="smooth_stone", h=16)
    house(b, 2, 3, 19, 9, wall="smooth_sandstone", roof="deepslate_tile", storeys=2, windows=2, hip=True,
          quoins="smooth_quartz")
    for x in range(4, 20, 3):
        b.fill(x, 1, 13, x, 7, 13, "quartz_pillar", axis="y")
    b.fill(3, 8, 12, 20, 8, 14, "smooth_quartz")
    b.fill(3, 0, 12, 20, 0, 14, "smooth_quartz")
    for x in range(3, 21):
        stairs(b, x, 0, 15, "smooth_quartz", "north")
    b.set(7, 1, 5, "anvil", facing="east")
    b.set(14, 1, 5, "anvil", facing="east")
    return b


def armoury():
    """A small-arms manufactory (Springfield and Harpers Ferry, Enfield Lock, Liège, Tula, Saint-Étienne): forges,
    the barrel-boring mill on the water, the lock and stock shops, and the proof house."""
    b = plot(28, 22, h=14)
    house(b, 2, 3, 16, 8, wall="bricks", roof="deepslate_tile", storeys=2, quoins="stone_bricks")
    for x in range(4, 17, 4):
        b.set(x, 1, 4, "smithing_table")
        b.set(x + 1, 1, 4, "anvil", facing="east")
    chimney(b, 8, 2, 1, 12)
    for z in range(0, 22):
        b.set(24, 0, z, "water")
    waterwheel(b, 22, 7, 4, r=3, leat=False)
    house(b, 4, 14, 7, 5, H=3, wall="stone_bricks", roof="deepslate_tile", windows=0)    # proof house
    return b


def cannon_foundry():
    """A cannon foundry (Woolwich's Royal Brass Foundry, Carron, Liège, the Arsenal of Seville): the casting house
    with its air furnaces and tall stacks, the casting pit, the horizontal boring mill, guns laid out in the yard."""
    b = plot(30, 24, ground="coarse_dirt", h=20)
    house(b, 2, 3, 18, 9, H=7, wall="bricks", roof="deepslate_tile", windows=4, wide_door=True, quoins="stone_bricks")
    for x in (5, 13):
        b.fill(x, 1, 4, x + 2, 3, 5, "bricks")
        b.set(x + 1, 1, 6, "blast_furnace", facing="south", lit=False)
        chimney(b, x, 2, 1, 17, big=True)
    b.set(10, 0, 8, "magma_block")
    house(b, 22, 4, 6, 9, H=4, wall="stone_bricks", roof="deepslate_tile", axis="z")       # boring mill
    for x in range(3, 26, 4):                                 # finished guns in the yard
        b.set(x, 1, 17, "anvil", facing="east")
    return b


def engine_works():
    """An engine and rail works (Boulton & Watt's Soho Foundry, Stephenson's Forth Street Works in Newcastle,
    Cockerill at Seraing): erecting shop with a gantry, boiler shop, a rolling mill for rails, the tall chimney."""
    b = plot(32, 24, ground="cobblestone", h=20)
    house(b, 2, 3, 20, 10, H=7, wall="bricks", roof="deepslate_tile", windows=3, wide_door=True, quoins="stone_bricks")
    chimney(b, 24, 4, 1, 17, big=True)
    for x in range(4, 21, 4):
        b.set(x, 1, 5, "blast_furnace", facing="south", lit=False) if x < 10 else b.set(x, 1, 5, "anvil", facing="east")
    b.fill(3, 6, 8, 20, 6, 8, "iron_bars")
    for x in range(0, 32):
        b.set(x, 0, 19, "gravel")
        b.set(x, 1, 19, "rail", shape="east_west", waterlogged=False)
    return b


def pottery_works():
    """A pottery (the Potteries round Stoke, Sèvres, Meissen, Jingdezhen): bottle kilns, the throwing and
    decorating shops round the yard, saggars stacked."""
    b = plot(28, 24, ground="cobblestone", h=16)
    house(b, 2, 2, 22, 6, wall="bricks", roof="deepslate_tile", storeys=2, windows=2)
    bottle_kiln(b, 7, 15)
    bottle_kiln(b, 17, 15)
    for x in (23, 24, 25):
        for z in (12, 14):
            b.set(x, 1, z, "terracotta")
            b.set(x, 2, z, "terracotta") if x != 24 else None
    return b


def glasshouse():
    """A glasshouse: the great brick cone over the furnace (Catcliffe, Alloa, Bristol), the glass-blowers working
    round the furnace inside, the annealing house beside it."""
    b = plot(26, 24, ground="cobblestone", h=20)
    cx, cz = 10, 11
    top = cone(b, cx, cz, 7, 1, mat="bricks", neck=2, neck_h=3)
    b.room(cx - 3, 1, cz - 3, cx + 3, 4, cz + 3)
    for dz in (7,):
        b.air(cx - 1, 1, cz + dz, cx + 1, 3, cz + dz)
        b.opening(cx - 1, 1, cz + dz, cx + 1, 3, cz + dz)
    b.fill(cx - 1, 1, cz - 1, cx + 1, 2, cz + 1, "bricks")
    house(b, 19, 4, 6, 12, H=3, wall="bricks", roof="deepslate_tile", axis="z", windows=3)
    return b


def paper_mill():
    """A paper mill on a stream (the Kentish mills, Annonay, Fabriano): the mill with its waterwheel turning the
    beating engine, the vat house, the drying loft with louvred shutters."""
    b = plot(28, 22, h=16)
    for z in range(0, 22):
        b.set(22, 0, z, "water")
        b.set(23, 0, z, "water")
    house(b, 3, 4, 16, 7, wall="white_terracotta", roof="deepslate_tile", storeys=2, quoins="stripped_dark_oak_log")
    for x in range(4, 18, 2):                                 # louvres on the drying loft
        b.set(x, 6, 10, "spruce_trapdoor", facing="south", half="bottom", open=True, powered=False, waterlogged=False)
    waterwheel(b, 20, 7, 4, r=3, leat=False)
    for x in (5, 8):
        b.set(x, 1, 5, "cauldron")
    return b


def soap_works():
    """A soap boilery (Marseille, Liverpool's Muspratt, Savona): the boiling pans in a brick house, the tall
    chimney, the frames where the soap sets in slabs."""
    b = plot(24, 20, ground="cobblestone", h=16)
    house(b, 2, 3, 13, 8, H=5, wall="bricks", roof="deepslate_tile", windows=3)
    for x in range(4, 14, 3):
        b.set(x, 1, 5, "cauldron")
    chimney(b, 16, 4, 1, 13, big=True)
    for x in range(3, 15, 2):
        b.set(x, 1, 15, "smooth_sandstone_slab", type="bottom", waterlogged=False)
    return b


def cigar_factory():
    """A cigar factory (Havana's Partagás and H. Upmann, Seville's Real Fábrica de Tabacos, Bremen): a big
    many-windowed building where the rollers sit at long tables, a lector's chair, tobacco bales in the courtyard."""
    b = plot(26, 20, ground="smooth_stone", h=17)
    house(b, 2, 2, 20, 10, wall="yellow_terracotta", roof="granite", storeys=2, windows=2, quoins="smooth_quartz")
    for x in range(4, 20, 2):
        table(b, x, 1, 6, wood="dark_oak")
    for x in range(4, 20, 4):
        b.set(x, 1, 15, "brown_wool")
        b.set(x + 1, 1, 15, "brown_wool")
    return b


def chocolate_maker():
    """A chocolate house and works (Turin, Bayonne, Fry's of Bristol, van Houten in Amsterdam): a townhouse with the
    roasting oven and the grinding mill on the ground floor, the shop at the front."""
    b = plot(18, 14, ground="stone_bricks", h=14)
    house(b, 2, 2, 12, 8, wall="pink_terracotta", roof="deepslate_tile", storeys=2, quoins="smooth_quartz")
    b.set(4, 1, 3, "smoker", facing="south", lit=False)
    b.set(6, 1, 3, "grindstone", face="floor", facing="north")
    chimney(b, 4, 2, 9, 12)
    for x in (9, 10, 11):
        b.set(x, 1, 3, "barrel", facing="up", open=False)
    return b


def dye_works():
    """A dye works (Glasgow's Turkey-red works, Lyon, Krefeld): rows of vats inside the dye house, cloth hung to dry
    in the tall louvred drying loft, a stream for washing."""
    b = plot(28, 22, h=16)
    for z in range(0, 22):
        b.set(25, 0, z, "water")
    house(b, 2, 4, 14, 8, H=4, wall="bricks", roof="deepslate_tile", windows=3)
    for x in range(4, 15, 2):
        b.set(x, 1, 6, "water_cauldron", level=3)
        b.set(x, 1, 9, "cauldron")
    lx, lz = 18, 3
    house(b, lx, lz, 5, 9, H=9, wall="spruce_planks", roof="spruce", axis="z", windows=0)
    for y in range(3, 9, 3):                                  # above head height: the loft can be walked under it
        for z in range(lz + 1, lz + 8):
            b.set(lx + 2, y, z, ("red_wool", "blue_wool", "black_wool")[(y // 3 + z) % 3])
    return b


def salting_house():
    """A salting house and cooperage (Cork's provision trade, Hamburg, Buenos Aires saladeros): beef and pork
    salted in casks, the cooperage making them, the barrels stacked for the navy."""
    b = plot(24, 18, ground="cobblestone", h=12)
    house(b, 2, 2, 14, 7, wall="stone_bricks", roof="deepslate_tile", wide_door=True)
    for x in range(3, 15, 2):
        b.set(x, 1, 3, "barrel", facing="up", open=False)
    for x in range(3, 22):
        for z in (12, 13):
            b.set(x, 1, z, "barrel", facing="east", open=False) if (x + z) % 2 else None
    b.set(18, 1, 4, "fletching_table")
    return b


ALL = {
    "coal_mine": coal_mine, "iron_mine": iron_mine, "copper_mine": copper_mine, "tin_mine": tin_mine,
    "lead_mine": lead_mine, "gold_mine": gold_mine, "silver_mine": silver_mine, "zinc_mine": zinc_mine,
    "sulphur_works": sulphur_works, "saltpetre_works": saltpetre_works, "salt_works": salt_works, "clay_pit": clay_pit,
    "bakery": bakery, "bakehouse": bakery, "cookhouse": cookhouse, "dairy": dairy, "smokehouse": smokehouse,
    "fishery": fishery, "brewery": brewery, "distillery": distillery, "ropewalk": ropewalk, "textile_mill": textile_mill,
    "sugar_mill": sugar_mill, "powder_mill": powder_mill, "smelter": smelter, "copper_smelter": smelter, "mint": mint,
    "armoury": armoury, "cannon_foundry": cannon_foundry, "engine_works": engine_works, "pottery_works": pottery_works,
    "glasshouse": glasshouse, "paper_mill": paper_mill, "soap_works": soap_works, "cigar_factory": cigar_factory,
    "chocolate_maker": chocolate_maker, "dye_works": dye_works, "salting_house": salting_house,
}

"""Culture buildings (one per culture, docs/CULTURE_BUILDINGS.md): procedural designs after their real
counterparts, 1830s-1880s. Each function returns a B; buildings() maps structure paths to them.

Front = south (+Z), y=0 the foundation. The sites have yards, so the leak check is skipped (open_air); every
building can still be walked into (entrancecheck). A user-saved structure at the same path replaces the generated
one (the JSONs point at these paths)."""
import math

from structlib import (B, door, stairs, slab, full, hang_lantern, stand_lantern, ladder, table, chair, bed, wall_banner,
                       stair_ring, pyramid, gable_roof, gable_roof_z, hip_roof, solid_at, lamp_post, tree, bench, clock,
                       fence_x)


# ---------------------------------------------------------------- parts

def site(w, d, h, ground="grass_block"):
    b = B(w, h, d)
    b.open_air = True
    b.fill(0, 0, 0, w - 1, 0, d - 1, ground)
    return b


def gpane(b, x, y, z, axis_x=True, glass="glass_pane"):
    b.set(x, y, z, glass, east=axis_x, west=axis_x, north=not axis_x, south=not axis_x, waterlogged=False)


def shell(b, x0, z0, x1, z1, H, wall, floor="spruce_planks", storeys=1, base=None, quoins=None, ladder_at=None,
          ground_floor=None):
    """Walls y=1..H around x0..x1 / z0..z1, hollow, floors every H/storeys, a ladder, rooms declared."""
    b.fill(x0, 0, z0, x1, 0, z1, ground_floor or "stone_bricks")
    b.walls(x0, 1, z0, x1, H, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    if base:
        b.walls(x0, 1, z0, x1, 1, z1, base)
    if quoins:
        for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
            b.fill(x, 1, z, x, H, z, quoins)
    sh = H // storeys
    for s in range(1, storeys):
        b.fill(x0 + 1, sh * s, z0 + 1, x1 - 1, sh * s, z1 - 1, floor)
    if storeys > 1:
        lx, lz = ladder_at or (x0 + 1, z0 + 1)
        for s in range(1, storeys):
            b.set(lx, sh * s, lz, "air")
        ladder(b, lx, 1, H - 1, lz, "south")
    for s in range(storeys):
        b.room(x0 + 1, sh * s + 1, z0 + 1, x1 - 1, sh * (s + 1) - 1 if s < storeys - 1 else H, z1 - 1)


def wins_x(b, x0, x1, z, ys, step=2, tall=2, glass="glass_pane", lintel=None, sill=None, out=1, arch=None):
    """Windows in a wall along X at z, every `step` columns from x0 to x1, at each y in ys."""
    for x in range(x0, x1 + 1, step):
        for y in ys:
            for k in range(tall):
                gpane(b, x, y + k, z, True, glass)
            if lintel:
                b.set(x, y + tall, z, lintel)
            if sill:
                slab(b, x, y - 1, z + out, sill, top=True)
            if arch:                                    # a round head: upside-down stairs either side of the top
                stairs(b, x, y + tall, z, arch, "north" if out > 0 else "south", half="top")


def wins_z(b, x, z0, z1, ys, step=2, tall=2, glass="glass_pane", lintel=None):
    for z in range(z0, z1 + 1, step):
        for y in ys:
            for k in range(tall):
                gpane(b, x, y + k, z, False, glass)
            if lintel:
                b.set(x, y + tall, z, lintel)


def chimney(b, x, z, y0, y1, mat="bricks", big=False, cap="stone_brick_wall"):
    n = 2 if big else 1
    for y in range(y0, y1 + 1):
        for dx in range(n):
            for dz in range(n):
                b.set(x + dx, y, z + dz, mat)
    for dx in range(n):
        for dz in range(n):
            b.set(x + dx, y1 + 1, z + dz, cap)


def round_stack(b, cx, cz, y0, y1, mat="bricks", base_r=2, cap="stone_bricks"):
    """A tall mill chimney: a square plinth, a round tapering shaft, a corbelled cap."""
    b.fill(cx - base_r, y0, cz - base_r, cx + base_r, y0 + 2, cz + base_r, "stone_bricks")
    for y in range(y0 + 3, y1 + 1):
        r = 1 if y > (y0 + y1) // 2 else 1.5
        for x in range(cx - 2, cx + 3):
            for z in range(cz - 2, cz + 3):
                if (x - cx) ** 2 + (z - cz) ** 2 <= r * r + 0.3:
                    b.set(x, y, z, mat)
    for x in range(cx - 1, cx + 2):
        for z in range(cz - 1, cz + 2):
            b.set(x, y1 + 1, z, cap)
    b.set(cx, y1 + 1, cz, "air")


def dome(b, cx, cz, y, r, mat, glass_every=0, finial="lightning_rod"):
    """A solid hemispherical dome of radius r on the plane y; with glass_every, glass studs (a hamam's oculi)."""
    top = y
    for dy in range(0, r + 1):
        rr = math.sqrt(max(0, r * r - dy * dy)) + 0.35
        for x in range(cx - r, cx + r + 1):
            for z in range(cz - r, cz + r + 1):
                d2 = (x - cx) ** 2 + (z - cz) ** 2
                if d2 <= rr * rr:
                    g = glass_every and dy >= 1 and (x * 3 + z * 5 + dy) % glass_every == 0 and d2 > (rr - 1.2) ** 2
                    b.set(x, y + dy, z, "glass" if g else mat)
                    top = y + dy
    if finial:
        b.set(cx, top + 1, cz, finial, facing="up", powered=False, waterlogged=False) if finial == "lightning_rod" \
            else b.set(cx, top + 1, cz, finial)
    return top + 1


def hay_hip(b, x0, x1, z0, z1, y):
    """A thatched hipped roof: stepped layers of hay, a ridge of hay on top."""
    i = 0
    while x0 + i <= x1 - i and z0 + i <= z1 - i:
        for x in range(x0 + i, x1 - i + 1):
            for z in range(z0 + i, z1 - i + 1):
                b.set(x, y + i, z, "hay_block", axis="y")
        if x1 - x0 - 2 * i <= 1 or z1 - z0 - 2 * i <= 1:
            break
        i += 1


def upturned(b, x0, x1, z0, z1, y, mat):
    """A Chinese hipped roof: hip roof plus kicked-up corners (a stair one higher on each corner, outward)."""
    hip_roof(b, x0, x1, z0, z1, y, mat=mat)
    for (x, z, f) in ((x0, z0, "south"), (x1, z0, "south"), (x0, z1, "north"), (x1, z1, "north")):
        stairs(b, x, y + 1, z, mat, f)


def portal_arch(b, x, z, y0, h, mat_stairs, wall=None):
    """A round-headed doorway 3 wide: clears x-1..x+1, puts upside-down stairs in the top corners."""
    b.air(x - 1, y0, z, x + 1, y0 + h - 1, z)
    stairs(b, x - 1, y0 + h - 1, z, mat_stairs, "east", half="top")
    stairs(b, x + 1, y0 + h - 1, z, mat_stairs, "west", half="top")
    b.opening(x - 1, y0, z, x + 1, y0 + h - 1, z)


def pediment(b, x0, x1, y, z, mat, fill):
    """A triangular pediment in the plane z from x0..x1 starting at y: stair slopes, filled tympanum."""
    i = 0
    while x0 + i <= x1 - i:
        a, c = x0 + i, x1 - i
        if a == c:
            slab(b, a, y + i, z, mat)
            break
        stairs(b, a, y + i, z, mat, "east")
        stairs(b, c, y + i, z, mat, "west")
        for x in range(a + 1, c):
            b.set(x, y + i, z, fill)
        i += 1
    return y + i


def balustrade(b, x0, x1, y, z, post="stone_brick_wall", cap=None):
    for x in range(x0, x1 + 1):
        b.set(x, y, z, post)


def track_x(b, x0, x1, z, y=1, bed="gravel"):
    for x in range(x0, x1 + 1):
        b.set(x, y - 1, z, bed)
        b.set(x, y, z, "rail", shape="east_west", waterlogged=False)


def track_z(b, x, z0, z1, y=1, bed="gravel"):
    for z in range(z0, z1 + 1):
        b.set(x, y - 1, z, bed)
        b.set(x, y, z, "rail", shape="north_south", waterlogged=False)


def fence_ring(b, x0, z0, x1, z1, mat="spruce_fence", gate=None, y=1):
    """A fence round a yard; gate = (x, z) of a fence gate in the south side."""
    for x in range(x0, x1 + 1):
        b.set(x, y, z0, mat)
        b.set(x, y, z1, mat)
    for z in range(z0, z1 + 1):
        b.set(x0, y, z, mat)
        b.set(x1, y, z, mat)
    if gate:
        gx, gz = gate
        b.set(gx, y, gz, mat.replace("_fence", "_fence_gate"), facing="south", open=False, powered=False,
              in_wall=False)


# ---------------------------------------------------------------- British: Lancashire cotton mill

def textile_mill():
    """A Lancashire cotton spinning mill of the 1850s (Ancoats, Oldham, Saltaire): a long block of five storeys in
    red brick with rows of identical windows and stone sills, a stair and water tower at the front with a pyramid
    cap, the engine house and boiler house at the end, and a tall round chimney on a stone plinth."""
    b = site(32, 22, 32, ground="cobblestone")
    x0, x1, z0, z1, H = 2, 23, 3, 11, 20
    shell(b, x0, z0, x1, z1, H, "bricks", storeys=5, base="stone_bricks", quoins="bricks", ladder_at=(x1 - 1, z0 + 1))
    for y in range(4, H, 4):                                         # string courses at the floors
        b.fill(x0, y, z1, x1, y, z1, "bricks")
    for zz, out in ((z1, 1), (z0, -1)):
        wins_x(b, x0 + 1, x1 - 1, zz, [2, 6, 10, 14, 18], step=2, out=out, lintel="stone_bricks")
    wins_z(b, x0, z0 + 2, z1 - 2, [2, 6, 10, 14, 18], step=2, lintel="stone_bricks")
    stair_ring(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, "deepslate_tile")      # shallow slate roof behind a cornice
    b.fill(x0, H + 1, z0, x1, H + 1, z1, "deepslate_tiles")
    gable_roof(b, x0, x1, z0, z1, H + 2, mat="deepslate_tile", gable="bricks")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 2)
    # the stair tower standing out of the front, a water tank in its top storey, a pyramid cap
    tx0, tx1, tz0, tz1 = 11, 15, z1, z1 + 4
    b.walls(tx0, 1, tz0, tx1, H + 4, tz1, "bricks")
    b.air(tx0 + 1, 1, tz0 + 1, tx1 - 1, H + 3, tz1 - 1)
    b.walls(tx0, 1, tz0, tx1, 1, tz1, "stone_bricks")
    for (x, z) in ((tx0, tz1), (tx1, tz1)):
        b.fill(x, 2, z, x, H + 4, z, "stone_bricks")
    for y in range(4, H + 1, 4):
        b.fill(tx0 + 1, y, tz0 + 1, tx1 - 1, y, tz1 - 1, "spruce_planks")
        b.set(tx1 - 1, y, tz1 - 1, "air")
    ladder(b, tx1 - 1, 1, H + 3, tz1 - 1, "north")
    b.room(tx0 + 1, 1, tz0 + 1, tx1 - 1, H + 3, tz1 - 1)
    for y in range(1, H, 4):
        b.air(tx0 + 1, y, tz0, tx1 - 1, y + 1, tz0)                 # doorways into each mill floor
    for y in (6, 10, 14, 18, 22):
        for k in range(2):
            gpane(b, 13, y + k, tz1, True)
        b.set(13, y + 2, tz1, "stone_bricks")
    clock(b, 13, H + 2, tz1 + 0, face="smooth_quartz", facing="south")
    b.air(13, 1, tz1, 13, 3, tz1)
    door(b, 13, 1, tz1, "south", wood="dark_oak")
    b.set(13, 3, tz1, "glass_pane")
    stairs(b, 12, 4, tz1 + 1, "stone_brick", "north", half="top")
    stairs(b, 14, 4, tz1 + 1, "stone_brick", "north", half="top")
    slab(b, 13, 4, tz1 + 1, "stone_brick", top=True)
    pyramid(b, tx0 - 1, tx1 + 1, tz0 - 1, tz1 + 1, H + 5, "deepslate_tile", tip="lightning_rod")
    # engine house (tall arched windows: the beam engine stands inside), the boiler house, the chimney behind
    ex0, ex1, ez0, ez1 = 24, 29, 5, 12
    shell(b, ex0, ez0, ex1, ez1, 12, "bricks", base="stone_bricks", quoins="stone_bricks")
    for z in (7, 9):
        for k in range(6):
            gpane(b, ex1, 3 + k, z, False)
        stairs(b, ex1, 9, z, "stone_brick", "west", half="top")
    gable_roof(b, ex0 - 1, ex1 + 1, ez0 - 1, ez1 + 1, 13, mat="deepslate_tile", gable="bricks")
    b.attic(ex0 + 1, ex1 - 1, ez0 + 1, ez1 - 1, 13)
    for k in range(2):
        gpane(b, 26, 6 + k, ez1), gpane(b, 27, 6 + k, ez1)
    b.air(26, 1, ez1, 26, 2, ez1)
    door(b, 26, 1, ez1, "south", wood="dark_oak")
    b.fill(ex0, 1, 7, ex0, 3, 9, "air")                               # into the mill
    b.fill(26, 1, 8, 27, 3, 8, "iron_block")                          # the engine
    b.fill(26, 4, 7, 27, 4, 10, "stripped_dark_oak_log", axis="z")
    shell(b, 24, 15, 29, 20, 4, "bricks", base="stone_bricks")
    gable_roof(b, 23, 30, 14, 21, 5, mat="deepslate_tile", gable="bricks")
    b.attic(25, 28, 16, 19, 5)
    door(b, 26, 1, 20, "south", wood="spruce")
    for x in (25, 27):
        b.set(x, 1, 16, "blast_furnace", facing="south", lit=True)
    round_stack(b, 29, 2, 1, 30)
    # inside: mules and throstles (looms here), bales of cotton
    for y in (1, 5, 9, 13, 17):
        for x in range(x0 + 2, x1 - 2, 3):
            b.set(x, y, 6, "loom", facing="south")
            b.set(x, y, 8, "loom", facing="north")
        hang_lantern(b, 8, y + 2, 7)
        hang_lantern(b, 17, y + 2, 7)
    for x in range(3, 9):
        b.set(x, 1, 19, "white_wool")
        b.set(x, 1, 20, "white_wool")
    for x in (3, 8):
        lamp_post(b, x, 1, 16, post="polished_blackstone_wall")
    return b


# ---------------------------------------------------------------- French: Ecole polytechnique

def ecole_polytechnique():
    """The Ecole polytechnique on the Montagne Sainte-Genevieve (the old College de Navarre): a classical stone
    corps de logis of three floors under a slate mansard round a cour d'honneur, two lower wings, a frontispiece
    with columns and a pediment with the clock, the court closed by iron railings and a gate."""
    from kits import KITS, top_mansard
    kit = KITS["french"]
    b = site(27, 23, 24, ground="smooth_stone")
    stone, trim = "calcite", "smooth_quartz"
    # main block at the back
    x0, x1, z0, z1, H = 1, 25, 2, 9, 12
    shell(b, x0, z0, x1, z1, H, stone, floor="oak_planks", storeys=3, base="stone_bricks", ladder_at=(x1 - 1, z0 + 1))
    b.fill(x0, 1, z1, x1, 3, z1, "stone_bricks")                      # rusticated ground floor
    for y in (4, 8):
        b.fill(x0, y, z1, x1, y, z1, trim)
    for zz, out in ((z1, 1), (z0, -1)):
        wins_x(b, x0 + 2, x1 - 2, zz, [2], step=2, tall=2, lintel=trim, out=out, arch="smooth_quartz")
        wins_x(b, x0 + 2, x1 - 2, zz, [5, 9], step=2, tall=2, lintel=trim, sill="smooth_quartz", out=out)
    top_mansard(b, kit, x0, x1, z0, z1, H, "stone")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    # the frontispiece: four pilasters, a pediment with the clock
    cx = 13
    for x in (cx - 3, cx - 1, cx + 1, cx + 3):
        b.fill(x, 2, z1 + 1, x, H, z1 + 1, "quartz_pillar", axis="y")
    b.fill(cx - 4, H + 1, z1 + 1, cx + 4, H + 1, z1 + 1, trim)
    for x in range(cx - 4, cx + 5):
        stairs(b, x, H, z1 + 2, "smooth_quartz", "north", half="top")
    pediment(b, cx - 5, cx + 5, H + 2, z1 + 1, "smooth_quartz", trim)
    for zz in (z1, z1 - 1):
        for i in range(5):
            for x in range(cx - 4 + i, cx + 5 - i):
                b.set(x, H + 2 + i, zz, stone if zz == z1 - 1 else trim)
    clock(b, cx, H + 3, z1 + 2, face="smooth_quartz", facing="south")
    b.air(cx - 1, 1, z1, cx + 1, 3, z1)
    b.opening(cx - 1, 1, z1, cx + 1, 3, z1)
    door(b, cx, 1, z1, "south", wood="dark_oak")
    b.set(cx - 1, 1, z1, stone), b.set(cx + 1, 1, z1, stone)
    for x in (cx - 1, cx + 1):
        b.fill(x, 2, z1, x, 3, z1, "glass_pane")
    b.set(cx, 3, z1, "glass_pane")
    # the wings, two floors, mansards
    for wx0 in (1, 20):
        wx1 = wx0 + 5
        shell(b, wx0, z1 + 1, wx1, 17, 8, stone, floor="oak_planks", storeys=2, base="stone_bricks",
              ladder_at=(wx0 + 1, z1 + 2))
        b.fill(wx0, 1, 17, wx1, 3, 17, "stone_bricks")
        b.fill(wx0, 4, 17, wx1, 4, 17, trim)
        for xx in (wx0, wx1):
            wins_z(b, xx, z1 + 3, 16, [2, 5], step=2, lintel=trim)
        wins_x(b, wx0 + 2, wx1 - 2, 17, [5], step=2, lintel=trim, sill="smooth_quartz")
        top_mansard(b, kit, wx0, wx1, z1, 17, 8, "stone", dormers=[2, 3])
        b.attic(wx0 + 1, wx1 - 1, z1 + 1, 16, 9)
        b.fill(wx0 + 1, 1, z1, wx1 - 1, 3, z1, "air")                 # wing opens into the main block
        dx = wx1 if wx0 == 1 else wx0                                 # door onto the court
        door(b, dx, 1, 14, "east" if wx0 == 1 else "west", wood="dark_oak")
    # cour d'honneur: gravel, railings and a gate on the street, lamps, a pair of trees
    b.fill(7, 0, 10, 19, 0, 20, "gravel")
    b.fill(12, 0, 10, 14, 0, 22, "smooth_stone")
    for x in range(1, 26):
        if 11 <= x <= 15:
            continue
        b.set(x, 0, 21, "stone_bricks")
        b.set(x, 1, 21, "iron_bars")
        if x % 3 == 0:
            b.set(x, 1, 21, "stone_brick_wall")
            stand_lantern(b, x, 2, 21) if x in (6, 21) else None
    for x in (10, 16):
        b.fill(x, 1, 21, x, 3, 21, "smooth_quartz")
        b.set(x, 4, 21, "lantern")
    for x in (11, 15):
        b.set(x, 1, 21, "iron_bars")
        b.set(x, 2, 21, "iron_bars")
    for (x, z) in ((9, 15), (17, 15)):
        tree(b, x, 1, z, kind="birch", height=4, radius=2)
    for x in (11, 15):
        b.set(x, 1, 18, "polished_blackstone_wall")
        stand_lantern(b, x, 2, 18)
    # inside: amphitheatres (benches before a lectern), the library
    for y in (1, 5, 9):
        b.set(6, y, z0 + 1, "lectern", facing="south", has_book=False, powered=False)
        b.set(20, y, z0 + 1, "lectern", facing="south", has_book=False, powered=False)
        for z in (z0 + 3, z0 + 5):
            for x in list(range(3, 10)) + list(range(17, 24)):
                if (x, z) != (x1 - 1, z0 + 1):
                    chair(b, x, y, z, "south", "oak")
        hang_lantern(b, 6, y + 2, 5), hang_lantern(b, 20, y + 2, 5)
    b.fill(x0 + 1, 5, z0 + 1, x0 + 4, 6, z0 + 1, "bookshelf")
    b.set(cx, 1, z0 + 1, "lectern", facing="south", has_book=False, powered=False)
    for i, c in enumerate(("blue", "white", "red")):
        wall_banner(b, cx - 1 + i, 7, z1 + 1, c, "south")
    return b


# ---------------------------------------------------------------- German: Krupp, Essen

def krupp_steelworks():
    """Krupp's Gussstahlfabrik at Essen in the 1860s: long brick crucible-steel and hammer halls with round-arched
    (Rundbogen) windows and monitor roofs, the Bessemer shed with its converter, a cluster of tall chimneys, a works
    railway, and the little half-timbered Stammhaus where Alfred Krupp was born."""
    b = site(32, 24, 30, ground="coarse_dirt")
    # crucible hall
    x0, x1, z0, z1, H = 2, 19, 3, 11, 7
    shell(b, x0, z0, x1, z1, H, "bricks", base="stone_bricks")
    for x in range(x0, x1 + 1, 3):
        for zz in (z0, z1):
            b.fill(x, 1, zz, x, H, zz, "bricks")
            stairs(b, x, H, zz + (1 if zz == z1 else -1), "brick", "north" if zz == z1 else "south", half="top")
    for zz, out in ((z1, 1), (z0, -1)):
        for x in range(x0 + 1, x1, 3):
            for xx in (x, x + 1):
                if xx < x1:
                    for k in range(3):
                        gpane(b, xx, 3 + k, zz, True)
            stairs(b, x, 6, zz, "brick", "east", half="top")
            if x + 1 < x1:
                stairs(b, x + 1, 6, zz, "brick", "west", half="top")
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat="deepslate_tile", gable="bricks")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    cz = (z0 + z1) // 2                                               # the monitor (lantern) on the ridge
    ry = H + 1 + (z1 - z0 + 3) // 2
    for x in range(x0 + 2, x1 - 1):
        b.set(x, ry - 1, cz, "deepslate_tiles")
        gpane(b, x, ry, cz, True)
        slab(b, x, ry + 1, cz, "deepslate_tile")
    b.air(9, 1, z1, 11, 4, z1)
    b.opening(9, 1, z1, 11, 4, z1)
    b.fill(9, 5, z1, 11, 5, z1, "stone_bricks")
    for x in range(4, 18, 3):
        b.set(x, 1, 5, "blast_furnace", facing="south", lit=True)
        b.set(x, 1, 9, "cauldron")
    b.set(14, 1, 7, "anvil", facing="east")
    hang_lantern(b, 6, 4, 7), hang_lantern(b, 14, 4, 7)
    # Bessemer shed: tall, open-sided to the yard, the pear-shaped converter on trunnions
    sx0, sx1, sz0, sz1 = 21, 29, 3, 11
    for x in (sx0, sx1):
        for z in (sz0, sz1):
            b.fill(x, 1, z, x, 9, z, "bricks")
    b.fill(sx0, 1, sz0, sx1, 9, sz0, "bricks")
    b.fill(sx1, 1, sz0, sx1, 9, sz1, "bricks")
    b.fill(sx0, 0, sz0, sx1, 0, sz1, "stone_bricks")
    wins_z(b, sx1, sz0 + 2, sz1 - 2, [3], step=2, tall=3)
    gable_roof_z(b, sx0 - 1, sx1 + 1, sz0 - 1, sz1, 10, mat="deepslate_tile", gable="bricks")
    for x in range(sx0, sx1 + 1):
        b.set(x, 9, sz1, "bricks")
    cx, cz2 = 25, 7
    b.fill(cx - 3, 1, cz2, cx - 3, 4, cz2, "polished_blackstone")      # trunnion pillars
    b.fill(cx + 3, 1, cz2, cx + 3, 4, cz2, "polished_blackstone")
    for (r, y) in ((1, 2), (2, 3), (2, 4), (2, 5), (1, 6)):
        for x in range(cx - r, cx + r + 1):
            for z in range(cz2 - r, cz2 + r + 1):
                if abs(x - cx) + abs(z - cz2) <= r + 1:
                    b.set(x, y, z, "polished_blackstone" if y != 4 else "iron_block")
    b.set(cx, 1, cz2, "magma_block")
    b.fill(cx - 2, 4, cz2, cx + 2, 4, cz2, "iron_block")
    b.set(cx, 7, cz2, "chain", axis="y", waterlogged=False)
    b.fill(cx, 8, cz2, cx, 9, cz2, "chain", axis="y", waterlogged=False)
    b.room(sx0 + 1, 1, sz0 + 1, sx1 - 1, 9, sz1 - 1)
    # chimneys
    for (x, z, h) in ((3, 1, 26), (10, 1, 24), (17, 1, 27), (30, 1, 25)):
        chimney(b, x, z, 1, h, mat="bricks", big=False, cap="brick_wall")
    chimney(b, 26, 1, 1, 22, big=True)
    # hammer house (the 'Fritz' steam hammer came 1861): a smaller brick hall
    hx0, hx1, hz0, hz1 = 14, 23, 14, 20
    shell(b, hx0, hz0, hx1, hz1, 8, "bricks", base="stone_bricks")
    for zz, out in ((hz1, 1), (hz0, -1)):
        for x in range(hx0 + 2, hx1 - 1, 3):
            for k in range(3):
                gpane(b, x, 3 + k, zz, True)
            stairs(b, x, 6, zz, "brick", "north" if out > 0 else "south", half="top")
    gable_roof_z(b, hx0 - 1, hx1 + 1, hz0 - 1, hz1 + 1, 9, mat="deepslate_tile", gable="bricks")
    b.attic(hx0 + 1, hx1 - 1, hz0 + 1, hz1 - 1, 9)
    b.air(18, 1, hz1, 19, 3, hz1)
    b.opening(18, 1, hz1, 19, 3, hz1)
    b.fill(17, 1, 17, 17, 6, 17, "iron_block")
    b.fill(20, 1, 17, 20, 6, 17, "iron_block")
    b.fill(17, 7, 17, 20, 7, 17, "iron_block")
    b.set(18, 5, 17, "chain", axis="y", waterlogged=False)
    b.set(18, 4, 17, "anvil", facing="east")
    b.set(18, 1, 17, "anvil", facing="east")
    # the Stammhaus: a small half-timbered cottage (white with dark posts), green shutters
    px0, px1, pz0, pz1 = 3, 8, 15, 20
    shell(b, px0, pz0, px1, pz1, 4, "white_terracotta", ground_floor="spruce_planks")
    for x in (px0, px0 + 2, px1 - 2, px1):
        for zz in (pz0, pz1):
            b.fill(x, 1, zz, x, 4, zz, "stripped_dark_oak_log", axis="y")
    for zz in (pz0, pz1):
        b.fill(px0, 4, zz, px1, 4, zz, "stripped_dark_oak_log", axis="x")
    for xx in (px0, px1):
        b.fill(xx, 4, pz0, xx, 4, pz1, "stripped_dark_oak_log", axis="z")
    for x in (px0 + 1, px1 - 1):
        gpane(b, x, 2, pz1)
        gpane(b, x, 3, pz1)
    door(b, px0 + 3, 1, pz1, "south", wood="spruce")
    gable_roof(b, px0 - 1, px1 + 1, pz0 - 1, pz1 + 1, 5, mat="dark_oak", gable="white_terracotta")
    b.attic(px0 + 1, px1 - 1, pz0 + 1, pz1 - 1, 5)
    # works railway and ingot wagons
    track_x(b, 1, 30, 22)
    for x in (10, 11):
        b.set(x, 0, 13, "gravel")
    for x in (24, 26):
        b.set(x, 1, 21, "iron_block")
    b.fill(1, 0, 12, 30, 0, 13, "gravel")
    return b


# ---------------------------------------------------------------- Dutch: VOC warehouse

def trading_house():
    """An Amsterdam trading house on the Oudeschans or Prinsengracht (the West-Indisch Huis and the VOC pakhuizen):
    three brick warehouses side by side under step and neck gables, a column of shuttered loading doors up the
    middle of each with a hoist beam at the top, the counting house door between, a quay in front."""
    b = site(19, 16, 30, ground="stone_bricks")
    x0, zb, d, floors = 1, 2, 10, 4
    H = 4 * floors
    walls = ("bricks", "deepslate_bricks", "bricks")
    tops = ("step", "bell", "step")
    for i in range(3):
        a = x0 + 6 * i
        c = a + 4
        zf = zb + d - 1
        shell(b, a, zb, c + 1 if i < 2 else c + 1, zf, H, walls[i], floor="spruce_planks", storeys=floors,
              base="stone_bricks", ladder_at=(a + 1, zb + 1))
        w = 6
        cx = a + 2
        b.fill(a, 1, zf, a + w - 1, H, zf, walls[i])
        b.fill(a, 1, zf, a + w - 1, 1, zf, "stone_bricks")
        for k in range(floors):                                     # small windows either side of the loading doors
            for x in (a + 1, a + 4):
                gpane(b, x, 4 * k + 2, zf)
                gpane(b, x, 4 * k + 3, zf)
                b.set(x, 4 * k + 4 if k < floors - 1 else H, zf, "quartz_block") if k < floors - 1 else None
            if k:                                                   # the loading doors (green-painted shutters)
                for x in (cx, cx + 1):
                    b.set(x, 4 * k + 1, zf, "spruce_planks")
                    b.set(x, 4 * k + 2, zf, "spruce_planks")
                    b.set(x, 4 * k + 3, zf, "quartz_block")
                b.set(cx, 4 * k + 2, zf + 1, "dark_oak_trapdoor", facing="south", half="bottom", open=True,
                      powered=False, waterlogged=False)
                b.set(cx + 1, 4 * k + 2, zf + 1, "dark_oak_trapdoor", facing="south", half="bottom", open=True,
                      powered=False, waterlogged=False)
        # wide cart door below (round-headed)
        b.air(cx, 1, zf, cx + 1, 2, zf)
        b.opening(cx, 1, zf, cx + 1, 2, zf)
        door(b, cx, 1, zf, "south", wood="dark_oak", hinge="left")
        door(b, cx + 1, 1, zf, "south", wood="dark_oak", hinge="right")
        b.set(cx, 3, zf, "quartz_block"), b.set(cx + 1, 3, zf, "quartz_block")
        # the gable: stepped or neck, with a hoist beam and pulley
        gable_roof_z(b, a, a + w - 1, zb, zf - 1, H + 1, mat="deepslate_tile", gable=walls[i])
        b.attic(a + 1, a + w - 2, zb + 1, zf - 2, H + 1)
        rows = 4
        for r in range(rows):
            inset = (r // 1) if tops[i] == "step" else (0 if r < 1 else 2)
            ins = min(r, 2) if tops[i] == "step" else (0 if r == 0 else 2)
            for x in range(a + ins, a + w - ins):
                b.set(x, H + 1 + r, zf, walls[i])
            if tops[i] == "step":
                slab(b, a + ins, H + 2 + r, zf, "quartz") if ins == min(r + 1, 2) - 0 and r < 2 else None
        if tops[i] == "step":
            for r in range(3):
                slab(b, a + r, H + 1 + r + 1, zf, "quartz")
                slab(b, a + w - 1 - r, H + 1 + r + 1, zf, "quartz")
            for x in range(a + 2, a + 4):
                b.set(x, H + 5, zf, walls[i])
                slab(b, x, H + 6, zf, "quartz")
        else:
            stairs(b, a, H + 1, zf, "quartz", "east")
            stairs(b, a + w - 1, H + 1, zf, "quartz", "west")
            stairs(b, a + 1, H + 2, zf, "quartz", "east")
            stairs(b, a + w - 2, H + 2, zf, "quartz", "west")
            for x in range(a + 2, a + 4):
                b.set(x, H + 5, zf, walls[i])
            stairs(b, a + 2, H + 6, zf, "quartz", "east")
            stairs(b, a + 3, H + 6, zf, "quartz", "west")
        for x in (cx, cx + 1):
            gpane(b, x, H + 2, zf)
        b.set(cx, H + 4, zf + 1, "dark_oak_fence")                    # hoist beam
        b.set(cx, H + 3, zf + 1, "chain", axis="y", waterlogged=False)
        for x in range(a + 1, a + w - 1):
            b.set(x, 1, zb + 2, "barrel", facing="up", open=False)
        if i < 2:
            b.air(c + 1, 1, zb + 3, c + 2, 3, zb + 4)                 # through the party walls
        b.set(a + 1, 1, zb + 4, "octocraft:supply_crate")
        b.set(a + 4, 1, zb + 4, "octocraft:supply_crate")
        hang_lantern(b, cx, 3, zb + 5)
    # the quay: bollards, a bale and casks waiting, a lamp
    for x in range(0, 19):
        b.set(x, 0, 14, "stone_bricks")
        b.set(x, 0, 15, "stone_bricks")
    for x in (2, 9, 16):
        b.set(x, 1, 15, "stone_brick_wall")
    b.set(5, 1, 13, "barrel", facing="up", open=False), b.set(6, 1, 13, "barrel", facing="up", open=False)
    b.set(12, 1, 13, "white_wool"), b.set(13, 1, 13, "brown_wool")
    lamp_post(b, 0, 1, 13, post="dark_oak_fence")
    lamp_post(b, 18, 1, 13, post="dark_oak_fence")
    return b


# ---------------------------------------------------------------- Italian: La Scala

def opera_house():
    """The Teatro alla Scala, Milan (Piermarini, 1778): a plain neoclassical front in pale stone, a rusticated
    carriage portico of three arches carrying a terrace with a balustrade, paired half-columns on the piano nobile,
    a pediment over the centre; inside, the horseshoe of boxes in tiers round the stalls, and the stage."""
    b = site(23, 26, 26, ground="smooth_stone")
    stone, trim, rust = "smooth_sandstone", "smooth_quartz", "sandstone"
    x0, x1, z0, z1, H = 1, 21, 2, 19, 14
    shell(b, x0, z0, x1, z1, H, stone, base="stone_bricks")
    b.fill(x0, 1, z1, x1, 4, z1, rust)                               # rusticated ground floor
    for y in (5, 10):
        b.fill(x0, y, z1, x1, y, z1, trim)
    for x in range(x0 + 2, x1 - 1, 2):                               # piano nobile, second floor
        for k in range(3):
            gpane(b, x, 6 + k, z1)
        b.set(x, 9, z1, trim)
        slab(b, x, 5, z1 + 1, "smooth_quartz", top=True)
        for k in range(2):
            gpane(b, x, 11 + k, z1)
    for z in range(z0 + 2, z1 - 1, 3):
        for xx in (x0, x1):
            for k in range(3):
                gpane(b, xx, 6 + k, z, False)
    cx = 11
    for x in (cx - 5, cx - 4, cx - 2, cx + 2, cx + 4, cx + 5):        # paired half-columns
        b.fill(x, 6, z1 + 1, x, H - 1, z1 + 1, "quartz_pillar", axis="y")
    b.fill(cx - 6, H, z1 + 1, cx + 6, H, z1 + 1, trim)
    for x in range(x0, x1 + 1):
        stairs(b, x, H, z1 + 2 if cx - 6 <= x <= cx + 6 else z1 + 1, "smooth_quartz", "north", half="top")
    pediment(b, cx - 6, cx + 6, H + 1, z1 + 1, "smooth_quartz", trim)
    for x in range(x0, x1 + 1):                                       # balustrade on the attic, low roof behind
        if not (cx - 6 <= x <= cx + 6):
            b.set(x, H + 1, z1, "sandstone_wall")
    stair_ring(b, x0, x1, z0, z1 - 1, H + 1, "granite")                # a low tiled roof behind the attic
    for x in range(x0 + 1, x1):
        for z in range(z0 + 1, z1 - 1):
            slab(b, x, H + 1, z, "granite")
    sx0, sx1, sz0, sz1 = x0 + 2, x1 - 2, z0, z0 + 6                  # the stage house rising behind
    b.walls(sx0, H + 1, sz0, sx1, H + 5, sz1, stone)
    b.fill(sx0 + 1, H + 1, sz0 + 1, sx1 - 1, H + 5, sz1 - 1, "air")
    b.fill(sx0, H + 5, sz0, sx1, H + 5, sz1, trim)
    gable_roof(b, sx0 - 1, sx1 + 1, sz0 - 1, sz1 + 1, H + 6, mat="granite", gable=stone)
    for x in range(sx0 + 2, sx1 - 1, 3):
        gpane(b, x, H + 3, sz1)
    # the carriage portico: three rusticated arches, a terrace and balustrade on top
    pz0, pz1 = z1 + 1, z1 + 5
    for x in range(cx - 5, cx + 6):
        b.fill(x, 0, pz0, x, 0, pz1, "smooth_stone")
    for x in (cx - 5, cx - 2, cx + 2, cx + 5):
        b.fill(x, 1, pz1, x, 4, pz1, rust)
        b.fill(x, 1, pz0, x, 4, pz0, rust)
    for xs in ((cx - 4, cx - 3), (cx - 1, cx + 1), (cx + 3, cx + 4)):
        stairs(b, xs[0], 4, pz1, "sandstone", "east", half="top")
        stairs(b, xs[-1], 4, pz1, "sandstone", "west", half="top")
        if xs[-1] - xs[0] > 1:
            b.set(cx, 4, pz1, rust)
    for z in range(pz0, pz1 + 1):
        for xx in (cx - 5, cx + 5):
            b.fill(xx, 1, z, xx, 4, z, rust)
        b.air(cx - 5, 1, pz0 + 2, cx - 5, 3, pz0 + 2)
        b.air(cx + 5, 1, pz0 + 2, cx + 5, 3, pz0 + 2)
    b.fill(cx - 5, 5, pz0, cx + 5, 5, pz1, trim)
    for x in range(cx - 5, cx + 6):
        b.set(x, 6, pz1, "sandstone_wall")
    for z in range(pz0, pz1):
        b.set(cx - 5, 6, z, "sandstone_wall")
        b.set(cx + 5, 6, z, "sandstone_wall")
    b.opening(cx - 4, 1, pz1, cx + 4, 3, pz1)
    # entrance doors under the portico
    for x in (cx - 3, cx, cx + 3):
        door(b, x, 1, z1, "south", wood="dark_oak")
        b.set(x, 3, z1, "glass_pane")
    for x in (cx - 3, cx + 3):
        hang_lantern(b, x, 4, z1 + 2)
    # inside: the stage at the back, the horseshoe of boxes (three tiers), red stalls
    b.fill(x0 + 1, 0, z0 + 1, x1 - 1, 0, z1 - 1, "dark_oak_planks")
    b.fill(x0 + 1, 1, z0 + 1, x1 - 1, 1, z0 + 4, "spruce_planks")        # stage
    for x in range(x0 + 1, x1):
        stairs(b, x, 1, z0 + 5, "spruce", "north")
    b.fill(x0 + 1, 2, z0 + 5, x0 + 3, 8, z0 + 5, "red_wool")             # the curtain sides
    b.fill(x1 - 3, 2, z0 + 5, x1 - 1, 8, z0 + 5, "red_wool")
    b.fill(x0 + 4, 8, z0 + 5, x1 - 4, 9, z0 + 5, "red_wool")
    for y in (4, 7, 10):                                                 # tiers of boxes
        for z in range(z0 + 7, z1):
            for xx in (x0 + 1, x0 + 2, x1 - 1, x1 - 2):
                b.set(xx, y, z, "dark_oak_planks")
            slab(b, x0 + 3, y, z, "dark_oak", top=True)
            slab(b, x1 - 3, y, z, "dark_oak", top=True)
            b.set(x0 + 3, y + 1, z, "red_carpet")
            b.set(x1 - 3, y + 1, z, "red_carpet")
        for x in range(x0 + 1, x1):
            for zz in (z1 - 1, z1 - 2):
                b.set(x, y, zz, "dark_oak_planks")
            slab(b, x, y, z1 - 3, "dark_oak", top=True)
            b.set(x, y + 1, z1 - 3, "red_carpet")
        b.air(cx - 1, y, z1 - 1, cx + 1, y, z1 - 2) if y == 4 else None
    b.air(cx - 2, 4, z1 - 3, cx + 2, 5, z1 - 1)
    for y in (4, 7):
        b.set(x0 + 1, y, z1 - 1, "air")
    ladder(b, x0 + 1, 1, 10, z1 - 1, "east")
    for z in range(z0 + 7, z1 - 3, 2):
        for x in range(x0 + 5, x1 - 4):
            if x != cx:
                chair(b, x, 1, z, "south", "dark_oak")
    b.fill(x0 + 1, H, z0 + 1, x1 - 1, H, z1 - 1, "smooth_sandstone")       # the painted ceiling
    hang_lantern(b, cx, 11, (z0 + z1) // 2 + 2)
    hang_lantern(b, cx - 5, 12, 12), hang_lantern(b, cx + 5, 12, 12)
    for x in (2, 20):
        lamp_post(b, x, 1, 24, post="polished_blackstone_wall")
    return b


# ---------------------------------------------------------------- Japanese: Tomioka

def silk_mill():
    """The Tomioka silk mill (1872): a long reeling hall and cocoon warehouse in red brick laid between a frame of
    timber posts and beams, rows of tall white-framed windows, kawara-tiled gable roofs, the round-arched entrance
    with its keystone and date, a tall brick chimney behind."""
    b = site(32, 22, 26, ground="gravel")
    post = "stripped_spruce_log"
    # the cocoon warehouse: two storeys, long
    x0, x1, z0, z1, H = 2, 29, 12, 19, 8
    shell(b, x0, z0, x1, z1, H, "bricks", floor="spruce_planks", storeys=2, base="stone_bricks",
          ladder_at=(x1 - 1, z0 + 1))
    for x in range(x0, x1 + 1, 3):
        for zz in (z0, z1):
            b.fill(x, 1, zz, x, H, zz, post, axis="y")
    for zz in (z0, z1):
        for y in (4, H):
            b.fill(x0, y, zz, x1, y, zz, "stripped_spruce_log", axis="x")
    for xx in (x0, x1):
        b.fill(xx, 1, z0, xx, H, z1, "bricks")
        b.fill(xx, 1, z0 + 3, xx, H, z0 + 3, post, axis="y")
        b.fill(xx, 4, z0, xx, 4, z1, post, axis="z")
    for zz in (z0, z1):
        for x in range(x0 + 1, x1, 3):
            for xx in (x, x + 1):
                if xx < x1:
                    gpane(b, xx, 2, zz)
                    gpane(b, xx, 6, zz)
                    gpane(b, xx, 7, zz)
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat="deepslate_tile", gable="bricks")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    # the arched entrance with keystone and date plaque
    cx = 15
    b.air(cx - 1, 1, z1, cx + 1, 3, z1)
    b.opening(cx - 1, 1, z1, cx + 1, 3, z1)
    door(b, cx, 1, z1, "south", wood="spruce")
    stairs(b, cx - 1, 3, z1, "stone_brick", "east", half="top")
    stairs(b, cx + 1, 3, z1, "stone_brick", "west", half="top")
    b.set(cx, 3, z1, "glass_pane")
    b.set(cx, 4, z1, "chiseled_stone_bricks")
    b.set(cx, 5, z1 + 1, "spruce_wall_sign", facing="south", waterlogged=False)
    # the reeling hall behind: one tall storey with a raised clerestory, many windows
    rx0, rx1, rz0, rz1 = 4, 23, 2, 9
    shell(b, rx0, rz0, rx1, rz1, 5, "bricks", ground_floor="spruce_planks")
    for x in range(rx0, rx1 + 1, 3):
        for zz in (rz0, rz1):
            b.fill(x, 1, zz, x, 5, zz, post, axis="y")
    for zz in (rz0, rz1):
        b.fill(rx0, 5, zz, rx1, 5, zz, post, axis="x")
        for x in range(rx0 + 1, rx1, 3):
            for xx in (x, x + 1):
                gpane(b, xx, 2, zz)
                gpane(b, xx, 3, zz)
    gable_roof(b, rx0 - 1, rx1 + 1, rz0 - 1, rz1 + 1, 6, mat="deepslate_tile", gable="bricks")
    b.attic(rx0 + 1, rx1 - 1, rz0 + 1, rz1 - 1, 6)
    b.air(15, 1, rz1, 15, 2, rz1)
    door(b, 15, 1, rz1, "south", wood="spruce")
    for x in range(rx0 + 2, rx1 - 1, 2):                                  # reeling basins
        b.set(x, 1, 4, "cauldron")
        b.set(x, 1, 7, "loom", facing="north")
    for x in (10, 20):
        hang_lantern(b, x, 4, 5)
    # the yard between the warehouse and the reeling hall
    b.fill(2, 0, 10, 29, 0, 11, "spruce_planks")
    for x in range(x0 + 2, x1 - 1, 4):
        b.set(x, 1, 14, "white_wool"), b.set(x, 1, 17, "white_wool")
        b.set(x, 5, 15, "white_wool")
    round_stack(b, 28, 4, 1, 24)
    for x in (2, 29):
        lamp_post(b, x, 1, 21, post="stone_brick_wall")
    return b


# ---------------------------------------------------------------- Russian: Cossack stanitsa

def kuren(b, x0, z0):
    """A Don Cossack kuren: a whitewashed stone lower floor, a timber upper floor with a gallery round it on posts,
    a hipped green iron roof."""
    x1, z1 = x0 + 8, z0 + 6
    shell(b, x0, z0, x1, z1, 8, "white_terracotta", floor="spruce_planks", storeys=2, base="cobblestone",
          ladder_at=(x0 + 1, z0 + 1))
    for y in range(5, 9):
        b.walls(x0, y, z0, x1, y, z1, "stripped_spruce_log", axis="y")
    b.air(x0 + 1, 5, z0 + 1, x1 - 1, 7, z1 - 1)
    for x in range(x0 + 2, x1 - 1, 2):
        gpane(b, x, 2, z1)
        gpane(b, x, 6, z1)
        b.set(x, 7, z1 + 0, "glass_pane", east=True, west=True, north=False, south=False, waterlogged=False)
    for z in range(z0 + 2, z1 - 1, 2):
        for xx in (x0, x1):
            gpane(b, xx, 6, z, False)
    for x in range(x0 - 1, x1 + 2):                                       # gallery on posts
        slab(b, x, 4, z1 + 1, "spruce", top=True)
        b.set(x, 5, z1 + 1, "spruce_fence")
    for x in (x0 - 1, x0 + 3, x1 + 1):
        b.fill(x, 1, z1 + 1, x, 3, z1 + 1, "spruce_fence")
        b.set(x, 4, z1 + 1, "spruce_planks")
    hip_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 9, mat="oxidized_cut_copper")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 9)
    door(b, x0 + 4, 1, z1, "south", wood="spruce")
    for x in range(x0 + 1, x1, 2):
        bed(b, x, 5, z0 + 2, "north", "red")
        bed(b, x, 1, z0 + 2, "north", "brown") if x not in (x0 + 1,) else None
    hang_lantern(b, x0 + 4, 3, z0 + 3), hang_lantern(b, x0 + 4, 7, z0 + 3)


def khata(b, x0, z0, w=7, d=5):
    """A whitewashed wattle-and-daub khata under a thatched hip roof, blue window frames."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    shell(b, x0, z0, x1, z1, 3, "white_concrete", ground_floor="packed_mud")
    b.walls(x0, 1, z0, x1, 1, z1, "packed_mud")
    for x in (x0 + 1, x1 - 1):
        gpane(b, x, 2, z1)
    door(b, x0 + w // 2, 1, z1, "south", wood="spruce")
    hay_hip(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 4)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 4)
    bed(b, x0 + 1, 1, z0 + 2, "north", "red")
    bed(b, x0 + 2, 1, z0 + 2, "north", "red")
    b.set(x1 - 1, 1, z0 + 1, "furnace", facing="south", lit=False)
    chimney(b, x1 - 1, z0 + 1, 4, 6, mat="white_concrete", cap="cobblestone_wall")


def cossack_stanitsa():
    """A Cossack stanitsa on the Don or the Kuban: a wattle-fenced compound with the ataman's two-storey kuren
    (stone below, timber above, a gallery, green iron roof), whitewashed khaty under thatch, the long stables and
    remount corral, a hay rick and a wooden watchtower (vyshka) with its signal pole."""
    b = site(30, 28, 22, ground="grass_block")
    fence_ring(b, 0, 0, 29, 27, mat="spruce_fence", gate=None)
    for x in (13, 14, 15, 16):
        b.set(x, 1, 27, "air")
    for x in (12, 17):
        b.fill(x, 1, 27, x, 3, 27, "spruce_log", axis="y")
    b.fill(12, 4, 27, 17, 4, 27, "spruce_log", axis="x")
    b.opening(13, 1, 27, 16, 3, 27)
    b.fill(13, 0, 18, 16, 0, 27, "dirt_path")
    kuren(b, 11, 2)
    khata(b, 2, 12)
    khata(b, 21, 12)
    khata(b, 2, 20, w=6)
    # stables: long timber shed with a thatch roof, stalls inside, open front with posts
    sx0, sx1, sz0, sz1 = 20, 28, 20, 25
    b.fill(sx0, 0, sz0, sx1, 0, sz1, "coarse_dirt")
    b.walls(sx0, 1, sz0, sx1, 3, sz1, "spruce_planks")
    b.air(sx0 + 1, 1, sz0 + 1, sx1 - 1, 3, sz1 - 1)
    for x in range(sx0, sx1 + 1, 2):
        b.fill(x, 1, sz1, x, 3, sz1, "spruce_log", axis="y")
    for x in range(sx0 + 1, sx1, 2):
        b.air(x, 1, sz1, x, 2, sz1)
        b.set(x, 3, sz1, "spruce_planks")
    b.opening(sx0 + 1, 1, sz1, sx1 - 1, 2, sz1)
    b.room(sx0 + 1, 1, sz0 + 1, sx1 - 1, 3, sz1 - 1)
    for x in range(sx0 + 2, sx1, 2):
        b.fill(x, 1, sz0 + 1, x, 1, sz0 + 2, "spruce_fence")
    for x in range(sx0 + 1, sx1):
        b.set(x, 1, sz0 + 1, "hay_block", axis="y") if x % 2 else None
    hay_hip(b, sx0 - 1, sx1 + 1, sz0 - 1, sz1 + 1, 4)
    b.attic(sx0 + 1, sx1 - 1, sz0 + 1, sz1 - 1, 4)
    # remount corral
    fence_ring(b, 2, 2, 9, 9, mat="oak_fence", gate=(6, 9))
    b.fill(3, 0, 3, 8, 0, 8, "coarse_dirt")
    b.set(4, 1, 4, "hay_block", axis="y"), b.set(4, 2, 4, "hay_block", axis="y"), b.set(5, 1, 4, "hay_block", axis="y")
    b.set(7, 1, 7, "cauldron")
    # watchtower: four log legs, a platform with a little roof, a ladder, a signal pole with a tar barrel
    wx, wz = 24, 4
    for (dx, dz) in ((0, 0), (3, 0), (0, 3), (3, 3)):
        b.fill(wx + dx, 1, wz + dz, wx + dx, 11, wz + dz, "spruce_log", axis="y")
    for y in (4, 8):
        b.fill(wx, y, wz, wx + 3, y, wz, "spruce_fence")
        b.fill(wx, y, wz + 3, wx + 3, y, wz + 3, "spruce_fence")
    b.fill(wx, 10, wz, wx + 3, 10, wz + 3, "spruce_planks")
    for x in range(wx, wx + 4):
        b.set(x, 11, wz, "spruce_fence") if x not in (wx, wx + 3) else None
        b.set(x, 11, wz + 3, "spruce_fence") if x not in (wx, wx + 3) else None
    b.set(wx, 11, wz + 1, "spruce_fence"), b.set(wx, 11, wz + 2, "spruce_fence")
    b.set(wx + 3, 11, wz + 1, "spruce_fence"), b.set(wx + 3, 11, wz + 2, "spruce_fence")
    for (dx, dz) in ((0, 0), (3, 0), (0, 3), (3, 3)):
        b.set(wx + dx, 12, wz + dz, "spruce_fence")
    hay_hip(b, wx, wx + 3, wz, wz + 3, 13)
    b.set(wx + 1, 10, wz + 1, "air")
    b.fill(wx + 1, 1, wz + 1, wx + 1, 9, wz + 1, "air")
    b.set(wx, 1, wz + 1, "spruce_log", axis="y")
    for y in range(1, 11):
        b.set(wx + 1, y, wz + 1, "ladder", facing="east", waterlogged=False)
    b.fill(wx, 1, wz + 1, wx, 10, wz + 1, "spruce_planks")
    for y in range(1, 17):
        b.set(wx + 5, y, wz, "spruce_fence") if y < 16 else b.set(wx + 5, y, wz, "barrel", facing="up", open=False)
    b.fill(wx + 5, 0, wz, wx + 5, 0, wz, "cobblestone")
    # hay rick, a well, a cart
    for (x, z) in ((14, 13), (15, 13), (14, 14)):
        b.set(x, 1, z, "hay_block", axis="y")
    b.set(15, 1, 14, "hay_block", axis="y"), b.set(14, 2, 13, "hay_block", axis="y")
    b.fill(18, 0, 15, 18, 0, 15, "water")
    for (x, z) in ((17, 15), (19, 15), (18, 14), (18, 16)):
        b.set(x, 1, z, "cobblestone_wall")
        b.set(x, 0, z, "cobblestone")
    b.set(17, 2, 15, "spruce_fence"), b.set(17, 3, 15, "spruce_fence")
    return b


# ---------------------------------------------------------------- Swedish: bruk

def falu_house(b, x0, z0, w, d, H=4, roof="deepslate_tile", trim="quartz_block", storeys=1):
    x1, z1 = x0 + w - 1, z0 + d - 1
    shell(b, x0, z0, x1, z1, H, "mangrove_planks", storeys=storeys, ground_floor="spruce_planks",
          base="cobblestone", ladder_at=(x1 - 1, z0 + 1))
    for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
        b.fill(x, 2, z, x, H, z, trim)
    for x in range(x0 + 2, x1 - 1, 3):
        for zz in (z0, z1):
            for s in range(storeys):
                gpane(b, x, 4 * s + 2, zz)
                b.set(x, 4 * s + 3, zz, trim)
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat=roof, gable="mangrove_planks")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    return x1, z1


def bruk_ironworks():
    """A Swedish bruk (Forsmark, Lövstabruk, Engelsberg): the stone blast furnace (masugn) with its falu-red timber
    charging house on the hillside, the hammer forge on the stream with its waterwheel and chimney, a row of falu-red
    workers' cottages with white corners, the brukspatron's manor in yellow, and a smouldering charcoal stack."""
    b = site(32, 26, 22, ground="grass_block")
    # the stream on the west, a mill race
    for z in range(1, 25):
        b.set(2, 0, z, "water")
        b.set(1, 0, z, "stone")
        b.set(3, 0, z, "stone")
    b.set(2, 0, 0, "stone"), b.set(2, 0, 25, "stone")
    # masugn: a tapering square stone stack with the tapping arch and a red charging house beside it
    mx, mz = 12, 9
    for y in range(1, 13):
        r = 3 if y < 5 else 2 if y < 10 else 1
        b.fill(mx - r, y, mz - r, mx + r, y, mz + r, "cobblestone" if y % 3 else "stone")
    b.fill(mx - 3, 0, mz - 3, mx + 3, 0, mz + 3, "stone")
    b.air(mx, 1, mz + 1, mx, 2, mz + 3)
    b.set(mx, 1, mz, "blast_furnace", facing="south", lit=True)
    b.set(mx, 3, mz + 3, "stone_bricks")
    b.opening(mx, 1, mz + 3, mx, 2, mz + 3)
    b.set(mx, 13, mz, "campfire", lit=True, signal_fire=False, facing="south", waterlogged=False)
    b.fill(mx - 1, 12, mz - 1, mx + 1, 12, mz + 1, "cobblestone")
    b.set(mx, 12, mz, "cobblestone")
    falu_house(b, 9, 0, 7, 5, H=8, storeys=2)                      # the charging house (kolhus) up the slope
    b.air(10, 1, 4, 10, 2, 4)
    door(b, 10, 1, 4, "south", wood="spruce")
    b.fill(12, 9, 5, 12, 9, 7, "spruce_planks")                      # the charging bridge onto the furnace top
    for z in (5, 6):
        b.set(11, 10, z, "spruce_fence"), b.set(13, 10, z, "spruce_fence")
    b.fill(12, 1, 5, 12, 8, 5, "spruce_log", axis="y")
    # hammer forge on the stream: a red timber smithy with a big chimney and the wheel
    hx0, hz0 = 5, 14
    falu_house(b, hx0, hz0, 9, 6, H=5)
    b.air(hx0 + 4, 1, hz0 + 5, hx0 + 4, 2, hz0 + 5)
    door(b, hx0 + 4, 1, hz0 + 5, "south", wood="spruce")
    b.fill(hx0, 1, hz0 + 2, hx0, 2, hz0 + 3, "air")                 # the wheel shaft through the wall
    b.set(hx0, 1, hz0 + 2, "mangrove_planks")
    for dz in range(-2, 3):
        for dy in range(-2, 3):
            if 2 <= dz * dz + dy * dy <= 5:
                b.set(3, 3 + dy, hz0 + 3 + dz, "stripped_spruce_log", axis="x")
    b.set(3, 3, hz0 + 3, "spruce_planks"), b.set(4, 3, hz0 + 3, "stripped_spruce_log", axis="x")
    b.set(hx0 + 2, 1, hz0 + 2, "anvil", facing="east")
    b.set(hx0 + 5, 1, hz0 + 2, "anvil", facing="east")
    b.set(hx0 + 6, 1, hz0 + 1, "blast_furnace", facing="south", lit=True)
    chimney(b, hx0 + 6, hz0 + 1, 2, 11, mat="stone_bricks")
    # workers' row (bruksgata): three red cottages with white corners
    for x0 in (16, 22):
        falu_house(b, x0, 18, 5, 5, H=3)
        door(b, x0 + 2, 1, 22, "south", wood="spruce")
        bed(b, x0 + 1, 1, 20, "north", "blue")
        b.set(x0 + 3, 1, 19, "furnace", facing="south", lit=False)
        chimney(b, x0 + 3, 20, 5, 7, mat="bricks")
    b.fill(15, 0, 23, 28, 0, 24, "gravel")
    # the manor: yellow with white corners and a black hipped (säteri) roof
    mx0, mx1, mz0, mz1 = 21, 29, 3, 10
    shell(b, mx0, mz0, mx1, mz1, 8, "yellow_terracotta", floor="oak_planks", storeys=2, base="stone_bricks",
          ladder_at=(mx1 - 1, mz0 + 1))
    for (x, z) in ((mx0, mz0), (mx1, mz0), (mx0, mz1), (mx1, mz1)):
        b.fill(x, 2, z, x, 8, z, "quartz_block")
    for zz in (mz0, mz1):
        for x in range(mx0 + 2, mx1 - 1, 2):
            for y in (2, 6):
                gpane(b, x, y, zz), gpane(b, x, y + 1, zz)
                b.set(x, y + 2, zz, "quartz_block")
    hip_roof(b, mx0 - 1, mx1 + 1, mz0 - 1, mz1 + 1, 9, mat="deepslate_tile")
    b.attic(mx0 + 1, mx1 - 1, mz0 + 1, mz1 - 1, 9)
    b.air(25, 1, mz1, 25, 2, mz1)
    door(b, 25, 1, mz1, "south", wood="dark_oak")
    pediment(b, 23, 27, 9, mz1 + 1, "quartz", "quartz_block")
    b.fill(23, 9, mz1, 27, 9, mz1, "quartz_block")
    for x in (23, 27):
        chimney(b, x, 6, 9, 13, mat="white_terracotta")
    table(b, 25, 5, 6, "oak"), b.set(22, 5, 4, "bookshelf"), b.set(22, 1, 4, "bookshelf")
    # the charcoal stack (kolmila): a turf-covered mound
    for (r, y) in ((3, 1), (2, 2), (1, 3)):
        for x in range(19 - r, 20 + r):
            for z in range(14 - r, 15 + r):
                if (x - 19) ** 2 + (z - 14) ** 2 <= r * r + 1:
                    b.set(x, y, z, "coarse_dirt" if y < 3 else "podzol")
    b.set(19, 4, 14, "campfire", lit=True, signal_fire=True, facing="south", waterlogged=False)
    for (x, z) in ((25, 13), (26, 13), (25, 14)):
        b.set(x, 1, z, "spruce_log", axis="x")
    b.set(26, 1, 14, "raw_iron_block")
    return b


# ---------------------------------------------------------------- Ottoman: hamam

def hamam():
    """An Ottoman double-dome hamam (Cagaloglu, the Cemberlitas, the Bursa baths): walls of alternating stone and
    brick courses, a big lead-covered dome over the entrance hall (camekan) with its wooden galleries and fountain,
    the warm room, and the hot room (sicaklik) under a dome studded with glass oculi round the marble navel stone,
    small domes over the bathing cells, the furnace chimney at the back."""
    b = site(21, 22, 20, ground="smooth_sandstone")
    lead = "polished_andesite"
    x0, x1 = 2, 18

    def cloisonne(x0_, z0_, x1_, z1_, H):
        shell(b, x0_, z0_, x1_, z1_, H, "smooth_sandstone", ground_floor="smooth_quartz", base="stone_bricks")
        for y in range(2, H + 1, 2):
            b.walls(x0_, y, z0_, x1_, y, z1_, "bricks")
            b.air(x0_ + 1, y, z0_ + 1, x1_ - 1, y, z1_ - 1)
    # hot room (back): square under a glass-studded dome, small domes on the corners
    hz0, hz1 = 2, 10
    cloisonne(x0 + 2, hz0, x1 - 2, hz1, 5)
    b.fill(x0 + 2, 6, hz0, x1 - 2, 6, hz1, "smooth_sandstone")
    cx = (x0 + x1) // 2
    dome(b, cx, (hz0 + hz1) // 2, 7, 4, lead, glass_every=4)
    for (x, z) in ((x0 + 3, hz0 + 1), (x1 - 3, hz0 + 1), (x0 + 3, hz1 - 1), (x1 - 3, hz1 - 1)):
        dome(b, x, z, 7, 1, lead, glass_every=2, finial=None)
    b.fill(cx - 1, 1, 5, cx + 1, 1, 7, "smooth_quartz_slab", type="bottom", waterlogged=False)   # navel stone
    b.set(cx, 1, 6, "smooth_quartz")
    for (x, z) in ((x0 + 3, hz0 + 1), (x1 - 3, hz0 + 1), (x0 + 3, hz1 - 1), (x1 - 3, hz1 - 1)):
        b.set(x, 1, z, "water_cauldron", level=3)
    hang_lantern(b, cx, 4, 4), hang_lantern(b, cx, 4, 8)
    chimney(b, cx, 1, 1, 11, mat="bricks")
    # warm room: a low vaulted passage with a small dome
    wz0, wz1 = hz1, hz1 + 3
    cloisonne(x0 + 4, wz0, x1 - 4, wz1, 4)
    b.fill(x0 + 4, 5, wz0, x1 - 4, 5, wz1, "smooth_sandstone")
    dome(b, cx, wz0 + 2, 6, 1, lead, glass_every=2, finial=None)
    b.air(cx - 1, 1, wz0, cx + 1, 3, wz0)
    # camekan: the big entrance hall, square, a drum with windows and a large lead dome
    cz0, cz1 = wz1, 19
    cloisonne(x0, cz0, x1, cz1, 8)
    b.air(cx - 1, 1, cz0, cx + 1, 3, cz0)
    for zz in (cz1,):
        for x in range(x0 + 2, x1 - 1, 3):
            if abs(x - cx) > 1:
                for k in range(2):
                    gpane(b, x, 5 + k, zz)
                stairs(b, x, 7, zz, "sandstone", "north", half="top")
    for z in range(cz0 + 2, cz1 - 1, 3):
        for xx in (x0, x1):
            gpane(b, xx, 5, z, False), gpane(b, xx, 6, z, False)
    b.fill(x0, 9, cz0, x1, 9, cz1, "smooth_sandstone")
    ccz = (cz0 + cz1) // 2
    for y in (10, 11):                                                     # octagonal drum
        for x in range(cx - 5, cx + 6):
            for z in range(ccz - 5, ccz + 6):
                d2 = (x - cx) ** 2 + (z - ccz) ** 2
                if 16 <= d2 <= 27:
                    b.set(x, y, z, "glass" if y == 11 and (x + z) % 3 == 0 else "smooth_sandstone")
                elif d2 < 16:
                    b.set(x, y, z, "smooth_sandstone")
    dome(b, cx, ccz, 12, 5, lead, finial="lightning_rod")
    # the portal: a pointed arch in a raised stone frame, the entrance porch
    for y in range(1, 9):
        for x in range(cx - 2, cx + 3):
            b.set(x, y, cz1, "smooth_quartz" if y > 0 else "smooth_quartz")
    b.air(cx - 1, 1, cz1, cx + 1, 3, cz1)
    b.set(cx - 1, 3, cz1, "smooth_quartz_stairs", facing="east", half="top", shape="straight", waterlogged=False)
    b.set(cx + 1, 3, cz1, "smooth_quartz_stairs", facing="west", half="top", shape="straight", waterlogged=False)
    door(b, cx, 1, cz1, "south", wood="dark_oak")
    b.set(cx, 3, cz1, "air")
    b.set(cx, 4, cz1, "chiseled_quartz_block")
    b.opening(cx - 1, 1, cz1, cx + 1, 3, cz1)
    for x in range(cx - 3, cx + 4):
        slab(b, x, 9, cz1 + 1, "smooth_quartz")
    # inside the camekan: a marble fountain, raised wooden platforms (sofas) with cushions, a gallery
    b.fill(cx - 1, 1, ccz - 1, cx + 1, 1, ccz + 1, "smooth_quartz")
    b.set(cx, 1, ccz, "water_cauldron", level=3)
    b.set(cx, 2, ccz, "air")
    for z in range(cz0 + 1, cz1):
        for xx in (x0 + 1, x0 + 2, x1 - 1, x1 - 2):
            slab(b, xx, 1, z, "dark_oak", top=False)
    for z in range(cz0 + 1, cz1, 2):
        b.set(x0 + 1, 2, z, "air")
    for x in range(x0 + 1, x1):
        for zz in (cz0 + 1,):
            slab(b, x, 5, zz, "dark_oak", top=True)
    hang_lantern(b, cx, 8, ccz - 3), hang_lantern(b, cx, 8, ccz + 3)
    return b


# ---------------------------------------------------------------- South American: estancia

def estancia():
    """A pampas estancia of the 1860s (Buenos Aires province, the Banda Oriental): the whitewashed casco, long and
    low under a red tile roof, with a gallery on posts all along the front and a square mirador tower; the
    galpon (shearing shed), the corrals of posts and rails, the well (aljibe) and the lone ombu tree."""
    b = site(32, 28, 18, ground="grass_block")
    white, tile = "white_concrete", "granite"
    x0, x1, z0, z1, H = 2, 20, 3, 9, 4
    shell(b, x0, z0, x1, z1, H, white, ground_floor="bricks", base="white_terracotta")
    for x in range(x0 + 2, x1 - 1, 3):
        for zz in (z0, z1):
            gpane(b, x, 2, zz), gpane(b, x, 3, zz)
            b.set(x, 2, zz + (1 if zz == z1 else -1), "iron_bars")
            b.set(x, 3, zz + (1 if zz == z1 else -1), "iron_bars") if zz == z0 else None
    for x in range(x0 + 2, x1 - 1, 3):
        b.set(x, 2, z1 + 1, "air")
    # the gallery
    for x in range(x0 - 1, x1 + 2):
        for z in range(z1 + 1, z1 + 4):
            b.set(x, 0, z, "bricks")
    for x in range(x0 - 1, x1 + 2, 3):
        b.fill(x, 1, z1 + 3, x, 3, z1 + 3, "stripped_oak_log", axis="y")
    for x in range(x0 - 1, x1 + 2):
        b.set(x, 3, z1 + 3, "stripped_oak_log", axis="x") if (x - x0 + 1) % 3 else None
        slab(b, x, 3, z1 + 3, "oak", top=True) if (x - x0 + 1) % 3 else None
        stairs(b, x, 4, z1 + 3, tile, "north")
        stairs(b, x, 4, z1 + 2, tile, "north")
        stairs(b, x, 5, z1 + 1, tile, "north")
    hip_roof(b, x0 - 1, x1 + 1, z0 - 1, z1, H + 1, mat=tile)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    for d_x in (6, 14):
        b.air(d_x, 1, z1, d_x, 2, z1)
        door(b, d_x, 1, z1, "south", wood="dark_oak")
    b.fill(x0 + 5, 1, z0 + 1, x0 + 5, 3, z1 - 1, white)                 # rooms in a row
    b.fill(x0 + 12, 1, z0 + 1, x0 + 12, 3, z1 - 1, white)
    b.set(x0 + 5, 1, z0 + 3, "air"), b.set(x0 + 5, 2, z0 + 3, "air")
    b.set(x0 + 12, 1, z0 + 3, "air"), b.set(x0 + 12, 2, z0 + 3, "air")
    bed(b, x0 + 1, 1, z0 + 2, "north", "white"), bed(b, x1 - 1, 1, z0 + 2, "north", "white")
    table(b, 10, 1, 6, "oak"), chair(b, 10, 1, 7, "south", "oak"), b.set(x0 + 7, 1, z0 + 1, "furnace", facing="south")
    hang_lantern(b, 10, 3, 5)
    # the mirador: a square tower at the west end with a lookout and a tiled cap
    mx0, mx1, mz0, mz1 = x0, x0 + 3, z0, z0 + 3
    b.walls(mx0, H + 1, mz0, mx1, H + 5, mz1, white)
    b.air(mx0 + 1, H + 1, mz0 + 1, mx1 - 1, H + 5, mz1 - 1)
    b.fill(mx0 + 1, H, mz0 + 1, mx1 - 1, H, mz1 - 1, "spruce_planks")
    b.set(mx0 + 1, H, mz0 + 1, "air")
    ladder(b, mx0 + 1, 1, H + 3, mz0 + 1, "south")
    b.fill(mx0 + 1, H, mz0 + 2, mx1 - 1, H, mz0 + 2, "spruce_planks")
    for (x, z) in ((mx0 + 1, mz1), (mx0 + 2, mz1), (mx1, mz0 + 1), (mx1, mz0 + 2), (mx0, mz0 + 1), (mx0, mz0 + 2)):
        b.set(x, H + 4, z, "iron_bars")
        b.set(x, H + 3, z, "iron_bars")
    hip_roof(b, mx0 - 1, mx1 + 1, mz0 - 1, mz1 + 1, H + 6, mat=tile)
    b.room(mx0 + 1, H + 1, mz0 + 1, mx1 - 1, H + 5, mz1 - 1)
    # galpon: a long brick shed with a corrugated roof (spruce, then iron)
    gx0, gx1, gz0, gz1 = 22, 30, 2, 10
    shell(b, gx0, gz0, gx1, gz1, 4, "bricks", ground_floor="coarse_dirt")
    gable_roof_z(b, gx0 - 1, gx1 + 1, gz0 - 1, gz1 + 1, 5, mat="deepslate_tile",
                 gable="bricks")
    b.attic(gx0 + 1, gx1 - 1, gz0 + 1, gz1 - 1, 5)
    b.air(25, 1, gz1, 27, 3, gz1)
    b.opening(25, 1, gz1, 27, 3, gz1)
    for z in range(gz0 + 1, gz1, 2):
        b.set(gx0 + 1, 1, z, "white_wool"), b.set(gx1 - 1, 1, z, "hay_block", axis="y")
    # the corrals: post-and-rail rings
    for (cx0, cz0, cx1, cz1, gx) in ((3, 16, 13, 25, 8), (16, 16, 29, 25, 22)):
        b.fill(cx0 + 1, 0, cz0 + 1, cx1 - 1, 0, cz1 - 1, "coarse_dirt")
        for x in range(cx0, cx1 + 1):
            b.set(x, 1, cz0, "oak_fence"), b.set(x, 1, cz1, "oak_fence")
        for z in range(cz0, cz1 + 1):
            b.set(cx0, 1, z, "oak_fence"), b.set(cx1, 1, z, "oak_fence")
        b.set(gx, 1, cz0, "oak_fence_gate", facing="north", open=False, powered=False, in_wall=False)
        b.set(gx, 2, cz0, "air")
    b.set(7, 1, 19, "water_cauldron", level=3), b.set(20, 1, 20, "hay_block", axis="y")
    b.set(21, 1, 20, "hay_block", axis="y"), b.set(20, 2, 20, "hay_block", axis="y")
    # the ombu: a fat trunk and a wide crown
    ox, oz = 27, 13
    b.fill(ox - 1, 1, oz, ox, 3, oz, "jungle_log", axis="y")
    tree(b, ox, 1, oz, kind="jungle", height=5, radius=3, top=2)
    # aljibe (well)
    b.set(15, 0, 13, "water")
    for (x, z) in ((14, 13), (16, 13), (15, 12), (15, 14), (14, 12), (16, 12), (14, 14), (16, 14)):
        b.set(x, 1, z, "white_concrete")
        b.set(x, 0, z, "bricks")
    b.set(14, 2, 13, "iron_bars"), b.set(16, 2, 13, "iron_bars"), b.set(14, 3, 13, "iron_bars"),
    b.set(16, 3, 13, "iron_bars")
    b.fill(14, 4, 13, 16, 4, 13, "iron_bars")
    b.fill(0, 0, 26, 31, 0, 27, "dirt_path")
    return b


# ---------------------------------------------------------------- Chinese: Jiangnan Arsenal

def jiangnan_arsenal():
    """The Kiangnan Arsenal at Shanghai (1865), Zeng Guofan's and Li Hongzhang's self-strengthening works: long
    grey-brick workshop halls in the foreign manner with round-arched windows and tiled gable roofs, the tall brick
    chimney of the engine house, all behind a Chinese gatehouse of red columns under a tiled roof with upturned
    eaves and the name board."""
    b = site(32, 26, 26, ground="stone_bricks")
    grey = "tuff_bricks"
    # boundary wall (grey brick with a tile coping)
    for x in range(0, 32):
        for z in (0, 25):
            if z == 25 and 13 <= x <= 18:
                continue
            b.set(x, 1, z, grey), b.set(x, 2, z, grey)
            slab(b, x, 3, z, "deepslate_tile")
    for z in range(0, 26):
        for x in (0, 31):
            b.set(x, 1, z, grey), b.set(x, 2, z, grey)
            slab(b, x, 3, z, "deepslate_tile")
    # the gatehouse: red columns, a white wall, a hipped tile roof with upturned eaves, name board
    gx0, gx1, gz0, gz1 = 12, 19, 21, 25
    b.fill(gx0, 0, gz0, gx1, 0, gz1, "smooth_stone")
    for x in (gx0, gx1):
        b.fill(x, 1, gz0, x, 4, gz1, grey)
    for x in (gx0 + 1, gx0 + 3, gx1 - 3, gx1 - 1):
        for z in (gz0, gz1):
            b.fill(x, 1, z, x, 4, z, "red_terracotta")
    b.fill(gx0, 5, gz0, gx1, 5, gz1, "dark_oak_planks")
    upturned(b, gx0 - 1, gx1 + 1, gz0 - 1, gz1 + 1, 6, "deepslate_tile")
    b.fill(14, 4, gz1, 17, 4, gz1, "black_concrete")
    b.set(15, 4, gz1 + 0, "gold_block"), b.set(16, 4, gz1, "gold_block")
    for x in (13, 18):
        hang_lantern(b, x, 3, gz1)
    b.opening(gx0 + 1, 1, gz0, gx1 - 1, 3, gz1)
    for x, z in ((11, 24), (20, 24)):
        b.set(x, 1, z, "stone_bricks")
        b.set(x, 2, z, "chiseled_stone_bricks")
    # workshops: two long halls, round-arched windows, tiled gable roofs
    for (x0, z0, x1, z1) in ((2, 2, 21, 9), (2, 12, 10, 19)):
        shell(b, x0, z0, x1, z1, 6, grey, base="stone_bricks")
        if x1 - x0 > z1 - z0:
            for zz, out in ((z1, 1), (z0, -1)):
                for x in range(x0 + 2, x1 - 1, 3):
                    for k in range(3):
                        gpane(b, x, 2 + k, zz)
                    stairs(b, x, 5, zz, "stone_brick", "north" if out > 0 else "south", half="top")
            gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 7, mat="deepslate_tile", gable=grey)
            b.air(11, 1, z1, 12, 3, z1)
            b.opening(11, 1, z1, 12, 3, z1)
        else:
            for xx in (x0, x1):
                for z in range(z0 + 2, z1 - 1, 3):
                    for k in range(3):
                        gpane(b, xx, 2 + k, z, False)
            gable_roof_z(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 7, mat="deepslate_tile", gable=grey)
            b.air(6, 1, z1, 6, 2, z1)
            door(b, 6, 1, z1, "south", wood="dark_oak")
        b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 7)
    for x in range(4, 20, 3):                                       # rifle shop: lathes and benches
        b.set(x, 1, 4, "smithing_table"), b.set(x, 1, 7, "grindstone", face="floor", facing="north")
    for z in (14, 16):
        b.set(4, 1, z, "anvil", facing="north"), b.set(8, 1, z, "blast_furnace", facing="west", lit=True)
    hang_lantern(b, 7, 4, 6), hang_lantern(b, 16, 4, 6), hang_lantern(b, 6, 4, 15)
    # engine and boiler house, its chimney
    ex0, ex1, ez0, ez1 = 22, 28, 2, 9
    shell(b, ex0, ez0, ex1, ez1, 7, "bricks", base="stone_bricks")
    for zz in (ez1,):
        for x in (24, 26):
            for k in range(3):
                gpane(b, x, 2 + k, zz)
            stairs(b, x, 5, zz, "brick", "north", half="top")
    door(b, 25, 1, ez1, "south", wood="dark_oak")
    gable_roof_z(b, ex0 - 1, ex1 + 1, ez0 - 1, ez1 + 1, 8, mat="deepslate_tile", gable="bricks")
    b.attic(ex0 + 1, ex1 - 1, ez0 + 1, ez1 - 1, 8)
    b.set(23, 1, 4, "blast_furnace", facing="south", lit=True), b.set(27, 1, 4, "blast_furnace", facing="south", lit=True)
    b.fill(24, 1, 6, 26, 2, 6, "iron_block")
    chimney(b, 29, 2, 1, 23, mat="bricks", big=True)
    # proof butts and cannon in the yard
    b.fill(14, 1, 13, 18, 2, 13, "coarse_dirt")
    b.fill(14, 0, 14, 18, 0, 19, "gravel")
    for x in (20, 23):
        b.set(x, 1, 16, "polished_blackstone_wall"), b.set(x, 1, 17, "anvil", facing="north")
    return b


# ---------------------------------------------------------------- American: grain elevator

def grain_elevator():
    """A Chicago or Buffalo grain elevator of the 1870s: a tall timber house clad in weathered boards, the bins
    inside, a headhouse with its cupola on top for the legs and scales, a wagon shed with the receiving pit along
    one side, the railroad siding with a boxcar under the loading spouts."""
    b = site(22, 20, 34, ground="gravel")
    wall, trim = "spruce_planks", "stripped_spruce_log"
    x0, x1, z0, z1, H = 2, 12, 2, 13, 20
    shell(b, x0, z0, x1, z1, H, wall, floor="spruce_planks", storeys=5, base="stone_bricks", ladder_at=(x0 + 1, z0 + 1))
    for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
        b.fill(x, 2, z, x, H, z, trim, axis="y")
    for y in range(4, H + 1, 4):
        b.fill(x0, y, z1, x1, y, z1, "dark_oak_planks")
        b.fill(x1, y, z0, x1, y, z1, "dark_oak_planks")
    for x in (4, 7, 10):
        for y in (6, 14):
            gpane(b, x, y, z1)
    for z in (5, 10):
        for y in (6, 10, 18):
            gpane(b, x1, y, z, False)
    for zz in (z1,):
        b.fill(x0 + 2, 1, zz, x0 + 4, 1, zz, wall)
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat="dark_oak", gable=wall)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    # headhouse astride the ridge, its own gable roof and a cupola
    hx0, hx1, hz0, hz1 = 5, 9, 5, 10
    top = H + 1 + (z1 - z0 + 3) // 2
    b.walls(hx0, top - 3, hz0, hx1, top + 3, hz1, wall)
    b.air(hx0 + 1, top - 2, hz0 + 1, hx1 - 1, top + 3, hz1 - 1)
    for (x, z) in ((hx0, hz0), (hx1, hz0), (hx0, hz1), (hx1, hz1)):
        b.fill(x, top - 3, z, x, top + 3, z, trim, axis="y")
    gpane(b, 7, top + 1, hz1), gpane(b, hx1, top + 1, 7, False)
    gable_roof(b, hx0 - 1, hx1 + 1, hz0 - 1, hz1 + 1, top + 4, mat="dark_oak", gable=wall)
    cy = top + 4 + (hz1 - hz0 + 3) // 2
    b.fill(6, cy - 1, 7, 8, cy + 1, 8, wall)
    b.fill(7, cy, 7, 7, cy, 8, "glass")
    stair_ring(b, 5, 9, 6, 9, cy + 2, "dark_oak")
    b.fill(6, cy + 2, 7, 8, cy + 2, 8, "dark_oak_planks")
    for x in (6, 7, 8):
        for z in (7, 8):
            slab(b, x, cy + 3, z, "dark_oak")
    b.set(7, cy + 4, 7, "lightning_rod", facing="up", powered=False, waterlogged=False) if not solid_at(b, 7, cy + 4, 7) else None
    # the bins: hay (grain) inside
    for y in (1, 2):
        for x in range(4, 11, 2):
            b.set(x, y, 4, "hay_block", axis="y")
    for x in (4, 6):
        b.set(x, 1, z1 - 2, "octocraft:supply_crate")
    hang_lantern(b, 7, 3, 8), hang_lantern(b, 7, 7, 8)
    b.air(7, 1, z1, 8, 3, z1)
    b.opening(7, 1, z1, 8, 3, z1)
    door(b, 10, 1, z1, "south", wood="spruce")
    # wagon shed on the west side with the receiving pit
    b.fill(0, 0, 14, 12, 0, 19, "gravel")
    for x in (2, 6, 10):
        b.fill(x, 1, 17, x, 3, 17, "spruce_fence")
    for x in range(1, 13):
        stairs(b, x, 4, 18, "spruce", "north")
        b.set(x, 4, 17, "spruce_planks")
        stairs(b, x, 5, 16, "spruce", "north")
        b.set(x, 4, 16, "spruce_planks")
    for x in range(1, 13):
        b.set(x, 4, 14, "spruce_planks"), b.set(x, 4, 15, "spruce_planks")
    b.set(7, 0, 15, "iron_block")
    # railroad siding on the east, a boxcar under the spouts
    for z in range(0, 20):
        b.set(15, 0, z, "gravel"), b.set(16, 0, z, "gravel"), b.set(17, 0, z, "gravel")
    track_z(b, 16, 0, 19)
    b.fill(15, 2, 5, 17, 4, 11, "red_terracotta")
    b.fill(15, 5, 5, 17, 5, 11, "dark_oak_slab", type="bottom", waterlogged=False)
    for z in (5, 11):
        b.set(15, 1, z, "polished_blackstone"), b.set(17, 1, z, "polished_blackstone")
    for z in (6, 10):
        b.set(14, 1, z, "air")
    for x in (13, 14):                                              # the loading spouts
        b.set(x, 10, 7, "hopper", facing="down", enabled=True)
    b.fill(13, 10, 7, 14, 10, 7, "spruce_planks")
    b.set(14, 9, 7, "chain", axis="y", waterlogged=False), b.set(14, 8, 7, "chain", axis="y", waterlogged=False)
    b.set(14, 7, 7, "chain", axis="y", waterlogged=False), b.set(14, 6, 7, "chain", axis="y", waterlogged=False)
    for z in range(1, 20, 6):
        b.set(19, 1, z, "spruce_fence"), b.set(19, 2, z, "spruce_fence")
    return b


# ---------------------------------------------------------------- Austrian: Kaffeehaus

def kaffeehaus():
    """A Vienna coffee house of the Biedermeier and Ringstrasse years (Cafe Griensteidl, Cafe Central, Sperl):
    the cafe filling the ground floor of a stucco block behind tall arched windows with dark wood frames and a
    striped awning, Thonet chairs at marble tables, the billiard table, newspapers on their holders; the
    Schanigarten on the pavement; flats above with white window surrounds under a tiled roof."""
    b = site(15, 16, 22, ground="polished_andesite")
    wall, trim = "yellow_terracotta", "smooth_quartz"
    x0, x1, z0, z1, H = 1, 13, 1, 10, 12
    shell(b, x0, z0, x1, z1, H, wall, floor="oak_planks", storeys=3, base="polished_andesite", ladder_at=(x1 - 1, z0 + 1))
    b.fill(x0, 1, z1, x1, 4, z1, "white_terracotta")                  # the cafe front
    b.fill(x0, 4, z1, x1, 4, z1, trim)
    b.fill(x0, 8, z1, x1, 8, z1, trim)
    for x in range(x0 + 1, x1, 2):                                      # tall arched cafe windows
        if x == 7:
            continue
        for k in range(3):
            gpane(b, x, 1 + k, z1)
        b.set(x, 1, z1, "dark_oak_planks")
    for x in range(x0 + 2, x1, 2):
        b.fill(x, 1, z1, x, 3, z1, "dark_oak_planks") if x != 7 and x not in (2, 12) else None
    b.set(7, 1, z1, "air")
    door(b, 7, 1, z1, "south", wood="dark_oak")
    b.set(7, 3, z1, "glass_pane")
    for x in range(x0, x1 + 1):                                         # the awning
        wall_banner(b, x, 4, z1 + 1, "red" if x % 2 else "white", "south")
    for x in range(x0 + 2, x1 - 1, 3):                                  # flats: windows with surrounds
        for y in (5, 9):
            gpane(b, x, y + 1, z1), gpane(b, x, y + 2, z1)
            b.set(x, y + 3, z1, trim)
            slab(b, x, y, z1 + 1, "smooth_quartz", top=True)
            stairs(b, x, y + 3, z1 + 1, "smooth_quartz", "north", half="top")
    for z in range(z0 + 2, z1 - 1, 3):
        for xx in (x0, x1):
            for y in (2, 6, 10):
                gpane(b, xx, y, z, False), gpane(b, xx, y + 1, z, False)
    for x in range(x0, x1 + 1):
        stairs(b, x, H, z1 + 1, "smooth_quartz", "north", half="top")
    hip_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat="deepslate_tile")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    for (x, z) in ((3, 4), (11, 4)):
        chimney(b, x, z, H + 1, H + 6, mat="white_terracotta", cap="brick_slab")
    # the cafe: marble tables with bentwood chairs, the billiard table, the counter, newspapers
    b.fill(x0 + 1, 0, z0 + 1, x1 - 1, 0, z1 - 1, "polished_diorite")
    for (x, z) in ((3, 8), (6, 6), (9, 8), (11, 6)):
        b.set(x, 1, z, "dark_oak_fence")
        b.set(x, 2, z, "white_carpet")
        chair(b, x - 1, 1, z, "west", "dark_oak")
        chair(b, x + 1, 1, z, "east", "dark_oak") if x + 1 < x1 else None
    b.fill(3, 1, 3, 5, 1, 4, "dark_oak_planks")                         # billiard table
    b.fill(3, 2, 3, 5, 2, 4, "green_carpet")
    for x in range(8, 12):
        b.set(x, 1, 2, "dark_oak_planks")
        b.set(x, 2, 2, "white_carpet")
    b.set(9, 3, 2, "air")
    b.set(10, 1, 3, "air")
    b.set(2, 1, 9, "lectern", facing="east", has_book=True, powered=False)
    hang_lantern(b, 4, 3, 6), hang_lantern(b, 10, 3, 6)
    for y in (5, 9):
        bed(b, 2, y, 3, "north", "white"), table(b, 7, y, 6, "oak"), b.set(4, y, 2, "bookshelf")
        hang_lantern(b, 7, y + 2, 4)
    # the Schanigarten: tables on the pavement behind planters
    for x in (2, 5, 9, 12):
        b.set(x, 1, 13, "dark_oak_fence")
        b.set(x, 2, 13, "white_carpet")
        chair(b, x - 1, 1, 13, "west", "dark_oak") if x - 1 not in (4, 8, 11) else None
    for x in range(1, 14):
        if x in (6, 7, 8):
            continue
    for x in (1, 4, 10, 13):
        b.set(x, 1, 15, "spruce_planks")
        b.set(x, 2, 15, "azalea_leaves", persistent=True, distance=1, waterlogged=False)
    lamp_post(b, 0, 1, 12, post="polished_blackstone_wall")
    lamp_post(b, 14, 1, 12, post="polished_blackstone_wall")
    return b


# ---------------------------------------------------------------- Spanish: Real Fabrica de Tabacos, Seville

def tobacco_factory():
    """The Real Fabrica de Tabacos, Seville (1728-1770): a long two-storey block of golden stone, regular windows with
    iron grilles on a plinth, a balustrade with urns along the roof, the corner pavilions raised, and the baroque
    portal in the middle rising above the cornice in a pediment crowned by Fame; inside, patios and the long
    galleries where the cigarreras rolled cigars."""
    b = site(32, 22, 22, ground="smooth_sandstone")
    stone, trim = "smooth_sandstone", "cut_sandstone"
    x0, x1, z0, z1, H = 1, 30, 2, 14, 9
    shell(b, x0, z0, x1, z1, H, stone, floor="spruce_planks", storeys=2, base="sandstone", ladder_at=(x1 - 1, z0 + 1))
    b.fill(x0, 1, z1, x1, 1, z1, "sandstone")
    b.fill(x0, 5, z1, x1, 5, z1, trim)
    for x in range(x0 + 2, x1 - 1, 3):
        if 13 <= x <= 18:
            continue
        for zz, out in ((z1, 1), (z0, -1)):
            gpane(b, x, 2, zz), gpane(b, x, 3, zz)
            b.set(x, 4, zz, trim)
            if zz == z1:
                b.set(x, 2, zz + 1, "iron_bars"), b.set(x, 3, zz + 1, "iron_bars")
                slab(b, x, 1, zz + 1, "smooth_sandstone", top=True)
            gpane(b, x, 6, zz), gpane(b, x, 7, zz)
            stairs(b, x, 8, zz, "sandstone", "north" if out > 0 else "south", half="top")
    for z in range(z0 + 2, z1 - 1, 3):
        for xx in (x0, x1):
            gpane(b, xx, 2, z, False), gpane(b, xx, 6, z, False)
    # corner pavilions: raised a storey's worth of parapet, rusticated corners
    for (a, c) in ((x0, x0 + 4), (x1 - 4, x1)):
        for (x, z) in ((a, z1), (c, z1)):
            b.fill(x, 1, z, x, H + 2, z, "cut_sandstone")
        b.fill(a, H + 1, z0, c, H + 2, z1, stone)
        for x in range(a, c + 1):
            for z in range(z0, z1 + 1):
                slab(b, x, H + 3, z, "sandstone") if x in (a, c) or z in (z0, z1) else None
        for x in range(a, c + 1):
            slab(b, x, H + 3, z1, "sandstone")
    # flat roof with a balustrade and urns
    b.fill(x0 + 1, H, z0 + 1, x1 - 1, H, z1 - 1, "smooth_sandstone")
    for x in range(x0 + 5, x1 - 4):
        b.set(x, H + 1, z1, "sandstone_wall")
        if x % 4 == 0:
            b.set(x, H + 2, z1, "flower_pot")
    for x in range(x0, x1 + 1):
        stairs(b, x, H, z1 + 1, "sandstone", "north", half="top") if not (13 <= x <= 18) else None
    for x in range(x0 + 1, x1):
        b.set(x, H + 1, z0, "sandstone_wall")
    # the portal: paired columns, a balcony, a broken pediment with the royal arms, Fame on top
    cx = 15
    for x in range(13, 19):
        for y in range(1, H + 5):
            b.set(x, y, z1, stone)
    for x in (13, 14, 17, 18):
        b.fill(x, 1, z1 + 1, x, H, z1 + 1, "quartz_pillar", axis="y")
    b.fill(12, H + 1, z1 + 1, 19, H + 1, z1 + 1, trim)
    pediment(b, 12, 19, H + 2, z1 + 1, "sandstone", "cut_sandstone")
    b.set(15, H + 3, z1 + 1, "gold_block"), b.set(16, H + 3, z1 + 1, "gold_block")
    for x in (15, 16):
        b.fill(x, H + 5, z1, x, H + 6, z1, "cut_sandstone")
    b.set(15, H + 7, z1, "lightning_rod", facing="up", powered=False, waterlogged=False)
    b.air(15, 1, z1, 16, 3, z1)
    b.opening(15, 1, z1, 16, 3, z1)
    door(b, 15, 1, z1, "south", wood="dark_oak", hinge="left")
    door(b, 16, 1, z1, "south", wood="dark_oak", hinge="right")
    for x in (15, 16):
        b.set(x, 4, z1, "chiseled_sandstone")
    for x in range(14, 18):                                             # the balcony over the door
        slab(b, x, 5, z1 + 2, "smooth_sandstone", top=True)
        b.set(x, 6, z1 + 2, "iron_bars")
    for x in (15, 16):
        gpane(b, x, 6, z1), gpane(b, x, 7, z1)
    # the moat-like dry ditch with a bridge (the Fabrica was moated): a railing along the pavement
    for x in range(0, 32):
        if 13 <= x <= 18:
            continue
        b.set(x, 1, 19, "iron_bars") if x % 2 else b.set(x, 1, 19, "sandstone_wall")
    # patios: two open courts inside the block, galleries on arches round them
    for (px0, px1) in ((4, 10), (21, 27)):
        b.air(px0, 5, 5, px1, H, 11)
        b.air(px0, 1, 5, px1, 4, 11)
        b.fill(px0, 0, 5, px1, 0, 11, "smooth_stone")
        for x in range(px0, px1 + 1):
            for z in (5, 11):
                b.set(x, 4, z, "smooth_sandstone")
                if (x - px0) % 3 == 0:
                    b.fill(x, 1, z, x, 3, z, "smooth_sandstone")
                b.set(x, H, z, "smooth_sandstone")
                b.set(x, 5, z, "smooth_sandstone")
        for z in range(5, 12):
            for x in (px0, px1):
                b.set(x, 4, z, "smooth_sandstone"), b.set(x, 5, z, "smooth_sandstone"), b.set(x, H, z, "smooth_sandstone")
                if (z - 5) % 3 == 0:
                    b.fill(x, 1, z, x, 3, z, "smooth_sandstone")
        b.air(px0 + 1, 4, 6, px1 - 1, H, 10)
        b.fill(px0 + 1, 0, 6, px1 - 1, 0, 10, "smooth_stone")
        tree(b, (px0 + px1) // 2, 1, 8, kind="acacia", height=3, radius=1, top=1)
    # the cigarreras' tables
    for x in range(3, 29, 2):
        if 4 <= x <= 10 or 21 <= x <= 27 or 14 <= x <= 17:
            continue
        for z in (4, 12):
            table(b, x, 1, z, "spruce")
    for x in range(12, 20, 2):
        for z in (4, 7, 10):
            b.set(x, 1, z, "crafting_table") if z != 7 else b.set(x, 1, z, "barrel", facing="up", open=False)
    for x in range(3, 29, 4):
        hang_lantern(b, x, 3, 3) if not (4 <= x <= 10 or 21 <= x <= 27) else None
        b.set(x, 5, 3, "barrel", facing="up", open=False) if not (4 <= x <= 10 or 21 <= x <= 27) else None
    return b


ALL = {
    "british/textile_mill": textile_mill,
    "french/ecole_polytechnique": ecole_polytechnique,
    "german/krupp_steelworks": krupp_steelworks,
    "dutch/trading_house": trading_house,
    "italian/opera_house": opera_house,
    "japanese/silk_mill": silk_mill,
    "russian/cossack_stanitsa": cossack_stanitsa,
    "swedish/bruk_ironworks": bruk_ironworks,
    "ottoman/hamam": hamam,
    "south_american/estancia": estancia,
    "chinese/jiangnan_arsenal": jiangnan_arsenal,
    "american/grain_elevator": grain_elevator,
    "austrian/kaffeehaus": kaffeehaus,
    "spanish/tobacco_factory": tobacco_factory,
}


def buildings():
    return dict(ALL)

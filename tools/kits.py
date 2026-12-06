"""Style kits: one shared townhouse/civic engine, dressed differently per style.

A Kit holds a style's materials and facade habits (window surrounds, shutters, balconies, bands, cornices,
roof forms). `townhouse` builds one house of a row: walls, storeys, ladder, interior, facade and top.
Bigger buildings (school, clinic, town hall...) are wide townhouses with their own ground floor and props.

Geometry of a townhouse (all relative to the building's template):
  x0..x1 = x0+w-1, back wall z=zb, front wall z=zf=zb+d-1 (front faces south, +Z)
  storey k occupies y 4k+1 .. 4k+3, its floor is y=4k; walls run y=1..H with H=4*floors
  pitched tops start at y=H+1 (attic floor at H); flat tops put a parapet at H+1
"""
from structlib import (B, pane, door, stairs, slab, full, hang_lantern, stand_lantern, ladder, table, chair,
                       bed, wall_banner, stair_ring, pyramid, gable_roof, gable_roof_z, solid_at, lamp_post)


class Kit:
    def __init__(self, name, walls, base, trim, trim_mat, roof, floor="spruce", pave="stone_bricks",
                 door_wood="dark_oak", window="lintel", shutters=None, balcony=None, band=True, cornice=False,
                 glass="glass_pane", awning=("white", "blue"), lamp="dark_oak_fence", sign="white"):
        self.name = name
        self.walls = walls            # colour -> wall block
        self.base = base              # plinth / ground-storey block
        self.trim = trim              # full trim block
        self.trim_mat = trim_mat      # stairs/slab material of the trim
        self.roof = roof              # stairs/slab material of the roof
        self.floor = floor            # wood for floors, interiors
        self.pave = pave
        self.door_wood = door_wood
        self.window = window          # "lintel", "surround", "frame" or "timber"
        self.shutters = shutters      # trapdoor block or None
        self.balcony = balcony        # railing block or None
        self.band = band              # trim band at every floor level
        self.cornice = cornice        # upside-down trim stairs under the eaves / parapet
        self.glass = glass
        self.awning = awning          # banner colours for shop awnings
        self.lamp = lamp
        self.sign = sign

    def wall(self, colour):
        return self.walls.get(colour, next(iter(self.walls.values())))


LOW_COUNTRIES = Kit(
    "low_countries",
    walls={"brick": "bricks", "dark": "deepslate_bricks", "mud": "mud_bricks", "yellow": "yellow_terracotta",
           "grey": "stone_bricks", "red": "red_terracotta"},
    base="stone_bricks", trim="quartz_block", trim_mat="quartz", roof="deepslate_tile", floor="spruce",
    pave="stone_bricks", door_wood="dark_oak", window="frame", band=False, cornice=False,
    awning=("white", "green"), lamp="dark_oak_fence", sign="orange")

FRENCH = Kit(
    "french",
    walls={"cream": "white_terracotta", "stone": "calcite", "sand": "smooth_sandstone", "grey": "polished_diorite"},
    base="stone_bricks", trim="smooth_quartz", trim_mat="smooth_quartz", roof="deepslate_tile", floor="oak",
    pave="smooth_stone", door_wood="dark_oak", window="surround", balcony="iron_bars", band=True, cornice=True,
    awning=("red", "white"), lamp="polished_blackstone_wall", sign="blue")

CENTRAL_EUROPEAN = Kit(
    "central_european",
    walls={"white": "white_concrete", "red": "red_terracotta", "ochre": "yellow_terracotta", "grey": "light_gray_concrete",
           "blue": "light_blue_terracotta", "green": "lime_terracotta", "pink": "pink_terracotta"},
    base="polished_andesite", trim="smooth_sandstone", trim_mat="smooth_sandstone", roof="brick", floor="spruce",
    pave="polished_andesite", door_wood="spruce", window="surround", band=True, cornice=False,
    awning=("white", "blue"), lamp="spruce_fence", sign="red")

MEDITERRANEAN = Kit(
    "mediterranean",
    walls={"orange": "orange_terracotta", "red": "red_terracotta", "green": "green_terracotta", "ochre": "yellow_terracotta",
           "pink": "pink_terracotta", "blue": "light_blue_terracotta", "white": "white_concrete"},
    base="smooth_stone", trim="smooth_quartz", trim_mat="smooth_quartz", roof="granite", floor="oak",
    pave="smooth_stone", door_wood="spruce", window="surround", shutters="warped_trapdoor", balcony="iron_bars",
    band=True, cornice=True, awning=("white", "lime"), lamp="iron_bars", sign="lime")

ANGLO_AMERICAN = Kit(
    "anglo_american",
    walls={"cream": "birch_planks", "teal": "warped_planks", "red": "mangrove_planks", "violet": "crimson_planks",
           "tan": "oak_planks", "brown": "brown_terracotta", "brick": "bricks"},
    base="stone_bricks", trim="quartz_block", trim_mat="quartz", roof="dark_oak", floor="spruce",
    pave="smooth_stone", door_wood="dark_oak", window="frame", band=False, cornice=True,
    awning=("red", "white"), lamp="iron_bars", sign="red")

EAST_ASIAN = Kit(
    "east_asian",
    walls={"plaster": "calcite", "board": "dark_oak_planks", "white": "white_concrete", "earth": "packed_mud"},
    base="dark_oak_planks", trim="stripped_dark_oak_log", trim_mat="dark_oak", roof="deepslate_tile", floor="spruce",
    pave="smooth_stone", door_wood="spruce", window="timber", band=True, cornice=False,
    awning=("red", "red"), lamp="stone_brick_wall", sign="red")

KITS = {k.name: k for k in (LOW_COUNTRIES, FRENCH, CENTRAL_EUROPEAN, MEDITERRANEAN, ANGLO_AMERICAN, EAST_ASIAN)}


def bays(w):
    """Window columns (offsets from x0) for a facade of width w."""
    fixed = {4: [1, 2], 5: [2], 6: [2, 3], 7: [2, 4], 8: [2, 5], 9: [2, 4, 6], 10: [2, 4, 5, 7], 11: [2, 4, 6, 8]}
    if w in fixed:
        return fixed[w]
    n = (w - 3) // 2
    start = (w - (2 * n - 1)) // 2
    return [start + 2 * i for i in range(n)]


# ---------------------------------------------------------------- facade pieces

def window(b, kit, x, y, z, out=1, tall=2, side=None):
    """A window at (x, y..y+tall-1, z) in a wall whose outside is at z+out (out=+1 front, -1 back)."""
    for k in range(tall):
        b.set(x, y + k, z, kit.glass)
    face = "south" if out > 0 else "north"
    if kit.window in ("frame", "surround"):
        b.set(x, y + tall, z, kit.trim)                                     # lintel
    if kit.window == "surround":
        slab(b, x, y - 1, z + out, kit.trim_mat, top=True)                  # sill
    if kit.window == "frame":
        slab(b, x, y - 1, z + out, kit.trim_mat, top=True)
    if kit.shutters and side:
        for sx in side:
            for k in range(tall):
                b.set(sx, y + k, z + out, kit.shutters, facing=face, half="bottom", open=True, powered=False, waterlogged=False)


def side_window(b, kit, x, y, z, out=1, tall=2):
    """A window in a side wall at x (outside at x+out)."""
    for k in range(tall):
        b.set(x, y + k, z, kit.glass)
    if kit.window in ("frame", "surround"):
        b.set(x, y + tall, z, kit.trim)


def shop_front(b, kit, x0, x1, zf, door_x, awning=True):
    """Ground-floor shop: a glazed front across the bays, a door, a banner awning above."""
    for x in range(x0 + 1, x1):
        if x == door_x:
            continue
        b.set(x, 1, zf, kit.base)
        b.set(x, 2, zf, kit.glass)
        b.set(x, 3, zf, kit.glass)
    if awning:
        cols = kit.awning
        y = 3 if kit.name == "east_asian" else 4                       # noren hang under the pent roof
        for i, x in enumerate(range(x0 + 1, x1)):
            wall_banner(b, x, y, zf + 1, cols[i % 2], "south")


# ---------------------------------------------------------------- tops

def top_flat(b, kit, x0, x1, zb, zf, H, colour, terrace=True):
    """Flat roof with a parapet, a cornice and (optionally) a roof terrace with plants."""
    for x in range(x0 + 1, x1):
        for z in range(zb + 1, zf):
            b.set(x, H, z, "smooth_stone")
    for x in range(x0, x1 + 1):
        for z in (zb, zf):
            b.set(x, H + 1, z, kit.trim)
    for z in range(zb, zf + 1):
        b.set(x0, H + 1, z, kit.trim)
        b.set(x1, H + 1, z, kit.trim)
    if kit.cornice:
        for x in range(x0, x1 + 1):
            stairs(b, x, H, zf + 1, kit.trim_mat, "north", half="top")
    if terrace:
        for x in range(x0 + 1, x1, 2):
            b.set(x, H + 2, zf, "potted_red_tulip" if x % 4 == 1 else "potted_fern")
        b.set(x1 - 1, H + 1, zb + 1, "brick_wall")
        b.set(x1 - 1, H + 2, zb + 1, "brick_wall")


def top_mansard(b, kit, x0, x1, zb, zf, H, colour, dormers=None):
    """French mansard: a steep stair ring, a set-back slate ring with dormer windows, an upper ring, a flat cap."""
    m = kit.roof
    stair_ring(b, x0, x1, zb, zf, H + 1, m)
    for x in range(x0 + 1, x1):
        for z in (zb + 1, zf - 1):
            b.set(x, H + 2, z, full(m))
    for z in range(zb + 1, zf):
        b.set(x0 + 1, H + 2, z, full(m))
        b.set(x1 - 1, H + 2, z, full(m))
    stair_ring(b, x0 + 2, x1 - 2, zb + 2, zf - 2, H + 3, m)
    for x in range(x0 + 3, x1 - 2):
        for z in range(zb + 3, zf - 2):
            slab(b, x, H + 4, z, m)
    if x1 - x0 < 6:
        for x in range(x0 + 3, x1 - 2):
            for z in range(zb + 3, zf - 2):
                b.set(x, H + 3, z, full(m))
    for x in (dormers if dormers is not None else bays(x1 - x0 + 1)):
        for z, f in ((zf - 1, "north"), (zb + 1, "south")):
            b.set(x0 + x, H + 2, z, kit.glass)
            stairs(b, x0 + x, H + 3, z, kit.trim_mat, f)
    # chimney stacks on the side walls
    for xc in (x0, x1):
        zc = (zb + zf) // 2
        for y in range(H + 1, H + 5):
            b.set(xc, y, zc, "bricks")
        b.set(xc, H + 5, zc, "brick_slab", type="bottom", waterlogged=False)


def top_eaves(b, kit, x0, x1, zb, zf, H, colour, dormers=True, mat=None):
    """Pitched roof with the ridge along the street, eaves overhanging front and back, optional dormers."""
    m = mat or kit.roof
    wallb = kit.wall(colour)
    gable_roof(b, x0, x1, zb - 1, zf + 1, H + 1, mat=m, gable=wallb)
    w = x1 - x0 + 1
    if dormers and w >= 7:
        xs = [x0 + w // 2] if w < 12 else [x0 + 3, x1 - 3]
        for x in xs:
            for xx in (x - 1, x + 1):
                b.set(xx, H + 2, zf, kit.trim)
            b.set(x, H + 2, zf, kit.glass)
            for xx in (x - 1, x, x + 1):
                slab(b, xx, H + 3, zf, m)
    # attic window in the gable ends is left out: row houses touch their neighbours there


def top_gable_front(b, kit, x0, x1, zb, zf, H, colour, gable="step"):
    """Street-facing gable (Low Countries step/bell gable, or a plain front gable). The front wall rises
    above the roof behind it."""
    m = kit.roof
    wallb = kit.wall(colour)
    w = x1 - x0 + 1
    rows = (w + 1) // 2
    if gable == "plain":
        gable_roof_z(b, x0, x1, zb, zf + 1, H + 1, mat=m, gable=wallb)
        c = x0 + w // 2
        if w % 2 == 1 and rows >= 3:
            b.set(c, H + 2, zf, kit.glass)
            b.set(c, H + 3, zf, kit.trim)
        return
    gable_roof_z(b, x0, x1, zb, zf - 1, H + 1, mat=m, gable=wallb)
    if gable == "step":
        inset = lambda i: 2 * (i // 2)                          # noqa: E731
    else:                                                       # bell / neck gable: shoulders, then a neck
        inset = lambda i: 0 if i < 2 else min(2, (w - 3) // 2)  # noqa: E731
    top_row = rows
    for i in range(top_row + 1):
        a, c = x0 + inset(i), x1 - inset(i)
        if a > c:
            break
        for x in range(a, c + 1):
            b.set(x, H + 1 + i, zf, wallb)
    if gable == "step":
        for i in range(top_row + 1):
            a, c = x0 + inset(i), x1 - inset(i)
            na, nc = x0 + inset(i + 1), x1 - inset(i + 1)
            if a > c:
                break
            if i == top_row or na > a:
                for x in list(range(a, min(na, c + 1))) + list(range(max(nc + 1, a), c + 1)):
                    slab(b, x, H + 2 + i, zf, kit.trim_mat)
                if i == top_row:
                    for x in range(max(a, na), min(c, nc) + 1):
                        slab(b, x, H + 2 + i, zf, kit.trim_mat)
    else:
        n = min(2, (w - 3) // 2)
        for x, f in ((x0, "east"), (x0 + 1, "east"), (x1, "west"), (x1 - 1, "west")):
            if x0 + n > x or x > x1 - n:
                stairs(b, x, H + 3, zf, kit.trim_mat, f)
        a, c = x0 + n, x1 - n
        yt = H + 2 + top_row
        stairs(b, a, yt, zf, kit.trim_mat, "east")
        stairs(b, c, yt, zf, kit.trim_mat, "west")
        for x in range(a + 1, c):
            b.set(x, yt, zf, kit.trim)
        if c - a >= 2:
            slab(b, (a + c) // 2, yt + 1, zf, kit.trim_mat)
    # attic window(s) in the gable
    if top_row >= 3:
        cx = x0 + w // 2
        for x in ([cx] if w % 2 else [cx - 1, cx]):
            b.set(x, H + 2, zf, kit.glass)


TOPS = {"flat": top_flat, "mansard": top_mansard, "eaves": top_eaves}


def top_height(top, w, d):
    """Extra template height a top needs above H."""
    if top in ("flat", "terrace"):
        return 3
    if top == "mansard":
        return 6
    if top == "eaves":
        return (d + 2) // 2 + 2
    return (w + 1) // 2 + 4


# ---------------------------------------------------------------- the engine

def townhouse(b, kit, x0, w, zb, d, floors, colour, top="eaves", ground="door", door_at=None, interior="home",
              seed=0, wall_override=None):
    """One house of a row. Returns (H, door_x)."""
    x1, zf = x0 + w - 1, zb + d - 1
    H = 4 * floors
    wallb = wall_override or kit.wall(colour)
    # shell
    b.walls(x0, 1, zb, x1, H, zf, wallb)
    b.walls(x0, 1, zb, x1, 1 if ground != "shop" else 1, zf, kit.base)
    if kit.name == "east_asian":
        b.walls(x0, 1, zb, x1, 3, zf, kit.walls["board"])
    b.air(x0 + 1, 1, zb + 1, x1 - 1, H - 1, zf - 1)
    b.fill(x0 + 1, 0, zb + 1, x1 - 1, 0, zf - 1, full(kit.floor))
    for k in range(1, floors + 1):
        b.fill(x0 + 1, 4 * k, zb + 1, x1 - 1, 4 * k, zf - 1, full(kit.floor))
    # floor bands, corner posts
    if kit.band:
        for k in range(1, floors):
            for x in range(x0, x1 + 1):
                b.set(x, 4 * k, zf, kit.trim)
    if kit.name == "anglo_american" and wallb.endswith("_planks"):     # white corner boards on clapboard only
        for x in (x0, x1):
            b.fill(x, 2, zf, x, H, zf, kit.trim)
    if kit.window == "timber":
        for x in (x0, x1, x0 + w // 2):
            b.fill(x, 1, zf, x, H, zf, kit.trim, axis="y")
            b.fill(x, 1, zb, x, H, zb, kit.trim, axis="y")
    # ladder in the back corner, with openings in the floors
    lx, lz = x1 - 1, zb + 1
    for k in range(1, floors):
        b.set(lx, 4 * k, lz, "air")
    ladder(b, lx, 1, H - 1, lz, "south")
    if top not in ("flat",):
        b.set(lx, H, lz, "air")
        ladder(b, lx, H, H, lz, "south")
    # windows
    cols = bays(w)
    door_x = x0 + (door_at if door_at is not None else (1 if w <= 6 else cols[0] - 1 if cols[0] > 1 else 1))
    if door_x in [x0 + c for c in cols]:
        door_x = x0 + 1
    for k in range(floors):
        y = 4 * k + 2
        for c in cols:
            x = x0 + c
            if k == 0 and ground == "shop":
                continue
            if k == 0 and abs(x - door_x) < 1:
                continue
            sides = None
            if kit.shutters:
                sides = [sx for sx in (x - 1, x + 1) if sx - x0 not in cols and x0 < sx < x1 and not (k == 0 and sx == door_x)]
            balcony_here = kit.balcony and k in (1, floors - 1) and floors >= 3
            if balcony_here and kit.name == "french":
                for kk in range(3):
                    b.set(x, 4 * k + 1 + kk, zf, kit.glass)
                b.set(x, 4 * k + 4, zf, kit.trim) if 4 * k + 4 < H else None
            else:
                window(b, kit, x, y, zf, out=1, side=sides)
            window(b, kit, x, y, zb, out=-1)
        if kit.balcony and k in (1, floors - 1) and floors >= 3:
            if kit.name == "french":
                xs = range(x0, x1 + 1)
            else:
                xs = [x0 + c for c in cols]
            for x in xs:
                slab(b, x, 4 * k, zf + 1, kit.trim_mat, top=True)
                b.set(x, 4 * k + 1, zf + 1, kit.balcony)
    # East Asian: a tiled pent roof over the ground floor, lattice in front of the upper windows
    if kit.name == "east_asian" and floors >= 2:
        for x in range(x0, x1 + 1):
            stairs(b, x, 4, zf + 1, kit.roof, "north")
        for k in range(1, floors):
            for c in cols:
                b.set(x0 + c, 4 * k + 2, zf + 1, "spruce_fence")
    # ground floor
    if ground == "shop":
        shop_front(b, kit, x0, x1, zf, door_x)
    door(b, door_x, 1, zf, facing="south", wood=kit.door_wood)
    if kit.window != "timber":
        b.set(door_x, 3, zf, kit.glass)
    # top
    if top == "flat" or top == "terrace":
        top_flat(b, kit, x0, x1, zb, zf, H, colour, terrace=(top == "terrace"))
    elif top == "mansard":
        top_mansard(b, kit, x0, x1, zb, zf, H, colour)
    elif top == "eaves":
        top_eaves(b, kit, x0, x1, zb, zf, H, colour, dormers=(kit.name != "east_asian"))
    elif top in ("step", "bell", "plain"):
        top_gable_front(b, kit, x0, x1, zb, zf, H, colour, gable=top)
    if kit.cornice and top in ("eaves",):
        pass
    if kit.cornice and top in ("step", "bell", "plain", "mansard") and kit.name != "low_countries":
        for x in range(x0, x1 + 1):
            stairs(b, x, H, zf + 1, kit.trim_mat, "north", half="top")
    # declare the rooms for the leak check
    b.room(x0 + 1, 1, zb + 1, x1 - 1, H - 1, zf - 1)
    if top not in ("flat", "terrace"):
        b.attic(x0 + 1, x1 - 1, zb + 1, zf - 1, H + 1)
    # interior
    if interior == "home":
        furnish_home(b, kit, x0, x1, zb, zf, floors, door_x, seed)
    return H, door_x


def furnish_home(b, kit, x0, x1, zb, zf, floors, door_x, seed):
    wood = kit.floor
    for k in range(floors):
        y = 4 * k + 1
        cx = (x0 + x1) // 2
        cz = (zb + zf) // 2
        if k == 0:
            b.set(x0 + 1, y, zb + 1, "barrel", facing="up", open=False)
            b.set(x0 + 1, y, zb + 2, "crafting_table")
            table(b, cx, y, cz, wood)
            chair(b, cx, y, cz + 1, "south", wood)
        else:
            if (k + seed) % 2:
                bed(b, x0 + 1, y, zb + 2, "north", ["white", "light_gray", "brown", "red"][(k + seed) % 4])
                b.set(x0 + 2, y, zb + 1, "bookshelf") if x0 + 2 < x1 - 1 else None
            else:
                b.set(x0 + 1, y, zb + 1, "bookshelf")
                b.set(x0 + 1, y, zb + 2, "bookshelf")
                table(b, cx, y, cz, wood)
            b.set(cx, y, zf - 1, ["brown_carpet", "red_carpet", "gray_carpet", "green_carpet"][(k + seed) % 4])
        hang_lantern(b, cx, 4 * k + 3, cz + (1 if cz + 1 < zf else 0))


def pavement(b, kit, x0, x1, z0, z1):
    b.fill(x0, 0, z0, x1, 0, z1, kit.pave)


def ground_fill(b, block="grass_block"):
    """Fill every empty foundation cell (y=0) so placing the building never digs holes."""
    sx, _, sz = b.size
    for x in range(sx):
        for z in range(sz):
            if not solid_at(b, x, 0, z):
                b.set(x, 0, z, block)


def row(kit, units, d=10, ground_kinds=None, front=2, seed=0):
    """A row of townhouses. units: list of (width, floors, colour, top[, ground])."""
    W = sum(u[0] for u in units)
    hmax = max(4 * u[1] + top_height(u[3], u[0], d) for u in units)
    b = B(W, hmax + 1, 1 + d + front)
    zb = 1
    pavement(b, kit, 0, W - 1, 0, d + front)
    x = 0
    for i, u in enumerate(units):
        w, floors, colour, top = u[:4]
        ground = u[4] if len(u) > 4 else "door"
        townhouse(b, kit, x, w, zb, d, floors, colour, top, ground=ground, seed=seed + i)
        x += w
    # street furniture in front
    lamp_post(b, 0, 1, d + front, post=kit.lamp) if kit.lamp != "iron_bars" else None
    ground_fill(b, kit.pave)
    return b

"""National landmarks: procedural designs evoking each nation's real building at Minecraft scale
(docs/CULTURE_BUILDINGS.md). Each function returns a B; buildings() maps structure paths to them.

Conventions as everywhere: the front faces south (+Z), y=0 is the foundation layer. Palaces are shells
(shell()) with windows on every face (fenestrate()), cornices, balustrades, porticos and domes from the
helpers below; open monuments (the Arc, the Gate) are open_air sites.
"""
import math

from structlib import (B, door, stairs, slab, full, hang_lantern, ladder, chair, table, stair_ring, gable_roof,
                       gable_roof_z, solid_at, tree, clock, lamp_post)
from civic import steep_spire

DIRN = {(1, 0): "east", (-1, 0): "west", (0, 1): "south", (0, -1): "north"}


# ---------------------------------------------------------------- helpers

def spots(a, c, step, margin=2):
    """Evenly spaced, symmetric positions between a and c (inclusive) keeping `margin` from each end."""
    span = c - a - 2 * margin
    if span < 0:
        return [(a + c) // 2]
    n = span // step + 1
    start = a + margin + (span - (n - 1) * step) // 2
    return [start + i * step for i in range(n)]


def ground(b, block="grass_block"):
    sx, _, sz = b.size
    for x in range(sx):
        for z in range(sz):
            if not solid_at(b, x, 0, z):
                b.set(x, 0, z, block)


def shell(b, x0, x1, z0, z1, floors, sh, wall, base=None, floor="spruce_planks", ladder_at=None, room=True):
    """Walls y=1..H (H=floors*sh), floors every sh, a solid ceiling at H, a ladder in the back corner."""
    H = floors * sh
    b.walls(x0, 1, z0, x1, H, z1, wall)
    if base:
        b.walls(x0, 1, z0, x1, 1, z1, base)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H - 1, z1 - 1)
    b.fill(x0 + 1, 0, z0 + 1, x1 - 1, 0, z1 - 1, floor)
    for k in range(1, floors + 1):
        b.fill(x0 + 1, k * sh, z0 + 1, x1 - 1, k * sh, z1 - 1, floor)
    if floors > 1:
        lx, lz = ladder_at or (x1 - 1, z0 + 1)
        for k in range(1, floors):
            b.set(lx, k * sh, lz, "air")
        ladder(b, lx, 1, H - 1, lz, "south")
    if room:
        b.room(x0 + 1, 1, z0 + 1, x1 - 1, H - 1, z1 - 1)
    return H


def win(b, x, y, z, dx, dz, tall=2, trim="smooth_quartz", tm="smooth_quartz", kind="hood", glass="glass_pane",
        shutter=None):
    """A window in a wall at (x, z) whose outside is (x+dx, z+dz); glass y..y+tall-1, lintel above."""
    for k in range(tall):
        b.set(x, y + k, z, glass)
    b.set(x, y + tall, z, trim)
    ox, oz = x + dx, z + dz
    ax, az = (1, 0) if dz else (0, 1)
    if kind != "plain":
        slab(b, ox, y - 1, oz, tm, top=True)
    if kind == "hood":
        slab(b, ox, y + tall, oz, tm)
    elif kind == "key":
        b.set(ox, y + tall, oz, "chiseled_quartz_block" if "quartz" in trim else trim)
    elif kind in ("ped", "arch"):
        half = "bottom" if kind == "ped" else "top"
        stairs(b, ox - ax, y + tall, oz - az, tm, DIRN[(ax, az)], half=half)
        stairs(b, ox + ax, y + tall, oz + az, tm, DIRN[(-ax, -az)], half=half)
        b.set(ox, y + tall, oz, full(tm))
        if kind == "ped":
            slab(b, ox, y + tall + 1, oz, tm)
    if shutter and dz:
        for sx, f in ((x - 1, "west"), (x + 1, "east")):
            for k in range(tall):
                b.set(sx, y + k, oz, shutter, facing=f, half="bottom", open=True, powered=False, waterlogged=False)


def fenestrate(b, x0, x1, z0, z1, floors, sh, step=3, tall=2, kinds=("hood",), wy=2, skip=None, sides=True,
               back=True, front=True, margin=2, **kw):
    """Windows on every face, floor by floor. tall/kinds may be lists per floor. skip(x, y, z) -> True leaves one out."""
    for k in range(floors):
        y = k * sh + wy
        t = tall[min(k, len(tall) - 1)] if isinstance(tall, (list, tuple)) else tall
        kind = kinds[min(k, len(kinds) - 1)]
        faces = []
        if front:
            faces += [(x, z1, 0, 1) for x in spots(x0, x1, step, margin)]
        if back:
            faces += [(x, z0, 0, -1) for x in spots(x0, x1, step, margin)]
        if sides:
            faces += [(x1, z, 1, 0) for z in spots(z0, z1, step, margin)] + [(x0, z, -1, 0) for z in spots(z0, z1, step, margin)]
        for (x, z, dx, dz) in faces:
            if skip and skip(x, y, z):
                continue
            win(b, x, y, z, dx, dz, tall=t, kind=kind, **kw)


def band(b, x0, x1, z0, z1, y, mat):
    for x in range(x0, x1 + 1):
        b.set(x, y, z0, mat)
        b.set(x, y, z1, mat)
    for z in range(z0, z1 + 1):
        b.set(x0, y, z, mat)
        b.set(x1, y, z, mat)


def cornice(b, x0, x1, z0, z1, y, mat, front=True, back=True, sides=True):
    """Upside-down stairs round the outside of the walls at y (an entablature's cornice)."""
    if front:
        for x in range(x0, x1 + 1):
            stairs(b, x, y, z1 + 1, mat, "north", half="top")
    if back:
        for x in range(x0, x1 + 1):
            stairs(b, x, y, z0 - 1, mat, "south", half="top")
    if sides:
        for z in range(z0, z1 + 1):
            stairs(b, x1 + 1, y, z, mat, "west", half="top")
            stairs(b, x0 - 1, y, z, mat, "east", half="top")
    if front and sides:
        slab(b, x0 - 1, y, z1 + 1, mat, top=True)
        slab(b, x1 + 1, y, z1 + 1, mat, top=True)
    if back and sides:
        slab(b, x0 - 1, y, z0 - 1, mat, top=True)
        slab(b, x1 + 1, y, z0 - 1, mat, top=True)


def balustrade(b, x0, x1, z0, z1, y, post="diorite_wall", ped="smooth_quartz", every=4, statue=None,
               front=True, back=True, sides=True):
    """A balustrade round x0..x1 / z0..z1 at y with pedestals every `every` (statues on them if given)."""
    cells = []
    if front:
        cells += [(x, z1) for x in range(x0, x1 + 1)]
    if back:
        cells += [(x, z0) for x in range(x0, x1 + 1)]
    if sides:
        cells += [(x0, z) for z in range(z0, z1 + 1)] + [(x1, z) for z in range(z0, z1 + 1)]
    for (x, z) in cells:
        corner = x in (x0, x1) and z in (z0, z1)
        if corner or ((x - x0) % every == 0 and z in (z0, z1)) or ((z - z0) % every == 0 and x in (x0, x1)):
            b.set(x, y, z, ped)
            if statue:
                for k in (1,):
                    b.set(x, y + k, z, statue)
        else:
            b.set(x, y, z, post)


def low_hip(b, x0, x1, z0, z1, y, mat, rings=3):
    """A low hipped roof: `rings` rings of stairs then a flat top of full blocks."""
    for i in range(rings):
        if x0 + i > x1 - i or z0 + i > z1 - i:
            return y + i
        stair_ring(b, x0 + i, x1 - i, z0 + i, z1 - i, y + i, mat)
    b.fill(x0 + rings, y + rings - 1, z0 + rings, x1 - rings, y + rings - 1, z1 - rings, full(mat))
    return y + rings - 1


def pillar(b, x, y0, y1, z, shaft="quartz_pillar", cap="chiseled_quartz_block", base=None):
    for y in range(y0, y1 + 1):
        if shaft.endswith(("_pillar", "_log", "_wood")) or shaft in ("purpur_pillar",):
            b.set(x, y, z, shaft, axis="y")
        else:
            b.set(x, y, z, shaft)
    if cap:
        b.set(x, y1, z, cap)
    if base:
        b.set(x, y0, z, base)


def portico(b, xa, xb, zface, zwall, ytop, cols, trim="smooth_quartz", roof="smooth_quartz", shaft="quartz_pillar",
            cap="chiseled_quartz_block", pediment=True):
    """Columns at zface (cols: x list) up to ytop, an entablature at ytop+1 back to the wall, a pedimented roof."""
    for x in cols:
        pillar(b, x, 1, ytop, zface, shaft, cap)
    zlo, zhi = min(zface, zwall), max(zface, zwall)
    b.fill(xa, ytop + 1, zlo, xb, ytop + 1, zhi, trim)
    if pediment:
        gable_roof_z(b, xa, xb, zlo, zhi, ytop + 2, mat=roof, gable=trim)


def pediment(b, cx, half, y, z, fill="smooth_quartz", mat="smooth_quartz", centre=None):
    """A triangular pediment in the plane z, base 2*half+1 wide at y."""
    for i in range(half + 1):
        a, c = cx - half + i, cx + half - i
        if a > c:
            break
        if a == c:
            slab(b, a, y + i, z, mat)
            break
        stairs(b, a, y + i, z, mat, "east")
        stairs(b, c, y + i, z, mat, "west")
        for x in range(a + 1, c):
            b.set(x, y + i, z, fill)
    if centre:
        b.set(cx, y + 1, z, centre)


def in_disc(dx, dz, r):
    return dx * dx + dz * dz <= r * r + r * 0.8


def disc_cells(r):
    R = int(math.ceil(r)) + 1
    return [(dx, dz) for dx in range(-R, R + 1) for dz in range(-R, R + 1) if in_disc(dx, dz, r)]


def fill_disc(b, cx, cz, y, r, mat, **p):
    for dx, dz in disc_cells(r):
        b.set(cx + dx, y, cz + dz, mat, **p)


def ring(b, cx, cz, y, r, mat, width=1, **p):
    for dx, dz in disc_cells(r):
        if not in_disc(dx, dz, r - width):
            b.set(cx + dx, y, cz + dz, mat, **p)


def round_eave(b, cx, cz, y, r, mat, inner=None):
    """A ring of stairs on the rim of disc r rising to the centre; the inside filled with `inner`."""
    for dx, dz in disc_cells(r):
        if in_disc(dx, dz, r - 1):
            if inner:
                b.set(cx + dx, y, cz + dz, inner)
            continue
        if abs(dx) >= abs(dz):
            f = "west" if dx > 0 else "east"
        else:
            f = "north" if dz > 0 else "south"
        stairs(b, cx + dx, y, cz + dz, mat, f)


def dome(b, cx, cz, y, r, mat, squash=1.0, hollow=True, finial="gold_block", rod=True):
    """A dome of radius r from y (layers stepping in); returns the y of its top layer."""
    layers = max(1, int(round(r * squash)))
    radii = [r * math.sqrt(max(0.0, 1 - (i / (layers + 0.6)) ** 2)) for i in range(layers + 1)] + [-1]
    for i in range(layers + 1):
        for dx, dz in disc_cells(radii[i]):
            if hollow and radii[i + 1] >= 1 and in_disc(dx, dz, radii[i + 1] - 1) and i < layers:
                continue
            b.set(cx + dx, y + i, cz + dz, mat)
    top = y + layers
    if finial:
        b.set(cx, top + 1, cz, finial)
        if rod:
            b.set(cx, top + 2, cz, "lightning_rod", facing="up", powered=False, waterlogged=False)
    return top


def entry(b, x, y, z, facing="south", wood="dark_oak", hinge="left"):
    """A door that keeps its way clear: whatever a window put in front of or behind it (sills, columns) goes."""
    door(b, x, y, z, facing=facing, hinge=hinge, wood=wood)
    dx = {"east": 1, "west": -1}.get(facing, 0)
    dz = {"south": 1, "north": -1}.get(facing, 0)
    for s in (1, -1):
        for yy in (y, y + 1):
            b.set(x + s * dx, yy, z + s * dz, "air")


def door2(b, x, y, z, facing="south", wood="dark_oak"):
    """Double doors at x and x+1."""
    door(b, x, y, z, facing=facing, hinge="left", wood=wood)
    door(b, x + 1, y, z, facing=facing, hinge="right", wood=wood)


def furnish(b, x0, x1, z0, z1, floors, sh, carpet="red_carpet", wood="dark_oak"):
    """State rooms: a carpet runner on each floor, chairs along it, lanterns under every ceiling."""
    cz = (z0 + z1) // 2
    for k in range(floors):
        y = k * sh + 1
        for x in range(x0 + 2, x1 - 1):
            if not solid_at(b, x, y, cz) and solid_at(b, x, y - 1, cz):
                b.set(x, y, cz, carpet)
        for x in range(x0 + 3, x1 - 2, 6):
            for z, f in ((cz - 2, "north"), (cz + 2, "south")):
                if z0 < z < z1 and not solid_at(b, x, y, z) and solid_at(b, x, y - 1, z):
                    chair(b, x, y, z, f, wood)
            hang_lantern(b, x, k * sh + sh - 1, cz)


def statue(b, x, y, z, ped="smooth_quartz", fig="diorite_wall"):
    b.set(x, y, z, ped)
    b.set(x, y + 1, z, fig)


# ---------------------------------------------------------------- United States: the White House

def white_house():
    """The President's House (Hoban, 1792-1800; south portico 1824, north portico 1829): a white two-storey
    block with alternate pedimented windows, a balustrade over a low roof, the bowed Ionic south portico and the
    pedimented north porte-cochere at the back."""
    W, D = 39, 32
    b = B(W, 26, D)
    wall, trim = "white_concrete", "smooth_quartz"
    x0, x1, z0, z1, cx = 5, 33, 9, 21, 19
    H = shell(b, x0, x1, z0, z1, 2, 5, wall, base="calcite", floor="oak_planks")
    band(b, x0, x1, z0, z1, 5, trim)
    fenestrate(b, x0, x1, z0, z1, 2, 5, step=3, tall=2, kinds=("hood", "ped"),
               skip=lambda x, y, z: z == z1 and abs(x - cx) <= 3)
    for x in spots(x0, x1, 3):                         # alternate segmental (arched) heads upstairs
        if (x // 3) % 2 and abs(x - cx) > 3:
            win(b, x, 7, z1, 0, 1, kind="arch")
    cornice(b, x0, x1, z0, z1, H, trim)
    balustrade(b, x0, x1, z0, z1, H + 1, every=3)
    top = low_hip(b, x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1, "polished_andesite", rings=3)
    for (x, z) in ((x0 + 5, z0 + 3), (x1 - 5, z0 + 3), (x0 + 5, z1 - 3), (x1 - 5, z1 - 3)):
        b.fill(x, H + 1, z, x, top + 3, z, "white_concrete")
        slab(b, x, top + 4, z, "smooth_stone")
    # the bowed south portico: an oval room two storeys high, ringed by Ionic columns, a balustrade on top
    for dx, dz in disc_cells(5.2):
        if dz < 1:
            continue
        x, z = cx + dx, z1 + dz
        if in_disc(dx, dz, 2.2):
            b.set(x, 0, z, "oak_planks")
            b.set(x, 5, z, "oak_planks")
        elif in_disc(dx, dz, 3.2):
            b.fill(x, 1, z, x, H - 1, z, wall)
            b.set(x, 1, z, "calcite")
            b.set(x, 5, z, trim)
        else:
            b.set(x, 0, z, "smooth_stone")
        b.set(x, H, z, trim)
    b.fill(cx - 1, 1, z1, cx + 1, 3, z1, "air")
    b.fill(cx - 1, 6, z1, cx + 1, 8, z1, "air")
    for dx, dz in disc_cells(5.2):
        if dz >= 1 and not in_disc(dx, dz, 4.2):
            b.set(cx + dx, H + 1, z1 + dz, "diorite_wall")
    for ang in (12, 40, 68, 112, 140, 168):
        a = math.radians(ang)
        x, z = cx + round(4.7 * math.cos(a)), z1 + round(4.7 * math.sin(a))
        pillar(b, x, 1, H - 1, z)
    for dx, dz in disc_cells(3.2):                     # windows round the bow
        if dz >= 1 and not in_disc(dx, dz, 2.2) and abs(dx) == 2:
            for y in (2, 7):
                b.fill(cx + dx, y, z1 + dz, cx + dx, y + 1, z1 + dz, "glass_pane")
    door(b, cx, 1, z1 + 3, facing="south", wood="dark_oak")
    b.fill(cx - 1, 6, z1 + 3, cx + 1, 7, z1 + 3, "glass_pane")
    # the north portico (back): four columns and a pediment over the carriage drive
    portico(b, cx - 4, cx + 4, z0 - 4, z0 - 1, H - 1, [cx - 4, cx - 1, cx + 1, cx + 4], roof="smooth_quartz")
    door(b, cx, 1, z0, facing="north", wood="dark_oak")
    furnish(b, x0, x1, z0, z1, 2, 5)
    # lawns, the drive and trees
    ground(b, "grass_block")
    b.fill(cx - 1, 0, z1 + 6, cx + 1, 0, D - 1, "gravel")
    for x, z in ((2, 3), (W - 3, 3), (2, D - 4), (W - 3, D - 4)):
        tree(b, x, 1, z, "oak", height=4, radius=2, top=2)
    for x in range(cx - 8, cx + 9, 2):
        if abs(x - cx) > 2:
            b.set(x, 1, D - 2, "red_tulip" if x % 4 else "oxeye_daisy")
    return b


# ---------------------------------------------------------------- Britain: the Palace of Westminster

def palace_of_westminster():
    """Barry and Pugin's Houses of Parliament (1840-1870): a long Perpendicular Gothic front of buff Anston stone,
    panelled with buttresses and tall lancets under iron roofs, the Victoria Tower at one end, the clock tower
    (Big Ben, 1859) at the other, and the octagonal Central Tower's spire between."""
    W, D = 47, 22
    b = B(W, 47, D)
    wall, pan, trim, tm = "smooth_sandstone", "cut_sandstone", "cut_sandstone", "smooth_sandstone"
    x0, x1, z0, z1 = 8, 40, 4, 14
    H = shell(b, x0, x1, z0, z1, 3, 4, wall, base="sandstone", floor="dark_oak_planks")
    # panelling: a buttress every third column, two tall lancets between, on all faces
    for zz, dz in ((z1, 1), (z0, -1)):
        for x in range(x0, x1 + 1):
            if (x - x0) % 3 == 0:
                b.fill(x, 1, zz, x, H, zz, pan)
                b.set(x, H + 1, zz + dz * 0, "sandstone_wall")
                b.set(x, H + 2, zz, "sandstone_wall")
            else:
                for k in range(3):
                    b.fill(x, 4 * k + 1, zz, x, 4 * k + 3, zz, "glass_pane")
                    b.set(x, 4 * k + 4, zz, trim)
    for xx in (x0, x1):
        for z in range(z0 + 2, z1 - 1, 3):
            for k in range(3):
                b.fill(xx, 4 * k + 1, z, xx, 4 * k + 3, z, "glass_pane")
    for x in range(x0, x1 + 1):                       # parapet between the pinnacles
        for zz in (z0, z1):
            if (x - x0) % 3:
                slab(b, x, H + 1, zz, tm)
    gable_roof(b, x0, x1, z0 + 1, z1 - 1, H + 1, mat="deepslate_tile", gable=wall)
    for x in range(x0 + 3, x1 - 2, 3):               # iron cresting on the ridge
        b.set(x, H + 6, (z0 + z1) // 2, "iron_bars")
    # St Stephen's entrance in the middle of the front
    cx = (x0 + x1) // 2
    b.fill(cx - 1, 1, z1, cx + 1, 4, z1, pan)
    door2(b, cx - 1, 1, z1, "south", "dark_oak")
    b.set(cx + 1, 1, z1, pan)
    b.set(cx + 1, 2, z1, pan)
    door(b, cx, 1, z1, facing="south", wood="dark_oak")
    b.fill(cx - 1, 3, z1, cx + 1, 3, z1, "glass_pane")
    stairs(b, cx - 1, 4, z1 + 1, tm, "east")
    stairs(b, cx + 1, 4, z1 + 1, tm, "west")
    b.set(cx, 4, z1 + 1, pan)
    # the Central Tower: an octagonal lantern and spire over the lobby
    cz = (z0 + z1) // 2
    for y in range(H + 1, H + 12):
        for dx, dz in disc_cells(2.2):
            e = (dx * dx + dz * dz) > 2
            b.set(cx + dx, y, cz + dz, ("glass_pane" if e and y % 4 in (1, 2) and (dx == 0 or dz == 0) else pan)
                  if e else wall)
    steep_spire(b, cx - 2, cx + 2, cz - 2, cz + 2, H + 12, "deepslate_tile", tip="gold_block", shaft=3, needle=2)
    # the Victoria Tower (west): massive, square, corner turrets with pinnacles, the Sovereign's Entrance arch
    va, vc, vz0, vz1 = 0, 7, 3, 10
    VT = 34
    b.walls(va, 1, vz0, vc, VT, vz1, wall)
    b.fill(va + 1, 0, vz0 + 1, vc - 1, 0, vz1 - 1, "stone_bricks")
    for x, z in ((va, vz0), (vc, vz0), (va, vz1), (vc, vz1)):
        b.fill(x, 1, z, x, VT + 3, z, pan)
        b.set(x, VT + 4, z, "sandstone_wall")
        b.set(x, VT + 5, z, "lightning_rod", facing="up", powered=False, waterlogged=False)
    for y in range(8, VT - 1, 5):                     # tiers of tall windows
        for x in (va + 2, va + 5):
            b.fill(x, y, vz1, x, y + 2, vz1, "glass_pane")
            b.set(x, y + 3, vz1, trim)
        for z in (vz0 + 2, vz0 + 5):
            b.fill(vc, y, z, vc, y + 2, z, "glass_pane")
        for x in range(va, vc + 1):
            b.set(x, y - 1, vz1, trim)
    b.fill(va + 1, VT, vz0 + 1, vc - 1, VT, vz1 - 1, "stone_bricks")
    for x in range(va + 1, vc):
        for z in (vz0, vz1):
            b.set(x, VT + 1, z, "sandstone_wall" if (x + z) % 2 else pan)
    for z in range(vz0 + 1, vz1):
        for x in (va, vc):
            b.set(x, VT + 1, z, "sandstone_wall" if (x + z) % 2 else pan)
    for y in range(VT + 1, VT + 7):                   # flagstaff with the royal standard
        b.set(4, y, 6, "iron_bars")
    b.set(4, VT + 7, 6, "red_banner", rotation=0)
    b.fill(va + 2, 1, vz1, va + 5, 6, vz1, "air")     # the Sovereign's Entrance
    for x in range(va + 1, vc):
        stairs(b, x, 7, vz1 + 1, tm, "north", half="top")
    stairs(b, va + 2, 6, vz1, tm, "east", half="top")
    stairs(b, va + 5, 6, vz1, tm, "west", half="top")
    b.opening(va + 2, 1, vz1, va + 5, 6, vz1)
    # the Clock Tower (east): shaft, clock stage with four dials, belfry, the iron spire with gilding
    ea, ec, ez0, ez1 = 41, 45, 5, 9
    ET = 26
    b.walls(ea, 1, ez0, ec, ET + 6, ez1, wall)
    b.fill(ea + 1, 0, ez0 + 1, ec - 1, 0, ez1 - 1, "stone_bricks")
    for x, z in ((ea, ez0), (ec, ez0), (ea, ez1), (ec, ez1)):
        b.fill(x, 1, z, x, ET + 6, z, pan)
    for y in range(5, ET - 2, 4):
        b.fill(ea + 2, y, ez1, ea + 2, y + 2, ez1, "glass_pane")
        b.fill(ec, y, ez0 + 2, ec, y + 2, ez0 + 2, "glass_pane")
    for x in range(ea, ec + 1):                       # gilded surround of the dials
        for z in (ez0, ez1):
            b.set(x, ET - 1, z, "gold_block" if x in (ea, ec) else trim)
            b.set(x, ET + 3, z, "gold_block" if x in (ea, ec) else trim)
    clock(b, ea + 2, ET + 1, ez1, face="white_concrete", facing="south")
    clock(b, ea + 2, ET + 1, ez0, face="white_concrete", facing="north")
    for z in (ez0 + 1, ez0 + 2, ez0 + 3):
        for y in (ET, ET + 1, ET + 2):
            b.set(ec, y, z, "white_concrete")
    b.set(ec + 1, ET + 1, ez0 + 2, "polished_blackstone_button", face="wall", facing="east", powered=False)
    for y in (ET + 4, ET + 5):                        # the belfry
        for x in range(ea + 1, ec):
            b.set(x, y, ez0, "iron_bars")
            b.set(x, y, ez1, "iron_bars")
        for z in range(ez0 + 1, ez1):
            b.set(ea, y, z, "iron_bars")
            b.set(ec, y, z, "iron_bars")
    b.fill(ea, ET + 6, ez0, ec, ET + 6, ez1, trim)
    b.fill(ea + 1, ET + 3, ez0 + 1, ec - 1, ET + 3, ez1 - 1, "dark_oak_planks")
    b.set(ea + 2, ET + 4, ez0 + 2, "bell", attachment="floor", facing="south", powered=False)
    steep_spire(b, ea - 1, ec + 1, ez0 - 1, ez1 + 1, ET + 7, "deepslate_tile", tip="gold_block", shaft=3, needle=3)
    b.fill(ec - 1, ET + 7, ez0 + 0, ec - 1, ET + 7, ez0, "deepslate_tiles")
    furnish(b, x0, x1, z0, z1, 3, 4, carpet="green_carpet")
    # the terrace on the river front
    ground(b, "stone_bricks")
    b.fill(0, 0, 16, W - 1, 0, D - 1, "smooth_stone")
    for x in range(1, W - 1, 6):
        lamp_post(b, x, 1, D - 2, post="polished_blackstone_wall", height=3)
    return b


# ---------------------------------------------------------------- France: the Arc de Triomphe

def arc_de_triomphe():
    """Chalgrin's Arc de Triomphe de l'Etoile (1806-1836): a single great arch through the front, smaller arches
    through the sides, the four sculpture groups on the piers, high reliefs above them, the frieze, the cornice
    and the shield-studded attic."""
    W, D = 27, 15
    b = B(W, 33, D)
    b.open_air = True
    stone, tm, carve = "calcite", "smooth_quartz", "chiseled_quartz_block"
    x0, x1, z0, z1 = 2, 24, 2, 12
    cx, cz = 13, 7
    top = 28
    b.fill(x0, 1, z0, x1, top, z1, stone)
    b.fill(x0, 1, z0, x1, 1, z1, "polished_diorite")
    # the great arch, north-south: straight jambs to y=15, then a round head
    b.fill(cx - 3, 1, z0, cx + 3, 15, z1, "air")
    b.fill(cx - 2, 16, z0, cx + 2, 16, z1, "air")
    b.fill(cx - 1, 17, z0, cx + 1, 17, z1, "air")
    for z in (z0, z1):                                 # archivolt and keystone
        stairs(b, cx - 3, 16, z, tm, "east", half="top")
        stairs(b, cx + 3, 16, z, tm, "west", half="top")
        stairs(b, cx - 2, 17, z, tm, "east", half="top")
        stairs(b, cx + 2, 17, z, tm, "west", half="top")
        b.set(cx, 18, z, carve)
    # the side arches, east-west
    b.fill(x0, 1, cz - 1, x1, 10, cz + 1, "air")
    b.fill(x0, 11, cz, x1, 11, cz, "air")
    for x in range(x0, x1 + 1):
        if not (cx - 3 <= x <= cx + 3):
            b.set(x, 0, cz, "polished_diorite")
    for zz, dz in ((z1, 1), (z0, -1)):
        for xa in (x0 + 2, x1 - 6):
            # sculpture group on its pedestal: a winged figure over a crowd
            b.fill(xa, 2, zz + dz, xa + 4, 2, zz + dz, "polished_diorite")
            b.fill(xa + 1, 3, zz + dz, xa + 3, 5, zz + dz, "polished_diorite")
            b.fill(xa + 2, 6, zz + dz, xa + 2, 9, zz + dz, "polished_diorite")
            stairs(b, xa + 1, 8, zz + dz, "polished_diorite", "east", half="top")
            stairs(b, xa + 3, 8, zz + dz, "polished_diorite", "west", half="top")
            slab(b, xa + 2, 10, zz + dz, "polished_diorite")
            # the high relief panel above the impost
            b.fill(xa, 14, zz, xa + 4, 17, zz, carve)
            b.fill(xa + 1, 15, zz, xa + 3, 16, zz, "polished_diorite")
            # impost band on the pier only
            for x in range(xa - 2, xa + 7):
                if x0 <= x <= x1 and not (cx - 3 <= x <= cx + 3):
                    stairs(b, x, 12, zz + dz, tm, "north" if dz > 0 else "south", half="top")
    for xx in (x0, x1):                                # reliefs on the ends too
        b.fill(xx, 14, z0 + 2, xx, 17, z1 - 2, carve)
        b.fill(xx, 15, z0 + 3, xx, 16, z1 - 3, "polished_diorite")
    # the frieze (the departure and return of the armies), cornice, attic with its shields, crowning cornice
    b.walls(x0, 20, z0, x1, 21, z1, carve)
    cornice(b, x0, x1, z0, z1, 22, tm)
    b.walls(x0, 23, z0, x1, 23, z1, "polished_diorite")
    for x in range(x0 + 1, x1, 2):
        for zz in (z0, z1):
            b.set(x, 25, zz, carve)
    for z in range(z0 + 1, z1, 2):
        for xx in (x0, x1):
            b.set(xx, 25, z, carve)
    cornice(b, x0, x1, z0, z1, top, tm)
    for x in range(x0, x1 + 1):
        for zz in (z0, z1):
            slab(b, x, top + 1, zz, tm)
    for z in range(z0, z1 + 1):
        slab(b, x0, top + 1, z, tm)
        slab(b, x1, top + 1, z, tm)
    b.fill(x0 + 1, top, z0 + 1, x1 - 1, top, z1 - 1, "smooth_stone")
    for y in range(top + 1, top + 4):
        b.set(cx, y, cz, "iron_bars")
    b.set(cx, top + 4, cz, "blue_banner", rotation=0)
    # the place de l'Etoile: paving, lamps at the corners
    ground(b, "polished_andesite")
    for x in range(W):
        for z in range(D):
            if (x + z) % 4 == 0 and not solid_at(b, x, 1, z):
                b.set(x, 0, z, "smooth_stone")
    for x in (0, W - 1):
        for z in (0, D - 1):
            lamp_post(b, x, 1, z, post="polished_blackstone_wall", height=3)
    return b


# ---------------------------------------------------------------- Prussia: the Brandenburg Gate

def brandenburg_gate():
    """Langhans' Brandenburger Tor (1788-1791): twelve Doric columns in two rows making five passages (the middle
    one wider), cross walls between, a triglyph frieze, the stepped attic and Schadow's copper quadriga; the two
    small guard temples at the sides."""
    W, D = 39, 11
    b = B(W, 24, D)
    b.open_air = True
    stone, col, tm = "smooth_sandstone", "cut_sandstone", "smooth_sandstone"
    z0, z1 = 3, 7
    piers = [5, 10, 15, 22, 27, 32]                  # each pier 2 wide: x, x+1
    for x in piers:
        for xx in (x, x + 1):
            pillar(b, xx, 1, 10, z1, shaft=col, cap=stone, base=stone)
            pillar(b, xx, 1, 10, z0, shaft=col, cap=stone, base=stone)
            b.fill(xx, 1, z0 + 1, xx, 10, z1 - 1, stone)
        b.fill(x, 4, z0 + 2, x + 1, 6, z0 + 2, "chiseled_sandstone")
    xa, xb = 4, 34
    b.fill(xa, 11, z0, xb, 11, z1, stone)            # architrave
    for x in range(xa, xb + 1):                       # frieze: triglyphs and metopes
        for zz in (z0, z1):
            b.set(x, 12, zz, "chiseled_sandstone" if x % 2 == 0 else col)
    b.fill(xa + 1, 12, z0 + 1, xb - 1, 12, z1 - 1, stone)
    for zz in (z0, z1):
        b.set(xa, 12, zz, col)
        b.set(xb, 12, zz, col)
    for z in range(z0, z1 + 1):
        b.set(xa, 12, z, "chiseled_sandstone" if z % 2 else col)
        b.set(xb, 12, z, "chiseled_sandstone" if z % 2 else col)
    b.fill(xa, 13, z0, xb, 13, z1, stone)
    cornice(b, xa, xb, z0, z1, 13, tm)
    # the stepped attic with its relief panel
    b.fill(9, 14, z0, 29, 15, z1, stone)
    b.fill(11, 16, z0, 27, 16, z1, stone)
    for zz in (z0, z1):
        b.fill(14, 15, zz, 24, 15, zz, "chiseled_sandstone")
    for x in (9, 29):
        stairs(b, x - 1, 14, (z0 + z1) // 2, tm, "east")
        stairs(b, x + 1, 14, (z0 + z1) // 2, tm, "west")
    b.fill(xa, 14, z0, 8, 14, z1, "sandstone_slab", type="bottom", waterlogged=False)
    b.fill(30, 14, z0, xb, 14, z1, "sandstone_slab", type="bottom", waterlogged=False)
    # the quadriga: four copper horses abreast drawing Victoria's chariot towards the city (east in Berlin)
    cu = "oxidized_copper"
    for hx in (16, 18, 20, 22):
        b.set(hx, 17, z1 - 1, cu)
        b.set(hx, 17, z1 - 3, cu)
        b.fill(hx, 18, z1 - 3, hx, 18, z1 - 1, cu)
        b.set(hx, 19, z1, cu)
        b.set(hx, 19, z1 - 1, cu)
    b.fill(17, 17, z0, 21, 18, z0, "oxidized_cut_copper")
    b.fill(19, 19, z0, 19, 21, z0, cu)
    b.set(19, 22, z0, "iron_bars")
    b.set(19, 23, z0, "lightning_rod", facing="up", powered=False, waterlogged=False)
    b.set(18, 20, z0, cu)
    b.set(20, 20, z0, cu)
    # the guard temples at both ends
    for (a, c) in ((0, 3), (35, 38)):
        b.walls(a, 1, z0 - 1, c, 6, z1, stone)
        b.fill(a + 1, 0, z0, c - 1, 0, z1 - 1, "spruce_planks")
        door(b, a + 1 if a == 0 else c - 1, 1, z1, facing="south", wood="spruce")
        for x in (a, c):
            pillar(b, x, 1, 6, z1 + 1, shaft=col, cap=stone)
        for x in range(a, c + 1):
            for z in range(z0 - 1, z1 + 2):
                slab(b, x, 7, z, tm)
        b.fill(a + 1, 7, z0, c - 1, 7, z1, stone)
    # the Pariser Platz: paving, lamps
    ground(b, "stone_bricks")
    for x in range(W):
        b.set(x, 0, D - 1, "polished_andesite")
        b.set(x, 0, 0, "polished_andesite")
    for x in (2, W - 3):
        lamp_post(b, x, 1, D - 1, post="polished_blackstone_wall", height=3)
    return b


def royal_palace_amsterdam():
    """Van Campen's Town Hall on the Dam (1648-1665), the Royal Palace since 1808: a severe sandstone block of
    four storeys with two orders of pilasters, a shallow central risalit with a sculpted pediment, seven small
    arched doors for the seven provinces (no grand entrance), and the domed cupola with its cog-ship weathervane."""
    W, D = 41, 24
    b = B(W, 38, D)
    wall, pil, tm = "smooth_sandstone", "cut_sandstone", "sandstone"
    x0, x1, z0, z1 = 2, 38, 4, 18
    cx = 20
    H = shell(b, x0, x1, z0, z1, 4, 4, wall, base="stone_bricks", floor="spruce_planks")
    b.fill(x0 + 1, 0, z0 + 1, x1 - 1, 0, z1 - 1, "polished_diorite")       # the marble Citizens' Hall
    # the central risalit, one block proud of the front
    ra, rc = cx - 7, cx + 7
    b.fill(ra, 1, z1 + 1, rc, H, z1 + 1, wall)
    b.fill(ra, 1, z1 + 1, rc, 1, z1 + 1, "stone_bricks")
    fenestrate(b, x0, x1, z0, z1, 4, 4, step=2, tall=2, kinds=("sill",), front=False, trim=pil, tm=tm)
    for k in range(4):                                # front windows (through the risalit where it stands)
        y = 4 * k + 2
        for x in spots(x0, x1, 2):
            if k == 0 and ra <= x <= rc:
                continue
            zf = z1 + 1 if ra <= x <= rc else z1
            win(b, x, y, zf, 0, 1, kind="sill", tm=tm, trim=pil)
            if zf != z1:
                b.fill(x, y, z1, x, y + 1, z1, "glass_pane")
    # two orders of pilasters (Corinthian over Composite), bands between them
    for x in [x0, x1] + [x for x in range(x0 + 3, x1, 4)]:
        zf = z1 + 1 if ra <= x <= rc else z1
        b.fill(x, 2, zf, x, H - 1, zf, pil)
        b.fill(x, 2, z0, x, H - 1, z0, pil)
    for y in (8, H):
        band(b, x0, x1, z0, z1, y, pil)
        b.fill(ra, y, z1 + 1, rc, y, z1 + 1, pil)
    cornice(b, x0, x1, z0, z1, H, tm, front=False)
    for x in range(x0, x1 + 1):
        stairs(b, x, H, (z1 + 2) if ra <= x <= rc else (z1 + 1), tm, "north", half="top")
    # the seven little arched doors of the provinces
    for i, x in enumerate(range(ra + 1, rc, 2)):
        door(b, x, 1, z1 + 1, facing="south", wood="dark_oak")
        b.fill(x, 1, z1, x, 2, z1, "air")
        b.set(x, 3, z1 + 1, "glass_pane")
        b.set(x, 4, z1 + 1, pil)
        stairs(b, x - 1, 4, z1 + 2, tm, "east", half="top")
        stairs(b, x + 1, 4, z1 + 2, tm, "west", half="top")
    # the pediment with Quellinus' relief, Atlas with the globe on its apex
    pediment(b, cx, 8, H + 1, z1 + 1, fill=wall, mat=tm)
    b.fill(cx - 4, H + 2, z1 + 1, cx + 4, H + 3, z1 + 1, "chiseled_sandstone")
    b.fill(cx - 2, H + 4, z1 + 1, cx + 2, H + 5, z1 + 1, "chiseled_sandstone")
    b.set(cx, H + 9, z1 + 1, "gold_block")
    # the roof: low and leaded, behind the cornice
    rt = low_hip(b, x0, x1, z0, z1, H + 1, "deepslate_tile", rings=4)
    # the cupola: an octagonal drum with arched windows, a copper dome, a lantern and the gilded cog ship
    cz = (z0 + z1) // 2
    for y in range(rt + 1, rt + 6):
        ring(b, cx, cz, y, 3.2, wall)
        for (dx, dz) in ((3, 0), (-3, 0), (0, 3), (0, -3)):
            if y in (rt + 2, rt + 3, rt + 4):
                b.set(cx + dx, y, cz + dz, "glass_pane")
    fill_disc(b, cx, cz, rt + 6, 3.2, pil)
    t = dome(b, cx, cz, rt + 7, 3, "oxidized_cut_copper", squash=0.9, finial=None)
    for y in (t + 1, t + 2):
        b.set(cx, y, cz, "oxidized_copper")
    b.set(cx, t + 3, cz, "gold_block")
    b.set(cx, t + 4, cz, "iron_bars")
    slab(b, cx - 1, t + 5, cz, "cut_copper")
    b.set(cx, t + 5, cz, "gold_block")
    slab(b, cx + 1, t + 5, cz, "cut_copper")
    b.set(cx, t + 6, cz, "iron_bars")
    furnish(b, x0, x1, z0, z1, 4, 4, carpet="orange_carpet")
    # the Dam: cobbles and lamps
    ground(b, "stone_bricks")
    for x in range(0, W, 2):
        b.set(x, 0, D - 1, "polished_andesite")
    for x in (4, W - 5):
        lamp_post(b, x, 1, D - 2, post="polished_blackstone_wall", height=3)
    return b


def galleria_vittorio_emanuele():
    """Mengoni's Galleria Vittorio Emanuele II, Milan (1865-1877): two glass-vaulted arcades crossing under an
    octagon with a glass dome, three storeys of shops and offices behind cream fronts on both sides, and the
    triumphal entrance arch on the Piazza del Duomo."""
    W, D = 39, 37
    b = B(W, 34, D)
    wall, trim, tm = "smooth_sandstone", "smooth_quartz", "smooth_quartz"
    floors, sh = 3, 5
    H = floors * sh
    ax0, ax1 = 16, 22                 # house fronts along the north-south arcade (walk x 17..21)
    az0, az1 = 14, 20                 # house fronts along the east-west arcade (walk z 15..19)
    cx, cz = 19, 17
    quads = [(1, ax0, 1, az0), (ax1, W - 2, 1, az0), (1, ax0, az1, D - 2), (ax1, W - 2, az1, D - 2)]
    for (a, c, p, q) in quads:
        shell(b, a, c, p, q, floors, sh, wall, base="polished_andesite", floor="oak_planks")
        band(b, a, c, p, q, sh, trim)
        band(b, a, c, p, q, 2 * sh, trim)
        cornice(b, a, c, p, q, H, tm)
        balustrade(b, a, c, p, q, H + 1, every=3)
        low_hip(b, a + 1, c - 1, p + 1, q - 1, H + 1, "polished_andesite", rings=2)
    # outer fronts: windows with pediments on the piano nobile
    for (a, c, p, q) in quads:
        outer = []
        if p == 1:
            outer.append("back")
        if q == D - 2:
            outer.append("front")
        fenestrate(b, a, c, p, q, floors, sh, step=3, tall=[2, 3, 2], kinds=("hood", "ped", "key"),
                   front="front" in outer, back="back" in outer, sides=False)
        for x, dx in ((a, -1), (c, 1)):
            if (dx < 0 and a == 1) or (dx > 0 and c == W - 2):
                for k in range(floors):
                    for z in spots(p, q, 3):
                        win(b, x, k * sh + 2, z, dx, 0, kind="hood")
    # the arcade fronts: glazed shopfronts between pilasters, arched windows above, a door to every block
    def arcade_front(cells, dx, dz):
        for i, (x, z) in enumerate(cells):
            if i % 4 == 0:
                b.fill(x, 1, z, x, H - 1, z, trim)
                continue
            b.fill(x, 1, z, x, 3, z, "glass_pane")
            b.set(x, 1, z, "polished_andesite")
            for k in (1, 2):
                if i % 2 == 0:
                    b.fill(x, k * sh + 2, z, x, k * sh + 3, z, "glass_pane")
                    b.set(x + dx, k * sh + 4, z + dz, "chiseled_quartz_block")
        x, z = cells[len(cells) // 2 + (1 if (len(cells) // 2) % 4 == 0 else 0)]
        door(b, x, 1, z, facing=DIRN[(dx, dz)], wood="dark_oak")
    arcade_front([(ax0, z) for z in range(2, az0)], -1, 0)
    arcade_front([(ax1, z) for z in range(2, az0)], 1, 0)
    arcade_front([(ax0, z) for z in range(az1 + 1, D - 2)], -1, 0)
    arcade_front([(ax1, z) for z in range(az1 + 1, D - 2)], 1, 0)
    arcade_front([(x, az0) for x in range(2, ax0)], 0, -1)
    arcade_front([(x, az1) for x in range(2, ax0)], 0, 1)
    arcade_front([(x, az0) for x in range(ax1 + 1, W - 2)], 0, -1)
    arcade_front([(x, az1) for x in range(ax1 + 1, W - 2)], 0, 1)
    # the vaults: glass on iron ribs
    for z in range(0, D):
        if az0 <= z <= az1 or z >= D - 2:
            continue
        g = "polished_blackstone" if z % 4 == 0 else "glass"
        for (x, y) in ((17, H + 1), (21, H + 1), (18, H + 2), (20, H + 2), (19, H + 3)):
            b.set(x, y, z, g)
    for x in range(0, W):
        if ax0 <= x <= ax1:
            continue
        g = "polished_blackstone" if x % 4 == 0 else "glass"
        for (z, y) in ((15, H + 1), (19, H + 1), (16, H + 2), (18, H + 2), (17, H + 3)):
            b.set(x, y, z, g)
    # the octagon: the corners cut back, a glass dome on iron ribs, a lantern
    for (x, z) in ((ax0, az0), (ax1, az0), (ax0, az1), (ax1, az1)):
        b.fill(x, 1, z, x, H, z, trim)
    t = dome(b, cx, cz, H + 1, 5, "glass", squash=0.9, finial=None)
    for y in range(H + 1, t + 1):                     # ribs: the glass on the eight axes becomes iron
        for (dx, dz) in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
            for r in range(0, 7):
                p = (cx + dx * r, y, cz + dz * r)
                if p in b.blocks and b.blocks[p][0] == "minecraft:glass":
                    b.set(*p, "polished_blackstone")
    b.set(cx, t + 1, cz, "gold_block")
    b.set(cx, t + 2, cz, "lightning_rod", facing="up", powered=False, waterlogged=False)
    # the floor: grey stone with the coats of arms in mosaic under the dome (Turin's bull among them)
    b.fill(0, 0, 0, W - 1, 0, D - 1, "polished_andesite")
    for x in range(17, 22):
        for z in range(0, D):
            if (x + z) % 2 == 0:
                b.set(x, 0, z, "white_terracotta")
    for x in range(0, W):
        for z in range(15, 20):
            if (x + z) % 2 == 0 and not (17 <= x <= 21):
                b.set(x, 0, z, "white_terracotta")
    for dx, dz in disc_cells(2.2):
        b.set(cx + dx, 0, cz + dz, "red_terracotta" if (dx + dz) % 2 else "white_terracotta")
    b.set(cx, 0, cz, "blue_terracotta")
    for z in range(3, D - 3, 6):
        hang_lantern(b, cx, H - 2, z)
    # the triumphal arch on the Piazza del Duomo
    fa, fc, fz0, fz1 = 13, 25, D - 2, D - 1
    top = H + 8
    b.fill(fa, 1, fz0, fc, top, fz1, wall)
    b.fill(17, 1, fz0, 21, H + 2, fz1, "air")
    b.fill(18, H + 3, fz0, 20, H + 3, fz1, "air")
    b.set(19, H + 4, fz0, "air")
    b.set(19, H + 4, fz1, "air")
    stairs(b, 17, H + 3, fz1, tm, "east", half="top")
    stairs(b, 21, H + 3, fz1, tm, "west", half="top")
    stairs(b, 18, H + 4, fz1, tm, "east", half="top")
    stairs(b, 20, H + 4, fz1, tm, "west", half="top")
    b.set(19, H + 5, fz1, "chiseled_quartz_block")
    for x in (14, 15, 23, 24):                        # paired columns either side
        pillar(b, x, 1, H + 3, fz1)
    for x in (fa, fc):
        b.fill(x, 1, fz1, x, top, fz1, trim)
    for y in (sh, H + 4):
        b.fill(fa, y, fz1, fc, y, fz1, trim)
    b.fill(fa, top, fz0, fc, top, fz1, trim)
    for x in range(fa, fc + 1):
        b.set(x, top + 1, fz1, "diorite_wall" if (x - fa) % 3 else trim)
    b.fill(17, H + 6, fz1, 21, H + 7, fz1, "chiseled_quartz_block")
    b.opening(17, 1, fz0, 21, H + 4, fz1)
    return b


def imperial_palace():
    """The Kyoto Gosho as rebuilt in 1855: the Shishinden throne hall on its raised cypress floor under a huge
    hipped-gable (irimoya) roof of cypress bark, a veranda with railings and the broad front stair, the Sakon
    cherry and Ukon mandarin before it, the white gravel court, the tiled earthen walls with their white lines and
    the Kenreimon gate."""
    W, D = 37, 37
    b = B(W, 22, D)
    post, beam, roof, plaster = "stripped_spruce_log", None, "dark_oak", "white_concrete"
    # the court and the tsuiji walls
    b.fill(0, 0, 0, W - 1, 0, D - 1, "gravel")
    b.fill(2, 0, 17, W - 3, 0, D - 3, "calcite")
    for (x, z) in [(x, 1) for x in range(1, W - 1)] + [(x, D - 2) for x in range(1, W - 1)] + \
                  [(1, z) for z in range(1, D - 1)] + [(W - 2, z) for z in range(1, D - 1)]:
        b.set(x, 1, z, "stone_bricks")
        b.set(x, 2, z, "smooth_sandstone")
        b.set(x, 3, z, "white_concrete")
        b.set(x, 4, z, "smooth_sandstone")
        slab(b, x, 5, z, "deepslate_tile")
    for x in range(0, W):
        for z, f in ((0, "south"), (2, "north"), (D - 3, "south"), (D - 1, "north")):
            if 1 <= x <= W - 2 or z in (0, D - 1):
                stairs(b, x, 5, z, "deepslate_tile", f)
    for z in range(1, D - 1):
        for x, f in ((0, "east"), (2, "west"), (W - 3, "east"), (W - 1, "west")):
            if not solid_at(b, x, 5, z):
                stairs(b, x, 5, z, "deepslate_tile", f)
    # the Kenreimon: four pairs of plain posts, three passages, its own irimoya roof
    zw = D - 2
    b.fill(15, 1, zw, 21, 5, zw, "air")
    b.fill(14, 0, zw - 1, 22, 0, zw + 1, "stone_bricks")
    for x in (14, 16, 20, 22):
        for z in (zw - 1, zw + 1):
            pillar(b, x, 1, 6, z, shaft=post, cap=None)
    b.fill(13, 7, zw - 1, 23, 7, zw + 1, "spruce_planks")
    for i, y in enumerate((8, 9)):
        stair_ring(b, 12 + i, 24 - i, zw - 2 + i, min(D - 1, zw + 2 - i), y, roof)
    b.fill(14, 9, zw, 22, 9, zw, "spruce_planks")
    gable_roof(b, 14, 22, zw - 1, zw + 1, 10, mat=roof, gable="spruce_planks")
    b.opening(15, 1, zw, 21, 6, zw)
    # the Shishinden: veranda on posts, the hall, the stair, the roof
    vx0, vx1, vz0, vz1 = 5, 31, 4, 16
    hx0, hx1, hz0, hz1 = 7, 29, 6, 14
    for x in range(vx0, vx1 + 1):
        for z in range(vz0, vz1 + 1):
            edge = x in (vx0, vx1) or z in (vz0, vz1)
            if (edge and (x + z) % 2 == 0) or (x in (hx0, hx1) and z in (hz0, hz1)):
                b.set(x, 1, z, post, axis="y")
            b.set(x, 2, z, "spruce_planks")
    b.fill(hx0 + 1, 1, hz0 + 1, hx1 - 1, 1, hz1 - 1, "stone")
    for x in range(hx0, hx1 + 1):
        for z in range(hz0, hz1 + 1):
            if not (x in (hx0, hx1) or z in (hz0, hz1)):
                continue
            postcol = ((x - hx0) % 3 == 0 and z in (hz0, hz1)) or ((z - hz0) % 4 == 0 and x in (hx0, hx1))
            for y in range(3, 10):
                if postcol:
                    b.set(x, y, z, post, axis="y")
                elif y in (6, 9):
                    b.set(x, y, z, post, axis="x" if z in (hz0, hz1) else "z")
                elif y == 3:
                    b.set(x, y, z, "spruce_planks")
                else:
                    b.set(x, y, z, plaster)
    for x in range(hx0 + 1, hx1):                      # the shitomi lattice shutters, hooked up on the front
        if (x - hx0) % 3:
            b.set(x, 7, hz1, "spruce_planks")
            b.set(x, 8, hz1, "spruce_planks")
            b.set(x, 7, hz1 + 1, "spruce_trapdoor", facing="south", half="top", open=False, powered=False,
                  waterlogged=False)
    b.fill(hx0 + 1, 9, hz0 + 1, hx1 - 1, 9, hz1 - 1, "spruce_planks")
    b.room(hx0 + 1, 3, hz0 + 1, hx1 - 1, 8, hz1 - 1)
    cx = (hx0 + hx1) // 2
    door(b, cx, 3, hz1, facing="south", wood="spruce")
    for x in range(vx0, vx1 + 1):                       # veranda railing
        for z in (vz0, vz1):
            if not (cx - 3 <= x <= cx + 3 and z == vz1):
                b.set(x, 3, z, "spruce_fence")
    for z in range(vz0, vz1 + 1):
        b.set(vx0, 3, z, "spruce_fence")
        b.set(vx1, 3, z, "spruce_fence")
    for x in range(cx - 3, cx + 4):                    # the eighteen-step stair, here three
        stairs(b, x, 1, vz1 + 2, "spruce", "north")
        b.set(x, 1, vz1 + 1, "spruce_planks")
        stairs(b, x, 2, vz1 + 1, "spruce", "north")
        b.set(x, 1, vz1, "spruce_planks")
    for x in (cx - 4, cx + 4):
        b.fill(x, 1, vz1 + 1, x, 2, vz1 + 1, "spruce_planks")
        b.set(x, 1, vz1 + 2, "spruce_planks")
        b.set(x, 3, vz1 + 1, "spruce_fence")
    # posts at the veranda's edge carry a beam ring under the eaves
    for x in range(vx0, vx1 + 1):
        for z in range(vz0, vz1 + 1):
            if not (x in (vx0, vx1) or z in (vz0, vz1)):
                continue
            if ((x - vx0) % 4 == 0 and z in (vz0, vz1)) or ((z - vz0) % 4 == 0 and x in (vx0, vx1)):
                if not (z == vz1 and cx - 3 <= x <= cx + 3):
                    b.fill(x, 3, z, x, 8, z, post, axis="y")
            b.set(x, 9, z, post, axis="x" if z in (vz0, vz1) else "z")
    # the irimoya roof of cypress bark: hipped skirt, then a gable on top
    for i in range(3):
        stair_ring(b, vx0 - 1 + i, vx1 + 1 - i, vz0 - 1 + i, vz1 + 1 - i, 10 + i, roof)
    gable_roof(b, vx0 + 3, vx1 - 3, vz0 + 2, vz1 - 2, 13, mat=roof, gable="spruce_planks")
    for x in range(vx0 + 2, vx1 - 1):                  # under the third ring, keep the gable base closed
        for z in (vz0 + 2, vz1 - 2):
            if not solid_at(b, x, 12, z):
                b.set(x, 12, z, roof + "_planks")
    rz = (vz0 + vz1) // 2
    for x in range(vx0 + 3, vx1 - 2):
        b.set(x, 13 + (vz1 - vz0 - 4) // 2 + 1, rz, "dark_oak_planks")
    for x in (vx0 + 3, vx1 - 3):
        b.set(x, 13 + (vz1 - vz0 - 4) // 2 + 2, rz, "dark_oak_planks")
    # the throne (Takamikura) and lamps
    for x in range(cx - 1, cx + 2):
        b.set(x, 3, hz0 + 2, "black_carpet")
    b.set(cx, 3, hz0 + 1, "dark_oak_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    for x in (cx - 6, cx + 6):
        hang_lantern(b, x, 7, (hz0 + hz1) // 2)
    # the Sakon cherry (east) and the Ukon mandarin (west)
    tree(b, cx + 7, 1, vz1 + 4, "cherry", height=4, radius=2, top=2)
    tree(b, cx - 7, 1, vz1 + 4, "jungle", height=3, radius=1, top=2)
    for x in (4, W - 5):
        for z in (20, 30):
            b.set(x, 1, z, "stone_brick_wall")
            b.set(x, 2, z, "stone_brick_wall")
            b.set(x, 3, z, "lantern", hanging=False, waterlogged=False)
            slab(b, x, 4, z, "stone_brick")
    return b


def winter_palace():
    """Rastrelli's Winter Palace, St Petersburg (1754-1762, restored after the 1837 fire): a long three-storey
    baroque front in sea-green with white columns in two tiers before every bay, the three gate arches on Palace
    Square, a balustrade crowded with statues and urns, and the Alexander Column (1834) before it."""
    W, D = 47, 27
    b = B(W, 30, D)
    wall, trim, tm, col = "oxidized_copper", "smooth_quartz", "smooth_quartz", "quartz_pillar"
    x0, x1, z0, z1 = 1, 45, 4, 17
    cx = 23
    sh, floors = 5, 3
    H = shell(b, x0, x1, z0, z1, floors, sh, wall, base="polished_diorite", floor="oak_planks")
    ra, rc = cx - 6, cx + 6
    b.fill(ra, 1, z1 + 1, rc, H, z1 + 2, wall)
    b.fill(ra, 1, z1 + 1, rc, 1, z1 + 2, "polished_diorite")
    band(b, x0, x1, z0, z1, sh, trim)
    b.fill(ra, sh, z1 + 1, rc, sh, z1 + 2, trim)
    wins = spots(x0, x1, 4, margin=3)
    kinds = {0: ("key", 2, 2), 1: ("ped", 3, 6), 2: ("key", 2, 12)}
    for k, (kind, tall, y) in kinds.items():
        for x in wins:
            for zz, dz in ((z1, 1), (z0, -1)):
                zf = z1 + 2 if (dz > 0 and ra <= x <= rc) else zz
                if k == 0 and dz > 0 and ra <= x <= rc:
                    continue
                win(b, x, y, zf, 0, dz, tall=tall, kind=kind)
                if zf != zz:
                    b.fill(x, y, z1, x, y + tall - 1, z1 + 1, "glass_pane")
        for z in spots(z0, z1, 4, margin=2):
            for xx, dx in ((x0, -1), (x1, 1)):
                win(b, xx, y, z, dx, 0, tall=tall, kind=kind)
    # two tiers of white columns before the piers, gilded capitals on the upper tier
    for x in [w + 2 for w in wins[:-1]] + [x0 + 1, x1 - 1]:
        for zz, dz in ((z1, 1), (z0, -1)):
            zf = (z1 + 3) if (dz > 0 and ra <= x <= rc) else zz + dz
            pillar(b, x, 1, sh - 1, zf, col, trim)
            pillar(b, x, sh + 1, H - 1, zf, col, "gold_block" if dz > 0 else trim)
            b.set(x, sh, zf, trim)
            b.set(x, H, zf, trim)
    cornice(b, x0, x1, z0, z1, H, tm, front=False)
    for x in range(x0, x1 + 1):
        zf = z1 + 3 if ra <= x <= rc else z1 + 1
        b.fill(x, H, z1 + 1, x, H, zf - 1, trim)
        stairs(b, x, H, zf, tm, "north", half="top")
    # the three gate arches of the main front
    for (a, c) in ((cx - 1, cx + 1), (cx - 5, cx - 4), (cx + 4, cx + 5)):
        b.fill(a, 1, z1 + 1, c, 4, z1 + 2, "air")
        for x in range(a, c + 1):
            b.set(x, 0, z1 + 1, "polished_andesite")
            b.set(x, 0, z1 + 2, "polished_andesite")
        stairs(b, a, 4, z1 + 2, tm, "east", half="top")
        stairs(b, c, 4, z1 + 2, tm, "west", half="top")
        for x in range(a, c + 1):
            door(b, x, 1, z1, facing="south", wood="dark_oak", hinge="left" if x <= (a + c) // 2 else "right")
    # balustrade, statues and urns; the raised attic over the centre with gilding
    zf_of = lambda x: z1 + 2 if ra <= x <= rc else z1                    # noqa: E731
    balustrade(b, x0, x1, z0, z1, H + 1, every=4, statue="polished_blackstone_wall", front=False)
    for x in range(x0, x1 + 1):
        zf = zf_of(x)
        if (x - x0) % 4 == 0 or x in (ra, rc):
            statue(b, x, H + 1, zf, ped=trim, fig="polished_blackstone_wall")
        else:
            b.set(x, H + 1, zf, "diorite_wall")
        if ra <= x <= rc:
            b.fill(x, H + 1, z1, x, H + 1, z1 + 1, "smooth_stone")
    for x in (ra, rc):
        for z in (z1, z1 + 1):
            b.set(x, H + 1, z, "diorite_wall")
    pediment(b, cx, 4, H + 1, z1 + 2, fill=wall, mat=tm, centre="gold_block")
    b.set(cx, H + 6, z1 + 2, "gold_block")
    low_hip(b, x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1, "polished_andesite", rings=3)
    furnish(b, x0, x1, z0, z1, floors, sh, carpet="red_carpet")
    # Palace Square: granite setts and the Alexander Column with its angel
    ground(b, "stone_bricks")
    for x in range(0, W):
        for z in range(z1 + 3, D):
            if (x + z) % 3 == 0:
                b.set(x, 0, z, "polished_andesite")
    ac, az = 6, D - 3
    b.fill(ac - 1, 1, az - 1, ac + 1, 2, az + 1, "polished_granite")
    for x in (ac - 1, ac + 1):
        for z in (az - 1, az + 1):
            b.set(x, 3, z, "polished_granite_slab", type="bottom", waterlogged=False)
    for y in range(3, 14):
        b.set(ac, y, az, "polished_granite")
    b.set(ac, 14, az, "cut_copper")
    b.set(ac, 15, az, "cut_copper")
    b.set(ac, 16, az, "lightning_rod", facing="up", powered=False, waterlogged=False)
    return b


def court_palace(b, x0, x1, z0, z1, wing, floors, sh, wall, base, gate, floor="oak_planks"):
    """Four wings round a courtyard; the south wing split by a gate passage (gate = (a, c) in x). Returns H and
    the list of wing boxes."""
    ga, gc = gate
    zi0, zi1 = z0 + wing - 1, z1 - wing + 1
    boxes = [(x0, x1, z0, zi0), (x0, x0 + wing - 1, zi0, zi1), (x1 - wing + 1, x1, zi0, zi1),
             (x0, ga - 1, zi1, z1), (gc + 1, x1, zi1, z1)]
    H = floors * sh
    for (a, c, p, q) in boxes:
        shell(b, a, c, p, q, floors, sh, wall, base=base, floor=floor)
    b.fill(ga, sh, zi1, gc, H, z1, wall)
    b.fill(ga, 0, zi1, gc, 0, z1, "stone_bricks")
    b.fill(ga, 1, zi1, gc, sh - 1, z1, "air")
    b.fill(x0 + wing, 0, zi0 + 1, x1 - wing, 0, zi1 - 1, "stone_bricks")
    return H, boxes


def stockholm_palace():
    """Tessin's Royal Palace, Stockholm (1697-1754): an Italian baroque palazzo of four wings round a square
    court, warm ochre render over a rusticated ground storey, plain windows with alternating heads, a balustrade
    hiding the roof, and the south front's triumphal-arch centre with giant columns over the gate to the court."""
    W, D = 43, 37
    b = B(W, 28, D)
    wall, trim, tm, pil = "yellow_terracotta", "smooth_sandstone", "smooth_sandstone", "cut_sandstone"
    x0, x1, z0, z1, cx = 1, 41, 1, 35, 21
    sh, floors = 4, 4
    H, boxes = court_palace(b, x0, x1, z0, z1, 7, floors, sh, wall, "stone_bricks", (cx - 1, cx + 1))
    for (a, c, p, q) in boxes:
        b.walls(a, 1, p, c, 3, q, "sandstone")            # rusticated ground storey
        for y in (1, 3):
            band(b, a, c, p, q, y, pil)
        band(b, a, c, p, q, 4, trim)
        band(b, a, c, p, q, 12, trim)
        fenestrate(b, a, c, p, q, floors, sh, step=3, tall=2, kinds=("sill", "ped", "hood", "sill"), trim=trim,
                   tm=tm, skip=lambda x, y, z: z == z1 and abs(x - cx) <= 5)
        cornice(b, a, c, p, q, H, tm)
        balustrade(b, a, c, p, q, H + 1, post="sandstone_wall", ped=trim, every=3)
        b.fill(a + 1, H + 1, p + 1, c - 1, H + 1, q - 1, "smooth_stone_slab", type="bottom", waterlogged=False)
    # the south front's centre: four giant columns on a rusticated base, the arched gate between them
    ra, rc = cx - 5, cx + 5
    b.fill(ra, 1, z1 + 1, rc, H, z1 + 1, wall)
    b.fill(ra, 1, z1 + 1, rc, 3, z1 + 1, "smooth_sandstone")
    b.fill(cx - 1, 1, z1 + 1, cx + 1, 4, z1 + 1, "air")
    stairs(b, cx - 1, 4, z1 + 1, tm, "east", half="top")
    stairs(b, cx + 1, 4, z1 + 1, tm, "west", half="top")
    b.set(cx, 5, z1 + 1, "chiseled_sandstone")
    for x in (ra, ra + 2, rc - 2, rc):
        pillar(b, x, 5, H - 1, z1 + 2, shaft="cut_sandstone", cap="chiseled_sandstone", base="smooth_sandstone")
        b.fill(x, 1, z1 + 2, x, 4, z1 + 2, "smooth_sandstone")
    for k in (1, 2, 3):
        for x in (ra + 1, rc - 1, cx):
            win(b, x, 4 * k + 2, z1 + 1, 0, 1, tall=2, kind="sill", trim=trim, tm=tm)
            b.fill(x, 4 * k + 2, z1, x, 4 * k + 3, z1, "glass_pane")
    b.fill(ra, H, z1 + 1, rc, H + 2, z1 + 2, trim)
    for x in range(ra, rc + 1):
        stairs(b, x, H, z1 + 3, tm, "north", half="top")
        b.set(x, H + 3, z1 + 2, "sandstone_wall" if (x - ra) % 3 else trim)
    b.fill(cx - 2, H + 1, z1 + 2, cx + 2, H + 2, z1 + 2, "chiseled_sandstone")
    b.set(cx, H + 3, z1 + 2, "gold_block")
    for (a, c, p, q) in boxes:
        furnish(b, a, c, p, q, floors, sh, carpet="blue_carpet")
        hx = (a + c) // 2
        if q == z1 and c < cx:
            entry(b, c, 1, (p + q) // 2, facing="east", wood="dark_oak")
        elif q == z1:
            entry(b, a, 1, (p + q) // 2, facing="west", wood="dark_oak")
        elif p == z0:
            entry(b, hx, 1, q, facing="south", wood="dark_oak")
        elif a == x0:
            entry(b, c, 1, (p + q) // 2, facing="east", wood="dark_oak")
        else:
            entry(b, a, 1, (p + q) // 2, facing="west", wood="dark_oak")
    # the court: the Outer Court's lawn and paths, sentries' boxes by the gate
    b.fill(x0 + 7, 0, z0 + 7, x1 - 7, 0, z1 - 7, "grass_block")
    b.fill(cx - 1, 0, z0 + 7, cx + 1, 0, z1 - 7, "gravel")
    ground(b, "stone_bricks")
    return b


def royal_palace_madrid():
    """The Palacio Real, Madrid (Sacchetti, 1738-1755): a square block round a court in white Colmenar limestone
    on a grey granite base storey, giant Ionic and Tuscan columns and pilasters through the two main floors,
    a crowning balustrade with the statues of the kings, the clock and bells over the centre of the south front
    on the Plaza de la Armeria."""
    W, D = 43, 39
    b = B(W, 28, D)
    wall, trim, tm, base = "calcite", "smooth_quartz", "smooth_quartz", "polished_andesite"
    x0, x1, z0, z1, cx = 1, 41, 1, 35, 21
    sh, floors = 5, 3
    H, boxes = court_palace(b, x0, x1, z0, z1, 7, floors, sh, wall, base, (cx - 1, cx + 1))
    for (a, c, p, q) in boxes:
        b.walls(a, 1, p, c, sh - 1, q, "stone_bricks")             # the granite base storey
        band(b, a, c, p, q, sh, "polished_andesite")
        fenestrate(b, a, c, p, q, floors, sh, step=3, tall=[2, 3, 2], kinds=("sill", "ped", "key"),
                   skip=lambda x, y, z: z == z1 and abs(x - cx) <= 1 and y < sh)
        cornice(b, a, c, p, q, H, tm)
        balustrade(b, a, c, p, q, H + 1, post="diorite_wall", ped=trim, every=3, statue="diorite_wall")
        b.fill(a + 1, H + 1, p + 1, c - 1, H + 1, q - 1, "smooth_stone_slab", type="bottom", waterlogged=False)
        for zz, dz in ((p, -1), (q, 1)):                  # giant pilasters through the main floors
            for x in range(a + 1, c, 3):
                if solid_at(b, x, sh + 2, zz) and b.blocks[(x, sh + 2, zz)][0] == "minecraft:" + wall:
                    b.fill(x, sh + 1, zz, x, H - 1, zz, trim)
    # the south front's centre: four giant columns, the clock attic with the bells
    for x in (cx - 7, cx - 4, cx + 4, cx + 7):
        pillar(b, x, sh + 1, H - 1, z1 + 1, base=trim)
        b.fill(x, 1, z1 + 1, x, sh, z1 + 1, "stone_bricks")
    b.fill(cx - 8, H, z1 + 1, cx + 8, H, z1 + 1, trim)
    b.fill(cx - 4, H + 1, z1, cx + 4, H + 4, z1, wall)
    b.fill(cx - 4, H + 1, z1 - 1, cx + 4, H + 4, z1 - 1, wall)
    clock(b, cx, H + 2, z1, face=trim, facing="south")
    for x in (cx - 4, cx + 4):
        b.fill(x, H + 1, z1, x, H + 4, z1, trim)
    pediment(b, cx, 4, H + 5, z1, fill=wall, mat=tm)
    for x in (cx - 2, cx + 2):
        b.set(x, H + 7, z1 - 1, trim)
        b.set(x, H + 8, z1 - 1, "bell", attachment="floor", facing="south", powered=False)
    b.fill(cx - 3, H + 5, z1 - 1, cx + 3, H + 6, z1 - 1, wall)
    stairs(b, cx - 4, H + 5, z1 - 1, tm, "east")
    stairs(b, cx + 4, H + 5, z1 - 1, tm, "west")
    for (a, c, p, q) in boxes:
        furnish(b, a, c, p, q, floors, sh, carpet="red_carpet")
        if q == z1 and c < cx:
            entry(b, c, 1, (p + q) // 2, facing="east", wood="dark_oak")
        elif q == z1:
            entry(b, a, 1, (p + q) // 2, facing="west", wood="dark_oak")
        elif p == z0:
            entry(b, (a + c) // 2, 1, q, facing="south", wood="dark_oak")
        elif a == x0:
            entry(b, c, 1, (p + q) // 2, facing="east", wood="dark_oak")
        else:
            entry(b, a, 1, (p + q) // 2, facing="west", wood="dark_oak")
    # the Plaza de la Armeria: a paved square with a grid of granite bands
    ground(b, "smooth_sandstone")
    for x in range(W):
        for z in range(z1 + 1, D):
            if x % 4 == 0 or z % 4 == 0:
                if not solid_at(b, x, 1, z):
                    b.set(x, 0, z, "polished_andesite")
    for x in (3, W - 4):
        lamp_post(b, x, 1, D - 2, post="polished_blackstone_wall", height=3)
    return b


def dolmabahce_palace():
    """Balyan's Dolmabahce Palace on the Bosphorus (1843-1856): a long white marble waterside front of two
    storeys crowded with paired columns, arched windows and carved friezes, the taller domed Ceremonial Hall in
    the middle, the quay with its iron railing and the ornate sea gates."""
    W, D = 49, 27
    b = B(W, 30, D)
    wall, pil, frieze, col, tm = "smooth_quartz", "quartz_bricks", "chiseled_quartz_block", "quartz_pillar", "quartz"
    x0, x1, z0, z1 = 1, 47, 3, 14
    sh, floors = 5, 2
    H = shell(b, x0, x1, z0, z1, floors, sh, wall, base="polished_diorite", floor="dark_oak_planks")
    ha, hc = 17, 31
    H2 = shell(b, ha, hc, z0, z1 + 1, 1, 15, wall, base="polished_diorite", floor="dark_oak_planks")
    cx = (ha + hc) // 2
    for (a, c, p, q, h) in ((x0, ha, z0, z1, H), (hc, x1, z0, z1, H), (ha, hc, z0, z1 + 1, H2)):
        b.walls(a, h - 1, p, c, h - 1, q, frieze)
        band(b, a, c, p, q, sh, pil)
    # windows: arched upstairs, square below, paired columns between every bay on the sea front
    for (a, c) in ((x0, ha), (hc, x1)):
        fenestrate(b, a, c, z0, z1, floors, sh, step=3, tall=[2, 3], kinds=("key", "arch"), tm=tm,
                   sides=(a == x0 or c == x1))
        for x in spots(a, c, 3):
            for px in (x - 1, x + 1):
                if a < px < c:
                    b.fill(px, 2, z1, px, H - 2, z1, pil)
    for x in range(ha + 2, hc - 1, 2):                # the hall: tall arched windows in two tiers
        for y in (2, 8):
            win(b, x, y, z1 + 1, 0, 1, tall=4, kind="arch", tm=tm)
        pillar(b, x + 1, 1, H2 - 2, z1 + 2, shaft=col, cap=frieze)
    cornice(b, x0, x1, z0, z1, H, tm)
    cornice(b, ha, hc, z0, z1 + 1, H2, tm)
    balustrade(b, x0, x1, z0, z1, H + 1, every=3)
    balustrade(b, ha, hc, z0, z1 + 1, H2 + 1, every=3)
    b.fill(x0 + 1, H + 1, z0 + 1, x1 - 1, H + 1, z1 - 1, "smooth_stone_slab", type="bottom", waterlogged=False)
    # the doors: the hall's from the quay, the wings' through the hall
    door2(b, cx - 1, 1, z1 + 1, "south", "dark_oak")
    for x in (ha, hc):
        entry(b, x, 1, (z0 + z1) // 2, facing="east" if x == ha else "west", wood="dark_oak")
    for x in (8, 40):
        entry(b, x, 1, z1, facing="south", wood="dark_oak")
    # crest over the hall and the shallow lead dome with its gilded crescent finial
    pediment(b, cx, 5, H2 + 1, z1 + 1, fill=frieze, mat=tm)
    b.fill(ha + 1, H2 + 1, z0 + 1, hc - 1, H2 + 1, z1, "smooth_stone")
    dome(b, cx, (z0 + z1) // 2, H2 + 2, 5, "polished_andesite", squash=0.6, finial="gold_block")
    furnish(b, x0, ha, z0, z1, floors, sh, carpet="red_carpet")
    furnish(b, hc, x1, z0, z1, floors, sh, carpet="red_carpet")
    for x in range(ha + 2, hc - 1, 4):
        hang_lantern(b, x, H2 - 4, (z0 + z1) // 2)
    # the quay, the iron railing on the water's edge and two ornate sea gates
    ground(b, "polished_andesite")
    for x in range(W):
        for z in range(z1 + 2, D):
            if (x + z) % 2 == 0 and not solid_at(b, x, 1, z):
                b.set(x, 0, z, "smooth_stone")
    for x in range(W):
        if not (7 <= x <= 11 or 37 <= x <= 41):
            b.set(x, 1, D - 1, "iron_bars")
    for g in (9, 39):
        for px in (g - 2, g + 2):
            b.fill(px, 1, D - 2, px, 5, D - 1, pil)
            b.set(px, 6, D - 2, frieze)
            b.set(px, 6, D - 1, frieze)
            slab(b, px, 7, D - 1, "quartz")
        stairs(b, g - 1, 5, D - 1, tm, "east", half="top")
        stairs(b, g + 1, 5, D - 1, tm, "west", half="top")
        b.set(g, 6, D - 1, frieze)
        b.set(g, 5, D - 1, "quartz_slab", type="top", waterlogged=False)
        b.set(g, 7, D - 1, "gold_block")
    return b


def casa_rosada():
    """The Casa Rosada, Buenos Aires (Tamburini's Italianate front of the 1880s on the Plaza de Mayo): a long pink
    three-storey front with white dressings and an iron balcony along the first floor, corner pavilions one storey
    higher under low slate roofs, and the great central arch rising through the floors with the flag above."""
    W, D = 47, 20
    b = B(W, 28, D)
    wall, trim, tm = "pink_terracotta", "smooth_quartz", "smooth_quartz"
    x0, x1, z0, z1, cx = 3, 43, 3, 13, 23
    sh, floors = 4, 3
    H = shell(b, x0, x1, z0, z1, floors, sh, wall, base=trim, floor="oak_planks", ladder_at=(10, z0 + 1))
    for (a, c) in ((1, 7), (39, 45)):                 # the corner pavilions
        shell(b, a, c, 2, z1 + 1, 4, sh, wall, base=trim, floor="oak_planks")
        fenestrate(b, a, c, 2, z1 + 1, 4, sh, step=2, tall=2, kinds=("key", "ped", "hood", "key"))
        for x in (a, c):
            for z in (2, z1 + 1):
                b.fill(x, 2, z, x, 4 * sh - 1, z, trim)
        band(b, a, c, 2, z1 + 1, sh, trim)
        cornice(b, a, c, 2, z1 + 1, 4 * sh, tm)
        low_hip(b, a, c, 2, z1 + 1, 4 * sh + 1, "deepslate_tile", rings=2)
        for y in range(4 * sh + 2, 4 * sh + 5):
            b.set((a + c) // 2, y, (2 + z1 + 1) // 2, "iron_bars")
        entry(b, (a + c) // 2, 1, z1 + 1, facing="south", wood="dark_oak")
    fenestrate(b, 7, 39, z0, z1, floors, sh, step=2, tall=2, kinds=("key", "ped", "hood"), sides=False,
               skip=lambda x, y, z: abs(x - cx) <= 4)
    for x in range(8, 39):                            # the iron balcony along the first floor
        if abs(x - cx) > 4:
            slab(b, x, sh, z1 + 1, tm, top=True)
            b.set(x, sh + 1, z1 + 1, "iron_bars")
    band(b, x0, x1, z0, z1, sh, trim)
    cornice(b, 7, 39, z0, z1, H, tm, sides=False)
    balustrade(b, 7, 39, z0, z1, H + 1, every=3, sides=False)
    b.fill(8, H + 1, z0 + 1, 38, H + 1, z1 - 1, "smooth_stone_slab", type="bottom", waterlogged=False)
    # the great arch
    aa, ac = cx - 4, cx + 4
    top = H + 4
    b.fill(aa, 1, z1 + 1, ac, top, z1 + 2, wall)
    b.fill(cx - 2, 1, z1 + 1, cx + 2, 8, z1 + 2, "air")
    b.fill(cx - 1, 9, z1 + 1, cx + 1, 9, z1 + 2, "air")
    stairs(b, cx - 2, 9, z1 + 2, tm, "east", half="top")
    stairs(b, cx + 2, 9, z1 + 2, tm, "west", half="top")
    stairs(b, cx - 1, 10, z1 + 2, tm, "east", half="top")
    stairs(b, cx + 1, 10, z1 + 2, tm, "west", half="top")
    b.set(cx, 10, z1 + 2, "chiseled_quartz_block")
    for x in (aa, aa + 1, ac - 1, ac):
        pillar(b, x, 1, top - 2, z1 + 3, shaft="quartz_pillar", cap="chiseled_quartz_block")
    b.fill(aa, top - 1, z1 + 3, ac, top - 1, z1 + 3, trim)
    b.fill(aa, top, z1 + 1, ac, top, z1 + 3, trim)
    for x in range(aa, ac + 1):
        b.set(x, top + 1, z1 + 3, "diorite_wall" if (x - aa) % 4 else trim)
    for y in range(top + 1, top + 5):
        b.set(cx, y, z1 + 1, "iron_bars")
    b.set(cx, top + 5, z1 + 1, "light_blue_banner", rotation=0)
    door2(b, cx - 1, 1, z1, "south", "dark_oak")
    b.fill(cx - 1, 3, z1, cx, 3, z1, "glass_pane")
    for k in (1, 2):
        b.fill(cx - 2, 4 * k + 2, z1, cx + 2, 4 * k + 3, z1, "glass_pane")
    furnish(b, x0, x1, z0, z1, floors, sh, carpet="light_blue_carpet")
    # the Plaza de Mayo
    ground(b, "smooth_stone")
    for x in range(0, W, 3):
        b.set(x, 0, D - 1, "polished_andesite")
    for x in (2, W - 3):
        lamp_post(b, x, 1, D - 2, post="polished_blackstone_wall", height=3)
    return b


def temple_of_heaven():
    """The Hall of Prayer for Good Harvests, Temple of Heaven, Peking (1420, rebuilt 1889-1896 after the fire of
    1889 to the old design): a round hall of red columns and lattice doors under three tiers of deep-blue glazed
    roofs with a gilded finial, on the three-tiered white marble Altar of Prayer with carved balustrades and
    stairs on every side."""
    W = D = 35
    b = B(W, 38, D)
    c = 17
    marble, rail, red, blue_e, blue_f = "smooth_quartz", "diorite_wall", "red_terracotta", "blue_concrete", "lapis_block"
    b.fill(0, 0, 0, W - 1, 0, D - 1, "stone_bricks")
    tiers = ((16, 1), (13, 3), (10, 5))
    for r, y in tiers:
        fill_disc(b, c, c, y, r, marble)
        fill_disc(b, c, c, y + 1, r, marble)
    for r, y in tiers:                                 # balustrades round each terrace
        for dx, dz in disc_cells(r):
            if not in_disc(dx, dz, r - 1) and not (abs(dx) <= 1 or abs(dz) <= 1):
                b.set(c + dx, y + 2, c + dz, rail)
    for (sx, sz) in ((0, 1), (0, -1), (1, 0), (-1, 0)):   # a stair on each side through all three terraces
        f = DIRN[(-sx, -sz)]
        for r, y in tiers:
            for w in (-1, 0, 1):
                ax, az = (w, 0) if sz else (0, w)
                d1, d2 = r + 1, r
                stairs(b, c + sx * d1 + ax, y, c + sz * d1 + az, "quartz", f)
                b.set(c + sx * d2 + ax, y, c + sz * d2 + az, marble)
                stairs(b, c + sx * d2 + ax, y + 1, c + sz * d2 + az, "quartz", f)
    # the hall: twelve red columns with lattice doors between, gilded and painted beams under the eaves
    y0 = 7
    for y in range(y0, y0 + 7):
        for dx, dz in disc_cells(6):
            if in_disc(dx, dz, 5):
                continue
            pillar_cell = (dx == 0 or dz == 0 or abs(dx) == abs(dz))
            b.set(c + dx, y, c + dz, red if pillar_cell or y in (y0, y0 + 6) else "crimson_planks")
    for dx, dz in disc_cells(6):
        if not in_disc(dx, dz, 5):
            b.set(c + dx, y0 + 5, c + dz, "cyan_terracotta")
    b.room(c - 4, y0, c - 4, c + 4, y0 + 6, c + 4)
    entry(b, c, y0, c + 6, facing="south", wood="crimson")
    for (dx, dz) in ((2, 2), (-2, 2), (2, -2), (-2, -2)):   # the four Dragon Well pillars
        b.fill(c + dx, y0, c + dz, c + dx, y0 + 6, c + dz, red)
    b.set(c, y0, c - 3, "gold_block")
    # three tiers of blue roofs: eaves rings stepping in, drums of red between
    def roof(yb, r0, steps):                         # glazed blue tiles: a darker eave course round each layer
        for i in range(steps):
            fill_disc(b, c, c, yb + i, r0 - i, blue_f)
            ring(b, c, c, yb + i, r0 - i, blue_e)
        return yb + steps

    def drum(yb, r):                                  # red columns, a painted (cyan and green) frieze on top
        for yy in range(yb, yb + 3):
            ring(b, c, c, yy, r, red if yy < yb + 2 else "cyan_terracotta")
        fill_disc(b, c, c, yb + 2, r - 1, "cyan_terracotta")
        return yb + 3
    y = drum(roof(y0 + 7, 8, 2), 5)
    y = drum(roof(y, 6, 2), 4)
    y = roof(y, 5, 5)
    b.set(c, y, c, "gold_block")
    b.set(c, y + 1, c, "gold_block")
    b.set(c, y + 2, c, "lightning_rod", facing="up", powered=False, waterlogged=False)
    for x in (2, W - 3):
        for z in (2, D - 3):
            b.set(x, 1, z, "stone_brick_wall")
            b.set(x, 2, z, "lantern", hanging=False, waterlogged=False)
    return b


def schonbrunn_palace():
    """Schoenbrunn Palace, Vienna (Fischer von Erlach and Pacassi, 1696-1750s; the facade in Schoenbrunn yellow
    from the 1810s): a long three-storey front of yellow render with white dressings and green shutters, a central
    risalit with giant columns, a balustrade over the cornice, and the double outside stair rising over the
    carriage arch to the terrace before the Great Gallery."""
    W, D = 49, 26
    b = B(W, 26, D)
    wall, trim, tm, sh_ = "yellow_terracotta", "smooth_quartz", "smooth_quartz", "oxidized_copper_trapdoor"
    x0, x1, z0, z1, cx = 1, 47, 3, 15, 24
    sh, floors = 4, 3
    H = shell(b, x0, x1, z0, z1, floors, sh, wall, base=trim, floor="oak_planks")
    ra, rc = cx - 7, cx + 7
    b.fill(ra, 1, z1 + 1, rc, H, z1 + 1, wall)
    b.fill(ra, 1, z1 + 1, rc, 1, z1 + 1, trim)
    band(b, x0, x1, z0, z1, sh, trim)
    b.fill(ra, sh, z1 + 1, rc, sh, z1 + 1, trim)
    for k, (kind, tall) in enumerate((("key", 2), ("ped", 2), ("hood", 2))):
        y = k * sh + 2
        for x in spots(x0, x1, 3):
            inr = ra <= x <= rc
            if k == 0 and inr:
                continue
            zf = z1 + 1 if inr else z1
            win(b, x, y, zf, 0, 1, tall=tall, kind=kind, shutter=None if inr else sh_)
            if inr:
                b.fill(x, y, z1, x, y + 1, z1, "glass_pane")
            win(b, x, y, z0, 0, -1, tall=tall, kind=kind)
        for z in spots(z0, z1, 3):
            for xx, dx in ((x0, -1), (x1, 1)):
                win(b, xx, y, z, dx, 0, tall=tall, kind=kind)
    for x in (x0, x1):                                # quoins
        for z in (z0, z1):
            b.fill(x, 2, z, x, H - 1, z, trim)
    for x in range(ra, rc + 1, 2):                    # giant columns on the risalit over the terrace
        if (x - ra) % 4 == 0 or x in (ra, rc):
            pillar(b, x, sh + 1, H - 1, z1 + 2)
    cornice(b, x0, x1, z0, z1, H, tm, front=False)
    for x in range(x0, x1 + 1):
        zf = z1 + 2 if ra <= x <= rc else z1 + 1
        if ra <= x <= rc:
            b.set(x, H, z1 + 1, trim)
        stairs(b, x, H, zf, tm, "north", half="top")
    balustrade(b, x0, x1, z0, z1, H + 1, every=3, front=False)
    for x in range(x0, x1 + 1):
        zf = z1 + 1 if ra <= x <= rc else z1
        b.set(x, H + 1, zf, trim if (x - x0) % 3 == 0 or x in (ra, rc) else "diorite_wall")
        if ra <= x <= rc:
            b.set(x, H + 1, z1, "smooth_stone")
    for x in (ra + 2, cx, rc - 2):                    # trophies and urns on the balustrade
        b.set(x, H + 2, z1 + 1, "diorite_wall")
    b.fill(cx - 3, H + 2, z1, cx + 3, H + 2, z1, trim)
    b.set(cx, H + 3, z1, "gold_block")
    low_hip(b, x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1, "deepslate_tile", rings=2)
    # the terrace before the piano nobile, on a rusticated base pierced by the carriage arch
    tz0, tz1 = z1 + 2, z1 + 5
    b.fill(ra, 1, tz0, rc, sh - 1, tz1, wall)
    b.walls(ra, 1, tz0, rc, 1, tz1, trim)
    b.fill(ra, sh, tz0, rc, sh, tz1, trim)
    b.fill(cx - 1, 1, z1 + 1, cx + 1, 3, tz1, "air")
    stairs(b, cx - 1, 3, tz1, tm, "east", half="top")
    stairs(b, cx + 1, 3, tz1, tm, "west", half="top")
    for x in range(ra, rc + 1):
        if x not in (cx - 1, cx, cx + 1):
            b.set(x, sh + 1, tz1, "diorite_wall")
    b.set(ra, sh + 1, tz1, trim)
    b.set(rc, sh + 1, tz1, trim)
    entry(b, cx, 1, z1, facing="south", wood="dark_oak")
    entry(b, cx, sh + 1, z1 + 1, facing="south", wood="dark_oak")
    b.set(cx, sh + 1, z1, "air")
    b.set(cx, sh + 2, z1, "air")
    # the two flights, rising from the outer ends towards the middle
    for side in (-1, 1):
        for i in range(4):
            x = (ra - 4 + i) if side < 0 else (rc + 4 - i)
            f = "east" if side < 0 else "west"
            for z in (tz1 - 1, tz1):
                if i:
                    b.fill(x, 1, z, x, i, z, trim)
                stairs(b, x, i + 1, z, tm, f)
            b.fill(x, 1, tz1 + 1, x, i + 1, tz1 + 1, trim)
            b.set(x, i + 2, tz1 + 1, "diorite_wall")
        for z in range(tz0, tz1 - 1):
            for i in range(4):
                x = (ra - 4 + i) if side < 0 else (rc + 4 - i)
                b.fill(x, 1, z, x, i + 1, z, trim)
    for x in (x0 + 3, x1 - 3):
        entry(b, x, 1, z1, facing="south", wood="dark_oak")
    furnish(b, x0, x1, z0, z1, floors, sh, carpet="red_carpet")
    # the forecourt: gravel and two lamp posts
    ground(b, "gravel")
    for x in (3, W - 4):
        lamp_post(b, x, 1, D - 2, post="polished_blackstone_wall", height=3)
    return b


def taj_mahal():
    """The Taj Mahal, Agra (1632-1653): a white marble mausoleum with chamfered corners on a square plinth, a great
    pishtaq (arched portal) on every face flanked by two tiers of smaller arches, four chhatris round the onion
    dome on its tall drum, four minarets at the plinth's corners, and the charbagh garden with its water channel
    and cypress rows before it."""
    W, D = 39, 45
    b = B(W, 42, D)
    marble, edge, carve = "smooth_quartz", "quartz_bricks", "chiseled_quartz_block"
    b.fill(0, 0, 0, W - 1, 0, D - 1, "grass_block")
    # the plinth
    px0, px1, pz0, pz1 = 5, 33, 2, 30
    b.fill(px0, 0, pz0, px1, 3, pz1, marble)
    b.walls(px0, 1, pz0, px1, 2, pz1, edge)
    for x in range(px0, px1 + 1, 2):                  # blind arcade round the plinth
        for z in (pz0, pz1):
            b.set(x, 2, z, carve)
    cx = (px0 + px1) // 2
    for x in range(cx - 2, cx + 3):                   # the front stair
        stairs(b, x, 1, pz1 + 3, "quartz", "north")
        b.set(x, 1, pz1 + 2, marble)
        stairs(b, x, 2, pz1 + 2, "quartz", "north")
        b.fill(x, 1, pz1 + 1, x, 2, pz1 + 1, marble)
        stairs(b, x, 3, pz1 + 1, "quartz", "north")
    # the mausoleum, corners chamfered
    mx0, mx1, mz0, mz1 = 12, 26, 9, 23
    cz = (mz0 + mz1) // 2
    top = 15

    def cut(x, z):
        return min(x - mx0, mx1 - x) + min(z - mz0, mz1 - z) < 2

    for x in range(mx0, mx1 + 1):
        for z in range(mz0, mz1 + 1):
            if cut(x, z):
                continue
            boundary = x in (mx0, mx1) or z in (mz0, mz1) or cut(x - 1, z) or cut(x + 1, z) or cut(x, z - 1) \
                or cut(x, z + 1)
            for y in range(4, top + 1):
                if boundary or y == top:
                    b.set(x, y, z, marble)
    b.room(mx0 + 2, 4, mz0 + 2, mx1 - 2, top - 1, mz1 - 2)
    # a pishtaq on each face: a tall frame rising over the parapet round a deep arch, small arches either side
    for (fx, fz, ax, az) in ((None, mz1, 1, 0), (None, mz0, 1, 0), (mx1, None, 0, 1), (mx0, None, 0, 1)):
        out = (0, 1) if fz == mz1 else (0, -1) if fz == mz0 else (1, 0) if fx == mx1 else (-1, 0)

        def P(u, y, depth=0):
            if fz is not None:
                return (cx + u, y, fz - out[1] * depth)
            return (fx - out[0] * depth, y, cz + u)
        for u in range(-3, 4):                        # the frame, proud of the wall and above the parapet
            for y in range(4, top + 3):
                x, yy, z = P(u, y)
                b.set(x, yy, z, edge if abs(u) == 3 or y >= top + 1 else marble)
        for u in range(-2, 3):                        # the arch, one block deep
            for y in range(4, 12):
                b.set(*P(u, y), "air")
        for u in (-1, 0, 1):
            b.set(*P(u, 12), "air")
        b.set(*P(0, 13), "air")
        for y in range(4, 14):                        # the back of the recess: a door and a jali window
            x, yy, z = P(0, y, 1)
            b.set(x, yy, z, marble)
        for u in (-2, -1, 1, 2):
            for y in range(4, 12):
                b.set(*P(u, y, 1), marble)
        for u in (-1, 0, 1):
            b.set(*P(u, 12, 1), marble)
        for y in (8, 9, 10):
            b.set(*P(0, y, 1), "iron_bars")
        dface = DIRN[out]
        x, yy, z = P(0, 4, 1)
        door(b, x, 4, z, facing=dface, wood="birch")
        b.set(x, 6, z, "glass_pane")
        for u in (-5, 5):                             # flanking arches in two tiers
            for (y0, h) in ((4, 4), (10, 4)):
                for y in range(y0, y0 + h - 1):
                    b.set(*P(u, y), "iron_bars" if y == y0 + 1 else "air")
                    b.set(*P(u, y, 1), marble)
                b.set(*P(u, y0 + h - 1), carve)
        b.set(*P(0, top + 3), carve)
    for x in range(mx0, mx1 + 1):                     # parapet with little finials
        for z in range(mz0, mz1 + 1):
            if cut(x, z):
                continue
            if x in (mx0, mx1) or z in (mz0, mz1):
                if (x + z) % 2 == 0 and not solid_at(b, x, top + 1, z):
                    b.set(x, top + 1, z, "diorite_wall")
    # chhatris on the four corners of the roof
    for (x, z) in ((mx0 + 3, mz0 + 3), (mx1 - 3, mz0 + 3), (mx0 + 3, mz1 - 3), (mx1 - 3, mz1 - 3)):
        for dx in (-1, 1):
            for dz in (-1, 1):
                pillar(b, x + dx, top + 1, top + 3, z + dz, shaft=marble, cap=None)
        b.fill(x - 1, top + 4, z - 1, x + 1, top + 4, z + 1, marble)
        b.set(x, top + 5, z, marble)
        b.set(x, top + 6, z, "gold_block")
        b.set(x, top + 7, z, "lightning_rod", facing="up", powered=False, waterlogged=False)
        for dx, dz in ((-2, 0), (2, 0), (0, -2), (0, 2)):
            slab(b, x + dx, top + 4, z + dz, "quartz")
    # the drum and the onion dome
    for y in range(top + 1, top + 6):
        ring(b, cx, cz, y, 4.6, marble)
    fill_disc(b, cx, cz, top + 5, 4.6, marble)
    for y in (top + 2, top + 3):
        for (dx, dz) in ((4, 0), (-4, 0), (0, 4), (0, -4)):
            b.set(cx + dx, y, cz + dz, "glass_pane")
    prof = (5.2, 5.9, 6.3, 6.4, 6.3, 6.0, 5.5, 4.8, 3.9, 2.9, 1.9, 1.1, 0.5)
    y = top + 6
    for i, r in enumerate(prof):
        inner = prof[i + 1] - 1 if i + 1 < len(prof) else -1
        for dx, dz in disc_cells(r):
            if inner >= 1 and in_disc(dx, dz, inner) and i > 0:
                continue
            b.set(cx + dx, y + i, cz + dz, marble)
    yt = y + len(prof)
    b.set(cx, yt, cz, "gold_block")
    b.set(cx, yt + 1, cz, "gold_block")
    b.set(cx, yt + 2, cz, "lightning_rod", facing="up", powered=False, waterlogged=False)
    # inside: the cenotaphs of Mumtaz Mahal and Shah Jahan behind a jali screen, a lamp
    b.fill(cx - 1, 4, cz, cx, 4, cz, carve)
    for x in range(cx - 3, cx + 3):
        for z in (cz - 3, cz + 3):
            b.set(x, 4, z, "iron_bars")
    hang_lantern(b, cx, 11, cz)
    # the four minarets
    for (x, z) in ((px0 + 1, pz0 + 1), (px1 - 1, pz0 + 1), (px0 + 1, pz1 - 1), (px1 - 1, pz1 - 1)):
        for y in range(4, 26):
            for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
                b.set(x + dx, y, z + dz, marble if (dx, dz) == (0, 0) or y % 7 else edge)
        for yb in (11, 18, 25):
            for dx in (-2, -1, 0, 1, 2):
                for dz in (-2, -1, 0, 1, 2):
                    if abs(dx) + abs(dz) <= 3 and (abs(dx) == 2 or abs(dz) == 2):
                        slab(b, x + dx, yb, z + dz, "quartz", top=True)
        for dx in (-1, 1):
            for dz in (-1, 1):
                pillar(b, x + dx, 26, 27, z + dz, shaft=marble, cap=None)
        b.fill(x - 1, 28, z - 1, x + 1, 28, z + 1, marble)
        b.set(x, 29, z, marble)
        b.set(x, 30, z, "gold_block")
    # the charbagh: a long water channel with paths and cypresses
    for z in range(pz1 + 5, D - 1):
        for x in (cx - 1, cx, cx + 1):
            b.set(x, 0, z, "water", level=0)
        for x in (cx - 2, cx + 2):
            b.set(x, 0, z, "smooth_quartz")
        for x in (cx - 4, cx - 3, cx + 3, cx + 4):
            b.set(x, 0, z, "smooth_sandstone")
        if z % 3 == 0:
            for x in (cx - 6, cx + 6):
                tree(b, x, 1, z, "spruce", height=3, radius=1, top=2)
    b.fill(cx - 2, 0, pz1 + 4, cx + 2, 0, pz1 + 4, "smooth_quartz")
    b.fill(cx - 2, 0, D - 1, cx + 2, 0, D - 1, "smooth_quartz")
    for x in range(2, W - 2, 4):
        for z in (pz1 + 6, D - 3):
            if abs(x - cx) > 6:
                b.set(x, 1, z, "red_tulip" if x % 8 else "orange_tulip")
    return b


def buildings():
    return {
        "american/white_house": white_house,
        "british/palace_of_westminster": palace_of_westminster,
        "french/arc_de_triomphe": arc_de_triomphe,
        "german/brandenburg_gate": brandenburg_gate,
        "dutch/royal_palace_amsterdam": royal_palace_amsterdam,
        "italian/galleria_vittorio_emanuele": galleria_vittorio_emanuele,
        "japanese/imperial_palace": imperial_palace,
        "russian/winter_palace": winter_palace,
        "swedish/stockholm_palace": stockholm_palace,
        "ottoman/dolmabahce_palace": dolmabahce_palace,
        "south_american/casa_rosada": casa_rosada,
        "chinese/temple_of_heaven": temple_of_heaven,
        "austrian/schonbrunn_palace": schonbrunn_palace,
        "spanish/royal_palace_madrid": royal_palace_madrid,
        "indian/taj_mahal": taj_mahal,
    }



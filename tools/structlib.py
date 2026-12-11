"""Shared helpers for the structure generators: a sparse block map that saves as a vanilla structure .nbt.

Conventions: the building's front faces south (+Z, the highest z), y=0 is the foundation layer that sits on
the ground. Stairs "facing=X" ascend toward X (their tall back is on the X side).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import nbt  # noqa: E402
import structcheck  # noqa: E402

PROBLEMS = {}   # building path -> list of problems found by structcheck on save

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "data", "octocraft", "structure")
DATA_VERSION = 3955  # Minecraft 1.21.1


class B:
    """A building: sparse block map, (x, y, z) -> (name, props)."""

    def __init__(self, sx, sy, sz):
        self.size = (sx, sy, sz)
        self.blocks = {}
        self.openings = set()     # intentional openings (gates, arcades) the leak check should treat as closed
        self.open_air = False     # True for open sites (parks, yards): skip the leak check
        self.rooms = []           # boxes whose air must be sealed from the outside
        self.attics = []          # (x0, x1, z0, z1, y): per column, the air from y up to the roof must be sealed

    def room(self, x0, y0, z0, x1, y1, z1):
        self.rooms.append((min(x0, x1), min(y0, y1), min(z0, z1), max(x0, x1), max(y0, y1), max(z0, z1)))

    def attic(self, x0, x1, z0, z1, y):
        self.attics.append((min(x0, x1), max(x0, x1), min(z0, z1), max(z0, z1), y))

    def opening(self, x0, y0, z0, x1, y1, z1):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.openings.add((x, y, z))

    def set(self, x, y, z, name, **props):
        sx, sy, sz = self.size
        if 0 <= x < sx and 0 <= y < sy and 0 <= z < sz:
            if not name.startswith("minecraft:") and ":" not in name:
                name = "minecraft:" + name
            self.blocks[(x, y, z)] = (name, {k: str(v).lower() for k, v in props.items()})

    def fill(self, x0, y0, z0, x1, y1, z1, name, **props):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.set(x, y, z, name, **props)

    def walls(self, x0, y0, z0, x1, y1, z1, name, **props):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, z0, name, **props)
                self.set(x, y, z1, name, **props)
            for z in range(z0, z1 + 1):
                self.set(x0, y, z, name, **props)
                self.set(x1, y, z, name, **props)

    def air(self, x0, y0, z0, x1, y1, z1):
        self.fill(x0, y0, z0, x1, y1, z1, "air")

    def save(self, name):
        contain_water(self)
        structcheck.connect_all(self)
        problems = structcheck.check_names(self) + structcheck.check(self)
        if problems:
            PROBLEMS[name] = problems
        palette, index, blocks = [], {}, []
        # Store air too, so placing the structure clears whatever terrain was inside it.
        sx, sy, sz = self.size
        for y in range(sy):
            for z in range(sz):
                for x in range(sx):
                    n, p = self.blocks.get((x, y, z), ("minecraft:air", {}))
                    key = (n, tuple(sorted(p.items())))
                    if key not in index:
                        index[key] = len(palette)
                        entry = {"Name": n}
                        if p:
                            entry["Properties"] = dict(sorted(p.items()))
                        palette.append(entry)
                    blocks.append({"pos": [x, y, z], "state": index[key]})
        root = {"DataVersion": DATA_VERSION, "size": [sx, sy, sz], "palette": palette, "blocks": blocks, "entities": []}
        path = os.path.join(OUT, name + ".nbt")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        nbt.write(path, root)
        solid = sum(1 for v in self.blocks.values() if v[0] != "minecraft:air")
        print(f"{name}: {sx}x{sy}x{sz}, {solid} blocks, {len(palette)} states" + (f"  !! {len(problems)} problems" if problems else ""))


def contain_water(b):
    """Water must stay in its building (watercheck.py): water on the footprint's edge, facing the open country,
    becomes the rim of the basin (the layer's commonest solid block: sand on a beach plot, stone elsewhere); an
    open cell beside or under water inside the footprint is filled with the same. Repeats until closed."""
    import watercheck
    from collections import Counter
    sx, sy, sz = b.size

    def entry(x, y, z):
        e = b.blocks.get((x, y, z))
        return None if e is None or e[0] == "minecraft:air" else (e[0].split(":", 1)[1], e[1])

    def rim(y):
        c = Counter(e[0] for (x, yy, z), e in b.blocks.items()
                    if yy == y and e[0] != "minecraft:air" and not watercheck.wet(entry(x, yy, z))
                    and structcheck.is_full(entry(x, yy, z)))
        return c.most_common(1)[0][0] if c else "minecraft:stone_bricks"

    for _ in range(64):
        changed = False
        for (x, y, z) in list(b.blocks):
            if not watercheck.wet(entry(x, y, z)):
                continue
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0)):
                nx, ny, nz = x + dx, y + dy, z + dz
                if ny < 0:
                    continue
                if not (0 <= nx < sx and 0 <= nz < sz):
                    b.blocks[(x, y, z)] = (rim(y), {})              # the edge: this cell becomes the rim
                    changed = True
                    break
                n = entry(nx, ny, nz)
                if not watercheck.wet(n) and not watercheck.holds(n):
                    b.blocks[(nx, ny, nz)] = (rim(ny), {})
                    changed = True
        if not changed:
            return


def window(b, x, y, z, axis_x=True):
    """Two-high glass pane window with an iron-bar-free sill."""
    pane = dict(east=axis_x, west=axis_x, north=not axis_x, south=not axis_x)
    b.set(x, y, z, "glass_pane", **pane)
    b.set(x, y + 1, z, "glass_pane", **pane)


def door(b, x, y, z, facing="south", hinge="left", wood="dark_oak"):
    b.set(x, y, z, wood + "_door", facing=facing, half="lower", hinge=hinge, open=False, powered=False)
    b.set(x, y + 1, z, wood + "_door", facing=facing, half="upper", hinge=hinge, open=False, powered=False)


def flat_roof(b, x0, x1, z0, z1, y, edge="stone_brick_slab", inner="smooth_stone_slab"):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            border = x in (x0, x1) or z in (z0, z1)
            b.set(x, y, z, edge if border else inner, type="bottom", waterlogged=False)


def gable_roof(b, x0, x1, z0, z1, y, mat="dark_oak", gable="bricks"):
    """Roof ridge along X: stairs climb from the north and south edges."""
    depth = z1 - z0 + 1
    for i in range((depth + 1) // 2):
        yy = y + i
        zn, zs = z0 + i, z1 - i
        for x in range(x0, x1 + 1):
            if zn == zs:
                b.set(x, yy, zn, mat + "_slab", type="bottom", waterlogged=False)
            else:
                b.set(x, yy, zn, mat + "_stairs", facing="south", half="bottom", shape="straight", waterlogged=False)
                b.set(x, yy, zs, mat + "_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
        # gable walls fill the triangle under this roof row at both ends
        for z in range(zn + 1, zs):
            b.set(x0, yy, z, gable)
            b.set(x1, yy, z, gable)



def gable_roof_z(b, x0, x1, z0, z1, y, mat="dark_oak", gable="bricks"):
    """Roof ridge along Z (a front-facing gable): stairs climb from the west and east edges."""
    width = x1 - x0 + 1
    for i in range((width + 1) // 2):
        yy = y + i
        xw, xe = x0 + i, x1 - i
        for z in range(z0, z1 + 1):
            if xw == xe:
                b.set(xw, yy, z, mat + "_slab", type="bottom", waterlogged=False)
            else:
                b.set(xw, yy, z, mat + "_stairs", facing="east", half="bottom", shape="straight", waterlogged=False)
                b.set(xe, yy, z, mat + "_stairs", facing="west", half="bottom", shape="straight", waterlogged=False)
        for x in range(xw + 1, xe):
            b.set(x, yy, z0, gable)
            b.set(x, yy, z1, gable)


def hip_roof(b, x0, x1, z0, z1, y, mat="deepslate_tile", fill=None):
    """Four-sided roof: each layer steps in by one on every side; corners use outer-corner stairs."""
    i = 0
    while x0 + i <= x1 - i and z0 + i <= z1 - i:
        a, c, d, e = x0 + i, x1 - i, z0 + i, z1 - i
        yy = y + i
        if a == c or d == e:
            for x in range(a, c + 1):
                for z in range(d, e + 1):
                    b.set(x, yy, z, mat + "_slab", type="bottom", waterlogged=False)
            break
        for x in range(a + 1, c):
            b.set(x, yy, d, mat + "_stairs", facing="south", half="bottom", shape="straight", waterlogged=False)
            b.set(x, yy, e, mat + "_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
        for z in range(d + 1, e):
            b.set(a, yy, z, mat + "_stairs", facing="east", half="bottom", shape="straight", waterlogged=False)
            b.set(c, yy, z, mat + "_stairs", facing="west", half="bottom", shape="straight", waterlogged=False)
        b.set(a, yy, d, mat + "_stairs", facing="south", half="bottom", shape="outer_left", waterlogged=False)
        b.set(c, yy, d, mat + "_stairs", facing="south", half="bottom", shape="outer_right", waterlogged=False)
        b.set(a, yy, e, mat + "_stairs", facing="north", half="bottom", shape="outer_right", waterlogged=False)
        b.set(c, yy, e, mat + "_stairs", facing="north", half="bottom", shape="outer_left", waterlogged=False)
        if fill:
            for x in range(a + 1, c):
                for z in range(d + 1, e):
                    b.set(x, yy, z, fill)
        i += 1


def sawtooth_roof(b, x0, x1, z0, z1, y, mat="stone_brick", glass="glass_pane", gable=None):
    """Factory roof: rows of north-facing glazing, each followed by a slope down to the south. The end
    triangles at x0 and x1 are closed with `gable` (default: the full block of `mat`)."""
    gable = gable or full(mat)
    for z in range(z0, z1 + 1, 4):
        for x in range(x0, x1 + 1):
            for dy in range(3):
                b.set(x, y + dy, z, gable if x in (x0, x1) else glass)
            b.set(x, y + 3, z, mat + "_slab", type="bottom", waterlogged=False)
            for k, zz in enumerate((z + 1, z + 2, z + 3)):
                if zz <= z1:
                    b.set(x, y + 2 - k, zz, mat + "_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
                    if x in (x0, x1):
                        for yy in range(y, y + 2 - k):
                            b.set(x, yy, zz, gable)


def pane(b, x, y, z, axis_x=True, name="glass_pane"):
    b.set(x, y, z, name, east=axis_x, west=axis_x, north=not axis_x, south=not axis_x, waterlogged=False)


def fence_x(b, x0, x1, y, z, name="spruce_fence"):
    """A straight fence/railing along X."""
    for x in range(x0, x1 + 1):
        b.set(x, y, z, name, east=x < x1, west=x > x0, north=False, south=False, waterlogged=False)


def stairs(b, x, y, z, mat, facing, half="bottom"):
    b.set(x, y, z, mat + "_stairs", facing=facing, half=half, shape="straight", waterlogged=False)


def slab(b, x, y, z, mat, top=False):
    b.set(x, y, z, mat + "_slab", type="top" if top else "bottom", waterlogged=False)


# ---------------------------------------------------------------- materials and small helpers

WOODS = ("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "bamboo", "crimson", "warped")
FULL = {"quartz": "quartz_block", "brick": "bricks", "stone_brick": "stone_bricks", "deepslate_tile": "deepslate_tiles",
        "deepslate_brick": "deepslate_bricks", "mud_brick": "mud_bricks", "polished_blackstone_brick": "polished_blackstone_bricks",
        "nether_brick": "nether_bricks", "end_stone_brick": "end_stone_bricks", "prismarine_brick": "prismarine_bricks",
        "mossy_stone_brick": "mossy_stone_bricks", "tuff_brick": "tuff_bricks"}


def full(mat):
    """Full block for a stairs/slab material name ("brick" -> "bricks", "spruce" -> "spruce_planks")."""
    if mat in FULL:
        return FULL[mat]
    if mat in WOODS:
        return mat + "_planks"
    return mat


def solid_at(b, x, y, z):
    e = b.blocks.get((x, y, z))
    return e is not None and e[0] != "minecraft:air"


def hang_lantern(b, x, y, z, soul=False, max_chain=6):
    """A hanging lantern with chain links up to the nearest block above (never hangs from nothing)."""
    yy = y + 1
    while yy < b.size[1] and not solid_at(b, x, yy, z) and yy - y <= max_chain:
        yy += 1
    if yy >= b.size[1] or not solid_at(b, x, yy, z):
        return
    b.set(x, y, z, "soul_lantern" if soul else "lantern", hanging=True, waterlogged=False)
    for k in range(y + 1, yy):
        b.set(x, k, z, "chain", axis="y", waterlogged=False)


def stand_lantern(b, x, y, z, soul=False):
    b.set(x, y, z, "soul_lantern" if soul else "lantern", hanging=False, waterlogged=False)


def lamp_post(b, x, y, z, post="dark_oak_fence", height=2, soul=False):
    for k in range(height):
        b.set(x, y + k, z, post)
    stand_lantern(b, x, y + height, z, soul)


def ladder(b, x, y0, y1, z, facing):
    """Ladder column; `facing` points away from the wall it hangs on."""
    for y in range(y0, y1 + 1):
        b.set(x, y, z, "ladder", facing=facing, waterlogged=False)


def table(b, x, y, z, wood="spruce"):
    b.set(x, y, z, wood + "_fence")
    b.set(x, y + 1, z, wood + "_pressure_plate", powered=False)


def chair(b, x, y, z, facing, wood="spruce"):
    """A stair as a chair; the sitter faces opposite to `facing` (the tall back side)."""
    stairs(b, x, y, z, wood, facing)


DIR = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}


def bed(b, x, y, z, facing="north", color="white"):
    """Foot at (x, y, z), head one block toward `facing`."""
    dx, dz = DIR[facing]
    b.set(x, y, z, color + "_bed", facing=facing, part="foot", occupied=False)
    b.set(x + dx, y, z + dz, color + "_bed", facing=facing, part="head", occupied=False)


def wall_banner(b, x, y, z, color, facing="south"):
    b.set(x, y, z, color + "_wall_banner", facing=facing)


def stair_ring(b, x0, x1, z0, z1, y, mat, half="bottom"):
    """One ring of stairs rising inward (a hip-roof layer), with outer corners."""
    if x0 > x1 or z0 > z1:
        return
    if x0 == x1 or z0 == z1:
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                slab(b, x, y, z, mat)
        return
    for x in range(x0 + 1, x1):
        b.set(x, y, z0, mat + "_stairs", facing="south", half=half, shape="straight", waterlogged=False)
        b.set(x, y, z1, mat + "_stairs", facing="north", half=half, shape="straight", waterlogged=False)
    for z in range(z0 + 1, z1):
        b.set(x0, y, z, mat + "_stairs", facing="east", half=half, shape="straight", waterlogged=False)
        b.set(x1, y, z, mat + "_stairs", facing="west", half=half, shape="straight", waterlogged=False)
    b.set(x0, y, z0, mat + "_stairs", facing="south", half=half, shape="outer_left", waterlogged=False)
    b.set(x1, y, z0, mat + "_stairs", facing="south", half=half, shape="outer_right", waterlogged=False)
    b.set(x0, y, z1, mat + "_stairs", facing="north", half=half, shape="outer_right", waterlogged=False)
    b.set(x1, y, z1, mat + "_stairs", facing="north", half=half, shape="outer_left", waterlogged=False)


def pyramid(b, x0, x1, z0, z1, y, mat, tip="lightning_rod"):
    """A spire: stair rings stepping in until they meet; a tip block on top. Returns the top y."""
    i = 0
    while x0 + i <= x1 - i and z0 + i <= z1 - i:
        stair_ring(b, x0 + i, x1 - i, z0 + i, z1 - i, y + i, mat)
        if x0 + i == x1 - i or z0 + i == z1 - i:
            break
        if x1 - x0 - 2 * i <= 2 or z1 - z0 - 2 * i <= 2:      # fill the small core so nothing is open
            for x in range(x0 + i + 1, x1 - i):
                for z in range(z0 + i + 1, z1 - i):
                    b.set(x, y + i, z, full(mat))
        i += 1
    top = y + i + 1
    cx, cz = (x0 + x1) // 2, (z0 + z1) // 2
    if tip and (x1 - x0) % 2 == 0 and (z1 - z0) % 2 == 0:
        b.set(cx, top - 1, cz, full(mat))
        b.set(cx, top, cz, tip, facing="up", powered=False, waterlogged=False) if tip == "lightning_rod" else b.set(cx, top, cz, tip)
    return top


def tree(b, x, y, z, kind="oak", height=4, radius=2, top=2):
    """A small tree with persistent leaves (they never decay)."""
    for k in range(height):
        b.set(x, y + k, z, kind + "_log", axis="y")
    leaves = kind + "_leaves"
    for dy in range(-1, top):
        r = radius if dy < top - 1 else radius - 1
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if abs(dx) == r and abs(dz) == r and r > 1:
                    continue
                if (dx, dz) == (0, 0) and dy < 0:
                    continue
                yy = y + height + dy
                if not solid_at(b, x + dx, yy, z + dz):
                    b.set(x + dx, yy, z + dz, leaves, persistent=True, distance=1, waterlogged=False)


def bench(b, x0, x1, y, z, facing, wood="spruce"):
    """A bench along X: stairs with trapdoor armrests at the ends."""
    for x in range(x0, x1 + 1):
        stairs(b, x, y, z, wood, facing)
    for x, f in ((x0 - 1, "west"), (x1 + 1, "east")):
        b.set(x, y, z, wood + "_trapdoor", facing=f, half="bottom", open=True, powered=False, waterlogged=False)


def clock(b, x, y, z, face="quartz_block", facing="south"):
    """A 3x3 clock face centred on (x, y, z) in a wall facing `facing`, with button hands."""
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            b.set(x + dx, y + dy, z, face)
    dx, dz = DIR[facing]
    for (hx, hy) in ((0, 0), (0, 1), (1, 0)):
        b.set(x + hx, y + hy, z + dz, "polished_blackstone_button", face="wall", facing=facing, powered=False)

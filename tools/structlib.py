"""Shared helpers for the structure generators: a sparse block map that saves as a vanilla structure .nbt.

Conventions: the building's front faces south (+Z, the highest z), y=0 is the foundation layer that sits on
the ground. Stairs "facing=X" ascend toward X (their tall back is on the X side).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import nbt  # noqa: E402

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "data", "octocraft", "structure")
DATA_VERSION = 3955  # Minecraft 1.21.1


class B:
    """A building: sparse block map, (x, y, z) -> (name, props)."""

    def __init__(self, sx, sy, sz):
        self.size = (sx, sy, sz)
        self.blocks = {}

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
        print(f"{name}: {sx}x{sy}x{sz}, {solid} blocks, {len(palette)} states")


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


def sawtooth_roof(b, x0, x1, z0, z1, y, mat="stone_brick", glass="glass_pane"):
    """Factory roof: rows of north-facing glazing, each followed by a slope down to the south."""
    for z in range(z0, z1 + 1, 4):
        for x in range(x0, x1 + 1):
            for dy in range(3):
                b.set(x, y + dy, z, glass, east=True, west=True, north=False, south=False, waterlogged=False)
            b.set(x, y + 3, z, mat + "_slab", type="bottom", waterlogged=False)
            for k, zz in enumerate((z + 1, z + 2, z + 3)):
                if zz <= z1:
                    b.set(x, y + 2 - k, zz, mat + "_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)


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

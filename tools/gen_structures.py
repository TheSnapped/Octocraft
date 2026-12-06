"""Generates the Octocraft building structures (vanilla .nbt structure files) from code.

    python tools/gen_structures.py

Writes src/main/resources/data/octocraft/structure/<name>.nbt. Each building faces south (+Z = front door),
y=0 is the foundation layer that sits on the ground. Edit a building here, rerun, and the game picks it up.
You can also build in game, save with a vanilla Structure Block and drop the .nbt in the same folder.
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
        os.makedirs(OUT, exist_ok=True)
        nbt.write(os.path.join(OUT, name + ".nbt"), root)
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


def town_hall():
    """Municipal hall: brick with stone-brick pilasters, stepped entrance, flagpole, clock-like dial."""
    b = B(15, 13, 13)
    b.fill(0, 0, 0, 14, 0, 12, "stone_bricks")                      # foundation / plaza edge
    b.fill(1, 0, 10, 13, 0, 12, "polished_andesite")               # front steps area
    b.walls(1, 1, 1, 13, 6, 9, "bricks")
    for x in (1, 4, 7, 10, 13):                                    # pilasters front and back
        b.fill(x, 1, 9, x, 6, 9, "stone_bricks")
        b.fill(x, 1, 1, x, 6, 1, "stone_bricks")
    for z in (1, 5, 9):
        b.fill(1, 1, z, 1, 6, z, "stone_bricks")
        b.fill(13, 1, z, 13, 6, z, "stone_bricks")
    b.fill(2, 0, 2, 12, 0, 8, "spruce_planks")                     # floor
    b.fill(2, 4, 2, 12, 4, 8, "spruce_planks")                     # upper floor
    b.air(2, 1, 2, 12, 3, 8)
    b.air(2, 5, 2, 12, 6, 8)
    b.fill(5, 4, 5, 6, 4, 6, "air")                                # stair hole
    b.set(5, 1, 6, "spruce_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    b.set(5, 2, 5, "spruce_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    b.set(5, 3, 4, "spruce_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    b.set(5, 4, 3, "spruce_planks")
    b.set(6, 4, 5, "spruce_planks")
    # windows, ground and upper floor
    for x in (2, 3, 5, 6, 8, 9, 11, 12):
        if x not in (6, 8):
            window(b, x, 2, 9)
        window(b, x, 5, 9)
        window(b, x, 2, 1)
        window(b, x, 5, 1)
    for z in (2, 3, 4, 6, 7, 8):
        window(b, 1, 2, z, axis_x=False)
        window(b, 13, 2, z, axis_x=False)
        window(b, 1, 5, z, axis_x=False)
        window(b, 13, 5, z, axis_x=False)
    # entrance: double door with a stone portico
    b.air(6, 1, 9, 8, 3, 9)
    door(b, 6, 1, 9, hinge="left")
    b.set(7, 1, 9, "stone_bricks"), b.set(7, 2, 9, "stone_bricks")
    door(b, 8, 1, 9, hinge="right")
    b.set(7, 3, 9, "chiseled_stone_bricks")
    for x in (5, 9):
        b.fill(x, 1, 11, x, 4, 11, "stone_brick_wall", east="none", west="none", north="none", south="none", up=True, waterlogged=False)
    b.fill(5, 5, 10, 9, 5, 11, "stone_brick_slab", type="bottom", waterlogged=False)
    b.fill(5, 1, 10, 9, 1, 10, "air")
    b.fill(4, 0, 10, 10, 0, 11, "stone_brick_slab", type="top", waterlogged=False)
    # cornice and flat roof with a parapet
    b.fill(0, 7, 0, 14, 7, 10, "stone_brick_slab", type="bottom", waterlogged=False)
    b.fill(1, 7, 1, 13, 7, 9, "stone_bricks")
    flat_roof(b, 1, 13, 1, 9, 8, edge="stone_brick_wall", inner="air")
    for x in range(1, 14):
        for z in (1, 9):
            b.set(x, 8, z, "stone_brick_wall", east="low" if x < 13 else "none", west="low" if x > 1 else "none",
                  north="none", south="none", up=x in (1, 7, 13), waterlogged=False)
    for z in range(2, 9):
        for x in (1, 13):
            b.set(x, 8, z, "stone_brick_wall", north="low", south="low", east="none", west="none", up=False, waterlogged=False)
    # central tower with dial and flagpole
    b.fill(6, 8, 4, 8, 9, 6, "bricks")
    b.set(7, 9, 6, "chiseled_stone_bricks")
    b.fill(6, 10, 4, 8, 10, 6, "stone_brick_slab", type="bottom", waterlogged=False)
    b.fill(7, 10, 5, 7, 12, 5, "iron_bars", east=False, west=False, north=False, south=False, waterlogged=False)
    b.set(7, 12, 6, "red_wool")
    b.set(7, 11, 6, "red_wool")
    # interior: registry desk, supply crate, benches, lights
    b.set(7, 1, 3, "octocraft:town_registry", facing="south")
    b.set(6, 1, 3, "dark_oak_stairs", facing="east", half="bottom", shape="straight", waterlogged=False)
    b.set(8, 1, 3, "dark_oak_stairs", facing="west", half="bottom", shape="straight", waterlogged=False)
    b.set(11, 1, 2, "octocraft:supply_crate")
    b.set(12, 1, 2, "barrel", facing="up", open=False)
    b.set(12, 1, 3, "barrel", facing="up", open=False)
    b.set(2, 1, 2, "bookshelf"), b.set(3, 1, 2, "bookshelf"), b.set(2, 2, 2, "bookshelf")
    for x in (3, 11):
        b.set(x, 3, 5, "lantern", hanging=True, waterlogged=False)
        b.set(x, 6, 5, "lantern", hanging=True, waterlogged=False)
    b.fill(2, 1, 8, 3, 1, 8, "spruce_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    b.fill(11, 1, 8, 12, 1, 8, "spruce_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    b.set(2, 1, 5, "red_carpet"), b.set(12, 1, 5, "red_carpet")
    b.fill(6, 1, 4, 8, 1, 8, "red_carpet")
    b.set(7, 1, 4, "red_carpet")
    return b


def housing_block():
    """Three-storey brick workers' tenement with a flat roof and chimneys."""
    b = B(9, 12, 9)
    b.fill(0, 0, 0, 8, 0, 8, "stone_bricks")
    b.walls(0, 1, 0, 8, 9, 8, "bricks")
    for (x, z) in ((0, 0), (8, 0), (0, 8), (8, 8)):
        b.fill(x, 1, z, x, 9, z, "stone_bricks")
    for y in (4, 7):                                               # floors + stone band
        b.fill(1, y, 1, 7, y, 7, "spruce_planks")
        b.walls(0, y, 0, 8, y, 8, "stone_bricks")
    b.air(1, 1, 1, 7, 3, 7), b.air(1, 5, 1, 7, 6, 7), b.air(1, 8, 1, 7, 9, 7)
    b.fill(1, 0, 1, 7, 0, 7, "spruce_planks")
    for y in (2, 5, 8):
        for x in (2, 6):
            window(b, x, y, 8)
            window(b, x, y, 0)
        for z in (2, 6):
            window(b, 0, y, z, axis_x=False)
            window(b, 8, y, z, axis_x=False)
    door(b, 4, 1, 8)
    b.set(4, 3, 8, "stone_bricks")
    # ladders between floors
    for y in range(1, 9):
        b.set(7, y, 4, "ladder", facing="west", waterlogged=False)
    b.set(7, 4, 4, "air"), b.set(7, 7, 4, "air")
    for y in (4, 7):
        b.set(7, y, 4, "ladder", facing="west", waterlogged=False)
    # beds and lights on each floor
    for y in (1, 5, 8):
        b.set(2, y, 2, "white_bed", facing="north", part="head", occupied=False)
        b.set(2, y, 3, "white_bed", facing="north", part="foot", occupied=False)
        b.set(4, y, 2, "white_bed", facing="north", part="head", occupied=False)
        b.set(4, y, 3, "white_bed", facing="north", part="foot", occupied=False)
        b.set(1, y, 6, "barrel", facing="up", open=False)
        b.set(4, y + 1 if y == 8 else y + 2, 5, "lantern", hanging=True, waterlogged=False)
    flat_roof(b, 0, 8, 0, 8, 10)
    b.fill(1, 10, 1, 2, 11, 1, "bricks")
    b.fill(6, 10, 7, 7, 11, 7, "bricks")
    b.set(1, 11, 1, "bricks"), b.set(7, 11, 7, "bricks")
    return b


def supply_depot():
    """Timber-frame warehouse with a big loading door, barrels and the town's supply crates."""
    b = B(11, 8, 9)
    b.fill(0, 0, 0, 10, 0, 8, "cobblestone")
    b.walls(0, 1, 0, 10, 4, 8, "spruce_planks")
    for x in (0, 5, 10):
        b.fill(x, 1, 0, x, 4, 0, "stripped_dark_oak_log", axis="y")
        b.fill(x, 1, 8, x, 4, 8, "stripped_dark_oak_log", axis="y")
    for z in (0, 4, 8):
        b.fill(0, 1, z, 0, 4, z, "stripped_dark_oak_log", axis="y")
        b.fill(10, 1, z, 10, 4, z, "stripped_dark_oak_log", axis="y")
    b.walls(0, 4, 0, 10, 4, 8, "stripped_dark_oak_log", axis="x")
    b.air(1, 1, 1, 9, 4, 7)
    b.fill(1, 0, 1, 9, 0, 7, "spruce_planks")
    b.air(4, 1, 8, 6, 3, 8)                                        # loading door
    b.fill(4, 4, 8, 6, 4, 8, "stripped_dark_oak_log", axis="x")
    gable_roof(b, 0, 10, 0, 8, 5, mat="dark_oak", gable="spruce_planks")
    for z in (2, 6):
        window(b, 0, 2, z, axis_x=False)
        window(b, 10, 2, z, axis_x=False)
    for x in range(1, 10):
        if x in (4, 5, 6):
            continue
        b.set(x, 1, 1, "barrel", facing="up", open=False)
        if x % 2:
            b.set(x, 2, 1, "barrel", facing="up", open=False)
    b.set(1, 1, 3, "octocraft:supply_crate"), b.set(9, 1, 3, "octocraft:supply_crate")
    b.set(1, 1, 5, "octocraft:supply_crate"), b.set(9, 1, 5, "octocraft:supply_crate")
    b.set(2, 1, 6, "hay_block", axis="y"), b.set(8, 1, 6, "hay_block", axis="y")
    b.set(5, 3, 4, "chain", axis="y", waterlogged=False)
    b.set(5, 2, 4, "lantern", hanging=True, waterlogged=False)
    return b


def canteen():
    """Workers' canteen: a quality-of-life building with stoves and long tables."""
    b = B(9, 7, 7)
    b.fill(0, 0, 0, 8, 0, 6, "stone_bricks")
    b.walls(0, 1, 0, 8, 3, 6, "white_terracotta")
    b.walls(0, 1, 0, 8, 1, 6, "stone_bricks")
    for (x, z) in ((0, 0), (8, 0), (0, 6), (8, 6)):
        b.fill(x, 1, z, x, 3, z, "stone_bricks")
    b.air(1, 1, 1, 7, 3, 5)
    b.fill(1, 0, 1, 7, 0, 5, "spruce_planks")
    for x in (2, 6):
        window(b, x, 2, 6)
        window(b, x, 2, 0)
    door(b, 4, 1, 6)
    gable_roof(b, 0, 8, 0, 6, 4, mat="spruce", gable="white_terracotta")
    b.set(1, 1, 1, "smoker", facing="south", lit=True)
    b.set(2, 1, 1, "smoker", facing="south", lit=True)
    b.set(3, 1, 1, "barrel", facing="up", open=False)
    b.set(7, 1, 1, "barrel", facing="up", open=False)
    b.fill(1, 2, 1, 2, 3, 1, "bricks")
    b.fill(1, 4, 1, 2, 6, 1, "bricks")
    for x in (2, 3, 5, 6):
        b.set(x, 1, 3, "spruce_fence", east=x in (2, 5), west=x in (3, 6), north=False, south=False, waterlogged=False)
        b.set(x, 2, 3, "spruce_pressure_plate", powered=False)
        b.set(x, 1, 4, "spruce_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    b.set(4, 3, 3, "lantern", hanging=True, waterlogged=False)
    return b


def charcoal_kiln():
    """Brick kiln with a chimney: turns logs into charcoal."""
    b = B(7, 9, 7)
    b.fill(0, 0, 0, 6, 0, 6, "cobblestone")
    b.walls(1, 1, 1, 5, 3, 5, "bricks")
    b.air(2, 1, 2, 4, 3, 4)
    b.fill(2, 1, 2, 4, 1, 4, "magma_block")
    b.fill(1, 4, 1, 5, 4, 5, "brick_slab", type="bottom", waterlogged=False)
    b.fill(2, 4, 2, 4, 4, 4, "bricks")
    b.fill(3, 5, 3, 3, 8, 3, "bricks")
    b.set(3, 1, 5, "furnace", facing="south", lit=True)
    b.set(2, 2, 5, "iron_bars", east=True, west=False, north=False, south=False, waterlogged=False)
    b.set(4, 2, 5, "iron_bars", east=False, west=True, north=False, south=False, waterlogged=False)
    b.set(0, 1, 6, "oak_log", axis="x"), b.set(1, 1, 6, "oak_log", axis="x"), b.set(0, 2, 6, "oak_log", axis="x")
    b.set(6, 1, 6, "barrel", facing="up", open=False)
    return b


def iron_foundry():
    """Brick foundry hall with blast furnaces and a tall chimney: smelts raw iron with coal."""
    b = B(11, 15, 9)
    b.fill(0, 0, 0, 10, 0, 8, "stone_bricks")
    b.walls(0, 1, 0, 10, 5, 8, "bricks")
    for x in (0, 5, 10):
        b.fill(x, 1, 0, x, 5, 0, "stone_bricks")
        b.fill(x, 1, 8, x, 5, 8, "stone_bricks")
    b.air(1, 1, 1, 9, 5, 7)
    b.fill(1, 0, 1, 9, 0, 7, "polished_andesite")
    b.air(4, 1, 8, 6, 3, 8)
    b.fill(4, 4, 8, 6, 4, 8, "stone_bricks")
    for x in (2, 8):
        window(b, x, 2, 8)
        window(b, x, 2, 0)
    gable_roof(b, 0, 10, 0, 8, 6, mat="stone_brick", gable="bricks")
    b.set(2, 1, 1, "blast_furnace", facing="south", lit=True)
    b.set(3, 1, 1, "blast_furnace", facing="south", lit=True)
    b.set(4, 1, 1, "blast_furnace", facing="south", lit=True)
    b.set(7, 1, 2, "anvil", facing="east")
    b.set(8, 1, 1, "cauldron")
    b.set(9, 1, 1, "barrel", facing="up", open=False)
    b.set(9, 1, 7, "barrel", facing="up", open=False)
    b.set(1, 1, 7, "coal_block")
    b.fill(1, 1, 1, 1, 14, 1, "bricks")                            # chimney (pokes through the roof)
    b.fill(1, 1, 2, 1, 3, 2, "bricks")
    b.set(5, 4, 4, "chain", axis="y", waterlogged=False)
    b.set(5, 3, 4, "lantern", hanging=True, waterlogged=False)
    return b


if __name__ == "__main__":
    for fn in (town_hall, housing_block, supply_depot, canteen, charcoal_kiln, iron_foundry):
        fn().save(fn.__name__)

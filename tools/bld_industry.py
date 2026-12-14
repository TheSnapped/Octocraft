"""Style-neutral industry: logistics, the building-materials chain and war industry (recipes and production
lines are in data/octocraft/town_building/*.json; these are the buildings and their look)."""
from structlib import (B, pane, door, stairs, slab, fence_x, gable_roof, gable_roof_z, sawtooth_roof, full,
                       hang_lantern, stand_lantern, ladder, table, chair, wall_banner, stair_ring, solid_at, lamp_post)
from kits import ground_fill


def hall(b, x0, x1, z0, z1, H, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick",
         gable=None, windows=True, pier_step=4, floor="polished_andesite", window_y=(2, 3)):
    """A factory hall: walls with piers, windows between the piers, a roof; rooms declared for the check.
    Pitched roofs asked for in stone are laid in Welsh slate (deepslate tiles), as on period mills and sheds;
    brick walls get round-arched window heads in stone over their top window row."""
    if roof_mat == "stone_brick":
        roof_mat = "deepslate_tile"
    b.fill(x0, 0, z0, x1, 0, z1, floor)
    b.walls(x0, 1, z0, x1, H, z1, wall)
    for x in range(x0, x1 + 1, pier_step):
        b.fill(x, 1, z0, x, H, z0, pier)
        b.fill(x, 1, z1, x, H, z1, pier)
    for z in range(z0, z1 + 1, pier_step):
        b.fill(x0, 1, z, x0, H, z, pier)
        b.fill(x1, 1, z, x1, H, z, pier)
    b.walls(x0, H, z0, x1, H, z1, pier)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    if windows:
        for x in range(x0 + 1, x1):
            if (x - x0) % pier_step in (1, pier_step - 1) and pier_step > 2:
                for y in window_y:
                    b.set(x, y, z0, "glass_pane")
                    b.set(x, y, z1, "glass_pane")
        for z in range(z0 + 1, z1):
            if (z - z0) % pier_step in (1, pier_step - 1) and pier_step > 2:
                for y in window_y:
                    b.set(x0, y, z, "glass_pane")
                    b.set(x1, y, z, "glass_pane")
        if wall == "bricks":                     # stone window heads over each glazed column
            head = pier if pier != wall else "stone_bricks"
            for (x, y, z), (n, _) in list(b.blocks.items()):
                if n == "minecraft:glass_pane" and x0 <= x <= x1 and z0 <= z <= z1 and (x in (x0, x1) or z in (z0, z1)) \
                        and b.blocks.get((x, y + 1, z), ("",))[0] == "minecraft:bricks" and y + 1 < H:
                    b.set(x, y + 1, z, head)
    if roof == "gable":                  # ridge along X
        gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat=roof_mat, gable=gable or wall)
        b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    elif roof == "gable_z":              # ridge along Z
        gable_roof_z(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat=roof_mat, gable=gable or wall)
        b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    elif roof == "sawtooth":
        sawtooth_roof(b, x0, x1, z0, z1, H + 1, mat=roof_mat, gable=pier)
        b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    elif roof == "flat":
        b.fill(x0 + 1, H, z0 + 1, x1 - 1, H, z1 - 1, "smooth_stone")
        for x in range(x0, x1 + 1):
            for z in (z0, z1):
                slab(b, x, H + 1, z, "stone_brick")
        for z in range(z0, z1 + 1):
            slab(b, x0, H + 1, z, "stone_brick")
            slab(b, x1, H + 1, z, "stone_brick")
        b.room(x0 + 1, 1, z0 + 1, x1 - 1, H - 1, z1 - 1)


def gate(b, x0, x1, z, y1, lintel="iron_block"):
    """A big open gate in a wall at z (declared as intentional)."""
    b.air(x0, 1, z, x1, y1, z)
    b.fill(x0, y1 + 1, z, x1, y1 + 1, z, lintel)
    b.opening(x0, 1, z, x1, y1, z)


def stack(b, x, z, y0, y1, mat="bricks"):
    """A 2x2 factory smokestack."""
    for y in range(y0, y1 + 1):
        for dx in (0, 1):
            for dz in (0, 1):
                b.set(x + dx, y, z + dz, mat)
    for dx in (0, 1):
        for dz in (0, 1):
            b.set(x + dx, y1 + 1, z + dz, "stone_brick_wall")


# ---------------------------------------------------------------- logistics and old industry

def supply_depot():
    """Commissariat store of the 1840s-60s: a brick depot on a stone plinth under a slate roof, a big arched cart
    door with a loading door and hoist beam in the gable above, barrels, hay and the town's supply crates."""
    b = B(13, 14, 12)
    b.fill(0, 0, 0, 12, 0, 11, "cobblestone")
    x0, x1, z0, z1 = 1, 11, 1, 9
    hall(b, x0, x1, z0, z1, 5, wall="bricks", pier="stone_bricks", roof="gable_z", roof_mat="deepslate_tile",
         gable="bricks", floor="spruce_planks", pier_step=5, window_y=(2, 3))
    b.walls(x0, 1, z0, x1, 1, z1, "stone_bricks")
    gate(b, 5, 7, z1, 3, lintel="stone_bricks")
    stairs(b, 4, 4, z1, "stone_brick", "east", half="top"), stairs(b, 8, 4, z1, "stone_brick", "west", half="top")
    # loading door in the front gable, the hoist beam and its chain above the cart door
    b.set(6, 7, z1 + 1, "spruce_planks")
    b.set(6, 7, z1 + 2, "spruce_trapdoor", facing="south", half="bottom", open=True, powered=False, waterlogged=False)
    b.set(6, 9, z1 + 2, "stripped_dark_oak_log", axis="z")
    b.set(6, 8, z1 + 2, "chain", axis="y", waterlogged=False)
    wall_banner(b, 2, 4, z1 + 1, "white", "south"), wall_banner(b, 10, 4, z1 + 1, "white", "south")
    for x in range(x0 + 1, x1):
        if x in (5, 6, 7):
            continue
        b.set(x, 1, z0 + 1, "barrel", facing="up", open=False)
        if x % 2:
            b.set(x, 2, z0 + 1, "barrel", facing="up", open=False)
    for z in (z0 + 3, z0 + 5):
        b.set(x0 + 1, 1, z, "octocraft:supply_crate")
        b.set(x1 - 1, 1, z, "octocraft:supply_crate")
    b.set(x0 + 2, 1, z1 - 1, "hay_block", axis="y"), b.set(x1 - 2, 1, z1 - 1, "hay_block", axis="y")
    hang_lantern(b, 6, 3, 5)
    b.set(1, 1, 11, "barrel", facing="up", open=False)
    ground_fill(b, "cobblestone")
    return b


def warehouse():
    """Brick goods warehouse of the 1850s-70s (Liverpool, Hamburg, New York's South Street): three storeys over a
    cobbled loading apron, a wide cart bay below a stack of loading doors, a timber hoist beam with its chain under
    the eaves, plank floors on stairs, and the goods: barrels, bales, sacks and the town's supply crates."""
    b = B(18, 20, 15)
    b.fill(0, 0, 0, 17, 0, 14, "cobblestone")
    x0, x1, z0, z1 = 1, 16, 1, 10
    hall(b, x0, x1, z0, z1, 12, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="deepslate_tile",
         gable="bricks", floor="spruce_planks", pier_step=5, window_y=(2, 3, 6, 7, 10, 11))
    for x in range(x0, x1 + 1):                              # stone string courses at the floor levels
        for z in (z0, z1):
            b.set(x, 4, z, "stone_bricks"), b.set(x, 8, z, "stone_bricks")
    for z in range(z0, z1 + 1):
        for x in (x0, x1):
            b.set(x, 4, z, "stone_bricks"), b.set(x, 8, z, "stone_bricks")
    # upper floors on the 4th and 8th layers, with stairwells along the back wall
    for y in (4, 8):
        b.fill(x0 + 1, y, z0 + 1, x1 - 1, y, z1 - 1, "spruce_planks")
    for i in range(4):                                       # ground floor -> first floor, climbing east
        stairs(b, 3 + i, 1 + i, 2, "spruce", "east")
    b.air(3, 4, 2, 5, 4, 2)
    for i in range(4):                                       # first floor -> second floor, climbing west
        stairs(b, 14 - i, 5 + i, 2, "spruce", "west")
    b.air(12, 8, 2, 14, 8, 2)
    fence_x(b, 3, 5, 5, 3)                                   # rails round the stairwells
    fence_x(b, 12, 14, 9, 3)
    # the cart bay and the stack of loading doors above it
    gate(b, 7, 10, z1, 3, lintel="stone_bricks")
    for y in (5, 9):
        b.set(8, y, z1, "spruce_door", facing="south", half="lower", hinge="left", open=False, powered=False)
        b.set(8, y + 1, z1, "spruce_door", facing="south", half="upper", hinge="left", open=False, powered=False)
        b.set(9, y, z1, "spruce_door", facing="south", half="lower", hinge="right", open=False, powered=False)
        b.set(9, y + 1, z1, "spruce_door", facing="south", half="upper", hinge="right", open=False, powered=False)
    # the hoist: a beam out under the eaves, a chain and a bale on the hook
    b.set(8, 12, z1 + 1, "stripped_dark_oak_log", axis="z")
    b.set(8, 12, z1 + 2, "stripped_dark_oak_log", axis="z")
    for y in (9, 10, 11):
        b.set(8, y, z1 + 2, "chain", axis="y", waterlogged=False)
    b.set(8, 8, z1 + 2, "hay_block", axis="y")
    # a side door for the clerks
    b.air(x1, 1, 7, x1, 2, 7)
    b.set(x1, 1, 7, "spruce_door", facing="east", half="lower", hinge="left", open=False, powered=False)
    b.set(x1, 2, 7, "spruce_door", facing="east", half="upper", hinge="left", open=False, powered=False)
    # ground floor: the supply crates, barrels along the walls, a clerk's desk
    for x in (3, 5, 12, 14):
        for z in (5, 7):
            b.set(x, 1, z, "octocraft:supply_crate")
    b.set(3, 2, 5, "octocraft:supply_crate"), b.set(14, 2, 7, "octocraft:supply_crate")
    for z in range(3, 10):
        if z != 7:
            b.set(x0 + 1, 1, z, "barrel", facing="up", open=False)
    b.set(x0 + 1, 2, 4, "barrel", facing="up", open=False), b.set(x0 + 1, 2, 6, "barrel", facing="up", open=False)
    b.set(15, 1, 9, "barrel", facing="up", open=False)
    table(b, 15, 1, 5), chair(b, 15, 1, 4, "north")
    b.set(15, 1, 3, "lectern", facing="south", has_book=False, powered=False)
    for x in (5, 12):
        hang_lantern(b, x, 3, 8)
    # first floor: bales and sacks
    for x in range(2, 7):
        b.set(x, 5, 9, "hay_block", axis="x")
    for x in (2, 3):
        b.set(x, 6, 9, "hay_block", axis="x")
    for x in range(11, 16):
        b.set(x, 5, 9, "white_wool" if x % 2 else "brown_wool")
    b.set(12, 6, 9, "white_wool")
    for x in (3, 5, 12, 14):
        b.set(x, 5, 6, "barrel", facing="up", open=False)
    b.set(3, 6, 6, "barrel", facing="up", open=False)
    b.set(13, 5, 6, "octocraft:supply_crate"), b.set(4, 5, 6, "octocraft:supply_crate")
    for x in (5, 12):
        hang_lantern(b, x, 7, 6)
    # second floor: lighter goods, a hoist wheel by the doors
    for x in range(2, 7):
        b.set(x, 9, 7, "barrel", facing="up", open=False)
    for x in range(11, 16):
        b.set(x, 9, 7, "barrel", facing="up", open=False)
    b.set(3, 10, 7, "barrel", facing="up", open=False), b.set(14, 10, 7, "barrel", facing="up", open=False)
    b.set(4, 9, 4, "white_wool"), b.set(5, 9, 4, "white_wool"), b.set(4, 10, 4, "white_wool")
    b.set(7, 9, 9, "grindstone", face="floor", facing="south")
    for x in (5, 12):
        hang_lantern(b, x, 12, 6)
    # the apron: a carter's load waiting, a lamp
    for (x, z) in ((2, 12), (3, 12), (2, 13)):
        b.set(x, 1, z, "barrel", facing="up", open=False)
    b.set(2, 2, 12, "barrel", facing="up", open=False)
    b.set(14, 1, 12, "octocraft:supply_crate"), b.set(15, 1, 12, "hay_block", axis="x")
    b.set(15, 1, 13, "octocraft:supply_crate")
    lamp_post(b, 5, 1, 13)
    lamp_post(b, 12, 1, 13)
    b.fill(7, 0, 11, 10, 0, 14, "stone_bricks")              # the cart way into the bay
    ground_fill(b, "cobblestone")
    return b


def motor_pool():
    """Brick garage row with three roller gates onto a concrete apron, a fuel pump and drums: base for trucks."""
    b = B(19, 10, 16)
    b.fill(0, 0, 0, 18, 0, 15, "gray_concrete")
    x0, x1, z0, z1 = 1, 17, 1, 9
    hall(b, x0, x1, z0, z1, 5, wall="bricks", pier="stone_bricks", roof="sawtooth", roof_mat="stone_brick",
         floor="gray_concrete", pier_step=4, window_y=(3, 4))
    for gx in (2, 7, 12):                                    # three garage gates
        gate(b, gx + 1, gx + 3, z1, 3, lintel="stone_bricks")
    for gx in (2, 7, 12):                                    # inspection pits and tool benches
        b.fill(gx + 2, 0, z0 + 2, gx + 2, 0, z1 - 2, "smooth_stone")
        b.set(gx + 1, 1, z0 + 1, "smithing_table")
        b.set(gx + 3, 1, z0 + 1, "barrel", facing="up", open=False)
    b.set(x0 + 1, 1, z0 + 1, "anvil", facing="east")
    for x in (4, 9, 14):
        hang_lantern(b, x, 4, 5)
    # fuel pump island on the apron
    b.fill(14, 1, 13, 14, 2, 13, "iron_block")
    b.set(14, 3, 13, "lightning_rod")
    for x in (16, 17):
        b.set(x, 1, 13, "barrel", facing="up", open=False)
        b.set(x, 1, 14, "barrel", facing="up", open=False)
    b.set(16, 2, 13, "barrel", facing="up", open=False)
    for x in range(1, 12, 2):                                # parking lines
        b.set(x, 0, 14, "white_concrete")
    lamp_post(b, 1, 1, 12)
    lamp_post(b, 10, 1, 12)
    return b


def charcoal_kiln():
    """Brick kiln with a chimney: turns logs into charcoal."""
    b = B(9, 10, 9)
    b.fill(0, 0, 0, 8, 0, 8, "cobblestone")
    b.walls(2, 1, 2, 6, 3, 6, "bricks")
    b.air(3, 1, 3, 5, 3, 5)
    b.room(3, 1, 3, 5, 3, 5)
    b.fill(3, 0, 3, 5, 0, 5, "magma_block")
    b.fill(2, 4, 2, 6, 4, 6, "brick_slab", type="bottom", waterlogged=False)
    b.fill(3, 4, 3, 5, 4, 5, "bricks")
    b.fill(4, 5, 4, 4, 8, 4, "bricks")
    b.set(4, 1, 6, "furnace", facing="south", lit=True)
    b.set(3, 2, 6, "iron_bars"), b.set(5, 2, 6, "iron_bars")
    for (x, y, z) in ((0, 1, 7), (1, 1, 7), (0, 2, 7), (0, 1, 8), (1, 1, 8)):
        b.set(x, y, z, "oak_log", axis="x")
    b.set(8, 1, 8, "barrel", facing="up", open=False)
    return b


def iron_foundry():
    """Iron foundry of the 1840s-70s: a brick casting hall under a slate roof with a louvred ridge vent, round-
    arched windows and a big arched door; beside it the cupola furnace (an iron-banded brick shaft with its
    charging stage) and a tall square chimney stack. Casting floor with moulds and ladles inside."""
    b = B(15, 24, 11)
    x0, x1, z0, z1 = 1, 10, 1, 9
    b.fill(0, 0, 0, 14, 0, 10, "stone_bricks")
    hall(b, x0, x1, z0, z1, 6, wall="bricks", pier="stone_bricks", roof="gable_z", roof_mat="deepslate_tile",
         pier_step=3, window_y=(2, 3, 4))
    gate(b, 4, 7, z1, 4, lintel="stone_bricks")
    stairs(b, 3, 5, z1, "stone_brick", "east", half="top"), stairs(b, 8, 5, z1, "stone_brick", "west", half="top")
    # louvred ridge vent along the roof
    ry = max(y for y in range(7, 20) if solid_at(b, 5, y, 5))
    for z in range(z0 + 1, z1, 2):
        b.set(5, ry + 1, z, "iron_bars"), b.set(6, ry + 1, z, "iron_bars")
        slab(b, 5, ry + 2, z, "deepslate_tile"), slab(b, 6, ry + 2, z, "deepslate_tile")
    # cupola furnace: a round brick shaft with iron bands on a stone base, east of the hall
    cx, cz = 13, 3
    for y in range(1, 14):
        for (dx, dz) in ((-1, 0), (1, 0), (0, -1), (0, 1), (-1, -1), (1, -1), (-1, 1), (1, 1)):
            corner = dx and dz
            if corner and y > 4:
                continue
            b.set(cx + dx, y, cz + dz, "stone_bricks" if y <= 2 else ("iron_block" if y % 4 == 0 and not corner else "bricks"))
        b.set(cx, y, cz, "bricks" if y > 2 else "magma_block")
    b.set(cx, 14, cz, "stone_brick_wall")
    b.set(cx, 1, cz + 2, "blast_furnace", facing="south", lit=True)       # the tapping spout
    # charging stage: a timber platform on brick piers beside the shaft, coke and pig iron stacked on it
    for x in (12, 14):
        b.fill(x, 1, 7, x, 6, 7, "bricks")
    b.fill(12, 7, 5, 14, 7, 7, "spruce_planks")
    b.set(12, 8, 6, "coal_block"), b.set(14, 8, 6, "iron_block")
    # the main chimney stack (2x2, banded) at the back corner
    stack(b, 13, 8, 1, 21)
    b.fill(13, 22, 8, 14, 22, 9, "stone_brick_slab", type="bottom", waterlogged=False)
    # casting floor: furnaces, moulds in sand, ladles, a crane post
    for x in (2, 3):
        b.set(x, 1, z0 + 1, "blast_furnace", facing="south", lit=True)
    b.fill(3, 0, 4, 8, 0, 6, "sand")
    for x in (4, 6):
        b.set(x, 1, 5, "cauldron")
    b.set(8, 1, 3, "anvil", facing="east")
    b.set(9, 1, z0 + 1, "barrel", facing="up", open=False)
    b.set(9, 1, z1 - 1, "barrel", facing="up", open=False)
    b.set(2, 1, z1 - 1, "coal_block")
    b.fill(9, 1, 5, 9, 5, 5, "stripped_spruce_log", axis="y")
    for y in (3, 4):
        b.set(7, y, 5, "chain", axis="y", waterlogged=False)
    b.fill(7, 5, 5, 8, 5, 5, "stripped_spruce_log", axis="x")
    hang_lantern(b, 3, 5, 6)
    return b


# ---------------------------------------------------------------- materials chain

def quarry():
    """Stone quarry: a stepped rock face, cut blocks stacked for transport, a derrick crane and a cutting shed."""
    b = B(17, 12, 15)
    b.fill(0, 0, 0, 16, 0, 14, "gravel")
    # rock face at the back, stepped like worked benches
    rock = ["stone", "andesite", "stone", "cobblestone", "diorite"]
    for z in range(0, 6):
        h = 7 - (z // 2) * 2
        for x in range(0, 17):
            for y in range(1, h + 1):
                b.set(x, y, z, rock[(x * 3 + y + z) % len(rock)])
    for x in range(0, 17, 3):
        b.set(x, 7, 0, "mossy_cobblestone")
    # cut blocks stacked on pallets
    for (x, z) in ((2, 8), (5, 8), (2, 11), (5, 11)):
        b.fill(x, 1, z, x + 1, 1, z + 1, "stone_bricks" if (x + z) % 2 else "smooth_stone")
        b.set(x, 2, z, "stone_bricks")
    # derrick crane: mast, boom, chain and a hanging block
    for y in range(1, 10):
        b.set(9, y, 9, "spruce_fence")
    for x in range(9, 14):
        b.set(x, 10, 9, "spruce_planks")
    for y in range(6, 10):
        b.set(13, y, 9, "chain", axis="y", waterlogged=False)
    b.set(13, 5, 9, "stone_bricks")
    for (x, z) in ((8, 9), (10, 9), (9, 8), (9, 10)):
        stairs(b, x, 1, z, "spruce", {(8, 9): "east", (10, 9): "west", (9, 8): "south", (9, 10): "north"}[(x, z)])
    # cutting shed: open front, stonecutters
    b.fill(11, 1, 12, 15, 1, 12, "stonecutter", facing="south")
    for (x, z) in ((11, 11), (15, 11), (11, 14), (15, 14)):
        b.fill(x, 1, z, x, 3, z, "spruce_log", axis="y")
    gable_roof(b, 10, 16, 10, 14, 4, mat="spruce", gable="spruce_planks")
    b.fill(11, 1, 14, 15, 3, 14, "spruce_planks")
    b.set(12, 1, 14, "spruce_log", axis="y")
    b.open_air = True
    lamp_post(b, 7, 1, 13)
    return b


def sawmill():
    """Sawmill: an open timber shed over the saw line, log piles, a stack of boards."""
    b = B(17, 10, 13)
    b.fill(0, 0, 0, 16, 0, 12, "dirt_path")
    b.fill(3, 0, 2, 13, 0, 9, "spruce_planks")
    for x in (3, 8, 13):
        for z in (2, 9):
            b.fill(x, 1, z, x, 4, z, "stripped_spruce_log", axis="y")
    for x in range(3, 14):
        b.set(x, 5, 2, "spruce_planks"), b.set(x, 5, 9, "spruce_planks")
    for z in range(2, 10):
        b.set(3, 5, z, "spruce_planks"), b.set(13, 5, z, "spruce_planks")
    gable_roof(b, 2, 14, 1, 10, 6, mat="spruce", gable="spruce_planks")
    b.fill(4, 5, 3, 12, 5, 8, "spruce_planks")
    # the saw line: logs on a bench, the saw, boards
    for x in range(4, 13):
        b.set(x, 1, 5, "stripped_oak_log", axis="x")
    b.set(8, 2, 5, "stonecutter", facing="south")
    b.set(8, 1, 6, "grindstone", face="floor", facing="north")
    hang_lantern(b, 6, 4, 5), hang_lantern(b, 10, 4, 5)
    # log piles outside and stacked boards
    for z in (11, 12):
        for y in (1, 2):
            for x in range(0, 6):
                if y == 2 and x in (0, 5):
                    continue
                b.set(x, y, z, "oak_log" if (x + y) % 2 else "spruce_log", axis="x")
    b.fill(11, 1, 11, 15, 2, 12, "oak_planks")
    b.fill(12, 3, 11, 14, 3, 12, "oak_slab", type="bottom", waterlogged=False)
    b.open_air = True
    return b


def brickworks():
    """Brickworks: a long ring kiln with a tall square chimney, a drying shed with stacked bricks, clay pit."""
    b = B(19, 22, 14)
    b.fill(0, 0, 0, 18, 0, 13, "coarse_dirt")
    # ring kiln: low brick hall with arched stoking doors
    hall(b, 1, 13, 1, 7, 4, wall="bricks", pier="bricks", roof="gable", roof_mat="brick", gable="bricks",
         windows=False, pier_step=3)
    for x in (3, 6, 9, 12):
        b.set(x, 1, 7, "iron_bars"), b.set(x, 2, 7, "iron_bars")
    for x in (3, 6, 9, 12):
        b.set(x, 1, 2, "furnace", facing="south", lit=True)
    stack(b, 6, 3, 1, 19)
    b.room(2, 1, 2, 12, 3, 6)
    # drying shed: roof on posts, bricks stacked inside
    for (x, z) in ((1, 9), (6, 9), (11, 9), (1, 12), (6, 12), (11, 12)):
        b.fill(x, 1, z, x, 3, z, "spruce_fence")
    for x in range(1, 12):
        for z in (9, 12):
            b.set(x, 4, z, "spruce_planks")
    for z in range(9, 13):
        b.set(1, 4, z, "spruce_planks"), b.set(11, 4, z, "spruce_planks")
    b.fill(2, 4, 10, 10, 4, 11, "spruce_slab", type="bottom", waterlogged=False)
    b.fill(2, 5, 9, 10, 5, 12, "spruce_slab", type="bottom", waterlogged=False)
    b.fill(2, 1, 10, 4, 2, 11, "bricks"), b.fill(7, 1, 10, 9, 1, 11, "bricks")
    # clay pit
    b.fill(14, 0, 9, 17, 0, 12, "clay")
    b.fill(15, 1, 2, 17, 1, 4, "clay")
    b.set(16, 2, 3, "clay")
    return b


def glassworks():
    """Glassworks: a brick hall with a glass cone (tapering round chimney) and sand heaps."""
    b = B(19, 24, 15)
    b.fill(0, 0, 0, 18, 0, 14, "smooth_stone")
    hall(b, 1, 11, 1, 11, 5, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick", pier_step=5)
    gate(b, 5, 7, 11, 3, lintel="stone_bricks")
    # English glass cone beside the hall (Catcliffe, Alloa): a round brick cone stepping in to an open neck
    from bld_works import round_tower
    cx, cz = 15, 5
    bands = [(3, 1, 5), (2, 6, 11), (1, 12, 17)]          # (radius, y from, y to)
    for i, (r, y0, y1) in enumerate(bands):
        round_tower(b, cx, cz, r, y0, y1, "bricks")
        if i + 1 < len(bands):                              # close the step to the next, narrower band
            rn = bands[i + 1][0]
            for x in range(cx - r, cx + r + 1):
                for z in range(cz - r, cz + r + 1):
                    d2 = (x - cx) ** 2 + (z - cz) ** 2
                    if d2 <= r * r + r * 0.6 and d2 > max(0, (rn - 1) ** 2 + (rn - 1) * 0.6) and (rn > 1 or d2 > 0):
                        b.set(x, y1, z, "bricks")
    b.air(cx, 5, cz, cx, 17, cz)                           # the flue up the middle, open at the top
    b.opening(cx, 12, cz, cx, 17, cz)
    b.set(cx - 1, 18, cz, "stone_brick_wall"), b.set(cx + 1, 18, cz, "stone_brick_wall")
    b.room(cx - 2, 1, cz - 2, cx + 2, 2, cz + 2)
    b.fill(cx - 1, 1, cz - 1, cx + 1, 1, cz + 1, "magma_block")
    b.set(cx, 1, cz, "blast_furnace", facing="south", lit=True)       # the central furnace
    b.air(cx, 1, cz + 3, cx, 2, cz + 3)
    door(b, cx, 1, cz + 3, facing="south", wood="spruce")
    # inside the hall: furnaces, glass stock
    for x in (2, 3, 4):
        b.set(x, 1, 2, "blast_furnace", facing="south", lit=True)
    b.fill(8, 1, 2, 10, 2, 2, "glass")
    b.fill(2, 1, 9, 3, 1, 10, "white_stained_glass")
    hang_lantern(b, 6, 4, 6)
    # sand heaps
    for (x, z, h) in ((13, 11, 2), (14, 12, 3), (16, 12, 2), (15, 13, 1)):
        b.fill(x, 1, z, x, h, z, "sand")
    b.fill(13, 1, 12, 17, 1, 13, "sand")
    return b


# ---------------------------------------------------------------- war industry

def small_arms_works():
    """Small arms works: brick hall, sawtooth roof, workbenches in rows, a chimney."""
    b = B(17, 13, 15)
    b.fill(0, 0, 0, 16, 0, 14, "stone_bricks")
    x0, x1, z0, z1 = 1, 15, 1, 13
    hall(b, x0, x1, z0, z1, 5, wall="bricks", pier="stone_bricks", roof="sawtooth", roof_mat="stone_brick",
         pier_step=4, window_y=(2, 3, 4))
    gate(b, 7, 9, z1, 3, lintel="stone_bricks")
    for z in (4, 7, 10):
        for x in (4, 6, 10, 12):
            kind = ["crafting_table", "smithing_table", "fletching_table", "loom"][(x + z) % 4]
            b.set(x, 1, z, kind, **({"facing": "north"} if kind == "loom" else {}))
    for x in (3, 13):
        b.set(x, 1, z1 - 1, "barrel", facing="up", open=False)
        b.set(x, 2, z1 - 1, "barrel", facing="up", open=False)
    b.set(14, 1, 3, "anvil", facing="north")
    for x in (5, 11):
        hang_lantern(b, x, 4, 7)
    stack(b, 2, 2, 1, 11)
    return b


def tank_works():
    """Tank works: large brick and steel assembly hall with sawtooth roof, gantry crane and two hulls."""
    b = B(27, 15, 19)
    b.fill(0, 0, 0, 26, 0, 18, "polished_andesite")
    x0, x1, z0, z1 = 1, 25, 1, 17
    hall(b, x0, x1, z0, z1, 8, wall="bricks", pier="stone_bricks", roof="sawtooth", roof_mat="stone_brick",
         pier_step=6, window_y=(4, 5, 6))
    gate(b, 9, 17, z1, 6, lintel="iron_block")
    # gantry crane
    for z in (3, 15):
        for x in range(x0 + 1, x1):
            b.set(x, 7, z, "iron_bars")
    for z in range(3, 16):
        b.set(13, 7, z, "iron_block")
    for z in (3, 15):
        b.set(13, 7, z, "iron_block")
    for x in (x0 + 1, x1 - 1):
        for z in (3, 15):
            b.fill(x, 1, z, x, 6, z, "iron_bars")
    for y in (5, 6):
        b.set(13, y, 9, "chain", axis="y", waterlogged=False)
    b.fill(12, 4, 8, 14, 4, 10, "green_terracotta")
    # two hulls on the line
    for (xa, turret) in ((4, True), (18, False)):
        b.fill(xa, 1, 5, xa, 1, 13, "polished_blackstone")
        b.fill(xa + 4, 1, 5, xa + 4, 1, 13, "polished_blackstone")
        b.fill(xa + 1, 1, 5, xa + 3, 2, 13, "green_terracotta")
        b.fill(xa, 2, 6, xa + 4, 2, 12, "green_terracotta")
        if turret:
            b.fill(xa + 1, 3, 8, xa + 3, 3, 10, "green_terracotta")
            for z in range(11, 15):
                b.set(xa + 2, 3, z, "polished_blackstone_wall")
    for x in range(3, 24, 4):
        b.set(x, 1, 16, "barrel", facing="up", open=False)
        b.set(x + 1, 1, 16, "smithing_table")
    for x in (7, 19):
        for z in (6, 12):
            hang_lantern(b, x, 7, z)
    return b


def munitions_plant():
    """Shell filling plant: a long hall, rows of shells on benches, earth blast banks along the sides."""
    b = B(23, 13, 17)
    b.fill(0, 0, 0, 22, 0, 16, "gravel")
    x0, x1, z0, z1 = 3, 19, 3, 12
    hall(b, x0, x1, z0, z1, 5, wall="light_gray_concrete", pier="gray_concrete", roof="gable", roof_mat="stone_brick",
         gable="light_gray_concrete", pier_step=4)
    gate(b, 10, 12, z1, 3, lintel="gray_concrete")
    # earth blast banks
    for x in range(0, 23):
        for z, h in ((0, 3), (1, 2), (15, 2), (16, 1)):
            if not (9 <= x <= 13 and z >= 15):
                b.fill(x, 1, z, x, h, z, "coarse_dirt" if z in (0, 16) else "dirt")
                b.set(x, h + 1, z, "grass_block", snowy=False) if h < 3 else b.set(x, h, z, "grass_block", snowy=False)
    for z in range(2, 15):
        for x, h in ((0, 2), (22, 2)):
            b.fill(x, 1, z, x, h, z, "dirt")
            b.set(x, h + 1, z, "grass_block", snowy=False)
    # filling benches with brass shell cases (lightning rods) standing in rows
    for z in (5, 8):
        for x in range(x0 + 2, x1 - 1):
            if x in (10, 11, 12):
                continue
            slab(b, x, 1, z, "smooth_stone", top=True)
            if x % 2:
                b.set(x, 2, z, "lightning_rod", facing="up", powered=False, waterlogged=False)
    for x in range(x0 + 1, x1, 3):
        b.set(x, 1, z1 - 1, "barrel", facing="up", open=False)
    for x in (x0 + 4, x1 - 4):
        hang_lantern(b, x, 4, 7)
    wall_banner(b, x0 + 1, 4, z1 + 1, "red", "south")
    wall_banner(b, x1 - 1, 4, z1 + 1, "red", "south")
    return b


def explosives_works():
    """Explosives/chemical works: two separated concrete bunkers, storage tanks with pipes, a warning sign."""
    b = B(21, 12, 17)
    b.fill(0, 0, 0, 20, 0, 16, "gravel")
    # bunkers with earth-covered roofs
    for bx in (1, 12):
        x0, x1, z0, z1 = bx, bx + 7, 1, 7
        b.fill(x0, 0, z0, x1, 0, z1, "gray_concrete")
        b.walls(x0, 1, z0, x1, 3, z1, "gray_concrete")
        b.air(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
        b.room(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
        b.fill(x0, 4, z0, x1, 4, z1, "gray_concrete")
        b.fill(x0 + 1, 5, z0 + 1, x1 - 1, 5, z1 - 1, "grass_block", snowy=False)
        door(b, x0 + 3, 1, z1, facing="south", wood="iron")
        b.set(x0 + 1, 1, z0 + 1, "barrel", facing="up", open=False)
        b.set(x0 + 2, 1, z0 + 1, "barrel", facing="up", open=False)
        b.set(x0 + 5, 1, z0 + 1, "cauldron")
        b.set(x0 + 6, 1, z0 + 1, "brewing_stand")
        hang_lantern(b, x0 + 4, 3, z0 + 3)
        wall_banner(b, x0 + 5, 3, z1 + 1, "red", "south")
    # storage tanks (round-ish) on legs, joined by a pipe
    for tx in (4, 13):
        for y in range(2, 6):
            for (dx, dz) in ((-1, 0), (1, 0), (0, -1), (0, 1), (0, 0)):
                b.set(tx + dx, y, 12 + dz, "white_concrete" if y < 5 else "light_gray_concrete")
            for (dx, dz) in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
                b.set(tx + dx, y, 12 + dz, "light_gray_concrete" if 2 < y < 5 else "white_concrete")
        for (dx, dz) in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
            b.set(tx + dx, 1, 12 + dz, "iron_bars")
        b.set(tx, 6, 12, "iron_trapdoor", facing="north", half="bottom", open=False, powered=False, waterlogged=False)
    for x in range(6, 12):
        b.set(x, 4, 12, "iron_bars")
    lamp_post(b, 10, 1, 9)
    return b


def vehicle_plant():
    """Truck and vehicle plant: a long assembly hall with skylights, trucks on the line."""
    b = B(27, 18, 17)
    b.fill(0, 0, 0, 26, 0, 16, "polished_andesite")
    x0, x1, z0, z1 = 1, 25, 1, 15
    hall(b, x0, x1, z0, z1, 7, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="stone_brick",
         pier_step=6, window_y=(3, 4, 5))
    gate(b, 10, 16, z1, 5, lintel="iron_block")
    # assembly line: two trucks
    for (xa, colour) in ((4, "green_terracotta"), (15, "brown_terracotta")):
        for x in (xa, xa + 2, xa + 5):
            b.set(x, 1, 5, "black_concrete"), b.set(x, 1, 9, "black_concrete")
        b.fill(xa, 2, 5, xa + 6, 2, 9, "gray_concrete")
        b.fill(xa, 3, 6, xa + 1, 4, 8, colour)                                    # cab
        b.fill(xa + 2, 3, 5, xa + 6, 3, 5, "spruce_fence")                        # cargo bed sides
        b.fill(xa + 2, 3, 9, xa + 6, 3, 9, "spruce_fence")
        b.fill(xa + 6, 3, 6, xa + 6, 3, 8, "spruce_fence")
    for x in range(3, 24, 4):
        b.set(x, 1, 13, "smithing_table"), b.set(x + 1, 1, 13, "barrel", facing="up", open=False)
    for x in (7, 19):
        hang_lantern(b, x, 6, 8)
    return b


def aircraft_factory():
    """Aircraft factory: a hangar with a rounded roof, a big door, a fighter on the assembly floor."""
    W, D = 25, 19
    b = B(W, 15, D)
    b.fill(0, 0, 0, W - 1, 0, D - 1, "smooth_stone")
    x0, x1, z0, z1 = 1, W - 2, 1, D - 3
    b.fill(x0, 0, z0, x1, 0, z1, "polished_andesite")
    # rounded roof: a barrel vault along Z made of stacked rings
    profile = [(0, 6), (1, 8), (2, 9), (3, 10), (5, 11), (8, 12)]   # (inset from the side, height)
    width = x1 - x0
    heights = {}
    for x in range(x0, x1 + 1):
        d = min(x - x0, x1 - x)
        h = 6
        for inset, hh in profile:
            if d >= inset:
                h = hh
        heights[x] = h
    for x in range(x0, x1 + 1):
        h = heights[x]
        for z in range(z0, z1 + 1):
            b.set(x, h, z, "light_gray_concrete" if (x + z) % 7 else "gray_concrete")
        for z in (z0, z1):
            b.fill(x, 1, z, x, h, z, "light_gray_concrete")
        # fill the steps between neighbouring heights so the vault is closed
        for nx in (x - 1, x + 1):
            if x0 <= nx <= x1 and heights[nx] > h:
                for z in range(z0, z1 + 1):
                    b.fill(x, h, z, x, heights[nx] - 1, z, "light_gray_concrete")
    for z in range(z0, z1 + 1):
        b.fill(x0, 1, z, x0, heights[x0], z, "light_gray_concrete")
        b.fill(x1, 1, z, x1, heights[x1], z, "light_gray_concrete")
    for x in range(x0 + 1, x1):
        b.air(x, 1, z0 + 1, x, heights[x] - 1, z1 - 1)
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, 5, z1 - 1)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 6)
    for z in range(z0 + 2, z1 - 1, 3):
        for y in (2, 3):
            b.set(x0, y, z, "glass_pane"), b.set(x1, y, z, "glass_pane")
    # hangar door: big opening with a lintel
    gate(b, x0 + 4, x1 - 4, z1, 6, lintel="gray_concrete")
    b.fill(x0 + 3, 1, z1, x0 + 3, 7, z1, "gray_concrete")      # door posts
    b.fill(x1 - 3, 1, z1, x1 - 3, 7, z1, "gray_concrete")
    # a fighter: fuselage along Z, wings along X, tail, propeller
    cx = (x0 + x1) // 2
    b.fill(cx, 2, 4, cx, 2, 12, "light_gray_concrete")
    b.fill(cx - 5, 2, 9, cx + 5, 2, 10, "light_gray_concrete")
    b.fill(cx - 2, 2, 4, cx + 2, 2, 4, "light_gray_concrete")
    b.set(cx, 3, 4, "light_gray_concrete")
    b.set(cx, 3, 10, "glass")
    b.set(cx, 2, 13, "iron_trapdoor", facing="north", half="bottom", open=True, powered=False, waterlogged=False)
    for x in (cx - 3, cx + 3):
        b.set(x, 1, 10, "black_concrete")
    b.set(cx, 1, 5, "black_concrete")
    for x in range(x0 + 2, x1 - 1, 5):
        b.set(x, 1, z0 + 1, "barrel", facing="up", open=False), b.set(x + 1, 1, z0 + 1, "smithing_table")
    for x in (x0 + 5, x1 - 5):
        hang_lantern(b, x, 8, (z0 + z1) // 2)
    b.fill(0, 0, D - 2, W - 1, 0, D - 1, "smooth_stone")
    return b


def artillery_works():
    """Artillery works: a tall gun shop, a barrel on the boring lathe, a gantry crane, a smokestack."""
    b = B(19, 17, 16)
    b.fill(0, 0, 0, 18, 0, 15, "polished_andesite")
    x0, x1, z0, z1 = 1, 17, 1, 13
    hall(b, x0, x1, z0, z1, 7, wall="bricks", pier="stone_bricks", roof="gable", roof_mat="deepslate_tile",
         gable="bricks", pier_step=4, window_y=(2, 3, 5, 6))
    gate(b, 7, 11, z1, 5, lintel="iron_block")
    # boring lathe: bed, headstock, a long barrel being bored, the tool post
    b.fill(4, 1, 5, 14, 1, 5, "smooth_stone")
    b.set(4, 2, 5, "blast_furnace", facing="east", lit=True)
    for x in range(5, 13):
        b.set(x, 2, 5, "polished_basalt", axis="x")
    b.set(13, 2, 5, "grindstone", face="floor", facing="west")
    # gantry crane: two rails along the hall, a bridge, a chain with a hook
    b.fill(x0 + 1, 6, 3, x1 - 1, 6, 3, "iron_block")
    b.fill(x0 + 1, 6, 11, x1 - 1, 6, 11, "iron_block")
    b.fill(9, 6, 4, 9, 6, 10, "iron_block")
    for y in (4, 5):
        b.set(9, y, 8, "chain", axis="y")
    # gun parts and finished barrels on racks, shell crates by the gate
    for x in (3, 5):
        b.set(x, 1, 10, "anvil", facing="north")
    for z in (8, 9, 10):
        b.set(15, 1, z, "polished_basalt", axis="z")
    for x in (3, 15):
        b.set(x, 1, 12, "barrel", facing="up", open=False)
    for x in (6, 12):
        hang_lantern(b, x, 4, 8)
    stack(b, 15, 2, 1, 15)
    return b


def clothing_factory():
    """Clothing factory: a long brick mill with rows of windows, looms and cutting tables, bales of wool."""
    b = B(17, 13, 12)
    b.fill(0, 0, 0, 16, 0, 11, "stone_bricks")
    x0, x1, z0, z1 = 1, 15, 1, 9
    hall(b, x0, x1, z0, z1, 5, wall="bricks", pier="bricks", roof="gable", roof_mat="stone_brick",
         gable="bricks", pier_step=3, window_y=(2, 3, 4))
    gate(b, 7, 9, z1, 3, lintel="stone_bricks")
    for z in (3, 5):
        for x in range(4, 13, 2):
            b.set(x, 1, z, "loom", facing="south")
    for x in (11, 13):
        b.set(x, 1, 7, "crafting_table")
    for (x, y) in ((2, 1), (2, 2), (3, 1)):
        b.set(x, y, 2, "white_wool")
    b.set(2, 1, 3, "brown_wool")
    b.set(14, 1, 2, "cauldron")
    for x in (5, 11):
        hang_lantern(b, x, 4, 5)
    return b

"""Chinese (Qing, 1830s) buildings from period references (Desktop/OCTOCRAFT MAIN/references: Beijing siheyuan,
Huizhou's Hongcun, the Canton waterfront paintings, Qing temples and yamen): a courtyard house, a row of
white-walled Huizhou houses with horse-head gables, a Jiangnan shop street; the yamen, a teahouse, a temple with a
pagoda. Front = south (+Z), as the Chinese house itself faces south.
"""
from structlib import (B, pane, door, stairs, slab, gable_roof, gable_roof_z, hip_roof, hang_lantern, stand_lantern,
                       table, chair, bed, tree, fence_x, ladder)
from kits import KITS, ground_fill
import civic

KIT = KITS["chinese"]
GREY = "tuff_bricks"
WHITE = "white_concrete"
RED = "red_terracotta"
TIMBER = "stripped_dark_oak_log"
TILE = "deepslate_tile"
LATTICE = "spruce_trapdoor"


def col(b, x, z, y0, y1, mat="stripped_crimson_stem"):
    b.fill(x, y0, z, x, y1, z, mat, axis="y")


def upturned_gable(b, x0, x1, z0, z1, y, mat=TILE, gable=GREY):
    """A grey tiled gable roof (ridge along X) with the ridge ends and eave corners kicked up."""
    gable_roof(b, x0, x1, z0, z1, y, mat=mat, gable=gable)
    depth = z1 - z0 + 1
    ridge = y + (depth - 1) // 2
    for x in (x0, x1):
        b.set(x, ridge + 1, (z0 + z1) // 2, "polished_blackstone_wall")
    for x in (x0 - 1, x1 + 1):
        for z in (z0, z1):
            b.set(x, y, z, mat + "_slab", type="top", waterlogged=False)


def lattice_front(b, x0, x1, y0, y1, z, door_x=None, wood="dark_oak"):
    """A timber front of lattice panels (paper behind), with a pair of doors."""
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            b.set(x, y, z, "white_stained_glass_pane" if (x + y) % 2 else "brown_stained_glass_pane",
                  east=True, west=True, north=False, south=False, waterlogged=False)
    if door_x is not None:
        door(b, door_x, y0, z, "south", wood=wood)


def hall(b, x0, z0, w, d, H=4, wall=GREY, front=None, roof=TILE, red=True):
    """A one-storey hall of a courtyard house: brick or plaster walls, red columns and a lattice front, tiled
    gable roof with upturned ends."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "stone_bricks")
    b.walls(x0, 1, z0, x1, H, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    fz = z1 if front in (None, "south") else z0
    for x in range(x0, x1 + 1, 2):
        col(b, x, fz, 1, H, "stripped_crimson_stem" if red else TIMBER)
    lattice_front(b, x0 + 1, x1 - 1, 1, 3, fz)
    dx = (x0 + x1) // 2
    door(b, dx, 1, fz, "south" if fz == z1 else "north", wood="dark_oak")
    upturned_gable(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat=roof, gable=wall)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    return x1, z1


def side_hall(b, x0, z0, w, d, H=3, wall=GREY, facing="east"):
    """An east or west wing of the courtyard: its lattice front faces the court; ridge along Z."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "stone_bricks")
    b.walls(x0, 1, z0, x1, H, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    fx = x1 if facing == "east" else x0
    for z in range(z0, z1 + 1, 2):
        col(b, fx, z, 1, H)
    for z in range(z0 + 1, z1):
        for y in (1, 2):
            if z != (z0 + z1) // 2:
                b.set(fx, y, z, "white_stained_glass_pane", north=True, south=True, east=False, west=False, waterlogged=False)
    door(b, fx, 1, (z0 + z1) // 2, facing, wood="dark_oak")
    gable_roof_z(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, H + 1, mat=TILE, gable=wall)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    bed(b, x0 + 1 if facing == "east" else x1 - 1, 1, z0 + 2, "north", "red")


def housing():
    """A Beijing siheyuan: grey-brick blank outer walls, the gate in the south-east corner with its red doors and
    a spirit screen behind, the north hall facing south across the courtyard, east and west wings, a jujube tree
    and potted plants in the court."""
    b = B(19, 12, 19)
    b.fill(0, 0, 0, 18, 0, 18, "stone_bricks")
    for x in range(1, 18):                                    # outer wall
        for z in (1, 17):
            b.fill(x, 1, z, x, 3, z, GREY)
            slab(b, x, 4, z, "deepslate_tile")
    for z in range(1, 18):
        for x in (1, 17):
            b.fill(x, 1, z, x, 3, z, GREY)
            slab(b, x, 4, z, "deepslate_tile")
    hall(b, 2, 2, 15, 5, H=4)                                 # north hall
    side_hall(b, 2, 8, 4, 6, facing="east")
    side_hall(b, 13, 8, 4, 6, facing="west")
    # the gate: south-east corner, red doors under a little roof
    gx = 14
    b.air(gx, 1, 17, gx + 1, 2, 17)
    door(b, gx, 1, 17, "south", hinge="left", wood="crimson")
    door(b, gx + 1, 1, 17, "south", hinge="right", wood="crimson")
    for x in (gx - 1, gx + 2):
        col(b, x, 17, 1, 3)
    gable_roof(b, gx - 2, gx + 3, 16, 18, 4, mat=TILE, gable=GREY)
    b.fill(gx - 1, 1, 15, gx + 2, 3, 15, GREY)               # spirit screen
    b.fill(7, 0, 8, 11, 0, 15, "smooth_stone")                # the court
    tree(b, 9, 1, 11, "jungle", height=3, radius=2, top=2)
    for (x, z) in ((7, 14), (11, 14)):
        b.set(x, 1, z, "potted_red_tulip")
    for x in (7, 11):
        hang_lantern(b, x, 4, 7)
    table(b, 9, 1, 3, "dark_oak")
    chair(b, 8, 1, 3, "east", "dark_oak")
    chair(b, 10, 1, 3, "west", "dark_oak")
    return b


def huizhou_house(b, x0, z0, w=7, d=9, floors=2):
    """A Huizhou house: tall white plaster walls on a grey stone plinth, small high windows, a carved stone gate
    hood over the door, the stepped horse-head gable walls with black tile caps rising above the roof."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    H = 4 * floors
    b.fill(x0, 0, z0, x1, 0, z1, "stone_bricks")
    b.walls(x0, 1, z0, x1, H, z1, WHITE)
    b.walls(x0, 1, z0, x1, 1, z1, "polished_andesite")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    for k in range(1, floors):
        b.fill(x0 + 1, 4 * k, z0 + 1, x1 - 1, 4 * k, z1 - 1, "spruce_planks")
        b.set(x0 + 1, 4 * k, z0 + 1, "air")
    ladder(b, x0 + 1, 1, H - 1, z0 + 1, "south")
    for k in range(floors):
        b.room(x0 + 1, 4 * k + 1, z0 + 1, x1 - 1, 4 * k + 3, z1 - 1)
    for k in range(1, floors):
        for x in (x0 + 2, x1 - 2):
            b.set(x, 4 * k + 2, z1, "spruce_trapdoor", facing="south", half="bottom", open=False, powered=False,
                  waterlogged=False)
    dx = x0 + w // 2
    door(b, dx, 1, z1, "south", wood="dark_oak")
    for x in (dx - 1, dx, dx + 1):                           # the gate hood
        b.set(x, 3, z1 + 1, "deepslate_tile_slab", type="top", waterlogged=False)
    b.set(dx, 3, z1, "chiseled_stone_bricks")
    # roof ridge along Z, hidden behind the stepped gable walls on east and west
    gable_roof_z(b, x0, x1, z0 - 1, z1 + 1, H + 1, mat=TILE, gable=WHITE)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    top = H + 1 + (w - 1) // 2
    for x in (x0, x1):
        for z in range(z0, z1 + 1):
            step = min(z - z0, z1 - z) // 2
            yt = min(top, H + 1 + step)
            for y in range(H + 1, yt + 1):
                b.set(x, y, z, WHITE)
            b.set(x, yt + 1, z, "deepslate_tile_slab", type="bottom", waterlogged=False)


def housing_huizhou():
    """A lane of Huizhou houses (Hongcun, Xidi)."""
    b = B(24, 20, 13)
    b.fill(0, 0, 0, 23, 0, 12, "stone_bricks")
    huizhou_house(b, 1, 1, w=7, d=9, floors=2)
    huizhou_house(b, 9, 1, w=6, d=9, floors=2)
    huizhou_house(b, 16, 1, w=7, d=9, floors=3)
    for x in range(0, 24):
        b.set(x, 0, 11, "polished_andesite")
    return b


def shop_house(b, x0, z0, w=6, d=8, sign="red"):
    """A Jiangnan / Canton shop-house: open timber shop front with shutters taken down, a pent roof, a lattice
    upper floor with a balcony rail, a vertical signboard, a tiled gable roof."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "spruce_planks")
    b.walls(x0, 1, z0, x1, 7, z1, "dark_oak_planks")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, 7, z1 - 1)
    b.fill(x0 + 1, 4, z0 + 1, x1 - 1, 4, z1 - 1, "spruce_planks")
    b.set(x0 + 1, 4, z0 + 1, "air")
    ladder(b, x0 + 1, 1, 6, z0 + 1, "south")
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    b.room(x0 + 1, 5, z0 + 1, x1 - 1, 7, z1 - 1)
    for x in (x0, x1):
        col(b, x, z1, 1, 7, TIMBER)
    lattice_front(b, x0 + 1, x1 - 1, 1, 2, z1, door_x=x0 + w // 2)
    for x in range(x0, x1 + 1):                               # pent roof over the shop
        b.set(x, 4, z1 + 1, "deepslate_tile_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    lattice_front(b, x0 + 1, x1 - 1, 5, 6, z1)
    b.set(x0 + 1, 3, z1, sign + "_wool")
    b.set(x1 - 1, 3, z1, sign + "_wool")
    upturned_gable(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 8, gable="dark_oak_planks")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 8)
    for x in range(x0 + 1, x1):
        b.set(x, 1, z1 - 2, "barrel", facing="up", open=False) if x % 2 else None


def housing_shophouse():
    """A street of shop-houses (Suzhou, Canton's Thirteen Factories street, Nanjing's Fuzimiao)."""
    b = B(22, 14, 13)
    b.fill(0, 0, 0, 21, 0, 12, "stone_bricks")
    shop_house(b, 1, 1, w=6, sign="red")
    shop_house(b, 8, 1, w=6, sign="yellow")
    shop_house(b, 15, 1, w=6, sign="red")
    return b


def town_hall():
    """A county yamen: the walled compound, the great gate with its drum, the main hall on a stone terrace with red
    columns and a hipped tiled roof, the magistrate's office behind."""
    b = B(23, 14, 23)
    b.fill(0, 0, 0, 22, 0, 22, "stone_bricks")
    for x in range(1, 22):
        for z in (1, 21):
            b.fill(x, 1, z, x, 3, z, RED)
            slab(b, x, 4, z, "deepslate_tile")
    for z in range(1, 22):
        for x in (1, 21):
            b.fill(x, 1, z, x, 3, z, RED)
            slab(b, x, 4, z, "deepslate_tile")
    # the gate (centre of the south wall) under a roof, a drum beside it
    b.air(10, 1, 21, 12, 3, 21)
    b.opening(10, 1, 21, 12, 3, 21)
    for x in (9, 13):
        col(b, x, 21, 1, 4)
    upturned_gable(b, 8, 14, 20, 22, 5, gable=RED)
    b.set(15, 1, 20, "note_block", instrument="basedrum", note=0, powered=False)
    # main hall on a terrace
    b.fill(4, 1, 6, 18, 1, 13, "stone_bricks")
    for x in range(10, 13):
        stairs(b, x, 1, 14, "stone_brick", "north")
    x0, x1, z0, z1 = 5, 17, 7, 12
    b.walls(x0, 2, z0, x1, 6, z1, RED)
    b.air(x0 + 1, 2, z0 + 1, x1 - 1, 6, z1 - 1)
    b.room(x0 + 1, 2, z0 + 1, x1 - 1, 6, z1 - 1)
    for x in range(x0, x1 + 1, 2):
        col(b, x, z1, 2, 6)
    lattice_front(b, x0 + 1, x1 - 1, 2, 4, z1)
    door(b, 11, 2, z1, "south", wood="crimson")
    b.fill(x0 - 1, 7, z0 - 1, x1 + 1, 7, z1 + 1, "dark_oak_planks")
    hip_roof(b, x0 - 2, x1 + 2, z0 - 2, z1 + 2, 7, mat=TILE)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 7)
    b.set(11, 2, z0 + 1, "octocraft:town_registry", facing="south")
    table(b, 9, 2, z0 + 2, "dark_oak")
    b.set(13, 2, z0 + 1, "octocraft:supply_crate")
    for x in (7, 15):                                         # stone lions (on plinths)
        b.set(x, 1, 16, "polished_andesite")
        b.set(x, 2, 16, "chiseled_stone_bricks")
    hang_lantern(b, 8, 6, 10)
    hang_lantern(b, 14, 6, 10)
    return b


def canteen():
    """A teahouse / eating house: two storeys of red-lacquered timber and lattice, an upper balcony on all sides,
    paper lanterns, tables inside."""
    b = B(15, 14, 13)
    b.fill(0, 0, 0, 14, 0, 12, "stone_bricks")
    x0, x1, z0, z1 = 2, 12, 2, 9
    b.fill(x0, 0, z0, x1, 0, z1, "spruce_planks")
    b.walls(x0, 1, z0, x1, 7, z1, "dark_oak_planks")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, 7, z1 - 1)
    b.fill(x0 + 1, 4, z0 + 1, x1 - 1, 4, z1 - 1, "spruce_planks")
    b.set(x0 + 1, 4, z0 + 1, "air")
    ladder(b, x0 + 1, 1, 6, z0 + 1, "south")
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    b.room(x0 + 1, 5, z0 + 1, x1 - 1, 7, z1 - 1)
    for x in range(x0, x1 + 1, 2):
        col(b, x, z1, 1, 7)
    lattice_front(b, x0 + 1, x1 - 1, 1, 2, z1, door_x=7)
    lattice_front(b, x0 + 1, x1 - 1, 5, 6, z1)
    b.fill(x0, 4, z1 + 1, x1, 4, z1 + 2, "spruce_slab", type="top", waterlogged=False)        # balcony
    fence_x(b, x0, x1, 5, z1 + 2, "crimson_fence")
    for x in (x0, x1):
        col(b, x, z1 + 2, 1, 4)
    upturned_gable(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 8, gable="dark_oak_planks")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 8)
    for x in range(x0, x1 + 1):
        b.set(x, 8, z1 + 2, "deepslate_tile_stairs", facing="north", half="bottom", shape="straight", waterlogged=False)
    for x in (x0, x1):
        col(b, x, z1 + 2, 5, 7)
    for x in (4, 7, 10):
        table(b, x, 1, 5, "dark_oak")
        chair(b, x, 1, 6, "south", "dark_oak")
    hang_lantern(b, 4, 3, z1 + 1)
    hang_lantern(b, 10, 3, z1 + 1)
    ground_fill(b, "stone_bricks")
    return b


def church():
    """A Buddhist temple (or a Confucian temple): red walls, a main hall on a terrace under a double-eaved hip
    roof, a seven-storey brick pagoda behind, incense burner in the court."""
    b = B(21, 26, 23)
    b.fill(0, 0, 0, 20, 0, 22, "stone_bricks")
    x0, x1, z0, z1 = 4, 16, 9, 15
    b.fill(x0 - 1, 1, z0 - 1, x1 + 1, 1, z1 + 1, "stone_bricks")
    for x in range(9, 12):
        stairs(b, x, 1, z1 + 2, "stone_brick", "north")
    b.walls(x0, 2, z0, x1, 6, z1, RED)
    b.air(x0 + 1, 2, z0 + 1, x1 - 1, 6, z1 - 1)
    b.room(x0 + 1, 2, z0 + 1, x1 - 1, 6, z1 - 1)
    for x in range(x0, x1 + 1, 2):
        col(b, x, z1, 2, 6)
    lattice_front(b, x0 + 1, x1 - 1, 2, 4, z1)
    door(b, 10, 2, z1, "south", wood="crimson")
    b.fill(x0 - 1, 7, z0 - 1, x1 + 1, 7, z1 + 1, "dark_oak_planks")
    hip_roof(b, x0 - 2, x1 + 2, z0 - 2, z1 + 2, 7, mat=TILE, fill=None)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 7)
    b.set(10, 2, z0 + 1, "gold_block")
    b.set(9, 2, z0 + 1, "candle", candles=3, lit=True, waterlogged=False)
    b.set(11, 2, z0 + 1, "candle", candles=3, lit=True, waterlogged=False)
    b.set(10, 1, 19, "cauldron")                              # incense burner
    # pagoda behind the hall
    px, pz = 10, 4
    for k in range(7):
        y = 1 + k * 3
        r = 3 if k < 2 else 2 if k < 5 else 1
        b.walls(px - r, y, pz - r, px + r, y + 1, pz + r, "bricks" if k % 2 else GREY)
        if r > 1:
            b.air(px - r + 1, y, pz - r + 1, px + r - 1, y + 1, pz + r - 1)
            b.room(px - r + 1, y, pz - r + 1, px + r - 1, y + 1, pz + r - 1)
        for x in range(px - r - 1, px + r + 2):
            for z in range(pz - r - 1, pz + r + 2):
                if x in (px - r - 1, px + r + 1) or z in (pz - r - 1, pz + r + 1):
                    b.set(x, y + 2, z, "deepslate_tile_slab", type="bottom", waterlogged=False)
                else:
                    b.set(x, y + 2, z, "deepslate_tiles")
    b.set(px, 22, pz, "gold_block")
    b.set(px, 23, pz, "lightning_rod", facing="up", powered=False, waterlogged=False)
    b.set(px, 1, pz + 3, "air")
    b.set(px, 2, pz + 3, "air")
    b.opening(px, 1, pz + 3, px, 2, pz + 3)
    return b


def school():
    return civic.school(KIT)

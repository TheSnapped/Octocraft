"""1830s plantations, groves, gardens, farms and camps: one design per crop, from period references
(Desktop/OCTOCRAFT MAIN/references: Barbados sugar windmills and boiling houses, Cuban thatched tobacco barns,
Lowcountry great houses and whitewashed quarters, Bengal indigo vats, terraced rice and tea, Bordeaux chais,
fazenda drying terraces, Kent oast houses).

Front = south (+Z). All are open sites (fields), so the leak check is skipped; the buildings in them are closed.
"""
import random

from structlib import (B, fence_x, lamp_post, door, gable_roof, gable_roof_z, hip_roof, slab, stairs, tree, pane,
                       stand_lantern, hang_lantern)

W, D = 28, 24          # the usual plot


def plot(w=W, d=D, ground="grass_block", h=14):
    b = B(w, h, d)
    b.open_air = True
    b.fill(0, 0, 0, w - 1, 0, d - 1, ground)
    return b


def track(b, x0, x1, z0, z1, mat="dirt_path"):
    b.fill(x0, 0, z0, x1, 0, z1, mat)


def rail_fence(b, x0, x1, z0, z1, post="spruce_fence", gap=None):
    """A fence round a field, with a gap (x) on the south side."""
    fence_x(b, x0, x1, 1, z0, post)
    fence_x(b, x0, x1, 1, z1, post)
    for z in range(z0, z1 + 1):
        b.set(x0, 1, z, post, north=z > z0, south=z < z1, east=False, west=False, waterlogged=False)
        b.set(x1, 1, z, post, north=z > z0, south=z < z1, east=False, west=False, waterlogged=False)
    if gap is not None:
        b.set(gap, 1, z1, "air")
        b.set(gap + 1, 1, z1, "air")


def rows(b, x0, z0, x1, z1, plant, soil="farmland", step=2, ditch=None, **props):
    """Crop rows along X; every `step`-th row is a furrow (or a water ditch)."""
    for z in range(z0, z1 + 1):
        furrow = step > 1 and (z - z0) % step == step - 1
        for x in range(x0, x1 + 1):
            if furrow:
                b.set(x, 0, z, ditch or "coarse_dirt")
                continue
            if soil == "farmland":
                b.set(x, 0, z, "farmland", moisture=7)
            else:
                b.set(x, 0, z, soil)
            if callable(plant):
                plant(b, x, 1, z)
            elif plant:
                b.set(x, 1, z, plant, **props)


def tall(b, x, y, z, name):
    b.set(x, y, z, name, half="lower")
    b.set(x, y + 1, z, name, half="upper")


def cabin(b, x0, z0, w=5, d=5, wall="stripped_oak_log", roof="spruce", floor="spruce_planks", door_side="south",
          wood="spruce", chimney="cobblestone", whitewash=False, axis="x"):
    """A one-room cabin (quarters, keeper's hut, ranch house): log or plank walls, a stick-and-mud chimney."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, floor)
    wl = "white_terracotta" if whitewash else wall
    for y in (1, 2, 3):
        for x in range(x0, x1 + 1):
            b.set(x, y, z0, wl, axis="x") if "log" in wl else b.set(x, y, z0, wl)
            b.set(x, y, z1, wl, axis="x") if "log" in wl else b.set(x, y, z1, wl)
        for z in range(z0 + 1, z1):
            b.set(x0, y, z, wl, axis="z") if "log" in wl else b.set(x0, y, z, wl)
            b.set(x1, y, z, wl, axis="z") if "log" in wl else b.set(x1, y, z, wl)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    if door_side == "south":
        door(b, x0 + w // 2, 1, z1, "south", wood=wood)
        b.set(x0 + 1, 2, z1, "glass_pane", east=True, west=True, north=False, south=False, waterlogged=False)
    else:
        door(b, x0 + w // 2, 1, z0, "north", wood=wood)
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 4, mat=roof, gable=full_of(roof)) if axis == "x" else \
        gable_roof_z(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 4, mat=roof, gable=full_of(roof))
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 4)
    if chimney:
        cx = x0 if axis == "x" else x0 + w // 2
        for y in range(1, 4 + (d + 1) // 2 + 1):
            b.set(cx, y, z0 + d // 2, chimney) if axis == "x" else b.set(cx, y, z0, chimney)
    if d >= 4:
        b.set(x0 + 1, 1, z0 + 2, "white_bed", facing="north", part="foot", occupied=False)
        b.set(x0 + 1, 1, z0 + 1, "white_bed", facing="north", part="head", occupied=False)
    b.set(x1 - 1, 1, z0 + 1, "barrel", facing="up", open=False)


def full_of(mat):
    from structlib import full
    return full(mat)


def great_house(b, x0, z0, w=11, d=7, wall="white_terracotta", roof="deepslate_tile", column="birch_fence",
                portico=True, storeys=2, shutters="dark_oak_trapdoor"):
    """The planter's house: a two-storey Georgian or Greek Revival block with a columned gallery on the front
    (Lowcountry, Virginia, Louisiana, the Caribbean), hipped roof, tall shuttered windows."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    H = 4 * storeys
    b.fill(x0, 0, z0, x1, 0, z1, "polished_andesite")
    b.walls(x0, 1, z0, x1, H, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, H, z1 - 1)
    for s in range(1, storeys):
        b.fill(x0 + 1, 4 * s, z0 + 1, x1 - 1, 4 * s, z1 - 1, "spruce_planks")
        b.room(x0 + 1, 4 * s - 3, z0 + 1, x1 - 1, 4 * s - 1, z1 - 1)
    b.room(x0 + 1, H - 3, z0 + 1, x1 - 1, H, z1 - 1)
    b.set(x0 + 1, 4, z0 + 1, "air")
    from structlib import ladder
    ladder(b, x0 + 1, 1, H - 1, z0 + 1, "south")
    for s in range(storeys):
        y = 4 * s + 1
        for x in range(x0 + 2, x1 - 1, 2):
            if x == x0 + w // 2 and s == 0:
                continue
            for zz, f in ((z1, "south"), (z0, "north")):
                b.set(x, y, zz, "glass_pane", east=True, west=True, north=False, south=False, waterlogged=False)
                b.set(x, y + 1, zz, "glass_pane", east=True, west=True, north=False, south=False, waterlogged=False)
            if shutters:
                for dx in (-1, 1):
                    if x + dx == x0 + w // 2 and s == 0:     # never a shutter across the front door
                        continue
                    if x0 < x + dx < x1 and (x + dx - x0) % 2 == 1:
                        for yy in (y, y + 1):
                            b.set(x + dx, yy, z1 + 1, shutters, facing="south", half="bottom", open=True, powered=False,
                                  waterlogged=False)
    door(b, x0 + w // 2, 1, z1, "south", wood="dark_oak")
    hip_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1 + (3 if portico else 0), H + 1, mat=roof)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, H + 1)
    if portico:
        b.fill(x0, 0, z1 + 1, x1, 0, z1 + 3, "smooth_stone")
        for x in range(x0, x1 + 1, 2):
            b.fill(x, 1, z1 + 3, x, H, z1 + 3, column)
        b.fill(x0, H, z1 + 1, x1, H, z1 + 3, "smooth_quartz_slab", type="top", waterlogged=False)
        if storeys > 1:                                       # the upper gallery floor and its railing
            b.fill(x0, 4, z1 + 1, x1, 4, z1 + 3, "spruce_slab", type="top", waterlogged=False)
            fence_x(b, x0, x1, 5, z1 + 3, "birch_fence")
            for x in range(x0, x1 + 1, 2):
                b.fill(x, 5, z1 + 3, x, H - 1, z1 + 3, column)
        for x in (x0 + w // 2 - 1, x0 + w // 2, x0 + w // 2 + 1):
            stairs(b, x, 0, z1 + 4, "smooth_quartz", "north")
    stand_lantern(b, x0 + 1, 1, z1 + 2)


def windmill_tower(b, cx, cz, r=2, h=8, wall="cobblestone", cap="spruce", sail="white_wool"):
    """A round stone tower mill (Barbados sugar mill): tapering tower, wooden cap and four sails on the south."""
    for y in range(1, h + 1):
        rr = r if y < h - 2 else r - 1 if r > 1 else r
        for x in range(cx - rr, cx + rr + 1):
            for z in range(cz - rr, cz + rr + 1):
                if (x - cx) ** 2 + (z - cz) ** 2 <= rr * rr + 1:
                    edge = (x - cx) ** 2 + (z - cz) ** 2 > (rr - 1) ** 2 + 1
                    b.set(x, y, z, wall if edge else "air")
    b.room(cx - 1, 1, cz - 1, cx + 1, h - 1, cz + 1) if r > 1 else None
    b.fill(cx - 1, h + 1, cz - 1, cx + 1, h + 1, cz + 1, cap + "_planks")
    b.fill(cx, h + 2, cz - 1, cx, h + 2, cz + 1, cap + "_slab", type="bottom", waterlogged=False)
    hub = cz + r + 1
    b.set(cx, h, hub - 1, "stripped_spruce_log", axis="z")
    b.set(cx, h, hub, "stripped_spruce_log", axis="z")
    for k in range(1, 5):                                     # four sails in a cross: a stock and a lattice of cloth
        for (dx, dy, sx, sy) in ((k, 0, 0, 1), (-k, 0, 0, -1), (0, k, -1, 0), (0, -k, 1, 0)):
            x, y = cx + dx, h + dy
            if 1 <= y < b.size[1] and 1 <= y + sy < b.size[1]:
                b.set(x, y, hub, "stripped_spruce_log", axis="x" if dy == 0 else "y")
                if k > 1:
                    b.set(x + sx, y + sy, hub, sail)
    door(b, cx, 1, cz + r, "south", wood="spruce")


def boiling_house(b, x0, z0, w=9, d=6, chimney_h=11):
    """Sugar boiling house: a long low rubble-stone shed with open arches, a row of coppers on a brick bench and a
    tall chimney at the end."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "stone_bricks")
    b.walls(x0, 1, z0, x1, 3, z1, "cobblestone")
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    for x in range(x0 + 2, x1 - 1, 3):
        b.set(x, 2, z1, "iron_bars")
        b.set(x, 2, z0, "iron_bars")
    door(b, x0 + 1, 1, z1, "south", wood="spruce")
    for x in range(x0 + 2, x1 - 1):
        b.set(x, 1, z0 + 2, "bricks")
        b.set(x, 2, z0 + 2, "cauldron") if (x - x0) % 2 == 0 else b.set(x, 2, z0 + 2, "brick_slab", type="bottom",
                                                                         waterlogged=False)
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 4, mat="spruce", gable="cobblestone")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 4)
    for y in range(1, chimney_h + 1):
        b.set(x1 + 1, y, z0 + 2, "bricks")
        b.set(x1 + 2, y, z0 + 2, "bricks")
        b.set(x1 + 1, y, z0 + 3, "bricks")
        b.set(x1 + 2, y, z0 + 3, "bricks")


def quarters(b, x0, z, n=3, step=6, whitewash=True):
    """The quarters of the enslaved (or later, labourers): a line of small whitewashed cabins (tabby, log or brick)
    with stick chimneys, set apart behind the great house as in the Lowcountry and Caribbean plans."""
    for i in range(n):
        cabin(b, x0 + i * step, z, w=4, d=4, whitewash=whitewash, roof="spruce", chimney="mud_bricks")


def drying_floor(b, x0, z0, x1, z1, beans="brown_carpet", floor="smooth_stone"):
    """A terreiro / barbecue: a paved drying floor with beans spread in rows."""
    b.fill(x0, 0, z0, x1, 0, z1, floor)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x + z) % 3:
                b.set(x, 1, z, beans)


def shrub(b, x, y, z, leaves="azalea_leaves"):
    b.set(x, y, z, leaves, persistent=True, distance=1, waterlogged=False)


# ---------------------------------------------------------------- the twelve tropical and colonial crops

def cotton_plantation():
    """Cotton (Mississippi delta, Georgia, Bengal, Egypt): fields of white-bolled bushes in rows, a gin house on
    posts, the great house with its gallery, the quarters behind."""
    b = plot(34, 30)
    great_house(b, 2, 2, w=11, d=7)
    quarters(b, 16, 2, n=3)
    rows(b, 1, 16, 32, 28, lambda b, x, y, z: b.set(x, y, z, "oxeye_daisy" if (x + z) % 3 else "azure_bluet"),
         soil="coarse_dirt", step=2, ditch="rooted_dirt")
    # gin house: a raised barn with the screw press beside it
    gx, gz = 26, 9
    b.fill(gx, 0, gz, gx + 6, 0, gz + 5, "spruce_planks")
    b.walls(gx, 1, gz, gx + 6, 3, gz + 5, "spruce_planks")
    b.air(gx + 1, 1, gz + 1, gx + 5, 3, gz + 4)
    b.room(gx + 1, 1, gz + 1, gx + 5, 3, gz + 4)
    door(b, gx + 3, 1, gz + 5, "south", wood="spruce")
    gable_roof(b, gx - 1, gx + 7, gz - 1, gz + 6, 4, mat="spruce", gable="spruce_planks")
    b.attic(gx + 1, gx + 5, gz + 1, gz + 4, 4)
    for x in range(gx + 1, gx + 5):
        b.set(x, 1, gz + 1, "white_wool")
    b.set(gx + 5, 1, gz + 1, "grindstone", face="floor", facing="north")
    track(b, 13, 15, 10, 15)
    track(b, 0, 33, 14, 15)
    return b


def tobacco_plantation():
    """Tobacco (Vuelta Abajo, Virginia, Sumatra): broad-leaved plants in rows, and the curing barn: in Cuba a tall
    thatched A-frame with the leaf hung in tiers; a farmhouse (bohío / Virginia frame house)."""
    b = plot(30, 26)
    rows(b, 1, 13, 28, 24, lambda b, x, y, z: tall(b, x, y, z, "large_fern") if (x % 2 == 0) else b.set(x, y, z, "fern"),
         soil="farmland", step=3)
    # the casa de tabaco: thatched A-frame, open gable ends with the leaf hung inside
    x0, z0, x1, z1 = 2, 2, 12, 10
    b.fill(x0, 0, z0, x1, 0, z1, "coarse_dirt")
    for i in range(6):
        y = 1 + i
        for x in range(x0, x1 + 1):
            b.set(x, y, z0 + i, "hay_block", axis="x")
            b.set(x, y, z1 - i, "hay_block", axis="x")
    for x in range(x0, x1 + 1):
        b.set(x, 7, z0 + 4, "hay_block", axis="x")
    for x in range(x0 + 1, x1, 2):                            # leaf hung on poles in tiers
        for y in (2, 4):
            for z in range(z0 + y // 2 + 1, z1 - y // 2):
                b.set(x, y, z, "dried_kelp_block") if (z + y) % 2 else None
    b.opening(x0, 1, z0, x0, 7, z1)
    b.opening(x1, 1, z0, x1, 7, z1)
    # the bohío: palm-thatched house of royal-palm boards
    cabin(b, 18, 3, w=7, d=5, wall="stripped_jungle_log", roof="spruce", wood="jungle", chimney=None)
    track(b, 13, 29, 11, 11)
    lamp_post(b, 16, 1, 9, post="jungle_fence")
    return b


def poppy_fields():
    """Opium poppies (Bihar, Benares, Malwa): red and white poppies in small bunded plots, a mud-walled
    thatched house and the drying shed where the cakes of raw opium are laid on shelves."""
    b = plot(28, 24)
    for (x0, z0) in ((1, 10), (10, 10), (19, 10), (1, 17), (10, 17), (19, 17)):
        for x in range(x0, x0 + 8):
            for z in range(z0, z0 + 6):
                edge = x in (x0, x0 + 7) or z in (z0, z0 + 5)
                b.set(x, 0, z, "rooted_dirt" if edge else "farmland", **({} if edge else {"moisture": 7}))
    for x in range(28):
        for z in range(10, 23):
            if b.blocks.get((x, 0, z), (None,))[0] == "minecraft:farmland":
                b.set(x, 0, z, "grass_block")
                b.set(x, 1, z, "poppy" if (x * 7 + z) % 5 else "oxeye_daisy")
    mud_house(b, 2, 1, w=7, d=6)
    # drying shed: open-sided, thatched, shelves of cakes (brown terracotta)
    sx, sz = 14, 2
    b.fill(sx, 0, sz, sx + 9, 0, sz + 5, "packed_mud")
    for x in (sx, sx + 9):
        for z in (sz, sz + 5):
            b.fill(x, 1, z, x, 3, z, "bamboo_fence")
    for x in range(sx + 1, sx + 9):
        for z in (sz + 1, sz + 4):
            b.set(x, 1, z, "bamboo_slab", type="top", waterlogged=False)
            b.set(x, 2, z, "brown_carpet")
    thatch(b, sx - 1, sx + 10, sz - 1, sz + 6, 4)
    track(b, 9, 10, 7, 23)
    return b


def mud_house(b, x0, z0, w=7, d=6, wall="packed_mud", door_wood="spruce"):
    """A mud-walled, thatched village house (Bengal, Bihar, West Africa, Egypt)."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "packed_mud")
    b.walls(x0, 1, z0, x1, 3, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    door(b, x0 + w // 2, 1, z1, "south", wood=door_wood)
    b.set(x0 + 1, 2, z1, "spruce_trapdoor", facing="south", half="bottom", open=True, powered=False, waterlogged=False)
    thatch(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 4)
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 4)
    b.set(x1 - 1, 1, z0 + 1, "decorated_pot", facing="south", waterlogged=False, cracked=False)
    b.set(x0 + 1, 1, z0 + 2, "brown_bed", facing="north", part="foot", occupied=False)
    b.set(x0 + 1, 1, z0 + 1, "brown_bed", facing="north", part="head", occupied=False)


def thatch(b, x0, x1, z0, z1, y):
    """A thatched gable roof (hay), ridge along X, mud-walled gables."""
    depth = z1 - z0 + 1
    for i in range((depth + 1) // 2):
        yy = y + i
        zn, zs = z0 + i, z1 - i
        for x in range(x0, x1 + 1):
            b.set(x, yy, zn, "hay_block", axis="x")
            b.set(x, yy, zs, "hay_block", axis="x")
        for z in range(zn + 1, zs):
            b.set(x0 + 1, yy, z, "packed_mud")
            b.set(x1 - 1, yy, z, "packed_mud")
            for x in range(x0 + 2, x1 - 1):
                b.set(x, yy, z, "air")


def sugar_plantation():
    """Sugar (Barbados, Jamaica, Cuba, Saint-Domingue's successor Haiti, Bahia, Java): cane fields, the stone tower
    windmill that crushed the cane, the boiling house with its chimney, the great house and the quarters."""
    b = plot(34, 30, h=16)
    rows(b, 1, 17, 32, 28, "sugar_cane", soil="grass_block", step=4, ditch="water")
    for x in range(1, 33):
        for z in range(17, 29):
            if b.blocks.get((x, 1, z), (None,))[0] == "minecraft:sugar_cane":
                b.set(x, 2, z, "sugar_cane")
                b.set(x, 0, z, "sand")
    windmill_tower(b, 5, 6, r=2, h=8)
    boiling_house(b, 10, 3, w=10, d=6)
    great_house(b, 22, 2, w=9, d=6, wall="smooth_sandstone", roof="spruce", storeys=1)
    quarters(b, 11, 11, n=3, step=6)
    track(b, 0, 33, 15, 16)
    return b


def coffee_plantation():
    """Coffee (Rio's Paraíba valley, Java, Ceylon, Jamaica's Blue Mountains, Venezuela): rows of shrubs under
    shade trees, the terreiro drying floor with the beans spread out, the fazenda house and its tulha (store)."""
    b = plot(32, 28)
    for z in range(14, 27):
        for x in range(1, 31):
            b.set(x, 0, z, "rooted_dirt" if z % 3 == 2 else "grass_block")
            if z % 3 != 2 and x % 2 == 0:
                shrub(b, x, 1, z, "flowering_azalea_leaves" if (x + z) % 7 == 0 else "azalea_leaves")
    for (x, z) in ((5, 16), (16, 22), (26, 16)):
        tree(b, x, 1, z, "jungle", height=5, radius=2, top=2)
    drying_floor(b, 2, 2, 13, 10)
    great_house(b, 17, 2, w=11, d=6, wall="white_concrete", roof="spruce", storeys=1, shutters="dark_oak_trapdoor")
    track(b, 0, 31, 12, 12)
    return b


def tea_garden():
    """Tea (Fujian's Wuyi hills, Anhui, Assam from the late 1830s, Uji): clipped bushes on stepped terraces up the
    hill, a withering and firing house, a tea-master's house."""
    b = plot(30, 28, h=16)
    # terraces climb toward the north (back): each step one block higher
    for step, z0 in enumerate(range(26, 9, -3)):
        y = step
        for x in range(1, 29):
            for z in range(z0 - 2, z0 + 1):
                for yy in range(0, y + 1):
                    b.set(x, yy, z, "dirt" if yy < y else "grass_block")
                if z == z0 - 1 and x % 2 == 1:
                    shrub(b, x, y + 1, z, "azalea_leaves")
                elif z == z0 and x % 4 == 0:
                    b.set(x, y, z, "mud_bricks")
    # withering house at the top of the terraces
    y0 = 6
    for x in range(3, 14):
        for z in range(1, 9):                                 # (to z 8: the top terrace steps straight up to it)
            for yy in range(0, y0 + 1):
                b.set(x, yy, z, "dirt" if yy < y0 else "packed_mud")
    hx, hz = 4, 2
    b.walls(hx, y0 + 1, hz, hx + 8, y0 + 3, hz + 4, "stripped_dark_oak_log")
    b.fill(hx + 1, y0 + 1, hz, hx + 7, y0 + 3, hz, "white_terracotta")
    b.air(hx + 1, y0 + 1, hz + 1, hx + 7, y0 + 3, hz + 3)
    b.room(hx + 1, y0 + 1, hz + 1, hx + 7, y0 + 3, hz + 3)
    door(b, hx + 4, y0 + 1, hz + 4, "south", wood="dark_oak")
    for x in range(hx + 1, hx + 8):
        b.set(x, y0 + 1, hz + 1, "smoker", facing="south", lit=False) if x % 3 == 0 else b.set(x, y0 + 1, hz + 1, "green_carpet")
    gable_roof(b, hx - 1, hx + 9, hz - 1, hz + 5, y0 + 4, mat="deepslate_tile", gable="white_terracotta")
    b.attic(hx + 1, hx + 7, hz + 1, hz + 3, y0 + 4)
    for x in (hx - 1, hx + 9):
        b.set(x, y0 + 4, hz - 1, "deepslate_tile_slab", type="top", waterlogged=False)
    for z in range(8, 27):                                    # a stepped path up the terraces
        b.set(15, 0, z, "cobblestone")
    return b


def spice_garden():
    """Pepper, cloves and nutmeg (Malabar, the Moluccas, Zanzibar's clove estates from the 1830s, Penang): pepper
    vines trained up poles in rows, nutmeg and clove trees, a drying platform and a raised palm-thatched house."""
    b = plot(28, 24)
    for x in range(2, 26, 3):
        for z in range(12, 22, 3):
            b.fill(x, 1, z, x, 3, z, "jungle_fence")
            for (dx, dz, f) in ((0, -1, "south"), (0, 1, "north"), (-1, 0, "east"), (1, 0, "west")):
                for y in (1, 2, 3):
                    if (y + dx + dz) % 2:
                        b.set(x + dx, y, z + dz, "vine", **{{"south": "north", "north": "south", "east": "west", "west": "east"}[f]: True})
    for (x, z) in ((3, 4), (24, 5)):
        tree(b, x, 1, z, "dark_oak" if x < 10 else "jungle", height=4, radius=2, top=2)
    stilt_house(b, 10, 2, w=8, d=6)
    track(b, 0, 27, 10, 10)
    return b


def stilt_house(b, x0, z0, w=8, d=6, wood="jungle", roof="hay"):
    """A house raised on posts (Malabar, Malaya, the Moluccas): plank or bamboo walls, steep thatched roof."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    for x in (x0, x1):
        for z in (z0, z1):
            b.fill(x, 1, z, x, 2, z, wood + "_log", axis="y")
    b.fill(x0, 3, z0, x1, 3, z1, wood + "_planks")
    b.walls(x0, 4, z0, x1, 6, z1, "bamboo_planks" if wood == "jungle" else wood + "_planks")
    b.air(x0 + 1, 4, z0 + 1, x1 - 1, 6, z1 - 1)
    b.room(x0 + 1, 4, z0 + 1, x1 - 1, 6, z1 - 1)
    door(b, x0 + w // 2, 4, z1, "south", wood=wood)
    from structlib import ladder
    b.set(x0 + w // 2, 3, z1 + 1, wood + "_planks")
    b.fill(x0 + w // 2, 1, z1 + 1, x0 + w // 2, 2, z1 + 1, wood + "_log", axis="y")
    ladder(b, x0 + w // 2, 1, 2, z1 + 2, "south")
    b.set(x0 + w // 2, 0, z1 + 2, "grass_block")
    b.set(x0 + w // 2 - 1, 3, z1 + 1, wood + "_planks")
    for k in range((d + 3) // 2):                           # steep thatch, ridge along X
        yy = 7 + k
        zn, zs = z0 - 1 + k, z1 + 1 - k
        for x in range(x0 - 1, x1 + 2):
            b.set(x, yy, zn, "hay_block", axis="x")
            b.set(x, yy, zs, "hay_block", axis="x")
        for z in range(zn + 1, zs):
            b.set(x0, yy, z, "bamboo_planks")
            b.set(x1, yy, z, "bamboo_planks")
    b.attic(x0 + 1, x1 - 1, z0 + 1, z1 - 1, 7)


def indigo_plantation():
    """Indigo (Bengal and Bihar, Guatemala): fields of the green plant, and the factory's stepped masonry vats: the
    steeping vat above, the beating vat below where the blue settles, the boiling house and the press."""
    b = plot(30, 26)
    rows(b, 1, 14, 28, 24, lambda b, x, y, z: b.set(x, y, z, "fern" if (x + z) % 2 else "short_grass"),
         soil="grass_block", step=3)
    vx, vz = 2, 2
    for i, (y, liquid) in enumerate(((2, "water"), (1, "blue_concrete"), (0, "light_blue_concrete"))):
        x0 = vx + i * 6
        for x in range(x0, x0 + 6):
            for z in range(vz, vz + 6):
                for yy in range(0, y + 1):
                    b.set(x, yy, z, "bricks")
                edge = x in (x0, x0 + 5) or z in (vz, vz + 5)
                if not edge:
                    b.set(x, y, z, liquid) if liquid == "water" else b.set(x, y, z, liquid)
                b.set(x, y + 1, z, "brick_slab", type="bottom", waterlogged=False) if edge else None
    boiling_house(b, 20, 2, w=8, d=6, chimney_h=9)
    track(b, 0, 29, 11, 12)
    return b


def cocoa_plantation():
    """Cocoa (Venezuela's Caracas coast, Trinidad, Guayaquil, Bahia, São Tomé): cacao trees with pods on their
    trunks under tall shade trees, the drying barcaças (sliding roofs on rails), the planter's house."""
    b = plot(30, 26, h=16)
    for x in range(2, 28, 4):
        for z in range(13, 25, 4):
            b.set(x, 1, z, "jungle_log", axis="y")
            b.set(x, 2, z, "jungle_log", axis="y")
            for (dx, dz, f) in ((1, 0, "west"), (-1, 0, "east"), (0, 1, "north")):
                b.set(x + dx, 1 + (dz != 0), z + dz, "cocoa", age=2, facing=f)
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    shrub(b, x + dx, 3, z + dz, "jungle_leaves")
    for (x, z) in ((6, 17), (18, 21), (26, 15)):
        tree(b, x, 1, z, "jungle", height=7, radius=2, top=2)
    # barcaça: a raised drying floor with a roof that rolls back on rails
    bx, bz = 2, 3
    b.fill(bx, 1, bz, bx + 10, 1, bz + 4, "spruce_planks")
    for x in range(bx, bx + 11):
        for z in range(bz, bz + 5):
            if (x + z) % 2:
                b.set(x, 2, z, "brown_carpet")
    for x in range(bx + 11, bx + 17):
        b.set(x, 0, bz, "gravel")
        b.set(x, 0, bz + 4, "gravel")
        b.set(x, 1, bz, "rail", shape="east_west", waterlogged=False)
        b.set(x, 1, bz + 4, "rail", shape="east_west", waterlogged=False)
    great_house(b, 18, 2, w=10, d=6, wall="yellow_terracotta", roof="spruce", storeys=1, portico=True)
    track(b, 0, 29, 11, 11)
    return b


def sericulture_farm():
    """Silk (the Yangtze delta, Kyoto and Kanto, Bengal, Lombardy, the Cévennes): rows of pollarded mulberry trees,
    and the rearing house where the worms feed on trays of leaves in racks."""
    b = plot(30, 26)
    for x in range(2, 28, 3):
        for z in range(13, 25, 3):
            b.set(x, 1, z, "oak_log", axis="y")
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    shrub(b, x + dx, 2, z + dz, "oak_leaves")
    hx, hz = 3, 2
    b.fill(hx, 0, hz, hx + 13, 0, hz + 7, "packed_mud")
    b.walls(hx, 1, hz, hx + 13, 4, hz + 7, "white_terracotta")
    for x in range(hx, hx + 14, 3):
        b.fill(x, 1, hz, x, 4, hz, "stripped_dark_oak_log", axis="y")
        b.fill(x, 1, hz + 7, x, 4, hz + 7, "stripped_dark_oak_log", axis="y")
    b.air(hx + 1, 1, hz + 1, hx + 12, 4, hz + 6)
    b.room(hx + 1, 1, hz + 1, hx + 12, 4, hz + 6)
    for x in range(hx + 2, hx + 12, 3):                       # racks of trays
        for y in (1, 2, 3):
            for z in (hz + 1, hz + 6):
                b.set(x, y, z, "bamboo_slab", type="top", waterlogged=False)
    for x in range(hx + 1, hx + 13, 2):
        b.set(x, 2, hz + 7, "spruce_trapdoor", facing="south", half="bottom", open=True, powered=False, waterlogged=False)
    door(b, hx + 7, 1, hz + 7, "south", wood="dark_oak")
    gable_roof(b, hx - 1, hx + 14, hz - 1, hz + 8, 5, mat="deepslate_tile", gable="white_terracotta")
    b.attic(hx + 1, hx + 12, hz + 1, hz + 6, 5)
    mud_house(b, 20, 2, w=7, d=6, wall="white_terracotta")
    track(b, 0, 29, 11, 11)
    return b


def rice_paddies():
    """Rice (the Ganges delta, the Yangtze, Java, the Kanto plain, Lombardy, the Carolina Lowcountry): flooded
    paddies divided by bunds, a raised thatched farmhouse and a threshing floor."""
    b = plot(30, 26)
    for (x0, z0) in ((1, 9), (11, 9), (21, 9), (1, 17), (11, 17), (21, 17)):
        for x in range(x0, x0 + 9):
            for z in range(z0, z0 + 7):
                edge = x in (x0, x0 + 8) or z in (z0, z0 + 6)
                if edge:
                    b.set(x, 0, z, "grass_block")
                else:
                    b.set(x, 0, z, "water")
    for x in range(1, 30):                                    # the rice shoots: seagrass in the water
        for z in range(9, 24):
            if b.blocks.get((x, 0, z), (None,))[0] == "minecraft:water" and (x + z) % 2 == 0:
                b.set(x, 0, z, "seagrass")
    stilt_house(b, 3, 1, w=8, d=5)
    b.fill(15, 0, 2, 22, 0, 6, "packed_mud")                  # threshing floor
    for (x, z) in ((16, 3), (21, 5)):
        b.set(x, 1, z, "hay_block", axis="y")
    track(b, 0, 29, 8, 8)
    return b


def vineyard():
    """Wine (Bordeaux, Burgundy, Champagne, the Douro, Jerez, the Rhine, Tokaj, the Cape): rows of vines on stakes,
    and the chai: a long low stone barrel store under a tiled roof, beside a small château."""
    b = plot(30, 26)
    for z in range(13, 25, 2):
        for x in range(1, 29):
            b.set(x, 0, z, "coarse_dirt")
            b.set(x, 1, z, "oak_fence" if x % 3 == 0 else "air")
            if x % 3:
                shrub(b, x, 1, z, "oak_leaves") if (x + z) % 2 else b.set(x, 1, z, "sweet_berry_bush", age=3)
        for x in range(1, 29):
            if x % 3 == 0:
                b.set(x, 1, z, "oak_fence", east=True, west=True, north=False, south=False, waterlogged=False)
    cx, cz = 2, 2
    b.fill(cx, 0, cz, cx + 13, 0, cz + 6, "smooth_stone")
    b.walls(cx, 1, cz, cx + 13, 3, cz + 6, "smooth_sandstone")
    b.air(cx + 1, 1, cz + 1, cx + 12, 3, cz + 5)
    b.room(cx + 1, 1, cz + 1, cx + 12, 3, cz + 5)
    for x in range(cx + 1, cx + 13):
        b.set(x, 1, cz + 1, "barrel", facing="south", open=False)
        b.set(x, 1, cz + 5, "barrel", facing="north", open=False) if x % 4 else None
    door(b, cx + 6, 1, cz + 6, "south", wood="spruce")
    door(b, cx + 7, 1, cz + 6, "south", hinge="right", wood="spruce")
    gable_roof(b, cx - 1, cx + 14, cz - 1, cz + 7, 4, mat="granite", gable="smooth_sandstone")
    b.attic(cx + 1, cx + 12, cz + 1, cz + 5, 4)
    great_house(b, 18, 1, w=9, d=6, wall="calcite", roof="deepslate_tile", storeys=2, portico=False,
                shutters="spruce_trapdoor")
    track(b, 0, 29, 10, 11)
    return b


def rubber_plantation():
    """Wild rubber (the Amazon, from Pará; Central America): a tapper's camp in the forest: tapped trees with cups,
    the smoking hut where the latex is cured over a palm-nut fire, a thatched shelter, the river landing."""
    b = plot(28, 24, h=16)
    for (x, z) in ((3, 4), (10, 3), (22, 6), (4, 15), (13, 19), (24, 17), (18, 12)):
        tree(b, x, 1, z, "jungle", height=7, radius=2, top=2)
    for x in range(0, 28):
        for z in range(20, 24):
            b.set(x, 0, z, "water" if z > 21 else "mud")
    sx, sz = 9, 9
    b.fill(sx, 0, sz, sx + 5, 0, sz + 4, "packed_mud")
    b.walls(sx, 1, sz, sx + 5, 2, sz + 4, "bamboo_block", axis="y")
    b.air(sx + 1, 1, sz + 1, sx + 4, 2, sz + 3)
    b.room(sx + 1, 1, sz + 1, sx + 4, 2, sz + 3)
    b.set(sx + 2, 1, sz + 2, "campfire", lit=False, signal_fire=False, facing="south", waterlogged=False)
    b.set(sx + 2, 1, sz + 4, "air")
    b.set(sx + 2, 2, sz + 4, "air")
    b.opening(sx + 2, 1, sz + 4, sx + 2, 2, sz + 4)
    thatch(b, sx - 1, sx + 6, sz - 1, sz + 5, 3)
    stilt_house(b, 17, 13, w=7, d=5, wood="jungle")
    return b


# ---------------------------------------------------------------- Old World groves and farms

def olive_grove():
    """Olives (Andalusia, Apulia, the Morea, Tunisia's Sahel): rows of old gnarled trees on dry ground, the stone
    press house (molino) with its edge-runner millstone."""
    b = plot(30, 26)
    b.fill(0, 0, 0, 29, 0, 25, "coarse_dirt")
    for x in range(3, 28, 5):
        for z in range(13, 25, 5):
            b.set(x, 0, z, "grass_block")
            b.set(x, 1, z, "stripped_acacia_log", axis="y")
            b.set(x + 1, 2, z, "stripped_acacia_log", axis="x")
            for dx in (-1, 0, 1, 2):
                for dz in (-1, 0, 1):
                    if abs(dx - 0.5) + abs(dz) < 3:
                        shrub(b, x + dx, 3, z + dz, "azalea_leaves")
            shrub(b, x, 4, z, "azalea_leaves")
    px, pz = 2, 2
    b.fill(px, 0, pz, px + 10, 0, pz + 6, "smooth_stone")
    b.walls(px, 1, pz, px + 10, 3, pz + 6, "white_terracotta")
    b.air(px + 1, 1, pz + 1, px + 9, 3, pz + 5)
    b.room(px + 1, 1, pz + 1, px + 9, 3, pz + 5)
    b.set(px + 3, 1, pz + 3, "grindstone", face="floor", facing="north")
    b.set(px + 7, 1, pz + 2, "barrel", facing="up", open=False)
    b.set(px + 8, 1, pz + 2, "barrel", facing="up", open=False)
    door(b, px + 5, 1, pz + 6, "south", wood="spruce")
    gable_roof(b, px - 1, px + 11, pz - 1, pz + 7, 4, mat="granite", gable="white_terracotta")
    b.attic(px + 1, px + 9, pz + 1, pz + 5, 4)
    track(b, 0, 29, 10, 10)
    return b


def cattle_ranch():
    """Cattle (the Pampas estancias, the Banda Oriental, the llanos, Texas): a long low adobe casco with a
    veranda, an open corral of posts, a saladero (salting shed) with hides stretched on frames."""
    b = plot(32, 28)
    # corral
    rail_fence(b, 2, 18, 12, 26, post="spruce_fence", gap=9)
    b.set(6, 1, 16, "water_cauldron", level=3)
    b.set(13, 1, 21, "hay_block", axis="y")
    # the casco: whitewashed adobe, tiled roof, a veranda on posts
    cx, cz = 2, 2
    b.fill(cx, 0, cz, cx + 13, 0, cz + 5, "packed_mud")
    b.walls(cx, 1, cz, cx + 13, 3, cz + 5, "white_terracotta")
    b.air(cx + 1, 1, cz + 1, cx + 12, 3, cz + 4)
    b.room(cx + 1, 1, cz + 1, cx + 12, 3, cz + 4)
    door(b, cx + 6, 1, cz + 5, "south", wood="spruce")
    for x in (cx + 3, cx + 10):
        b.set(x, 2, cz + 5, "iron_bars")
    gable_roof(b, cx - 1, cx + 14, cz - 1, cz + 9, 4, mat="granite", gable="white_terracotta")
    b.attic(cx + 1, cx + 12, cz + 1, cz + 4, 4)
    for x in range(cx - 1, cx + 15, 3):
        b.fill(x, 1, cz + 8, x, 3, cz + 8, "spruce_fence")
    b.fill(cx - 1, 0, cz + 6, cx + 14, 0, cz + 8, "packed_mud")
    # saladero: open shed with hides on frames
    sx, sz = 21, 4
    for x in (sx, sx + 8):
        for z in (sz, sz + 6):
            b.fill(x, 1, z, x, 3, z, "spruce_fence")
    b.fill(sx, 4, sz, sx + 8, 4, sz + 6, "spruce_slab", type="bottom", waterlogged=False)
    for x in range(sx + 1, sx + 8):
        b.set(x, 1, sz + 3, "barrel", facing="up", open=False) if x % 2 else None
    for z in range(16, 26, 3):                                # hides drying on frames
        for x in (22, 26):
            b.fill(x, 1, z, x, 2, z, "spruce_fence")
            b.set(x + 1, 1, z, "brown_wool")
            b.set(x + 1, 2, z, "brown_wool")
            b.fill(x + 2, 1, z, x + 2, 2, z, "spruce_fence")
    return b


def plain_farm(crop_fn, barn="timber", note=None, w=28, d=24, roof="spruce"):
    """A mixed European or American farmstead with one crop: the field, the barn, haystacks."""
    def build():
        b = plot(w, d)
        crop_fn(b, 1, 1, 17, d - 3)
        rail_fence(b, 0, 18, 0, d - 2, post="spruce_fence", gap=8)
        bx, bz = 20, 2
        b.fill(bx, 0, bz, bx + 6, 0, bz + 10, "cobblestone")
        b.walls(bx, 1, bz, bx + 6, 1, bz + 10, "cobblestone")
        b.walls(bx, 2, bz, bx + 6, 4, bz + 10, {"timber": "spruce_planks", "brick": "bricks", "stone": "cobblestone",
                                               "log": "spruce_log", "white": "white_terracotta", "red": "mangrove_planks"}[barn])
        for (x, z) in ((bx, bz), (bx + 6, bz), (bx, bz + 10), (bx + 6, bz + 10)):
            b.fill(x, 1, z, x, 4, z, "stripped_spruce_log", axis="y")
        b.air(bx + 1, 1, bz + 1, bx + 5, 4, bz + 9)
        b.room(bx + 1, 1, bz + 1, bx + 5, 4, bz + 9)
        gable_roof_z(b, bx - 1, bx + 7, bz - 1, bz + 11, 5, mat=roof, gable="spruce_planks")
        b.attic(bx + 1, bx + 5, bz + 1, bz + 9, 5)
        b.fill(bx + 2, 1, bz + 10, bx + 4, 3, bz + 10, "air")
        b.opening(bx + 2, 1, bz + 10, bx + 4, 3, bz + 10)
        for z in (bz + 2, bz + 4, bz + 6):
            b.set(bx + 1, 1, z, "hay_block", axis="y")
        b.fill(19, 0, bz + 11, w - 1, 0, d - 1, "coarse_dirt")
        track(b, bx + 2, bx + 4, bz + 11, d - 1)
        for (x, z) in ((20, 17), (25, 18)):
            b.fill(x, 1, z, x + 1, 1, z + 1, "hay_block", axis="y")
            b.set(x, 2, z, "hay_block", axis="y")
        return b
    return build


def grain(age=7, crop="wheat", ditch=True):
    def f(b, x0, z0, x1, z1):
        rows(b, x0, z0, x1, z1, crop, soil="farmland", step=9 if ditch else 99, ditch="water", age=age)
    return f


def maize_rows(b, x0, z0, x1, z1):
    rows(b, x0, z0, x1, z1, lambda b, x, y, z: (b.set(x, y, z, "sugar_cane"), b.set(x, y + 1, z, "sugar_cane"))
         if (x % 2 == 0) else None, soil="grass_block", step=2)


def flax_rows(b, x0, z0, x1, z1):
    rows(b, x0, z0, x1, z1, lambda b, x, y, z: b.set(x, y, z, "cornflower" if (x + z) % 3 else "short_grass"),
         soil="grass_block", step=3)


def hemp_rows(b, x0, z0, x1, z1):
    rows(b, x0, z0, x1, z1, lambda b, x, y, z: tall(b, x, y, z, "tall_grass"), soil="grass_block", step=2)


def madder_rows(b, x0, z0, x1, z1):
    rows(b, x0, z0, x1, z1, lambda b, x, y, z: b.set(x, y, z, "fern" if (x + z) % 2 else "red_tulip"),
         soil="grass_block", step=2)


def potato_rows(b, x0, z0, x1, z1):
    rows(b, x0, z0, x1, z1, "potatoes", soil="farmland", step=2, age=7)


def hop_garden():
    """Hops (Kent, Bavaria's Hallertau, Bohemia's Žatec): bines climbing poles and strings in rows, and the oast
    house: a round brick kiln with a white wooden cowl, beside the stowage barn."""
    b = plot(30, 24, h=16)
    for x in range(2, 18, 3):
        for z in range(3, 21, 3):
            b.fill(x, 1, z, x, 5, z, "spruce_fence")
            for y in range(1, 5):
                b.set(x, y, z + 1, "vine", north=True)
    ox, oz = 24, 7
    for y in range(1, 8):                                     # the round kiln
        for x in range(ox - 3, ox + 4):
            for z in range(oz - 3, oz + 4):
                d2 = (x - ox) ** 2 + (z - oz) ** 2
                if d2 <= 9 + 1:
                    b.set(x, y, z, "bricks" if d2 > 4 + 1 else "air")
    b.room(ox - 1, 1, oz - 1, ox + 1, 7, oz + 1)
    for i, r in enumerate((3, 2, 1)):                         # conical roof
        for x in range(ox - r, ox + r + 1):
            for z in range(oz - r, oz + r + 1):
                if (x - ox) ** 2 + (z - oz) ** 2 <= r * r + 1:
                    b.set(x, 8 + i, z, "deepslate_tiles" if i < 2 else "deepslate_tile_slab",
                          **({} if i < 2 else {"type": "bottom", "waterlogged": False}))
    b.set(ox, 11, oz, "white_concrete")                       # the white cowl
    b.set(ox, 12, oz, "white_concrete")
    b.set(ox, 12, oz + 1, "white_concrete")
    b.set(ox, 13, oz, "white_terracotta")
    door(b, ox, 1, oz + 3, "south", wood="spruce")
    # stowage barn
    sx, sz = 20, 14
    b.fill(sx, 0, sz, sx + 8, 0, sz + 6, "cobblestone")
    b.walls(sx, 1, sz, sx + 8, 4, sz + 6, "white_terracotta")
    b.walls(sx, 3, sz, sx + 8, 4, sz + 6, "dark_oak_planks")
    b.air(sx + 1, 1, sz + 1, sx + 7, 4, sz + 5)
    b.room(sx + 1, 1, sz + 1, sx + 7, 4, sz + 5)
    door(b, sx + 4, 1, sz + 6, "south", wood="dark_oak")
    gable_roof(b, sx - 1, sx + 9, sz - 1, sz + 7, 5, mat="deepslate_tile", gable="dark_oak_planks")
    b.attic(sx + 1, sx + 7, sz + 1, sz + 5, 5)
    return b


def hay_meadow():
    """Hay: a mown meadow with cocks and stacks of hay, a hay barn open on one side."""
    b = plot(28, 24)
    for x in range(1, 27):
        for z in range(1, 23):
            if (x * 5 + z * 3) % 7 == 0:
                b.set(x, 1, z, "short_grass")
    for (x, z) in ((3, 4), (8, 4), (13, 4), (3, 10), (8, 10), (13, 10), (5, 16), (11, 16)):
        b.set(x, 1, z, "hay_block", axis="y")
        b.set(x, 2, z, "hay_block", axis="y") if (x + z) % 2 else None
    hx, hz = 18, 5
    b.fill(hx, 0, hz, hx + 7, 0, hz + 9, "coarse_dirt")
    for x in (hx, hx + 7):
        for z in (hz, hz + 3, hz + 6, hz + 9):
            b.fill(x, 1, z, x, 4, z, "stripped_spruce_log", axis="y")
    b.walls(hx, 1, hz, hx + 7, 4, hz, "spruce_planks")
    b.fill(hx + 7, 1, hz, hx + 7, 4, hz + 9, "spruce_planks")
    b.fill(hx + 1, 1, hz + 1, hx + 6, 3, hz + 8, "hay_block", axis="y")
    gable_roof_z(b, hx - 1, hx + 8, hz - 1, hz + 10, 5, mat="spruce", gable="spruce_planks")
    b.attic(hx + 1, hx + 6, hz + 1, hz + 8, 5)
    b.opening(hx, 1, hz + 1, hx, 4, hz + 9)
    return b


def sheep_farm():
    """Sheep (the Scottish Borders, Spain's merino transhumance, Saxony, New South Wales): a drystone-walled fold,
    a shearing shed with a wool loft."""
    b = plot(30, 24)
    for x in range(1, 19):
        for z in (1, 21):
            b.set(x, 1, z, "cobblestone_wall")
    for z in range(1, 22):
        for x in (1, 18):
            b.set(x, 1, z, "cobblestone_wall")
    b.set(9, 1, 21, "spruce_fence_gate", facing="south", open=False, in_wall=True, powered=False)
    b.set(5, 1, 6, "water_cauldron", level=3)
    for (x, z) in ((12, 10), (6, 15)):
        b.set(x, 1, z, "hay_block", axis="y")
    sx, sz = 21, 3
    b.fill(sx, 0, sz, sx + 7, 0, sz + 12, "spruce_planks")
    b.walls(sx, 1, sz, sx + 7, 3, sz + 12, "cobblestone")
    b.air(sx + 1, 1, sz + 1, sx + 6, 3, sz + 11)
    b.room(sx + 1, 1, sz + 1, sx + 6, 3, sz + 11)
    for z in range(sz + 2, sz + 11, 2):
        b.set(sx + 6, 1, z, "white_wool")
    door(b, sx + 3, 1, sz + 12, "south", wood="spruce")
    b.set(sx, 1, sz + 6, "spruce_fence_gate", facing="west", open=True, in_wall=False, powered=False)
    b.opening(sx, 1, sz + 6, sx, 2, sz + 6)
    gable_roof_z(b, sx - 1, sx + 8, sz - 1, sz + 13, 4, mat="deepslate_tile", gable="cobblestone")
    b.attic(sx + 1, sx + 6, sz + 1, sz + 11, 4)
    return b


def poultry_farm():
    """Poultry (the 1850s "hen fever" in New England and Britain, the Bresse and Houdan, Dorking): a long
    timber hen house with nest boxes and perches, a fenced run with a dust bath, a duck pond and a straw-roofed
    ark, and a small feed store with the grain barrels and the mill."""
    b = plot(28, 24)
    # the run: oak paling round the hen house and yard
    rx0, rx1, rz0, rz1 = 1, 16, 1, 21
    rail_fence(b, rx0, rx1, rz0, rz1, post="oak_fence")
    b.set(8, 1, rz1, "oak_fence_gate", facing="south", open=False, in_wall=False, powered=False)
    for x in range(rx0 + 1, rx1):
        for z in range(8, rz1):
            if (x * 7 + z * 3) % 5 < 2:
                b.set(x, 0, z, "coarse_dirt")
            elif (x + z * 2) % 7 == 0:
                b.set(x, 0, z, "dirt")
    b.fill(3, 0, 10, 5, 0, 12, "sand")                       # dust bath
    b.set(4, 0, 11, "gravel")
    # the hen house: cobble footing, plank walls, nest boxes (barrels) along the back, perches
    hx0, hx1, hz0, hz1 = 2, 13, 2, 7
    b.fill(hx0, 0, hz0, hx1, 0, hz1, "spruce_planks")
    b.walls(hx0, 1, hz0, hx1, 1, hz1, "cobblestone")
    b.walls(hx0, 2, hz0, hx1, 3, hz1, "spruce_planks")
    for (x, z) in ((hx0, hz0), (hx1, hz0), (hx0, hz1), (hx1, hz1)):
        b.fill(x, 1, z, x, 3, z, "stripped_spruce_log", axis="y")
    b.air(hx0 + 1, 1, hz0 + 1, hx1 - 1, 3, hz1 - 1)
    b.room(hx0 + 1, 1, hz0 + 1, hx1 - 1, 3, hz1 - 1)
    door(b, 7, 1, hz1, "south", wood="spruce")
    for x in (4, 10, 12):
        pane(b, x, 2, hz1)
    for x in (4, 7, 10):
        pane(b, x, 2, hz0)
    pane(b, hx0, 2, 4, axis_x=False), pane(b, hx1, 2, 4, axis_x=False)
    b.set(5, 1, hz1, "spruce_trapdoor", facing="south", half="bottom", open=True, powered=False,
          waterlogged=False)                                  # the pop-hole
    gable_roof(b, hx0 - 1, hx1 + 1, hz0 - 1, hz1 + 1, 4, mat="spruce", gable="spruce_planks")
    b.attic(hx0 + 1, hx1 - 1, hz0 + 1, hz1 - 1, 4)
    for x in range(hx0 + 1, hx1):                             # nest boxes, two tiers
        b.set(x, 1, hz0 + 1, "barrel", facing="south", open=False)
        if x % 2:
            b.set(x, 2, hz0 + 1, "barrel", facing="south", open=False)
    for x in range(hx0 + 2, hx1 - 1):                         # straw on the floor
        if x != 7:
            b.set(x, 1, hz0 + 3, "yellow_carpet") if x % 3 else None
    for x in (9, 10, 11):                                     # perches
        b.set(x, 1, hz0 + 3, "spruce_fence")
        slab(b, x, 2, hz0 + 3, "spruce", top=True)
    b.set(3, 1, hz1 - 1, "hay_block", axis="y")
    b.set(12, 1, hz1 - 1, "composter", level=4)
    hang_lantern(b, 7, 3, 4)
    # in the run: hay bales, composters, a water trough and the feeders
    for (x, z, h) in ((14, 9, 2), (15, 9, 1), (3, 18, 1), (12, 13, 1)):
        b.fill(x, 1, z, x, h, z, "hay_block", axis="y")
    b.set(15, 1, 11, "composter", level=6), b.set(15, 1, 12, "composter", level=3)
    b.set(7, 1, 10, "water_cauldron", level=3)
    for x in (9, 10):
        b.set(x, 1, 10, "hopper", facing="down", enabled=True)
    b.set(2, 1, 20, "oak_leaves", persistent=True, distance=1, waterlogged=False)
    # the duck pond in the run's corner
    for x in range(9, 15):
        for z in range(15, 20):
            if (x - 11.5) ** 2 / 9 + (z - 17) ** 2 / 4 <= 1.1:
                b.set(x, 0, z, "water")
    b.set(11, 1, 17, "lily_pad"), b.set(13, 1, 16, "lily_pad")
    # a straw-roofed ark for the broody hens
    ax, az = 3, 14
    b.fill(ax, 0, az, ax + 3, 0, az + 1, "spruce_planks")
    for x in range(ax, ax + 4):
        stairs(b, x, 1, az, "spruce", "south")
        stairs(b, x, 1, az + 1, "spruce", "north")
    for x in range(ax, ax + 4):
        b.set(x, 2, az, "hay_block", axis="x"), b.set(x, 2, az + 1, "hay_block", axis="x")
    # the feed store: brick-footed plank shed, grain barrels, the feed mill
    fx0, fx1, fz0, fz1 = 19, 25, 2, 8
    b.fill(fx0, 0, fz0, fx1, 0, fz1, "cobblestone")
    b.walls(fx0, 1, fz0, fx1, 1, fz1, "bricks")
    b.walls(fx0, 2, fz0, fx1, 3, fz1, "oak_planks")
    for (x, z) in ((fx0, fz0), (fx1, fz0), (fx0, fz1), (fx1, fz1)):
        b.fill(x, 1, z, x, 3, z, "stripped_oak_log", axis="y")
    b.air(fx0 + 1, 1, fz0 + 1, fx1 - 1, 3, fz1 - 1)
    b.room(fx0 + 1, 1, fz0 + 1, fx1 - 1, 3, fz1 - 1)
    door(b, 22, 1, fz1, "south", wood="oak")
    pane(b, 20, 2, fz1), pane(b, 24, 2, fz1)
    gable_roof(b, fx0 - 1, fx1 + 1, fz0 - 1, fz1 + 1, 4, mat="deepslate_tile", gable="oak_planks")
    b.attic(fx0 + 1, fx1 - 1, fz0 + 1, fz1 - 1, 4)
    for x in range(fx0 + 1, fx1):
        b.set(x, 1, fz0 + 1, "barrel", facing="up", open=False)
    b.set(20, 2, fz0 + 1, "barrel", facing="up", open=False), b.set(22, 2, fz0 + 1, "barrel", facing="up", open=False)
    b.set(fx0 + 1, 1, 5, "hay_block", axis="y"), b.set(fx0 + 1, 1, 6, "hay_block", axis="y")
    b.set(fx0 + 1, 2, 5, "hay_block", axis="y")
    b.set(fx1 - 1, 1, 5, "grindstone", face="floor", facing="west")
    b.set(fx1 - 1, 1, 6, "composter", level=8)
    hang_lantern(b, 22, 3, 5)
    # yard: tracks to the run gate and the store, a woodpile, a tree, a lamp
    track(b, 8, 9, rz1 + 1, 23)
    track(b, 21, 23, fz1 + 1, 23)
    track(b, 10, 20, 22, 23)
    for x in range(24, 27):
        for y in (1, 2):
            b.set(x, y, 12, "spruce_log", axis="x")
    b.set(25, 3, 12, "spruce_log", axis="x")
    tree(b, 25, 1, 17, kind="oak", height=4, radius=2)
    lamp_post(b, 20, 1, 20, post="spruce_fence")
    return b


# ---------------------------------------------------------------- colonial camps and gardens

def logwood_camp():
    """Logwood cutters (Campeche, Belize, the Mosquito Coast): a clearing with stacked logwood billets, the
    cutters' thatched shelters and a canoe landing on the creek."""
    b = plot(28, 24, h=16)
    for (x, z) in ((2, 3), (24, 3), (3, 18), (14, 2)):
        tree(b, x, 1, z, "dark_oak", height=5, radius=2, top=2)
    for i in range(4):                                        # billet stacks
        for y in (1, 2):
            b.fill(8 + i * 4, y, 9, 10 + i * 4, y, 9, "stripped_mangrove_log", axis="x")
    for x in range(0, 28):
        for z in (21, 22, 23):
            b.set(x, 0, z, "water" if z > 21 else "mud")
    b.fill(12, 0, 20, 15, 0, 21, "spruce_planks")
    stilt_house(b, 17, 11, w=7, d=5, wood="mangrove")
    return b


def cinchona_camp():
    """Cascarilleros' camp (Loja, the Peruvian montaña, the Bolivian Yungas): bark stripped from felled cinchona in
    the cloud forest and dried on racks under a thatched roof before the mule train takes it down to the coast."""
    b = plot(28, 24, h=16)
    for z in range(0, 24):
        for x in range(0, 28):
            b.set(x, 0, z, "grass_block" if (x + z) % 5 else "moss_block")
    for (x, z) in ((3, 4), (24, 4), (4, 19), (23, 19), (13, 21)):
        tree(b, x, 1, z, "dark_oak", height=5, radius=2, top=2)
    rx, rz = 8, 5
    for x in (rx, rx + 10):
        for z in (rz, rz + 6):
            b.fill(x, 1, z, x, 3, z, "spruce_fence")
    for x in range(rx + 1, rx + 10):
        for y in (1, 2):
            b.set(x, y, rz + 3, "spruce_slab", type="top", waterlogged=False)
            b.set(x, y + 1, rz + 3, "brown_carpet") if y == 2 else None
    thatch(b, rx - 1, rx + 11, rz - 1, rz + 7, 4)
    for (x, z) in ((10, 15), (12, 15), (14, 15)):             # bark bales ready for the mules
        b.set(x, 1, z, "brown_wool")
    b.set(18, 1, 15, "spruce_fence")
    return b


def gum_gardens():
    """Gum arabic (the Senegal river trade at Bakel and the escales, Kordofan): acacia scrub on sand, the gum
    tapped and gathered, the trading tents and the sacks waiting for the river boats."""
    b = plot(28, 24, ground="sand")
    for (x, z) in ((3, 3), (12, 5), (22, 3), (5, 15), (16, 18), (24, 13)):
        b.set(x, 1, z, "acacia_log", axis="y")
        b.set(x, 2, z, "acacia_log", axis="y")
        for dx in (-2, -1, 0, 1, 2):
            for dz in (-1, 0, 1):
                shrub(b, x + dx, 3, z + dz, "acacia_leaves")
        b.set(x + 1, 1, z, "dead_bush")
    tent(b, 9, 10, w=7, d=5, cloth="white_wool")
    for x in range(18, 22):
        b.set(x, 1, 11, "white_wool") if x % 2 else b.set(x, 1, 11, "brown_wool")
    return b


def tent(b, x0, z0, w=7, d=5, cloth="white_wool", pole="spruce_fence"):
    """A ridge tent of woven cloth (Moorish trading tent, Bedouin tent, army tent), ridge along X."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "coarse_dirt")
    h = (d + 1) // 2
    for i in range(h):
        for x in range(x0, x1 + 1):
            b.set(x, 1 + i, z0 + i, cloth)
            b.set(x, 1 + i, z1 - i, cloth)
    b.fill(x0 + 1, 1, z0 + 1, x1 - 1, h - 1, z1 - 1, "air") if h > 2 else None
    for x in (x0, x1):
        for z in range(z0 + 1, z1):
            for y in range(1, h + 1):
                if b.blocks.get((x, y, z), ("minecraft:air",))[0] == "minecraft:air":
                    b.set(x, y, z, cloth)
    b.set(x0 + w // 2, 1, z1, "air")
    b.opening(x0 + w // 2, 1, z1, x0 + w // 2, 1, z1)


def camphor_grove():
    """Camphor (Taiwan's hill forests, Satsuma and Tosa): great camphor trees, chips steamed in a still of
    stone and clay under a shed, the crystals collected in tubs."""
    b = plot(28, 24, h=16)
    for (x, z) in ((3, 4), (23, 4), (4, 19), (22, 19)):
        tree(b, x, 1, z, "oak", height=6, radius=3, top=2)
    sx, sz = 9, 7
    for x in (sx, sx + 9):
        for z in (sz, sz + 6):
            b.fill(x, 1, z, x, 3, z, "stripped_dark_oak_log", axis="y")
    b.fill(sx + 2, 1, sz + 2, sx + 4, 2, sz + 4, "mud_bricks")
    b.set(sx + 3, 3, sz + 3, "cauldron")
    b.set(sx + 3, 1, sz + 4, "campfire", lit=False, signal_fire=False, facing="south", waterlogged=False)
    b.set(sx + 3, 2, sz + 4, "air")
    b.set(sx + 7, 1, sz + 3, "barrel", facing="up", open=False)
    gable_roof(b, sx - 1, sx + 10, sz - 1, sz + 7, 4, mat="deepslate_tile", gable="stripped_dark_oak_log")
    for (x, z) in ((5, 12), (6, 13), (20, 12)):
        b.fill(x, 1, z, x + 2, 1, z, "stripped_oak_log", axis="x")
    return b


def jute_fields():
    """Jute (eastern Bengal): tall jute in the monsoon fields, the retting tank where the stalks soak under
    weights, the stripped fibre hung to dry on bamboo frames, a mud-walled house."""
    b = plot(30, 26)
    rows(b, 1, 13, 28, 24, lambda b, x, y, z: (b.set(x, y, z, "sugar_cane"), b.set(x, y + 1, z, "sugar_cane")),
         soil="grass_block", step=2)
    for x in range(1, 29):
        for z in range(13, 25):
            if b.blocks.get((x, 1, z), (None,))[0] == "minecraft:sugar_cane":
                b.set(x, 0, z, "mud")
    for x in range(2, 12):                                    # retting tank
        for z in range(3, 9):
            b.set(x, 0, z, "water" if 2 < x < 11 and 3 < z < 8 else "mud")
    for x in range(4, 10, 2):
        b.set(x, 0, 5, "bamboo_block", axis="x")
    for x in (14, 22):                                         # drying frames
        for z in (3, 7):
            b.fill(x, 1, z, x, 3, z, "bamboo_fence")
    for z in range(3, 8):
        b.set(14, 3, z, "bamboo_fence")
        b.set(22, 3, z, "bamboo_fence")
    for x in range(15, 22):
        b.set(x, 3, 5, "bamboo_fence")
    mud_house(b, 23, 1, w=6, d=5)
    track(b, 0, 29, 11, 11)
    return b


def palm_oil_groves():
    """Palm oil (the Niger Delta's Oil Rivers, Lagos, Dahomey): oil palms, the boiling pits and canoes of oil, the
    casks rolled down to the trading hulks; a compound of mud houses."""
    b = plot(30, 26, h=16)
    for (x, z) in ((3, 14), (9, 18), (15, 14), (21, 19), (26, 14), (6, 23), (19, 24)):
        palm(b, x, z)
    for (x, z) in ((4, 4), (9, 4)):                           # boiling pits
        b.set(x, 0, z, "mud_bricks")
        b.set(x, 1, z, "cauldron")
        b.set(x, 0, z + 1, "campfire", lit=False, signal_fire=False, facing="south", waterlogged=False)
    for x in range(13, 17):
        b.set(x, 1, 3, "barrel", facing="east", open=False)
    mud_house(b, 18, 2, w=7, d=6, wall="packed_mud")
    track(b, 0, 29, 11, 11)
    return b


def palm(b, x, z, h=6):
    """An oil or coconut palm: a slightly bent trunk, a crown of fronds."""
    for k in range(h):
        b.set(x + (1 if k > h - 3 else 0), 1 + k, z, "jungle_log", axis="y")
    cx = x + 1
    top = h + 1
    shrub(b, cx, top, z, "jungle_leaves")
    for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1), (2, 0), (-2, 0), (0, 2), (0, -2)):
        shrub(b, cx + dx, top - (1 if abs(dx) + abs(dz) == 2 else 0), z + dz, "jungle_leaves")


def cochineal_farm():
    """Cochineal (Oaxaca's nopalries, Antigua Guatemala): rows of nopal cactus on which the insects are raised and
    brushed off, a small adobe house and the drying floor where they are killed in the sun or in ovens."""
    b = plot(28, 24, ground="sand")
    for x in range(2, 26, 2):
        for z in range(12, 23, 3):
            b.set(x, 0, z, "sand")
            b.set(x, 1, z, "cactus", age=0)
            b.set(x, 2, z, "cactus", age=0) if (x + z) % 3 else None
    adobe(b, 2, 2, w=9, d=6)
    drying_floor(b, 15, 3, 24, 8, beans="red_carpet", floor="packed_mud")
    track(b, 0, 27, 10, 10)
    return b


def adobe(b, x0, z0, w=9, d=6, wall="packed_mud"):
    """A flat-roofed adobe house with projecting vigas (Mexico, the Andes, New Mexico)."""
    x1, z1 = x0 + w - 1, z0 + d - 1
    b.fill(x0, 0, z0, x1, 0, z1, "packed_mud")
    b.walls(x0, 1, z0, x1, 3, z1, wall)
    b.air(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    b.room(x0 + 1, 1, z0 + 1, x1 - 1, 3, z1 - 1)
    b.fill(x0, 4, z0, x1, 4, z1, "mud_bricks")
    for x in range(x0, x1 + 1):
        slab(b, x, 5, z0, "mud_brick")
        slab(b, x, 5, z1, "mud_brick")
    for x in range(x0 + 1, x1, 2):
        b.set(x, 3, z1 + 1, "stripped_spruce_log", axis="z")
    door(b, x0 + w // 2, 1, z1, "south", wood="spruce")
    b.set(x0 + 2, 2, z1, "iron_bars")
    b.set(x1 - 2, 2, z1, "iron_bars")


# ---------------------------------------------------------------- forest and sea

def timber_camp():
    """Ship timber (the Baltic, New Brunswick, the Ottawa, Malabar and Burma teak): felled trunks squared with the
    broad axe, a sawpit, the shanty, and the river where the timber is made up into rafts."""
    b = plot(30, 26, h=16)
    for (x, z) in ((2, 3), (8, 2), (26, 4), (3, 13)):
        tree(b, x, 1, z, "spruce", height=7, radius=2, top=3)
    for i, z in enumerate((8, 10, 12)):                       # squared timber
        b.fill(11, 1, z, 22, 1, z, "stripped_oak_log", axis="x")
        if i < 2:
            b.fill(12, 2, z, 21, 2, z, "stripped_oak_log", axis="x")
    for x in range(0, 30):                                    # the river and a raft
        for z in (21, 22, 23, 24, 25):
            b.set(x, 0, z, "water" if z > 21 else "mud")
    for x in range(8, 22):
        for z in (22, 23, 24):
            b.set(x, 0, z, "water")
    for x in range(8, 22):
        b.set(x, 0, 23, "stripped_spruce_log", axis="x")
    for x in (24, 26):                                        # sawpit trestles
        b.fill(x, 1, 10, x, 2, 10, "spruce_fence")
    b.fill(24, 3, 10, 26, 3, 10, "stripped_spruce_log", axis="x")
    cabin(b, 3, 15, w=6, d=4, wall="spruce_log", roof="spruce", chimney="cobblestone")
    return b


def tar_kiln():
    """Tar (the Carolina pine barrens, Ostrobothnia): a funnel-shaped kiln of split pine heaped and covered in
    earth, burned slowly so the tar runs out of a pipe into barrels; the tar-burner's hut."""
    b = plot(28, 24)
    cx, cz = 9, 9
    for y in range(1, 5):
        r = 6 - y
        for x in range(cx - r, cx + r + 1):
            for z in range(cz - r, cz + r + 1):
                if (x - cx) ** 2 + (z - cz) ** 2 <= r * r + 1:
                    b.set(x, y, z, "coarse_dirt" if y < 4 else "podzol")
    b.set(cx, 5, cz, "campfire", lit=False, signal_fire=False, facing="south", waterlogged=False)
    for z in range(cz + 5, cz + 8):
        b.set(cx, 1, z, "spruce_trapdoor", facing="south", half="bottom", open=False, powered=False, waterlogged=False)
    for x in (cx - 1, cx, cx + 1):
        b.set(x, 1, cz + 8, "barrel", facing="up", open=False)
    for (x, z) in ((18, 4), (20, 4), (22, 4), (18, 6), (20, 6)):
        b.fill(x, 1, z, x, 2, z, "stripped_spruce_log", axis="y")
    cabin(b, 18, 13, w=6, d=5, wall="spruce_log", roof="spruce")
    return b


def guano_diggings():
    """Guano (the Chincha Islands): white-crusted cliffs of seabird guano dug by hand, sacks and a canvas chute
    down to the ship's launches, the diggers' huts of matting."""
    b = plot(30, 26)
    for x in range(30):
        for z in range(26):
            h = max(0, 6 - abs(x - 14) // 3 - max(0, z - 12) // 2)
            for y in range(0, h + 1):
                b.set(x, y, z, "calcite" if y == h else "smooth_sandstone")
            if z > 20:
                b.set(x, 0, z, "water")
    for x in range(10, 19):                                   # the cut face
        for y in range(1, 7):
            b.set(x, y, 12, "air") if y > 1 else None
    for x in range(2, 10):                                    # the huts' yard dug out of the heap, and a track
        for z in range(1, 21):                                # down through it to the landing
            if z <= 8 or x in (5, 6):
                for y in range(1, 8):
                    b.set(x, y, z, "air")
    tent(b, 3, 2, w=6, d=5, cloth="white_wool")
    for x in range(20, 25):
        b.set(x, 1, 16, "white_wool") if x % 2 == 0 else b.set(x, 1, 16, "birch_planks")
    return b


def whaling_station():
    """Shore whaling (Van Diemen's Land, the Bay of Islands, Lahaina's beaches): the try-works (brick furnace with
    two iron pots) on the beach, a whaleboat drawn up, oil casks, the flensing slip and the men's huts."""
    b = plot(30, 26)
    for x in range(30):
        for z in range(26):
            b.set(x, 0, z, "water" if z > 17 else "sand")
    tx, tz = 4, 6
    b.fill(tx, 1, tz, tx + 5, 2, tz + 3, "bricks")
    b.set(tx + 1, 3, tz + 1, "cauldron")
    b.set(tx + 4, 3, tz + 1, "cauldron")
    b.set(tx + 2, 1, tz + 3, "campfire", lit=False, signal_fire=False, facing="south", waterlogged=False)
    for x in (tx - 1, tx + 6):
        for z in (tz - 1, tz + 4):
            b.fill(x, 1, z, x, 4, z, "spruce_fence")
    b.fill(tx - 1, 5, tz - 1, tx + 6, 5, tz + 4, "spruce_slab", type="bottom", waterlogged=False)
    for x in range(13, 19):
        b.set(x, 1, 7, "barrel", facing="east", open=False)
        b.set(x, 2, 7, "barrel", facing="east", open=False) if x % 2 else None
    for x in range(20, 26):
        b.set(x, 1, 15, "oak_slab", type="bottom", waterlogged=False)
    b.set(20, 1, 15, "oak_stairs", facing="east", half="bottom", shape="straight", waterlogged=False)
    b.set(25, 1, 15, "oak_stairs", facing="west", half="bottom", shape="straight", waterlogged=False)
    for x in range(12, 16):
        for z in range(14, 20):
            b.set(x, 0, z, "spruce_planks")
    cabin(b, 21, 2, w=6, d=5, wall="stripped_spruce_log", roof="spruce")
    return b


def fur_trading_post():
    """A fur post (Hudson's Bay Company's York Factory, Fort Vancouver; the American Fur Company's Fort Union): a
    square palisade of pointed logs with a corner bastion, the trade store, the factor's house, the fur press."""
    b = plot(30, 28, h=14)
    x0, z0, x1, z1 = 1, 1, 27, 25
    for x in range(x0, x1 + 1):
        for z in (z0, z1):
            b.fill(x, 1, z, x, 4, z, "stripped_spruce_log", axis="y")
            b.set(x, 5, z, "spruce_fence")
    for z in range(z0, z1 + 1):
        for x in (x0, x1):
            b.fill(x, 1, z, x, 4, z, "stripped_spruce_log", axis="y")
            b.set(x, 5, z, "spruce_fence")
    gx = (x0 + x1) // 2
    b.fill(gx - 1, 1, z1, gx + 1, 4, z1, "air")
    b.fill(gx - 1, 5, z1, gx + 1, 5, z1, "spruce_planks")
    b.opening(gx - 1, 1, z1, gx + 1, 4, z1)
    # bastion: a square two-storey blockhouse on the corner
    bx, bz = x1 - 2, z1 - 2
    b.fill(bx, 1, bz, bx + 3, 0, bz + 3, "spruce_planks")
    b.walls(bx, 1, bz, bx + 3, 7, bz + 3, "spruce_log", axis="y")
    b.air(bx + 1, 1, bz + 1, bx + 2, 7, bz + 2)
    b.room(bx + 1, 1, bz + 1, bx + 2, 7, bz + 2)
    hip_roof(b, bx - 1, bx + 4, bz - 1, bz + 4, 8, mat="spruce")
    b.attic(bx + 1, bx + 2, bz + 1, bz + 2, 8)
    cabin(b, 4, 4, w=8, d=6, wall="stripped_spruce_log", roof="spruce")     # factor's house
    cabin(b, 16, 4, w=8, d=6, wall="spruce_log", roof="spruce", chimney=None)    # trade store
    for x in (6, 8):                                          # fur press
        b.fill(x, 1, 16, x, 3, 16, "stripped_spruce_log", axis="y")
    b.fill(6, 3, 16, 8, 3, 16, "stripped_spruce_log", axis="x")
    b.set(7, 1, 16, "brown_wool")
    b.set(7, 2, 16, "brown_wool")
    b.fill(gx, 1, z1 - 6, gx, 11, z1 - 6, "spruce_fence")    # flagstaff
    b.set(gx + 1, 11, z1 - 6, "red_wool")
    b.set(gx + 1, 10, z1 - 6, "red_wool")
    return b


def ivory_trading_post():
    """An ivory and caravan post (Bagamoyo and Zanzibar's mainland, the Mozambique coast): a coral-rag and lime
    trader's house with a flat roof and carved door, a walled yard, thatched porters' shelters, tusks stacked."""
    b = plot(30, 26)
    for x in range(1, 28):
        for z in (1, 20):
            b.fill(x, 1, z, x, 2, z, "white_terracotta")
    for z in range(1, 21):
        for x in (1, 27):
            b.fill(x, 1, z, x, 2, z, "white_terracotta")
    b.fill(13, 1, 20, 15, 2, 20, "air")
    b.opening(13, 1, 20, 15, 2, 20)
    hx, hz = 3, 3
    b.fill(hx, 0, hz, hx + 10, 0, hz + 6, "smooth_sandstone")
    b.walls(hx, 1, hz, hx + 10, 6, hz + 6, "white_terracotta")
    b.air(hx + 1, 1, hz + 1, hx + 9, 6, hz + 5)
    b.fill(hx + 1, 3, hz + 1, hx + 9, 3, hz + 5, "mangrove_planks")
    b.room(hx + 1, 1, hz + 1, hx + 9, 2, hz + 5)
    b.room(hx + 1, 4, hz + 1, hx + 9, 6, hz + 5)
    b.fill(hx, 7, hz, hx + 10, 7, hz + 6, "smooth_sandstone")
    from structlib import ladder
    b.set(hx + 1, 3, hz + 1, "air")
    ladder(b, hx + 1, 1, 6, hz + 1, "south")
    door(b, hx + 5, 1, hz + 6, "south", wood="dark_oak")
    for x in (hx + 2, hx + 8):
        for y in (1, 4):
            b.set(x, y + 1, hz + 6, "iron_bars")
    for (x, z) in ((18, 10), (21, 10), (18, 14)):
        b.set(x, 1, z, "bone_block", axis="x")
        b.set(x + 1, 1, z, "bone_block", axis="x")
    thatch(b, 17, 25, 3, 7, 3)
    for x in (18, 24):
        for z in (4, 6):
            b.fill(x, 1, z, x, 2, z, "bamboo_fence")
    return b


ALL = {
    "cotton_plantation": cotton_plantation, "tobacco_plantation": tobacco_plantation, "poppy_fields": poppy_fields,
    "sugar_plantation": sugar_plantation, "coffee_plantation": coffee_plantation, "tea_garden": tea_garden,
    "spice_garden": spice_garden, "indigo_plantation": indigo_plantation, "cocoa_plantation": cocoa_plantation,
    "sericulture_farm": sericulture_farm, "rice_paddies": rice_paddies, "vineyard": vineyard,
    "rubber_plantation": rubber_plantation, "olive_grove": olive_grove, "cattle_ranch": cattle_ranch,
    "jute_fields": jute_fields, "palm_oil_groves": palm_oil_groves, "cochineal_farm": cochineal_farm,
    "logwood_camp": logwood_camp, "cinchona_camp": cinchona_camp, "gum_gardens": gum_gardens,
    "camphor_grove": camphor_grove, "timber_camp": timber_camp, "tar_kiln": tar_kiln, "guano_diggings": guano_diggings,
    "whaling_station": whaling_station, "fur_trading_post": fur_trading_post, "ivory_trading_post": ivory_trading_post,
    "wheat_farm": plain_farm(grain()), "oat_farm": plain_farm(grain(5), barn="stone", roof="deepslate_tile"),
    "barley_farm": plain_farm(grain(6), barn="brick", roof="brick"), "rye_farm": plain_farm(grain(7), barn="log", roof="dark_oak"),
    "maize_farm": plain_farm(maize_rows, barn="red"), "potato_farm": plain_farm(potato_rows, barn="stone", roof="deepslate_tile"),
    "flax_farm": plain_farm(flax_rows, barn="white", roof="brick"), "hemp_farm": plain_farm(hemp_rows, barn="log"),
    "madder_farm": plain_farm(madder_rows, barn="white", roof="deepslate_tile"),
    "hop_garden": hop_garden, "hay_meadow": hay_meadow, "sheep_farm": sheep_farm, "poultry_farm": poultry_farm,
}

"""Civic buildings built from a style kit: town hall, canteen, school, clinic, pub, police station, church,
market, park. Every style gets its own version from the same programme; East Asian and Anglo-American
override a few (temple, steepled church) in their own modules."""
from structlib import (B, pane, door, stairs, slab, full, hang_lantern, stand_lantern, ladder, table, chair, bed,
                       wall_banner, stair_ring, pyramid, gable_roof, gable_roof_z, solid_at, lamp_post, tree, bench,
                       clock, hip_roof)
from kits import townhouse, side_window, window, pavement, ground_fill, bays, top_height, shop_front

CIVIC_TOP = {"low_countries": "eaves", "french": "mansard", "central_european": "eaves", "mediterranean": "flat",
             "anglo_american": "flat", "east_asian": "eaves"}
CIVIC_COLOUR = {"low_countries": "brick", "french": "stone", "central_european": "ochre", "mediterranean": "ochre",
                "anglo_american": "brick", "east_asian": "plaster"}
TREE = {"low_countries": "oak", "french": "birch", "central_european": "oak", "mediterranean": "spruce",
        "anglo_american": "oak", "east_asian": "cherry"}


def detached(kit, w, d, floors, colour=None, top=None, ground="door", front=3, back=1, side=1, extra_h=0,
             interior=None, door_centre=True):
    """A free-standing building on a lot: townhouse shell + side windows + centred door.
    Returns (b, x0, x1, zb, zf, H, door_x)."""
    colour = colour or CIVIC_COLOUR[kit.name]
    top = top or CIVIC_TOP[kit.name]
    W, D = w + 2 * side, back + d + front
    h = 4 * floors + top_height(top, w, d) + 2 + extra_h
    b = B(W, h, D)
    x0, zb = side, back
    x1, zf = x0 + w - 1, zb + d - 1
    pavement(b, kit, 0, W - 1, 0, D - 1)
    H, door_x = townhouse(b, kit, x0, w, zb, d, floors, colour, top, ground=ground,
                          door_at=(w // 2) if door_centre else None, interior=interior or "none")
    # side windows (detached buildings show their sides)
    for k in range(floors):
        for z in range(zb + 2, zf - 1, 3):
            for x, out in ((x0, -1), (x1, 1)):
                side_window(b, kit, x, 4 * k + 2, z, out)
    return b, x0, x1, zb, zf, H, door_x


def finish(b, kit):
    ground_fill(b, kit.pave)
    return b


def flagpole(b, x, y, z, height=4, colour="red"):
    for k in range(height):
        b.set(x, y + k, z, "iron_bars")
    b.set(x, y + height, z, colour + "_banner", rotation=0)


# ---------------------------------------------------------------- town hall

def tower(b, kit, cx, z0, y0, size, top_y, cap, colour):
    """A square tower centred on cx from z0 (back) to z0+size-1, walls up to top_y, then a cap."""
    a, c = cx - size // 2, cx + size // 2
    z1 = z0 + size - 1
    wallb = kit.wall(colour)
    b.walls(a, y0, z0, c, top_y, z1, wallb)
    for (x, z) in ((a, z0), (c, z0), (a, z1), (c, z1)):
        b.fill(x, y0, z, x, top_y, z, kit.trim if kit.name != "east_asian" else kit.trim, **({"axis": "y"} if "log" in kit.trim else {}))
    b.air(a + 1, y0, z0 + 1, c - 1, top_y - 1, z1 - 1)
    b.room(a + 1, y0, z0 + 1, c - 1, top_y - 1, z1 - 1)
    for y in range(y0 + 3, top_y, 4):
        b.fill(a + 1, y, z0 + 1, c - 1, y, z1 - 1, full(kit.floor))
        b.set(c - 1, y, z1 - 1, "air")
    ladder(b, c - 1, y0, top_y - 1, z1 - 1, "west")
    b.fill(a + 1, top_y, z0 + 1, c - 1, top_y, z1 - 1, full(kit.floor))
    # belfry openings on all four sides just under the cap, clock below
    for x in range(a + 1, c):
        for z in (z0, z1):
            b.set(x, top_y - 2, z, "iron_bars")
            b.set(x, top_y - 1, z, "iron_bars")
    for z in range(z0 + 1, z1):
        for x in (a, c):
            b.set(x, top_y - 2, z, "iron_bars")
            b.set(x, top_y - 1, z, "iron_bars")
    clock(b, cx, top_y - 5, z1, face=kit.trim if "log" not in kit.trim else "calcite", facing="south")
    y = top_y + 1
    if cap == "spire":
        return pyramid(b, a - 1, c + 1, z0 - 1, z1 + 1, y, kit.roof, tip="lightning_rod")
    if cap == "copper":
        return pyramid(b, a - 1, c + 1, z0 - 1, z1 + 1, y, "oxidized_cut_copper", tip="lightning_rod")
    if cap == "dome":
        stair_ring(b, a - 1, c + 1, z0 - 1, z1 + 1, y, kit.roof)
        stair_ring(b, a, c, z0, z1, y + 1, kit.roof)
        for x in range(a + 1, c):
            for z in range(z0 + 1, z1):
                b.set(x, y + 1, z, full(kit.roof))
        b.set(cx, y + 2, (z0 + z1) // 2, full(kit.roof))
        flagpole(b, cx, y + 3, (z0 + z1) // 2, 3, "blue")
        return y + 7
    if cap == "battlement":
        for x in range(a, c + 1):
            for z in range(z0, z1 + 1):
                if x in (a, c) or z in (z0, z1):
                    if (x + z) % 2 == 0:
                        b.set(x, y, z, kit.trim)
                    else:
                        slab(b, x, y, z, kit.trim_mat)
        flagpole(b, cx, y, (z0 + z1) // 2, 3, "green")
        return y + 4
    if cap == "pagoda":
        stair_ring(b, a - 1, c + 1, z0 - 1, z1 + 1, y, kit.roof)
        stair_ring(b, a, c, z0, z1, y + 1, kit.roof)
        b.fill(a + 1, y + 1, z0 + 1, c - 1, y + 1, z1 - 1, full(kit.roof))
        return y + 2
    return y


TOWER_CAP = {"low_countries": "spire", "french": "dome", "central_european": "copper", "mediterranean": "battlement",
             "anglo_american": "dome", "east_asian": "pagoda"}


def town_hall(kit):
    """Two-storey hall with a front clock tower; the registry desk and a supply crate inside."""
    w, d, floors = 15, 11, 2
    tower_d = 5
    b, x0, x1, zb, zf, H, door_x = detached(kit, w, d, floors, top=CIVIC_TOP[kit.name], front=tower_d + 3,
                                             extra_h=14, colour=CIVIC_COLOUR[kit.name])
    cx = (x0 + x1) // 2
    # tower in front of the hall, joined through the hall's front door
    tz0 = zf + 1
    top_y = H + 10
    tower(b, kit, cx, tz0, 1, 5, top_y, TOWER_CAP[kit.name], CIVIC_COLOUR[kit.name])
    b.fill(cx - 1, 1, zf, cx + 1, 2, zf, "air")              # wide opening hall <-> tower base
    b.set(cx - 1, 3, zf, kit.trim), b.set(cx + 1, 3, zf, kit.trim), b.set(cx, 3, zf, kit.trim)
    door(b, cx, 1, tz0 + 4, facing="south", wood=kit.door_wood)
    b.set(cx, 3, tz0 + 4, kit.glass)
    # steps and flanking lamps
    for x in (cx - 3, cx + 3):
        lamp_post(b, x, 1, tz0 + 5, post=kit.lamp)
    # interior: registry desk, crate, benches, lanterns, stairs to the upper floor via the ladder
    b.set(cx, 1, zb + 2, "octocraft:town_registry", facing="south")
    b.set(x0 + 1, 1, zb + 1, "octocraft:supply_crate")
    b.set(x0 + 2, 1, zb + 1, "barrel", facing="up", open=False)
    b.fill(x0 + 1, 1, zb + 3, x0 + 1, 1, zb + 5, "bookshelf")
    for x in (cx - 2, cx + 2):
        for z in (zb + 5, zb + 7):
            chair(b, x, 1, z, "south", kit.floor)
    b.fill(cx, 1, zb + 3, cx, 1, zf - 1, "red_carpet")
    for x in (cx - 3, cx + 3):
        hang_lantern(b, x, 3, (zb + zf) // 2)
        hang_lantern(b, x, 7, (zb + zf) // 2)
    for x in range(x0 + 2, x1 - 1, 3):
        b.set(x, 5, zb + 1, "bookshelf")
    table(b, cx, 5, (zb + zf) // 2, kit.floor)
    return finish(b, kit)


# ---------------------------------------------------------------- canteen

def canteen(kit):
    """Workers' canteen: big ground-floor windows, a kitchen at the back, long tables, café tables outside."""
    b, x0, x1, zb, zf, H, door_x = detached(kit, 11, 9, 2, ground="shop", colour=None)
    for x in (x0 + 1, x0 + 2, x0 + 3):
        b.set(x, 1, zb + 1, "smoker", facing="south", lit=True)
    b.set(x0 + 4, 1, zb + 1, "barrel", facing="up", open=False)
    b.set(x0 + 5, 1, zb + 1, "cauldron")
    for z in (zb + 3, zb + 5):
        for x in range(x0 + 2, x1 - 1):
            if x == door_x:
                continue
            table(b, x, 1, z, kit.floor)
            chair(b, x, 1, z + 1, "south", kit.floor)
    for x in (x0 + 3, x1 - 3):
        hang_lantern(b, x, 3, zb + 4)
    # café tables on the pavement
    for x in (x0 + 1, x1 - 1):
        table(b, x, 1, zf + 2, kit.floor)
        chair(b, x - 1, 1, zf + 2, "west", kit.floor)
    return finish(b, kit)


# ---------------------------------------------------------------- school

def school(kit):
    b, x0, x1, zb, zf, H, door_x = detached(kit, 15, 10, 2)
    for k in range(2):
        y = 4 * k + 1
        b.set((x0 + x1) // 2, y, zb + 1, "lectern", facing="south", has_book=False, powered=False)
        for z in (zb + 3, zb + 5, zb + 7):
            for x in list(range(x0 + 2, (x0 + x1) // 2 - 1)) + list(range((x0 + x1) // 2 + 2, x1 - 1)):
                if (x, z) == (door_x, zf - 1):
                    continue
                slab(b, x, y, z, kit.floor, top=True)
                chair(b, x, y, z + 1, "south", kit.floor)
        hang_lantern(b, x0 + 4, 4 * k + 3, zb + 4)
        hang_lantern(b, x1 - 4, 4 * k + 3, zb + 4)
    b.fill(x0 + 1, 5, zb + 1, x0 + 3, 5, zb + 1, "bookshelf")
    flagpole(b, x0, 1, zf + 2, 5, "white")
    return finish(b, kit)


# ---------------------------------------------------------------- clinic

def clinic(kit):
    b, x0, x1, zb, zf, H, door_x = detached(kit, 11, 10, 2, colour="white" if "white" in kit.walls else None)
    cx = (x0 + x1) // 2
    # red cross on a white panel above the door
    for x in range(cx - 2, cx + 3):
        for y in range(5, 9):
            if y < H:
                b.set(x, y, zf, "white_concrete")
    for (x, y) in ((cx, 5), (cx, 6), (cx, 7), (cx - 1, 6), (cx + 1, 6)):
        b.set(x, y, zf, "red_concrete")
    for k in range(2):
        y = 4 * k + 1
        for x in range(x0 + 1, x1 - 1, 2):
            if k == 0 and x in (door_x, door_x - 1, door_x + 1):
                continue
            bed(b, x, y, zb + 2, "north", "white")
        b.set(x0 + 1, y, zf - 1, "cauldron")
        b.set(x1 - 2, y, zf - 1, "brewing_stand", has_bottle_0=False, has_bottle_1=False, has_bottle_2=False)
        hang_lantern(b, cx, 4 * k + 3, zb + 5)
    return finish(b, kit)


# ---------------------------------------------------------------- pub

def pub(kit):
    b, x0, x1, zb, zf, H, door_x = detached(kit, 9, 9, 2, ground="shop", door_centre=False)
    # bar counter along the back, barrels behind it, stools in front
    for x in range(x0 + 1, x1 - 1):
        b.set(x, 1, zb + 3, "stripped_spruce_log", axis="x")
        stairs(b, x, 1, zb + 4, kit.floor, "south") if x % 2 else None
        b.set(x, 1, zb + 1, "barrel", facing="south", open=False)
        if x % 2 == 0:
            b.set(x, 2, zb + 1, "barrel", facing="south", open=False)
    for x in (x0 + 2, x1 - 2):
        table(b, x, 1, zf - 2, kit.floor)
    hang_lantern(b, (x0 + x1) // 2, 3, zb + 5)
    for x in (x0 + 2, x1 - 2):
        wall_banner(b, x, 7, zf + 1, kit.sign, "south")
    return finish(b, kit)


# ---------------------------------------------------------------- police station

def police_station(kit):
    b, x0, x1, zb, zf, H, door_x = detached(kit, 11, 10, 2)
    # blue lamps by the door
    for x in (door_x - 2, door_x + 2):
        b.set(x, 1, zf + 1, "stone_brick_wall")
        stand_lantern(b, x, 2, zf + 1, soul=True)
    for x in (door_x - 1, door_x + 1):
        wall_banner(b, x, 7, zf + 1, "blue", "south")
    # cells at the back of the ground floor
    for x in range(x0 + 1, x1):
        b.set(x, 1, zb + 3, "iron_bars")
        b.set(x, 2, zb + 3, "iron_bars")
        b.set(x, 3, zb + 3, "iron_bars")
    for x in (x0 + 3, x0 + 6):
        b.fill(x, 1, zb + 1, x, 3, zb + 2, "stone_bricks")
    b.set(x1 - 2, 1, zb + 1, "air")          # keep the ladder clear
    b.set(x0 + 2, 1, zf - 2, "spruce_planks")
    chair(b, x0 + 2, 1, zf - 3, "north", kit.floor)
    b.fill(x1 - 3, 1, zf - 1, x1 - 1, 1, zf - 1, "bookshelf")
    hang_lantern(b, (x0 + x1) // 2, 3, zb + 6, soul=True)
    hang_lantern(b, (x0 + x1) // 2, 7, zb + 5)
    return finish(b, kit)


# ---------------------------------------------------------------- church

def church(kit, spire=None, colour=None):
    """A nave with a street-facing gable, tall coloured windows, a front tower with a spire, pews and an altar."""
    w, d, Hn = 9, 15, 8
    tower_d = 5
    W, D = w + 4, d + tower_d + 3
    h = Hn + 30
    b = B(W, h, D)
    pavement(b, kit, 0, W - 1, 0, D - 1)
    x0, zb = 2, 1
    x1, zf = x0 + w - 1, zb + d - 1
    colour = colour or CIVIC_COLOUR[kit.name]
    wallb = kit.wall(colour)
    b.walls(x0, 1, zb, x1, Hn, zf, wallb)
    b.walls(x0, 1, zb, x1, 1, zf, kit.base)
    b.air(x0 + 1, 1, zb + 1, x1 - 1, Hn, zf - 1)
    b.room(x0 + 1, 1, zb + 1, x1 - 1, Hn, zf - 1)
    b.attic(x0 + 1, x1 - 1, zb + 1, zf - 1, Hn + 1)
    b.fill(x0 + 1, 0, zb + 1, x1 - 1, 0, zf - 1, "polished_andesite")
    for z in range(zb, zf + 1, 3):
        for x in (x0, x1):
            b.fill(x, 1, z, x, Hn, z, kit.trim, **({"axis": "y"} if "log" in kit.trim else {}))
    glass = ["blue_stained_glass_pane", "red_stained_glass_pane", "yellow_stained_glass_pane"]
    for i, z in enumerate(range(zb + 2, zf - 1, 3)):
        for x in (x0, x1):
            for y in range(3, 7):
                b.set(x, y, z, glass[(i + y) % 3])
            b.set(x, 7, z, kit.trim)
    # roof: ridge along Z (gable faces the street), closed gables front and back
    gable_roof_z(b, x0 - 1, x1 + 1, zb - 1, zf + 1, Hn + 1, mat=kit.roof, gable=wallb)
    # front: rose window
    cx = (x0 + x1) // 2
    b.set(cx, Hn + 2, zb, "yellow_stained_glass_pane")
    # tower in front (joined to the nave by a wide doorway)
    tz0 = zf + 1
    top_y = Hn + 8
    tower(b, kit, cx, tz0, 1, 5, top_y, spire or ("copper" if kit.name == "central_european" else "spire"), colour)
    b.fill(cx - 1, 1, zf, cx + 1, 3, zf, "air")
    door(b, cx, 1, tz0 + 4, facing="south", wood=kit.door_wood)
    b.set(cx, 3, tz0 + 4, kit.glass)
    # interior: pews facing the altar at the back
    for z in range(zb + 5, zf - 1, 2):
        for x in list(range(x0 + 1, cx - 1 + 1)) + list(range(cx + 1, x1)):
            if x == cx:
                continue
            chair(b, x, 1, z, "south", kit.floor)
    b.fill(x0 + 1, 1, zb + 1, x1 - 1, 1, zb + 2, "polished_andesite")
    b.set(cx, 2, zb + 2, "quartz_block")
    b.set(cx - 1, 2, zb + 2, "quartz_slab", type="bottom", waterlogged=False)
    b.set(cx + 1, 2, zb + 2, "quartz_slab", type="bottom", waterlogged=False)
    b.set(cx, 3, zb + 2, "candle", candles=3, lit=True, waterlogged=False)
    b.fill(cx, 1, zb + 3, cx, 1, zf - 1, "red_carpet")
    for z in (zb + 5, zb + 10):
        hang_lantern(b, cx, Hn - 1, z)
    return finish(b, kit)


# ---------------------------------------------------------------- market

def market(kit):
    """A covered market hall on pillars with stalls under it."""
    W, D = 15, 12
    b = B(W, 12, D)
    b.open_air = True
    pavement(b, kit, 0, W - 1, 0, D - 1)
    x0, x1, z0, z1 = 1, W - 2, 1, D - 3
    pillar = kit.trim if "log" not in kit.trim else kit.trim
    for x in range(x0, x1 + 1, 4):
        for z in (z0, z1):
            b.fill(x, 1, z, x, 4, z, pillar, **({"axis": "y"} if "log" in pillar else {}))
    for x in range(x0, x1 + 1):
        for z in (z0, z1):
            b.set(x, 5, z, full(kit.floor))
    for z in range(z0, z1 + 1):
        b.set(x0, 5, z, full(kit.floor))
        b.set(x1, 5, z, full(kit.floor))
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 6, mat=kit.roof, gable=full(kit.floor))
    b.fill(x0 + 1, 5, z0 + 1, x1 - 1, 5, z1 - 1, full(kit.floor))
    goods = ["melon", "pumpkin", "hay_block", "barrel", "composter", "carved_pumpkin"]
    colours = ["red", "white", "yellow", "blue", "green", "orange"]
    for i, x in enumerate(range(x0 + 2, x1 - 1, 3)):
        for z in (z0 + 2, z1 - 2):
            g = goods[(i + z) % len(goods)]
            b.set(x, 1, z, g, **({"axis": "y"} if g == "hay_block" else {"facing": "up", "open": False} if g == "barrel"
                                 else {"facing": "south"} if g == "carved_pumpkin" else {}))
            b.set(x + 1, 1, z, "spruce_planks")
            slab(b, x + 1, 2, z, "spruce")
    for x in range(x0 + 2, x1 - 1, 4):
        hang_lantern(b, x, 4, (z0 + z1) // 2)
    for x in range(x0, x1 + 1):
        wall_banner(b, x, 5, z1 + 1, colours[x % 2 * 2], "south")
    return finish(b, kit)


# ---------------------------------------------------------------- park

def park(kit):
    W, D = 15, 15
    b = B(W, 10, D)
    b.open_air = True
    b.fill(0, 0, 0, W - 1, 0, D - 1, "grass_block", snowy=False)
    c = W // 2
    path = "gravel" if kit.name != "east_asian" else "smooth_stone"
    b.fill(c - 1, 0, 0, c + 1, 0, D - 1, path)
    b.fill(0, 0, c - 1, W - 1, 0, c + 1, path)
    # fountain (or a stone lantern and pond for East Asian)
    b.fill(c - 2, 0, c - 2, c + 2, 0, c + 2, "stone_bricks")
    b.walls(c - 2, 1, c - 2, c + 2, 1, c + 2, "stone_brick_slab", type="bottom", waterlogged=False)
    b.fill(c - 1, 1, c - 1, c + 1, 1, c + 1, "water", level=0)
    b.set(c, 1, c, "stone_bricks")
    b.set(c, 2, c, "stone_brick_wall")
    b.set(c, 3, c, "stone_brick_wall")
    stand_lantern(b, c, 4, c)
    kind = TREE[kit.name]
    for (x, z) in ((2, 2), (W - 3, 2), (2, D - 3), (W - 3, D - 3)):
        tree(b, x, 1, z, kind=kind, height=4 if kind != "spruce" else 6, radius=2 if kind != "spruce" else 1, top=2)
    for (x, z) in ((c - 4, c - 3), (c + 4, c + 3)):
        lamp_post(b, x, 1, z, post=kit.lamp)
    bench(b, c - 4, c - 3, 1, c + 3, "south")
    bench(b, c + 3, c + 4, 1, c - 3, "north")
    flowers = ["poppy", "dandelion", "cornflower", "oxeye_daisy", "allium", "red_tulip"]
    for i, (x, z) in enumerate(((4, 1), (5, 1), (W - 5, 1), (W - 6, 1), (4, D - 2), (W - 5, D - 2), (1, 5), (W - 2, 9))):
        b.set(x, 1, z, flowers[i % len(flowers)])
    return finish(b, kit)

"""Civic buildings built from a style kit: town hall, canteen, school, clinic, pub, police station, church,
market, park. Every style gets its own version from the same programme; Japanese and Anglo-American
override a few (temple, steepled church) in their own modules."""
from structlib import (B, pane, door, stairs, slab, full, hang_lantern, stand_lantern, ladder, table, chair, bed,
                       wall_banner, stair_ring, pyramid, gable_roof, gable_roof_z, solid_at, lamp_post, tree, bench,
                       clock, hip_roof)
from kits import townhouse, side_window, window, pavement, ground_fill, bays, top_height, shop_front, dress

CIVIC_TOP = {"dutch": "eaves", "french": "hip", "german": "eaves", "italian": "low",
             "british": "flat", "japanese": "eaves", "russian": "flat", "swedish": "eaves",
             "ottoman": "flat", "south_american": "low", "chinese": "eaves", "indian": "flat",
             "american": "flat", "austrian": "hip", "spanish": "low"}
CIVIC_COLOUR = {"dutch": "brick", "french": "cream", "german": "ochre", "italian": "ochre",
                "british": "brick", "japanese": "plaster", "russian": "cream", "swedish": "cream",
                "ottoman": "white", "south_american": "yellow", "chinese": "grey",
                "indian": "sandstone", "american": "brick", "austrian": "yellow", "spanish": "white"}
CIVIC_FEAT = {
    "dutch": {"hoist": False, "win_tall": 3},
    "french": {"shutters": "birch_trapdoor", "balcony": None},
    "german": {"shutters": "spruce_trapdoor"},
    "italian": {"win": "arched"},
    "russian": {"rustic": "polished_granite", "pilasters": "smooth_quartz"},
    "swedish": {"roof": "waxed_cut_copper"},
    "ottoman": {"win": "arched", "balcony": None},
    "south_american": {"balcony": "wood"},
    "indian": {"win": "arched", "balcony": "mashrabiya", "balcony_mat": "dark_oak"},
    "british": {"win_tall": 3},
    "austrian": {"shutters": None},
    "spanish": {"win": "arched", "grille_ground": False},
}
TREE = {"dutch": "oak", "french": "birch", "german": "oak", "italian": "spruce",
        "british": "oak", "japanese": "cherry", "russian": "birch", "swedish": "spruce",
        "ottoman": "acacia", "south_american": "jungle",
        "chinese": "dark_oak", "indian": "jungle", "american": "oak", "austrian": "oak", "spanish": "acacia"}


def detached(kit, w, d, floors, colour=None, top=None, ground="door", front=3, back=1, side=1, extra_h=0,
             interior=None, door_centre=True, feat=None):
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
    f = dict(CIVIC_FEAT.get(kit.name, {}), **(feat or {}))
    H, door_x = townhouse(b, kit, x0, w, zb, d, floors, colour, top, ground=ground,
                          door_at=(w // 2) if door_centre else None, interior=interior or "none", feat=f)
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
        b.fill(x, y0, z, x, top_y, z, kit.trim if kit.name != "japanese" else kit.trim, **({"axis": "y"} if "log" in kit.trim else {}))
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
    if cap == "onion":                                     # Orthodox onion dome on a drum, with a cross
        mat = "oxidized_cut_copper"
        cz = (z0 + z1) // 2
        # drum, then the bulb swelling wider than the drum and narrowing to a point (round in plan)
        for (r, dy) in ((1, 0), (1, 1), (2, 2), (3, 3), (3, 4), (2, 5), (1, 6), (0, 7), (0, 8)):
            for x in range(cx - r, cx + r + 1):
                for z in range(cz - r, cz + r + 1):
                    if r >= 2 and (x - cx) ** 2 + (z - cz) ** 2 > r * r + 1:
                        continue
                    b.set(x, y + dy, z, mat if dy > 1 else kit.trim)
        b.set(cx, y + 9, cz, "gold_block")
        b.set(cx, y + 10, cz, "lightning_rod")
        return y + 11
    if cap == "star":                                      # Stalinist tower: stepped top, a needle and a red star
        cz = (z0 + z1) // 2
        b.fill(a, y, z0, c, y, z1, kit.trim)
        b.fill(a + 1, y + 1, z0 + 1, c - 1, y + 2, z1 - 1, kit.wall(CIVIC_COLOUR[kit.name]))
        b.fill(a + 1, y + 3, z0 + 1, c - 1, y + 3, z1 - 1, kit.trim)
        for dy in range(4, 9):
            b.set(cx, y + dy, cz, kit.trim if dy < 6 else "andesite_wall")
        sy = y + 10                                       # the star, facing the street
        for (dx, dy) in ((0, 0), (-1, 0), (1, 0), (0, 1), (0, -1)):
            b.set(cx + dx, sy + dy, cz, "red_concrete")
        b.set(cx, y + 9, cz, "red_concrete")
        return sy + 2
    if cap == "minaret":                                   # gallery, a slender lantern shaft and a small dome
        for x in range(a - 1, c + 2):
            for z in range(z0 - 1, z1 + 2):
                if x in (a - 1, c + 1) or z in (z0 - 1, z1 + 1):
                    slab(b, x, y - 1, z, kit.trim_mat, top=True)
        cz = (z0 + z1) // 2
        for dy in range(0, 4):
            for x in range(cx - 1, cx + 2):
                for z in range(cz - 1, cz + 2):
                    if x != cx or z != cz:
                        b.set(x, y + dy, z, kit.trim if dy != 2 else "smooth_quartz")
        b.fill(a, y, z0, c, y, z1, kit.trim)
        b.fill(cx - 1, y + 4, cz - 1, cx + 1, y + 4, cz + 1, "smooth_quartz")
        b.set(cx, y + 5, cz, "smooth_quartz")
        b.set(cx, y + 6, cz, "lightning_rod")
        return y + 7
    if cap == "steeple":                                   # tall, steep spire straight off the tower
        b.fill(a, y - 1, z0, c, y - 1, z1, kit.trim)
        return steep_spire(b, a, c, z0, z1, y, kit.roof)
    if cap == "belfry":                                    # Flemish belfry: parapet, open lantern, slim spire
        cz = (z0 + z1) // 2
        for x in range(a, c + 1):
            for z in range(z0, z1 + 1):
                if x in (a, c) or z in (z0, z1):
                    slab(b, x, y, z, kit.trim_mat)
        for dy in range(0, 4):
            for x in range(cx - 1, cx + 2):
                for z in range(cz - 1, cz + 2):
                    edge = (x == cx) != (z == cz)
                    b.set(x, y + dy, z, "iron_bars" if edge and dy in (1, 2) else kit.trim)
        stair_ring(b, cx - 2, cx + 2, cz - 2, cz + 2, y + 4, kit.roof)
        b.fill(cx - 1, y + 4, cz - 1, cx + 1, y + 4, cz + 1, full(kit.roof))
        return steep_spire(b, cx - 1, cx + 1, cz - 1, cz + 1, y + 5, kit.roof)
    if cap == "tuscan":                                    # corbelled crenellation of an Italian civic tower
        stair_ring(b, a - 1, c + 1, z0 - 1, z1 + 1, y - 1, kit.trim_mat, half="top")
        for x in range(a - 1, c + 2):
            for z in range(z0 - 1, z1 + 2):
                if x in (a - 1, c + 1) or z in (z0 - 1, z1 + 1):
                    b.set(x, y, z, kit.trim)
                    if (x + z) % 2 == 0:
                        b.set(x, y + 1, z, kit.trim)
        b.fill(a, y, z0, c, y, z1, kit.trim)
        flagpole(b, cx, y + 1, (z0 + z1) // 2, 3, "white")
        return y + 5
    if cap == "green":                                     # Moorish: stepped merlons, green-tiled pyramid
        for x in range(a, c + 1):
            for z in range(z0, z1 + 1):
                if x in (a, c) or z in (z0, z1):
                    b.set(x, y, z, kit.trim)
                    if (x + z) % 2 == 0:
                        b.set(x, y + 1, z, kit.trim)
        b.fill(a + 1, y, z0 + 1, c - 1, y, z1 - 1, kit.trim)
        return pyramid(b, a + 1, c - 1, z0 + 1, z1 - 1, y + 1, "prismarine", tip="lightning_rod")
    if cap == "cupola":                                    # small tiled dome with a lantern and cross
        cz = (z0 + z1) // 2
        stair_ring(b, a, c, z0, z1, y, kit.roof)
        b.fill(a + 1, y, z0 + 1, c - 1, y, z1 - 1, full(kit.roof))
        if c - a >= 4:
            stair_ring(b, a + 1, c - 1, z0 + 1, z1 - 1, y + 1, kit.roof)
            b.set(cx, y + 1, cz, full(kit.roof))
            y += 1
        b.set(cx, y + 1, cz, kit.trim)
        b.set(cx, y + 2, cz, "lightning_rod")
        return y + 3
    if cap == "baroque":                                   # Bavarian onion cap in green copper
        b.fill(a, y - 1, z0, c, y - 1, z1, kit.trim)
        return onion(b, cx, (z0 + z1) // 2, y, 2, "oxidized_cut_copper", kit.trim)
    if cap == "campanile":                                 # low tiled pyramid of an Italian bell tower
        return pyramid(b, a - 1, c + 1, z0 - 1, z1 + 1, y, kit.roof, tip="lightning_rod")
    if cap == "pagoda":
        stair_ring(b, a - 1, c + 1, z0 - 1, z1 + 1, y, kit.roof)
        stair_ring(b, a, c, z0, z1, y + 1, kit.roof)
        b.fill(a + 1, y + 1, z0 + 1, c - 1, y + 1, z1 - 1, full(kit.roof))
        return y + 2
    return y


TOWER_CAP = {"dutch": "belfry", "french": "dome", "german": "spire", "italian": "tuscan",
             "british": "dome", "japanese": "pagoda", "russian": "star", "swedish": "copper",
             "ottoman": "green", "south_american": "cupola", "chinese": "pagoda", "indian": "green",
             "american": "dome", "austrian": "baroque", "spanish": "cupola"}

# Town halls from period photographs: a Flemish belfry hall, a French mairie with a clock pediment, a German
# Rathaus (stone arcade, half-timbered upper floor, roof turret), a Soviet hall with a red-star tower, a Stockholm
# brick hall with a copper-crowned corner tower, an Italian palazzo comunale with a crenellated tower, a Moorish
# colonial hall with a green-tiled tower, a Spanish colonial cabildo with an arcade, a balcony and a clock tower.
HALL = {
    "dutch": dict(w=15, floors=2, top="eaves", colour="brick", tower="front", tower_h=16,
                          feat={"win_tall": 3, "hoist": False, "trim": "quartz_block"}),
    "french": dict(w=17, floors=2, top="hip", colour="cream", tower=None, pediment=True, flags=("blue", "white", "red"),
                   feat={"shutters": "birch_trapdoor", "balcony": None, "win_tall": 3, "chimney": "bricks"}),
    "german": dict(w=15, floors=2, top="eaves", colour="white", tower="ridge",
                             feat={"arcade": "stone_bricks", "arcade_mat": "stone_brick", "timber": "stripped_dark_oak_log",
                                   "timber_mat": "dark_oak", "timber_upper": True, "win": "frame", "dormers": False}),
    "russian": dict(w=17, floors=3, top="flat", colour="cream", tower="front", tower_h=14, flags=("red", "red"),
                             feat={"rustic": "polished_granite", "pilasters": "smooth_quartz"}),
    "swedish": dict(w=15, floors=2, top="eaves", colour="brick", tower="corner", tower_h=18,
                   feat={"corner": None, "win": "arched", "roof": "oxidized_cut_copper", "chimney": None, "dormers": False}),
    "italian": dict(w=15, floors=2, top="low", colour="stone", tower="corner", tower_h=16,
                          feat={"arcade": "stone_bricks", "arcade_mat": "stone_brick", "win": "arched", "shutters": None,
                                "trim": "stone_bricks", "trim_mat": "stone_brick"}),
    "ottoman": dict(w=17, floors=2, top="flat", colour="white", tower="corner", tower_h=14,
                          feat={"arcade": "smooth_sandstone", "arcade_mat": "smooth_sandstone", "win": "arched",
                                "balcony": None}),
    # Victorian town hall: brick and stone, a clock tower over the entrance
    "british": dict(w=17, floors=2, top="eaves", colour="brick", tower="front", tower_h=16,
                    feat={"win": "arched", "win_tall": 3, "roof": "deepslate_tile", "dormers": False}),
    # Habsburg Rathaus: yellow baroque front, a pediment with a clock, black-and-yellow flags
    "austrian": dict(w=17, floors=2, top="hip", colour="yellow", tower=None, pediment=True, flags=("black", "yellow"),
                     feat={"shutters": None, "win_tall": 3}),
    # Spanish ayuntamiento: arcaded ground floor on the plaza, iron balcony, a clock tower with a slate spire
    "spanish": dict(w=17, floors=2, top="low", colour="white", tower="front", tower_h=12, flags=("red", "yellow"),
                    feat={"arcade": "smooth_sandstone", "arcade_mat": "smooth_sandstone", "balcony": "iron",
                          "grille_ground": False}),
    "south_american": dict(w=19, floors=2, top="low", colour="white", tower="front", tower_h=10,
                           feat={"arcade": "smooth_quartz", "arcade_mat": "smooth_quartz", "balcony": "wood",
                                 "grille_ground": False}),
}


def pediment(b, kit, cx, H, zf, half=4):
    """A classical pediment on the facade above the cornice, with a clock in it."""
    for i in range(half + 1):
        a, c = cx - half + i, cx + half - i
        if a > c:
            break
        for x in range(a, c + 1):
            b.set(x, H + 1 + i, zf, kit.trim)
        stairs(b, a - 1, H + 1 + i, zf, kit.trim_mat, "east") if i else None
        stairs(b, c + 1, H + 1 + i, zf, kit.trim_mat, "west") if i else None
    clock(b, cx, H + 2, zf, face=kit.trim, facing="south")


def ridge_turret(b, kit, cx, cz, H, colour):
    """A small roof turret (Dachreiter) standing on the ridge, with a slim spire."""
    ry = max([y for y in range(H + 1, b.size[1]) if solid_at(b, cx, y, cz)] or [H])
    for y in range(H + 1, ry + 4):
        for x in range(cx - 1, cx + 2):
            for z in range(cz - 1, cz + 2):
                b.set(x, y, z, kit.trim if (x == cx or z == cz) and y >= ry + 2 else kit.wall(colour))
    for x, z in ((cx - 1, cz), (cx + 1, cz)):
        b.set(x, ry + 2, z, "iron_bars")
    y = ry + 4
    stair_ring(b, cx - 1, cx + 1, cz - 1, cz + 1, y, kit.roof)
    b.set(cx, y, cz, full(kit.roof))
    for k in range(1, 4):
        b.set(cx, y + k, cz, full(kit.roof) if k < 3 else "lightning_rod")


def town_hall(kit):
    """The culture's town hall (see HALL); the registry desk and a supply crate inside."""
    s = HALL[kit.name]
    w, d, floors = s["w"], 11, s["floors"]
    colour = s.get("colour", CIVIC_COLOUR[kit.name])
    tw = s.get("tower")
    tower_d = 5
    front = tower_d + 3 if tw in ("front", "corner") else 4
    b, x0, x1, zb, zf, H, door_x = detached(kit, w, d, floors, top=s["top"], front=front,
                                             extra_h=(s.get("tower_h", 0) + 12) if tw else 6, colour=colour,
                                             feat=s.get("feat"))
    k2 = dress(kit, dict(kit.feat, **s.get("feat", {})))
    cx = (x0 + x1) // 2
    if tw in ("front", "corner"):
        tx = cx if tw == "front" else x0 + 2
        tz0 = zf + 1
        top_y = H + s.get("tower_h", 10) - 4
        tower(b, k2, tx, tz0, 1, 5, top_y, TOWER_CAP[kit.name], colour)
        b.fill(tx - 1, 1, zf, tx + 1, 2, zf, "air")              # wide opening hall <-> tower base
        b.fill(tx - 1, 1, tz0, tx + 1, 2, tz0, "air")            # (through the tower's own back wall too)
        for x in (tx - 1, tx, tx + 1):
            b.set(x, 3, zf, k2.trim)
        door(b, tx, 1, tz0 + 4, facing="south", wood=k2.door_wood)
        b.set(tx, 3, tz0 + 4, k2.glass)
        for x in (tx - 3, tx + 3):
            if 0 <= x < b.size[0]:
                lamp_post(b, x, 1, tz0 + 5, post=k2.lamp)
    elif tw == "ridge":
        ridge_turret(b, k2, cx, (zb + zf) // 2, H, colour)
    if s.get("pediment"):
        pediment(b, k2, cx, H, zf)
    flags = s.get("flags", ())
    if len(flags) == 3:                                   # tricolour over the door
        for i, c in enumerate(flags):
            wall_banner(b, cx - 1 + i, 4, zf + 1, c, "south")
    else:
        for x, c in zip((x0 + 1, x1 - 1), flags):
            wall_banner(b, x, H - 1, zf + 1, c, "south")
    # interior: registry desk, crate, benches, lanterns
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
    """Eating house (chop house, bouillon, Gasthaus): big ground-floor windows, a kitchen at the back, long tables, café tables outside."""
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
    # a dispensary (1830s): the apothecary's sign and a pair of lamps by the door, no red cross (that came in 1863)
    wall_banner(b, cx, 6, zf + 1, "green", "south")
    for x in (cx - 2, cx + 2):
        b.set(x, 1, zf + 1, "stone_brick_wall")
        stand_lantern(b, x, 2, zf + 1)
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
    # oil lamps by the door of the watch house (the blue police lamp only came in the 1860s)
    for x in (door_x - 2, door_x + 2):
        b.set(x, 1, zf + 1, "stone_brick_wall")
        stand_lantern(b, x, 2, zf + 1)
    for x in (door_x - 1, door_x + 1):
        wall_banner(b, x, 7, zf + 1, "blue", "south")
    # cells at the back of the ground floor
    for x in range(x0 + 1, x1):
        b.set(x, 1, zb + 3, "iron_bars")
        b.set(x, 2, zb + 3, "iron_bars")
        b.set(x, 3, zb + 3, "iron_bars")
    for x in (x0 + 3, x0 + 6):
        b.fill(x, 1, zb + 1, x, 3, zb + 2, "stone_bricks")
    for x in (x0 + 1, x0 + 4, x0 + 7):       # a barred door to each cell (the back one has the ladder upstairs)
        door(b, x, 1, zb + 3, facing="north", wood="spruce")
    b.set(x1 - 2, 1, zb + 1, "air")          # keep the ladder clear
    b.set(x0 + 2, 1, zf - 2, "spruce_planks")
    chair(b, x0 + 2, 1, zf - 3, "north", kit.floor)
    b.fill(x1 - 3, 1, zf - 1, x1 - 1, 1, zf - 1, "bookshelf")
    hang_lantern(b, (x0 + x1) // 2, 3, zb + 6)
    hang_lantern(b, (x0 + x1) // 2, 7, zb + 5)
    return finish(b, kit)


# Places of worship from period photographs (see church()).
CHURCH = {
    "dutch": dict(colour="brick", tower="front", tower_h=12, cap="steeple"),        # brick gothic, tall slate spire
    "french": dict(colour="rubble", tower="front", tower_h=8, cap="steeple"),               # stone, slate spire
    "german": dict(colour="white", tower="front", tower_h=10, cap="baroque"),     # white, Bavarian onion
    "swedish": dict(colour="white", tower="front", tower_h=12, cap="steeple", roof="deepslate_tile"),  # white, black spire
    "italian": dict(colour="cream", tower="side", tower_h=14, cap="campanile", front_pediment=True),
    "south_american": dict(colour="white", tower="twin", tower_h=11, cap="cupola", dome=True, front_pediment=True),
    "ottoman": dict(colour="white", tower="front", tower_h=14, cap="minaret", mosque=True),
    "russian": dict(colour="white", orthodox=True),
    "american": dict(colour="cream", tower="front", tower_h=10, cap="steeple", roof="deepslate_tile"),  # clapboard
    "british": dict(colour="grey", tower="front", tower_h=12, cap="steeple", roof="deepslate_tile"),   # Gothic Revival stone
    "austrian": dict(colour="yellow", tower="front", tower_h=11, cap="baroque"),                     # baroque onion
    "spanish": dict(colour="stone", tower="twin", tower_h=11, cap="cupola", front_pediment=True),    # baroque twin towers
}


def steep_spire(b, a, c, z0, z1, y, mat, tip="gold_block", shaft=5, needle=3):
    """A tall slender spire: an overhanging eave ring, a broach stepping in to 3x3, a 3x3 shaft with bevelled
    corners, a 1x1 needle and a gilded tip."""
    yy = y
    i = 0
    while c - a - 2 * i > 2:                               # broach down to 3x3
        stair_ring(b, a + i, c - i, z0 + i, z1 - i, yy, mat)
        b.fill(a + i + 1, yy, z0 + i + 1, c - i - 1, yy, z1 - i - 1, full(mat))
        yy += 1
        i += 1
    cx, cz = (a + c) // 2, (z0 + z1) // 2
    for k in range(shaft):                                 # 3x3 shaft, corners bevelled with stairs
        for x in (cx - 1, cx, cx + 1):
            for z in (cz - 1, cz, cz + 1):
                if x != cx and z != cz:
                    stairs(b, x, yy + k, z, mat, "south" if z < cz else "north")
                else:
                    b.set(x, yy + k, z, full(mat))
    yy += shaft
    stair_ring(b, cx - 1, cx + 1, cz - 1, cz + 1, yy, mat)
    b.set(cx, yy, cz, full(mat))
    for k in range(1, needle + 1):
        b.set(cx, yy + k, cz, full(mat))
    b.set(cx, yy + needle + 1, cz, tip)
    b.set(cx, yy + needle + 2, cz, "lightning_rod")
    return yy + needle + 3


def onion(b, cx, cz, y, r, mat, drum):
    """An onion dome of radius r (1 small, 2 medium, 3 large) on a drum; returns the top y."""
    shape = {1: ((0, 0), (1, 1), (1, 2), (0, 3)), 2: ((1, 0), (2, 1), (2, 2), (1, 3), (0, 4), (0, 5)),
             3: ((1, 0), (1, 1), (2, 2), (3, 3), (3, 4), (2, 5), (1, 6), (0, 7), (0, 8))}[r]
    for (rr, dy) in shape:
        for x in range(cx - rr, cx + rr + 1):
            for z in range(cz - rr, cz + rr + 1):
                if rr >= 2 and (x - cx) ** 2 + (z - cz) ** 2 > rr * rr + 1:
                    continue
                b.set(x, y + dy, z, drum if (dy == 0 and r > 1) else mat)
    top = y + shape[-1][1] + 1
    b.set(cx, top, cz, "gold_block")
    b.set(cx, top + 1, cz, "lightning_rod")
    return top + 2


def dome(b, kit, cx, cz, y, mat, drum):
    """A drum and a stepped dome with a lantern (baroque crossing dome)."""
    b.fill(cx - 2, y, cz - 2, cx + 2, y + 1, cz + 2, drum)
    for x in (cx - 2, cx + 2):
        b.set(x, y + 1, cz, kit.glass)
    for z in (cz - 2, cz + 2):
        b.set(cx, y + 1, z, kit.glass)
    stair_ring(b, cx - 2, cx + 2, cz - 2, cz + 2, y + 2, mat)
    b.fill(cx - 1, y + 2, cz - 1, cx + 1, y + 2, cz + 1, full(mat))
    stair_ring(b, cx - 1, cx + 1, cz - 1, cz + 1, y + 3, mat)
    b.set(cx, y + 3, cz, full(mat))
    b.set(cx, y + 4, cz, kit.trim)
    b.set(cx, y + 5, cz, "lightning_rod")


def church(kit, spire=None, colour=None):
    """The culture's place of worship (see CHURCH): nave with coloured windows, pews and an altar; towers, spires,
    domes and facades after each region's churches. North African towns get a mosque, Eastern European ones an
    Orthodox church."""
    s = CHURCH.get(kit.name, dict(tower="front", tower_h=8, cap="spire"))
    if s.get("orthodox"):
        return orthodox_church(kit)
    k2 = dress(kit, {"roof": s["roof"]} if "roof" in s else {})
    w, d, Hn = 9, 15, 8
    tower_d = 5
    side = 7 if s.get("tower") == "side" else 2
    W, D = w + 2 + side, d + tower_d + 3
    h = Hn + 34
    b = B(W, h, D)
    pavement(b, kit, 0, W - 1, 0, D - 1)
    x0, zb = 2, 1
    x1, zf = x0 + w - 1, zb + d - 1
    colour = colour or s.get("colour") or CIVIC_COLOUR[kit.name]
    wallb = k2.wall(colour)
    b.walls(x0, 1, zb, x1, Hn, zf, wallb)
    b.walls(x0, 1, zb, x1, 1, zf, kit.base)
    b.air(x0 + 1, 1, zb + 1, x1 - 1, Hn, zf - 1)
    b.room(x0 + 1, 1, zb + 1, x1 - 1, Hn, zf - 1)
    mosque = s.get("mosque", False)
    if not mosque:
        b.attic(x0 + 1, x1 - 1, zb + 1, zf - 1, Hn + 1)
    b.fill(x0 + 1, 0, zb + 1, x1 - 1, 0, zf - 1, "polished_andesite")
    for z in range(zb, zf + 1, 3):
        for x in (x0, x1):
            b.fill(x, 1, z, x, Hn, z, kit.trim, **({"axis": "y"} if "log" in kit.trim else {}))
    glass = ["blue_stained_glass_pane", "red_stained_glass_pane", "yellow_stained_glass_pane"]
    if mosque:
        glass = ["white_stained_glass_pane", "lime_stained_glass_pane", "light_blue_stained_glass_pane"]
    for i, z in enumerate(range(zb + 2, zf - 1, 3)):
        for x in (x0, x1):
            for y in range(3, 7):
                b.set(x, y, z, glass[(i + y) % 3])
            b.set(x, 7, z, kit.trim)
    cx = (x0 + x1) // 2
    cz = (zb + zf) // 2
    if mosque:
        # prayer hall: flat roof with a parapet, green-tiled eaves and a dome over the middle
        b.fill(x0, Hn + 1, zb, x1, Hn + 1, zf, kit.trim)
        stair_ring(b, x0 - 1, x1 + 1, zb - 1, zf + 1, Hn, "prismarine")
        stair_ring(b, cx - 3, cx + 3, cz - 3, cz + 3, Hn + 2, kit.roof)
        stair_ring(b, cx - 2, cx + 2, cz - 2, cz + 2, Hn + 3, kit.roof)
        b.fill(cx - 1, Hn + 3, cz - 1, cx + 1, Hn + 3, cz + 1, full(kit.roof))
        b.fill(cx - 2, Hn + 2, cz - 2, cx + 2, Hn + 2, cz + 2, full(kit.roof))
        b.set(cx, Hn + 4, cz, full(kit.roof))
        b.set(cx, Hn + 5, cz, "lightning_rod")
    else:
        gable_roof_z(b, x0 - 1, x1 + 1, zb - 1, zf + 1, Hn + 1, mat=k2.roof, gable=wallb)
        b.set(cx, Hn + 2, zb, "yellow_stained_glass_pane")
        if s.get("front_pediment"):                       # a classical stone front over the gable
            for i in range(6):
                for x in range(x0 + i, x1 - i + 1):
                    b.set(x, Hn + 1 + i, zf + 1, kit.trim)
            b.fill(x0 - 1, 1, zf + 1, x0 - 1, Hn, zf + 1, kit.trim)
            b.fill(x1 + 1, 1, zf + 1, x1 + 1, Hn, zf + 1, kit.trim)
            b.set(cx, Hn + 7, zf + 1, kit.trim)
        if s.get("dome"):
            ry = max(y for y in range(Hn + 1, h) if solid_at(b, cx, y, cz))
            for y in range(Hn + 1, ry + 1):
                b.fill(cx - 2, y, cz - 2, cx + 2, y, cz + 2, wallb)
            dome(b, k2, cx, cz, ry + 1, k2.roof, wallb)
    tw = s.get("tower", "front")
    th = Hn + s.get("tower_h", 8)
    cap = spire or s.get("cap", "spire")
    tz0 = zf + 1
    if tw == "front":
        tower(b, k2, cx, tz0, 1, 5, th, cap, colour)
        b.fill(cx - 1, 1, zf, cx + 1, 3, zf, "air")
        b.fill(cx - 1, 1, tz0, cx + 1, 2, tz0, "air")              # through the tower's back wall into the nave
        door(b, cx, 1, tz0 + 4, facing="south", wood=kit.door_wood)
        b.set(cx, 3, tz0 + 4, kit.glass)
    elif tw == "side":                                    # free-standing campanile beside the nave
        tower(b, k2, x1 + 4, zf - 4, 1, 5, th, cap, colour)
        door(b, x1 + 4, 1, zf, facing="south", wood=kit.door_wood)
        door(b, cx, 1, zf, facing="south", wood=kit.door_wood)
        b.set(cx, 3, zf, kit.glass)
    elif tw == "twin":                                    # two towers flanking the front, the door between them
        for tx in (x0, x1):
            tower(b, k2, tx, tz0, 1, 3, th, cap, colour)
        door(b, cx, 1, zf, facing="south", wood=kit.door_wood)
        b.set(cx, 3, zf, kit.glass)
        for x in range(x0 + 2, x1 - 1):
            slab(b, x, 0, zf + 1, "stone_brick", top=True)
    if mosque:
        # interior: prayer carpets in rows, the mihrab niche in the back (qibla) wall, lanterns
        for z in range(zb + 2, zf):
            for x in range(x0 + 1, x1):
                b.set(x, 1, z, "green_carpet" if (z - zb) % 3 else "red_carpet")
        b.set(cx, 1, zb, "air")
        b.set(cx, 2, zb, "air")
        b.set(cx, 1, zb - 1, "smooth_quartz")
        b.set(cx, 2, zb - 1, "smooth_quartz")
        b.set(cx, 3, zb, "smooth_quartz_stairs", facing="north", half="top", shape="straight", waterlogged=False)
        for z in (zb + 4, zb + 9):
            hang_lantern(b, cx, Hn - 1, z)
        return finish(b, kit)
    # interior: pews facing the altar at the back
    for z in range(zb + 5, zf - 1, 2):
        for x in list(range(x0 + 1, cx)) + list(range(cx + 1, x1)):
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


def orthodox_church(kit):
    """Russian Orthodox church: a whitewashed cube under a green tin roof with five onion domes (a big one on a
    drum, four small ones), a bell tower with its own onion over the entrance, an iconostasis inside."""
    w, d, Hn = 11, 11, 8
    tower_d = 5
    W, D = w + 4, d + tower_d + 3
    b = B(W, Hn + 32, D)
    pavement(b, kit, 0, W - 1, 0, D - 1)
    x0, zb = 2, 1
    x1, zf = x0 + w - 1, zb + d - 1
    white, trim, roof, gold = "white_concrete", "smooth_quartz", "oxidized_cut_copper", "gold_block"
    b.walls(x0, 1, zb, x1, Hn, zf, white)
    b.walls(x0, 1, zb, x1, 1, zf, kit.base)
    for x in (x0, x1):
        for z in (zb, zf):
            b.fill(x, 2, z, x, Hn, z, trim)
    b.air(x0 + 1, 1, zb + 1, x1 - 1, Hn, zf - 1)
    b.room(x0 + 1, 1, zb + 1, x1 - 1, Hn, zf - 1)
    b.fill(x0 + 1, 0, zb + 1, x1 - 1, 0, zf - 1, "polished_andesite")
    for z in range(zb + 3, zf - 1, 4):                      # tall narrow arched windows
        for x in (x0, x1):
            b.fill(x, 3, z, x, 5, z, "glass_pane")
    for x in range(x0 + 3, x1 - 1, 4):
        b.fill(x, 3, zb, x, 5, zb, "glass_pane")
    b.fill(x0 + 1, Hn, zb + 1, x1 - 1, Hn, zf - 1, "spruce_planks")
    hip_roof(b, x0 - 1, x1 + 1, zb - 1, zf + 1, Hn + 1, mat="oxidized_cut_copper")
    b.attic(x0 + 1, x1 - 1, zb + 1, zf - 1, Hn + 1)
    cx, cz = (x0 + x1) // 2, (zb + zf) // 2
    # central drum through the roof, then the big onion
    top = Hn + 8
    for y in range(Hn + 1, top):
        b.fill(cx - 1, y, cz - 1, cx + 1, y, cz + 1, white)
    for (x, z) in ((cx - 1, cz), (cx + 1, cz), (cx, cz - 1), (cx, cz + 1)):
        b.set(x, top - 2, z, "glass")
    onion(b, cx, cz, top, 3, roof, trim)
    # four small domes on the corners of the roof
    for (x, z) in ((x0 + 2, zb + 2), (x1 - 2, zb + 2), (x0 + 2, zf - 2), (x1 - 2, zf - 2)):
        ry = max(y for y in range(Hn + 1, b.size[1]) if solid_at(b, x, y, z))
        for y in range(Hn + 1, ry + 3):
            b.set(x, y, z, white)
        onion(b, x, z, ry + 3, 1, gold if (x + z) % 2 else roof, white)
    # bell tower over the entrance
    tz0 = zf + 1
    tower(b, kit, cx, tz0, 1, 5, Hn + 6, "onion", "white")
    for y in range(1, Hn + 7):                                  # whitewash the tower
        for x in range(cx - 2, cx + 3):
            for z in range(tz0, tz0 + 5):
                e = b.blocks.get((x, y, z))
                if e and e[0] == "minecraft:" + kit.wall("white"):
                    b.set(x, y, z, white)
    b.fill(cx - 1, 1, zf, cx + 1, 3, zf, "air")
    b.fill(cx - 1, 1, tz0, cx + 1, 2, tz0, "air")                  # through the tower's back wall into the nave
    door(b, cx, 1, tz0 + 4, facing="south", wood="dark_oak")
    b.set(cx, 3, tz0 + 4, "glass_pane")
    # interior: iconostasis screen with gold, candle stands; Orthodox worshippers stand (no pews)
    for x in range(x0 + 1, x1):
        if x == cx:
            continue
        b.set(x, 1, zb + 3, "dark_oak_planks")
        b.set(x, 2, zb + 3, "gold_block" if x % 2 else "yellow_wool")
        b.set(x, 3, zb + 3, "dark_oak_planks")
    b.set(cx, 3, zb + 3, "gold_block")
    for x in (cx - 3, cx + 3):
        b.set(x, 1, zf - 3, "dark_oak_fence")
        b.set(x, 2, zf - 3, "candle", candles=4, lit=True, waterlogged=False)
    b.fill(cx, 1, zb + 4, cx, 1, zf - 1, "red_carpet")
    for z in (zb + 5, zf - 2):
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
    path = "gravel" if kit.name != "japanese" else "smooth_stone"
    b.fill(c - 1, 0, 0, c + 1, 0, D - 1, path)
    b.fill(0, 0, c - 1, W - 1, 0, c + 1, path)
    # fountain (or a stone lantern and pond for Japanese)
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

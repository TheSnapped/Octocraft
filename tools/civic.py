"""Civic buildings built from a style kit: town hall, canteen, school, clinic, pub, police station, church,
market, park. Every style gets its own version from the same programme; Japanese and Anglo-American
override a few (temple, steepled church) in their own modules."""
from structlib import (B, pane, door, stairs, slab, full, hang_lantern, stand_lantern, ladder, table, chair, bed,
                       wall_banner, stair_ring, pyramid, gable_roof, gable_roof_z, solid_at, lamp_post, tree, bench,
                       clock, hip_roof)
from kits import townhouse, side_window, window, pavement, ground_fill, bays, top_height, shop_front, dress

# Civic buildings (school, clinic, police, canteen, pub) per culture, 1830s-1880s: the roof form, wall colour, facade
# features and the centrepiece on the street front (see frontispiece):
#   dutch    brick under slate, a stepped centre gable, tall white-framed windows
#   french   cut stone under a zinc mansard, a classical pediment
#   german   Rundbogenstil brick (round-arched windows, sandstone dressings) under steep tiles, a stepped gable
#   italian  ochre stucco palazzo under a low tile roof, arched windows, a pediment
#   british  Victorian Gothic Revival brick under slate, a steep pointed gable with a lancet, chimneys
#   russian  Empire-style yellow stucco, white pilasters, a columned portico and pediment, green iron hip roof
#   swedish  Gustavian pale-yellow render, white corners, hipped roof, a small pediment
#   ottoman  Tanzimat konak: stone ground floor, timber upper floor on a jetty with a cumba, hipped tile roof
#   south_american / spanish  whitewash under low tiles, a curved (espadana) centre gable, wooden/iron balconies
#   austrian Biedermeier Schoenbrunn-yellow render, hipped roof, a pediment
#   american Greek Revival brick with a white columned portico and pediment
CIVIC_TOP = {"dutch": "eaves", "french": "mansard", "german": "eaves", "italian": "low",
             "british": "eaves", "japanese": "hip", "russian": "hip", "swedish": "hip",
             "ottoman": "hip", "south_american": "low", "chinese": "eaves", "indian": "flat",
             "american": "eaves", "austrian": "hip", "spanish": "low"}
CIVIC_COLOUR = {"dutch": "brick", "french": "stone", "german": "brick", "italian": "ochre",
                "british": "brick", "japanese": "plaster", "russian": "yellow", "swedish": "gustav",
                "ottoman": "oxblood", "south_american": "white", "chinese": "grey",
                "indian": "sandstone", "american": "brick", "austrian": "yellow", "spanish": "white"}
CIVIC_FEAT = {
    "dutch": {"hoist": False, "win_tall": 3},
    "french": {"shutters": None, "balcony": None, "win_tall": 3},
    "german": {"win": "arched", "dormers": False, "roof": "deepslate_tile"},
    "italian": {"win": "arched"},
    "russian": {"pilasters": "smooth_quartz"},
    "swedish": {"corner": "quartz_block", "dormers": False},
    "ottoman": {"rustic": "stone_bricks", "timber": "stripped_spruce_log", "timber_mat": "spruce", "timber_upper": True,
                "win": "frame", "cumba": True, "chimney": None},
    "south_american": {"balcony": "wood"},
    "indian": {"win": "arched", "balcony": "mashrabiya", "balcony_mat": "dark_oak"},
    "british": {"win_tall": 3, "dormers": False},
    "austrian": {"shutters": None},
    "spanish": {"win": "arched", "grille_ground": False},
    "american": {"win_tall": 3, "dormers": False, "roof": "deepslate_tile"},
}
# the centrepiece of the street front: (kind, half width)
CIVIC_FRONT = {"dutch": ("step", 3), "french": ("pediment", 3), "german": ("step", 3), "italian": ("pediment", 3),
               "british": ("gothic", 2), "russian": ("portico", 3), "swedish": ("pediment", 2),
               "south_american": ("espadana", 3), "spanish": ("espadana", 3), "austrian": ("pediment", 3),
               "american": ("portico", 3), "indian": ("chhatri", 2), "japanese": ("plain", 2)}
TREE = {"dutch": "oak", "french": "birch", "german": "oak", "italian": "spruce",
        "british": "oak", "japanese": "cherry", "russian": "birch", "swedish": "spruce",
        "ottoman": "acacia", "south_american": "jungle",
        "chinese": "dark_oak", "indian": "jungle", "american": "oak", "austrian": "oak", "spanish": "acacia"}


def steep_gable_z(b, x0, x1, z0, z1, y, mat, gable):
    """A Gothic roof with its ridge along Z, twice as steep as gable_roof_z (two blocks up for one in)."""
    width = x1 - x0 + 1
    for i in range((width + 1) // 2):
        xw, xe = x0 + i, x1 - i
        y0 = y + 2 * i
        for z in range(z0, z1 + 1):
            if xw == xe:
                b.set(xw, y0, z, full(mat))
                slab(b, xw, y0 + 1, z, mat)
            else:
                b.set(xw, y0, z, full(mat))
                stairs(b, xw, y0 + 1, z, mat, "east")
                b.set(xe, y0, z, full(mat))
                stairs(b, xe, y0 + 1, z, mat, "west")
        for x in range(xw + 1, xe):
            for yy in (y0, y0 + 1):
                b.set(x, yy, z0, gable)
                b.set(x, yy, z1, gable)
    return y + 2 * ((width + 1) // 2)


def frontispiece(b, kit, cx, half, H, zb, zf, colour, kind):
    """The centrepiece of a civic front, rising from the eaves into the roof behind on a short cross roof:
    step / bell / plain (Low Countries, German and Spanish gables), pediment (a classical triangle in the trim),
    gothic (a steep pointed gable with a lancet window), portico (a pediment carried on four columns standing
    out from the front: Russian Empire style and American Greek Revival)."""
    if not kind:
        return
    from kits import top_gable_front
    x0, x1 = cx - half, cx + half
    zm = max(zb + 1, zf - half - 2)
    zfront = zf + 2 if kind == "portico" else zf + 1
    wide = 0 if kind in ("step", "bell", "plain", "espadana", "chhatri") else 1
    for x in range(x0 - wide, x1 + 1 + wide):         # the main roof's eaves give way to the centrepiece
        for y in range(H + 1, b.size[1]):
            for z in range(zf + 1, zfront + 1):
                e = b.blocks.get((x, y, z))
                if e and ("stairs" in e[0] or "slab" in e[0]):
                    b.set(x, y, z, "air")
    if kind in ("step", "bell", "plain"):
        top_gable_front(b, kit, x0, x1, zm, zf, H, colour, gable=kind)
        return
    if kind == "espadana":                             # Hispanic bell gable: a stepped wall with a bell arch
        wallb = kit.wall(colour)
        for y in range(H + 1, H + 3):
            for x in range(x0, x1 + 1):
                b.set(x, y, zf, wallb)
        for x in range(x0, x1 + 1):
            slab(b, x, H + 3, zf, kit.trim_mat) if abs(x - cx) > 1 else None
        for y in range(H + 3, H + 6):
            for x in (cx - 1, cx, cx + 1):
                b.set(x, y, zf, wallb)
        b.set(cx, H + 4, zf, "air")
        b.set(cx, H + 5, zf, wallb)
        b.set(cx, H + 4, zf, "bell", attachment="ceiling", facing="south", powered=False)
        for x in (cx - 1, cx + 1):
            stairs(b, x, H + 6, zf, kit.trim_mat, "east" if x < cx else "west")
        b.set(cx, H + 6, zf, kit.trim)
        b.set(cx, H + 7, zf, "lightning_rod", facing="up", powered=False, waterlogged=False)
        return
    if kind == "chhatri":                              # Rajput / Mughal roofline: a raised centre and chhatris
        import bld_indian
        X0, X1 = 2, b.size[0] - 3                       # over the corners of the walls (detached: side = 1)
        for x in range(x0, x1 + 1):
            b.set(x, H + 1, zf, kit.trim)
            b.set(x, H + 2, zf, "sandstone_wall" if (x - x0) % 2 else kit.trim)
        bld_indian.chhatri(b, cx, H + 3, zf - 1)
        for x in (X0, X1):
            bld_indian.chhatri(b, x, H + 2, zf - 1)
            bld_indian.chhatri(b, x, H + 2, zb + 1)
        return
    if kind == "gothic":
        steep_gable_z(b, x0 - 1, x1 + 1, zm, zf + 1, H + 1, kit.roof, kit.wall(colour))
        for x in range(x0, x1 + 1):                    # stone coping course at the foot of the gable
            b.set(x, H + 1, zf + 1, kit.trim)
        for y in range(H + 2, H + 2 + half + 1):        # the lancet
            b.set(cx, y, zf + 1, kit.glass)
        b.set(cx, H + 3 + half, zf + 1, kit.trim)
        return
    # pediment / portico: a trim triangle under a low cross roof, a round window in the tympanum
    if kind == "portico":
        for x in range(x0, x1 + 1, 2):
            b.fill(x, 1, zf + 2, x, H - 1, zf + 2, "quartz_pillar", axis="y")
            b.set(x, 0, zf + 2, kit.trim)
        b.fill(x0 - 1, H, zf + 1, x1 + 1, H, zf + 2, kit.trim)          # entablature
        for x in range(x0 - 1, x1 + 2):
            stairs(b, x, H, zf + 3, kit.trim_mat, "north", half="top")
        for x in range(x0 - 1, x1 + 2):
            for z in (zf + 1, zf + 2):
                slab(b, x, 0, z, "smooth_stone", top=True) if (x, 0, z) not in b.blocks else None
    gable_roof_z(b, x0 - 1, x1 + 1, zm, zfront, H + 1, mat=kit.roof, gable=kit.trim)
    if half >= 3:
        b.set(cx, H + 2, zfront, kit.glass)


def detached(kit, w, d, floors, colour=None, top=None, ground="door", front=3, back=1, side=1, extra_h=0,
             interior=None, door_centre=True, feat=None, centre="culture"):
    """A free-standing building on a lot: townhouse shell + side windows + centred door + the culture's
    centrepiece on the front (CIVIC_FRONT; centre=None for none, or a (kind, half) pair).
    Returns (b, x0, x1, zb, zf, H, door_x)."""
    colour = colour or CIVIC_COLOUR[kit.name]
    top = top or CIVIC_TOP[kit.name]
    if centre == "culture":
        centre = CIVIC_FRONT.get(kit.name)
    if centre and centre[0] == "portico":
        front = max(front, 4)
    W, D = w + 2 * side, back + d + front
    h = 4 * floors + top_height(top, w, d) + 2 + extra_h
    if centre:
        h = max(h, 4 * floors + 2 * centre[1] + 9)
    b = B(W, h, D)
    x0, zb = side, back
    x1, zf = x0 + w - 1, zb + d - 1
    pavement(b, kit, 0, W - 1, 0, D - 1)
    f = dict(CIVIC_FEAT.get(kit.name, {}), **(feat or {}))
    H, door_x = townhouse(b, kit, x0, w, zb, d, floors, colour, top, ground=ground,
                          door_at=(w // 2) if door_centre else None, interior=interior or "none", feat=f)
    if centre:
        frontispiece(b, dress(kit, f), x0 + w // 2, centre[1], H, zb, zf, colour, centre[0])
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
    if cap == "lead":                                      # Ottoman clock tower (saat kulesi): lead-covered cap
        cz = (z0 + z1) // 2
        for x in range(a - 1, c + 2):
            for z in range(z0 - 1, z1 + 2):
                if x in (a - 1, c + 1) or z in (z0 - 1, z1 + 1):
                    slab(b, x, y - 1, z, kit.trim_mat, top=True)
        stair_ring(b, a, c, z0, z1, y, "polished_deepslate")
        b.fill(a + 1, y, z0 + 1, c - 1, y, z1 - 1, "polished_deepslate")
        stair_ring(b, a + 1, c - 1, z0 + 1, z1 - 1, y + 1, "polished_deepslate")
        b.set(cx, y + 1, cz, "polished_deepslate")
        b.set(cx, y + 2, cz, "polished_deepslate_wall")
        b.set(cx, y + 3, cz, "gold_block")
        b.set(cx, y + 4, cz, "lightning_rod")
        return y + 5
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
             "british": "spire", "japanese": "pagoda", "russian": "cupola", "swedish": "copper",
             "ottoman": "lead", "south_american": "cupola", "chinese": "pagoda", "indian": "green",
             "american": "dome", "austrian": "baroque", "spanish": "cupola"}

# Town halls from period photographs: a Flemish belfry hall, a French mairie with a clock pediment, a German
# Rathaus (stone arcade, half-timbered upper floor, roof turret), a Soviet hall with a red-star tower, a Stockholm
# brick hall with a copper-crowned corner tower, an Italian palazzo comunale with a crenellated tower, a Moorish
# colonial hall with a green-tiled tower, a Spanish colonial cabildo with an arcade, a balcony and a clock tower.
HALL = {
    "dutch": dict(w=15, floors=2, top="eaves", colour="brick", tower="front", tower_h=16,
                          feat={"win_tall": 3, "hoist": False, "trim": "quartz_block"}),
    "french": dict(w=17, floors=2, top="mansard", colour="stone", tower=None, pediment=True, flags=("blue", "white", "red"),
                   feat={"shutters": None, "balcony": None, "win_tall": 3, "chimney": "bricks"}),
    "german": dict(w=15, floors=2, top="eaves", colour="white", tower="ridge",
                             feat={"arcade": "stone_bricks", "arcade_mat": "stone_brick", "timber": "stripped_dark_oak_log",
                                   "timber_mat": "dark_oak", "timber_upper": True, "win": "frame", "dormers": False}),
    # Russian city duma / governor's house in the Empire style: yellow stucco, a white columned portico with a
    # pediment, a green iron roof with a belvedere, the imperial black-yellow-white flags
    "russian": dict(w=17, floors=2, top="hip", colour="yellow", tower="ridge", centre=("portico", 3),
                    flags=("black", "yellow"), feat={"pilasters": "smooth_quartz"}),
    "swedish": dict(w=15, floors=2, top="eaves", colour="brick", tower="corner", tower_h=18,
                   feat={"corner": None, "win": "arched", "roof": "oxidized_cut_copper", "chimney": None, "dormers": False}),
    "italian": dict(w=15, floors=2, top="low", colour="stone", tower="corner", tower_h=16,
                          feat={"arcade": "stone_bricks", "arcade_mat": "stone_brick", "win": "arched", "shutters": None,
                                "trim": "stone_bricks", "trim_mat": "stone_brick"}),
    # Tanzimat hukumet konagi: a stucco konak on a stone ground floor, a cumba over the door, hipped tile roof,
    # and a stone clock tower (saat kulesi) with a lead cap at the corner
    "ottoman": dict(w=17, floors=2, top="hip", colour="white", tower="corner", tower_h=14, flags=("red", "red"),
                    feat={"rustic": "stone_bricks", "win": "frame", "cumba": True, "balcony": None, "timber": None}),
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
                                             feat=s.get("feat"), centre=s.get("centre"))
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
    """Eating house (chop house, bouillon, Gasthaus): big ground-floor windows, a kitchen at the back, long tables, cafÃ© tables outside."""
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
    # cafÃ© tables on the pavement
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

# The drinking house of each culture: (top, colour, features, centrepiece)
PUB = {
    # Victorian public house: dark green glazed-tile ground floor, brick above, slate and chimneys
    "british": ("eaves", "brick", {"rustic": "green_terracotta", "chimney": "bricks", "dormers": False}, None),
    # Gasthaus: half-timbered on a stone plinth, a gable to the street
    "german": ("plain", "white", {"timber": "stripped_dark_oak_log", "timber_mat": "dark_oak", "win": "frame"}, None),
    # brown cafe: narrow brick front under a neck gable
    "dutch": ("bell", "dark", {"win_tall": 3}, None),
    # cafe under a zinc mansard, red-and-white awning
    "french": ("mansard", "cream", {"balcony_floors": [1]}, None),
    # traktir: a log house with carved window frames under a green iron roof
    "russian": ("eaves", "cream", {"logs": "stripped_spruce_log", "log_corner": "spruce_log", "win": "carved",
                                   "win_frame_mat": "warped", "band": False, "cornice": False, "pilasters": None}, None),
    # krog: falu-red timber with white corners under red tiles
    "swedish": ("eaves", "red", {"corner": "quartz_block"}, None),
    # kahvehane: a timber konak with a cumba
    "ottoman": ("hip", "ochre", {}, None),
    # saloon: clapboard with a covered gallery on posts and a false front
    "american": ("plain", "tan", {"corner": "quartz_block", "canopy": "spruce"}, None),
    # taberna / pulperia: whitewash, iron grilles, low tiles
    "spanish": ("low", "white", {"grille_ground": True}, None),
    "south_american": ("low", "yellow", {"balcony": "wood"}, None),
    # osteria: ochre stucco with a pergola of vines
    "italian": ("low", "sienna", {}, None),
    # Heuriger / Gasthaus: yellow render, green shutters, hipped tiles
    "austrian": ("hip", "yellow", {"shutters": "warped_trapdoor"}, None),
}


def pub(kit):
    top, colour, feat, centre = PUB.get(kit.name, (None, None, None, "culture"))
    b, x0, x1, zb, zf, H, door_x = detached(kit, 9, 9, 2, ground="shop", door_centre=False, top=top, colour=colour,
                                            feat=feat, centre=centre)
    if kit.name == "italian":                             # a vine pergola over the door
        for x in range(x0, x1 + 1):
            b.set(x, 4, zf + 2, "oak_fence") if x in (x0, x1) else None
            slab(b, x, 5, zf + 2, "oak")
            b.set(x, 5, zf + 1, "oak_planks")
            b.set(x, 4, zf + 2, "oak_leaves", persistent=True, distance=1, waterlogged=False) if x not in (x0, x1) else None
        for x in (x0, x1):
            b.fill(x, 1, zf + 2, x, 4, zf + 2, "oak_fence")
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
    # brick Gothic (Hollandse gotiek) with buttresses, a tall slate spire on the west tower
    "dutch": dict(colour="brick", tower="front", tower_h=12, cap="steeple", gothic=True),
    # stone Gothic Revival (Sainte-Clotilde): buttresses, steep slate roof, a spire
    "french": dict(colour="stone", tower="front", tower_h=10, cap="steeple", gothic=True),
    # Prussian brick church (Schinkel's Friedrichswerder, Rundbogen and Gothic Revival): brick, buttresses, spire
    "german": dict(colour="brick", tower="front", tower_h=12, cap="steeple", gothic=True, roof="deepslate_tile"),
    "swedish": dict(colour="white", tower="front", tower_h=12, cap="steeple", roof="deepslate_tile"),  # white, black spire
    "italian": dict(colour="cream", tower="side", tower_h=14, cap="campanile", front_pediment=True),
    "south_american": dict(colour="white", tower="twin", tower_h=11, cap="cupola", dome=True, front_pediment=True),
    "ottoman": dict(colour="white", tower="front", tower_h=14, cap="minaret", mosque=True),
    "russian": dict(colour="white", orthodox=True),
    "american": dict(colour="cream", tower="front", tower_h=10, cap="steeple", roof="deepslate_tile"),  # clapboard
    # Victorian Gothic Revival (Pugin, Scott): grey ragstone, buttresses, steep slate roof, a broach spire
    "british": dict(colour="grey", tower="front", tower_h=12, cap="steeple", roof="deepslate_tile", gothic=True),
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
    if s.get("mosque"):
        return ottoman_mosque(kit)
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
    elif s.get("gothic"):
        # steep Gothic roof, buttresses between the windows, a big pointed east window in the back gable
        steep_gable_z(b, x0 - 1, x1 + 1, zb - 1, zf + 1, Hn + 1, k2.roof, wallb)
        for z in range(zb, zf + 1, 3):
            for x, f, o in ((x0 - 1, "east", -1), (x1 + 1, "west", 1)):
                b.fill(x, 1, z, x, Hn - 3, z, kit.trim if "log" not in kit.trim else wallb)
                stairs(b, x, Hn - 2, z, kit.trim_mat if "log" not in kit.trim else "stone_brick", f)
        for y in range(Hn + 1, Hn + 6):
            b.set(cx, y, zb, "yellow_stained_glass_pane" if y % 2 else "red_stained_glass_pane")
        for x in (cx - 1, cx + 1):
            for y in range(Hn + 1, Hn + 4):
                b.set(x, y, zb, "blue_stained_glass_pane")
        for i, z in enumerate(range(zb + 2, zf - 1, 3)):     # pointed heads on the side lancets
            for x in (x0, x1):
                b.set(x, 7, z, glass[(i + 7) % 3])
                b.set(x, 8, z, kit.trim if "log" not in kit.trim else wallb)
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


def round_dome(b, cx, cz, y, R, mat, finial=True):
    """A hemispherical dome of radius R (solid, layer by layer) with a gilded alem finial. Returns the top y."""
    import math
    for dy in range(R + 1):
        r2 = R * R - dy * dy
        for x in range(cx - R, cx + R + 1):
            for z in range(cz - R, cz + R + 1):
                if (x - cx) ** 2 + (z - cz) ** 2 <= r2 + 0.5:
                    b.set(x, y + dy, z, mat)
    top = y + R + 1
    if finial:
        b.set(cx, top, cz, "gold_block")
        b.set(cx, top + 1, cz, "lightning_rod", facing="up", powered=False, waterlogged=False)
    return top + 2


def minaret(b, x, z, y0, height, stone, trim, lead="polished_deepslate"):
    """An Ottoman pencil minaret: a slender round-ish shaft, a balcony (serefe) on corbels, a tall lead cone."""
    for y in range(y0, y0 + height):
        for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
            b.set(x + dx, y, z + dz, stone)
    ys = y0 + height - 6                                   # the serefe
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if abs(dx) == 2 or abs(dz) == 2:
                if abs(dx) + abs(dz) < 4:
                    slab(b, x + dx, ys, z + dz, "smooth_quartz", top=True)
                    b.set(x + dx, ys + 1, z + dz, "iron_bars")
            elif (dx, dz) != (0, 0) and abs(dx) + abs(dz) == 2:
                slab(b, x + dx, ys, z + dz, "smooth_quartz", top=True)
    for dx, dz in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        stairs(b, x + dx, ys - 1, z + dz, "smooth_quartz", "south" if dz < 0 else "north", half="top")
    yt = y0 + height
    for dx, dz, f in ((1, 0, "west"), (-1, 0, "east"), (0, 1, "north"), (0, -1, "south")):
        stairs(b, x + dx, yt, z + dz, lead, f)
    for k in range(0, 4):
        b.set(x, yt + k, z, lead if k < 2 else lead + "_wall")
    b.set(x, yt + 4, z, "gold_block")
    b.set(x, yt + 5, z, "lightning_rod", facing="up", powered=False, waterlogged=False)


def ottoman_mosque(kit):
    """Ottoman mosque after Sinan's and the Tanzimat-era city mosques (Nusretiye, Ortakoy): a square stone prayer
    hall under one big lead-covered dome on a windowed drum, small domes at the corners, a domed portico
    (son cemaat yeri) on columns in front, two slender pencil minarets with a balcony and lead cones, a
    covered ablution fountain (sadirvan) in the court; inside, carpets, the mihrab and a stepped minbar."""
    W, D = 21, 24
    b = B(W, 34, D)
    stone, trim, lead = "calcite", "smooth_quartz", "polished_deepslate"
    pavement(b, kit, 0, W - 1, 0, D - 1)
    x0, x1, zb, zf, Hn = 4, 16, 2, 14, 7
    cx, cz = (x0 + x1) // 2, (zb + zf) // 2
    b.walls(x0, 1, zb, x1, Hn, zf, stone)
    b.walls(x0, 1, zb, x1, 1, zf, "stone_bricks")
    b.air(x0 + 1, 1, zb + 1, x1 - 1, Hn, zf - 1)
    b.room(x0 + 1, 1, zb + 1, x1 - 1, Hn, zf - 1)
    b.fill(x0 + 1, 0, zb + 1, x1 - 1, 0, zf - 1, "spruce_planks")
    b.fill(x0, Hn + 1, zb, x1, Hn + 1, zf, trim)                          # flat stone roof / cornice
    for x in range(x0, x1 + 1):
        stairs(b, x, Hn + 1, zb - 1, "smooth_quartz", "south", half="top")
        stairs(b, x, Hn + 1, zf + 1, "smooth_quartz", "north", half="top")
    for z in range(zb, zf + 1):
        stairs(b, x0 - 1, Hn + 1, z, "smooth_quartz", "east", half="top")
        stairs(b, x1 + 1, Hn + 1, z, "smooth_quartz", "west", half="top")
    # two rows of windows: rectangular below, arched above
    for x in (x0 + 2, x0 + 4, x1 - 4, x1 - 2):
        for z in (zb, zf):
            if z == zf and abs(x - cx) < 2:
                continue
            b.set(x, 2, z, "glass_pane")
            b.set(x, 3, z, "glass_pane")
            b.set(x, 5, z, "light_blue_stained_glass_pane")
            b.set(x, 6, z, trim)
    for z in (zb + 2, zb + 4, zf - 4, zf - 2):
        for x in (x0, x1):
            b.set(x, 2, z, "glass_pane")
            b.set(x, 3, z, "glass_pane")
            b.set(x, 5, z, "light_blue_stained_glass_pane")
            b.set(x, 6, z, trim)
    # the drum and the great dome
    yd = Hn + 2
    for y in (yd, yd + 1):
        for x in range(cx - 5, cx + 6):
            for z in range(cz - 5, cz + 6):
                if (x - cx) ** 2 + (z - cz) ** 2 <= 25.5:
                    b.set(x, y, z, stone)
    for dx, dz in ((5, 0), (-5, 0), (0, 5), (0, -5), (4, 3), (-4, 3), (4, -3), (-4, -3)):
        b.set(cx + dx, yd + 1, cz + dz, "glass")
    for dx, dz in ((3, 4), (-3, 4), (3, -4), (-3, -4)):              # buttressing turrets round the drum
        b.set(cx + dx, yd + 2, cz + dz, stone)
        b.set(cx + dx, yd + 3, cz + dz, lead + "_wall")
    round_dome(b, cx, cz, yd + 2, 5, lead)
    # weight towers / small domes at the corners of the roof
    for x, z in ((x0 + 1, zb + 1), (x1 - 1, zb + 1), (x0 + 1, zf - 1), (x1 - 1, zf - 1)):
        b.set(x, Hn + 2, z, stone)
        stair_ring(b, x - 1, x + 1, z - 1, z + 1, Hn + 2, lead)
        b.set(x, Hn + 2, z, stone)
        b.set(x, Hn + 3, z, lead)
        b.set(x, Hn + 4, z, lead + "_wall")
    # the door and the domed portico
    zp = zf + 4
    door(b, cx, 1, zf, facing="south", wood="dark_oak")
    b.set(cx, 3, zf, trim)
    stairs(b, cx - 1, 4, zf + 1, "smooth_quartz", "east", half="top")
    stairs(b, cx + 1, 4, zf + 1, "smooth_quartz", "west", half="top")
    b.set(cx, 4, zf + 1, trim)
    b.fill(x0, 0, zf + 1, x1, 0, zp, "smooth_stone")
    cols = [x0, x0 + 2, x0 + 4, cx - 1, cx + 1, x1 - 4, x1 - 2, x1]
    for x in cols:
        b.fill(x, 1, zp, x, 3, zp, "quartz_pillar", axis="y")
    for x in range(x0, x1 + 1):
        if x not in cols:
            if x - 1 in cols and x + 1 in cols:
                slab(b, x, 4, zp, "smooth_quartz", top=True)
                b.set(x, 3, zp, "smooth_quartz_stairs", facing="south", half="top", shape="straight", waterlogged=False)
            elif x - 1 in cols:
                stairs(b, x, 3, zp, "smooth_quartz", "west", half="top")
            else:
                stairs(b, x, 3, zp, "smooth_quartz", "east", half="top")
    b.fill(x0, 4, zf + 1, x1, 4, zp, trim)
    for x in range(x0, x1 + 1):
        stairs(b, x, 4, zp + 1, "smooth_quartz", "north", half="top")
    for x in (x0 + 2, cx, x1 - 2):                                     # three small portico domes
        round_dome(b, x, zf + 2, 5, 1, lead, finial=False)
        b.set(x, 7, zf + 2, lead + "_wall")
    # the minarets at the front corners of the hall
    for mx in (x0 - 2, x1 + 2):
        minaret(b, mx, zf - 1, 1, 24, stone, trim, lead)
    # sadirvan: an octagonal fountain under a little lead roof in the court
    fz = zp + 3
    for dx, dz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        b.fill(cx + 2 * dx, 1, fz + dz, cx + 2 * dx, 3, fz + dz, "stone_brick_wall")
    b.set(cx, 1, fz, "water_cauldron", level=3)
    for x in (cx - 1, cx + 1):
        b.set(x, 1, fz, "stone_bricks")
    b.fill(cx - 2, 4, fz - 1, cx + 2, 4, fz + 1, lead)
    b.fill(cx - 1, 5, fz - 1, cx + 1, 5, fz + 1, lead + "_slab", type="bottom", waterlogged=False)
    b.set(cx, 5, fz, lead)
    b.set(cx, 6, fz, "gold_block")
    # interior: carpets in rows, the mihrab niche in the qibla (back) wall, the minbar, lamps
    for z in range(zb + 2, zf):
        for x in range(x0 + 1, x1):
            b.set(x, 1, z, "red_carpet" if (z - zb) % 3 else "green_carpet")
    b.set(cx, 1, zb, "air")
    b.set(cx, 2, zb, "air")
    b.set(cx, 1, zb - 1, trim)
    b.set(cx, 2, zb - 1, trim)
    b.set(cx, 3, zb, "smooth_quartz_stairs", facing="north", half="top", shape="straight", waterlogged=False)
    b.set(cx + 1, 3, zb, "gold_block")
    b.set(cx - 1, 3, zb, "gold_block")
    for i in range(3):                                                # minbar: a straight stair with a cone
        stairs(b, cx + 2 + i, 1 + i, zb + 1, "smooth_quartz", "west")
        b.fill(cx + 2 + i, 1, zb + 1, cx + 2 + i, i, zb + 1, "smooth_quartz") if i else None
    b.set(cx + 4, 4, zb + 1, "smooth_quartz_slab", type="bottom", waterlogged=False)
    for x, z in ((cx - 3, cz - 2), (cx + 3, cz - 2), (cx - 3, cz + 3), (cx + 3, cz + 3), (cx, cz)):
        hang_lantern(b, x, 5, z)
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

# market hall piers and gable infill per culture: cast-iron halls with glazed gables (Baltard's Halles, British
# covered markets), brick piers (Dutch waag), stone loggias (Italian, Spanish, Ottoman bedesten), timber elsewhere
MARKET = {"french": ("polished_blackstone_wall", "glass"), "british": ("polished_blackstone_wall", "glass"),
          "american": ("polished_blackstone_wall", "glass"), "dutch": ("bricks", "bricks"),
          "german": ("stripped_dark_oak_log", "white_concrete"), "italian": ("smooth_sandstone", "yellow_terracotta"),
          "spanish": ("smooth_sandstone", "white_concrete"), "ottoman": ("stone_bricks", "stone_bricks"),
          "austrian": ("smooth_quartz", "yellow_terracotta"), "russian": ("smooth_quartz", "yellow_terracotta"),
          "swedish": ("stripped_spruce_log", "mangrove_planks")}


def market(kit):
    """A covered market hall on pillars with stalls under it."""
    W, D = 15, 12
    b = B(W, 12, D)
    b.open_air = True
    pavement(b, kit, 0, W - 1, 0, D - 1)
    x0, x1, z0, z1 = 1, W - 2, 1, D - 3
    pillar, gable_fill = MARKET.get(kit.name, (kit.trim, full(kit.floor)))
    for x in range(x0, x1 + 1, 4):
        for z in (z0, z1):
            b.fill(x, 1, z, x, 4, z, pillar, **({"axis": "y"} if "log" in pillar else {}))
    for x in range(x0, x1 + 1):
        for z in (z0, z1):
            b.set(x, 5, z, full(kit.floor))
    for z in range(z0, z1 + 1):
        b.set(x0, 5, z, full(kit.floor))
        b.set(x1, 5, z, full(kit.floor))
    gable_roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 6, mat=kit.roof, gable=gable_fill)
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

"""Warships, built in Blender at real size and exported to the game's mesh format
(assets/octocraft/train_models/ship_<class>.json; the game draws ships at half size, VehicleSizes.SHIP_SCALE).

    blender -b --factory-startup -P tools/blender_warships.py -- <out dir> [classes...] [cultures...] [generic]

Writes ship_<class>.json (the generic design) and ship_<class>_<culture>.json for every culture in CULTURES (the game
draws a nation's own design when it has one: VehicleEntity's skin).

Classes: submarine, destroyer, cruiser, battleship, carrier, landing (a tank landing ship). Each is a generic design
of its type in the war years (not one navy's ship): the hull is lofted from stations (a raked, flared bow, a
parallel middle body, a cruiser or transom stern, sheer), painted by height (red bottom, black boot-top, grey sides,
teak or steel decks), and fitted out with its superstructure, funnels, masts, turrets, secondary and anti-aircraft
guns, torpedo tubes, boats, aircraft (the carrier) or bow doors and ramp (the landing ship).

Axes: x forward, y up (0 = waterline), z to starboard; metres. Turrets carry group "t" (they train together) and
their guns "n" (facing forward) or "a" (facing aft), with the turret's own pivot, so the game can lay the whole
battery as one. Every vertex gets a baked ambient-occlusion shade.
"""
import bpy, bmesh, json, math, os, random, sys
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import blender_guns as G
from blender_guns import fin, grp, box, cyly, tube, prism, loft, sphere

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
OUT = ARGS[0] if ARGS else "."
ONLY = set(ARGS[1:])


# ------------------------------------------------------------------------------------------------ hull

def smooth(t):
    t = max(0.0, min(1.0, t))
    return t * t * (3 - 2 * t)


def hull(L, B, T, Fb, Fm, Fs, entrance=0.32, run=0.28, rake=6.0, flare=0.25, stern="cruiser", stations=48, ring=26,
         keel_rise=0.6, box=0.1):
    """the hull as one closed loft, deck on top (painted by height later). Fb/Fm/Fs: freeboard at bow/middle/stern;
    entrance/run: fractions of the length that narrow to the bow/stern; box: how square the midship section is"""
    HP.update(L=L, Fb=Fb, Fm=Fm, Fs=Fs)
    rings = []
    for k in range(stations + 1):
        u = k / stations
        x = -L / 2 + u * L
        # half-breadth along the length
        if u > 1 - entrance:
            e = (u - (1 - entrance)) / entrance
            hb = B / 2 * max(0.012, max(0.0, 1 - min(1.0, e) ** 2.0) ** 0.85)
            fine = e
        elif u < run:
            e = (run - u) / run
            tb = 0.42 if stern == "transom" else 0.12
            hb = B / 2 * (tb + (1 - tb) * max(0.0, 1 - min(1.0, e) ** 2.2) ** 0.8)
            fine = e * 0.7
        else:
            hb, fine = B / 2, 0.0
        # keel: the forefoot rises into the stem, the stern is cut up
        keel = -T
        if u > 0.9:
            keel = -T * (1 - smooth((u - 0.9) / 0.1) * keel_rise)
        if u < 0.08:
            keel = -T * (1 - smooth((0.08 - u) / 0.08) * (0.35 if stern == "transom" else 0.55))
        # sheer: a curve through stern, middle and bow
        if u >= 0.5:
            deck = Fm + (Fb - Fm) * ((u - 0.5) / 0.5) ** 2
        else:
            deck = Fm + (Fs - Fm) * ((0.5 - u) / 0.5) ** 2
        pts = []
        half = ring // 2
        # heights: even steps, plus the paint lines exactly (bottom / boot-top / side), so the bands are straight
        ts = [1 - i / half for i in range(half + 1)]
        for yl in (0.5, -0.6):
            if keel < yl < deck:
                ts.append((yl - keel) / (deck - keel))
        ts = sorted(set(round(t, 5) for t in ts), reverse=True)
        while len(ts) > half + 3: ts.pop(len(ts) // 2)       # keep every ring the same length
        while len(ts) < half + 3: ts.insert(1, (ts[0] + ts[1]) / 2)
        for t in ts:                                     # starboard: deck edge down to the keel
            y = keel + (deck - keel) * t
            power = box + (1 - box) * fine * 0.85
            w = hb * (t ** power if t > 0 else 0.0)
            if y > 0 and fine > 0:                       # flare above the waterline toward the bow
                w *= 1 + flare * fine * (y / max(0.1, deck))
            xx = x + (rake * fine ** 3 * t if u > 1 - entrance else 0)
            pts.append((xx, y, max(w, 0.004)))
        star = pts
        port = [(px, py, -pz) for px, py, pz in reversed(star[:-1])]
        rings.append(star + port)
    o = loft(rings, bevel=0.0, cap=True)
    G.OBJS[-1] = (o, paint_hull, None)
    return o


HP = {}


def deck_y(x):
    """the hull's deck height at x (the sheer), for fittings standing on it"""
    if not HP: return 0.0
    u = (x + HP["L"] / 2) / HP["L"]
    if u >= 0.5:
        return HP["Fm"] + (HP["Fb"] - HP["Fm"]) * ((u - 0.5) / 0.5) ** 2
    return HP["Fm"] + (HP["Fs"] - HP["Fm"]) * ((0.5 - min(u, 0.5)) / 0.5) ** 2


def paint_hull(c, n):
    """finish of a hull face from its centre and normal"""
    if n.y > 0.6 and c.y > 0.5:
        return DECK[0]
    if c.y < -0.6:
        return "bottom"
    if c.y < 0.5:
        return "boot"
    for a, b, f in BANDS:
        if a <= c.x < b:
            return f
    return HULL[0]


DECK = ["deck_teak"]
HULL = ["hull"]


# ------------------------------------------------------------------------------------------------ fittings

def house(x0, x1, y0, h, w, taper=0.0, bevel=0.08, windows=False, z=0.0):
    """a deckhouse: a block with sloped ends (taper: how much the top is shorter at each end)"""
    prism([(x0, y0), (x1, y0), (x1 - taper, y0 + h), (x0 + taper, y0 + h)], z - w / 2, z + w / 2, bevel=bevel)
    if windows:
        with fin("glass"):
            prism([(x1 - taper * 0.35 + 0.02, y0 + h * 0.62), (x1 - taper * 0.15 + 0.02, y0 + h * 0.62),
                   (x1 - taper * 0.18 + 0.02, y0 + h * 0.86), (x1 - taper * 0.38 + 0.02, y0 + h * 0.86)],
                  z - w / 2 + 0.25, z + w / 2 - 0.25, bevel=0.0)
            box((x0 + (x1 - x0) / 2, y0 + h * 0.74, z + w / 2 + 0.01), ((x1 - x0) * 0.7, h * 0.22, 0.04), bevel=0)
            box((x0 + (x1 - x0) / 2, y0 + h * 0.74, z - w / 2 - 0.01), ((x1 - x0) * 0.7, h * 0.22, 0.04), bevel=0)


def funnel(x, y0, h, rx, rz, rake=0.12, cap=True, z=0.0):
    """an oval funnel, raked aft, with a black cap and a dark mouth"""
    rings = []
    n = 20
    for k in range(5):
        t = k / 4
        cx = x - rake * h * t
        rings.append([(cx + rx * math.cos(2 * math.pi * i / n), y0 + h * t, z + rz * math.sin(2 * math.pi * i / n)) for i in range(n)])
    loft(rings, cap=False)
    if cap:
        with fin("dark"):
            cx = x - rake * h
            loft([[(cx + rx * 1.04 * math.cos(2 * math.pi * i / n), y0 + h * (1 - 0.06 + j * 0.06), z + rz * 1.04 * math.sin(2 * math.pi * i / n))
                   for i in range(n)] for j in range(2)], cap=False)
            loft([[(cx + rx * 0.92 * math.cos(2 * math.pi * i / n), y0 + h - 0.3, z + rz * 0.92 * math.sin(2 * math.pi * i / n)) for i in range(n)],
                  [(cx + rx * 0.92 * math.cos(2 * math.pi * i / n), y0 + h + 0.01, z + rz * 0.92 * math.sin(2 * math.pi * i / n)) for i in range(n)]], cap=True)
    return (x - rake * h, y0 + h)


def mast(x, y0, h, r=0.25, yard=None, tripod=False):
    cyly((x, y0 + h / 2, 0), r, h, seg=10, r2=r * 0.6)
    if tripod:
        for s in (-1, 1):
            a = Vector((x - h * 0.22, y0, s * h * 0.14))
            b = Vector((x, y0 + h * 0.7, 0))
            strut(a, b, r * 0.7)
    if yard:
        box((x, y0 + h * 0.78, 0), (0.25, 0.25, yard), bevel=0.0)


def strut(a, b, r):
    d = b - a
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=True, segments=8, radius1=r, radius2=r, depth=d.length)
    q = Vector((0, 0, 1)).rotation_difference(d.normalized())
    bmesh.ops.transform(bm, matrix=Matrix.Translation((a + b) / 2) @ q.to_matrix().to_4x4(), verts=bm.verts)
    return G._obj(bm)


def rail(x0, x1, y, z, h=1.0):
    """guard rails: a thin top bar on stanchions"""
    with fin("steel"):
        box(((x0 + x1) / 2, y + h, z), (x1 - x0, 0.06, 0.06), bevel=0)
        n = max(2, int((x1 - x0) / 2.5))
        for i in range(n + 1):
            box((x0 + (x1 - x0) * i / n, y + h / 2, z), (0.06, h, 0.06), bevel=0)


TURRETS = []          # (x, z) of every main turret: the first is the model's "turret"


def turret(x, y, guns, cal, facing=1, w=None, l=None, h=None, barrel=None, z=0.0, shape="naval"):
    """a gun house on a barbette: guns barrels of calibre cal (m), facing +1 forward / -1 aft"""
    w = w or max(2.4, cal * 26 + guns * cal * 4)
    l = l or w * 1.25
    h = h or max(1.4, cal * 8)
    barrel = barrel or cal * 45
    TURRETS.append((x, z))
    dy = deck_y(x)
    if y - dy > 0.3:                                             # the barbette, down to the deck
        with fin(HULL[0]):
            cyly((x, (y + dy) / 2 + 0.2, z), w * 0.44, y - dy + 0.4, seg=24)
    with grp(("t", x, y, 0.0, z)):
        cyly((x, y + 0.4, z), w * 0.46, 0.8, seg=24)            # the barbette's top ring
        f = facing
        prof = [(-l * 0.5, 0), (l * 0.5, 0), (l * 0.5, h * 0.55), (l * 0.28, h), (-l * 0.5, h)]
        prof = [(x + px * f, y + 0.8 + py) for px, py in prof]
        if f < 0:
            prof = list(reversed(prof))
        prism(prof, z - w / 2, z + w / 2, bevel=min(0.15, h * 0.08))
        if cal >= 0.2:                                              # rangefinder ears on a big turret
            box((x - f * l * 0.3, y + 0.8 + h * 0.75, z), (0.8, 0.7, w + 2.4), bevel=0.1)
        with fin("dark"):
            box((x + f * l * 0.5, y + 0.8 + h * 0.4, z), (0.08, h * 0.55, w * 0.8), bevel=0)    # the gun ports
    tx = x + f * l * 0.5
    ty = y + 0.8 + h * 0.42
    kind = "n" if f > 0 else "a"
    with grp((kind, tx, ty, x, z)):
        for i in range(guns):
            gz = z + (i - (guns - 1) / 2) * max(cal * 5, w / (guns + 0.6))
            if f > 0:
                tube(tx - 0.4, tx + barrel, cal * 1.1, ty, gz, seg=14, r1=cal * 0.8)
                tube(tx - 0.2, tx + cal * 6, cal * 1.7, ty, gz, seg=14)          # the blast bag / sleeve at the port
            else:
                tube(tx - barrel, tx + 0.4, cal * 0.8, ty, gz, seg=14, r1=cal * 1.1)
                tube(tx - cal * 6, tx + 0.2, cal * 1.7, ty, gz, seg=14)
    return (tx, ty)


def mount(x, y, z, cal=0.127, facing=1, shield=True, guns=1):
    """an open or shielded single/twin gun mount (destroyer main guns, secondaries)"""
    return turret(x, y, guns, cal, facing, w=1.8 + guns * 0.8, l=3.2, h=2.2, barrel=cal * 40, z=z) if shield else None


def aa(x, y, z, n=2):
    """a light anti-aircraft gun in a tub"""
    with fin("steel"):
        cyly((x, y + 0.5, z), 1.4, 1.0, seg=14)
    with fin(HULL[0]):
        box((x, y + 1.3, z), (0.8, 0.8, 0.9), bevel=0.05)
        for i in range(n):
            tube(x, x + 2.6, 0.05, y + 1.5, z + (i - (n - 1) / 2) * 0.35, seg=8)


def torpedo_tubes(x, y, n=4, z=0.0, facing=0.0):
    with fin(HULL[0]):
        cyly((x, y + 0.3, z), 1.0, 0.6, seg=14)
        for i in range(n):
            tube(x - 3.5, x + 3.5, 0.3, y + 0.9, z + (i - (n - 1) / 2) * 0.62, seg=10)


def boat(x, y, z, l=8.0, w=2.2):
    with fin("boat"):
        rings = []
        for k in range(7):
            t = k / 6
            ww = w / 2 * (1 - abs(2 * t - 1) ** 2.4) + 0.05
            xx = x - l / 2 + l * t
            rings.append([(xx, y - 0.6 + 0.6 * (1 - abs(math.cos(a))), z + ww * math.sin(a)) for a in [math.pi * (i / 8) for i in range(9)]][::-1]
                         + [(xx, y + 0.0, z - ww)])
        loft(rings, cap=True)


def screws(x, n, B, T, r):
    """the propellers: group "p" turns them with the ship's travel (radians a metre)"""
    zs = [0.0] if n == 1 else [(i - (n - 1) / 2) * B * 0.32 for i in range(n)]
    for z in zs:
        y = -T + r + 0.2
        with grp(("p", 0.0, y, 0.5, z)):
            with fin("bronze"):
                cyly((x, y, z), 0.3, 0.3, seg=8)
                for k in range(3):
                    a = 2 * math.pi * k / 3
                    box((x, y + r * 0.5 * math.cos(a), z + r * 0.5 * math.sin(a)), (0.2, r, r * 0.35), rx=a, bevel=0)
        with fin("bottom"):
            tube(x + 0.3, x + L_SHAFT[0], 0.18, y + 0.0, z, seg=8)
    with fin("bottom"):
        box((x - 1.2, -T * 0.55, 0), (2.4, T * 0.9, 0.25), bevel=0.05)          # the rudder


L_SHAFT = [8.0]


def plane(x, y, z, yaw=0.0, span=12.0, folded=False):
    """a carrier aeroplane parked on deck: fuselage, wings, tail, radial cowling"""
    c, s = math.cos(yaw), math.sin(yaw)

    def P(px, pz):
        return (x + px * c - pz * s, z + px * s + pz * c)
    with fin("plane"):
        L = span * 0.8
        rings = []
        for k in range(7):
            t = k / 6
            r = 0.75 * (1 - abs(2 * t - 0.7) ** 2) + 0.15
            px, pz = P(-L / 2 + L * t, 0)
            rings.append([(px, y + 1.3 + r * math.sin(2 * math.pi * i / 8), pz + r * math.cos(2 * math.pi * i / 8)) for i in range(8)])
        loft(rings)
        half = span / 2 * (0.4 if folded else 1)
        for side in (-1, 1):
            a = P(L * 0.12, 0)
            b = P(L * 0.12, side * half)
            prism([(0, 0), (0, 0)], 0, 0) if False else None
            o = box(((a[0] + b[0]) / 2, y + 1.0, (a[1] + b[1]) / 2), (2.2, 0.18, half), rz=0, ry=-yaw, bevel=0.03)
        tx, tz = P(-L / 2 + 0.6, 0)
        box((tx, y + 1.8, tz), (1.2, 0.12, 4.0), ry=-yaw, bevel=0.02)
        box((tx, y + 2.3, tz), (1.4, 1.4, 0.12), ry=-yaw, bevel=0.02)
        with fin("dark"):
            nx, nz = P(L / 2 + 0.1, 0)
            cyly((nx, y + 1.3, nz), 0.7, 0.2, seg=12) if False else None
            box((nx, y + 1.3, nz), (0.3, 1.4, 1.4), ry=-yaw, bevel=0.2)


# ------------------------------------------------------------------------------------------------ the classes
#
# Each class is built from a style dict p (empty: the generic design). The cultures' designs (CULTURES, below) change
# the layout - turrets, funnels, towers, masts, secondaries - and the paint, but keep the hull's length, beam and
# midships freeboard and the bridge where the generic design has it, so the game's hitboxes, crew stations and
# deck heights (index.json, from the generic model) still fit every culture's ship.

def strut_line(a, b, r):
    return strut(Vector(a), Vector(b), r)


def cage(x, y0, h, r, n=10):
    """a lattice (cage) mast: two sets of struts twisting opposite ways, hooped at intervals"""
    with fin("steel"):
        for k in range(n):
            for sgn in (-1, 1):
                a0 = 2 * math.pi * k / n
                a1 = a0 + sgn * 1.1
                rb, rt = r, r * 0.55
                strut_line((x + rb * math.cos(a0), y0, rb * math.sin(a0)), (x + rt * math.cos(a1), y0 + h, rt * math.sin(a1)), 0.07)
        for j in range(1, 5):
            t = j / 5
            rr = r * (1 - 0.45 * t)
            for k in range(n):
                a0, a1 = 2 * math.pi * k / n, 2 * math.pi * (k + 1) / n
                strut_line((x + rr * math.cos(a0), y0 + h * t, rr * math.sin(a0)), (x + rr * math.cos(a1), y0 + h * t, rr * math.sin(a1)), 0.06)
    with fin("hull_light"):                                       # the spotting top
        cyly((x, y0 + h + 1.0, 0), r * 0.75, 2.0, seg=12)
    return y0 + h + 2.0


def masts(specs, base):
    for m in specs:
        x, yr, h, kind = m[:4]
        y0 = base + yr
        with fin("steel"):
            if kind == "cage":
                cage(x, y0, h, max(1.6, h * 0.11))
            elif kind == "fighting":                              # a pole mast with a round fighting top
                mast(x, y0, h, r=max(0.3, h * 0.02), yard=h * 0.35)
                with fin("hull_light"):
                    cyly((x, y0 + h * 0.72, 0), max(1.2, h * 0.075), max(1.0, h * 0.06), seg=14)
            else:
                mast(x, y0, h, r=max(0.2, h * 0.015), yard=h * 0.4, tripod=kind == "tripod")


# towers: levels of (length, width, height, kind) - kind "w" is the bridge (windows), "p" adds an overhanging platform.
# Levels below the bridge are stretched so the bridge's windows sit at the crew station's eye height.
TOWERS = {
    "block": [(30, 16, 5, ""), (18, 11, 6, ""), (11, 8, 6, ""), (7, 6, 3.5, "w"), (4, 4, 3, "")],
    "mack": [(20, 12, 5, ""), (12, 8, 7, ""), (8, 6, 7, ""), (7, 5.5, 3.5, "w"), (3.5, 3.5, 4, "")],
    "pagoda": [(24, 14, 4, "p"), (14, 10, 3, "p"), (13, 9, 3, "p"), (12, 8, 3, "p"), (11, 7, 3, "p"), (9, 7, 3.5, "w"),
               (7, 6, 2.6, "p"), (5, 5, 2.4, "")],
    "dome": [(26, 14, 5, ""), (16, 10, 6, ""), (10, 8, 6, ""), (8, 7, 3.5, "w")],
    "cyl": [(12, 12, 5, "c"), (9, 9, 6, "c"), (7, 7, 6, "c"), (6, 6, 3.5, "cw"), (4, 4, 3, "c")],
    "tripod": [(24, 13, 5, ""), (16, 10, 4, ""), (9, 8, 3.5, "w")],
    "pole": [(16, 11, 4, ""), (12, 9, 4, ""), (8, 7, 4, ""), (10, 9, 3.5, "w")],
    "cage": [(22, 12, 4, ""), (14, 10, 4, ""), (10, 8, 3.5, "w")],
}


def tower(kind, xc, y0, sx, crew_y):
    lv = TOWERS[kind]
    below = 0.0
    for l, w, h, k in lv:
        if "w" in k: break
        below += h
    sy = max(0.25, (crew_y - 2 * sx - y0) / below) if below else 1.0
    y = y0
    on = False
    for l, w, h, k in lv:
        on = on or "w" in k
        hh = h * (sx if on else sy)
        if "c" in k:                                              # round levels (the Italian tower)
            cyly((xc, y + hh / 2, 0), l * sx / 2, hh, seg=20)
            if "w" in k:
                with fin("glass"):
                    cyly((xc, y + hh * 0.72, 0), l * sx / 2 + 0.03, hh * 0.24, seg=20)
            box((xc, y + hh, 0), (2.5 * sx, 0.3 * sx, l * sx + 5 * sx), bevel=0.02)       # bridge wings
        else:
            house(xc - l * sx / 2, xc + l * sx / 2, y, hh, w * sx, taper=min(1.5, l * 0.08) * sx, windows="w" in k)
            if "p" in k:
                box((xc, y + hh, 0), (l * sx + 1.6 * sx, 0.25 * sx, w * sx + 2.6 * sx), bevel=0.02)
        y += hh
    if kind == "dome":                                            # the German rangefinder cupola
        cyly((xc, y + 1.0 * sx, 0), 2.4 * sx, 2.0 * sx, seg=18)
        sphere((xc, y + 2.0 * sx, 0), 2.4 * sx, seg=18)
        box((xc, y + 2.0 * sx, 0), (1.0 * sx, 0.9 * sx, 10 * sx), bevel=0.1)
        y += 4.4 * sx
    elif kind == "pagoda":                                        # the director and its rangefinder arms
        box((xc, y + 0.8 * sx, 0), (1.2 * sx, 1.2 * sx, 13 * sx), bevel=0.1)
        house(xc - 2 * sx, xc + 2 * sx, y + 1.4 * sx, 2.4 * sx, 3.5 * sx)
        y += 3.8 * sx
    elif kind == "tripod":                                        # a tripod foremast with its spotting top
        with fin("steel"):
            mast(xc - 2 * sx, y, 18 * sx, r=0.45 * sx, yard=10 * sx, tripod=True)
        house(xc - 4 * sx, xc + 2 * sx, y + 15 * sx, 3.2 * sx, 5 * sx, windows=True)
        y += 18 * sx
    elif kind == "pole":                                          # conning tower and a pole foremast with a fighting top
        cyly((xc + 4 * sx, y0 + 2.5 * sx, 0), 2.2 * sx, 5 * sx, seg=16)
        masts([(xc - 5 * sx, 0, 28 * sx, "fighting")], y)
        y += 28 * sx
    elif kind == "cage":
        y = cage(xc - 3 * sx, y, 26 * sx, 3.2 * sx)
    return y


def battery(specs, cal, lift, step, h=None, flat=None, small=False, raised=None):
    """main guns from (x, superfiring steps, guns, facing[, z]); wing turrets (z != 0), and turrets standing on the
    raised midships deck (raised = (x0, x1)), stand at flat"""
    for s in specs:
        x, sf, guns, facing = s[:4]
        z = s[4] if len(s) > 4 else 0.0
        up = flat is not None and (z or (raised and raised[0] < x < raised[1]))
        y = (flat + 0.2 if up else deck_y(x) + lift) + sf * step
        if small:
            mount(x, y, z, cal=cal, facing=facing, guns=guns)
        else:
            turret(x, y, guns, cal, facing, h=h, z=z)


def secondaries(specs, y):
    for s in specs:
        x, z, guns, cal = s[:4]
        facing = s[4] if len(s) > 4 else (1 if x > 0 else -1)
        if guns >= 3:
            turret(x, y, guns, cal, facing, z=z)
        else:
            mount(x, y, z, cal=cal, facing=facing, guns=guns)


def casemates(xs, B, below=1.8):
    """old-style secondary guns in casemates along both sides of the hull, barrels trained forward"""
    for x in xs:
        y = deck_y(x) - below
        for s in (-1, 1):
            z = s * (B / 2 - 0.2)
            with fin("hull"):
                box((x, y, z), (3.2, 2.2, 1.2), bevel=0.2)
            with fin("dark"):
                tube(x, x + 6.0, 0.08, y + 0.2, z + s * 0.3, seg=8)


def deck_stripes(x0, x1, B):
    """the Regia Marina's red and white air-recognition stripes across the forecastle"""
    k = 0
    x = x0
    while x < x1:
        with fin("red" if k % 2 == 0 else "white"):
            box((x, deck_y(x) + 0.06, 0), (1.8, 0.06, B * 0.62), ry=0.55, bevel=0)
        x += 2.4
        k += 1


def curved_funnel(x, y, z, R=3.5, r=1.4, side=1):
    """a funnel trunked out through the ship's side and down toward the sea (the Japanese carriers')"""
    rings = []
    n = 16
    for j in range(9):
        a = math.pi / 2 * j / 8
        cz = z + side * R * math.sin(a)
        cy = y - R * (1 - math.cos(a))
        N2 = (0.0, math.cos(a), side * math.sin(a))
        rings.append([(x + r * math.cos(2 * math.pi * i / n), cy + r * math.sin(2 * math.pi * i / n) * N2[1],
                       cz + r * math.sin(2 * math.pi * i / n) * N2[2]) for i in range(n)])
    loft(rings, cap=False)


def funnels(specs, base):
    out = None
    for f in specs:
        x, h, rx, rz = f[:4]
        rk = f[4] if len(f) > 4 else 0.12
        z = f[5] if len(f) > 5 else 0.0
        with fin("funnel"):
            top = funnel(x, base, h, rx, rz, rake=rk, z=z)
        out = out or top
    return out


def battleship(p):
    L, B, T = 250.0, 33.0, 10.0
    HULL[0] = "hull"; DECK[0] = p.get("deck", "deck_teak")
    hp = dict(Fb=13.5, Fm=9.5, Fs=8.0, entrance=0.33, run=0.27, rake=10, flare=0.24, stern="transom", box=0.08)
    hp.update(p.get("hull", {}))
    hull(L, B, T, **hp)
    D = 9.5
    S = D + 3.5
    crew = (31.5, D + 22.5, 0)
    with fin("hull_light"):
        c0, c1, cw = p.get("citadel", (-40, 46, 22))
        house(c0, c1, D, 3.5, cw)
        tower(p.get("tower", "block"), 31, S, 1.0, crew[1])
        ax = p.get("aft", (-36, -14))
        if ax:
            house(ax[0], ax[1], S, 5.0, 12, taper=1.5)
            house(ax[0] + 4, ax[1] - 6, S + 5.0, 3.2, 6, taper=0.8, windows=True)
    chim = funnels(p.get("funnels", [(0, 14, 5.0, 3.8, 0.1)]), S)
    masts(p.get("masts", [(10, 5, 30, "tripod"), (-26, 8.2, 16, "pole")]), S)
    battery(p.get("turrets", [(84, 0, 3, 1), (64, 1, 3, 1), (-62, 0, 3, -1)]), p.get("cal", 0.406), 1.2, 4.4, h=3.4, flat=S,
            raised=(c0, c1))
    secondaries(p.get("sec", [(xx, zz, 2, 0.127) for xx in (30, 14, -2, -18) for zz in (9.6, -9.6)]), S)
    if p.get("casemates"):
        casemates(p["casemates"], B)
    for xx in p.get("aa", (40, 22, 6, -10, -30)):
        aa(xx, S, 12.5); aa(xx, S, -12.5)
    px = p.get("plane", -100)
    if px is not None:
        with fin("dark"):
            box((px, deck_y(px) + 0.6, 0), (14, 0.6, 1.4), bevel=0.05)
        plane(px, deck_y(px) + 0.3, 0, span=11)
    if p.get("stripes"):
        deck_stripes(*p["stripes"], B)
    boat(-6, S, 13.5, l=11, w=3.0); boat(-6, S, -13.5, l=11, w=3.0)
    rail(-122, 100, D, B / 2 - 0.5); rail(-122, 100, D, -B / 2 + 0.5)
    L_SHAFT[0] = 20; screws(-L / 2 + 12, 4, B, T, 2.8)
    return dict(label="Battleship", L=L, crew=[crew], chimney=[chim], hit=D + 24)


def cruiser(p):
    L, B, T = 182.0, 18.8, 6.4
    HULL[0] = "hull"; DECK[0] = p.get("deck", "deck_teak")
    hp = dict(Fb=10.5, Fm=7.5, Fs=6.5, entrance=0.36, run=0.28, rake=8, flare=0.28, stern="transom", box=0.1)
    hp.update(p.get("hull", {}))
    hull(L, B, T, **hp)
    D = 7.5
    S = D + 3.5
    crew = (37, D + 11.0, 0)
    with fin("hull_light"):
        mid = p.get("mid", (-30, 20, 13))
        if mid:
            house(mid[0], mid[1], D, 3.5, mid[2])
        tower(p.get("tower", "block"), 37, D + 1.5, 0.7, crew[1])
        ax = p.get("aft", (-44, -32))
        if ax:
            house(ax[0], ax[1], D, 3.0, 8)
    chim = funnels(p.get("funnels", [(12, 9, 3.0, 2.0), (-6, 8.5, 3.0, 2.0)]), S)
    masts(p.get("masts", [(22, 0, 20, "tripod"), (-26, 0, 14, "pole")]), S)
    battery(p.get("turrets", [(66, 0, 3, 1), (54, 1, 3, 1), (-56, 1, 3, -1), (-68, 0, 3, -1)]), p.get("cal", 0.152), 0.3, 2.6,
            flat=S)
    secondaries(p.get("sec", [(xx, zz, 2, 0.127) for xx in (8, -14) for zz in (5.2, -5.2)]), S)
    if p.get("casemates"):
        casemates(p["casemates"], B, below=1.4)
    for xx in p.get("aa", (26, -26)):
        aa(xx, S, 6.2); aa(xx, S, -6.2)
    if p.get("tubes"):
        for tx in p["tubes"]:
            torpedo_tubes(tx, D, n=3, z=5.5); torpedo_tubes(tx, D, n=3, z=-5.5)
    px = p.get("plane", -22)
    if px is not None:
        with fin("dark"):                                       # the aircraft catapult
            box((px, S + 0.4, 0), (18, 0.6, 1.4), bevel=0.05)
        plane(px, S + 0.1, 0, yaw=0.0, span=11)
    if p.get("flight_deck"):                                     # the Swedish aircraft cruiser's after deck
        a, b = p["flight_deck"]
        with fin("deck_steel"):
            box(((a + b) / 2, deck_y((a + b) / 2) + 1.2, 0), (b - a, 0.4, B * 0.8), bevel=0.05)
        for k in range(3):
            plane(a + 8 + k * 12, deck_y(a + 8 + k * 12) + 1.4, (k % 2 - 0.5) * 6, span=11, folded=True)
    if p.get("stripes"):
        deck_stripes(*p["stripes"], B)
    boat(-2, S, 7.0, l=9, w=2.6); boat(-2, S, -7.0, l=9, w=2.6)
    rail(-88, 70, D, B / 2 - 0.4); rail(-88, 70, D, -B / 2 + 0.4)
    L_SHAFT[0] = 14; screws(-L / 2 + 9, 4, B, T, 2.2)
    return dict(label="Light cruiser", L=L, crew=[crew], chimney=[chim], hit=D + 13)


def destroyer(p):
    L, B, T = 114.0, 11.9, 4.0
    HULL[0] = "hull"; DECK[0] = p.get("deck", "deck_steel")
    hp = dict(Fb=7.2, Fm=4.6, Fs=4.2, entrance=0.38, run=0.3, rake=5, flare=0.3, stern="transom", box=0.12)
    hp.update(p.get("hull", {}))
    hull(L, B, T, **hp)
    D = 4.6
    crew = (22, D + 5.0, 0)
    with fin("hull_light"):
        tower(p.get("tower", "block"), 22, D + 1.2, 0.42, crew[1])
        for h0, h1, hh, w in p.get("houses", [(-8, 10, 2.6, 6.5), (-30, -20, 2.4, 5.5)]):
            house(h0, h1, D, hh, w)
    chim = funnels(p.get("funnels", [(8, 6.5, 2.0, 1.4), (-2, 6.0, 1.9, 1.35)]), D + 2.6)
    masts(p.get("masts", [(12, 7.4, 14, "tripod")]), D)
    battery(p.get("guns", [(38, 0, 1, 1), (31, 1, 1, 1), (-36, 1, 1, -1), (-46, 0, 1, -1)]), p.get("cal", 0.127), 0.5, 1.8,
            small=not p.get("gunhouses"), h=2.0)
    for tx, n in p.get("tubes", [(-12, 5)]):
        torpedo_tubes(tx, D, n=n)
    for xx, zz, yy in p.get("aa", [(-17, 3.6, 0), (-17, -3.6, 0), (4, 3.2, 2.6), (4, -3.2, 2.6)]):
        aa(xx, D + yy, zz)
    with fin("dark"):
        box((-52, D + 0.5, 3.2), (4, 1.0, 1.2), bevel=0.1)          # depth-charge racks
        box((-52, D + 0.5, -3.2), (4, 1.0, 1.2), bevel=0.1)
    if p.get("stripes"):
        deck_stripes(*p["stripes"], B)
    boat(0, D + 2.4, 4.6, l=7.5, w=2.0)
    rail(-56, 40, D, B / 2 - 0.4, 1.0); rail(-56, 40, D, -B / 2 + 0.4, 1.0)
    L_SHAFT[0] = 9; screws(-L / 2 + 6, 2, B, T, 1.6)
    return dict(label="Destroyer", L=L, crew=[crew], chimney=[chim], hit=D + 8)


def carrier(p):
    L, B, T = 250.0, 28.0, 8.0
    HULL[0] = "hull"; DECK[0] = "deck_steel"
    hull(L, B, T, Fb=14.0, Fm=11.0, Fs=10.5, entrance=0.34, run=0.26, rake=10, flare=0.4, stern="transom", box=0.1)
    D = 11.0
    FD = 17.0                                                     # the flight deck
    with fin("hull"):
        house(-112, 110, D, FD - D - 0.6, B - 2, taper=0)          # the hangar
        for xx in range(-104, 108, 16):                             # supports under the overhangs
            box((xx, D + 1, 0), (1.0, 2, B + 3), bevel=0)
        if p.get("closed_bow"):                                     # a hurricane bow: the hull carried up to the flight deck
            prism([(104, D), (121, D + 1.5), (124, FD - 0.6), (104, FD - 0.6)], -B / 2 + 2.5, B / 2 - 2.5, bevel=0.1)
    with fin("deck_flight"):
        prism([(-125, FD - 0.6), (118, FD - 0.6), (124, FD), (-125, FD)], -17, 17, bevel=0.1)
    with fin("white"):                                             # deck markings: centre line and the round-downs' stripes
        box((0, FD + 0.02, 0), (220, 0.02, 0.5), bevel=0)
        for xx in (-118, 112):
            box((xx, FD + 0.02, 0), (1.2, 0.02, 30), bevel=0)
        for xx in (-70, 0, 70):                                     # the lifts' outlines
            for dz in (-6, 6):
                box((xx, FD + 0.02, dz), (14, 0.02, 0.3), bevel=0)
            for dx in (-7, 7):
                box((xx + dx, FD + 0.02, 0), (0.3, 0.02, 12), bevel=0)
    if p.get("hinomaru"):                                          # the red disc forward on the flight deck
        with fin("red"):
            cyly((95, FD + 0.03, 0), 4.5, 0.04, seg=24)
    isl = p.get("island", "essex")
    chim = None
    with fin("hull_light"):
        if isl == "small":                                         # a small island (the Japanese carriers')
            house(14, 34, FD, 5.0, 5.0, taper=1.2, z=15.0)
            house(18, 30, FD + 5.0, 4.5, 4.5, taper=0.8, windows=True, z=15.0)
        elif isl == "long":                                        # a long island with two funnels (a converted liner)
            house(-2, 46, FD, 5.5, 6.5, taper=1.5, z=15.0)
            house(14, 34, FD + 5.5, 4.5, 5.5, taper=1.0, windows=True, z=15.0)
            house(18, 28, FD + 10.0, 3.0, 4.0, taper=0.5, z=15.0)
        else:
            house(10, 40, FD, 6.0, 7, taper=1.5, z=15.0)
            house(14, 34, FD + 6, 4.5, 6, taper=1.0, windows=True, z=15.0)
            house(18, 28, FD + 10.5, 3.0, 4.5, taper=0.5, z=15.0)
            if isl == "dome":
                sphere((23, FD + 14.0, 15.0), 2.2, seg=16)
    for f in p.get("funnels", [(24, 13.5, 7, 3.2, 2.0, 0.18)]):
        x, yr, h, rx, rz, rk = f
        with fin("funnel"):
            t = funnel(x, FD + yr, h, rx, rz, rake=rk, z=15.0)
        chim = chim or t
    if p.get("down_funnels"):                                      # funnels trunked out of the starboard side, pointing down
        with fin("funnel"):
            for x in p["down_funnels"]:
                curved_funnel(x, D + 2.5, B / 2 - 0.5, R=3.0, r=1.5, side=1)
        chim = chim or (p["down_funnels"][0], D - 1.0)
    with fin("steel"):
        mk = p.get("mast", "pole")
        if mk == "tripod":
            for s in (-1, 1):
                strut(Vector((30, FD + 10.5, 15.0 + s * 1.5)), Vector((32, FD + 25.0, 15.0)), 0.18)
        cyly((32, FD + 13.5 + 6, 15.0), 0.35, 12, seg=8, r2=0.2)
    for xx in (90, 50, -40, -90):
        for zz in (15.5, -15.5):
            mount(xx, D + 1.0, zz, cal=0.127, facing=1 if xx > 0 else -1, guns=2)
    for xx in (100, 70, 20, -20, -60, -100):
        aa(xx, FD - 1.2, -17.8); aa(xx, FD - 1.2, 17.8) if abs(xx - 25) > 20 else None
    for row in range(4):                                           # the air group spotted aft, wings folded
        for col in range(3):
            plane(-60 - row * 13, FD, (col - 1) * 9.5, yaw=0.0, span=12, folded=True)
    plane(40, FD, -6, yaw=0.0, span=12, folded=False)
    rail(-125, 124, FD, 17, 0.9); rail(-125, 124, FD, -17, 0.9)
    L_SHAFT[0] = 18; screws(-L / 2 + 12, 4, B, T, 2.6)
    return dict(label="Aircraft carrier", L=L, crew=[(24, FD + 8.5, 15.0)], chimney=[chim], hit=FD + 16, flight_deck=FD)


def submarine(p):
    L, B, T = 67.1, 6.2, 4.8
    HULL[0] = "hull_dark"; DECK[0] = "hull_dark"
    hull(L, B, T, Fb=1.6, Fm=1.2, Fs=0.9, entrance=0.35, run=0.4, rake=3, flare=0.0, stern="cruiser", box=0.5, keel_rise=0.5)
    with fin("deck_teak"):
        prism([(-30, 1.2), (31, 1.3), (32.5, 1.6), (-31, 1.0)], -1.3, 1.3, bevel=0.05)          # the wooden casing deck
    tw = p.get("tower", "uboat")
    with fin("hull_dark"):
        x0, x1, hh = {"uboat": (-6, 6, 4.6), "fleet": (-7, 7, 5.6), "long": (-9, 7, 4.8), "tall": (-5, 5, 6.2),
                      "stepped": (-7, 6, 5.0)}[tw]
        rings = []                                                   # the conning tower, streamlined
        for k in range(9):
            t = k / 8
            xx = x0 + (x1 - x0) * t
            w = 1.6 * math.sqrt(max(0.0, 1 - (2 * t - 1) ** 4)) + 0.05
            h = hh if 0.1 < t < 0.85 else hh - 0.8
            if tw == "stepped" and t < 0.45: h = hh - 1.6
            rings.append([(xx, 1.2, -w), (xx, 1.2 + h, -w * 0.9), (xx, 1.2 + h, w * 0.9), (xx, 1.2, w)])
        loft(rings)
        plat = 1.2 + hh - 1.8                                         # the AA platform aft of the tower ("Wintergarten")
        box((x0 - 2.5, plat, 0), (5, 0.4, 3.2), bevel=0.05)
        box((x0 - 2.5, (1.2 + plat) / 2, 0), (3.5, plat - 1.2, 1.6), bevel=0.05)
        if tw == "long":                                             # the aircraft hangar forward of the tower
            tube(7, 17, 1.5, 2.8, 0, seg=16)
            with fin("dark"):
                box((24, 1.9, 0), (14, 0.4, 0.8), bevel=0.05)        # the catapult on the foredeck
    top = 1.2 + hh
    with fin("steel"):
        if tw == "fleet":                                            # periscope shears
            for s in (-1, 1):
                strut(Vector((-2, top, s * 0.6)), Vector((0, top + 5.0, 0)), 0.12)
        cyly((0.5, top + 3.2, 0), 0.15, 5.0, seg=8)                  # periscopes
        cyly((-1.0, top + 2.6, 0), 0.12, 4.0, seg=8)
        rail(x0 - 5, x0, plat + 0.2, 1.5, 0.9); rail(x0 - 5, x0, plat + 0.2, -1.5, 0.9)
    for g in p.get("guns", [(10, 0.088, 1)]):
        x, cal, n = g
        if cal >= 0.15:                                              # Surcouf's twin 203 mm turret
            turret(x, 1.6, n, cal, 1, h=2.0)
        else:
            mount(x, 1.4, 0, cal=cal, facing=1 if x > 0 else -1, guns=n)
    aa(x0 - 3, plat + 0.2, 0, n=1)
    with fin("hull_dark"):                                            # hydroplanes
        box((29, -1.2, 0), (2, 0.15, 9), bevel=0.03)
        box((-31, -2.5, 0), (2, 0.15, 8), bevel=0.03)
    L_SHAFT[0] = 5; screws(-L / 2 + 3, 2, B, T, 0.8)
    return dict(label="Submarine", L=L, crew=[(0, 6.2, 0)], chimney=None, hit=5.8, submarine=True)


def landing(p):
    L, B, T = 100.0, 15.2, 2.4
    HULL[0] = "hull"; DECK[0] = "deck_steel"
    hull(L, B, T, Fb=6.5, Fm=6.0, Fs=6.0, entrance=0.14, run=0.18, rake=2, flare=0.0, stern="transom", box=0.03, keel_rise=0.3)
    D = 6.0
    with fin("hull"):                                               # the bow doors (two leaves) and the ramp behind
        for s in (-1, 1):
            box((47.6, 3.2, s * 2.6), (1.4, 5.6, 5.0), rz=0, bevel=0.2)
    with fin("dark"):
        box((48.35, 3.2, 0), (0.1, 5.0, 0.2), bevel=0)             # the seam
    with fin("hull_light"):
        house(-48, -26, D, 3.0, 13)
        house(-44, -30, D + 3.0, 3.0, 9, taper=0.8)
        house(-41, -33, D + 6.0, 2.6, 6, taper=0.6, windows=True)
    with fin("deck_steel"):                                         # the hatch to the tank deck and lorries on deck
        box((10, D + 0.25, 0), (12, 0.5, 6), bevel=0.05)
    with fin("olive"):
        for xx in (30, 20, -2, -14):
            box((xx, D + 1.4, 3), (6.2, 2.6, 2.4), bevel=0.2)
            box((xx, D + 1.4, -3), (6.2, 2.6, 2.4), bevel=0.2)
    for s in (-1, 1):                                                # landing craft in davits
        boat(-10, D + 3.0, s * 8.2, l=11, w=3.2)
        boat(8, D + 3.0, s * 8.2, l=11, w=3.2)
    with fin("steel"):
        mast(-36, D + 8.6, 8, r=0.2, yard=4)
    aa(42, D, 0, n=2); aa(-24, D + 3.0, 5.0); aa(-24, D + 3.0, -5.0)
    rail(-50, 48, D, B / 2 - 0.3); rail(-50, 48, D, -B / 2 + 0.3)
    L_SHAFT[0] = 7; screws(-L / 2 + 4, 2, B, T, 1.0)
    return dict(label="Tank landing ship", L=L, crew=[(-37, D + 7.0, 0)], chimney=[(-30, D + 6.0)], hit=D + 9, ramp=[49.5, 0.0])


def ramp(hinge_x, y0, w, h, opened, t=0.14):
    """a bow ramp hinged at its foot (hinge_x, y0): up, it closes the bow; down, it lies forward and down onto the beach"""
    a = math.radians(-110 if opened else 0)                      # turned about its hinge from upright
    ux, uy = -math.sin(a), math.cos(a)                           # along the ramp from the hinge
    nx, ny = -math.cos(a), -math.sin(a)                          # its inner face (aft when closed, up when down)
    with fin("hull"):
        box((hinge_x + ux * h / 2 + nx * t / 2, y0 + uy * h / 2 + ny * t / 2, 0), (t, h, w), rz=a, bevel=0.03)
    with fin("steel"):                                            # cleats across its inner face (the men's footing)
        for i in range(1, 6):
            k = i / 6 * h
            box((hinge_x + ux * k + nx * (t + 0.03), y0 + uy * k + ny * (t + 0.03), 0), (0.05, 0.05, w * 0.92), rz=a, bevel=0)


def craft_hull(L, B, bottom_aft, bottom_fwd, deck, gunwale, bow_rise=1.3, wall=0.15):
    """a flat-bottomed landing craft: a bottom slab whose forefoot sweeps up to the ramp, two side walls and the well
    deck between them (open to the sky)"""
    xs, xb = -L / 2, L / 2
    with fin("bottom"):
        prism([(xs, bottom_aft), (xb - bow_rise, bottom_fwd), (xb, deck - 0.1), (xb, 0.0), (xs, 0.0)], -B / 2, B / 2, bevel=0.06)
    with fin("hull"):
        prism([(xs, -0.02), (xb, -0.02), (xb, deck), (xs, deck)], -B / 2, B / 2, bevel=0.04)
        for s in (-1, 1):
            prism([(xs, deck), (xb, deck), (xb, gunwale + 0.1), (xs, gunwale)], s * (B / 2 - wall), s * B / 2, bevel=0.03)
    with fin("dark"):                                             # a rubbing strake along each side
        for s in (-1, 1):
            box((0, gunwale - 0.25, s * (B / 2 + 0.04)), (L * 0.96, 0.12, 0.08), bevel=0)


def lcvp(p, opened=False):
    """LCVP (the Higgins boat): 11 m of plywood with a steel bow ramp, 36 men or a jeep in the well, a coxswain and two
    .30 calibre machine guns aft"""
    L, B = 10.97, 3.29
    HULL[0] = "hull"; DECK[0] = "deck_teak"
    D, G_ = 0.25, 1.25
    craft_hull(L, B, -0.9, -0.7, D, G_, bow_rise=1.4)
    with fin("deck_teak"):                                        # the well deck's plywood floor
        box((0.3, D + 0.02, 0), (L - 2.6, 0.04, B - 0.3), bevel=0)
    with fin("deck_steel"):                                       # the after deck over the engine, the coxswain's flat
        prism([(-L / 2, D), (-L / 2 + 2.3, D), (-L / 2 + 2.3, 1.0), (-L / 2, 1.0)], -B / 2 + 0.15, B / 2 - 0.15, bevel=0.03)
    with fin("steel"):                                            # the coxswain's armoured screen and the wheel
        box((-L / 2 + 1.6, 1.45, 0.75), (0.08, 0.9, 1.1), bevel=0.02)
        cyly((-L / 2 + 1.3, 1.35, 0.75), 0.22, 0.05, seg=12)
    for s in (-1, 1):                                             # the gun tubs and their .30s
        with fin("steel"):
            cyly((-L / 2 + 1.2, 1.25, s * 1.15), 0.42, 0.5, seg=12)
        with fin("dark"):
            box((-L / 2 + 1.2, 1.65, s * 1.15), (0.25, 0.12, 0.12), bevel=0)
            tube(-L / 2 + 1.2, -L / 2 + 2.2, 0.025, 1.7, s * 1.15, seg=6)
    ramp(L / 2 - 0.05, D, 2.2, 1.75, opened)
    with fin("hull"):                                             # the bow's square shoulders either side of the ramp
        for s in (-1, 1):
            box((L / 2 - 0.12, (D + G_) / 2 + 0.1, s * 1.38), (0.25, G_ - D + 0.2, 0.55), bevel=0.03)
    # seats: the coxswain at the wheel, then the men in the well, three abreast, front rank first
    crew = [(-L / 2 + 1.3, 1.0, 0.5)]
    for r in range(12):
        for c in (-0.95, 0.0, 0.95):
            crew.append((3.9 - r * 0.62, D + 0.05, c))
    return dict(label="LCVP (Higgins boat)", L=L, crew=crew, chimney=None, hit=G_, ramp=[L / 2, D], beach=True, scale=1.0)


def lct(p, opened=False):
    """LCT Mk 5: a 36 m self-propelled steel lighter, an open tank deck for four or five tanks, a ramp at the bow and
    the wheelhouse, two 20 mm Oerlikons and the galley stack aft"""
    L, B = 35.8, 9.9
    HULL[0] = "hull"; DECK[0] = "deck_steel"
    D, G_ = 0.8, 2.4
    craft_hull(L, B, -1.2, -0.6, D, G_, bow_rise=3.0, wall=0.35)
    with fin("deck_steel"):                                       # the tank deck
        box((1.0, D + 0.02, 0), (L - 7.0, 0.04, B - 0.8), bevel=0)
    with fin("hull"):                                             # the stern deckhouse across the after end
        prism([(-L / 2, D), (-L / 2 + 6.5, D), (-L / 2 + 6.5, 3.2), (-L / 2, 3.2)], -B / 2, B / 2, bevel=0.05)
    with fin("hull_light"):                                       # the wheelhouse on top, offset to starboard
        house(-L / 2 + 1.0, -L / 2 + 4.0, 3.2, 2.2, 2.6, taper=0.2, windows=True, z=2.2)
    with fin("dark"):
        cyly((-L / 2 + 2.0, 4.6, -2.6), 0.25, 2.8, seg=10)       # the galley stack
    for s in (-1, 1):
        aa(-L / 2 + 5.0, 3.2, s * 3.6, n=1)
    with fin("steel"):
        mast(-L / 2 + 3.0, 5.4, 4.5, r=0.12, yard=2.0)
    for s in (-1, 1):                                             # bollards and the kedge anchor winch aft
        with fin("steel"):
            cyly((L / 2 - 2.5, G_ + 0.25, s * (B / 2 - 0.2)), 0.2, 0.5, seg=10)
    with fin("dark"):
        cyly((-L / 2 + 0.6, 3.6, 0), 0.5, 0.8, seg=12)
    ramp(L / 2 - 0.15, D, 7.6, 3.4, opened, t=0.25)
    with fin("hull"):
        for s in (-1, 1):
            box((L / 2 - 0.3, (D + G_) / 2 + 0.2, s * (B / 2 - 0.85)), (0.6, G_ - D + 0.4, 1.4), bevel=0.04)
    rail(-L / 2 + 0.5, -L / 2 + 6.3, 3.2, B / 2 - 0.2); rail(-L / 2 + 0.5, -L / 2 + 6.3, 3.2, -B / 2 + 0.2)
    L_SHAFT[0] = 3; screws(-L / 2 + 1.2, 3, B, 1.2, 0.5)
    return dict(label="LCT Mk 5 (tank landing craft)", L=L, crew=[(-L / 2 + 2.5, 4.4, 2.2)], chimney=[(-L / 2 + 2.0, 6.0)],
                hit=G_, ramp=[L / 2, D], beach=True, scale=1.0)


SHIPS = {"submarine": submarine, "destroyer": destroyer, "cruiser": cruiser, "battleship": battleship, "carrier": carrier,
         "landing": landing, "lcvp": lcvp, "lcvp_open": lambda p: lcvp(p, True), "lct": lct, "lct_open": lambda p: lct(p, True)}
GENERIC_ONLY = {"landing", "lcvp", "lcvp_open", "lct", "lct_open"}


# ------------------------------------------------------------------------------------------------ the cultures
#
# Paint: "pal" renames the generic finishes (hull, hull_light, funnel, deck_*) to the culture's own colours
# (tools/gen_naval_textures.py); "bands" paints stretches of the hull's side (the Kriegsmarine's Baltic stripes).
# Layouts follow a well-known ship of each navy in the war years, simplified; navies that had no ship of a class get a
# plausible design in their style. The landing ship stays generic.

def _pal(c, deck=None, funnel=None, sub=None):
    p = {"hull": "hull_" + c, "hull_light": "hull_light_" + c, "funnel": funnel or "hull_light_" + c}
    if deck: p.update(deck)
    if sub: p["hull_dark"] = sub
    return p


CULTURES = {
    # United States: Iowa, Cleveland, Fletcher, Essex, Gato; Measure 21 navy blue and deck blue
    "anglo_american": dict(
        pal=_pal("anglo_american", {"deck_teak": "deck_blue", "deck_steel": "deck_blue"}, sub="hull_dark_anglo_american"),
        battleship=dict(funnels=[(6, 13, 4.4, 3.4, 0.06), (-14, 12, 4.4, 3.4, 0.06)], masts=[(14, 5, 26, "tripod"), (-26, 8.2, 14, "pole")],
                        sec=[(xx, zz, 2, 0.127) for xx in (34, 18, 2, -14, -26) for zz in (9.6, -9.6)]),
        cruiser=dict(funnels=[(14, 8.5, 2.8, 2.0, 0.02), (-8, 8.5, 2.8, 2.0, 0.02)]),
        destroyer=dict(guns=[(38, 0, 1, 1), (31, 1, 1, 1), (-30, 1, 1, -1), (-38, 1, 1, -1), (-46, 0, 1, -1)],
                       funnels=[(8, 6.0, 1.9, 1.4, 0.05), (-4, 5.6, 1.9, 1.4, 0.05)], tubes=[(-12, 5), (-20, 5)]),
        carrier=dict(),
        submarine=dict(tower="fleet", guns=[(-15, 0.127, 1)]),
    ),
    # Germany: Bismarck, Admiral Hipper, a Type 1934 destroyer, Graf Zeppelin, a Type VII; light grey, Baltic stripes
    "central_european": dict(
        pal=_pal("central_european"), bands="baltic",
        battleship=dict(hull=dict(Fb=15.0, flare=0.32), tower="dome", funnels=[(2, 12, 5.4, 4.2, 0.0)],
                        turrets=[(88, 0, 2, 1), (72, 1, 2, 1), (-60, 1, 2, -1), (-76, 0, 2, -1)], cal=0.38,
                        masts=[(-18, 5, 22, "pole")], aft=(-34, -10),
                        sec=[(xx, zz, 2, 0.15) for xx in (26, 8, -12) for zz in (10.2, -10.2)]
                            + [(xx, zz, 2, 0.105) for xx in (16, -2) for zz in (12.5, -12.5)], plane=-2),
        cruiser=dict(hull=dict(Fb=11.5, flare=0.34), tower="dome", funnels=[(8, 9.5, 3.6, 2.6, 0.0)],
                     turrets=[(68, 0, 2, 1), (56, 1, 2, 1), (-56, 1, 2, -1), (-68, 0, 2, -1)], cal=0.203,
                     masts=[(-20, 0, 15, "pole")], tubes=[-34], plane=-8),
        destroyer=dict(hull=dict(Fb=7.8, flare=0.36), funnels=[(10, 6.2, 2.0, 1.5, 0.0), (-10, 6.2, 2.0, 1.5, 0.0)],
                       guns=[(38, 0, 1, 1), (31, 1, 1, 1), (-34, 1, 1, -1), (-42, 0, 1, -1), (-48, 0, 1, -1)],
                       masts=[(14, 7.4, 12, "pole")], tubes=[(0, 4), (-22, 4)]),
        carrier=dict(island="dome", closed_bow=True, funnels=[(24, 10.5, 9, 4.2, 2.6, 0.0)]),
        submarine=dict(tower="uboat", guns=[(10, 0.088, 1)]),
    ),
    # Japan: Yamato, Takao, Fubuki, Shokaku, an I-boat; Kure grey, linoleum decks on the smaller ships
    "east_asian": dict(
        pal=_pal("east_asian", {"deck_steel": "deck_lino"}),
        battleship=dict(hull=dict(Fb=16.0, flare=0.36, rake=14), tower="pagoda", funnels=[(4, 13, 5.0, 4.0, 0.32)],
                        turrets=[(80, 0, 3, 1), (62, 1, 3, 1), (-64, 0, 3, -1)], cal=0.46,
                        sec=[(48, 0, 3, 0.155, 1), (-46, 0, 3, 0.155, -1)], masts=[(-22, 6, 16, "pole")], aft=(-38, -18)),
        cruiser=dict(hull=dict(Fb=11.8, flare=0.38, rake=12), deck="deck_lino", tower="pagoda",
                     funnels=[(10, 9, 4.4, 2.8, 0.38), (-4, 7.5, 2.6, 1.9, 0.3)],
                     turrets=[(74, 0, 2, 1), (63, 1, 2, 1), (52, 2, 2, 1), (-56, 1, 2, -1), (-68, 0, 2, -1)], cal=0.203,
                     masts=[(-24, 0, 14, "tripod")], tubes=[-14], sec=[(-2, 5.4, 2, 0.127), (-2, -5.4, 2, 0.127)]),
        destroyer=dict(hull=dict(Fb=8.0, flare=0.4, rake=8), gunhouses=True, cal=0.127,
                       guns=[(38, 0, 2, 1), (-32, 1, 2, -1), (-44, 0, 2, -1)],
                       funnels=[(10, 6.2, 2.4, 1.6, 0.3), (-4, 5.6, 1.9, 1.4, 0.3)], tubes=[(-1, 3), (-14, 3), (-22, 3)]),
        carrier=dict(island="small", funnels=[], down_funnels=[2, -8], hinomaru=True),
        submarine=dict(tower="long", guns=[(-16, 0.14, 1)]),
    ),
    # France: Richelieu, Algerie, Le Fantasque, Joffre, Surcouf; blue-grey
    "french": dict(
        pal=_pal("french"),
        battleship=dict(citadel=(-34, 46, 22), tower="mack", funnels=[(4, 12, 5.0, 3.8, 0.55)], turrets=[(86, 0, 4, 1), (66, 1, 4, 1)], cal=0.38,
                        sec=[(-40, 0, 3, 0.152, -1), (-56, 0, 3, 0.152, -1), (-48, 10.0, 3, 0.152, -1), (-48, -10.0, 3, 0.152, -1)],
                        masts=[(-20, 5, 14, "pole")], aft=(-30, -8), plane=-100),
        cruiser=dict(tower="mack", funnels=[(8, 9, 3.4, 2.4, 0.3)], turrets=[(68, 0, 2, 1), (56, 1, 2, 1), (-56, 1, 2, -1), (-68, 0, 2, -1)],
                     cal=0.203, masts=[(-26, 0, 16, "tripod")]),
        destroyer=dict(hull=dict(rake=7), funnels=[(10, 6.6, 1.9, 1.3, 0.2), (-8, 6.6, 1.9, 1.3, 0.2)],
                       guns=[(40, 0, 1, 1), (32, 1, 1, 1), (-28, 1, 1, -1), (-38, 1, 1, -1), (-48, 0, 1, -1)], cal=0.138,
                       tubes=[(-1, 3), (-15, 3), (-20, 3)]),
        carrier=dict(funnels=[(2, 0, 15, 4.5, 3.0, 0.05)], closed_bow=True),
        submarine=dict(tower="fleet", guns=[(9, 0.203, 2)]),
    ),
    # Italy: Littorio, Zara, a Soldati destroyer, Aquila, a Marcello; light grey, red and white stripes forward
    "mediterranean": dict(
        pal=_pal("mediterranean"),
        battleship=dict(tower="cyl", funnels=[(6, 11, 4.2, 3.4, 0.06), (-6, 10, 4.2, 3.4, 0.06)],
                        turrets=[(82, 0, 3, 1), (64, 1, 3, 1), (-62, 0, 3, -1)], cal=0.381,
                        sec=[(20, 10.0, 3, 0.152, 1), (20, -10.0, 3, 0.152, 1), (-36, 10.0, 3, 0.152, -1), (-36, -10.0, 3, 0.152, -1)],
                        masts=[(-20, 5, 18, "pole")], stripes=(92, 112)),
        cruiser=dict(tower="cyl", funnels=[(14, 9, 3.0, 2.2, 0.06), (2, 8.5, 3.0, 2.2, 0.06)],
                     turrets=[(68, 0, 2, 1), (56, 1, 2, 1), (-56, 1, 2, -1), (-68, 0, 2, -1)], cal=0.203, stripes=(74, 86)),
        destroyer=dict(gunhouses=True, guns=[(38, 0, 2, 1), (-44, 0, 2, -1)], cal=0.12, funnels=[(6, 6.4, 2.3, 1.6, 0.1)],
                       tubes=[(-10, 3), (-24, 3)], stripes=(44, 52)),
        carrier=dict(island="long", closed_bow=True, funnels=[(40, 10.0, 6, 2.6, 1.8, 0.08), (2, 5.5, 6, 2.6, 1.8, 0.08)]),
        submarine=dict(tower="tall", guns=[(10, 0.1, 1)]),
    ),
    # Soviet Union: Marat, Kirov, a Type 7 destroyer, a planned carrier, a Shchuka; grey-green
    "eastern_european": dict(
        pal=_pal("eastern_european"),
        battleship=dict(hull=dict(Fb=12.0, flare=0.1, rake=3), citadel=(-34, 46, 18), tower="tripod",
                        funnels=[(14, 12, 3.6, 3.0, 0.1), (-26, 11, 3.6, 3.0, 0.1)],
                        turrets=[(96, 0, 3, 1), (-6, 0, 3, -1), (-56, 0, 3, 1), (-96, 0, 3, -1)], cal=0.305,
                        sec=[], casemates=(70, 58, 46, -60, -72, -84), masts=[(-36, 3, 24, "pole")], aft=None, plane=None),
        cruiser=dict(tower="tripod", funnels=[(4, 10, 3.6, 2.4, 0.08)], turrets=[(66, 0, 3, 1), (54, 1, 3, 1), (-62, 0, 3, -1)],
                     cal=0.18, masts=[(-24, 0, 14, "pole")], tubes=[-36]),
        destroyer=dict(funnels=[(4, 6.4, 2.2, 1.5, 0.08)], guns=[(38, 0, 1, 1), (31, 1, 1, 1), (-36, 1, 1, -1), (-46, 0, 1, -1)],
                       cal=0.13, masts=[(14, 7.4, 13, "pole")], tubes=[(-12, 3), (-24, 3)]),
        carrier=dict(mast="tripod", funnels=[(24, 13.5, 7, 3.6, 2.2, 0.08)]),
        submarine=dict(tower="stepped", guns=[(9, 0.045, 1), (-15, 0.045, 1)]),
    ),
    # Sweden: a coastal defence ship (Sverige), Gotland, a Goteborg destroyer; pale grey
    "nordic": dict(
        pal=_pal("nordic"),
        battleship=dict(hull=dict(Fb=12.5, flare=0.18), citadel=(-46, 50, 24), tower="pole",
                        funnels=[(2, 15, 5.2, 4.0, 0.04)], turrets=[(80, 0, 2, 1), (-72, 0, 2, -1)], cal=0.42,
                        sec=[(xx, zz, 1, 0.152) for xx in (34, 16, -12, -30) for zz in (11.5, -11.5)],
                        masts=[(-32, 3.5, 22, "fighting")], aft=(-40, -22), plane=None),
        cruiser=dict(funnels=[(16, 9, 3.0, 2.1, 0.08), (2, 8.5, 3.0, 2.1, 0.08)], turrets=[(66, 0, 2, 1), (54, 1, 2, 1), (-74, 0, 2, -1)],
                     plane=None, flight_deck=(-70, -30), aft=None, mid=(-12, 20, 12)),
        destroyer=dict(funnels=[(8, 6.0, 1.8, 1.3, 0.1), (-2, 5.8, 1.8, 1.3, 0.1)], guns=[(38, 0, 1, 1), (-34, 1, 1, -1), (-46, 0, 1, -1)],
                       cal=0.12, tubes=[(-10, 3), (-20, 3)]),
        carrier=dict(funnels=[(26, 11.0, 6, 2.6, 1.8, 0.1)]),
        submarine=dict(tower="uboat", guns=[(10, 0.057, 1)]),
    ),
    # Netherlands: the 1047 battlecruiser design, De Ruyter, an Admiralen destroyer; grey, black funnel tops
    "low_countries": dict(
        pal=_pal("low_countries"),
        battleship=dict(hull=dict(Fb=14.5, flare=0.3), tower="mack", funnels=[(4, 15, 5.4, 4.2, 0.18)],
                        turrets=[(84, 0, 3, 1), (66, 1, 3, 1), (-62, 0, 3, -1)], cal=0.283,
                        sec=[(xx, zz, 2, 0.12) for xx in (20, 0, -18) for zz in (10.2, -10.2)], masts=[(-26, 6, 18, "pole")]),
        cruiser=dict(tower="mack", funnels=[(10, 10, 3.6, 2.4, 0.12)], turrets=[(68, 0, 2, 1), (56, 1, 1, 1), (-56, 1, 2, -1), (-68, 0, 2, -1)],
                     masts=[(-24, 0, 14, "pole")], sec=[]),
        destroyer=dict(funnels=[(6, 6.8, 2.2, 1.5, 0.18)], guns=[(38, 0, 1, 1), (31, 1, 1, 1), (-34, 1, 1, -1), (-44, 0, 1, -1)],
                       cal=0.12, tubes=[(-12, 3), (-22, 3)]),
        carrier=dict(funnels=[(24, 13.5, 6, 3.0, 2.0, 0.2)]),
        submarine=dict(tower="tall", guns=[(10, 0.088, 1)]),
    ),
    # North Africa: old ships on colonial station; white hulls and buff funnels, ram bows, pole masts, casemates
    "north_african": dict(
        pal=_pal("north_african", funnel="buff"),
        battleship=dict(hull=dict(Fb=11.5, rake=-6, flare=0.05), citadel=(-46, 50, 26), tower="pole",
                        funnels=[(14, 14, 3.6, 3.0, 0.06), (2, 14, 3.6, 3.0, 0.06)],
                        turrets=[(90, 0, 2, 1), (72, 1, 2, 1), (-16, 0, 2, -1), (-72, 1, 2, -1), (-90, 0, 2, -1)], cal=0.34,
                        sec=[], casemates=(40, 26, -26, -40), masts=[(-28, 3.5, 26, "fighting")], aft=(-44, -36), plane=None),
        cruiser=dict(hull=dict(rake=-5, flare=0.05), tower="pole", funnels=[(20, 10, 2.4, 1.9, 0.04), (8, 10, 2.4, 1.9, 0.04),
                                                                           (-4, 10, 2.4, 1.9, 0.04), (-16, 10, 2.4, 1.9, 0.04)],
                     turrets=[(66, 0, 1, 1), (-68, 0, 1, -1)], cal=0.164, sec=[], casemates=(50, 30, -30, -50),
                     masts=[(-32, 0, 20, "fighting")], plane=None, mid=(-24, 28, 12)),
        destroyer=dict(hull=dict(rake=-3, flare=0.08), funnels=[(12, 6.0, 1.4, 1.1, 0.04), (5, 6.0, 1.4, 1.1, 0.04),
                                                               (-2, 6.0, 1.4, 1.1, 0.04), (-9, 6.0, 1.4, 1.1, 0.04)],
                       guns=[(38, 0, 1, 1), (-44, 0, 1, -1)], cal=0.1, tubes=[(-22, 2), (-30, 2)], masts=[(16, 7.4, 13, "pole")],
                       houses=[(-16, -10, 2.2, 5.0)]),
        carrier=dict(island="small", funnels=[(20, 10.0, 6, 2.4, 1.8, 0.05), (12, 10.0, 6, 2.4, 1.8, 0.05)]),
        submarine=dict(tower="tall", guns=[(10, 0.075, 1)]),
    ),
    # Argentina and Brazil: Rivadavia and Minas Geraes (wing turrets, cage masts), Veinticinco de Mayo, Buenos Aires
    "south_american": dict(
        pal=_pal("south_american"),
        battleship=dict(citadel=(-30, 46, 20), tower="cage", funnels=[(16, 13, 4.2, 3.4, 0.04), (-12, 13, 4.2, 3.4, 0.04)],
                        turrets=[(92, 0, 2, 1), (76, 1, 2, 1), (4, 0, 2, 1, 11.0), (-4, 0, 2, -1, -11.0), (-72, 1, 2, -1), (-90, 0, 2, -1)],
                        cal=0.305, sec=[], casemates=(60, 48, -50, -62), masts=[(-44, 2, 24, "cage")], aft=None, plane=None),
        cruiser=dict(funnels=[(14, 9, 3.0, 2.2, 0.06), (4, 9, 3.0, 2.2, 0.06)], turrets=[(66, 0, 2, 1), (54, 1, 2, 1), (-60, 0, 2, -1)],
                     cal=0.19, masts=[(-24, 0, 16, "tripod")]),
        destroyer=dict(funnels=[(8, 6.0, 1.9, 1.4, 0.08), (-4, 5.6, 1.9, 1.4, 0.08)],
                       guns=[(38, 0, 1, 1), (31, 1, 1, 1), (-34, 1, 1, -1), (-44, 0, 1, -1)], cal=0.12),
        carrier=dict(funnels=[(24, 13.5, 6, 3.0, 2.0, 0.14)]),
        submarine=dict(tower="fleet", guns=[(10, 0.1, 1)]),
    ),
}

BANDS = []            # (x0, x1, finish): stretches of the hull's side painted over (the Baltic stripes)
PAL = {}              # finish renames for the culture being built


def baltic(L):
    """Bismarck's Baltic scheme: a black and white stripe across the hull and superstructure near each end"""
    return [(L * 0.26, L * 0.29, "dark"), (L * 0.29, L * 0.32, "white"), (-L * 0.33, -L * 0.30, "dark"), (-L * 0.30, -L * 0.27, "white")]


# ------------------------------------------------------------------------------------------------ export

def export(name, fn, cul=None):
    G.reset()
    G.FIN[0] = "hull"
    TURRETS.clear()
    c = CULTURES.get(cul, {})
    PAL.clear(); PAL["funnel"] = "hull_light"; PAL.update(c.get("pal", {}))
    BANDS.clear()
    meta = fn(c.get(name, {}))
    if c.get("bands") == "baltic" and name != "submarine":       # painted after the build: the hull's length is known
        BANDS.extend(baltic(meta["L"]))
    meshes = []
    for o, f, g in G.OBJS:
        if o.name not in bpy.data.objects:
            continue
        me = G.evaluated(o)
        bm = bmesh.new(); bm.from_mesh(me)
        ng = [fa for fa in bm.faces if len(fa.verts) > 4]
        if ng:
            bmesh.ops.triangulate(bm, faces=ng)
        meshes.append((bm, f, g))
    allv, allf = [], []
    for bm, f, g in meshes:
        base = len(allv)
        allv += [v.co.copy() for v in bm.verts]
        bm.verts.index_update()
        allf += [[base + v.index for v in fa.verts] for fa in bm.faces]
    tree = BVHTree.FromPolygons(allv, allf, epsilon=1e-6)
    rnd = random.Random(7)
    dirs = []
    while len(dirs) < 32:
        d = Vector((rnd.uniform(-1, 1), rnd.uniform(-1, 1), rnd.uniform(-1, 1)))
        if 0.05 < d.length <= 1: dirs.append(d.normalized())
    quads = []
    S = 0.25                                                 # texture tiles a metre (one 256 px tile covers 4 m)
    for bm, f, g in meshes:
        bm.normal_update()
        ao = {}
        for v in bm.verts:
            n = v.normal
            hit = tot = 0
            for d in dirs:
                if d.dot(n) <= 0: continue
                tot += d.dot(n)
                r = tree.ray_cast(v.co + n * 0.02, d, 3.0)
                if r[0] is not None: hit += d.dot(n)
            ao[v.index] = 1.0 - 0.55 * (hit / tot if tot else 0)
        for fa in bm.faces:
            vs = list(fa.verts)
            n = fa.normal
            fn_ = f(fa.calc_center_median(), n) if callable(f) else f
            fn_ = PAL.get(fn_, fn_)
            ax = max(range(3), key=lambda i: abs(n[i]))
            uv = []
            for v in vs:
                x, y, z = v.co
                if ax == 0: u_, v_ = z, y
                elif ax == 1: u_, v_ = x, z
                else: u_, v_ = x, y
                uv += [round(u_ * S, 4), round(-v_ * S, 4)]
            pts = [round(c, 3) for v in vs for c in v.co]
            sh = [round(ao[v.index], 2) for v in vs]
            if len(vs) == 3:
                pts = pts[:3] + pts; uv = uv[:2] + uv; sh = sh[:1] + sh
            q = {"m": "nav_" + fn_, "v": pts, "uv": uv, "c": sh}
            if g: q["g"] = [round(c, 3) if isinstance(c, float) else c for c in g]
            quads.append(q)
    full = "ship_" + name + ("_" + cul if cul else "")
    out = {"name": full, "label": meta["label"], "length": meta["L"], "quads": quads,
           "crew": [list(c) for c in meta["crew"]], "hit": meta["hit"], "warship": name}
    if meta.get("chimney"):
        out["chimney"] = list(meta["chimney"][0])
    if TURRETS:
        out["turret"] = list(TURRETS[0])
        out["turrets"] = [list(t) for t in TURRETS]
    for k in ("flight_deck", "submarine", "ramp", "beach", "scale"):
        if k in meta: out[k] = meta[k]
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, full + ".json"), "w") as fh:
        json.dump(out, fh, separators=(",", ":"))
    print("wrote", full, len(quads), "faces")


CLASSES = [a for a in ONLY if a in SHIPS] or list(SHIPS)
CULS = [a for a in ONLY if a in CULTURES]                       # cultures named: only theirs (and "generic" if named)
GENERIC = "generic" in ONLY or not CULS
if not CULS and "generic" not in ONLY:
    CULS = list(CULTURES)                                        # none named: the generic design and every culture's
for nm in CLASSES:
    for cul in ([None] if GENERIC else []) + ([] if nm in GENERIC_ONLY else CULS):
        try:
            export(nm, SHIPS[nm], cul)
        except Exception as e:
            import traceback; traceback.print_exc()
            print("FAILED", nm, cul, e)

"""Warships, built in Blender at real size and exported to the game's mesh format
(assets/octocraft/train_models/ship_<class>.json; the game draws ships at half size, VehicleSizes.SHIP_SCALE).

    blender -b --factory-startup -P tools/blender_warships.py -- <out dir> [classes...]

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

def destroyer(p):
    L, B, T = 114.0, 11.9, 4.0
    HULL[0] = "hull"; DECK[0] = "deck_steel"
    hull(L, B, T, Fb=7.2, Fm=4.6, Fs=4.2, entrance=0.38, run=0.3, rake=5, flare=0.3, stern="transom", box=0.12)
    D = 4.6
    # forecastle break: the raised deck forward is already the sheer; superstructure
    with fin("hull_light"):
        house(14, 30, D + 1.2, 3.2, 7.5, taper=1.2)                 # bridge block
        house(18, 26, D + 4.4, 3.0, 6.0, taper=1.0, windows=True)   # the bridge
        house(19, 23, D + 7.4, 1.6, 3.0, taper=0.3)                 # director
        house(-8, 10, D, 2.6, 6.5)                                  # midships house
        house(-30, -20, D, 2.4, 5.5)                                # after house
    with fin("hull_light"):
        funnel(8, D + 2.6, 6.5, 2.0, 1.4)
        funnel(-2, D + 2.6, 6.0, 1.9, 1.35)
    with fin("steel"):
        mast(12, D + 7.4, 14, r=0.25, yard=6, tripod=True)
    mount(38, 6.3, 0, facing=1)
    mount(31, D + 1.4, 0, facing=1)
    mount(-36, D + 0.4, 0, facing=-1)
    mount(-46, D, 0, facing=-1)
    torpedo_tubes(-12, D, n=5)
    torpedo_tubes(-26, D, n=5) if False else None
    aa(-17, D + 0.0, 3.6); aa(-17, D, -3.6); aa(4, D + 2.6, 3.2); aa(4, D + 2.6, -3.2)
    with fin("dark"):
        box((-52, D + 0.5, 3.2), (4, 1.0, 1.2), bevel=0.1)          # depth-charge racks
        box((-52, D + 0.5, -3.2), (4, 1.0, 1.2), bevel=0.1)
    boat(0, D + 2.4, 4.6, l=7.5, w=2.0)
    rail(-56, 40, D, B / 2 - 0.4, 1.0); rail(-56, 40, D, -B / 2 + 0.4, 1.0)
    L_SHAFT[0] = 9; screws(-L / 2 + 6, 2, B, T, 1.6)
    return dict(label="Destroyer", L=L, crew=[(22, D + 5.0, 0)], chimney=[(8 - 0.78, D + 9.1)], hit=D + 8)


def cruiser(p):
    L, B, T = 182.0, 18.8, 6.4
    HULL[0] = "hull"; DECK[0] = "deck_teak"
    hull(L, B, T, Fb=10.5, Fm=7.5, Fs=6.5, entrance=0.36, run=0.28, rake=8, flare=0.28, stern="transom", box=0.1)
    D = 7.5
    with fin("hull_light"):
        house(24, 48, D + 1.5, 4.0, 12, taper=1.5)
        house(30, 44, D + 5.5, 4.0, 10, taper=1.5)
        house(33, 41, D + 9.5, 3.4, 7, taper=1.0, windows=True)
        house(35, 39, D + 12.9, 2.4, 4, taper=0.4)
        house(-30, 20, D, 3.5, 13)
        house(-44, -32, D, 3.0, 8)
    with fin("hull_light"):
        funnel(12, D + 3.5, 9, 3.0, 2.0)
        funnel(-6, D + 3.5, 8.5, 3.0, 2.0)
    with fin("steel"):
        mast(22, D + 3.5, 20, r=0.35, yard=10, tripod=True)
        mast(-26, D + 3.5, 14, r=0.3, yard=6)
    turret(66, 9.0, 3, 0.152, 1)
    turret(54, 9.0 + 2.4, 3, 0.152, 1, h=2.6)
    turret(-56, 7.5 + 2.0, 3, 0.152, -1, h=2.6)
    turret(-68, 7.5, 3, 0.152, -1)
    for xx in (8, -14):
        for zz in (5.2, -5.2):
            mount(xx, D + 3.5, zz, cal=0.127, facing=1, guns=2)
    for xx in (26, -26):
        aa(xx, D + 3.5, 6.2); aa(xx, D + 3.5, -6.2)
    with fin("dark"):                                       # aircraft catapult amidships
        box((-22, D + 3.9, 0), (18, 0.6, 1.4), bevel=0.05)
    plane(-22, D + 3.6, 0, yaw=0.0, span=11)
    boat(-2, D + 3.5, 7.0, l=9, w=2.6); boat(-2, D + 3.5, -7.0, l=9, w=2.6)
    rail(-88, 70, D, B / 2 - 0.4); rail(-88, 70, D, -B / 2 + 0.4)
    L_SHAFT[0] = 14; screws(-L / 2 + 9, 4, B, T, 2.2)
    return dict(label="Light cruiser", L=L, crew=[(37, D + 11.0, 0)], chimney=[(12 - 1.08, D + 12.5)], hit=D + 13)


def battleship(p):
    L, B, T = 250.0, 33.0, 10.0
    HULL[0] = "hull"; DECK[0] = "deck_teak"
    hull(L, B, T, Fb=13.5, Fm=9.5, Fs=8.0, entrance=0.33, run=0.27, rake=10, flare=0.24, stern="transom", box=0.08)
    D = 9.5
    with fin("hull_light"):
        house(-40, 46, D, 3.5, 22)                       # the citadel's superstructure deck
        house(14, 44, D + 3.5, 5.0, 16, taper=2.0)
        house(22, 40, D + 8.5, 6.0, 11, taper=2.0)       # the tower
        house(26, 37, D + 14.5, 6.0, 8, taper=1.5)
        house(28, 35, D + 20.5, 3.5, 6, taper=0.8, windows=True)
        house(29.5, 33.5, D + 24.0, 3.0, 4.0, taper=0.5)  # the main director
        house(-36, -14, D + 3.5, 5.0, 12, taper=1.5)     # after superstructure
        house(-32, -20, D + 8.5, 3.2, 6, taper=0.8, windows=True)
    with fin("hull_light"):
        funnel(0, D + 3.5, 14, 5.0, 3.8, rake=0.1)
    with fin("steel"):
        mast(10, D + 8.5, 30, r=0.45, yard=12, tripod=True)
        mast(-26, D + 11.7, 16, r=0.35, yard=7)
    turret(84, 13.0, 3, 0.406, 1, h=3.4)
    turret(64, 13.0 + 3.6, 3, 0.406, 1, h=3.4)
    turret(-62, 9.5 + 0.2, 3, 0.406, -1, h=3.4)
    for xx in (30, 14, -2, -18):
        for zz in (9.6, -9.6):
            mount(xx, D + 3.5, zz, cal=0.127, facing=1 if xx > 0 else -1, guns=2)
    for xx in (40, 22, 6, -10, -30):
        aa(xx, D + 3.5, 12.5); aa(xx, D + 3.5, -12.5)
    with fin("dark"):
        box((-100, D + 0.6, 0), (14, 0.6, 1.4), bevel=0.05)      # the aircraft catapult on the quarterdeck
    plane(-100, D + 0.3, 0, span=11)
    boat(-6, D + 3.5, 13.5, l=11, w=3.0); boat(-6, D + 3.5, -13.5, l=11, w=3.0)
    rail(-122, 100, D, B / 2 - 0.5); rail(-122, 100, D, -B / 2 + 0.5)
    L_SHAFT[0] = 20; screws(-L / 2 + 12, 4, B, T, 2.8)
    return dict(label="Battleship", L=L, crew=[(31.5, D + 22.5, 0)], chimney=[(0 - 1.4, D + 17.5)], hit=D + 24)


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
    # the island on the starboard side
    with fin("hull_light"):
        house(10, 40, FD, 6.0, 7, taper=1.5, z=15.0)
        house(14, 34, FD + 6, 4.5, 6, taper=1.0, windows=True, z=15.0)
        house(18, 28, FD + 10.5, 3.0, 4.5, taper=0.5, z=15.0)
    with fin("hull_light"):
        cx, cy = funnel(24, FD + 13.5, 7, 3.2, 2.0, rake=0.18, z=15.0)
    with fin("steel"):
        cyly((32, FD + 13.5 + 6, 15.0), 0.35, 12, seg=8, r2=0.2)
    mount(116, D, 6, cal=0.127, facing=1, guns=2) if False else None
    for xx in (90, 50, -40, -90):
        for zz in (15.5, -15.5):
            mount(xx, D + 1.0, zz, cal=0.127, facing=1 if xx > 0 else -1, guns=2)
    for xx in (100, 70, 20, -20, -60, -100):
        aa(xx, FD - 1.2, -17.8); aa(xx, FD - 1.2, 17.8) if abs(xx - 25) > 20 else None
    # the air group spotted aft, wings folded
    rnd = random.Random(3)
    for row in range(4):
        for col in range(3):
            plane(-60 - row * 13, FD, (col - 1) * 9.5, yaw=0.0, span=12, folded=True)
    plane(40, FD, -6, yaw=0.0, span=12, folded=False)
    rail(-125, 124, FD, 17, 0.9); rail(-125, 124, FD, -17, 0.9)
    L_SHAFT[0] = 18; screws(-L / 2 + 12, 4, B, T, 2.6)
    return dict(label="Aircraft carrier", L=L, crew=[(24, FD + 8.5, 15.0)], chimney=[(cx, cy)], hit=FD + 16, flight_deck=FD)


def submarine(p):
    L, B, T = 67.1, 6.2, 4.8
    HULL[0] = "hull_dark"; DECK[0] = "hull_dark"
    # the pressure hull with saddle tanks: a low lofted hull, then the casing on top
    hull(L, B, T, Fb=1.6, Fm=1.2, Fs=0.9, entrance=0.35, run=0.4, rake=3, flare=0.0, stern="cruiser", box=0.5, keel_rise=0.5)
    with fin("deck_teak"):
        prism([(-30, 1.2), (31, 1.3), (32.5, 1.6), (-31, 1.0)], -1.3, 1.3, bevel=0.05)          # the wooden casing deck
    with fin("hull_dark"):
        rings = []                                                   # the conning tower, streamlined
        for k in range(9):
            t = k / 8
            xx = -6 + 12 * t
            w = 1.6 * math.sqrt(max(0.0, 1 - (2 * t - 1) ** 4)) + 0.05
            hh = 4.6 if 0.1 < t < 0.85 else 3.8
            rings.append([(xx, 1.2, -w), (xx, 1.2 + hh, -w * 0.9), (xx, 1.2 + hh, w * 0.9), (xx, 1.2, w)])
        loft(rings)
        box((-8.5, 4.0, 0), (5, 0.4, 3.2), bevel=0.05)              # the "Wintergarten" AA platform
    with fin("steel"):
        cyly((0.5, 9.0, 0), 0.15, 5.0, seg=8)                       # periscopes
        cyly((-1.0, 8.4, 0), 0.12, 4.0, seg=8)
        rail(-11, -6, 4.2, 1.5, 0.9); rail(-11, -6, 4.2, -1.5, 0.9)
    mount(10, 1.4, 0, cal=0.088, facing=1)                          # the deck gun
    aa(-9, 4.2, 0, n=1)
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
        funnel(-46, D + 3.0, 3.5, 1.0, 1.4, rake=0.0) if False else None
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


SHIPS = {"submarine": submarine, "destroyer": destroyer, "cruiser": cruiser, "battleship": battleship, "carrier": carrier,
         "landing": landing}


# ------------------------------------------------------------------------------------------------ export

def export(name, fn):
    G.reset()
    G.FIN[0] = "hull"
    TURRETS.clear()
    meta = fn({})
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
    out = {"name": "ship_" + name, "label": meta["label"], "length": meta["L"], "quads": quads,
           "crew": [list(c) for c in meta["crew"]], "hit": meta["hit"], "warship": name}
    if meta.get("chimney"):
        out["chimney"] = list(meta["chimney"][0])
    if TURRETS:
        out["turret"] = list(TURRETS[0])
        out["turrets"] = [list(t) for t in TURRETS]
    for k in ("flight_deck", "submarine", "ramp"):
        if k in meta: out[k] = meta[k]
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, "ship_" + name + ".json"), "w") as fh:
        json.dump(out, fh, separators=(",", ":"))
    print("wrote", name, len(quads), "faces")


for nm, fn in SHIPS.items():
    if ONLY and nm not in ONLY:
        continue
    try:
        export(nm, fn)
    except Exception as e:
        import traceback; traceback.print_exc()
        print("FAILED", nm, e)

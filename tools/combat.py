"""Combat vehicles at real scale (1 block = 1 m): each culture's tank, armoured personnel carrier, light car
("jeep"), close air support plane, fighter, bomber and reconnaissance plane of the war years, modelled on the
type its region's leading army flew or drove (TANKS, APCS, JEEPS, PLANES). Same quad format as the trains
(tools/trains.py), written to assets/octocraft/train_models/ as <type>_<culture>:
tank_, apc_, jeep_, cas_, fighter_, bomber_, recon_.

Origin: centre of the length, y = 0 on the ground, +x forward, +z to the right. Aircraft are modelled level
(as in flight); a tail-dragger's "pitch" (degrees, nose up about the main wheels at "gear_x") tilts it onto its
tail wheel on the ground.

Animated groups ("g" in the quads: kind, pivot x, pivot y, value[, pivot z]):
    w  wheels, sprockets, idlers: turn with travel (value = radius; negative turns the other way)
    k  tracks: the texture runs round the track with travel (value = texture tiles per metre)
    t  turret: traverses about the vertical through (x, z)
    e  gun: elevates about the trunnion (x, y), carried round by the turret (the model's "turret": [x, z])
    r  propeller: spins about the shaft through (y, z) while the engine runs (value = radians per tick)
    g  landing gear: drawn only with the gear down

    python tools/combat.py
"""
import json
import math
import os

from trains import M, TAU, OUT
from road_vehicles import rod
from ships import out_quad

CULTURES = ["central_european", "eastern_european", "french", "low_countries", "mediterranean",
            "anglo_american", "east_asian", "nordic", "north_african", "south_american"]


CAMO_TILE = 2.5          # metres of camouflage per texture tile


class CM(M):
    """a model whose animated groups may carry a pivot z"""

    def grp(self, kind, px, py, value, pz=0.0):
        m = self

        class _G:
            def __enter__(self):
                m.cur = [kind, px, py, value, pz]

            def __exit__(self, *a):
                m.cur = None
        return _G()

    def save(self, meta=None):
        n = super().save(meta)
        p = os.path.join(OUT, self.name + ".json")
        with open(p) as f:
            data = json.load(f)
        for i, q in enumerate(data["quads"]):
            if q["m"].startswith(("armour_", "plane_top_")) and not q["m"].startswith("armour_plain_"):
                q["uv"] = [round(u / CAMO_TILE, 4) for u in q["uv"]]       # camouflage: one tile per 2.5 m
            g = self.groups.get(i)
            if g is not None and len(g) > 4 and abs(g[4]) > 1e-6:
                q["g"].append(round(g[4], 4))
        with open(p, "w") as f:
            json.dump(data, f, separators=(",", ":"))
        return n


# ---------------------------------------------------------------- geometry helpers

def loft(m, rings, mat, caps=(True, True), axis=0):
    """surfaces between consecutive rings of 3D points (same count, convex sections), wound to face outward.
    mat: a material, or a function (outward normal, ring index) -> material. axis: the coordinate the rings
    advance along (0 = x, 2 = z), for the end caps' direction."""
    def pick(n, i):
        return mat(n, i) if callable(mat) else mat

    cents = [tuple(sum(p[k] for p in r) / len(r) for k in range(3)) for r in rings]
    for i in range(len(rings) - 1):
        a, b = rings[i], rings[i + 1]
        c = [(cents[i][k] + cents[i + 1][k]) / 2 for k in range(3)]
        n = len(a)
        s = 0.0
        for j in range(n):
            j1 = (j + 1) % n
            pts = [a[j], a[j1], b[j1], b[j]]
            mid = [sum(p[k] for p in pts) / 4 for k in range(3)]
            out = [mid[k] - c[k] for k in range(3)]
            out[axis] = 0.0
            seg = math.dist(a[j], a[j1])
            ua, ub = a[j][axis], b[j][axis]
            uvs = [(ua, -s), (ua, -s - seg), (ub, -s - seg), (ub, -s)]
            s += seg
            ln = math.sqrt(sum(x * x for x in out)) or 1
            out_quad(m, pick([x / ln for x in out], i), pts, uvs, out)
    for k, idx in enumerate((0, len(rings) - 1)):
        if not caps[k]:
            continue
        r, c = rings[idx], cents[idx]
        d = [0.0, 0.0, 0.0]
        d[axis] = -1.0 if k == 0 else 1.0
        if len(rings) > 1:
            sgn = 1 if rings[-1][0][axis] >= rings[0][0][axis] else -1
            d[axis] *= sgn
        for j in range(len(r)):
            p0, p1 = r[j], r[(j + 1) % len(r)]
            uv = [(c[0], c[2]) if axis != 0 else (c[2], -c[1]) for _ in range(4)]
            uv = [(q[2], -q[1]) if axis == 0 else (q[0], -q[1]) for q in (c, p0, p1, p1)]
            out_quad(m, pick(d, idx), [c, p0, p1, p1], uv, d)


def section(xc, yc, zc, hw, top, bot, n=12, e=2.4, plane="x"):
    """a superellipse cross-section: plane "x" (a ring at x = xc across y-z), half width hw, top/bottom heights
    above/below yc"""
    pts = []
    for k in range(n):
        th = TAU * k / n
        c, s = math.cos(th), math.sin(th)
        dz = hw * math.copysign(abs(c) ** (2 / e), c)
        dy = (top if s > 0 else bot) * math.copysign(abs(s) ** (2 / e), s)
        pts.append((xc, yc + dy, zc + dz))
    return pts


def hull2d(pts):
    """convex hull, counter-clockwise (x right, y up)"""
    pts = sorted(set((round(x, 4), round(y, 4)) for x, y in pts))

    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
    lo, hi = [], []
    for p in pts:
        while len(lo) >= 2 and cross(lo[-2], lo[-1], p) <= 0:
            lo.pop()
        lo.append(p)
    for p in reversed(pts):
        while len(hi) >= 2 and cross(hi[-2], hi[-1], p) <= 0:
            hi.pop()
        hi.append(p)
    return lo[:-1] + hi[:-1]


TRACK_TILE = 0.6          # metres of track per texture tile (4 links)


def track_band(m, circles, z0, z1, thick=0.07):
    """a track loop round its wheels (circles: (x, y, r)), z0..z1 across; its texture runs round with travel"""
    pts = []
    for cx, cy, r in circles:
        for k in range(20):
            a = TAU * k / 20
            pts.append((cx + (r + 0.03) * math.cos(a), cy + (r + 0.03) * math.sin(a)))
    loop = hull2d(pts)
    n = len(loop)
    en = []
    for i in range(n):
        (ax, ay), (bx, by) = loop[i], loop[(i + 1) % n]
        dx, dy = bx - ax, by - ay
        ln = math.hypot(dx, dy) or 1
        en.append((dy / ln, -dx / ln))                       # outward normal of a CCW loop
    inner = []
    for i in range(n):
        nx, ny = en[i - 1][0] + en[i][0], en[i - 1][1] + en[i][1]
        ln = math.hypot(nx, ny) or 1
        inner.append((loop[i][0] - nx / ln * thick, loop[i][1] - ny / ln * thick))
    w = z1 - z0
    with m.grp("k", 0, 0, 1 / TRACK_TILE):
        dist = 0.0
        for i in range(n):
            j = (i + 1) % n
            a, b, ia, ib = loop[i], loop[j], inner[i], inner[j]
            seg = math.dist(a, b)
            u0, u1 = dist / TRACK_TILE, (dist + seg) / TRACK_TILE
            dist += seg
            nx, ny = en[i]
            out_quad(m, "track_link", [(a[0], a[1], z0), (b[0], b[1], z0), (b[0], b[1], z1), (a[0], a[1], z1)],
                     [(u0, 0), (u1, 0), (u1, 1), (u0, 1)], (nx, ny, 0))
            out_quad(m, "track_link", [(ia[0], ia[1], z0), (ib[0], ib[1], z0), (ib[0], ib[1], z1), (ia[0], ia[1], z1)],
                     [(u0, 0), (u1, 0), (u1, 1), (u0, 1)], (-nx, -ny, 0))
            for z, sg in ((z0, -1), (z1, 1)):
                out_quad(m, "track_link", [(a[0], a[1], z), (b[0], b[1], z), (ib[0], ib[1], z), (ia[0], ia[1], z)],
                         [(u0, 0), (u1, 0), (u1, 0.12), (u0, 0.12)], (0, 0, sg))
    return w


def disc_wheel(m, x, y, r, zc, width, face, tyre="tyre", sides=14, spin=None):
    """a wheel on the axle (x, y) across z: turns with travel (spin = its rolling radius; negative turns backwards)"""
    with m.grp("w", x, y, spin if spin is not None else r):
        m.cone("z", x, y, r, r, zc - width / 2, zc + width / 2, tyre, cap=face, sides=sides)


def frustum(m, rings, mat, roof=None):
    """a turret or casemate: horizontal polygons (y, [(x, z)...]) from the bottom up, joined and capped"""
    r3 = [[(x, y, z) for x, z in poly] for y, poly in rings]
    # loft along y: build with axis=1 by swapping roles
    cents = [tuple(sum(p[k] for p in r) / len(r) for k in range(3)) for r in r3]
    for i in range(len(r3) - 1):
        a, b = r3[i], r3[i + 1]
        c = [(cents[i][k] + cents[i + 1][k]) / 2 for k in range(3)]
        n = len(a)
        s = 0.0
        for j in range(n):
            j1 = (j + 1) % n
            pts = [a[j], a[j1], b[j1], b[j]]
            mid = [sum(p[k] for p in pts) / 4 for k in range(3)]
            out = [mid[0] - c[0], 0.0, mid[2] - c[2]]
            seg = math.dist(a[j], a[j1])
            uvs = [(s, -a[j][1]), (s + seg, -a[j1][1]), (s + seg, -b[j1][1]), (s, -b[j][1])]
            s += seg
            out_quad(m, mat, pts, uvs, out)
    for idx, d in ((0, -1), (len(r3) - 1, 1)):
        r, c = r3[idx], cents[idx]
        for j in range(len(r)):
            p0, p1 = r[j], r[(j + 1) % len(r)]
            out_quad(m, roof or mat if d > 0 else mat, [c, p0, p1, p1], [(q[0], q[2]) for q in (c, p0, p1, p1)], (0, d, 0))


def ellipse(cx, cz, a, b, n=14):
    return [(cx + a * math.cos(TAU * k / n), cz + b * math.sin(TAU * k / n)) for k in range(n)]


# ---------------------------------------------------------------- tanks

# culture: hull length L, width W (over tracks), deck height Hd, track width tw, suspension ("bogie" small wheels
# with return rollers, "christie" big wheels, "stuart" bogies and a trailing idler), road wheels n per side of
# radius r, sprocket front/rear, glacis (sloped length) and nose height; turret (x, z offset, length, width, height,
# shape box/hex/round); gun (length beyond the mantlet, radius, muzzle brake)
TANKS = {
    "central_european": dict(label="Panzer IV Ausf. G (Germany)", L=5.89, W=2.88, Hd=1.92, tw=0.40, susp="bogie", n=8, r=0.235,
                             sprocket="front", glacis=0.45, nose=1.2, tur=dict(x=0.0, z=0.0, l=2.0, w=1.8, h=0.72, shape="box"),
                             gun=dict(l=3.0, r=0.058, brake=True), skirts=True, links=True),
    "eastern_european": dict(label="T-34/76 model 1942 (USSR)", L=5.92, W=3.0, Hd=1.62, tw=0.50, susp="christie", n=5, r=0.415,
                             sprocket="rear", glacis=1.55, nose=0.55, tur=dict(x=0.75, z=0.0, l=2.25, w=2.0, h=0.78, shape="hex"),
                             gun=dict(l=2.35, r=0.062, brake=False), tanks=True),
    "french": dict(label="SOMUA S35 (France)", L=5.38, W=2.12, Hd=1.78, tw=0.36, susp="bogie", n=9, r=0.2, sprocket="rear",
                   glacis=0.7, nose=0.95, tur=dict(x=-0.05, z=0.0, l=1.55, w=1.45, h=0.82, shape="round"),
                   gun=dict(l=1.5, r=0.045, brake=False), apron=True),
    "low_countries": dict(label="ACG-1 (Belgium)", L=4.57, W=2.24, Hd=1.48, tw=0.34, susp="bogie", n=8, r=0.18, sprocket="rear",
                          glacis=0.55, nose=0.9, tur=dict(x=-0.1, z=0.0, l=1.55, w=1.35, h=0.76, shape="box"),
                          gun=dict(l=1.6, r=0.045, brake=False), apron=True),
    "mediterranean": dict(label="Carro Armato M13/40 (Italy)", L=4.92, W=2.23, Hd=1.62, tw=0.26, susp="bogie", n=8, r=0.2,
                          sprocket="front", glacis=0.8, nose=0.95, tur=dict(x=-0.15, z=0.0, l=1.7, w=1.5, h=0.74, shape="hex"),
                          gun=dict(l=1.45, r=0.045, brake=False)),
    "anglo_american": dict(label="M4A3 Sherman (USA)", L=5.84, W=2.62, Hd=2.0, tw=0.42, susp="bogie", n=6, r=0.254,
                           sprocket="front", glacis=1.55, nose=1.0, tur=dict(x=0.15, z=0.0, l=2.1, w=1.78, h=0.76, shape="round"),
                           gun=dict(l=2.15, r=0.058, brake=False), links=True),
    "east_asian": dict(label="Type 97 Chi-Ha (Japan)", L=5.52, W=2.33, Hd=1.55, tw=0.33, susp="bogie", n=6, r=0.27,
                       sprocket="front", glacis=0.8, nose=1.0, tur=dict(x=0.25, z=0.28, l=1.45, w=1.3, h=0.68, shape="round"),
                       gun=dict(l=0.9, r=0.05, brake=False), aerial=True),
    "nordic": dict(label="Stridsvagn m/42 (Sweden)", L=6.21, W=2.34, Hd=1.85, tw=0.36, susp="bogie", n=6, r=0.3,
                   sprocket="front", glacis=1.0, nose=1.0, tur=dict(x=0.0, z=0.0, l=2.2, w=1.72, h=0.76, shape="box"),
                   gun=dict(l=2.2, r=0.055, brake=False)),
    "north_african": dict(label="Crusader III (Britain)", L=5.97, W=2.77, Hd=1.5, tw=0.36, susp="christie", n=5, r=0.4,
                          sprocket="rear", glacis=0.6, nose=1.0, tur=dict(x=0.2, z=0.0, l=2.0, w=1.95, h=0.7, shape="hex"),
                          gun=dict(l=2.4, r=0.045, brake=False), skirts=True),
    "south_american": dict(label="M3A1 Stuart (Brazil)", L=4.53, W=2.24, Hd=1.85, tw=0.30, susp="stuart", n=4, r=0.23,
                           sprocket="front", glacis=0.6, nose=1.15, tur=dict(x=-0.1, z=0.0, l=1.55, w=1.4, h=0.78, shape="round"),
                           gun=dict(l=1.6, r=0.036, brake=False)),
}


def running_gear(m, s, culture, xf, xr):
    """wheels, sprocket, idler and the track loop on both sides; returns the track's top height"""
    tw, W, r, n = s["tw"], s["W"], s["r"], s["n"]
    face = "road_wheel_" + culture
    zc = W / 2 - tw / 2
    circles = []
    if s["susp"] == "christie":
        xs = [xr + 0.75 + i * (xf - xr - 1.5) / (n - 1) for i in range(n)]
        for x in xs:
            circles.append((x, r, r))
        drive, idle = (xr + 0.3, 0.5, 0.3), (xf - 0.3, 0.52, 0.3)
        if s["sprocket"] == "front":
            drive, idle = idle, drive
        circles += [drive, idle]
        rollers = []
    else:
        x_a, x_b = xr + 0.62, xf - 0.72
        if s["susp"] == "stuart":
            x_a = xr + 1.05
        xs = [x_a + i * (x_b - x_a) / (n - 1) for i in range(n)]
        for x in xs:
            circles.append((x, r, r))
        yt = s["Hd"] - 0.42 if s["Hd"] > 1.7 else s["Hd"] - 0.38
        ys = min(yt - 0.3, 0.78)
        drive = (xf - 0.28, ys, 0.3)
        idle = (xr + 0.3, ys - 0.06, 0.26) if s["susp"] != "stuart" else (xr + 0.38, 0.37, 0.37)
        if s["sprocket"] == "rear":
            drive, idle = (xr + 0.28, ys, 0.3), (xf - 0.3, ys - 0.06, 0.26)
        circles += [drive, idle]
        k = max(2, n // 2 - (1 if n > 6 else 0))
        rollers = [(x_a + (i + 0.5) * (x_b - x_a) / k, yt - 0.1, 0.09) for i in range(k)]
        circles += rollers
    top = max(cy + cr for cx, cy, cr in circles) + 0.1
    for side in (1, -1):
        z = side * zc
        for cx, cy, cr in circles:
            if (cx, cy, cr) in rollers:
                disc_wheel(m, cx, cy, cr, z, tw * 0.5, "chassis", tyre="tyre", sides=8, spin=-cr)
            elif (cx, cy, cr) in (drive, idle):
                disc_wheel(m, cx, cy, cr, z, tw * 0.7, "sprocket" if (cx, cy, cr) == drive else face, tyre="gun_steel", sides=14)
            else:
                pair = tw * 0.42
                disc_wheel(m, cx, cy, cr, z - pair / 2 - 0.01, pair, face)
                disc_wheel(m, cx, cy, cr, z + pair / 2 + 0.01, pair, face)
        track_band(m, circles, z - tw / 2, z + tw / 2)
    return top


def turret_rings(t, y0, shape):
    x, z, l, w, h = t["x"], t["z"], t["l"], t["w"], t["h"]
    if shape == "round":
        return [(y0, ellipse(x, z, l / 2, w / 2)), (y0 + h * 0.55, ellipse(x - 0.03, z, l / 2 * 0.97, w / 2 * 0.96)),
                (y0 + h, ellipse(x - 0.08, z, l / 2 * 0.74, w / 2 * 0.72))]
    if shape == "hex":
        def hexp(k, sh):
            return [(x + l / 2 - sh, z - w * 0.3 * k), (x + l * 0.15, z - w / 2 * k), (x - l / 2 + sh * 0.3, z - w * 0.42 * k),
                    (x - l / 2 + sh * 0.3, z + w * 0.42 * k), (x + l * 0.15, z + w / 2 * k), (x + l / 2 - sh, z + w * 0.3 * k)]
        return [(y0, hexp(1, 0)), (y0 + h, hexp(0.82, 0.25))]

    def boxp(k, sh):
        return [(x + l / 2 - sh, z - w / 2 * k), (x - l / 2, z - w / 2 * k), (x - l / 2, z + w / 2 * k), (x + l / 2 - sh, z + w / 2 * k)]
    return [(y0, boxp(1, 0)), (y0 + h, boxp(0.86, 0.18))]


def armoured_gun(m, s, culture, y0, plain=False):
    """turret, cupola, mantlet and gun; returns the turret pivot (x, z)"""
    t, g = s["tur"], s["gun"]
    arm = "armour_" + culture
    x, z, l, h = t["x"], t["z"], t["l"], t["h"]
    with m.grp("t", x, 0, 0, z):
        frustum(m, turret_rings(t, y0, t["shape"]), arm)
        top = y0 + h
        cx, cz = x - l * 0.22, z - t["w"] * 0.2
        m.cyl("y", cx, cz, 0.3, top - 0.02, top + 0.22, arm, sides=10)
        m.cyl("y", cx, cz, 0.25, top + 0.22, top + 0.27, "armour_plain_" + culture, sides=10)
        m.box(x + l * 0.1, top - 0.02, z + 0.1, x + l * 0.1 + 0.4, top + 0.05, z + 0.45, arm)   # loader's hatch
        if s.get("aerial"):                                      # the Chi-Ha's hoop aerial round the turret
            pts = ellipse(x - 0.05, z, l / 2 + 0.12, t["w"] / 2 + 0.12, 12)
            for i in range(12):
                a, b = pts[i], pts[(i + 1) % 12]
                rod(m, (a[0], top + 0.12, a[1]), (b[0], top + 0.12, b[1]), 0.025, "gun_steel")
    tx, ty = x + l * 0.36, y0 + h * 0.45
    front = x + l / 2
    with m.grp("e", tx, ty, 0):
        m.box(front - 0.12, ty - 0.24, z - 0.3, front + 0.16, ty + 0.24, z + 0.3, arm)
        m.cyl("x", ty, z, g["r"] * 1.6, front + 0.16, front + 0.4, "gun_steel", sides=8)
        m.cyl("x", ty, z, g["r"], front + 0.4, front + 0.16 + g["l"], "gun_steel", sides=8)
        if g["brake"]:
            m.cyl("x", ty, z, g["r"] * 2.0, front + g["l"] - 0.06, front + g["l"] + 0.2, "gun_steel", sides=8)
        m.cyl("x", ty - 0.1, z + 0.22, 0.03, front + 0.14, front + 0.3, "gun_steel", sides=6)      # coaxial MG
    return [round(x, 3), round(z, 3)], (tx, ty)


def tank(culture):
    s = TANKS[culture]
    L, W, Hd, tw = s["L"], s["W"], s["Hd"], s["tw"]
    arm, plain = "armour_" + culture, "armour_plain_" + culture
    m = CM("tank_" + culture, L)
    xf, xr = L / 2, -L / 2
    yt = running_gear(m, s, culture, xf, xr)
    belly = 0.42
    hz = W / 2 - tw - 0.02
    g, nh = s["glacis"], s["nose"]
    # lower hull between the tracks and the upper hull to the deck, sloped glacis in front
    m.prism("z", [(xr, belly), (xf - 0.25, belly), (xf, nh), (xf - g, Hd), (xr + 0.08, Hd), (xr, Hd - 0.35)], -hz, hz, arm)
    # sponsons and track guards over the tracks
    yb = yt + 0.02
    fx = xf if nh >= yb else xf - g * (yb - nh) / max(0.01, Hd - nh)
    poly = [(xr - 0.05, yb), (fx + 0.12, yb), (xf - g, Hd), (xr + 0.08, Hd), (xr - 0.05, Hd - 0.3)]
    m.prism("z", poly, hz, W / 2, arm), m.prism("z", poly, -W / 2, -hz, arm)
    if s.get("skirts"):                                            # Schürzen / sand shields along the track tops
        for sd in (1, -1):
            m.box(xr + 0.4, yb - 0.55, sd * (W / 2 + 0.06), xf - 0.5, yb + 0.15, sd * (W / 2 + 0.1), arm)
    if s.get("apron"):                                             # armoured skirts over the suspension (S35, ACG-1)
        for sd in (1, -1):
            m.box(xr + 0.35, 0.36, sd * (W / 2 + 0.02), xf - 0.45, yb, sd * (W / 2 + 0.07), arm)
    # driver's visor and hull machine gun on the front plate, headlights
    slope = math.atan2(Hd - nh, g)
    vx = xf - g * 0.55
    vy = nh + (Hd - nh) * 0.55
    m.box(vx - 0.05, vy - 0.06, -hz + 0.15, vx + 0.06, vy + 0.08, -hz + 0.65, "vision")
    m.cyl("x", vy - 0.05, hz - 0.45, 0.08, vx - 0.05, vx + 0.15, arm, sides=8)
    m.cyl("x", vy - 0.05, hz - 0.45, 0.025, vx + 0.15, vx + 0.45, "gun_steel", sides=6)
    for sd in (1, -1):
        m.cyl("x", nh + 0.08, sd * (hz - 0.15), 0.09, xf - 0.05, xf + 0.08, "chrome", sides=8)
    if s.get("links"):                                             # spare track links on the glacis
        for i in range(4):
            lx = xf - g * (0.15 + i * 0.07) - 0.02
            ly = nh + (Hd - nh) * (0.15 + i * 0.07)
            m.box(lx - 0.07, ly - 0.02, -hz + 0.7 + 0 * slope, lx + 0.07, ly + 0.06, hz - 0.8, "track_link")
    # engine deck and exhausts
    m.box(xr + 0.25, Hd, -hz + 0.25, xr + 1.35, Hd + 0.04, hz - 0.25, "deck_vents_" + culture)
    for sd in (1, -1):
        m.cyl("x", Hd - 0.45, sd * (hz - 0.35), 0.11, xr - 0.32, xr - 0.02, "exhaust", sides=8)
    if s.get("tanks"):                                             # the T-34's external fuel tanks on the sponsons
        for sd in (1, -1):
            m.cyl("x", Hd + 0.12, sd * (W / 2 - 0.22), 0.17, xr + 0.6, xr + 1.6, plain, sides=10)
    tur, trunnion = armoured_gun(m, s, culture, Hd)
    seat = [round(s["tur"]["x"] - s["tur"]["l"] * 0.2, 3), round(Hd + s["tur"]["h"] - 0.3, 3), round(s["tur"]["z"] - s["tur"]["w"] * 0.2, 3)]
    meta = {"label": s["label"], "culture": culture, "kind": "tank", "turret": tur, "seat": seat,
            "crew": [seat, [round(vx - 0.4, 3), round(Hd - 0.7, 3), round(-hz + 0.4, 3)]],
            "chimney": [round(xr - 0.3, 3), round(Hd - 0.3, 3)], "muzzle": [round(s["tur"]["x"] + s["tur"]["l"] / 2 + s["gun"]["l"] + 0.2, 3), round(trunnion[1], 3)],
            "engine": "tank", "tracks": True}
    return m, meta


# ---------------------------------------------------------------- APCs and armoured cars

# layout: "halftrack" (wheels in front, a track unit behind, open troop compartment), "carrier" (small open tracked
# carrier), "car" (armoured car with a turret; axles: number of axles), "scout" (open-topped armoured car)
APCS = {
    "central_european": dict(label="Sd.Kfz. 251/1 Ausf. C half-track (Germany)", layout="halftrack", L=5.8, W=2.1, H=1.75, r=0.45,
                             tn=6, tr=0.3, christie=True, sloped=True),
    "eastern_european": dict(label="BA-10 armoured car (USSR)", layout="car", L=4.65, W=2.0, H=1.62, r=0.45, axles=3,
                             tur=dict(x=-0.1, z=0.0, l=1.4, w=1.3, h=0.6, shape="round"), gun=dict(l=1.5, r=0.04, brake=False)),
    "french": dict(label="Lorraine 37L armoured carrier (France)", layout="carrier", L=4.22, W=1.57, H=1.29, tn=6, tr=0.2),
    "low_countries": dict(label="DAF M39 armoured car (Netherlands)", layout="car", L=4.63, W=2.08, H=1.55, r=0.45, axles=3,
                          tur=dict(x=-0.1, z=0.0, l=1.4, w=1.25, h=0.6, shape="hex"), gun=dict(l=1.4, r=0.035, brake=False)),
    "mediterranean": dict(label="Autoblindo AB 41 (Italy)", layout="car", L=5.2, W=1.92, H=1.78, r=0.5, axles=2,
                          tur=dict(x=0.0, z=0.0, l=1.3, w=1.15, h=0.58, shape="hex"), gun=dict(l=1.2, r=0.03, brake=True)),
    "anglo_american": dict(label="M3 half-track (USA)", layout="halftrack", L=6.18, W=2.22, H=1.9, r=0.47, tn=4, tr=0.26,
                           christie=False, sloped=False, roller=True),
    "east_asian": dict(label="Type 1 Ho-Ha half-track (Japan)", layout="halftrack", L=6.1, W=2.1, H=1.85, r=0.45, tn=4, tr=0.28,
                       christie=False, sloped=True),
    "nordic": dict(label="Pansarbil m/39 Lynx (Sweden)", layout="car", L=5.1, W=2.25, H=1.6, r=0.48, axles=2,
                   tur=dict(x=0.1, z=0.0, l=1.35, w=1.25, h=0.6, shape="box"), gun=dict(l=1.3, r=0.03, brake=True)),
    "north_african": dict(label="Universal Carrier (Britain)", layout="carrier", L=3.65, W=2.06, H=1.57, tn=3, tr=0.3, christie=True),
    "south_american": dict(label="M3A1 Scout Car (Brazil)", layout="scout", L=5.62, W=2.03, H=2.0, r=0.46, axles=2, roller=True),
}


def mg(m, x, y, z, yaw_mat="gun_steel", shield=None):
    """a pintle machine gun pointing forward, with an optional shield"""
    m.cyl("y", x - 0.1, z, 0.03, y - 0.5, y, "gun_steel", sides=6)
    m.box(x - 0.35, y - 0.05, z - 0.05, x + 0.1, y + 0.07, z + 0.05, yaw_mat)
    m.cyl("x", y + 0.01, z, 0.022, x + 0.1, x + 0.75, "gun_steel", sides=6)
    if shield:
        m.box(x + 0.02, y - 0.25, z - 0.3, x + 0.05, y + 0.25, z + 0.3, shield)


def apc(culture):
    s = APCS[culture]
    L, W, H = s["L"], s["W"], s["H"]
    arm = "armour_" + culture
    m = CM("apc_" + culture, L)
    xf, xr = L / 2, -L / 2
    face = "truck_wheel_" + culture
    lay = s["layout"]
    meta = {"label": s["label"], "culture": culture, "kind": "apc"}
    if lay in ("halftrack", "carrier"):
        tn, tr = s["tn"], s["tr"]
        tw = 0.32 if lay == "halftrack" else 0.25
        if lay == "halftrack":
            r = s["r"]
            xw = xf - 0.85
            zt = W / 2 - 0.25
            for sd in (1, -1):
                disc_wheel(m, xw, r, r, sd * zt, 0.26, face)
            m.cyl("z", xw, r, 0.05, -zt, zt, "chassis", sides=6)
            t0, t1 = xr + 0.15, xf - 2.3
        else:
            t0, t1 = xr + 0.1, xf - 0.1
        zc = W / 2 - tw / 2
        if s.get("christie"):
            wr = tr
            xs = [t0 + wr + 0.1 + i * (t1 - t0 - 2 * wr - 0.2) / max(1, tn - 1) for i in range(tn)]
            circles = [(x, wr, wr) for x in xs]
            circles += [(t1 - 0.05, wr + 0.18, 0.2), (t0 + 0.12, wr + 0.12, 0.2)]
        else:
            xs = [t0 + 0.45 + i * (t1 - t0 - 0.9) / max(1, tn - 1) for i in range(tn)]
            circles = [(x, tr, tr) for x in xs] + [(t1 - 0.2, 0.42, 0.26), (t0 + 0.2, 0.4, 0.24)]
        for sd in (1, -1):
            for cx, cy, cr in circles:
                disc_wheel(m, cx, cy, cr, sd * zc, tw * 0.8, "road_wheel_" + culture if cr == tr else "sprocket", tyre="tyre", sides=12)
            track_band(m, circles, sd * zc - tw / 2, sd * zc + tw / 2)
        yt = max(cy + cr for _, cy, cr in circles) + 0.08
        hz = W / 2 - 0.02
        if lay == "halftrack":
            y0 = 0.55
            # armoured bonnet over the engine, then the open crew and troop compartment
            xc = xf - 1.75
            if s.get("sloped"):
                m.prism("z", [(xc, y0), (xf - 0.05, y0), (xf, y0 + 0.45), (xf - 0.6, H - 0.35), (xc, H - 0.25)], -0.6, 0.6, arm)
                m.box(xr, y0, -hz + 0.3, xc, H - 0.15, hz - 0.3, arm, skip=("y+",))      # open-topped troop compartment
                for sd in (1, -1):                                      # sloped upper sides
                    m.prism("z", [(xr, yt), (xc + 0.4, yt), (xc + 0.4, H), (xr + 0.1, H - 0.15)], sd * (hz - 0.3), sd * hz, arm)
            else:
                m.box(xc, y0, -0.62, xf - 0.1, H - 0.45, 0.62, arm)
                m.box(xf - 0.15, y0 + 0.05, -0.55, xf - 0.08, H - 0.5, 0.55, "grille")
                m.box(xr, y0, -hz + 0.3, xc, H, hz - 0.3, arm, skip=("y+",))
                for sd in (1, -1):
                    m.box(xr, yt, sd * (hz - 0.3), xc + 0.3, H, sd * hz, arm)
            m.box(xr + 0.05, y0 + 0.3, -hz + 0.32, xc - 0.05, y0 + 0.33, hz - 0.32, "interior")
            for sd in (1, -1):                                          # benches down the sides
                m.box(xr + 0.3, y0 + 0.33, sd * (hz - 0.75), xc - 0.4, y0 + 0.75, sd * (hz - 0.32), "interior")
            m.box(xc - 0.05, y0 + 0.1, -hz + 0.3, xc + 0.05, H + 0.1, hz - 0.3, arm)   # front plate of the crew space
            m.box(xc + 0.06, H - 0.1, -0.7, xc + 0.08, H + 0.05, -0.1, "vision")
            for sd in (1, -1):
                m.box(xf - 0.95, r * 2 - 0.05, sd * (W / 2 - 0.45), xf - 0.2, r * 2 + 0.03, sd * (W / 2 - 0.05), arm)   # mudguards
            if s.get("roller"):
                m.cyl("z", xf + 0.15, 0.6, 0.18, -0.75, 0.75, "chassis", sides=10)
            mg(m, xc - 0.1, H + 0.35, 0.0, shield=arm if s.get("sloped") else None)
            seat = [round(xc - 0.3, 3), round(H - 0.95, 3), -0.4]
            meta["crew"] = [seat, [seat[0], seat[1], 0.4]] + [[round(xr + 0.6 + i * 0.6, 3), round(H - 0.95, 3), sd * 0.6]
                                                           for i in range(3) for sd in (1, -1)]
        else:
            y0 = 0.3
            m.prism("z", [(xr, y0), (xf - 0.3, y0), (xf, y0 + 0.45), (xf - 0.1, yt + 0.05), (xr + 0.05, yt + 0.05)],
                    -hz + tw + 0.02, hz - tw - 0.02, arm)
            m.box(xr + 0.05, yt + 0.05, -hz, xf - 0.1, H - 0.35, hz, arm, skip=("y+",))         # open hull sides
            m.box(xr + 0.1, yt + 0.06, -hz + 0.05, xf - 0.15, yt + 0.09, hz - 0.05, "interior")
            m.box(xr + 0.3, yt + 0.09, -0.35, xf - 1.6, yt + 0.4, 0.35, arm)      # engine cover in the middle
            m.box(xf - 0.7, H - 0.35, -0.7, xf - 0.62, H, 0.1, arm)                    # front shield of the crew space
            mg(m, xf - 0.65, H + 0.1, -0.35, shield=None)
            seat = [round(xf - 1.1, 3), round(H - 0.9, 3), -0.35]
            meta["crew"] = [seat, [seat[0], seat[1], 0.35], [round(xr + 0.8, 3), round(H - 0.9, 3), 0.0]]
        meta["tracks"] = True
        meta["chimney"] = [round(xf - 1.0, 3), round(H - 0.6, 3)]
    else:
        r = s["r"]
        zt = W / 2 - 0.18
        if s["axles"] == 3:
            xs = [xf - 0.9, xr + 1.6, xr + 0.65]
        else:
            xs = [xf - 1.0, xr + 1.05]
        for x in xs:
            for sd in (1, -1):
                disc_wheel(m, x, r, r, sd * zt, 0.28, face)
            m.cyl("z", x, r, 0.05, -zt, zt, "chassis", sides=6)
        y0 = r + 0.08
        hz = W / 2 - 0.4 if lay == "car" else W / 2 - 0.1
        if lay == "car":
            m.prism("z", [(xr, y0 + 0.2), (xr + 0.3, y0), (xf - 0.45, y0), (xf, y0 + 0.4), (xf - 0.7, H), (xr + 0.5, H), (xr, H - 0.4)], -hz, hz, arm)
            for sd in (1, -1):                                       # wheel arches and stowage boxes
                m.box(xs[0] - 0.55, 2 * r + 0.05, sd * hz, xs[0] + 0.55, 2 * r + 0.1, sd * (W / 2), arm)
                m.box(xs[-1] - 0.55, 2 * r + 0.05, sd * hz, xs[1] + 0.55 if s["axles"] == 3 else xs[-1] + 0.55, 2 * r + 0.1, sd * (W / 2), arm)
                m.box(xs[0] + 0.7, y0 + 0.2, sd * hz, xs[-1] - 0.6, y0 + 0.6, sd * (hz + 0.18), arm)
            m.box(xf - 0.55, H - 0.45, -0.4, xf - 0.5, H - 0.32, 0.4, "vision")
            meta["turret"], trunnion = armoured_gun(m, s, culture, H)
            seat = [round(s["tur"]["x"] - 0.3, 3), round(H + s["tur"]["h"] - 0.3, 3), 0.0]
            meta["crew"] = [seat, [round(xf - 0.9, 3), round(H - 0.8, 3), -0.35]]
        else:                                                        # open-topped scout car
            m.box(xr, y0, -hz, xf - 1.4, H - 0.45, hz, arm, skip=("y+",))
            m.box(xr + 0.05, H - 1.15, -hz + 0.05, xf - 1.45, H - 1.1, hz - 0.05, "interior")
            m.box(xf - 1.4, y0, -0.65, xf - 0.1, y0 + 0.75, 0.65, arm)
            m.box(xf - 0.12, y0 + 0.1, -0.55, xf - 0.08, y0 + 0.7, 0.55, "grille")
            m.box(xf - 1.42, H - 0.45, -hz, xf - 1.37, H - 0.05, hz, arm)         # folding armoured windscreen
            for sd in (1, -1):
                m.box(xs[0] - 0.55, 2 * r + 0.02, sd * (hz - 0.25), xs[0] + 0.55, 2 * r + 0.07, sd * (W / 2 + 0.05), arm)
            if s.get("roller"):
                m.cyl("z", xf + 0.18, 0.62, 0.2, -0.8, 0.8, "chassis", sides=10)
            for sd in (1, -1):                                        # the skate rail round the compartment
                rod(m, (xr + 0.2, H - 0.35, sd * (hz - 0.05)), (xf - 1.5, H - 0.35, sd * (hz - 0.05)), 0.05, "gun_steel")
            mg(m, xf - 1.7, H + 0.1, 0.0)
            mg(m, xr + 0.6, H + 0.1, 0.4)
            seat = [round(xf - 1.9, 3), round(H - 1.0, 3), -0.4]
            meta["crew"] = [seat] + [[round(xr + 0.6 + i * 0.7, 3), round(H - 1.0, 3), sd * 0.5] for i in range(3) for sd in (1, -1)]
        meta["chimney"] = [round(xr + 0.1, 3), round(r + 0.3, 3)]
    meta["seat"] = meta["crew"][0]
    meta["engine"] = "apc"
    return m, meta


# ---------------------------------------------------------------- light cars

# style: "jeep" (flat-fendered open tub), "kubel" (slab-sided bathtub), "tourer" (open car with a hood; roof=True
# has the canvas hood up), "pickup" (light utility with a cab and canvas tilt)
JEEPS = {
    "central_european": dict(label="Kübelwagen Typ 82 (Germany)", style="kubel", L=3.74, W=1.6, wb=2.4, r=0.34),
    "eastern_european": dict(label="GAZ-67 (USSR)", style="jeep", L=3.35, W=1.69, wb=2.1, r=0.4, mg=False),
    "french": dict(label="Laffly V15R (France)", style="tourer", L=4.0, W=1.85, wb=2.5, r=0.42, roof=False),
    "low_countries": dict(label="Ford V8 light car (Netherlands)", style="tourer", L=4.3, W=1.75, wb=2.7, r=0.38, roof=True),
    "mediterranean": dict(label="Fiat 508 CM Coloniale (Italy)", style="tourer", L=3.53, W=1.43, wb=2.42, r=0.33, roof=False),
    "anglo_american": dict(label="Willys MB 'Jeep' (USA)", style="jeep", L=3.36, W=1.58, wb=2.03, r=0.37, mg=True),
    "east_asian": dict(label="Type 95 Kurogane (Japan)", style="tourer", L=3.6, W=1.52, wb=2.0, r=0.35, roof=True),
    "nordic": dict(label="Volvo TPV (Sweden)", style="tourer", L=4.6, W=2.0, wb=2.8, r=0.45, roof=True),
    "north_african": dict(label="Austin 10 light utility 'Tilly' (Britain)", style="pickup", L=3.96, W=1.6, wb=2.4, r=0.34),
    "south_american": dict(label="Willys MB (Brazil)", style="jeep", L=3.36, W=1.58, wb=2.03, r=0.37, mg=True),
}


def jeep(culture):
    s = JEEPS[culture]
    L, W, r = s["L"], s["W"], s["r"]
    paint = "truck_" + culture
    canv = "canvas_" + culture
    m = CM("jeep_" + culture, L)
    xf, xr = L / 2, -L / 2
    xa = xf - 0.55 - (0.15 if s["style"] == "tourer" else 0)
    xb = xa - s["wb"]
    zt = W / 2 - 0.15
    for x in (xa, xb):
        for sd in (1, -1):
            disc_wheel(m, x, r, r, sd * zt, 0.2, "truck_wheel_" + culture)
        m.cyl("z", x, r, 0.04, -zt, zt, "chassis", sides=6)
    y0 = r + 0.12
    belt = y0 + 0.62
    hw = W / 2 - 0.05
    xcowl = xa - 0.35
    st = s["style"]
    if st == "kubel":
        m.prism("z", [(xr + 0.1, y0), (xf - 0.25, y0), (xf, y0 + 0.35), (xf - 0.15, belt - 0.05), (xcowl, belt), (xr + 0.25, belt), (xr, y0 + 0.35)],
                -hw + 0.08, hw - 0.08, paint)
        for sd in (1, -1):
            m.prism("z", [(xr + 0.25, y0 + 0.15), (xf - 0.4, y0 + 0.15), (xcowl, belt), (xr + 0.25, belt)], sd * (hw - 0.08), sd * hw, paint)
    else:
        m.box(xcowl, y0, -0.45, xf - 0.08, belt + 0.05, 0.45, paint)                      # bonnet
        m.box(xf - 0.1, y0 + 0.05, -0.4, xf - 0.04, belt, 0.4, "grille")
        m.box(xr, y0, -hw, xcowl, belt, hw, paint, skip=("y+",))                          # the tub
        for sd in (1, -1):                                                             # mudguards
            for x in (xa, xb):
                m.box(x - r - 0.15, 2 * r + 0.05, sd * (zt - 0.15), x + r + 0.15, 2 * r + 0.1, sd * (zt + 0.15), paint)
        if st == "pickup":
            m.box(xcowl - 1.0, belt, -hw, xcowl, belt + 0.75, hw, paint, skip=("x+",))
            m.box(xcowl - 0.02, belt, -hw + 0.06, xcowl + 0.02, belt + 0.7, hw - 0.06, "glass")
            m.arc_roof(xr, xcowl - 1.0, hw, belt + 0.3, 0.3, canv)
    m.box(xr + 0.1, y0 + 0.02, -hw + 0.1, xcowl - 0.05, y0 + 0.06, hw - 0.1, "interior")
    for sd in (1, -1):
        m.box(xcowl - 0.75, y0 + 0.05, sd * 0.1, xcowl - 0.25, y0 + 0.4, sd * (hw - 0.12), canv)        # front seats
    m.box(xr + 0.2, y0 + 0.05, -hw + 0.12, xr + 0.75, y0 + 0.4, hw - 0.12, canv)                       # rear bench
    m.cyl("x", belt + 0.18, -0.35, 0.18, xcowl - 0.28, xcowl - 0.24, "chassis", sides=10)                # steering wheel
    if st != "pickup":                                                                  # windscreen frame and glass
        m.box(xcowl - 0.04, belt, -hw + 0.04, xcowl, belt + 0.45, hw - 0.04, "glass")
        m.box(xcowl - 0.05, belt + 0.45, -hw + 0.04, xcowl + 0.01, belt + 0.5, hw - 0.04, paint)
    if st == "tourer" and s.get("roof"):
        m.box(xr + 0.05, belt + 0.62, -hw, xcowl, belt + 0.68, hw, canv)
        for x in (xr + 0.1, xcowl - 0.6):
            for sd in (1, -1):
                m.box(x, belt, sd * (hw - 0.04), x + 0.05, belt + 0.62, sd * hw, "chassis")
    elif st != "pickup":                                                               # folded hood at the back
        m.cyl("z", xr + 0.25, belt + 0.1, 0.12, -hw, hw, canv, sides=8)
    m.cyl("z", xr - 0.12, y0 + 0.4, r * 0.95, -0.12, 0.12, "tyre", cap="truck_wheel_" + culture, sides=12)   # spare wheel
    for sd in (1, -1):
        m.cyl("x", belt - 0.05, sd * 0.5, 0.08, xf - 0.12, xf, "chrome", sides=8)
    if s.get("mg"):
        mg(m, xcowl - 1.2, belt + 0.75, 0.0)
    seat = [round(xcowl - 0.5, 3), round(y0 + 0.1, 3), -0.4 if culture not in ("north_african",) else 0.4]
    meta = {"label": s["label"], "culture": culture, "kind": "jeep", "seat": seat,
            "crew": [seat, [seat[0], seat[1], -seat[2]], [round(xr + 0.5, 3), seat[1], -0.35], [round(xr + 0.5, 3), seat[1], 0.35]],
            "chimney": [round(xr, 3), round(r, 3)], "engine": "jeep"}
    return m, meta


# ---------------------------------------------------------------- aircraft

# role: L length, span, fw/fh fuselage max width/height, engine radial/inline, engines: "nose", "twin", "three",
# "four"; wing: low/mid/high/gull/parasol(biplane); cr/ct root and tip chord; dihedral (deg); tail single/twin;
# gear tail/tricycle, gear retract/fixed/spats; canopy bubble/framed/long/glass (glazed cabin)/open; blades; nose
# glazed (bombers); pitch: degrees nose-up on the ground
PLANES = {
    # close air support
    "cas_central_european": dict(label="Junkers Ju 87 D Stuka (Germany)", L=11.5, span=13.8, fw=1.1, fh=1.55, engine="inline", engines="nose",
                                 wing="gull", cr=2.9, ct=1.4, dihedral=8, gear="spats", canopy="long", blades=3, bomb=True, siren=True, pitch=12),
    "cas_eastern_european": dict(label="Ilyushin Il-2 Sturmovik (USSR)", L=11.6, span=14.6, fw=1.2, fh=1.5, engine="inline", engines="nose",
                                 wing="low", cr=3.3, ct=1.4, dihedral=5, gear="retract", canopy="long", blades=3, bomb=True, pitch=12),
    "cas_french": dict(label="Breguet 693 (France)", L=9.67, span=15.37, fw=1.2, fh=1.6, engine="radial", engines="twin", wing="mid",
                       cr=2.6, ct=1.3, dihedral=5, tail="twin", gear="retract", canopy="framed", blades=3, nose_glazed=False, pitch=11),
    "cas_low_countries": dict(label="Fokker C.X (Netherlands)", L=9.2, span=12.0, fw=1.0, fh=1.3, engine="inline", engines="nose",
                              wing="biplane", cr=1.8, ct=1.6, dihedral=2, gear="fixed", canopy="open", blades=2, pitch=12),
    "cas_mediterranean": dict(label="Breda Ba.65 (Italy)", L=9.3, span=12.1, fw=1.15, fh=1.5, engine="radial", engines="nose", wing="low",
                              cr=2.6, ct=1.3, dihedral=5, gear="retract", canopy="framed", blades=3, bomb=True, pitch=12),
    "cas_anglo_american": dict(label="Republic P-47D Thunderbolt (USA)", L=11.0, span=12.4, fw=1.3, fh=1.8, engine="radial", engines="nose",
                               wing="low", cr=2.9, ct=1.3, dihedral=4, gear="retract", canopy="bubble", blades=4, bomb=True, pitch=12),
    "cas_east_asian": dict(label="Mitsubishi Ki-51 'Sonia' (Japan)", L=9.2, span=12.1, fw=1.15, fh=1.45, engine="radial", engines="nose",
                           wing="low", cr=2.5, ct=1.2, dihedral=6, gear="spats", canopy="long", blades=3, bomb=True, pitch=12),
    "cas_nordic": dict(label="Saab 17 (Sweden)", L=9.8, span=13.7, fw=1.15, fh=1.5, engine="radial", engines="nose", wing="low",
                       cr=2.7, ct=1.3, dihedral=6, gear="retract", canopy="long", blades=3, bomb=True, pitch=12),
    "cas_north_african": dict(label="Hawker Hurricane IID (Britain)", L=9.84, span=12.19, fw=1.05, fh=1.6, engine="inline", engines="nose",
                              wing="low", cr=2.6, ct=1.2, dihedral=4, gear="retract", canopy="framed", blades=3, pods=True, pitch=12),
    "cas_south_american": dict(label="Northrop 8A-2 (Argentina)", L=9.65, span=14.55, fw=1.15, fh=1.5, engine="radial", engines="nose",
                               wing="low", cr=2.8, ct=1.2, dihedral=6, gear="spats", canopy="long", blades=3, bomb=True, pitch=12),
    # fighters
    "fighter_central_european": dict(label="Messerschmitt Bf 109 G (Germany)", L=9.0, span=9.92, fw=0.95, fh=1.35, engine="inline", engines="nose",
                                     wing="low", cr=2.2, ct=1.1, dihedral=6, gear="retract", canopy="framed", blades=3, pitch=13),
    "fighter_eastern_european": dict(label="Yakovlev Yak-9 (USSR)", L=8.55, span=9.74, fw=0.95, fh=1.35, engine="inline", engines="nose",
                                     wing="low", cr=2.3, ct=1.0, dihedral=6, gear="retract", canopy="framed", blades=3, pitch=12),
    "fighter_french": dict(label="Dewoitine D.520 (France)", L=8.76, span=10.2, fw=0.95, fh=1.35, engine="inline", engines="nose",
                           wing="low", cr=2.4, ct=1.0, dihedral=6, gear="retract", canopy="framed", blades=3, pitch=12),
    "fighter_low_countries": dict(label="Fokker D.XXI (Netherlands)", L=8.2, span=11.0, fw=1.15, fh=1.4, engine="radial", engines="nose",
                                  wing="low", cr=2.3, ct=1.1, dihedral=5, gear="spats", canopy="framed", blades=3, pitch=12),
    "fighter_mediterranean": dict(label="Macchi C.202 Folgore (Italy)", L=8.85, span=10.58, fw=0.95, fh=1.4, engine="inline", engines="nose",
                                  wing="low", cr=2.3, ct=1.0, dihedral=5, gear="retract", canopy="framed", blades=3, pitch=12),
    "fighter_anglo_american": dict(label="North American P-51D Mustang (USA)", L=9.83, span=11.28, fw=1.0, fh=1.45, engine="inline",
                                   engines="nose", wing="low", cr=2.6, ct=1.1, dihedral=5, gear="retract", canopy="bubble", blades=4,
                                   scoop=True, pitch=11),
    "fighter_east_asian": dict(label="Mitsubishi A6M2 Zero (Japan)", L=9.06, span=12.0, fw=1.05, fh=1.4, engine="radial", engines="nose",
                               wing="low", cr=2.4, ct=1.0, dihedral=6, gear="retract", canopy="long", blades=3, pitch=12),
    "fighter_nordic": dict(label="FFVS J 22 (Sweden)", L=7.8, span=10.0, fw=1.1, fh=1.4, engine="radial", engines="nose", wing="low",
                           cr=2.2, ct=1.0, dihedral=6, gear="retract", canopy="framed", blades=3, pitch=12),
    "fighter_north_african": dict(label="Supermarine Spitfire Mk V (Britain)", L=9.12, span=11.23, fw=0.95, fh=1.4, engine="inline",
                                  engines="nose", wing="low", cr=2.5, ct=0.9, dihedral=6, elliptic=True, gear="retract", canopy="framed",
                                  blades=3, pitch=12),
    "fighter_south_american": dict(label="Curtiss Hawk 75 (Argentina)", L=8.7, span=11.38, fw=1.15, fh=1.45, engine="radial", engines="nose",
                                   wing="low", cr=2.4, ct=1.1, dihedral=6, gear="retract", canopy="framed", blades=3, pitch=12),
    # bombers
    "bomber_central_european": dict(label="Heinkel He 111 H (Germany)", L=16.4, span=22.6, fw=1.75, fh=2.2, engine="inline_annular",
                                    engines="twin", wing="low", cr=5.0, ct=1.8, dihedral=5, gear="retract", canopy="none", nose_glazed=True,
                                    blades=3, turret=False, pitch=10),
    "bomber_eastern_european": dict(label="Petlyakov Pe-2 (USSR)", L=12.66, span=17.16, fw=1.3, fh=1.65, engine="inline", engines="twin",
                                    wing="low", cr=3.6, ct=1.4, dihedral=6, tail="twin", gear="retract", canopy="long", nose_glazed=True,
                                    blades=3, pitch=10),
    "bomber_french": dict(label="Lioré et Olivier LeO 451 (France)", L=17.17, span=22.52, fw=1.6, fh=2.0, engine="radial", engines="twin",
                          wing="low", cr=4.5, ct=1.6, dihedral=6, tail="twin", gear="retract", canopy="framed", nose_glazed=True,
                          blades=3, pitch=9),
    "bomber_low_countries": dict(label="Fokker T.V (Netherlands)", L=16.0, span=21.0, fw=1.6, fh=2.0, engine="radial", engines="twin",
                                 wing="high", cr=4.0, ct=2.0, dihedral=3, gear="retract", canopy="framed", nose_glazed=True,
                                 blades=3, pitch=9),
    "bomber_mediterranean": dict(label="Savoia-Marchetti SM.79 Sparviero (Italy)", L=16.2, span=21.2, fw=1.6, fh=2.0, engine="radial",
                                 engines="three", wing="low", cr=4.6, ct=1.7, dihedral=4, gear="retract", canopy="framed",
                                 hump=True, blades=3, pitch=10),
    "bomber_anglo_american": dict(label="Boeing B-17G Flying Fortress (USA)", L=22.66, span=31.62, fw=2.3, fh=2.6, engine="radial",
                                  engines="four", wing="low", cr=6.0, ct=2.3, dihedral=4.5, gear="retract", canopy="framed",
                                  nose_glazed=True, blades=3, turret=True, big_fin=True, pitch=10),
    "bomber_east_asian": dict(label="Mitsubishi G4M 'Betty' (Japan)", L=20.0, span=25.0, fw=2.0, fh=2.3, engine="radial", engines="twin",
                              wing="mid", cr=5.0, ct=1.8, dihedral=4, gear="retract", canopy="framed", nose_glazed=True, blades=4,
                              turret=True, pitch=10),
    "bomber_nordic": dict(label="Saab 18 (Sweden)", L=13.2, span=17.0, fw=1.35, fh=1.8, engine="radial", engines="twin", wing="mid",
                          cr=3.6, ct=1.4, dihedral=5, tail="twin", gear="retract", canopy="long", nose_glazed=True, blades=3, pitch=10),
    "bomber_north_african": dict(label="Avro Lancaster (Britain)", L=21.1, span=31.1, fw=1.8, fh=2.6, engine="inline", engines="four",
                                 wing="mid", cr=5.5, ct=2.0, dihedral=5, tail="twin", gear="retract", canopy="framed", nose_glazed=True,
                                 blades=3, turret=True, pitch=10),
    "bomber_south_american": dict(label="Martin 139 (Argentina)", L=13.6, span=21.5, fw=1.5, fh=1.9, engine="radial", engines="twin",
                                  wing="mid", cr=4.2, ct=1.6, dihedral=5, gear="retract", canopy="long", nose_glazed=True, blades=3,
                                  turret=True, pitch=10),
    # reconnaissance
    "recon_central_european": dict(label="Fieseler Fi 156 Storch (Germany)", L=9.9, span=14.25, fw=1.0, fh=1.5, engine="inline",
                                   engines="nose", wing="high", cr=2.3, ct=2.0, dihedral=1, gear="fixed", canopy="glass", blades=2,
                                   long_legs=True, pitch=13),
    "recon_eastern_european": dict(label="Polikarpov Po-2 (USSR)", L=8.17, span=11.4, fw=0.95, fh=1.25, engine="radial", engines="nose",
                                   wing="biplane", cr=1.65, ct=1.5, dihedral=2, gear="fixed", canopy="open", blades=2, pitch=12),
    "recon_french": dict(label="Potez 63.11 (France)", L=10.93, span=16.0, fw=1.2, fh=1.7, engine="radial", engines="twin", wing="low",
                         cr=3.0, ct=1.3, dihedral=6, tail="twin", gear="retract", canopy="long", nose_glazed=True, blades=3, pitch=10),
    "recon_low_countries": dict(label="Fokker C.V-D (Netherlands)", L=9.3, span=15.3, fw=1.0, fh=1.3, engine="inline", engines="nose",
                                wing="biplane", cr=2.0, ct=1.8, dihedral=2, gear="fixed", canopy="open", blades=2, pitch=12),
    "recon_mediterranean": dict(label="IMAM Ro.37bis (Italy)", L=8.56, span=11.08, fw=1.0, fh=1.35, engine="radial", engines="nose",
                                wing="biplane", cr=1.7, ct=1.5, dihedral=2, gear="spats", canopy="open", blades=2, pitch=12),
    "recon_anglo_american": dict(label="Piper L-4 Grasshopper (USA)", L=6.71, span=10.73, fw=0.75, fh=1.2, engine="inline", engines="nose",
                                 wing="high", cr=1.6, ct=1.6, dihedral=1, gear="fixed", canopy="glass", blades=2, pitch=11),
    "recon_east_asian": dict(label="Mitsubishi Ki-15 (Japan)", L=8.7, span=12.0, fw=1.05, fh=1.4, engine="radial", engines="nose",
                             wing="low", cr=2.5, ct=1.1, dihedral=6, gear="spats", canopy="long", blades=3, pitch=12),
    "recon_nordic": dict(label="Fieseler S 14 (Swedish Storch)", L=9.9, span=14.25, fw=1.0, fh=1.5, engine="inline", engines="nose",
                         wing="high", cr=2.3, ct=2.0, dihedral=1, gear="fixed", canopy="glass", blades=2, long_legs=True, pitch=13),
    "recon_north_african": dict(label="Westland Lysander (Britain)", L=9.3, span=15.24, fw=1.1, fh=1.6, engine="radial", engines="nose",
                                wing="high", cr=2.4, ct=1.5, dihedral=2, gear="spats", canopy="glass", blades=3, pitch=12),
    "recon_south_american": dict(label="Vought O2U Corsair (Argentina)", L=7.8, span=10.97, fw=1.0, fh=1.3, engine="radial", engines="nose",
                                 wing="biplane", cr=1.6, ct=1.5, dihedral=2, gear="fixed", canopy="open", blades=2, pitch=12),
}

PROP_SPIN = 1.9           # radians per tick at full throttle


def prop(m, x, y, z, R, blades, spinner):
    """a propeller turning about the shaft (x) through (y, z): spinner and blades"""
    with m.grp("r", x, y, PROP_SPIN, z):
        m.cone("x", y, z, R * 0.16, 0.02, x, x + R * 0.28, spinner, sides=10, caps=(True, False))
        for k in range(blades):
            a = TAU * k / blades + 0.3
            dy, dz = math.sin(a), math.cos(a)
            py, pz = -dz, dy                                # across the blade
            w0, w1 = 0.13 * R / 1.6, 0.09 * R / 1.6
            r0, r1 = R * 0.12, R
            pts = [(x + 0.04, y + dy * r0 + py * w0, z + dz * r0 + pz * w0), (x + 0.04, y + dy * r1 + py * w1, z + dz * r1 + pz * w1),
                   (x + 0.04, y + dy * r1 - py * w1, z + dz * r1 - pz * w1), (x + 0.04, y + dy * r0 - py * w0, z + dz * r0 - pz * w0)]
            uv = [(0, 0), (1, 0), (1, 0.4), (0, 0.4)]
            m.quad("prop_blade", pts, uv)
            m.quad("prop_blade", pts[::-1], uv[::-1])


def wing(m, x_le, y, z0, span_half, cr, ct, dihedral, top, under, sweep=0.0, elliptic=False, gull=False, t_root=0.15, t_tip=0.09,
         side=1, n=6):
    """one wing from the root (z0) out to the tip, lofted from airfoil sections"""
    rings = []
    yz = y
    for i in range(n + 1):
        f = i / n
        z = z0 + (span_half - z0) * f
        if elliptic:
            c = max(ct * 0.45, cr * math.sqrt(max(0.0, 1 - f ** 2.2)))
        else:
            c = cr + (ct - cr) * f
        if gull:                                      # inverted gull: down to the knee, then up
            yz = y - math.tan(math.radians(14)) * min(f, 0.32) * (span_half - z0) \
                + math.tan(math.radians(dihedral)) * max(0.0, f - 0.32) * (span_half - z0)
        else:
            yz = y + math.tan(math.radians(dihedral)) * (z - z0)
        xl = x_le - sweep * f - (cr - c) * 0.25
        t = (t_root + (t_tip - t_root) * f) * c
        sec = [(xl, yz), (xl - 0.25 * c, yz + t * 0.6), (xl - 0.7 * c, yz + t * 0.35), (xl - c, yz + 0.01),
               (xl - c, yz - 0.01), (xl - 0.6 * c, yz - t * 0.3), (xl - 0.2 * c, yz - t * 0.35)]
        rings.append([(px, py, side * z) for px, py in sec])
    loft(m, rings, lambda nrm, i: top if nrm[1] > -0.2 else under, caps=(False, True), axis=2)
    return rings


def fuselage_rings(s, yc, L):
    """stations along the fuselage: (fraction from the nose, width, top, bottom, centre lift)"""
    fw, fh = s["fw"] / 2, s["fh"] / 2
    radial = s["engine"] == "radial" and s["engines"] in ("nose", "three")
    if s["engines"] in ("twin", "four"):
        prof = [(0.0, 0.35, 0.4, 0.4, -0.05), (0.04, 0.75, 0.75, 0.75, 0.0), (0.12, 0.95, 0.95, 0.95, 0.0), (0.3, 1.0, 1.0, 1.0, 0.0),
                (0.55, 0.92, 0.95, 0.92, 0.02), (0.8, 0.5, 0.6, 0.45, 0.12), (1.0, 0.14, 0.32, 0.12, 0.22)]
    elif radial:
        prof = [(0.0, 0.95, 0.95, 0.95, 0.0), (0.12, 1.0, 1.0, 1.0, 0.0), (0.35, 1.0, 1.0, 1.0, 0.0), (0.55, 0.85, 0.9, 0.85, 0.02),
                (0.8, 0.45, 0.55, 0.42, 0.1), (1.0, 0.12, 0.3, 0.1, 0.2)]
    else:
        prof = [(0.0, 0.32, 0.4, 0.4, -0.05), (0.06, 0.65, 0.7, 0.75, -0.02), (0.2, 0.92, 0.9, 0.95, 0.0), (0.4, 1.0, 1.0, 1.0, 0.0),
                (0.6, 0.8, 0.85, 0.8, 0.03), (0.82, 0.45, 0.55, 0.42, 0.1), (1.0, 0.12, 0.3, 0.1, 0.2)]
    xn = L / 2
    out = []
    for f, w, t, b, lift in prof:
        x = xn - f * L
        out.append(section(x, yc + lift * fh * 2, 0.0, max(0.05, w * fw), max(0.05, t * fh), max(0.05, b * fh), n=12))
    return out, prof


def nacelle(m, s, x, y, z, R, top, under, glazed=False):
    """an engine nacelle: cowling ahead of the wing, tapering back over it, propeller in front"""
    radial = s["engine"] in ("radial", "inline_annular")
    L = R * 4.5
    rings = [section(x, y, z, R * (0.95 if radial else 0.55), R * (0.95 if radial else 0.6), R * (0.95 if radial else 0.6), n=10),
             section(x - R * 0.9, y, z, R, R, R, n=10), section(x - L * 0.6, y, z, R * 0.85, R * 0.85, R * 0.9, n=10),
             section(x - L, y + R * 0.1, z, R * 0.2, R * 0.25, R * 0.3, n=10)]
    loft(m, rings, lambda nrm, i: top if nrm[1] > -0.3 else under, caps=(not radial, True))
    if radial:
        m.cyl("x", y, z, R * 0.93, x - 0.01, x + 0.005, "radial_face", cap="radial_face", sides=12, caps=(False, True))
    for sd in (1, -1):                                     # exhaust stubs
        m.box(x - R * 1.0, y + R * 0.2, z + sd * R * 0.95, x - R * 0.6, y + R * 0.32, z + sd * (R * 0.95 + 0.06), "exhaust")


def tail(m, s, yc, L, top, under):
    span = s["span"]
    xt = -L / 2
    fh = s["fh"]
    ty = yc + fh * 0.42
    sc = max(1.4, L * 0.11)
    stab_half = max(1.6, span * 0.18)
    wing(m, xt + sc + 0.2, ty, 0.1, stab_half, sc, sc * 0.55, 0, top, under, sweep=sc * 0.2, t_root=0.1, t_tip=0.08, side=1, n=2)
    wing(m, xt + sc + 0.2, ty, 0.1, stab_half, sc, sc * 0.55, 0, top, under, sweep=sc * 0.2, t_root=0.1, t_tip=0.08, side=-1, n=2)
    fin_h = fh * (1.35 if s.get("big_fin") else 1.05) * (1.0 if s.get("tail") != "twin" else 0.75)
    fl = sc * (1.6 if s.get("big_fin") else 1.15)
    fins = [0.0] if s.get("tail") != "twin" else [stab_half, -stab_half]
    for fz in fins:
        poly = [(xt + 0.05, ty - (0.0 if fz == 0 else fin_h * 0.4)), (xt + fl, ty - (0.0 if fz == 0 else fin_h * 0.3)),
                (xt + fl * 0.35, ty + fin_h), (xt + 0.05, ty + fin_h * 0.95)]
        th = 0.06 if fz == 0 else 0.05
        m.prism("z", poly, fz - th, fz + th, top)
    return ty


def gear_leg(m, x, ytop, z, rw, kind, retract, spats, wheel_x=None):
    """a main or tail wheel and its leg; retractable gear is its own group (hidden in flight)"""
    wx = x if wheel_x is None else wheel_x

    def body():
        rod(m, (x, ytop, z), (wx, rw, z), 0.07 if rw > 0.2 else 0.04, "gun_steel")
        m.cyl("z", wx, rw, rw, z - rw * 0.35, z + rw * 0.35, "tyre", cap="small_wheel_black", sides=12)
        if spats:
            m.cone("x", rw * 0.95, z, rw * 0.5, rw * 0.3, wx - rw * 1.3, wx - rw * 0.2, kind, sides=8, caps=(False, True))
            m.cone("x", rw * 0.95, z, rw * 0.3, rw * 0.55, wx - rw * 0.2, wx + rw * 0.9, kind, sides=8, caps=(False, True))
            m.box(wx - rw * 1.1, rw * 0.5, z - rw * 0.4, wx + rw * 0.85, rw * 1.5, z + rw * 0.4, kind)
    if retract:
        with m.grp("g", wx, rw, 0):
            body()
    else:
        body()


def plane(name):
    s = dict(tail="single")
    s.update(PLANES[name])
    culture = name.split("_", 1)[1]
    top, under = "plane_top_" + culture, "plane_under_" + culture
    L, span = s["L"], s["span"]
    m = CM(name, L)
    retract = s["gear"] == "retract"
    spats = s["gear"] == "spats"
    big = s["engines"] in ("twin", "three", "four")
    rw = 0.55 if L > 15 else 0.45 if big else 0.32
    fh = s["fh"]
    # main gear and fuselage height: props clear the ground on the tail-down stance
    prop_r = min(1.95, max(1.0, span * 0.085)) if not big else min(2.0, max(1.3, span * 0.065))
    if s["engines"] == "nose":
        yc = max(1.55, prop_r + 0.25) + (0.5 if s.get("long_legs") else 0.0)
    else:
        yc = max(1.6, rw * 2 + fh * 0.65)
    if s["wing"] == "high":
        yc = max(yc - 0.15, fh * 0.55 + rw * 2.2)
    rings, prof = fuselage_rings(s, yc, L)
    xn = L / 2
    glazed_to = xn - 0.09 * L if s.get("nose_glazed") else None

    def fus_mat(nrm, i):
        if glazed_to is not None and rings[i][0][0] > glazed_to:
            return "glazing"
        return top if nrm[1] > -0.25 else under
    loft(m, rings, fus_mat)
    # wings
    wy = {"low": yc - fh * 0.32, "mid": yc - fh * 0.05, "high": yc + fh * 0.46, "gull": yc - fh * 0.15, "biplane": yc - fh * 0.38}[s["wing"]]
    x_le = xn - L * (0.28 if s["engines"] == "nose" else 0.32) + (0.25 if s["wing"] == "biplane" else 0)
    fw = s["fw"] / 2
    wkw = dict(sweep=s["cr"] - s["ct"] if not s.get("elliptic") else 0.2, elliptic=s.get("elliptic", False), gull=s["wing"] == "gull")
    for sd in (1, -1):
        wing(m, x_le, wy, fw * 0.6, span / 2, s["cr"], s["ct"], s["dihedral"], top, under, side=sd, **wkw)
    if s["wing"] == "biplane":                              # the upper wing on cabane and interplane struts
        uy = yc + fh * 0.55 + 0.25
        for sd in (1, -1):
            wing(m, x_le + 0.35, uy, 0.0, span / 2, s["cr"], s["ct"], s["dihedral"] * 0.5, top, under, side=sd, sweep=0.1)
            zs = span / 2 * 0.62
            for dx in (-0.35, -s["cr"] + 0.4):
                rod(m, (x_le + dx, wy + math.tan(math.radians(s["dihedral"])) * zs, sd * zs),
                    (x_le + 0.35 + dx, uy + math.tan(math.radians(s["dihedral"] * 0.5)) * zs, sd * zs), 0.06, "gun_steel")
                rod(m, (x_le + dx + 0.1, yc + fh * 0.4, sd * 0.3), (x_le + 0.35 + dx, uy, sd * 0.5), 0.05, "gun_steel")
    if s["wing"] == "high" and not big:                     # lift struts from the lower fuselage
        for sd in (1, -1):
            zs = span / 2 * 0.45
            rod(m, (x_le - 0.4, yc - fh * 0.35, sd * fw * 0.9), (x_le - 0.4, wy + 0.02, sd * zs), 0.06, top)
            rod(m, (x_le - 0.4, yc - fh * 0.35, sd * fw * 0.9), (x_le - s["cr"] + 0.4, wy + 0.02, sd * zs), 0.06, top)
    ty = tail(m, s, yc, L, top, under)
    # engines and propellers
    spinner = top if culture not in ("anglo_american",) else "spinner_black"
    if s["engines"] in ("nose", "three"):
        R = fw * 0.95
        if s["engine"] == "radial":
            m.cyl("x", yc, 0.0, R * 0.92, xn - 0.02, xn + 0.005, "radial_face", cap="radial_face", sides=12, caps=(False, True))
        prop(m, xn + 0.04, yc, 0.0, prop_r, s["blades"], spinner)
        for sd in (1, -1):
            m.box(xn - L * 0.1, yc + 0.0, sd * (fw * 0.92), xn - L * 0.05, yc + 0.12, sd * (fw * 0.92 + 0.05), "exhaust")
    nac = []
    if s["engines"] in ("twin", "three"):
        nac = [0.32]
    elif s["engines"] == "four":
        nac = [0.24, 0.45]
    Rn = 0.62 if L > 15 else 0.5
    for f in nac:
        for sd in (1, -1):
            z = sd * span / 2 * f
            yz = wy + math.tan(math.radians(s["dihedral"])) * (abs(z) - fw * 0.6) + (0.1 if s["wing"] != "high" else -0.15)
            x = x_le + Rn * 1.6
            nacelle(m, s, x, yz, z, Rn, top, under)
            prop(m, x + 0.04, yz, z, prop_r, s["blades"], spinner)
    # cockpit: canopy or glazed cabin
    cx = xn - L * (0.38 if s["engines"] == "nose" else 0.16)
    ctop = yc + fh * 0.5
    can = s["canopy"]
    if can in ("framed", "long", "bubble"):
        ln = {"framed": 1.6, "long": 2.9, "bubble": 1.7}[can] * (1.15 if big else 1.0)
        hw, hh = fw * 0.55, 0.48 if can != "bubble" else 0.55
        rs = [section(cx + 0.2, ctop - 0.1, 0, hw * 0.4, 0.05, 0.05, n=10, plane="x"),
              section(cx - 0.25, ctop - 0.12, 0, hw, hh * 0.85, 0.05, n=10),
              section(cx - ln * 0.55, ctop - 0.12, 0, hw, hh, 0.05, n=10),
              section(cx - ln, ctop - 0.12, 0, hw * (0.85 if can == "bubble" else 0.6), hh * (0.7 if can == "bubble" else 0.45), 0.05, n=10)]
        loft(m, rs, "canopy")
    elif can == "glass":                                    # Storch/Lysander style cabin glazed all round
        rs = [section(cx + 0.3, yc + fh * 0.1, 0, fw * 0.9, fh * 0.45, fh * 0.2, n=10),
              section(cx - 1.4, yc + fh * 0.15, 0, fw * 0.9, fh * 0.47, fh * 0.2, n=10)]
        loft(m, rs, "canopy")
    elif can == "open":
        for k in range(2):
            m.box(cx - k * 1.1 - 0.55, ctop - 0.05, -fw * 0.45, cx - k * 1.1, ctop + 0.02, fw * 0.45, "cockpit")
            m.box(cx - k * 1.1 + 0.02, ctop, -fw * 0.4, cx - k * 1.1 + 0.06, ctop + 0.25, fw * 0.4, "canopy")
    if s.get("hump"):                                       # SM.79's dorsal "hunchback"
        loft(m, [section(cx - 0.3, ctop - 0.2, 0, fw * 0.5, 0.05, 0.05, n=10), section(cx - 1.2, ctop - 0.2, 0, fw * 0.55, 0.75, 0.05, n=10),
                 section(cx - 3.2, ctop - 0.2, 0, fw * 0.4, 0.3, 0.05, n=10)], top)
    if s.get("turret"):                                     # dorsal turret
        tx = cx - (2.2 if L > 18 else 1.6)
        loft(m, [section(tx + 0.6, ctop - 0.15, 0, 0.6, 0.05, 0.05, n=10), section(tx, ctop - 0.15, 0, 0.62, 0.55, 0.05, n=10),
                 section(tx - 0.6, ctop - 0.15, 0, 0.55, 0.05, 0.05, n=10)], "glazing")
        for sd in (1, -1):
            m.cyl("x", ctop + 0.3, sd * 0.15, 0.03, tx, tx + 1.3, "gun_steel", sides=6)
        if L > 18:                                          # tail gunner's position
            loft(m, [section(-L / 2 + 1.2, ty - fh * 0.42 + 0.1, 0, 0.35, 0.4, 0.4, n=10),
                     section(-L / 2 - 0.15, ty - fh * 0.42 + 0.1, 0, 0.2, 0.22, 0.22, n=10)], "glazing")
    if s.get("scoop"):                                      # P-51's belly radiator scoop
        loft(m, [section(x_le - 0.5, yc - fh * 0.5, 0, 0.3, 0.05, 0.3, n=10), section(x_le - 2.2, yc - fh * 0.52, 0, 0.35, 0.05, 0.4, n=10),
                 section(x_le - 3.2, yc - fh * 0.45, 0, 0.15, 0.05, 0.1, n=10)], under)
    if s.get("bomb"):                                       # a bomb under the belly
        by = yc - fh * 0.5 - 0.35
        m.cone("x", by, 0.0, 0.2, 0.05, x_le - 0.8, x_le - 2.3, "bomb", sides=8)
        m.cone("x", by, 0.0, 0.2, 0.08, x_le - 0.8, x_le - 0.4, "bomb", sides=8)
        m.box(x_le - 1.9, by + 0.15, -0.04, x_le - 1.0, yc - fh * 0.45, 0.04, "gun_steel")          # the crutch
    if s.get("pods"):                                       # Hurricane IID's 40 mm gun pods
        for sd in (1, -1):
            z = sd * span * 0.17
            m.cyl("x", wy - 0.2, z, 0.13, x_le - 1.6, x_le + 0.9, under, sides=8)
            m.cyl("x", wy - 0.2, z, 0.05, x_le + 0.9, x_le + 1.4, "gun_steel", sides=6)
    if s.get("siren"):                                      # the Stuka's "Jericho trumpets" on the gear legs
        pass
    # landing gear: main wheels just behind the leading edge, tail wheel or nose wheel
    gx = x_le + (0.2 if s["gear"] != "fixed" else 0.0)
    pitch = s["pitch"]
    if big and nac:
        gzs = [sd * span / 2 * nac[0] for sd in (1, -1)]
    else:
        gzs = [sd * max(fw * 1.3, span * 0.12) for sd in (1, -1)]
    for gz in gzs:
        ytop = wy + (math.tan(math.radians(s["dihedral"])) * (abs(gz) - fw * 0.6) if s["wing"] != "high" else -fh * 0.9)
        if s["wing"] == "high":
            ytop = yc - fh * 0.4
        gear_leg(m, gx, ytop, gz, rw, under if spats else top, retract, spats, wheel_x=gx + (0.15 if s.get("long_legs") else 0.0))
        if s["wing"] == "high" or s["wing"] == "biplane" or s.get("long_legs"):
            rod(m, (gx - 0.5, yc - fh * 0.45, 0.0), (gx, rw, gz), 0.05, "gun_steel")
    xt = -L / 2 + L * 0.06
    tail_y = (gx - xt) * math.tan(math.radians(pitch))
    trw = 0.15 if not big else 0.22
    if pitch > 0:
        with m.grp("g", xt, trw, 0) if retract else _null():
            rod(m, (xt, ty - fh * 0.45, 0.0), (xt, tail_y + trw, 0.0), 0.05, "gun_steel")
            m.cyl("z", xt, tail_y + trw, trw, -0.06, 0.06, "tyre", sides=8)
    seat = [round(cx - 0.6, 3), round(yc - 0.1, 3), 0.0]
    meta = {"label": s["label"], "culture": culture, "kind": name.split("_")[0], "seat": seat,
            "crew": [seat] + ([[round(cx - 1.6, 3), round(yc - 0.1, 3), 0.0]] if can in ("long", "open", "glass") or big else []),
            "pitch": pitch, "gear_x": round(gx, 3), "engine": "radial" if s["engine"] == "radial" else "inline",
            "engines": {"nose": 1, "twin": 2, "three": 3, "four": 4}[s["engines"]], "aircraft": True,
            "span": span}
    if s.get("siren"):
        meta["siren"] = True
    return m, meta


# models rebuilt by hand from reference photographs (tools/ww2_tanks.py, tools/ww2_planes.py)
HAND_BUILT = {"tank_anglo_american", "fighter_anglo_american"}
# every combat vehicle is now built from reference photographs and drawings: tools/ww2_tanks.py (Sherman),
# tools/ww2_planes.py (P-51D), tools/ww2_air.py (the other aircraft), tools/ww2_armour.py (the other ground vehicles)
COMBAT_KINDS = {"tank", "apc", "jeep", "cas", "fighter", "bomber", "recon"}


class _null:
    def __enter__(self):
        return self

    def __exit__(self, *a):
        pass


def all_models():
    out = {}
    for c in CULTURES:
        for fn in (tank, apc, jeep):
            m, meta = fn(c)
            out[m.name] = (m, meta)
    for name in PLANES:
        m, meta = plane(name)
        out[m.name] = (m, meta)
    return out


if __name__ == "__main__":
    total = 0
    models = all_models()
    for name, (m, meta) in models.items():
        if name in HAND_BUILT or name.split("_")[0] in COMBAT_KINDS:   # all rebuilt by ww2_*.py from references
            continue
        total += m.save(meta)
    print(f"{len(models)} combat models, {total} quads")

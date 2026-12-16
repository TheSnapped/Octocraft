"""The tanks and guns of 1914-1918 in Blender, at real size (x forward, y up, z sideways, metres). tools/blender_ww1.py paints and
renders them. Shapes from period photographs and published dimensions (octocraft_refs/ww1_vehicles, reference only)."""
import math

from mathutils import Vector

from blender_model import part, box, cyl, revolve, hull, loft, sweep, arc, fin

TAU = math.pi * 2


def rod(a, b, r, seg=8):
    a, b = Vector(a), Vector(b)
    d = b - a
    if d.length > 1e-4: cyl((a + b) / 2, r, d.length, tuple(d.normalized()), seg=seg)


def slab(poly, z0, z1, bevel=0.015):
    """a plate cut to an (x, y) outline, from z0 to z1"""
    return loft([[(x, y, z0) for x, y in poly], [(x, y, z1) for x, y in poly]], bevel)


def rivets(a, b, n, axis="z", r=0.016):
    a, b = Vector(a), Vector(b)
    for k in range(n):
        cyl(a + (b - a) * (k / max(1, n - 1)), r, 0.02, axis, seg=6)


def along(loop, step):
    """points at equal steps round a closed (x, y) loop, with the direction there"""
    n = len(loop)
    seg = [(loop[i], loop[(i + 1) % n]) for i in range(n)]
    seg = [s for s in seg if math.dist(*s) > 1e-6]
    tot = sum(math.dist(a, b) for a, b in seg)
    cnt = int(round(tot / step)); step = tot / cnt
    out, d, k = [], 0.0, 0
    for i in range(cnt):
        t = i * step
        while k < len(seg) - 1 and t > d + math.dist(*seg[k]):
            d += math.dist(*seg[k]); k += 1
        a, b = seg[k]; f = (t - d) / math.dist(a, b)
        out.append((a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, math.atan2(b[1] - a[1], b[0] - a[0])))
    return out


def smooth_loop(pts, r=0.35, n=6):
    """round the corners of an outline"""
    out, m = [], len(pts)
    for i in range(m):
        p, a, b = Vector(pts[i]), Vector(pts[i - 1]), Vector(pts[(i + 1) % m])
        ra, rb = min(r, (a - p).length * 0.45), min(r, (b - p).length * 0.45)
        s, e = p + (a - p).normalized() * ra, p + (b - p).normalized() * rb
        for k in range(n + 1):
            t = k / n
            q = s * (1 - t) ** 2 + p * 2 * t * (1 - t) + e * t * t
            out.append((q.x, q.y))
    return out


def track(loop, z, w, step=0.2, t=0.045):
    with fin("track"):
        for x, y, a in along(loop, step):
            box((x, y, z), (step * 0.93, t, w), 0.006, rz=a)
            box((x + math.sin(a) * t * 0.9, y - math.cos(a) * t * 0.9, z), (0.035, t, w), 0.0, rz=a)


def gun(p, d, L, r, sleeve=0.0, fin_="gunmetal"):
    d = Vector(d).normalized(); p = Vector(p)
    with fin(fin_):
        cyl(p + d * L / 2, r * 1.25, L, tuple(d), seg=14, r2=r)
        cyl(p + d * (L - 0.03), r * 1.35, 0.09, tuple(d), seg=14)
        if sleeve: cyl(p + d * sleeve / 2, r * 2.1, sleeve, tuple(d), seg=14)


def mgun(p, d, L=0.55):
    gun(p, d, L, 0.018, sleeve=L * 0.72)


# ---------------------------------------------------------------- tanks

def mark_iv():
    """Mark IV (male), 1917: 8.05 x 4.11 x 2.49 m; the track runs right round the rhomboid hull"""
    out = smooth_loop([(-3.95, 1.25), (-3.55, 0.45), (-1.7, 0.06), (1.5, 0.06), (3.2, 0.85), (4.0, 1.78), (3.45, 2.33), (2.4, 2.36), (-2.9, 1.98)], 0.42)
    inner = [(x * 0.975, 0.07 + (y - 0.06) * 0.955) for x, y in out]
    for s in (1, -1):
        slab(inner, s * 0.70, s * 1.30, 0.02)
        slab([(x * 0.93, 0.2 + (y - 0.06) * 0.86) for x, y in out], s * 1.30, s * 1.325, 0.008)
        track(out, s * 1.0, 0.52)
        rivets((-2.9, 1.78, s * 1.33), (3.0, 2.08, s * 1.33), 30)
        rivets((-2.9, 0.62, s * 1.33), (2.7, 0.72, s * 1.33), 22)
        # the sponson: a box out from the side, its front corner cut back for the swinging 6-pounder
        prof = [(-1.75, 1.30), (-1.35, 1.98), (0.25, 1.98), (0.95, 1.62), (1.15, 1.30)]
        loft([[(x, 0.78, s * z) for x, z in prof], [(x, 1.86, s * z) for x, z in prof]], 0.02)
        loft([[(x * 0.97, 1.86, s * z) for x, z in prof], [(x * 0.9 - 0.05, 1.98, s * (1.3 + (z - 1.3) * 0.75)) for x, z in prof]], 0.015)
        cyl((0.52, 1.32, s * 1.72), 0.33, 0.86, "y", seg=20)                               # the gun's turning shield
        gun((0.72, 1.36, s * 1.78), (1, 0.0, s * 0.10), 1.35, 0.05, sleeve=0.45)
        box((-0.85, 1.36, s * 1.99), (0.6, 0.85, 0.02), 0.008)
        for y in (1.75, 0.97): rivets((-1.12, y, s * 2.0), (-0.58, y, s * 2.0), 5)
        cyl((-1.5, 1.4, s * 1.82), 0.1, 0.12, (-0.8, 0, s * 0.6), seg=12); mgun((-1.5, 1.4, s * 1.82), (-0.85, 0, s * 0.5), 0.5)
        with fin("gunmetal"): rod((-3.0, 2.26, s * 0.9), (2.5, 2.62, s * 0.9), 0.022)        # the rails for the unditching beam
        for x in (-3.0, -1.6, -0.2, 1.2, 2.5): rod((x, 2.0 + (x + 2.9) * 0.07, s * 0.9), (x, 2.26 + (x + 3) * 0.0655, s * 0.9), 0.018)
    hull([(-3.3, [(0.75, 0.72), (1.9, 0.72)]), (-2.6, [(0.45, 0.72), (2.0, 0.72)]), (1.75, [(0.45, 0.72), (2.14, 0.72)]), (2.75, [(0.95, 0.72), (1.95, 0.72)])], 0.02)
    hull([(1.2, [(2.05, 0.62), (2.46, 0.6)]), (2.3, [(2.05, 0.62), (2.46, 0.6)]), (2.62, [(1.9, 0.6), (2.3, 0.58)])], 0.02)                # the commander's cab
    with fin("dark"):
        for z in (0.3, -0.3): box((2.5, 2.24, z), (0.14, 0.12, 0.3), 0.005, rz=-0.5)
    mgun((2.6, 2.12, 0), (1, 0, 0), 0.45)
    hull([(-1.0, [(2.05, 0.3), (2.3, 0.26)]), (-0.4, [(2.05, 0.3), (2.3, 0.26)])], 0.02)
    with fin("rust"): rod((0.2, 2.33, 0.25), (-2.6, 2.2, 0.25), 0.055, 12)
    with fin("wood"): box((-1.9, 2.5, 0), (0.3, 0.24, 2.2), 0.03)                           # the beam itself


def whippet():
    """Medium Mark A Whippet, 1918: 6.1 x 2.62 x 2.74 m; long low tracks, the engine in front, the fighting cab behind"""
    out = smooth_loop([(-3.0, 0.95), (-2.6, 0.2), (-1.2, 0.04), (1.6, 0.04), (2.7, 0.35), (3.05, 0.98), (2.6, 1.32), (-2.4, 1.36)], 0.4)
    for s in (1, -1):
        slab([(x * 0.97, 0.06 + (y - 0.04) * 0.95) for x, y in out], s * 0.72, s * 1.28, 0.02)
        slab([(x * 0.9, 0.16 + (y - 0.04) * 0.8) for x, y in out], s * 1.28, s * 1.30, 0.008)
        track(out, s * 1.0, 0.52)
        with fin("dark"):
            for x in (-1.9, -0.95, 0.0, 0.95, 1.9): slab([(x - 0.28, 1.0), (x + 0.28, 1.0), (x + 0.12, 0.5), (x - 0.12, 0.5)], s * 1.295, s * 1.31, 0.004)     # the mud chutes
        rivets((-2.4, 1.12, s * 1.31), (2.5, 1.10, s * 1.31), 24)
        for x0 in (0.2, 1.3): box((x0 + 0.4, 1.46, s * 0.98), (0.9, 0.2, 0.46), 0.02)      # stowage boxes
    hull([(-2.6, [(0.5, 0.74), (1.45, 0.74)]), (2.5, [(0.5, 0.74), (1.4, 0.74)]), (2.85, [(0.7, 0.7), (1.3, 0.7)])], 0.02)
    hull([(-0.55, [(1.35, 0.62), (1.92, 0.6)]), (2.35, [(1.35, 0.6), (1.78, 0.56)]), (2.7, [(1.3, 0.55), (1.62, 0.48)])], 0.02)                     # bonnet
    with fin("dark"):
        for k in range(9):
            for s in (1, -1): box((0.2 + k * 0.2, 1.68, s * 0.605), (0.1, 0.2, 0.02), 0.003)
        cyl((2.68, 1.48, 0), 0.16, 0.06, "x", seg=18)
    cab = [(-2.35, 0.55), (-2.05, 0.86), (-0.85, 0.86), (-0.45, 0.5)]
    ring = [(x, z) for x, z in cab] + [(x, -z) for x, z in reversed(cab)]
    loft([[(x, 1.36, z) for x, z in ring], [(x, 2.5, z) for x, z in ring], [(-1.4 + (x + 1.4) * 0.8, 2.72, z * 0.8) for x, z in ring]], 0.025)
    for p, d in (((-0.48, 2.12, 0.18), (1, 0, 0.08)), ((-1.45, 2.12, 0.86), (0.1, 0, 1)), ((-1.45, 2.12, -0.86), (0.1, 0, -1)), ((-2.3, 2.05, 0), (-1, 0, 0))):
        n = Vector(d).normalized(); cyl(p, 0.15, 0.14, tuple(n), seg=16); mgun(Vector(p) + n * 0.05, n, 0.5)
    with fin("dark"): box((-0.44, 2.16, -0.24), (0.04, 0.07, 0.26), 0.003)
    for s in (1, -1):
        for y in (1.5, 2.42): rivets((-2.0, y, s * 0.865), (-0.9, y, s * 0.865), 7)
    with fin("rust"): rod((0.6, 1.5, 0.72), (-0.6, 1.5, 0.72), 0.06, 12)


def renault_ft():
    """Renault FT, 1918: 5.0 (with tail) x 1.74 x 2.14 m; the first with a turning turret, a big front idler of wood and iron"""
    fr, bk = (1.28, 0.82, 0.60), (-1.62, 0.56, 0.37)
    loop = [(x, y) for x, y, _ in arc(fr[0], fr[1], fr[2] + 0.04, 100, -55, 12)] + [(1.1, 0.06), (-1.15, 0.06)] + [(x, y) for x, y, _ in arc(bk[0], bk[1], bk[2] + 0.04, 265, 105, 12)]
    loop = loop[::-1]
    for s in (1, -1):
        z = s * 0.70
        track(loop, z, 0.32, 0.17)
        with fin("wood"): revolve([(0.1, -0.05), (0.5, -0.05), (0.5, 0.05), (0.1, 0.05)], (fr[0], fr[1], z), seg=28)
        with fin("gunmetal"):
            revolve([(0.5, -0.08), (0.59, -0.08), (0.59, 0.08), (0.5, 0.08)], (fr[0], fr[1], z), seg=30); cyl((fr[0], fr[1], z + s * 0.05), 0.12, 0.12, "z", seg=14)
            for k in range(14):
                t = TAU * k / 14; box((bk[0] + 0.33 * math.cos(t), bk[1] + 0.33 * math.sin(t), z), (0.08, 0.05, 0.16), 0.004, rz=t)
        cyl((bk[0], bk[1], z), 0.3, 0.1, "z", seg=24)
        for k in range(9): cyl((-1.12 + k * 0.265, 0.185, z), 0.115, 0.22, "z", seg=14)
        for k in range(6): cyl((-1.1 + k * 0.36, 1.06 + k * 0.05, z), 0.06, 0.22, "z", seg=10)
        slab([(-1.3, 0.28), (1.0, 0.28), (0.75, 0.56), (0.2, 0.66), (-1.1, 0.6)], z - 0.06 + s * 0.14, z + 0.06 + s * 0.14, 0.015)     # bogie frame
        with fin("gunmetal"): rod((-1.2, 0.98, z), (0.75, 1.24, z), 0.035)
        box((-0.95, 1.2, s * 0.60), (1.0, 0.24, 0.26), 0.02)
    low = [(0.36, 0.42), (0.5, 0.46)]
    hull([(-1.95, [(0.75, 0.34), (0.85, 0.36), (1.15, 0.34)]), (-1.5, [(0.5, 0.42), (0.6, 0.44), (1.34, 0.42)]), (-0.55, low + [(1.42, 0.46)]), (0.75, low + [(1.42, 0.46)]),
          (1.28, [(0.45, 0.42), (0.6, 0.44), (1.0, 0.42)]), (1.75, [(0.62, 0.36), (0.68, 0.38), (0.82, 0.36)])], 0.02)
    with fin("dark"):
        box((0.80, 1.40, 0), (0.03, 0.06, 0.5), 0.003, rz=0.7)
        for k in range(6): box((-1.85 + k * 0.1, 1.21 + k * 0.042, 0), (0.04, 0.03, 0.6), 0.003, rz=0.4)
    for z in (0.2, -0.2): box((1.04, 1.22, z * 1.02), (0.5, 0.03, 0.38), 0.01, rz=-0.67)            # driver's doors
    with fin("rust"): rod((-1.55, 1.36, -0.55), (-0.4, 1.4, -0.55), 0.07, 12)
    for s in (1, -1):                                                                                # the tail
        rod((-1.8, 0.95, s * 0.28), (-2.72, 0.95, s * 0.28), 0.03); rod((-1.75, 0.65, s * 0.28), (-2.72, 0.95, s * 0.28), 0.03)
    sweep([(x, y, 0) for x, y, _ in arc(-2.1, 1.0, 0.66, 178, 262, 8)], [(0, -0.3), (0.035, -0.3), (0.035, 0.3), (0, 0.3)], bevel=0.005)
    part("turret")
    cyl((0.1, 1.44, 0), 0.48, 0.05, "y", seg=24)
    oct_ = [(0.1 + 0.52 * math.cos(TAU * (k + 0.5) / 8), 0.52 * math.sin(TAU * (k + 0.5) / 8)) for k in range(8)]
    loft([[(x, 1.46, z) for x, z in oct_], [(0.1 + (x - 0.1) * 0.93, 1.92, z * 0.93) for x, z in oct_], [(0.1 + (x - 0.1) * 0.7, 1.99, z * 0.7) for x, z in oct_]], 0.015)
    cyl((0.06, 2.02, 0), 0.2, 0.1, "y", seg=18); revolve([(0.01, 0.0), (0.24, 0.0), (0.18, 0.06), (0.01, 0.09)], (0.06, 2.06, 0), "y", seg=18)
    cyl((0.58, 1.7, 0), 0.17, 0.14, "x", seg=18); gun((0.6, 1.7, 0), (1, 0, 0), 0.62, 0.026, sleeve=0.3)
    part("hull")


def schneider():
    """Schneider CA1, 1917: 6.32 x 2.05 x 2.30 m; an armoured box on a tractor, a boat's nose, the short 75 at the right front"""
    loop = smooth_loop([(-2.05, 0.75), (-1.9, 0.2), (-1.2, 0.05), (1.5, 0.05), (2.2, 0.35), (2.25, 0.8), (1.9, 0.98), (-1.8, 0.98)], 0.35)
    for s in (1, -1):
        track(loop, s * 0.78, 0.36, 0.2)
        with fin("gunmetal"):
            for k in range(7): cyl((-1.35 + k * 0.45, 0.24, s * 0.78), 0.15, 0.24, "z", seg=14)
            cyl((1.85, 0.55, s * 0.78), 0.36, 0.2, "z", seg=20); cyl((-1.75, 0.55, s * 0.78), 0.34, 0.2, "z", seg=20)
        slab([(-1.5, 0.3), (1.6, 0.3), (1.4, 0.6), (-1.4, 0.6)], s * 0.9, s * 0.98, 0.01)
        cyl((0.25, 1.5, s * 1.0), 0.28, 0.1, "z", seg=20); revolve([(0.01, 0.2), (0.16, 0.14), (0.25, 0.0), (0.01, 0.0)], (0.25, 1.5, s * 1.04), (0, 0, s), seg=18); mgun((0.25, 1.5, s * 1.15), (0.25, 0, s), 0.5)
        rivets((-2.5, 1.04, s * 1.0), (1.5, 1.04, s * 1.0), 26); rivets((-2.5, 1.9, s * 1.0), (1.5, 1.9, s * 1.0), 24)
        for x in (-1.7, -0.6, 1.1): rivets((x, 1.05, s * 1.0), (x, 1.85, s * 1.0), 6)
        with fin("dark"):
            for x in (-1.2, 0.9): box((x, 1.7, s * 1.0), (0.28, 0.05, 0.02), 0.002)
    hull([(-2.75, [(0.9, 0.95), (1.75, 0.95), (1.85, 0.9)]), (-2.55, [(0.7, 1.0), (1.96, 1.0), (2.02, 0.94)]), (1.55, [(0.7, 1.0), (1.96, 1.0), (2.02, 0.94)]),
          (2.35, [(0.72, 0.72), (1.42, 0.70), (1.5, 0.62)]), (3.05, [(0.95, 0.10), (1.22, 0.08), (1.25, 0.05)])], 0.02)
    hull([(-1.5, [(2.0, 0.5), (2.2, 0.42)]), (0.9, [(2.0, 0.5), (2.2, 0.42)])], 0.02)                                                  # the raised roof
    with fin("gunmetal"): rod((2.7, 1.1, 0), (3.6, 1.75, 0), 0.06, 10); box((3.15, 1.34, 0), (1.0, 0.2, 0.03), 0.005, rz=0.62)          # the wire-cutting rail
    cyl((1.6, 1.36, 0.82), 0.3, 0.62, "y", seg=20); gun((1.75, 1.36, 0.84), (1, 0, 0.12), 0.75, 0.07, sleeve=0.4)
    for z in (0.5, -0.5): rod((-2.7, 0.9, z), (-3.2, 0.5, z), 0.05); box((-3.2, 0.5, z), (0.3, 0.06, 0.2), 0.01)
    box((-2.77, 1.35, 0), (0.03, 0.85, 1.0), 0.01)


def a7v():
    """A7V, 1918: 7.34 x 3.1 x 3.3 m; thirty tons of plate over two hidden tracks, the 57 mm in the nose, six Maxims, eighteen men"""
    loop = smooth_loop([(-2.75, 0.6), (-2.4, 0.06), (2.4, 0.06), (2.75, 0.6), (2.4, 0.95), (-2.4, 0.95)], 0.3)
    end = [(0.95, 0.75), (1.1, 0.78), (1.95, 0.78), (2.3, 0.6)]
    mid = [(0.62, 1.42), (1.05, 1.53), (2.0, 1.53), (2.55, 1.25)]
    for s in (1, -1):
        track(loop, s * 0.92, 0.5, 0.22)
        with fin("gunmetal"):
            for k in range(13): cyl((-2.2 + k * 0.365, 0.24, s * 0.92), 0.14, 0.3, "z", seg=12)
    hull([(-3.67, end), (-2.6, mid), (2.6, mid), (3.67, end)], 0.02)
    hull([(-1.05, [(2.5, 0.95), (2.72, 0.9)]), (1.05, [(2.5, 0.95), (2.72, 0.9)])], 0.02)
    hull([(-0.75, [(2.7, 0.72), (3.22, 0.66), (3.3, 0.6)]), (0.75, [(2.7, 0.72), (3.22, 0.66), (3.3, 0.6)])], 0.02)                     # the drivers' cupola
    for s in (1, -1):
        for x in (-2.0, 1.95):
            with fin("dark"): box((x, 1.72, s * 1.535), (0.42, 0.34, 0.02), 0.004)
            cyl((x, 1.72, s * 1.53), 0.13, 0.14, "z", seg=14); mgun((x, 1.72, s * 1.56), (0, 0, s), 0.5)
        for x in (-2.6, -1.45, -0.55, 0.7, 1.3, 2.6): rivets((x, 1.1, s * 1.54), (x, 1.95, s * 1.54), 8)
        for y in (1.1, 1.96): rivets((-2.5, y, s * 1.54), (2.5, y, s * 1.54), 34)
        with fin("dark"):
            for x in (-0.45, 0.45): box((x, 2.98, s * 0.695), (0.3, 0.1, 0.02), 0.003)
        box((-1.0, 1.5, s * 1.54), (0.62, 0.8, 0.02), 0.006)
    with fin("dark"):
        for z in (0.36, -0.36): box((0.74, 2.98, z), (0.03, 0.1, 0.36), 0.003)
    cyl((3.6, 1.62, 0), 0.3, 0.24, "x", seg=22); gun((3.62, 1.62, 0), (1, 0, 0), 0.95, 0.045, sleeve=0.4)
    for z in (0.55, -0.55): cyl((-3.66, 1.65, z), 0.13, 0.12, "x", seg=14); mgun((-3.7, 1.65, z), (-1, 0, 0), 0.5)
    for e in (1, -1):
        with fin("gunmetal"):
            for z in (0.5, -0.5): box((e * 3.7, 1.15, z), (0.1, 0.14, 0.1), 0.01)


# ---------------------------------------------------------------- guns

def spoke_wheel(c, r, w=0.09, n=12):
    x, y, z = c
    with fin("gunmetal"): revolve([(r - 0.035, -w / 2), (r, -w / 2), (r, w / 2), (r - 0.035, w / 2)], c, seg=36)
    with fin("paint"):
        revolve([(r - 0.12, -w * 0.42), (r - 0.035, -w * 0.42), (r - 0.035, w * 0.42), (r - 0.12, w * 0.42)], c, seg=36)
        for k in range(n):
            t = TAU * k / n; box((x + r * 0.52 * math.cos(t), y + r * 0.52 * math.sin(t), z), (r * 0.78, 0.05, 0.05), 0.008, rz=t)
        cyl(c, r * 0.155, w * 2.2, "z", seg=16)
    with fin("brass"): cyl((x, y, z + (w * 1.2 if z > 0 else -w * 1.2)), r * 0.08, 0.04, "z", seg=12)


def field_gun(cal, L, wr, shield=(1.45, 1.25), elev=8, sleeve=(0.1, 1.2), above=True, trail=2.6, box_trail=False, gap=0.72, steel="paint"):
    for s in (1, -1): spoke_wheel((0, wr, s * gap), wr)
    cyl((0, wr, 0), 0.045, gap * 2, "z", seg=12)
    e = math.radians(elev); d = Vector((math.cos(e), math.sin(e), 0)); up = Vector((-d.y, d.x, 0))
    o = Vector((0.05, wr + 0.28, 0))
    with fin(steel):
        cyl(o - d * 0.35, cal * 1.35, 0.5, tuple(d), seg=18); box(o - d * 0.62, (0.3, cal * 3.1, cal * 3.1), 0.02, rz=e)
        cyl(o + d * (L / 2 - 0.2), cal * 1.2, L, tuple(d), seg=20, r2=cal * 0.82); cyl(o + d * (L - 0.24), cal, 0.07, tuple(d), seg=20)
    cyl(o + up * ((cal * 2.4) if above else -(cal * 2.4)) + d * sleeve[1] / 2, sleeve[0], sleeve[1], tuple(d), seg=16)
    for z in (0.16, -0.16): box((0, wr + 0.14, z), (0.3, 0.42, 0.04), 0.012)
    tail = Vector((-trail, 0.12, 0))
    if box_trail:
        for z in (0.2, -0.2):
            loft([[(0.1, wr + 0.1, z - 0.03), (0.1, wr + 0.1, z + 0.03), (0.1, wr - 0.1, z + 0.03), (0.1, wr - 0.1, z - 0.03)],
                  [(-trail, 0.2, z - 0.03), (-trail, 0.2, z + 0.03), (-trail, 0.05, z + 0.03), (-trail, 0.05, z - 0.03)]], 0.01)
        box((-trail + 0.1, 0.12, 0), (0.25, 0.14, 0.42), 0.02)
    else: rod((0, wr, 0), tail, 0.085, 14)
    with fin("gunmetal"): box(tail + Vector((-0.1, 0.02, 0)), (0.06, 0.28, 0.45), 0.01, rz=0.3); rod(tail + Vector((0.1, 0.05, 0)), tail + Vector((-0.55, 0.35, 0)), 0.03)
    if shield:
        w, h = shield
        for s in (1, -1):
            box((0.22, wr + h * 0.22, s * (w / 4 + 0.05)), (0.012, h * 0.82, w / 2 - 0.1), 0.004, rz=0.12)
            rivets((0.19, wr + h * 0.55, s * 0.15), (0.19, wr + h * 0.55, s * (w / 2 - 0.06)), 6, "x", 0.01)
        box((0.12, wr + h * 0.68, 0), (0.012, h * 0.22, w * 0.95), 0.004, rz=0.5)
    for s in (1, -1): box((-0.65, wr - 0.02, s * 0.42), (0.26, 0.04, 0.24), 0.02); rod((-0.3, wr - 0.1, s * 0.15), (-0.65, wr - 0.04, s * 0.42), 0.018)


def pdr18():
    """QF 18-pounder Mk II, the British field gun: the recoil cylinder in rope above the barrel"""
    field_gun(0.0838, 2.46, 0.71, elev=8, sleeve=(0.09, 1.35), steel="gunmetal")


def french75():
    """Canon de 75 modele 1897: the long recoil below the barrel"""
    field_gun(0.075, 2.6, 0.67, (1.35, 1.1), elev=6, sleeve=(0.085, 1.75), above=False)


def fk16():
    """7.7 cm FK 16: the German field gun with the long barrel, made to reach further"""
    field_gun(0.077, 2.7, 0.68, (1.4, 1.15), elev=12, sleeve=(0.085, 1.5), above=False, box_trail=True)


def sfh13():
    """15 cm sFH 13: the heavy howitzer that broke trenches"""
    field_gun(0.15, 2.3, 0.76, (1.55, 1.3), elev=32, sleeve=(0.13, 1.45), above=True, trail=2.9, box_trail=True, gap=0.8)


def how92():
    """BL 9.2-inch siege howitzer: bolted to a steel bed with a box of earth in front to hold it down"""
    box((0, 0.12, 0), (4.0, 0.24, 1.9), 0.03)
    for s in (1, -1): slab([(-1.2, 0.24), (1.0, 0.24), (0.55, 1.5), (-0.25, 1.5)], s * 0.5, s * 0.6, 0.02); rivets((-0.9, 0.35, s * 0.61), (0.8, 0.35, s * 0.61), 10)
    with fin("wood"): box((2.4, 0.55, 0), (1.3, 1.0, 2.3), 0.03)
    with fin("earth"): box((2.4, 1.06, 0), (1.18, 0.12, 2.18), 0.05)
    e = math.radians(42); d = Vector((math.cos(e), math.sin(e), 0)); up = Vector((-d.y, d.x, 0)); o = Vector((0.1, 1.5, 0))
    with fin("gunmetal"):
        cyl(o + d * 0.75, 0.33, 3.4, tuple(d), seg=26, r2=0.21); cyl(o + d * 2.42, 0.235, 0.12, tuple(d), seg=26); cyl(o - d * 1.02, 0.3, 0.16, tuple(d), seg=26)
    cyl(o + d * 0.35, 0.44, 1.5, tuple(d), seg=26); cyl(o + up * 0.5 + d * 0.3, 0.13, 1.5, tuple(d), seg=16); cyl(o, 0.16, 1.3, "z", seg=18)
    with fin("gunmetal"): rod((-1.6, 0.24, 0.6), (-1.6, 1.4, 0.6), 0.04); rod((-1.6, 1.4, 0.6), (-0.9, 1.65, 0.3), 0.03)
    with fin("brass"): revolve([(0.2, -0.015), (0.24, -0.015), (0.24, 0.015), (0.2, 0.015)], (-0.2, 1.1, 0.68), "z", seg=22)


def gpf155():
    """155 mm GPF, 1917: the long French gun on its split trail, two big wheels, the barrel six metres out"""
    field_gun(0.155, 5.2, 0.8, None, elev=18, sleeve=(0.15, 2.4), above=False, trail=3.2, box_trail=True, gap=0.95, steel="gunmetal")
    for s in (1, -1): rod((0.1, 0.75, s * 0.3), (-3.6, 0.14, s * 1.3), 0.12, 12); box((-3.7, 0.2, s * 1.33), (0.3, 0.3, 0.5), 0.02)


def sk15():
    """15 cm Schnelladekanone on its wheeled carriage, 1916: a ship's gun brought ashore"""
    field_gun(0.15, 5.8, 0.9, None, elev=16, sleeve=(0.14, 2.2), above=True, trail=3.6, box_trail=True, gap=1.0, steel="gunmetal")
    box((-1.0, 0.95, 0), (1.6, 0.1, 1.3), 0.02)


def sky_gun(cal, L, above=True):
    """a field gun on a pedestal and four spread legs, the barrel high"""
    for k in range(4):
        t = TAU * (k + 0.5) / 4; rod((0, 0.3, 0), (1.5 * math.cos(t), 0.1, 1.5 * math.sin(t)), 0.08, 10); box((1.5 * math.cos(t), 0.05, 1.5 * math.sin(t)), (0.36, 0.1, 0.36), 0.02)
    revolve([(0.0, 0.0), (0.5, 0.0), (0.42, 0.18), (0.24, 0.35), (0.2, 1.0), (0.3, 1.1), (0.0, 1.1)], (0, 0.12, 0), "y", seg=24)
    e = math.radians(58); d = Vector((math.cos(e), math.sin(e), 0)); up = Vector((-d.y, d.x, 0)); o = Vector((0, 1.65, 0))
    for s in (1, -1): slab([(-0.28, 1.15), (0.28, 1.15), (0.16, 1.85), (-0.16, 1.85)], s * 0.2, s * 0.26, 0.01)
    with fin("gunmetal"):
        cyl(o - d * 0.35, cal * 1.4, 0.55, tuple(d), seg=18); box(o - d * 0.62, (0.3, cal * 3.2, cal * 3.2), 0.02, rz=e)
        cyl(o + d * (L / 2 - 0.2), cal * 1.2, L, tuple(d), seg=20, r2=cal * 0.82); cyl(o + d * (L - 0.24), cal, 0.07, tuple(d), seg=20)
    cyl(o + up * ((cal * 2.5) if above else -(cal * 2.5)) + d * 0.5, 0.085, 1.3, tuple(d), seg=16)
    with fin("brass"): revolve([(0.16, -0.012), (0.19, -0.012), (0.19, 0.012), (0.16, 0.012)], (-0.15, 1.45, 0.36), "z", seg=20); rod((-0.1, 1.95, -0.3), (0.35, 2.15, -0.3), 0.025)
    box((-0.75, 0.75, 0.45), (0.3, 0.04, 0.3), 0.01); rod((-0.2, 0.6, 0.1), (-0.75, 0.73, 0.45), 0.03)


def pdr13():
    """QF 13-pounder 9 cwt, the British anti-aircraft gun, 1915"""
    sky_gun(0.0762, 2.6)


def flak77():
    """7.7 cm L/35, the German balloon and aeroplane gun, 1915"""
    sky_gun(0.077, 2.75, False)


def bertha():
    """42 cm M-Geraet, "Big Bertha": the giant that broke the forts of Liege"""
    for s in (1, -1):
        z = s * 1.35
        with fin("gunmetal"): revolve([(0.82, -0.17), (0.9, -0.17), (0.9, 0.17), (0.82, 0.17)], (0.2, 1.0, z), seg=40)
        revolve([(0.12, -0.05), (0.84, -0.05), (0.84, 0.05), (0.12, 0.05)], (0.2, 1.0, z), seg=40); cyl((0.2, 1.0, z), 0.2, 0.42, "z", seg=20)
        for k in range(10):
            t = TAU * (k + 0.5) / 10; box((0.2 + 0.5 * math.cos(t), 1.0 + 0.5 * math.sin(t), z), (0.62, 0.1, 0.16), 0.01, rz=t)
            with fin("gunmetal"): box((0.2 + 0.96 * math.cos(t), 1.0 + 0.96 * math.sin(t), z), (0.06, 0.5, 0.5), 0.01, rz=t)          # the feet round the wheels
    cyl((0.2, 1.0, 0), 0.13, 2.7, "z", seg=16)
    for s in (1, -1):
        slab([(0.7, 0.7), (0.6, 2.0), (-0.1, 2.1), (-0.8, 1.45), (-3.6, 0.45), (-4.0, 0.05), (-3.2, 0.05), (-0.4, 0.6)], s * 0.55, s * 0.63, 0.02)
        rivets((-3.2, 0.42, s * 0.64), (-0.8, 1.28, s * 0.64), 16)
    box((-3.5, 0.2, 0), (1.1, 0.3, 1.3), 0.03)
    e = math.radians(50); d = Vector((math.cos(e), math.sin(e), 0)); up = Vector((-d.y, d.x, 0)); o = Vector((0.2, 2.1, 0))
    with fin("gunmetal"):
        cyl(o + d * 0.9, 0.46, 4.6, tuple(d), seg=30, r2=0.34); cyl(o + d * 3.17, 0.37, 0.16, tuple(d), seg=30); box(o - d * 1.5, (0.8, 1.05, 1.0), 0.05, rz=e)
    cyl(o + d * 0.35, 0.55, 2.0, tuple(d), seg=30); cyl(o + up * 0.68 + d * 0.5, 0.17, 2.4, tuple(d), seg=16); cyl(o - up * 0.66 + d * 0.5, 0.15, 2.2, tuple(d), seg=16)
    for z0, z1, y0 in ((-1.25, -0.6, 1.5), (0.6, 1.25, 1.5), (-0.6, 0.6, 3.55)):                                # the tall curved shield, open where the barrel swings
        sh = [(x, y) for x, y, _ in arc(-0.55, 2.0, 2.0, -8, 78, 14) if y >= y0]
        slab(sh + [(x - 0.035, y - 0.02) for x, y in reversed(sh)], z0, z1, 0.0)
    with fin("gunmetal"): rod((-1.8, 0.1, 0.85), (-1.8, 2.3, 0.85), 0.05); rod((-1.8, 2.3, 0.85), (-1.0, 2.6, 0.3), 0.04)


def water_mg(y, L=0.72, r=0.055, ribs=False):
    """a water-cooled Maxim: the fat jacket, the receiver, the two grips"""
    cyl((L / 2 + 0.05, y, 0), r, L, "x", seg=20)
    if ribs:
        for k in range(16): revolve([(r - 0.004, -0.008), (r + 0.007, 0), (r - 0.004, 0.008)], (0.1 + k * (L - 0.1) / 16, y, 0), "x", seg=20)
    with fin("gunmetal"): cyl((L + 0.1, y, 0), r * 0.55, 0.14, "x", seg=14); box((-0.2, y, 0), (0.5, 0.17, 0.11), 0.01)
    with fin("brass"): box((-0.12, y + 0.02, 0), (0.12, 0.07, 0.17), 0.006)
    with fin("wood"):
        for z in (0.05, -0.05): cyl((-0.5, y, z), 0.016, 0.13, "y", seg=10)


def belt_box(y, side=-1):
    with fin("wood"): box((-0.08, 0.11, side * 0.42), (0.36, 0.22, 0.13), 0.01)
    with fin("canvas"):
        a, b = Vector((-0.1, y, side * 0.08)), Vector((-0.1, 0.2, side * 0.42))
        for k in range(12):
            f = k / 11; p = a.lerp(b, f) + Vector((0, -0.05 * math.sin(f * math.pi), 0)); box(p, (0.07, 0.03, 0.03), 0.0)


def vickers():
    """Vickers .303 on its tripod, the steam hose to the water can"""
    water_mg(0.62, ribs=True); belt_box(0.62)
    for b in ((0.65, 0.02, 0.36), (0.65, 0.02, -0.36), (-0.85, 0.02, 0)): rod((0.0, 0.5, 0), b, 0.028, 10)
    cyl((0.0, 0.5, 0), 0.07, 0.16, "y", seg=14)
    with fin("rubber"): rod((0.7, 0.57, 0.04), (0.95, 0.3, 0.3), 0.012)
    box((1.0, 0.16, 0.36), (0.3, 0.3, 0.13), 0.02)


def mg08():
    """MG 08 on the sledge its crew dragged it by"""
    water_mg(0.60, 0.74, 0.056); belt_box(0.60, 1)
    for s in (1, -1): rod((0.75, 0.05, s * 0.27), (-0.85, 0.05, s * 0.27), 0.025, 10); rod((0.75, 0.05, s * 0.27), (0.1, 0.48, s * 0.08), 0.025, 10); rod((-0.45, 0.05, s * 0.27), (0.1, 0.48, s * 0.08), 0.022, 10)
    for x in (0.75, -0.85): rod((x, 0.05, -0.27), (x, 0.05, 0.27), 0.022)
    cyl((0.05, 0.5, 0), 0.06, 0.16, "y", seg=14)
    with fin("leather"): box((-0.7, 0.1, 0), (0.3, 0.06, 0.56), 0.02)


def hotchkiss():
    """Hotchkiss M1914: cooled by air and five rings, fed by brass strips"""
    with fin("gunmetal"):
        cyl((0.55, 0.68, 0), 0.022, 0.85, "x", seg=14); cyl((0.4, 0.62, 0), 0.02, 0.7, "x", seg=12); box((-0.1, 0.66, 0), (0.46, 0.15, 0.08), 0.01)
        for k in range(5): revolve([(0.02, -0.012), (0.062, -0.012), (0.062, 0.012), (0.02, 0.012)], (0.2 + k * 0.055, 0.68, 0), "x", seg=20)
    with fin("brass"): box((-0.02, 0.7, 0.16), (0.07, 0.01, 0.36), 0.002)
    with fin("wood"): box((-0.3, 0.55, 0), (0.05, 0.14, 0.04), 0.012, rz=0.3)
    cyl((0, 0.5, 0), 0.05, 0.2, "y", seg=14)
    for b in ((0.55, 0.02, 0.34), (0.55, 0.02, -0.34), (-0.8, 0.02, 0)): rod((0.0, 0.46, 0), b, 0.025, 10)
    box((-0.62, 0.36, 0), (0.22, 0.03, 0.24), 0.015); rod((-0.62, 0.35, 0), (-0.55, 0.16, 0), 0.018)


def stokes():
    """3-inch Stokes mortar, 1915: a pipe, a plate and two legs"""
    e = math.radians(62); d = Vector((math.cos(e), math.sin(e), 0)); o = Vector((-0.35, 0.06, 0))
    with fin("gunmetal"): cyl(o + d * 0.65, 0.05, 1.3, tuple(d), seg=20); revolve([(0.048, 0), (0.06, 0), (0.06, 0.05), (0.048, 0.05)], o + d * 1.27, tuple(d), seg=20)
    with fin("dark"): cyl(o + d * 1.302, 0.042, 0.004, tuple(d), seg=20)
    box((-0.4, 0.03, 0), (0.45, 0.05, 0.38), 0.012)
    c = o + d * 0.95
    for s in (1, -1): rod(c + Vector((0.04, -0.06, s * 0.05)), (0.62, 0.02, s * 0.34), 0.02, 10)
    rod((0.42, 0.33, 0.2), (0.42, 0.33, -0.2), 0.014); cyl(c, 0.068, 0.06, tuple(d), seg=18)
    for k in range(4):
        with fin("gunmetal"): cyl((-0.1 + k * 0.16, 0.15, 0.62), 0.037, 0.28, "y", seg=14)
        with fin("brass"): cyl((-0.1 + k * 0.16, 0.32, 0.62), 0.03, 0.07, "y", seg=12, r2=0.012)


def minenwerfer():
    """7.58 cm leichter Minenwerfer: the German trench mortar on its small wheels"""
    e = math.radians(50); d = Vector((math.cos(e), math.sin(e), 0)); o = Vector((-0.05, 0.40, 0))
    with fin("gunmetal"): cyl(o + d * 0.12, 0.065, 0.62, tuple(d), seg=20); cyl(o + d * 0.41, 0.072, 0.05, tuple(d), seg=20)
    with fin("dark"): cyl(o + d * 0.437, 0.05, 0.004, tuple(d), seg=20)
    for z in (0.095, -0.095): cyl(o + Vector((0, 0, z)) + d * 0.05, 0.032, 0.42, tuple(d), seg=12)
    box((0, 0.08, 0), (0.85, 0.08, 0.62), 0.02)
    for s in (1, -1): slab([(-0.25, 0.1), (0.25, 0.1), (0.06, 0.45), (-0.12, 0.45)], s * 0.15, s * 0.18, 0.01); spoke_wheel((-0.05, 0.27, s * 0.42), 0.27, 0.05, 10)
    rod((-0.4, 0.1, 0), (-1.15, 0.3, 0), 0.02)


def fort_cupola():
    """a fort's gun cupola, 1885: a shallow dome of steel plate four metres across on its collar, one 15 cm gun just clear of it"""
    with fin("gunmetal"): revolve([(0.0, 0.0), (1.98, 0.0), (1.98, 0.22), (1.86, 0.3), (0.0, 0.3)], (0, 0, 0), "y", seg=28)
    part("turret")
    with fin("paint"):
        revolve([(0.0, 0.24), (1.8, 0.24), (1.8, 0.62), (1.62, 0.92), (1.25, 1.16), (0.7, 1.31), (0.0, 1.36)], (0, 0, 0), "y", seg=28)
        box((1.62, 0.66, 0), (0.5, 0.44, 0.62), 0.03)
        cyl((-0.35, 1.36, 0), 0.26, 0.16, "y", seg=14)
    gun((1.7, 0.68, 0), (1, 0, 0), 1.5, 0.1, sleeve=0.45)
    part("hull")

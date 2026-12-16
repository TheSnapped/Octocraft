"""Lorries and armoured cars of 1896 to 1918 in Blender, at real size (x forward, y up, z sideways, metres). tools/blender_ww1.py
paints and renders them. Shapes from period photographs and published dimensions (octocraft_refs/ww1_vehicles, reference only)."""
import math

from mathutils import Vector

from blender_model import arc, box, cyl, fin, loft, revolve
from blender_model import part
from ww1_land import TAU, mgun, rivets, rod, slab, spoke_wheel


def tyred(c, r, w, kind="wood", n=12, twin=False):
    """a motor wheel: solid rubber on wooden spokes, or wire spokes, or a cast disc"""
    x, y, z = c
    s = 1 if z > 0 else -1
    for k in ((0, 1) if twin else (0,)):
        zz = z - s * k * (w + 0.03)
        with fin("rubber"): revolve([(r - 0.07, -w / 2), (r, -w * 0.4), (r, w * 0.4), (r - 0.07, w / 2)], (x, y, zz), seg=36)
        with fin("paint"): revolve([(r - 0.13, -w * 0.42), (r - 0.07, -w * 0.42), (r - 0.07, w * 0.42), (r - 0.13, w * 0.42)], (x, y, zz), seg=36)
    if kind == "wire":
        with fin("wire"):
            for k in range(24):
                t = TAU * k / 24; e = 0.05 * (1 if k % 2 else -1)
                rod((x + 0.05 * math.cos(t), y + 0.05 * math.sin(t), z + e), (x + (r - 0.1) * math.cos(t), y + (r - 0.1) * math.sin(t), z), 0.006, 4)
    elif kind == "disc":
        with fin("paint"): revolve([(0.04, -0.03), (r - 0.1, -0.05), (r - 0.1, 0.05), (0.04, 0.03)], (x, y, z + s * 0.02), seg=32)
    else:
        with fin("paint"):
            for k in range(n):
                t = TAU * k / n; box((x + r * 0.46 * math.cos(t), y + r * 0.46 * math.sin(t), z), (r * 0.72, 0.065, 0.055), 0.01, rz=t)
    with fin("gunmetal"): cyl((x, y, z), r * 0.17, w * 1.5, "z", seg=16); cyl((x, y, z + s * w * 0.85), r * 0.1, 0.05, "z", seg=12)


def guard(cx, cy, r, z, w, a0=15, a1=170, tail=()):
    """a mudguard: a bent plate over a wheel, running on to a step"""
    pts = [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * k / 10)), cy + r * math.sin(math.radians(a0 + (a1 - a0) * k / 10))) for k in range(11)] + list(tail)
    for a, b in zip(pts, pts[1:]):
        m = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2); L = math.dist(a, b)
        box((*m, z), (L + 0.012, 0.018, w), 0.0, rz=math.atan2(b[1] - a[1], b[0] - a[0]))


def lamp(c, r=0.11):
    x, y, z = c
    with fin("brass"):
        cyl((x, y, z), r, 0.14, "x", seg=18, r2=r * 0.7); cyl((x + 0.08, y, z), r * 1.1, 0.025, "x", seg=18)
    with fin("glass"): cyl((x + 0.095, y, z), r * 0.92, 0.012, "x", seg=18)


def chassis(x0, x1, y, hw=0.42):
    with fin("gunmetal"):
        for s in (1, -1): box(((x0 + x1) / 2, y, s * hw), (x1 - x0, 0.14, 0.06), 0.008)
        for k in range(5): box((x0 + 0.2 + (x1 - x0 - 0.4) * k / 4, y, 0), (0.07, 0.1, hw * 2), 0.005)


def springs(x, y, z):
    with fin("gunmetal"):
        for k in range(3): box((x, y - k * 0.022, z), (1.05 - k * 0.28, 0.018, 0.07), 0.0)


def wheel_and_post(x, y, z=0.22):
    with fin("gunmetal"): rod((x + 0.45, y - 0.55, z), (x, y, z), 0.02)
    d = Vector((-0.45, 0.55, 0)).normalized()
    with fin("wood"):
        for k in range(16):
            u = Vector((-d.y, d.x, 0)); a, b = TAU * k / 16, TAU * (k + 1) / 16
            p = [Vector((x, y, z)) + (u * math.cos(t) + Vector((0, 0, 1)) * math.sin(t)) * 0.21 for t in (a, b)]
            rod(p[0], p[1], 0.016, 6)


def bench(x, y, hw):
    with fin("leather"): box((x, y, 0), (0.48, 0.13, hw * 2), 0.03); box((x - 0.26, y + 0.26, 0), (0.1, 0.45, hw * 2), 0.03, rz=-0.12)


def body(x0, x1, y, hw, h=0.5, planks=3, slats=False):
    """a wooden load bed with dropside boards"""
    with fin("wood"): box(((x0 + x1) / 2, y, 0), (x1 - x0, 0.07, hw * 2), 0.006)
    bh = h / planks
    for k in range(planks):
        yy = y + 0.04 + bh * (k + 0.5); t = bh * (0.62 if slats else 0.94)
        for s in (1, -1): box(((x0 + x1) / 2, yy, s * hw), (x1 - x0, t, 0.035), 0.004)
        for x in (x0, x1): box((x, yy, 0), (0.035, t, hw * 2), 0.004)
    with fin("gunmetal"):
        n = max(3, int((x1 - x0) / 0.75))
        for k in range(n + 1):
            for s in (1, -1): box((x0 + (x1 - x0) * k / n, y + h / 2, s * (hw + 0.025)), (0.05, h + 0.1, 0.016), 0.0)


def tilt(x0, x1, y, hw, h, round_=0.55):
    """the canvas over the load, on hoops"""
    def ring(x):
        out = [(x, y, -hw)]
        for k in range(13):
            t = math.pi * (1 - k / 12); c, s = math.cos(t), math.sin(t)
            out.append((x, y + h * (1 - round_) + h * round_ * (abs(s) ** 0.7), hw * math.copysign(abs(c) ** 0.6, c)))
        return out + [(x, y, hw)]
    n = 9
    with fin("canvas"):
        loft([ring(x0 + (x1 - x0) * k / n) if k % 2 == 0 else [(p[0], p[1] - (0.025 if 2 < i < 13 else 0), p[2] * 0.985) for i, p in enumerate(ring(x0 + (x1 - x0) * k / n))] for k in range(n + 1)], 0.0)
    with fin("wire"):
        for k in range(0, n + 1, 2):
            for s in (1, -1): rod((x0 + (x1 - x0) * k / n, y + 0.05, s * (hw + 0.01)), (x0 + (x1 - x0) * k / n, y - 0.25, s * (hw + 0.03)), 0.008, 5)


def bonnet(x0, x1, y0, y1, hw, radiator="brass", slope=0.1, louvres=7):
    """engine cover with its radiator"""
    def ring(x, k): return [(x, y0, -hw * k), (x, y1 - 0.14, -hw * k), (x, y1, -hw * k * 0.62), (x, y1, hw * k * 0.62), (x, y1 - 0.14, hw * k), (x, y0, hw * k)]
    loft([ring(x0, 1 + slope), ring(x1, 1)], 0.012)
    with fin(radiator):
        loft([ring(x1, 1.04), [(x1 + 0.1, p[1] * 1.0, p[2]) for p in ring(x1, 1.04)]], 0.015); cyl((x1 + 0.05, y1 + 0.05, 0), 0.045, 0.09, "y", seg=12)
    with fin("dark"): box((x1 + 0.1, (y0 + y1) / 2 - 0.02, 0), (0.012, (y1 - y0) * 0.72, hw * 1.55), 0.0)
    with fin("gunmetal"):
        for k in range(9): box((x1 + 0.108, (y0 + y1) / 2 - 0.02, -hw * 0.7 + hw * 1.4 * k / 8), (0.006, (y1 - y0) * 0.72, 0.012), 0.0)
        for s in (1, -1):
            for k in range(louvres):
                x = x0 + (x1 - x0) * (0.22 + 0.6 * k / max(1, louvres - 1)); box((x, (y0 + y1) / 2 - 0.05, s * hw * (1 + slope * 0.55)), (0.025, (y1 - y0) * 0.42, 0.02), 0.0)


def lorry_1898():
    """Daimler's lorries of 1896-1900: driver high in front over the wheels, the engine under the floor, iron-shod wooden wheels"""
    chassis(-2.5, 2.0, 0.82)
    for s in (1, -1):
        spoke_wheel((1.35, 0.46, s * 0.78), 0.46, 0.1); spoke_wheel((-1.45, 0.62, s * 0.80), 0.62, 0.13, 14)
        springs(1.35, 0.72, s * 0.55); springs(-1.45, 0.74, s * 0.55)
        with fin("wood"): box((1.35, 0.46, s * 0.4), (0.09, 0.09, 0.8), 0.01)
        with fin("gunmetal"): cyl((-0.35, 0.78, s * 0.6), 0.1, 0.05, "z", seg=14); rod((-0.35, 0.88, s * 0.6), (-1.45, 0.92, s * 0.6), 0.014, 5); rod((-0.35, 0.68, s * 0.6), (-1.45, 0.34, s * 0.6), 0.014, 5)
        with fin("gunmetal"): revolve([(0.26, -0.02), (0.31, -0.02), (0.31, 0.02), (0.26, 0.02)], (-1.45, 0.62, s * 0.64), seg=28)
        lamp((2.02, 1.28, s * 0.52), 0.085)
    with fin("gunmetal"): cyl((-1.45, 0.62, 0), 0.045, 1.6, "z", seg=12); cyl((1.35, 0.46, 0), 0.04, 1.6, "z", seg=12)
    body(-2.55, 0.75, 0.98, 0.88, 0.42, 2)
    box((1.4, 0.95, 0), (1.25, 0.06, 1.5), 0.01)
    slab([(1.98, 0.95), (2.03, 0.95), (2.14, 1.42), (2.09, 1.42)], -0.72, 0.72, 0.006)                       # dashboard
    box((1.05, 1.16, 0), (0.5, 0.4, 1.4), 0.015); bench(1.07, 1.42, 0.68)
    with fin("gunmetal"): rod((1.62, 0.95, 0.25), (1.62, 1.75, 0.25), 0.022); rod((1.62, 1.75, 0.08), (1.62, 1.75, 0.42), 0.016); rod((1.3, 0.95, -0.74), (1.2, 1.55, -0.74), 0.018)
    box((0.2, 0.62, 0), (0.95, 0.42, 0.6), 0.03)                                                              # the engine in its case
    with fin("wood"):
        for k, (x, z) in enumerate(((-2.1, -0.45), (-2.1, 0.4), (-1.4, 0.0), (-0.6, -0.42), (-0.6, 0.45))): cyl((x, 1.36, z), 0.27, 0.66, "y", seg=18)
    with fin("gunmetal"):
        for (x, z) in ((-2.1, -0.45), (-2.1, 0.4), (-1.4, 0.0), (-0.6, -0.42), (-0.6, 0.45)):
            for y in (1.16, 1.56): cyl((x, y, z), 0.278, 0.035, "y", seg=18)


def _lorry(wheels, cab, twin=True, radiator="brass", L=0.0, tilt_h=0.95, kind="wood"):
    chassis(-3.05 - L, 2.65, 0.83)
    for s in (1, -1):
        tyred((2.0, wheels[0], s * 0.82), wheels[0], 0.13, kind); tyred((-1.75 - L * 0.5, wheels[1], s * 0.92), wheels[1], 0.14, kind, 14, twin)
        springs(2.0, 0.74, s * 0.5); springs(-1.75 - L * 0.5, 0.76, s * 0.5)
        guard(2.0, wheels[0], wheels[0] + 0.1, s * 0.82, 0.3, 8, 150, ((1.15, 0.62), (0.45, 0.62)))
        lamp((2.62, 1.15, s * 0.62), 0.12); lamp((1.02, 1.48, s * 0.74), 0.06)
    with fin("gunmetal"): cyl((2.0, wheels[0], 0), 0.045, 1.6, "z", seg=12); cyl((-1.75 - L * 0.5, wheels[1], 0), 0.06, 1.8, "z", seg=12); revolve([(0.05, -0.2), (0.24, 0), (0.05, 0.2)], (-1.75 - L * 0.5, wheels[1], 0), seg=20)
    with fin("gunmetal"): rod((0.9, 0.66, 0), (-1.75 - L * 0.5, wheels[1], 0), 0.035); rod((2.86, 0.72, 0), (2.7, 0.72, 0), 0.03); box((2.72, 0.83, 0), (0.06, 0.12, 1.2), 0.01)
    bonnet(1.15, 2.4, 0.9, 1.52, 0.36, radiator)
    box((1.1, 1.22, 0), (0.05, 0.72, 1.36), 0.01)                                                            # scuttle
    box((0.62, 0.96, 0), (1.0, 0.05, 1.36), 0.005); box((0.28, 1.14, 0), (0.5, 0.32, 1.36), 0.015); bench(0.3, 1.38, 0.66)
    for s in (1, -1): box((0.28, 1.5, s * 0.69), (0.62, 0.42, 0.03), 0.01)
    wheel_and_post(0.78, 1.72)
    if cab == "hood":                                                                                         # a canvas hood over the bench
        with fin("canvas"):
            box((0.42, 2.42, 0), (1.35, 0.035, 1.5), 0.012, rz=0.03); box((-0.22, 1.95, 0), (0.03, 0.95, 1.46), 0.01)
        with fin("gunmetal"):
            for s in (1, -1): rod((1.08, 1.5, s * 0.7), (1.05, 2.42, s * 0.72), 0.014); rod((0.28, 1.6, s * 0.71), (0.42, 2.42, s * 0.72), 0.014)
    else:                                                                                                     # a wooden cab roof
        box((0.4, 2.45, 0), (1.5, 0.05, 1.6), 0.015); box((-0.25, 1.75, 0), (0.04, 1.4, 1.5), 0.01)
        for s in (1, -1): box((0.0, 1.95, s * 0.74), (0.5, 1.0, 0.03), 0.01); rod((1.08, 1.5, s * 0.72), (1.1, 2.43, s * 0.74), 0.02)
    x0, x1 = -3.2 - L, -0.4
    body(x0, x1, 1.08, 1.0, 0.5, 3)
    if tilt_h: tilt(x0 + 0.03, x1 - 0.03, 1.56, 1.01, tilt_h)
    with fin("paint"): box((-0.35 - 0.3, 0.72, 0.62), (0.6, 0.28, 0.32), 0.01); box((-0.65, 0.72, -0.62), (0.6, 0.28, 0.32), 0.01)


def lorry_british(): _lorry((0.43, 0.52), "hood")
def lorry_french(): _lorry((0.45, 0.50), "roof", True, "paint", 0.0, 0.8, "disc")


def lorry_german():
    """the standard army lorry: high radiator, wooden cab, its load under a tilt; iron-tyred late in the war"""
    _lorry((0.46, 0.55), "roof", True, "gunmetal", 0.3, 0.85)


def turret(x, y, z, r, h, g=True, dome=0.12, seg=24, n=18):
    part("turret"); _turret(x, y, z, r, h, g, dome, seg, n); part("hull")


def _turret(x, y, z, r, h, g, dome, seg, n):
    with fin("paint"):
        revolve([(0.0, 0), (r, 0), (r, h), (r * 0.82, h + dome * 0.75), (0.0, h + dome)], (x, y, z), "y", seg=seg)
        for k in range(n): t = TAU * k / n; cyl((x + r * math.cos(t), y + 0.05, z + r * math.sin(t)), 0.016, 0.03, (math.cos(t), 0, math.sin(t)), seg=6)
    if g:
        with fin("gunmetal"): box((x + r, y + h * 0.55, z), (0.05, 0.22, 0.26), 0.01)
        mgun((x + r, y + h * 0.55, z), (1, 0.03, 0), 0.6)


def rolls_royce():
    """Rolls-Royce armoured car, 1914 pattern: 4.93 x 1.93 x 2.54 m, wire-look wheels with spares, a round turret with a Vickers"""
    chassis(-2.4, 2.1, 0.68, 0.38)
    for s in (1, -1):
        tyred((1.72, 0.44, s * 0.74), 0.44, 0.12, "wire"); tyred((-1.75, 0.44, s * 0.74), 0.44, 0.12, "wire", 12, True)
        guard(1.72, 0.44, 0.54, s * 0.76, 0.28, 20, 150, ((0.95, 0.55), (-0.9, 0.55))); guard(-1.75, 0.44, 0.54, s * 0.78, 0.34, 20, 165)
        lamp((2.22, 1.02, s * 0.45), 0.12); springs(1.72, 0.62, s * 0.42); springs(-1.75, 0.62, s * 0.42)
        with fin("wood"): box((0.0, 0.6, s * 0.76), (1.75, 0.04, 0.3), 0.005); box((-0.35, 0.75, s * 0.78), (0.7, 0.24, 0.24), 0.01)
        tyred((0.45, 0.98, s * 0.76), 0.42, 0.11, "wire")
    with fin("gunmetal"): cyl((1.72, 0.44, 0), 0.035, 1.45, "z", seg=10); cyl((-1.75, 0.44, 0), 0.045, 1.45, "z", seg=10)
    # armoured bonnet with shutter doors, the hull, the flat deck behind
    loft([[(0.78, 0.72, -0.5), (0.78, 1.34, -0.5), (0.78, 1.46, -0.34), (0.78, 1.46, 0.34), (0.78, 1.34, 0.5), (0.78, 0.72, 0.5)],
          [(2.12, 0.72, -0.34), (2.12, 1.2, -0.34), (2.12, 1.32, -0.22), (2.12, 1.32, 0.22), (2.12, 1.2, 0.34), (2.12, 0.72, 0.34)]], 0.012)
    with fin("dark"): box((2.125, 1.0, 0), (0.012, 0.46, 0.02), 0.0)
    for s in (1, -1): rivets((0.95, 1.3, s * 0.49), (2.0, 1.2, s * 0.36), 9); rivets((0.95, 0.8, s * 0.49), (2.0, 0.8, s * 0.36), 9)
    loft([[(0.8, 0.72, -0.62), (0.72, 1.62, -0.6), (0.72, 1.62, 0.6), (0.8, 0.72, 0.62)], [(-1.05, 0.72, -0.72), (-1.05, 1.62, -0.7), (-1.05, 1.62, 0.7), (-1.05, 0.72, 0.72)]], 0.015)
    with fin("dark"):
        for z in (-0.3, 0.3): box((0.775, 1.42, z), (0.02, 0.06, 0.3), 0.0)
    for s in (1, -1): rivets((-0.95, 1.55, s * 0.715), (0.6, 1.55, s * 0.625), 12)
    box((-1.75, 0.86, 0), (1.4, 0.05, 1.3), 0.008)
    for s in (1, -1): box((-1.75, 1.0, s * 0.65), (1.4, 0.26, 0.03), 0.006)
    with fin("wood"): box((-1.8, 1.08, 0.2), (0.8, 0.36, 0.6), 0.015); box((-1.9, 1.05, -0.38), (0.6, 0.28, 0.4), 0.015)
    turret(-0.25, 1.62, 0, 0.66, 0.62)


def ehrhardt():
    """Ehrhardt E-V/4, 1917: 5.61 x 1.85 x 2.85 m; slab sides, a sloped bonnet, a drum turret, guns out of every face"""
    chassis(-2.5, 2.5, 0.78, 0.4)
    for s in (1, -1):
        tyred((1.95, 0.5, s * 0.8), 0.5, 0.13); tyred((-1.75, 0.52, s * 0.82), 0.52, 0.14, "wood", 12, True)
        springs(1.95, 0.72, s * 0.45); springs(-1.75, 0.74, s * 0.45)
    with fin("gunmetal"): cyl((1.95, 0.5, 0), 0.045, 1.6, "z", seg=10); cyl((-1.75, 0.52, 0), 0.055, 1.6, "z", seg=10)
    def ring(x, y0, y1, w0, w1): return [(x, y0, -w0), (x, y1, -w1), (x, y1, w1), (x, y0, w0)]
    loft([ring(2.75, 0.85, 1.5, 0.42, 0.36), ring(1.35, 0.8, 1.72, 0.62, 0.5)], 0.015)
    with fin("dark"): box((2.76, 1.17, 0), (0.02, 0.5, 0.62), 0.0)
    with fin("gunmetal"):
        for k in range(8): box((2.775, 0.95 + k * 0.063, 0), (0.02, 0.018, 0.64), 0.0)
    loft([ring(1.4, 0.75, 1.75, 0.82, 0.74), ring(0.98, 0.72, 2.28, 0.9, 0.78), ring(-1.15, 0.72, 2.28, 0.9, 0.8), ring(-1.3, 0.72, 2.2, 0.9, 0.8)], 0.018)
    loft([ring(-1.28, 0.95, 1.85, 0.9, 0.84), ring(-2.75, 0.95, 1.72, 0.8, 0.74)], 0.018)
    for s in (1, -1):
        rivets((-1.1, 2.2, s * 0.81), (0.9, 2.2, s * 0.8), 14); rivets((-1.1, 0.85, s * 0.905), (0.95, 0.85, s * 0.905), 14); rivets((-2.65, 1.65, s * 0.77), (-1.4, 1.78, s * 0.86), 9)
        with fin("dark"): box((0.45, 1.85, s * 0.835), (0.34, 0.13, 0.03), 0.004); box((-0.6, 1.85, s * 0.84), (0.34, 0.13, 0.03), 0.004)
        guard(-1.75, 0.52, 0.62, s * 0.84, 0.32, 15, 165)
        mgun((-0.6, 1.85, s * 0.82), (0.2, 0, s), 0.5)
        box((-0.1, 1.35, s * 0.885), (0.62, 1.0, 0.02), 0.005); rod((-0.35, 1.4, s * 0.91), (-0.35, 1.55, s * 0.91), 0.012)
    with fin("dark"):
        for z in (-0.33, 0.33): box((1.2, 2.0, z), (0.05, 0.14, 0.34), 0.004, rz=0.65)
    mgun((1.2, 1.98, 0), (1, 0.02, 0), 0.5)
    lamp((2.5, 1.62, 0.0), 0.12)
    turret(-0.15, 2.28, 0, 0.56, 0.42, dome=0.05)


def peugeot():
    """Peugeot armoured car, 1914-15: an open-topped box on the 146 chassis, a 37 mm gun or Hotchkiss behind its shield"""
    chassis(-2.3, 2.1, 0.7, 0.38)
    for s in (1, -1):
        tyred((1.62, 0.45, s * 0.72), 0.45, 0.12, "wire"); tyred((-1.5, 0.45, s * 0.74), 0.45, 0.12, "wire", 12, True)
        guard(1.62, 0.45, 0.56, s * 0.74, 0.3, 10, 150, ((0.85, 0.58), (-0.6, 0.58))); guard(-1.5, 0.45, 0.56, s * 0.78, 0.34, 15, 165)
        lamp((2.15, 1.0, s * 0.5), 0.12)
        springs(1.62, 0.64, s * 0.42); springs(-1.5, 0.64, s * 0.42)
    with fin("gunmetal"): cyl((1.62, 0.45, 0), 0.035, 1.45, "z", seg=10); cyl((-1.5, 0.45, 0), 0.045, 1.45, "z", seg=10)
    loft([[(0.85, 0.72, -0.52), (0.85, 1.36, -0.46), (0.85, 1.36, 0.46), (0.85, 0.72, 0.52)], [(2.05, 0.72, -0.36), (2.05, 1.22, -0.32), (2.05, 1.22, 0.32), (2.05, 0.72, 0.36)]], 0.015)
    with fin("gunmetal"):
        for k in range(7): box((2.075, 0.78 + k * 0.065, 0), (0.03, 0.03, 0.62), 0.0)
    loft([[(0.9, 0.72, -0.66), (0.85, 1.3, -0.64), (0.85, 1.3, 0.64), (0.9, 0.72, 0.66)], [(0.25, 0.72, -0.8), (0.25, 1.86, -0.72), (0.25, 1.86, 0.72), (0.25, 0.72, 0.8)]], 0.012)
    with fin("dark"):
        for z in (-0.32, 0.32): box((0.56, 1.6, z), (0.05, 0.14, 0.3), 0.004, rz=0.75)
    for s in (1, -1):                                                                   # the open box
        slab([(0.25, 0.72), (0.25, 1.86), (-0.35, 1.86), (-0.5, 1.6), (-2.3, 1.6), (-2.3, 0.85)], s * 0.8, s * 0.82, 0.004)
        rivets((-2.2, 1.53, s * 0.83), (-0.55, 1.53, s * 0.83), 14); rivets((-2.2, 0.92, s * 0.83), (0.1, 0.92, s * 0.83), 16)
    box((-2.3, 1.22, 0), (0.02, 0.75, 1.62), 0.004); box((-1.0, 0.82, 0), (2.5, 0.05, 1.6), 0.005); box((0.22, 1.3, 0), (0.02, 1.1, 1.5), 0.004)
    with fin("gunmetal"): cyl((-0.95, 1.2, 0), 0.06, 0.75, "y", seg=14); cyl((-0.95, 0.86, 0), 0.2, 0.05, "y", seg=18)
    loft([[(-0.5, 1.5, -0.45), (-0.62, 2.2, -0.4), (-0.62, 2.2, 0.4), (-0.5, 1.5, 0.45)], [(-0.52, 1.5, -0.45), (-0.64, 2.2, -0.4), (-0.64, 2.2, 0.4), (-0.52, 1.5, 0.45)]], 0.0)
    with fin("gunmetal"): box((-0.92, 1.72, 0), (0.55, 0.17, 0.14), 0.01); cyl((-0.2, 1.74, 0), 0.042, 0.95, "x", seg=16); cyl((0.24, 1.74, 0), 0.05, 0.06, "x", seg=16); rod((-1.2, 1.7, 0), (-1.45, 1.6, 0.1), 0.02)

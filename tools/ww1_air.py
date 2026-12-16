"""The aeroplanes of 1915-1918 in Blender, at real size (x forward, y up, z sideways, metres): one builder for a biplane and the numbers of
each machine. tools/blender_ww1.py paints and renders them. From period photographs and published dimensions (octocraft_refs/ww1_vehicles)."""
import math

from mathutils import Vector

import blender_model as BM
from blender_model import box, cyl, revolve, loft, fin
from ww1_land import TAU, rod, slab, mgun


def aerofoil(x0, chord, y, z, t=0.06, n=7):
    """a thin cambered section, its leading edge at x0, going aft"""
    up = [(x0 - chord * k / n, y + t * chord * 1.15 * math.sin(math.pi * min(1, (k / n) ** 0.62)) + 0.012) for k in range(n + 1)]
    lo = [(x0 - chord * k / n, y + t * chord * 0.35 * math.sin(math.pi * k / n)) for k in range(n, -1, -1)]
    return [(a, b, z) for a, b in up + lo]


def wing(x0, y, span, chord, dihedral=0.0, sweep_=0.0, tip=0.35, rake=0.0, cut=0.0, root=0.0, t=0.06):
    """both halves; tip: how round the ends are; cut: the notch over the cockpit; root: where the half starts"""
    h = span / 2
    for s in (1, -1):
        st = []
        for k in range(17):
            f = k / 16
            z = root + (h - root) * (1 - (1 - f) ** 1.5)
            q = max(0.0, (z - (h - tip)) / tip) if tip else 0
            e = math.sqrt(max(0.0, 1 - min(1, q) ** 2)) * 0.8 + 0.2 if q else 1.0
            c = chord * e
            lead = x0 - sweep_ * z - (chord - c) * (0.45 - rake)
            if cut and z < 0.45: c -= cut * (1 - z / 0.45)
            st.append(aerofoil(lead, max(0.05, c), y + dihedral * z, s * z, t))
        loft(st, 0.0)


def fuse(st, seg=20):
    """a body through stations (x, middle height, half height, half width, squareness): 2 an ellipse, bigger a box"""
    rs = []
    for x, yc, hy, hz, e in st:
        rs.append([(x, yc + hy * math.copysign(abs(math.sin(a)) ** (2 / e), math.sin(a)), hz * math.copysign(abs(math.cos(a)) ** (2 / e), math.cos(a)))
                   for a in (TAU * (k + 0.5) / seg for k in range(seg))])
    loft(rs, 0.0)


def surface(outline, y, t=0.03):
    """a flat tail plane, both halves, from (x, z) points"""
    for s in (1, -1):
        loft([[(x, y - t / 2, s * z) for x, z in outline], [(x, y + t / 2, s * z) for x, z in outline]], 0.008)


def airscrew(x, y, d=2.5, ang=0.6):
    """two twisted wooden blades"""
    ca, sa = math.cos(ang), math.sin(ang)
    n0 = len(BM.PARTS[BM.CUR[0]])
    with fin("varnish"):
        for s in (1, -1):
            st = []
            for k in range(9):
                f = k / 8; r = 0.05 + f * (d / 2 - 0.05); c = 0.20 * math.sin(math.pi * min(0.95, 0.18 + f * 0.78)) + 0.02; tw = 0.95 - f * 0.65
                ring = []
                for u, v in ((-0.5, 0), (0, 0.10), (0.5, 0), (0, -0.07)):
                    dx = u * c * math.sin(tw) + v * c * math.cos(tw); w = (u * c * math.cos(tw) - v * c * math.sin(tw)) * s
                    ring.append((x + dx, y + s * r * ca - w * sa, s * r * sa + w * ca))
                st.append(ring)
            loft(st, 0.0)
        cyl((x, y, 0), 0.1, 0.14, "x", seg=14)
    with fin("gunmetal"): cyl((x + 0.08, y, 0), 0.07, 0.03, "x", seg=12)
    for o in BM.PARTS[BM.CUR[0]][n0:]: o["prop"] = [x, y, 0.0]                  # (the game model's: it turns)


def mark(x, y, z, r, kind, up):
    """a nation's mark laid on a wing (up 1 or -1) or a side (up "z+" or "z-")"""
    flat = isinstance(up, int)
    ax = Vector((0, up, 0) if flat else (0, 0, 1 if up == "z+" else -1))
    p = Vector((x, y, z))
    if kind in ("cross", "balken"):
        for c, w, L, k in (("white", 0.62 if kind == "cross" else 0.5, 2.0, 0.0), ("black", 0.40 if kind == "cross" else 0.3, 1.8 if kind == "cross" else 2.0, 0.004)):
            with fin(c):
                for a, b in ((r * L, r * w), (r * w, r * L)):
                    box(p + ax * k, (a, 0.006, b) if flat else (a, b, 0.006), 0.0)
        return
    cols = {"rfc": ("navy", "white", "red"), "french": ("red", "white", "sky")}[kind]
    for i, c in enumerate(cols):
        with fin(c): cyl(p + ax * 0.004 * i, r * (1 - i / 3), 0.006, tuple(ax), seg=32)


def undercart(x, yb, half=0.78, r=0.35):
    for s in (1, -1):
        with fin("rubber"): revolve([(r - 0.07, -0.045), (r - 0.02, -0.05), (r, 0), (r - 0.02, 0.05), (r - 0.07, 0.045)], (x, r, s * half), seg=26)
        with fin("cover"): revolve([(0.01, 0.07), (r - 0.06, 0.02), (r - 0.06, -0.02), (0.01, -0.07)], (x, r, s * half), seg=26)
        with fin("strut"):
            for dx in (0.38, -0.38): rod((x + dx, yb, s * 0.3), (x, r, s * half * 0.86), 0.022)
    with fin("strut"): rod((x, r, -half), (x, r, half), 0.028)
    with fin("wire"): rod((x, yb, 0.3), (x, r, -half * 0.86), 0.006, 4); rod((x, yb, -0.3), (x, r, half * 0.86), 0.006, 4)


def clip(poly, x0, x1):
    """the part of an outline between two x"""
    def cut(p, f, at):
        out = []
        for i in range(len(p)):
            a, b = p[i], p[(i + 1) % len(p)]
            if f(a[0]): out.append(a)
            if f(a[0]) != f(b[0]): t = (at - a[0]) / (b[0] - a[0]); out.append((at, a[1] + (b[1] - a[1]) * t))
        return out
    return cut(cut(poly, lambda x: x >= x0, x0), lambda x: x <= x1, x1)


def rotary(x, y, r, L=0.5):
    """a rotary engine in its round cowl"""
    with fin("cowl"): revolve([(r * 0.62, 0.0), (r * 0.9, 0.03), (r, -0.07), (r, -L), (r - 0.03, -L), (r - 0.03, -0.07), (r * 0.64, -0.02)], (x, y, 0), "x", seg=32)
    with fin("dark"): cyl((x - L + 0.1, y, 0), r - 0.04, 0.02, "x", seg=28)
    with fin("gunmetal"):
        cyl((x - 0.16, y, 0), 0.14, 0.2, "x", seg=14)
        for k in range(9):
            t = TAU * k / 9; rod((x - 0.16, y + 0.12 * math.sin(t), 0.12 * math.cos(t)), (x - 0.16, y + r * 0.88 * math.sin(t), r * 0.88 * math.cos(t)), 0.055, 10)


def biplane(P):
    """P: the numbers of one machine; the wheels on the ground, the propeller to +x"""
    fuse(P["body"])
    xu, yu, su, cu = P["up"]; xl, yl, sl, cl = P["low"]
    du, dl, sw = P.get("du", 0), P.get("dl", 0), P.get("sweep", 0)
    with fin("wing"):
        wing(xu, yu, su, cu, du, sw, P.get("tip", 0.4), P.get("rake", 0), P.get("cut", 0.25))
        wing(xl, yl, sl, cl, dl, sw, P.get("tip", 0.4), P.get("rake", 0), 0, P.get("root", 0.3))
    for b in P["bays"]:
        for s in (1, -1):
            uf, ub = (xu - cu * 0.14 - sw * b, yu + du * b + 0.02, s * b), (xu - cu * 0.76 - sw * b, yu + du * b + 0.02, s * b)
            lf, lb = (xl - cl * 0.14 - sw * b, yl + dl * b + 0.03, s * b), (xl - cl * 0.76 - sw * b, yl + dl * b + 0.03, s * b)
            with fin("strut"):
                if P.get("vee"):
                    m = (xl - cl * 0.4 - sw * b, yl + dl * b + 0.03, s * b); rod(uf, m, 0.026); rod(ub, m, 0.026)
                else:
                    rod(uf, lf, 0.026); rod(ub, lb, 0.026)
                    if P.get("n"): rod(ub, lf, 0.02)
            if P.get("wires", True):
                with fin("wire"):
                    for a, q in ((uf, lf), (ub, lb)):
                        rod((a[0], a[1] - du * (b - 0.28), s * 0.28), q, 0.005, 4); rod((q[0], q[1] - dl * (b - 0.32), s * 0.32), a, 0.005, 4)
    with fin("strut"):
        for s in (1, -1):
            for f in (0.16, 0.74): rod((xu - cu * f, P["cabane"], s * 0.28), (xu - cu * f, yu + 0.02, s * 0.42), 0.02)
    with fin("tail"): surface(P["tailplane"], P["tail_y"])
    with fin("tail" if P.get("stripes") else "rudder"): slab(P["fin"], -0.018, 0.018, 0.008)
    if P.get("stripes"):                                                        # the rudder's three colours, the first at the post
        xs = [p[0] for p in P["rudder"]]; a, b = max(xs), min(xs)
        for i, c in enumerate(P["stripes"]):
            with fin(c): slab(clip(P["rudder"], a - (a - b) * (i + 1) / 3, a - (a - b) * i / 3), -0.02, 0.02, 0.0)
    else:
        with fin("rudder"): slab(P["rudder"], -0.02, 0.02, 0.008)
    undercart(P["wheels"], P["belly"])
    with fin("wood"): rod((P["skid"], P["tail_y"] - 0.2, 0), (P["skid"] - 0.35, P.get("skid_y", 0.45) + 0.3, 0), 0.03)
    airscrew(P["prop"], P["axis"], P.get("disc", 2.5))
    cy = P["cock_y"]
    for cx in P["cockpits"]:
        with fin("leather"): revolve([(0.21, -0.03), (0.27, -0.03), (0.27, 0.03), (0.21, 0.03)], (cx, cy, 0), "y", seg=22)          # a padded rim
        with fin("dark"): cyl((cx, cy + 0.002, 0), 0.215, 0.03, "y", seg=22)
    with fin("glass"): box((P["cockpits"][-1] + 0.34, cy + 0.11, 0), (0.02, 0.2, 0.26), 0.005, rz=0.35)
    for z in P["guns"]:
        with fin("gunmetal"): box((P["cockpits"][0] + 0.5, cy + 0.05, z), (0.35, 0.12, 0.08), 0.01)
        mgun((P["cockpits"][0] + 0.6, cy + 0.07, z), (1, 0, 0), 0.75)
    k = P["mark"]
    zu, zl = su * 0.36, sl * 0.36
    for s in (1, -1):
        mark(xu - cu * 0.47 - sw * zu, yu + du * (zu + cu * 0.34) + cu * 0.083, s * zu, cu * 0.34, k, 1)
        mark(xl - cl * 0.47 - sw * zl, yl + dl * (zl - cl * 0.32) - 0.01, s * zl, cl * 0.32, k, -1)
        x, y, z, r = P["side"]; mark(x, y, s * z, r, k, "z+" if s > 0 else "z-")


def camel():
    """Sopwith F.1 Camel, 1917: span 8.53, length 5.71, height 2.59 m; the hump over two Vickers"""
    rotary(2.0, 1.42, 0.5, 0.55)
    biplane(dict(axis=1.42, prop=2.1, disc=2.6, belly=1.0, wheels=1.15, skid=-2.9, skid_y=0.55, cock_y=1.95, cockpits=(0.1,), guns=(0.14, -0.14), cabane=1.8,
                 body=[(1.5, 1.42, 0.48, 0.49, 2.2), (1.0, 1.46, 0.5, 0.42, 2.8), (0.45, 1.5, 0.5, 0.38, 3.2), (-0.3, 1.46, 0.46, 0.36, 3.4), (-1.6, 1.36, 0.32, 0.25, 4), (-3.2, 1.3, 0.13, 0.05, 4)],
                 up=(1.5, 2.48, 8.53, 1.37), low=(1.05, 1.02, 8.53, 1.37), dl=0.087, cut=0.4, bays=(2.75,), tip=0.35, rake=0.2,
                 tailplane=[(-2.35, 0.02), (-2.55, 0.9), (-2.8, 1.25), (-3.25, 1.2), (-3.4, 0.6), (-3.3, 0.02)], tail_y=1.4,
                 fin=[(-2.65, 1.38), (-2.95, 1.85), (-3.05, 1.9), (-3.05, 1.3)], rudder=[(-3.05, 1.2), (-3.05, 1.98), (-3.3, 2.12), (-3.6, 1.95), (-3.68, 1.55), (-3.5, 1.15)], stripes=("navy", "white", "red"),
                 mark="rfc", side=(-1.15, 1.4, 0.295, 0.27)))


def spad13():
    """SPAD S.XIII, 1917: span 8.08, length 6.25, height 2.60 m; a round radiator, stubby wings, an extra pair of struts"""
    with fin("cowl"): revolve([(0.34, 0.02), (0.42, 0.0), (0.46, -0.1), (0.46, -0.3), (0.34, -0.3)], (1.95, 1.45, 0), "x", seg=30)
    with fin("dark"): cyl((1.88, 1.45, 0), 0.36, 0.1, "x", seg=26)
    biplane(dict(axis=1.45, prop=2.05, disc=2.5, belly=1.0, wheels=1.2, skid=-3.2, skid_y=0.5, cock_y=1.93, cockpits=(-0.3,), guns=(0.13, -0.13), cabane=1.85,
                 body=[(1.72, 1.45, 0.46, 0.46, 2.1), (1.2, 1.47, 0.5, 0.47, 2.4), (0.3, 1.48, 0.5, 0.45, 2.8), (-0.7, 1.46, 0.46, 0.4, 3), (-2.2, 1.4, 0.3, 0.25, 3), (-3.85, 1.4, 0.14, 0.05, 3)],
                 up=(1.45, 2.35, 8.08, 1.4), low=(1.15, 1.06, 7.9, 1.3), cut=0.3, bays=(1.55, 2.95), tip=0.25, rake=0.0,
                 tailplane=[(-2.9, 0.02), (-3.2, 1.2), (-3.4, 1.5), (-3.8, 1.5), (-3.95, 1.1), (-3.9, 0.02)], tail_y=1.48,
                 fin=[(-2.95, 1.5), (-3.45, 2.1), (-3.6, 2.12), (-3.6, 1.4)], rudder=[(-3.6, 1.25), (-3.6, 2.12), (-3.8, 2.2), (-4.15, 2.0), (-4.2, 1.5), (-4.0, 1.22)], stripes=("sky", "white", "red"),
                 mark="french", side=(-1.5, 1.45, 0.335, 0.25)))
    with fin("rust"):
        for s in (1, -1): rod((1.3, 1.5, s * 0.5), (-1.0, 1.42, s * 0.44), 0.05, 10)


def fokker_d7():
    """Fokker D.VII, 1918: span 8.9, length 6.95, height 2.75 m; thick wings without wires, N struts, a car's radiator"""
    with fin("gunmetal"):
        box((2.2, 1.45, 0), (0.1, 0.72, 0.66), 0.06)
        for k in range(6): cyl((1.85 - k * 0.19, 1.93, 0), 0.07, 0.2, "y", seg=12)
        rod((1.9, 1.9, -0.16), (0.75, 1.94, -0.2), 0.045, 10)
    with fin("dark"): box((2.26, 1.47, 0), (0.02, 0.56, 0.52), 0.02)
    biplane(dict(axis=1.5, prop=2.36, disc=2.75, belly=1.02, wheels=1.3, skid=-3.3, skid_y=0.5, cock_y=1.93, cockpits=(-0.15,), guns=(0.13, -0.13), cabane=1.85, wires=False, n=True,
                 body=[(2.15, 1.45, 0.38, 0.35, 5), (1.2, 1.47, 0.45, 0.38, 5), (0.2, 1.48, 0.5, 0.39, 4.5), (-0.7, 1.46, 0.46, 0.37, 5), (-2.4, 1.42, 0.3, 0.24, 6), (-4.2, 1.42, 0.14, 0.04, 6)],
                 up=(1.75, 2.5, 8.9, 1.6), low=(1.2, 1.06, 6.95, 1.2), dl=0.015, cut=0.15, bays=(2.45,), tip=0.22, rake=0.0,
                 tailplane=[(-2.95, 0.02), (-3.75, 1.2), (-3.9, 1.65), (-4.3, 1.65), (-4.4, 1.2), (-4.3, 0.02)], tail_y=1.52,
                 fin=[(-3.1, 1.52), (-3.95, 2.1), (-4.05, 2.1), (-4.05, 1.45)], rudder=[(-4.05, 1.3), (-4.05, 2.12), (-4.3, 2.28), (-4.6, 2.1), (-4.65, 1.6), (-4.4, 1.3)],
                 mark="balken", side=(-1.7, 1.46, 0.305, 0.22)))


def albatros_d3():
    """Albatros D.III, 1917: span 9.05, length 7.33, height 2.98 m; a plywood fish with a spinner, V struts, the fin below the tail"""
    with fin("cowl"): revolve([(0.01, 0.42), (0.14, 0.36), (0.27, 0.2), (0.36, 0.0), (0.01, 0.0)], (2.1, 1.5, 0), "x", seg=26)
    with fin("gunmetal"):
        for k in range(6): cyl((1.75 - k * 0.19, 1.95, 0), 0.07, 0.24, "y", seg=12)
        rod((1.8, 1.92, 0.15), (0.6, 1.95, 0.2), 0.045, 10)
    biplane(dict(axis=1.5, prop=2.16, disc=2.8, belly=1.05, wheels=1.2, skid=-3.4, skid_y=0.6, cock_y=1.97, cockpits=(-0.3,), guns=(0.13, -0.13), cabane=1.85, vee=True,
                 body=[(2.1, 1.5, 0.36, 0.36, 2), (1.5, 1.5, 0.44, 0.42, 2.1), (0.4, 1.5, 0.5, 0.43, 2.3), (-0.7, 1.5, 0.5, 0.4, 2.3), (-2.4, 1.5, 0.36, 0.26, 2.2), (-4.0, 1.5, 0.22, 0.1, 2), (-4.6, 1.5, 0.1, 0.03, 2)],
                 up=(1.6, 2.52, 9.05, 1.5), low=(1.05, 1.1, 8.73, 1.1), dl=0.02, cut=0.15, bays=(2.9,), tip=0.6, rake=0.45,
                 tailplane=[(-3.2, 0.06), (-3.7, 1.0), (-4.1, 1.5), (-4.6, 1.6), (-4.75, 1.0), (-4.7, 0.06)], tail_y=1.52,
                 fin=[(-3.3, 1.6), (-3.8, 2.15), (-4.3, 2.3), (-4.45, 1.5), (-4.3, 1.05), (-3.8, 1.1)], rudder=[(-4.45, 1.3), (-4.4, 2.25), (-4.7, 2.35), (-5.05, 2.0), (-5.05, 1.5), (-4.8, 1.25)],
                 mark="cross", side=(-1.9, 1.5, 0.31, 0.24)))


def nieuport17():
    """Nieuport 17, 1916: span 8.16, length 5.8, height 2.40 m; a narrow lower wing on one spar, V struts, one Vickers"""
    rotary(1.85, 1.35, 0.47, 0.5)
    with fin("cowl"): revolve([(0.01, 0.2), (0.12, 0.15), (0.2, 0.0), (0.01, 0.0)], (1.95, 1.35, 0), "x", seg=20)
    biplane(dict(axis=1.35, prop=1.98, disc=2.45, belly=0.95, wheels=1.05, skid=-2.7, skid_y=0.5, cock_y=1.8, cockpits=(-0.1,), guns=(0.0,), cabane=1.72, vee=True,
                 body=[(1.4, 1.35, 0.45, 0.46, 2.1), (0.9, 1.38, 0.47, 0.42, 2.6), (0.0, 1.38, 0.46, 0.38, 3), (-0.9, 1.34, 0.4, 0.3, 3.5), (-3.3, 1.28, 0.12, 0.05, 4)],
                 up=(1.25, 2.3, 8.16, 1.23), low=(0.7, 1.0, 7.8, 0.73), dl=0.035, sweep=0.06, cut=0.3, bays=(2.55,), tip=0.3, rake=-0.3,
                 tailplane=[(-2.5, 0.02), (-2.75, 0.9), (-3.0, 1.3), (-3.5, 1.35), (-3.6, 0.8), (-3.5, 0.02)], tail_y=1.36,
                 fin=[(-2.95, 1.36), (-3.2, 1.5), (-3.25, 1.5), (-3.25, 1.3)], rudder=[(-3.2, 1.2), (-3.05, 1.75), (-3.2, 2.1), (-3.55, 2.15), (-3.85, 1.85), (-3.8, 1.4), (-3.5, 1.18)], stripes=("sky", "white", "red"),
                 mark="french", side=(-1.3, 1.32, 0.275, 0.22)))


def be2c():
    """B.E.2c, 1915: span 11.29, length 8.31, height 3.39 m; the steady two-seater that watched the front and spotted for the guns"""
    with fin("gunmetal"):
        for k in range(4):
            for s in (1, -1): rod((2.0 - k * 0.2, 2.0, 0.08 * s), (2.0 - k * 0.2, 2.3, 0.26 * s), 0.06, 10)
        for s in (1, -1): rod((1.9, 2.1, 0.32 * s), (1.2, 2.9, 0.35 * s), 0.035)
    biplane(dict(axis=1.75, prop=2.55, disc=2.7, belly=1.25, wheels=1.3, skid=-4.2, skid_y=0.6, cock_y=2.11, cockpits=(0.95, -0.45), guns=(), cabane=2.05,
                 body=[(2.4, 1.7, 0.3, 0.28, 3), (1.8, 1.7, 0.42, 0.36, 4), (0.5, 1.68, 0.46, 0.38, 5), (-1.0, 1.68, 0.44, 0.36, 5), (-3.0, 1.64, 0.3, 0.24, 5), (-5.0, 1.62, 0.12, 0.04, 5)],
                 up=(1.75, 3.1, 11.29, 1.68), low=(1.15, 1.35, 11.29, 1.68), du=0.06, dl=0.06, cut=0.1, bays=(2.2, 4.4), tip=0.5, rake=0.2,
                 tailplane=[(-3.6, 0.3), (-3.65, 2.1), (-3.9, 2.35), (-4.75, 2.3), (-4.9, 1.6), (-4.9, 0.3)], tail_y=1.75,
                 fin=[(-3.9, 1.75), (-4.6, 2.5), (-4.8, 2.6), (-4.8, 1.7)], rudder=[(-4.8, 1.3), (-4.8, 2.6), (-5.2, 2.75), (-5.6, 2.4), (-5.6, 1.7), (-5.3, 1.35)], stripes=("navy", "white", "red"),
                 mark="rfc", side=(-2.2, 1.66, 0.30, 0.26)))


def rumpler_c4():
    """Rumpler C.IV, 1917: span 12.66, length 8.41, height 3.25 m; the high two-seater no fighter could easily reach"""
    with fin("cowl"): revolve([(0.01, 0.3), (0.15, 0.24), (0.3, 0.0), (0.01, 0.0)], (2.55, 1.75, 0), "x", seg=24)
    with fin("gunmetal"):
        for k in range(6): cyl((2.1 - k * 0.2, 2.2, 0), 0.075, 0.24, "y", seg=12)
        rod((2.15, 2.15, 0.18), (1.0, 2.6, 0.22), 0.05, 10)
        revolve([(0.30, 0.02), (0.34, 0.02), (0.34, 0.06), (0.30, 0.06)], (-0.75, 2.2, 0), "y", seg=24)
        rod((-1.07, 2.24, 0), (-1.07, 2.42, 0), 0.02)
    biplane(dict(axis=1.75, prop=2.62, disc=3.0, belly=1.28, wheels=1.35, skid=-4.2, skid_y=0.6, cock_y=2.2, cockpits=(0.35, -0.75), guns=(-0.16,), cabane=2.08,
                 body=[(2.55, 1.75, 0.34, 0.32, 2.2), (1.7, 1.74, 0.46, 0.43, 3), (0.4, 1.74, 0.5, 0.46, 4), (-1.1, 1.72, 0.48, 0.42, 4.5), (-3.2, 1.7, 0.32, 0.26, 5), (-5.2, 1.7, 0.14, 0.04, 5)],
                 up=(1.95, 3.05, 12.66, 1.7), low=(1.15, 1.35, 12.1, 1.35), du=0.03, dl=0.03, sweep=0.05, cut=0.15, bays=(2.4, 4.7), tip=0.6, rake=-0.2,
                 tailplane=[(-3.6, 0.04), (-4.1, 1.2), (-4.5, 1.7), (-5.1, 1.75), (-5.3, 1.1), (-5.2, 0.04)], tail_y=1.82,
                 fin=[(-3.8, 1.8), (-4.6, 2.6), (-4.85, 2.65), (-4.85, 1.7)], rudder=[(-4.85, 1.5), (-4.85, 2.65), (-5.15, 2.75), (-5.6, 2.4), (-5.6, 1.8), (-5.3, 1.5)],
                 mark="cross", side=(-2.4, 1.7, 0.335, 0.26)))
    mgun((-0.95, 2.42, 0), (-1, 0.2, 0), 0.9)


def twin(P):
    """a twin-engined bomber: a long body, two engines between the wings, three bays, gunners fore and aft; the numbers as for biplane()"""
    fuse(P["body"])
    xu, yu, su, cu = P["up"]; xl, yl, sl, cl = P["low"]
    du, dl, sw = P.get("du", 0), P.get("dl", 0), P.get("sweep", 0)
    with fin("wing"):
        wing(xu, yu, su, cu, du, sw, P.get("tip", 0.7), P.get("rake", 0), 0)
        wing(xl, yl, sl, cl, dl, sw, P.get("tip", 0.7), P.get("rake", 0), 0, P.get("root", 0.5))
    for b in P["bays"]:
        for s in (1, -1):
            uf, ub = (xu - cu * 0.14 - sw * b, yu + du * b, s * b), (xu - cu * 0.74 - sw * b, yu + du * b, s * b)
            if b <= sl / 2 - 0.3: lf, lb = (xl - cl * 0.14 - sw * b, yl + dl * b, s * b), (xl - cl * 0.74 - sw * b, yl + dl * b, s * b)
            else:                                                               # the overhang, braced to the last strut
                q = P["bays"][-2]; lf, lb = (xl - cl * 0.14 - sw * q, yl + dl * q, s * q), (xl - cl * 0.74 - sw * q, yl + dl * q, s * q)
            with fin("strut"): rod(uf, lf, 0.05, 8); rod(ub, lb, 0.05, 8)
    ex, ey, ez, el, er = P["engine"]
    for s in (1, -1):
        with fin("gunmetal"):
            box((ex + el * 0.5, ey, s * ez), (0.1, er * 1.5, er * 1.3), 0.02)                    # the radiator
            for k in range(4): rod((ex + el * 0.2 - k * 0.22, ey + er * 0.6, s * ez), (ex + el * 0.2 - k * 0.22, ey + er * 1.25, s * ez), 0.07, 8)
        with fin("strut"):
            for dx in (0.3, -0.35):
                for q in (-0.4, 0.4): rod((ex + dx, yl + dl * ez + 0.02, s * (ez + q)), (ex + dx, ey - er * 0.5, s * (ez + q * 0.4)), 0.035, 8); rod((ex + dx, yu + du * ez, s * (ez + q)), (ex + dx, ey + er * 0.5, s * (ez + q * 0.4)), 0.035, 8)
    return xl, yl, dl


def nacelles(P):
    """both engines' cowls, moved out to their places (fuse() builds on the middle line)"""
    ex, ey, ez, el, er = P["engine"]
    for s in (1, -1):
        rs = []
        for x, yc, hy, hz, e in ((ex + el * 0.5, ey, er * 0.75, er * 0.7, 3), (ex + el * 0.25, ey, er, er * 0.9, 3), (ex - el * 0.25, ey, er * 0.9, er * 0.85, 3), (ex - el * 0.5, ey, er * 0.35, er * 0.35, 2)):
            rs.append([(x, yc + hy * math.copysign(abs(math.sin(a)) ** (2 / e), math.sin(a)), s * ez + hz * math.copysign(abs(math.cos(a)) ** (2 / e), math.cos(a)))
                       for a in (TAU * (k + 0.5) / 14 for k in range(14))])
        loft(rs, 0.0)


def wheels_pair(x, r, z, yb):
    for s in (1, -1):
        for q in (0.32, -0.32):
            with fin("rubber"): revolve([(r - 0.12, -0.07), (r - 0.03, -0.08), (r, 0), (r - 0.03, 0.08), (r - 0.12, 0.07)], (x, r, s * z + q), seg=22)
            with fin("cover"): revolve([(0.01, 0.09), (r - 0.1, 0.03), (r - 0.1, -0.03), (0.01, -0.09)], (x, r, s * z + q), seg=22)
        with fin("strut"):
            for dx in (0.5, -0.5): rod((x + dx, yb, s * z), (x, r, s * z), 0.05, 8)
            rod((x, r, s * z - 0.45), (x, r, s * z + 0.45), 0.05, 8)


def screw(x, y, z, d):
    """an engine's propeller out on the wing"""
    n = len(BM.PARTS[BM.CUR[0]]); airscrew(x, y, d)
    for o in BM.PARTS[BM.CUR[0]][n:]:
        for v in o.data.vertices: v.co.z += z
        o["prop"] = [x, y, z]


def cockpit(cx, cy, gun=0):
    with fin("leather"): revolve([(0.30, -0.04), (0.38, -0.04), (0.38, 0.04), (0.30, 0.04)], (cx, cy, 0), "y", seg=22)
    with fin("dark"): cyl((cx, cy + 0.002, 0), 0.31, 0.04, "y", seg=22)
    if gun: mgun((cx + gun * 0.3, cy + 0.3, 0), (gun, 0.2, 0), 0.9)


def gotha_g4():
    """Gotha G.IV, 1917: span 23.7, length 12.2, height 3.9 m; two Mercedes pushing, a gunner in the nose and one behind the wings"""
    P = dict(engine=(0.2, 1.95, 2.35, 2.5, 0.5), up=(1.4, 3.35, 23.7, 2.3), low=(1.1, 1.25, 21.9, 2.2), du=0.03, dl=0.035, sweep=0.06, bays=(2.35, 5.4, 8.4), tip=0.9, rake=-0.2, root=0.5,
             body=[(4.1, 1.75, 0.3, 0.28, 2.6), (3.6, 1.75, 0.56, 0.5, 3.4), (2.2, 1.76, 0.64, 0.56, 4), (0.0, 1.78, 0.64, 0.56, 4.5), (-2.6, 1.8, 0.5, 0.44, 5), (-5.4, 1.84, 0.28, 0.2, 5), (-7.5, 1.86, 0.16, 0.05, 5)])
    twin(P); nacelles(P)
    with fin("strut"):
        for s in (1, -1):
            for x in (0.9, -0.5): rod((x, 2.4, s * 0.45), (x, 3.33, s * 0.6), 0.035, 8)
    for s in (1, -1): screw(-1.2, 1.95, s * 2.35, 3.0)
    wheels_pair(0.2, 0.45, 2.35, 1.35)
    with fin("strut"): rod((-6.6, 1.7, 0), (-7.0, 1.0, 0), 0.05, 8)
    with fin("tail"): surface([(-5.7, 0.05), (-6.2, 1.6), (-6.6, 2.2), (-7.7, 2.2), (-7.9, 1.2), (-7.7, 0.05)], 2.05)
    with fin("tail"): slab([(-5.6, 2.0), (-6.9, 3.2), (-7.2, 3.25), (-7.2, 1.9)], -0.03, 0.03, 0.0)
    with fin("rudder"): slab([(-7.2, 1.75), (-7.2, 3.3), (-7.6, 3.35), (-8.1, 2.9), (-8.1, 2.1), (-7.8, 1.75)], -0.03, 0.03, 0.0)
    cockpit(3.1, 2.33, 1); cockpit(1.7, 2.41); cockpit(-1.6, 2.34, -1)
    for s in (1, -1):
        mark(0.1, 3.35 + 0.03 * 9.4 + 0.2, s * 9.4, 0.75, "cross", 1); mark(-0.4, 1.25 + 0.035 * 9 - 0.05, s * 9.0, 0.7, "cross", -1)
        mark(-4.0, 1.82, s * 0.36, 0.36, "cross", "z+" if s > 0 else "z-"); mark(-7.65, 2.5, s * 0.035, 0.28, "cross", "z+" if s > 0 else "z-")


def handley_page():
    """Handley Page O/400, 1918: span 30.5, length 19.2, height 6.7 m; two Rolls-Royce Eagles pulling, a box of a tail with two rudders"""
    P = dict(engine=(0.4, 2.7, 2.7, 2.9, 0.55), up=(1.5, 4.75, 30.5, 3.05), low=(1.5, 1.45, 21.3, 3.05), du=0.02, dl=0.04, bays=(2.7, 6.0, 9.8, 12.8), tip=0.8, rake=0.3, root=0.6,
             body=[(6.1, 2.15, 0.45, 0.5, 2.6), (5.4, 2.2, 0.8, 0.68, 3.4), (3.6, 2.25, 0.95, 0.72, 4.5), (0.0, 2.3, 0.95, 0.72, 5), (-3.6, 2.4, 0.8, 0.62, 5), (-8.0, 2.65, 0.5, 0.4, 5), (-12.2, 2.9, 0.28, 0.2, 5)])
    twin(P); nacelles(P)
    with fin("strut"):
        for s in (1, -1):
            for x in (1.0, -0.8): rod((x, 3.2, s * 0.6), (x, 4.72, s * 0.8), 0.045, 8)
    for s in (1, -1): screw(2.0, 2.7, s * 2.7, 3.4)
    wheels_pair(0.6, 0.6, 2.1, 1.5)
    with fin("strut"): rod((-11.0, 2.6, 0), (-11.5, 1.5, 0), 0.06, 8)
    for y in (2.75, 4.35):
        with fin("tail"): surface([(-10.3, 0.05), (-10.4, 2.5), (-10.7, 2.8), (-12.2, 2.8), (-12.4, 2.3), (-12.4, 0.05)], y, 0.06)
    with fin("strut"):
        for s in (1, -1):
            for z in (1.0, 2.5): rod((-10.8, 2.75, s * z), (-10.8, 4.35, s * z), 0.035, 8)
    for s in (1, -1):
        for i, c in enumerate(("navy", "white", "red")):
            with fin(c): slab([(-12.2 - i * 0.35, 2.85), (-12.2 - i * 0.35, 4.3), (-12.55 - i * 0.35, 4.3), (-12.55 - i * 0.35, 2.85)], s * 1.8 - 0.03, s * 1.8 + 0.03, 0.0)
    cockpit(5.3, 3.0, 1); cockpit(4.0, 3.2); cockpit(-2.4, 3.16, -1)
    for s in (1, -1):
        mark(-0.1, 4.75 + 0.02 * 12 + 0.27, s * 12.0, 0.95, "rfc", 1); mark(-0.2, 1.45 + 0.04 * 8.6 - 0.07, s * 8.6, 0.85, "rfc", -1)
        mark(-5.0, 2.45, s * 0.57, 0.5, "rfc", "z+" if s > 0 else "z-")


def balloon():
    """a Caquot observation balloon, 1916: 28 m of gas bag with three fat fins, a wicker basket on its ropes"""
    y0 = 17.0
    fuse([(13.5, y0, 0.4, 0.4, 2), (13.0, y0, 1.7, 1.7, 2), (11.0, y0, 3.3, 3.3, 2), (7.5, y0, 4.3, 4.3, 2), (3.0, y0, 4.4, 4.4, 2), (-3.0, y0, 3.7, 3.7, 2), (-9.0, y0, 2.3, 2.3, 2), (-12.6, y0, 1.1, 1.1, 2), (-14.0, y0, 0.3, 0.3, 2)], 18)
    for a in (math.pi * 1.5, math.pi / 6, math.pi * 5 / 6):                     # the lobes of the tail, one below and two to the sides
        ca, sa = math.cos(a), math.sin(a); rs = []
        for x, k, t in ((-4.8, 0.2, 0.2), (-7.0, 1.6, 0.9), (-10.5, 2.6, 1.2), (-13.5, 2.5, 1.1), (-15.2, 1.2, 0.4)):
            r0 = 2.6 if x > -8 else 1.8 if x > -12 else 1.0
            rs.append([(x, y0 + (r0 + k + k * math.cos(q)) * sa + t * math.sin(q) * ca, (r0 + k + k * math.cos(q)) * ca - t * math.sin(q) * sa) for q in (TAU * j / 12 for j in range(12))])
        with fin("tail"): loft(rs, 0.0)
    with fin("wood"):
        box((2.0, 0.65, 0), (1.5, 1.1, 1.2), 0.0)
        for s in (1, -1):
            box((2.0, 1.22, s * 0.6), (1.6, 0.08, 0.1), 0.0); box((2.0 + s * 0.75, 1.22, 0), (0.1, 0.08, 1.3), 0.0)
    with fin("wire"):
        for sx in (1, -1):
            for s in (1, -1):
                rod((2.0 + sx * 0.7, 1.2, s * 0.55), (2.0, 6.5, 0), 0.025, 4)
                for x in (9.0, -5.0): rod((2.0, 6.5, 0), (x, y0 - 1.6, s * (3.4 if x > 0 else 2.6)), 0.03, 4)
        rod((2.0, 6.5, 0), (2.0, 9.0, 0), 0.04, 4)

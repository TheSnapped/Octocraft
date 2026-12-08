"""Hand-built aircraft (tools/vox.py kit), from reference photographs and published dimensions, in the style of
the popular Minecraft WW2 packs (Warfare Wings, Call to Battle): clean flat paint with crisp panel lines,
national markings and codes, a see-through canopy with its frames and the pilot inside.

North American P-51D Mustang (USA, 1944): 9.83 m long, 11.28 m span, laminar-flow wing (root chord 2.65 m, tip
1.2 m, 5 degrees dihedral, straight trailing edge, rounded tips), Packard V-1650 Merlin with six exhaust stacks a
side, Hamilton Standard four-blade 3.40 m propeller, bubble canopy, belly radiator scoop, dorsal fillet, 27 in
main wheels on a 3.61 m track ahead of the wing, tail wheel. Natural metal, olive drab anti-glare panel, a red
nose band and spinner, star-and-bar insignia, squadron codes.

    python tools/ww2_planes.py
"""
import math

import numpy as np

from vox import (Kit, PX, fill, clean, vshade, bevel, rect, disc, tread, hexc, decal, area, everywhere, shade_by,
                 glassy, frames, us_star, lettering, panel_lines)

NMF = "#c4c7c6"           # natural metal
NMF_DARK = "#9a9e9e"
OD = "#55573a"
BLACK = "#1c1c1c"
RED = "#b0261f"
YELLOW = "#e0b52a"
INTERIOR = "#5f6b4a"      # interior green


def section(x, yc, hw, top, bot, n=16, e=2.2):
    pts = []
    for k in range(n):
        a = 2 * math.pi * (k + 0.5) / n
        c, s = math.cos(a), math.sin(a)
        dz = hw * math.copysign(abs(c) ** (2 / e), c)
        dy = (top if s > 0 else bot) * math.copysign(abs(s) ** (2 / e), s)
        pts.append((x, yc + dy, dz))
    return pts


def skin(seed=0, panel=0.85, base=NMF):
    """natural metal: clean, panels of slightly different sheen, crisp seams, a soft highlight on top"""
    def op(img, f):
        h, w = img.shape[:2]
        r = np.random.default_rng(seed + w + 7 * h)
        img[:] = hexc(base)
        st = max(4, int(panel * PX))
        for x0 in range(0, w, st):
            img[:, x0:x0 + st] *= 0.965 + r.random() * 0.07
            img[:, x0] *= 0.74
        if h > 4:
            img *= np.linspace(1.06, 0.95, h)[:, None, None]
    return op


def st_bottom(st, d):
    for (d0, _, _, b0), (d1, _, _, b1) in zip(st, st[1:]):
        if d0 <= d <= d1:
            return b0 + (b1 - b0) * (d - d0) / (d1 - d0)
    return st[-1][3]


def p51d():
    L, span = 9.83, 11.28
    xn = L / 2
    X = lambda d: xn - d                         # distance from the spinner tip -> model x
    yc = 1.55
    pitch = 11.5
    k = Kit("fighter_anglo_american", L)

    # ---- markings, projected onto whatever surface they fall on
    def side_star(sg):
        return decal("z", sg, us_star(X(6.45), yc + 0.04, 0.31, bars=True), 0.12)

    def codes(sg):
        # squadron codes "QP" ahead of the star, aircraft letter "A" behind it
        first, second = ("QP", "A") if sg > 0 else ("A", "QP")
        return [decal("z", sg, lettering(first, X(5.2), yc + 0.12, 0.42, BLACK, flip=sg < 0), 0.62),
                decal("z", sg, lettering(second, X(7.6), yc + 0.17, 0.36, BLACK, flip=sg < 0), 0.62)]

    anti_glare = area(OD, lambda a, b: (a > X(3.0)) & (a < X(0.95)), "y", 1, 0.3)
    nose_band = everywhere(RED, lambda x, y, z: (x > X(0.95)) & (x < X(0.72) + 0.4))

    def stain(sg):
        return shade_by("z", sg, lambda a, b: np.where((a < X(1.0)) & (a > X(3.1)) & (b > yc - 0.1) & (b < yc + 0.35),
                                                       0.6 + 0.4 * np.clip((X(1.0) - a) / 2.1, 0, 1), 1.0), 0.2)
    fus_paint = [skin(1), anti_glare, nose_band, stain(1), stain(-1), side_star(1), side_star(-1)] + codes(1) + codes(-1)

    # ---- fuselage: sixteen-sided sections, the tail sweeping up
    st = [(0.70, 0.40, 0.40, 0.44), (1.2, 0.44, 0.45, 0.5), (2.0, 0.47, 0.49, 0.54), (2.7, 0.48, 0.5, 0.56),
          (3.6, 0.49, 0.5, 0.57), (4.6, 0.46, 0.47, 0.53), (5.6, 0.40, 0.44, 0.44), (6.6, 0.32, 0.41, 0.33),
          (7.6, 0.23, 0.38, 0.22), (8.6, 0.15, 0.34, 0.12), (9.5, 0.07, 0.30, 0.03), (9.83, 0.03, 0.27, 0.0)]
    rings = [section(X(d), yc + max(0.0, d - 6.0) * 0.06, hw, top, bot) for d, hw, top, bot in st]
    k.loft(rings, {"strip": fus_paint, "*": [clean(NMF_DARK)]}, "fuselage")

    # ---- spinner and propeller ("r"): red spinner, black paddle blades with yellow tips
    with k.group("r", xn, yc, 1.9, 0.0):
        sp = [section(X(d), yc, r, r, r, n=16, e=2.0) for d, r in ((0.0, 0.02), (0.18, 0.2), (0.42, 0.33), (0.72, 0.41))]
        k.loft(sp, {"strip": [clean(RED, 5), vshade(1.18, 0.82)], "*": [clean(RED)]}, "spinner", caps=(False, True))
        R = 1.70

        def blade_paint(img, f):
            h, w = img.shape[:2]
            img[:] = hexc(BLACK)
            if f.kind in ("top", "bottom"):
                img[:] = hexc(YELLOW)
                return
            n = max(1, int(0.16 * PX))
            if h >= w:
                img[:n] = hexc(YELLOW)
            else:
                img[:, -n:] = hexc(YELLOW)
        for b in range(4):
            phi = 45 + 90 * b
            k.box(X(0.45) - 0.025, yc + 0.28, -0.15, X(0.45) + 0.025, yc + R, 0.15, [blade_paint], "blade",
                  rot=[("y", 28, (X(0.45), yc, 0)), ("x", phi, (X(0.45), yc, 0))])

    # ---- exhaust stacks, six a side
    for zz in (1, -1):
        for i in range(6):
            d = 1.05 + i * 0.19
            k.box(X(d) - 0.07, yc + 0.12, zz * 0.45 - 0.05, X(d) + 0.05, yc + 0.22, zz * 0.45 + 0.05,
                  [clean("#4f3a2c", 10 + i), bevel(1.3, 0.55)], "exhaust")

    # ---- cockpit: pilot, seat, gunsight; the see-through framed bubble
    ytop = yc + 0.5
    px_ = X(4.15)
    k.box(px_ - 0.35, yc + 0.05, -0.28, px_ + 0.1, ytop + 0.05, 0.28, [clean(INTERIOR)], "seat")
    k.box(px_ - 0.1, ytop - 0.05, -0.22, px_ + 0.18, ytop + 0.2, 0.22, [clean("#6b5a3c", 20), bevel()], "pilot_body")
    k.box(px_ - 0.06, ytop + 0.2, -0.12, px_ + 0.18, ytop + 0.44, 0.12,
          {"front": [clean("#c9a17e"), rect(0.04, 0.06, 0.2, 0.12, "#3b3f3a")], "*": [clean("#5a4630", 21)]}, "pilot_head")
    k.box(X(3.2) - 0.12, ytop - 0.02, -0.05, X(3.2), ytop + 0.12, 0.05, [clean("#222222")], "gunsight")
    cv = [section(X(d), ytop - 0.05, hw, ht, 0.02, n=12, e=2.2) for d, hw, ht in
          ((2.95, 0.14, 0.06), (3.25, 0.28, 0.4), (3.6, 0.32, 0.5), (4.2, 0.32, 0.5), (4.8, 0.26, 0.36), (5.3, 0.07, 0.04))]
    with k.glass():
        k.loft(cv, {"strip": [fill("#a9c3d0", 0.0), glassy(0.28), frames(at_u=(0.0, 0.32, 0.36))],
                    "*": [fill("#a9c3d0", 0.0), glassy(0.28)]}, "canopy")
    k.box(X(5.5) - 0.04, ytop - 0.05, -0.02, X(5.5) + 0.04, ytop + 0.36, 0.02, [clean(NMF_DARK)], "aerial_mast")
    ax0, ay0, ax1, ay1 = X(5.5), ytop + 0.34, X(9.4), yc + 1.8
    ang = math.degrees(math.atan2(ay1 - ay0, ax1 - ax0))
    ln = math.hypot(ax1 - ax0, ay1 - ay0)
    k.box(ax0, ay0 - 0.01, -0.01, ax0 + ln, ay0 + 0.01, 0.01, [clean("#2a2a2a")], "aerial_wire", rot=("z", ang, (ax0, ay0, 0)))

    # ---- belly radiator scoop
    sc = [(4.15, 0.06, 0.02), (4.45, 0.3, 0.26), (5.2, 0.33, 0.34), (6.1, 0.3, 0.3), (6.8, 0.22, 0.16), (7.3, 0.1, 0.03)]
    srings = []
    for d, hw, dep in sc:
        base = yc - st_bottom(st, d) + 0.12
        srings.append([(X(d), base, -hw), (X(d), base, hw), (X(d), base - dep, hw * 0.92), (X(d), base - dep, -hw * 0.92)])
    k.loft(srings, {"strip": [skin(20, 0.6)], "front": [clean("#1c1d1c"), rect(0.03, 0.03, -0.03, -0.03, "#454842")],
                    "*": [clean(NMF_DARK)]}, "scoop")

    # ---- wings: airfoil, rounded tips, 5 degrees dihedral; guns, markings
    def airfoil(x_le, chord, y, z, t):
        return [(x_le, y, z), (x_le - 0.05 * chord, y + 0.32 * t, z), (x_le - 0.18 * chord, y + 0.5 * t, z),
                (x_le - 0.42 * chord, y + 0.55 * t, z), (x_le - 0.75 * chord, y + 0.3 * t, z), (x_le - chord, y + 0.02, z),
                (x_le - chord, y - 0.02, z), (x_le - 0.6 * chord, y - 0.35 * t, z), (x_le - 0.25 * chord, y - 0.38 * t, z),
                (x_le - 0.05 * chord, y - 0.25 * t, z)]
    wy = yc - 0.5
    root_c, tip_c, semi = 2.65, 1.2, span / 2
    root_te = X(2.55) - root_c
    dih = math.tan(math.radians(5))

    def wing_ops(side):
        # US practice: star on top of the left wing and under the right
        return [skin(30 + side, 1.0),
                decal("y", 1 if side < 0 else -1, us_star(X(4.2), side * 3.95, 0.46, bars=False), 0.4),
                area("#7c8478", lambda a, b, s=side: (np.abs(b - s * 1.45) < 0.55) & (a > X(3.6)) & (a < X(2.6)), "y", -1, 0.3)]
    for side in (1, -1):
        zr = side * 0.42
        rw = []
        for fr, cf in ((0.0, 1.0), (0.3, None), (0.7, None), (0.92, None), (0.98, 0.62), (1.0, 0.35)):
            z = side * (0.42 + (semi - 0.42) * fr)
            c = root_c + (tip_c - root_c) * min(fr, 0.92) / 0.92 if cf is None or fr == 0 else tip_c * cf
            te = root_te - 0.05 * fr + (tip_c - c) * 0.3 * (fr > 0.95)
            t = 0.40 + (0.14 - 0.40) * fr
            rw.append(airfoil(te + c, c, wy + dih * abs(z - zr), z, t))
        tipcol = "#2e8b3a" if side > 0 else "#b0261f"
        k.loft(rw, {"strip": wing_ops(side), "*": [clean(NMF), rect(0, 0, 1, 1, tipcol)]}, "wing")
        for i in range(3):
            z = side * (2.05 + i * 0.22)
            fr = (abs(z) - 0.42) / (semi - 0.42)
            c = root_c + (tip_c - root_c) * fr / 0.92
            yz = wy + dih * abs(z - zr)
            k.box(root_te - 0.05 * fr + c - 0.05, yz - 0.03, z - 0.025, root_te + c + 0.32, yz + 0.02, z + 0.025, [clean("#2a2a2a")], "gun")
        k.box(root_te, wy - 0.16, zr - side * 0.12, root_te + root_c - 0.1, wy + 0.2, zr + side * 0.02, [skin(40)], "fillet")

    # ---- tail
    sy = yc + 0.33 + 0.24
    for side in (1, -1):
        rs = []
        for fr, c, d0 in ((0.0, 1.35, 8.35), (0.6, 1.1, 8.5), (0.88, 0.85, 8.7), (1.0, 0.5, 8.95)):
            z = side * (0.1 + 2.0 * fr)
            rs.append(airfoil(X(d0), c, sy, z, 0.1 * c + 0.04))
        k.loft(rs, {"strip": [skin(50 + side, 0.5), panel_lines(10)], "*": [clean(NMF)]}, "stabiliser")
    ft = yc + 0.38 + 0.06 * 3.3
    fin = [(X(8.45), ft - 0.05), (X(9.83), ft - 0.15), (X(9.83), yc + 1.62), (X(9.72), yc + 1.8), (X(9.5), yc + 1.88),
           (X(9.25), yc + 1.85), (X(8.95), yc + 1.6)]

    def fin_side(sg):
        return [shade_by("z", sg, lambda a, b: np.where(np.abs(a - X(9.35)) < 0.02, 0.6, 1.0)),
                decal("z", sg, lettering("414237", X(9.15), yc + 1.15, 0.2, BLACK, flip=sg < 0), 0.62)]
    k.prism_z(fin, -0.06, 0.06, {"side": [skin(60, 0.6)] + fin_side(1) + fin_side(-1), "*": [clean(NMF)]}, "fin")
    k.prism_z([(X(6.9), ft - 0.12), (X(8.6), ft - 0.08), (X(8.95), ft + 0.72), (X(8.75), ft + 0.5)], -0.05, 0.05,
              {"side": [skin(61, 0.6)], "*": [clean(NMF)]}, "dorsal_fillet")

    # ---- landing gear ("g")
    gx = X(3.0)
    rw_ = 0.345
    tail_d = 8.6
    tail_y = (gx - X(tail_d)) * math.tan(math.radians(pitch))
    hub = [disc("#1d1d1d", 0.26, "#a4a8a8", "#6d7171", 0.3, holes=5, bolts=6)]
    for side in (1, -1):
        z = side * 1.8
        top_y = wy + dih * (1.8 - 0.42)
        with k.group("g", gx, rw_, 0):
            k.box(gx - 0.05, rw_, z - 0.05, gx + 0.05, top_y, z + 0.05, [clean("#a4a8a8"), bevel()], "oleo")
            k.box(gx - 0.06, rw_ + 0.15, z - 0.07, gx + 0.06, rw_ + 0.45, z + 0.07, [clean("#d8dad8"), bevel()], "oleo_chrome")
            k.box(gx - 0.34, rw_ + 0.08, z + side * 0.07, gx + 0.27, top_y - 0.05, z + side * 0.1, [skin(70, 0.5)], "gear_door")
            k.wheel(gx, rw_, z - side * 0.1, rw_, 0.2, hub, [tread("#1d1d1d", 0.05, 0.8)], sides=18, part="main_wheel")
    xt = X(tail_d)
    with k.group("g", xt, tail_y + 0.16, 0):
        k.box(xt - 0.03, tail_y + 0.16, -0.03, xt + 0.03, yc + 0.05, 0.03, [clean("#a4a8a8")], "tail_leg")
        k.wheel(xt, tail_y + 0.16, 0.0, 0.16, 0.12, [disc("#1d1d1d", 0.35, "#a4a8a8", "#6d7171", 0.3)], [tread("#1d1d1d")],
                sides=12, part="tail_wheel")
    seat = [round(px_, 3), round(yc - 0.05, 3), 0.0]
    meta = {"label": "North American P-51D Mustang (USA)", "culture": "anglo_american", "kind": "fighter",
            "seat": seat, "crew": [seat], "pitch": pitch, "gear_x": round(gx, 3), "engine": "inline", "engines": 1,
            "aircraft": True, "span": span}
    return k.build(meta)


if __name__ == "__main__":
    m = p51d()
    print(m.name, len(m.q), "quads")

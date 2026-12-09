"""Every aircraft but the hand-tuned P-51D (tools/ww2_planes.py), built with the vox kit from published dimensions
and photographs, in the style of the popular Minecraft WW2 packs (Warfare Wings): clean flat paint over a
historically correct camouflage scheme, national insignia and unit codes, see-through framed glazing with the crew
inside, and the defensive armament each type actually carried.

One builder (plane) reads a spec per aircraft:
  L, span, fw, fh           overall length, span, fuselage max width / height (m)
  nose                      "inline" (spinner, pointed), "radial" (cowling, blunt) or "glass" (glazed bomber nose)
  wing                      position, root/tip chord, LE station, sweep, dihedral, planform, gull kink, struts
  engines                   nose and/or wing nacelles (fraction of the half-span), radial or inline
  canopy                    bubble / framed / greenhouse / open / cabin over a span of stations
  gear                      retractable (hidden in flight), fixed, spatted or trousered; tail wheel or skid
  defence                   turrets, open ring mounts, waist and beam windows, gondolas, blisters, tail guns
  stores                    bombs, rockets, cannon pods, drop tanks
  scheme                    camouflage, under-surface colour, bands, insignia, codes (ww2_paint)

    python tools/ww2_air.py [name ...]
"""
import math
import sys

import numpy as np

from vox import Kit, PX, fill, clean, vshade, bevel, disc, tread, glassy, frames, custom
import ww2_paint as wp
from ww2_paint import C, col

GUN = "#262626"


def section(x, yc, hw, top, bot, n=16, e=2.2):
    pts = []
    for k in range(n):
        a = 2 * math.pi * (k + 0.5) / n
        c, s = math.cos(a), math.sin(a)
        dz = hw * math.copysign(abs(c) ** (2 / e), c)
        dy = (top if s > 0 else bot) * math.copysign(abs(s) ** (2 / e), s)
        pts.append((x, yc + dy, dz))
    return pts


def airfoil(x_le, chord, y, z, t):
    return [(x_le, y, z), (x_le - 0.05 * chord, y + 0.32 * t, z), (x_le - 0.18 * chord, y + 0.5 * t, z),
            (x_le - 0.42 * chord, y + 0.55 * t, z), (x_le - 0.75 * chord, y + 0.3 * t, z), (x_le - chord, y + 0.02, z),
            (x_le - chord, y - 0.02, z), (x_le - 0.6 * chord, y - 0.35 * t, z), (x_le - 0.25 * chord, y - 0.38 * t, z),
            (x_le - 0.05 * chord, y - 0.25 * t, z)]


PROFILES = {
    "t": [0, .03, .08, .15, .25, .35, .45, .55, .65, .75, .85, .93, 1.0],
    "inline": dict(hw=[.30, .55, .78, .92, .98, 1.0, .96, .86, .72, .56, .40, .26, .10],
                   top=[.30, .55, .75, .86, .92, 1.0, .95, .86, .78, .70, .62, .55, .48],
                   bot=[.30, .58, .84, .95, 1.0, 1.0, .94, .80, .62, .46, .32, .20, .06]),
    "radial": dict(hw=[.86, .95, 1.0, 1.0, 1.0, .98, .92, .82, .70, .55, .40, .26, .10],
                   top=[.86, .95, 1.0, 1.0, 1.0, 1.0, .94, .86, .77, .69, .61, .54, .48],
                   bot=[.86, .95, 1.0, 1.0, 1.0, .96, .88, .75, .60, .45, .31, .20, .06]),
    "glass": dict(hw=[.25, .60, .85, .96, 1.0, 1.0, .97, .90, .78, .62, .45, .30, .12],
                  top=[.20, .55, .80, .92, 1.0, 1.0, .97, .90, .80, .70, .60, .52, .45],
                  bot=[.25, .62, .86, .96, 1.0, 1.0, .95, .85, .70, .52, .36, .22, .08]),
}


def lerp(xs, ys, x):
    return float(np.interp(x, xs, ys))


class Plane:
    def __init__(self, name, s):
        self.name, self.s = name, s
        self.L, self.span = s["L"], s["span"]
        self.fw, self.fh = s["fw"], s["fh"]
        self.xn = self.L / 2
        self.k = Kit(name, self.L)
        g = s.get("gear", {})
        self.rw = g.get("r", 0.26 + 0.016 * self.L)
        self.yc = s.get("yc", self.fh / 2 + g.get("h", self.rw * 2 + 0.2))
        prof = PROFILES[s.get("profile", s["nose"])]
        self.t = PROFILES["t"]
        self.p_hw = s.get("p_hw", prof["hw"])
        self.p_top = s.get("p_top", prof["top"])
        self.p_bot = s.get("p_bot", prof["bot"])
        self.sweep_up = s.get("upsweep", 0.22)
        self.d0 = s.get("nose_d", {"inline": min(0.75, 0.07 * self.L), "radial": 0.25, "glass": 0.0}[s["nose"]])
        self.pitch = s.get("pitch", 11.0)
        self.seats = []

    # ---- geometry helpers
    def X(self, d):
        return self.xn - d

    def fus(self, d):
        """(centre y, half width, top, bottom) of the fuselage d metres behind the nose"""
        t = np.clip((d - self.d0) / (self.L - self.d0), 0, 1)
        off = max(0.0, t - 0.5) / 0.5 * self.fh * self.sweep_up
        return (self.yc + off, lerp(self.t, self.p_hw, t) * self.fw / 2,
                lerp(self.t, self.p_top, t) * self.fh / 2, lerp(self.t, self.p_bot, t) * self.fh / 2)

    def top_y(self, d):
        c, hw, top, bot = self.fus(d)
        return c + top

    def bot_y(self, d):
        c, hw, top, bot = self.fus(d)
        return c - bot

    # ---- wing geometry: fr 0 at the root, 1 at the tip
    def wing_geo(self, w, fr):
        semi = w["semi"]
        zr = w["zr"]
        z = zr + (semi - zr) * fr
        shape = w.get("shape", "taper")
        rc, tc = w["root"], w["tip"]
        if shape == "ellipse":
            c = max(rc * math.sqrt(max(0.0, 1 - fr ** 2)), rc * 0.18)
        else:
            c = rc + (tc - rc) * min(fr, 0.94) / 0.94
            if fr > 0.94:                                   # rounded tips
                c *= 1 - ((fr - 0.94) / 0.06) ** 2 * 0.6
        if shape == "ellipse":
            x_le = self.X(w["d"]) - rc * 0.3 + c * 0.3 - 0.0
            x_le = self.X(w["d"]) - (rc - c) * 0.28
        else:
            x_le = self.X(w["d"]) - (z - zr) * math.tan(math.radians(w.get("sweep", 0.0)))
            if w.get("straight_te"):
                x_le = self.X(w["d"]) - rc + c
        y = w["y"]
        gull = w.get("gull")
        dz = z - zr
        if gull:
            gz = (semi - zr) * gull[0]
            if dz < gz:
                y += dz * math.tan(math.radians(gull[1]))
            else:
                y += gz * math.tan(math.radians(gull[1])) + (dz - gz) * math.tan(math.radians(w.get("dihedral", 5)))
        else:
            y += dz * math.tan(math.radians(w.get("dihedral", 5)))
        t = c * w.get("thick", 0.15) * (1 - 0.35 * fr)
        return x_le, c, y, z, t

    def wing_at(self, w, zabs):
        fr = np.clip((zabs - w["zr"]) / (w["semi"] - w["zr"]), 0, 1)
        return self.wing_geo(w, float(fr))


# ---------------------------------------------------------------- parts

def gun(k, x, y, z, length, yaw=180.0, pitch=0.0, r=0.022, jacket=0.0, twin=0.0, part="mg", recv=0.22):
    """a machine gun along +x before rotation: barrel, optional cooling jacket, receiver; twin: second gun offset"""
    for dz in ((-twin / 2, twin / 2) if twin else (0.0,)):
        rot = [("z", pitch, (x, y, z)), ("y", yaw, (x, y, z))]
        k.box(x, y - r, z + dz - r, x + length, y + r, z + dz + r, [clean(GUN)], part, rot=rot)
        if jacket:
            k.box(x, y - jacket, z + dz - jacket, x + length * 0.6, y + jacket, z + dz + jacket,
                  [clean("#2f2f2d"), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 3)), img[:, ::3] * 0.55))], part, rot=rot)
        k.box(x - recv, y - 0.045, z + dz - 0.035, x, y + 0.055, z + dz + 0.035, [clean("#303030"), bevel()], part, rot=rot)
        k.box(x - recv * 0.6, y + 0.055, z + dz - 0.06, x - recv * 0.2, y + 0.11, z + dz + 0.06, [clean("#3b3b35")], part + "_mag", rot=rot)


def head(k, x, y, z, helmet="#4a3a28", face="#c9a17e", goggles=True):
    k.box(x - 0.12, y - 0.18, z - 0.17, x + 0.12, y + 0.02, z + 0.17, [clean("#5d4a33"), bevel()], "crew_body")
    k.box(x - 0.1, y + 0.02, z - 0.1, x + 0.1, y + 0.24, z + 0.1,
          {"x+": [clean(face)] + ([wp.front_rect(z - 0.09, z + 0.09, y + 0.1, y + 0.15, "#3b4a52")] if goggles else []),
           "*": [clean(helmet)]}, "crew_head")


def dome(k, x, y, z, r, h, paint, part="dome", n=12, axis="y", sign=1, squash=1.0):
    """a dome (glazed turret, blister) rising along +/- axis"""
    rings = []
    steps = 5
    for i in range(steps + 1):
        t = i / steps
        rr = r * math.sqrt(max(0.0, 1 - t ** 2)) if i < steps else r * 0.05
        hh = h * t
        ring = []
        for j in range(n):
            a = 2 * math.pi * (j + 0.5) / n
            u, v = rr * math.cos(a), rr * math.sin(a) * squash
            if axis == "y":
                ring.append((x + u, y + sign * hh, z + v))
            elif axis == "z":
                ring.append((x + u, y + v, z + sign * hh))
            else:
                ring.append((x + sign * hh, y + u, z + v))
        rings.append(ring)
    k.loft(rings, paint, part, caps=(True, False))


def glazing(every=None, at_u=(), alpha=0.26, edges=True, tint="glass"):
    ops = [fill(C.get(tint, tint), 0.0), glassy(alpha), frames(every_u=every, at_u=at_u)]
    if edges:
        ops.append(frames(at_v=(0.0,)))
    return ops


def bomb(k, x, y, z, length, dia, colour="#3f4436", fins=True, part="bomb"):
    """a bomb along x, nose at +x: ogive, body, tail cone and box fins"""
    r = dia / 2
    st = [(0.0, 0.05), (0.08, 0.55), (0.2, 0.9), (0.35, 1.0), (0.62, 1.0), (0.82, 0.62), (1.0, 0.3)]
    rings = [[(x + length / 2 - length * f, y + r * s * math.sin(2 * math.pi * (j + .5) / 10), z + r * s * math.cos(2 * math.pi * (j + .5) / 10))
              for j in range(10)] for f, s in st]
    k.loft(rings, {"strip": [clean(colour), wp.band("yellow", x + length / 2 - length * 0.22, x + length / 2 - length * 0.26)], "*": [clean(colour)]}, part)
    if fins:
        xt = x - length / 2
        k.box(xt, y - r * 1.05, z - 0.01, xt + length * 0.22, y + r * 1.05, z + 0.01, [clean(colour)], part + "_fin")
        k.box(xt, y - 0.01, z - r * 1.05, xt + length * 0.22, y + 0.01, z + r * 1.05, [clean(colour)], part + "_fin")


def rocket(k, x, y, z, length=0.86, dia=0.082, part="rocket"):
    r = dia / 2
    rings = [[(x + length / 2 - length * f, y + r * s * math.sin(2 * math.pi * (j + .5) / 8), z + r * s * math.cos(2 * math.pi * (j + .5) / 8))
              for j in range(8)] for f, s in ((0, .1), (0.1, .8), (0.18, 1), (1, 1))]
    k.loft(rings, [clean("#3d4a2c")], part)
    k.box(x - length / 2, y - r * 2, z - 0.006, x - length / 2 + 0.16, y + r * 2, z + 0.006, [clean("#3d4a2c")], part + "_fin")
    k.box(x - length / 2 - 0.1, y + r, z - 0.015, x + length / 2 - 0.1, y + r + 0.04, z + 0.015, [clean(GUN)], "rail")


def pod(k, x, y, z, length, dia, colour, part="pod"):
    r = dia / 2
    st = [(0.0, 0.2), (0.12, 0.8), (0.25, 1.0), (0.8, 1.0), (1.0, 0.5)]
    rings = [[(x + length / 2 - length * f, y + r * s * math.sin(2 * math.pi * (j + .5) / 10), z + r * s * math.cos(2 * math.pi * (j + .5) / 10))
              for j in range(10)] for f, s in st]
    k.loft(rings, colour if isinstance(colour, (list, dict)) else [clean(colour)], part)


# ---------------------------------------------------------------- the builder

def plane(name, s):
    p = Plane(name, s)
    k, X = p.k, p.X
    L, yc = p.L, p.yc
    scheme = s["scheme"]
    nation = scheme["nation"]

    # wings: compute geometry first (markings and gear need it)
    wings = []
    ws = s["wing"]
    for wi, w in enumerate(ws if isinstance(ws, list) else [ws]):
        w = dict(w)
        w["semi"] = w.get("semi", p.span / 2)
        d_mid = w["d"] + w["root"] * 0.4
        c, hw, top, bot = p.fus(d_mid)
        pos = w.get("pos", "low")
        w["y"] = w.get("y", {"low": c - bot * 0.62, "mid": c - bot * 0.1, "high": c + top * 0.9, "shoulder": c + top * 0.55,
                             "upper": c + top + w.get("gap", 0.9)}[pos])
        w["zr"] = w.get("zr", 0.0 if pos in ("upper", "high") and w.get("centre", True) else hw * 0.85)
        wings.append(w)
    main = wings[0]

    # ---- the paint scheme: one list of world-space ops shared by every painted surface
    ops = scheme_ops(p, s, wings)

    # ---- fuselage (and the glazed nose)
    stations = sorted(set([p.d0] + [p.d0 + (L - p.d0) * t for t in p.t] + s.get("extra_st", [])))
    rings = [section(X(d), *p.fus(d)) for d in stations]
    gn = s.get("glass_nose", 0.0)
    if gn:
        gi = max(i for i, d in enumerate(stations) if d <= gn + 1e-6)
        if stations[gi] < gn - 1e-6:
            stations.insert(gi + 1, gn)
            rings.insert(gi + 1, section(X(gn), *p.fus(gn)))
            gi += 1
        with k.glass():
            k.loft(rings[:gi + 1], {"strip": glazing(every=0.28), "*": glazing()}, "glass_nose", caps=(True, False))
        k.loft(rings[gi:], {"strip": ops, "*": ops}, "fuselage", caps=(False, True))
        # the bomb aimer and the nose gun inside
        c, hw, top, bot = p.fus(gn * 0.5)
        head(k, X(gn * 0.6), c - bot * 0.3, 0.0)
        if s.get("nose_gun", True):
            gun(k, X(0.25), c - 0.05, 0.0, 0.55, yaw=0, jacket=0.0, r=0.02)
    else:
        k.loft(rings, {"strip": ops, "*": ops + ([engine_front(p, [(X(p.d0), p.fus(p.d0)[0], 0.0, p.fus(p.d0)[1])], s)] if s["nose"] == "radial" else [])}, "fuselage")

    # ---- nose engine: spinner / hub and propeller
    engines = []
    if s["nose"] in ("inline", "radial"):
        c, hw, top, bot = p.fus(p.d0)
        engines.append((X(0.0) if s["nose"] == "inline" else X(p.d0) + 0.05, c, 0.0, s["nose"], hw))
    for e in s.get("nacelles", []):
        engines.append(nacelle(p, e, main, ops, s))
    for i, (ex, ey, ez, kind, er) in enumerate(engines):
        propeller(p, ex, ey, ez, kind, er, s, i)

    # ---- inline engine exhausts along the nose
    if s["nose"] == "inline" and s.get("exhausts", 6):
        n = s.get("exhausts", 6)
        d1, d2 = s.get("exh_d", (p.d0 + 0.3, p.d0 + 0.3 + n * 0.17))
        for zz in (1, -1):
            for i in range(n):
                d = d1 + (d2 - d1) * i / max(1, n - 1)
                c, hw, top, bot = p.fus(d)
                ey = c + top * s.get("exh_y", 0.35)
                k.box(X(d) - 0.06, ey - 0.05, zz * hw - 0.05, X(d) + 0.05, ey + 0.05, zz * (hw + 0.06), [clean("#4b3a2d"), bevel(1.3, 0.6)], "exhaust")

    # ---- radiators and scoops
    for r in s.get("radiators", []):
        radiator(p, r, main, ops)

    # ---- canopy, cockpit, crew
    canopy(p, s, ops)

    # ---- wings
    for w in wings:
        for side in (1, -1):
            wing(p, w, side, ops, s)
        if w.get("pos") == "upper":
            biplane_struts(p, w, wings[1] if len(wings) > 1 else None, s)
    if main.get("struts"):
        braced_struts(p, main, s)

    # ---- tail
    tail(p, s, ops)

    # ---- landing gear
    gear(p, s, main, ops)

    # ---- defensive armament and stores
    for d in s.get("defence", []):
        defence(p, d, ops)
    for st in s.get("stores", []):
        stores(p, st, main)

    gx = p.gear_x
    crew = p.seats or [[round(X(L * 0.35), 3), round(yc - 0.1, 3), 0.0]]
    meta = {"label": s["label"], "culture": s["culture"], "kind": name.split("_")[0], "seat": crew[0], "crew": crew,
            "pitch": p.pitch, "gear_x": round(gx, 3),
            "engine": "radial" if s.get("engine_kind", "radial" if s["nose"] == "radial" or any(e.get("kind") == "radial" for e in s.get("nacelles", [])) else "inline") == "radial" else "inline",
            "engines": (1 if s["nose"] in ("inline", "radial") else 0) + sum(2 if e.get("pair", True) else 1 for e in s.get("nacelles", [])),
            "aircraft": True, "span": p.span}
    if s.get("siren"):
        meta["siren"] = True
    return k.build(meta, atlas_w=2048 if L > 14 else 1024)


# ---------------------------------------------------------------- scheme

def scheme_ops(p, s, wings):
    sc = s["scheme"]
    X = p.X
    L = p.L
    fw = p.fw
    ops = [fill(C.get(sc["base"], sc["base"]), 0.012, 3, 0.05)]
    upper_only = -0.25 if sc.get("under") else None
    if sc.get("splinter"):
        ops.append(wp.splinter(sc["splinter"], sc.get("splinter_size", 1.1), 7, only_upper=upper_only))
    if sc.get("camo"):
        ops.append(wp.camo(sc["camo"], sc.get("camo_scale", 2.2), sc.get("seed", 2), sc.get("cover", 0.4),
                           sc.get("edge", 0.0), only_upper=upper_only))
    if sc.get("under"):
        line = sc.get("under_line")
        ops.append(wp.under(sc["under"], -0.25, below=(lambda x: np.interp(-x + p.xn, [0, L], [p.yc - 0.05, p.yc + 0.3])) if line else None))
    if sc.get("mottle"):
        ops.append(wp.mottle(sc["mottle"], sc.get("mottle_scale", 0.4), sc.get("mottle_cover", 0.35), 5))
    ops.append(wp.weathering(0.05))
    # panel lines: fuselage frames and wing ribs, control surfaces
    fus_only = lambda P: (np.abs(P[:, 2]) < fw * 0.62)
    ops.append(wp.lines_x([X(p.d0 + (L - p.d0) * t) for t in (0.1, 0.22, 0.36, 0.5, 0.62, 0.74, 0.86)], 0.8, fus_only))
    for w in wings:
        ops.append(wing_lines(p, w))
    # bands and areas
    for b in sc.get("bands", []):
        colour, d0, d1 = b[:3]
        test = b[3] if len(b) > 3 else (lambda P: np.abs(P[:, 2]) < fw * 0.62)
        ops.append(wp.band(colour, X(d0), X(d1), test))
    for r in sc.get("regions", []):
        ops.append(wp.region(r[0], r[1]))
    ops += markings(p, s, wings)
    return ops


def wing_lines(p, w):
    zr, semi = w["zr"], w["semi"]

    def fn(P, N):
        z = np.abs(P[:, 2])
        on = (z > zr + 0.05) & (np.abs(P[:, 1] - w["y"] - (z - zr) * math.tan(math.radians(w.get("dihedral", 5)))) < 0.6 + 0.0)
        fr = np.clip((z - zr) / (semi - zr), 0, 1)
        out = np.ones(len(P))
        idx = np.nonzero(on)[0]
        if len(idx) == 0:
            return out
        xs = np.empty(len(idx))
        cs = np.empty(len(idx))
        frs = np.linspace(0, 1, 41)
        geo = [p.wing_geo(w, f) for f in frs]
        xs[:] = np.interp(fr[idx], frs, [g[0] for g in geo])
        cs[:] = np.interp(fr[idx], frs, [g[1] for g in geo])
        cf = (xs - P[idx, 0]) / np.maximum(cs, 1e-6)
        wpx = 0.7 / PX
        ail = (np.abs(cf - 0.76) * cs < wpx) & (fr[idx] > 0.55) & (fr[idx] < 0.95)
        flap = (np.abs(cf - 0.78) * cs < wpx) & (fr[idx] < 0.52) & (fr[idx] > 0.03)
        spar = (np.abs(cf - 0.3) * cs < wpx * 0.8)
        ribs = np.zeros(len(idx), bool)
        for rf in (0.18, 0.36, 0.55, 0.75, 0.95):
            ribs |= np.abs(fr[idx] - rf) * (semi - zr) < wpx
        cut = ((np.abs(fr[idx] - 0.55) * (semi - zr) < wpx) | (np.abs(fr[idx] - 0.52) * (semi - zr) < wpx)) & (cf > 0.76)
        m = ail | flap | ribs | cut
        out[idx[m]] = 0.72
        out[idx[spar & ~m]] = 0.88
        return out
    return wp.world_mul(fn)


def markings(p, s, wings):
    sc = s["scheme"]
    nat = sc["nation"]
    X = p.X
    L = p.L
    w = wings[0]
    semi = w["semi"]
    d_m = sc.get("fus_d", L * 0.66)
    cy, hw, top, bot = p.fus(d_m)
    yv = cy + sc.get("fus_dy", 0.0)
    r_f = min(top, bot) * sc.get("fus_r", 0.78)
    zw = w["zr"] + (semi - w["zr"]) * sc.get("wing_fr", 0.72)
    xw_le, cw, yw, _, _ = p.wing_at(w, zw)
    xw = xw_le - cw * 0.45
    r_w = min(cw * 0.36, 1.2)
    fus = lambda P: np.abs(P[:, 2]) < p.fw * 0.7
    wingt = lambda P: np.abs(P[:, 2]) > p.fw * 0.7
    fin_d = L - s.get("fin", {}).get("chord", L * 0.12) * 0.5
    fin_y = p.top_y(L * 0.97) + s.get("fin", {}).get("h", p.fh * 0.8) * 0.5
    above = lambda P: P[:, 1] > p.top_y(L * 0.97) + 0.08
    ops = []
    M = lambda draw, axis="z", sign=1, test=fus, facing=0.3: ops.append(wp.mark(axis, sign, draw, facing, test))

    def wing_both(draw_top, draw_bot, which=("top", "bottom"), sides=(1, -1)):
        for sd in sides:
            if "top" in which:
                M(draw_top(sd), "y", 1, lambda P, sd=sd: wingt(P) & (P[:, 2] * sd > 0), 0.3)
            if "bottom" in which:
                M(draw_bot(sd), "y", -1, lambda P, sd=sd: wingt(P) & (P[:, 2] * sd > 0), 0.3)

    if nat == "germany":
        for sg in (1, -1):
            M(wp.balkenkreuz(X(d_m), yv, r_f * 1.9), "z", sg)
            if sc.get("codes"):
                a, b = sc["codes"]
                M(wp.text(a if sg > 0 else b, X(d_m) + (1 if sg > 0 else -1) * r_f * 3.1, yv, r_f * 0.95, "black", flip=sg < 0), "z", sg)
                M(wp.text(b if sg > 0 else a, X(d_m) - (1 if sg > 0 else -1) * r_f * 3.1, yv, r_f * 0.95, "black", flip=sg < 0), "z", sg)
            if sc.get("number"):
                M(wp.text(sc["number"], X(d_m) + (1 if sg > 0 else -1) * r_f * 2.3 * 1, yv, r_f * 1.3, sc.get("number_col", "white"), "black", flip=sg < 0), "z", sg)
        wing_both(lambda sd: wp.balkenkreuz(xw, sd * zw, r_w * 2.0), lambda sd: wp.balkenkreuz(xw, sd * zw, r_w * 2.0))
        # (the tail swastika of the period is deliberately left off)
    elif nat == "ussr":
        for sg in (1, -1):
            M(wp.red_star(X(d_m), yv, r_f * 1.05), "z", sg)
            M(wp.red_star(X(fin_d), fin_y, min(0.42, s.get("fin", {}).get("h", 1) * 0.3)), "z", sg, above)
            if sc.get("number"):
                M(wp.text(sc["number"], X(L * 0.42) if sc.get("num_fwd") else X(d_m) + (1 if sg > 0 else -1) * r_f * 2.4, yv, r_f * 1.1,
                          sc.get("number_col", "white"), flip=sg < 0), "z", sg)
        wing_both(lambda sd: wp.red_star(xw, sd * zw, r_w * 1.1), lambda sd: wp.red_star(xw, sd * zw, r_w * 1.1),
                  which=sc.get("star_wings", ("bottom",)))
    elif nat in ("france", "belgium", "argentina", "italy", "sweden", "raf"):
        kind = {"raf": "raf_c1"}.get(nat, nat)
        if nat != "italy":
            for sg in (1, -1):
                M(wp.roundel(kind, X(d_m), yv, r_f), "z", sg)
        top_k = {"raf": "raf_b"}.get(nat, nat)
        bot_k = {"raf": "raf_c"}.get(nat, nat)
        wing_both(lambda sd: wp.roundel(top_k, xw, sd * zw, r_w), lambda sd: wp.roundel(bot_k, xw, sd * zw, r_w))
        if nat == "france":
            for sg in (1, -1):
                M(wp.stripes(X(L - 0.32), fin_y, 0.6, s.get("fin", {}).get("h", 1.2) * 0.95, ["fr_red", "white", "fr_blue"]), "z", sg, above)
        if nat == "argentina":
            for sg in (1, -1):
                M(wp.stripes(X(L - 0.3), fin_y, 0.56, s.get("fin", {}).get("h", 1.2) * 0.9, ["ar_blue", "white", "ar_blue"]), "z", sg, above)
        if nat == "raf":
            for sg in (1, -1):
                M(wp.stripes(X(fin_d) + 0.1, fin_y - 0.05, 0.42, 0.55, ["raf_blue", "white", "raf_red"]), "z", sg, above)
        if nat == "italy":
            for sg in (1, -1):
                M(wp.cross(X(L - 0.3), fin_y, 0.52, s.get("fin", {}).get("h", 1.2) * 0.85, 0.12), "z", sg, above)
        if sc.get("codes"):
            a, b = sc["codes"]
            for sg in (1, -1):
                # squadron letters ahead of the roundel on the left side, behind it on the right (and the reverse)
                fwd, aft = (a, b) if sg < 0 else (b, a)
                M(wp.text(fwd, X(d_m) + r_f * 2.3, yv, r_f * 1.05, sc.get("code_col", "#c9c9c0"), flip=sg < 0), "z", sg)
                M(wp.text(aft, X(d_m) - r_f * 2.1, yv, r_f * 1.05, sc.get("code_col", "#c9c9c0"), flip=sg < 0), "z", sg)
        if sc.get("number"):
            for sg in (1, -1):
                M(wp.text(sc["number"], X(L * 0.45), yv, r_f * 0.9, sc.get("number_col", "black"), flip=sg < 0), "z", sg)
    elif nat == "netherlands":
        for sg in (1, -1):
            M(wp.triangle_nl(X(d_m), yv, r_f * 0.95), "z", sg)
            M(wp.triangle_nl(X(fin_d), fin_y, 0.32), "z", sg, above)
        wing_both(lambda sd: wp.triangle_nl(xw, sd * zw, r_w * 0.9), lambda sd: wp.triangle_nl(xw, sd * zw, r_w * 0.9))
        if sc.get("number"):
            for sg in (1, -1):
                M(wp.text(sc["number"], X(L * 0.45), yv, r_f * 0.9, "black", flip=sg < 0), "z", sg)
    elif nat == "japan":
        for sg in (1, -1):
            M(wp.hinomaru(X(d_m), yv, r_f * 0.95, border=sc.get("border", True)), "z", sg)
            if sc.get("tail_code"):
                M(wp.text(sc["tail_code"], X(fin_d) + 0.1, fin_y, 0.18, sc.get("code_col", "white"), flip=sg < 0), "z", sg, above)
        wing_both(lambda sd: wp.hinomaru(xw, sd * zw, r_w, border=False), lambda sd: wp.hinomaru(xw, sd * zw, r_w, border=False))
    elif nat == "usa":
        for sg in (1, -1):
            M(wp.us_insignia(X(d_m), yv, r_f * 0.85, bars=True), "z", sg)
            if sc.get("codes"):
                a, b = sc["codes"]
                fwd, aft = (b, a) if sg > 0 else (a, b)
                M(wp.text(fwd, X(d_m) + r_f * 2.7, yv, r_f * 1.05, sc.get("code_col", "white"), flip=sg < 0), "z", sg)
                M(wp.text(aft, X(d_m) - r_f * 2.6, yv, r_f * 1.05, sc.get("code_col", "white"), flip=sg < 0), "z", sg)
            if sc.get("serial"):
                M(wp.text(sc["serial"], X(fin_d) + 0.05, fin_y - 0.1, 0.2, sc.get("serial_col", "yellow"), flip=sg < 0), "z", sg, above)
        M(wp.us_insignia(xw, -zw, r_w, bars=True), "y", 1, lambda P: wingt(P) & (P[:, 2] < 0))
        M(wp.us_insignia(xw, zw, r_w, bars=True), "y", -1, lambda P: wingt(P) & (P[:, 2] > 0))
    for extra in sc.get("marks", []):
        ops.append(extra(p, wings))
    return ops


# ---------------------------------------------------------------- engines

def engine_front(p, centres, s):
    """the face of a radial cowling: dark interior, cylinder heads with their fins, the crankcase"""
    n_cyl = s.get("cylinders", 9)
    cowl = col(s["scheme"].get("cowl", s["scheme"]["base"]))

    def fn(P, N):
        rgb = np.zeros((len(P), 3), np.float32)
        m = np.zeros(len(P), bool)
        for x, y, z, r in centres:
            on = (N[:, 0] > 0.6) & (np.abs(P[:, 0] - x) < 0.3)
            dy, dz = P[:, 1] - y, P[:, 2] - z
            rr = np.hypot(dy, dz) / max(r, 1e-6)
            ang = np.arctan2(dy, dz)
            ring = on & (rr > 0.8)
            inner = on & (rr <= 0.8)
            rgb[ring] = cowl
            rgb[inner] = col("#1e1f1e")
            cyl = inner & (rr > 0.38) & (rr < 0.76) & (np.cos(ang * n_cyl) > 0.15)
            fins = cyl & ((rr * 30).astype(int) % 2 == 0)
            rgb[cyl] = col("#6e6d68")
            rgb[fins] = col("#4a4a46")
            case = inner & (rr < 0.36)
            rgb[case] = col("#5b5c58")
            rgb[inner & (rr < 0.12)] = col("#2b2b2a")
            m |= ring | inner
        return rgb, m
    return wp.world(fn)


def nacelle(p, e, w, ops, s):
    """a wing nacelle: radial or inline, from ahead of the wing to past the trailing edge"""
    k, X = p.k, p.X
    z0 = e["fr"] * w["semi"]
    out = []
    for side in ((1, -1) if e.get("pair", True) else (e.get("side", 1),)):
        z = side * z0
        x_le, c, y, _, t = p.wing_at(w, abs(z))
        ny = y + e.get("dy", 0.0)
        r = e["r"]
        x0 = x_le + e.get("ahead", 1.2)
        ln = e.get("len", c * 1.2 + e.get("ahead", 1.2))
        kind = e.get("kind", "radial")
        if kind == "radial":
            prof = [(0.0, 0.92), (0.08, 1.0), (0.3, 1.0), (0.55, 0.92), (0.8, 0.6), (1.0, 0.18)]
        else:
            prof = [(0.0, 0.35), (0.06, 0.7), (0.15, 0.95), (0.35, 1.0), (0.6, 0.9), (0.85, 0.55), (1.0, 0.15)]
        rings = [section(x0 - ln * f, ny + (0.0 if f < 0.5 else -(f - 0.5) * r * 0.3), r * sc, r * sc * 1.05, r * sc * 1.1, 14)
                 for f, sc in prof]
        cap = [engine_front(p, [(x0, ny, z, r * prof[0][1])], s)] if kind == "radial" else []
        # sections are built round the centre line: shift them out to z
        rings = [[(a, b, cc + z) for a, b, cc in ring] for ring in rings]
        k.loft(rings, {"strip": ops, "*": ops + cap}, "nacelle")
        if kind == "inline" and e.get("exhausts", True):
            for zz in (1, -1):
                for i in range(6):
                    xx = x0 - 0.35 - i * 0.16
                    k.box(xx - 0.05, ny + r * 0.25, z + zz * r * 0.92 - 0.04, xx + 0.05, ny + r * 0.38, z + zz * (r * 0.92 + 0.05),
                          [clean("#4b3a2d"), bevel(1.3, 0.6)], "exhaust")
        if kind == "radial" and e.get("collector", False):
            pass
        if e.get("radiator"):
            k.box(x0 - 0.4, ny - r * 1.25, z - r * 0.5, x0 - 0.05, ny - r * 0.7, z + r * 0.5,
                  {"x+": [clean("#1c1d1c"), wp.front_rect(z - r * 0.45, z + r * 0.45, ny - r * 1.2, ny - r * 0.75, "#3a3c38")], "*": ops}, "radiator")
        out_e = (x0 + (0.1 if kind == "inline" else 0.05), ny, z, kind, r)
        out.append(out_e)
        p.__dict__.setdefault("nacelles", []).append((x0, ny, z, r, ln))
    for o in out[1:]:
        propeller(p, *o, s, 99)
    return out[0]


def propeller(p, x, y, z, kind, er, s, idx):
    k = p.k
    pr = s.get("prop", {})
    blades = pr.get("blades", 3)
    R = pr.get("r", 1.5)
    bcol = col(pr.get("blade", "black"))
    tip = pr.get("tip")
    tipc = col(tip) if tip else None
    spin = pr.get("spinner", s["scheme"].get("spinner", "black"))
    sp_len = pr.get("spinner_len", 0.7 if kind == "inline" else 0.45)
    sp_r = pr.get("spinner_r", er * 0.75 if kind == "inline" else min(er * 0.38, 0.32))
    stripes = pr.get("stripes")

    def blade_paint(img, f):
        h, w = img.shape[:2]
        img[:] = bcol
        n = max(1, int(0.14 * PX))
        if tipc is not None:
            if f.kind in ("top", "bottom"):
                img[:] = tipc
                return
            if h >= w:
                img[:n] = tipc
            else:
                img[:, -n:] = tipc
    with k.group("r", x, y, 1.9, z):
        if pr.get("hub_only"):
            k.box(x - 0.22, y - 0.12, z - 0.12, x + 0.05, y + 0.12, z + 0.12, [clean("#3a3a38"), bevel()], "hub")
        else:
            sp = [section(x - sp_len * (1 - f) + 0.0, y, sp_r * sc, sp_r * sc, sp_r * sc, n=14, e=2.0)
                  for f, sc in ((1.0, 0.05), (0.8, 0.5), (0.5, 0.85), (0.0, 1.0))]
            sp = [[(a + sp_len * 0.0, b, c + z) for a, b, c in ring] for ring in sp]
            # shift the spinner so its tip is at x
            dx = x - max(pt[0] for pt in sp[0])
            sp = [[(a + dx, b, c) for a, b, c in ring] for ring in sp]
            sp_ops = [clean(C.get(spin, spin)), vshade(1.15, 0.85)]
            if stripes:
                sc_ = col(stripes)

                def spiral(P, N, x=x, y=y, z=z):
                    ang = np.arctan2(P[:, 1] - y, P[:, 2] - z)
                    ph = (ang / (2 * math.pi) + (x - P[:, 0]) / 0.35) % 1.0
                    return sc_, ph < 0.18
                sp_ops.append(wp.world(spiral))
            k.loft(sp, sp_ops, "spinner", caps=(False, True))
        xb = x - sp_len * 0.45 if not pr.get("hub_only") else x - 0.08
        for b in range(blades):
            phi = 360.0 * b / blades + 15
            k.box(xb - 0.028, y + sp_r * 0.6, z - 0.13, xb + 0.028, y + R, z + 0.13, [blade_paint], "blade",
                  rot=[("y", 25, (xb, y, z)), ("x", phi, (xb, y, z))])


def radiator(p, r, w, ops):
    k, X = p.k, p.X
    kind = r[0]
    dark = col("#1c1d1c")
    if kind in ("chin", "belly"):
        d0, d1, wd, h = r[1:5]
        dm = (d0 + d1) / 2
        rings = []
        for f, sc in ((0.0, 0.6), (0.2, 1.0), (0.7, 1.0), (1.0, 0.5)):
            d = d0 + (d1 - d0) * f
            c, hw, top, bot = p.fus(d)
            base = c - bot * 0.75
            rings.append([(X(d), base, -wd / 2 * sc), (X(d), base, wd / 2 * sc), (X(d), base - h * sc, wd / 2 * sc * 0.9), (X(d), base - h * sc, -wd / 2 * sc * 0.9)])
        k.loft(rings, {"strip": ops, "front": [clean("#1c1d1c"), wp.front_rect(-wd / 2, wd / 2, -9, 99, None, 0.8)], "*": ops}, "radiator")
    elif kind == "wing":                                 # under-wing radiators (Bf 109, Spitfire)
        fr, wd, h = r[1:4]
        for side in (1, -1):
            z = side * (w["zr"] + (w["semi"] - w["zr"]) * fr)
            x_le, c, y, _, t = p.wing_at(w, abs(z))
            x0 = x_le - c * 0.3
            k.box(x0 - c * 0.42, y - t * 0.35 - h, z - wd / 2, x0, y - t * 0.3, z + wd / 2,
                  {"x+": [clean("#1c1d1c"), wp.front_rect(z - wd / 2 + 0.03, z + wd / 2 - 0.03, -9, 99, None, 0.7)], "*": ops}, "radiator")
    elif kind == "vokes":                                # the tropical air filter under a Spitfire's nose
        d0, d1, wd, h = r[1:5]
        c, hw, top, bot = p.fus(d0)
        base = c - bot * 0.8
        k.box(X(d1), base - h, -wd / 2, X(d0), base + 0.05, wd / 2, {"x+": [clean("#1c1d1c")], "*": ops}, "vokes_filter")


# ---------------------------------------------------------------- canopy and cockpit

def canopy(p, s, ops):
    k, X = p.k, p.X
    cs = s.get("canopy", {})
    typ = cs.get("type", "framed")
    d0, d1 = cs.get("d", (p.L * 0.3, p.L * 0.45))
    h = cs.get("h", p.fh * 0.32)
    wf = cs.get("w", 0.62)
    pilots = cs.get("crew", 1)
    if typ in ("open", "open2"):
        for i in range(pilots):
            dc = d0 + (d1 - d0) * (i + 0.5) / pilots
            c, hw, top, bot = p.fus(dc)
            yt = c + top
            k.box(X(dc) + 0.25, yt - 0.02, -hw * 0.45, X(dc) + 0.3, yt + 0.22, hw * 0.45,
                  {"*": [fill(C["glass"], 0), glassy(0.3), frames(at_u=(0.0,), at_v=(0.0,))]}, "windscreen") if False else None
            with k.glass():
                k.box(X(dc) + 0.3, yt - 0.02, -hw * 0.42, X(dc) + 0.34, yt + 0.24, hw * 0.42, [fill(C["glass"], 0), glassy(0.3), frames(at_v=(0.0,))], "windscreen")
            k.box(X(dc) - 0.32, yt - 0.02, -hw * 0.6, X(dc) + 0.3, yt + 0.01, hw * 0.6, [clean("#1d1d1b")], "cockpit_rim")
            head(k, X(dc), yt + 0.05, 0.0, helmet="#4a3a28")
            p.seats.append([round(X(dc), 3), round(c - 0.25, 3), 0.0])
        return
    stations = {"bubble": [(0.0, 0.25, 0.1), (0.15, 0.85, 0.85), (0.35, 1.0, 1.0), (0.7, 1.0, 1.0), (0.88, 0.8, 0.65), (1.0, 0.2, 0.08)],
                "framed": [(0.0, 0.3, 0.1), (0.2, 0.92, 0.85), (0.4, 1.0, 1.0), (0.75, 0.96, 0.95), (1.0, 0.75, 0.55)],
                "greenhouse": [(0.0, 0.4, 0.15), (0.1, 0.95, 0.9), (0.3, 1.0, 1.0), (0.8, 1.0, 1.0), (1.0, 0.7, 0.4)],
                "cabin": [(0.0, 0.8, 0.5), (0.12, 1.0, 1.0), (0.85, 1.0, 1.0), (1.0, 0.9, 0.9)]}[typ]
    rings = []
    for f, sw, sh in stations:
        d = d0 + (d1 - d0) * f
        c, hw, top, bot = p.fus(d)
        yb = c + top * (0.55 if typ != "cabin" else 0.2)
        hh = (c + top - yb) + h * sh
        rings.append(section(X(d), yb, hw * wf * sw if typ != "cabin" else hw * cs.get("bulge", 0.98) * sw, hh, 0.02, n=12, e=2.4 if typ != "cabin" else 3.5))
    every = {"bubble": None, "framed": 0.3, "greenhouse": 0.32, "cabin": 0.38}[typ]
    with k.glass():
        k.loft(rings, {"strip": glazing(every=every, at_u=(0.0, (d1 - d0) * stations[1][0]), edges=typ != "bubble"),
                       "*": glazing(edges=False)}, "canopy")
    # crew under the glass
    for i in range(pilots):
        dc = d0 + (d1 - d0) * (0.32 + 0.5 * i / max(1, pilots)) if pilots > 1 else d0 + (d1 - d0) * 0.42
        c, hw, top, bot = p.fus(dc)
        zc = cs.get("offset", 0.0)
        if pilots == 2 and cs.get("side_by_side"):
            zc = (-0.32, 0.32)[i]
            dc = d0 + (d1 - d0) * 0.42
        head(k, X(dc), c + top * 0.25 if typ == "cabin" else c + top + 0.04, zc)
        p.seats.append([round(X(dc), 3), round(c - 0.2, 3), round(zc, 3)])
    if cs.get("mast", True) and typ in ("bubble", "framed"):
        c, hw, top, bot = p.fus(d1 + 0.5)
        k.box(X(d1 + 0.5) - 0.03, c + top - 0.03, -0.02, X(d1 + 0.5) + 0.03, c + top + 0.32, 0.02, [clean("#3a3a38")], "aerial_mast")


# ---------------------------------------------------------------- wings, tail, struts

def wing(p, w, side, ops, s):
    k = p.k
    frs = [0.0, 0.15, 0.3, 0.45, 0.6, 0.75, 0.88, 0.94, 0.98, 1.0]
    rings = []
    for fr in frs:
        x_le, c, y, z, t = p.wing_geo(w, fr)
        rings.append(airfoil(x_le, c, y, side * z, t))
    tipcol = None
    if w.get("nav", True):
        tipcol = "#2e8b3a" if side > 0 else "#b0261f"
    k.loft(rings, {"strip": ops, "*": ops + ([wp.region(tipcol, lambda P, N: np.abs(P[:, 2]) > w["semi"] * 0.99)] if tipcol else [])},
           "wing", caps=(w.get("zr", 0) > 0.05 or w.get("pos") not in ("upper", "high"), True))
    # wing guns: barrels from the leading edge
    for gz, ln, rr in w.get("guns", []):
        x_le, c, y, z, t = p.wing_at(w, gz)
        k.box(x_le - 0.1, y - 0.025, side * gz - rr, x_le + ln, y + 0.025, side * gz + rr, [clean(GUN)], "wing_gun")
    # landing light, pitot
    if side == -1 and w.get("pitot", True) and w.get("pos") != "upper":
        x_le, c, y, z, t = p.wing_at(w, w["semi"] * 0.8)
        k.box(x_le - 0.1, y - t * 0.4 - 0.02, -z - 0.012, x_le + 0.35, y - t * 0.4 + 0.012, -z + 0.012, [clean("#9a9e9e")], "pitot")
    # slats (Storch, Bf 109)
    if w.get("slats"):
        f0, f1 = w["slats"]
        rings = []
        for fr in np.linspace(f0, f1, 4):
            x_le, c, y, z, t = p.wing_geo(w, fr)
            rings.append([(x_le + 0.08, y + t * 0.2, side * z), (x_le + 0.02, y + t * 0.55, side * z), (x_le - c * 0.12, y + t * 0.5, side * z), (x_le - 0.04, y + t * 0.05, side * z)])
        k.loft(rings, ops, "slat")


def tail(p, s, ops):
    k, X = p.k, p.X
    L = p.L
    tl = s.get("tail", {})
    st_span = tl.get("span", p.span * 0.34)
    st_c = tl.get("chord", L * 0.14)
    d_st = tl.get("d", L - st_c * 1.05)
    c, hw, top, bot = p.fus(d_st + st_c * 0.4)
    sy = tl.get("y", c + top * tl.get("y_frac", 0.2))
    for side in (1, -1):
        rs = []
        for fr, cf, dd in ((0.0, 1.0, 0.0), (0.5, 0.88, 0.06), (0.85, 0.7, 0.14), (0.97, 0.45, 0.3), (1.0, 0.22, 0.45)):
            z = side * (hw * 0.3 + (st_span / 2 - hw * 0.3) * fr)
            cc = st_c * cf
            x_le = X(d_st) - st_c * dd * tl.get("sweep", 1.0)
            rs.append(airfoil(x_le, cc, sy + abs(z) * math.tan(math.radians(tl.get("dihedral", 0))), z, cc * 0.1 + 0.03))
        k.loft(rs, {"strip": ops + [stab_lines(p, X(d_st), st_c)], "*": ops}, "stabiliser")
    fin = s.get("fin", {})
    fh = fin.get("h", p.fh * 0.8)
    fc = fin.get("chord", L * 0.12)
    ft = p.top_y(L * 0.97)
    twin = fin.get("twin")
    if not twin:
        d_le = fin.get("d", L - fc)
        top_c = fin.get("top", fc * 0.45)
        rake = fin.get("rake", fc * 0.45)
        r_ = fin.get("round", 0.35)
        x0, x1 = X(d_le), X(L - 0.02)
        xt0, xt1 = X(d_le + rake), X(d_le + rake + top_c)
        yb, yt = p.top_y(d_le) - 0.08, ft + fh
        poly = [(x0, yb), (x1, ft - 0.12), (x1, yt - fh * 0.3), (xt1 + (x1 - xt1) * 0.4, yt - fh * 0.06), (xt1 * 0.5 + xt0 * 0.5, yt), (xt0, yt - fh * r_ * 0.4)]
        poly = convex(poly)
        k.prism_z(poly, -fin.get("t", 0.07), fin.get("t", 0.07), {"*": ops + [rudder_line(X(L - fin.get("rudder", fc * 0.38)), ft)]}, "fin")
        if fin.get("dorsal"):
            dd = fin["dorsal"]
            k.prism_z(convex([(X(dd), p.top_y(dd) - 0.05), (X(d_le + 0.2), p.top_y(d_le) - 0.05), (X(d_le + rake * 0.7), ft + fh * 0.55), (X(d_le), ft + fh * 0.15)]),
                      -0.06, 0.06, ops, "dorsal_fin")
        if fin.get("ventral"):
            k.prism_z(convex([(X(L - fc * 0.9), p.bot_y(L * 0.95) + 0.05), (X(L - 0.05), p.bot_y(L * 0.98) + 0.05), (X(L - 0.1), p.bot_y(L * 0.97) - fin["ventral"])]),
                      -0.05, 0.05, ops, "ventral_fin")
    else:
        zt = st_span / 2 * twin
        for side in (1, -1):
            z = side * zt
            xf = X(d_st) - st_c * 0.05
            hh = fh
            up, dn = hh * fin.get("above", 0.72), hh * (1 - fin.get("above", 0.72))
            poly = convex([(xf + 0.05, sy - dn * 0.7), (xf - fc * 0.15, sy - dn), (xf - fc * 0.85, sy - dn), (xf - fc, sy - dn * 0.4),
                           (xf - fc, sy + up * 0.75), (xf - fc * 0.75, sy + up), (xf - fc * 0.25, sy + up * 0.95), (xf + 0.02, sy + up * 0.5)])
            k.prism_z(poly, z - 0.06, z + 0.06, {"*": ops + [rudder_line(xf - fc * 0.62, sy - dn)]}, "fin")


def convex(poly):
    from combat import hull2d
    return hull2d(poly)


def rudder_line(x, y_min):
    def fn(P, N):
        return np.where((np.abs(P[:, 0] - x) < 0.7 / PX) & (P[:, 1] > y_min), 0.66, 1.0)
    return wp.world_mul(fn)


def stab_lines(p, x_le, c):
    def fn(P, N):
        return np.where(np.abs((x_le - P[:, 0]) - c * 0.62) < 0.7 / PX, 0.7, 1.0)
    return wp.world_mul(fn)


def strut(k, a, b, r=0.035, paint=None, part="strut"):
    """a streamlined strut between two points"""
    a, b = np.asarray(a, float), np.asarray(b, float)
    d = b - a
    ln = np.linalg.norm(d)
    if ln < 1e-6:
        return
    n = 6
    u = d / ln
    ref = np.array([1.0, 0, 0]) if abs(u[0]) < 0.9 else np.array([0, 1.0, 0])
    v1 = np.cross(u, ref)
    v1 /= np.linalg.norm(v1)
    v2 = np.cross(u, v1)
    rings = []
    for e in (a, b):
        rings.append([tuple(e + v1 * r * 2.2 * math.cos(2 * math.pi * j / n) * 0.5 + v2 * r * math.sin(2 * math.pi * j / n)) for j in range(n)])
    k.loft(rings, paint or [clean("#5a5a55")], part)


def wire(k, a, b):
    strut(k, a, b, 0.008, [clean("#2a2a28")], "bracing_wire")


def biplane_struts(p, upper, lower, s):
    k, X = p.k, p.X
    ps = s.get("strut_paint") or [clean(C.get(s["scheme"]["base"], s["scheme"]["base"]))]
    if lower is None:
        return
    for side in (1, -1):
        for fr in s.get("bays", (0.55,)):
            zu = upper["zr"] + (upper["semi"] - upper["zr"]) * fr
            xu, cu, yu, _, tu = p.wing_at(upper, zu)
            xl, cl, yl, _, tl_ = p.wing_at(lower, zu)
            # an N strut: front and rear posts, a diagonal
            fa, fb = (xu - cu * 0.15, yu - tu * 0.3, side * zu), (xl - cl * 0.15, yl + tl_ * 0.4, side * zu)
            ra, rb = (xu - cu * 0.72, yu - tu * 0.3, side * zu), (xl - cl * 0.72, yl + tl_ * 0.4, side * zu)
            strut(k, fa, fb, 0.03, ps)
            strut(k, ra, rb, 0.03, ps)
            strut(k, fa, rb, 0.022, ps)
            # flying and landing wires
            c, hw, top, bot = p.fus(upper["d"] + cu * 0.3)
            wire(k, (xu - cu * 0.2, yu, side * zu * 0.97), (xl - cl * 0.2, yl, side * hw * 0.9))
            wire(k, (xl - cl * 0.2, yl, side * zu * 0.97), (xu - cu * 0.2, yu, side * hw * 1.6))
        # cabane struts from the fuselage to the centre section
        c, hw, top, bot = p.fus(upper["d"] + upper["root"] * 0.3)
        xu, cu, yu, _, tu = p.wing_at(upper, 0.35)
        for dx in (-0.15, -0.65):
            strut(k, (xu + dx * cu * 0.5 - 0.1, yu - tu * 0.3, side * 0.35), (xu + dx * cu * 0.5 - 0.2, c + top * 0.7, side * hw * 0.7), 0.028, ps)


def braced_struts(p, w, s):
    """the struts under a braced high wing (Storch, Cub, Lysander): from the lower fuselage to mid-span"""
    k, X = p.k, p.X
    ps = [clean(C.get(s["scheme"]["base"], s["scheme"]["base"]))]
    fr = w.get("struts")
    for side in (1, -1):
        z = w["zr"] + (w["semi"] - w["zr"]) * fr
        x_le, c, y, _, t = p.wing_at(w, z)
        d = w["d"] + w["root"] * 0.3
        cy, hw, top, bot = p.fus(d)
        base = (X(d) - 0.2, cy - bot * 0.6, side * hw * 0.9)
        strut(k, base, (x_le - c * 0.2, y - t * 0.4, side * z), 0.04, ps)
        strut(k, base, (x_le - c * 0.7, y - t * 0.4, side * z * 0.98), 0.04, ps)
        # jury strut
        mid = np.array(base) * 0.45 + np.array((x_le - c * 0.2, y, side * z)) * 0.55
        strut(k, mid, (mid[0] - 0.05, y - t * 0.4, side * z * 0.55), 0.02, ps)


# ---------------------------------------------------------------- landing gear

def gear(p, s, w, ops):
    k, X = p.k, p.X
    g = s.get("gear", {})
    typ = g.get("type", "retract")
    rw = p.rw
    d_g = g.get("d", w["d"] + w["root"] * 0.05)
    gx = X(d_g)
    p.gear_x = gx
    track = g.get("track", p.span * 0.3)
    zs = [z for _, _, z, _, _ in p.__dict__.get("nacelles", [])] if g.get("nacelle") else [track / 2, -track / 2]
    if g.get("nacelle") and len(zs) > 2:                 # four engines: the legs are in the inboard pair only
        inner = min(abs(z) for z in zs)
        zs = [z for z in zs if abs(abs(z) - inner) < 0.01]
    tyre = [tread(C["tyre"], 0.05, 0.8)]
    hub = [disc(C["tyre"], 0.28, C.get(g.get("hub", "#8c8f8c"), g.get("hub", "#8c8f8c")), "#5d605d", 0.3, holes=g.get("holes", 5), bolts=6)]
    for z in zs:
        x_le, c, y, _, t = p.wing_at(w, abs(z))
        top_y = y - t * 0.3
        if g.get("nacelle"):
            ny = [n for n in p.nacelles if abs(n[2] - z) < 0.01]
            if ny:
                top_y = ny[0][1] - ny[0][3] * 0.8
        wc = z - math.copysign(0.0, z)
        # each leg folds about its own hinge at the top: value = how it goes (see RETRACT)
        ctx = k.group("g", gx, top_y, g.get("retract", 3 if g.get("nacelle") else 1), z) if typ == "retract" else _null()
        with ctx:
            ww = g.get("width", 0.2 + rw * 0.25)
            if typ in ("retract", "fixed"):
                k.box(gx - 0.05, rw, z - 0.05, gx + 0.05, top_y, z + 0.05, [clean("#8c8f8c"), bevel()], "oleo")
                k.box(gx - 0.065, rw + 0.12, z - 0.065, gx + 0.065, rw + 0.12 + min(0.5, (top_y - rw) * 0.4), z + 0.065, [clean("#d3d5d3"), bevel()], "oleo_chrome")
                if typ == "retract" and g.get("doors", True):
                    sd = 1 if z > 0 else -1
                    k.box(gx - rw * 0.9, rw + 0.1, z + sd * (ww / 2 + 0.03), gx + rw * 0.8, top_y - 0.05, z + sd * (ww / 2 + 0.06), ops, "gear_door")
                if typ == "fixed" and g.get("v_strut"):
                    strut(k, (gx + 0.4, top_y + 0.05, z * 0.25), (gx, rw, z), 0.03, [clean("#5a5a55")])
                    strut(k, (gx - 0.4, top_y + 0.05, z * 0.25), (gx, rw, z), 0.03, [clean("#5a5a55")])
                    strut(k, (gx, rw, z), (gx, rw, -z * 0.02), 0.025, [clean("#5a5a55")])
                k.wheel(gx, rw, z, rw, ww, hub, tyre, sides=18, part="main_wheel")
            else:                                      # spats / trousers
                spat(k, gx, rw, z, rw, ww, top_y, ops, typ == "trousers")
    # tail wheel or skid
    d_t = g.get("tail_d", p.L * 0.9)
    xt = X(d_t)
    tr = g.get("tail_r", max(0.09, rw * 0.45))
    tail_y = (gx - xt) * math.tan(math.radians(p.pitch))
    ty = p.bot_y(d_t)
    if g.get("skid"):
        k.box(xt - 0.35, tail_y, -0.03, xt + 0.05, tail_y + 0.06, 0.03, [clean("#3a3a38")], "tail_skid", rot=("z", -15, (xt, tail_y, 0)))
        strut(k, (xt, tail_y + 0.03, 0), (xt + 0.1, ty + 0.05, 0), 0.03, [clean("#3a3a38")])
        return
    ctx = k.group("g", xt, ty + 0.05, 3, 0) if g.get("tail_retract", typ == "retract") else _null()
    with ctx:
        k.box(xt - 0.03, tail_y + tr, -0.03, xt + 0.03, ty + 0.05, 0.03, [clean("#8c8f8c")], "tail_leg")
        k.wheel(xt, tail_y + tr, 0.0, tr, tr * 0.7, [disc(C["tyre"], 0.35, "#8c8f8c", "#5d605d", 0.3)], [tread(C["tyre"])], sides=12, part="tail_wheel")


def spat(k, x, y, z, r, w, top_y, ops, trousers):
    """a streamlined wheel spat (and the trouser fairing over the leg)"""
    rings = []
    for f, sc in ((-1.3, 0.1), (-1.05, 0.62), (-0.6, 0.95), (0.0, 1.0), (0.8, 0.8), (1.6, 0.25)):
        cx = x - f * r * 1.05 * -1
        hw = (w * 0.5 + 0.06) * sc
        hh = r * 1.12 * sc
        rings.append(section(x - f * r, y + r * 0.08, hw, hh, hh * 0.9, n=12, e=2.2))
    rings = [[(a, b, c + z) for a, b, c in ring] for ring in rings]
    k.loft(rings, {"strip": ops, "*": ops}, "spat")
    # the tyre showing under the spat
    k.box(x - r * 0.5, 0.0, z - w * 0.4, x + r * 0.5, y * 0.3, z + w * 0.4, [clean(C["tyre"])], "tyre_bottom")
    lr = []
    for yy, sc in ((y + r * 0.8, 1.0 if trousers else 0.55), (top_y, 0.75 if trousers else 0.45)):
        lr.append(section(x + 0.02, yy, 0.07 * sc + 0.03, 0.0001, 0.0001, n=8)[:0] or
                  [(x + r * 0.55 * sc * math.cos(2 * math.pi * j / 10), yy, z + 0.08 * sc * math.sin(2 * math.pi * j / 10)) for j in range(10)])
    k.loft(lr, {"strip": ops, "*": ops}, "leg_fairing")


class _null:
    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False


# ---------------------------------------------------------------- defensive armament

def defence(p, d, ops):
    """one gun position: (kind, station from the nose, options)"""
    k, X = p.k, p.X
    kind, dd = d[0], d[1]
    o = d[2] if len(d) > 2 else {}
    c, hw, top, bot = p.fus(dd)
    x = X(dd)
    gl = o.get("guns", 1)
    tw = 0.14 if gl == 2 else 0.0
    cal = o.get("cal", 0.022)
    ln = o.get("len", 1.0)
    if kind == "turret_top":                  # powered dorsal turret (B-17 Sperry, Lancaster FN.50, LeO 451)
        y = c + top - 0.02
        r = o.get("r", 0.5)
        k.prism_y([(x + r * math.cos(a), r * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 13)[:-1]], y - 0.05, y + 0.12,
                  [clean("#3d3f3a"), bevel()], "turret_ring")
        with k.glass():
            dome(k, x, y + 0.12, 0.0, r * 0.92, r * o.get("h", 0.85), glazing(every=0.22), "turret_dome")
        head(k, x - 0.05, y + 0.05, 0.0, goggles=False)
        gun(k, x + r * 0.5, y + r * 0.45, 0.0, ln, yaw=o.get("yaw", 0), pitch=o.get("pitch", 10), r=cal, twin=tw * 1.6)
        p.seats.append([round(x, 3), round(y - 0.5, 3), 0.0])
    elif kind == "ring":                      # open gunner's position with a flexible MG on a ring or scarff mount
        y = c + top - 0.02
        r = o.get("r", 0.38)
        k.prism_y([(x + r * math.cos(a), r * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 11)[:-1]], y - 0.01, y + 0.05,
                  [clean("#2b2b29"), bevel()], "gun_ring")
        head(k, x - 0.05, y + 0.12, 0.0)
        gun(k, x - 0.25, y + 0.25, 0.0, ln, yaw=180, pitch=o.get("pitch", 18), r=cal, twin=tw, jacket=o.get("jacket", 0.0))
        if o.get("shield"):
            k.box(x - 0.15, y + 0.05, -0.25, x - 0.12, y + 0.35, 0.25, ops, "gun_shield")
        p.seats.append([round(x, 3), round(y - 0.4, 3), 0.0])
    elif kind == "rear_cockpit":              # the gunner at the back of a long canopy, the gun out of the opening
        y = c + top
        gun(k, x - 0.1, y + 0.1, 0.0, ln, yaw=180, pitch=o.get("pitch", 15), r=cal, twin=tw, jacket=o.get("jacket", 0.0))
    elif kind == "ball":                      # Sperry ball turret
        y = c - bot - o.get("r", 0.55) * 0.55
        r = o.get("r", 0.55)
        rings = [[(x + r * s_ * math.cos(2 * math.pi * j / 12), y + r * math.cos(math.pi * t), r * s_ * math.sin(2 * math.pi * j / 12)) for j in range(12)]
                 for t, s_ in ((0.0, 0.05), (0.2, 0.59), (0.4, 0.95), (0.6, 0.95), (0.8, 0.59), (1.0, 0.05))]
        k.loft(rings, {"strip": [clean("#4b4e48"), wp.region("#5d7486", lambda P, N, x=x, y=y: (P[:, 0] > x + r * 0.45) & (np.abs(P[:, 1] - y) < r * 0.3))], "*": [clean("#4b4e48")]}, "ball_turret")
        k.box(x - 0.08, y + r * 0.6, -0.08, x + 0.08, c - bot + 0.05, 0.08, [clean("#3d3f3a")], "ball_mount")
        gun(k, x + r * 0.6, y + 0.0, 0.0, ln, yaw=o.get("yaw", 200), pitch=-12, r=cal, twin=0.3)
    elif kind == "chin":                      # Bendix chin turret (B-17G)
        y = c - bot * 0.75
        r = o.get("r", 0.42)
        with k.glass() if False else _null():
            dome(k, x, y, 0.0, r, r * 0.75, [clean("#4b4e48"), bevel()], "chin_turret", axis="y", sign=-1)
        gun(k, x + r * 0.4, y - r * 0.4, 0.0, ln, yaw=0, pitch=-5, r=cal, twin=0.32)
    elif kind == "tail":                      # tail gun position or turret at the end of the fuselage
        xt = X(p.L) + o.get("x_in", 0.3)
        cy, _, tp, bt = p.fus(p.L * 0.98)
        y = o.get("y", cy)
        r = o.get("r", 0.35)
        with k.glass():
            dome(k, xt, y, 0.0, r, r * 1.2, glazing(every=0.18), "tail_turret", axis="x", sign=-1)
        head(k, xt + 0.25, y - 0.12, 0.0, goggles=False)
        gun(k, xt - r * 0.8, y, 0.0, ln, yaw=180, pitch=o.get("pitch", 0), r=cal, twin=o.get("spread", tw * 1.2))
        if gl == 4:
            gun(k, xt - r * 0.8, y - 0.16, 0.0, ln, yaw=180, pitch=0, r=cal, twin=0.22)
            gun(k, xt - r * 0.8, y + 0.16, 0.0, ln, yaw=180, pitch=0, r=cal, twin=0.22)
    elif kind == "stinger":                   # a cannon in the tail cone (G4M)
        xt = X(p.L) + 0.25
        cy = p.fus(p.L * 0.98)[0]
        with k.glass():
            dome(k, xt, cy, 0.0, 0.32, 0.55, glazing(every=0.15), "tail_cone", axis="x", sign=-1)
        gun(k, xt - 0.4, cy, 0.0, 0.9, yaw=180, r=0.035)
    elif kind == "nose_turret":               # FN.5 (Lancaster) or the Martin's nose turret
        xn = X(dd)
        y = c + o.get("dy", 0.0)
        r = o.get("r", 0.5)
        with k.glass():
            dome(k, xn, y, 0.0, r, r * 0.9, glazing(every=0.2), "nose_turret", axis="x", sign=1)
        gun(k, xn + r * 0.5, y, 0.0, ln, yaw=0, r=cal, twin=tw * 1.3)
    elif kind in ("waist", "beam"):           # waist / beam windows with a gun out of each side
        y0, y1 = c - bot * 0.1, c + top * 0.55
        for sg in (1, -1):
            xx = x + (o.get("stagger", 0.0) * sg)
            p.k.box(xx - o.get("w", 0.35), y0, sg * (hw * 0.9) - 0.01, xx + o.get("w", 0.35), y1, sg * (hw * 0.9) + 0.01,
                    [clean("#151615")], "waist_window") if False else None
            gun(k, xx, (y0 + y1) / 2, sg * hw * 0.85, ln, yaw=-90 * sg, pitch=5, r=cal, jacket=o.get("jacket", 0.0))
        ops.append(wp.side_rect(x - o.get("w", 0.35) - abs(o.get("stagger", 0)), x + o.get("w", 0.35) + abs(o.get("stagger", 0)), y0, y1, "#151615", facing=0.55))
    elif kind == "blister":                   # glazed blisters on the sides (G4M, Fokker T.V)
        y = c + top * 0.3
        for sg in (1, -1):
            with k.glass():
                dome(k, x, y, sg * hw * 0.8, o.get("r", 0.35), o.get("r", 0.35) * 0.8, glazing(every=0.2), "blister", axis="z", sign=sg)
            gun(k, x, y, sg * (hw + 0.2), ln * 0.8, yaw=-90 * sg, pitch=5, r=cal)
    elif kind == "gondola":                   # ventral gondola with a rear MG (He 111 "Bola", SM.79)
        ln_g = o.get("len", 2.0)
        wd = o.get("w", 0.8)
        h = o.get("h", 0.45)
        rings = []
        for f, sc in ((0.0, 0.2), (0.15, 0.9), (0.6, 1.0), (1.0, 0.85)):
            dd2 = dd + ln_g * f
            cc, hww, tp, bt = p.fus(dd2)
            base = cc - bt * 0.8
            rings.append([(X(dd2), base, -wd / 2 * sc), (X(dd2), base, wd / 2 * sc), (X(dd2), base - h * sc, wd / 2 * sc * 0.85), (X(dd2), base - h * sc, -wd / 2 * sc * 0.85)])
        k.loft(rings, {"strip": ops, "back": [clean("#151615")], "*": ops}, "gondola")
        cc, hww, tp, bt = p.fus(dd + ln_g)
        gun(k, X(dd + ln_g) + 0.2, cc - bt * 0.8 - h * 0.5, 0.0, o.get("gun_len", 0.9), yaw=180, pitch=-8, r=cal, twin=tw)
        if o.get("glass_front"):
            ops.append(wp.front_rect(-wd / 2, wd / 2, c - bot - h, c - bot, "#3e5260", facing=0.4))
    elif kind == "ventral_hatch":             # a gun firing back and down through a hatch
        y = c - bot
        ops.append(wp.region("#151615", lambda P, N, x=x, y=y: (np.abs(P[:, 0] - (x - 0.35)) < 0.4) & (np.abs(P[:, 2]) < 0.25) & (N[:, 1] < -0.6)))
        gun(k, x, y - 0.05, 0.0, ln, yaw=180, pitch=-20, r=cal)
    elif kind == "hump_front":                # a fixed gun firing forward from the dorsal hump (SM.79)
        y = c + top + o.get("dy", 0.25)
        gun(k, x, y, 0.0, ln, yaw=0, r=cal)
    elif kind == "hump":                      # the SM.79's "gobbo": a long dorsal fairing behind the cockpit
        ln_h = o.get("len", 2.2)
        h = o.get("h", 0.4)
        rings = []
        for f, sc, hs in ((0.0, 0.5, 0.1), (0.2, 0.9, 0.9), (0.75, 1.0, 1.0), (1.0, 0.9, 0.85)):
            dd2 = dd + ln_h * f
            cc, hww, tp, bt = p.fus(dd2)
            rings.append(section(X(dd2), cc + tp * 0.6, hww * 0.55 * sc, tp * 0.4 + h * hs, 0.02, 12))
        k.loft(rings, {"strip": ops, "back": [clean("#151615")], "*": ops}, "hump")
        cc, hww, tp, bt = p.fus(dd + ln_h)
        head(k, X(dd + ln_h) + 0.3, cc + tp + h * 0.3, 0.0)
        gun(k, X(dd + ln_h) + 0.15, cc + tp + h * 0.7, 0.0, o.get("gun_len", 0.9), yaw=180, pitch=12, r=cal)
    elif kind == "cheek":                     # cheek guns through the nose windows (B-17G)
        for sg in (1, -1):
            xx = x + (0.25 if sg > 0 else -0.25)
            gun(k, xx, c + 0.05, sg * hw * 0.9, ln * 0.8, yaw=-60 * sg, r=cal)
        ops.append(wp.side_rect(x - 0.45, x + 0.45, c - 0.1, c + 0.25, "#3e5260", facing=0.5))
    elif kind == "nose_fixed":                # fixed forward guns in the nose or cowling
        for zz in o.get("z", (0.12, -0.12)):
            gun(k, x, c + top * o.get("y", 0.7), zz, ln, yaw=0, r=cal, recv=0.0001)
    elif kind == "radio":                     # the B-17's radio-room gun (open hatch on top)
        y = c + top
        ops.append(wp.region("#151615", lambda P, N, x=x: (np.abs(P[:, 0] - x) < 0.35) & (np.abs(P[:, 2]) < 0.25) & (N[:, 1] > 0.6)))
        gun(k, x - 0.1, y + 0.08, 0.0, ln, yaw=180, pitch=25, r=cal)


def stores(p, st, w):
    k, X = p.k, p.X
    kind = st[0]
    if kind == "bomb_centre":                 # on the centreline crutch (Ju 87's SC 500, Saab 17)
        ln, dia, d = st[1], st[2], st[3]
        c, hw, top, bot = p.fus(d)
        y = c - bot - dia / 2 - 0.08
        bomb(k, X(d), y, 0.0, ln, dia, st[4] if len(st) > 4 else "#3f4436")
        k.box(X(d) - 0.2, y + dia / 2, -0.05, X(d) + 0.2, c - bot + 0.05, 0.05, [clean("#3a3a38")], "crutch")
    elif kind == "bombs_wing":                # bombs on wing racks: (frs, length, dia)
        frs, ln, dia = st[1], st[2], st[3]
        for side in (1, -1):
            for fr in frs:
                z = w["zr"] + (w["semi"] - w["zr"]) * fr
                x_le, c, y, _, t = p.wing_at(w, z)
                xb = x_le - c * 0.4
                yb = y - t * 0.4 - dia / 2 - 0.08
                bomb(k, xb, yb, side * z, ln, dia, st[4] if len(st) > 4 else "#3f4436")
                k.box(xb - 0.15, yb + dia / 2, side * z - 0.04, xb + 0.15, y - t * 0.3, side * z + 0.04, [clean("#3a3a38")], "rack")
    elif kind == "rockets":                   # rails under the outer wings (Il-2's RS-82)
        frs = st[1]
        for side in (1, -1):
            for fr in frs:
                z = w["zr"] + (w["semi"] - w["zr"]) * fr
                x_le, c, y, _, t = p.wing_at(w, z)
                rocket(k, x_le - c * 0.35, y - t * 0.4 - 0.1, side * z)
    elif kind == "cannon_pod":                # Hurricane IID's 40 mm Vickers S, Il-2's VYa
        fr, ln, dia, barrel = st[1], st[2], st[3], st[4]
        for side in (1, -1):
            z = w["zr"] + (w["semi"] - w["zr"]) * fr
            x_le, c, y, _, t = p.wing_at(w, z)
            xp = x_le - c * 0.35
            yp = y - t * 0.4 - dia / 2 - 0.03
            pod(k, xp, yp, side * z, ln, dia, [clean(st[5] if len(st) > 5 else "#55573a")])
            k.box(xp + ln / 2 - 0.05, yp - 0.03, side * z - 0.03, xp + ln / 2 + barrel, yp + 0.03, side * z + 0.03, [clean(GUN)], "cannon")
    elif kind == "drop_tank":
        d, ln, dia = st[1], st[2], st[3]
        c, hw, top, bot = p.fus(d)
        pod(k, X(d), c - bot - dia / 2 - 0.1, 0.0, ln, dia, [clean(st[4] if len(st) > 4 else "#8c8e8a")], "drop_tank")
        k.box(X(d) - 0.2, c - bot - 0.12, -0.04, X(d) + 0.2, c - bot + 0.05, 0.04, [clean("#3a3a38")], "rack")
    elif kind == "dive_brakes":               # the Ju 87's slatted dive brakes under the wings
        f0, f1 = st[1], st[2]
        for side in (1, -1):
            pts = []
            for fr in (f0, f1):
                z = w["zr"] + (w["semi"] - w["zr"]) * fr
                x_le, c, y, _, t = p.wing_at(w, z)
                pts.append((x_le - c * 0.2, y - t * 0.4, side * z))
            (xa, ya, za), (xb, yb, zb) = pts
            for dy in (0.06, 0.13):
                strut(k, (xa, ya - dy, za), (xb, yb - dy, zb), 0.02, [clean("#3a3a38")], "dive_brake")
    elif kind == "siren":                     # Jericho trumpet on the gear leg
        z = st[1]
        gx = p.gear_x
        k.box(gx + 0.05, 0.75, z - 0.08, gx + 0.25, 0.9, z + 0.08, [clean("#3c3f33"), bevel()], "siren")
        rings = [[(gx + 0.25, 0.83 + 0.08 * math.sin(2 * math.pi * j / 8), z + 0.08 * math.cos(2 * math.pi * j / 8)) for j in range(8)],
                 [(gx + 0.33, 0.83 + 0.11 * math.sin(2 * math.pi * j / 8), z + 0.11 * math.cos(2 * math.pi * j / 8)) for j in range(8)]]
        k.loft(rings, [clean("#3c3f33")], "siren_prop")


# ---------------------------------------------------------------- the aircraft, one spec each

def sch(nation, base, **kw):
    kw.update(nation=nation, base=base)
    return kw


GER_UNDER_YELLOW = lambda p, wings: wp.region("rlm04", lambda P, N: (np.abs(P[:, 2]) > wings[0]["semi"] * 0.82) & (N[:, 1] < -0.3))

SPECS = {
    # ------------------------------------------------------------ close air support
    "cas_central_european": dict(
        label="Junkers Ju 87 D-1 Stuka (Germany)", culture="central_european", L=11.5, span=13.8, fw=1.1, fh=1.55,
        nose="inline", pitch=13, exhausts=6, exh_y=0.25, siren=True,
        wing=dict(pos="low", d=3.4, root=2.35, tip=1.3, dihedral=8, gull=(0.3, -12), sweep=2, thick=0.16,
                  guns=[(2.4, 0.25, 0.02)]),
        prop=dict(blades=3, r=1.7, blade="rlm70", spinner="rlm70", spinner_len=0.6),
        radiators=[("chin", 0.9, 2.2, 0.9, 0.42)],
        canopy=dict(type="greenhouse", d=(3.6, 6.1), h=0.42, w=0.68, crew=2),
        fin=dict(h=1.35, chord=1.45, top=0.85, rake=0.45, rudder=0.6), tail=dict(span=4.9, chord=1.2, y_frac=0.3),
        gear=dict(type="trousers", d=3.3, track=3.0, r=0.36, h=0.72, tail_d=10.6, tail_retract=False),
        defence=[("rear_cockpit", 5.8, dict(guns=2, len=0.75, pitch=15))],
        stores=[("bomb_centre", 2.0, 0.5, 4.2, "#3b4134"), ("bombs_wing", (0.42,), 1.1, 0.2), ("dive_brakes", 0.45, 0.85),
                ("siren", 1.5)],
        scheme=sch("germany", "rlm71", splinter=["rlm70"], under="rlm65", codes=("S2", "AC"),
                   bands=[("rlm04", 7.4, 8.0)], marks=[GER_UNDER_YELLOW], fus_d=7.0, cowl="rlm70")),
    "cas_eastern_european": dict(
        label="Ilyushin Il-2M3 Sturmovik (USSR)", culture="eastern_european", L=11.6, span=14.6, fw=1.2, fh=1.5,
        nose="inline", pitch=12, exhausts=6, exh_y=0.3,
        wing=dict(pos="low", d=3.5, root=2.9, tip=1.25, dihedral=4, sweep=8, thick=0.15,
                  guns=[(2.4, 0.95, 0.03), (2.7, 0.3, 0.02)]),
        prop=dict(blades=3, r=1.8, spinner="sov_red", spinner_len=0.7),
        radiators=[("belly", 3.6, 5.4, 0.7, 0.28)],
        canopy=dict(type="framed", d=(3.6, 6.3), h=0.42, w=0.6, crew=2),
        fin=dict(h=1.3, chord=1.5, top=0.9, rake=0.6), tail=dict(span=4.6, chord=1.3, y_frac=0.25),
        gear=dict(type="retract", d=3.4, track=3.5, r=0.42, h=0.9, tail_d=10.6),
        defence=[("rear_cockpit", 6.0, dict(guns=1, len=1.2, cal=0.03, pitch=18))],
        stores=[("rockets", (0.55, 0.62, 0.69, 0.76)), ("bombs_wing", (0.3,), 0.9, 0.22)],
        scheme=sch("ussr", "amt4", camo=["amt6"], camo_scale=2.6, under="amt7", number="17", fus_d=7.6)),
    "cas_french": dict(
        label="Breguet 693 AB.2 (France)", culture="french", L=9.67, span=15.37, fw=1.2, fh=1.6, nose="glass", glass_nose=1.0,
        nose_gun=True, pitch=12, upsweep=0.15,
        wing=dict(pos="mid", d=2.7, root=2.9, tip=1.3, dihedral=5, sweep=4, thick=0.15),
        nacelles=[dict(fr=0.3, r=0.55, ahead=1.4, kind="radial", dy=-0.05)],
        prop=dict(blades=3, r=1.4, spinner="fr_khaki"),
        canopy=dict(type="framed", d=(1.4, 3.4), h=0.35, w=0.6, crew=1),
        fin=dict(twin=1.0, h=1.6, chord=1.1, above=0.75), tail=dict(span=5.0, chord=1.3, y_frac=0.4),
        gear=dict(type="retract", nacelle=True, d=2.8, r=0.42, h=1.0, tail_d=9.0),
        defence=[("rear_cockpit", 4.6, dict(len=0.9)), ("ventral_hatch", 5.2, dict(len=0.8))],
        scheme=sch("france", "fr_khaki", camo=["fr_brown", "fr_bluegrey"], camo_scale=2.4, under="fr_lightgrey", number="42", fus_d=6.4)),
    "cas_low_countries": dict(
        label="Fokker C.X (Netherlands)", culture="low_countries", L=9.2, span=12.0, fw=1.0, fh=1.35, nose="inline", pitch=12,
        exhausts=6, exh_y=0.4,
        wing=[dict(pos="upper", d=2.3, root=1.65, tip=1.4, dihedral=2, sweep=6, gap=0.85, zr=0.0, thick=0.12),
              dict(pos="low", d=2.6, root=1.45, tip=1.2, dihedral=3, sweep=6, semi=5.2, thick=0.11)],
        bays=(0.62,),
        prop=dict(blades=2, r=1.55, blade="#6b4a2c", spinner="nl_khaki"),
        radiators=[("chin", 1.0, 2.0, 0.6, 0.35)],
        canopy=dict(type="open", d=(3.0, 5.0), crew=2),
        fin=dict(h=1.2, chord=1.1, top=0.7, rake=0.4), tail=dict(span=3.6, chord=0.95, y_frac=0.35),
        gear=dict(type="spats", d=2.3, track=2.4, r=0.38, h=0.75, tail_d=8.6, skid=True),
        defence=[("ring", 4.6, dict(len=0.8, jacket=0.04))],
        stores=[("bombs_wing", (0.35, 0.5), 0.8, 0.16)],
        scheme=sch("netherlands", "nl_khaki", camo=["nl_brown", "nl_green"], camo_scale=2.0, number="712", fus_d=5.9)),
    "cas_mediterranean": dict(
        label="Breda Ba.65bis (Italy)", culture="mediterranean", L=9.3, span=12.1, fw=1.15, fh=1.5, nose="radial", pitch=12,
        cylinders=14,
        wing=dict(pos="low", d=2.5, root=2.4, tip=1.2, dihedral=5, sweep=3, thick=0.15, guns=[(2.0, 0.35, 0.025), (2.4, 0.3, 0.02)]),
        prop=dict(blades=3, r=1.5, spinner="it_sand"),
        canopy=dict(type="framed", d=(3.0, 4.6), h=0.4, w=0.6, crew=1),
        fin=dict(h=1.25, chord=1.2, top=0.7, rake=0.45), tail=dict(span=3.8, chord=1.1, y_frac=0.25),
        gear=dict(type="retract", d=2.6, track=3.4, r=0.38, h=0.85, tail_d=8.8),
        defence=[("turret_top", 5.0, dict(r=0.42, h=0.7, len=0.8, yaw=180, pitch=10))],
        stores=[("bomb_centre", 1.2, 0.3, 3.4)],
        scheme=sch("italy", "it_sand", mottle="it_green", mottle_scale=0.35, under="it_grey",
                   bands=[("white", 6.4, 6.8)], number="159-6", fus_d=6.0, cowl="it_sand")),
    "cas_anglo_american": dict(
        label="Republic P-47D-30 Thunderbolt (USA)", culture="anglo_american", L=11.0, span=12.4, fw=1.3, fh=1.8, nose="radial",
        pitch=11, cylinders=18,
        p_hw=[.86, .96, 1.0, 1.0, 1.0, .98, .9, .8, .68, .54, .40, .26, .10],
        p_bot=[.86, .96, 1.0, 1.04, 1.06, 1.04, .94, .80, .62, .46, .32, .20, .06],
        wing=dict(pos="low", d=3.0, root=2.6, tip=1.3, dihedral=5, shape="ellipse", thick=0.15,
                  guns=[(2.35, 0.35, 0.02), (2.55, 0.35, 0.02), (2.75, 0.35, 0.02), (2.95, 0.35, 0.02)]),
        prop=dict(blades=4, r=1.83, blade="black", tip="yellow", spinner="white", spinner_r=0.3),
        canopy=dict(type="bubble", d=(3.6, 5.5), h=0.5, w=0.55),
        fin=dict(h=1.45, chord=1.6, top=0.85, rake=0.55, dorsal=7.4), tail=dict(span=4.4, chord=1.3, y_frac=0.2),
        gear=dict(type="retract", d=3.0, track=4.6, r=0.45, h=1.0, tail_d=10.4),
        stores=[("bombs_wing", (0.38,), 1.4, 0.36), ("drop_tank", 4.4, 2.6, 0.62), ("rockets", (0.55, 0.62, 0.69))],
        scheme=sch("usa", "od_air", under="neutral_grey", codes=("2Z", "K"), serial="428473", fus_d=7.2, cowl="white",
                   regions=[("white", lambda P, N: (P[:, 0] > 5.5 - 0.62 - 0.4) & (np.abs(P[:, 2]) < 0.8))],
                   bands=[("white", 9.0, 9.3, lambda P: np.abs(P[:, 2]) < 2.4)])),
    "cas_east_asian": dict(
        label="Mitsubishi Ki-51 'Sonia' (Japan)", culture="east_asian", L=9.2, span=12.1, fw=1.15, fh=1.45, nose="radial", pitch=12,
        cylinders=14,
        wing=dict(pos="low", d=2.6, root=2.3, tip=1.15, dihedral=6, sweep=4, thick=0.15, guns=[(1.8, 0.25, 0.02)]),
        prop=dict(blades=3, r=1.45, blade="#6b4a2c", spinner="#6b4a2c"),
        canopy=dict(type="greenhouse", d=(2.8, 5.2), h=0.4, w=0.66, crew=2),
        fin=dict(h=1.2, chord=1.2, top=0.7, rake=0.45), tail=dict(span=3.8, chord=1.1, y_frac=0.25),
        gear=dict(type="spats", d=2.5, track=2.6, r=0.36, h=0.75, tail_d=8.7, tail_retract=False),
        defence=[("rear_cockpit", 5.0, dict(len=0.8))],
        stores=[("bombs_wing", (0.35,), 0.9, 0.22)],
        scheme=sch("japan", "ija_green", under="it_grey", fus_d=6.4, tail_code="27",
                   marks=[lambda p, wings: wp.region("ija_yellow", lambda P, N: ija_le(p, wings[0], P))])),
    "cas_nordic": dict(
        label="Saab B 17A (Sweden)", culture="nordic", L=9.8, span=13.7, fw=1.15, fh=1.5, nose="radial", pitch=11, cylinders=9,
        wing=dict(pos="low", d=2.8, root=2.5, tip=1.2, dihedral=6, sweep=5, thick=0.15, guns=[(1.6, 0.3, 0.02)]),
        prop=dict(blades=3, r=1.5, spinner="se_green"),
        canopy=dict(type="greenhouse", d=(3.0, 5.4), h=0.42, w=0.64, crew=2),
        fin=dict(h=1.3, chord=1.3, top=0.75, rake=0.5), tail=dict(span=4.0, chord=1.2, y_frac=0.25),
        gear=dict(type="trousers", d=2.6, track=3.0, r=0.38, h=0.8, tail_d=9.2, tail_retract=False),
        defence=[("rear_cockpit", 5.2, dict(len=0.8))],
        stores=[("bomb_centre", 1.6, 0.4, 3.6)],
        scheme=sch("sweden", "se_green", under="se_lightblue", number="7", fus_d=6.4, number_col="white")),
    "cas_north_african": dict(
        label="Hawker Hurricane IID (Britain, Western Desert)", culture="north_african", L=9.84, span=12.19, fw=1.05, fh=1.6,
        nose="inline", pitch=12, exhausts=6, exh_y=0.3,
        wing=dict(pos="low", d=2.9, root=2.5, tip=1.3, dihedral=6, sweep=3, thick=0.17, straight_te=False,
                  guns=[(2.2, 0.3, 0.018)]),
        prop=dict(blades=3, r=1.7, blade="black", tip="yellow", spinner="black"),
        radiators=[("belly", 4.0, 5.6, 0.75, 0.36)],
        canopy=dict(type="framed", d=(3.7, 5.3), h=0.42, w=0.58),
        fin=dict(h=1.35, chord=1.3, top=0.7, rake=0.45, round=0.6), tail=dict(span=3.7, chord=1.25, y_frac=0.25),
        gear=dict(type="retract", d=3.0, track=2.3, r=0.38, h=0.9, tail_d=9.4, tail_retract=False),
        stores=[("cannon_pod", 0.36, 1.9, 0.26, 0.9)],
        scheme=sch("raf", "middle_stone", camo=["dark_earth"], camo_scale=2.4, cover=0.45, under="azure", codes=("JV", "Z"),
                   code_col="white", fus_d=6.4)),
    "cas_south_american": dict(
        label="Northrop 8A-2 (Argentina)", culture="south_american", L=9.65, span=14.55, fw=1.15, fh=1.5, nose="radial", pitch=11,
        cylinders=9,
        wing=dict(pos="low", d=2.6, root=2.9, tip=1.2, dihedral=6, sweep=8, straight_te=True, thick=0.15, guns=[(1.8, 0.3, 0.02), (2.1, 0.3, 0.02)]),
        prop=dict(blades=3, r=1.5, spinner="aluminium", blade="aluminium"),
        canopy=dict(type="greenhouse", d=(2.9, 5.6), h=0.42, w=0.64, crew=2),
        fin=dict(h=1.3, chord=1.3, top=0.7, rake=0.55), tail=dict(span=4.0, chord=1.2, y_frac=0.25),
        gear=dict(type="trousers", d=2.6, track=2.8, r=0.38, h=0.85, tail_d=9.2, tail_retract=False),
        defence=[("rear_cockpit", 5.4, dict(len=0.8))],
        stores=[("bombs_wing", (0.3, 0.42), 0.8, 0.18)],
        scheme=sch("argentina", "aluminium", number="A-27", fus_d=6.3)),

    # ------------------------------------------------------------ fighters
    "fighter_central_european": dict(
        label="Messerschmitt Bf 109 G-6 (Germany)", culture="central_european", L=9.0, span=9.92, fw=0.95, fh=1.35, nose="inline",
        pitch=12, exhausts=6, exh_y=0.0,
        wing=dict(pos="low", d=2.5, root=2.0, tip=1.05, dihedral=6.5, sweep=3, thick=0.14, slats=(0.55, 0.92)),
        prop=dict(blades=3, r=1.5, blade="rlm70", spinner="rlm70", stripes="white"),
        radiators=[("wing", 0.18, 0.55, 0.16), ("chin", 0.9, 1.6, 0.5, 0.2)],
        canopy=dict(type="framed", d=(2.95, 4.25), h=0.3, w=0.62),
        fin=dict(h=1.1, chord=1.0, top=0.65, rake=0.3, round=0.6), tail=dict(span=3.0, chord=0.85, y_frac=0.45),
        gear=dict(type="retract", d=2.6, track=2.06, r=0.33, h=0.8, tail_d=8.4, tail_retract=False),
        defence=[("nose_fixed", 1.6, dict(len=0.4, cal=0.018, z=(0.12, -0.12)))],
        scheme=sch("germany", "rlm75", splinter=["rlm74"], splinter_size=1.0, under="rlm76", mottle="rlm74",
                   bands=[("rlm04", 7.2, 7.6), ("rlm04", 0.6, 1.9, lambda P: P[:, 1] < 1.3)], marks=[GER_UNDER_YELLOW],
                   number="7", number_col="white", fus_d=5.8, cowl="rlm74")),
    "fighter_eastern_european": dict(
        label="Yakovlev Yak-9D (USSR)", culture="eastern_european", L=8.55, span=9.74, fw=0.95, fh=1.35, nose="inline", pitch=12,
        exhausts=6, exh_y=0.15,
        wing=dict(pos="low", d=2.5, root=2.2, tip=1.0, dihedral=6, sweep=6, thick=0.14),
        prop=dict(blades=3, r=1.5, spinner="sov_red"),
        radiators=[("belly", 3.4, 4.8, 0.55, 0.28)],
        canopy=dict(type="framed", d=(3.1, 4.7), h=0.32, w=0.6),
        fin=dict(h=1.05, chord=1.1, top=0.6, rake=0.35, round=0.5), tail=dict(span=3.2, chord=0.95, y_frac=0.25),
        gear=dict(type="retract", d=2.6, track=2.8, r=0.33, h=0.8, tail_d=8.0),
        defence=[("nose_fixed", 1.5, dict(len=0.45, cal=0.02, z=(0.1,)))],
        scheme=sch("ussr", "#7f8a8f", camo=["#4e5558"], camo_scale=2.2, under="amt7", number="22", fus_d=5.6, star_wings=("bottom",))),
    "fighter_french": dict(
        label="Dewoitine D.520 (France)", culture="french", L=8.76, span=10.2, fw=0.95, fh=1.35, nose="inline", pitch=11,
        exhausts=6, exh_y=0.2,
        wing=dict(pos="low", d=2.6, root=2.2, tip=1.0, dihedral=6, sweep=3, thick=0.14, guns=[(2.0, 0.25, 0.018), (2.2, 0.25, 0.018)]),
        prop=dict(blades=3, r=1.5, spinner="fr_khaki"),
        radiators=[("belly", 3.6, 4.9, 0.6, 0.3)],
        canopy=dict(type="framed", d=(3.4, 4.9), h=0.32, w=0.58),
        fin=dict(h=1.1, chord=1.1, top=0.65, rake=0.35, round=0.6), tail=dict(span=3.2, chord=0.95, y_frac=0.3),
        gear=dict(type="retract", d=2.7, track=1.9, r=0.33, h=0.8, tail_d=8.2),
        scheme=sch("france", "fr_khaki", camo=["fr_brown", "fr_bluegrey"], camo_scale=2.0, under="fr_lightgrey", number="6", fus_d=5.6)),
    "fighter_low_countries": dict(
        label="Fokker D.XXI (Netherlands)", culture="low_countries", L=8.2, span=11.0, fw=1.15, fh=1.4, nose="radial", pitch=12,
        cylinders=9,
        wing=dict(pos="low", d=2.2, root=2.3, tip=1.1, dihedral=5, sweep=5, thick=0.15, guns=[(1.6, 0.25, 0.018), (2.0, 0.25, 0.018)]),
        prop=dict(blades=3, r=1.4, spinner="nl_khaki"),
        canopy=dict(type="framed", d=(2.7, 4.6), h=0.35, w=0.62),
        fin=dict(h=1.1, chord=1.2, top=0.7, rake=0.45, round=0.6), tail=dict(span=3.4, chord=1.0, y_frac=0.3),
        gear=dict(type="spats", d=2.2, track=2.6, r=0.34, h=0.75, tail_d=7.8, skid=True),
        scheme=sch("netherlands", "nl_khaki", camo=["nl_brown", "nl_green"], camo_scale=1.8, number="241", fus_d=5.2)),
    "fighter_mediterranean": dict(
        label="Macchi C.202 Folgore (Italy)", culture="mediterranean", L=8.85, span=10.58, fw=0.95, fh=1.4, nose="inline", pitch=12,
        exhausts=6, exh_y=0.15,
        wing=dict(pos="low", d=2.6, root=2.2, tip=1.0, dihedral=5, sweep=3, thick=0.14),
        prop=dict(blades=3, r=1.5, spinner="white"),
        radiators=[("belly", 3.6, 4.6, 0.6, 0.32)],
        canopy=dict(type="framed", d=(3.2, 4.5), h=0.3, w=0.58),
        fin=dict(h=1.05, chord=1.05, top=0.6, rake=0.3, round=0.6), tail=dict(span=3.2, chord=0.95, y_frac=0.35),
        gear=dict(type="retract", d=2.7, track=2.2, r=0.33, h=0.8, tail_d=8.2),
        defence=[("nose_fixed", 1.6, dict(len=0.4, cal=0.02, z=(0.1, -0.1)))],
        scheme=sch("italy", "it_sand", mottle="it_green", mottle_scale=0.3, mottle_cover=0.4, under="it_grey",
                   bands=[("white", 6.0, 6.4)], number="91-7", fus_d=5.5, cowl="it_sand")),
    "fighter_east_asian": dict(
        label="Mitsubishi A6M2 Zero (Japan)", culture="east_asian", L=9.06, span=12.0, fw=1.05, fh=1.4, nose="radial", pitch=12,
        cylinders=14,
        wing=dict(pos="low", d=2.4, root=2.3, tip=1.0, dihedral=6.5, sweep=4, thick=0.14, guns=[(2.4, 0.4, 0.025)]),
        prop=dict(blades=3, r=1.45, blade="#7a5b3a", spinner="ameiro"),
        canopy=dict(type="greenhouse", d=(3.0, 5.0), h=0.32, w=0.58),
        fin=dict(h=1.1, chord=1.25, top=0.65, rake=0.5, round=0.6), tail=dict(span=4.0, chord=1.0, y_frac=0.25),
        gear=dict(type="retract", d=2.6, track=3.6, r=0.32, h=0.8, tail_d=8.6, tail_retract=False),
        defence=[("nose_fixed", 1.0, dict(len=0.4, cal=0.018, z=(0.12, -0.12), y=0.9))],
        scheme=sch("japan", "ameiro", cowl="black", fus_d=5.8, tail_code="AI-102", code_col="black",
                   regions=[("black", lambda P, N: (P[:, 0] > 4.53 - 1.05) & (np.abs(P[:, 2]) < 0.6))],
                   bands=[("hinomaru", 6.9, 7.15)])),
    "fighter_nordic": dict(
        label="FFVS J 22 (Sweden)", culture="nordic", L=7.8, span=10.0, fw=1.1, fh=1.4, nose="radial", pitch=12, cylinders=14,
        wing=dict(pos="low", d=2.1, root=2.1, tip=1.0, dihedral=6, sweep=5, thick=0.14, guns=[(1.7, 0.3, 0.02), (2.0, 0.3, 0.02)]),
        prop=dict(blades=3, r=1.4, spinner="se_green"),
        canopy=dict(type="framed", d=(2.8, 4.3), h=0.34, w=0.6),
        fin=dict(h=1.05, chord=1.1, top=0.6, rake=0.4, round=0.6), tail=dict(span=3.2, chord=0.95, y_frac=0.25),
        gear=dict(type="retract", d=2.3, track=2.2, r=0.32, h=0.8, tail_d=7.4),
        scheme=sch("sweden", "se_green", under="se_lightblue", number="12", number_col="white", fus_d=5.0)),
    "fighter_north_african": dict(
        label="Supermarine Spitfire Mk Vb trop (Britain)", culture="north_african", L=9.12, span=11.23, fw=0.95, fh=1.4,
        nose="inline", pitch=12, exhausts=6, exh_y=0.25,
        wing=dict(pos="low", d=2.7, root=2.5, tip=0.5, dihedral=6, shape="ellipse", thick=0.13,
                  guns=[(1.85, 0.5, 0.028), (2.6, 0.15, 0.015), (3.0, 0.15, 0.015)]),
        prop=dict(blades=3, r=1.6, blade="black", tip="yellow", spinner="sky"),
        radiators=[("wing", 0.2, 0.42, 0.2), ("vokes", 0.9, 2.1, 0.55, 0.3)],
        canopy=dict(type="framed", d=(3.3, 4.6), h=0.32, w=0.56),
        fin=dict(h=1.05, chord=1.1, top=0.55, rake=0.35, round=0.8), tail=dict(span=3.3, chord=1.0, y_frac=0.2),
        gear=dict(type="retract", d=2.8, track=1.68, r=0.33, h=0.8, tail_d=8.6, tail_retract=False),
        scheme=sch("raf", "middle_stone", camo=["dark_earth"], camo_scale=2.0, cover=0.45, under="azure", codes=("AN", "A"),
                   code_col="white", fus_d=6.0)),
    "fighter_south_american": dict(
        label="Curtiss Hawk 75O (Argentina)", culture="south_american", L=8.7, span=11.38, fw=1.15, fh=1.45, nose="radial", pitch=12,
        cylinders=9,
        wing=dict(pos="low", d=2.3, root=2.3, tip=1.1, dihedral=6, sweep=6, thick=0.15, guns=[(2.2, 0.3, 0.02)]),
        prop=dict(blades=3, r=1.45, spinner="aluminium", blade="aluminium"),
        canopy=dict(type="framed", d=(2.9, 4.7), h=0.34, w=0.6),
        fin=dict(h=1.15, chord=1.2, top=0.7, rake=0.45, round=0.6), tail=dict(span=3.6, chord=1.0, y_frac=0.3),
        gear=dict(type="spats", d=2.3, track=2.6, r=0.34, h=0.8, tail_d=8.2, tail_retract=False),
        defence=[("nose_fixed", 1.0, dict(len=0.4, cal=0.02, z=(0.12, -0.12), y=0.9))],
        scheme=sch("argentina", "aluminium", number="C-614", fus_d=5.6)),

    # ------------------------------------------------------------ bombers
    "bomber_central_european": dict(
        label="Heinkel He 111 H-6 (Germany)", culture="central_european", L=16.4, span=22.6, fw=1.75, fh=2.2, nose="glass",
        glass_nose=2.2, pitch=11, upsweep=0.1,
        p_top=[.55, .75, .88, .96, 1.0, 1.0, .97, .9, .8, .7, .6, .52, .45], p_bot=[.4, .7, .9, .98, 1.0, 1.0, .95, .85, .7, .52, .36, .22, .08],
        wing=dict(pos="low", d=4.3, root=4.6, tip=1.6, dihedral=4, shape="taper", sweep=6, thick=0.14),
        nacelles=[dict(fr=0.28, r=0.68, ahead=1.6, kind="inline", radiator=True, len=5.2)],
        prop=dict(blades=3, r=1.75, blade="rlm70", spinner="rlm70", spinner_len=0.75),
        fin=dict(h=2.4, chord=2.4, top=1.3, rake=0.8, round=0.7), tail=dict(span=8.3, chord=1.9, y_frac=0.3),
        gear=dict(type="retract", nacelle=True, d=4.6, r=0.66, h=1.4, tail_d=15.6),
        defence=[("ring", 9.4, dict(len=1.0, r=0.45, shield=True)), ("gondola", 5.9, dict(len=3.0, w=0.85, h=0.5, gun_len=0.9)),
                 ("beam", 10.4, dict(len=0.8, w=0.25))],
        scheme=sch("germany", "rlm71", splinter=["rlm70"], splinter_size=1.6, under="rlm65", codes=("1H", "GK"), fus_d=11.3)),
    "bomber_eastern_european": dict(
        label="Petlyakov Pe-2 (USSR)", culture="eastern_european", L=12.66, span=17.16, fw=1.3, fh=1.65, nose="glass", glass_nose=1.2,
        pitch=11, upsweep=0.12,
        wing=dict(pos="low", d=3.6, root=3.1, tip=1.3, dihedral=6, sweep=6, thick=0.14),
        nacelles=[dict(fr=0.25, r=0.55, ahead=1.6, kind="inline", radiator=True, len=4.4)],
        prop=dict(blades=3, r=1.5, spinner="amt4"),
        canopy=dict(type="greenhouse", d=(1.8, 5.2), h=0.45, w=0.66, crew=2),
        fin=dict(twin=1.0, h=1.6, chord=1.2, above=0.7), tail=dict(span=5.4, chord=1.4, y_frac=0.35, dihedral=8),
        gear=dict(type="retract", nacelle=True, d=3.7, r=0.47, h=1.1, tail_d=11.9),
        defence=[("rear_cockpit", 5.0, dict(len=1.1, cal=0.03)), ("ventral_hatch", 7.4, dict(len=0.8)),
                 ("nose_fixed", 0.9, dict(len=0.5, cal=0.022, z=(0.2,), y=-0.3))],
        scheme=sch("ussr", "amt4", camo=["amt6"], camo_scale=3.0, under="amt7", number="5", fus_d=8.6)),
    "bomber_french": dict(
        label="Lioré et Olivier LeO 451 (France)", culture="french", L=17.17, span=22.52, fw=1.6, fh=2.0, nose="glass",
        glass_nose=1.8, pitch=10, upsweep=0.12,
        wing=dict(pos="mid", d=5.2, root=4.0, tip=1.6, dihedral=4, sweep=7, thick=0.14),
        nacelles=[dict(fr=0.27, r=0.68, ahead=1.6, kind="radial", len=5.0)],
        prop=dict(blades=3, r=1.6, spinner="fr_khaki"),
        canopy=dict(type="framed", d=(3.0, 5.6), h=0.42, w=0.6, crew=1),
        fin=dict(twin=1.0, h=2.0, chord=1.6, above=0.75), tail=dict(span=7.2, chord=1.7, y_frac=0.45, dihedral=6),
        gear=dict(type="retract", nacelle=True, d=5.4, r=0.6, h=1.4, tail_d=16.4),
        defence=[("turret_top", 12.4, dict(r=0.45, h=0.6, len=1.5, cal=0.035, yaw=180, pitch=8)),
                 ("gondola", 9.4, dict(len=1.6, w=0.7, h=0.6, gun_len=0.8)), ("nose_fixed", 0.6, dict(len=0.5, z=(0.0,), y=-0.4))],
        scheme=sch("france", "fr_khaki", camo=["fr_brown", "fr_bluegrey"], camo_scale=3.4, under="fr_lightgrey", number="3", fus_d=11.5)),
    "bomber_low_countries": dict(
        label="Fokker T.V (Netherlands)", culture="low_countries", L=16.0, span=21.0, fw=1.6, fh=2.0, nose="glass", glass_nose=1.6,
        pitch=10, upsweep=0.12,
        wing=dict(pos="shoulder", d=4.4, root=4.0, tip=1.8, dihedral=4, sweep=5, thick=0.15),
        nacelles=[dict(fr=0.28, r=0.66, ahead=1.6, kind="radial", len=4.8)],
        prop=dict(blades=3, r=1.55, spinner="nl_khaki"),
        canopy=dict(type="framed", d=(2.6, 5.0), h=0.45, w=0.62, crew=2, side_by_side=True),
        fin=dict(h=2.2, chord=2.2, top=1.2, rake=0.7, round=0.6), tail=dict(span=6.8, chord=1.7, y_frac=0.3),
        gear=dict(type="retract", nacelle=True, d=4.6, r=0.6, h=1.3, tail_d=15.2),
        defence=[("ring", 9.6, dict(len=0.9, shield=False)), ("ventral_hatch", 10.2, dict(len=0.8)), ("tail", 0, dict(len=0.8, r=0.28)),
                 ("blister", 8.0, dict(r=0.3, len=0.8))],
        scheme=sch("netherlands", "nl_khaki", camo=["nl_brown", "nl_green"], camo_scale=3.2, number="855", fus_d=11.4)),
    "bomber_mediterranean": dict(
        label="Savoia-Marchetti SM.79 Sparviero (Italy)", culture="mediterranean", L=16.2, span=21.2, fw=1.6, fh=2.0, nose="radial",
        pitch=10, upsweep=0.12, cylinders=9,
        wing=dict(pos="low", d=4.6, root=4.2, tip=1.7, dihedral=3, sweep=7, thick=0.15),
        nacelles=[dict(fr=0.3, r=0.62, ahead=1.2, kind="radial", len=4.0)],
        prop=dict(blades=3, r=1.5, spinner="it_sand"),
        canopy=dict(type="framed", d=(2.6, 4.6), h=0.4, w=0.62, crew=2, side_by_side=True, mast=False),
        fin=dict(h=2.1, chord=2.2, top=1.2, rake=0.7, round=0.6), tail=dict(span=6.4, chord=1.8, y_frac=0.3),
        gear=dict(type="retract", nacelle=True, d=4.8, r=0.6, h=1.35, tail_d=15.4),
        defence=[("hump", 4.6, dict(len=2.6, h=0.45, gun_len=0.9)), ("hump_front", 4.8, dict(len=0.7, dy=0.5)),
                 ("gondola", 6.6, dict(len=2.2, w=0.7, h=0.5, gun_len=0.9)), ("beam", 9.0, dict(len=0.8, w=0.25))],
        scheme=sch("italy", "it_sand", mottle="it_green", mottle_scale=0.6, mottle_cover=0.4, under="it_grey",
                   bands=[("white", 11.0, 11.6)], number="193-4", fus_d=10.2, cowl="it_sand")),
    "bomber_anglo_american": dict(
        label="Boeing B-17G Flying Fortress (USA)", culture="anglo_american", L=22.66, span=31.62, fw=2.3, fh=2.6, nose="glass",
        glass_nose=1.6, pitch=8, upsweep=0.1,
        p_top=[.5, .72, .86, .95, 1.0, 1.0, .97, .9, .8, .7, .6, .52, .45],
        wing=dict(pos="low", d=6.0, root=5.9, tip=2.3, dihedral=4.5, sweep=10, straight_te=False, thick=0.17),
        nacelles=[dict(fr=0.22, r=0.75, ahead=2.2, kind="radial", len=5.4), dict(fr=0.45, r=0.72, ahead=1.6, kind="radial", len=4.0)],
        prop=dict(blades=3, r=1.75, blade="black", tip="yellow", spinner="aluminium", spinner_r=0.25),
        canopy=dict(type="framed", d=(3.6, 5.6), h=0.55, w=0.66, crew=2, side_by_side=True, mast=False),
        fin=dict(h=3.0, chord=3.6, top=1.4, rake=1.6, round=0.5, dorsal=13.0), tail=dict(span=13.2, chord=2.7, y_frac=0.25),
        gear=dict(type="retract", nacelle=True, d=6.4, r=0.71, h=1.6, tail_d=20.6),
        defence=[("chin", 0.9, dict(r=0.45, len=0.9, cal=0.028)), ("cheek", 2.2, dict(len=0.9, cal=0.028)),
                 ("turret_top", 6.4, dict(r=0.55, h=0.7, len=1.2, cal=0.028, guns=2, yaw=20, pitch=8)),
                 ("radio", 10.2, dict(len=1.0, cal=0.028)), ("ball", 11.6, dict(r=0.6, len=1.1, cal=0.028)),
                 ("waist", 14.0, dict(len=1.0, cal=0.028, w=0.45, stagger=0.6, jacket=0.045)),
                 ("tail", 0, dict(guns=2, r=0.4, len=1.0, cal=0.028, spread=0.3, x_in=0.2))],
        scheme=sch("usa", "nmf", fus_d=12.6, serial="231909", serial_col="black",
                   regions=[("od_air", lambda P, N: (P[:, 0] > 11.33 - 3.9) & (P[:, 0] < 11.33 - 1.6) & (N[:, 1] > 0.55) & (np.abs(P[:, 2]) < 1.2))],
                   marks=[lambda p, wings: b17_triangle(p)])),
    "bomber_east_asian": dict(
        label="Mitsubishi G4M1 'Betty' (Japan)", culture="east_asian", L=20.0, span=25.0, fw=2.0, fh=2.3, nose="glass", glass_nose=1.8,
        pitch=10, upsweep=0.06,
        p_bot=[.4, .7, .9, .98, 1.0, 1.0, .98, .95, .9, .82, .72, .6, .45],
        p_hw=[.3, .62, .86, .96, 1.0, 1.0, .98, .95, .9, .82, .72, .58, .4],
        wing=dict(pos="mid", d=5.8, root=4.6, tip=1.8, dihedral=6, sweep=6, thick=0.15),
        nacelles=[dict(fr=0.25, r=0.75, ahead=2.0, kind="radial", len=5.4)],
        prop=dict(blades=4, r=1.7, blade="#7a5b3a", spinner="#7a5b3a"),
        canopy=dict(type="greenhouse", d=(2.4, 5.0), h=0.5, w=0.7, crew=2, side_by_side=True, mast=False),
        fin=dict(h=2.4, chord=2.6, top=1.4, rake=0.9, round=0.6), tail=dict(span=7.9, chord=2.0, y_frac=0.25, d=17.4),
        gear=dict(type="retract", nacelle=True, d=6.2, r=0.62, h=1.6, tail_d=18.2),
        defence=[("turret_top", 9.6, dict(r=0.45, h=0.55, len=0.9, yaw=180, pitch=15)), ("blister", 13.0, dict(r=0.42, len=0.9)),
                 ("stinger", 0)],
        scheme=sch("japan", "ijn_green", under="aluminium", fus_d=14.4, tail_code="K-310",
                   marks=[lambda p, wings: wp.region("ija_yellow", lambda P, N: ija_le(p, wings[0], P))])),
    "bomber_nordic": dict(
        label="Saab B 18B (Sweden)", culture="nordic", L=13.2, span=17.0, fw=1.35, fh=1.8, nose="glass", glass_nose=1.4, pitch=10,
        upsweep=0.12,
        wing=dict(pos="mid", d=3.8, root=3.2, tip=1.3, dihedral=6, sweep=6, thick=0.14),
        nacelles=[dict(fr=0.28, r=0.6, ahead=1.6, kind="inline", radiator=True, len=4.4)],
        prop=dict(blades=3, r=1.6, spinner="se_green"),
        canopy=dict(type="greenhouse", d=(1.6, 4.4), h=0.45, w=0.62, crew=2, offset=0.15),
        fin=dict(twin=1.0, h=1.7, chord=1.3, above=0.7), tail=dict(span=5.8, chord=1.5, y_frac=0.35, dihedral=6),
        gear=dict(type="retract", nacelle=True, d=4.0, r=0.5, h=1.2, tail_d=12.4),
        defence=[("rear_cockpit", 4.2, dict(len=0.9)), ("ventral_hatch", 6.6, dict(len=0.8))],
        scheme=sch("sweden", "se_green", under="se_lightblue", number="18", number_col="white", fus_d=9.0)),
    "bomber_north_african": dict(
        label="Avro Lancaster B.I (Britain)", culture="north_african", L=21.1, span=31.1, fw=1.8, fh=2.6, nose="glass",
        glass_nose=0.0, pitch=10, upsweep=0.08,
        p_hw=[.4, .7, .9, .98, 1.0, 1.0, .98, .95, .88, .78, .64, .5, .35],
        p_top=[.4, .7, .88, .97, 1.0, 1.0, .98, .95, .9, .84, .76, .68, .58],
        wing=dict(pos="mid", d=6.2, root=4.9, tip=2.0, dihedral=5, sweep=4, thick=0.15),
        nacelles=[dict(fr=0.2, r=0.7, ahead=2.4, kind="inline", radiator=True, len=5.6), dict(fr=0.42, r=0.68, ahead=2.2, kind="inline", radiator=True, len=5.0)],
        prop=dict(blades=3, r=1.65, blade="black", tip="yellow", spinner="black"),
        canopy=dict(type="greenhouse", d=(3.0, 5.6), h=0.6, w=0.62, crew=1, mast=False),
        fin=dict(twin=1.0, h=2.8, chord=2.0, above=0.62), tail=dict(span=10.1, chord=2.2, y_frac=0.35),
        gear=dict(type="retract", nacelle=True, d=6.6, r=0.81, h=1.9, tail_d=19.6),
        defence=[("nose_turret", 0.3, dict(r=0.55, guns=2, len=0.9, dy=0.1)), ("turret_top", 12.2, dict(r=0.55, h=0.65, guns=2, len=0.9, yaw=180, pitch=6)),
                 ("tail", 0, dict(guns=4, r=0.45, len=0.8, x_in=0.25))],
        scheme=sch("raf", "dark_earth", camo=["dark_green"], camo_scale=3.6, cover=0.45, under="night",
                   under_line=True, codes=("PO", "S"), code_col="#b0261f", fus_d=13.8)),
    "bomber_south_american": dict(
        label="Martin 139WAA (Argentina)", culture="south_american", L=13.6, span=21.5, fw=1.5, fh=1.9, nose="glass", glass_nose=0.0,
        pitch=10, upsweep=0.1,
        wing=dict(pos="mid", d=3.9, root=3.6, tip=1.5, dihedral=5, sweep=7, thick=0.15),
        nacelles=[dict(fr=0.25, r=0.65, ahead=1.5, kind="radial", len=4.2)],
        prop=dict(blades=3, r=1.5, spinner="aluminium", blade="aluminium"),
        canopy=dict(type="greenhouse", d=(2.0, 3.4), h=0.42, w=0.6, crew=1),
        fin=dict(h=2.0, chord=1.9, top=1.0, rake=0.7, round=0.6), tail=dict(span=6.2, chord=1.6, y_frac=0.3),
        gear=dict(type="retract", nacelle=True, d=4.2, r=0.56, h=1.3, tail_d=12.8),
        defence=[("nose_turret", 0.2, dict(r=0.55, len=0.9, dy=0.1)), ("ring", 8.0, dict(len=0.9)), ("ventral_hatch", 8.6, dict(len=0.8))],
        extra_st=[9.0],
        scheme=sch("argentina", "aluminium", number="B-511", fus_d=9.6)),

    # ------------------------------------------------------------ reconnaissance and liaison
    "recon_central_european": dict(
        label="Fieseler Fi 156 C-3 Storch (Germany)", culture="central_european", L=9.9, span=14.25, fw=1.0, fh=1.5, nose="inline", nose_d=0.2,
        pitch=12, exhausts=4, exh_y=-0.3, upsweep=0.35,
        p_hw=[.55, .75, .9, 1.0, 1.0, .92, .7, .5, .38, .3, .24, .18, .12],
        p_top=[.4, .6, .8, 1.0, 1.0, 1.0, .85, .55, .4, .3, .24, .2, .16],
        p_bot=[.5, .7, .88, 1.0, .95, .75, .5, .32, .22, .16, .12, .1, .08],
        wing=dict(pos="high", d=1.95, root=2.1, tip=2.0, dihedral=1, sweep=0, thick=0.13, struts=0.5, slats=(0.05, 0.95)),
        prop=dict(blades=2, r=1.3, blade="#6b4a2c", hub_only=True),
        canopy=dict(type="cabin", d=(1.4, 3.9), h=0.22, bulge=1.1, crew=2),     # the Storch's side windows bulge out
        fin=dict(h=1.2, chord=1.0, top=0.7, rake=0.2, round=0.5), tail=dict(span=4.2, chord=1.0, y_frac=0.8),
        gear=dict(type="fixed", d=1.6, track=2.9, r=0.4, h=1.15, tail_d=9.4, skid=True),
        defence=[("rear_cockpit", 3.8, dict(len=0.7, pitch=10))],
        scheme=sch("germany", "rlm71", splinter=["rlm70"], under="rlm65", codes=("GA", "SK"), fus_d=6.2,
                   bands=[("rlm04", 7.0, 7.4)])),
    "recon_eastern_european": dict(
        label="Polikarpov Po-2 (USSR)", culture="eastern_european", L=8.17, span=11.4, fw=0.95, fh=1.25, nose="radial", pitch=13,
        cylinders=5,
        wing=[dict(pos="upper", d=2.2, root=1.65, tip=1.65, dihedral=2, sweep=0, gap=0.9, zr=0.0, thick=0.1),
              dict(pos="low", d=2.2, root=1.65, tip=1.65, dihedral=3, sweep=0, semi=5.4, thick=0.1)],
        bays=(0.6,),
        prop=dict(blades=2, r=1.4, blade="#7a5b3a", hub_only=True),
        canopy=dict(type="open", d=(2.8, 4.6), crew=2),
        fin=dict(h=1.0, chord=1.0, top=0.6, rake=0.3, round=0.7), tail=dict(span=3.2, chord=0.9, y_frac=0.4),
        gear=dict(type="fixed", d=2.0, track=1.7, r=0.38, h=0.85, tail_d=7.8, skid=True, v_strut=True),
        defence=[("ring", 4.2, dict(len=0.7))],
        scheme=sch("ussr", "amt4", under="amt7", number="4", fus_d=5.6, star_wings=("top", "bottom"))),
    "recon_french": dict(
        label="Potez 63.11 (France)", culture="french", L=10.93, span=16.0, fw=1.2, fh=1.7, nose="glass", glass_nose=1.6, pitch=11,
        upsweep=0.15,
        p_bot=[.4, .75, .95, 1.05, 1.08, 1.0, .9, .78, .62, .46, .32, .2, .08],
        wing=dict(pos="low", d=3.4, root=2.7, tip=1.2, dihedral=6, sweep=6, thick=0.15),
        nacelles=[dict(fr=0.27, r=0.5, ahead=1.3, kind="radial", len=3.6)],
        prop=dict(blades=3, r=1.4, spinner="fr_khaki"),
        canopy=dict(type="greenhouse", d=(1.8, 5.2), h=0.4, w=0.62, crew=2),
        fin=dict(twin=1.0, h=1.5, chord=1.1, above=0.75), tail=dict(span=4.8, chord=1.2, y_frac=0.4),
        gear=dict(type="retract", nacelle=True, d=3.6, r=0.42, h=1.0, tail_d=10.2),
        defence=[("rear_cockpit", 5.0, dict(len=0.8)), ("ventral_hatch", 6.2, dict(len=0.7))],
        scheme=sch("france", "fr_khaki", camo=["fr_brown", "fr_bluegrey"], camo_scale=2.6, under="fr_lightgrey", number="21", fus_d=7.4)),
    "recon_low_countries": dict(
        label="Fokker C.V-D (Netherlands)", culture="low_countries", L=9.3, span=15.3, fw=1.0, fh=1.3, nose="inline", pitch=12,
        exhausts=6, exh_y=0.4,
        wing=[dict(pos="upper", d=2.4, root=1.9, tip=1.7, dihedral=1, sweep=4, gap=0.95, zr=0.0, thick=0.11),
              dict(pos="low", d=2.6, root=1.6, tip=1.4, dihedral=2, sweep=4, semi=6.2, thick=0.1)],
        bays=(0.45, 0.8),
        prop=dict(blades=2, r=1.6, blade="#6b4a2c", spinner="nl_khaki"),
        radiators=[("chin", 1.0, 2.0, 0.6, 0.38)],
        canopy=dict(type="open", d=(3.0, 5.0), crew=2),
        fin=dict(h=1.25, chord=1.1, top=0.7, rake=0.4, round=0.6), tail=dict(span=3.8, chord=1.0, y_frac=0.35),
        gear=dict(type="fixed", d=2.2, track=2.4, r=0.42, h=0.85, tail_d=8.8, skid=True, v_strut=True),
        defence=[("ring", 4.6, dict(len=0.8, jacket=0.04))],
        scheme=sch("netherlands", "nl_khaki", camo=["nl_brown", "nl_green"], camo_scale=2.0, number="609", fus_d=6.0)),
    "recon_mediterranean": dict(
        label="IMAM Ro.37bis (Italy)", culture="mediterranean", L=8.56, span=11.08, fw=1.0, fh=1.35, nose="radial", pitch=12,
        cylinders=9,
        wing=[dict(pos="upper", d=2.0, root=1.7, tip=1.5, dihedral=1, sweep=4, gap=0.85, zr=0.0, thick=0.1),
              dict(pos="low", d=2.3, root=1.4, tip=1.2, dihedral=2, sweep=4, semi=4.8, thick=0.1)],
        bays=(0.6,),
        prop=dict(blades=2, r=1.4, blade="#6b4a2c", spinner="it_sand"),
        canopy=dict(type="open", d=(2.8, 4.6), crew=2),
        fin=dict(h=1.15, chord=1.1, top=0.7, rake=0.4, round=0.6), tail=dict(span=3.4, chord=0.95, y_frac=0.35),
        gear=dict(type="spats", d=2.0, track=2.0, r=0.36, h=0.85, tail_d=8.0, skid=True),
        defence=[("ring", 4.3, dict(len=0.8)), ("nose_fixed", 1.0, dict(len=0.4, z=(0.1,), y=0.9))],
        scheme=sch("italy", "it_sand", mottle="it_green", mottle_scale=0.35, under="it_grey",
                   bands=[("white", 5.6, 5.9)], number="120-3", fus_d=5.4, cowl="it_sand")),
    "recon_anglo_american": dict(
        label="Piper L-4H Grasshopper (USA)", culture="anglo_american", L=6.71, span=10.73, fw=0.75, fh=1.2, nose="inline",
        pitch=12, exhausts=0, upsweep=0.3, nose_d=0.2,
        p_hw=[.7, .85, .95, 1.0, 1.0, 1.0, .9, .65, .5, .38, .28, .2, .12],
        p_top=[.4, .6, .85, 1.0, 1.0, 1.0, .85, .55, .4, .3, .24, .2, .16],
        p_bot=[.6, .8, .95, 1.0, 1.0, .95, .8, .5, .32, .22, .16, .12, .08],
        wing=dict(pos="high", d=1.5, root=1.6, tip=1.6, dihedral=1, sweep=0, thick=0.12, struts=0.45),
        prop=dict(blades=2, r=0.95, blade="#7a5b3a", hub_only=True),
        canopy=dict(type="cabin", d=(1.1, 3.0), h=0.05, crew=2),
        fin=dict(h=0.9, chord=0.8, top=0.5, rake=0.2, round=0.6), tail=dict(span=2.9, chord=0.75, y_frac=0.6),
        gear=dict(type="fixed", d=1.2, track=1.8, r=0.3, h=0.75, tail_d=6.4, skid=True, v_strut=True),
        scheme=sch("usa", "od_air", under="neutral_grey", fus_d=4.4, serial="43-29854",
                   bands=[("white", 4.9, 5.1), ("black", 5.1, 5.3), ("white", 5.3, 5.5)])),
    "recon_east_asian": dict(
        label="Mitsubishi Ki-15 (Japan)", culture="east_asian", L=8.7, span=12.0, fw=1.05, fh=1.4, nose="radial", pitch=12,
        cylinders=14,
        wing=dict(pos="low", d=2.4, root=2.3, tip=1.0, dihedral=6, sweep=5, thick=0.14),
        prop=dict(blades=3, r=1.4, blade="#7a5b3a", spinner="ameiro"),
        canopy=dict(type="greenhouse", d=(2.7, 5.1), h=0.38, w=0.62, crew=2),
        fin=dict(h=1.1, chord=1.1, top=0.65, rake=0.45, round=0.6), tail=dict(span=3.6, chord=1.0, y_frac=0.25),
        gear=dict(type="spats", d=2.3, track=2.4, r=0.34, h=0.75, tail_d=8.2, skid=True),
        defence=[("rear_cockpit", 4.8, dict(len=0.7))],
        scheme=sch("japan", "ameiro", fus_d=6.0, tail_code="51",
                   marks=[lambda p, wings: wp.region("ija_yellow", lambda P, N: ija_le(p, wings[0], P))])),
    "recon_nordic": dict(
        label="Fieseler S 14 Storch (Sweden)", culture="nordic", L=9.9, span=14.25, fw=1.0, fh=1.5, nose="inline", nose_d=0.2, pitch=12,
        exhausts=4, exh_y=-0.3, upsweep=0.35,
        p_hw=[.55, .75, .9, 1.0, 1.0, .92, .7, .5, .38, .3, .24, .18, .12],
        p_top=[.4, .6, .8, 1.0, 1.0, 1.0, .85, .55, .4, .3, .24, .2, .16],
        p_bot=[.5, .7, .88, 1.0, .95, .75, .5, .32, .22, .16, .12, .1, .08],
        wing=dict(pos="high", d=1.95, root=2.1, tip=2.0, dihedral=1, sweep=0, thick=0.13, struts=0.5, slats=(0.05, 0.95)),
        prop=dict(blades=2, r=1.3, blade="#6b4a2c", hub_only=True),
        canopy=dict(type="cabin", d=(1.4, 3.9), h=0.22, bulge=1.1, crew=2),     # the Storch's side windows bulge out
        fin=dict(h=1.2, chord=1.0, top=0.7, rake=0.2, round=0.5), tail=dict(span=4.2, chord=1.0, y_frac=0.8),
        gear=dict(type="fixed", d=1.6, track=2.9, r=0.4, h=1.15, tail_d=9.4, skid=True),
        scheme=sch("sweden", "se_green", under="se_lightblue", number="3", number_col="white", fus_d=6.2)),
    "recon_north_african": dict(
        label="Westland Lysander Mk III (Britain)", culture="north_african", L=9.3, span=15.24, fw=1.1, fh=1.6, nose="radial",
        pitch=12, cylinders=9, upsweep=0.3,
        p_hw=[.86, .95, 1.0, 1.0, 1.0, .95, .82, .62, .46, .34, .26, .2, .12],
        p_top=[.7, .85, 1.0, 1.05, 1.05, 1.0, .85, .6, .45, .36, .3, .26, .22],
        wing=dict(pos="high", d=2.1, root=2.1, tip=1.4, dihedral=2, sweep=-3, gull=(0.25, 6), thick=0.13, struts=0.45, slats=(0.2, 0.9)),
        prop=dict(blades=3, r=1.5, blade="black", tip="yellow", spinner="dark_earth"),
        canopy=dict(type="cabin", d=(1.9, 5.0), h=0.08, crew=2),
        fin=dict(h=1.2, chord=1.2, top=0.7, rake=0.45, round=0.6), tail=dict(span=3.6, chord=1.1, y_frac=0.4),
        gear=dict(type="trousers", d=2.0, track=2.9, r=0.42, h=0.9, tail_d=8.8, tail_retract=False),
        defence=[("rear_cockpit", 4.8, dict(guns=2, len=0.7))],
        scheme=sch("raf", "middle_stone", camo=["dark_earth"], camo_scale=2.4, cover=0.45, under="azure", codes=("LX", "N"),
                   code_col="white", fus_d=6.4)),
    "recon_south_american": dict(
        label="Vought O2U-1 Corsair (Argentina)", culture="south_american", L=7.8, span=10.97, fw=1.0, fh=1.3, nose="radial",
        pitch=12, cylinders=9,
        wing=[dict(pos="upper", d=1.9, root=1.6, tip=1.5, dihedral=1, sweep=3, gap=0.85, zr=0.0, thick=0.1),
              dict(pos="low", d=2.1, root=1.45, tip=1.3, dihedral=3, sweep=3, semi=5.0, thick=0.1)],
        bays=(0.6,),
        prop=dict(blades=2, r=1.4, blade="aluminium", hub_only=True),
        canopy=dict(type="open", d=(2.6, 4.4), crew=2),
        fin=dict(h=1.1, chord=1.0, top=0.6, rake=0.35, round=0.7), tail=dict(span=3.2, chord=0.9, y_frac=0.35),
        gear=dict(type="fixed", d=1.9, track=1.8, r=0.38, h=0.85, tail_d=7.4, skid=True, v_strut=True),
        defence=[("ring", 4.1, dict(len=0.75, jacket=0.04)), ("nose_fixed", 0.9, dict(len=0.35, z=(0.12,), y=0.9))],
        scheme=sch("argentina", "aluminium", number="2-O-5", fus_d=5.3,
                   regions=[("#e0b52a", lambda P, N: (P[:, 1] > 2.6) & (N[:, 1] > 0.3) & (np.abs(P[:, 2]) > 0.6))])),
}


def ija_le(p, w, P):
    """Japanese yellow identification strips on the inboard leading edges"""
    z = np.abs(P[:, 2])
    fr = np.clip((z - w["zr"]) / (w["semi"] - w["zr"]), 0, 1)
    frs = np.linspace(0, 1, 21)
    geo = [p.wing_geo(w, f) for f in frs]
    xle = np.interp(fr, frs, [g[0] for g in geo])
    yy = np.interp(fr, frs, [g[2] for g in geo])
    return (fr > 0.02) & (fr < 0.5) & (xle - P[:, 0] < 0.22) & (xle - P[:, 0] > -0.02) & (np.abs(P[:, 1] - yy) < 0.16)


def b17_triangle(p):
    """the 1st Air Division's black triangle with the group's letter on the fin"""
    X = p.X
    yb = p.top_y(p.L * 0.97)
    cx, cy, s = X(p.L - 1.2), yb + 1.7, 0.75
    tri = [(cx - s, cy - s * 0.55), (cx + s, cy - s * 0.55), (cx, cy + s * 0.95)]
    letter = wp.text("A", cx, cy - 0.05, s * 0.7, "white")
    K = col("black")

    def draw(a, b):
        m = wp.inside_poly(a, b, tri)
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[m] = K
        c2, m2 = letter(a, b)
        rgb[m2 & m] = c2[m2 & m]
        return rgb, m

    def draw_l(a, b):
        m = wp.inside_poly(a, b, tri)
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[m] = K
        c2, m2 = wp.text("A", cx, cy - 0.05, s * 0.7, "white", flip=True)(a, b)
        rgb[m2 & m] = c2[m2 & m]
        return rgb, m
    above = lambda P: P[:, 1] > yb + 0.3
    m1 = wp.mark("z", 1, draw, 0.3, above)
    m2 = wp.mark("z", -1, draw_l, 0.3, above)

    def op(img, f):
        m1(img, f)
        m2(img, f)
    return op


# ------------------------------------------------------------ troop transports (airborne drops)
def _ju52(culture, label, scheme, ring=True):
    return dict(
        label=label, culture=culture, L=18.9, span=29.25, fw=1.9, fh=2.5, nose="radial", pitch=11, upsweep=0.08, cylinders=9,
        wing=dict(pos="low", d=5.4, root=5.0, tip=2.0, dihedral=3, sweep=5, thick=0.16),
        nacelles=[dict(fr=0.26, r=0.62, ahead=1.6, kind="radial", len=2.8)],
        prop=dict(blades=3, r=1.4),
        canopy=dict(type="cabin", d=(1.7, 3.6), h=0.1, crew=2),
        fin=dict(h=2.5, chord=3.0, top=1.6, rake=0.6, round=0.4), tail=dict(span=9.6, chord=2.2, y_frac=0.3),
        gear=dict(type="fixed", d=5.4, track=4.6, r=0.66, h=1.4, tail_d=17.4, v_strut=True),
        defence=[("ring", 9.2, dict(len=0.9, jacket=0.04))] if ring else [],
        scheme=scheme)


def _dc3(culture, label, scheme, turret=False):
    return dict(
        label=label, culture=culture, L=19.4, span=28.96, fw=2.35, fh=2.6, nose="glass", pitch=11, upsweep=0.05,   # a plain rounded nose: the engines are on the wings
        p_bot=[.4, .7, .9, .98, 1.0, 1.0, .98, .95, .9, .82, .7, .55, .4],
        wing=dict(pos="low", d=5.0, root=4.4, tip=1.6, dihedral=6, sweep=10, thick=0.15),
        nacelles=[dict(fr=0.2, r=0.72, ahead=1.8, kind="radial", len=4.6)],
        prop=dict(blades=3, r=1.75),
        canopy=dict(type="cabin", d=(1.2, 3.2), h=0.1, crew=2),
        fin=dict(h=2.7, chord=3.6, top=1.4, rake=1.0, round=0.6), tail=dict(span=8.6, chord=2.4, y_frac=0.25),
        gear=dict(type="retract", nacelle=True, d=5.4, r=0.78, h=1.55, tail_d=17.6),
        defence=[("turret_top", 8.6, dict(r=0.45, h=0.5, len=0.9, yaw=180, pitch=15))] if turret else [],
        scheme=scheme)


SPECS.update({
    "transport_central_european": _ju52("central_european", "Junkers Ju 52/3m g4e (Germany)",
                                        sch("germany", "rlm70", splinter=["rlm71"], splinter_size=1.8, under="rlm65", codes=("1Z", "BK"), fus_d=11.0)),
    "transport_nordic": _ju52("nordic", "Junkers Ju 52/3m (Tp 5, Sweden)",
                              sch("sweden", "se_green", under="se_lightblue", number="901", number_col="white", fus_d=10.0), ring=False),
    "transport_mediterranean": dict(
        label="Savoia-Marchetti SM.82 Marsupiale (Italy)", culture="mediterranean", L=22.9, span=29.68, fw=2.0, fh=2.6, nose="radial",
        pitch=10, upsweep=0.1, cylinders=9,
        wing=dict(pos="low", d=6.4, root=5.0, tip=2.0, dihedral=3, sweep=7, thick=0.16),
        nacelles=[dict(fr=0.3, r=0.66, ahead=1.4, kind="radial", len=4.2)],
        prop=dict(blades=3, r=1.6, spinner="it_sand"),
        canopy=dict(type="framed", d=(2.6, 4.8), h=0.4, w=0.66, crew=2, side_by_side=True, mast=False),
        fin=dict(h=2.4, chord=2.6, top=1.3, rake=0.7, round=0.6), tail=dict(span=8.0, chord=2.1, y_frac=0.3),
        gear=dict(type="retract", nacelle=True, d=6.6, r=0.68, h=1.5, tail_d=21.4),
        defence=[("hump", 5.2, dict(len=2.8, h=0.5, gun_len=0.9)), ("hump_front", 5.4, dict(len=0.7, dy=0.5))],
        scheme=sch("italy", "it_sand", mottle="it_green", mottle_scale=0.7, mottle_cover=0.4, under="it_grey",
                   bands=[("white", 15.6, 16.3)], number="149-3", fus_d=14.2, cowl="it_sand")),
    "transport_anglo_american": _dc3("anglo_american", "Douglas C-47 Skytrain (USA)",
                                     sch("usa", "od_air", under="neutral_grey", fus_d=11.6, serial="224064", serial_col="#d9c94a")),
    "transport_north_african": _dc3("north_african", "Douglas Dakota Mk III (Britain)",
                                    sch("raf", "dark_earth", camo=["dark_green"], camo_scale=3.8, cover=0.45, under="medium_sea_grey",
                                        codes=("YS", "L"), code_col="#b0261f", fus_d=11.8)),
    "transport_low_countries": _dc3("low_countries", "Douglas C-47 Dakota (Netherlands)",
                                    sch("netherlands", "nl_khaki", camo=["nl_brown", "nl_green"], camo_scale=3.6, number="X-5", fus_d=11.6)),
    "transport_south_american": _dc3("south_american", "Douglas C-47 (Argentina)", sch("argentina", "aluminium", number="T-21", fus_d=11.6)),
    "transport_eastern_european": _dc3("eastern_european", "Lisunov Li-2 (USSR)",
                                       sch("ussr", "amt4", camo=["amt6"], camo_scale=3.4, under="amt7", number="12", fus_d=10.8), turret=True),
    "transport_french": dict(
        label="Potez 650 (France)", culture="french", L=17.3, span=22.45, fw=1.7, fh=2.2, nose="glass", pitch=10, upsweep=0.06,
        wing=dict(pos="high", d=4.6, root=3.8, tip=1.6, dihedral=2, sweep=4, thick=0.15),
        nacelles=[dict(fr=0.26, r=0.66, ahead=1.6, kind="radial", len=3.6)],
        prop=dict(blades=3, r=1.5),
        canopy=dict(type="cabin", d=(1.4, 3.4), h=0.1, crew=2),
        fin=dict(h=2.2, chord=2.6, top=1.3, rake=0.6, round=0.5), tail=dict(span=7.4, chord=2.0, y_frac=0.3),
        gear=dict(type="fixed", d=4.8, track=4.4, r=0.6, h=1.6, tail_d=15.8, v_strut=True),
        defence=[],
        scheme=sch("france", "fr_khaki", camo=["fr_brown", "fr_bluegrey"], camo_scale=3.4, under="fr_lightgrey", number="17", fus_d=11.0)),
    "transport_east_asian": dict(
        label="Kawasaki Ki-56 'Thalia' (Japan)", culture="east_asian", L=14.9, span=19.96, fw=1.6, fh=2.0, nose="glass", pitch=11,
        upsweep=0.06, cylinders=14,
        wing=dict(pos="mid", d=4.4, root=3.6, tip=1.4, dihedral=6, sweep=8, thick=0.15),
        nacelles=[dict(fr=0.24, r=0.66, ahead=1.6, kind="radial", len=4.0)],
        prop=dict(blades=3, r=1.5, blade="#7a5b3a", spinner="#7a5b3a"),
        canopy=dict(type="cabin", d=(1.2, 3.0), h=0.1, crew=2),
        fin=dict(twin=1.0, h=1.6, chord=1.4, above=0.8), tail=dict(span=6.2, chord=1.6, y_frac=0.35, dihedral=4),
        gear=dict(type="retract", nacelle=True, d=4.6, r=0.6, h=1.45, tail_d=13.6),
        defence=[],
        scheme=sch("japan", "ija_green", under="aluminium", fus_d=10.6, tail_code="1-3",
                   marks=[lambda p, wings: wp.region("ija_yellow", lambda P, N: ija_le(p, wings[0], P))])),
})


# How each type's main gear went up, from the aircraft themselves (the default: inward into the wing for
# single-engined types, rearward into the nacelles for twins). 1 inward, 2 outward, 3 rearward, 4 forward;
# +10: the wheel still showed below its pod or nacelle when up.
RETRACT = {
    "fighter_central_european": 2,      # Bf 109: outward into the wing, the narrow track
    "fighter_north_african": 2,         # Spitfire: outward
    "fighter_nordic": 3,                # J 22: rearward into the fuselage sides
    "cas_eastern_european": 13,         # Il-2: rearward into pods, the wheels half out (belly landings)
    "cas_mediterranean": 3,             # Ba.65: rearward into fairings under the wing
    "bomber_anglo_american": 14,        # B-17: forward into the nacelles, the tyres showing
    "transport_anglo_american": 14,     # C-47 and its copies: forward, the tyres showing
    "transport_north_african": 14,
    "transport_low_countries": 14,
    "transport_south_american": 14,
    "transport_eastern_european": 14,
}
for _k, _v in RETRACT.items():
    SPECS[_k].setdefault("gear", {})["retract"] = _v


def build(names=None):
    total = 0
    for name, s in SPECS.items():
        if names and name not in names:
            continue
        m = plane(name, s)
        print(name, len(m.q), "quads")
        total += len(m.q)
    return total


if __name__ == "__main__":
    build(sys.argv[1:] or None)

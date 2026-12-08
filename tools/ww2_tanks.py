"""Hand-built tanks (tools/vox.py kit), from reference photographs and published dimensions.

M4A3(75)W Sherman (USA, 1944): hull 5.84 m long, 2.62 m wide, 2.74 m high; 16.56 in (0.42 m) T54E1 steel
chevron tracks on 2.11 m centres; three VVSS bogies a side with two 20 in (0.508 m) road wheels and a return
roller each; 13-tooth front sprocket, rear idler; welded hull with 47-degree glacis and two driver's hoods;
rounded three-piece transmission cover; cast turret with rear bustle, M34A1 rotor-shield mantlet and the 75 mm
M3 gun; commander's vision cupola, loader's hatch and a .50 cal on the roof.

    python tools/ww2_tanks.py
"""
import math

import numpy as np
from PIL import Image

import vox
from vox import (decal, bare_star, lettering, Kit, PX, fill, vshade, wshade, bevel, grime, rect, seam_h, seam_v, rivets, weld, louvres, disc, tread, at,
                 hexc, TEX)

OD = "#5f6442"          # olive drab, clean pack-style paint
OD_DARK = "#4b5036"
CAST = "#62664a"
STEEL = "#3a3a36"
RUBBER = "#262624"
MUD = "#5d4c34"


def track_textures(prefix="track_t54"):
    """T54E1 steel chevron track: outer face (chevron grousers), inner face (guide horns, rubber bushings), edge
    (end connectors with wedge bolts). One tile = 4 links = 0.608 m (u) by the track width (v)."""
    W, H = 64, 32
    r = np.random.default_rng(54)
    out = np.zeros((H, W, 3), np.float32)
    inn = np.zeros((H, W, 3), np.float32)
    edge = np.zeros((8, W, 3), np.float32)
    steel, dark, worn = hexc("#4a4844"), hexc("#242321"), hexc("#7d7a72")
    for x in range(W):
        k = x % 16                                    # 16 px a link
        for y in range(H):
            n = 0.92 + r.random() * 0.16
            yy = abs(y - H / 2 + 0.5) / (H / 2)       # 0 at the centre line, 1 at the edges
            if yy > 0.82:                             # end connectors
                c = steel * 0.8 if k not in (0, 15) else dark
                if k in (6, 7) and yy > 0.9:
                    c = worn                           # wedge bolt
            elif k in (0, 15):
                c = dark                               # gap between links
            else:
                chev = abs(k - 3 - yy * 7) < 1.6       # chevron grouser: a V across the link
                c = worn if chev else steel
            out[y, x] = c * n
            # inner face: smooth plate, guide horns in the middle, rubber bushings at the pins
            if yy < 0.14 and 4 <= k <= 11:
                ci = steel * 1.15
            elif k in (0, 1, 14, 15):
                ci = hexc("#1c1c1a")
            else:
                ci = steel * 0.85
            inn[y, x] = ci * n
    for x in range(W):
        k = x % 16
        for y in range(8):
            edge[y, x] = (dark if k in (0, 15) else steel * (0.9 if y in (0, 7) else 0.75)) * (0.92 + r.random() * 0.16)
    # mud caught in the links
    for img in (out, inn):
        m = r.random((H, W)) < 0.12
        img[m] = img[m] * 0.5 + hexc(MUD) * 0.5
    for name, img in ((prefix + "_out", out), (prefix + "_in", inn), (prefix + "_edge", edge)):
        Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8)).save(f"{TEX}/{name}.png")


TILE = 0.608


def track_loop(k, circles, z0, z1, thick=0.085, prefix="track_t54"):
    """the track run round its wheels (a convex loop), texture running with travel ("k" group)"""
    from combat import hull2d
    pts = []
    for cx, cy, r in circles:
        for i in range(24):
            a = 2 * math.pi * i / 24
            pts.append((cx + (r + 0.005) * math.cos(a), cy + (r + 0.005) * math.sin(a)))
    loop = hull2d(pts)
    n = len(loop)
    en = []
    for i in range(n):
        (ax, ay), (bx, by) = loop[i], loop[(i + 1) % n]
        l = math.hypot(bx - ax, by - ay) or 1
        en.append(((by - ay) / l, -(bx - ax) / l))
    outer = []
    for i in range(n):
        nx, ny = en[i - 1][0] + en[i][0], en[i - 1][1] + en[i][1]
        l = math.hypot(nx, ny) or 1
        outer.append((loop[i][0] + nx / l * thick, loop[i][1] + ny / l * thick))
    with k.group("k", 0, 0, 1 / TILE):
        d = 0.0
        for i in range(n):
            j = (i + 1) % n
            a, b, oa, ob = loop[i], loop[j], outer[i], outer[j]
            seg = math.dist(oa, ob)
            u0, u1 = d / TILE, (d + seg) / TILE
            d += seg
            nx, ny = en[i]
            k.tiled(prefix + "_out", [(oa[0], oa[1], z0), (ob[0], ob[1], z0), (ob[0], ob[1], z1), (oa[0], oa[1], z1)],
                    [(u0, 0), (u1, 0), (u1, 1), (u0, 1)], (nx, ny, 0))
            k.tiled(prefix + "_in", [(a[0], a[1], z0), (b[0], b[1], z0), (b[0], b[1], z1), (a[0], a[1], z1)],
                    [(u0, 0), (u1, 0), (u1, 1), (u0, 1)], (-nx, -ny, 0))
            for z, s in ((z0, -1), (z1, 1)):
                k.tiled(prefix + "_edge", [(a[0], a[1], z), (b[0], b[1], z), (ob[0], ob[1], z), (oa[0], oa[1], z)],
                        [(u0, 1), (u1, 1), (u1, 0), (u0, 0)], (0, 0, s))


def octagon(cy, cz, r, n=8, phase=None):
    phase = math.pi / n if phase is None else phase
    return [(cy + r * math.sin(phase + 2 * math.pi * i / n), cz + r * math.cos(phase + 2 * math.pi * i / n)) for i in range(n)]


def barrel(k, x0, x1, y, z, r0, r1, paint, n=8):
    """a gun barrel along x: an octagonal tube tapering from r0 to r1, with a muzzle face"""
    ra = [(x0, yy, zz) for yy, zz in octagon(y, z, r0, n)]
    rb = [(x1, yy, zz) for yy, zz in octagon(y, z, r1, n)]
    k.loft([ra, rb], paint, part="barrel")


def armour(base=OD, seed=0, mud=0.45, blotch=0.25):
    return [fill(base, 0.015, seed, blotch * 0.4), vshade(1.06, 0.92), grime(MUD, mud * 0.6, 0.35, seed + 1), bevel()]


def cast(base=CAST, seed=0):
    """cast armour: rough, mottled, rounded light"""
    return [fill(base, 0.025, seed, 0.15), vshade(1.12, 0.84), bevel(1.2, 0.7)]


def sherman():
    track_textures()
    k = Kit("tank_anglo_american", 5.84)
    zc, tw = 1.09, 0.42                    # track centre and width
    zh = 0.86                              # lower hull side
    zs = 1.31                              # sponson side (overall width 2.62)
    yb, yd = 1.12, 1.90                    # sponson bottom, deck
    xr, xg0, xg1 = -2.82, 2.50, 1.58       # hull rear, glacis bottom and top
    gl = lambda s: (xg0 + (xg1 - xg0) * s, yb + (yd - yb) * s)    # a point up the glacis

    # ---- lower hull between the tracks
    k.box(xr + 0.08, 0.46, -zh, 2.30, yb, zh, {"*": armour(OD_DARK, 1, 0.9), "bottom": [fill(OD_DARK), grime(MUD, 2, 0.7)]}, "lower")

    # ---- upper hull: sides, deck, glacis, rear plate, sponson floors
    side = [(xr, yb), (xg0, yb), (xg1, yd), (-2.62, yd), (xr, yb + 0.08)]
    side_paint = armour(OD, 2) + [seam_h(0.06), rivets(0.03, 0.2), seam_v(1.9), weld([(0.2, 0.06), (0.2, 0.75)]),
                                  rect(2.3, 0.2, 3.6, 0.62, None, mul=0.95)]
    for z, o in ((zs, 1), (-zs, -1)):
        marks = [decal("z", o, bare_star(-0.75, 1.5, 0.3), 0.5)]
        k.face([(x, y, z) for x, y in side], (0, 0, o), side_paint + marks, "hull_side")
    deck_paint = [fill(OD, 0.015, 5, 0.2), bevel(),
                  rect(0.12, 0.5, 1.15, 2.12, None, outline="#2f3320"),          # engine deck doors (rear, left in image)
                  louvres(0.18, 0.62, 1.05, 2.0, every=4),
                  rect(1.25, 0.35, 2.25, 1.15, None, outline="#2f3320"),         # hatch covers
                  rect(1.25, 1.47, 2.25, 2.27, None, outline="#2f3320"),
                  rivets(0.04, 0.25), rivets(-0.05, 0.25, from_bottom=True)]
    k.face([(-2.62, yd, -zs), (xg1, yd, -zs), (xg1, yd, zs), (-2.62, yd, zs)], (0, 1, 0), deck_paint, "deck")
    glacis_paint = armour(OD, 3, 0.2) + [seam_h(0.05), weld([(0.0, 0.04), (2.62, 0.04)]),
                                          rect(0.25, 0.85, 0.55, 1.0, "#2a2c22"), rect(2.07, 0.85, 2.37, 1.0, "#2a2c22")]   # periscope slots
    k.face([gl(1) + (-zs,), gl(1) + (zs,), gl(0) + (zs,), gl(0) + (-zs,)], (0.67, 0.75, 0), glacis_paint, "glacis")
    rear_paint = armour(OD, 4, 0.3) + [seam_h(0.08), rect(0.3, 0.15, 0.6, 0.3, "#8c2a1e"), rect(2.02, 0.15, 2.32, 0.3, "#8c2a1e")]
    k.face([(-2.62, yd, -zs), (-2.62, yd, zs), (xr, yb + 0.08, zs), (xr, yb + 0.08, -zs)], (-0.96, 0.25, 0), rear_paint, "rear_plate")
    for zz in (1, -1):
        k.face([(xr, yb, zz * zh), (xg0, yb, zz * zh), (xg0, yb, zz * zs), (xr, yb, zz * zs)], (0, -1, 0), [fill(OD_DARK), grime(MUD, 2, 0.6)], "sponson_floor")

    # ---- transmission cover: the rounded cast nose, bolted in three pieces, and the final drives
    nose = [(2.26, 0.46), (2.58, 0.48), (2.78, 0.6), (2.86, 0.8), (2.78, 1.0), (xg0, yb), (2.26, yb)]
    nose_paint = {"*": cast(CAST, 6) + [grime(MUD, 0.4, 0.5, 7)],
                  "side": cast(CAST, 6) + [grime(MUD, 0.5, 0.6, 8)]}
    k.prism_z(nose, -1.0, 1.0, nose_paint, "nose")
    for zz in (-0.36, 0.36):                                     # the flanges between the three castings
        k.prism_z([(2.62, 0.5), (2.80, 0.62), (2.89, 0.8), (2.81, 1.01), (2.6, 1.08)], zz - 0.03, zz + 0.03,
                  [fill(CAST, 0.02, 9), bevel(1.3, 0.6)], "flange")
    for zz in (1, -1):                                           # tow eyes
        k.box(2.82, 0.52, zz * 0.62 - 0.07, 2.95, 0.66, zz * 0.62 + 0.07, [fill(STEEL), bevel()], "tow")

    # ---- driver's hoods with periscopes, hull machine gun, headlight guards
    ang = -math.degrees(math.atan2(yd - yb, xg0 - xg1))
    for zz in (-0.55, 0.55):
        px, py = gl(0.6)
        k.box(px - 0.45, py, zz - 0.3, px, py + 0.16, zz + 0.3, {"*": cast(CAST, 10), "top": cast(CAST, 10) + [rect(0.12, 0.18, 0.3, 0.42, "#202219")]},
              "hood", rot=("z", ang, (px, py, 0)))
    mx, my = gl(0.38)
    k.box(mx - 0.08, my - 0.12, 0.33, mx + 0.1, my + 0.12, 0.57, cast(CAST, 11), "mg_ball")
    barrel(k, mx + 0.1, mx + 0.45, my, 0.45, 0.025, 0.022, [fill(STEEL, 0.03), bevel()])
    for zz in (1, -1):
        hx, hy = gl(0.92)
        k.box(hx - 0.05, hy, zz * 1.12 - 0.09, hx + 0.12, hy + 0.14, zz * 1.12 + 0.09, [fill("#c8c4b0"), bevel()], "headlight")
        k.box(hx - 0.1, hy, zz * 1.12 - 0.13, hx + 0.18, hy + 0.02, zz * 1.12 + 0.13, [fill(STEEL)], "guard")

    # ---- fenders over the tracks, front and rear
    for zz in (1, -1):
        k.box(2.5, yb - 0.02, zz * (zc - 0.24), 2.98, yb + 0.02, zz * (zc + 0.24), armour(OD, 12, 0.6), "fender",
              rot=("z", -14, (2.5, yb, 0)))
        k.box(xr - 0.28, yb + 0.02, zz * (zc - 0.24), xr + 0.05, yb + 0.06, zz * (zc + 0.24), armour(OD, 13, 0.6), "fender")

    # ---- rear: exhaust deflector, air cleaners, tail lights
    k.box(xr - 0.12, 0.62, -0.8, xr + 0.02, 1.0, 0.8, {"*": armour(OD_DARK, 14), "back": armour(OD_DARK, 14) + [louvres(0.05, 0.05, 1.55, 0.35, 3)]}, "deflector")
    for zz in (0.62, -0.62):
        k.prism_y(octagon(xr - 0.12, zz, 0.15, 8), 1.1, 1.62, [fill("#4d5331", 0.04, 15), vshade(), bevel()], "air_cleaner")
    # ---- engine deck stowage: shovel, axe and pick handles
    for i, zz in enumerate((-0.9, -0.75, 0.85)):
        k.box(-2.4, yd, zz - 0.03, -1.1, yd + 0.05, zz + 0.03, [fill("#8a6a44", 0.06, 16 + i), bevel()], "tool")
        k.box(-1.2, yd, zz - 0.09, -1.0, yd + 0.04, zz + 0.09, [fill(STEEL)], "tool_head")
    # lifting rings and the antenna base
    for x in (-2.3, 1.2):
        for zz in (1.15, -1.15):
            k.box(x - 0.06, yd, zz - 0.02, x + 0.06, yd + 0.1, zz + 0.02, [fill(STEEL)], "lift_ring")

    # ---- running gear, both sides
    rw = 0.254
    bogies = [-1.55, -0.05, 1.45]
    circles = []
    wheel_face = [disc(RUBBER, 0.2, OD, OD_DARK, 0.28, spokes=0, bolts=6, holes=0), vox.custom(lambda img, f: None)]
    spoke_face = [disc(RUBBER, 0.16, OD, OD_DARK, 0.25, spokes=5, bolts=5)]
    for side in (1, -1):
        z = side * zc
        for bx in bogies:
            # the bogie bracket and its volute springs, the arms, the return roller on top
            k.box(bx - 0.17, 0.30, z - side * 0.25, bx + 0.17, 0.82, z + side * 0.06,
                  {"*": cast(CAST, 20) + [grime(MUD, 0.4, 0.6, 21)], "side": cast(CAST, 20) + [rect(0.06, 0.08, 0.28, 0.2, None, mul=0.75), grime(MUD, 0.35, 0.7, 22)]}, "bracket")
            for dx in (-0.09, 0.09):
                k.prism_y(octagon(bx + dx, z + side * 0.12, 0.07, 8), 0.34, 0.62, [fill(STEEL, 0.05), vshade(1.2, 0.7)], "volute")
            for dx, a in ((-1, 25), (1, -25)):
                k.box(bx + dx * 0.05, 0.3, z - 0.05, bx + dx * 0.33, 0.4, z + 0.05, cast(CAST, 23), "arm",
                      rot=("z", a * 0, (bx, 0.35, 0)))
            k.box(bx - 0.32, 0.84, z - side * 0.24, bx + 0.12, 0.9, z + side * 0.02, cast(CAST, 24), "roller_arm")
            for dx in (-0.33, 0.33):
                x = bx + dx
                circles.append((x, rw, rw))
                with k.group("w", x, rw, rw):
                    k.wheel(x, rw, z - 0.1, rw, 0.17, wheel_face, [tread(RUBBER, 0.06, 0.8)], sides=16, part="road_wheel")
                    k.wheel(x, rw, z + 0.1, rw, 0.17, wheel_face, [tread(RUBBER, 0.06, 0.8)], sides=16, part="road_wheel")
            ry = 0.9
            with k.group("w", bx - 0.12, ry + 0.11, -0.11):
                k.wheel(bx - 0.12, ry + 0.11, z, 0.11, 0.36, [disc(RUBBER, 0.25, OD, STEEL, 0.35)], [tread(RUBBER, 0.05)], sides=12, part="return_roller")
            if side == 1:
                circles.append((bx - 0.12, ry + 0.11, 0.11))
        # sprocket (13 teeth, two rings) and the idler
        sx, sy, sr = 2.38, 0.80, 0.36
        with k.group("w", sx, sy, sr):
            for dz in (-0.12, 0.12):
                k.wheel(sx, sy, z + dz, sr, 0.07, [disc(STEEL, 0.12, OD, OD_DARK, 0.3, bolts=8, holes=6)], [fill(STEEL)],
                        part="sprocket", star=(13, 0.05))
            k.wheel(sx, sy, z, sr - 0.1, 0.2, [disc(OD, 0.05, OD, OD_DARK, 0.4, bolts=8)], [fill(OD_DARK)], sides=12, part="sprocket_hub")
        ix, iy, ir = -2.50, 0.56, 0.30
        with k.group("w", ix, iy, ir):
            for dz in (-0.1, 0.1):
                k.wheel(ix, iy, z + dz, ir, 0.15, spoke_face, [fill(STEEL)], sides=16, part="idler")
        if side == 1:
            circles += [(sx, sy, sr - 0.02), (ix, iy, ir)]
        track_loop(k, circles, z - tw / 2, z + tw / 2)

    # ---- turret: cast, rounded, with the rear bustle; traverses as one ("t")
    tx, tz = 0.15, 0.0
    yt = yd

    def ring(scale, back, flat):
        pts = []
        for i in range(20):
            a = 2 * math.pi * i / 20
            x = tx - 0.05 + math.cos(a) * 1.0 * scale
            z = tz + math.sin(a) * 0.98 * scale
            if math.cos(a) < 0:
                x -= back * (-math.cos(a)) ** 2      # the bustle
            x = min(x, tx + flat + 0.05)              # flat face for the mantlet
            pts.append((x, z))
        return pts
    tur_side = [fill(CAST, 0.025, 30, 0.15), wshade(yd, yd + 0.76, 1.12, 0.8),
                decal("z", 1, bare_star(tx - 0.15, yd + 0.4, 0.22), 0.12), decal("z", -1, bare_star(tx - 0.15, yd + 0.4, 0.22), 0.12)]
    tur_paint = {"side": tur_side, "top": [fill(CAST, 0.02, 31, 0.3), bevel()], "*": tur_side}
    with k.group("t", tx, 0, 0, tz):
        k.prism_y(ring(0.95, 0.30, 0.72), yt, yt + 0.32, tur_paint, "turret", top=ring(1.0, 0.36, 0.74), caps=(False, False))
        k.prism_y(ring(1.0, 0.36, 0.74), yt + 0.32, yt + 0.62, tur_paint, "turret", top=ring(0.9, 0.3, 0.66), caps=(False, False))
        k.prism_y(ring(0.9, 0.3, 0.66), yt + 0.62, yt + 0.76, tur_paint, "turret", top=ring(0.74, 0.22, 0.52), caps=(False, True))
        yr = yt + 0.76
        # commander's vision cupola (rear right) with its hatch open, loader's hatch (left), periscopes, vent
        cx, cz = tx - 0.32, tz + 0.36
        k.prism_y(octagon(cx, cz, 0.36, 12), yr - 0.02, yr + 0.18,
                  {"side": [fill(CAST, 0.02, 32), vshade(), vox.custom(lambda img, f: img.__setitem__((slice(2, 5), slice(None)), img[2:5] * 0.35)), bevel()],
                   "*": [fill(CAST, 0.02, 33), bevel()]}, "cupola")
        k.box(cx - 0.42, yr + 0.18, cz - 0.28, cx - 0.36, yr + 0.7, cz + 0.28, cast(CAST, 34), "hatch_open")
        k.prism_y(octagon(tx - 0.05, tz - 0.42, 0.24, 10), yr - 0.02, yr + 0.05, [fill(CAST, 0.02, 35), bevel()], "loader_hatch")
        for px_, pz_ in ((tx + 0.35, tz - 0.3), (tx + 0.3, tz + 0.15)):
            k.box(px_ - 0.08, yr - 0.02, pz_ - 0.06, px_ + 0.08, yr + 0.12, pz_ + 0.06,
                  {"front": [fill("#2b2d24"), rect(0.02, 0.03, -0.02, 0.09, "#7f99a8")], "*": [fill(CAST, 0.02, 36), bevel()]}, "periscope")
        k.box(tx - 0.45, yr - 0.02, tz - 0.1, tx - 0.25, yr + 0.08, tz + 0.1, [fill(CAST), bevel()], "vent")
        # .50 cal on the cupola's pintle
        k.box(cx - 0.05, yr + 0.18, cz - 0.03, cx + 0.05, yr + 0.5, cz + 0.03, [fill(STEEL)], "pintle")
        k.box(cx - 0.25, yr + 0.48, cz - 0.07, cx + 0.25, yr + 0.62, cz + 0.07, [fill("#2c2c2a", 0.05), bevel()], "m2_receiver")
        barrel(k, cx + 0.25, cx + 1.25, yr + 0.55, cz, 0.04, 0.03, [fill("#2c2c2a"), bevel()], n=6)
        k.box(cx + 0.15, yr + 0.34, cz - 0.1, cx + 0.3, yr + 0.48, cz + 0.08, [fill("#4d5331"), bevel()], "ammo_can")
        # stowage box on the bustle and the antenna
        k.box(tx - 1.36, yt + 0.25, tz - 0.45, tx - 1.18, yt + 0.6, tz + 0.45, armour(OD, 37, 0.2), "bustle_box")
        k.box(tx - 0.87, yr - 0.02, tz - 0.61, tx - 0.84, yr + 1.6, tz - 0.58, [fill("#2a2a28")], "antenna")
    # ---- mantlet and gun: elevate on the trunnions ("e")
    gx, gy = tx + 0.73, yt + 0.4
    with k.group("e", gx, gy, 0):
        k.box(gx + 0.02, yt + 0.12, -0.5, gx + 0.2, yt + 0.62, 0.5,
              {"front": cast(CAST, 40) + [rivets(0.05, 0.14), rivets(-0.06, 0.14, from_bottom=True),
                                          rect(0.66, 0.2, 0.78, 0.3, "#151612")],         # coaxial MG port
               "*": cast(CAST, 40)}, "rotor_shield")
        k.box(gx + 0.2, yt + 0.22, -0.24, gx + 0.38, yt + 0.55, 0.2, cast(CAST, 41) + [rivets(0.04, 0.1)], "gun_shield")
        barrel(k, gx + 0.38, gx + 0.62, gy, -0.02, 0.085, 0.075, [fill(CAST, 0.02, 42), bevel()])
        barrel(k, gx + 0.62, gx + 2.75, gy, -0.02, 0.058, 0.052, [fill(OD, 0.03, 43), vshade(1.15, 0.8), bevel()])
        barrel(k, gx + 2.75, gx + 2.82, gy, -0.02, 0.062, 0.062, [fill(OD_DARK, 0.03, 44), bevel()])
        k.box(gx + 0.38, yt + 0.42, 0.24, gx + 0.46, yt + 0.5, 0.32, [fill("#151612")], "coax")
    seat = [round(tx - 0.32, 3), round(yt + 0.4, 3), round(tz + 0.36, 3)]
    meta = {"label": "M4A3(75)W Sherman (USA)", "culture": "anglo_american", "kind": "tank",
            "turret": [tx, tz], "seat": seat, "crew": [seat, [1.75, 1.2, -0.55], [1.75, 1.2, 0.55], [round(tx, 3), 1.6, -0.35], [round(tx - 0.3, 3), 1.6, 0.2]],
            "chimney": [-2.9, 0.9], "engine": "tank", "tracks": True, "muzzle": [round(gx + 2.82, 3), round(gy, 3)]}
    return k.build(meta)


if __name__ == "__main__":
    m = sherman()
    print(m.name, len(m.q), "quads")

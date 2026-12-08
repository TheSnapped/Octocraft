"""Every ground vehicle but the hand-tuned Sherman (tools/ww2_tanks.py), built with the vox kit from published
dimensions, scale drawings and photographs, in the clean style of the popular Minecraft WW2 packs (Call to Battle,
Zero Ordinary Vehicles): flat armour plates (each one painted, with its rivets, welds, hatches, vision slits and
markings), working running gear (wheels turn, tracks run), a traversing turret and an elevating gun, and the kit
crews hung on the outside: tools, spare track, jerrycans, stowage, smoke dischargers, aerials.

Three builders read one spec per vehicle:
  tank(name, s)      plated hull and lower hull (side profiles, side slope), suspension type, turret, gun
  apc(name, s)       half-tracks, armoured cars, carriers and scout cars
  car(name, s)       jeeps, field cars, light trucks

    python tools/ww2_armour.py [name ...]
"""
import math
import sys

import numpy as np
from PIL import Image

import vox
from vox import Kit, PX, fill, clean, vshade, bevel, rect, disc, tread, hexc, custom, glassy, frames, TEX
import ww2_paint as wp
from ww2_paint import C, col
from ww2_tanks import track_loop, octagon, barrel, TILE
from combat import hull2d

STEEL = "#3a3a36"
RUBBER = "#262624"
GUN = "#2b2b29"
WOOD = "#7a5a3a"


# ---------------------------------------------------------------- track textures (one tile = 0.608 m)

def track_textures(prefix, style, seed=1):
    """'plain' (Pz IV: skeleton links, centre guide horns), 'waffle' (T-34: cast waffle plates, a horn every other
    link), 'rubber' (half-track band with chevron cleats), 'small' (light tanks: narrow plain links)"""
    W, H = 64, 32
    r = np.random.default_rng(seed)
    out = np.zeros((H, W, 3), np.float32)
    inn = np.zeros((H, W, 3), np.float32)
    edge = np.zeros((8, W, 3), np.float32)
    steel, dark, worn = hexc("#4a4844"), hexc("#222120"), hexc("#7a776f")
    link = {"plain": 13, "waffle": 16, "rubber": 8, "small": 10}[style]
    for x in range(W):
        kx = x % link
        for y in range(H):
            n = 0.92 + r.random() * 0.16
            yy = abs(y - H / 2 + 0.5) / (H / 2)
            if style == "rubber":
                c = hexc("#2a2a28")
                if abs(kx - 3 - yy * 3) < 1.2 and yy > 0.15:
                    c = hexc("#3b3b38")
            elif kx == 0:
                c = dark
            elif style == "waffle":
                c = worn if ((x // 4 + y // 4) % 2 == 0 and 2 < kx < link - 2) else steel
            else:
                c = worn if (yy > 0.25 and (kx in (3, 4) or kx in (link - 4, link - 3))) else steel
                if yy > 0.88:
                    c = steel * 0.8
            out[y, x] = c * n
            if yy < 0.12 and (style != "waffle" or (x // link) % 2 == 0) and 2 < kx < link - 2:
                ci = steel * 1.2
            elif kx in (0, 1, link - 1):
                ci = dark
            else:
                ci = steel * (0.55 if style == "rubber" else 0.85)
            inn[y, x] = ci * n
    for x in range(W):
        kx = x % link
        for y in range(8):
            edge[y, x] = (dark if kx == 0 else steel * (0.9 if y in (0, 7) else 0.72)) * (0.92 + r.random() * 0.16)
    for img in (out, inn):
        m = r.random((H, W)) < 0.1
        img[m] = img[m] * 0.5 + hexc("#5d4c34") * 0.5
    for name, img in ((prefix + "_out", out), (prefix + "_in", inn), (prefix + "_edge", edge)):
        Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8)).save(f"{TEX}/{name}.png")


TRACKS = {}


def track(style):
    prefix = "track_" + style
    if prefix not in TRACKS:
        track_textures(prefix, style, len(TRACKS) + 3)
        TRACKS[prefix] = True
    return prefix


# ---------------------------------------------------------------- plated bodies

def plated(k, prof, hw, ops, part="hull", slope=0.0, y0=None, skip_bottom=False, z0=0.0, front_ops=None, skip_top=False):
    """a body of flat plates from a convex side profile (x, y) extruded across +/- hw (centred on z0);
    slope: the sides lean in by this many degrees above y0 (T-34, Pz 38, armoured cars)"""
    prof = hull2d(prof)
    y0 = min(y for _, y in prof) if y0 is None else y0
    t = math.tan(math.radians(slope))
    half = lambda y: hw - max(0.0, y - y0) * t
    n = len(prof)
    for sg in (1, -1):
        pts = [(x, y, z0 + sg * half(y)) for x, y in prof]
        k.face(pts, (0, 0.0 if not slope else math.sin(math.radians(slope)), sg * math.cos(math.radians(slope))) if slope else (0, 0, sg),
               ops, part + "_side")
    cx = sum(x for x, _ in prof) / n
    cy = sum(y for _, y in prof) / n
    for i in range(n):
        (xa, ya), (xb, yb) = prof[i], prof[(i + 1) % n]
        if abs(xa - xb) < 1e-6 and abs(ya - yb) < 1e-6:
            continue
        nx, ny = (yb - ya), -(xb - xa)
        if nx * ((xa + xb) / 2 - cx) + ny * ((ya + yb) / 2 - cy) < 0:
            nx, ny = -nx, -ny
        if skip_bottom and ny < -0.9:
            continue
        if skip_top and ny > 0.9:
            continue
        pts = [(xa, ya, z0 - half(ya)), (xb, yb, z0 - half(yb)), (xb, yb, z0 + half(yb)), (xa, ya, z0 + half(ya))]
        use = front_ops if (front_ops is not None and nx > 0.5) else ops
        k.face(pts, (nx, ny, 0), use, part)


def tank_ops(s, extra=()):
    """the shared world-space paint of a vehicle: base, camouflage, markings, dust, plate edges"""
    pt = s["paint"]
    ops = [fill(C.get(pt["base"], pt["base"]), 0.012, 3, 0.05)]
    if pt.get("camo"):
        ops.append(wp.camo(pt["camo"], pt.get("scale", 1.4), pt.get("seed", 3), pt.get("cover", 0.35), pt.get("edge", 0.0)))
    if pt.get("mottle"):
        ops.append(wp.mottle(pt["mottle"], pt.get("mottle_scale", 0.3), pt.get("mottle_cover", 0.35), 5, ny=(-2, 2)))
    ops += list(extra)
    ops.append(wp.weathering(0.05))
    ops.append(wp.dust("#7a6a4c", pt.get("dust_h", 0.9), 0.4))
    ops.append(bevel(1.12, 0.78))
    return ops


# ---------------------------------------------------------------- fittings

def box(k, x0, y0, z0, x1, y1, z1, colour, part, rot=None, bev=True):
    k.box(x0, y0, z0, x1, y1, z1, [clean(C.get(colour, colour))] + ([bevel()] if bev else []), part, rot=rot)


def cyl_x(k, x0, x1, y, z, r, paint, n=10, part="cyl"):
    rings = [[(x, y + r * math.sin(2 * math.pi * (j + .5) / n), z + r * math.cos(2 * math.pi * (j + .5) / n)) for j in range(n)] for x in (x0, x1)]
    k.loft(rings, paint, part)


def cyl_z(k, x, y, z0, z1, r, paint, n=10, part="cyl"):
    rings = [[(x + r * math.cos(2 * math.pi * (j + .5) / n), y + r * math.sin(2 * math.pi * (j + .5) / n), z) for j in range(n)] for z in (z0, z1)]
    k.loft(rings, paint, part)


def cyl_y(k, x, z, y0, y1, r, paint, n=10, part="cyl", r1=None):
    r1 = r if r1 is None else r1
    rings = [[(x + rr * math.cos(2 * math.pi * (j + .5) / n), y, z + rr * math.sin(2 * math.pi * (j + .5) / n)) for j in range(n)] for y, rr in ((y0, r), (y1, r1))]
    k.loft(rings, paint, part)


def mg(k, x, y, z, length=0.6, yaw=0.0, pitch=0.0, r=0.018, jacket=0.0, shield=None, part="mg"):
    """a machine gun pointing along +x (before yaw about y): barrel, perforated jacket, receiver, ammo"""
    rot = [("z", pitch, (x, y, z)), ("y", yaw, (x, y, z))]
    k.box(x, y - r, z - r, x + length, y + r, z + r, [clean(GUN)], part, rot=rot)
    if jacket:
        k.box(x, y - jacket, z - jacket, x + length * 0.7, y + jacket, z + jacket,
              [clean("#33332f"), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 3)), img[:, ::3] * 0.5))], part, rot=rot)
    k.box(x - 0.28, y - 0.04, z - 0.03, x, y + 0.05, z + 0.03, [clean("#2f2f2c"), bevel()], part, rot=rot)
    k.box(x - 0.42, y - 0.03, z - 0.02, x - 0.28, y + 0.02, z + 0.02, [clean(WOOD)], part + "_stock", rot=rot)
    k.box(x - 0.2, y - 0.12, z - 0.05, x - 0.08, y - 0.04, z + 0.05, [clean("#4d5331")], part + "_ammo", rot=rot)
    if shield:
        w, h, sc = shield
        k.box(x + 0.05, y - h * 0.35, z - w / 2, x + 0.09, y + h * 0.65, z + w / 2, [clean(C.get(sc, sc)), bevel()], "gun_shield", rot=rot)


def crewman(k, x, y, z, helmet="#4a4f35", uniform="#5d5a3e", face="#c9a17e"):
    k.box(x - 0.17, y - 0.3, z - 0.2, x + 0.13, y + 0.02, z + 0.2, [clean(uniform), bevel()], "crew_body")
    k.box(x - 0.11, y + 0.02, z - 0.11, x + 0.11, y + 0.24, z + 0.11, {"x+": [clean(face), rect(0.04, 0.08, 0.18, 0.11, "#3a3025")], "*": [clean(face)]}, "crew_head")
    k.box(x - 0.14, y + 0.19, z - 0.14, x + 0.14, y + 0.3, z + 0.14, [clean(helmet), bevel()], "crew_helmet")


def jerrycan(k, x, y, z, colour, rot=0.0):
    k.box(x - 0.17, y, z - 0.08, x + 0.17, y + 0.47, z + 0.08,
          {"z+": [clean(C.get(colour, colour)), rect(0.03, 0.05, 0.31, 0.42, None, mul=0.82)],
           "z-": [clean(C.get(colour, colour)), rect(0.03, 0.05, 0.31, 0.42, None, mul=0.82)], "*": [clean(C.get(colour, colour)), bevel()]},
          "jerrycan", rot=("y", rot, (x, y, z)) if rot else None)
    k.box(x - 0.12, y + 0.47, z - 0.03, x + 0.04, y + 0.53, z + 0.03, [clean(C.get(colour, colour))], "jerrycan_handle")


def drum(k, x, y, z, r=0.29, h=0.88, axis="y", colour="#45493a"):
    paint = [clean(C.get(colour, colour)), custom(lambda img, f: img.__setitem__((slice(None), slice(img.shape[1] // 3, img.shape[1] // 3 + 1)), img[:, img.shape[1] // 3:img.shape[1] // 3 + 1] * 0.6))]
    if axis == "y":
        cyl_y(k, x, z, y, y + h, r, paint, 12, "drum")
    elif axis == "x":
        cyl_x(k, x - h / 2, x + h / 2, y, z, r, paint, 12, "drum")
    else:
        cyl_z(k, x, y, z - h / 2, z + h / 2, r, paint, 12, "drum")


def tools(k, x, y, z, side=1, length=1.4):
    """a shovel, an axe and a crowbar in their brackets on a fender or deck"""
    box(k, x, y, z - 0.03, x + length * 0.75, y + 0.04, z + 0.03, WOOD, "tool_shaft", bev=False)
    box(k, x + length * 0.75, y, z - 0.1, x + length * 0.95, y + 0.03, z + 0.1, STEEL, "shovel")
    box(k, x - 0.1, y, z + side * 0.12 - 0.025, x + length * 0.55, y + 0.04, z + side * 0.12 + 0.025, WOOD, "axe_handle", bev=False)
    box(k, x - 0.2, y, z + side * 0.12 - 0.07, x - 0.08, y + 0.04, z + side * 0.12 + 0.07, STEEL, "axe_head")
    box(k, x + 0.1, y, z - side * 0.13 - 0.02, x + length, y + 0.035, z - side * 0.13 + 0.02, STEEL, "crowbar")
    for dx in (0.15, length * 0.6):
        box(k, x + dx - 0.02, y - 0.01, z - 0.18, x + dx + 0.02, y + 0.06, z + 0.18, "#2b2b29", "bracket", bev=False)


def spare_links(k, x, y, z, n, along="z", pitch=0.17, width=0.4, slope=0.0, normal_x=False):
    """spare track links hung on the hull: a row of chunky links"""
    for i in range(n):
        if along == "z":
            zz = z - (n - 1) * width * 0.55 / 2 + i * width * 0.55
            k.box(x - 0.02, y, zz - width * 0.24, x + 0.05, y + pitch, zz + width * 0.24,
                  [clean("#46443f"), custom(lambda img, f: img.__setitem__((slice(None, None, 3), slice(None)), img[::3] * 0.6)), bevel()], "spare_link",
                  rot=("z", slope, (x, y, zz)) if slope else None)
        else:
            xx = x + i * pitch * 1.05
            k.box(xx, y, z - width / 2, xx + pitch, y + 0.05, z + width / 2,
                  [clean("#46443f"), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 3)), img[:, ::3] * 0.6)), bevel()], "spare_link")


def headlight(k, x, y, z, r=0.09, colour="#3a3a36", notek=False):
    if notek:
        k.box(x - 0.08, y, z - 0.07, x + 0.05, y + 0.1, z + 0.07, {"x+": [clean("#222222"), rect(0.02, 0.06, 0.12, 0.08, "#c9c0a0")], "*": [clean(C.get(colour, colour)), bevel()]}, "notek")
        return
    cyl_x(k, x - 0.14, x, y, z, r, {"strip": [clean(C.get(colour, colour)), vshade()], "front": [clean("#d8d2b8"), rect(0.04, 0.04, -0.04, -0.04, "#f2eccf")], "*": [clean(C.get(colour, colour))]}, 10, "headlight")


def antenna(k, x, y, z, h):
    box(k, x - 0.05, y, z - 0.05, x + 0.05, y + 0.1, z + 0.05, "#2b2b29", "antenna_base")
    box(k, x - 0.012, y + 0.1, z - 0.012, x + 0.012, y + h, z + 0.012, "#222220", "antenna", bev=False)


def smoke_dischargers(k, x, y, z, n=3, side=1, yaw=40):
    for i in range(n):
        xx = x - i * 0.11
        k.box(xx - 0.045, y - 0.045, z - 0.045, xx + 0.045, y + 0.045, z + 0.2, [clean("#3d3f33"), bevel()], "smoke_discharger",
              rot=[("x", -side * 35, (xx, y, z))])


def exhaust_pipe(k, x0, x1, y, z, r=0.06):
    cyl_x(k, x0, x1, y, z, r, [clean("#5b3f2c"), vshade(1.1, 0.7)], 8, "exhaust")


def muffler(k, x, y, z0, z1, r):
    cyl_z(k, x, y, z0, z1, r, {"strip": [clean("#5a3e2b"), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 6)), img[:, ::6] * 0.7))], "*": [clean("#4a3426")]}, 12, "muffler")


# ---------------------------------------------------------------- running gear

def road_wheel_paint(s, holes=0, spokes=0, steel_rim=False):
    pt = s["paint"]
    body = C.get(pt.get("wheel", pt["base"]), pt.get("wheel", pt["base"]))
    return [disc(STEEL if steel_rim else RUBBER, 0.18, body, "#3d3d38", 0.26, spokes=spokes, bolts=8, holes=holes)]


def running_gear(k, s, z):
    """suspension, wheels, sprocket and idler on one side; returns the circles the track runs round"""
    rg = s["gear"]
    typ = rg["type"]
    r = rg["r"]
    yw = rg.get("y", r)
    circles = []
    side = 1 if z > 0 else -1
    zo = z
    tw = s["tw"]
    face = road_wheel_paint(s, holes=rg.get("holes", 0), spokes=rg.get("spokes", 0), steel_rim=rg.get("steel_rim", False))
    arm = [clean(C.get(s["paint"]["base"], s["paint"]["base"])), bevel()]
    inner = z - side * tw * 0.75
    for i, x in enumerate(rg["xs"]):
        circles.append((x, yw, r))
        with k.group("w", x, yw, r):
            if rg.get("dual", True):
                for dz in (-tw * 0.26, tw * 0.26):
                    k.wheel(x, yw, z + dz, r, tw * 0.36, face, [tread(RUBBER if not rg.get("steel_rim") else STEEL, 0.06, 0.8)], sides=16, part="road_wheel")
            else:
                k.wheel(x, yw, z, r, tw * 0.8, face, [tread(RUBBER, 0.06, 0.8)], sides=18, part="road_wheel")
        if typ == "christie":                         # a swing arm from the hull to the hub
            box(k, x - 0.05, yw - 0.06, inner - 0.05, x + 0.4, yw + 0.06, inner + 0.05, s["paint"]["base"], "swing_arm",
                rot=("z", 18, (x, yw, inner)))
        elif typ == "bellcrank" and i % 2 == 0 and i + 1 < len(rg["xs"]):
            xm = (x + rg["xs"][i + 1]) / 2
            box(k, x, yw - 0.05, inner - 0.05, rg["xs"][i + 1], yw + 0.05, inner + 0.05, s["paint"]["base"], "bellcrank")
            box(k, xm - 0.08, yw, inner - 0.08, xm + 0.08, yw + r * 1.6, inner + 0.08, s["paint"]["base"], "crank_spring")
    # bogies: a bracket and leaf spring over each group of wheels
    for b in rg.get("bogies", []):
        x0, x1 = b
        xm = (x0 + x1) / 2
        k.box(x0 - 0.05, yw + r * 0.3, inner - 0.07, x1 + 0.05, yw + r * 0.55, inner + side * 0.06, arm, "bogie_beam")
        k.box(xm - 0.12, yw + r * 0.1, inner - 0.1, xm + 0.12, yw + r * 1.5, inner + side * 0.08, arm, "bogie_bracket")
        if typ in ("leaf", "skirt"):
            for j in range(4):                       # the leaf spring, leaves stacked
                ww = (x1 - x0) * (0.55 - j * 0.1)
                k.box(xm - ww / 2, yw + r * 0.6 + j * 0.035, inner - 0.05, xm + ww / 2, yw + r * 0.6 + j * 0.035 + 0.03, inner + 0.05,
                      [clean("#3f3f3a")], "leaf_spring")
        if typ == "vvss":
            for dx in (-0.08, 0.08):
                cyl_y(k, xm + dx, inner + side * 0.12, yw + r * 0.4, yw + r * 1.3, 0.06, [clean(STEEL), vshade(1.2, 0.7)], 8, "volute")
    for rx, ry, rr in rg.get("rollers", []):
        with k.group("w", rx, ry, -rr):
            k.wheel(rx, ry, z, rr, tw * 0.75, [disc(RUBBER, 0.25, C.get(s["paint"]["base"], s["paint"]["base"]), STEEL, 0.35)], [tread(RUBBER, 0.05)], sides=12, part="return_roller")
        box(k, rx - 0.04, ry - 0.04, inner - 0.04, rx + 0.04, ry + 0.04, z, s["paint"]["base"], "roller_stub")
        circles.append((rx, ry, rr))
    sx, sy, sr, teeth = rg["sprocket"]
    with k.group("w", sx, sy, sr):
        for dz in (-tw * 0.28, tw * 0.28):
            k.wheel(sx, sy, z + dz, sr, 0.06, [disc(STEEL, 0.12, C.get(s["paint"]["base"], s["paint"]["base"]), "#3d3d38", 0.32, bolts=10, holes=rg.get("sprocket_holes", 6))],
                    [fill(STEEL)], part="sprocket", star=(teeth, 0.045))
        k.wheel(sx, sy, z, sr * 0.6, tw * 0.5, [disc(STEEL, 0.05, C.get(s["paint"]["base"], s["paint"]["base"]), "#3d3d38", 0.45, bolts=8)], [fill(STEEL)], sides=12, part="sprocket_hub")
    circles.append((sx, sy, sr - 0.02))
    ix, iy, ir = rg["idler"]
    with k.group("w", ix, iy, ir):
        for dz in ((-tw * 0.26, tw * 0.26) if rg.get("dual", True) else (0.0,)):
            k.wheel(ix, iy, z + dz, ir, tw * 0.3 if rg.get("dual", True) else tw * 0.7,
                    [disc(STEEL, 0.14, C.get(s["paint"]["base"], s["paint"]["base"]), "#3d3d38", 0.25, spokes=rg.get("idler_spokes", 6), bolts=6)],
                    [fill(STEEL)], sides=16, part="idler")
    circles.append((ix, iy, ir))
    track_loop(k, circles, z - tw / 2, z + tw / 2, thick=rg.get("thick", 0.07), prefix=track(rg.get("track", "plain")))


# ---------------------------------------------------------------- turret and gun

def plan(shape, l, w, front_w=0.6, rear_w=0.8, bustle=0.0, flat=0.85):
    """a turret's plan (x forward, z) about its own centre"""
    if shape == "box":
        return [(l / 2, -w * front_w / 2), (l / 2 - l * 0.12, -w / 2), (-l / 2, -w * rear_w / 2 - (w - w * rear_w) / 4), (-l / 2 - bustle, -w * rear_w / 2 * 0.9),
                (-l / 2 - bustle, w * rear_w / 2 * 0.9), (-l / 2, w * rear_w / 2 + (w - w * rear_w) / 4), (l / 2 - l * 0.12, w / 2), (l / 2, w * front_w / 2)]
    if shape == "hex":
        return [(l / 2, -w * front_w / 2), (l * 0.05, -w / 2), (-l / 2, -w * rear_w / 2), (-l / 2, w * rear_w / 2), (l * 0.05, w / 2), (l / 2, w * front_w / 2)]
    if shape in ("round", "cast"):
        pts = []
        for i in range(20):
            a = 2 * math.pi * i / 20
            x = math.cos(a) * l / 2
            zz = math.sin(a) * w / 2
            if math.cos(a) < 0:
                x -= bustle * (-math.cos(a)) ** 2
            x = min(x, l / 2 * flat)
            pts.append((x, zz))
        return pts
    if shape == "facet":                              # Crusader: many angled faces
        return [(l / 2, -w * 0.28), (l * 0.3, -w / 2), (-l * 0.3, -w / 2), (-l / 2, -w * 0.35), (-l / 2, w * 0.35), (-l * 0.3, w / 2), (l * 0.3, w / 2), (l / 2, w * 0.28)]
    raise ValueError(shape)


def turret(k, s, ops):
    t = s["turret"]
    tx, tz, ty = t["x"], t.get("z", 0.0), t["y"]
    l, w, h = t["l"], t["w"], t["h"]
    shape = t["shape"]
    shrink = t.get("shrink", 0.82)
    base = plan(shape, l, w, t.get("front_w", 0.6), t.get("rear_w", 0.8), t.get("bustle", 0.0), t.get("flat", 0.85))
    top = plan(shape, l * shrink, w * shrink, t.get("front_w", 0.6), t.get("rear_w", 0.8), t.get("bustle", 0.0) * shrink, t.get("flat", 0.85))
    off = lambda pts, dx=0.0: [(tx + x + dx, tz + z) for x, z in pts]
    tops = t.get("top_shift", 0.0)
    yr = ty + h
    with k.group("t", tx, 0, 0, tz):
        if shape in ("round", "cast"):
            mid = plan(shape, l * 1.02, w * 1.02, bustle=t.get("bustle", 0.0) * 1.05, flat=t.get("flat", 0.85))
            k.prism_y(off(base), ty, ty + h * 0.45, ops, "turret", top=off(mid), caps=(False, False))
            k.prism_y(off(mid), ty + h * 0.45, ty + h, ops, "turret", top=off(top, tops), caps=(False, True))
        else:
            k.prism_y(off(base), ty, ty + h, ops, "turret", top=off(top, tops), caps=(False, True))
        # the turret ring collar
        k.prism_y([(tx + w * 0.47 * math.cos(a), tz + w * 0.47 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 17)[:-1]], ty - 0.06, ty,
                  [clean("#34352f")], "turret_ring")
        # cupola: a short drum with vision blocks, the hatch open
        cu = t.get("cupola")
        if cu:
            cx, cz, cr, ch = tx + cu[0], tz + cu[1], cu[2], cu[3]
            k.prism_y([(cx + cr * math.cos(a), cz + cr * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 13)[:-1]], yr - 0.02, yr + ch,
                      {"side": ops + [wp.world(lambda P, N, y=yr + ch * 0.55: (col("#151615"), (np.abs(P[:, 1] - y) < ch * 0.16) & (np.abs(N[:, 1]) < 0.5)))],
                       "*": ops}, "cupola")
            k.box(cx - cr * 0.95, yr + ch, cz - 0.04, cx - cr * 0.9 + 0.03, yr + ch + cr * 1.5, cz + 0.04, ops, "cupola_hatch") if cu[4] == "open" else \
                k.prism_y([(cx + cr * 0.9 * math.cos(a), cz + cr * 0.9 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 13)[:-1]], yr + ch, yr + ch + 0.04, ops, "cupola_hatch")
        for hx, hz, hr in t.get("hatches", []):          # flush round hatches (T-34 1942's pair)
            k.prism_y([(tx + hx + hr * math.cos(a), tz + hz + hr * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 11)[:-1]], yr - 0.01, yr + 0.05, ops, "hatch")
        for px_, pz_ in t.get("periscopes", []):
            k.box(tx + px_ - 0.07, yr - 0.01, tz + pz_ - 0.06, tx + px_ + 0.07, yr + 0.1, tz + pz_ + 0.06,
                  {"x+": [clean("#2b2d24"), rect(0.02, 0.03, -0.02, 0.07, "#7f99a8")], "*": ops}, "periscope")
        if t.get("box"):                                 # stowage bin on the turret rear
            bx0, bx1, bh = t["box"]
            k.box(tx + bx0, ty + 0.1, tz - w * 0.42, tx + bx1, ty + 0.1 + bh, tz + w * 0.42, ops + [wp.lines_x([tx + (bx0 + bx1) / 2], 0.7)], "turret_bin")
        if t.get("smoke"):                               # smoke dischargers either side (Pz IV G)
            for sd in (1, -1):
                smoke_dischargers(k, tx + l * 0.35, ty + h * 0.55, tz + sd * w * 0.5, 3, sd)
        if t.get("antenna"):
            ax, az, ah = t["antenna"]
            antenna(k, tx + ax, yr, tz + az, ah)
        if t.get("mg_top"):                              # an AA / commander's MG on the roof
            mx, mz = t["mg_top"]
            box(k, tx + mx - 0.03, yr, tz + mz - 0.03, tx + mx + 0.03, yr + 0.35, tz + mz + 0.03, STEEL, "mg_post")
            mg(k, tx + mx + 0.15, yr + 0.38, tz + mz, 0.8, jacket=0.0, r=0.02)
        if t.get("rear_mg"):                             # Chi-Ha's rear ball MG
            k.box(tx - l / 2 - 0.05, ty + h * 0.45, tz - 0.08, tx - l / 2 + 0.05, ty + h * 0.62, tz + 0.08, [clean("#2b2b29"), bevel()], "rear_mg_ball")
            k.box(tx - l / 2 - 0.35, ty + h * 0.52, tz - 0.015, tx - l / 2, ty + h * 0.55, tz + 0.015, [clean(GUN)], "rear_mg")
        for crew in t.get("crew_out", []):
            crewman(k, tx + crew[0], yr + 0.25, tz + crew[1], s["paint"].get("helmet", "#4a4f35"), s["paint"].get("uniform", "#5d5a3e"))
    g = t["gun"]
    gx, gy = tx + g.get("x", l / 2 * t.get("flat", 1.0)), ty + g.get("y", h * 0.5)
    with k.group("e", gx, gy, 0):
        mt = g.get("mantlet", ("box", 0.5, 0.35, 0.16))
        kind, mw, mh, md = mt
        if kind == "box":
            k.box(gx - 0.04, gy - mh / 2, tz - mw / 2, gx + md, gy + mh / 2, tz + mw / 2, ops, "mantlet")
        elif kind == "round":                            # a rounded cast mantlet (T-34, Pz IV external)
            rings = [[(gx + md * f, gy + mh / 2 * math.sin(2 * math.pi * (j + .5) / 12) * sc, tz + mw / 2 * math.cos(2 * math.pi * (j + .5) / 12) * (0.95 if f > 0 else 1))
                      for j in range(12)] for f, sc in ((-0.2, 1.0), (0.5, 1.0), (1.0, 0.8))]
            k.loft(rings, ops, "mantlet")
        elif kind == "pz4":                              # the Pz IV's external mantlet: a box with rounded ends
            k.box(gx - 0.04, gy - mh / 2, tz - mw / 2, gx + md, gy + mh / 2, tz + mw / 2, ops, "mantlet")
            for sd in (1, -1):
                cyl_y(k, gx + md * 0.5, tz + sd * mw / 2, gy - mh / 2, gy + mh / 2, md * 0.55, ops, 8, "mantlet_end")
        x0 = gx + md
        ln = g["len"]
        sleeve = g.get("sleeve", (0.45, g["r"] * 1.7))
        barrel(k, x0, x0 + sleeve[0], gy, tz, sleeve[1], sleeve[1] * 0.92, ops, n=10)
        barrel(k, x0 + sleeve[0], x0 + ln, gy, tz, g["r"], g["r"] * 0.88, ops, n=10)
        mb = g.get("brake")
        end = x0 + ln
        if mb == "double":                               # double-baffle muzzle brake (KwK 40)
            for dx in (0.0, 0.2):
                k.box(end + dx, gy - g["r"] * 2.0, tz - g["r"] * 2.0, end + dx + 0.12, gy + g["r"] * 2.0, tz + g["r"] * 2.0,
                      {"x+": [clean(GUN), rect(0.03, 0.03, -0.03, -0.03, "#111111")], "*": [clean(GUN), bevel()]}, "muzzle_brake")
            barrel(k, end + 0.12, end + 0.2, gy, tz, g["r"] * 1.2, g["r"] * 1.2, [clean(GUN)], n=8)
            end += 0.32
        elif mb == "single":
            k.box(end, gy - g["r"] * 1.8, tz - g["r"] * 1.8, end + 0.2, gy + g["r"] * 1.8, tz + g["r"] * 1.8, [clean(GUN), bevel()], "muzzle_brake")
            end += 0.2
        elif mb == "collar":
            barrel(k, end - 0.08, end, gy, tz, g["r"] * 1.25, g["r"] * 1.25, ops, n=10)
        if g.get("coax"):
            cz_ = tz + g["coax"]
            k.box(gx + md - 0.02, gy - 0.03, cz_ - 0.03, gx + md + 0.12, gy + 0.03, cz_ + 0.03, [clean("#151612")], "coax")
    s["_muzzle"] = [round(end, 3), round(gy, 3)]
    s["_gun_y"] = gy


# ---------------------------------------------------------------- tank

def tank(name, s):
    k = Kit(name, s["L"])
    tw, zc = s["tw"], s["zc"]
    marks = [m(s) for m in s.get("marks", [])]
    ops = tank_ops(s, marks)
    up = s["upper"]
    lo = s["lower"]
    plated(k, lo["prof"], lo["hw"], ops, "lower_hull", skip_bottom=False)
    plated(k, up["prof"], up["hw"], ops, "hull", slope=up.get("slope", 0.0), y0=up.get("y0"))
    for f in s.get("plates", []):                        # extra plated parts (Pz IV superstructure front, M13 sponsons...)
        plated(k, f["prof"], f["hw"], ops, f.get("part", "plate"), slope=f.get("slope", 0.0), z0=f.get("z0", 0.0))
    fe = s.get("fenders")
    if fe:
        x0, x1, y, zi, zo = fe
        for sd in (1, -1):
            k.box(x0, y, sd * zi, x1, y + 0.025, sd * zo, ops, "fender")
            k.box(x1, y - 0.18, sd * zi, x1 + 0.25, y + 0.025, sd * zo, ops, "fender_front", rot=("z", -35, (x1, y, 0)))
    for side in (1, -1):
        running_gear(k, s, side * zc)
    if s.get("skirt"):                                   # armoured skirts over the suspension (S35, AMC 35, M13)
        x0, x1, y0, y1, zz = s["skirt"]
        for sd in (1, -1):
            k.face([(x0, y0, sd * zz), (x1, y0, sd * zz), (x1 + 0.1, y1, sd * zz), (x0 - 0.05, y1, sd * zz)], (0, 0, sd), ops, "skirt")
            k.face([(x0, y0, sd * zz), (x0 - 0.05, y1, sd * zz), (x0 - 0.05, y1, sd * (zz - 0.04)), (x0, y0, sd * (zz - 0.04))], (-1, 0, 0), ops, "skirt")
    turret(k, s, ops)
    for e in s.get("extras", []):
        e(k, s, ops)
    t = s["turret"]
    seat = [round(t["x"] - t["l"] * 0.15, 3), round(t["y"] + 0.2, 3), round(t.get("z", 0.0) + 0.2, 3)]
    meta = {"label": s["label"], "culture": s["culture"], "kind": "tank", "turret": [t["x"], t.get("z", 0.0)], "seat": seat,
            "crew": [seat] + s.get("crew", []), "chimney": s.get("chimney", [-s["L"] / 2, 1.0]), "muzzle": s["_muzzle"],
            "engine": "tank", "tracks": True}
    return k.build(meta)


# ---------------------------------------------------------------- marking helpers (functions of the spec)

def side_mark(draw_fn, facing=0.5, test=None):
    """a marking on both hull sides; draw_fn(sign) -> draw"""
    def make(s):
        ops = wp.both_sides(draw_fn, facing, "z", test)

        def op(img, f):
            for o in ops:
                o(img, f)
        return op
    return make


def front_mark(draw, sign=1, facing=0.3, test=None):
    return lambda s: wp.mark("x", sign, draw, facing, test)


def top_mark(draw, test=None, facing=0.6):
    return lambda s: wp.mark("y", 1, draw, facing, test)


def turret_side(draw_fn, s_ref, facing=0.3):
    """markings on the turret sides only (above the hull deck)"""
    def make(s):
        y = s["turret"]["y"]
        return side_mark(draw_fn, facing, lambda P: P[:, 1] > y + 0.02)(s)
    return make


def hull_side(draw_fn, facing=0.5, y_max=None):
    def make(s):
        ym = y_max if y_max is not None else s["turret"]["y"] - 0.01
        return side_mark(draw_fn, facing, lambda P: P[:, 1] < ym)(s)
    return make


def ex(fn):
    """wrap a fittings function as a spec extra"""
    return fn


# ---------------------------------------------------------------- the tanks

def pz4_extras(k, s, ops):
    b = s["paint"]["base"]
    # driver's visor and hull MG ball on the superstructure front plate
    k.box(1.66, 1.42, -0.62, 1.72, 1.55, -0.3, {"x+": [clean(C.get(b, b)), rect(0.05, 0.05, 0.27, 0.07, "#151615")], "*": ops}, "driver_visor")
    cyl_x(k, 1.62, 1.72, 1.5, 0.48, 0.12, ops, 10, "mg_ball")
    k.box(1.72, 1.49, 0.465, 2.05, 1.51, 0.495, [clean(GUN)], "hull_mg")
    # brake access hatches on the glacis, the tow shackles on the nose
    k.box(1.95, 1.13, -0.95, 2.45, 1.17, -0.2, ops, "brake_hatch", rot=("z", -9, (2.2, 1.15, 0)))
    k.box(1.95, 1.13, 0.2, 2.45, 1.17, 0.95, ops, "brake_hatch", rot=("z", -9, (2.2, 1.15, 0)))
    for sd in (1, -1):
        box(k, 2.85, 0.62, sd * 0.75 - 0.06, 3.0, 0.78, sd * 0.75 + 0.06, STEEL, "tow_shackle")
    # spare track links on the front plate, Notek and headlights
    spare_links(k, 2.66, 0.96, 0.0, 7, "z", 0.12, 0.38, slope=40)
    headlight(k, 1.95, 1.3, -1.05, notek=True)
    headlight(k, 1.95, 1.3, 1.05, 0.08)
    # tools on the left fender, jack and fire extinguisher, spare wheels on the right
    tools(k, -1.6, 1.08, -1.32, -1, 1.5)
    cyl_x(k, -0.1, 0.3, 1.18, -1.32, 0.09, [clean("#b0261f")], 8, "extinguisher")
    for i, x in enumerate((-2.2, -1.7)):
        k.wheel(x, 1.33, 1.3, 0.235, 0.09, road_wheel_paint(s), [tread(RUBBER)], sides=16, part="spare_wheel")
    # engine deck hatches and air intakes, the radio operator's and driver's hatches
    # (painted as outlines on the deck plates in pz4_marks); the muffler and exhausts across the rear
    muffler(k, -3.08, 0.85, -0.65, 0.35, 0.17)
    exhaust_pipe(k, -3.12, -2.95, 1.0, 0.55, 0.05)
    box(k, -3.0, 0.62, -0.5, -2.92, 1.0, -0.35, STEEL, "starter_crank")
    # air intake/outlet louvre boxes on the hull sides behind the tracks' top run
    for sd in (1, -1):
        k.box(-2.3, 1.15, sd * 1.14, -1.4, 1.48, sd * 1.2, {"z+" if sd > 0 else "z-": [clean(C.get(b, b)), custom(lambda img, f: img.__setitem__((slice(None, None, 3), slice(None)), img[::3] * 0.45)), bevel()], "*": ops}, "louvre")
    antenna(k, -2.3, 1.78, 0.95, 2.0)


def pz4_marks(s):
    return [wp.outline_rect(1.0, 1.5, -0.95, -0.3), wp.outline_rect(1.0, 1.5, 0.3, 0.95),     # front hatches
            wp.outline_rect(-2.6, -1.4, -0.9, -0.1), wp.outline_rect(-2.6, -1.4, 0.1, 0.9),    # engine deck
            wp.grille(-1.25, -0.95, -0.95, -0.4, 0.05), wp.grille(-1.25, -0.95, 0.4, 0.95, 0.05)]


def t34_extras(k, s, ops):
    # driver's hatch and hull MG on the glacis, two exhaust pipes and the transmission access at the rear
    k.box(1.95, 1.1, -0.65, 2.45, 1.18, -0.1, {"*": ops + [wp.front_rect(-0.6, -0.15, 1.13, 1.17, "#151615", facing=0.1)]}, "driver_hatch", rot=("z", -30, (2.2, 1.14, 0)))
    cyl_x(k, 2.15, 2.35, 1.12, 0.48, 0.11, ops, 10, "mg_mount")
    k.box(2.3, 1.11, 0.465, 2.62, 1.13, 0.495, [clean(GUN)], "hull_mg", rot=("z", -10, (2.3, 1.12, 0.48)))
    for sd in (1, -1):
        exhaust_pipe(k, -3.07, -2.9, 1.1, sd * 0.55, 0.075)
        box(k, 2.82, 0.75, sd * 0.85 - 0.05, 3.0, 0.86, sd * 0.85 + 0.05, STEEL, "tow_hook")
    # external fuel tanks on the sides of the rear hull, spare tracks on the hull sides, the unditching log
    for sd in (1, -1):
        for x in (-1.9, -1.0):
            drum(k, x, 1.42, sd * 1.36, 0.2, 0.72, "x", s["paint"]["base"])
        spare_links(k, 0.2, 1.2, sd * 1.34, 3, "x", 0.18, 0.46)
    cyl_x(k, -2.4, 0.2, 1.32, -1.38, 0.11, [clean("#7a5d3c"), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 5)), img[:, ::5] * 0.75))], 10, "unditching_log")
    headlight(k, 2.3, 1.05, -0.95, 0.08)
    tools(k, 0.4, 1.53, -0.95, -1, 1.2)


def chiha_extras(k, s, ops):
    k.box(2.05, 1.35, -0.6, 2.12, 1.5, -0.25, {"x+": [clean("#2a2b26"), rect(0.03, 0.04, 0.32, 0.1, "#151615")], "*": ops}, "driver_visor")
    cyl_x(k, 2.0, 2.12, 1.42, 0.45, 0.1, ops, 10, "mg_ball")
    k.box(2.12, 1.41, 0.435, 2.5, 1.43, 0.465, [clean(GUN)], "hull_mg")
    # the distinctive handrail aerial round the turret, exhausts and silencer on the right
    for sd in (1, -1):
        box(k, -1.3, 1.85, sd * 0.8 - 0.01, 1.2, 1.87, sd * 0.8 + 0.01, "#2b2b29", "rail_aerial", bev=False)
        for x in (-1.2, 0.0, 1.1):
            box(k, x - 0.01, 1.62, sd * 0.8 - 0.01, x + 0.01, 1.86, sd * 0.8 + 0.01, "#2b2b29", "rail_post", bev=False)
    muffler(k, -2.2, 1.25, 0.94, 1.14, 0.1)
    exhaust_pipe(k, -2.7, -2.25, 1.25, 1.04, 0.05)
    tools(k, -0.8, 1.13, -1.04, -1, 1.1)
    headlight(k, 2.2, 1.48, -1.0, 0.08)


def m13_extras(k, s, ops):
    k.box(1.62, 1.42, -0.55, 1.68, 1.56, -0.2, {"x+": [clean("#2a2b26"), rect(0.03, 0.04, 0.3, 0.1, "#151615")], "*": ops}, "driver_visor")
    for dz in (0.28, 0.45):                               # twin Breda 38 in the hull front mount
        k.box(1.68, 1.47, dz - 0.015, 2.0, 1.5, dz + 0.015, [clean(GUN)], "hull_mg")
    k.box(1.6, 1.38, 0.2, 1.7, 1.6, 0.55, ops, "mg_mount")
    for sd in (1, -1):
        jerrycan(k, -2.2, 1.4, sd * 1.0, "#6e6648")
        jerrycan(k, -1.8, 1.4, sd * 1.0, "#6e6648")
        headlight(k, 1.75, 1.4, sd * 0.95, 0.07)
    tools(k, -0.9, 1.4, 1.0, 1, 1.2)
    k.box(-2.7, 1.25, -0.6, -2.55, 1.55, 0.6, ops, "rear_bin")
    exhaust_pipe(k, -2.75, -2.5, 1.05, 0.7, 0.05)
    antenna(k, -1.8, 1.42, -0.8, 1.6)


def s35_extras(k, s, ops):
    # the cast hull's lifting eyes, the driver's visor, a tail skid for trench crossing, spare tracks
    k.box(2.15, 1.25, -0.5, 2.2, 1.35, -0.2, [clean("#151615")], "driver_visor")
    k.prism_z([(-2.95, 0.9), (-3.6, 0.55), (-3.55, 0.48), (-2.9, 0.75)], -0.35, 0.35, ops, "tail_skid") if s.get("_skid") else None
    for sd in (1, -1):
        box(k, 2.4, 0.95, sd * 0.6 - 0.05, 2.55, 1.05, sd * 0.6 + 0.05, STEEL, "tow_eye")
        headlight(k, 2.3, 1.18, sd * 0.75, 0.07)
    tools(k, -1.0, 1.55, 0.6, 1, 1.2)
    exhaust_pipe(k, -2.7, -2.5, 1.2, -0.6, 0.06)
    antenna(k, -1.6, 1.55, -0.7, 1.4)


def acg_extras(k, s, ops):
    k.box(1.85, 1.15, -0.45, 1.9, 1.27, -0.15, [clean("#151615")], "driver_visor")
    for sd in (1, -1):
        headlight(k, 1.95, 1.2, sd * 0.85, 0.07)
        box(k, 2.15, 0.75, sd * 0.55 - 0.05, 2.3, 0.85, sd * 0.55 + 0.05, STEEL, "tow_eye")
    exhaust_pipe(k, -2.4, -2.2, 1.05, 0.7, 0.05)
    tools(k, -1.0, 1.32, -0.95, -1, 1.1)


def strv_extras(k, s, ops):
    k.box(2.05, 1.38, -0.55, 2.12, 1.5, -0.2, {"x+": [clean("#2a2b26"), rect(0.03, 0.04, 0.3, 0.08, "#151615")], "*": ops}, "driver_visor")
    cyl_x(k, 2.02, 2.12, 1.44, 0.45, 0.1, ops, 10, "mg_ball")
    k.box(2.12, 1.43, 0.435, 2.45, 1.45, 0.465, [clean(GUN)], "hull_mg")
    for sd in (1, -1):
        headlight(k, 2.25, 1.35, sd * 0.95, 0.08)
        spare_links(k, -1.5, 1.2, sd * 1.12, 4, "x", 0.15, 0.36)
    tools(k, -0.5, 1.68, 0.8, 1, 1.4)
    exhaust_pipe(k, -3.2, -3.0, 1.2, 0.7, 0.06)
    exhaust_pipe(k, -3.2, -3.0, 1.2, -0.7, 0.06)


def crusader_extras(k, s, ops):
    # the auxiliary MG turret position plated over on the III, the driver's cab, big external fuel tank on the rear
    k.box(2.05, 1.3, 0.25, 2.12, 1.42, 0.6, [clean("#151615")], "driver_visor")
    cyl_z(k, -3.2, 1.25, -0.95, 0.95, 0.3, [clean(C.get(s["paint"]["base"], s["paint"]["base"])), bevel()], 12, "fuel_tank")
    for sd in (1, -1):
        for x in (-0.6, 0.3, 1.2):
            k.box(x, 1.05, sd * 1.32, x + 0.75, 1.42, sd * 1.4, ops, "stowage_bin")
        headlight(k, 2.3, 1.42, sd * 0.95, 0.07)
    jerrycan(k, -2.5, 1.5, 0.75, "light_stone")
    jerrycan(k, -2.5, 1.5, 0.45, "light_stone")
    k.box(-2.5, 1.48, -0.9, -1.4, 1.75, -0.3, [clean("#8d8466"), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 7)), img[:, ::7] * 0.8)), bevel()], "bedroll")
    antenna(k, -0.9, 1.55, -0.6, 2.2)
    antenna(k, -0.9, 1.55, 0.6, 1.4)


def stuart_extras(k, s, ops):
    k.box(1.62, 1.3, -0.55, 1.68, 1.45, -0.2, {"x+": [clean("#2a2b26"), rect(0.03, 0.04, 0.28, 0.1, "#151615")], "*": ops}, "driver_hood")
    cyl_x(k, 1.6, 1.7, 1.38, 0.42, 0.09, ops, 10, "mg_ball")
    k.box(1.7, 1.37, 0.405, 2.05, 1.39, 0.435, [clean(GUN)], "bow_mg")
    for sd in (1, -1):                                   # the sponson MGs were removed in service: their ports plated
        headlight(k, 1.9, 1.32, sd * 0.85, 0.08)
        box(k, 2.15, 0.75, sd * 0.55 - 0.05, 2.3, 0.85, sd * 0.55 + 0.05, STEEL, "tow_eye")
    tools(k, -1.2, 1.55, 0.75, 1, 1.2)
    k.box(-2.35, 1.0, -0.8, -2.2, 1.45, 0.8, ops, "rear_box")
    antenna(k, -1.4, 1.55, -0.85, 1.8)


def tank_specs():
    T = {}
    T["tank_central_european"] = dict(
        label="Panzerkampfwagen IV Ausf. G (Germany)", culture="central_european", L=5.89, tw=0.40, zc=1.24,
        lower=dict(prof=[(-2.95, 0.42), (2.72, 0.42), (2.97, 0.75), (2.7, 1.05), (-2.95, 1.05)], hw=0.98),
        upper=dict(prof=[(-2.95, 1.05), (2.7, 1.05), (1.65, 1.25), (1.62, 1.78), (-2.75, 1.78), (-2.95, 1.55)], hw=1.14),
        fenders=(-2.95, 2.75, 1.05, 1.14, 1.44),
        gear=dict(type="leaf", r=0.235, xs=[-1.85, -1.35, -0.85, -0.35, 0.15, 0.65, 1.15, 1.65],
                  bogies=[(-1.85, -1.35), (-0.85, -0.35), (0.15, 0.65), (1.15, 1.65)],
                  rollers=[(-1.95, 0.9, 0.1), (-0.65, 0.92, 0.1), (0.55, 0.93, 0.1), (1.6, 0.94, 0.1)],
                  sprocket=(2.45, 0.72, 0.33, 20), idler=(-2.7, 0.58, 0.3), track="plain", holes=6, idler_spokes=8),
        turret=dict(shape="box", x=0.15, z=0.0, y=1.78, l=1.65, w=1.8, h=0.72, front_w=0.6, rear_w=0.9, shrink=0.86,
                    cupola=(-0.55, 0.0, 0.32, 0.26, "open"), box=(-1.25, -0.82, 0.38), smoke=True, antenna=None,
                    crew_out=[(-0.55, 0.0)],
                    gun=dict(len=2.75, r=0.055, brake="double", mantlet=("pz4", 0.7, 0.38, 0.18), coax=0.24, sleeve=(0.35, 0.09))),
        paint=dict(base="dunkelgelb", camo=["olivgruen", "rotbraun"], scale=1.1, cover=0.3, edge=0.25, wheel="dunkelgelb",
                   helmet="#2c2d2b", uniform="#1f1f1f"),
        marks=[hull_side(lambda sg: wp.balkenkreuz(-0.55, 1.42, 0.5, thin=False)),
               turret_side(lambda sg: wp.text("421", 0.05, 2.15, 0.26, "#9e1d1a", "white", flip=sg < 0), None),
               lambda s: wp.mark("x", -1, wp.balkenkreuz(0.0, 1.4, 0.4), 0.5),
               lambda s: _many(pz4_marks(s))],
        extras=[pz4_extras], chimney=[-3.05, 0.85],
        crew=[[1.3, 1.25, -0.55], [1.3, 1.25, 0.55], [0.3, 1.5, 0.4], [0.3, 1.5, -0.4]])
    T["tank_eastern_european"] = dict(
        label="T-34/76 model 1942 'hexagonal turret' (USSR)", culture="eastern_european", L=5.92, tw=0.50, zc=1.25,
        lower=dict(prof=[(-2.96, 0.4), (2.6, 0.4), (2.96, 0.78), (-2.96, 0.95)], hw=0.95),
        upper=dict(prof=[(-2.96, 0.95), (2.96, 0.78), (1.82, 1.48), (-2.55, 1.48), (-2.96, 1.1)], hw=1.5, slope=40, y0=1.0),
        gear=dict(type="christie", r=0.415, dual=True, xs=[-2.05, -1.12, -0.19, 0.74, 1.67],
                  sprocket=(-2.62, 0.6, 0.36, 6), idler=(2.55, 0.55, 0.36), track="waffle", holes=0, spokes=10, thick=0.08),
        turret=dict(shape="hex", x=0.65, z=0.0, y=1.48, l=1.75, w=1.9, h=0.72, front_w=0.62, rear_w=0.7, shrink=0.8,
                    hatches=[(-0.25, -0.35, 0.22), (-0.25, 0.35, 0.22)], periscopes=[(0.3, -0.45), (0.3, 0.45)],
                    gun=dict(len=2.55, r=0.055, brake=None, mantlet=("round", 0.55, 0.36, 0.18), coax=0.2, sleeve=(0.55, 0.085))),
        paint=dict(base="sov_4bo", wheel="sov_4bo", helmet="#3b3a2e", uniform="#5d5a3e"),
        marks=[turret_side(lambda sg: wp.text("За Родину!", 0.6, 2.02, 0.17, "white", flip=sg < 0), None, 0.2),
               turret_side(lambda sg: wp.text("217", 0.45, 1.72, 0.2, "white", flip=sg < 0), None, 0.2),
               lambda s: wp.grille(-2.5, -1.4, -0.5, 0.5, 0.08), lambda s: wp.outline_rect(-2.6, -1.35, -0.6, 0.6)],
        extras=[t34_extras], chimney=[-3.1, 1.1],
        crew=[[1.5, 1.0, -0.5], [1.5, 1.0, 0.5], [0.4, 1.3, 0.35]])
    T["tank_french"] = dict(
        label="SOMUA S35 (France)", culture="french", L=5.38, tw=0.36, zc=0.88,
        lower=dict(prof=[(-2.69, 0.42), (2.2, 0.42), (2.65, 0.8), (2.45, 1.1), (-2.69, 1.1)], hw=0.68),
        upper=dict(prof=[(-2.69, 1.1), (2.45, 1.1), (2.0, 1.45), (1.1, 1.6), (-2.2, 1.6), (-2.69, 1.35)], hw=1.0, slope=12, y0=1.1),
        skirt=(-2.3, 2.0, 0.42, 1.05, 1.08),
        gear=dict(type="leaf", r=0.2, xs=[-1.9, -1.45, -1.0, -0.55, -0.1, 0.35, 0.8, 1.25, 1.7], dual=False,
                  bogies=[(-1.9, -1.45), (-1.0, -0.55), (-0.1, 0.35), (0.8, 1.25)],
                  sprocket=(-2.4, 0.72, 0.32, 12), idler=(2.25, 0.62, 0.3), track="small", rollers=[(-1.0, 0.95, 0.09), (0.6, 0.95, 0.09)]),
        turret=dict(shape="cast", x=0.15, z=0.0, y=1.6, l=1.45, w=1.45, h=0.6, shrink=0.8, flat=0.95,
                    cupola=(-0.25, 0.0, 0.26, 0.3, "closed"),
                    gun=dict(len=1.3, r=0.04, mantlet=("round", 0.35, 0.3, 0.12), coax=0.18, sleeve=(0.25, 0.065))),
        paint=dict(base="fr_green", camo=["fr_brown", "fr_ochre"], scale=1.3, cover=0.33, edge=0.0, wheel="fr_green",
                   helmet="#3f4a3a", uniform="#4a4e3a"),
        marks=[turret_side(lambda sg: wp.roundel("france", 0.1, 1.92, 0.16), None),
               hull_side(lambda sg: wp.text("VERDUN", -0.4, 1.38, 0.13, "white", flip=sg < 0)),
               lambda s: wp.grille(-2.3, -1.6, -0.6, 0.6, 0.06)],
        extras=[s35_extras], chimney=[-2.8, 1.2], crew=[[1.6, 1.25, -0.35]])
    T["tank_low_countries"] = dict(
        label="ACG-1 (AMC 35) (Belgium)", culture="low_countries", L=4.57, tw=0.32, zc=0.95,
        lower=dict(prof=[(-2.28, 0.38), (1.95, 0.38), (2.25, 0.7), (2.0, 0.98), (-2.28, 0.98)], hw=0.76),
        upper=dict(prof=[(-2.28, 0.98), (2.0, 0.98), (1.8, 1.3), (-2.0, 1.36), (-2.28, 1.2)], hw=1.08),
        skirt=(-1.9, 1.7, 0.4, 0.95, 1.12),
        gear=dict(type="leaf", r=0.18, xs=[-1.6, -1.22, -0.84, -0.46, -0.08, 0.3, 0.68, 1.06, 1.44, 1.78], dual=False,
                  bogies=[(-1.6, -1.22), (-0.84, -0.46), (-0.08, 0.3), (0.68, 1.06)],
                  sprocket=(-2.05, 0.62, 0.28, 12), idler=(1.95, 0.55, 0.26), track="small", rollers=[(-0.8, 0.85, 0.08), (0.6, 0.85, 0.08)]),
        turret=dict(shape="box", x=0.2, z=0.0, y=1.33, l=1.3, w=1.3, h=0.62, front_w=0.7, rear_w=0.9, shrink=0.84,
                    cupola=(-0.25, 0.0, 0.24, 0.22, "closed"),
                    gun=dict(len=1.45, r=0.042, mantlet=("box", 0.42, 0.34, 0.12), coax=0.18, sleeve=(0.3, 0.065))),
        paint=dict(base="be_khaki", wheel="be_khaki", helmet="#4a4a3a", uniform="#5d5a3e"),
        marks=[turret_side(lambda sg: wp.roundel("belgium", 0.15, 1.65, 0.15), None),
               lambda s: wp.rivet_rows([1.02, 1.3], 0.12, 0.72), lambda s: wp.grille(-2.0, -1.4, -0.5, 0.5, 0.06)],
        extras=[acg_extras], chimney=[-2.4, 1.05], crew=[[1.4, 1.0, -0.3]])
    T["tank_mediterranean"] = dict(
        label="Carro Armato M13/40 (Italy)", culture="mediterranean", L=4.92, tw=0.26, zc=0.98,
        lower=dict(prof=[(-2.46, 0.4), (2.1, 0.4), (2.46, 0.75), (2.2, 1.08), (-2.46, 1.08)], hw=0.82),
        upper=dict(prof=[(-2.46, 1.08), (2.2, 1.08), (1.65, 1.35), (1.6, 1.62), (-1.9, 1.62), (-2.46, 1.42)], hw=1.1),
        gear=dict(type="leaf", r=0.2, xs=[-1.55, -1.17, -0.79, -0.41, 0.41, 0.79, 1.17, 1.55], dual=True,
                  bogies=[(-1.55, -1.17), (-0.79, -0.41), (0.41, 0.79), (1.17, 1.55)],
                  rollers=[(-1.4, 0.92, 0.08), (-0.2, 0.94, 0.08), (0.95, 0.94, 0.08)],
                  sprocket=(2.1, 0.7, 0.3, 14), idler=(-2.2, 0.55, 0.27), track="small"),
        turret=dict(shape="box", x=0.15, z=0.0, y=1.62, l=1.3, w=1.3, h=0.62, front_w=0.72, rear_w=0.85, shrink=0.8,
                    periscopes=[(0.2, 0.3)], hatches=[(-0.25, 0.0, 0.24)], crew_out=[],
                    gun=dict(len=1.55, r=0.04, brake="collar", mantlet=("box", 0.5, 0.36, 0.1), coax=0.17, sleeve=(0.25, 0.065))),
        paint=dict(base="it_sand", wheel="it_sand", helmet="#7a6a48", uniform="#8a7a52"),
        marks=[lambda s: wp.rivet_rows([1.12, 1.38, 1.58], 0.13, 0.72),
               hull_side(lambda sg: _italian_unit(sg)),
               turret_side(lambda sg: wp.text("3", 0.15, 1.95, 0.2, "white", flip=sg < 0), None),
               lambda s: wp.mark("y", 1, wp.rings(0.15, 0.0, [(0.45, "white"), (0.38, "it_sand")]), 0.7, lambda P: P[:, 1] > 2.2)],
        extras=[m13_extras], chimney=[-2.6, 1.0], crew=[[1.25, 1.25, -0.35], [1.25, 1.25, 0.35]])
    T["tank_east_asian"] = dict(
        label="Type 97 Chi-Ha (Japan)", culture="east_asian", L=5.52, tw=0.33, zc=0.99,
        lower=dict(prof=[(-2.76, 0.4), (2.3, 0.4), (2.6, 0.8), (2.4, 1.1), (-2.76, 1.1)], hw=0.82),
        upper=dict(prof=[(-2.76, 1.1), (2.4, 1.1), (2.0, 1.5), (0.8, 1.62), (-2.0, 1.62), (-2.76, 1.35)], hw=0.92),
        fenders=(-2.76, 2.3, 1.1, 0.92, 1.16),
        gear=dict(type="bellcrank", r=0.27, xs=[-1.75, -1.15, -0.45, 0.25, 0.95, 1.55], dual=True,
                  rollers=[(-1.0, 1.02, 0.09), (0.7, 1.02, 0.09)],
                  sprocket=(2.35, 0.78, 0.3, 12), idler=(-2.5, 0.6, 0.28), track="small"),
        turret=dict(shape="round", x=0.3, z=0.15, y=1.62, l=1.25, w=1.25, h=0.55, shrink=0.75, flat=0.9,
                    cupola=(-0.15, 0.0, 0.22, 0.2, "closed"), rear_mg=True,
                    gun=dict(len=0.95, r=0.05, mantlet=("round", 0.32, 0.3, 0.12), sleeve=(0.2, 0.07))),
        paint=dict(base="ija_sand", camo=["ija_green", "ija_brown"], scale=1.2, cover=0.33, wheel="ija_sand",
                   helmet="#6b6040", uniform="#7a6f48"),
        marks=[lambda s: wp.band("ija_yellow", 0.8, 0.95, lambda P: (P[:, 1] < 1.62) & (P[:, 1] > 1.05)),
               lambda s: wp.mark("x", 1, wp.star(0.15, 1.95, 0.08, "yellow"), 0.5, lambda P: P[:, 1] > 1.62),
               lambda s: wp.band("white", 0.0, 0.62, lambda P: (P[:, 1] > 2.0) & (P[:, 1] < 2.06)),
               lambda s: wp.rivet_rows([1.15, 1.45], 0.12, 0.72)],
        extras=[chiha_extras], chimney=[-2.8, 1.35], crew=[[1.7, 1.2, -0.4], [1.7, 1.2, 0.4]])
    T["tank_nordic"] = dict(
        label="Stridsvagn m/42 (Sweden)", culture="nordic", L=6.21, tw=0.36, zc=1.0,
        lower=dict(prof=[(-3.1, 0.42), (2.75, 0.42), (3.1, 0.8), (2.8, 1.12), (-3.1, 1.12)], hw=0.8),
        upper=dict(prof=[(-3.1, 1.12), (2.8, 1.12), (2.0, 1.68), (-2.7, 1.68), (-3.1, 1.4)], hw=1.17, slope=8, y0=1.12),
        gear=dict(type="leaf", r=0.3, xs=[-1.95, -1.3, -0.5, 0.15, 0.95, 1.6], dual=True,
                  bogies=[(-1.95, -1.3), (-0.5, 0.15), (0.95, 1.6)],
                  rollers=[(-1.6, 1.0, 0.09), (-0.2, 1.02, 0.09), (1.2, 1.02, 0.09)],
                  sprocket=(2.65, 0.78, 0.32, 13), idler=(-2.85, 0.6, 0.3), track="plain", holes=6),
        turret=dict(shape="box", x=0.3, z=0.0, y=1.68, l=1.7, w=1.7, h=0.66, front_w=0.68, rear_w=0.9, shrink=0.84, bustle=0.25,
                    cupola=(-0.5, -0.35, 0.28, 0.24, "open"), crew_out=[(-0.5, -0.35)], antenna=(-0.9, 0.5, 1.8),
                    gun=dict(len=2.4, r=0.055, brake="single", mantlet=("box", 0.6, 0.4, 0.16), coax=0.22, sleeve=(0.4, 0.085))),
        paint=dict(base="se_green", camo=["se_brown", "se_ochre"], scale=1.2, cover=0.32, edge=0.0, wheel="se_green",
                   helmet="#4a5236", uniform="#5a5c44"),
        marks=[turret_side(lambda sg: wp.roundel("sweden", -0.05, 2.02, 0.17), None),
               hull_side(lambda sg: wp.text("8205", 0.6, 1.42, 0.16, "white", flip=sg < 0)),
               lambda s: wp.grille(-2.6, -1.7, -0.7, 0.7, 0.07)],
        extras=[strv_extras], chimney=[-3.2, 1.2], crew=[[1.9, 1.3, -0.4], [1.9, 1.3, 0.4]])
    T["tank_north_african"] = dict(
        label="Crusader III, Cruiser Tank Mk VI (Britain)", culture="north_african", L=5.97, tw=0.36, zc=1.2,
        lower=dict(prof=[(-2.99, 0.4), (2.7, 0.4), (2.99, 0.75), (2.7, 1.05), (-2.99, 1.05)], hw=0.98),
        upper=dict(prof=[(-2.99, 1.05), (2.7, 1.05), (2.1, 1.42), (-2.6, 1.45), (-2.99, 1.25)], hw=1.3),
        gear=dict(type="christie", r=0.4, dual=True, xs=[-2.0, -1.0, 0.0, 1.0, 2.0], spokes=8,
                  sprocket=(-2.65, 0.62, 0.33, 14), idler=(2.6, 0.58, 0.33), track="plain"),
        turret=dict(shape="facet", x=0.35, z=0.0, y=1.45, l=1.55, w=1.6, h=0.56, shrink=0.72,
                    hatches=[(-0.3, -0.3, 0.22), (-0.3, 0.3, 0.22)], periscopes=[(0.25, -0.35), (0.25, 0.35)],
                    crew_out=[(-0.3, 0.3)],
                    gun=dict(len=2.2, r=0.042, mantlet=("box", 0.5, 0.36, 0.18), coax=0.2, sleeve=(0.35, 0.065))),
        paint=dict(base="light_stone", camo=["dark_olive"], scale=1.6, cover=0.3, edge=0.0, wheel="light_stone",
                   helmet="#8d8466", uniform="#a39371"),
        marks=[hull_side(lambda sg: wp.stripes(0.8, 1.25, 0.6, 0.25, ["white", "raf_red", "white"])),
               hull_side(lambda sg: wp.text("T.125987", -1.6, 1.25, 0.09, "white", flip=sg < 0)),
               lambda s: wp.grille(-2.5, -1.3, -0.85, 0.85, 0.07)],
        extras=[crusader_extras], chimney=[-3.3, 1.2], crew=[[1.9, 1.15, 0.4]])
    T["tank_south_american"] = dict(
        label="M3A1 Stuart (Brazil)", culture="south_american", L=4.53, tw=0.295, zc=0.97,
        lower=dict(prof=[(-2.27, 0.42), (1.85, 0.42), (2.27, 0.85), (1.9, 1.15), (-2.27, 1.15)], hw=0.8),
        upper=dict(prof=[(-2.27, 1.15), (1.9, 1.15), (1.6, 1.58), (-2.0, 1.58), (-2.27, 1.4)], hw=1.12),
        gear=dict(type="vvss", r=0.255, xs=[-1.15, -0.55, 0.35, 0.95], dual=True,
                  bogies=[(-1.15, -0.55), (0.35, 0.95)], rollers=[(-0.6, 1.03, 0.1), (0.9, 1.03, 0.1)],
                  sprocket=(1.82, 0.9, 0.3, 14), idler=(-1.95, 0.32, 0.32), track="plain", holes=5),
        turret=dict(shape="cast", x=0.0, z=0.0, y=1.58, l=1.3, w=1.3, h=0.58, shrink=0.82, flat=0.92, bustle=0.12,
                    hatches=[(-0.2, 0.0, 0.3)], periscopes=[(0.25, -0.3), (0.25, 0.3)], mg_top=(-0.35, 0.45),
                    crew_out=[(-0.2, 0.0)],
                    gun=dict(len=1.7, r=0.035, mantlet=("box", 0.52, 0.32, 0.14), coax=0.18, sleeve=(0.3, 0.06))),
        paint=dict(base="od", wheel="od", helmet="#4a4f35", uniform="#6b5a3c"),
        marks=[hull_side(lambda sg: wp.roundel("brazil", -0.6, 1.35, 0.17)),
               hull_side(lambda sg: wp.text("EB 1-21", 0.8, 1.35, 0.12, "white", flip=sg < 0))],
        extras=[stuart_extras], chimney=[-2.4, 1.1], crew=[[1.35, 1.25, -0.4], [1.35, 1.25, 0.4]])
    return T


def _many(ops):
    def op(img, f):
        for o in ops:
            o(img, f)
    return op


def _italian_unit(sg):
    """the Regio Esercito unit rectangle: red for the 1st company, with the platoon's white bars"""
    base = wp.rect_draw(-1.6, 1.35, 0.36, 0.22, "#b3282d")
    bars = [wp.rect_draw(-1.6 + dx, 1.35, 0.04, 0.22, "white") for dx in (-0.06, 0.06)]
    return wp._over(base, *bars)


# ---------------------------------------------------------------- half-tracks, armoured cars, carriers, scout cars

def wheel_set(k, s, x, z, r, width, steer=False, hub_col=None, spokes=0, holes=0):
    hc = hub_col or s["paint"].get("wheel", s["paint"]["base"])
    face = [disc(RUBBER, 0.3, C.get(hc, hc), "#3d3d38", 0.25, spokes=spokes, bolts=6, holes=holes)]
    with k.group("w", x, r, r):
        k.wheel(x, r, z, r, width, face, [tread(RUBBER, 0.07, 0.65)], sides=18, part="wheel")


def mudguard(k, x, z, r, width, ops, front_drop=0.35, rear_drop=0.35):
    """a curved mudguard over a wheel: a strip of plates round the top"""
    pts = []
    for a in np.linspace(math.radians(10), math.radians(170), 7):
        pts.append((x + (r + 0.07) * math.cos(a), r + (r + 0.07) * math.sin(a)))
    for i in range(len(pts) - 1):
        (xa, ya), (xb, yb) = pts[i], pts[i + 1]
        k.face([(xa, ya, z - width / 2), (xb, yb, z - width / 2), (xb, yb, z + width / 2), (xa, ya, z + width / 2)],
               ((xa + xb) / 2 - x, (ya + yb) / 2 - r, 0), ops, "mudguard")


def apc(name, s):
    k = Kit(name, s["L"])
    marks = [m(s) for m in s.get("marks", [])]
    ops = tank_ops(s, marks)
    for part in s["body"]:
        plated(k, part["prof"], part["hw"], ops, part.get("part", "body"), slope=part.get("slope", 0.0), y0=part.get("y0"),
               skip_top=part.get("open_top", False))
    # open-topped compartments: an inner floor and the inside walls in a darker shade
    if s.get("open"):
        x0, x1, y0, y1, hw = s["open"]
        inside = [fill(C.get(s["paint"].get("inside", s["paint"]["base"]), s["paint"].get("inside", s["paint"]["base"])), 0.01), vshade(0.9, 0.6)]
        k.box(x0, y0, -hw, x1, y0 + 0.03, hw, inside, "floor")
        for sg in (1, -1):
            k.face([(x0, y0, sg * hw), (x1, y0, sg * hw), (x1, y1, sg * (hw - s.get("open_slope", 0.0))), (x0, y1, sg * (hw - s.get("open_slope", 0.0)))],
                   (0, 0, -sg), inside, "inner_wall")
        k.face([(x0, y0, -hw), (x0, y0, hw), (x0, y1, hw), (x0, y1, -hw)], (1, 0, 0), inside, "inner_wall")
        k.face([(x1, y0, -hw), (x1, y0, hw), (x1, y1, hw), (x1, y1, -hw)], (-1, 0, 0), inside, "inner_wall")
        for bx in s.get("benches", []):
            for sg in (1, -1):
                k.box(bx[0], y0 + 0.03, sg * (hw - 0.35), bx[1], y0 + 0.45, sg * (hw - 0.02), [clean("#5a4a33"), bevel()], "bench")
    # wheels
    for x, z, r, w_ in s.get("wheels", []):
        for sg in (1, -1):
            wheel_set(k, s, x, sg * z, r, w_, spokes=s.get("spokes", 0), holes=s.get("holes", 5))
            if s.get("mudguards", True):
                mudguard(k, x, sg * z, r, w_ + 0.08, ops)
    # tracks (half-tracks and carriers)
    if s.get("gear"):
        for sg in (1, -1):
            running_gear(k, s, sg * s["zc"])
    # turret (armoured cars)
    if s.get("turret"):
        turret(k, s, ops)
    for e in s.get("extras", []):
        e(k, s, ops)
    crew = [list(c) for c in s.get("crew", [[0.0, 1.0, -0.35]])]
    meta = {"label": s["label"], "culture": s["culture"], "kind": "apc", "seat": crew[0], "crew": crew,
            "chimney": s.get("chimney", [-s["L"] / 2, 1.0]), "engine": "apc"}
    if s.get("gear"):
        meta["tracks"] = True
    if s.get("turret"):
        t = s["turret"]
        meta["turret"] = [t["x"], t.get("z", 0.0)]
        meta["muzzle"] = s["_muzzle"]
    return k.build(meta)


def windscreen(k, x, y0, y1, hw, slope=0.0, frames_n=2, armoured=False, ops=None):
    """a windscreen: glass panes in a frame, optionally with the armoured visor flaps folded down"""
    dx = (y1 - y0) * math.tan(math.radians(slope))
    with k.glass():
        k.face([(x, y0, -hw), (x, y0, hw), (x - dx, y1, hw), (x - dx, y1, -hw)], (math.cos(math.radians(slope)), math.sin(math.radians(slope)), 0),
               [fill(C["glass"], 0.0), glassy(0.28), frames(every_u=2 * hw / max(1, frames_n), at_v=(0.0,), width=2)], "windscreen")
    if armoured and ops is not None:
        k.box(x + 0.02, y0 - 0.32, -hw, x + 0.05, y0 - 0.02, hw, ops, "visor_flap")


def steering_wheel(k, x, y, z, r=0.2):
    k.wheel(x, y, z, r, 0.03, [disc("#1d1d1d", 0.2, "#2a2a28", "#1d1d1d", 0.2, spokes=3)], [fill("#1d1d1d")], sides=12, part="steering_wheel")


def halftrack_251(k, s, ops):
    # MG 34 with its shield at the front of the compartment, a second MG at the rear, the Notek and the vision blocks
    mg(k, 0.55, 1.95, 0.0, 0.62, jacket=0.025, shield=(0.6, 0.45, s["paint"]["base"]))
    mg(k, -2.2, 1.85, 0.4, 0.62, yaw=180, jacket=0.025)
    headlight(k, 2.2, 1.25, -0.7, notek=True)
    for sd in (1, -1):
        headlight(k, 2.25, 1.2, sd * 0.78, 0.08)
        k.box(0.85, 1.55, sd * 0.86, 1.05, 1.65, sd * 0.9, [clean("#151615")], "vision_block")
    tools(k, -1.5, 1.1, 1.02, 1, 1.2)
    jerrycan(k, -2.75, 0.95, 0.6, "dunkelgelb", 90)
    antenna(k, 0.55, 1.75, -0.85, 1.6)
    k.box(-2.85, 0.7, -0.55, -2.75, 1.65, 0.55, ops, "rear_doors")
    crewman(k, 0.35, 1.85, 0.0, "#2c2d2b", "#6a6a58")


def halftrack_m3(k, s, ops):
    # the M49 ring mount over the cab with the .50, two .30s on the skate rail, the front unditching roller
    x0 = 0.55
    k.prism_y([(x0 + 0.55 * math.cos(a), 0.35 + 0.55 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 17)[:-1]], 2.5, 2.56,
              [clean(STEEL), bevel()], "ring_mount")
    for a in (0.6, 2.5, 3.8, 5.6):
        box(k, x0 + 0.5 * math.cos(a) - 0.03, 1.5, 0.35 + 0.5 * math.sin(a) - 0.03, x0 + 0.5 * math.cos(a) + 0.03, 2.5, 0.35 + 0.5 * math.sin(a) + 0.03, STEEL, "ring_post")
    mg(k, x0 + 0.3, 2.68, 0.35, 1.1, r=0.025)
    for zz in (0.9, -0.9):
        mg(k, -1.9, 1.95, zz, 0.6, yaw=-90 if zz > 0 else 90, jacket=0.025)
    cyl_z(k, 3.25, 0.4, -0.95, 0.95, 0.22, [clean("#5f6442"), custom(lambda img, f: img.__setitem__((slice(None, None, 4), slice(None)), img[::4] * 0.7))], 12, "roller")
    for sd in (1, -1):
        box(k, 2.95, 0.35, sd * 0.8 - 0.05, 3.3, 0.45, sd * 0.8 + 0.05, STEEL, "roller_arm")
        headlight(k, 2.5, 1.2, sd * 0.55, 0.09)
    for i, x in enumerate((-2.6, -2.1)):
        jerrycan(k, x, 1.2, 1.15, "od")
    k.box(-2.9, 1.65, -0.9, -1.2, 1.85, 0.9, [clean("#6e6a4e"), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 6)), img[:, ::6] * 0.8)), bevel()], "bedroll") if False else None
    crewman(k, x0 + 0.05, 2.05, 0.35, "#4a4f35", "#6b5a3c")
    crewman(k, 1.0, 1.25, -0.45, "#4a4f35", "#6b5a3c")
    windscreen(k, 1.45, 1.6, 1.98, 0.85, 8, 2, True, ops)


def hoha(k, s, ops):
    mg(k, 0.3, 1.95, 0.4, 0.55, jacket=0.0)
    mg(k, 0.3, 1.95, -0.4, 0.55, jacket=0.0)
    mg(k, -2.6, 1.85, 0.0, 0.55, yaw=180)
    for sd in (1, -1):
        headlight(k, 2.4, 1.3, sd * 0.75, 0.08)
    tools(k, -1.6, 1.15, 1.0, 1, 1.1)
    crewman(k, 0.1, 1.85, 0.0, "#6b6040", "#7a6f48")


def armoured_car(k, s, ops):
    for p in s.get("lights", []):
        headlight(k, *p)
    if s.get("spare"):
        for x, y, z, r in s["spare"]:
            k.wheel(x, y, z, r, 0.2, [disc(RUBBER, 0.3, C.get(s["paint"]["base"], s["paint"]["base"]), "#3d3d38", 0.25, bolts=6, holes=5)], [tread(RUBBER, 0.07)], sides=16, part="spare_wheel")
    for t in s.get("tools", []):
        tools(k, *t)
    for v in s.get("visors", []):
        x, y, z0, z1 = v
        k.box(x, y, z0, x + 0.06, y + 0.1, z1, [clean("#151615")], "visor")
    if s.get("aerial"):
        antenna(k, *s["aerial"])
    if s.get("hull_mg"):
        x, y, z, yaw = s["hull_mg"]
        cyl_x(k, x - 0.08, x + 0.02, y, z, 0.09, ops, 10, "mg_ball") if abs(yaw) < 1 else None
        mg(k, x + 0.25, y, z, 0.45, yaw=yaw, r=0.016)


def carrier(k, s, ops):
    if s.get("bren"):
        x, y, z = s["bren"]
        k.box(x - 0.05, y - 0.25, z - 0.18, x + 0.05, y + 0.1, z + 0.18, ops, "gun_mount")
        k.box(x, y - 0.02, z - 0.012, x + 0.65, y + 0.02, z + 0.012, [clean(GUN)], "bren")
        k.box(x - 0.35, y - 0.04, z - 0.03, x, y + 0.05, z + 0.03, [clean("#2f2f2c")], "bren")
        k.box(x - 0.2, y + 0.05, z - 0.02, x - 0.05, y + 0.22, z + 0.02, [clean("#2f2f2c")], "bren_mag", rot=("z", -12, (x - 0.12, y + 0.05, z)))
    for c_ in s.get("crew_out", []):
        crewman(k, *c_, s["paint"].get("helmet", "#4a4f35"), s["paint"].get("uniform", "#5d5a3e"))
    for p in s.get("lights", []):
        headlight(k, *p)
    for t in s.get("tools", []):
        tools(k, *t)
    for j in s.get("cans", []):
        jerrycan(k, *j)
    if s.get("aerial"):
        antenna(k, *s["aerial"])
    if s.get("tarp"):
        x0, x1, y, z0, z1 = s["tarp"]
        k.box(x0, y, z0, x1, y + 0.22, z1, [clean("#7d7556"), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 5)), img[:, ::5] * 0.8)), bevel()], "tarp")


def scout_car(k, s, ops):
    for sd in (1, -1):
        headlight(k, 2.35, 1.15, sd * 0.6, 0.09)
    cyl_z(k, 2.95, 0.5, -0.95, 0.95, 0.24, [clean("#5f6442"), custom(lambda img, f: img.__setitem__((slice(None, None, 4), slice(None)), img[::4] * 0.7))], 12, "roller")
    for sd in (1, -1):
        box(k, 2.6, 0.45, sd * 0.8 - 0.05, 2.95, 0.55, sd * 0.8 + 0.05, STEEL, "roller_arm")
    # the skate rail round the compartment with the .50 and a .30
    for zz in (0.95, -0.95):
        box(k, -2.3, 1.92, zz - 0.03, 0.6, 1.98, zz + 0.03, STEEL, "skate_rail", bev=False)
    box(k, 0.57, 1.92, -0.95, 0.63, 1.98, 0.95, STEEL, "skate_rail", bev=False)
    mg(k, 0.85, 2.15, 0.45, 1.05, r=0.024)
    box(k, 0.55, 1.95, 0.42, 0.65, 2.15, 0.48, STEEL, "mg_carriage")
    mg(k, -1.4, 2.1, -0.95, 0.6, yaw=90, jacket=0.025)
    windscreen(k, 1.3, 1.5, 1.85, 0.9, 10, 2, True, ops)
    k.box(-2.4, 1.55, -0.85, -2.2, 1.95, 0.85, [clean("#6e6a4e"), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 5)), img[:, ::5] * 0.8)), bevel()], "canvas_roll")
    crewman(k, 0.55, 1.75, 0.45, "#4a4f35", "#6b5a3c")
    crewman(k, 0.9, 1.4, -0.45, "#4a4f35", "#6b5a3c")
    steering_wheel(k, 1.0, 1.55, -0.45)


def apc_specs():
    A = {}
    A["apc_central_european"] = dict(
        label="Sd.Kfz. 251/1 Ausf. C half-track (Germany)", culture="central_european", L=5.8, tw=0.28, zc=0.8,
        body=[dict(prof=[(1.0, 0.75), (2.4, 0.75), (2.85, 1.05), (2.7, 1.3), (1.0, 1.58)], hw=0.72, slope=14, y0=0.75, part="engine"),
              dict(prof=[(-2.85, 0.75), (1.05, 0.75), (1.05, 1.82), (-2.6, 1.72), (-2.85, 1.3)], hw=1.02, slope=16, y0=0.75, open_top=True, part="body")],
        open=(-2.65, 0.95, 0.85, 1.7, 0.86), open_slope=0.25, benches=[(-2.5, 0.5)],
        wheels=[(2.15, 0.83, 0.45, 0.22)],
        gear=dict(type="christie", r=0.32, dual=True, xs=[-2.35, -1.75, -1.15, -0.55, -2.05, -1.45, -0.85], spokes=0, holes=6,
                  sprocket=(0.3, 0.5, 0.3, 12), idler=(-2.6, 0.45, 0.28), track="rubber"),
        paint=dict(base="dunkelgelb", camo=["olivgruen"], scale=1.0, cover=0.3, edge=0.25, wheel="dunkelgelb", inside="#8a7a52"),
        marks=[hull_side(lambda sg: wp.balkenkreuz(-1.4, 1.3, 0.36), 0.5, 3.0),
               hull_side(lambda sg: wp.text("WH-822 641", -0.2, 0.9, 0.08, "white", flip=sg < 0), 0.5, 3.0)],
        extras=[halftrack_251], chimney=[2.0, 0.7],
        crew=[[1.1, 0.95, -0.4], [1.1, 0.95, 0.4]] + [[-2.3 + i * 0.6, 1.0, sd * 0.55] for i in range(4) for sd in (1, -1)])
    A["apc_anglo_american"] = dict(
        label="M3A1 half-track (USA)", culture="anglo_american", L=6.18, tw=0.31, zc=0.8,
        body=[dict(prof=[(1.45, 0.85), (2.55, 0.85), (2.6, 1.32), (1.45, 1.55)], hw=0.62, part="hood"),
              dict(prof=[(0.75, 0.85), (1.5, 0.85), (1.5, 1.6), (0.75, 1.7)], hw=0.98, part="cab"),
              dict(prof=[(-3.0, 0.85), (0.8, 0.85), (0.8, 1.72), (-3.0, 1.72)], hw=0.98, open_top=True, part="body")],
        open=(-2.95, 0.75, 0.95, 1.7, 0.94), benches=[(-2.8, 0.4)],
        wheels=[(2.05, 0.82, 0.47, 0.24)],
        gear=dict(type="vvss", r=0.25, dual=True, xs=[-1.95, -1.45, -1.0, -0.5], bogies=[(-1.95, -0.5)],
                  sprocket=(0.25, 0.42, 0.3, 14), idler=(-2.6, 0.42, 0.28), track="rubber"),
        paint=dict(base="od", wheel="od", inside="#55593a"),
        marks=[lambda s: wp.mark("y", 1, wp.star(2.0, 0.0, 0.32), 0.6, lambda P: P[:, 0] > 1.45),
               hull_side(lambda sg: wp.star(-1.2, 1.3, 0.28), 0.5, 3.0),
               hull_side(lambda sg: wp.text("USA 4097211", -0.2, 1.55, 0.09, "white", flip=sg < 0), 0.5, 3.0),
               lambda s: wp.front_rect(-0.55, 0.55, 0.95, 1.3, None, 0.55, 0.6),
               lambda s: wp.front_rect(-0.5, 0.5, 0.98, 1.27, "#2b2d22", None, 0.6)],
        extras=[halftrack_m3], chimney=[1.4, 0.7],
        crew=[[1.0, 0.95, -0.45], [1.0, 0.95, 0.45]] + [[-2.6 + i * 0.6, 1.0, sd * 0.6] for i in range(4) for sd in (1, -1)])
    A["apc_east_asian"] = dict(
        label="Type 1 Ho-Ha half-track (Japan)", culture="east_asian", L=6.1, tw=0.3, zc=0.8,
        body=[dict(prof=[(1.1, 0.8), (2.6, 0.8), (3.0, 1.1), (2.85, 1.35), (1.1, 1.62)], hw=0.74, slope=12, y0=0.8, part="engine"),
              dict(prof=[(-3.0, 0.8), (1.15, 0.8), (1.15, 1.85), (-3.0, 1.75)], hw=1.0, slope=10, y0=0.8, open_top=True, part="body")],
        open=(-2.9, 1.1, 0.9, 1.72, 0.88), open_slope=0.15, benches=[(-2.7, 0.7)],
        wheels=[(2.25, 0.82, 0.45, 0.22)],
        gear=dict(type="leaf", r=0.28, dual=True, xs=[-2.2, -1.6, -1.0, -0.4], bogies=[(-2.2, -1.6), (-1.0, -0.4)],
                  sprocket=(0.35, 0.5, 0.3, 12), idler=(-2.7, 0.45, 0.28), track="small"),
        paint=dict(base="ija_sand", camo=["ija_green", "ija_brown"], scale=1.2, cover=0.33, wheel="ija_sand", inside="#6b6040",
                   helmet="#6b6040", uniform="#7a6f48"),
        marks=[lambda s: wp.band("ija_yellow", -0.2, -0.05, lambda P: (P[:, 1] > 0.9) & (P[:, 1] < 1.85)),
               lambda s: wp.rivet_rows([0.9, 1.6], 0.13, 0.72)],
        extras=[hoha], chimney=[2.0, 0.7],
        crew=[[1.1, 0.95, -0.4], [1.1, 0.95, 0.4]] + [[-2.5 + i * 0.6, 1.0, sd * 0.55] for i in range(4) for sd in (1, -1)])
    A["apc_eastern_european"] = dict(
        label="BA-10M armoured car (USSR)", culture="eastern_european", L=4.65, tw=0.25, zc=0.8,
        body=[dict(prof=[(-2.32, 0.6), (1.45, 0.6), (2.32, 0.8), (2.3, 1.2), (1.4, 1.45), (0.8, 1.55), (-2.0, 1.55), (-2.32, 1.3)], hw=0.95, slope=10, y0=1.0)],
        wheels=[(1.55, 0.95, 0.45, 0.24), (-0.55, 0.95, 0.45, 0.24), (-1.65, 0.95, 0.45, 0.24)], spokes=0, holes=0,
        turret=dict(shape="cast", x=-0.35, z=0.0, y=1.55, l=1.35, w=1.35, h=0.6, shrink=0.88, bustle=0.3, flat=0.9,
                    hatches=[(-0.2, 0.0, 0.25)], periscopes=[(0.2, -0.35)], antenna=None,
                    gun=dict(len=1.75, r=0.04, mantlet=("box", 0.42, 0.32, 0.12), coax=0.17, sleeve=(0.3, 0.065))),
        paint=dict(base="sov_4bo", wheel="sov_4bo"),
        marks=[turret_side(lambda sg: wp.red_star(-0.4, 1.85, 0.14), None),
               turret_side(lambda sg: wp.text("16", -0.75, 1.85, 0.14, "white", flip=sg < 0), None)],
        lights=[(2.35, 1.1, 0.7, 0.08), (2.35, 1.1, -0.7, 0.08)], spare=[(-0.0, 0.85, 1.07, 0.42)],
        visors=[(2.0, 1.25, -0.6, -0.2)], hull_mg=(2.0, 1.2, 0.35, 0.0), aerial=(-1.8, 1.55, 0.7, 1.4),
        extras=[armoured_car], chimney=[-2.4, 0.9], crew=[[1.6, 0.9, -0.35], [1.6, 0.9, 0.35]])
    A["apc_low_countries"] = dict(
        label="DAF M39 Pantserwagen (Netherlands)", culture="low_countries", L=4.63, tw=0.25, zc=0.82,
        body=[dict(prof=[(-2.31, 0.55), (2.0, 0.55), (2.31, 0.95), (2.0, 1.45), (-1.6, 1.6), (-2.31, 1.2)], hw=1.0, slope=14, y0=0.95)],
        wheels=[(1.55, 0.88, 0.45, 0.24), (-0.35, 0.88, 0.45, 0.24), (-1.35, 0.88, 0.45, 0.24)], holes=0, mudguards=True,
        turret=dict(shape="box", x=0.3, z=0.0, y=1.52, l=1.2, w=1.2, h=0.55, front_w=0.7, rear_w=0.85, shrink=0.8,
                    cupola=(-0.2, 0.0, 0.22, 0.2, "closed"),
                    gun=dict(len=1.3, r=0.04, mantlet=("box", 0.38, 0.3, 0.12), coax=0.16, sleeve=(0.25, 0.06))),
        paint=dict(base="nl_khaki", camo=["nl_brown", "nl_green"], scale=1.0, cover=0.33, wheel="nl_khaki"),
        marks=[turret_side(lambda sg: wp.triangle_nl(0.25, 1.78, 0.12), None),
               hull_side(lambda sg: wp.text("HW 3", -1.0, 1.15, 0.12, "white", flip=sg < 0))],
        lights=[(2.25, 1.0, 0.75, 0.08), (2.25, 1.0, -0.75, 0.08)], visors=[(1.95, 1.3, -0.55, -0.15), (-2.3, 1.2, -0.3, 0.3)],
        hull_mg=(1.95, 1.2, 0.4, 0.0), aerial=(-1.7, 1.55, -0.7, 1.4),
        extras=[armoured_car], chimney=[-2.4, 0.9], crew=[[1.4, 0.9, -0.35], [-1.6, 0.9, 0.0]])
    A["apc_mediterranean"] = dict(
        label="Autoblinda AB 41 (Italy)", culture="mediterranean", L=5.2, tw=0.26, zc=0.82,
        body=[dict(prof=[(-2.6, 0.6), (2.6, 0.6), (2.6, 1.1), (1.9, 1.5), (-1.9, 1.5), (-2.6, 1.1)], hw=0.96, slope=16, y0=0.95)],
        wheels=[(1.6, 0.92, 0.5, 0.26), (-1.6, 0.92, 0.5, 0.26)], holes=0,
        turret=dict(shape="box", x=0.1, z=0.0, y=1.5, l=1.2, w=1.2, h=0.5, front_w=0.78, rear_w=0.8, shrink=0.78,
                    hatches=[(-0.15, 0.0, 0.25)],
                    gun=dict(len=1.25, r=0.03, brake="single", mantlet=("box", 0.42, 0.3, 0.12), coax=0.17, sleeve=(0.2, 0.05))),
        paint=dict(base="it_sand", wheel="it_sand"),
        marks=[lambda s: wp.rivet_rows([0.7, 1.05, 1.42], 0.12, 0.72), hull_side(lambda sg: _italian_unit(sg)),
               turret_side(lambda sg: wp.text("2", 0.1, 1.75, 0.18, "white", flip=sg < 0), None)],
        lights=[(2.65, 1.0, 0.65, 0.08), (2.65, 1.0, -0.65, 0.08)], spare=[(0.0, 0.85, 1.12, 0.45)],
        visors=[(2.4, 1.25, -0.5, -0.1), (-2.65, 1.2, -0.3, 0.3)], hull_mg=(-2.55, 1.15, 0.3, 180),
        tools=[(-0.9, 1.5, 0.55, 1, 1.0)], aerial=(-1.6, 1.5, -0.6, 1.5),
        extras=[armoured_car], chimney=[-2.7, 0.9], crew=[[2.0, 0.95, -0.3], [-1.9, 0.95, 0.3]])
    A["apc_nordic"] = dict(
        label="Pansarbil m/39 Lynx (Sweden)", culture="nordic", L=5.1, tw=0.27, zc=0.85,
        body=[dict(prof=[(-2.55, 0.6), (2.55, 0.6), (2.55, 1.15), (1.9, 1.6), (-1.9, 1.6), (-2.55, 1.15)], hw=1.0, slope=14, y0=1.0)],
        wheels=[(1.55, 0.92, 0.48, 0.27), (-1.55, 0.92, 0.48, 0.27)], holes=0,
        turret=dict(shape="box", x=0.15, z=0.0, y=1.6, l=1.25, w=1.25, h=0.52, front_w=0.7, rear_w=0.85, shrink=0.8,
                    hatches=[(-0.2, 0.0, 0.24)],
                    gun=dict(len=1.3, r=0.03, brake="single", mantlet=("box", 0.42, 0.3, 0.12), coax=0.17, sleeve=(0.2, 0.05))),
        paint=dict(base="se_green", camo=["se_brown", "se_ochre"], scale=1.1, cover=0.3, wheel="se_green"),
        marks=[turret_side(lambda sg: wp.roundel("sweden", 0.1, 1.85, 0.14), None),
               hull_side(lambda sg: wp.text("8139", -0.9, 1.2, 0.13, "white", flip=sg < 0))],
        lights=[(2.6, 1.05, 0.7, 0.08), (2.6, 1.05, -0.7, 0.08)], visors=[(2.4, 1.3, -0.55, -0.15), (-2.6, 1.3, -0.4, 0.0)],
        hull_mg=(2.45, 1.2, 0.45, 0.0), aerial=(-1.6, 1.6, 0.7, 1.6),
        extras=[armoured_car], chimney=[-2.6, 0.9], crew=[[2.0, 0.95, -0.35], [-2.0, 0.95, -0.35]])
    A["apc_french"] = dict(
        label="Lorraine 37L armoured carrier (France)", culture="french", L=4.22, tw=0.22, zc=0.66,
        body=[dict(prof=[(0.7, 0.42), (2.0, 0.42), (2.11, 0.85), (1.6, 1.29), (0.7, 1.29)], hw=0.76, slope=8, y0=0.85, part="cab"),
              dict(prof=[(-2.11, 0.42), (0.75, 0.42), (0.75, 1.05), (-2.11, 1.05)], hw=0.76, open_top=True, part="body")],
        open=(-2.05, 0.7, 0.55, 1.03, 0.72),
        gear=dict(type="leaf", r=0.2, dual=True, xs=[-1.45, -1.05, -0.45, -0.05, 0.55, 0.95], bogies=[(-1.45, -1.05), (-0.45, -0.05), (0.55, 0.95)],
                  rollers=[(-0.8, 0.62, 0.07), (0.3, 0.62, 0.07)], sprocket=(1.75, 0.5, 0.22, 12), idler=(-1.85, 0.4, 0.2), track="small", thick=0.05),
        paint=dict(base="fr_green", camo=["fr_brown", "fr_ochre"], scale=1.0, cover=0.33, wheel="fr_green", inside="#5a5c44"),
        marks=[hull_side(lambda sg: wp.text("53204", -0.8, 0.85, 0.12, "white", flip=sg < 0), 0.5, 3.0)],
        crew_out=[(1.1, 1.55, -0.3)], lights=[(2.05, 1.0, 0.5, 0.07)], tarp=(-1.95, 0.6, 1.0, -0.65, 0.65), aerial=(0.9, 1.29, 0.5, 1.2),
        extras=[carrier], chimney=[-2.2, 0.8], crew=[[1.2, 0.85, -0.3], [1.2, 0.85, 0.3]])
    A["apc_north_african"] = dict(
        label="Universal Carrier Mk II (Britain)", culture="north_african", L=3.65, tw=0.26, zc=0.84,
        body=[dict(prof=[(-1.82, 0.3), (1.6, 0.3), (1.82, 0.65), (1.62, 1.12), (-1.82, 1.0)], hw=1.0, open_top=True, part="body")],
        open=(-1.75, 1.55, 0.45, 1.05, 0.95), benches=[],
        gear=dict(type="leaf", r=0.25, dual=False, xs=[-1.15, -0.55, 0.55], bogies=[(-1.15, -0.55)],
                  rollers=[(-0.1, 0.7, 0.08)], sprocket=(-1.5, 0.48, 0.24, 12), idler=(1.45, 0.4, 0.24), track="small", thick=0.05),
        paint=dict(base="light_stone", camo=["dark_olive"], scale=1.3, cover=0.28, wheel="light_stone", inside="#a39371",
                   helmet="#8d8466", uniform="#a39371"),
        marks=[hull_side(lambda sg: wp.stripes(0.3, 0.75, 0.45, 0.2, ["white", "raf_red", "white"]), 0.5, 3.0),
               hull_side(lambda sg: wp.text("T.35771", -1.0, 0.75, 0.08, "white", flip=sg < 0), 0.5, 3.0)],
        bren=(1.65, 1.2, 0.4), crew_out=[(1.15, 1.05, 0.4), (1.15, 1.05, -0.4), (-0.9, 1.05, 0.55)],
        lights=[(1.75, 0.95, 0.75, 0.07), (1.75, 0.95, -0.75, 0.07)], cans=[(-1.6, 1.0, 0.72, "light_stone", 0)],
        tools=[(-1.2, 1.0, -1.05, -1, 1.0)], aerial=(-1.5, 1.0, -0.8, 1.5),
        extras=[carrier], chimney=[-1.9, 0.7], crew=[[1.15, 0.65, -0.4], [1.15, 0.65, 0.4], [-0.9, 0.65, 0.55]])
    A["apc_south_american"] = dict(
        label="M3A1 Scout Car (Brazil)", culture="south_american", L=5.62, tw=0.25, zc=0.85,
        body=[dict(prof=[(1.3, 0.75), (2.45, 0.75), (2.45, 1.2), (1.3, 1.45)], hw=0.62, part="hood"),
              dict(prof=[(-2.55, 0.75), (1.35, 0.75), (1.35, 1.5), (-2.55, 1.5)], hw=1.0, open_top=True, part="body")],
        open=(-2.5, 1.3, 0.8, 1.48, 0.96), benches=[(-2.3, -0.6)],
        wheels=[(1.75, 0.87, 0.46, 0.25), (-1.5, 0.87, 0.46, 0.25)], holes=5,
        paint=dict(base="od", wheel="od", inside="#55593a"),
        marks=[hull_side(lambda sg: wp.roundel("brazil", -0.6, 1.15, 0.2), 0.5, 3.0),
               lambda s: wp.mark("y", 1, wp.star(1.9, 0.0, 0.28), 0.6, lambda P: P[:, 0] > 1.3),
               hull_side(lambda sg: wp.text("EB 2-07", 0.6, 1.15, 0.1, "white", flip=sg < 0), 0.5, 3.0),
               lambda s: wp.front_rect(-0.5, 0.5, 0.82, 1.15, "#2b2d22", None, 0.6)],
        extras=[scout_car], chimney=[1.2, 0.7],
        crew=[[1.0, 0.95, -0.45], [1.0, 0.95, 0.45], [-1.0, 1.0, 0.5], [-1.0, 1.0, -0.5], [-1.8, 1.0, 0.5], [-1.8, 1.0, -0.5]])
    return A


# ---------------------------------------------------------------- jeeps, field cars and light trucks

def car(name, s):
    k = Kit(name, s["L"])
    marks = [m(s) for m in s.get("marks", [])]
    ops = tank_ops(dict(s, paint=dict(s["paint"], dust_h=s["paint"].get("dust_h", 0.6))), marks)
    L, W = s["L"], s["W"]
    hw = W / 2 - 0.06
    r = s["r"]
    wb = s["wb"]
    xf, xr = wb / 2 + s.get("wb_shift", 0.0), -wb / 2 + s.get("wb_shift", 0.0)
    style = s["style"]
    yb = r * 0.85                                      # body floor
    belt = s.get("belt", yb + 0.55)
    xn = L / 2
    xc = s.get("cowl", xf - 0.35)                      # cowl (firewall) x
    hood_y = s.get("hood_y", belt + 0.08)
    # bonnet (hood) and grille
    hood_w = s.get("hood_w", 0.4)
    plated(k, [(xc, yb + 0.1), (xn - 0.05, yb + 0.1), (xn, hood_y - 0.12), (xn - 0.08, hood_y), (xc, hood_y + 0.02)], hood_w, ops + [car_grille(s, xn)], "bonnet")
    # body tub
    tub = s.get("tub", [(xr - 0.55, yb), (xc + 0.02, yb), (xc + 0.02, belt), (xr - 0.45, belt), (xr - 0.6, yb + 0.25)])
    plated(k, tub, hw, ops, "tub", skip_bottom=False)
    # the chassis frame rails, running from the bumper to the tail
    for sg in (1, -1):
        k.box(xr - 0.65, yb - 0.12, sg * 0.32 - 0.05, xn, yb + 0.02, sg * 0.32 + 0.05, [clean("#2e2f2a"), bevel()], "frame_rail")
    # interior: floor, seats, steering wheel
    inside = [fill(C.get(s["paint"]["base"], s["paint"]["base"]), 0.01), vshade(0.85, 0.6)]
    k.box(xr - 0.4, belt - 0.02, -hw + 0.06, xc - 0.02, belt + 0.005, hw - 0.06, [clean("#1d1d1b")], "cockpit_well") if s.get("open", True) else None
    for sx in s.get("seats", [xc - 0.55, xc - 1.35]):
        for sz in (-hw * 0.5, hw * 0.5):
            k.box(sx - 0.25, belt - 0.15, sz - 0.25, sx + 0.25, belt + 0.02, sz + 0.25, [clean(s.get("seat_col", "#4a4636")), bevel()], "seat")
            k.box(sx - 0.28, belt, sz - 0.25, sx - 0.2, belt + 0.4, sz + 0.25, [clean(s.get("seat_col", "#4a4636")), bevel()], "seat_back")
    steering_wheel(k, xc - 0.22, belt + 0.28, -hw * 0.5, 0.17)
    crewman(k, xc - 0.55, belt + 0.25, -hw * 0.5, s["paint"].get("helmet", "#4a4f35"), s["paint"].get("uniform", "#5d5a3e"))
    # windscreen (folding frame)
    if s.get("screen", True):
        windscreen(k, xc + 0.02, belt, belt + s.get("screen_h", 0.42), hw - 0.05, s.get("screen_slope", 10), 2)
    # wheels and mudguards
    for x in (xf, xr):
        for sg in (1, -1):
            wheel_set(k, s, x, sg * (hw - 0.08), r, s.get("tyre_w", 0.2), hub_col=s["paint"].get("wheel"), spokes=s.get("spokes", 0), holes=s.get("holes", 5))
    fender = s.get("fender", "flat")
    for sg in (1, -1):
        z = sg * (hw + 0.02)
        if fender == "flat":                          # the jeep's flat front wings and the body-side rear arches
            k.box(xf - r - 0.1, r + 0.2, z - sg * 0.3, xn - 0.02, r + 0.25, z, ops, "front_wing")
        else:                                         # curved mudguards (prewar cars, Kübel)
            mudguard(k, xf, sg * (hw - 0.08), r, s.get("tyre_w", 0.2) + 0.12, ops)
            mudguard(k, xr, sg * (hw - 0.08), r, s.get("tyre_w", 0.2) + 0.12, ops)
            if s.get("running_board"):
                k.box(xr + r + 0.05, yb + 0.02, sg * (hw - 0.02), xf - r - 0.05, yb + 0.06, sg * (hw + 0.18), ops, "running_board")
    # headlights, bumper
    for sg in (1, -1):
        headlight(k, xn - 0.02 if fender == "flat" else xf + 0.25, s.get("light_y", hood_y - 0.12 if fender == "flat" else r + 0.4), sg * s.get("light_z", hood_w * 0.8 if fender == "flat" else hw - 0.1), 0.085, s["paint"]["base"])
    k.box(xn - 0.02, yb - 0.1, -hw, xn + 0.1, yb + 0.06, hw, [clean(C.get(s["paint"]["base"], s["paint"]["base"])), bevel()], "bumper")
    # spare wheel, jerrycan, tools
    if s.get("spare", "rear") == "rear":
        _spare_x(k, s, xr - 0.62, belt - 0.05, 0.3, r)
    elif s.get("spare") == "bonnet":                     # Kübelwagen: on the front lid
        _spare_y(k, s, xn - 0.55, hood_y + 0.02, 0.0, r)
    elif s.get("spare") == "sides":                       # Laffly: freewheeling spares hung on the sides
        for sg in (1, -1):
            k.wheel(xc - 0.1, r + 0.02, sg * (hw + 0.12), r * 0.92, 0.2, [disc(RUBBER, 0.3, C.get(s["paint"]["base"], s["paint"]["base"]), "#3d3d38", 0.25, bolts=5)], [tread(RUBBER, 0.07)], sides=16, part="side_wheel")
    if s.get("can", True):
        jerrycan(k, xr - 0.62, yb + 0.25, -0.35, s["paint"].get("can", s["paint"]["base"]), 90)
    if s.get("tools", True):
        tools(k, xr - 0.1, belt + 0.01, hw - 0.02, 1, 1.1)
    # canvas: a folded hood behind the seats, or a tilt over the back, or a hard top
    roof = s.get("roof")
    if roof == "folded":
        k.box(xr - 0.45, belt + 0.02, -hw + 0.05, xr - 0.15, belt + 0.22, hw - 0.05, [clean(s.get("canvas", "#6e6a4e")), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 6)), img[:, ::6] * 0.8)), bevel()], "folded_hood")
    elif roof == "tilt":                                 # canvas tilt over the cab / tray on hoops
        x0, x1 = s.get("tilt", (xr - 0.6, xc))
        h = s.get("tilt_h", 0.75)
        rings = []
        for x in (x0, x1):
            rings.append([(x, belt + h * (0.65 + 0.35 * math.sin(math.pi * j / 8)) if 0 < j < 8 else belt, -hw + 2 * hw * j / 8) for j in range(9)][::-1] + [(x, belt - 0.02, hw), (x, belt - 0.02, -hw)])
        rings = [[(x, belt + (h if 0 < j < 8 else 0.0) * (0.75 + 0.25 * math.sin(math.pi * j / 8)), -hw + 2 * hw * j / 8) for j in range(9)] for x in (x0, x1)]
        k.loft(rings, {"strip": [clean(s.get("canvas", "#6e6a4e")), custom(lambda img, f: img.__setitem__((slice(None), slice(None, None, 8)), img[:, ::8] * 0.82))],
                       "*": [clean(s.get("canvas", "#6e6a4e"))]}, "canvas_tilt", caps=(True, False))
    elif roof == "hard":                                 # the Volvo TPV's closed body
        h = s.get("roof_h", 0.75)
        plated(k, [(xr - 0.55, belt), (xc + 0.02, belt), (xc - 0.25, belt + h), (xr - 0.5, belt + h)], hw - 0.02, ops + [car_windows(s, belt, h)], "cabin")
    # weapons
    if s.get("mg") == "pedestal":                          # the jeep's M31C pedestal with a .30 cal
        box(k, xr + 0.25 - 0.04, yb, -0.04, xr + 0.25 + 0.04, belt + 0.65, 0.04, STEEL, "pedestal")
        mg(k, xr + 0.5, belt + 0.72, 0.0, 0.62, jacket=0.025)
    if s.get("mg") == "mg34":
        box(k, xc - 0.1, belt + 0.38, -0.03, xc - 0.02, belt + 0.5, 0.03, STEEL, "mg_mount")
        mg(k, xc + 0.15, belt + 0.53, 0.0, 0.6, jacket=0.022)
    if s.get("aerial"):
        antenna(k, *s["aerial"])
    seat = [round(xc - 0.55, 3), round(belt - 0.1, 3), round(-hw * 0.5, 3)]
    meta = {"label": s["label"], "culture": s["culture"], "kind": "jeep", "seat": seat,
            "crew": [seat, [seat[0], seat[1], -seat[2]], [round(xc - 1.35, 3), seat[1], -seat[2]], [round(xc - 1.35, 3), seat[1], seat[2]]],
            "chimney": [round(xr - 0.6, 3), round(r, 3)], "engine": "jeep"}
    return k.build(meta)


class _nullctx:
    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False


def _spare_x(k, s, x, y, z, r):
    """a spare wheel on the tail, facing back"""
    rings = None
    body = C.get(s["paint"]["base"], s["paint"]["base"])
    k.box(x - 0.1, y - r, z - r, x + 0.1, y + r, z + r,
          {"x-": [disc(RUBBER, 0.3, body, "#3d3d38", 0.25, bolts=5, holes=s.get("holes", 5))],
           "x+": [disc(RUBBER, 0.3, body, "#3d3d38", 0.25, bolts=5)], "*": [tread(RUBBER, 0.07)]}, "spare_wheel")


def _spare_y(k, s, x, y, z, r):
    body = C.get(s["paint"]["base"], s["paint"]["base"])
    k.box(x - r, y, z - r, x + r, y + 0.18, z + r, {"y+": [disc(RUBBER, 0.3, body, "#3d3d38", 0.25, bolts=5)], "*": [tread(RUBBER, 0.07)]}, "spare_wheel")


def car_grille(s, xn):
    g = s.get("grille", "slots")
    h = s.get("hood_y", 1.0)

    def fn(P, N):
        on = N[:, 0] > 0.6
        if g == "slots":                                 # the Willys' nine stamped slots
            m = on & (np.abs(P[:, 2]) < 0.3) & ((((P[:, 2] + 0.3) / 0.0667) % 1.0) < 0.45) & (P[:, 1] > 0.5) & (P[:, 1] < h - 0.06)
        elif g == "bars":
            m = on & (np.abs(P[:, 2]) < 0.28) & ((((P[:, 1]) / 0.05) % 1.0) < 0.4) & (P[:, 1] > 0.55) & (P[:, 1] < h - 0.05)
        elif g == "vertical":
            m = on & (np.abs(P[:, 2]) < 0.24) & ((((P[:, 2] + 0.3) / 0.04) % 1.0) < 0.45) & (P[:, 1] > 0.5) & (P[:, 1] < h - 0.05)
        else:
            m = np.zeros(len(P), bool)
        return col("#1b1c18"), m
    return wp.world(fn)


def car_windows(s, belt, h):
    def fn(P, N):
        m = (np.abs(N[:, 1]) < 0.6) & (P[:, 1] > belt + h * 0.35) & (P[:, 1] < belt + h * 0.85)
        return col("#2e3a40"), m
    return wp.world(fn)


def car_specs():
    J = {}
    star_hood = lambda x: (lambda s: wp.mark("y", 1, wp.star(x, 0.0, 0.25), 0.6, lambda P: P[:, 0] > x - 0.4))
    J["jeep_anglo_american"] = dict(
        label="Willys MB 'Jeep' (USA)", culture="anglo_american", style="jeep", L=3.36, W=1.58, wb=2.03, r=0.37, mg="pedestal",
        belt=0.95, hood_y=1.0, hood_w=0.38, cowl=0.75, grille="slots", spare="rear", roof="folded", screen_h=0.45,
        paint=dict(base="od", wheel="od", can="od"),
        marks=[star_hood(1.2), hull_side(lambda sg: wp.star(-0.4, 0.75, 0.2), 0.5, 3.0),
               lambda s: wp.mark("x", 1, wp.text("USA 20114725", 0.0, 1.0, 0.07, "white"), 0.6, lambda P: P[:, 0] > 1.6)],
        aerial=(-1.4, 0.95, 0.6, 1.8))
    J["jeep_south_american"] = dict(
        label="Willys MB (Brazil)", culture="south_american", style="jeep", L=3.36, W=1.58, wb=2.03, r=0.37, mg="pedestal",
        belt=0.95, hood_y=1.0, hood_w=0.38, cowl=0.75, grille="slots", spare="rear", roof="folded", screen_h=0.45,
        paint=dict(base="od", wheel="od", can="od"),
        marks=[lambda s: wp.mark("y", 1, wp.roundel("brazil", 1.2, 0.0, 0.22), 0.6, lambda P: P[:, 0] > 0.8),
               hull_side(lambda sg: wp.text("EB 7-114", -0.4, 0.75, 0.1, "white", flip=sg < 0), 0.5, 3.0)])
    J["jeep_central_european"] = dict(
        label="Volkswagen Kübelwagen Typ 82 (Germany)", culture="central_european", style="kubel", L=3.74, W=1.6, wb=2.4, r=0.34,
        belt=1.0, hood_y=0.95, hood_w=0.62, cowl=0.85, grille="none", spare="bonnet", roof="folded", fender="curved", mg="mg34",
        tub=[(-1.85, 0.32), (0.87, 0.32), (0.87, 1.0), (-1.55, 1.0), (-1.85, 0.6)], screen_h=0.38,
        paint=dict(base="dunkelgelb", camo=["olivgruen"], scale=0.9, cover=0.28, edge=0.25, wheel="dunkelgelb", can="dunkelgelb",
                   helmet="#2c2d2b", uniform="#6a6a58"),
        marks=[lambda s: wp.lines_x([-1.1, -0.4, 0.2], 0.7, lambda P: np.abs(P[:, 2]) > 0.7),
               lambda s: wp.mark("x", 1, wp.text("WH-345 112", 0.0, 0.5, 0.06, "white"), 0.5, lambda P: P[:, 0] > 1.7)],
        lights=[], aerial=(-1.5, 1.0, -0.6, 1.4))
    J["jeep_eastern_european"] = dict(
        label="GAZ-67B (USSR)", culture="eastern_european", style="jeep", L=3.35, W=1.69, wb=2.1, r=0.4, mg=False,
        belt=0.98, hood_y=1.08, hood_w=0.36, cowl=0.7, grille="vertical", spare="rear", roof="folded", fender="flat", screen_h=0.4,
        paint=dict(base="sov_4bo", wheel="sov_4bo", can="sov_4bo"),
        marks=[lambda s: wp.mark("y", 1, wp.red_star(1.15, 0.0, 0.2), 0.6, lambda P: P[:, 0] > 0.75)])
    J["jeep_french"] = dict(
        label="Laffly V15R (France)", culture="french", style="tourer", L=4.0, W=1.85, wb=2.5, r=0.42, mg=False,
        belt=1.05, hood_y=1.18, hood_w=0.45, cowl=0.7, grille="bars", spare="sides", roof="folded", fender="curved", screen_h=0.4,
        paint=dict(base="fr_green", camo=["fr_brown"], scale=0.9, cover=0.3, wheel="fr_green", can="fr_green"),
        marks=[hull_side(lambda sg: wp.text("71456", -1.0, 0.85, 0.1, "white", flip=sg < 0), 0.5, 3.0),
               lambda s: wp.mark("x", 1, wp.roundel("france", 0.0, 0.85, 0.08), 0.5, lambda P: P[:, 0] > 1.9)])
    J["jeep_low_countries"] = dict(
        label="Ford V8 light car, DAF-built (Netherlands)", culture="low_countries", style="tourer", L=4.3, W=1.75, wb=2.7, r=0.38,
        belt=1.05, hood_y=1.2, hood_w=0.42, cowl=0.55, grille="vertical", spare="rear", roof="tilt", tilt=(-1.85, 0.55), tilt_h=0.6,
        fender="curved", running_board=True, screen_h=0.45,
        paint=dict(base="nl_khaki", wheel="#2a2a28", can="nl_khaki"),
        marks=[hull_side(lambda sg: wp.text("HW-482", -1.2, 0.85, 0.1, "white", flip=sg < 0), 0.5, 3.0)])
    J["jeep_mediterranean"] = dict(
        label="Fiat 508 CM Coloniale (Italy)", culture="mediterranean", style="tourer", L=3.53, W=1.43, wb=2.42, r=0.33,
        belt=0.95, hood_y=1.05, hood_w=0.34, cowl=0.65, grille="vertical", spare="rear", roof="folded", fender="curved", screen_h=0.4,
        paint=dict(base="it_sand", wheel="it_sand", can="it_sand", helmet="#7a6a48", uniform="#8a7a52"),
        marks=[lambda s: wp.mark("x", 1, wp.text("R.E. 21884", 0.0, 0.55, 0.06, "black"), 0.5, lambda P: P[:, 0] > 1.6)])
    J["jeep_east_asian"] = dict(
        label="Type 95 Kurogane scout car (Japan)", culture="east_asian", style="tourer", L=3.6, W=1.52, wb=2.0, r=0.35,
        belt=0.98, hood_y=1.08, hood_w=0.36, cowl=0.75, grille="bars", spare="rear", roof="tilt", tilt=(-1.45, 0.72), tilt_h=0.62,
        fender="curved", screen_h=0.42,
        paint=dict(base="ija_sand", camo=["ija_green", "ija_brown"], scale=0.9, cover=0.33, wheel="ija_sand", can="ija_sand",
                   helmet="#6b6040", uniform="#7a6f48"),
        marks=[lambda s: wp.mark("x", 1, wp.star(0.0, 0.8, 0.07, "yellow"), 0.5, lambda P: P[:, 0] > 1.6)])
    J["jeep_nordic"] = dict(
        label="Volvo TPV radio car (Sweden)", culture="nordic", style="truck", L=4.6, W=2.0, wb=2.8, r=0.45, open=False,
        belt=1.2, hood_y=1.35, hood_w=0.48, cowl=1.0, grille="vertical", spare="rear", roof="hard", roof_h=0.8, fender="curved",
        screen_h=0.42, screen_slope=15, running_board=True, tub=[(-2.3, 0.4), (1.02, 0.4), (1.02, 1.2), (-2.3, 1.2)],
        paint=dict(base="se_green", camo=["se_brown", "se_ochre"], scale=1.0, cover=0.3, wheel="se_green", can="se_green"),
        marks=[hull_side(lambda sg: wp.roundel("sweden", -0.6, 1.55, 0.16), 0.5, 3.0),
               hull_side(lambda sg: wp.text("62031", -1.6, 0.85, 0.12, "white", flip=sg < 0), 0.5, 3.0)],
        aerial=(-2.0, 2.0, 0.6, 2.5))
    J["jeep_north_african"] = dict(
        label="Austin 10 light utility 'Tilly' (Britain)", culture="north_african", style="pickup", L=3.96, W=1.6, wb=2.4, r=0.34,
        belt=1.0, hood_y=1.12, hood_w=0.4, cowl=0.85, grille="vertical", spare="rear", roof="tilt", tilt=(-1.95, 0.86), tilt_h=0.75,
        fender="curved", screen_h=0.45, running_board=True,
        paint=dict(base="light_stone", wheel="light_stone", can="light_stone", helmet="#8d8466", uniform="#a39371"),
        marks=[hull_side(lambda sg: wp.text("M.4519327", -0.2, 0.7, 0.08, "white", flip=sg < 0), 0.5, 3.0),
               lambda s: wp.mark("x", 1, wp.stripes(0.0, 0.5, 0.3, 0.12, ["white", "raf_red", "white"]), 0.5, lambda P: P[:, 0] > 1.8)])
    return J


SPECS = {}
SPECS.update(tank_specs())
SPECS.update(apc_specs())
SPECS.update(car_specs())


def build(names=None):
    for name, s in SPECS.items():
        if names and name not in names:
            continue
        fn = tank if name.startswith("tank_") else apc if name.startswith("apc_") else car
        m = fn(name, s)
        print(name, len(m.q), "quads")


if __name__ == "__main__":
    build(sys.argv[1:] or None)

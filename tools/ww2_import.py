"""Ground vehicles from scale-model CAD meshes: m_bergman's 1:100 "Tanks and Vehicles" (Thingiverse thing:3553160,
CC BY-NC-SA; credits in docs/MODEL_CREDITS.md), converted to the mod's train-model format.

    python tools/ww2_import.py [name ...]

Needs the downloaded pack (not in the repo, see MODELS below) and Blender 5.x. tools/blender_prep.py seats the
turret, splits the gun, decimates, unwraps and bakes ambient occlusion; this file then paints every texel with the
world-space camouflage and markings of tools/ww2_paint.py, times the occlusion, gives the track belt a scrolling
texture and writes assets/octocraft/train_models/<name>.json and textures/train/veh_<name>.png.
"""
import glob, json, math, os, subprocess, sys

import numpy as np
from PIL import Image

import vox
from vox import fill, TEX
import ww2_paint as wp
from ww2_paint import C, col
from ww2_tanks import TILE
from ww2_armour import track, _many
from combat import hull2d

PACK = os.environ.get("OCTO_MODELS", "C:/Users/scorp/Desktop/octocraft-models")
WORK = os.path.join(PACK, "work")
BLENDER = os.environ.get("BLENDER", "C:/Program Files/Blender Foundation/Blender 5.2/blender.exe")
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "octocraft", "train_models")
# the pack's files are 1:100 in mm, length along +z, up +y: ours = (z, y, -x)
AXES = [[0, 0, 1], [0, 1, 0], [-1, 0, 0]]


# ---------------------------------------------------------------- OBJ

FINS = []          # the finish of each face read by read_obj


def read_obj(path):
    FINS.clear()
    V, T, faces = [], [], []
    mat = None
    for line in open(path):
        p = line.split()
        if not p:
            continue
        if p[0] == "v":
            V.append([float(a) for a in p[1:4]])
        elif p[0] == "vt":
            T.append([float(a) for a in p[1:3]])
        elif p[0] == "usemtl":
            mat = p[1]                                   # part__finish
        elif p[0] == "f":
            idx = [q.split("/") for q in p[1:]]
            part, _, fin = (mat or "hull").partition("__")
            faces.append((part, [int(a[0]) - 1 for a in idx], [int(a[1]) - 1 for a in idx]))
            FINS.append(fin or "paint")
    return np.array(V), np.array(T), faces


# ---------------------------------------------------------------- texel positions

def texel_map(V, T, faces, size):
    """for every texel covered by a face: its world position, the face normal and which face"""
    P = np.zeros((size * size, 3)); N = np.zeros((size * size, 3)); F = -np.ones(size * size, int)
    for fi, (mat, vi, ti) in enumerate(faces):
        pts = V[vi]
        n = np.cross(pts[1] - pts[0], pts[2] - pts[0])
        if len(pts) == 4:
            n = n + np.cross(pts[2] - pts[0], pts[3] - pts[0])
        ln = np.linalg.norm(n)
        if ln < 1e-12:
            continue
        n = n / ln
        for tri in ([0, 1, 2], [0, 2, 3])[:len(vi) - 2]:
            uv = T[[ti[i] for i in tri]] * size
            uv[:, 1] = size - uv[:, 1]                     # image rows run down
            w3 = pts[tri]
            x0, y0 = np.floor(uv.min(0)).astype(int) - 1
            x1, y1 = np.ceil(uv.max(0)).astype(int) + 1
            x0, y0 = max(x0, 0), max(y0, 0)
            x1, y1 = min(x1, size - 1), min(y1, size - 1)
            if x1 < x0 or y1 < y0:
                continue
            yy, xx = np.mgrid[y0:y1 + 1, x0:x1 + 1]
            px, py = xx.ravel() + 0.5, yy.ravel() + 0.5
            (ax, ay), (bx, by), (cx, cy) = uv
            d = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
            if abs(d) < 1e-12:
                continue
            l0 = ((by - cy) * (px - cx) + (cx - bx) * (py - cy)) / d
            l1 = ((cy - ay) * (px - cx) + (ax - cx) * (py - cy)) / d
            l2 = 1 - l0 - l1
            ins = (l0 >= -0.02) & (l1 >= -0.02) & (l2 >= -0.02)
            if not ins.any():
                continue
            k = (yy.ravel() * size + xx.ravel())[ins]
            P[k] = l0[ins, None] * w3[0] + l1[ins, None] * w3[1] + l2[ins, None] * w3[2]
            N[k] = n
            F[k] = fi
    return P, N, F


def dilate(img, mask, n=6):
    """bleed painted texels into the empty gutter so mipmaps and filtering don't show seams"""
    img = img.copy(); m = mask.copy()
    for _ in range(n):
        acc = np.zeros_like(img); cnt = np.zeros(m.shape)
        for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0)):
            sm = np.roll(m, (dy, dx), (0, 1)); si = np.roll(img, (dy, dx), (0, 1))
            acc += si * sm[..., None]; cnt += sm
        grow = (~m) & (cnt > 0)
        img[grow] = acc[grow] / cnt[grow, None]
        m = m | grow
    return img


class _Atlas:
    """stands in for a vox face: the ww2_paint ops only ask for world positions and normals per pixel"""
    def __init__(self, size, P, N):
        self._wc = ((size, size), P, N)
        self.loft = None
        self.alpha = np.ones((size, size))
        self.w = self.h = size
        self.normal = (0, 1, 0)


# ---------------------------------------------------------------- the track belt

def track_band(s, meta):
    zmax = s.get("track_z") or max(abs(meta["hull"]["z"][0]), meta["hull"]["z"][1])
    return zmax, zmax - s["tw"] - 0.03


def track_belt(V, faces, s, meta):
    """the modelled track (links, teeth) is replaced by a clean loop that scrolls: returns the faces to drop
    (the old belt, all within `depth` of the side outline) and the new track's quads"""
    zmax, zin = track_band(s, meta)
    top = s.get("track_top", 1.0)
    x0, x1 = s.get("track_x", (-99, 99))
    band = [i for i, (m, vi, ti) in enumerate(faces) if m == "hull" and np.abs(V[vi][:, 2]).min() > zin and V[vi][:, 1].max() < top
            and V[vi][:, 0].min() > x0 and V[vi][:, 0].max() < x1]
    pts = np.concatenate([V[faces[i][1]][:, :2] for i in band])
    loop = np.array(hull2d([tuple(p) for p in pts]))
    seg = np.roll(loop, -1, 0) - loop

    def dist(p):
        t = np.clip(((p - loop) * seg).sum(1) / np.maximum((seg * seg).sum(1), 1e-12), 0, 1)
        return np.linalg.norm(p - (loop + t[:, None] * seg), axis=1).min()

    depth = s.get("belt_depth", 0.13)
    drop = {i for i in band if max(dist(p[:2]) for p in V[faces[i][1]]) < depth}
    # the new loop: the outline pulled in to the belt's real surface
    inset = s.get("belt_inset", 0.03)
    cx, cy = loop.mean(0)
    outer = []
    n = len(loop)
    for i in range(n):                                   # offset each vertex along its averaged edge normals
        a, b, c = loop[i - 1], loop[i], loop[(i + 1) % n]
        n1 = np.array([(b - a)[1], -(b - a)[0]]); n2 = np.array([(c - b)[1], -(c - b)[0]])
        n1 /= max(np.linalg.norm(n1), 1e-9); n2 /= max(np.linalg.norm(n2), 1e-9)
        nn = n1 + n2
        if np.dot(nn, b - (cx, cy)) < 0:
            nn = -nn
        nn /= max(np.linalg.norm(nn), 1e-9)
        outer.append((b - nn * inset, nn))
    thick = s.get("belt_thick", 0.08)
    prefix = track(s.get("track", "plain"))
    quads = []
    z0, z1 = zin + 0.02, zmax - 0.01
    for sg in (1, -1):
        d = 0.0
        for i in range(n):
            (pa, na), (pb, nb) = outer[i], outer[(i + 1) % n]
            ia, ib = pa - na * thick, pb - nb * thick
            seg_l = float(np.linalg.norm(pb - pa))
            u0, u1 = d / TILE, (d + seg_l) / TILE
            d += seg_l
            za, zb = sg * z0, sg * z1
            # outer and inner faces, then the two side walls (clockwise as seen from outside)
            for mt, (A, B), uvs, flip in ((prefix + "_out", (pa, pb), [(u0, 0), (u1, 0), (u1, 1), (u0, 1)], False),
                                          (prefix + "_in", (ia, ib), [(u0, 0), (u1, 0), (u1, 1), (u0, 1)], True)):
                pts4 = [(A[0], A[1], za), (B[0], B[1], za), (B[0], B[1], zb), (A[0], A[1], zb)]
                quads.append((mt, pts4, uvs, flip, sg))
            for zz, mt in ((za, prefix + "_edge"), (zb, prefix + "_edge")):
                pts4 = [(pa[0], pa[1], zz), (pb[0], pb[1], zz), (ib[0], ib[1], zz), (ia[0], ia[1], zz)]
                quads.append((mt, pts4, [(u0, 0), (u1, 0), (u1, 1), (u0, 1)], zz == za, sg))
    return drop, quads


# ---------------------------------------------------------------- build

def _with_finishes(f):
    """hull.stl -> its hull@<finish>.stl siblings when the hand-built exporter wrote them"""
    sib = sorted(glob.glob(f[:-4] + "@*.stl"))
    return sib or [f]


def prep(name, s):
    files = s["files"]
    path = lambda f: f if os.path.isabs(f) else os.path.join(PACK, f)
    files = {k: [g for f in v for g in _with_finishes(path(f))] for k, v in files.items()}
    job = {"name": name, "out": WORK, "scale": s.get("scale", 0.1), "axes": s.get("axes", AXES), "tex": s.get("tex", 1024),
           "parts": [{"name": "hull", "files": [path(f) for f in files["hull"]], "target": s.get("hull_target", 6000), "role": "hull"}]
           + ([{"name": "turret", "files": [path(f) for f in files["turret"]], "target": s.get("turret_target", 2200),
                "role": "turret", "gun_target": s.get("gun_target", 400), "placed": s.get("placed", False), "axes": s.get("turret_axes"), "scale": s.get("turret_scale"), "gun_cut": s.get("gun_cut"), "sit": s.get("turret_sit"),
                "at": s.get("turret_at")}] if files.get("turret") else [])}
    os.makedirs(WORK, exist_ok=True)
    jp = os.path.join(WORK, name + ".json")
    json.dump(job, open(jp, "w"), indent=1)
    r = subprocess.run([BLENDER, "-b", "--factory-startup", "-P", os.path.join(HERE, "blender_prep.py"), "--", jp],
                       capture_output=True, text=True)
    if "PREP_DONE" not in r.stdout:
        print(r.stdout[-3000:], r.stderr[-3000:])
        raise SystemExit("blender prep failed for " + name)
    return json.load(open(os.path.join(WORK, name + "_meta.json")))


# ---------------------------------------------------------------- finishes (hand-built parts tagged in Blender)
# each finish is a colour and a look; FINISH_BY[culture] overrides per army. "base": the scheme's base colour, no camo.
FINISH = {
    "gunmetal": ("#34363a", "metal"), "blued": ("#2b2e33", "metal"), "black": ("#232323", "flat"),
    "parkerized": ("#45463f", "flat"), "steel": ("#5d5f60", "metal"), "rubber": ("#2a2927", "flat"),
    "wood": ("#7b5534", "wood"), "wood_light": ("#a07a4c", "wood"), "leather": ("#4a3020", "flat"),
    "brass": ("#a98a45", "metal"), "chrome": ("#a9adb0", "metal"), "optic": ("#1e1f1e", "metal"),
    "canvas": ("#6b6a4a", "flat"), "exhaust": ("#3a2f27", "flat"), "alloy": ("#8c8b84", "metal"),
    "base": (None, "flat"), "mount": (None, "flat"), "ammo": (None, "flat"), "crate": ("#7b5534", "wood"),
    "tube": (None, "flat"), "jacket": ("#34363a", "metal"), "stock": ("#5a3b24", "wood"), "seat": ("#4a3020", "flat"),
    "saddle": ("#4a3020", "flat"), "bags": (None, "flat"), "bars": ("#232323", "flat"), "engine": ("#6f6e68", "metal"),
    "breech": ("#2b2e33", "metal"), "spokes": (None, "flat"), "tyre_band": ("#5d5f60", "metal"), "hub": (None, "flat"),
    "can": (None, "flat"), "bomb": (None, "flat"), "aa_barrel": ("paint", "flat"), "grips": ("#5a3b24", "wood"),
    "fins": ("#34363a", "metal"), "plate": ("#dedbd0", "flat"),
}
# per army, from the finish reference (museum examples, manuals, restorers' guides; see docs/MODEL_CREDITS.md)
_BRIT = {"jacket": ("#2e2f30", "metal"), "grips": ("#5e3b22", "wood"), "can": "base", "ammo": "base",
         "saddle": ("#24211f", "flat"), "bags": "base", "bomb": ("#7a7466", "metal"), "crate": ("#5c4e3c", "flat"),
         "bars": ("#9a9a92", "metal"), "engine": ("#6f6e68", "metal")}
_US = {"gunmetal": ("#4a4b48", "flat"), "jacket": ("#4a4b48", "flat"), "mount": ("#4a4b48", "flat"), "breech": ("#4a4b48", "flat"),
       "grips": ("#5e3b22", "wood"), "ammo": ("base", "metal"), "can": "base", "saddle": ("#6b4a2e", "flat"),
       "bags": ("#6b4a2e", "flat"), "bars": ("#4a4b48", "flat"), "bomb": "base", "crate": "base"}
FINISH_BY = {
    "central_european": {"gunmetal": ("#3a3c3e", "metal"), "stock": ("#2b211c", "flat"), "ammo": "base",
                         "crate": ("#c7a472", "wood"), "bomb": ("#6a2e2a", "flat"), "saddle": ("#1f1e1d", "flat"),
                         "engine": "base", "exhaust": ("#232323", "flat"), "bars": ("#8c8b84", "metal")},
    "eastern_european": {"jacket": "base", "grips": ("#8a6038", "wood"), "ammo": "base", "saddle": ("#1f1e1d", "flat"),
                         "engine": "base", "bomb": ("#4e504a", "flat"), "crate": ("#9c8e76", "wood")},
    "french": {"fins": ("#4a4844", "metal"), "grips": ("#7a5634", "wood"), "saddle": ("#6b4a2e", "flat"),
               "bomb": ("#555a3d", "flat"), "crate": ("#c7a472", "wood"), "ammo": "base"},
    "low_countries": _BRIT, "north_african": _BRIT,
    "mediterranean": {"saddle": ("#4a3020", "flat"), "bomb": ("#6a6c58", "flat"), "crate": ("#c7a472", "wood"),
                      "engine": "base", "ammo": "base", "grips": ("#7a5634", "wood")},
    "anglo_american": _US, "south_american": _US,
    "east_asian": {"gunmetal": ("#33363a", "metal"), "fins": ("#33363a", "metal"), "grips": ("#7a5634", "wood"),
                   "wood": ("#7a5634", "wood"), "saddle": ("#6b4a2e", "flat"), "crate": ("#c7a472", "wood"),
                   "bomb": "base", "ammo": "base", "engine": "base"},
    "nordic": {"grips": ("#8a6038", "wood"), "saddle": ("#1f1e1d", "flat"), "ammo": "base", "crate": ("#c7a472", "wood"),
               "jacket": ("#33363a", "metal")},
}


def finish_colour(s, f):
    by = FINISH_BY.get(s.get("culture"), {})
    c, look = FINISH.get(f, ("#ff00ff", "flat"))
    if f in by:
        v = by[f]
        if isinstance(v, tuple):
            c, look = v
        elif v in FINISH and v != f:
            c, look = FINISH[v]
        else:
            c = v
    if c == "paint":
        return None, look
    if c is None or c == "base":
        c = s["paint"]["base"]
    return col(c), look


def finishes(s, F, N):
    """repaint the texels of tagged faces in their finish: metal catches the light, wood shows grain"""
    fins = np.array(FINS + ["paint"])
    tex_f = fins[np.where(F >= 0, F, len(FINS))]

    def op(img, atlas):
        flat = img.reshape(-1, 3)
        P = atlas._wc[1]
        for f in set(FINS) - {"paint"}:
            m = tex_f == f
            if not m.any():
                continue
            c, look = finish_colour(s, f)
            if c is None:                                  # "paint": keep the scheme (camouflage) on these parts
                continue
            c = np.array(c, np.float32)
            n = N[m]
            if look == "metal":
                lit = np.clip(n @ np.array([0.35, 0.85, 0.4]), 0, 1)
                v = c[None, :] * (0.82 + 0.38 * lit[:, None]) + 0.05 * lit[:, None] ** 8
            elif look == "wood":
                q = P[m]
                g = np.sin((q[:, 0] * 9 + q[:, 2] * 3 + wp._waves(q, 11, 0.2, 3) * 2.2) * 6.0)
                v = c[None, :] * (0.9 + 0.1 * g[:, None])
            else:
                v = np.repeat(c[None, :], m.sum(), 0)
            v = v * (1 + 0.04 * wp._waves(P[m], 5, 0.6, 3))[:, None]
            flat[m] = v
    return op


def bore(name, s, V, faces, meta):
    """the muzzle face of the main gun dark: the bore seen end-on"""
    if "gun" in meta:
        tip = meta["gun"][2]
    elif name.split("_")[0] in ("atgun", "aagun", "fgun"):
        tip = float(np.concatenate([V[vi] for m, vi, ti in faces])[:, 0].max())
    else:
        return []
    return [wp.world(lambda P, N: (col("#191919"), (P[:, 0] > tip - 0.03) & (N[:, 0] > 0.75)))]


def moto_shift(name, V, faces):
    """the Blender stage re-centres the mesh on its bounding box: the shift, from the saddle (built at x -0.22)"""
    zb = MOTO_GEOM[name]["zb"]
    sad = np.array([V[vi].mean(0) for (m, vi, ti), f in zip(faces, FINS) if f == "saddle" and abs(V[vi].mean(0)[1] - 0.86) < 0.05])
    return (float(np.median(sad[:, 0])) + 0.22, float(np.median(sad[:, 2])) - zb) if len(sad) else (0.0, 0.0)


def moto_wheels(name, V, faces):
    """the wheels that turn: (x, r, z from, z to) for the front, rear and sidecar wheels"""
    k = MOTO_GEOM[name]
    dx, dz = moto_shift(name, V, faces)
    r, zb = k["r"], k["zb"] + dz
    out = [(k["xf"] + dx, r, zb - 0.1, zb + 0.1), (-k["xf"] + dx, r, zb - 0.1, zb + 0.1)]
    if k["zb"] < 0:                                    # the sidecar's wheel, built at x -0.25, z 0.88
        out.append((-0.25 + dx, r, 0.88 + dz - 0.1, 0.88 + dz + 0.1))
    return out


WHEEL_FINS = ("tyre_band", "spokes", "hub", "rubber")


def gun_wheels(name, s, V, faces):
    """a towed gun's wheels: hand-built ones from their finishes (tyre, spokes, hub), pack meshes from the measured
    tyres; each (centre x, centre height, ("z", z from, z to)) -- the wheel turns about its centre, rolling on the ground"""
    out = []
    for x, y, r, z0, z1, _ in s.get("tyres", []):
        z0, z1 = s.get("wheel_z", (z0, z1))             # the whole wheel, where the tyre paint is only its tread
        for a, b in ((z0, z1), (-z1, -z0)):
            out.append((x, y, ("z", a - 0.03, b + 0.03)))
    if out:
        return out
    C = [(V[vi].min(0), V[vi].max(0)) for (m, vi, ti), f in zip(faces, FINS) if f in WHEEL_FINS and m == "hull"]
    if not C:
        return out
    lo = np.array([c[0] for c in C]); hi = np.array([c[1] for c in C]); cen = (lo + hi) / 2
    for side in (1, -1):
        k = np.where(cen[:, 2] * side > 0.05)[0]
        if not len(k):
            continue
        k = k[np.argsort(cen[k, 0])]
        groups, cur = [], [k[0]]
        for i in k[1:]:                                   # a gap along the gun: the next wheel (four-wheeled carriages)
            (cur.append(i) if cen[i, 0] - cen[cur[-1], 0] < 0.3 else (groups.append(cur), cur := [i]))
        groups.append(cur)
        for g in groups:
            gl, gh = lo[g].min(0), hi[g].max(0)
            r = (gh[1] - gl[1]) / 2
            if r < 0.12:
                continue
            out.append(((gl[0] + gh[0]) / 2, (gl[1] + gh[1]) / 2, ("z", gl[2] - 0.02, gh[2] + 0.02)))
    return out


def moto_marks(name, s, V, faces):
    """number plates and markings on motorcycles, each army's practice (docs/FINISH_REFERENCE.md, section 8)"""
    c = s["culture"]
    k = MOTO_GEOM[name]
    xf, r, zb, tank = k["xf"], k["r"], k["zb"], k["tank"]
    xr = -xf
    dx, dz = moto_shift(name, V, faces)
    xf += dx; xr += dx; zb += dz
    T0 = 0.12 + dx
    yp = 2 * r + 0.1
    ops = []
    on_front = lambda P: (np.abs(P[:, 2] - zb) < 0.01) & (P[:, 1] > yp - 0.045) & (P[:, 1] < yp + 0.045)
    on_rear = lambda P: (P[:, 0] < xr - r - 0.076) & (np.abs(P[:, 2] - zb) < 0.1)
    tx, ty, tw = tank
    on_tank = lambda P: (np.abs(np.abs(P[:, 2] - zb) - tw / 2) < 0.03) & (P[:, 1] > 0.84 - ty / 2) & (np.abs(P[:, 0] - T0) < tx / 2)
    side = lambda draw_fn, test, facing=0.6: ops.extend(wp.both_sides(draw_fn, facing, "z", test))
    if c == "central_european":          # Heer plates: black on white, WH- and a number
        side(lambda sg: wp.text("WH-347912", xf + 0.02, yp, 0.027, "#161616", flip=sg < 0, minh=0.02), on_front)
        ops.append(wp.mark("x", -1, wp.text("WH-347912", zb, r + 0.12, 0.024, "#161616", minh=0.02), 0.6, on_rear))
    elif c == "mediterranean":           # Regio Esercito plate: red RE and the number
        side(lambda sg: wp._over(wp.text("RE", xf + 0.02 - 0.07 * sg, yp, 0.032, "#b3282d", flip=sg < 0, minh=0.02),
                                 wp.text("21706", xf + 0.02 + 0.03 * sg, yp, 0.027, "#161616", flip=sg < 0, minh=0.02)), on_front)
        ops.append(wp.mark("x", -1, wp._over(wp.text("RE", zb, r + 0.15, 0.03, "#b3282d", minh=0.02),
                                             wp.text("21706", zb, r + 0.095, 0.03, "#161616", minh=0.02)), 0.6, on_rear))
    elif c in ("anglo_american", "south_american"):   # the white star on both sides of the tank
        side(lambda sg: wp.star(T0, 0.84, 0.065, "white"), on_tank)
    elif c in ("north_african", "low_countries"):      # census number, C prefix, white on the tank sides
        side(lambda sg: wp.text("C4378921", T0, 0.85, 0.035, "white", flip=sg < 0, minh=0.02), on_tank)
    return ops


def build(name, s):
    mp = os.path.join(WORK, name + "_meta.json")
    # OCTO_REUSE=1: keep the Blender stage's mesh and AO bake (repaint / re-rig only)
    meta = json.load(open(mp)) if os.environ.get("OCTO_REUSE") and os.path.exists(mp) else prep(name, s)
    V, T, faces = read_obj(os.path.join(WORK, name + ".obj"))
    size = s.get("tex", 1024)
    ao = np.asarray(Image.open(os.path.join(WORK, name + "_ao.png")).convert("L"), np.float32) / 255
    if s.get("wheels") == "auto":
        s = dict(s, wheels=find_wheels(V, faces, s))
        print("  wheels", s["wheels"])
    P, N, F = texel_map(V, T, faces, size)
    covered = F >= 0
    P[~covered] = 1e4
    img = np.full((size, size, 3), 0.5, np.float32)
    atlas = _Atlas(size, P, N)
    pt = s["paint"]
    ctx = dict(s, _meta=meta)
    ops = [fill(C.get(pt["base"], pt["base"]), 0.01, 3, 0.04)]
    if pt.get("camo"):
        ops.append(wp.camo(pt["camo"], pt.get("scale", 1.4), pt.get("seed", 3), pt.get("cover", 0.35), pt.get("edge", 0.0)))
    # the running gear: rubber tyres, steel track, dark under the fenders
    if s.get("tracks", True) and s.get("gear_mask", True):
        ops.append(wp.world(lambda P, N: (col("#2c2b29"), _gear_mask(P, N, s, meta) & (np.abs(N[:, 2]) < 0.6))))
    for wx, wr in s.get("wheels", []):                    # tyres: rubber round each axle, the hub left painted
        ops.append(wp.world(lambda P, N, wx=wx, wr=wr: (col("#262624"), (np.hypot(P[:, 0] - wx, P[:, 1] - wr) < wr + 0.03)
                                                       & (np.hypot(P[:, 0] - wx, P[:, 1] - wr) > wr * 0.62))))
    for x, y, r, z0, z1, fi in s.get("tyres", []):       # towed guns: rubber on the measured wheels (no spinning)
        ops.append(wp.world(lambda P, N, x=x, y=y, r=r, z0=z0, z1=z1, fi=fi: (
            col("#2a2927"), (np.hypot(P[:, 0] - x, P[:, 1] - y) < r + 0.02) & (np.hypot(P[:, 0] - x, P[:, 1] - y) > r * fi)
            & (np.abs(P[:, 2]) > z0 - 0.02) & (np.abs(P[:, 2]) < z1 + 0.02))))
    for b in s.get("paint_boxes", []):                    # canvas, glass, seats: colour by region
        ops.append(wp.world(lambda P, N, b=b: (col(b[6]), (P[:, 0] > b[0]) & (P[:, 0] < b[1]) & (P[:, 1] > b[2]) & (P[:, 1] < b[3])
                                                & (np.abs(P[:, 2]) > b[4]) & (np.abs(P[:, 2]) < b[5]))))
    ops += [m(ctx) for m in s.get("marks", [])]
    if s.get("insignia", True) and not s.get("marks"):
        ops += auto_marks(name, s, meta)
    if any(f != "paint" for f in FINS):
        ops.append(finishes(s, F, N))
    ops += bore(name, s, V, faces, meta)
    if name.startswith("moto_"):
        ops += moto_marks(name, s, V, faces)
    ops += [wp.weathering(0.04), wp.dust("#7a6a4c", pt.get("dust_h", 0.9), 0.35)]
    for op in ops:
        op(img, atlas)
    shade = 0.32 + 0.68 * np.clip(ao, 0, 1) ** 1.2
    img *= shade[..., None]
    img = dilate(img, covered.reshape(size, size))
    mat = "veh_" + name
    Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8)).save(os.path.join(TEX, mat + ".png"))

    drop, tquads = track_belt(V, faces, s, meta) if s.get("tracks", True) else (set(), [])
    tx, tz, ty = meta["turret"] if "turret" in meta else (0, 0, 0)
    gx, gy, gmax = meta["gun"] if "gun" in meta else (0, 0, 0)
    # wheels that turn: the tyre and hub faces inside each wheel's circle, outboard of the body
    spin = []
    if name.startswith("moto_"):                          # bikes: each wheel in its own plane, not outboard of a body
        spin = [(wx, wr, ("z", z0, z1)) for wx, wr, z0, z1 in moto_wheels(name, V, faces)]
    if name.split("_")[0] in ("atgun", "aagun", "fgun"):  # towed guns: their road wheels turn as the crew runs it about
        spin += gun_wheels(name, s, V, faces)
    for wx, wr in s.get("wheels", []):
        hv = np.concatenate([V[vi] for m, vi, ti in faces if m == "hull"])
        near = hv[np.hypot(hv[:, 0] - wx, hv[:, 1] - wr) < wr + 0.04]
        zo = np.abs(near[:, 2]).max() if len(near) else 99
        spin.append((wx, wr, zo - s.get("tyre_w", 0.2 if s["kind"] == "jeep" else 0.3)))
    quads = []
    for fi, (m, vi, ti) in enumerate(faces):
        if fi in drop:
            continue
        cen = V[vi].mean(0)
        if any(b[0] < cen[0] < b[1] and b[2] < cen[1] < b[3] and b[4] < cen[2] < b[5] for b in s.get("drop_boxes", [])):
            continue
        pts = [V[i] for i in vi][::-1]                 # the mod stores faces clockwise
        uvs = [(T[i][0], 1 - T[i][1]) for i in ti][::-1]
        if len(pts) == 3:
            pts = [pts[0]] + pts
            uvs = [uvs[0]] + uvs
        q = {"m": mat, "v": [round(float(c), 4) for p in pts for c in p], "uv": [round(float(c), 5) for u in uvs for c in u]}
        if m == "hull" and any(len(bx) > 6 and bx[6] == GLASS and bx[0] < cen[0] < bx[1] and bx[2] < cen[1] < bx[3] and bx[4] < abs(cen[2]) < bx[5]
                               for bx in s.get("paint_boxes", [])):
            q["m"] = "glass"                               # windows: the shared see-through glass, drawn translucent
            q["uv"] = [0.1, 0.1, 0.9, 0.1, 0.9, 0.9, 0.1, 0.9]
        if m == "turret":
            q["g"] = ["t", round(tx, 4), 0, 0, round(tz, 4)]
        elif m == "gun":
            q["g"] = ["e", round(gx - 0.2, 4), round(gy, 4), 0]
        else:
            P = V[vi]
            for wx, wr, zin in spin:
                inside = (P[:, 2].min() > zin[1] and P[:, 2].max() < zin[2]) if isinstance(zin, tuple) else np.abs(P[:, 2]).min() > zin
                if np.hypot(P[:, 0] - wx, P[:, 1] - wr).max() < wr + 0.04 and inside:
                    q["g"] = ["w", round(float(wx), 4), round(float(wr), 4), round(float(wr), 4)]
                    break
        quads.append(q)
    for mt, pts, uvs, flip, sg in tquads:
        pts = list(pts); uvs = list(uvs)
        # winding: clockwise seen from outside; decide from the face normal against where outside is
        a_, b_, c_ = (np.array(p) for p in pts[:3])
        nrm = np.cross(b_ - a_, c_ - a_)
        mid = np.mean(pts, 0)
        if mt.endswith("_edge"):
            out_dir = np.array([0, 0, 1.0]) if abs(mid[2]) > (track_band(s, meta)[0] + track_band(s, meta)[1]) / 2 else np.array([0, 0, -1.0])
            out_dir = out_dir * np.sign(mid[2])
        else:
            c2 = np.array([0.0, 0.5, mid[2]])
            out_dir = (mid - c2) * np.array([1, 1, 0])
            if mt.endswith("_in"):
                out_dir = -out_dir
        if np.dot(nrm, out_dir) > 0:
            pts, uvs = pts[::-1], uvs[::-1]
        quads.append({"m": mt, "v": [round(float(c), 4) for p in pts for c in p], "uv": [round(float(c), 5) for u in uvs for c in u],
                      "g": ["k", 0, 0, round(1 / TILE, 4)]})
    H = meta["hull"]
    length = round(H["x"][1] - H["x"][0], 3)
    seat, crew = seats(V, faces, s, meta)
    if "seat" in s:
        seat, crew = s["seat"], [s["seat"]] + s.get("crew", [])
    out = {"name": name, "length": length, "quads": quads, "label": s["label"], "culture": s["culture"], "kind": s["kind"],
           "seat": seat, "crew": crew, "chimney": s.get("chimney", [H["x"][0], 0.9]), "engine": s["kind"]}
    if "turret" in meta:
        out["turret"] = [round(tx, 4), round(tz, 4)]
        out["muzzle"] = [round(gmax, 3), round(gy, 3)]
    if s.get("tracks", True):
        out["tracks"] = True
    if s.get("headlights"):
        pass
    with open(os.path.join(OUT, name + ".json"), "w") as f:
        json.dump(out, f, separators=(",", ":"))
    # the server's copy of sizes, seats and weapons (vehicle.VehicleSizes)
    ys = np.concatenate([V[vi][:, 1] for m, vi, ti in faces])
    ip = os.path.join(OUT, "index.json")
    idx = json.load(open(ip, encoding="utf-8"))
    e = idx.setdefault(name, {})
    e.update(length=length, width=round(H["z"][1] - H["z"][0], 3), height=round(float(np.percentile(ys, 99.7)), 3), kind=s["kind"],
             seat=seat, crew=crew, chimney=out["chimney"], engine=s["kind"])
    for k in ("turret", "muzzle", "tracks"):
        if k in out:
            e[k] = out[k]
        else:
            e.pop(k, None)
    json.dump(idx, open(ip, "w", encoding="utf-8"), indent=1, sort_keys=True)
    print(name, len(quads), "quads,", len(drop), "belt faces replaced, turret", meta.get("turret"), "gun", meta.get("gun"))


def seats(V, faces, s, meta):
    """where the driver (a player or a citizen) and the rest sit: tank commanders head and shoulders out of the
    turret hatch with riders on the engine deck; cars and carriers on their seats, found as the highest
    upward-facing surface below 1.5 m in each seat's column"""
    H = meta["hull"]
    L = H["x"][1] - H["x"][0]
    C, Nm = [], []
    for m, vi, ti in faces:
        if m != "hull":
            continue
        P = V[vi]
        n = np.cross(P[1] - P[0], P[2] - P[0])
        if len(P) > 3:
            n = n + np.cross(P[2] - P[0], P[3] - P[0])
        C.append(P.mean(0)); Nm.append(n)
    C, Nm = np.array(C), np.array(Nm)
    Ar = np.linalg.norm(Nm, axis=1) / 2
    Nm = Nm / (2 * Ar[:, None] + 1e-12)
    up = np.abs(Nm[:, 1]) > 0.7

    hi_seat = min(1.15, 0.72 * float(np.percentile(np.concatenate([V[vi][:, 1] for m, vi, ti in faces]), 99.7)))

    def surface(x, z, lo=0.6, hi=hi_seat):
        k = up & (np.abs(C[:, 0] - x) < 0.25) & (np.abs(C[:, 2] - z) < 0.2) & (C[:, 1] > lo) & (C[:, 1] < hi)
        if not k.any():
            return None
        # the cushion: the level with the most flat area (not the top of a seat back or a frame)
        bins = np.round(C[k, 1] / 0.05)
        best = max(set(bins), key=lambda b_: Ar[k][bins == b_].sum())
        return float(C[k, 1][bins == best].max())

    r3 = lambda a: [round(float(c), 3) for c in a]
    crew = []
    if "turret" in meta:
        tx, tz, ty = meta["turret"]
        tv = np.concatenate([V[vi] for m, vi, ti in faces if m == "turret"])
        top = float(np.percentile(tv[:, 1], 97))
        crew.append(r3([tx - 0.15, top - 0.35, tz]))
        rx = H["x"][0] + 0.8
        for z in (0.5, -0.5):
            y = surface(rx, z, 0.5, 2.6)
            if y is not None:
                crew.append(r3([rx, y + 0.05, z]))
        return crew[0], crew
    x = H["x"][0] + L * s.get("seat_fx", 0.56)
    zs = 0.32
    while x > H["x"][0] + 0.4 and len(crew) < 6:
        for z in (-zs, zs):
            y = surface(x, z)
            if y is not None:
                crew.append(r3([x, y + 0.05, z]))
        x -= 0.8
    if not crew:
        crew = [r3([0.0, 0.9, -zs])]
    return crew[0], crew


def auto_marks(name, s, meta):
    """national markings placed from the model's own measurements: the insignia on the hull sides behind the
    turret (or the middle of a car's body), a tactical number on the turret sides, in each army's style"""
    H = meta["hull"]
    culture = name.split("_", 1)[1]
    kind = s["kind"]
    tx, tz, ty = meta.get("turret", (None, 0, None))
    hull_top = H["y"][1]
    deck = s.get("mark_deck", ty if ty is not None else hull_top)
    low = s.get("track_top", 0.45 if kind != "jeep" else 0.5)
    yh = s.get("mark_y", (low + deck) / 2)
    if tx is not None:
        xh = s.get("mark_x", max(H["x"][0] + 0.55, tx - 1.05))
    else:
        xh = {"apc": -0.7, "jeep": -0.45}.get(kind, -0.5) * (H["x"][1] - H["x"][0]) / 4.0
    size = min(0.28, (deck - low) * 0.42)
    zout = max(abs(H["z"][0]), H["z"][1]) * 0.55
    on_hull = lambda P: (P[:, 1] > low + 0.02) & (P[:, 1] < deck - 0.03) & (np.abs(P[:, 2]) > zout)
    on_turret = lambda P: P[:, 1] > deck + 0.06
    yt = (ty or 0) + 0.32
    xt = (tx or 0) - 0.12
    ops = []

    def both(draw_fn, test, facing=0.55):
        ops.extend(wp.both_sides(draw_fn, facing, "z", test))

    if culture == "central_european":
        both(lambda sg: wp.balkenkreuz(xh, yh, size * 1.6), on_hull)
    elif culture == "anglo_american":
        both(lambda sg: wp.star(xh, yh, size), on_hull)
        if tx is not None:
            both(lambda sg: wp.star(xt, yt, 0.17), on_turret, 0.5)
        else:
            ops.append(wp.mark("y", 1, wp.star(H["x"][1] - 0.55, 0.0, 0.24), 0.6, lambda P: P[:, 0] > H["x"][1] - 1.1))
    elif culture == "south_american":
        both(lambda sg: wp.roundel("brazil", xh, yh, size), on_hull)
        both(lambda sg: wp.text("EB", xh + size * 2.2, yh, 0.16, "white", flip=sg < 0), on_hull)
    elif culture == "eastern_european":
        if tx is not None and kind == "tank":
            both(lambda sg: wp.text("За Родину!", xt + 0.1, yt + 0.06, 0.15, "white", flip=sg < 0), on_turret, 0.3)
            both(lambda sg: wp.text("217", xt - 0.05, yt - 0.14, 0.17, "white", flip=sg < 0), on_turret, 0.3)
        else:
            both(lambda sg: wp.red_star(xh if tx is None else xt, yh if tx is None else yt, 0.15), on_hull if tx is None else on_turret, 0.4)
    elif culture == "french":
        if tx is not None:
            both(lambda sg: wp.roundel("france", xt, yt, 0.13), on_turret, 0.4)
        both(lambda sg: wp.roundel("france", xh, yh, min(size, 0.15)) if tx is None else wp.text("VERDUN", xh, yh, 0.14, "white", flip=sg < 0), on_hull)
    elif culture == "low_countries":
        nat = "belgium"
        if tx is not None:
            both(lambda sg: wp.roundel(nat, xt, yt, 0.13), on_turret, 0.4)
        else:
            both(lambda sg: wp.roundel(nat, xh, yh, min(size, 0.15)), on_hull)
    elif culture == "mediterranean":
        both(lambda sg: wp._over(wp.rect_draw(xh, yh, 0.34, 0.2, "#b3282d"), wp.rect_draw(xh - 0.06, yh, 0.04, 0.2, "white"),
                                 wp.rect_draw(xh + 0.06, yh, 0.04, 0.2, "white")), on_hull)
        if tx is not None:
            both(lambda sg: wp.text("3", xt, yt, 0.2, "white", flip=sg < 0), on_turret, 0.4)
    elif culture == "east_asian":
        if tx is not None:
            ops.append(wp.mark("x", 1, wp.star(tx + 0.0, yt, 0.09, "yellow"), 0.45, on_turret))
            ops.append(wp.band("white", tx - 0.8, tx + 0.8, lambda P: (P[:, 1] > yt + 0.08) & (P[:, 1] < yt + 0.13)))
        else:
            both(lambda sg: wp.star(xh, yh, 0.1, "yellow"), on_hull)
    elif culture == "nordic":
        if tx is not None:
            both(lambda sg: wp.roundel("sweden", xt, yt, 0.14), on_turret, 0.4)
        both(lambda sg: wp.text("8205", xh, yh, 0.15, "white", flip=sg < 0), on_hull)
    elif culture == "north_african":
        both(lambda sg: wp.stripes(xh, yh, 0.5, 0.2, ["white", "raf_red", "white"]), on_hull)
    return ops


def find_wheels(V, faces, s):
    """axles of a wheeled vehicle from its mesh: ground contacts give each wheel's x, the tyre's unbroken
    height above the ground there gives its radius"""
    hv = np.concatenate([V[vi] for m, vi, ti in faces if m == "hull"])
    zmax = np.abs(hv[:, 2]).max()
    x0, x1 = s.get("track_x", (99, -99))
    low = hv[(hv[:, 1] < 0.05) & ((hv[:, 0] < x0) | (hv[:, 0] > x1))]
    xs = np.sort(low[:, 0])
    if not len(xs):
        return []
    groups, cur = [], [xs[0]]
    for x in xs[1:]:
        if x - cur[-1] > 0.25:
            groups.append(cur); cur = [x]
        else:
            cur.append(x)
    groups.append(cur)
    wheels = []
    for g in groups:
        xc = (min(g) + max(g)) / 2
        near = hv[(np.abs(hv[:, 0] - xc) < 0.8) & (hv[:, 1] < 1.5) & (np.abs(hv[:, 2]) > zmax - 0.4)]
        best, r = -1, 0.35
        for rr in np.arange(0.22, 0.72, 0.01):        # the circle through the contact that most tyre vertices sit on
            d = np.abs(np.hypot(near[:, 0] - xc, near[:, 1] - rr) - rr)
            score = (d < 0.025).sum() / rr
            if score > best:
                best, r = score, rr
        wheels.append((round(float(xc), 3), round(float(r), 3)))
    return wheels


def _gear_mask(P, N, s, meta):
    """the running gear between the fenders and the ground, inside the track band (wheels, idler, sprocket)"""
    zmax = track_band(s, meta)[0]
    x0, x1 = s.get("track_x", (-99, 99))
    return ((np.abs(P[:, 2]) > zmax - s["tw"] - 0.05) & (P[:, 1] < s.get("track_top", 1.0) - 0.02) & (np.abs(P[:, 2]) < zmax + 0.05)
            & (P[:, 0] > x0) & (P[:, 0] < x1))


# ---------------------------------------------------------------- the vehicles

def side(draw_fn, facing=0.5, test=None):
    return lambda s: _many(wp.both_sides(draw_fn, facing, "z", test))


SPECS = {
    "tank_central_european": dict(
        label="Panzerkampfwagen IV Ausf. G (Germany)", culture="central_european", kind="tank", tw=0.4, track_top=1.08,
        files={"hull": ["bergman/files/pz4g/1-100 pz4g hull 1.STL"], "turret": ["bergman/files/pz4g/1-100 pz4g turret l43 1.STL"]},
        paint=dict(base="dunkelgelb", camo=["olivgruen", "rotbraun"], scale=1.1, cover=0.3, edge=0.25),
        marks=[side(lambda sg: wp.balkenkreuz(-0.6, 1.4, 0.5), 0.6, lambda P: (P[:, 1] > 1.2) & (P[:, 1] < 1.75)),
               side(lambda sg: wp.text("421", -0.2, 2.06, 0.26, "#9e1d1a", "white", flip=sg < 0), 0.6, lambda P: P[:, 1] > 1.75),
               lambda s: wp.mark("x", -1, wp.balkenkreuz(0.0, 1.3, 0.4), 0.6, lambda P: P[:, 1] < 1.75)],
        chimney=[-3.0, 0.9], crew=[[1.3, 1.25, -0.55], [1.3, 1.25, 0.55], [0.3, 1.5, 0.4], [0.3, 1.5, -0.4]]),
    "apc_central_european": dict(
        label="Sd.Kfz. 251/1 Ausf. D half-track (Germany)", culture="central_european", kind="apc", tw=0.32, track_top=0.95,
        track_x=(-3.0, 0.9), wheels=[(2.43, 0.40)], hull_target=6500,
        files={"hull": ["bergman/files/Sdkfz251-D1/1-100 Sdkfz 251-D1-2.STL"]},
        paint=dict(base="dunkelgelb", camo=["olivgruen"], scale=1.0, cover=0.3, edge=0.25),
        marks=[side(lambda sg: wp.balkenkreuz(-1.4, 1.35, 0.4), 0.5, lambda P: P[:, 1] > 1.0),
               lambda s: wp.mark("x", -1, wp.balkenkreuz(0.0, 1.3, 0.35), 0.6)],
        seat=[0.9, 0.95, -0.4], chimney=[2.0, 0.7],
        crew=[[0.9, 0.95, 0.4]] + [[-2.3 + i * 0.6, 1.0, sd * 0.55] for i in range(4) for sd in (1, -1)]),
    "jeep_central_european": dict(
        label="Volkswagen Kübelwagen Typ 82 (Germany)", culture="central_european", kind="jeep", tracks=False, hull_target=5000,
        wheels=[(-1.18, 0.34), (1.32, 0.34)], drop_boxes=[(-0.5, 0.5, 0.95, 2.0, -0.75, 0.02)],
        files={"hull": ["bergman/files/kubelwagen/1-100 kubelwagen-open-1.STL"]},
        paint=dict(base="dunkelgelb", camo=["olivgruen"], scale=0.9, cover=0.28, edge=0.25, dust_h=0.6),
        marks=[],
        seat=[0.0, 0.7, -0.35], chimney=[-1.9, 0.4], crew=[[0.0, 0.7, 0.35], [-0.8, 0.7, 0.35], [-0.8, 0.7, -0.35]]),
}

SEL = "sel"
BERG = [[0, 0, 1], [0, 1, 0], [-1, 0, 0]]          # m_bergman: length +z (front), up +y
YUP_XBACK = [[-1, 0, 0], [0, 1, 0], [0, 0, -1]]    # TigerAce fan packs: length x (front -x), up +y
ZUP_YBACK = [[0, -1, 0], [0, 0, 1], [-1, 0, 0]]    # TigerAce assault pack: length y (front -y), up +z


def sel(name, *fs):
    return [f"{SEL}/{name}/{f}" for f in fs]


def old_paint(name):
    import ww2_armour
    return dict(ww2_armour.SPECS[name]["paint"]) if name in ww2_armour.SPECS else dict(base="od")


def tank(name, label, hull, turret, tw, top, scale=0.1, axes=BERG, **kw):
    d = dict(label=label, culture=name.split("_", 1)[1], kind="tank", tw=tw, track_top=top, scale=scale, axes=axes,
             files={"hull": sel(name, *hull), "turret": sel(name, *turret)}, paint=old_paint(name), marks=[])
    d.update(kw)
    return d


def vehicle(name, kind, label, hull, turret=(), scale=0.1, axes=BERG, **kw):
    d = dict(label=label, culture=name.split("_", 1)[1], kind=kind, scale=scale, axes=axes, tracks=False, wheels="auto",
             files={"hull": sel(name, *hull), "turret": sel(name, *turret)}, paint=old_paint(name), marks=[])
    d.update(kw)
    return d


SPECS.update({
    "tank_anglo_american": tank("tank_anglo_american", "M4A3 Sherman (USA)", ["1-100 m4a3-late-1.STL"], ["1-100 m4a3-turret-1.STL"], 0.42, 0.98),
    "tank_eastern_european": tank("tank_eastern_european", "T-34/76 model 1941 (USSR)", ["t-34.stl"], ["t-34-76_1941_turret_new.stl"], 0.5, 0.95,
                                  axes=ZUP_YBACK, placed=True),
    "tank_french": tank("tank_french", "SOMUA S35 (France)", ["1-100 somua s35-4.STL"], ["1-100 somua s-35 turret-3.STL"], 0.36, 0.62, belt_inset=0.0),
    "tank_low_countries": tank("tank_low_countries", "Renault AMR 35 (France, Belgium)", ["amr_35.stl", "amr_35_tracks_left.stl", "amr_35_tracks_right.stl"],
                               ["amr_35_turret.stl"], 0.22, 0.75, axes=YUP_XBACK, placed=True),
    "tank_mediterranean": tank("tank_mediterranean", "Carro Armato M13/40 (Italy)", ["m13-40-1.STL"], ["m13-40 turret-11.STL"], 0.26, 0.95, scale=0.2),
    "tank_east_asian": tank("tank_east_asian", "Type 97 Chi-Ha (Japan)", ["chi-ha 4.STL"], ["chi-ha turret 2.STL"], 0.33, 1.0, scale=0.2,
                               turret_at=(0.357, 0.284)),
    "tank_nordic": tank("tank_nordic", "Stridsvagn m/41 (Pz 38(t) Ausf. S) (Sweden)", ["1-100 pz38t-s-3.STL"], ["1-100 pz38t-bcdefgs-turret-1.STL"], 0.29, 0.95),
    "tank_north_african": tank("tank_north_african", "Crusader III, Cruiser Tank Mk VI (Britain)", ["crusader ii- iii-1.STL"], ["crusader iii turret.STL"],
                               0.36, 1.02, scale=0.2),
    "tank_south_american": tank("tank_south_american", "M5A1 Stuart (Brazil)", ["1-100 stuart-m5a1-1.STL"], ["1-100 stuart-m5a1-turret-1.STL"], 0.295, 1.0),
    "apc_anglo_american": vehicle("apc_anglo_american", "apc", "M9A1 half-track (USA)", ["1-100 m9a1-roller-1.STL"], tracks=True, tw=0.31, track_top=1.02, belt_depth=0.1,
                                  track_x=(-3.5, 0.6), wheels=[(2.207, 0.46)]),
    "apc_eastern_european": vehicle("apc_eastern_european", "apc", "BA-10 armoured car (USSR)", ["ba-10.stl"], ["ba-10_turret.stl"], axes=YUP_XBACK),
    "apc_french": vehicle("apc_french", "apc", "Renault UE armoured carrier (France)", ["Renault UE-1.STL"], scale=0.2, tracks=True, tw=0.18, track_top=0.55, gear_mask=False),
    "apc_north_african": vehicle("apc_north_african", "apc", "Universal Carrier (Britain)", ["carrier-late-1.STL"], scale=0.2, tracks=True, tw=0.26, track_top=0.7),
    "apc_south_american": vehicle("apc_south_american", "apc", "M8 Greyhound armoured car (Brazil)", ["m8 greyhound-late-2.STL"], ["m8 greyhound-turret-late-1.STL"], scale=0.2,
                                  wheels=[(-1.58, 0.47), (-0.4, 0.47), (1.69, 0.47)]),
    "apc_low_countries": vehicle("apc_low_countries", "apc", "Daimler Armoured Car (Free Belgian and Dutch brigades)", ["daimler ac-1.STL"], ["daimler ac turret-1.STL"], scale=0.2,
                                 paint=dict(base="#5b5a3f"), wheels=[(-1.184, 0.5), (1.416, 0.5)]),
    "jeep_anglo_american": vehicle("jeep_anglo_american", "jeep", "Willys MB jeep (USA)", ["1-100 jeep-open-window up-mg-5.STL"]),
    "jeep_south_american": vehicle("jeep_south_american", "jeep", "Willys MB jeep (Brazil)", ["1-100 jeep-open-window up-5.STL"]),
    "jeep_eastern_european": vehicle("jeep_eastern_european", "jeep", "Willys MB, Lend-Lease (USSR)", ["1-100 jeep-closed-5.STL"]),
    "jeep_french": vehicle("jeep_french", "jeep", "Citroën Traction Avant staff car (France)", ["citroen ta-1.STL"], scale=0.2,
                           axes=[[0, 0, -1], [0, 1, 0], [1, 0, 0]], wheels=[(-1.649, 0.33), (1.629, 0.33)]),
    "jeep_low_countries": vehicle("jeep_low_countries", "jeep", "Dodge WC57 command car (Netherlands, Belgium)", ["dodge-wc57-open-1.STL"], scale=0.2,
                                  drop_boxes=[(-0.35, 0.48, 1.25, 2.0, -0.9, -0.02)]),
})

IDENT = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
CANVAS, GLASS = "#8a7f5c", "#262c30"
# the twin Oerlikons: kept whole (more faces for the turret) and in gun metal, so they read as guns and not stubs
CRUSADER_AA = dict(turret_target=5000, paint_boxes=[(1.05, 2.4, 1.62, 1.96, 0.0, 0.3, "#34363a")])


def own(name, kind, label, turret=False, **kw):
    """the hand-built meshes from tools/blender_model.py (already in our axes, metres)"""
    d = dict(label=label, culture=name.split("_", 1)[1], kind=kind, scale=1.0, axes=IDENT, tracks=False, wheels="auto", placed=True,
             files={"hull": [f"own/{name}/hull.stl"], "turret": [f"own/{name}/turret.stl"] if turret else []},
             paint=old_paint(name), marks=[], hull_target=7000)
    d.update(kw)
    return d


SPECS.update({
    "apc_mediterranean": vehicle("apc_mediterranean", "apc", "Autoblinda AB 41 (Italy)", ["ab41_assembled.stl"], ["ab41_turret.stl"],
                                 axes=YUP_XBACK),
    "apc_nordic": own("apc_nordic", "apc", "Pansarbil m/39 Lynx (Sweden)", turret=True),
    "apc_east_asian": own("apc_east_asian", "apc", "Type 1 Ho-Ha half-track (Japan)", tracks=True, tw=0.3, track_top=0.82, track_z=1.0,
                          track_x=(-3.1, 1.2), wheels=[(2.43, 0.45)]),
    "jeep_mediterranean": own("jeep_mediterranean", "jeep", "Fiat 508 CM Coloniale (Italy)",
                              paint_boxes=[(-2.0, -1.4, 1.0, 1.3, 0.0, 0.7, CANVAS), (-1.6, 0.2, 0.6, 1.2, 0.0, 0.56, "#5a4632")]),
    "jeep_east_asian": own("jeep_east_asian", "jeep", "Type 95 Kurogane scout car (Japan)",
                           paint_boxes=[(-2.0, 0.45, 1.02, 1.7, 0.0, 0.75, CANVAS)]),
    "jeep_nordic": own("jeep_nordic", "jeep", "Volvo TPV radio car (Sweden)",
                       paint_boxes=[(0.62, 1.0, 1.52, 2.15, 0.0, 0.84, GLASS), (-2.1, 0.5, 1.55, 2.05, 0.9, 1.0, GLASS)]),
    "jeep_north_african": own("jeep_north_african", "jeep", "Austin 10 light utility 'Tilly' (Britain)",
                              paint_boxes=[(-2.05, -0.45, 1.01, 1.7, 0.0, 0.75, CANVAS), (0.52, 0.75, 1.15, 1.62, 0.0, 0.62, GLASS),
                                           (-0.4, 0.4, 1.12, 1.55, 0.66, 0.75, GLASS)]),
})





# ---------------------------------------------------------------- division vehicles: light/heavy tanks, tank destroyers, SPAA
# (painted in the culture's tank scheme; a slot without its own mesh reuses another culture's, as the armies did)

# the Archer's 17-pounder points over the engine deck (it fought in reverse): turned round so the gun leads, as the game
# fires a casemate gun ahead and drives forward
ARCHER = [[0, 0, -1], [0, 1, 0], [1, 0, 0]]


def kit(name, kind, label, hull, turret=(), src=None, scale=0.1, axes=BERG, **kw):
    culture = name.split("_", 1)[1]
    folder = src or name
    d = dict(label=label, culture=culture, kind=kind, scale=scale, axes=axes,
             files={"hull": sel(folder, *hull), "turret": sel(folder, *turret)}, paint=old_paint("tank_" + culture), marks=[])
    if kind == "tank":
        d.update(tw=kw.pop("tw", 0.3), track_top=kw.pop("top", 0.9))
    else:
        d.update(tracks=False, wheels="auto")
    d.update(kw)
    return d


SPECS.update({
    # light tanks
    "ltank_central_european": kit("ltank_central_european", "tank", "Panzerkampfwagen II Ausf. F (Germany)", ["pziif.stl"],
                                  ["panzer_2_ausf_f_turret.stl"], tw=0.3, top=0.75),
    "ltank_eastern_european": kit("ltank_eastern_european", "tank", "T-60 (USSR)", ["t-60-1.STL"], ["t-60-turret-1.STL"], scale=0.2, tw=0.26, top=0.7),
    "ltank_french": kit("ltank_french", "tank", "Renault R35 (France)", ["renault r35-3.STL"], ["renault r35 turret-1.STL"], scale=0.2, tw=0.24, top=0.75),
    "ltank_low_countries": kit("ltank_low_countries", "tank", "Hotchkiss H39 (France, Belgium)", ["1-100 Hotchkiss h39-4.STL"],
                               ["1-100 hotchkiss h39 turret-long-1.STL"], tw=0.26, top=0.75),
    "ltank_mediterranean": kit("ltank_mediterranean", "tank", "Carro Veloce L3/35 (Italy)", ["1-100 cv35 -1.STL"], tw=0.2, top=0.55),
    "ltank_anglo_american": kit("ltank_anglo_american", "tank", "M24 Chaffee (USA)", ["chaffee-1.STL"], ["chaffee turret 1.STL"], scale=0.2, tw=0.4, top=0.95),
    "ltank_north_african": kit("ltank_north_african", "tank", "Tetrarch, Light Tank Mk VII (Britain)", ["1-100 tetrarch 6.STL"],
                               ["1-100 tetrarch turret-1.STL"], tw=0.3, top=0.8),
    "ltank_south_american": kit("ltank_south_american", "tank", "M5A1 Stuart (Brazil)", ["1-100 stuart-m5a1-1.STL"],
                                ["1-100 stuart-m5a1-turret-1.STL"], tw=0.295, top=1.0),
    # heavy tanks
    "htank_central_european": kit("htank_central_european", "tank", "Tiger I (Germany)", ["1-100 Tiger i mid-1.STL"],
                                  ["1-100 Tiger i mid turret-1.STL"], tw=0.6, top=1.1),
    "htank_eastern_european": kit("htank_eastern_european", "tank", "KV-1 model 1939 (USSR)", ["kv-1_1939.stl"], ["kv1_turret_1939_revised.stl"],
                                  axes=[[0, -1, 0], [-1, 0, 0], [0, 0, -1]], tw=0.62, top=1.15),
    "htank_french": kit("htank_french", "tank", "Char B1 bis (France)", ["1-100 Char B1 bis-9.STL"], ["1-100 Char B1 bis turret-1.STL"], tw=0.5, top=1.5),
    "htank_mediterranean": kit("htank_mediterranean", "tank", "Carro Armato P26/40 (Italy)", ["p40-1.STL"], ["p40 turret-1.STL"], scale=0.2, tw=0.4, top=1.0),
    "htank_anglo_american": kit("htank_anglo_american", "tank", "M26 Pershing (USA)", ["pershing-6.STL"], ["pershing turret 2.STL"], scale=0.2, tw=0.5, top=1.0),
    "htank_north_african": kit("htank_north_african", "tank", "Churchill Mk VII (Britain)", ["Churchill-VII-1.STL"], ["Churchill-VII-turret-1.STL"],
                               scale=0.2, tw=0.45, top=1.55),
    "htank_east_asian": kit("htank_east_asian", "tank", "Type 97 Shinhoto Chi-Ha (Japan)", ["shinhoto chi-ha 2.STL"], ["shinhoto chi-ha turret 1.STL"],
                            scale=0.2, tw=0.33, top=1.0, turret_at=(0.353, 0.192)),
    "htank_low_countries": kit("htank_low_countries", "tank", "Churchill Mk VII (Free Belgian and Dutch brigades)", ["Churchill-VII-1.STL"],
                               ["Churchill-VII-turret-1.STL"], src="htank_north_african", scale=0.2, tw=0.45, top=1.55),
    "htank_south_american": kit("htank_south_american", "tank", "M26 Pershing (Brazil)", ["pershing-6.STL"], ["pershing turret 2.STL"],
                                src="htank_anglo_american", scale=0.2, tw=0.5, top=1.0),
    # tank destroyers
    "td_central_european": kit("td_central_european", "tank", "Jagdpanzer IV (Germany)", ["1-100 jagdpz-iv-openidler-1.STL"], tw=0.4, top=1.0),
    "td_eastern_european": kit("td_eastern_european", "tank", "SU-85 (USSR)", ["1-100 SU-85-1.STL"], tw=0.5, top=0.95),
    "td_french": kit("td_french", "tank", "SOMUA SAu 40 (France)", ["1-100 somua sau40-18.STL"], ["1-100 somua sau40 turret-1.STL"], tw=0.36, top=0.62,
                     belt_inset=0.0),
    "td_mediterranean": kit("td_mediterranean", "tank", "Semovente da 75/18 (Italy)", ["semovente m41 da75-18-1.STL"], scale=0.2, tw=0.26, top=0.95),
    "td_anglo_american": kit("td_anglo_american", "tank", "M18 Hellcat (USA)", ["m18-1.STL"], ["M18 turret 1.STL"], scale=0.2, tw=0.38, top=0.95),
    "td_north_african": kit("td_north_african", "tank", "Archer, 17-pdr SP Valentine (Britain)", ["archer-nocrew-2.STL"], scale=0.2, tw=0.3, top=0.9,
                            axes=ARCHER, chimney=[3.2, 0.9]),
    "td_low_countries": kit("td_low_countries", "tank", "Archer (Free Belgian and Dutch brigades)", ["archer-nocrew-2.STL"], src="td_north_african",
                            scale=0.2, tw=0.3, top=0.9, axes=ARCHER, chimney=[3.2, 0.9]),
    "td_south_american": kit("td_south_american", "tank", "M18 Hellcat (Brazil)", ["m18-1.STL"], ["M18 turret 1.STL"], src="td_anglo_american",
                             scale=0.2, tw=0.38, top=0.95),
    # self-propelled AA
    "spaa_central_european": kit("spaa_central_european", "apc", "Sd.Kfz. 10/4 with 2 cm FlaK 30 (Germany)", ["Sdkfz 10-4-1.STL"],
                                 ["sdkfz 10-4 gun-1.STL"], scale=0.2, tracks=True, tw=0.25, track_top=0.75,
                                 track_z=0.95, track_x=(-2.7, 1.3), wheels=[(2.163, 0.4)], turret_at=(-1.35, 0.0)),
    "spaa_eastern_european": kit("spaa_eastern_european", "apc", "GAZ-AAA with 4M quadruple Maxim (USSR)", ["gaz_aaa.stl"], axes=IDENT,
                                 turret_scale=1.0, turret_axes=IDENT, turret_at=(-1.75, 0.0), turret_sit="base", gun_cut=0.12,
                                 wheels=[(1.97, 0.4), (-0.646, 0.39), (-1.556, 0.38)]),
    "spaa_anglo_american": kit("spaa_anglo_american", "apc", "M17 multiple gun motor carriage (USA)", ["1-100 m17-1.STL"], ["1-100 m17-turret-1.STL"],
                               tracks=True, tw=0.31, track_top=1.02, belt_depth=0.1, track_x=(-3.5, 0.6), wheels=[(2.207, 0.46)],
                               turret_target=5000, gun_target=2400),     # four .50s and their mount: 400 faces left them as shards
    "spaa_north_african": kit("spaa_north_african", "tank", "Crusader AA Mk II (Britain)", ["crusader AA mk2-1.STL"], ["crusader AA mk2 turret-1.STL"],
                              scale=0.2, tw=0.36, top=1.02, **CRUSADER_AA),
    "spaa_low_countries": kit("spaa_low_countries", "tank", "Crusader AA Mk II (Free Belgian and Dutch brigades)", ["crusader AA mk2-1.STL"],
                              ["crusader AA mk2 turret-1.STL"], src="spaa_north_african", scale=0.2, tw=0.36, top=1.02, **CRUSADER_AA),
    "spaa_south_american": kit("spaa_south_american", "apc", "M17 multiple gun motor carriage (Brazil)", ["1-100 m17-1.STL"], ["1-100 m17-turret-1.STL"],
                               src="spaa_anglo_american", tracks=True, tw=0.31, track_top=1.02, belt_depth=0.1, track_x=(-3.5, 0.6), wheels=[(2.207, 0.46)],
                               turret_target=5000, gun_target=2400),
})
SPECS["spaa_eastern_european"]["files"]["turret"] = ["own/spaa_eastern_european/turret.stl"]   # hand-built 4M mount
SPECS["spaa_mediterranean"] = own("spaa_mediterranean", "apc", "Camionetta AS42 Sahariana with Breda 20/65 (Italy)", turret=True,
                                  paint=old_paint("tank_mediterranean"), gun_cut=0.14, mark_x=-0.6, mark_y=1.12, mark_deck=1.25)
# Brazil's medium tank: the Sherman it received (its Stuart is now the light tank)
SPECS["tank_south_american"] = tank("tank_south_american", "M4A1(76)W Sherman (Brazil)", ["m4a1-76w-hvss-1.STL"], ["m4a1-76-turret-mg-1.STL"],
                                    0.45, 1.0, scale=0.2)
# seats the finder can't see (closed bodies, benches along the sides)
for _n, _seat, _crew in [
        ("jeep_french", [0.2, 0.75, -0.32], [[0.2, 0.75, 0.32], [-0.75, 0.75, -0.32], [-0.75, 0.75, 0.32]]),
        ("jeep_north_african", [0.25, 0.75, -0.3], [[0.25, 0.75, 0.3], [-1.0, 0.95, -0.35], [-1.0, 0.95, 0.35]]),
        ("jeep_low_countries", [0.27, 0.9, -0.32], [[0.27, 0.9, 0.32], [-0.75, 0.9, -0.32], [-0.75, 0.9, 0.32]]),
        ("jeep_eastern_european", [0.208, 0.69, -0.32], [[0.208, 0.69, 0.32], [-0.6, 0.69, -0.32], [-0.6, 0.69, 0.32]]),
        ("apc_east_asian", [0.9, 1.0, -0.4], [[0.9, 1.0, 0.4]] + [[x, 1.12, z] for x in (-2.5, -1.8, -1.1, -0.4) for z in (-0.6, 0.6)])]:
    SPECS[_n]["seat"], SPECS[_n]["crew"] = _seat, _crew


# ---------------------------------------------------------------- the rest of the division kit (tools/blender_kit.py + pack guns)

def hand(name, kind, label, mesh=None, turret=False, **kw):
    """a blender_kit.py mesh; `mesh` names another slot's mesh where armies used the same equipment"""
    m = mesh or name
    d = own(name, kind, label, turret=turret, paint=old_paint("tank_" + name.split("_", 1)[1]))
    d["files"] = {"hull": [f"own/{m}/hull.stl"], "turret": [f"own/{m}/turret.stl"] if turret else []}
    d.update(kw)
    return d


ZUP_X = [[1, 0, 0], [0, 0, 1], [0, -1, 0]]       # assault pack guns: length x, up z
ZDN_X = [[1, 0, 0], [0, 0, -1], [0, 1, 0]]
BACK = [[-1, 0, 0], [0, 1, 0], [0, 0, -1]]       # y-up pack guns whose muzzle points -x       # the same, printed upside down (45 mm, Pak 36)
ZUP_Y = [[0, 1, 0], [0, 0, 1], [1, 0, 0]]        # the 8.8: barrel along y, up z
ZUP_NX = [[-1, 0, 0], [0, 0, 1], [0, 1, 0]]      # barrel along -x, up z (TigerAce's Italian and Japanese packs)
STATIC = dict(tracks=False, wheels=[], insignia=False)


def gun(name, label, seat=(-0.85, 0.0, 0.45), crew=((-0.85, 0.0, -0.45), (-1.6, 0.0, 0.6)), pack=None, **kw):
    """an emplaced weapon: no tracks, no turning wheels, no national markings; crew stand round it"""
    extra = dict(STATIC, seat=list(seat), crew=[list(c) for c in crew])
    extra.update(kw)
    if pack:
        src, files = pack[0], pack[1]
        return kit(name, "gun", label, files, pack[2] if len(pack) > 2 else (), src=src, **extra)
    return hand(name, "gun", label, mesh=extra.pop("mesh", None), turret=extra.pop("turret", False), **extra)


MG_SEAT = dict(seat=(-0.75, 0.0, 0.2), crew=((-0.55, 0.0, 0.55),))
MORTAR_SEAT = dict(seat=(-0.35, 0.0, 0.45), crew=((-0.7, 0.0, 0.75),))
BOFORS = dict(mesh="aagun_bofors", turret=True, gun_cut=0.14, seat=(-0.25, 1.05, 0.62), crew=((-0.25, 1.05, -0.62), (-1.2, 0.0, 1.0)))
LC, BR = "(Free Belgian and Dutch brigades)", "(Brazil)"

SPECS.update({
    # anti-tank guns
    "atgun_central_european": gun("atgun_central_european", "5 cm PaK 38 (Germany)", pack=("atgun_central_european", ["pak38.stl"]), axes=BACK),
    "atgun_eastern_european": gun("atgun_eastern_european", "45 mm anti-tank gun M1937 (53-K) (USSR)", pack=("atgun_eastern_european", ["45mm.stl"]), axes=ZDN_X),
    "atgun_french": gun("atgun_french", "Canon de 47 mm SA mle 1937 (France)"),
    "atgun_low_countries": gun("atgun_low_countries", "Ordnance QF 17-pounder " + LC, pack=("atgun_north_african", ["17pdr-deployed-2.STL"]), scale=0.2),
    "atgun_mediterranean": gun("atgun_mediterranean", "Cannone da 47/32 mod. 35 (Italy)", pack=("atgun_mediterranean", ["1-100 cannone da 47-32 wheel -1.STL"], ["1-100 cannone da 47-32 -1.STL"]),
                               turret_at=(0.0, 0.0), turret_sit="base"),
    "atgun_anglo_american": gun("atgun_anglo_american", "37 mm gun M3 (USA)", pack=("atgun_shared_37mm", ["pak36.stl"]), axes=ZDN_X),
    "atgun_north_african": gun("atgun_north_african", "Ordnance QF 17-pounder (Britain)", pack=("atgun_north_african", ["17pdr-deployed-2.STL"]), scale=0.2),
    "atgun_east_asian": gun("atgun_east_asian", "Type 1 47 mm anti-tank gun (Japan)"),
    "atgun_nordic": gun("atgun_nordic", "3,7 cm pansarvärnskanon m/34 (Sweden)"),
    "atgun_south_american": gun("atgun_south_american", "37 mm gun M3 " + BR, pack=("atgun_shared_37mm", ["pak36.stl"]), axes=ZDN_X),
    # anti-aircraft guns
    "aagun_central_european": gun("aagun_central_european", "8,8 cm Flak 36 (Germany)", pack=("aagun_central_european", ["88_bottom.stl"], ["flak36_shield.stl"]),
                                  axes=ZUP_Y, turret_at=(0.0, 0.0), turret_sit="base", seat=(-1.2, 0.3, 0.9), crew=((-1.2, 0.3, -0.9), (-2.5, 0.0, 0.0))),
    "aagun_eastern_european": gun("aagun_eastern_european", "37 mm 61-K, Bofors pattern (USSR)", **BOFORS),
    "aagun_french": gun("aagun_french", "Bofors 40 mm (France)", **BOFORS),
    "aagun_low_countries": gun("aagun_low_countries", "Bofors 40 mm " + LC, **BOFORS),
    "aagun_mediterranean": gun("aagun_mediterranean", "Breda 20/65 mod. 35 (Italy)", pack=("aagun_mediterranean", ["1-100 breda 20mm towed -1.STL"], ["1-100 breda 20mm 3.STL"]),
                                turret_at=(0.0, 0.0), turret_sit="base"),
    "aagun_anglo_american": gun("aagun_anglo_american", "40 mm gun M1, Bofors (USA)", **BOFORS),
    "aagun_north_african": gun("aagun_north_african", "Bofors 40 mm Mk I (Britain)", **BOFORS),
    "aagun_east_asian": gun("aagun_east_asian", "Type 98 20 mm AA machine cannon (Japan)", turret=True, gun_cut=0.14, seat=(-0.25, 0.7, 0.36),
                            crew=((-0.25, 0.7, -0.36), (-1.0, 0.0, 0.8))),
    "aagun_nordic": gun("aagun_nordic", "40 mm luftvärnsautomatkanon m/36 (Sweden)", **BOFORS),
    "aagun_south_american": gun("aagun_south_american", "40 mm gun M1, Bofors " + BR, **BOFORS),
    # heavy flak (the heavy flak position), TigerAce1945's packs (thing:1972117, 7257211, 5759284) at 1:100
    "haa_eastern_european": gun("haa_eastern_european", "85 mm air defense gun M1939 (52-K) (USSR)",
                                pack=("heavy_aa_eastern_european", ["85mm/85mm_bottom.stl"], ["85mm/85mm_top_shield.stl"]),
                                axes=ZUP_Y, turret_at=(0.0, 0.0), turret_sit="base", seat=(-1.2, 0.3, 0.9), crew=((-1.2, 0.3, -0.9), (-2.5, 0.0, 0.0))),
    "haa_mediterranean": gun("haa_mediterranean", "Cannone da 90/53 (Italy)",
                             pack=("heavy_aa_mediterranean", ["Cannone da 90-53/90_53_Base.stl"], ["Cannone da 90-53/90_53_Gun.stl"]),
                             axes=ZUP_NX, turret_at=(0.0, 0.0), turret_sit="base", seat=(-1.2, 0.3, 0.9), crew=((-1.2, 0.3, -0.9), (-2.5, 0.0, 0.0))),
    "haa_north_african": gun("haa_north_african", "QF 3.7-inch AA gun Mk I (Britain)", turret=True, gun_cut=0.14,
                             seat=(-0.55, 1.7, 0.75), crew=((-0.55, 1.7, -0.75), (-0.9, 0.0, 1.6), (-2.0, 0.0, 0.0))),
    "haa_east_asian": gun("haa_east_asian", "Type 88 75 mm AA gun (Japan)",
                          pack=("heavy_aa_east_asian", ["Type_88_75mm/Type_88_75mm_Center_Complete .stl"], ["Type_88_75mm/Type_88_75mm_Gun.stl"]),
                          axes=ZUP_NX, turret_at=(0.0, 0.0), turret_sit="base", seat=(-1.0, 0.3, 0.8), crew=((-1.0, 0.3, -0.8), (-2.2, 0.0, 0.0))),
    # field guns
    "fgun_central_european": gun("fgun_central_european", "7,5 cm leIG 18 infantry gun (Germany)", pack=("fgun_central_european", ["ig75mm.stl"]), axes=BACK),
    "fgun_eastern_european": gun("fgun_eastern_european", "76 mm divisional gun M1939 (USV) (USSR)", pack=("fgun_eastern_european", ["m1939_usv.stl"]), axes=BACK),
    "fgun_french": gun("fgun_french", "Canon de 75 mle 1897 (France)"),
    "fgun_low_countries": gun("fgun_low_countries", "BL 5.5-inch medium gun " + LC, pack=("fgun_north_african", ["5_5inch_unlimbered_full.stl"]), axes=BACK),
    "fgun_mediterranean": gun("fgun_mediterranean", "Obice da 75/18 mod. 35 (Italy)"),
    "fgun_anglo_american": gun("fgun_anglo_american", "105 mm howitzer M2A1 (USA)"),
    "fgun_north_african": gun("fgun_north_african", "BL 5.5-inch medium gun (Britain)", pack=("fgun_north_african", ["5_5inch_unlimbered_full.stl"]), axes=BACK),
    "fgun_east_asian": gun("fgun_east_asian", "Type 90 75 mm field gun (Japan)"),
    "fgun_nordic": gun("fgun_nordic", "7,5 cm kanon m/02-33 (Sweden)"),
    "fgun_south_american": gun("fgun_south_american", "105 mm howitzer M2A1 " + BR, mesh="fgun_anglo_american"),
    # machine guns
    "mg_central_european": gun("mg_central_european", "MG 34 on Lafette 34 (Germany)", **MG_SEAT),
    "mg_eastern_european": gun("mg_eastern_european", "Maxim M1910 on Sokolov mount (USSR)", **MG_SEAT),
    "mg_french": gun("mg_french", "Hotchkiss mle 1914 (France)", **MG_SEAT),
    "mg_low_countries": gun("mg_low_countries", "Vickers .303 " + LC, mesh="mg_vickers", **MG_SEAT),
    "mg_mediterranean": gun("mg_mediterranean", "Breda mod. 37 (Italy)", **MG_SEAT),
    "mg_anglo_american": gun("mg_anglo_american", "Browning M1917A1 (USA)", **MG_SEAT),
    "mg_north_african": gun("mg_north_african", "Vickers .303 Mk I (Britain)", mesh="mg_vickers", **MG_SEAT),
    "mg_east_asian": gun("mg_east_asian", "Type 92 heavy machine gun (Japan)", **MG_SEAT),
    "mg_nordic": gun("mg_nordic", "Kulspruta m/36, licence Browning (Sweden)", mesh="mg_anglo_american", **MG_SEAT),
    "mg_south_american": gun("mg_south_american", "Browning M1917A1 " + BR, mesh="mg_anglo_american", **MG_SEAT),
    # mortars
    "mortar_central_european": gun("mortar_central_european", "8 cm Granatwerfer 34 (Germany)", **MORTAR_SEAT),
    "mortar_eastern_european": gun("mortar_eastern_european", "82-BM-37 (USSR)", **MORTAR_SEAT),
    "mortar_french": gun("mortar_french", "Brandt 81 mm mle 27/31 (France)", **MORTAR_SEAT),
    "mortar_low_countries": gun("mortar_low_countries", "Ordnance ML 3-inch mortar " + LC, mesh="mortar_north_african", **MORTAR_SEAT),
    "mortar_mediterranean": gun("mortar_mediterranean", "Mortaio da 81/14 mod. 35 (Italy)", **MORTAR_SEAT),
    "mortar_anglo_american": gun("mortar_anglo_american", "81 mm mortar M1 (USA)", **MORTAR_SEAT),
    "mortar_north_african": gun("mortar_north_african", "Ordnance ML 3-inch mortar (Britain)", **MORTAR_SEAT),
    "mortar_east_asian": gun("mortar_east_asian", "Type 97 81 mm infantry mortar (Japan)", **MORTAR_SEAT),
    "mortar_nordic": gun("mortar_nordic", "8 cm granatkastare m/29 (Sweden)", **MORTAR_SEAT),
    "mortar_south_american": gun("mortar_south_american", "81 mm mortar M1 " + BR, mesh="mortar_anglo_american", **MORTAR_SEAT),
})


def moto(name, label, sidecar=False, mesh=None):
    zb = -0.3 if sidecar else 0.0
    crew = [[-0.55, 0.82, zb]] + ([[-0.3, 0.6, 0.5]] if sidecar else [])
    return hand(name, "jeep", label, mesh=mesh, wheels=[], insignia=False, seat=[-0.22, 0.9, zb], crew=crew, hull_target=5000)


SPECS.update({
    "moto_central_european": moto("moto_central_european", "BMW R75 with sidecar (Germany)", True),
    "moto_eastern_european": moto("moto_eastern_european", "M-72 with sidecar (USSR)", True),
    "moto_french": moto("moto_french", "Gnome-Rhône AX2 with sidecar (France)", True),
    "moto_low_countries": moto("moto_low_countries", "FN M12 with sidecar (Belgium)", True),
    "moto_mediterranean": moto("moto_mediterranean", "Moto Guzzi Alce (Italy)"),
    "moto_anglo_american": moto("moto_anglo_american", "Harley-Davidson WLA (USA)"),
    "moto_north_african": moto("moto_north_african", "BSA M20 (Britain)"),
    "moto_east_asian": moto("moto_east_asian", "Rikuo Type 97 with sidecar (Japan)", True),
    "moto_nordic": moto("moto_nordic", "Husqvarna mc m/42 (Sweden)"),
    "moto_south_american": moto("moto_south_american", "Harley-Davidson WLA " + BR, mesh="moto_anglo_american"),
    # tracked and lorry-borne vehicles
    "ltank_east_asian": hand("ltank_east_asian", "tank", "Type 95 Ha-Go (Japan)", turret=True, tracks=True, tw=0.25, track_top=0.99, track_z=0.985),
    "ltank_nordic": hand("ltank_nordic", "tank", "Stridsvagn m/38 (Sweden)", turret=True, tracks=True, tw=0.26, track_top=0.99, track_z=0.99),
    "htank_nordic": hand("htank_nordic", "tank", "Stridsvagn m/42 (Sweden)", turret=True, tracks=True, tw=0.35, track_top=1.12, track_z=1.175),
    "td_east_asian": hand("td_east_asian", "tank", "Type 1 Ho-Ni I (Japan)", tracks=True, tw=0.33, track_top=1.06, track_z=1.145),
    "td_nordic": hand("td_nordic", "tank", "Pansarvärnskanonvagn m/43 (Sweden)", tracks=True, tw=0.35, track_top=1.12, track_z=1.175),
    "spaa_nordic": hand("spaa_nordic", "tank", "Luftvärnskanonvagn fm/43 (Sweden)", turret=True, tracks=True, tw=0.26, track_top=0.99,
                        track_z=0.99, gun_cut=0.8),
    "spaa_east_asian": hand("spaa_east_asian", "apc", "Type 98 20 mm on an Isuzu Type 94 lorry (Japan)", turret=True, gun_cut=0.14),
    "spaa_french": hand("spaa_french", "apc", "Laffly S20TL with 25 mm Hotchkiss (France)", turret=True, gun_cut=0.14),
})


# the motorcycles' layout as tools/blender_kit.py builds them (for plates and markings)
_MG = lambda sc, r=0.33, wb=1.42, tank=(0.5, 0.18, 0.24): dict(xf=wb / 2, r=r, zb=-0.3 if sc else 0.0, tank=tank)
MOTO_GEOM = {
    "moto_central_european": _MG(True), "moto_eastern_european": _MG(True, tank=(0.48, 0.17, 0.22)),
    "moto_french": _MG(True, tank=(0.5, 0.17, 0.22)), "moto_low_countries": _MG(True, tank=(0.46, 0.17, 0.24)),
    "moto_mediterranean": _MG(False, 0.34, tank=(0.48, 0.17, 0.22)),
    "moto_anglo_american": _MG(False, 0.34, 1.5, (0.52, 0.19, 0.26)), "moto_south_american": _MG(False, 0.34, 1.5, (0.52, 0.19, 0.26)),
    "moto_north_african": _MG(False, tank=(0.46, 0.17, 0.22)), "moto_east_asian": _MG(True, 0.34, 1.5, (0.52, 0.19, 0.26)),
    "moto_nordic": _MG(False, 0.34, tank=(0.48, 0.18, 0.22)),
}

# rubber on the pack guns' wheels, measured from the meshes: (x, y, r, |z| inner, |z| outer, rubber from r * this)
_TYRES = {
    "atgun_central_european": [(-0.05, 0.37, 0.36, 0.6, 0.75, 0.72)],
    "atgun_eastern_european": [(0.42, 0.42, 0.42, 0.55, 0.72, 0.75)],
    "atgun_low_countries": [(-0.15, 0.55, 0.42, 0.86, 1.0, 0.7)], "atgun_north_african": [(-0.15, 0.55, 0.42, 0.86, 1.0, 0.7)],
    "atgun_mediterranean": [(0.68, 0.32, 0.32, 0.48, 0.63, 0.75)],
    "atgun_anglo_american": [(0.45, 0.42, 0.4, 0.6, 0.76, 0.75)], "atgun_south_american": [(0.45, 0.42, 0.4, 0.6, 0.76, 0.75)],
    "aagun_mediterranean": [(-0.72, 0.4, 0.34, 0.53, 0.66, 0.75)],
    "fgun_eastern_european": [(0.05, 0.45, 0.45, 0.72, 0.92, 0.7)],
}
for _n, _t in _TYRES.items():
    SPECS[_n]["tyres"] = _t
for _n in ("atgun_low_countries", "atgun_north_african"):     # the 17-pounder's deep-dished wheels
    SPECS[_n]["wheel_z"] = (0.62, 1.05)

# Japanese artillery, MGs and mortars stayed in the khaki "artillery brown" after the vehicles went three-tone (1942)
for _n, _s in SPECS.items():
    if _s.get("culture") == "east_asian" and _n.split("_")[0] in ("atgun", "aagun", "fgun", "mg", "mortar"):
        _s["paint"] = dict(base="#8a7852")


if __name__ == "__main__":
    names = sys.argv[1:] or list(SPECS)
    for n in names:
        build(n, SPECS[n])

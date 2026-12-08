"""A Blockbench-style modelling kit for the combat vehicles: boxes (optionally rotated), extruded polygons, lofted
octagonal bodies and wheels, each face given its own region of one texture atlas and painted pixel by pixel
(32 px a metre), the way Minecraft vehicle packs are made. Writes the model in the train-model quad format
(tools/trains.py) with one material, "veh_<model>", plus any extra tiling materials (tracks).

Faces are painted by "painters": lists of ops (functions img, face -> None) run in order on the face's region.
A face knows its size in metres and pixels, which way it faces (kind: top/bottom/front/back/side), its part name,
and how to turn model coordinates into its pixels (face.px(x, y, z)), so painters can place details where they
are on the vehicle.
"""
import math
import os
import random

import numpy as np
from PIL import Image

from trains import OUT as MODEL_OUT
from combat import CM

PX = 32                                   # pixels a metre
TEX = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "textures", "train")
Y = np.array([0.0, 1.0, 0.0])


def _n(v):
    v = np.asarray(v, float)
    l = np.linalg.norm(v)
    return v / l if l > 1e-12 else v


class Face:
    """one painted region: a set of quads that share it"""

    def __init__(self, part, painter, kind, normal, w_m, h_m, origin=None, right=None, up=None):
        self.part, self.painter, self.kind, self.normal = part, painter, kind, normal
        self.w_m, self.h_m = max(w_m, 1 / PX), max(h_m, 1 / PX)
        self.w, self.h = max(1, int(math.ceil(self.w_m * PX))), max(1, int(math.ceil(self.h_m * PX)))
        self.quads = []                    # (points, local uv in metres (u right, v down), group)
        self.origin, self.right, self.up = origin, right, up
        self.rect = None
        self.atlas = ""                    # "" = the opaque atlas, "glass" = the see-through one
        self.plane_d = 0.0
        self.loft = None                   # (rings, j, lens, H) for loft strips

    def world(self, u, v):
        """pixel-centre metres (u right, v down; arrays) -> model points (N x 3), or None"""
        u = np.asarray(u, float)
        v = np.asarray(v, float)
        if self.origin is not None:
            return (self.origin[None, :] + self.right[None, :] * u[:, None] - self.up[None, :] * v[:, None]
                    + self.normal[None, :] * self.plane_d)
        if self.loft is not None:
            rings, cents, j, lens, H = self.loft
            j1 = (j + 1) % len(rings[0])
            seg = [np.linalg.norm(cents[i + 1] - cents[i]) for i in range(len(rings) - 1)]
            acc = np.concatenate([[0], np.cumsum(seg)])
            i = np.clip(np.searchsorted(acc, u, side="right") - 1, 0, len(seg) - 1)
            t = np.clip((u - acc[i]) / np.maximum(1e-9, np.array(seg)[i]), 0, 1)
            R = np.array([[np.asarray(r[j], float) for r in rings], [np.asarray(r[j1], float) for r in rings]])
            A, B = R[0][i], R[1][i]
            C, D = R[0][i + 1], R[1][i + 1]
            o = (np.array(lens)[i] * (1 - t) + np.array(lens)[i + 1] * t) / H
            w = np.clip((v / H - (0.5 - o / 2)) / np.maximum(1e-9, o), 0, 1)
            P = A * (1 - t)[:, None] + C * t[:, None]
            Q = B * (1 - t)[:, None] + D * t[:, None]
            return P * (1 - w)[:, None] + Q * w[:, None]
        return None

    def px(self, p):
        """model point -> (column, row) in this face's region (planar faces)"""
        d = np.asarray(p, float) - self.origin
        return float(d @ self.right) * PX, float(-(d @ self.up)) * PX


class Kit:
    def __init__(self, name, length):
        self.name, self.length = name, length
        self.faces = []
        self.extra = []                    # (material, points, uv, group) for tiling materials
        self.grp = None
        self.atlas = ""

    def glass(self):
        """faces made inside `with kit.glass():` go on the see-through atlas (canopies, windows)"""
        kit = self

        class _G:
            def __enter__(self):
                kit.atlas = "glass"

            def __exit__(self, *a):
                kit.atlas = ""
        return _G()

    # ------------------------------------------------------------ groups

    def group(self, kind, px, py, value, pz=0.0):
        kit = self

        class _G:
            def __enter__(self):
                kit.grp = [kind, px, py, value, pz]

            def __exit__(self, *a):
                kit.grp = None
        return _G()

    # ------------------------------------------------------------ planar faces

    def face(self, pts, outward, painter, part="", kind=None):
        """a flat polygon (3 or more points, convex) painted as one region"""
        pts = [np.asarray(p, float) for p in pts]
        o = _n(outward)
        if abs(o[1]) > 0.97:                       # horizontal: image right = +x, down = +z (top) / -z (bottom)
            right = np.array([1.0, 0, 0])
            up = np.array([0, 0, -1.0]) if o[1] > 0 else np.array([0, 0, 1.0])
        else:
            right = _n(np.cross(-o, Y))
            up = _n(np.cross(o, right))
        us = [p @ right for p in pts]
        vs = [p @ up for p in pts]
        u0, v1 = min(us), max(vs)
        origin = right * u0 + up * v1
        # the plane offset along the normal doesn't matter for px(); keep origin in the plane's span
        if kind is None:
            kind = "top" if o[1] > 0.7 else "bottom" if o[1] < -0.7 else "front" if o[0] > 0.7 else "back" if o[0] < -0.7 else "side"
        f = Face(part, painter, kind, o, max(us) - u0, v1 - min(vs), origin, right, up)
        f.plane_d = float(pts[0] @ o)
        f.atlas = self.atlas
        uvs = [((p @ right) - u0, v1 - (p @ up)) for p in pts]
        if len(pts) == 4:
            self._add(f, pts, uvs, o)
        else:
            c = sum(pts) / len(pts)
            cu = ((c @ right) - u0, v1 - (c @ up))
            for i in range(len(pts)):
                j = (i + 1) % len(pts)
                self._add(f, [c, pts[i], pts[j], pts[j]], [cu, uvs[i], uvs[j], uvs[j]], o)
        self.faces.append(f)
        return f

    def _add(self, f, pts, uvs, outward):
        a, b, c = pts[0], pts[1], pts[2]
        n = np.cross(b - a, c - a)
        if np.linalg.norm(n) < 1e-12:
            n = np.cross(c - a, pts[3] - a)
        if n @ outward > 0:                        # the game's convention: wound with the normal inwards
            pts, uvs = pts[::-1], uvs[::-1]
        f.quads.append(([tuple(map(float, p)) for p in pts], uvs, self.grp))

    # ------------------------------------------------------------ solids

    def box(self, x0, y0, z0, x1, y1, z1, paint, part="", rot=None, skip=()):
        """an axis-aligned box, optionally rotated: rot = (axis "x"/"y"/"z", degrees, pivot (x, y, z));
        paint: a painter for every face, or a dict kind -> painter ("*" for the rest)"""
        x0, x1 = sorted((x0, x1))
        y0, y1 = sorted((y0, y1))
        z0, z1 = sorted((z0, z1))
        P = {
            "x+": ([(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)], (1, 0, 0)),
            "x-": ([(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)], (-1, 0, 0)),
            "y+": ([(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], (0, 1, 0)),
            "y-": ([(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)], (0, -1, 0)),
            "z+": ([(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)], (0, 0, 1)),
            "z-": ([(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)], (0, 0, -1)),
        }
        out = {}
        for k, (pts, o) in P.items():
            if k in skip:
                continue
            pts = [np.array(p, float) for p in pts]
            o = np.array(o, float)
            for r_ in ([rot] if rot and isinstance(rot[0], str) else (rot or [])):
                pts = [rotate(p, *r_) for p in pts]
                o = rotate(o, r_[0], r_[1], (0, 0, 0))
            out[k] = self.face(pts, o, pick(paint, k, o), part)
        return out

    def prism_y(self, poly, y0, y1, paint, part="", top=None, rot=None, caps=(True, True)):
        """a vertical extrusion of a convex polygon (x, z); top: the polygon at y1 if it differs (a frustum)"""
        top = top or poly
        n = len(poly)
        cx = sum(p[0] for p in poly) / n
        cz = sum(p[1] for p in poly) / n
        B = [np.array([x, y0, z]) for x, z in poly]
        T = [np.array([x, y1, z]) for x, z in top]
        if rot:
            B = [rotate(p, *rot) for p in B]
            T = [rotate(p, *rot) for p in T]
        for i in range(n):
            j = (i + 1) % n
            mid = (B[i] + B[j] + T[i] + T[j]) / 4
            c = np.array([cx, (y0 + y1) / 2, cz])
            if rot:
                c = rotate(c, *rot)
            o = mid - c
            o = o - (o @ _n(np.cross(B[j] - B[i], T[i] - B[i]))) * 0 if False else o
            nrm = _n(np.cross(B[j] - B[i], T[i] - B[i]))
            if nrm @ o < 0:
                nrm = -nrm
            self.face([T[i], T[j], B[j], B[i]], nrm, pick(paint, "side", nrm), part)
        upv = rotate(np.array([0, 1.0, 0]), rot[0], rot[1], (0, 0, 0)) if rot else np.array([0, 1.0, 0])
        if caps[1]:
            self.face(T, upv, pick(paint, "top", upv), part)
        if caps[0]:
            self.face(B[::-1], -upv, pick(paint, "bottom", -upv), part)

    def prism_z(self, poly, z0, z1, paint, part="", sides=True):
        """a sideways extrusion of a convex polygon (x, y) across z: hull profiles, plates, wheels"""
        n = len(poly)
        A = [np.array([x, y, z0]) for x, y in poly]
        B = [np.array([x, y, z1]) for x, y in poly]
        c = np.array([sum(p[0] for p in poly) / n, sum(p[1] for p in poly) / n, (z0 + z1) / 2])
        self.face(B, (0, 0, 1), pick(paint, "side", (0, 0, 1)), part)
        self.face(A, (0, 0, -1), pick(paint, "side", (0, 0, -1)), part)
        if sides:
            for i in range(n):
                j = (i + 1) % n
                nrm = _n(np.cross(B[i] - A[i], A[j] - A[i]))
                if nrm @ ((A[i] + A[j]) / 2 - c) < 0:
                    nrm = -nrm
                self.face([A[i], A[j], B[j], B[i]], nrm, pick(paint, kind_of(nrm), nrm), part)

    def wheel(self, x, y, z, r, width, paint_face, paint_tread, sides=14, part="wheel", star=None):
        """a wheel across z: two painted discs and a tread; star = (teeth, depth) for a sprocket"""
        if star:
            teeth, depth = star
            poly = []
            for k in range(teeth * 2):
                a = math.pi * k / teeth
                rr = r if k % 2 == 0 else r - depth
                poly.append((x + rr * math.cos(a), y + rr * math.sin(a)))
        else:
            poly = [(x + r * math.cos(2 * math.pi * k / sides), y + r * math.sin(2 * math.pi * k / sides)) for k in range(sides)]
        z0, z1 = z - width / 2, z + width / 2
        for zz, o in ((z1, 1), (z0, -1)):
            pts = [np.array([px_, py_, zz]) for px_, py_ in poly]
            f = Face(part, paint_face, "disc", np.array([0, 0, o]), 2 * r, 2 * r)
            f.atlas = self.atlas
            f.centre = (x, y)
            uvs = [((p[0] - x) * o + r, r - (p[1] - y)) for p in pts]
            cen = np.array([x, y, zz])
            for i in range(len(pts)):
                j = (i + 1) % len(pts)
                self._add(f, [cen, pts[i], pts[j], pts[j]], [(r, r), uvs[i], uvs[j], uvs[j]], np.array([0, 0, o]))
            self.faces.append(f)
        circ = sum(math.dist(poly[i], poly[(i + 1) % len(poly)]) for i in range(len(poly)))
        f = Face(part, paint_tread, "tread", np.array([0, 1.0, 0]), circ, width)
        f.atlas = self.atlas
        s = 0.0
        for i in range(len(poly)):
            j = (i + 1) % len(poly)
            a0 = np.array([poly[i][0], poly[i][1], z0]); a1 = np.array([poly[i][0], poly[i][1], z1])
            b0 = np.array([poly[j][0], poly[j][1], z0]); b1 = np.array([poly[j][0], poly[j][1], z1])
            l = math.dist(poly[i], poly[j])
            mid = (a0 + b1) / 2
            self._add(f, [a1, b1, b0, a0], [(s, 0), (s + l, 0), (s + l, width), (s, width)], mid - np.array([x, y, z]))
            s += l
        self.faces.append(f)

    def loft(self, rings, paint, part="", caps=(True, True)):
        """a body through rings of points (same count, convex sections, along x): each strip of quads round the
        body is one painted region running its whole length (u = distance along, v = across the strip)"""
        m = len(rings[0])
        cents = [sum(np.asarray(p, float) for p in r) / m for r in rings]
        for j in range(m):
            j1 = (j + 1) % m
            lens = [np.linalg.norm(np.asarray(r[j1]) - np.asarray(r[j])) for r in rings]
            L = sum(np.linalg.norm(cents[i + 1] - cents[i]) for i in range(len(rings) - 1))
            ang = math.atan2(np.asarray(rings[len(rings) // 2][j])[1] - cents[len(rings) // 2][1],
                             np.asarray(rings[len(rings) // 2][j])[2] - cents[len(rings) // 2][2])
            mid_o = _n((np.asarray(rings[len(rings) // 2][j]) + np.asarray(rings[len(rings) // 2][j1])) / 2 - cents[len(rings) // 2])
            f = Face(part, None, "strip", mid_o, L, max(lens))
            f.painter = pick(paint, "strip", mid_o)
            f.strip, f.angle = j, ang
            f.x0 = float(cents[0][0])
            f.atlas = self.atlas
            f.loft = (rings, cents, j, lens, max(lens))
            s = 0.0
            for i in range(len(rings) - 1):
                a, b = np.asarray(rings[i][j], float), np.asarray(rings[i][j1], float)
                c, d = np.asarray(rings[i + 1][j1], float), np.asarray(rings[i + 1][j], float)
                ds = np.linalg.norm(cents[i + 1] - cents[i])
                H = max(lens)
                oa = (lens[i] / H)
                ob = (lens[i + 1] / H)
                uv = [(s, H * (0.5 - oa / 2)), (s, H * (0.5 + oa / 2)), (s + ds, H * (0.5 + ob / 2)), (s + ds, H * (0.5 - ob / 2))]
                out = (a + b + c + d) / 4 - (cents[i] + cents[i + 1]) / 2
                self._add(f, [a, b, c, d], uv, out)
                s += ds
            self.faces.append(f)
        for k, idx in ((0, 0), (1, len(rings) - 1)):
            if caps[k]:
                d = _n(cents[-1] - cents[0]) * (1 if k else -1)
                self.face([np.asarray(p, float) for p in rings[idx]], d, pick(paint, "front" if d[0] > 0 else "back", d), part)

    def tiled(self, mat, pts, uvs, outward):
        """a quad in a separate tiling material (tracks), wound like the rest"""
        pts = [np.asarray(p, float) for p in pts]
        a, b, c = pts[0], pts[1], pts[2]
        n = np.cross(b - a, c - a)
        if n @ np.asarray(outward, float) > 0:
            pts, uvs = pts[::-1], uvs[::-1]
        self.extra.append((mat, [tuple(map(float, p)) for p in pts], list(uvs), self.grp))

    # ------------------------------------------------------------ build

    def build(self, meta, atlas_w=1024):
        m = CM(self.name, self.length)
        for atlas in ("", "glass"):
            faces = [f for f in self.faces if f.atlas == atlas]
            if not faces:
                continue
            mat = ("veh_" if atlas == "" else "vehg_") + self.name
            H = self._pack(faces, atlas_w, mat, alpha=1.0 if atlas == "" else None)
            for f in faces:
                c0, r0 = f.rect
                for pts, uvs, grp in f.quads:
                    m.cur = grp
                    uv = []
                    for u, v in uvs:
                        pu = min(max(u * PX, 0.02), f.w - 0.02)
                        pv = min(max(v * PX, 0.02), f.h - 0.02)
                        uv.append(((c0 + pu) / atlas_w, (r0 + pv) / H))
                    m.quad(mat, pts, uv)
        for mt, pts, uv, grp in self.extra:
            m.cur = grp
            m.quad(mt, pts, uv)
        m.cur = None
        m.save(meta)
        return m

    def _pack(self, faces, atlas_w, mat, alpha):
        faces = sorted(faces, key=lambda f: -f.h)
        x = y = row_h = 0
        for f in faces:                              # shelf packing with a 1 px border
            if x + f.w + 2 > atlas_w:
                x, y, row_h = 0, y + row_h, 0
            f.rect = (x + 1, y + 1)
            x += f.w + 2
            row_h = max(row_h, f.h + 2)
        H = 1
        while H < y + row_h:
            H *= 2
        img = np.zeros((H, atlas_w, 4), np.float32)
        for f in faces:
            reg = np.zeros((f.h, f.w, 4), np.float32)
            reg[..., :3] = 0.5
            reg[..., 3] = 1.0 if alpha is not None else 0.32
            rgb = np.ascontiguousarray(reg[..., :3])      # ops reshape it: keep it contiguous
            f.alpha = reg[..., 3]
            for op in (f.painter or []):
                op(rgb, f)
            reg[..., :3] = rgb
            c0, r0 = f.rect
            img[r0:r0 + f.h, c0:c0 + f.w] = reg
            img[r0 - 1, c0:c0 + f.w] = img[r0, c0:c0 + f.w]
            img[r0 + f.h, c0:c0 + f.w] = img[r0 + f.h - 1, c0:c0 + f.w]
            img[r0 - 1:r0 + f.h + 1, c0 - 1] = img[r0 - 1:r0 + f.h + 1, c0]
            img[r0 - 1:r0 + f.h + 1, c0 + f.w] = img[r0 - 1:r0 + f.h + 1, c0 + f.w - 1]
        Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8), "RGBA").save(os.path.join(TEX, mat + ".png"))
        return H


def rotate(p, axis, deg, pivot):
    p = np.asarray(p, float) - np.asarray(pivot, float)
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    x, y, z = p
    if axis == "x":
        q = (x, y * c - z * s, y * s + z * c)
    elif axis == "y":
        q = (x * c + z * s, y, -x * s + z * c)
    else:
        q = (x * c - y * s, x * s + y * c, z)
    return np.array(q) + np.asarray(pivot, float)


def kind_of(o):
    o = np.asarray(o, float)
    return "top" if o[1] > 0.7 else "bottom" if o[1] < -0.7 else "front" if o[0] > 0.7 else "back" if o[0] < -0.7 else "side"


def pick(paint, key, o):
    if isinstance(paint, dict):
        k = kind_of(o)
        for cand in (key, k, "*"):
            if cand in paint:
                return paint[cand]
        return []
    return paint


# ---------------------------------------------------------------- painting ops (img: h x w x 3 floats)

def hexc(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)], np.float32)


def fill(col, noise=0.035, seed=0, blotch=0.0):
    c = hexc(col) if isinstance(col, str) else np.asarray(col, np.float32)

    def op(img, f):
        r = np.random.default_rng(seed + f.w * 7 + f.h * 13)
        n = 1 + (r.random(img.shape[:2]) - 0.5) * 2 * noise
        if blotch:                                     # low-frequency variation: worn, uneven paint
            h, w = img.shape[:2]
            small = r.random((max(1, h // 6 + 1), max(1, w // 6 + 1)))
            big = np.array(Image.fromarray((small * 255).astype(np.uint8)).resize((w, h), Image.BILINEAR)) / 255
            n = n * (1 + (big - 0.5) * blotch)
        img[:] = c[None, None, :] * n[..., None]
    return op


def vshade(top=1.08, bottom=0.86):
    """light from above: lighter at the top of a face, darker below"""
    def op(img, f):
        h = img.shape[0]
        g = np.linspace(top, bottom, h)[:, None, None] if h > 1 else np.array([[[1.0]]])
        img *= g
    return op


def wshade(y_low, y_high, top=1.1, bottom=0.85):
    """light by height on the vehicle (world y), continuous across stacked faces"""
    def op(img, f):
        h = img.shape[0]
        if f.origin is None:
            return
        rows = np.arange(h) / PX
        y = f.origin[1] - rows * f.up[1]
        t = np.clip((y - y_low) / max(1e-6, y_high - y_low), 0, 1)
        img *= (bottom + (top - bottom) * t)[:, None, None]
    return op


def bevel(light=1.18, dark=0.72, w=1):
    """a pixel-art edge: highlight along the top and left, shadow along the bottom and right"""
    def op(img, f):
        h, wd = img.shape[:2]
        if h <= 2 * w or wd <= 2 * w:
            return
        img[:w, :] *= light
        img[:, :w] *= (light + 1) / 2
        img[-w:, :] *= dark
        img[:, -w:] *= (dark + 1) / 2
    return op


def grime(col="#5a4a32", height=0.6, strength=0.55, seed=3):
    """mud and dust up from the bottom edge (height in metres from the face's bottom, world-down for sides)"""
    c = hexc(col)

    def op(img, f):
        h, w = img.shape[:2]
        r = np.random.default_rng(seed + w)
        rows = np.arange(h)[:, None]
        hp = height * PX
        t = np.clip((rows - (h - hp)) / max(1, hp), 0, 1) ** 1.5
        t = t * (0.6 + 0.8 * r.random((h, w)))
        t = np.clip(t * strength, 0, 1)[..., None]
        img[:] = img * (1 - t) + c * t
    return op


def rect(x0, y0, x1, y1, col, outline=None, mul=None):
    """a rectangle in metres from the face's top-left (negative = from the right/bottom)"""
    def op(img, f):
        h, w = img.shape[:2]

        def P(v, n):
            p = v * PX if v >= 0 else n + v * PX
            return int(round(min(max(p, 0), n)))
        a, b, c, d = P(x0, w), P(y0, h), P(x1, w), P(y1, h)
        if c <= a or d <= b:
            return
        if mul is not None:
            img[b:d, a:c] *= mul
        elif col is not None:
            img[b:d, a:c] = hexc(col)
        if outline:
            oc = hexc(outline)
            img[b, a:c] = oc
            img[d - 1, a:c] = oc
            img[b:d, a] = oc
            img[b:d, c - 1] = oc
    return op


def at(p, fn):
    """an op placed at a model point on a planar face: fn(img, f, col, row)"""
    def op(img, f):
        if f.origin is None:
            return
        cx, cy = f.px(p)
        fn(img, f, cx, cy)
    return op


def seam_h(y_m, col_mul=0.75, from_bottom=False):
    def op(img, f):
        h = img.shape[0]
        r = int(round(h - y_m * PX if from_bottom else y_m * PX))
        if 0 <= r < h:
            img[r] *= col_mul
            if r + 1 < h:
                img[r + 1] *= 1.08
    return op


def seam_v(x_m, col_mul=0.75):
    def op(img, f):
        w = img.shape[1]
        c = int(round(x_m * PX if x_m >= 0 else w + x_m * PX))
        if 0 <= c < w:
            img[:, c] *= col_mul
            if c + 1 < w:
                img[:, c + 1] *= 1.08
    return op


def rivets(y_m, every_m=0.16, from_bottom=False, margin=0.06):
    """a row of bolt heads: a light pixel over a dark one"""
    def op(img, f):
        h, w = img.shape[:2]
        r = int(round(h - y_m * PX if from_bottom else y_m * PX))
        if not 1 <= r < h - 1:
            return
        x = margin * PX
        while x < w - margin * PX:
            c = int(x)
            img[r, c] *= 1.3
            img[r + 1, c] *= 0.6
            x += every_m * PX
    return op


def weld(points_m, mul=1.15):
    """a weld bead along a polyline of (x, y) metres on the face: a light, broken line"""
    def op(img, f):
        h, w = img.shape[:2]
        for (xa, ya), (xb, yb) in zip(points_m, points_m[1:]):
            n = int(max(abs(xb - xa), abs(yb - ya)) * PX) + 1
            for k in range(n):
                t = k / max(1, n - 1)
                c = int((xa + (xb - xa) * t) * PX)
                r = int((ya + (yb - ya) * t) * PX)
                if 0 <= r < h and 0 <= c < w:
                    img[r, c] *= mul if k % 3 else 0.85
    return op


def louvres(x0, y0, x1, y1, every=3):
    """an engine grille: dark slots with lit lips"""
    def op(img, f):
        h, w = img.shape[:2]
        a, b, c, d = int(x0 * PX), int(y0 * PX), int(x1 * PX), int(y1 * PX)
        for r in range(b, min(d, h)):
            if (r - b) % every == 0:
                img[r, a:c] *= 1.2
            elif (r - b) % every == 1:
                img[r, a:c] *= 0.35
            else:
                img[r, a:c] *= 0.6
    return op


def disc(rim_col, rim_w, body_col, hub_col, hub_r, spokes=0, bolts=0, holes=0):
    """a wheel face: tyre ring, dished body (shaded), spokes or lightening holes, hub with bolts"""
    rc, bc, hc = hexc(rim_col), hexc(body_col), hexc(hub_col)

    def op(img, f):
        h, w = img.shape[:2]
        yy, xx = np.mgrid[0:h, 0:w]
        cx, cy = (w - 1) / 2, (h - 1) / 2
        R = min(w, h) / 2
        d = np.hypot(xx - cx, yy - cy) / R
        a = np.arctan2(yy - cy, xx - cx)
        out = np.zeros((h, w, 3), np.float32)
        out[:] = bc
        dish = 1.0 + 0.25 * np.cos(a + 0.8) * np.clip((d - hub_r) / (1 - rim_w - hub_r), 0, 1)
        out *= dish[..., None]
        if spokes:
            sp = (np.abs(np.sin(a * spokes / 2)) < 0.25) & (d > hub_r) & (d < 1 - rim_w)
            out[sp] *= 1.25
        if holes:
            ho = (np.cos(a * holes) > 0.72) & (d > 0.45) & (d < 0.68)
            out[ho] = bc * 0.25
        tyre = d > 1 - rim_w
        out[tyre] = rc * (0.9 + 0.2 * np.cos(a[tyre] + 0.8))[:, None]
        hub = d < hub_r
        out[hub] = hc * (1.0 + 0.3 * np.cos(a[hub] + 0.8))[:, None]
        if bolts:
            bo = (np.abs(d - hub_r * 0.6) < 0.06) & (np.cos(a * bolts) > 0.8)
            out[bo] = hc * 0.45
        ring = np.abs(d - (1 - rim_w)) < 0.04
        out[ring] *= 0.6
        img[:] = out
    return op


def tread(col, every=0.12, dark=0.6):
    c = hexc(col)

    def op(img, f):
        h, w = img.shape[:2]
        img[:] = c
        for x in range(w):
            if int(x / (every * PX)) % 2:
                img[:, x] *= dark
    return op


def glass(frame_col, frames_x=(), frames_y=(), tint="#5d7486"):
    """canopy glazing: sky reflection gradient, a highlight streak, frames at given metres"""
    t = hexc(tint)
    fc = hexc(frame_col)

    def op(img, f):
        h, w = img.shape[:2]
        g = np.linspace(1.35, 0.75, h)[:, None, None]
        img[:] = t * g
        for x in range(w):
            r0 = int((x * 0.6) % (h + w)) - w // 3
            if 0 <= r0 < h:
                img[r0:r0 + 2, x] *= 1.5
        for fx in frames_x:
            c = int(fx * PX if fx >= 0 else w + fx * PX)
            img[:, max(0, c - 1):c + 1] = fc
        for fy in frames_y:
            r = int(fy * PX if fy >= 0 else h + fy * PX)
            img[max(0, r - 1):r + 1, :] = fc
        img[0, :] = fc
        img[-1, :] = fc
    return op


def custom(fn):
    return fn


# ---------------------------------------------------------------- decals: projected onto whatever surface is there

def pixel_normals(f, u, v):
    """outward surface normal at each pixel (finite differences of the face mapping)"""
    if f.loft is None:
        return np.repeat(f.normal[None, :], len(u), 0)
    e = 0.5 / PX
    P = f.world(u, v)
    du = f.world(u + e, v) - f.world(u - e, v)
    dv = f.world(u, v + e) - f.world(u, v - e)
    n = np.cross(du, dv)
    n /= np.maximum(1e-9, np.linalg.norm(n, axis=1))[:, None]
    cents = np.array(f.loft[1], float)
    ax = cents[-1] - cents[0]
    ax /= max(1e-9, np.linalg.norm(ax))
    tc = cents @ ax
    order = np.argsort(tc)
    tp = P @ ax
    c = np.stack([np.interp(tp, tc[order], cents[order, k]) for k in range(3)], 1)
    out = P - c
    out -= np.outer(out @ ax, ax)
    flip = np.einsum("ij,ij->i", n, out) < 0
    n[flip] *= -1
    return n


def decal(axis, sign, draw, min_facing=0.25):
    """paint where the surface looks along +/- axis ("x", "y", "z"): draw(a, b) gets the plane coordinates of
    each pixel (z: (x, y), y: (x, z), x: (z, y)) and returns (rgb N x 3, mask N) or None"""
    ai = "xyz".index(axis)

    def op(img, f):
        if f.normal is None or (f.loft is None and f.normal[ai] * sign < min_facing):
            return
        h, w = img.shape[:2]
        vv, uu = np.mgrid[0:h, 0:w]
        u, v = (uu.ravel() + 0.5) / PX, (vv.ravel() + 0.5) / PX
        P = f.world(u, v)
        if P is None:
            return
        a, b = {"z": (P[:, 0], P[:, 1]), "y": (P[:, 0], P[:, 2]), "x": (P[:, 2], P[:, 1])}[axis]
        res = draw(a, b)
        if res is None:
            return
        rgb, mask = res
        if f.loft is not None and mask.any():
            mask = mask & (pixel_normals(f, u, v)[:, ai] * sign >= min_facing)
        flat = img.reshape(-1, 3)
        flat[mask] = rgb[mask]
    return op


def glassy(alpha=0.32):
    """see-through glass: set the region's opacity (frames drawn after are opaque)"""
    def op(img, f):
        if getattr(f, "alpha", None) is not None:
            f.alpha[:] = alpha
    return op


def frames(every_u=None, at_u=(), at_v=(), col="#3d4038", width=1):
    """opaque canopy frames along a strip or face (metres)"""
    c = hexc(col)

    def op(img, f):
        h, w = img.shape[:2]
        cols = [int(x * PX) for x in at_u]
        if every_u:
            cols += list(range(0, w, max(1, int(every_u * PX))))
        rows = [int(y * PX if y >= 0 else h + y * PX) for y in at_v]
        for cc in cols:
            img[:, max(0, cc):cc + width] = c
            if getattr(f, "alpha", None) is not None:
                f.alpha[:, max(0, cc):cc + width] = 1
        for rr in rows:
            img[max(0, rr):rr + width] = c
            if getattr(f, "alpha", None) is not None:
                f.alpha[max(0, rr):rr + width] = 1
    return op


def inside_poly(a, b, poly):
    """even-odd point-in-polygon test, vectorised over the points (a, b)"""
    inside = np.zeros(len(a), bool)
    n = len(poly)
    for i in range(n):
        x1, y1 = poly[i]
        x2, y2 = poly[(i + 1) % n]
        cross = ((y1 > b) != (y2 > b))
        xint = x1 + (b - y1) * (x2 - x1) / ((y2 - y1) if y2 != y1 else 1e-12)
        inside ^= cross & (a < xint)
    return inside


def star_shape(a, b, cx, cy, r, rot=0.0):
    """inside a five-pointed star of outer radius r, point up (vectorised)"""
    pts = []
    for k in range(10):
        rr = r if k % 2 == 0 else r * 0.382
        t = rot + math.pi * k / 5
        pts.append((cx + rr * math.sin(t), cy + rr * math.cos(t)))
    return inside_poly(a, b, pts)


def us_star(cx, cy, r, bars=False, blue="#26365e", white="#e8e6df"):
    """the US national star (and bars from late 1943), in plane coordinates"""
    B, W = hexc(blue), hexc(white)

    def draw(a, b):
        rgb = np.zeros((len(a), 3), np.float32)
        d = np.hypot(a - cx, b - cy)
        disc_ = d < r
        star = star_shape(a, b, cx, cy, r * 0.98)
        mask = disc_.copy()
        rgb[disc_] = B
        if bars:
            bar_o = (np.abs(b - cy) < r * 0.36) & (np.abs(a - cx) < r * 2.05)
            bar_i = (np.abs(b - cy) < r * 0.27) & (np.abs(a - cx) < r * 1.95)
            rgb[bar_o & ~disc_] = B
            rgb[bar_i & ~disc_] = W
            mask |= bar_o
        rgb[star] = W
        return rgb, mask
    return draw


def bare_star(cx, cy, r, white="#e8e6df"):
    W = hexc(white)

    def draw(a, b):
        m = star_shape(a, b, cx, cy, r)
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[m] = W
        return rgb, m
    return draw


def lettering(text, cx, cy, height, col="#e8e6df", font_size=96, flip=False):
    """stencilled letters centred at (cx, cy) in plane coordinates, `height` metres tall"""
    from PIL import ImageDraw, ImageFont
    try:
        font = ImageFont.truetype("C:/Windows/Fonts/arialbd.ttf", font_size)
    except OSError:
        font = ImageFont.load_default()
    box = font.getbbox(text)
    tw, th = box[2] - box[0], box[3] - box[1]
    im = Image.new("L", (tw + 8, th + 8), 0)
    ImageDraw.Draw(im).text((4 - box[0], 4 - box[1]), text, fill=255, font=font)
    arr = np.asarray(im) > 128
    scale = height / th
    W_m = arr.shape[1] * scale
    C = hexc(col)

    def draw(a, b):
        u = (a - (cx - W_m / 2)) / scale
        if flip:
            u = arr.shape[1] - 1 - u
        v = ((cy + height / 2 + 4 * scale) - b) / scale
        ok = (u >= 0) & (u < arr.shape[1]) & (v >= 0) & (v < arr.shape[0])
        m = np.zeros(len(a), bool)
        m[ok] = arr[v[ok].astype(int), u[ok].astype(int)]
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[m] = C
        return rgb, m
    return draw


def clean(col, seed=0, var=0.012):
    """clean flat paint, the packs' look: almost no noise, a faint large-scale variation"""
    return fill(col, var, seed, 0.06)


def panel_lines(every_u=0.9, every_v=None, mul=0.72, rivet=False):
    def op(img, f):
        h, w = img.shape[:2]
        st = max(3, int(every_u * PX))
        for x in range(st, w, st):
            img[:, x] *= mul
            if rivet:
                img[::3, min(w - 1, x + 2)] *= 0.9
        if every_v:
            sv = max(3, int(every_v * PX))
            for y in range(sv, h, sv):
                img[y] *= mul
    return op


def shade_by(axis, sign, fn, min_facing=0.0):
    """multiply the paint by fn(a, b) (plane coordinates as for decal) where the face looks along +/- axis"""
    ai = "xyz".index(axis)

    def op(img, f):
        if f.normal is None or f.normal[ai] * sign < min_facing:
            return
        h, w = img.shape[:2]
        vv, uu = np.mgrid[0:h, 0:w]
        P = f.world((uu.ravel() + 0.5) / PX, (vv.ravel() + 0.5) / PX)
        if P is None:
            return
        a, b = {"z": (P[:, 0], P[:, 1]), "y": (P[:, 0], P[:, 2]), "x": (P[:, 2], P[:, 1])}[axis]
        img *= fn(a, b).reshape(h, w, 1)
    return op


def area(col, test, axis="y", sign=1, min_facing=0.25):
    """a flat colour where test(a, b) holds (anti-glare panels, bands, stripes)"""
    C = hexc(col)

    def draw(a, b):
        m = test(a, b)
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[m] = C
        return rgb, m
    return decal(axis, sign, draw, min_facing)


def everywhere(col, test):
    """a colour wherever test(x, y, z) holds, whichever way the face looks (nose bands)"""
    C = hexc(col)

    def op(img, f):
        h, w = img.shape[:2]
        vv, uu = np.mgrid[0:h, 0:w]
        P = f.world((uu.ravel() + 0.5) / PX, (vv.ravel() + 0.5) / PX)
        if P is None:
            return
        m = test(P[:, 0], P[:, 1], P[:, 2])
        img.reshape(-1, 3)[m] = C
    return op

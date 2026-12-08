"""World-space paint for the hand-built vehicles (vox kit): camouflage that runs continuously across every face,
under-surface colours, national markings and stencils, drawn in the clean flat style of the popular Minecraft
WW2 packs (Warfare Wings, Call to Battle), with the historical colours and insignia of 1939-45.

Every op works from the model-space position (and surface normal) of each texture pixel, so a splinter pattern,
a theatre band or a roundel falls across seams exactly as paint sprayed on the real machine would."""
import math

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from vox import PX, hexc, pixel_normals, inside_poly, star_shape

# ---------------------------------------------------------------- colours (approximations of the paint standards)
C = dict(
    # USA
    od="#5a573d", od_air="#59573c", neutral_grey="#8c8e8a", nmf="#c4c7c6", insignia_blue="#26365e",
    # Germany: RLM and Heer
    rlm70="#3c4033", rlm71="#4f5a3a", rlm65="#9db3c0", rlm74="#4f5459", rlm75="#6f7276", rlm76="#b9c7cf",
    rlm79="#c19a62", rlm80="#4f5e37", rlm04="#d9a521", dunkelgelb="#bca672", olivgruen="#5a6447", rotbraun="#5e4234",
    # USSR
    amt4="#4d5a32", amt6="#2c2c28", amt7="#a3b7c4", sov_4bo="#5b6141", sov_red="#b52a22",
    # France
    fr_khaki="#6b6a45", fr_brown="#5f4231", fr_bluegrey="#5d6a6e", fr_green="#555a3d", fr_ochre="#a9814e",
    fr_lightgrey="#a8adab", fr_blue="#23397a", fr_red="#b3282d",
    # Netherlands, Belgium
    nl_brown="#6b5236", nl_green="#4e5b39", nl_khaki="#8a7b52", nl_orange="#e07a1f", be_khaki="#6a6240",
    # Italy
    it_sand="#c4a574", it_green="#5b6339", it_brown="#7a5a3a", it_grey="#a3a7a4", it_greygreen="#6a6d55",
    # Britain
    dark_earth="#6b553a", dark_green="#47513a", middle_stone="#b99a62", azure="#7d9fbf", sky="#b7c4a5",
    light_stone="#cdbb91", dark_olive="#48493a", ocean_grey="#6e7473", medium_sea_grey="#9da3a4",
    night="#1d1e20", raf_blue="#2a3a68", raf_red="#a82c2b", raf_yellow="#e3b532",
    # Japan
    ameiro="#b3ae8f", ija_green="#58613f", ija_brown="#6a4d37", ija_sand="#b09a6a", ijn_green="#2f3b2c",
    hinomaru="#b8221d", ija_yellow="#d9a22a",
    # Sweden
    se_green="#4c5636", se_brown="#5e4b33", se_ochre="#9e8650", se_lightblue="#9fb1b8", se_blue="#2a4c8c", se_yellow="#e6c33a",
    # South America
    ar_blue="#7fb2dc", br_green="#2c7a3c", br_yellow="#e3c22a", br_blue="#24408a",
    # common
    white="#e6e4dc", black="#1d1d1d", steel="#3a3a36", rubber="#262624", glass="#a9c3d0", interior="#5f6b4a",
    tyre="#232322", red="#b0261f", yellow="#e0b52a", aluminium="#b9bcbb",
)


def col(c):
    return hexc(C.get(c, c))


# ---------------------------------------------------------------- the world positions of a face's pixels

def _world(img, f):
    h, w = img.shape[:2]
    wc = getattr(f, "_wc", None)
    if wc is not None and wc[0] == (h, w):
        return wc[1], wc[2]
    P, N = _world_calc(img, f)
    f._wc = ((h, w), P, N)
    return P, N


def _world_calc(img, f):
    h, w = img.shape[:2]
    vv, uu = np.mgrid[0:h, 0:w]
    u, v = (uu.ravel() + 0.5) / PX, (vv.ravel() + 0.5) / PX
    P = f.world(u, v)
    if P is None:
        return None, None
    N = pixel_normals(f, u, v) if f.loft is not None else np.repeat(np.asarray(f.normal, float)[None, :], len(u), 0)
    return P, N


def world(fn):
    """op from fn(P, N) -> (rgb N x 3 or a single colour, mask) or None (P, N: positions and normals, N x 3)"""
    def op(img, f):
        P, N = _world(img, f)
        if P is None:
            return
        res = fn(P, N)
        if res is None:
            return
        rgb, mask = res
        flat = img.reshape(-1, 3)
        if np.ndim(rgb) == 1:
            flat[mask] = rgb
        else:
            flat[mask] = rgb[mask]
    return op


def world_mul(fn):
    """op multiplying the paint by fn(P, N) -> N factors"""
    def op(img, f):
        P, N = _world(img, f)
        if P is None:
            return
        img.reshape(-1, 3)[:] *= fn(P, N)[:, None]
    return op


# ---------------------------------------------------------------- camouflage

def _waves(P, seed, scale, n=5):
    """smooth 3D noise in [-1, 1] from a few random plane waves (continuous across faces)"""
    r = np.random.default_rng(seed)
    acc = np.zeros(len(P))
    for i in range(n):
        d = r.normal(size=3)
        d[1] *= 0.6
        d /= np.linalg.norm(d)
        k = (1.0 + i * 0.7) / scale
        acc += np.sin(P @ d * k * 2 * math.pi + r.random() * 6.3) / (1 + i * 0.5)
    return acc / sum(1 / (1 + i * 0.5) for i in range(n))


def camo(colours, scale=1.6, seed=1, cover=0.42, edge=0.0, only_upper=None):
    """hard-edged (edge=0) or soft-sprayed (edge>0) blotches of each colour over the base.
    only_upper: skip pixels whose normal y is below this (the under-surfaces of aircraft)"""
    cs = [col(c) for c in colours]

    def op(img, f):
        P, N = _world(img, f)
        if P is None:
            return
        flat = img.reshape(-1, 3)
        ok = np.ones(len(P), bool) if only_upper is None else N[:, 1] >= only_upper
        for i, c in enumerate(cs):
            n = _waves(P, seed * 31 + i * 7, scale)
            th = 1 - 2 * cover / (i + 1) ** 0.4
            if edge <= 0:
                m = (n > th) & ok
                flat[m] = c
            else:
                a = np.clip((n - th) / edge + 0.5, 0, 1) * ok
                flat[:] = flat * (1 - a[:, None]) + c * a[:, None]
    return op


def splinter(colours, size=0.9, seed=3, only_upper=None):
    """the Luftwaffe's angular splinter pattern: cells cut by straight lines in a few directions"""
    cs = [col(c) for c in colours]

    def op(img, f):
        P, N = _world(img, f)
        if P is None:
            return
        r = np.random.default_rng(seed)
        key = np.zeros(len(P), np.int64)
        for j in range(3):
            a = r.random() * math.pi
            d = np.array([math.cos(a), 0, math.sin(a)])
            key = key * 7919 + np.floor((P @ d + r.random() * size) / size).astype(np.int64)
        key = key + np.floor(P[:, 1] / (size * 3)).astype(np.int64) * 104729
        h = (key * 2654435761) % 1000003
        m = (h % 2 == 1)
        if only_upper is not None:
            m &= N[:, 1] >= only_upper
        flat = img.reshape(-1, 3)
        flat[m] = cs[0]
        if len(cs) > 1:
            m2 = (h % 5 == 0) & (N[:, 1] >= (only_upper if only_upper is not None else -2))
            flat[m2] = cs[1]
    return op


def mottle(colour, scale=0.35, cover=0.35, seed=5, ny=(-0.5, 0.6)):
    """soft mottling sprayed on the sides (Luftwaffe 74/75/02 on fuselage sides, Italian smoke rings)"""
    c = col(colour)

    def op(img, f):
        P, N = _world(img, f)
        if P is None:
            return
        side = (N[:, 1] > ny[0]) & (N[:, 1] < ny[1])
        n = _waves(P, seed, scale, 6)
        a = np.clip((n - (1 - 2 * cover)) * 3, 0, 1) * side
        flat = img.reshape(-1, 3)
        flat[:] = flat * (1 - a[:, None]) + c * a[:, None]
    return op


def under(colour, ny=-0.25, below=None):
    """the under-surface colour: where the surface faces down, or (below) under a height line y(x)"""
    c = col(colour)

    def fn(P, N):
        m = N[:, 1] < ny
        if below is not None:
            m |= (P[:, 1] < below(P[:, 0])) & (N[:, 1] < 0.5)
        return c, m
    return world(fn)


def band(colour, x0, x1, test=None):
    """a band all round between x0 and x1 (theatre bands, nose rings), optionally limited by test(P)"""
    c = col(colour)

    def fn(P, N):
        m = (P[:, 0] >= min(x0, x1)) & (P[:, 0] <= max(x0, x1))
        if test is not None:
            m &= test(P)
        return c, m
    return world(fn)


def region(colour, test):
    c = col(colour)
    return world(lambda P, N: (c, test(P, N)))


def lines_x(xs, mul=0.78, test=None):
    """dark plate/panel joints all round at the given x positions"""
    w = 0.7 / PX

    def fn(P, N):
        m = np.zeros(len(P), bool)
        for x in xs:
            m |= np.abs(P[:, 0] - x) < w
        if test is not None:
            m &= test(P)
        return np.where(m, mul, 1.0)
    return world_mul(fn)


def lines_z(zs, mul=0.78, test=None):
    w = 0.7 / PX

    def fn(P, N):
        m = np.zeros(len(P), bool)
        for z in zs:
            m |= np.abs(P[:, 2] - z) < w
        if test is not None:
            m &= test(P)
        return np.where(m, mul, 1.0)
    return world_mul(fn)


def rivet_rows(ys, every=0.15, mul=0.7, test=None):
    """rivet heads in rows at heights ys, every `every` metres along x (riveted hulls)"""
    def fn(P, N):
        m = np.zeros(len(P), bool)
        for y in ys:
            m |= (np.abs(P[:, 1] - y) < 0.6 / PX) & (np.abs(((P[:, 0] + P[:, 2] * 0.0) % every) - every / 2) < 0.6 / PX)
        if test is not None:
            m &= test(P)
        return np.where(m, mul, 1.0)
    return world_mul(fn)


def weathering(strength=0.06, seed=9):
    """faint sun-fade on top, darker low down and a little dust (keeps the clean pack look)"""
    def fn(P, N):
        n = _waves(P, seed, 0.5, 4)
        return 1.0 + n * strength * 0.5 + np.clip(N[:, 1], 0, 1) * strength
    return world_mul(fn)


def dust(colour="#7a6a4c", height=0.5, strength=0.45, seed=4):
    """dust and mud low on the running gear and lower hull"""
    c = col(colour)

    def op(img, f):
        P, N = _world(img, f)
        if P is None:
            return
        n = _waves(P, seed, 0.25, 4)
        a = np.clip((height - P[:, 1]) / height, 0, 1) * strength * (0.7 + 0.3 * n)
        flat = img.reshape(-1, 3)
        flat[:] = flat * (1 - a[:, None]) + c * a[:, None]
    return op


# ---------------------------------------------------------------- markings (decals: plane coordinates a, b)

def _plane(P, axis):
    return {"z": (P[:, 0], P[:, 1]), "y": (P[:, 0], P[:, 2]), "x": (P[:, 2], P[:, 1])}[axis]


def mark(axis, sign, draw, facing=0.3, test=None):
    """a marking projected along +/- axis onto surfaces facing that way (per pixel)"""
    ai = "xyz".index(axis)

    def fn(P, N):
        a, b = _plane(P, axis)
        res = draw(a, b)
        if res is None:
            return None
        rgb, m = res
        m = m & (N[:, ai] * sign >= facing)
        if test is not None:
            m &= test(P)
        return rgb, m
    return world(fn)


def both_sides(draw_fn, facing=0.3, axis="z", test=None):
    """the same marking on both sides; draw_fn(sign) -> draw (so text can be un-mirrored)"""
    return [mark(axis, 1, draw_fn(1), facing, test), mark(axis, -1, draw_fn(-1), facing, test)]


def rings(cx, cy, layers):
    """concentric discs: layers = [(radius, colour), ...] from the outside in"""
    cs = [(r, col(c)) for r, c in layers]

    def draw(a, b):
        d = np.hypot(a - cx, b - cy)
        rgb = np.zeros((len(a), 3), np.float32)
        m = d < cs[0][0]
        for r, c in cs:
            rgb[d < r] = c
        return rgb, m
    return draw


def balkenkreuz(cx, cy, s, rot=0.0, thin=False):
    """the German cross: black cross with white edges (1939-44); thin: the late-war outline style"""
    B, W = col("black"), col("white")

    def draw(a, b):
        x, y = a - cx, b - cy
        if rot:
            c, sn = math.cos(rot), math.sin(rot)
            x, y = c * x + sn * y, -sn * x + c * y
        arm = s * 0.5
        wb = s * 0.13
        we = s * 0.25
        black = ((np.abs(x) < wb) & (np.abs(y) < arm)) | ((np.abs(y) < wb) & (np.abs(x) < arm))
        white = ((np.abs(x) < we) & (np.abs(y) < arm + s * 0.06) & (np.abs(y) > arm - s * 0.36)) | \
                ((np.abs(y) < we) & (np.abs(x) < arm + s * 0.06) & (np.abs(x) > arm - s * 0.36))
        white |= ((np.abs(x) < wb + s * 0.06) & (np.abs(y) < arm + s * 0.06)) | ((np.abs(y) < wb + s * 0.06) & (np.abs(x) < arm + s * 0.06))
        rgb = np.zeros((len(a), 3), np.float32)
        m = white | black
        rgb[white] = W
        if not thin:
            rgb[black] = B
        else:
            m = white & ~black
        return rgb, m
    return draw


def red_star(cx, cy, r, outline="white", rot=0.0):
    """the Soviet star: red, edged in white (and a thin red line outside, 1943 on)"""
    R, O = col("sov_red"), col(outline)

    def draw(a, b):
        outer = star_shape(a, b, cx, cy, r, rot)
        inner = star_shape(a, b, cx, cy, r * 0.8, rot)
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[outer] = O
        rgb[inner] = R
        return rgb, outer
    return draw


def star(cx, cy, r, colour="white", rot=0.0):
    c = col(colour)

    def draw(a, b):
        m = star_shape(a, b, cx, cy, r, rot)
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[m] = c
        return rgb, m
    return draw


def us_insignia(cx, cy, r, bars=True):
    """the US star-and-bar (from 1943) or the plain star in a disc"""
    B, W = col("insignia_blue"), col("white")

    def draw(a, b):
        rgb = np.zeros((len(a), 3), np.float32)
        d = np.hypot(a - cx, b - cy)
        disc_ = d < r
        mask = disc_.copy()
        rgb[disc_] = B
        if bars:
            bo = (np.abs(b - cy) < r * 0.36) & (np.abs(a - cx) < r * 2.05)
            bi = (np.abs(b - cy) < r * 0.27) & (np.abs(a - cx) < r * 1.95)
            rgb[bo & ~disc_] = B
            rgb[bi & ~disc_] = W
            mask |= bo
        rgb[star_shape(a, b, cx, cy, r * 0.98)] = W
        return rgb, mask
    return draw


def hinomaru(cx, cy, r, border=True):
    return rings(cx, cy, ([(r * 1.15, "white")] if border else []) + [(r, "hinomaru")])


def roundel(nation, cx, cy, r):
    """the national roundel of each air force"""
    L = {
        "france": [(r, "fr_red"), (r * 0.66, "white"), (r * 0.33, "fr_blue")],
        "belgium": [(r, "fr_red"), (r * 0.66, "yellow"), (r * 0.33, "black")],
        "raf_c1": [(r, "raf_yellow"), (r * 0.9, "raf_blue"), (r * 0.6, "white"), (r * 0.4, "raf_red")],
        "raf_b": [(r, "raf_blue"), (r * 0.4, "raf_red")],
        "raf_c": [(r, "raf_blue"), (r * 0.62, "white"), (r * 0.4, "raf_red")],
        "argentina": [(r, "ar_blue"), (r * 0.66, "white"), (r * 0.33, "ar_blue")],
        "italy": [(r, "black"), (r * 0.92, "white")],
        "sweden": [(r, "se_blue")],
        "brazil": [(r, "br_green"), (r * 0.78, "br_yellow"), (r * 0.56, "br_blue")],
    }[nation]
    base = rings(cx, cy, L)
    if nation == "italy":
        return _fasces(cx, cy, r, base)
    if nation == "sweden":
        return _crowns(cx, cy, r, base)
    if nation == "brazil":
        inner = star(cx, cy, r * 0.5, "white")
        return _over(base, inner)
    return base


def _over(*draws):
    def draw(a, b):
        rgb = np.zeros((len(a), 3), np.float32)
        m = np.zeros(len(a), bool)
        for d in draws:
            res = d(a, b)
            if res is None:
                continue
            c, mm = res
            rgb[mm] = c[mm]
            m |= mm
        return rgb, m
    return draw


def _fasces(cx, cy, r, base):
    """the Regia Aeronautica wing roundel: three black fasces on white in a black ring"""
    K = col("black")

    def draw(a, b):
        rgb, m = base(a, b)
        for dx in (-0.45, 0.0, 0.45):
            x = a - (cx + dx * r)
            y = b - cy
            rod = (np.abs(x) < r * 0.1) & (np.abs(y) < r * 0.6)
            axe = (x > 0) & (x < r * 0.22) & (y > r * 0.3) & (y < r * 0.55)
            rgb[(rod | axe) & m] = K
        return rgb, m
    return draw


def _crowns(cx, cy, r, base):
    """the Swedish three crowns: yellow crowns, two above one, on a blue disc"""
    Y = col("se_yellow")

    def crown(a, b, x0, y0, s):
        x, y = a - x0, b - y0
        body = (np.abs(x) < s) & (y > -s * 0.55) & (y < s * 0.05)
        pts = np.zeros(len(a), bool)
        for px_ in (-s * 0.85, 0.0, s * 0.85):
            pts |= (np.abs(x - px_) < s * 0.22) & (y >= s * 0.05) & (y < s * 0.55)
        return body | pts

    def draw(a, b):
        rgb, m = base(a, b)
        s = r * 0.24
        for x0, y0 in ((cx - r * 0.38, cy + r * 0.3), (cx + r * 0.38, cy + r * 0.3), (cx, cy - r * 0.38)):
            rgb[crown(a, b, x0, y0, s) & m] = Y
        return rgb, m
    return draw


def triangle_nl(cx, cy, s):
    """the Dutch orange triangle edged in black (1939-40), point down"""
    O, K = col("nl_orange"), col("black")

    def tri(scale):
        h = s * scale
        return [(cx - h, cy + h * 0.58), (cx + h, cy + h * 0.58), (cx, cy - h * 1.15)]

    def draw(a, b):
        outer = inside_poly(a, b, tri(1.0))
        inner = inside_poly(a, b, tri(0.8))
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[outer] = K
        rgb[inner] = O
        return rgb, outer
    return draw


def stripes(cx, cy, w, h, colours, vertical=True):
    """flag stripes: French rudder stripes, the RAF fin flash, the British recognition flash"""
    cs = [col(c) for c in colours]

    def draw(a, b):
        m = (np.abs(a - cx) < w / 2) & (np.abs(b - cy) < h / 2)
        rgb = np.zeros((len(a), 3), np.float32)
        t = ((a - (cx - w / 2)) / w) if vertical else ((cy + h / 2 - b) / h)
        idx = np.clip((t * len(cs)).astype(int), 0, len(cs) - 1)
        for i, c in enumerate(cs):
            rgb[m & (idx == i)] = c
        return rgb, m
    return draw


def cross(cx, cy, w, h, t, colour="white"):
    """the Italian white rudder cross"""
    c = col(colour)

    def draw(a, b):
        m = ((np.abs(a - cx) < t / 2) & (np.abs(b - cy) < h / 2)) | ((np.abs(b - cy) < t / 2) & (np.abs(a - cx) < w / 2))
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[m] = c
        return rgb, m
    return draw


def rect_draw(cx, cy, w, h, colour):
    c = col(colour)

    def draw(a, b):
        m = (np.abs(a - cx) < w / 2) & (np.abs(b - cy) < h / 2)
        rgb = np.zeros((len(a), 3), np.float32)
        rgb[m] = c
        return rgb, m
    return draw


_FONTS = {}


def _font(name, size):
    key = (name, size)
    if key not in _FONTS:
        paths = {"bold": "C:/Windows/Fonts/arialbd.ttf", "stencil": "C:/Windows/Fonts/STENCIL.TTF",
                 "jp": "C:/Windows/Fonts/YuGothB.ttc", "jp2": "C:/Windows/Fonts/msgothic.ttc"}
        for p in (paths.get(name), paths["bold"]):
            try:
                _FONTS[key] = ImageFont.truetype(p, size)
                break
            except (OSError, TypeError):
                continue
        else:
            _FONTS[key] = ImageFont.load_default()
    return _FONTS[key]


def text(s, cx, cy, height, colour="white", outline=None, flip=False, font="bold", rot=0.0, minh=0.15):
    """letters centred at (cx, cy), `height` metres tall; outline: a contrasting edge (German turret numbers).
    minh: anything smaller is noise at 32 px a metre (small models with dense atlases can go lower)"""
    height = max(height, minh)
    f = _font(font, 96)
    box = f.getbbox(s)
    tw, th = box[2] - box[0], box[3] - box[1]
    pad = 12
    im = Image.new("L", (tw + 2 * pad, th + 2 * pad), 0)
    d = ImageDraw.Draw(im)
    d.text((pad - box[0], pad - box[1]), s, fill=255, font=f)
    core = np.asarray(im) > 128
    if outline:
        ol = np.asarray(Image.new("L", im.size, 0))
        im2 = Image.new("L", im.size, 0)
        ImageDraw.Draw(im2).text((pad - box[0], pad - box[1]), s, fill=255, font=f, stroke_width=7, stroke_fill=255)
        ol = np.asarray(im2) > 128
    else:
        ol = core
    scale = height / th
    Wm, Hm = core.shape[1] * scale, core.shape[0] * scale
    Cc, Co = col(colour), col(outline) if outline else None

    def draw(a, b):
        x, y = a - cx, b - cy
        if rot:
            c, sn = math.cos(rot), math.sin(rot)
            x, y = c * x + sn * y, -sn * x + c * y
        u = (x + Wm / 2) / scale
        if flip:
            u = core.shape[1] - 1 - u
        v = (Hm / 2 - y) / scale
        ok = (u >= 0) & (u < core.shape[1]) & (v >= 0) & (v < core.shape[0])
        iu, iv = u[ok].astype(int), v[ok].astype(int)
        mc = np.zeros(len(a), bool)
        mo = np.zeros(len(a), bool)
        mc[ok] = core[iv, iu]
        mo[ok] = ol[iv, iu]
        rgb = np.zeros((len(a), 3), np.float32)
        if Co is not None:
            rgb[mo] = Co
        rgb[mc] = Cc
        return rgb, mo | mc
    return draw


def side_text(s, cx, cy, height, colour="white", outline=None, font="bold"):
    """text reading the right way round on both sides: use with both_sides"""
    return lambda sg: text(s, cx, cy, height, colour, outline, flip=sg < 0, font=font)


# ---------------------------------------------------------------- detail drawn in world space

def grille(x0, x1, z0, z1, every=0.06, y_min=None, colour="#23241f"):
    """engine deck louvres / radiator grille seen from above: dark slats across x"""
    c = col(colour)

    def fn(P, N):
        m = (P[:, 0] > x0) & (P[:, 0] < x1) & (P[:, 2] > z0) & (P[:, 2] < z1) & (N[:, 1] > 0.6)
        if y_min is not None:
            m &= P[:, 1] > y_min
        m &= ((P[:, 0] - x0) % every) < every * 0.45
        return c, m
    return world(fn)


def outline_rect(x0, x1, z0, z1, mul=0.62, ny=0.6):
    """the gap round a hatch or access panel seen from above"""
    w = 0.8 / PX

    def fn(P, N):
        ins = (P[:, 0] > x0 - w) & (P[:, 0] < x1 + w) & (P[:, 2] > z0 - w) & (P[:, 2] < z1 + w)
        inner = (P[:, 0] > x0 + w) & (P[:, 0] < x1 - w) & (P[:, 2] > z0 + w) & (P[:, 2] < z1 - w)
        return np.where(ins & ~inner & (N[:, 1] > ny), mul, 1.0)
    return world_mul(fn)


def outline_circle(cx, cz, r, mul=0.6, ny=0.6):
    w = 0.8 / PX

    def fn(P, N):
        d = np.hypot(P[:, 0] - cx, P[:, 2] - cz)
        return np.where((np.abs(d - r) < w) & (N[:, 1] > ny), mul, 1.0)
    return world_mul(fn)


def side_rect(x0, x1, y0, y1, colour=None, mul=None, facing=0.5, outline=False):
    """a panel, slot or plate on the sides (projected along z): a colour, a shade, or just its outline"""
    c = col(colour) if colour else None
    w = 0.8 / PX

    def op(img, f):
        P, N = _world(img, f)
        if P is None:
            return
        side = np.abs(N[:, 2]) >= facing
        ins = (P[:, 0] > x0) & (P[:, 0] < x1) & (P[:, 1] > y0) & (P[:, 1] < y1) & side
        if outline:
            inner = (P[:, 0] > x0 + w) & (P[:, 0] < x1 - w) & (P[:, 1] > y0 + w) & (P[:, 1] < y1 - w)
            ins &= ~inner
        flat = img.reshape(-1, 3)
        if c is not None:
            flat[ins] = c
        if mul is not None:
            flat[ins] *= mul
    return op


def front_rect(z0, z1, y0, y1, colour=None, mul=None, facing=0.3, sign=1, outline=False):
    """a slot, visor or plate on the front (+x) or back (sign -1), projected along x"""
    c = col(colour) if colour else None
    w = 0.8 / PX

    def op(img, f):
        P, N = _world(img, f)
        if P is None:
            return
        fr = N[:, 0] * sign >= facing
        ins = (P[:, 2] > z0) & (P[:, 2] < z1) & (P[:, 1] > y0) & (P[:, 1] < y1) & fr
        if outline:
            inner = (P[:, 2] > z0 + w) & (P[:, 2] < z1 - w) & (P[:, 1] > y0 + w) & (P[:, 1] < y1 - w)
            ins &= ~inner
        flat = img.reshape(-1, 3)
        if c is not None:
            flat[ins] = c
        if mul is not None:
            flat[ins] *= mul
    return op

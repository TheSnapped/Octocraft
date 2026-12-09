"""Trace a hand-held weapon's shape from a side-on reference photograph (a museum photo on a plain background).

    python tools/trace_gun.py [names...] [--debug <dir>]

The photo (kept outside the repository, in PHOTOS: reference only, never shipped) is cropped to the one gun,
levelled along its barrel, turned muzzle-right, scaled to the gun's real overall length and split into wood and
steel by colour. Every column of the silhouette becomes a rounded cross-section of the height the photo shows, and
consecutive sections are joined into solid surfaces. Width across the gun comes from a cap per material (a rifle
butt is about 4.5 cm wide, a receiver 2.5 cm) and per-gun overrides, so thin parts (barrels, rods, sights) come
out round and thick ones (stocks, magazines) as rounded slabs.

The result, tools/gun_traces/<name>.json, holds the parts (finish, group, vertices, quads) that
tools/blender_guns.py builds the model from; it adds the moving parts' travel and the details that stand out
sideways (bolt handles, cocking knobs, scopes).

Model axes: x toward the muzzle, y up, metres; the origin at the trigger, the bore at y = bore_y.
Annotations (tools/gun_refs.py), per gun: photo, crop (in the photo), length (m), and optionally flip / rotate
(else found), trigger (x px in the levelled image, else the trigger-guard opening), bore (y px, else the barrel's
centre at the muzzle), erase / force rectangles (levelled image px), widths [x0, x1, material, width, (y0, y1)] in
metres, groups {"m": [x0, y0, x1, y1]} in metres (the magazine / bolt that move), colour thresholds.
"""
import json, math, os, sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from scipy import ndimage

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from gun_refs import REFS, PHOTOS

OUT = os.path.join(HERE, "gun_traces")
BG, WOOD, METAL = 0, 1, 2
CAP = {WOOD: 0.044, METAL: 0.026}            # widest a section of each material gets (m)


def segment(im, ref):
    """foreground: everything the background (flooded in from the border) doesn't reach; the biggest pieces only"""
    a = np.asarray(im, dtype=np.float32)
    border = np.concatenate([a[0], a[-1], a[:, 0], a[:, -1]])
    bgc = np.median(border, axis=0)
    near = np.sqrt(((a - bgc) ** 2).sum(-1)) < ref.get("bg_tol", 40)
    if ref.get("dark", bgc.mean() < 45):                  # a black background with a soft glow round the gun:
        near = a.max(-1) < ref.get("dark_t", 62)          # the glow is far darker than any wood or steel
    if ref.get("color_bg"):                               # a strongly coloured background (a wooden table) and its
        sat = (a.max(-1) - a.min(-1)) / np.maximum(a.max(-1), 1)   # shadow: grey steel is everything far less coloured
        near = ndimage.binary_opening(sat > ref["color_bg"], iterations=2)
    if ref.get("bg_hue"):                                 # a coloured board, unevenly lit: its hue, not its shade
        r, g, b_ = a[..., 0], a[..., 1], a[..., 2]
        hue = np.degrees(np.arctan2(math.sqrt(3) * (g - b_), 2 * r - g - b_)) % 360
        sat = (a.max(-1) - a.min(-1)) / np.maximum(a.max(-1), 1)
        h0, h1, s0 = ref["bg_hue"]
        near = ndimage.binary_opening((hue >= h0) & (hue <= h1) & (sat > s0), iterations=2)
    comp, n = ndimage.label(near)
    edge = set(np.unique(np.concatenate([comp[0], comp[-1], comp[:, 0], comp[:, -1]]).tolist())) - {0}
    fg = ~np.isin(comp, list(edge))
    if ref.get("grabcut", not ref.get("dark", bgc.mean() < 45) and not ref.get("color_bg") and not ref.get("bg_hue")):
        fg = refine(a, fg, bgc, ref)
    pieces, n = ndimage.label(fg)
    if n > 1:
        sizes = ndimage.sum(fg, pieces, range(1, n + 1))
        fg = np.isin(pieces, 1 + np.where(sizes >= sizes.max() * ref.get("keep_frac", 0.03))[0])
    return fg, bgc, near


def refine(a, fg, bgc, ref):
    """drop shadows and glows round the gun: pixels of the background's own hue, a little darker (or, on black,
    lighter), start as probably background; GrabCut settles every edge from the colours and the image's edges"""
    import cv2
    lum = a.mean(-1)
    lbg = float(bgc.mean())
    mx, mn = a.max(-1), a.min(-1)
    sat = (mx - mn) / np.maximum(mx, 1)
    rng = ref.get("shadow", 0.42) * max(lbg, 70)
    shadowy = fg & (sat < ref.get("shadow_sat", 0.2)) & (np.abs(lum - lbg) < rng)
    if lbg > 90:
        shadowy &= lum > lbg - rng                      # a light background: shadows are a little darker
    m = np.where(fg, cv2.GC_PR_FGD, cv2.GC_BGD).astype(np.uint8)
    m[shadowy] = cv2.GC_PR_BGD
    img = np.clip(a, 0, 255).astype(np.uint8)[..., ::-1].copy()
    bgm, fgm = np.zeros((1, 65), np.float64), np.zeros((1, 65), np.float64)
    cv2.grabCut(img, m, None, bgm, fgm, ref.get("gc_iter", 5), cv2.GC_INIT_WITH_MASK)
    return (m == cv2.GC_FGD) | (m == cv2.GC_PR_FGD)


def load(ref):
    """the photo cropped to the one gun, muzzle to the right, levelled along its barrel"""
    im = Image.open(os.path.join(PHOTOS, ref["photo"])).convert("RGB")
    if ref.get("crop"):
        im = im.crop(tuple(ref["crop"]))
    fg, bgc, _ = segment(im, ref)
    fill = tuple(int(c) for c in bgc)
    xs = np.nonzero(fg.any(0))[0]
    x0, x1 = xs.min(), xs.max()
    span = x1 - x0
    flip = ref.get("flip")
    if flip is None:                                      # the muzzle end is the thinner one
        flip = fg[:, x0:x0 + span // 10].sum(0).mean() < fg[:, x1 - span // 10:x1].sum(0).mean()
    if flip:
        im = im.transpose(Image.FLIP_LEFT_RIGHT)
        fg = fg[:, ::-1]
        x0, x1 = fg.shape[1] - 1 - x1, fg.shape[1] - 1 - x0
    ang = ref.get("rotate")
    if ang is None:                                       # the barrel's top edge, front third, gives the slope
        px, py = [], []
        for x in range(int(x1 - span * 0.3), int(x1 - span * 0.02)):
            col = np.nonzero(fg[:, x])[0]
            if len(col): px.append(x); py.append(col.min())
        px, py = np.array(px, float), np.array(py, float)
        k, c = np.polyfit(px, py, 1)
        for _ in range(3):                                # sights and bands stick up: fit the plain barrel
            res = np.abs(py - (k * px + c))
            ok = res <= np.percentile(res, 60)
            k, c = np.polyfit(px[ok], py[ok], 1)
        ang = math.degrees(math.atan(k))
    if abs(ang) > 0.05:
        im = im.rotate(ang, resample=Image.BICUBIC, expand=True, fillcolor=fill)
    return im, ang, flip


def labels(im, ref):
    """background, wood or steel for every pixel of the levelled photo"""
    a = np.asarray(im, dtype=np.float32)
    fg, bgc, near = segment(im, ref)
    # gaps inside the gun (the trigger guard, a skeleton stock, sling slots) are background-coloured pixels the
    # flood couldn't reach: open the larger ones, leave bright glints on the steel alone
    holes, n = ndimage.label(near & fg)
    if n:
        sizes = ndimage.sum(np.ones_like(holes), holes, range(1, n + 1))
        fg &= ~np.isin(holes, 1 + np.where(sizes >= ref.get("min_hole", 150))[0])
    r, b = a[..., 0], a[..., 2]
    mx, mn = a.max(-1), a.min(-1)
    sat = (mx - mn) / np.maximum(mx, 1)
    # wood: a red-to-orange hue with real colour in it; blued or parkerised steel and bakelite are greyer
    g = a[..., 1]
    hue = np.degrees(np.arctan2(math.sqrt(3) * (g - b), 2 * r - g - b)) % 360
    wood = ((hue >= ref.get("hue0", 4)) & (hue <= ref.get("hue1", 52)) & (sat > ref.get("wood_sat", 0.28))
            & (mx > ref.get("wood_v", 28)) & (r - b > ref.get("wood_rb", 14)))
    if ref.get("wood_r"): wood &= r > ref["wood_r"]
    lab = np.where(fg, np.where(wood, WOOD, METAL), BG).astype(np.uint8)
    for _ in range(2):                                    # speckle: a majority filter
        lab = (np.asarray(Image.fromarray(lab * 100).filter(ImageFilter.ModeFilter(ref.get("mode", 5)))) // 100).astype(np.uint8)
    lab[~fg] = BG
    # dark grain in the wood reads as steel, brass and rust on the steel as wood: small islands of one material
    # wholly inside the other take the surrounding material
    for cls, other in ((METAL, WOOD), (WOOD, METAL)):
        isl, n = ndimage.label(lab == cls)
        if not n: continue
        sizes = ndimage.sum(np.ones_like(isl), isl, range(1, n + 1))
        grown = ndimage.binary_dilation(lab == other, iterations=2) | (lab == BG)
        for i in np.where(sizes < ref.get("island", 900))[0] + 1:
            reg = isl == i
            ring = ndimage.binary_dilation(reg, iterations=2) & ~reg
            rl = lab[ring]
            rl = rl[rl != BG]
            if len(rl) and (rl == other).mean() > 0.8:      # (the background round an edge patch doesn't count)
                lab[reg] = other
    # small enclosed holes (cooling holes in a barrel jacket, lightening cuts) can't be modelled from one side
    # and split columns into ragged runs: close them, keep big openings like the trigger guard
    fg = lab != BG
    gaps, n = ndimage.label(ndimage.binary_fill_holes(fg) & ~fg)
    if n:
        sizes = ndimage.sum(np.ones_like(gaps), gaps, range(1, n + 1))
        lim = ref.get("hole_frac", 0.006) * fg.sum()
        for i in np.nonzero(sizes < lim)[0] + 1:
            reg = gaps == i
            ring = ndimage.binary_dilation(reg, iterations=2) & ~reg
            lab[reg] = WOOD if (lab[ring] == WOOD).sum() > (lab[ring] == METAL).sum() else METAL
    for x0, y0, x1, y1 in ref.get("erase", []):
        lab[y0:y1, x0:x1] = BG
    for (x0, y0, x1, y1), cls in ref.get("fill", []):     # a solid part the cut-out lost (a pale magazine)
        lab[y0:y1, x0:x1] = {"wood": WOOD, "metal": METAL}[cls]
    for pts, cls in ref.get("fillpoly", []):              # the same for a slanted part (a butt plate)
        m = Image.new("L", (lab.shape[1], lab.shape[0]), 0)
        ImageDraw.Draw(m).polygon([tuple(p) for p in pts], fill=1)
        lab[np.asarray(m, dtype=bool)] = {"wood": WOOD, "metal": METAL}[cls]
    for (x0, y0, x1, y1), cls in ref.get("force", []):
        sub = lab[y0:y1, x0:x1]
        sub[sub != BG] = {"wood": WOOD, "metal": METAL}[cls]
    return lab


def landmarks(lab, ref):
    """pixel x of the butt and muzzle, the bore's y (centre of the barrel near the muzzle) and the trigger's x
    (the trigger-guard opening: the biggest enclosed gap under the bore in the rear half)"""
    fg = lab != BG
    xs = np.nonzero(fg.any(0))[0]
    x0, x1 = int(xs.min()), int(xs.max())
    span = x1 - x0
    bore = ref.get("bore")
    if bore is None:
        cs = []
        for x in range(int(x1 - span * 0.12), int(x1 - span * 0.02)):
            col = np.nonzero(fg[:, x])[0]
            if len(col):
                # the lowest-reaching run touching the top: the barrel, not a rod under it
                top = col.min(); r = top
                while r + 1 < fg.shape[0] and fg[r + 1, x]: r += 1
                cs.append((top + r) / 2)
        bore = float(np.median(cs))
    trig = ref.get("trigger")
    if trig is None:
        filled = ndimage.binary_fill_holes(fg)
        gaps, n = ndimage.label(filled & ~fg)
        best, bs = None, 0
        for i in range(1, n + 1):
            yy, xx = np.nonzero(gaps == i)
            cx, cy = xx.mean(), yy.mean()
            if cy > bore and x0 + span * ref.get("trig_from", 0.18) < cx < x0 + span * ref.get("trig_to", 0.55) and len(xx) > bs:
                best, bs = cx, len(xx)
        trig = best if best is not None else x0 + span * 0.38
    return x0, x1, float(bore), float(trig)


def runs(col):
    d = np.diff(np.concatenate([[0], col.astype(np.int8), [0]]))
    return list(zip(np.where(d == 1)[0], np.where(d == -1)[0]))


def section(xm, top, bot, width, n=12, ex=2.6, zc=0.0):
    """a rounded cross-section at x: a superellipse spanning bot..top, width across"""
    cy, hy, hz = (top + bot) / 2, (top - bot) / 2, width / 2
    pts = []
    for k in range(n):
        t = 2 * math.pi * k / n + math.pi / n
        c, s = math.cos(t), math.sin(t)
        pts.append((xm, cy + hy * math.copysign(abs(s) ** (2 / ex), s), zc + hz * math.copysign(abs(c) ** (2 / ex), c)))
    return pts


def trace(name):
    ref = REFS[name]
    im, ang, flip = load(ref)
    lab = labels(im, ref)
    h, w = lab.shape
    x0p, x1p, bore_py, tx = landmarks(lab, ref)
    scale = ref["length"] / (x1p - x0p)
    # wood and steel as areas, not speckle: each foreground pixel takes the material most of its ~4 mm neighbourhood is
    k = max(3, int(round(ref.get("material_mm", 4) / 1000 / scale)) | 1)
    fgm = lab != BG
    wood_d = ndimage.uniform_filter((lab == WOOD).astype(np.float32), k)
    metal_d = ndimage.uniform_filter((lab == METAL).astype(np.float32), k)
    lab = np.where(fgm, np.where(wood_d > metal_d, WOOD, METAL), BG).astype(lab.dtype)
    by = ref.get("bore_y", 0.022)

    def X(px): return (px - tx) * scale
    def Y(py): return by - (py - bore_py) * scale

    groups = dict(ref.get("groups", {}))
    for g, (gx0, gy0, gx1, gy1) in ref.get("groups_px", {}).items():   # moving parts marked on the photo
        groups[g] = [X(gx0), Y(gy1), X(gx1), Y(gy0)]
    widths = ref.get("widths", [])
    # section shapes: steel is machined (flat sides, small radius corners), wood is shaped (fuller, still flat-sided)
    exps = {WOOD: ref.get("wood_ex", 4.0), METAL: ref.get("metal_ex", 7.0)}

    def group_of(xm, ym):
        for g, (gx0, gy0, gx1, gy1) in groups.items():
            if gx0 <= xm <= gx1 and gy0 <= ym <= gy1: return g
        return None

    def cap(cls, xm, ym, g=None):
        c = ref.get("wood_cap", CAP[WOOD]) if cls == WOOD else ref.get("metal_cap", CAP[METAL])
        if g and g in ref.get("group_width", {}):
            return ref["group_width"][g], 0.0
        zc = 0.0
        for wd in widths:
            if wd[0] <= xm <= wd[1] and wd[2] in ("any", {WOOD: "wood", METAL: "metal"}[cls]):
                if len(wd) > 4 and wd[4] and not (wd[4][0] <= ym <= wd[4][1]): continue
                c = wd[3]
                if len(wd) > 5: zc = wd[5]
        return c, zc

    step = max(1, int(round(ref.get("step_mm", 4) / 1000 / scale)))
    fg = lab != BG
    min_run = max(2, int(round(ref.get("min_run_mm", 1.6) / 1000 / scale)))
    xs = list(range(x0p, x1p + 1, step))
    if xs[-1] != x1p: xs.append(x1p)

    def material(px, y0, y1):
        seg = lab[y0:y1, px]
        return WOOD if (seg == WOOD).sum() > (seg == METAL).sum() else METAL

    # 1. chains: the silhouette's spans followed from column to column (a span continues the previous column's
    #    span it overlaps most, within the same moving group)
    chains, prev = [], []
    for px in xs:
        rs = [r for r in runs(fg[:, px]) if r[1] - r[0] >= min_run]
        cur, used = [], set()
        for (y0, y1) in rs:
            g = group_of(X(px), (Y(y0) + Y(y1)) / 2)
            best, bo = None, 0
            for j, (py0, py1, ci) in enumerate(prev):
                if j in used or chains[ci]["g"] != g: continue
                o = min(y1, py1) - max(y0, py0)
                if o > bo: best, bo = j, o
            if best is None:
                chains.append({"g": g, "cols": []}); ci = len(chains) - 1
            else:
                used.add(best); ci = prev[best][2]
            chains[ci]["cols"].append([px, float(y0), float(y1), material(px, y0, y1)])
            cur.append((y0, y1, ci))
        prev = cur

    # pieces that start or stop where the outline splits or merges: carry each one a column further at both ends
    # (into the piece that takes over) so no sliver is left without faces between them
    for c in chains:
        cs = c["cols"]
        for end in (0, -1):
            px, y0, y1, cls = cs[end]
            nx = px - step if end == 0 else px + step
            if x0p <= nx <= x1p and fg[int(y0):int(y1), nx].any():
                (cs.insert(0, [nx, y0, y1, cls]) if end == 0 else cs.append([nx, y0, y1, cls]))

    # 2. each chain's top and bottom edges as straight runs between corners (Douglas-Peucker on the photo's
    #    outline, after a light median against pixel noise): machined and shaped parts read as flats and edges,
    #    not as the photo's wobble; the ends stay where they are
    win = ref.get("smooth", 1)
    tol = ref.get("straight_mm", 1.2) / 1000 / scale

    def dp(xv, yv, i0, i1, keep):
        if i1 <= i0 + 1: return
        x0, y0, x1, y1 = xv[i0], yv[i0], xv[i1], yv[i1]
        seg = yv[i0:i1 + 1] - (y0 + (y1 - y0) * (xv[i0:i1 + 1] - x0) / max(1e-9, x1 - x0))
        j = int(np.argmax(np.abs(seg)))
        if abs(seg[j]) > tol:
            keep.add(i0 + j)
            dp(xv, yv, i0, i0 + j, keep)
            dp(xv, yv, i0 + j, i1, keep)

    for c in chains:
        cs = c["cols"]
        if len(cs) < 3: continue
        xv = np.array([float(q[0]) for q in cs])
        for k in (1, 2):
            v = np.array([q[k] for q in cs])
            sm = v.copy()
            for i in range(1, len(v) - 1):
                a, b = max(0, i - win), min(len(v), i + win + 1)
                sm[i] = np.median(v[a:b])
            keep = {0, len(sm) - 1}
            dp(xv, sm, 0, len(sm) - 1, keep)
            ks = sorted(keep)
            lin = np.interp(xv, xv[ks], sm[ks])
            for i, q in enumerate(cs): q[k] = float(lin[i])

    # 3. rings and faces; each face is wood or steel as the photo is where it lies
    parts = {}
    def put(fin, g, pts, out_dir):
        """a quad, wound so its normal points along out_dir (outward)"""
        p0, p1, p3 = np.array(pts[0]), np.array(pts[1]), np.array(pts[3])
        nrm = np.cross(p1 - p0, p3 - p0)
        if np.dot(nrm, out_dir) < 0:
            pts = [pts[0], pts[3], pts[2], pts[1]]
        P = parts.setdefault((fin, g), {"v": [], "q": []})
        b = len(P["v"]); P["v"] += pts
        P["q"].append([b, b + 1, b + 2, b + 3])

    def fin_at(px, ym):
        py = int(round(bore_py - (ym - by) / scale))
        px = int(min(max(px, 0), w - 1)); py = min(max(py, 0), h - 1)
        c = lab[py, px]
        if c == BG:                                       # on the very edge: the nearest material inside
            for d in range(1, 6):
                for yy in (py - d, py + d):
                    if 0 <= yy < h and lab[yy, px] != BG: c = lab[yy, px]; break
                if c != BG: break
        return ref.get("wood", "walnut") if c == WOOD else ref.get("steel", "blued")

    n = 12
    for c in chains:
        g = c["g"]
        rings = []
        for px, y0, y1, cls in c["cols"]:
            xm, top, bot = X(px), Y(y0 - 0.5), Y(y1 - 0.5)
            hgt = top - bot
            cw, zc = cap(cls, xm, (top + bot) / 2, g)
            k = 1.0 if g in ref.get("group_width", {}) else ref.get("wood_k", 0.78) if cls == WOOD else ref.get("metal_k", 1.0)
            wd = min(cw, max(hgt * k, 0.0015))
            ex = 2.0 if wd >= hgt * 0.95 else exps[cls]
            rings.append((px, section(xm, top, bot, wd, n=n, ex=ex, zc=zc)))
        # widths can jump where the material changes: ease them over a few columns
        for i in range(len(rings) - 1):
            (pa, ra), (pb, rb) = rings[i], rings[i + 1]
            for k in range(n):
                x1, y1, z1 = rb[k]; xa, ya, za = ra[k]
                quad = [ra[k], ra[(k + 1) % n], rb[(k + 1) % n], rb[k]]
                cyz = np.mean([[q[1], q[2]] for q in ra + rb], axis=0)
                mid = np.mean([[q[1], q[2]] for q in quad], axis=0)
                put(fin_at((pa + pb) / 2, (ya + y1) / 2), g, quad, np.array([0.0, mid[0] - cyz[0], mid[1] - cyz[1]]))
        for end, (px, r) in ((0, rings[0]), (1, rings[-1])):   # close both ends
            cx = r[0][0]; cy = sum(p[1] for p in r) / n; cz = sum(p[2] for p in r) / n
            for k in range(n):
                a, b = r[k], r[(k + 1) % n]
                pts = [b, a, (cx, cy, cz), (cx, cy, cz)] if end == 0 else [a, b, (cx, cy, cz), (cx, cy, cz)]
                put(fin_at(px, (a[1] + b[1]) / 2), g, pts, np.array([-1.0 if end == 0 else 1.0, 0, 0]))

    out = []
    for (fin, g), P in parts.items():
        fin = ref.get("group_finish", {}).get(g, fin) if g else fin
        out.append({"finish": fin, "group": g, "v": [[round(c, 5) for c in v] for v in P["v"]], "q": P["q"]})
    os.makedirs(OUT, exist_ok=True)
    extra = {}
    if "bolt" in ref:                                         # the bolt handle's place along the gun
        b = dict(ref["bolt"])
        if "px" in b: b["x"] = round(X(b.pop("px")), 4)
        extra["bolt"] = b
    if "scope_px" in ref:                                     # a telescope traced with the rifle: where its axis runs
        sx0, sx1, sy = ref["scope_px"]
        extra["scope"] = {"x": [round(X(sx0), 4), round(X(sx1), 4)], "h": round(Y(sy) - by, 4), "traced": True}
    if "undermag" in ref:                                     # a box magazine below, missing from the photo
        m = dict(ref["undermag"])
        if "px" in m: m["x"] = round(X(m.pop("px")), 4)
        extra["undermag"] = m
    if "sidemag" in ref:                                      # a magazine standing out of the left side
        m = dict(ref["sidemag"])
        if "px" in m: m["x"] = round(X(m.pop("px")), 4)
        extra["sidemag"] = m
    if "cocking" in ref:
        extra["cocking"] = ref["cocking"]
    meta = {"name": name, **extra, "muzzle": round(X(x1p), 4), "butt": round(X(x0p), 4), "bore_y": by, "groups": groups,
            "photo": {"file": ref["photo"], "rotate": round(ang, 3), "flip": bool(flip), "mm_per_px": round(scale * 1000, 3)},
            "parts": out}
    with open(os.path.join(OUT, name + ".json"), "w") as f:
        json.dump(meta, f, separators=(",", ":"))
    return im, lab, meta, (x0p, x1p, bore_py, tx, scale)


def meta_groups(ref, marks):
    x0p, x1p, bore_py, tx, scale = marks
    by = ref.get("bore_y", 0.022)
    g = dict(ref.get("groups", {}))
    for k, (a, b, c, d) in ref.get("groups_px", {}).items():
        g[k] = [(a - tx) * scale, by - (d - bore_py) * scale, (c - tx) * scale, by - (b - bore_py) * scale]
    return g


def debug(name, im, lab, marks, path):
    """the levelled photo with the classes over it, the trigger, the bore line, groups and erasures, a ruler"""
    ref = REFS[name]
    x0p, x1p, bore_py, tx, scale = marks
    col = np.zeros(lab.shape + (3,), np.uint8)
    col[lab == WOOD] = (230, 140, 40)
    col[lab == METAL] = (60, 90, 220)
    ov = Image.blend(im, Image.fromarray(col), 0.5)
    d = ImageDraw.Draw(ov)
    d.line([tx, 0, tx, ov.height], fill=(255, 0, 0), width=1)
    d.line([0, bore_py, ov.width, bore_py], fill=(255, 0, 0), width=1)
    by = ref.get("bore_y", 0.022)
    for g, (gx0, gy0, gx1, gy1) in meta_groups(ref, marks).items():
        r = [tx + gx0 / scale, bore_py - (gy1 - by) / scale, tx + gx1 / scale, bore_py - (gy0 - by) / scale]
        d.rectangle(r, outline=(0, 200, 0), width=2)
        d.text((r[0] + 3, r[1] + 3), g, fill=(0, 140, 0))
    for r in ref.get("erase", []):
        d.rectangle(r, outline=(255, 0, 255), width=2)
    for x in range(0, ov.width, 50):
        d.line([x, 0, x, 6 if x % 100 else 14], fill=(255, 0, 0))
        if x % 100 == 0: d.text((x + 2, 14), str(x), fill=(255, 0, 0))
    for y in range(0, ov.height, 50):
        d.line([0, y, 6 if y % 100 else 14, y], fill=(255, 0, 0))
        if y % 100 == 0: d.text((16, y), str(y), fill=(255, 0, 0))
    # a 10 cm scale bar from the trigger
    d.line([tx, bore_py + 4, tx + 0.1 / scale, bore_py + 4], fill=(0, 200, 0), width=3)
    ov.save(path)


if __name__ == "__main__":
    names = [a for i, a in enumerate(sys.argv[1:]) if not a.startswith("--") and sys.argv[i] != "--debug"]
    dbg = sys.argv[sys.argv.index("--debug") + 1] if "--debug" in sys.argv else None
    for nm in names or list(REFS):
        im, lab, meta, marks = trace(nm)
        print(nm, "parts", len(meta["parts"]), "quads", sum(len(p["q"]) for p in meta["parts"]),
              "rotate", meta["photo"]["rotate"], "flip", meta["photo"]["flip"], "mm/px", meta["photo"]["mm_per_px"])
        if dbg:
            os.makedirs(dbg, exist_ok=True)
            debug(nm, im, lab, marks, os.path.join(dbg, nm + ".png"))

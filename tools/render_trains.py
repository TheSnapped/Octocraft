"""Sample renders of the train models (the exported JSON + textures, as the game will load them).

    python tools/render_trains.py <out dir>

Writes locomotives.png (each culture's engine with its tender, a 1.8 m soldier for scale), wagons.png,
train.png (a full goods train) and track.png.
"""
import json
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

import trains
from gen_train_textures import DISC

HERE = os.path.dirname(__file__)
TEX = os.path.join(HERE, "..", "src", "main", "resources", "assets", "octocraft", "textures", "train")
MODELS = trains.OUT
_tex = {}


def tex(name):
    if name not in _tex:
        _tex[name] = np.asarray(Image.open(os.path.join(TEX, name + ".png")).convert("RGBA"), dtype=np.float32) / 255
    return _tex[name]


def load(name):
    with open(os.path.join(MODELS, name + ".json")) as f:
        d = json.load(f)
    return d, [(q["m"], np.array(q["v"], float).reshape(4, 3), np.array(q["uv"], float).reshape(4, 2)) for q in d["quads"]]


def placed(quads, dx=0.0, dz=0.0, yaw=0.0, dy=0.0):
    c, s = math.cos(yaw), math.sin(yaw)
    out = []
    for m, v, uv in quads:
        v = v.copy()
        x, z = v[:, 0].copy(), v[:, 2].copy()
        v[:, 0] = x * c - z * s + dx
        v[:, 2] = x * s + z * c + dz
        v[:, 1] += dy
        out.append((m, v, uv))
    return out


def box_quads(m, x0, y0, z0, x1, y1, z1, mat):
    mm = trains.M("tmp")
    mm.box(x0, y0, z0, x1, y1, z1, mat)
    return [(q[0], np.array(q[1], float), np.array(q[2], float)) for q in mm.q]


def ballast(length, x0=0.0, z0=0.0, yaw=0.0, width=5):
    """the railway's gravel blocks, one block deep, top at the sleepers' base"""
    top = -trains.RAIL_ABOVE_GROUND
    return placed(box_quads(None, -length / 2, top - 1, -width / 2, length / 2, top, width / 2, "ballast"), x0, z0, yaw)


def block_bed(cx, cz, yaw, length, width=5):
    """the gravel blocks a railway at this angle really gets in game: whole block columns within the line's width"""
    top = -trains.RAIL_ABOVE_GROUND
    dx, dz = math.cos(yaw) * length / 2, math.sin(yaw) * length / 2
    ax, az, bx, bz = cx - dx, cz - dz, cx + dx, cz + dz
    r = (width - 1) / 2 + 0.01
    out = []
    for x in range(int(min(ax, bx)) - width, int(max(ax, bx)) + width + 1):
        for z in range(int(min(az, bz)) - width, int(max(az, bz)) + width + 1):
            px, pz = x + 0.5, z + 0.5
            l2 = (bx - ax) ** 2 + (bz - az) ** 2
            t = max(0, min(1, ((px - ax) * (bx - ax) + (pz - az) * (bz - az)) / l2))
            if math.hypot(ax + t * (bx - ax) - px, az + t * (bz - az) - pz) <= r:
                out += box_quads(None, x, top - 1, z, x + 1, top, z + 1, "ballast")
    return out


def render(quads, yaw=-0.6, pitch=0.42, ppb=16, pad=30, ss=2, bg=(236, 233, 224), frame=None):
    """orthographic z-buffered render; yaw/pitch in radians; ppb: pixels per block; frame: fixed points that
    set the view (for animations), else the view fits the quads"""
    f = np.array([math.cos(pitch) * math.cos(yaw), math.sin(pitch), math.cos(pitch) * math.sin(yaw)])
    r = np.array([math.sin(yaw), 0.0, -math.cos(yaw)])
    u = np.cross(f, r)
    if u[1] < 0:
        u = -u
    light = np.array([0.45, 0.85, 0.35])
    light /= np.linalg.norm(light)
    scale = ppb * ss
    pts = np.asarray(frame, dtype=float) if frame is not None else np.concatenate([v for _, v, _ in quads])
    sx, sy = pts @ r * scale, -(pts @ u) * scale
    ox, oy = -sx.min() + pad * ss, -sy.min() + pad * ss
    W, H = int(sx.max() + ox + pad * ss), int(sy.max() + oy + pad * ss)
    W, H = W + W % 2, H + H % 2
    img = np.zeros((H, W, 3), np.float32)
    img[:] = np.array(bg, np.float32) / 255
    zbuf = np.full((H, W), -1e9, np.float32)
    glass = [q for q in quads if q[0].startswith("vehg_")]
    solid = [q for q in quads if not q[0].startswith("vehg_")]
    for gi, (mat, v, uv) in enumerate(solid + glass):
        blend = gi >= len(solid)                     # see-through glass: drawn last, blended, no depth write
        n = np.cross(v[1] - v[0], v[2] - v[0])
        if np.linalg.norm(n) < 1e-9:
            n = np.cross(v[2] - v[0], v[3] - v[0])
        ln = np.linalg.norm(n)
        if ln < 1e-12:
            continue
        n /= ln
        if n @ f < 0:
            n = -n
        shade = 0.58 + 0.42 * max(0.0, float(n @ light))
        t = tex(mat)
        disc = mat in DISC
        P = np.stack([v @ r * scale + ox, -(v @ u) * scale + oy], 1)
        D = v @ f
        for tri in ((0, 1, 2), (0, 2, 3)):
            a, b, c = (P[i] for i in tri)
            area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
            if abs(area) < 1e-6:
                continue
            x0, x1 = int(max(0, math.floor(min(a[0], b[0], c[0])))), int(min(W - 1, math.ceil(max(a[0], b[0], c[0]))))
            y0, y1 = int(max(0, math.floor(min(a[1], b[1], c[1])))), int(min(H - 1, math.ceil(max(a[1], b[1], c[1]))))
            if x1 < x0 or y1 < y0:
                continue
            xs, ys = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
            w0 = ((b[0] - xs) * (c[1] - ys) - (b[1] - ys) * (c[0] - xs)) / area
            w1 = ((c[0] - xs) * (a[1] - ys) - (c[1] - ys) * (a[0] - xs)) / area
            w2 = 1 - w0 - w1
            inside = (w0 >= -1e-4) & (w1 >= -1e-4) & (w2 >= -1e-4)
            if not inside.any():
                continue
            d = w0 * D[tri[0]] + w1 * D[tri[1]] + w2 * D[tri[2]]
            zb = zbuf[y0:y1 + 1, x0:x1 + 1]
            ok = inside & (d > zb)
            if not ok.any():
                continue
            uu = w0 * uv[tri[0], 0] + w1 * uv[tri[1], 0] + w2 * uv[tri[2], 0]
            vv = w0 * uv[tri[0], 1] + w1 * uv[tri[1], 1] + w2 * uv[tri[2], 1]
            th, tw = t.shape[:2]
            if disc:
                ti = np.clip((vv * th).astype(int), 0, th - 1)
                tj = np.clip((uu * tw).astype(int), 0, tw - 1)
            else:
                ti = np.floor((vv % 1.0) * th).astype(int) % th
                tj = np.floor((uu % 1.0) * tw).astype(int) % tw
            col = t[ti, tj]
            if blend:
                ok &= col[..., 3] > 0.02
                a_ = col[..., 3][ok][:, None]
                hl = 1.0 + 0.5 * max(0.0, float(n @ light)) ** 8      # a glint on the glass
                reg = img[y0:y1 + 1, x0:x1 + 1]
                reg[ok] = reg[ok] * (1 - a_) + col[..., :3][ok] * shade * hl * a_
                continue
            ok &= col[..., 3] > 0.5
            zb[ok] = d[ok]
            img[y0:y1 + 1, x0:x1 + 1][ok] = col[..., :3][ok] * shade
    im = Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8))
    return im.resize((W // ss, H // ss), Image.LANCZOS)


def font(size):
    for p in ("C:/Windows/Fonts/segoeui.ttf", "C:/Windows/Fonts/arial.ttf"):
        if os.path.exists(p):
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()


def caption(im, text, sub=None):
    tw = max(font(18).getlength(text), font(14).getlength(sub or "")) + 28
    out = Image.new("RGB", (int(max(im.width, tw)), im.height + (46 if sub else 30)), (236, 233, 224))
    out.paste(im, ((out.width - im.width) // 2, 0))
    d = ImageDraw.Draw(out)
    d.text((14, im.height + 2), text, fill=(40, 36, 30), font=font(18))
    if sub:
        d.text((14, im.height + 24), sub, fill=(110, 104, 94), font=font(14))
    return out


def sheet(panels, cols, title):
    w = max(p.width for p in panels)
    h = max(p.height for p in panels)
    rows = (len(panels) + cols - 1) // cols
    out = Image.new("RGB", (w * cols, h * rows + 50), (236, 233, 224))
    ImageDraw.Draw(out).text((14, 10), title, fill=(30, 26, 20), font=font(24))
    for i, p in enumerate(panels):
        out.paste(p, ((i % cols) * w + (w - p.width) // 2, 50 + (i // cols) * h))
    return out


def consist(names, gap=0.0):
    """cars coupled in a row, the first at the front (+x)"""
    quads, x = [], 0.0
    for nm in names:
        d, q = load(nm)
        L = d["length"]
        quads += placed(q, x - L / 2)
        x -= L + gap
    return quads, -x


def loco_scene(meta_name):
    d, q = load(meta_name)
    names = [meta_name] + ([d["tender"]] if d.get("tender") else [])
    quads, length = consist(names)
    quads += ballast(length + 6, -length / 2)
    quads += track_quads(length + 6, -length / 2)
    quads += placed(load("figure")[1], 2.2, 2.0)
    return quads, d


def track_quads(length, x0=0.0, z0=0.0, yaw=0.0):
    t = trains.track(length)
    return placed([(m, np.array(v), np.array(uv)) for m, v, uv in t.q], x0, z0, yaw)


def main(out):
    os.makedirs(out, exist_ok=True)
    trains_models = trains.all_models()
    for name, (m, meta) in trains_models.items():
        m.save(meta)
    fig = trains.figure()
    fig.save()

    # locomotives
    panels = []
    for culture in ["central_european", "eastern_european", "french", "low_countries", "mediterranean",
                    "anglo_american", "east_asian", "nordic", "north_african", "south_american"]:
        name = "loco_" + culture
        quads, d = loco_scene(name)
        im = render(quads, yaw=-0.55, pitch=0.38, ppb=13)
        panels.append(caption(im, d["label"], culture.replace("_", " ").title() + " culture"))
        print("rendered", name)
    sheet(panels, 2, "Octocraft - main-line locomotives by culture (1 block = 1 m; soldier 1.8 m for scale)").save(
        os.path.join(out, "locomotives.png"))

    # wagons
    panels = []
    labels = {"wagon_covered": "Covered goods wagon (G10 type) - general goods, troops",
              "wagon_open_coal": "Open wagon (Omm type) - coal", "wagon_open_ore": "Open wagon - iron ore",
              "wagon_open_stone": "Open wagon - stone", "wagon_tank": "Tank wagon - fuel, crude oil, liquids",
              "wagon_flat_tarp": "Heavy flat wagon (SSyms type) - vehicles and tanks",
              "wagon_flat_crates": "Heavy flat wagon - crated goods", "coach": "Bogie coach - troops and personnel",
              "brake_van": "Brake van - the last car of a goods train"}
    for name, label in labels.items():
        d, q = load(name)
        L = d["length"]
        quads = q + ballast(L + 3) + track_quads(L + 3) + placed(load("figure")[1], 1.5, 2.0)
        panels.append(caption(render(quads, yaw=-0.55, pitch=0.38, ppb=16), label, f"{L:.1f} m over buffers"))
        print("rendered", name)
    sheet(panels, 3, "Octocraft - goods wagons and coaches (shared by every culture)").save(os.path.join(out, "wagons.png"))

    # a full goods train
    cars = (["loco_central_european", "loco_central_european_tender"] + ["wagon_covered"] * 4 + ["wagon_open_coal"] * 5
            + ["wagon_tank"] * 3 + ["wagon_flat_tarp"] * 2 + ["wagon_open_ore"] * 3 + ["coach"] + ["brake_van"])
    quads, length = consist(cars)
    quads += ballast(length + 10, -length / 2) + track_quads(length + 10, -length / 2)
    im = render(quads, yaw=-1.25, pitch=0.32, ppb=6)
    caption(im, f"A goods train: BR 52 + 19 wagons, coach and brake van - {length:.0f} m long",
            "Wagon type follows the cargo: open wagons for bulk, tank wagons for liquids, flats for vehicles, "
            "covered wagons for everything else").save(os.path.join(out, "train.png"))
    print("rendered train", round(length), "m")

    # close-up of the head of the train
    quads, length = consist(cars[:6])
    quads += ballast(length + 6, -length / 2) + track_quads(length + 6, -length / 2) + placed(load("figure")[1], 3, 2.2)
    caption(render(quads, yaw=-0.85, pitch=0.3, ppb=12), "Head of the train, front three-quarter view").save(
        os.path.join(out, "train_head.png"))

    # track
    quads = ballast(16) + track_quads(16) + placed(load("figure")[1], 0, 2.0)
    quads += block_bed(3, 12, math.pi / 4, 16) + track_quads(16, 3, 12, yaw=math.pi / 4)
    caption(render(quads, yaw=-0.7, pitch=0.55, ppb=24),
            "Track: standard gauge (1,435 mm) on full-size sleepers, 5-block gravel bed; straight and 45-degree",
            "Rails and sleepers are drawn along the true line at any angle, so diagonals stay smooth").save(
        os.path.join(out, "track.png"))
    print("rendered track")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "train_samples")

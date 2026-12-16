"""Contact sheets of the people's skins: each 64x64 skin drawn as a front view (and a small back view), base layer
with the overlay on top, the way the player model shows it, scaled up so the pixels read.

    python tools/render_skins.py [out_dir]

Writes <out_dir>/citizens_<style>.png (one sheet per town style), soldiers.png (every army, one row per army: its
infantry faces, then each dress kind: cavalry, artillery, officer and the culture's own units) and natives.png (one
row per native style). Default out_dir: "skin renders" on the desktop's OCTOCRAFT MAIN folder. Needs pillow.
"""
import glob
import os
import re
import sys

from PIL import Image, ImageDraw

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "octocraft")
CIT = os.path.join(ASSETS, "textures", "entity", "citizen")
SOL = os.path.join(ASSETS, "textures", "entity", "soldier")
DEFAULT_OUT = os.path.join(os.path.expanduser("~"), "Desktop", "OCTOCRAFT MAIN", "skin renders")

# part: (front base rect, front overlay rect, back base rect, back overlay rect, x offset, y offset) on a 16x32 figure
FIG = {
    "head": ((8, 8, 8, 8), (40, 8, 8, 8), (24, 8, 8, 8), (56, 8, 8, 8), 4, 0),
    "body": ((20, 20, 8, 12), (20, 36, 8, 12), (32, 20, 8, 12), (32, 36, 8, 12), 4, 8),
    "rarm": ((44, 20, 4, 12), (44, 36, 4, 12), (52, 20, 4, 12), (52, 36, 4, 12), 0, 8),
    "larm": ((36, 52, 4, 12), (52, 52, 4, 12), (44, 52, 4, 12), (60, 52, 4, 12), 12, 8),
    "rleg": ((4, 20, 4, 12), (4, 36, 4, 12), (12, 20, 4, 12), (12, 36, 4, 12), 4, 20),
    "lleg": ((20, 52, 4, 12), (4, 52, 4, 12), (28, 52, 4, 12), (12, 52, 4, 12), 8, 20),
}


K = 4                                                       # internal pixels per skin pixel (for the 3D gear)
PADX, PADY = 4, 8                                            # room round the figure for brims and plumes


def gear_for(path):
    """the 3D gear drawn on this skin: (json, texture) or None"""
    d, f = os.path.split(path)
    kind = os.path.basename(d)
    key = f[:-4]
    if kind == "citizen":
        j = os.path.join(ASSETS, "gear", "citizen", key + ".json")
        tx = os.path.join(ASSETS, "textures", "entity", "citizen_gear", key + ".png")
        return (j, tx) if os.path.exists(j) else None
    if os.path.basename(os.path.dirname(d)) == "citizen":
        j = os.path.join(ASSETS, "gear", "citizen", kind, key + ".json")
        return (j, os.path.join(ASSETS, "textures", "entity", "citizen_gear", kind, key + ".png")) if os.path.exists(j) else None
    if os.path.basename(os.path.dirname(d)) == "soldier":    # an era's folder: its own gear
        parts = key.split("_")
        for i in range(len(parts), 0, -1):
            k = "_".join(parts[:i])
            j = os.path.join(ASSETS, "gear", kind, k + ".json")
            if os.path.exists(j):
                return j, os.path.join(ASSETS, "textures", "entity", "soldier_gear", kind, k + ".png")
    if kind == "soldier":                                    # as client/SoldierRenderer looks it up
        parts = key.split("_")
        for i in range(len(parts), 0, -1):
            k = "_".join(parts[:i])
            j = os.path.join(ASSETS, "gear", k + ".json")
            if os.path.exists(j):
                return j, os.path.join(ASSETS, "textures", "entity", "soldier_gear", k + ".png")
    return None


def figure(path, back=False, gear=None):
    """a (16+2*PADX) x (32+PADY) front (or back) view of a skin with its 3D gear, at K times the pixel size"""
    sk = Image.open(path).convert("RGBA")
    out = Image.new("RGBA", ((16 + 2 * PADX) * K, (32 + PADY) * K), (0, 0, 0, 0))
    gear = gear if gear is not None else gear_for(path)
    if gear:
        draw_gear(out, gear, back, behind=True)                  # what the body hides: drawn first
    for part, (fb, fo, bb, bo, ox, oy) in FIG.items():
        base, over = (bb, bo) if back else (fb, fo)
        if back and part in ("rarm", "larm", "rleg", "lleg"):       # seen from behind, right and left swap sides
            ox = {"rarm": 12, "larm": 0, "rleg": 8, "lleg": 4}[part]
        for rect in (base, over):
            x, y, w, h = rect
            piece = sk.crop((x, y, x + w, y + h)).resize((w * K, h * K), Image.NEAREST)
            out.alpha_composite(piece, ((ox + PADX) * K, (oy + PADY) * K))
    if gear:
        draw_gear(out, gear, back, behind=False)
    return out


def draw_gear(out, gear, back, behind=False):
    import json
    spec = json.load(open(gear[0]))
    tex = Image.open(gear[1]).convert("RGBA")
    anchors = {"head": (8, 8), "body": (8, 8), "right_leg": (6, 20), "left_leg": (10, 20)}  # pivots in figure pixels
    cubes = []
    for part, cs in spec["parts"].items():
        ax, ay = anchors.get(part, (8, 8))
        for c in cs:
            if "rot" in c:
                continue                                         # turned cubes: left out of the flat view
            (ox, oy, oz), (sx, sy, sz), (gx, gy, gz), (u, v) = c["o"], c["s"], c["g"], c["uv"]
            x0, x1 = ox - gx, ox + sx + gx
            if back:
                x0, x1 = -x1, -x0
            if back and part in ("right_leg", "left_leg"):      # seen from behind the legs swap sides
                x0, x1 = x0 + (4 if part == "right_leg" else -4), x1 + (4 if part == "right_leg" else -4)
            z = oz + sz + gz if not back else -(oz - gz)
            near = (oz - gz) if not back else -(oz + sz + gz)      # the face toward the viewer
            plane = -4 if part == "head" else -2
            if (near > plane + 0.01) != behind:
                continue
            cubes.append((z, x0 + ax + PADX, oy - gy + ay + PADY, x1 - x0, sy + 2 * gy, sx, sy, sz, u, v, part))
    for z, X, Y, W, H, sx, sy, sz, u, v, part in sorted(cubes, key=lambda c: -c[0]):
        fx = u + sz + (sx + sz if back else 0) if not back else u + 2 * sz + sx
        face = tex.crop((int(fx), int(v + sz), int(fx + sx), int(v + sz + sy)))
        if W <= 0 or H <= 0:
            continue
        face = face.resize((max(1, int(round(W * K))), max(1, int(round(H * K)))), Image.NEAREST)
        out.alpha_composite(face, (int(round(X * K)), int(round(Y * K))))


def sheet(paths, out, cols=None, scale=6, label_rows=None):
    """paths: list of rows (lists of skin paths, None for a gap); each cell: front view and a small back view"""
    cols = cols or max(len(r) for r in paths)
    fw, fh = (16 + 2 * PADX) * scale, (32 + PADY) * scale
    cw, ch = fw + fw // 2 + 4, fh + 14
    lab = 120 if label_rows else 0
    img = Image.new("RGB", (lab + cols * cw + 6, len(paths) * ch + 6), (150, 160, 150))
    d = ImageDraw.Draw(img)
    for r, row in enumerate(paths):
        if label_rows:
            d.text((4, r * ch + ch // 2), label_rows[r], fill=(0, 0, 0))
        for c, p in enumerate(row):
            if not p:
                continue
            x0, y0 = lab + c * cw + 6, r * ch + 4
            fr = figure(p).resize((fw, fh), Image.NEAREST)
            img.paste(fr, (x0, y0), fr)
            sm = figure(p, back=True).resize((fw // 2, fh // 2), Image.NEAREST)
            img.paste(sm, (x0 + fw - 4 * scale, y0 + fh // 2), sm)
            d.text((x0, y0 + fh), os.path.basename(p)[:-4][-18:], fill=(20, 20, 20))
    img.save(out)


def era_sheet(era, out):
    """one row per army: two of the line, then each dress, as they look in that era (the later look where it has no own)"""
    import gen_soldier_skins as gs
    rows, labels = [], []
    for cu in gs.ERAS.get(era, ()):
        row = []
        for name in [f"{cu}_0", f"{cu}_1"] + [f"{cu}_{k}_0" for k in gs.dress_kinds(cu)]:
            p = os.path.join(SOL, era, name + ".png")
            row.append(p if os.path.exists(p) else os.path.join(SOL, name + ".png"))
        rows.append(row)
        labels.append(cu)
    import gen_skins
    people, names = [], []
    civil = os.path.isdir(os.path.join(CIT, era))
    for st in gen_skins.STYLES:
        if st == "indian":                                       # native peoples, not a playable culture
            continue
        ps = [os.path.join(CIT, era, f"{st}_{i}.png") for i in range(len(gen_skins.STYLES[st]))]
        older = [os.path.join(CIT, e) for e in (("1890",) if era == "1912" else ())] + [CIT]
        people.append([next(c for c in [q] + [os.path.join(d, os.path.basename(q)) for d in older] if os.path.exists(c)) for q in ps])
        names.append(st)
    h = (len(people) + 1) // 2
    if civil:
        sheet(people[:h], os.path.join(out, f"people_{era}_1.png"), label_rows=names[:h], scale=4)
    if civil:
        sheet(people[h:], os.path.join(out, f"people_{era}_2.png"), label_rows=names[h:], scale=4)
    if not rows:
        return
    half = (len(rows) + 1) // 2
    sheet(rows[:half], os.path.join(out, f"soldiers_{era}_1.png"), label_rows=labels[:half], scale=5)
    sheet(rows[half:], os.path.join(out, f"soldiers_{era}_2.png"), label_rows=labels[half:], scale=5)


def num(p):
    m = re.search(r"_(\d+)\.png$", p)
    return int(m.group(1)) if m else 0


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_OUT
    os.makedirs(out, exist_ok=True)
    if len(sys.argv) > 2:                                       # python tools/render_skins.py <out_dir> 1836
        era_sheet(sys.argv[2], out)
        return
    import gen_skins
    civil = [s for s in gen_skins.STYLES if not s.startswith("native_")]
    for st in civil:
        ps = sorted(glob.glob(os.path.join(CIT, st + "_[0-9]*.png")), key=num)
        rows = [ps[i:i + 8] for i in range(0, len(ps), 8)]
        sheet(rows, os.path.join(out, f"citizens_{st}.png"), cols=8)
    nat = [s for s in gen_skins.all_styles() if s.startswith("native_")]
    rows = [sorted(glob.glob(os.path.join(CIT, st + "_[0-9]*.png")), key=num) for st in nat]
    half = (len(nat) + 1) // 2
    sheet(rows[:half], os.path.join(out, "natives_1.png"), label_rows=nat[:half], scale=4)
    sheet(rows[half:], os.path.join(out, "natives_2.png"), label_rows=nat[half:], scale=4)
    import gen_soldier_skins as gs
    rows, labels = [], []
    for cu in gs.UNIFORMS:
        row = [os.path.join(SOL, f"{cu}_{n}.png") for n in range(2)]
        for kind in gs.dress_kinds(cu):
            row.append(os.path.join(SOL, f"{cu}_{kind}_0.png"))
        rows.append([p if os.path.exists(p) else None for p in row])
        labels.append(cu)
    sheet(rows, os.path.join(out, "soldiers.png"), label_rows=labels, scale=4)
    nat = [s for s in gen_skins.all_styles() if s.startswith("native_")]
    rows = [[os.path.join(SOL, f"{st}_{n}.png") for n in range(3)] for st in nat]
    half = (len(rows) + 1) // 2
    sheet(rows[:half], os.path.join(out, "native_warriors_1.png"), label_rows=nat[:half], scale=4)
    sheet(rows[half:], os.path.join(out, "native_warriors_2.png"), label_rows=nat[half:], scale=4)
    print("renders in", out)


if __name__ == "__main__":
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    main()

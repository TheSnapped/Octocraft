"""Isometric preview renders of generated buildings, textured with the game's own block textures (read from the
NeoForge client-resources jar in build/, which `gradlew build` puts there; nothing is copied into the repo).

    python tools/render_structures.py <out dir> [path filter ...]      e.g.  resources  infra/airfield

Writes <out dir>/<path with / -> _>.png for every matching building in gen_structures.BUILDINGS, plus
contact.png (all of them on one sheet). Shapes are simplified (stairs, slabs, fences, bars, chains, rails,
trapdoors as boxes); it's for judging the look, not exact geometry.
"""
import glob
import io
import math
import os
import sys
import zipfile

import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(__file__))
import gen_structures  # noqa: E402

S = 12                    # half the width of one block on screen
ROOT = os.path.join(os.path.dirname(__file__), "..")
TINT = {"water_still": (63, 118, 228), "grass": (124, 189, 107), "leaves": (89, 145, 58), "jungle_leaves": (70, 160, 40), "short_grass": (110, 170, 90)}


class Textures:
    def __init__(self):
        jars = glob.glob(os.path.join(ROOT, "build", "moddev", "artifacts", "*client-extra*.jar"))
        if not jars:
            sys.exit("no client resources jar in build/moddev/artifacts: run gradlew build first")
        self.zip = zipfile.ZipFile(jars[0])
        self.names = set(self.zip.namelist())
        self.cache = {}

    def get(self, name):
        if name in self.cache:
            return self.cache[name]
        p = f"assets/minecraft/textures/block/{name}.png"
        img = None
        mod = os.path.join(ROOT, "src", "main", "resources", "assets", "octocraft", "textures", "block", name + ".png")
        if os.path.exists(mod):                    # Octocraft's own blocks
            img = Image.open(mod).convert("RGBA").crop((0, 0, 16, 16))
        elif p in self.names:
            img = Image.open(io.BytesIO(self.zip.read(p))).convert("RGBA")
            img = img.crop((0, 0, 16, 16))     # animated strips: first frame
        self.cache[name] = img
        return img


T = None


def base_material(n):
    """block id (no namespace) -> the full block whose texture its parts use"""
    for suf, rep in (("_stairs", ""), ("_slab", ""), ("_wall", ""), ("_fence_gate", ""), ("_fence", ""),
                     ("_pressure_plate", ""), ("_trapdoor", "_trapdoor"), ("_door", "_door_bottom")):
        if n.endswith(suf):
            n = n[: -len(suf)] + rep
            break
    fix = {"stone_brick": "stone_bricks", "brick": "bricks", "smooth_stone": "smooth_stone",
           "spruce": "spruce_planks", "oak": "oak_planks", "dark_oak": "dark_oak_planks", "jungle": "jungle_planks",
           "birch": "birch_planks", "bamboo": "bamboo_planks", "mud_brick": "mud_bricks", "nether_brick": "nether_bricks",
           "polished_blackstone": "polished_blackstone", "cobblestone": "cobblestone", "andesite": "andesite",
           "deepslate_tile": "deepslate_tiles", "red_sandstone": "red_sandstone", "sandstone": "sandstone",
           "quartz": "quartz_block", "prismarine": "prismarine", "stone": "stone", "mossy_cobblestone": "mossy_cobblestone",
           "smooth_sandstone": "sandstone_top", "smooth_quartz": "quartz_block_bottom", "acacia": "acacia_planks",
           "mangrove": "mangrove_planks", "cherry": "cherry_planks", "crimson": "crimson_planks", "warped": "warped_planks"}
    if n.startswith("waxed_"):
        n = n[len("waxed_"):]
    if n.endswith("_banner"):                    # awnings: the banner's colour as wool
        return n.replace("_wall_banner", "").replace("_banner", "") + "_wool"
    if n.endswith("_button"):
        return n[: -len("_button")]
    if n.endswith("_carpet"):
        return n[: -len("_carpet")] + "_wool"
    if n.endswith("_bed"):
        return n[: -len("_bed")] + "_wool"
    if n.startswith("potted_"):
        return "flower_pot"
    return fix.get(n, n)


def faces(n):
    """(top texture, side texture) names for a block id"""
    special = {
        "grass_block": ("grass_block_top", "grass_block_side"), "podzol": ("podzol_top", "podzol_side"),
        "barrel": ("barrel_top", "barrel_side"), "crafting_table": ("crafting_table_top", "crafting_table_front"),
        "blast_furnace": ("blast_furnace_top", "blast_furnace_front_on"), "campfire": ("campfire_log_lit", "campfire_log_lit"),
        "cauldron": ("cauldron_top", "cauldron_side"), "smooth_stone_slab": ("smooth_stone", "smooth_stone_slab_side"),
        "iron_bars": ("iron_bars", "iron_bars"), "chain": ("chain", "chain"), "rail": ("rail", "rail"),
        "lantern": ("lantern", "lantern"), "anvil": ("anvil_top", "anvil"), "lightning_rod": ("lightning_rod", "lightning_rod"),
        "bamboo_block": ("bamboo_block_top", "bamboo_block"), "stonecutter": ("stonecutter_top", "stonecutter_side"),
        "red_sand": ("red_sand", "red_sand"), "coarse_dirt": ("coarse_dirt", "coarse_dirt"),
        "wheat": ("wheat_stage7", "wheat_stage7"), "water": ("water_still", "water_still"),
        "farmland": ("farmland_moist", "dirt"), "hay_block": ("hay_block_top", "hay_block_side"),
    }
    if n in special:
        return special[n]
    if n.endswith("glass_pane"):
        g = n[: -len("_pane")]
        return g, g
    if n.endswith("_log") or n.endswith("_stem") or n in ("basalt",):
        return n + "_top", n
    m = base_material(n)
    if T.get(m + "_top") is not None:
        return m + "_top", m + ("_side" if T.get(m + "_side") is not None else "")
    return m, m


def shape(n, props):
    """box in block fractions (x0, y0, z0, x1, y1, z1)"""
    if n.endswith("_slab"):
        return (0, 0.5, 0, 1, 1, 1) if props.get("type") == "top" else (0, 0, 0, 1, 0.5, 1) if props.get("type") != "double" else (0, 0, 0, 1, 1, 1)
    if n.endswith("glass_pane"):
        return (0, 0, 0.44, 1, 1, 0.56)
    if n.endswith("_fence") or n in ("iron_bars", "chain", "lightning_rod") or n.endswith("_wall"):
        w = 0.32 if n.endswith("_wall") else 0.14 if n == "chain" else 0.2
        return (0.5 - w, 0, 0.5 - w, 0.5 + w, 1, 0.5 + w)
    if n in ("rail",) or n.endswith("_carpet") or n.endswith("_pressure_plate"):
        return (0, 0, 0, 1, 0.08, 1)
    if n.endswith("_trapdoor"):
        if props.get("open") == "true":
            return (0, 0, 0.8, 1, 1, 1)
        return (0, 0.8, 0, 1, 1, 1) if props.get("half") == "top" else (0, 0, 0, 1, 0.2, 1)
    if n == "wheat":
        return (0, 0, 0, 1, 0.85, 1)
    if n == "water":
        return (0, 0, 0, 1, 0.88, 1)
    if n in ("short_grass", "dead_bush", "fern", "tall_grass"):
        return (0.25, 0, 0.25, 0.75, 0.6, 0.75)
    if n.endswith("_button"):
        return (0.35, 0.35, 0.35, 0.65, 0.65, 0.65)
    if n.startswith("potted_"):
        return (0.3, 0, 0.3, 0.7, 0.4, 0.7)
    if n.endswith("_bed"):
        return (0, 0, 0, 1, 0.56, 1)
    if n in ("lantern", "campfire"):
        return (0.25, 0, 0.25, 0.75, 0.5, 0.75)
    if n.endswith("_door"):
        return (0, 0, 0.8, 1, 1, 1)
    return (0, 0, 0, 1, 1, 1)


def tinted(img, name):
    for k, c in TINT.items():
        if (k == "grass" and name == "grass_block_top") or (k != "grass" and name.endswith(k)):
            a = np.asarray(img).astype(np.float32)
            g = a[..., :3].mean(axis=2, keepdims=True) / 255.0
            a[..., :3] = g * np.array(c)
            return Image.fromarray(a.clip(0, 255).astype(np.uint8), "RGBA")
    return img


MISSING = set()


def tex(name):
    img = T.get(name)
    if img is None:
        if name not in MISSING:
            MISSING.add(name)
            print("no texture:", name)
        img = Image.new("RGBA", (16, 16), (120, 110, 95, 255))
    return tinted(img, name)


def paste_face(canvas, img, o, u, v, shade):
    """map texture img (w x h) onto the parallelogram o + s*u + t*v (s,t in 0..1), screen coords"""
    pts = [o, (o[0] + u[0], o[1] + u[1]), (o[0] + v[0], o[1] + v[1]), (o[0] + u[0] + v[0], o[1] + u[1] + v[1])]
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    bx0, by0 = int(math.floor(min(xs))), int(math.floor(min(ys)))
    bw, bh = int(math.ceil(max(xs))) - bx0 + 1, int(math.ceil(max(ys))) - by0 + 1
    if bw <= 0 or bh <= 0:
        return
    w, h = img.size
    pad = Image.new("RGBA", (w + 2, h + 2))                # a border of the edge pixels: no seams between faces
    for q, at in ((img.crop((0, 0, w, 1)), (1, 0)), (img.crop((0, h - 1, w, h)), (1, h + 1)), (img.crop((0, 0, 1, h)), (0, 1)), (img.crop((w - 1, 0, w, h)), (w + 1, 1))):
        pad.paste(q, at)
    pad.paste(img, (1, 1))
    img = pad
    det = u[0] * v[1] - u[1] * v[0]
    if abs(det) < 1e-6:
        return
    # output (X,Y) relative to bbox -> input (s*w, t*h)
    ia, ib = v[1] / det, -v[0] / det
    ic, id_ = -u[1] / det, u[0] / det
    ox, oy = o[0] - bx0, o[1] - by0
    data = (ia * w, ib * w, -(ia * ox + ib * oy) * w + 1, ic * h, id_ * h, -(ic * ox + id_ * oy) * h + 1)
    face = img.transform((bw, bh), Image.AFFINE, data, resample=Image.NEAREST)
    # mask to the parallelogram
    mask = Image.new("L", (bw, bh), 0)
    ImageDraw.Draw(mask).polygon([(p[0] - bx0, p[1] - by0) for p in (pts[0], pts[1], pts[3], pts[2])], fill=255)
    alpha = Image.fromarray(np.minimum(np.asarray(face)[..., 3], np.asarray(mask)))
    rgb = np.asarray(face)[..., :3].astype(np.float32) * shade
    face = Image.fromarray(np.dstack([rgb.clip(0, 255).astype(np.uint8), np.asarray(alpha)]), "RGBA")
    canvas.alpha_composite(face, (bx0, by0)) if bx0 >= 0 and by0 >= 0 else canvas.paste(face, (bx0, by0), face)


def render(b):
    sx, sy, sz = b.size
    W = (sx + sz) * S + 4 * S
    H = (sx + sz) * S // 2 + sy * 2 * S + 4 * S
    canvas = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ox, oy = sz * S + 2 * S, sy * 2 * S + 2 * S

    def scr(x, y, z):
        return (ox + (x - z) * S, oy + (x + z) * S / 2 - y * 2 * S / 2 * 1.0 - y * 0)

    def P(x, y, z):
        return (ox + (x - z) * S, oy + (x + z) * S / 2 - y * S)

    full = {k for k, (n, p) in b.blocks.items() if not n.endswith("air") and shape(n.split(":")[-1], p) == (0, 0, 0, 1, 1, 1)}
    for (x, y, z) in sorted(b.blocks, key=lambda k: (k[0] + k[2] + k[1], k[1])):
        name, props = b.blocks[(x, y, z)]
        n = name.split(":")[-1]
        if n in ("air", "cave_air"):
            continue
        if n in ("ap_mine", "at_mine"):                 # the mod's buried mine: a flat patch of turned earth in game
            x0, y0, z0, x1, y1, z1 = 3 / 16, 0, 3 / 16, 13 / 16, 1 / 32, 13 / 16
            top = side = "coarse_dirt"
        else:
            x0, y0, z0, x1, y1, z1 = shape(n, props)
            top, side = faces(n)
        ti, si = tex(top), tex(side)
        X0, X1, Y0, Y1, Z0, Z1 = x + x0, x + x1, y + y0, y + y1, z + z0, z + z1
        def sub(img, a0, a1, b0, b1):
            return img.crop((int(a0 * 16), int(b0 * 16), max(int(a0 * 16) + 1, int(a1 * 16)), max(int(b0 * 16) + 1, int(b1 * 16))))
        cube = (x0, y0, z0, x1, y1, z1) == (0, 0, 0, 1, 1, 1)
        # top (+y)
        if not (cube and (x, y + 1, z) in full):
            o = P(X0, Y1, Z0)
            paste_face(canvas, sub(ti, x0, x1, z0, z1), o, (P(X1, Y1, Z0)[0] - o[0], P(X1, Y1, Z0)[1] - o[1]),
                       (P(X0, Y1, Z1)[0] - o[0], P(X0, Y1, Z1)[1] - o[1]), 1.0)
        # south (+z)
        if not (cube and (x, y, z + 1) in full):
            o = P(X0, Y1, Z1)
            paste_face(canvas, sub(si, x0, x1, 1 - y1, 1 - y0), o, (P(X1, Y1, Z1)[0] - o[0], P(X1, Y1, Z1)[1] - o[1]),
                       (P(X0, Y0, Z1)[0] - o[0], P(X0, Y0, Z1)[1] - o[1]), 0.82)
        # east (+x)
        if not (cube and (x + 1, y, z) in full):
            o = P(X1, Y1, Z1)
            paste_face(canvas, sub(si, 1 - z1, 1 - z0, 1 - y1, 1 - y0), o, (P(X1, Y1, Z0)[0] - o[0], P(X1, Y1, Z0)[1] - o[1]),
                       (P(X1, Y0, Z1)[0] - o[0], P(X1, Y0, Z1)[1] - o[1]), 0.64)
    bbox = canvas.getbbox()
    return canvas.crop(bbox) if bbox else canvas


def main():
    global T
    out = sys.argv[1]
    only = sys.argv[2:]
    os.makedirs(out, exist_ok=True)
    T = Textures()
    done = []
    for path, fn in gen_structures.BUILDINGS.items():
        if only and not any(o in path for o in only):
            continue
        img = render(fn())
        bg = Image.new("RGBA", (img.width + 24, img.height + 40), (236, 232, 220, 255))
        bg.alpha_composite(img, (12, 12))
        ImageDraw.Draw(bg).text((12, bg.height - 22), path, fill=(40, 40, 40, 255))
        f = os.path.join(out, path.replace("/", "_") + ".png")
        bg.save(f)
        done.append(bg)
        print(f)
    if done:
        cols = 4 if len(done) > 4 else len(done)
        cw = max(i.width for i in done)
        ch = max(i.height for i in done)
        sheet = Image.new("RGBA", (cw * cols, ch * math.ceil(len(done) / cols)), (236, 232, 220, 255))
        for i, im in enumerate(done):
            sheet.alpha_composite(im, ((i % cols) * cw + (cw - im.width) // 2, (i // cols) * ch + (ch - im.height) // 2))
        sheet.save(os.path.join(out, "contact.png"))


if __name__ == "__main__":
    main()

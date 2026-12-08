"""Resource map: every deposit over the world map tiles, the big ones named.

    python tools/render_resource_map.py <out dir> [tiles dir]

tiles dir defaults to run/config/octocraft/worldmap (made by tools/map). Writes resources_world.png and a close-up
per region. Discs are the deposit's real extent (min 3 px); white rim = worked by 1939, gold rim = real but found
later (tooltip "found 19xx" in game).
"""
import glob
import json
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
K = 43008 / 360
ORDER = ["coal", "iron", "oil", "bauxite", "copper", "tungsten", "rubber"]
REGIONS = {  # name: (lon0, lat1, lon1, lat0, zoom level, label threshold richness)
    "europe": (-12, 71, 62, 24, 3, 1.0),
    "north_america": (-130, 60, -60, 15, 3, 1.0),
    "south_america": (-85, 13, -33, -50, 3, 0.6),
    "africa": (-20, 37, 52, -35, 3, 0.6),
    "asia": (55, 72, 150, 15, 3, 1.0),
    "southeast_asia_australia": (90, 25, 160, -45, 3, 0.6),
}


def font(size):
    for f in ("arialbd.ttf", "DejaVuSans-Bold.ttf"):
        try:
            return ImageFont.truetype(f, size)
        except OSError:
            pass
    return ImageFont.load_default()


def sets():
    out = []
    d = os.path.join(ROOT, "src/main/resources/data/octocraft/resource_deposit")
    for key in ORDER:
        s = json.load(open(os.path.join(d, key + ".json"), encoding="utf-8"))
        out.append((s["name"], tuple(int(s["color"][i:i + 2], 16) for i in (1, 3, 5)), s["deposits"]))
    return out


def base(tiles, z, lon0, lat1, lon1, lat0):
    bpp = 2 ** z
    X0, Z0 = lon0 * K, -lat1 * K * 1.005
    W, H = int((lon1 - lon0) * K / bpp), int((lat1 - lat0) * K * 1.005 / bpp)
    img = Image.new("RGBA", (W, H), (28, 36, 72, 255))
    for f in glob.glob(os.path.join(tiles, f"z{z}", "*.png")):
        tx, tz = map(int, os.path.basename(f)[:-4].split("_"))
        px, pz = (tx * 512 * bpp - X0) / bpp, (tz * 512 * bpp - Z0) / bpp
        if px + 512 < 0 or pz + 512 < 0 or px > W or pz > H:
            continue
        img.paste(Image.open(f).convert("RGBA"), (int(px), int(pz)))
    return img, X0, Z0, bpp


def draw(img, X0, Z0, bpp, label_min, title, fs):
    ov = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    labels = []
    S = sets()
    for name, c, deps in S:
        for dp in deps:
            x = (dp["lon"] * K - X0) / bpp
            z = (-dp["lat"] * K * 1.005 - Z0) / bpp
            r = max(3, dp.get("radius_km", 30) / bpp)
            if not (-r < x < img.width + r and -r < z < img.height + r):
                continue
            rim = (255, 205, 60, 255) if dp.get("discovered") else (255, 255, 255, 230)
            d.ellipse((x - r, z - r, x + r, z + r), fill=c + (150,), outline=rim, width=2 if r > 6 else 1)
            if dp.get("richness", 1) >= label_min:
                labels.append((dp.get("richness", 1), x, z, r, dp["name"]))
    img = Image.alpha_composite(img, ov)
    d = ImageDraw.Draw(img)
    f = font(fs)
    taken = []
    for rich, x, z, r, n in sorted(labels, reverse=True):          # richest first; skip overlapping labels
        w = d.textlength(n, font=f)
        box = (x - w / 2, z + r + 1, x + w / 2, z + r + 1 + fs)
        if any(not (box[2] < b[0] or box[0] > b[2] or box[3] < b[1] or box[1] > b[3]) for b in taken):
            continue
        taken.append(box)
        for ox, oy in ((-1, 0), (1, 0), (0, -1), (0, 1)):
            d.text((box[0] + ox, box[1] + oy), n, font=f, fill=(0, 0, 0, 255))
        d.text((box[0], box[1]), n, font=f, fill=(255, 255, 255, 255))
    # legend
    lf = font(max(12, fs))
    rows = [(n, c, len(deps)) for n, c, deps in S]
    lh = lf.size + 6
    h = lh * (len(rows) + 3) + 10
    d.rectangle((8, img.height - h - 8, 300, img.height - 8), fill=(0, 0, 0, 185))
    y = img.height - h
    d.text((18, y), title, font=lf, fill=(255, 225, 140, 255)); y += lh
    for n, c, k in rows:
        d.ellipse((18, y + 2, 18 + lf.size, y + 2 + lf.size), fill=c + (255,), outline=(255, 255, 255, 255))
        d.text((26 + lf.size, y), f"{n} ({k})", font=lf, fill=(255, 255, 255, 255)); y += lh
    d.ellipse((18, y + 2, 18 + lf.size, y + 2 + lf.size), outline=(255, 255, 255, 255), width=2)
    d.text((26 + lf.size, y), "worked by 1939", font=lf, fill=(255, 255, 255, 255)); y += lh
    d.ellipse((18, y + 2, 18 + lf.size, y + 2 + lf.size), outline=(255, 205, 60, 255), width=2)
    d.text((26 + lf.size, y), "found after 1939", font=lf, fill=(255, 255, 255, 255))
    return img


if __name__ == "__main__":
    out = sys.argv[1]
    tiles = sys.argv[2] if len(sys.argv) > 2 else os.path.join(ROOT, "run/config/octocraft/worldmap")
    os.makedirs(out, exist_ok=True)
    img, X0, Z0, bpp = base(tiles, 4, -180, 84, 180, -58)
    draw(img, X0, Z0, bpp, 1.8, "Octocraft resources (named: richest)", 13).save(os.path.join(out, "resources_world.png"))
    for name, (lo0, la1, lo1, la0, z, lab) in REGIONS.items():
        img, X0, Z0, bpp = base(tiles, z, lo0, la1, lo1, la0)
        draw(img, X0, Z0, bpp, lab, name.replace("_", " ").title(), 12).save(os.path.join(out, f"resources_{name}.png"))
    print("written to", out)

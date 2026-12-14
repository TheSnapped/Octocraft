"""Pictures of the mod's real places on the in-game world map tiles: every resource deposit and every native people's
homeland and villages, placed the way the mod places them (world/MapScale, town/Deposits, world/Tribes).

    OCTO_SCALE=500 python render_overlays.py <tiles dir> <out dir> [seamask dir]

<tiles dir> is export_worldmap.py's output (worldmap.json + z<level>/). With [seamask dir] (export_seamask.py's
output) it also lists villages and deposit centres that fall on open sea. Writes resources_*.png, natives_*.png and
placement_check.txt.
"""
import glob
import json
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

import rasterize as R

Image.MAX_IMAGE_PIXELS = None
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DATA = os.path.join(ROOT, 'src/main/resources/data/octocraft')
LAT = R.LAT_SCALE
BPK = R.WIDTH / 43008                    # MapScale.blocksPerKm: blocks per km, 1 at 1:1000
MAX_HOMELAND = round(10 * BPK)           # Tribes: homeland cap in chunks (160 km)
PERIOD_END = 1880

REGIONS = {  # name: (lon0, lat1, lon1, lat0)
    'north_america': (-170, 72, -50, 12),
    'central_south_america': (-120, 33, -30, -57),
    'europe_mediterranean': (-15, 72, 50, 27),
    'africa': (-20, 38, 55, -36),
    'india_central_asia': (40, 56, 105, 4),
    'east_asia': (95, 60, 150, 5),
    'southeast_asia_pacific': (90, 25, 180, -48),
    'india': (66, 37, 93, 6),
    'middle_east_central_asia': (25, 46, 75, 12),
}
NATIVES_ONLY = os.environ.get('OVERLAYS') == 'natives'   # OVERLAYS=natives: only the natives_* pictures


def font(size):
    for f in ('arialbd.ttf', 'DejaVuSans-Bold.ttf'):
        try:
            return ImageFont.truetype(f, size)
        except OSError:
            pass
    return ImageFont.load_default()


def bx(lon):
    return lon * R.K


def bz(lat):
    return -lat * R.K * LAT


def base(tiles, meta, lon0, lat1, lon1, lat0, max_px):
    """the map over the box, from the tile level that makes it at most max_px wide"""
    X0, Z0, X1, Z1 = bx(lon0), bz(lat1), bx(lon1), bz(lat0)
    z = 0
    while (X1 - X0) / 2 ** z > max_px and z < meta['levels'] - 1:
        z += 1
    bpp, T = 2 ** z, meta['tile']
    W, H = int((X1 - X0) / bpp), int((Z1 - Z0) / bpp)
    img = Image.new('RGBA', (W, H), (25, 30, 60, 255))
    for f in glob.glob(os.path.join(tiles, f'z{z}', '*.png')):
        tx, tz = map(int, os.path.basename(f)[:-4].split('_'))
        px, pz = (tx * T * bpp - X0) / bpp, (tz * T * bpp - Z0) / bpp
        if px + T < 0 or pz + T < 0 or px > W or pz > H:
            continue
        img.paste(Image.open(f).convert('RGBA'), (int(px), int(pz)))
    return img, X0, Z0, bpp


def rgb(hexc):
    return tuple(int(hexc[i:i + 2], 16) for i in (1, 3, 5))


def resources():
    out = []
    for p in sorted(glob.glob(os.path.join(DATA, 'resource_deposit', '*.json'))):
        s = json.load(open(p, encoding='utf-8'))
        out.append((os.path.basename(p)[:-5], s['name'], rgb(s['color']), s['deposits']))
    return out


def peoples():
    out = []
    for p in sorted(glob.glob(os.path.join(DATA, 'native_people', '*.json'))):
        s = json.load(open(p, encoding='utf-8'))
        out.append((os.path.basename(p)[:-5], s, rgb(s.get('color', '#8A5A3A'))))
    return out


def outlined(d, xy, text, f, fill):
    for ox, oy in ((-1, 0), (1, 0), (0, -1), (0, 1), (-1, -1), (1, 1)):
        d.text((xy[0] + ox, xy[1] + oy), text, font=f, fill=(0, 0, 0, 255))
    d.text(xy, text, font=f, fill=fill)


def place_labels(d, labels, f, fs):
    taken = []
    for _, x, z, text, fill in sorted(labels, key=lambda t: -t[0]):
        w = d.textlength(text, font=f)
        box = (x - w / 2, z - fs / 2, x + w / 2, z + fs / 2)
        if any(not (box[2] < b[0] or box[0] > b[2] or box[3] < b[1] or box[1] > b[3]) for b in taken):
            continue
        taken.append(box)
        outlined(d, (box[0], box[1]), text, f, fill)


def legend(d, img, title, rows, lf, cols=1):
    lh = lf.size + 6
    per = math.ceil(len(rows) / cols)
    colw = 230
    w, h = colw * cols + 20, lh * (per + 1) + 16
    x0, y0 = 8, img.height - h - 8
    d.rectangle((x0, y0, x0 + w, y0 + h), fill=(0, 0, 0, 190))
    d.text((x0 + 10, y0 + 6), title, font=lf, fill=(255, 225, 140, 255))
    for i, (text, c) in enumerate(rows):
        cx, cy = x0 + 10 + (i // per) * colw, y0 + 6 + lh * (1 + i % per)
        d.ellipse((cx, cy + 2, cx + lf.size, cy + 2 + lf.size), fill=c + (255,), outline=(255, 255, 255, 255))
        d.text((cx + lf.size + 8, cy), text, font=lf, fill=(255, 255, 255, 255))


def draw_resources(img, X0, Z0, bpp, title, fs, label_min):
    ov = Image.new('RGBA', img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    labels = []
    sets = resources()
    for key, name, c, deps in sets:
        for dp in deps:
            x, z = (bx(dp['lon']) - X0) / bpp, (bz(dp['lat']) - Z0) / bpp
            r = max(2.5, max(8, dp.get('radius_km', 30) * BPK) / bpp)
            if not (-r < x < img.width + r and -r < z < img.height + r):
                continue
            late = dp.get('discovered', 0) > PERIOD_END
            rim = (255, 205, 60, 255) if late else (255, 255, 255, 200)
            d.ellipse((x - r, z - r, x + r, z + r), fill=c + (120,), outline=rim, width=2 if r > 8 else 1)
            if dp.get('richness', 1) >= label_min and r > 4:
                labels.append((dp.get('richness', 1) * r, x, z, f"{name}: {dp['name']}", (255, 255, 255, 255)))
    img = Image.alpha_composite(img, ov)
    d = ImageDraw.Draw(img)
    place_labels(d, labels, font(fs), fs)
    rows = [(f'{name} ({len(deps)})', c) for _, name, c, deps in sets]
    rows.append(('gold rim: found after 1880', (255, 205, 60)))
    legend(d, img, title, rows, font(max(11, fs - 1)), cols=3 if img.height < 1500 else 2)
    return img


def draw_natives(img, X0, Z0, bpp, title, fs):
    ov = Image.new('RGBA', img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    vd = []
    labels = []
    styles = {}
    for key, s, c in peoples():
        styles.setdefault(s['style'], 0)
        styles[s['style']] += 1
        rk = s.get('radius_km', 100)
        rch = min(MAX_HOMELAND, max(1, round(rk * BPK / 16)))
        xs, zs = [], []
        for v in s['villages']:
            x, z = (bx(v['lon']) - X0) / bpp, (bz(v['lat']) - Z0) / bpp
            r = rch * 16 / bpp
            if not (-r < x < img.width + r and -r < z < img.height + r):
                continue
            d.ellipse((x - r, z - r, x + r, z + r), fill=c + (110,), outline=c + (255,), width=2 if r > 10 else 1)
            vd.append((x, z, v['name']))
            xs.append(x)
            zs.append(z)
        if xs:
            labels.append((rch * len(xs), sum(xs) / len(xs), sum(zs) / len(zs), s['name'], (255, 240, 200, 255)))
    img = Image.alpha_composite(img, ov)
    d = ImageDraw.Draw(img)
    for x, z, _ in vd:
        d.rectangle((x - 2, z - 2, x + 2, z + 2), fill=(20, 10, 0, 255), outline=(255, 255, 255, 255))
    place_labels(d, labels, font(fs), fs)
    n = sum(len(s['villages']) for _, s, _ in peoples())
    d.rectangle((8, 8, 470, 8 + fs * 3 + 14), fill=(0, 0, 0, 190))
    d.text((16, 12), title, font=font(fs + 1), fill=(255, 225, 140, 255))
    d.text((16, 14 + fs + 4), f'{len(peoples())} peoples, {n} villages; disc = homeland, square = village',
           font=font(fs - 1), fill=(255, 255, 255, 255))
    return img


def check(maskdir, out):
    """villages and deposit centres on open sea, by the sea mask the mod uses (world/SeaMask)"""
    m = Image.open(os.path.join(maskdir, 'seamask.png'))
    j = json.load(open(os.path.join(maskdir, 'seamask.json')))
    a = m.load()

    def sea(lon, lat):
        cx, cz = math.floor(bx(lon) / 16) - j['cx0'], math.floor(bz(lat) / 16) - j['cz0']
        return 0 <= cx < m.width and 0 <= cz < m.height and a[cx, cz] > 127

    lines = []
    for key, s, _ in peoples():
        for v in s['villages']:
            if sea(v['lon'], v['lat']):
                lines.append(f"village at sea: {s['name']} / {v['name']} ({v['lon']}, {v['lat']})")
    nd = 0
    for key, name, _, deps in resources():
        for dp in deps:
            nd += 1
            if sea(dp['lon'], dp['lat']) and key not in ('whaling', 'guano'):
                lines.append(f"deposit centre at sea: {name} / {dp['name']} ({dp['lon']}, {dp['lat']})")
    head = f'1:{R.SCALE} map: checked {sum(len(s["villages"]) for _, s, _ in peoples())} villages and {nd} deposits'
    open(out, 'w', encoding='utf-8').write(head + '\n' + '\n'.join(lines) + '\n')
    print(head, '-', len(lines), 'on open sea')


def main():
    tiles, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    meta = json.load(open(os.path.join(tiles, 'worldmap.json')))
    tag = f'1:{R.SCALE} map'
    if not NATIVES_ONLY:
        img, X0, Z0, bpp = base(tiles, meta, -180, 84, 180, -58, 6000)
        draw_resources(img, X0, Z0, bpp, f'Resources on the {tag}', 13, 2.2).convert('RGB').save(f'{out}/resources_world.png')
    img, X0, Z0, bpp = base(tiles, meta, -180, 84, 180, -58, 6000)
    draw_natives(img, X0, Z0, bpp, f'Native peoples on the {tag}', 13).convert('RGB').save(f'{out}/natives_world.png')
    for name, (lo0, la1, lo1, la0) in REGIONS.items():
        if not NATIVES_ONLY:
            img, X0, Z0, bpp = base(tiles, meta, lo0, la1, lo1, la0, 3200)
            draw_resources(img, X0, Z0, bpp, f'Resources: {name.replace("_", " ")}', 12, 1.0).convert('RGB') \
                .save(f'{out}/resources_{name}.png')
        img, X0, Z0, bpp = base(tiles, meta, lo0, la1, lo1, la0, 3200)
        draw_natives(img, X0, Z0, bpp, f'Native peoples: {name.replace("_", " ")}', 13).convert('RGB') \
            .save(f'{out}/natives_{name}.png')
        print('  ', name, flush=True)
    if len(sys.argv) > 3:
        check(sys.argv[3], f'{out}/placement_check.txt')
    print('written to', out)


if __name__ == '__main__':
    main()

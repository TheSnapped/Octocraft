"""Checks the native villages (tools/natives.py) against the 1:500 Earth map: open sea (the mod's sea mask), water
under the village (the world map tiles), and villages crowded closer than the native spacing.

    python tools/map/check_villages.py [maps dir] [--only <people id prefix>]...

[maps dir] holds seamask.png/.json and worldmap/ (export_seamask.py, export_worldmap.py; default
C:/Users/scorp/OctocraftMaps/1-500). Both map scales project the same longitude and latitude to the same real place
(world/MapScale), so one check on the finer 1:500 map covers 1:1000 too; a village must stand on land with land round
it (MARGIN_KM), so the coarser 1:1000 coast doesn't put it in the sea.
"""
import json
import math
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import natives  # noqa: E402

Image.MAX_IMAGE_PIXELS = None
K = 73728 / 360.0                     # 1:500 blocks per degree (MapScale.WIDTH_AT_500)
LAT = 1.000576
TILE, LEVEL = 512, 1                  # world map tiles: 512 px, level 1 = 2 blocks a pixel
MARGIN_KM = 4                         # land needed round a village (about two blocks at 1:1000)
NEAR_KM = 120                         # villages closer than this crowd each other (Tribes.NATIVE_SPACING at 1:1000)


def bx(lon):
    return lon * K


def bz(lat):
    return -lat * K * LAT


class Map:
    def __init__(self, d):
        self.d = d
        self.mask = Image.open(os.path.join(d, 'seamask.png')).load()
        self.meta = json.load(open(os.path.join(d, 'seamask.json')))
        self.tiles = {}

    def open_sea(self, lon, lat):
        cx, cz = math.floor(bx(lon) / 16) - self.meta['cx0'], math.floor(bz(lat) / 16) - self.meta['cz0']
        try:
            return self.mask[cx, cz] > 127
        except IndexError:
            return True

    def px(self, x, z):
        bpp = 2 ** LEVEL
        tx, tz = math.floor(x / (TILE * bpp)), math.floor(z / (TILE * bpp))
        key = (tx, tz)
        if key not in self.tiles:
            p = os.path.join(self.d, 'worldmap', f'z{LEVEL}', f'{tx}_{tz}.png')
            self.tiles[key] = Image.open(p).convert('RGB').load() if os.path.exists(p) else None
        t = self.tiles[key]
        if t is None:
            return (38, 97, 135)
        return t[int((x - tx * TILE * bpp) / bpp), int((z - tz * TILE * bpp) / bpp)]

    def water(self, lon, lat):
        r, g, b = self.px(bx(lon), bz(lat))
        return b > r + 40 and b > g + 20

    def wet_share(self, lon, lat, km):
        """share of water within km of the place"""
        blocks = km * 73728 / 40075.0
        n = w = 0
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if dx * dx + dz * dz > 9:
                    continue
                r, g, b = self.px(bx(lon) + dx * blocks / 3, bz(lat) + dz * blocks / 3)
                n += 1
                w += b > r + 40 and b > g + 20
        return w / n


def km(a, b):
    la1, la2 = math.radians(a[1]), math.radians(b[1])
    d = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin(math.radians(b[0] - a[0]) / 2) ** 2
    return 6371 * 2 * math.asin(math.sqrt(min(1, d)))


def main():
    args = [a for a in sys.argv[1:]]
    only = []
    while '--only' in args:
        i = args.index('--only')
        only.append(args[i + 1])
        del args[i:i + 2]
    d = args[0] if args else 'C:/Users/scorp/OctocraftMaps/1-500'
    m = Map(d)
    peoples = natives.all_peoples()
    allv = [(k, v[0], v[1], v[2]) for k, p in peoples.items() for v in p[3]]
    bad, wet, near = [], [], []
    for k, name, lon, lat in allv:
        if only and not any(k.startswith(o) for o in only):
            continue
        if m.open_sea(lon, lat):
            bad.append(f'  OPEN SEA  {k} / {name} ({lon}, {lat})')
        elif m.water(lon, lat):
            wet.append(f'  water     {k} / {name} ({lon}, {lat}): a lake or river (the village is built on the nearest dry ground)')
        elif m.wet_share(lon, lat, MARGIN_KM) > 0.3:
            wet.append(f'  coast     {k} / {name} ({lon}, {lat}): {m.wet_share(lon, lat, MARGIN_KM):.0%} water within {MARGIN_KM} km')
        for k2, name2, lon2, lat2 in allv:
            if (k2, name2) <= (k, name) and not only:
                continue
            if (k2, name2) == (k, name):
                continue
            dd = km((lon, lat), (lon2, lat2))
            if dd < NEAR_KM:
                near.append((dd, f'  {dd:5.0f} km  {k} / {name}  --  {k2} / {name2}'))
    print(f'{len(peoples)} peoples, {len(allv)} villages')
    print(f'{len(bad)} on open sea (must be moved):')
    print('\n'.join(bad))
    print(f'{len(wet)} on inland water or a coast (fine, but check):')
    print('\n'.join(wet))
    near.sort()
    print(f'{len(near)} pairs closer than {NEAR_KM} km:')
    print('\n'.join(t for _, t in near))


if __name__ == '__main__':
    main()

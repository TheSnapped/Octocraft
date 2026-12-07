"""Overhead preview rendered from the world's real blocks (what you'd see from above in game), with the edits:
modern grass-path roads and iron-bar borders removed, 1939 railways and roads drawn on.

usage: python preview_world.py <lon0> <lat0> <lon1> <lat1> <out.png> <zoom> <rail.json ...> --roads <roads.json ...>
Region files are pulled from the Earth zip into world/src as needed.
"""
import os
import sys
import zipfile
import numpy as np
from PIL import Image
from scipy import ndimage
import rasterize as R
from world112 import Region

ZIP = f'{R.EARTH_DIR}/{R.MAP_NAME}.zip'
SRC = os.path.join(os.path.dirname(__file__), 'world', 'src', 'earth', 'region')

DECOR = {0, 6, 31, 32, 37, 38, 39, 40, 50, 51, 59, 83, 101, 106, 111, 141, 142, 175, 207, 78}   # not "ground"
COLOURS = {
    1: (125, 125, 125), 2: (98, 142, 62), 3: (134, 96, 67), 4: (112, 112, 112), 7: (80, 80, 80),
    8: (52, 76, 170), 9: (52, 76, 170), 12: (214, 204, 156), 13: (126, 122, 120), 17: (100, 80, 50),
    18: (54, 96, 38), 24: (216, 203, 155), 49: (30, 25, 40), 79: (160, 190, 250), 80: (240, 248, 248),
    81: (90, 140, 50), 82: (160, 166, 180), 87: (110, 50, 50), 110: (110, 100, 110), 159: (160, 110, 80),
    161: (60, 100, 40), 162: (100, 80, 50), 172: (150, 92, 66), 174: (150, 180, 240), 179: (180, 100, 40),
    208: (150, 124, 70), 216: (220, 220, 220), 251: (205, 210, 211),
}


def region_file(rx, rz):
    p = os.path.join(SRC, f'r.{rx}.{rz}.mca')
    if not os.path.exists(p):
        with zipfile.ZipFile(ZIP) as z:
            name = f'earth/region/r.{rx}.{rz}.mca'
            if name not in z.namelist():
                return None
            z.extract(name, os.path.join(SRC, '..', '..'))
    return p


def ground(reg):
    """Top 'ground' block per column, skipping plants, snow layers and the iron-bar border fences."""
    gid = np.zeros((512, 512), np.uint8)
    gh = np.zeros((512, 512), np.int16)
    for (cx, cz), t in reg.chunks.items():
        ids, _ = Region.chunk_arrays(t)
        solid = ~np.isin(ids, list(DECOR))
        top = 255 - np.argmax(solid[::-1], axis=0)
        zz, xx = np.indices((16, 16))
        gid[cz * 16:cz * 16 + 16, cx * 16:cx * 16 + 16] = ids[top, zz, xx]
        gh[cz * 16:cz * 16 + 16, cx * 16:cx * 16 + 16] = top
    return gid, gh


def strip_paths(gid):
    """Modern roads (grass path) -> the most common ground block around them."""
    path = gid == 208
    if not path.any():
        return gid
    fill = gid.copy()
    fill[path] = 0
    # nearest non-path cell's block
    _, (iz, ix) = ndimage.distance_transform_edt(path, return_indices=True)
    out = gid.copy()
    out[path] = fill[iz[path], ix[path]]
    return out


def main():
    lon0, lat0, lon1, lat1 = map(float, sys.argv[1:5])
    out, zoom = sys.argv[5], int(sys.argv[6])
    rest = sys.argv[7:]
    rails = rest[:rest.index('--roads')] if '--roads' in rest else rest
    roads = rest[rest.index('--roads') + 1:] if '--roads' in rest else []

    x0, z0 = map(int, R.project(lon0, lat1))
    x1, z1 = map(int, R.project(lon1, lat0))
    w, h = x1 - x0, z1 - z0
    gid = np.zeros((h, w), np.uint8)
    gh = np.zeros((h, w), np.int16)
    for rz in range(z0 // 512, (z1 - 1) // 512 + 1):
        for rx in range(x0 // 512, (x1 - 1) // 512 + 1):
            p = region_file(rx, rz)
            if not p:
                continue
            a, b = ground(Region(p))
            bx, bz = rx * 512, rz * 512
            sx0, sz0 = max(x0, bx), max(z0, bz)
            sx1, sz1 = min(x1, bx + 512), min(z1, bz + 512)
            gid[sz0 - z0:sz1 - z0, sx0 - x0:sx1 - x0] = a[sz0 - bz:sz1 - bz, sx0 - bx:sx1 - bx]
            gh[sz0 - z0:sz1 - z0, sx0 - x0:sx1 - x0] = b[sz0 - bz:sz1 - bz, sx0 - bx:sx1 - bx]
    gid = strip_paths(gid)

    c = R.Canvas(x0, z0, w, h)
    for p in roads:
        for way in R.load_ways(p):
            if R.road_class(way['tags']) == 'main':
                c.polyline('road_main', way['geometry'])
    for p in rails:
        for way in R.load_ways(p):
            cls = R.rail_class(way['tags'])
            if cls:
                c.polyline('rail_' + cls, way['geometry'])
    grid = c.render()
    water = np.isin(gid, (8, 9))
    grid[water & (grid != 255)] = 255          # no tracks drawn over open water (bridges come later)

    lut = np.full((256, 3), 150, np.uint8)
    for k, v in COLOURS.items():
        lut[k] = v
    img = lut[gid].astype(float)
    # hill shading from the NW
    hs = np.clip(1 + (np.roll(gh, 1, 0) - gh + np.roll(gh, 1, 1) - gh) * -0.06, 0.75, 1.2)
    img *= hs[..., None]
    pal = np.array([R.BLOCKS[n][1] for n in R.NAMES], float)
    m = grid != 255
    img[m] = pal[grid[m]]
    im = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    if zoom > 1:
        im = im.resize((im.width * zoom, im.height * zoom), Image.NEAREST)
    im.save(out)
    print(f'{out}: {w}x{h} blocks, zoom {zoom}')


if __name__ == '__main__':
    main()

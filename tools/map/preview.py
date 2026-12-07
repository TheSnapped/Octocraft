"""Fast overhead preview for big areas: the map's own top-down PNG (1 px per block) with the modern brown
roads and today's national borders stripped and the 1939 network drawn on. For exact block-level close-ups use preview_world.py.

usage: python preview.py <lon0> <lat0> <lon1> <lat1> <out.png> <zoom> [--data <dir>] [--files a.json b.json ...]
"""
import glob
import os
import sys
import numpy as np
from PIL import Image
from scipy import ndimage
import rasterize as R
import sites

Image.MAX_IMAGE_PIXELS = None
MAP_PNG = f'{R.EARTH_DIR}/{R.MAP_NAME}.png'
OFF_X, OFF_Z = R.per_km(21504), R.per_km(10752)   # png pixel = block + offset (half the map size)
PATH_RGB = [(121, 101, 57), (150, 125, 71), (98, 82, 46)]   # grass-path roads as WorldPainter drew them
# iron-bar fences = today's national borders (checked 2026-12-06: these greys only occur on borders)
BORDER_RGB = [(110, 108, 106), (89, 87, 85), (72, 70, 69)]


def build(c, files):
    """Rasterise every wanted way. Short closed sections that share a name/ref with a main line are old alignments
    of that line (replaced bridges, e.g. Storstrom 1937) and are drawn as main line, decided after the pass."""
    main_keys, old_alignments = set(), []
    for p in files:
        for w in R.load_ways(p):
            t = w['tags']
            if 'highway' in t:
                cls = R.road_class(t)
                if cls:
                    c.polyline('road_main' if cls == 'main' else cls, w['geometry'])
            elif 'railway' in t:
                cls = R.rail_class(t, w['geometry'])
                if cls == 'main':
                    main_keys.update(R.line_keys(t))
                elif cls == 'closed' and R.line_keys(t) and R.way_blocks(w['geometry']) <= R.MAX_REALIGNMENT:
                    old_alignments.append((R.line_keys(t), w['geometry']))
                    continue
                if cls:
                    c.polyline('rail_' + cls, w['geometry'])
    for keys, geom in old_alignments:
        c.polyline('rail_main' if keys & main_keys else 'rail_closed', geom)


def main():
    lon0, lat0, lon1, lat1 = map(float, sys.argv[1:5])
    out, zoom = sys.argv[5], int(sys.argv[6])
    args = sys.argv[7:]
    files = []
    if '--data' in args:
        files += sorted(glob.glob(os.path.join(args[args.index('--data') + 1], '*_*_*.json')))
    if '--files' in args:
        files += args[args.index('--files') + 1:]

    x0, z0 = map(int, R.project(lon0, lat1))
    x1, z1 = map(int, R.project(lon1, lat0))
    c = R.Canvas(x0, z0, x1 - x0, z1 - z0)
    build(c, files)

    base = np.array(Image.open(MAP_PNG).crop((x0 + OFF_X, z0 + OFF_Z, x1 + OFF_X, z1 + OFF_Z)).convert('RGB'))
    path = np.zeros(base.shape[:2], bool)
    for rgb in PATH_RGB + BORDER_RGB:
        path |= (base == rgb).all(axis=2)
    if path.any():
        _, (iz, ix) = ndimage.distance_transform_edt(path, return_indices=True)
        base[path] = base[iz[path], ix[path]]
    b = base.astype(int)
    water = (b[..., 2] > b[..., 0] + 40) & (b[..., 2] > b[..., 1] + 20)
    grid = c.render(water=water)              # bridges over short crossings, nothing else on water
    if '--no-sites' not in args:
        sites.stamp_all(grid, water, x0, z0)   # major 1940s ports and airfields

    pal = np.array([R.BLOCKS[n][1] for n in R.NAMES], np.uint8)
    m = grid != 255
    base[m] = pal[grid[m]]
    img = Image.fromarray(base)
    if zoom > 1:
        img = img.resize((img.width * zoom, img.height * zoom), Image.NEAREST)
    img.save(out)
    print(f'{out}: {c.w}x{c.h} blocks, {len(files)} files, zoom {zoom}, {c.bridges} bridges')


if __name__ == '__main__':
    main()

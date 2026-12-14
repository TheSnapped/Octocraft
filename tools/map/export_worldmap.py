"""Cut the Earth map's top-down PNG (1 px per block) into a Dynmap-style tile pyramid for the in-game world map.

Zoom level z: one pixel = 2^z blocks, tiles are 512x512 px, so a level-0 tile is exactly one region (r.X.Z) and its
file is z0/X_Z.png with X, Z the region coordinates. Higher levels are 2x2 merges of the level below. Today's roads
(grass path) and national borders (iron bars) are painted out, as in the world itself.

usage: python export_worldmap.py <out dir> [max level, default 6 at 1:1000, 7 at 1:500]
The PNG is read through pyvips a tile at a time (the 1:500 one is 74752 x 37888 px, 11 GB unpacked).
writes <out>/z<level>/<x>_<z>.png and <out>/worldmap.json
"""
import json
import os
import sys
import numpy as np
from PIL import Image
from scipy import ndimage
import rasterize as R
from preview import PATH_RGB, BORDER_RGB, OFF_X, OFF_Z, MAP_PNG

Image.MAX_IMAGE_PIXELS = None
TILE = 512


def clean(a):
    """paint out grass-path roads and border fences with the nearest other colour"""
    rgb = a[..., :3]
    bad = np.zeros(a.shape[:2], bool)
    for c in PATH_RGB + BORDER_RGB:
        bad |= (rgb == c).all(axis=2)
    if bad.any() and not bad.all():
        _, (iz, ix) = ndimage.distance_transform_edt(bad, return_indices=True)
        a[bad] = a[iz[bad], ix[bad]]
    return a


def main():
    out = sys.argv[1]
    top = int(sys.argv[2]) if len(sys.argv) > 2 else (7 if R.SCALE == 500 else 6)
    print('loading', MAP_PNG, flush=True)
    import pyvips
    im = pyvips.Image.new_from_file(MAP_PNG, access='random')     # decoded once to a temp file, then cut
    if im.bands == 4:
        im = im.flatten(background=[25, 30, 60])
    W, H = im.width, im.height
    rx0, rz0 = -OFF_X // TILE, -OFF_Z // TILE                 # region of the image's top-left corner
    nx, nz = W // TILE, H // TILE
    os.makedirs(f'{out}/z0', exist_ok=True)
    print(f'{W}x{H} px, {nx}x{nz} level-0 tiles', flush=True)
    for j in range(nz):
        for i in range(nx):
            a = np.ndarray(buffer=im.crop(i * TILE, j * TILE, TILE, TILE).write_to_memory(), dtype=np.uint8,
                           shape=(TILE, TILE, 3)).copy()
            Image.fromarray(clean(a)).save(f'{out}/z0/{rx0 + i}_{rz0 + j}.png', optimize=False, compress_level=6)
        print(f'  z0 row {j + 1}/{nz}', flush=True)
    del im
    # pyramid: tile (x, z) at level L covers tiles (2x..2x+1, 2z..2z+1) of level L-1
    for L in range(1, top + 1):
        os.makedirs(f'{out}/z{L}', exist_ok=True)
        prev = {}
        for f in os.listdir(f'{out}/z{L - 1}'):
            x, z = map(int, f[:-4].split('_'))
            prev.setdefault((x >> 1, z >> 1), []).append((x, z))
        for (X, Z), kids in prev.items():
            canvas = Image.new('RGB', (TILE * 2, TILE * 2), (25, 30, 60))
            for x, z in kids:
                canvas.paste(Image.open(f'{out}/z{L - 1}/{x}_{z}.png'), ((x - 2 * X) * TILE, (z - 2 * Z) * TILE))
            canvas.resize((TILE, TILE), Image.BOX).save(f'{out}/z{L}/{X}_{Z}.png', compress_level=6)
        print(f'  z{L}: {len(prev)} tiles', flush=True)
    json.dump({'tile': TILE, 'levels': top + 1, 'x0': rx0 * TILE, 'z0': rz0 * TILE, 'x1': (rx0 + nx) * TILE,
               'z1': (rz0 + nz) * TILE, 'scale': R.SCALE, 'source': os.path.basename(MAP_PNG)},
              open(f'{out}/worldmap.json', 'w'), indent=2)
    print('done', flush=True)


if __name__ == '__main__':
    main()

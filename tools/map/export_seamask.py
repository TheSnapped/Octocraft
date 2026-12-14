"""Open-sea mask for the mod (config/octocraft/seamask.png + seamask.json): one pixel per chunk, white = open sea.
A chunk is sea when all its 256 blocks are water on the Earth map and its body of water is at least MIN_SEA chunks
(so lakes and small inland seas stay claimable land; the Caspian and Black Sea count as sea).

usage: python export_seamask.py <out dir>
"""
import json
import sys
import numpy as np
from PIL import Image
from scipy import ndimage
from preview import OFF_X, OFF_Z, MAP_PNG

Image.MAX_IMAGE_PIXELS = None
MIN_SEA = 1000


def main():
    out = sys.argv[1]
    import pyvips
    im = pyvips.Image.new_from_file(MAP_PNG, access='random')
    if im.bands == 4:
        im = im.flatten(background=[25, 30, 60])
    W, H = im.width, im.height
    cw, ch = W // 16, H // 16
    water = np.zeros((ch, cw), bool)
    for j in range(0, ch, 64):                       # strips of 64 chunk rows (1024 px) to bound memory
        rows = min(64, ch - j)
        a = np.ndarray(buffer=im.crop(0, j * 16, cw * 16, rows * 16).write_to_memory(), dtype=np.uint8,
                       shape=(rows * 16, cw * 16, 3)).astype(np.int16)
        wet = (a[..., 2] > a[..., 0] + 40) & (a[..., 2] > a[..., 1] + 20)
        water[j:j + rows] = wet.reshape(rows, 16, cw, 16).all(axis=(1, 3))
        print(f'  rows {j + rows}/{ch}', flush=True)
    lab, n = ndimage.label(water)
    size = np.bincount(lab.ravel())
    size[0] = 0
    sea = size[lab] >= MIN_SEA
    Image.fromarray((sea * 255).astype(np.uint8), 'L').save(f'{out}/seamask.png')
    json.dump({'cx0': -OFF_X // 16, 'cz0': -OFF_Z // 16, 'min_sea_chunks': MIN_SEA}, open(f'{out}/seamask.json', 'w'))
    print(f'{cw}x{ch} chunks, {int(sea.sum())} open sea, {int((water & ~sea).sum())} lake chunks kept as land')


if __name__ == '__main__':
    main()

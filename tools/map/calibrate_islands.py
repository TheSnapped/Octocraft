"""Measure the Earth map's projection from isolated islands: find each island's land body near its expected place on the
world map tiles (export_worldmap.py, z0) and fit x = K * lon + b, z = -K_lat * lat + c to the centres.

    python calibrate_islands.py <tiles dir> <out.json>

Check every line: a window that catches a bigger neighbour (Oahu/Kauai/Hawaii, Madeira) gives a wrong centre; leave
those out of the fit (2026-12-13, 1:500: 19 good islands, K = 204.80 -> 73728 blocks round, rms 9 blocks).
"""
import sys, os, json
import numpy as np
from PIL import Image
from scipy import ndimage
tiles = sys.argv[1]; T = 512
import rasterize as R
K = R.K; LAT = R.LAT_SCALE
ISL = {  # name: (lon, lat) of the island's centre
 'Upolu': (-171.75, -13.92), "Savai'i": (-172.40, -13.62), 'Rarotonga': (-159.78, -21.23), 'Oahu': (-157.98, 21.46),
 'Kauai': (-159.53, 22.06), 'Hawaii': (-155.52, 19.59), 'Easter Island': (-109.36, -27.12), 'Bermuda': (-64.76, 32.31),
 'Madeira': (-16.97, 32.75), 'Mauritius': (57.57, -20.28), 'Reunion': (55.53, -21.12), 'Guam': (144.79, 13.44),
 'St Helena': (-5.71, -15.96), 'Ascension': (-14.36, -7.94), 'Gran Canaria': (-15.60, 27.96), 'Tenerife': (-16.62, 28.27),
 'Rodrigues': (63.42, -19.72), 'Lord Howe': (159.08, -31.55), 'Norfolk Island': (167.95, -29.03), 'Viti Levu': (178.05, -17.80),
 'Tongatapu': (-175.20, -21.18), 'Socotra': (53.85, 12.48), 'Cyprus': (33.20, 35.05), 'Jamaica': (-77.30, 18.11),
 'Sao Miguel': (-25.47, 37.78), 'Iceland': (-18.6, 64.96), 'Mallorca': (2.98, 39.61), 'Kerguelen': (69.35, -49.35),
}
cache = {}
def tile(tx, tz):
    k = (tx, tz)
    if k not in cache:
        p = os.path.join(tiles, 'z0', f'{tx}_{tz}.png')
        cache[k] = np.array(Image.open(p).convert('RGB')).astype(np.int16) if os.path.exists(p) else None
    return cache[k]
def window(x, z, h):
    out = np.zeros((2 * h, 2 * h, 3), np.int16); out[..., 2] = 255
    for tz in range((z - h) // T, (z + h) // T + 1):
        for tx in range((x - h) // T, (x + h) // T + 1):
            a = tile(tx, tz)
            if a is None: continue
            x0, z0 = tx * T, tz * T
            ax0, az0 = max(x0, x - h), max(z0, z - h); ax1, az1 = min(x0 + T, x + h), min(z0 + T, z + h)
            out[az0 - (z - h):az1 - (z - h), ax0 - (x - h):ax1 - (x - h)] = a[az0 - z0:az1 - z0, ax0 - x0:ax1 - x0]
    return out
rows = []
for n, (lon, lat) in ISL.items():
    x, z = int(lon * K), int(-lat * K * LAT)
    h = 900 if n != 'Iceland' else 1400
    a = window(x, z, h)
    water = (a[..., 2] > a[..., 0] + 25) & (a[..., 2] > a[..., 1] + 10)
    lab, k = ndimage.label(~water)
    if k == 0: print(n, 'no land'); continue
    size = ndimage.sum(np.ones_like(lab), lab, range(1, k + 1))
    cent = ndimage.center_of_mass(np.ones_like(lab), lab, range(1, k + 1))
    # the biggest land body within the window that doesn't touch the window edge
    best = None
    for i in np.argsort(-size):
        sl = ndimage.find_objects((lab == i + 1).astype(int))[0]
        if sl[0].start == 0 or sl[1].start == 0 or sl[0].stop == 2 * h or sl[1].stop == 2 * h: continue
        best = i; break
    if best is None or size[best] < 30: print(n, 'none'); continue
    cz_, cx_ = cent[best]
    mx, mz = x - h + cx_, z - h + cz_
    rows.append((n, lon, lat, mx, mz, size[best]))
    print(f'{n:15s} lon {lon:8.2f} lat {lat:7.2f}  found at x {mx:9.1f} z {mz:9.1f}  dx {mx - lon * K:7.1f} dz {mz + lat * K * LAT:7.1f}  ({int(size[best])} blocks)')
A = np.array([[r[1], 1] for r in rows]); bx_ = np.array([r[3] for r in rows])
Bz = np.array([[r[2], 1] for r in rows]); bz_ = np.array([r[4] for r in rows])
(kx, ox), *_ = np.linalg.lstsq(A, bx_, rcond=None); (kz, oz), *_ = np.linalg.lstsq(Bz, bz_, rcond=None)
print(f'fit: x = {kx:.4f} * lon + {ox:.1f}   z = {kz:.4f} * lat + {oz:.1f}   width = {kx * 360:.0f}  lat scale = {-kz / kx:.5f}')
rx = bx_ - (kx * A[:, 0] + ox); rz = bz_ - (kz * Bz[:, 0] + oz)
for r, ex, ez in zip(rows, rx, rz): print(f'   resid {r[0]:15s} {ex:7.1f} {ez:7.1f}')
json.dump({'kx': kx, 'ox': ox, 'kz': kz, 'oz': oz}, open(sys.argv[2], 'w'))

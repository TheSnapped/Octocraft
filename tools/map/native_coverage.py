"""How much of the land outside Europe the native homelands cover, and how much is left for the players' towns, at
1:1000 and 1:500 (the numbers in docs/NATIVES.md).

    python tools/map/native_coverage.py [maps dir]

Land is the 1:500 sea mask's (export_seamask.py; not open sea), sampled at every chunk's centre by longitude and
latitude, so both scales see the same coast. Per scale, as world/Tribes and world/MapScale place them:
  * homeland: chunks inside a village's homeland circle (radius_km in chunks, capped at MAX_HOMELAND_CHUNKS * blocks/km);
  * near a village: chunks within minChunksBetweenTowns (13, Chebyshev) of a village's place, where no player town may
    stand once the village is built (a player's town there is too close; settling in a homeland is allowed and means war).
Europe (not counted): west of 45E north of 35N, and west of the Urals (60E) north of 45N. Antarctica is left out.
"""
import json
import math
import os
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import natives  # noqa: E402

Image.MAX_IMAGE_PIXELS = None
WIDTH = {1000: 43008, 500: 73728}
LAT = {1000: 1.005, 500: 1.000576}
MAX_HOMELAND, MIN_TOWNS = 10, 13


def europe(lon, lat):
    return ((lon < 45) & (lat > 35) & (lon > -30)) | ((lon < 60) & (lat > 45) & (lon > -30))


def main():
    d = sys.argv[1] if len(sys.argv) > 1 else 'C:/Users/scorp/OctocraftMaps/1-500'
    mask = np.array(Image.open(os.path.join(d, 'seamask.png'))) > 127
    meta = json.load(open(os.path.join(d, 'seamask.json')))
    peoples = natives.all_peoples()
    regions = {'outside Europe': None, 'India (60-98E, 5-37N)': (60, 98, 5, 37), 'Africa': (-20, 55, -36, 38),
               'the Americas': (-170, -30, -57, 75)}
    out = {}
    for scale in (1000, 500):
        K = WIDTH[scale] / 360.0
        bpk = WIDTH[scale] / 43008
        # the chunk grid of the whole map at this scale
        cx0, cx1 = int(-180 * K) // 16, int(180 * K) // 16
        cz0, cz1 = int(-84 * K * LAT[scale]) // 16, int(60 * K * LAT[scale]) // 16
        xs = np.arange(cx0, cx1)
        zs = np.arange(cz0, cz1)
        lon = (xs * 16 + 8) / K
        lat = -(zs * 16 + 8) / (K * LAT[scale])
        LON, LATg = np.meshgrid(lon, lat)
        # land by the 1:500 mask at the same place
        mx = np.floor(LON * (73728 / 360.0) / 16).astype(int) - meta['cx0']
        mz = np.floor(-LATg * (73728 / 360.0) * 1.000576 / 16).astype(int) - meta['cz0']
        inside = (mx >= 0) & (mx < mask.shape[1]) & (mz >= 0) & (mz < mask.shape[0])
        land = np.zeros(LON.shape, bool)
        land[inside] = ~mask[mz[inside], mx[inside]]
        land &= LATg > -60
        land &= ~europe(LON, LATg)
        home = np.zeros(LON.shape, bool)
        near = np.zeros(LON.shape, bool)
        circles = homeland_chunks = 0
        for k, (name, style, col, vs, km) in peoples.items():
            r = min(round(MAX_HOMELAND * bpk), max(1, round(km * bpk / 16)))
            for v in vs:
                vx, vz = math.floor(v[1] * K / 16), math.floor(-v[2] * K * LAT[scale] / 16)
                i, j = vz - cz0, vx - cx0
                circles += 1
                for dz in range(-r, r + 1):
                    for dx in range(-r, r + 1):
                        if dx * dx + dz * dz <= r * r + r and 0 <= i + dz < home.shape[0] and 0 <= j + dx < home.shape[1]:
                            home[i + dz, j + dx] = True
                            homeland_chunks += 1
                near[max(0, i - MIN_TOWNS + 1):i + MIN_TOWNS, max(0, j - MIN_TOWNS + 1):j + MIN_TOWNS] = True
        rows = {}
        for rname, box in regions.items():
            sel = land.copy()
            if box:
                sel &= (LON >= box[0]) & (LON <= box[1]) & (LATg >= box[2]) & (LATg <= box[3])
            n = int(sel.sum())
            rows[rname] = (n, (home & sel).sum() / n, (near & sel).sum() / n, ((home | near) & sel).sum() / n)
        out[scale] = (rows, circles, homeland_chunks)
        print(f'1:{scale}: {circles} homeland circles, {homeland_chunks} homeland chunks (with overlaps)')
        for rname, (n, h, nr, both) in rows.items():
            print(f'  {rname}: {n} land chunks; homelands {h:.1%}; within {MIN_TOWNS} chunks of a village {nr:.1%}; '
                  f'free of both {1 - both:.1%}')
    return out


if __name__ == '__main__':
    main()

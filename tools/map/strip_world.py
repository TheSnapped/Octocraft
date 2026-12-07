"""Clean copy of the Earth world: every region extracted from the Earth zip (the zip is never changed), today's roads
(grass path -> the nearest other ground block) and national borders (iron bars -> air) removed everywhere, nothing
added. Regions without either are left byte-for-byte as extracted.

usage: python strip_world.py <world dir> [--name "Level name"] [--spawn lon lat]
"""
import os
import sys
import time
import zipfile
import numpy as np
import nbtlib
from scipy import ndimage
import rasterize as R
from apply_world import ZIP, PATH, BARS, read_region, write_region, unpack, pack, ground


def main():
    a = sys.argv[1:]
    world = a[0]
    reg_dir = os.path.join(world, 'region')
    os.makedirs(reg_dir, exist_ok=True)
    zf = zipfile.ZipFile(ZIP)
    names = [n for n in zf.namelist() if n.startswith('earth/region/') and n.endswith('.mca')]
    print(f'{len(names)} regions', flush=True)
    t0 = time.time()
    changed = 0
    for k, n in enumerate(names):
        dst = os.path.join(reg_dir, os.path.basename(n))
        raw = zf.read(n)
        with open(dst, 'wb') as f:
            f.write(raw)
        # quick skip: no grass path / iron bars ids in the decompressed chunks is checked per chunk below
        chunks = read_region(dst)
        gid = np.zeros((512, 512), np.uint16)
        gh = np.zeros((512, 512), np.int16)
        arrays = {}
        dirty = False
        for (cx, cz), t in chunks.items():
            ids, dat = unpack(t)
            has = (ids == BARS).any() or (ids == PATH).any()
            arrays[(cx, cz)] = (ids, dat, has)
            top = ground(ids)
            zz, xx = np.indices((16, 16))
            gid[cz * 16:cz * 16 + 16, cx * 16:cx * 16 + 16] = ids[top, zz, xx]
            gh[cz * 16:cz * 16 + 16, cx * 16:cx * 16 + 16] = top
            dirty |= has
        if dirty:
            path = gid == PATH
            if path.any() and not path.all():
                _, (iz, ix) = ndimage.distance_transform_edt(path, return_indices=True)
            for (cx, cz), (ids, dat, has) in arrays.items():
                if not has:
                    continue
                bars = ids == BARS
                ids[bars] = 0
                dat[bars] = 0
                ps = path[cz * 16:cz * 16 + 16, cx * 16:cx * 16 + 16]
                if ps.any() and not path.all():
                    for z, x in zip(*np.nonzero(ps)):
                        h = gh[cz * 16 + z, cx * 16 + x]
                        if ids[h, z, x] == PATH:
                            ids[h, z, x] = gid[iz[cz * 16 + z, cx * 16 + x], ix[cz * 16 + z, cx * 16 + x]]
                            dat[h, z, x] = 0
                pack(chunks[(cx, cz)], ids, dat)
            write_region(dst, chunks)
            changed += 1
        if k % 50 == 0:
            print(f'  {k + 1}/{len(names)} regions, {changed} cleaned ({time.time() - t0:.0f}s)', flush=True)

    lvl = os.path.join(world, 'level.dat')
    with open(lvl, 'wb') as f:
        f.write(zf.read('earth/level.dat'))
    f = nbtlib.load(lvl)
    d = f['Data']
    if '--name' in a:
        d['LevelName'] = nbtlib.String(a[a.index('--name') + 1])
    if '--spawn' in a:
        i = a.index('--spawn')
        sx, sz = map(int, R.project(float(a[i + 1]), float(a[i + 2])))
        d['SpawnX'], d['SpawnZ'] = nbtlib.Int(sx), nbtlib.Int(sz)
        d['SpawnY'] = nbtlib.Int(120)
    f.save()
    print(f'done: {changed} of {len(names)} regions cleaned in {time.time() - t0:.0f}s', flush=True)


if __name__ == '__main__':
    main()

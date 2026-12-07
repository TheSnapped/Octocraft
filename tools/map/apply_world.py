"""Write the 1939 network (railways, roads, Autobahn, bridges) and the 1940s ports and airfields into a copy of the
1.12 Earth world, and remove today's roads (grass path) and national borders (iron bars). Minecraft 1.21.1 upgrades
the world when it is opened (lighting and heightmaps are recomputed then).

usage: python apply_world.py <lon0> <lat0> <lon1> <lat1> <world dir> [--extract-all] [--spawn lon lat]
                             [--name "Level name"] --files a.json b.json ...

--extract-all copies every region of the Earth zip into <world dir> first (the original zip is never changed);
otherwise only the regions inside the box are extracted (if missing). Edited regions are rewritten in place.
"""
import io
import gzip
import os
import struct
import sys
import time
import zipfile
import zlib
import numpy as np
import nbtlib
from nbtlib import ByteArray, Compound, Byte, List
from scipy import ndimage
import rasterize as R
import sites
from preview import build

ZIP = f'{R.EARTH_DIR}/{R.MAP_NAME}.zip'
DECOR = {0, 6, 31, 32, 37, 38, 39, 40, 50, 51, 59, 83, 101, 106, 111, 141, 142, 175, 207, 78}   # not "ground"
WATER = (8, 9)
PATH, BARS = 208, 101
SLEEPER = R.BLOCKS['sleeper'][0]
DECK = R.BLOCKS['deck'][0]
TRAPDOOR = (167, 0)                      # iron trapdoor, bottom half, closed: a flat rail
WALL = (139, 0)                          # cobblestone wall


# ---------------------------------------------------------------- region file io ---------------------------------
def read_region(path):
    raw = open(path, 'rb').read()
    chunks = {}
    for i in range(1024):
        off = struct.unpack('>I', raw[i * 4:i * 4 + 4])[0]
        sec = off >> 8
        if not sec:
            continue
        ln = struct.unpack('>I', raw[sec * 4096:sec * 4096 + 4])[0]
        comp = raw[sec * 4096 + 4]
        data = raw[sec * 4096 + 5:sec * 4096 + 4 + ln]
        data = zlib.decompress(data) if comp == 2 else gzip.decompress(data)
        chunks[(i % 32, i // 32)] = nbtlib.File.parse(io.BytesIO(data))
    return chunks


def write_region(path, chunks):
    header = bytearray(8192)
    body = bytearray()
    now = int(time.time())
    for (cx, cz), t in chunks.items():
        buf = io.BytesIO()
        t.write(buf)
        data = zlib.compress(buf.getvalue())
        blob = struct.pack('>I', len(data) + 1) + b'\x02' + data
        blob += b'\x00' * (-len(blob) % 4096)
        sec = 2 + len(body) // 4096
        n = len(blob) // 4096
        i = cz * 32 + cx
        struct.pack_into('>I', header, i * 4, (sec << 8) | n)
        struct.pack_into('>I', header, 4096 + i * 4, now)
        body += blob
    tmp = path + '.tmp'
    with open(tmp, 'wb') as f:
        f.write(header)
        f.write(body)
    os.replace(tmp, path)


def unpack(t):
    """-> ids[y, z, x] uint16, data[y, z, x] uint8 over the full 256 height"""
    ids = np.zeros((256, 16, 16), np.uint16)
    dat = np.zeros((256, 16, 16), np.uint8)
    for s in t['Level']['Sections']:
        y = int(s['Y'])
        b = np.frombuffer(np.asarray(s['Blocks'], dtype=np.int8).tobytes(), np.uint8).astype(np.uint16)
        if 'Add' in s:
            a = np.frombuffer(np.asarray(s['Add'], dtype=np.int8).tobytes(), np.uint8)
            hi = np.empty(4096, np.uint16)
            hi[0::2] = a & 15
            hi[1::2] = a >> 4
            b = b | (hi << 8)
        d = np.frombuffer(np.asarray(s['Data'], dtype=np.int8).tobytes(), np.uint8)
        nib = np.empty(4096, np.uint8)
        nib[0::2] = d & 15
        nib[1::2] = d >> 4
        ids[y * 16:y * 16 + 16] = b.reshape(16, 16, 16)
        dat[y * 16:y * 16 + 16] = nib.reshape(16, 16, 16)
    return ids, dat


def _nibbles(v):
    v = v.ravel()
    return (v[0::2] | (v[1::2] << 4)).astype(np.uint8)


def pack(t, ids, dat):
    old = {int(s['Y']): s for s in t['Level']['Sections']}
    secs = []
    for y in range(16):
        b = ids[y * 16:y * 16 + 16]
        if not b.any() and y not in old:
            continue
        s = old.get(y) or Compound({'Y': Byte(y),
                                    'SkyLight': ByteArray(np.full(2048, -1, np.int8)),
                                    'BlockLight': ByteArray(np.zeros(2048, np.int8))})
        s['Blocks'] = ByteArray((b & 255).astype(np.uint8).ravel().view(np.int8))
        s['Data'] = ByteArray(_nibbles(dat[y * 16:y * 16 + 16]).view(np.int8))
        if (b > 255).any():
            s['Add'] = ByteArray(_nibbles((b >> 8).astype(np.uint8)).view(np.int8))
        elif 'Add' in s:
            del s['Add']
        secs.append(s)
    t['Level']['Sections'] = List[Compound](secs)


def ground(ids):
    """top ground block height per column [z, x] (plants, snow layers, border bars skipped; water counts)"""
    solid = ~np.isin(ids, list(DECOR))
    top = 255 - np.argmax(solid[::-1], axis=0)
    return top


# ---------------------------------------------------------------- main -------------------------------------------
def region_path(world, rx, rz):
    return os.path.join(world, 'region', f'r.{rx}.{rz}.mca')


def main():
    a = sys.argv[1:]
    lon0, lat0, lon1, lat1 = map(float, a[:4])
    world = a[4]
    files = a[a.index('--files') + 1:] if '--files' in a else []
    os.makedirs(os.path.join(world, 'region'), exist_ok=True)

    zf = zipfile.ZipFile(ZIP)
    if '--extract-all' in a:
        names = [n for n in zf.namelist() if n.startswith('earth/region/') and n.endswith('.mca')]
        print(f'extracting {len(names)} regions ...', flush=True)
        for n in names:
            dst = os.path.join(world, 'region', os.path.basename(n))
            if not os.path.exists(dst):
                with zf.open(n) as src, open(dst, 'wb') as out:
                    while chunk := src.read(1 << 22):
                        out.write(chunk)

    # region-aligned box
    x0, z0 = map(int, R.project(lon0, lat1))
    x1, z1 = map(int, R.project(lon1, lat0))
    rx0, rz0, rx1, rz1 = x0 // 512, z0 // 512, (x1 - 1) // 512, (z1 - 1) // 512
    X0, Z0 = rx0 * 512, rz0 * 512
    W, H = (rx1 - rx0 + 1) * 512, (rz1 - rz0 + 1) * 512
    regions = []
    for rz in range(rz0, rz1 + 1):
        for rx in range(rx0, rx1 + 1):
            p = region_path(world, rx, rz)
            if not os.path.exists(p):
                n = f'earth/region/r.{rx}.{rz}.mca'
                if n not in zf.namelist():
                    continue
                with zf.open(n) as src, open(p, 'wb') as out:
                    out.write(src.read())
            regions.append((rx, rz, p))
    print(f'{len(regions)} regions in the box ({W}x{H} blocks)', flush=True)

    # pass 1: ground ids/heights for the whole box (water mask, heights)
    gid = np.zeros((H, W), np.uint16)
    gh = np.zeros((H, W), np.int16)
    t0 = time.time()
    for k, (rx, rz, p) in enumerate(regions):
        for (cx, cz), t in read_region(p).items():
            ids, _ = unpack(t)
            top = ground(ids)
            zz, xx = np.indices((16, 16))
            oz, ox = (rz - rz0) * 512 + cz * 16, (rx - rx0) * 512 + cx * 16
            gid[oz:oz + 16, ox:ox + 16] = ids[top, zz, xx]
            gh[oz:oz + 16, ox:ox + 16] = top
        if k % 10 == 0:
            print(f'  read {k + 1}/{len(regions)} ({time.time() - t0:.0f}s)', flush=True)
    water = np.isin(gid, WATER)

    # the plan: 1939 network + ports and airfields
    c = R.Canvas(X0, Z0, W, H)
    build(c, files)
    grid = c.render(water=water)
    print(f'network: {c.bridges} bridges', flush=True)
    sites.stamp_all(grid, water, X0, Z0)

    # replacement ground for today's grass-path roads: the nearest non-path ground block
    path = gid == PATH
    _, (iz, ix) = ndimage.distance_transform_edt(path, return_indices=True)

    # pass 2: write
    t0 = time.time()
    names = R.NAMES
    edits = 0
    for k, (rx, rz, p) in enumerate(regions):
        chunks = read_region(p)
        for (cx, cz), t in chunks.items():
            oz, ox = (rz - rz0) * 512 + cz * 16, (rx - rx0) * 512 + cx * 16
            g = grid[oz:oz + 16, ox:ox + 16]
            pth = path[oz:oz + 16, ox:ox + 16]
            ids, dat = unpack(t)
            has_bars = (ids == BARS).any()
            if not (g != 255).any() and not pth.any() and not has_bars:
                continue
            ids[ids == BARS] = 0
            dat[ids == 0] = 0
            for z in range(16):
                for x in range(16):
                    h = int(gh[oz + z, ox + x])
                    n = g[z, x]
                    if n == 255:
                        if pth[z, x]:
                            sz, sx = iz[oz + z, ox + x], ix[oz + z, ox + x]
                            ids[h, z, x] = gid[sz, sx]
                            dat[h, z, x] = 0
                        continue
                    name = names[n]
                    wet = water[oz + z, ox + x]
                    top = h
                    if name == 'rail':
                        ids[h, z, x], dat[h, z, x] = DECK if wet else SLEEPER
                        if h < 255:
                            top = h + 1
                            ids[top, z, x], dat[top, z, x] = TRAPDOOR
                    elif name == 'parapet':
                        ids[h, z, x], dat[h, z, x] = DECK
                        if h < 255:
                            top = h + 1
                            ids[top, z, x], dat[top, z, x] = WALL
                    else:
                        ids[h, z, x], dat[h, z, x] = R.BLOCKS[name][0]
                    ids[top + 1:, z, x] = 0          # clear trees, plants and snow above
                    dat[top + 1:, z, x] = 0
                    edits += 1
            pack(t, ids, dat)
        write_region(p, chunks)
        if k % 10 == 0:
            print(f'  wrote {k + 1}/{len(regions)} ({time.time() - t0:.0f}s)', flush=True)
    print(f'done: {edits} columns edited in {len(regions)} regions', flush=True)

    # level.dat: name and spawn
    lvl = os.path.join(world, 'level.dat')
    if not os.path.exists(lvl):
        with open(lvl, 'wb') as out:
            out.write(zf.read('earth/level.dat'))
    f = nbtlib.load(lvl)
    d = f['Data']
    if '--name' in a:
        d['LevelName'] = nbtlib.String(a[a.index('--name') + 1])
    if '--spawn' in a:
        i = a.index('--spawn')
        sx, sz = map(int, R.project(float(a[i + 1]), float(a[i + 2])))
        d['SpawnX'], d['SpawnZ'] = nbtlib.Int(sx), nbtlib.Int(sz)
        if X0 <= sx < X0 + W and Z0 <= sz < Z0 + H:
            d['SpawnY'] = nbtlib.Int(int(gh[sz - Z0, sx - X0]) + 2)
    f.save()
    print('level.dat updated', flush=True)


if __name__ == '__main__':
    main()

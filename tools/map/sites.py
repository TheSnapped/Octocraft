"""Major 1940s ports and airfields, stamped onto the block grid at gameplay scale (layout only: runways, taxiways,
aprons; quays, dock aprons and piers). Sites come from data/sites_1940s.json, in priority order; a site too close
to an already placed one is skipped (sizes are gameplay sizes and don't change with map scale; at 1:1000 real neighbours like London's fighter fields are only 20-30 blocks
apart, far less than one gameplay-scale airfield).
"""
import json
import os
import math
import numpy as np
from scipy import ndimage
import rasterize as R

SITES = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'data', 'sites_1940s.json')

# airfield: three runways in the classic 1940s "A" (triangle) layout, a perimeter track and an apron
RUNWAY_LEN = (56, 48, 48)   # blocks; enough for typical Minecraft aircraft mods (~30-40 block take-off)
RUNWAY_HALF_W = 2.5         # 5 wide
RUNWAY_OFFSET = 8          # each runway's distance from the centre (forms the triangle)
RING_R = 33                 # perimeter track radius
APRON = (22, 9)            # length x depth, outside the ring beside the main runway
AIRFIELD_SPACING = 80      # blocks between airfield centres

# port: quay along the shore, dock apron behind it, piers into the water
PORT_RADIUS = 48
QUAY_DEPTH = 3
DOCK_DEPTH = 12
PIER_LEN, PIER_HALF_W, PIER_STEP = 26, 2, 16
PORT_SPACING = 80
PORT_MIN_WATER = 400        # smallest body of water (blocks) a port is built on
SITE_GAP = 55               # between any port and airfield centre
MAX_NUDGE = 80             # an airfield that clashes or lands on water is moved up to this far to a free spot
MIN_LAND = 0.97             # share of an airfield's footprint that must be land (runways must not cross rivers or coast)


def load():
    d = json.load(open(SITES, encoding='utf-8'))
    return d['ports'], d['airfields']


def _idx(name):
    return R.NAMES.index(name)


def stamp_all(grid, water, x0, z0, log=print):
    """grid: uint8 NAMES indices (255 = untouched), water: bool, both [z, x] with origin block (x0, z0)."""
    ports, fields = load()
    placed = []          # (kind, x, z, name)
    skipped = []
    moved = []           # (name, blocks moved)
    h, w = grid.shape

    def free(x, z, kind):
        for k, px, pz, n in placed:
            d = math.hypot(px - x, pz - z)
            need = (PORT_SPACING if k == kind == 'port' else AIRFIELD_SPACING if k == kind else SITE_GAP)
            if d < need:
                return n
        return None

    for s in ports:
        x, z = R.project(s['lon'], s['lat'])
        lx, lz = int(x) - x0, int(z) - z0
        if not (PORT_RADIUS <= lx < w - PORT_RADIUS and PORT_RADIUS <= lz < h - PORT_RADIUS):
            continue
        clash = free(x, z, 'port')
        if clash:
            skipped.append((s['name'], clash))
            continue
        if _port(grid, water, lx, lz):
            placed.append(('port', x, z, s['name']))
        else:
            skipped.append((s['name'], 'no coast nearby'))
    r = RING_R + APRON[1] + 6
    rail = np.isin(grid, [_idx('rail'), _idx('sleeper'), _idx('ballast')])
    for s in fields:
        x, z = R.project(s['lon'], s['lat'])
        if not (r <= int(x) - x0 < w - r and r <= int(z) - z0 < h - r):
            continue
        layers = _airfield_layout(s.get('bearing', 90))
        solid = layers['runway'] | layers['apron']          # must be dry and should avoid railways
        # try the real spot and rings of spots around it; choose the one with no water under the runways and
        # apron, the fewest railway cells cut, and the shortest move
        best, clash = None, None
        for dist in range(0, MAX_NUDGE + 1, 10):
            for k in range(1 if dist == 0 else 16):
                a = 2 * math.pi * k / 16
                tx, tz = x + dist * math.cos(a), z + dist * math.sin(a)
                lx, lz = int(tx) - x0, int(tz) - z0
                if not (r <= lx < w - r and r <= lz < h - r):
                    continue
                c = free(tx, tz, 'airfield')
                if c:
                    clash = clash or c
                    continue
                win = (slice(lz - r, lz + r + 1), slice(lx - r, lx + r + 1))
                if (water[win] & solid).any() or (water[win] & layers['taxiway']).mean() > 1 - MIN_LAND:
                    clash = clash or 'water'
                    continue
                score = int((rail[win] & solid).sum()) * 10 + dist
                if best is None or score < best[0]:
                    best = (score, tx, tz, lx, lz, dist)
        if not best:
            skipped.append((s['name'], clash or 'edge of map'))
            continue
        _, tx, tz, lx, lz, dist = best
        _paint(grid, water, lx, lz, layers)
        placed.append(('airfield', tx, tz, s['name']))
        if dist:
            moved.append((s['name'], dist))
    log(f'sites: {sum(k == "port" for k, *_ in placed)} ports, {sum(k == "airfield" for k, *_ in placed)} airfields placed')
    for n, d in moved:
        log(f'  moved {n} by {d} blocks to a free spot')
    for n, why in skipped:
        log(f'  skipped {n}: too close to {why}' if why != 'no coast nearby' else f'  skipped {n}: no coast nearby')
    return placed, skipped, moved


def _airfield_layout(bearing):
    """bool masks centred on the airfield: taxiway (perimeter track), runway, marking, apron."""
    r = RING_R + APRON[1] + 6
    zz, xx = np.mgrid[-r:r + 1, -r:r + 1].astype(float)
    out = {'taxiway': np.abs(np.hypot(xx, zz) - RING_R) <= 1.5}
    runway = np.zeros_like(out['taxiway'])
    marking = np.zeros_like(runway)
    for i, length in enumerate(RUNWAY_LEN):
        b = math.radians(bearing + 60 * i)
        u = np.array([math.sin(b), -math.cos(b)])          # along the runway (x east, z south)
        n = np.array([-u[1], u[0]])
        c = n * RUNWAY_OFFSET * (1 if i != 1 else -1)       # the three offsets form the "A" triangle
        along = (xx - c[0]) * u[0] + (zz - c[1]) * u[1]
        across = (xx - c[0]) * n[0] + (zz - c[1]) * n[1]
        strip = (np.abs(across) <= RUNWAY_HALF_W) & (np.abs(along) <= length / 2)
        runway |= strip
        # centreline dashes and threshold bars in white
        marking |= strip & (np.abs(across) < 0.5) & ((np.floor(along) % 6) < 2)
        marking |= strip & (np.abs(np.abs(along) - (length / 2 - 2)) < 1) & ((np.floor(across + 10) % 2) == 0)
        if i == 0:
            main_u, main_n = u, n
    a_len, a_dep = APRON
    along = xx * main_u[0] + zz * main_u[1]
    across = xx * main_n[0] + zz * main_n[1]
    out['apron'] = (np.abs(along) <= a_len / 2) & (across >= RING_R - 1) & (across <= RING_R + a_dep)
    out['runway'] = runway
    out['marking'] = marking
    return out


def _paint(grid, water, cx, cz, layers):
    r = RING_R + APRON[1] + 6
    sub = grid[cz - r:cz + r + 1, cx - r:cx + r + 1]
    dry = ~water[cz - r:cz + r + 1, cx - r:cx + r + 1]
    for name, block in (('taxiway', 'taxiway'), ('runway', 'runway'), ('marking', 'concrete'), ('apron', 'apron')):
        sub[layers[name] & dry] = _idx(block)


def _port(grid, water, cx, cz):
    """Quay along the coast near (cx, cz), dock apron behind it, piers into the water. False if no coast."""
    r = PORT_RADIUS + PIER_LEN + 4
    z0, x0 = max(cz - r, 0), max(cx - r, 0)
    sub = grid[z0:cz + r + 1, x0:cx + r + 1]
    wet = water[z0:cz + r + 1, x0:cx + r + 1]
    # only real harbour water counts: ponds and canal bits in the city get no quays
    lab, _ = ndimage.label(wet)
    size = np.bincount(lab.ravel())
    size[0] = 0
    wet = size[lab] >= PORT_MIN_WATER
    if not wet.any() or wet.all():
        return False
    # snap the centre to the nearest shore cell
    land_d = ndimage.distance_transform_edt(wet)                 # water -> distance to land
    water_d, (wz, wx) = ndimage.distance_transform_edt(~wet, return_indices=True)   # land -> distance to water
    shore = (~wet) & (water_d <= 1)
    zs, xs = np.nonzero(shore)
    lz, lx = cz - z0, cx - x0
    k = np.argmin((zs - lz) ** 2 + (xs - lx) ** 2)
    sz, sx = zs[k], xs[k]
    if math.hypot(sz - lz, sx - lx) > 25:
        return False
    zz, xx = np.indices(wet.shape)
    near = np.hypot(zz - sz, xx - sx) <= PORT_RADIUS
    quay = (~wet) & near & (water_d <= QUAY_DEPTH)
    dock = (~wet) & near & (water_d > QUAY_DEPTH) & (water_d <= DOCK_DEPTH) & (np.hypot(zz - sz, xx - sx) <= PORT_RADIUS * 0.8)
    sub[dock] = _idx('setts')
    sub[quay] = _idx('quay')
    # piers: every PIER_STEP blocks along the quay's shore cells, straight out into the water
    gz, gx = np.gradient(land_d)
    chosen = []
    for z, x in sorted(zip(*np.nonzero(shore & near)), key=lambda p: math.hypot(p[0] - sz, p[1] - sx)):
        if any(math.hypot(z - a, x - b) < PIER_STEP for a, b in chosen):
            continue
        chosen.append((z, x))
    for z, x in chosen:
        # direction out to sea: the land-distance gradient at the adjacent water cell
        nz, nx = z, x
        for dz, dx in ((0, 1), (1, 0), (0, -1), (-1, 0)):
            if 0 <= z + dz < wet.shape[0] and 0 <= x + dx < wet.shape[1] and wet[z + dz, x + dx]:
                nz, nx = z + dz, x + dx
                break
        vz, vx = gz[nz, nx], gx[nz, nx]
        ln = math.hypot(vz, vx)
        if ln < 1e-6:
            continue
        vz, vx = vz / ln, vx / ln
        last = 0.0
        for t in range(1, PIER_LEN + 1):
            pz, px = int(round(z + vz * t)), int(round(x + vx * t))
            if not (0 <= pz < wet.shape[0] and 0 <= px < wet.shape[1]) or not wet[pz, px]:
                break
            if land_d[pz, px] < last:            # past the middle of a river or basin: stop
                break
            last = land_d[pz, px]
            for oz in range(-PIER_HALF_W, PIER_HALF_W + 1):
                for ox in range(-PIER_HALF_W, PIER_HALF_W + 1):
                    if abs(oz * vx - ox * vz) > PIER_HALF_W + 0.01:      # only across the pier, not along
                        continue
                    qz, qx = pz + oz, px + ox
                    if 0 <= qz < wet.shape[0] and 0 <= qx < wet.shape[1] and wet[qz, qx]:
                        sub[qz, qx] = _idx('pier')
    return True

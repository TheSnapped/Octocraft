"""Places for players riding along: on a ship's open deck, in or on a train's cars. Found on the models themselves: a flat
spot to sit with nothing in the way above it. Writes train_models/places.json ({model: [[forward, hips up, right], ...]},
in blocks as drawn). Run again after changing a ship or wagon model."""
import json, os
import numpy as np

D = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'octocraft', 'train_models')
index = json.load(open(os.path.join(D, 'index.json')))


def tris(name, k):
    o = json.load(open(os.path.join(D, name + '.json')))
    if 'alias' in o: o = json.load(open(os.path.join(D, o['alias'] + '.json')))
    v = np.array([q['v'] for q in o['quads']], dtype=np.float32).reshape(-1, 4, 3) * k
    return np.concatenate([v[:, [0, 1, 2]], v[:, [0, 2, 3]]])


def heights(t, x, z):
    """every surface crossed by the plumb line at (x, z)"""
    a, b, c = t[:, 0], t[:, 1], t[:, 2]
    d = (b[:, 2] - c[:, 2]) * (a[:, 0] - c[:, 0]) + (c[:, 0] - b[:, 0]) * (a[:, 2] - c[:, 2])
    ok = np.abs(d) > 1e-7
    a, b, c, d = a[ok], b[ok], c[ok], d[ok]
    u = ((b[:, 2] - c[:, 2]) * (x - c[:, 0]) + (c[:, 0] - b[:, 0]) * (z - c[:, 2])) / d
    w = ((c[:, 2] - a[:, 2]) * (x - c[:, 0]) + (a[:, 0] - c[:, 0]) * (z - c[:, 2])) / d
    i = (u >= -1e-4) & (w >= -1e-4) & (u + w <= 1.0001)
    return np.sort(u[i] * a[i, 1] + w[i] * b[i, 1] + (1 - u[i] - w[i]) * c[i, 1])


def spot(t, x, z, want=None):
    """the height to sit at, or None: level for half a block round, and clear for a seated man"""
    near = t[(t[:, :, 0].min(1) < x + 1) & (t[:, :, 0].max(1) > x - 1) & (t[:, :, 2].min(1) < z + 1) & (t[:, :, 2].max(1) > z - 1)]
    if not len(near): return None
    got = []
    for dx, dz in ((0, 0), (0.3, 0), (-0.3, 0), (0, 0.25), (0, -0.25)):
        h = heights(near, x + dx, z + dz)
        if want is not None: h = h[np.abs(h - want) < 0.45]
        if not len(h): return None
        got.append(float(h.max()))
    if max(got) - min(got) > 0.22: return None
    y = max(got)
    for dx, dz in ((0, 0), (0.25, 0), (-0.25, 0), (0, 0.25), (0, -0.25)):
        h = heights(near, x + dx, z + dz)
        if ((h > y + 0.15) & (h < y + 1.5)).any(): return None
    return y


out = {}
for name, m in index.items():
    ship = name.startswith('ship_') and not m.get('beach')
    car = name.startswith(('wagon_', 'coach', 'brake_van'))
    if not ship and not car or name.endswith('_open') and ship: continue
    k = m.get('scale', 0.5 if name.startswith('ship_') else 1)
    t = tris(name, k)
    places = []
    if ship:
        L, deck = m['length'] * k, m['deck']
        for frac in np.linspace(-0.4, 0.4, 41):
            for side in (1, -1):
                i = min(len(deck) - 1, int((frac + 0.5) * len(deck)))
                y, half = deck[i][0] * k, deck[i][1] * k
                for off in (0.75, 1.05, 1.4, half * 0.5):
                    z = side * (half - off)
                    if half - off < 0.3: continue
                    at = spot(t, frac * L, z, y)
                    if at is None: continue
                    if any(abs(p[0] - frac * L) < 1.3 and abs(p[2] - z) < 0.9 for p in places): break
                    # the rail beside: over it one sees the sea, or one sits up on it (eyes are 0.8 above the seat)
                    x = frac * L
                    w = t[(t[:, :, 0].min(1) < x + 0.5) & (t[:, :, 0].max(1) > x - 0.5) & ((t[:, :, 2] * side).min(1) > abs(z) + 0.05)
                          & (t[:, :, 1].max(1) < at + 2.6) & (t[:, :, 1].max(1) > at)]
                    rail = max(at, float(w[:, :, 1].max())) if len(w) else at
                    places.append([x, max(at + 0.12, rail - 0.35), z, rail - at])
                    break
        places.sort(key=lambda p: (p[3] > 0.7, abs(p[0])))          # where the side is low first, then amidships
        places = [p[:3] for p in places[:12]]
    else:
        L = m['length']
        for x in np.linspace(-L / 2 + 1, L / 2 - 1, 9):
            for z in (-0.7, 0.7):
                at = spot(t, float(x), z)
                if at is None or any(abs(p[0] - x) < 1.2 and p[2] == z for p in places): continue
                places.append([float(x), at + 0.12, z])
        places = places[:8]
    if name == 'brake_van': continue                                # the guard's own benches (VehicleSizes)
    if name == 'coach': places = [[x, 1.7, z] for x in (-2.4, -0.8, 0.8, 2.4) for z in (-0.75, 0.75)]        # inside, by the windows
    out[name] = [[round(float(c), 2) for c in p] for p in places]
    print(name, len(places), [p for p in out[name]][:3])
json.dump(out, open(os.path.join(D, 'places.json'), 'w', newline='\n'), separators=(',', ':'))

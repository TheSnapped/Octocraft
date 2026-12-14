"""Octocraft map: turn OSM railways/roads into block layouts on the Earth map (scale set by OCTO_SCALE, default 1:1000;
the target is 1:500).

Projection (verified against the world around Gibraltar, 2026-12-06):
    block x =  lon * K,   block z = -lat * K,   K = 43008 / 360  (equirectangular, centred on 0,0)

At ~0.93 km per block OSM is far too detailed (every track and siding is its own way), so each network is
rasterised as centre cells, fused (parallel tracks within a couple of blocks become one line), thinned to a
1-block skeleton, and the cross-section is then drawn from a distance field around that skeleton.
"""
import json
import os
import numpy as np
from scipy import ndimage
from skimage.morphology import skeletonize, remove_small_objects

# Map scale (metres per block). The Earth map is 43008 blocks round the equator at 1:1000; other scales of the same
# map are assumed proportional; recalibrate LAT_SCALE and the offsets against coast tips when a new scale arrives.
SCALE = int(os.environ.get('OCTO_SCALE', '1000'))
# blocks round the equator, as world/MapScale.width: the 1:500 map is 73728 (144 regions), measured on island centres
WIDTH = {1000: 43008, 500: 73728}.get(SCALE, 43008 * 1000 / SCALE)
K = WIDTH / 360.0
# the top-down PNG's half size in px (= blocks): png pixel = block + this offset
HALF = {1000: (21504, 10752), 500: (37376, 18944)}.get(SCALE, (round(WIDTH / 2), round(WIDTH / 4)))
# folder holding the Earth map download (the .zip/.png below); set OCTO_EARTH_DIR
EARTH_DIR = os.environ.get('OCTO_EARTH_DIR', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'earth'))
MAP_NAME = os.environ.get('OCTO_MAP_NAME', {1000: 'earth_1-1000_1-12_mods_with_features',
                                            500: 'earth_1-500_mod-compatible_with-features_1-19-4'}.get(SCALE, ''))


def per_km(blocks_at_1000):
    """a distance given in blocks at 1:1000, in blocks at the current scale (real-world distances only;
    gameplay sizes like track widths and airfields stay as they are)"""
    return max(1, round(blocks_at_1000 * WIDTH / 43008))


# --- block palette: name -> ((1.12 id, data), preview colour) --------------------------------------
BLOCKS = {
    'rail':      ((167, 0), (196, 198, 200)),   # iron trapdoor laid flat on the sleepers
    'sleeper':   ((5, 5),   (62, 40, 20)),      # dark oak planks
    'ballast':   ((13, 0),  (126, 122, 120)),   # gravel
    'concrete':  ((251, 0), (205, 210, 211)),   # white concrete (Reichsautobahn)
    'median':    ((2, 0),   (92, 136, 58)),     # grass
    'setts':     ((4, 0),   (108, 108, 108)),   # cobblestone
    'setts2':    ((1, 5),   (134, 134, 136)),   # andesite
    'track':     ((208, 0), (150, 124, 70)),    # grass path
    'gravel':    ((13, 0),  (126, 122, 120)),
    'deck':      ((98, 0),  (88, 86, 84)),       # stone bricks: bridge deck (gravel would fall into the water)
    'parapet':   ((139, 0), (60, 60, 60)),       # cobblestone wall along bridge edges
    'runway':    ((251, 8), (160, 160, 152)),    # light grey concrete
    'taxiway':   ((1, 6),   (118, 120, 119)),    # polished andesite
    'apron':     ((251, 7), (70, 73, 77)),       # grey concrete
    'quay':      ((98, 0),  (150, 146, 136)),    # stone bricks
    'pier':      ((5, 1),   (112, 84, 50)),      # spruce planks
}
NAMES = list(BLOCKS)

# Baked-in modern features the world writer removes: grass-path roads (208, replaced by the ground around them)
# and the iron-bar fences (101) that mark today's national borders (replaced by air). Players draw borders now.
REMOVE_BLOCKS = {208: 'ground', 101: 'air'}


# The world's north-south scale is 0.5% larger than a pure equirectangular map. Calibrated 2026-12-06 against
# Gibraltar, Cap Bon, Skagen and North Cape tips (all within ~5 blocks after the correction); longitude needs none.
LAT_SCALE = {1000: 1.005, 500: 1.000576}.get(SCALE, 1.005)   # 1:500: measured on island centres, 2026-12-13


def project(lon, lat):
    return lon * K, -lat * K * LAT_SCALE


def load_ways(path):
    """Iterate ways. Files from filter_pbf.py hold one way per line and are streamed; Overpass files are loaded whole."""
    with open(path, encoding='utf-8') as f:
        head = f.read(64)
        f.seek(0)
        if head.startswith('{"elements":[\n'):
            for line in f:
                line = line.strip().rstrip(',')
                if line.startswith('{"tags"'):
                    yield json.loads(line)
        else:
            yield from json.load(f)['elements']


def year(tags):
    s = tags.get('start_date', '')[:4]
    return int(s) if s.isdigit() else None


MAX_REALIGNMENT = per_km(8)      # ~7.5 km


def way_blocks(geom):
    pts = [project(p['lon'], p['lat']) for p in geom]
    return sum(((bx - ax) ** 2 + (bz - az) ** 2) ** 0.5 for (ax, az), (bx, bz) in zip(pts, pts[1:]))


def line_keys(t):
    """identifiers of the railway line a way belongs to (to match old alignments with their main line)"""
    if t.get('name'):
        return {('name', t['name'])}
    return {('ref', t['ref'])} if t.get('ref') else set()


CLOSED = ('abandoned', 'disused', 'razed', 'preserved')
MIN_CLOSED_ROUTE = 20     # blocks (~19 km): closed lines shorter than this are spurs/fragments, not town-to-town routes


def rail_class(t, geom=None):
    """'main' (5 wide): lines in use as main lines today, which were nearly all there in 1939.
    'closed' (3 wide): lines closed since (most of the 1939 network that is gone today); only long routes are kept.
    None: today's branch lines, sidings, industrial/museum lines and anything opened after 1939."""
    if t.get('usage') in ('industrial', 'test', 'tourism', 'military'):
        return None
    y = year(t)
    if y is not None and y > 1939:
        # Short post-1939 main-line pieces are realignments and replacement bridges on 1939 routes (e.g. the new
        # Storstrom bridge); without them those routes get gaps. Whole new lines are much longer than this.
        if t.get('usage') == 'main' and geom and way_blocks(geom) <= MAX_REALIGNMENT:
            return 'main'
        return None
    if t.get('usage') == 'main':
        return 'main'
    if t.get('railway') in CLOSED:
        return 'closed'
    return None


def road_class(t):
    """'main': trunk/primary (3-wide setts). 'autobahn': motorways open by 1939 (data/filtered/autobahn1939.json,
    from OpenHistoricalMap; today's motorways are not in the OSM extracts)."""
    hw = t.get('highway')
    if hw in ('trunk', 'primary'):
        return 'main'
    if hw == 'motorway':
        y = year(t)
        return 'autobahn' if y is not None and y <= 1939 else None
    return None


# Bridges: a line crosses water where the crossing is at most this many blocks (~0.93 km each). Covers the
# great 1930s bridges (Storstrom 3.2 km, Rugendamm 2.5 km, Lillebaelt) and every river; longer gaps (Great Belt,
# Channel, Strait of Messina) stay open for ferries later.
MAX_BRIDGE = per_km(6)


class Canvas:
    def __init__(self, x0, z0, w, h):
        self.x0, self.z0, self.w, self.h = x0, z0, w, h
        self.layers = {}                       # network name -> bool centre mask

    def polyline(self, layer, geom):
        m = self.layers.setdefault(layer, np.zeros((self.h, self.w), bool))
        pts = [project(p['lon'], p['lat']) for p in geom]
        for (ax, az), (bx, bz) in zip(pts, pts[1:]):
            n = int(max(abs(bx - ax), abs(bz - az))) + 1
            f = np.linspace(0, 1, n + 1)
            xs = np.round(ax + (bx - ax) * f).astype(int) - self.x0
            zs = np.round(az + (bz - az) * f).astype(int) - self.z0
            ok = (xs >= 0) & (xs < self.w) & (zs >= 0) & (zs < self.h)
            m[zs[ok], xs[ok]] = True

    def network(self, layer, fuse=1, min_cells=6):
        """Fused, thinned 1-block centreline of a network."""
        m = self.layers.get(layer)
        if m is None:
            return np.zeros((self.h, self.w), bool)
        if fuse:
            m = ndimage.binary_dilation(m, iterations=fuse)
        sk = skeletonize(m)
        return remove_small_objects(sk, max_size=min_cells, connectivity=2)

    def render(self, tile=1024, margin=6, water=None):
        """-> uint8 grid of indices into NAMES (255 = untouched). Rails over roads. Skeletons are global (so
        route lengths are judged on the whole network); the cross-sections are painted tile by tile.
        water: optional bool grid; lines are bridged across short crossings and nothing else is drawn on water."""
        out = np.full((self.h, self.w), 255, np.uint8)
        road = self.network('road_main', fuse=1)
        auto = self.network('autobahn', fuse=1)
        main = self.network('rail_main', fuse=1)
        closed = self.network('rail_closed', fuse=1, min_cells=MIN_CLOSED_ROUTE)
        if main.any() and closed.any():
            closed &= ndimage.distance_transform_edt(~main) > 3     # a closed line alongside a main line merges into it
            closed = remove_small_objects(closed, max_size=MIN_CLOSED_ROUTE, connectivity=2)
        spans = np.zeros((self.h, self.w), bool)
        self.bridges = 0
        if water is not None:
            road, auto, main, closed = (self._bridge(s, water, spans) for s in (road, auto, main, closed))
        for ty in range(0, self.h, tile):
            for tx in range(0, self.w, tile):
                y0, x0 = max(ty - margin, 0), max(tx - margin, 0)
                y1, x1 = min(ty + tile + margin, self.h), min(tx + tile + margin, self.w)
                sub = self._paint(road[y0:y1, x0:x1], auto[y0:y1, x0:x1], main[y0:y1, x0:x1],
                                  closed[y0:y1, x0:x1], self.x0 + x0, self.z0 + y0)
                iy, ix = ty - y0, tx - x0
                out[ty:min(ty + tile, self.h), tx:min(tx + tile, self.w)] = sub[iy:iy + min(tile, self.h - ty), ix:ix + min(tile, self.w - tx)]
        if water is not None:
            self._decks(out, water, spans)
        return out

    def _bridge(self, skel, water, spans):
        """Keep the parts of a centreline that cross water in short spans (bridges, recorded in `spans`); drop
        long runs over water."""
        wet = skel & water
        if not wet.any():
            return skel
        lab, n = ndimage.label(wet, structure=np.ones((3, 3)))
        size = np.bincount(lab.ravel())
        ok = size <= MAX_BRIDGE
        ok[0] = False
        short = ok[lab]
        spans |= short
        self.bridges += int(ok.sum())
        return skel & (~water | short)

    @staticmethod
    def _decks(out, water, spans):
        """Over water: keep only bridge cross-sections, swap loose ballast/grass for a stone deck, add parapets."""
        near = ndimage.binary_dilation(spans, iterations=4)
        out[water & ~near] = 255
        on = water & near & (out != 255)
        for loose in ('ballast', 'median', 'gravel', 'sleeper'):
            out[on & (out == NAMES.index(loose))] = NAMES.index('deck')
        edge = water & near & (out == 255) & ndimage.binary_dilation(on, structure=np.ones((3, 3)))
        out[edge] = NAMES.index('parapet')

    @staticmethod
    def _paint(road, auto, main, closed, bx, bz):
        out = np.full(road.shape, 255, np.uint8)

        def paint(mask, name):
            out[mask] = NAMES.index(name)

        zz, xx = np.indices(out.shape)
        if road.any():
            d = ndimage.distance_transform_edt(~road)
            area = d <= 1.0
            paint(area, 'setts')
            paint(area & (((xx + bx) * 7 + (zz + bz) * 13) % 5 == 0), 'setts2')
        if auto.any():
            d = ndimage.distance_transform_edt(~auto)
            paint(d <= 3.2, 'concrete')
            paint(d < 0.5, 'median')
        for skel, ballast_r, rail_hi in ((closed, 1.5, 1.2), (main, 2.3, 1.5)):
            if not skel.any():
                continue
            d, (iz, ix) = ndimage.distance_transform_edt(~skel, return_indices=True)
            horiz = skel & (np.roll(skel, 1, 1) | np.roll(skel, -1, 1))
            along = np.where(horiz[iz, ix], ix + bx, iz + bz)
            paint(d <= ballast_r, 'ballast')
            paint((d <= 1.5) & (along % 2 == 0), 'sleeper')
            paint((d > 0.5) & (d <= rail_hi), 'rail')
        return out

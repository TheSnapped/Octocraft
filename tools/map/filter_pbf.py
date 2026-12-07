"""Filter a Geofabrik .osm.pbf down to the ways the map uses (1939-relevant railways, trunk/primary roads).

usage: python filter_pbf.py <in.osm.pbf> <out.json>
Two passes keep memory low: (1) keep matching ways and their node ids, (2) look up just those node locations.
Output: {"elements": [{"tags": {...}, "geometry": [{"lat":..,"lon":..}, ...]}, ...]} (same shape as Overpass).
"""
import json
import sys
import time
import osmium
from osmium.filter import KeyFilter, IdFilter

KEEP_TAGS = ('railway', 'usage', 'service', 'start_date', 'highway', 'name', 'ref', 'gauge')
CLOSED = {'abandoned', 'disused', 'razed', 'preserved'}


def wanted(t):
    rw = t.get('railway')
    if t.get('highspeed') == 'yes':          # every high-speed line in Europe/N. Africa is post-1939
        return False
    if rw == 'rail':
        return t.get('usage') == 'main' and 'service' not in t
    if rw in CLOSED:
        return 'service' not in t
    return t.get('highway') in ('trunk', 'primary')


def main():
    src, dst = sys.argv[1], sys.argv[2]
    t0 = time.time()
    ways = []                     # (tags, node ids)
    need = set()
    for w in osmium.FileProcessor(src, osmium.osm.WAY).with_filter(KeyFilter('railway', 'highway')):
        t = {k: v for k, v in w.tags}
        if wanted(t):
            ids = [n.ref for n in w.nodes]
            ways.append(({k: t[k] for k in KEEP_TAGS if k in t}, ids))
            need.update(ids)
    print(f'pass 1: {len(ways)} ways, {len(need)} nodes, {time.time() - t0:.0f}s', flush=True)

    loc = {}
    for n in osmium.FileProcessor(src, osmium.osm.NODE).with_filter(IdFilter(need)):
        if n.id in need:
            loc[n.id] = (round(n.location.lat, 5), round(n.location.lon, 5))
    print(f'pass 2: {len(loc)} locations, {time.time() - t0:.0f}s', flush=True)

    with open(dst, 'w', encoding='utf-8') as f:
        f.write('{"elements":[\n')
        first = True
        for tags, ids in ways:
            g = [{'lat': loc[i][0], 'lon': loc[i][1]} for i in ids if i in loc]
            if len(g) < 2:
                continue
            f.write(('' if first else ',\n') + json.dumps({'tags': tags, 'geometry': g}, separators=(',', ':')))
            first = False
        f.write('\n]}\n')
    print(f'wrote {dst} in {time.time() - t0:.0f}s', flush=True)


if __name__ == '__main__':
    main()

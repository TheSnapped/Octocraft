"""Download 1939-relevant railways and main roads for a lon/lat box from Overpass, tile by tile (resumable).

usage: python fetch_osm.py <lon0> <lat0> <lon1> <lat1> [tile_deg]
Writes data/osm/<kind>_<lon>_<lat>.json per tile; tiles already on disk are skipped.
"""
import os
import sys
import time
import urllib.parse
import urllib.request

OUT = os.path.join(os.path.dirname(__file__), 'data', 'osm')
URLS = ['https://overpass-api.de/api/interpreter', 'https://overpass.kumi.systems/api/interpreter']
UA = 'octocraft-map-builder/0.1'

QUERIES = {
    'rail': '''[out:json][timeout:600];(
  way["railway"="rail"]["usage"="main"]["service"!~"."]({b});
  way["railway"~"^(abandoned|disused|razed|preserved)$"]["service"!~"."]({b});
);out tags geom;''',
    'road': '''[out:json][timeout:600];(
  way["highway"~"^(trunk|primary)$"]({b});
);out tags geom;''',
}


def fetch(q):
    data = urllib.parse.urlencode({'data': q}).encode()
    last = None
    for attempt in range(6):
        url = URLS[attempt % len(URLS)]
        try:
            req = urllib.request.Request(url, data=data, headers={'User-Agent': UA})
            with urllib.request.urlopen(req, timeout=900) as r:
                body = r.read()
            if body.lstrip().startswith(b'{') and b'"remark"' not in body[-2000:]:
                return body
            last = body[-300:]
        except Exception as e:  # rate limit / timeout: back off and retry
            last = e
        time.sleep(30 * (attempt + 1))
    raise RuntimeError(f'failed: {last}')


def main():
    lon0, lat0, lon1, lat1 = map(float, sys.argv[1:5])
    step = float(sys.argv[5]) if len(sys.argv) > 5 else 4
    os.makedirs(OUT, exist_ok=True)
    tiles = [(lo, la) for la in range(int(lat0), int(lat1), int(step)) for lo in range(int(lon0), int(lon1), int(step))]
    done = 0
    for lo, la in tiles:
        for kind, q in QUERIES.items():
            path = os.path.join(OUT, f'{kind}_{lo}_{la}.json')
            if os.path.exists(path):
                continue
            b = f'{la},{lo},{min(la + step, lat1)},{min(lo + step, lon1)}'
            t = time.time()
            try:
                body = fetch(q.format(b=b))
            except RuntimeError as e:
                print(f'{kind} {lo},{la}: {e}', flush=True)
                continue
            with open(path + '.part', 'wb') as f:
                f.write(body)
            os.replace(path + '.part', path)
            print(f'{kind} {lo},{la}: {len(body) / 1e6:.1f} MB in {time.time() - t:.0f}s', flush=True)
            time.sleep(5)
        done += 1
        print(f'tile {done}/{len(tiles)}', flush=True)


if __name__ == '__main__':
    main()

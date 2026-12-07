# Map pipeline

Python scripts that prepare the Earth map for Octocraft. Run from this folder with Python 3.11+
(`pip install numpy scipy pillow nbtlib`; `osmium` too for `filter_pbf.py`).

**The Earth map is not in the repo.** Download it yourself and point `OCTO_EARTH_DIR` at its folder
(it must hold `earth_1-<scale>_1-12_mods_with_features.zip` and the `.png`). `OCTO_SCALE` picks the scale
(default 1000). Generated files (tiles, sea mask, worlds) are not committed either: the map's redistribution
licence is unknown.

## What the game uses today

The world is the Earth map **as downloaded**; players build their own railways, airfields and ports.
Two outputs go into a client's or server's `config/octocraft/`:

| Script | Output | Used by |
|---|---|---|
| `export_worldmap.py <out dir>` | `worldmap/` tile pyramid + `worldmap.json` | world map (N) base layer, client |
| `export_seamask.py <out dir>` | `seamask.png` + `seamask.json`, one pixel per chunk | open-sea rule for unloaded chunks, server (and client lasso preview) |

```
set OCTO_EARTH_DIR=D:\maps\Earth mod
python export_worldmap.py ..\..\run\config\octocraft\worldmap
python export_seamask.py ..\..\run\config\octocraft
```

## Shelved: pre-placed 1939 infrastructure

The rest builds a world with 1939 railways, autobahns, bridges, ports and airfields stamped in. It was tried
and dropped (the map felt overwhelming); kept for reference and for ideas such as suggested routes.

- `fetch_osm.py` / `filter_pbf.py`: railway and road data (Overpass / OSM extracts) into `data/`
- `rasterize.py`: lines to a block grid at map scale (`project()`, block palette, bridges)
- `sites.py` + `data/sites_1940s.json`: curated 1940s ports and airfields, stamped at gameplay size
- `preview.py`, `preview_world.py`: PNG previews
- `apply_world.py`: writes it all into a copy of the 1.12 world (`world112.py`: region file helpers)
- `strip_world.py`: a copy of the world with today's roads and border fences removed, nothing added

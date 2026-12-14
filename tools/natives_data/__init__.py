"""The native states and peoples added 2026-12-13 for the world outside Europe, one module per region (read by
tools/natives.py, which writes data/octocraft/native_people/*.json).

Each module defines:

    REGIONS = OrderedDict([("Region name", {id: (name, style, [village, ...], radius_km), ...}), ...])
    EXTEND = {existing people id: [village, ...]}     # more villages for a people already in natives.py (optional)
    RESTYLE = {existing people id: style}              # a better style for a people already there (optional)

A village is (name, lon, lat), or (name, lon, lat, size), or (name, lon, lat, size, [building id, ...]):

  size       "hamlet" (5 dwellings, the default), "town" (8) or "city" (12). Towns and cities of a native state get a
             market (a town) and a market and a temple (a city) on their own; of the new native styles their mosque or
             church (natives.SIZES, CIVIL_BUILDINGS, NATIVE_BUILDINGS)
  buildings  more town buildings by id (data/octocraft/town_building/<id>.json), built round the council house in the
             village's style: bazaar, market, church, school, clinic, pub, park, works, textile_mill, silk_mill, hamam,
             jiangnan_arsenal, trading_house, estancia, taj_mahal, temple_of_heaven, imperial_palace...

radius_km is the homeland round each village (a circle; the style's default if left out). Keep villages on land, at
real places of 1850-1880, and about 120 km or more apart (tools/map/check_villages.py lists those closer).
"""

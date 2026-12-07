"""Sample renders of the road vehicles (trucks per culture, the horse wagon), drivers seated, a 1.8 m soldier
for scale, on a dirt road.
    python tools/render_road.py <out dir>
"""
import os
import sys

import render_trains as R
import road_vehicles as V


def scene(name, with_figure=True):
    d, q = R.load(name)
    quads = list(q)
    seat = d.get("seat")
    if seat:
        culture = d.get("culture", "central_european")
        _, dq = R.load("driver_" + culture)
        quads += R.placed(dq, seat[0], seat[2], 0.0, seat[1])
    L = d["length"]
    quads += R.box_quads(None, -L / 2 - 1.5, -0.3, -2.2, L / 2 + 1.5, 0.0, 2.2, "road_dirt")
    if with_figure:
        quads += R.placed(R.load("figure")[1], -L / 2 + 0.6, 2.0)
    return quads, d


def main(out):
    os.makedirs(out, exist_ok=True)
    trucks = []
    for c in V.TRUCKS:
        q, d = scene("truck_" + c)
        trucks.append(R.caption(R.render(q, yaw=-0.7, pitch=0.3, ppb=22), d["label"], c.replace("_", " ").title()))
    R.sheet(trucks, 5, "Army cargo trucks by culture").save(os.path.join(out, "trucks.png"))
    for c in ("central_european", "east_asian", "mediterranean", "anglo_american"):
        q, d = scene("truck_" + c)
        R.caption(R.render(q, yaw=-0.75, pitch=0.25, ppb=40), d["label"]).save(os.path.join(out, f"truck_{c}.png"))
    loaded = []
    for c in ("eastern_european", "east_asian", "south_american"):
        q, d = scene("truck_" + c + "_loaded")
        loaded.append(R.caption(R.render(q, yaw=-2.3, pitch=0.35, ppb=22), d["label"], "loaded, from behind"))
    R.sheet(loaded, 3, "Open-bed trucks carrying goods").save(os.path.join(out, "trucks_loaded.png"))
    panels = []
    for name, yaw, sub in (("horse_wagon", -0.7, "empty"), ("horse_wagon_loaded", -2.2, "loaded, from behind")):
        q, d = scene(name)
        panels.append(R.caption(R.render(q, yaw=yaw, pitch=0.3, ppb=34), d["label"], sub))
    R.sheet(panels, 2, "Horse-drawn supply wagon").save(os.path.join(out, "wagon.png"))
    q, d = scene("horse_wagon", False)
    R.caption(R.render(q, yaw=-1.5708, pitch=0.05, ppb=50), d["label"], "side view").save(os.path.join(out, "wagon_side.png"))


if __name__ == "__main__":
    main(sys.argv[1])

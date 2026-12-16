"""Adds the ships and landing boats (tools/blender_period_ships.py) to train_models/index.json: size, hitbox height, crew stations,
funnel, the first turret and its muzzle (the battery the captain lays), and the walkable deck stations.

    python tools/warship_index.py
"""
import json, os
import numpy as np

CULTURE_SHIPS = {"british", "american", "french", "german", "austrian", "italian", "spanish", "russian", "swedish", "dutch",
                 "ottoman", "south_american", "japanese", "chinese", "indian", "east_asian"}

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "train_models")
CLASSES = ["clipper", "steam_clipper", "man_of_war", "ironclad", "longboat", "flatboat",
           "steam_corvette", "steel_steamer", "torpedo_cruiser", "battleship", "submarine", "dreadnought", "destroyer", "troopship"]
GONE = ["cruiser", "carrier", "landing", "lcvp", "lct"]
DECKS = ("nav_deck_teak", "nav_deck_lino", "nav_deck_steel", "nav_deck_flight")
N = 16
HULLS = ("nav_hull", "nav_hull_dark", "nav_boot", "nav_wood_black", "nav_iron_black", "nav_copper", "nav_red", "nav_bottom")

ip = os.path.join(ROOT, "index.json")
idx = json.load(open(ip))
for g in GONE:                                                # the 20th-century ships (branch archive/ww2)
    idx.pop("ship_" + g, None)
for k in [k for k in idx if k.startswith("ship_") and k[5:].split("_loaded")[0] in CULTURE_SHIPS]:
    idx.pop(k)                                                # the old per-culture cargo ships: cargo goes by clipper now
for c in CLASSES:
    d = json.load(open(os.path.join(ROOT, "ship_" + c + ".json")))
    V = [(q["m"], np.array(q["v"]).reshape(4, 3), q.get("g")) for q in d["quads"]]
    allv = np.concatenate([v for _, v, _ in V])
    L = d["length"]
    hullv = np.concatenate([v for m, v, _ in V if m in HULLS or m.startswith("nav_hull")])
    e = {"length": L, "width": round(float(np.ptp(hullv[:, 2])), 2), "height": round(float(allv[:, 1].max()), 2),
         "hit": d["hit"], "crew": d["crew"], "warship": c, "kind": "ship"}
    if "chimney" in d: e["chimney"] = d["chimney"]
    for k in ("beach", "scale", "ramp", "muzzle"):                      # landing craft: run up the beach, drawn full size
        if k in d: e[k] = d[k]
    if "turret" in d:
        e["turret"] = d["turret"]
        tx = d["turret"][0]
        guns = [v for _, v, g in V if g and g[0] in ("n", "a") and abs(g[3] - tx) < 0.01]
        if guns:                                              # turret guns: the muzzle of the farthest barrel
            g = np.concatenate(guns)
            far = g[np.argmax(np.abs(g[:, 0] - tx))]
            e["muzzle"] = [round(float(far[0]), 2), round(float(far[1]), 2)]
    hullz = hullv
    decks = [v for m, v, _ in V if (m in DECKS or (c == "submarine" and m == "nav_hull_dark")) and np.ptp(v[:, 1]) < 0.4]
    st = []
    for i in range(N):
        x0 = -L / 2 + L * i / N; x1 = x0 + L / N; xc = (x0 + x1) / 2
        ys = [v[:, 1].mean() for v in decks if v[:, 0].min() <= xc <= v[:, 0].max() and v[:, 2].min() <= 0.1 and v[:, 2].max() >= -0.1]
        near = hullz[(hullz[:, 0] >= x0) & (hullz[:, 0] <= x1)]
        half = float(np.abs(near[:, 2]).max()) if len(near) else 0.0
        if c == "carrier":                                   # the flight deck overhangs the hull
            half = 17.0 if -125 <= xc <= 120 else half
        y = float(max(ys)) if ys else (st[-1][0] if st else 0.0)
        st.append([round(y, 2), round(half, 2)])
    e["deck"] = st
    idx["ship_" + c] = e
    print(c, e.get("turret"), e.get("muzzle"), [s[0] for s in st])
json.dump(idx, open(ip, "w", encoding="utf-8", newline=chr(10)), indent=1, sort_keys=True)

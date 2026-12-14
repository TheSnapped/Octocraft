"""The low-freeboard turret ship ("monitor", after USS Monitor, 1862) and the steam frigate alias.

Writes to assets/octocraft/train_models/:
    ship_monitor.json, ship_monitor_<culture>.json   the mesh (cultures: every ship_ironclad_<culture>.json); the
                                                     variants differ only by the ensign quads
    ship_frigate.json, ship_frigate_<culture>.json   aliases of the man-of-war mesh, drawn at scale 0.4
    index.json                                       adds "ship_monitor" (derived like tools/warship_index.py)
                                                     and "ship_frigate" (the man-of-war entry, scale 0.4)
and the 16x16 item icons textures/item/frigate.png, monitor.png.

Same quad format as tools/blender_period_ships.py: metres, origin at the hull centre on the waterline, +x forward,
y up, +z starboard; uv tiles every 4 m; "g" animated groups: ("t", x, y, 0, 0) the turret traversing about the
vertical through (x, 0), ("n", muzzle-face x, trunnion y, turret x, 0) its guns.

    python tools/gen_monitor.py
"""
import json
import math
import os
import re

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "octocraft")
ROOT = os.path.join(ASSETS, "train_models")
ITEMS = os.path.join(ASSETS, "textures", "item")

L, B = 52.0, 12.6               # the iron raft
D = 0.6                         # its deck: the freeboard
RAFT_BOT = -1.0                 # the armour belt reaches 1 m below the water
FLAT = 17.0                     # the raft is parallel-sided over |x| < FLAT, rounding to a point at the ends
LOW_L, LOW_B, T = 40.0, 10.0, 3.2   # the lower hull under the raft
TX, TR, TH = 3.0, 3.05, 2.7     # the turret: centre x, radius, height
TSIDES = 20
GUN_Y = D + 1.25                # the gun axis
GUN_Z = 0.85                    # the two guns either side of the turret's axis
GUN_R, GUN_OUT = 0.3, 0.75      # muzzle radius, length out of the port
PILOT_X = 20.0                  # the pilot house
FUNNEL_X, FUNNEL_R, FUNNEL_H = -14.0, 0.6, 1.8
STAFF_X, STAFF_TOP = -24.0, 8.2

S = 0.25                        # uv: tiles per metre

QUADS = []
GROUP = [None]


def q(m, pts, uv, c=None):
    pts = [tuple(float(a) for a in p) for p in pts]
    d = {"m": m, "v": [round(a, 4) for p in pts for a in p], "uv": [round(a, 4) for t in uv for a in t],
         "c": c or [1.0, 1.0, 1.0, 1.0]}
    if GROUP[0]:
        d["g"] = list(GROUP[0])
    QUADS.append(d)


def uv_side(pts):
    """a mostly vertical face: u along its horizontal extent, v down the height"""
    p = np.array(pts, float)
    dx, dz = np.ptp(p[:, 0]), np.ptp(p[:, 2])
    h = p[:, 0] if dx >= dz else p[:, 2]
    return [(a * S, -y * S) for a, y in zip(h, p[:, 1])]


def uv_flat(pts):
    return [(p[0] * S, p[2] * S) for p in pts]


def side(m, pts, c=None):
    q(m, pts, uv_side(pts), c)


def flat(m, pts, c=None):
    q(m, pts, uv_flat(pts), c)


def box(m, x0, x1, y0, y1, z0, z1, top=None, bottom=True):
    side(m, [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)])
    side(m, [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)])
    side(m, [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)])
    side(m, [(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)])
    flat(top or m, [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)])
    if bottom:
        flat(m, [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)])


def ring(r, n, phase=0.0):
    return [(r * math.cos(phase + 2 * math.pi * i / n), r * math.sin(phase + 2 * math.pi * i / n)) for i in range(n)]


def cyl_y(m, x, z, r, y0, y1, n, top=None, bottom=False, c=None):
    """a vertical prism; the caps are fans of 4-corner quads"""
    pts = ring(r, n, math.pi / n)
    per = 2 * math.pi * r
    for i in range(n):
        (a, b), (e, f) = pts[i], pts[(i + 1) % n]
        u0, u1 = per * i / n * S, per * (i + 1) / n * S
        q(m, [(x + a, y0, z + b), (x + e, y0, z + f), (x + e, y1, z + f), (x + a, y1, z + b)],
          [(u0, -y0 * S), (u1, -y0 * S), (u1, -y1 * S), (u0, -y1 * S)], c)
    for y, mm, want in ((y1, top or m, True), (y0, m, bottom)):
        if not want:
            continue
        for i in range(0, n, 2):
            ring_pts = [(x, y, z)] + [(x + pts[(i + k) % n][0], y, z + pts[(i + k) % n][1]) for k in range(3)]
            flat(mm, ring_pts)


def cyl_x(m, x0, x1, y, z, r, n, phase=math.pi / 2):
    """a horizontal tube along x with a cap at the far end"""
    pts = ring(r, n, phase)
    per = 2 * math.pi * r
    for i in range(n):
        (a, b), (e, f) = pts[i], pts[(i + 1) % n]
        u0, u1 = per * i / n * S, per * (i + 1) / n * S
        q(m, [(x0, y + a, z + b), (x1, y + a, z + b), (x1, y + e, z + f), (x0, y + e, z + f)],
          [(x0 * S, u0), (x1 * S, u0), (x1 * S, u1), (x0 * S, u1)])
    for i in range(0, n, 2):
        cap = [(x1, y, z)] + [(x1, y + pts[(i + k) % n][0], z + pts[(i + k) % n][1]) for k in range(3)]
        q("nav_dark", cap, [(p[2] * S, -p[1] * S) for p in cap])


def raft_half(x):
    a = abs(x)
    if a <= FLAT:
        return B / 2
    t = min(1.0, (a - FLAT) / (L / 2 - FLAT))
    return B / 2 * math.sqrt(max(0.0, 1 - t * t))


def low_half(x, y):
    """the lower hull: wall-sided under the raft, narrowing to the flat bottom, pointed at both ends"""
    a = abs(x)
    plan = 1.0 if a <= 10 else max(0.0, 1 - ((a - 10) / (LOW_L / 2 - 10)) ** 1.5)
    t = (RAFT_BOT - y) / (RAFT_BOT + T)                       # 0 at the raft, 1 at the keel
    return LOW_B / 2 * plan * (1 - 0.35 * t * t)


def build(culture):
    QUADS.clear()
    GROUP[0] = None
    # --- the raft: flat deck, iron sides down to the belt, flat underside
    xs = sorted(set([round(x, 3) for x in np.linspace(-L / 2, L / 2, 27)] +
                    [round(s * (FLAT + (L / 2 - FLAT) * k / 6), 3) for s in (-1, 1) for k in range(1, 6)]))
    for xa, xb in zip(xs, xs[1:]):
        ha, hb = raft_half(xa), raft_half(xb)
        flat("nav_deck_steel", [(xa, D, -ha), (xb, D, -hb), (xb, D, hb), (xa, D, ha)])
        flat("nav_iron_black", [(xa, RAFT_BOT, -ha), (xb, RAFT_BOT, -hb), (xb, RAFT_BOT, hb), (xa, RAFT_BOT, ha)],
             c=[0.6] * 4)
        for s in (-1, 1):
            side("nav_iron_black", [(xa, RAFT_BOT, s * ha), (xb, RAFT_BOT, s * hb), (xb, D, s * hb), (xa, D, s * ha)],
                 c=[0.75, 0.75, 1.0, 1.0])
    # --- the lower hull, red below the raft
    lx = list(np.linspace(-LOW_L / 2, LOW_L / 2, 17))
    ys = [RAFT_BOT, -2.1, -T]
    for xa, xb in zip(lx, lx[1:]):
        for ya, yb in zip(ys, ys[1:]):
            for s in (-1, 1):
                side("nav_red", [(xa, ya, s * low_half(xa, ya)), (xb, ya, s * low_half(xb, ya)),
                                 (xb, yb, s * low_half(xb, yb)), (xa, yb, s * low_half(xa, yb))],
                     c=[0.8, 0.8, 0.6, 0.6])
        flat("nav_red", [(xa, -T, -low_half(xa, -T)), (xb, -T, -low_half(xb, -T)),
                         (xb, -T, low_half(xb, -T)), (xa, -T, low_half(xa, -T))], c=[0.5] * 4)
    # the rudder and screw well aft, under the overhang
    box("nav_iron_black", -LOW_L / 2 - 2.6, -LOW_L / 2 - 1.4, -T + 0.2, RAFT_BOT, -0.12, 0.12)
    cyl_x("nav_bronze", -LOW_L / 2 - 1.3, -LOW_L / 2 - 0.4, -2.0, 0.0, 0.9, 8)
    # --- the turret, revolving
    GROUP[0] = ("t", TX, D, 0.0, 0.0)
    cyl_y("nav_iron_black", TX, 0.0, TR, D, D + TH, TSIDES, top="nav_dark")
    for s in (-1, 1):                                          # the gun ports in its forward face
        box("nav_dark", TX + TR - 0.08, TX + TR + 0.06, GUN_Y - 0.45, GUN_Y + 0.45, s * GUN_Z - 0.45, s * GUN_Z + 0.45)
    box("nav_dark", TX - 1.0, TX + 1.0, D + TH, D + TH + 0.12, -1.0, 1.0)     # the roof hatch
    GROUP[0] = ("n", TX + TR, GUN_Y, TX, 0.0)
    for s in (-1, 1):                                          # the two Dahlgrens' muzzles
        cyl_x("nav_dark", TX + TR - 0.3, TX + TR + GUN_OUT, GUN_Y, s * GUN_Z, GUN_R, 12)
    GROUP[0] = None
    # --- the pilot house near the bow
    box("nav_iron_black", PILOT_X - 0.75, PILOT_X + 0.75, D, D + 1.2, -0.75, 0.75, top="nav_dark", bottom=False)
    box("nav_dark", PILOT_X - 0.76, PILOT_X + 0.76, D + 0.85, D + 0.95, -0.76, 0.76, bottom=False)   # sight slits
    # --- the low funnel aft and the two air intakes
    cyl_y("nav_dark", FUNNEL_X, 0.0, FUNNEL_R, D, D + FUNNEL_H, 12, top="nav_dark")
    for z in (-1.6, 1.6):
        box("nav_iron_black", -10.6, -9.4, D, D + 1.0, z - 0.6, z + 0.6, top="nav_dark", bottom=False)
    # --- the flagstaff at the stern and the ensign: a 4 m flag on the 4 m tile grid, streaming aft
    cyl_y("nav_spar", STAFF_X, 0.0, 0.08, D, STAFF_TOP, 6)
    if culture:
        x0, x1, y0, y1 = STAFF_X - 4.0, STAFF_X, 4.0, 8.0
        box("nav_flag_" + culture, x0, x1, y0, y1, -0.025, 0.025)
    return list(QUADS)


GUN_FAR = TX + TR + GUN_OUT


def meta(name, culture):
    return {"name": name, "label": "Monitor (turret ship)", "length": L,
            "crew": [[TX, round(D + TH + 0.12, 2), 0.0], [-6.0, D, 2.0], [-6.0, D, -2.0]],
            "hit": 1.5, "warship": "monitor", "chimney": [FUNNEL_X, round(D + FUNNEL_H, 2)],
            "turret": [TX, 0.0], "turrets": [[TX, 0.0]], "muzzle": [round(GUN_FAR, 2), round(GUN_Y, 2)]}


def write(path, d):
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(d, f, separators=(",", ":"))
        f.write("\n")


# ---------------------------------------------------------------- index entry, as tools/warship_index.py derives it
DECKS = ("nav_deck_teak", "nav_deck_steel", "nav_deck_flight")
HULLS = ("nav_hull", "nav_hull_dark", "nav_boot", "nav_wood_black", "nav_iron_black", "nav_copper", "nav_red", "nav_bottom")
N = 16


def index_entry(d, c):
    V = [(qq["m"], np.array(qq["v"]).reshape(4, 3), qq.get("g")) for qq in d["quads"]]
    allv = np.concatenate([v for _, v, _ in V])
    Ln = d["length"]
    hullv = np.concatenate([v for m, v, _ in V if m in HULLS])
    e = {"length": Ln, "width": round(float(np.ptp(hullv[:, 2])), 2), "height": round(float(allv[:, 1].max()), 2),
         "hit": d["hit"], "crew": d["crew"], "warship": c, "kind": "ship"}
    if "chimney" in d: e["chimney"] = d["chimney"]
    for k in ("beach", "scale", "ramp", "muzzle"):
        if k in d: e[k] = d[k]
    if "turret" in d:
        e["turret"] = d["turret"]
        tx = d["turret"][0]
        guns = [v for _, v, g in V if g and g[0] in ("n", "a") and abs(g[3] - tx) < 0.01]
        if guns:
            g = np.concatenate(guns)
            far = g[np.argmax(np.abs(g[:, 0] - tx))]
            e["muzzle"] = [round(float(far[0]), 2), round(float(far[1]), 2)]
    decks = [v for m, v, _ in V if m in DECKS and np.ptp(v[:, 1]) < 0.4]
    st = []
    for i in range(N):
        x0 = -Ln / 2 + Ln * i / N; x1 = x0 + Ln / N; xc = (x0 + x1) / 2
        ys = [v[:, 1].mean() for v in decks if v[:, 0].min() <= xc <= v[:, 0].max() and v[:, 2].min() <= 0.1 and v[:, 2].max() >= -0.1]
        near = hullv[(hullv[:, 0] >= x0) & (hullv[:, 0] <= x1)]
        half = float(np.abs(near[:, 2]).max()) if len(near) else 0.0
        y = float(max(ys)) if ys else (st[-1][0] if st else 0.0)
        st.append([round(y, 2), round(half, 2)])
    e["deck"] = st
    return e


# ---------------------------------------------------------------- the item icons
def icons():
    from PIL import Image
    mow = Image.open(os.path.join(ITEMS, "man_of_war.png")).convert("RGBA")
    fr = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(9):                                         # the three masts, lowered two rows
        for x in range(16):
            fr.putpixel((x, y + 2), mow.getpixel((x, y)))
    for src, dst in ((9, 11), (10, 12), (11, 13), (14, 14), (15, 15)):   # one gun deck: the hull two rows shallower
        for x in range(16):
            fr.putpixel((x, dst), mow.getpixel((x, src)))
    fr.save(os.path.join(ITEMS, "frigate.png"))

    O = (30, 26, 24, 255)                                      # the outline the ship icons share
    K = (40, 38, 38, 255)                                      # gun/funnel dark
    BR = (92, 64, 40, 255)                                     # the staff
    art = [
        "................",
        "................",
        "................",
        "................",
        "................",
        ".b..............",
        ".bO.............",
        ".bfO...OOO......",
        ".bOO..OtttO.....",
        ".b..OOtsssOkk.O.",
        ".b..OkOsssOOOOkO",
        "OhhhhhhhhhhhhhhO",
        "OwwwwwwwwwwwwwwO",
        ".OwwwwwwwwwwwwO.",
        "..OOOOOOOOOOOO..",
        "................",
    ]
    mo = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(art):
        for x, ch in enumerate(row):
            if ch == ".":
                continue
            if ch == "O": p = O
            elif ch == "k": p = K
            elif ch == "b": p = BR
            elif ch == "f": p = (178, 40, 40, 255)                 # the ensign
            elif ch == "t": p = (96, 96, 102, 255)                 # turret top, lit
            elif ch == "s": p = (78 - (x - 7) * 6, 78 - (x - 7) * 6, 84 - (x - 7) * 6, 255)
            elif ch == "h": p = (74 - x, 74 - x, 78 - x, 255)       # the deck edge
            else: v = 32 - (x + y) // 3; p = (v, v, v + 3, 255)  # the hull
            mo.putpixel((x, y), p)
    mo.save(os.path.join(ITEMS, "monitor.png"))


def main():
    cultures = sorted(m.group(1) for f in os.listdir(ROOT) for m in [re.fullmatch(r"ship_ironclad_(\w+)\.json", f)] if m)
    generic = dict(meta("ship_monitor", None), quads=build(None))
    write(os.path.join(ROOT, "ship_monitor.json"), generic)
    for c in cultures:
        write(os.path.join(ROOT, "ship_monitor_" + c + ".json"), dict(meta("ship_monitor_" + c, c), quads=build(c)))

    frig = {"label": "Steam frigate", "scale": 0.4, "length": 62.0}
    write(os.path.join(ROOT, "ship_frigate.json"), dict(name="ship_frigate", alias="ship_man_of_war", **frig))
    fc = sorted(m.group(1) for f in os.listdir(ROOT) for m in [re.fullmatch(r"ship_man_of_war_(\w+)\.json", f)] if m)
    for c in fc:
        write(os.path.join(ROOT, "ship_frigate_" + c + ".json"),
              dict(name="ship_frigate_" + c, alias="ship_man_of_war_" + c, **frig))

    ip = os.path.join(ROOT, "index.json")
    idx = json.load(open(ip, encoding="utf-8"))
    e = dict(idx["ship_man_of_war"]); e["scale"] = 0.4; e["warship"] = "frigate"
    idx["ship_frigate"] = e
    idx["ship_monitor"] = index_entry(generic, "monitor")
    with open(ip, "w", encoding="utf-8", newline="\n") as f:
        json.dump(idx, f, indent=1, sort_keys=True)
    icons()
    print("monitor cultures", cultures, "frigate cultures", fc)


if __name__ == "__main__":
    main()

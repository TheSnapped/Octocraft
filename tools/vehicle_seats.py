"""Passenger seats for the ground vehicles, written into train_models/index.json ("crew": the driver first).

    python tools/vehicle_seats.py

- trucks: driver, co-driver, and a squad of 8 on two benches in the bed (facing in);
- tracked APCs (half-tracks, carriers big enough): driver, commander and a squad of 8 in the troop compartment;
- the T-34 (tank_eastern_european): its crew plus 8 tank riders on the engine deck and round the turret;
- horse wagon: driver and one beside him.
Seats are hip points in model metres (x forward, y up, z right). Armoured cars, jeeps, other tanks and aircraft keep
their crew seats. Run again after re-importing models (it starts from the model's own seat/crew each time).
"""
import json
import os

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "train_models")
SQUAD = 8
INDEX = os.path.join(ROOT, "index.json")


def quads(name):
    with open(os.path.join(ROOT, name + ".json")) as f:
        return json.load(f)["quads"]


def top(qs, x, z, ok=lambda q: True, below=99.0):
    """the highest surface under (x, z) among the faces ok() accepts, under `below`"""
    best = None
    for q in qs:
        if not ok(q):
            continue
        v = q["v"]
        xs, ys, zs = v[0::3], v[1::3], v[2::3]
        if min(xs) - 0.05 <= x <= max(xs) + 0.05 and min(zs) - 0.05 <= z <= max(zs) + 0.05:
            y = max(ys)
            if y < below and (best is None or y > best):
                best = y
    return best


def solid(q):
    g = q.get("g")
    return not (g and g[0] in "wtekrlgp") and not q["m"].startswith("vehg_") and q["m"] not in ("glass", "harness")


HEAD = 1.3          # a seated player's head top above the seat point (the hips sit 0.15 above it)


def roof(qs, x, z, y):
    """the lowest face over (x, z) above the seat at y (cab roof, tarp), or None when open-topped"""
    best = None
    for q in qs:
        if not solid(q):
            continue
        v = q["v"]
        xs, ys, zs = v[0::3], v[1::3], v[2::3]
        if min(xs) <= x <= max(xs) and min(zs) <= z <= max(zs) and min(ys) > y + 0.5:
            if best is None or min(ys) < best:
                best = min(ys)
    return best


def headroom(qs, seats, floor=None):
    """lowers seats whose head would go through the roof (never below the floor they sit on)"""
    out = []
    for x, y, z in seats:
        rs = [roof(qs, x + dx, z + dz, y) for dx in (-0.26, 0, 0.26) for dz in (-0.26, 0, 0.26)]   # the whole head
        rs = [r for r in rs if r is not None]
        r = min(rs) if rs else None
        if r is not None and y + HEAD > r:
            y = max(r - HEAD, (floor if floor is not None else y - 0.5))
        out.append([x, round(y, 3), z])
    return out


def bench(x0, x1, z, y, n=4):
    step = (x1 - x0) / n
    return [[round(x0 + step * (i + 0.5), 3), round(y, 3), round(z, 3)] for i in range(n)]


def truck(name, m):
    qs = quads(name)
    bed = [q for q in qs if q["m"] == "bed_wood"]
    drv = m["seat"]
    seats = [drv, [drv[0], drv[1], -drv[2]]]
    if not bed:
        return seats
    xs = [c for q in bed for c in q["v"][0::3]]
    zs = [c for q in bed for c in q["v"][2::3]]
    floor = min(max(q["v"][1::3]) for q in bed if max(q["v"][1::3]) - min(q["v"][1::3]) < 0.02)   # the flat boards
    x0, x1 = min(xs) + 0.35, max(xs) - 0.3
    hw = (max(zs) - min(zs)) / 2 - 0.62
    for z in (hw, -hw):
        seats += headroom(qs, bench(x0, x1, z, floor + 0.42), floor + 0.02)
    return headroom(qs, seats[:2]) + seats[2:]


def apc(name, m):
    crew = m["crew"]
    drv = crew[0]
    w, L = m["width"], m["length"]
    floor = min(c[1] for c in crew)                                  # the compartment's seats sit lowest
    seats = [drv, crew[1] if len(crew) > 1 else [drv[0], drv[1], -drv[2]]]
    x1 = drv[0] - 0.85
    x0 = -L / 2 + 0.4
    if x1 - x0 < 1.6:                                                # a small carrier: squad sits on the back deck too
        x0 = -L / 2 + 0.2
    hw = w / 2 - 0.5
    n = max(2, min(SQUAD // 2, int((x1 - x0) / 0.55)))              # elbow room: a small carrier takes fewer
    for z in (hw, -hw):
        seats += bench(x0, x1, z, floor, n)
    return seats


def t34(name, m):
    qs = quads(name)
    seats = [list(c) for c in m["crew"]]
    L = m["length"]
    tx = m["turret"][0]
    x0, x1 = -L / 2 + 0.45, tx + 0.35
    for z in (1.02, -1.02):
        for x, _, _ in bench(x0, x1, z, 0):
            y = top(qs, x, z, solid)
            seats.append([x, round((y if y is not None else 1.5) - 0.1, 3), z])   # sat on the deck
    return seats


def main():
    with open(INDEX) as f:
        idx = json.load(f)
    for name, m in idx.items():
        kind = name.split("_")[0]
        base = m.get("crew_base")
        if base is not None:                                         # start from the imported crew every time
            m["crew"] = base
        if kind == "truck":
            m["crew"] = truck(name, m)
        elif kind == "apc" and m.get("tracks") and m["length"] > 3.5:
            m.setdefault("crew_base", m["crew"])
            m["crew"] = apc(name, m)
        elif name == "tank_eastern_european":
            m.setdefault("crew_base", m["crew"])
            m["crew"] = t34(name, m)
        elif kind == "horse":
            s = m["seat"]
            m["crew"] = [s, [s[0], s[1], -s[2]]]
        else:
            continue
        m["riders"] = len(m["crew"]) - (len(m.get("crew_base", [])) or 2)
        print(f"{name:32s} seats {len(m['crew']):2d}")
    with open(INDEX, "w", encoding="utf-8", newline=chr(10)) as f:
        json.dump(idx, f, indent=1, sort_keys=True)


if __name__ == "__main__":
    main()

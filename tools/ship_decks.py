"""Writes each ship's walkable deck profile into train_models/index.json: "deck" = 16 stations bow-to-stern-ordered
from the stern (x = -L/2) to the bow, each [deck height, half beam] in model metres. VehicleSizes turns these into
collision boxes so players can walk the decks (the game draws and sizes ships at half scale)."""
import json, os
import numpy as np

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "train_models")
N = 16


def profile(path, length):
    d = json.load(open(path))
    deck = [np.array(q["v"]).reshape(4, 3) for q in d["quads"] if q["m"] == "ship_deck"]
    hull = np.concatenate([np.array(q["v"]).reshape(4, 3) for q in d["quads"] if q["m"] in ("ship_bulwark",) or q["m"].startswith("hull_")])
    out = []
    for i in range(N):
        x0 = -length / 2 + length * i / N
        x1 = x0 + length / N
        xc = (x0 + x1) / 2
        ys = [q[:, 1].mean() for q in deck
              if q[:, 1].max() - q[:, 1].min() < 0.3 and q[:, 0].min() <= xc <= q[:, 0].max() and q[:, 2].min() <= 0.05 and q[:, 2].max() >= -0.05]
        near = hull[(hull[:, 0] >= x0) & (hull[:, 0] <= x1)]
        half = float(np.abs(near[:, 2]).max()) if len(near) else 0.0
        y = float(max(ys)) if ys else (out[-1][0] if out else 0.0)
        out.append([round(y, 2), round(half, 2)])
    return out


def main():
    ip = os.path.join(ROOT, "index.json")
    idx = json.load(open(ip, encoding="utf-8"))
    for name, e in idx.items():
        if not name.startswith("ship_"):
            continue
        e["deck"] = profile(os.path.join(ROOT, name + ".json"), e["length"])
        print(name, e["deck"][::4])
    json.dump(idx, open(ip, "w", encoding="utf-8", newline="\n"), indent=1, sort_keys=True)


if __name__ == "__main__":
    main()

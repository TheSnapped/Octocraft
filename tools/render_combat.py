"""Sample renders of the combat vehicles (tools/combat.py), as the game loads them, with the animated parts posed.

    python tools/render_combat.py <out dir>

Writes tanks.png, apcs.png, jeeps.png, cas.png, fighters.png, bombers.png, recon.png (each culture's type, a
1.8 m soldier for scale), flight.png (aircraft in flight: gear up, propellers turning, banked) and
animation.png (a tank's turret traverse, gun elevation, track and wheel motion; propeller and gear states).
"""
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

import combat
import trains
from render_trains import load, placed, render, caption, sheet, font

CULTURES = combat.CULTURES


def pose(quads_raw, d, turret=0.0, gun=0.0, travel=0.0, spin=0.0, gear=True):
    """applies the animated groups like TrainModels.render does"""
    out = []
    tur = d.get("turret") or [0, 0]
    for q in d["quads"]:
        v = np.array(q["v"], float).reshape(4, 3)
        uv = np.array(q["uv"], float).reshape(4, 2)
        g = q.get("g")
        if g:
            k, px, py, val = g[0], g[1], g[2], g[3]
            pz = g[4] if len(g) > 4 else 0.0
            if k == "g" and not gear:
                continue
            if k == "w":
                a = -travel / (math.copysign(max(0.05, abs(val)), val))
                v = rot_z(v, px, py, a)
            elif k == "k":
                uv = uv.copy()
                uv[:, 0] += travel * val
            elif k == "r":
                v = rot_x(v, py, pz, spin * val)
            elif k == "t":
                v = rot_y(v, px, pz, turret)
            elif k == "e":
                v = rot_z(v, px, py, gun)
                v = rot_y(v, tur[0], tur[1], turret)
        out.append((q["m"], v, uv))
    return out


def rot_z(v, px, py, a):
    c, s = math.cos(a), math.sin(a)
    x, y = v[:, 0] - px, v[:, 1] - py
    v = v.copy()
    v[:, 0], v[:, 1] = px + x * c - y * s, py + x * s + y * c
    return v


def rot_x(v, py, pz, a):
    c, s = math.cos(a), math.sin(a)
    y, z = v[:, 1] - py, v[:, 2] - pz
    v = v.copy()
    v[:, 1], v[:, 2] = py + y * c - z * s, pz + y * s + z * c
    return v


def rot_y(v, px, pz, a):
    """yaw left (towards -z) for positive a, seen from above with +x forward"""
    c, s = math.cos(a), math.sin(a)
    x, z = v[:, 0] - px, v[:, 2] - pz
    v = v.copy()
    v[:, 0], v[:, 2] = px + x * c + z * s, pz - x * s + z * c
    return v


def ground_stance(quads, d):
    p = math.radians(d.get("pitch", 0))
    gx = d.get("gear_x", 0)
    if not p:
        return quads
    return [(m, rot_z(v, gx, 0.0, p), uv) for m, v, uv in quads]


def ground(L, W, mat="grass"):
    hx, hz = L / 2 + 2, W / 2 + 2
    return [(mat, np.array([[-hx, -0.01, -hz], [hx, -0.01, -hz], [hx, -0.01, hz], [-hx, -0.01, hz]], float),
             np.array([[-hx, -hz], [hx, -hz], [hx, hz], [-hx, hz]], float))]


def scene(name, **kw):
    d, _ = load(name)
    q = pose(None, d, **kw)
    if d.get("aircraft"):
        q = ground_stance(q, d)
    w = max(abs(z) for qq in d["quads"] for z in qq["v"][2::3]) * 2 if not d.get("aircraft") else 2.4
    fig = placed(load("figure")[1], d["length"] * 0.15, -w / 2 - 1.2)
    return q + fig, d


def main(out):
    os.makedirs(out, exist_ok=True)
    trains.figure().save()
    kinds = [("tank", "tanks", "Tanks", 44, -0.6), ("apc", "apcs", "Armoured personnel carriers and armoured cars", 44, -0.6),
             ("jeep", "jeeps", "Light cars", 60, -0.6), ("cas", "cas", "Close air support", 24, -0.75),
             ("fighter", "fighters", "Fighters", 26, -0.75), ("bomber", "bombers", "Bombers", 13, -0.75),
             ("recon", "recon", "Reconnaissance and liaison", 26, -0.75)]
    only = sys.argv[2:] if len(sys.argv) > 2 else None
    for kind, fname, title, ppb, yaw in kinds:
        if only and kind not in only:
            continue
        panels = []
        for c in CULTURES:
            name = f"{kind}_{c}"
            q, d = scene(name, turret=0.35 if kind in ("tank", "apc") else 0.0, gun=0.06, spin=0.3)
            im = render(q, yaw=yaw, pitch=0.38, ppb=ppb)
            panels.append(caption(im, d["label"], c.replace("_", " ").title() + f" culture - {d['length']:.1f} m long"))
            print("rendered", name, flush=True)
        sheet(panels, 2, f"Octocraft - {title} by culture (1 block = 1 m; soldier 1.8 m for scale)").save(os.path.join(out, fname + ".png"))
    if not only or "flight" in only:
        panels = []
        for kind in ("cas", "fighter", "bomber", "recon"):
            for c in ("anglo_american", "central_european", "north_african"):
                name = f"{kind}_{c}"
                d, _ = load(name)
                q = pose(None, d, gear=False, spin=0.5)
                q = [(m, rot_x(v, 0, 0, -0.3), uv) for m, v, uv in q]           # banked
                im = render(q, yaw=-0.95, pitch=0.8, ppb=12 if kind == "bomber" else 24, bg=(196, 214, 230))
                panels.append(caption(im, d["label"] + " in flight", "propellers turning" + (", gear up" if any(q.get("g", [""])[0] == "g" for q in d["quads"]) else ", fixed gear")))
                print("rendered flight", name, flush=True)
        sheet(panels, 3, "Octocraft - aircraft in flight").save(os.path.join(out, "flight.png"))
    if not only or "animation" in only:
        panels = []
        nm = "tank_anglo_american"
        for lab, kw in [("Turret ahead", dict()), ("Turret traversed 45 degrees", dict(turret=0.785)),
                        ("Turret traversed 90 degrees, gun raised 12 degrees", dict(turret=-1.57, gun=0.21)),
                        ("Driven 0.3 m: tracks and wheels move", dict(travel=0.3))]:
            d, _ = load(nm)
            q = pose(None, d, **kw)
            panels.append(caption(render(q, yaw=-0.5, pitch=0.42, ppb=44), lab, d["label"]))
        nm = "fighter_anglo_american"
        for lab, kw in [("Propeller at rest, gear down", dict()), ("Propeller turning", dict(spin=0.4)),
                        ("Gear up (in flight)", dict(gear=False, spin=0.8))]:
            d, _ = load(nm)
            q = pose(None, d, **kw)
            if kw.get("gear", True):
                q = ground_stance(q, d)
            panels.append(caption(render(q, yaw=-0.9, pitch=0.3, ppb=26), lab, d["label"]))
        sheet(panels, 2, "Octocraft - animated parts").save(os.path.join(out, "animation.png"))
        print("rendered animation")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "combat_samples")

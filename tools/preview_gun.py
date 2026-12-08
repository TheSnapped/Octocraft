"""Preview a hand-held weapon: python tools/preview_gun.py <wpn_name> <out.png> [ppb]"""
import math, sys
from render_trains import load, render, caption, sheet

name, out = sys.argv[1], sys.argv[2]
ppb = int(sys.argv[3]) if len(sys.argv) > 3 else 700
d, q = load(name)
views = [(-math.pi / 2 + 0.001, 0.02, "side"), (-1.0, 0.35, "three-quarter"), (math.pi / 2 - 0.25, 0.25, "left"), (-2.6, 0.45, "rear")]
sheet([caption(render(q, yaw=y, pitch=p, ppb=ppb), lab, d.get("label", name)) for y, p, lab in views], 2, name).save(out)

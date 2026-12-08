"""Quick multi-angle preview of one model: python tools/preview_model.py <model> <out.png> [ppb]"""
import math
import sys

from PIL import Image

from render_combat import pose, ground_stance, rot_y
from render_trains import load, placed, render, caption, sheet

name, out = sys.argv[1], sys.argv[2]
ppb = int(sys.argv[3]) if len(sys.argv) > 3 else 60
d, _ = load(name)
views = [(-0.6, 0.35, "front three-quarter"), (-2.5, 0.35, "rear three-quarter"), (-math.pi / 2 + 0.001, 0.02, "side"),
         (-0.9, 1.1, "from above")]
panels = []
for yaw, pitch, lab in views:
    q = pose(None, d, turret=0.0, gun=0.0, spin=0.3)
    if d.get("aircraft"):
        q = ground_stance(q, d)
    q = q + placed(load("figure")[1], d["length"] * 0.1, -3.2)
    panels.append(caption(render(q, yaw=yaw, pitch=pitch, ppb=ppb), lab, d.get("label", name)))
sheet(panels, 2, name).save(out)

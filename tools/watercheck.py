"""Water in a building must stay in it: a regression check over the structure .nbt files.

Every water block (water itself, or a block waterlogged=true) needs, on each side and below, more water or a
block that holds it: not air, not a passable or partial block water flows through or out of (a fence, a pane,
a slab's open half, a plant). Water on the footprint's edge, facing the open terrain, leaks; so does water on
the bottom layer over an open side. Water flowing ("level" above 0) is never placed.

    python watercheck.py                 # every building
    python watercheck.py farm/           # those whose path contains the text
Exit status 1 when any building leaks.
"""
import glob
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from entrancecheck import ROOT, load  # noqa: E402

# blocks flowing water washes away or runs into (Minecraft's FlowingFluid: a block holds water back unless it is
# air or "replaceable" by fluid; waterloggable blocks - slabs, stairs, fences, panes, walls, leaves - never take
# flowing water, and doors, signs and ladders block it)
HOLES = ("sapling", "flower", "short_grass", "tall_grass", "fern", "sweet_berry_bush", "dead_bush", "torch",
         "redstone_wire", "wheat", "carrots", "potatoes", "beetroots", "_stem", "carpet", "cobweb", "vine",
         "dandelion", "poppy", "orchid", "allium", "azure_bluet", "tulip", "oxeye_daisy", "cornflower",
         "lily_of_the_valley", "rose_bush", "peony", "lilac", "sunflower", "tripwire", "cocoa")


def wet(e):
    return e is not None and (e[0] in ("water", "bubble_column", "seagrass", "tall_seagrass", "kelp", "kelp_plant")
                              or e[1].get("waterlogged") == "true")


def holds(e, face=None):
    """does block e keep flowing water out of its cell?"""
    if e is None:
        return False
    n, p = e
    if n == "snow":                         # a snow layer is washed away, a snow block isn't
        return False
    return not any(w in n for w in HOLES)


def check(path):
    (sx, sy, sz), m = load(path)
    probs = []
    for (x, y, z), e in m.items():
        if not wet(e):
            continue
        if e[0] == "water" and e[1].get("level", "0") != "0":
            probs.append(f"flowing water at {x},{y},{z}")
        for dx, dy, dz, face in ((1, 0, 0, "side"), (-1, 0, 0, "side"), (0, 0, 1, "side"), (0, 0, -1, "side"),
                                 (0, -1, 0, "up")):
            nx, ny, nz = x + dx, y + dy, z + dz
            if ny < 0:
                continue                   # below the bottom layer: the ground
            if not (0 <= nx < sx and 0 <= nz < sz):
                probs.append(f"water at {x},{y},{z} on the footprint's edge, open to the terrain")
                continue
            n = m.get((nx, ny, nz))
            if wet(n) or holds(n, face):
                continue
            probs.append(f"water at {x},{y},{z} leaks into {n[0] if n else 'air'} at {nx},{ny},{nz}")
    return probs


def main(args):
    bad = 0
    for f in sorted(glob.glob(os.path.join(ROOT, "**", "*.nbt"), recursive=True)):
        name = os.path.relpath(f, ROOT).replace("\\", "/")[:-4]
        if args and not any(a in name for a in args):
            continue
        probs = check(f)
        if probs:
            bad += 1
            print(f"{name}: {len(probs)} leaks")
            for p in probs[:6]:
                print("   ", p)
    print(f"{bad} building(s) whose water gets out" if bad else "all water stays in its building")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

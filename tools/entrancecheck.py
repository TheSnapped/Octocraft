"""Can a player walk into and out of every building? A regression check over the structure .nbt files.

Models a player two blocks tall walking the template: level moves, a one-block step up (stairs and bottom slabs
need no jump; a full block needs headroom to jump), drops of any height, ladders and scaffolding climbed. Doors and
fence gates open. The outside is the ground ring around the footprint (feet at y = 1, the template's y = 0 being
the ground surface). A building's rooms are its covered standing places (a roof somewhere above the head); the
largest room must be reachable from outside and lead back out; other closed-off rooms of ROOM places or more
(attic voids under a roof, mostly) are listed with -v but don't fail the check.

    python entrancecheck.py                 # every building
    python entrancecheck.py american/       # those whose path contains the text
Exit status 1 when any building fails.
"""
import glob
import os
import sys
from collections import deque

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import nbt  # noqa: E402

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "data", "octocraft",
                    "structure")
ROOM = 9
# closed by design: nobody walks into a charcoal clamp
EXEMPT = {"industry/charcoal_kiln"}

PASS_WORDS = ("air", "carpet", "pressure_plate", "torch", "sign", "banner", "rail", "button", "lever", "redstone_wire",
              "vine", "cobweb", "wheat", "carrots", "potatoes", "beetroots", "sugar_cane", "sweet_berry_bush", "water",
              "seagrass", "kelp", "light", "tripwire", "string", "ladder", "scaffolding", "door", "fence_gate",
              "sapling", "short_grass", "tall_grass", "fern", "dead_bush", "candle", "head", "skull", "dandelion",
              "poppy", "orchid", "allium", "azure_bluet", "tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley",
              "rose_bush", "peony", "lilac", "sunflower", "pink_petals", "flower", "melon_stem", "pumpkin_stem",
              "cocoa", "lily_pad", "snow")
NOT_PASS = ("light_gray", "light_blue", "trapdoor", "iron_door", "snow_block", "flower_pot", "flowering_azalea_leaves")
TALL = ("fence", "_wall", "iron_bars", "pane", "chain")        # can't be stood on (or not sensibly)
LOW = ("stairs", "_slab", "_bed", "campfire", "farmland", "dirt_path", "daylight_detector", "stonecutter")
CLIMB = ("ladder", "scaffolding", "vine")


def short(n):
    return n.split(":", 1)[1] if ":" in n else n


def _v(x):
    return x.v if hasattr(x, "v") else x


def load(path):
    d = nbt.read_bytes(open(path, "rb").read())
    sx, sy, sz = (_v(v) for v in d["size"])
    pal = d["palette"] if "palette" in d else d["palettes"][0]
    pal = [(short(p["Name"]), p.get("Properties", {})) for p in pal]
    m = {}
    for b in d["blocks"]:
        e = pal[_v(b["state"])]
        if e[0] not in ("air", "cave_air", "structure_void"):
            m[tuple(_v(v) for v in b["pos"])] = e
    return (sx, sy, sz), m


class Walk:
    def __init__(self, size, blocks):
        self.sx, self.sy, self.sz = size
        self.m = blocks

    def inside(self, x, z):
        return 0 <= x < self.sx and 0 <= z < self.sz

    def at(self, x, y, z):
        if not self.inside(x, z) or y >= self.sy:
            return None                                      # open air outside the box
        if y < 0:
            return ("ground", {})
        return self.m.get((x, y, z))

    def clear(self, x, y, z):
        e = self.at(x, y, z)
        if e is None:
            return True
        n, p = e
        if n == "ground" or any(w in n for w in NOT_PASS):
            return False
        if n.endswith("_slab") and p.get("type") == "top":
            return False
        if n == "snow" and int(p.get("layers", "1")) > 2:
            return False
        return any(w in n for w in PASS_WORDS)

    def support(self, x, y, z):
        """the block under feet at y holds a player up"""
        e = self.at(x, y - 1, z)
        if e is None:
            return not self.inside(x, z) and y == 1
        n = e[0]
        if n == "ground":
            return True
        if any(w in n for w in CLIMB):
            return True
        if self.clear(x, y - 1, z):
            return False
        return not any(w in n for w in TALL)

    def climbable(self, x, y, z):
        e = self.at(x, y, z)
        return e is not None and any(w in e[0] for w in CLIMB)

    def stand(self, x, y, z):
        if not self.inside(x, z):
            return y == 1                                     # the ground ring around the building
        return y >= 0 and self.clear(x, y, z) and self.clear(x, y + 1, z) and (self.support(x, y, z) or self.climbable(x, y, z))

    def low(self, x, y, z):
        e = self.at(x, y, z)
        return e is not None and any(w in e[0] for w in LOW) and not (e[0].endswith("_slab") and e[1].get("type") != "bottom")

    def moves(self, c):
        x, y, z = c
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, nz = x + dx, z + dz
            if not (-1 <= nx <= self.sx and -1 <= nz <= self.sz):
                continue
            if self.stand(nx, y, nz):
                yield (nx, y, nz)
                continue
            if self.stand(nx, y + 1, nz) and (self.low(nx, y, nz) or self.clear(x, y + 2, z)):
                yield (nx, y + 1, nz)
                continue
            if self.clear(nx, y, nz) and self.clear(nx, y + 1, nz):     # step off and drop
                yy = y - 1
                while yy >= -1 and self.clear(nx, yy, nz) and not self.stand(nx, yy, nz):
                    yy -= 1
                if yy >= 0 and self.stand(nx, yy, nz) or (not self.inside(nx, nz) and yy == 1):
                    yield (nx, yy, nz)
        if self.climbable(x, y, z) or self.climbable(x, y + 1, z):
            if self.clear(x, y + 2, z) and self.stand(x, y + 1, z):
                yield (x, y + 1, z)
        if self.climbable(x, y - 1, z) and self.stand(x, y - 1, z):
            yield (x, y - 1, z)

    def covered(self, x, y, z):
        for yy in range(y + 2, self.sy):
            if not self.clear(x, yy, z):
                return True
        return False


def check(path):
    w = Walk(*load(path))
    cells = [(x, y, z) for x in range(w.sx) for y in range(w.sy) for z in range(w.sz) if w.stand(x, y, z)]
    ring = [(x, 1, z) for x in range(-1, w.sx + 1) for z in range(-1, w.sz + 1) if not w.inside(x, z)]
    graph = {}
    for c in cells + ring:
        graph[c] = list(w.moves(c))
    back = {c: [] for c in graph}
    for c, ns in graph.items():
        for n in ns:
            back.setdefault(n, []).append(c)

    def flood(adj):
        seen = set(ring)
        q = deque(ring)
        while q:
            c = q.popleft()
            for n in adj.get(c, ()):
                if n not in seen:
                    seen.add(n)
                    q.append(n)
        return seen

    into, outof = flood(graph), flood(back)
    rooms_cells = {c for c in cells if w.covered(*c)}
    rooms, seen = [], set()
    for c in rooms_cells:
        if c in seen:
            continue
        comp, q = [], deque([c])
        seen.add(c)
        while q:
            a = q.popleft()
            comp.append(a)
            for n in graph.get(a, []) + back.get(a, []):
                if n in rooms_cells and n not in seen:
                    seen.add(n)
                    q.append(n)
        rooms.append(comp)
    rooms.sort(key=len, reverse=True)
    problems = []
    for i, comp in enumerate(rooms):
        if i > 0 and len(comp) < ROOM:
            break
        if len(comp) < 4:
            break
        cin = any(c in into for c in comp)
        cout = any(c in outof for c in comp)
        if not (cin and cout):
            xs = sorted(c[0] for c in comp); ys = sorted(c[1] for c in comp); zs = sorted(c[2] for c in comp)
            what = "no way in or out" if not cin and not cout else ("no way in" if not cin else "no way out")
            if i > 0 and not VERBOSE:
                continue
            problems.append(f"{'main room' if i == 0 else '  (note) room'} of {len(comp)} places x{xs[0]}-{xs[-1]} y{ys[0]}-{ys[-1]} "
                            f"z{zs[0]}-{zs[-1]}: {what}")
    return problems


VERBOSE = False


def main(args):
    global VERBOSE
    VERBOSE = "-v" in args
    args = [a for a in args if a != "-v"]
    bad = 0
    files = sorted(glob.glob(os.path.join(ROOT, "**", "*.nbt"), recursive=True))
    for f in files:
        name = os.path.relpath(f, ROOT).replace("\\", "/")[:-4]
        if args and not any(a in name for a in args) or name in EXEMPT:
            continue
        probs = check(f)
        if probs:
            bad += any("main room" in p for p in probs)
            print(name)
            for p in probs:
                print("   ", p)
    print(f"{bad} building(s) with no way in or out" if bad else "every building can be walked into and out of")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

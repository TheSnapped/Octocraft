"""Static checks for generated buildings, run on every save (see structlib.B.save).

Finds the visual problems that are easy to miss in code:
  * floating blocks: groups of blocks not connected (face to face) to the foundation layer y=0
  * unsupported attachments: hanging lanterns without a block above, standing lanterns/carpets/plates
    without a block below, wall banners/ladders/torches without a wall behind, broken doors
  * leaks: rooms that should be closed (roof above, walls on all four sides) but connect to the outside
    air through a gap in a roof or wall. Intentional openings (gates, arcades) are declared with
    B.opening(...) or a building can opt out with B.open_air = True (parks, markets).

Also normalises connecting blocks (panes, iron bars, fences, walls) so they join their neighbours the way
Minecraft would, since structures are placed without block updates.
"""

NON_SOLID_WORDS = ("stairs", "slab", "pane", "iron_bars", "fence", "_wall", "door", "trapdoor", "lantern", "carpet",
                   "pressure_plate", "banner", "ladder", "chain", "flower_pot", "potted_", "button", "torch", "sign",
                   "rail", "lever", "candle", "bed", "anvil", "grindstone", "lectern", "brewing_stand", "cauldron",
                   "head", "skull", "scaffolding", "campfire", "bell", "hopper", "composter", "sapling", "flower",
                   "grass", "fern", "bush", "leaves", "vine", "snow", "cobweb", "frame", "end_rod", "lightning_rod",
                   "azalea", "rose", "tulip", "dandelion", "poppy", "allium", "orchid", "daisy", "cornflower", "lily",
                   "bamboo", "sugar_cane", "glass_pane", "dripleaf", "pointed_dripstone", "item_frame", "stonecutter",
                   "enchanting_table", "chest", "decorated_pot", "pickle", "kelp", "moss_carpet", "cake")
# passable for the leak flood fill: small things that don't close a gap
PASSABLE_WORDS = ("lantern", "carpet", "pressure_plate", "banner", "torch", "flower_pot", "potted_", "button", "rail",
                  "lever", "candle", "chain", "ladder", "sign", "sapling", "flower", "grass", "fern", "rose", "tulip",
                  "dandelion", "poppy", "allium", "orchid", "daisy", "cornflower", "vine", "end_rod", "lightning_rod",
                  "cobweb", "head", "skull")
FULL_EXCEPTIONS = ("glass",)   # glass block is full (but "glass_pane" is caught above)
# full cubes whose names contain one of the words above
FULL_NAMES = ("bamboo_planks", "bamboo_block", "stripped_bamboo_block", "bamboo_mosaic", "grass_block")

DIRS = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0)}
OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}


def short(name):
    return name.split(":", 1)[1] if ":" in name else name


def is_air(entry):
    return entry is None or short(entry[0]) in ("air", "cave_air", "void_air")


def is_full(entry):
    """Solid full cube with sturdy faces on every side."""
    if is_air(entry):
        return False
    n, p = short(entry[0]), entry[1]
    if n.endswith("_slab"):
        return p.get("type") == "double"
    if n in FULL_NAMES:
        return True
    return not any(w in n for w in NON_SOLID_WORDS)


def passable(entry):
    if is_air(entry):
        return True
    n = short(entry[0])
    return any(w in n for w in PASSABLE_WORDS)


def sturdy_face(entry, face):
    """Does this block offer a full face toward direction `face` ('north'... 'up', 'down')?"""
    if is_air(entry):
        return False
    if is_full(entry):
        return True
    n, p = short(entry[0]), entry[1]
    if n.endswith("_stairs"):
        if face == "down":
            return p.get("half") == "bottom"
        if face == "up":
            return p.get("half") == "top"
        return p.get("facing") == face and p.get("shape", "straight") == "straight"
    if n.endswith("_slab"):
        t = p.get("type")
        return (face == "down" and t == "bottom") or (face == "up" and t == "top")
    return False


def family(entry):
    if is_air(entry):
        return None
    n = short(entry[0])
    if n.endswith("glass_pane") or n == "iron_bars":
        return "pane"
    if n.endswith("_fence_gate"):
        return "gate"
    if n.endswith("_fence"):
        return "netherfence" if n.startswith("nether_brick") else "woodfence"
    if n.endswith("_wall") and "banner" not in n and "sign" not in n and "torch" not in n:
        return "wall"
    return None


def connect_all(b):
    """Recompute connection properties of panes, bars, fences and walls from their neighbours."""
    for pos, entry in list(b.blocks.items()):
        fam = family(entry)
        if fam not in ("pane", "woodfence", "netherfence", "wall"):
            continue
        x, y, z = pos
        props = dict(entry[1])
        conn = {}
        for d, (dx, dy, dz) in DIRS.items():
            nb = b.blocks.get((x + dx, y + dy, z + dz))
            nf = family(nb)
            if fam == "pane":
                ok = nf in ("pane", "wall") or sturdy_face(nb, OPP[d])
            elif fam == "wall":
                ok = nf in ("wall", "pane", "gate") or sturdy_face(nb, OPP[d])
            else:
                ok = nf == fam or nf == "gate" or sturdy_face(nb, OPP[d])
            conn[d] = ok
        if fam == "wall":
            above = b.blocks.get((x, y + 1, z))
            tall = not is_air(above) and family(above) != "wall" and not passable(above)
            for d in DIRS:
                props[d] = ("tall" if tall else "low") if conn[d] else "none"
            straight = (conn["north"] and conn["south"] and not conn["east"] and not conn["west"]) or \
                       (conn["east"] and conn["west"] and not conn["north"] and not conn["south"])
            props["up"] = "false" if straight and not (not is_air(above) and family(above) == "wall") else "true"
        else:
            for d in DIRS:
                props[d] = "true" if conn[d] else "false"
        props.setdefault("waterlogged", "false")
        b.blocks[pos] = (entry[0], props)


def check(b):
    """Returns a list of problem strings (empty = fine)."""
    problems = []
    sx, sy, sz = b.size
    blocks = {k: v for k, v in b.blocks.items() if not is_air(v)}
    get = blocks.get

    # ---- attachments ----
    for (x, y, z), (name, p) in blocks.items():
        n = short(name)
        where = f"{n} at {x},{y},{z}"
        below, above = get((x, y - 1, z)), get((x, y + 1, z))
        if n in ("lantern", "soul_lantern"):
            if p.get("hanging") == "true":
                if above is None or passable(above) and family(above) is None and "chain" not in short(above[0]):
                    problems.append(f"hanging {where} has nothing above")
            elif y > 0 and not (sturdy_face(below, "up") or family(below) in ("pane", "woodfence", "netherfence", "wall")
                                or (below and "chain" in short(below[0]))):
                problems.append(f"standing {where} has no solid block below")
        elif n.endswith("wall_banner") or n.endswith("wall_torch") or n == "ladder" or n.endswith("wall_sign") \
                or n.endswith("wall_hanging_sign") is False and n.endswith("_wall_sign"):
            f = p.get("facing", "north")
            dx, dy, dz = DIRS[f]
            behind = get((x - dx, y, z - dz))
            if not (sturdy_face(behind, f) or (behind and family(behind))):
                problems.append(f"{where} (facing {f}) has no wall behind")
        elif n.endswith("_door"):
            if p.get("half") == "lower":
                up = get((x, y + 1, z))
                if not up or short(up[0]) != n or up[1].get("half") != "upper":
                    problems.append(f"{where}: upper half missing")
                if y > 0 and not sturdy_face(below, "up"):
                    problems.append(f"{where}: nothing solid under the door")
            elif p.get("half") == "upper":
                dn = get((x, y - 1, z))
                if not dn or short(dn[0]) != n:
                    problems.append(f"{where}: lower half missing")
        elif (n.endswith("carpet") or n.endswith("pressure_plate") or n == "torch" or n.endswith("_banner")
              and not n.endswith("wall_banner") or n == "flower_pot" or n.startswith("potted_") or n.endswith("rail")
              or n.endswith("candle")):
            if y > 0 and (below is None or passable(below) and not n.startswith("potted_")):
                problems.append(f"{where} has nothing below")

    # ---- foundation layer must be complete (air at y=0 would dig a hole into the ground) ----
    holes = [(x, z) for x in range(sx) for z in range(sz) if (x, 0, z) not in blocks]
    if getattr(b, "open_foundation", False):     # sites over water (ports): empty y=0 cells are left as they are
        holes = []
    if holes:
        problems.append(f"{len(holes)} empty foundation cells at y=0, e.g. {holes[:4]}")

    # ---- floating groups (connected to y=0 through faces or edges: stepped stair roofs touch along edges) ----
    N18 = [(dx, dy, dz) for dx in (-1, 0, 1) for dy in (-1, 0, 1) for dz in (-1, 0, 1)
           if 0 < abs(dx) + abs(dy) + abs(dz) <= 2]
    seen = set()
    stack = [k for k in blocks if k[1] == 0]
    seen.update(stack)
    while stack:
        x, y, z = stack.pop()
        for dx, dy, dz in N18:
            q = (x + dx, y + dy, z + dz)
            if q in blocks and q not in seen:
                seen.add(q)
                stack.append(q)
    floating = [k for k in blocks if k not in seen]
    if floating:
        groups = []
        left = set(floating)
        while left:
            start = left.pop()
            grp, st = [start], [start]
            while st:
                x, y, z = st.pop()
                for dx, dy, dz in N18:
                    q = (x + dx, y + dy, z + dz)
                    if q in left:
                        left.discard(q)
                        grp.append(q)
                        st.append(q)
            groups.append(grp)
        for g in groups[:8]:
            names = sorted({short(blocks[k][0]) for k in g})
            problems.append(f"floating group of {len(g)} at {min(g)}: {', '.join(names[:4])}")

    # ---- leaks ----
    if not getattr(b, "open_air", False):
        def blocking(pos):
            if pos in b.openings:
                return True
            return not passable(get(pos))

        outside = set()
        stack = []
        for x in range(sx):
            for y in range(1, sy):
                for z in range(sz):
                    if (x in (0, sx - 1) or z in (0, sz - 1) or y == sy - 1) and not blocking((x, y, z)):
                        outside.add((x, y, z))
                        stack.append((x, y, z))
        while stack:
            x, y, z = stack.pop()
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                q = (x + dx, y + dy, z + dz)
                if 0 <= q[0] < sx and 1 <= q[1] < sy and 0 <= q[2] < sz and q not in outside and not blocking(q):
                    outside.add(q)
                    stack.append(q)

        def ray_hits(x, y, z, dx, dy, dz):
            x, y, z = x + dx, y + dy, z + dz
            while 0 <= x < sx and 0 <= y < sy and 0 <= z < sz:
                if blocking((x, y, z)):
                    return True
                x, y, z = x + dx, y + dy, z + dz
            return False

        leaks = []
        if b.rooms or b.attics:
            # precise mode: the generator declared its rooms; none of their air may touch the outside
            cells = set()
            for (x0, y0, z0, x1, y1, z1) in b.rooms:
                for x in range(x0, x1 + 1):
                    for y in range(y0, y1 + 1):
                        for z in range(z0, z1 + 1):
                            if not blocking((x, y, z)):
                                cells.add((x, y, z))
            open_cols = []
            for (x0, x1, z0, z1, y) in b.attics:
                for x in range(x0, x1 + 1):
                    for z in range(z0, z1 + 1):
                        yy = y
                        while yy < sy and not blocking((x, yy, z)):
                            cells.add((x, yy, z))
                            yy += 1
                        if yy >= sy:
                            open_cols.append((x, z))
            if open_cols:
                problems.append(f"roof missing over {len(open_cols)} columns, e.g. {open_cols[:5]}")
            leaks = [c for c in cells if c in outside]
        else:
            for (x, y, z) in outside:
                if (x, y, z) in b.openings:
                    continue
                if all(ray_hits(x, y, z, *d) for d in ((0, 1, 0), (1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1))):
                    leaks.append((x, y, z))
        if leaks:
            # name the gaps: outside cells next to leaking cells that are themselves not "enclosed"
            leakset = set(leaks)
            gaps = set()
            for (x, y, z) in leaks:
                for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, 0, 1), (0, 0, -1)):
                    q = (x + dx, y + dy, z + dz)
                    if q in outside and q not in leakset:
                        gaps.add(q)
            problems.append(f"leak: {len(leaks)} enclosed air cells open to the outside, e.g. {sorted(leaks)[:3]}, "
                            f"gaps near {sorted(gaps, key=lambda p: (-p[1], p[0], p[2]))[:6]}")
    return problems


# ---- block names and properties, checked against the vanilla blockstate files (tools/blockstates.json) ----
_STATES = None
HIDDEN_PROPS = {"waterlogged", "powered", "distance", "persistent", "occupied", "triggered", "enabled", "signal_fire",
                "has_book", "in_wall", "locked", "delay", "conditional", "inverted", "power", "stage", "age", "attached",
                "disarmed", "bottom", "drag", "unstable", "note", "instrument", "mode", "level", "rotation"}


def check_names(b):
    global _STATES
    if _STATES is None:
        import json
        import os
        _STATES = json.load(open(os.path.join(os.path.dirname(__file__), "blockstates.json")))
    problems = []
    seen = set()
    for (name, props) in b.blocks.values():
        if not name.startswith("minecraft:"):
            continue
        key = (name, tuple(sorted(props.items())))
        if key in seen:
            continue
        seen.add(key)
        n = short(name)
        if n == "air":
            continue
        if n not in _STATES:
            problems.append(f"unknown block {n}")
            continue
        known = _STATES[n]
        if not known:           # entity-rendered blocks (banners, beds, chests): no visual states listed
            continue
        for k, v in props.items():
            if k in known:
                vals = known[k]
                if v not in vals and not (v in ("true", "false") and set(vals) <= {"true", "false"})                         and not (v == "none" and set(vals) <= {"low", "tall"}):
                    problems.append(f"{n}: bad value {k}={v} (allowed {vals})")
            elif k not in HIDDEN_PROPS:
                problems.append(f"{n}: unknown property {k}")
    return problems

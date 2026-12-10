"""Train and track models at real scale (1 block = 1 m), exported for the game and the sample renders.

Every model is a list of textured quads (material + 4 vertices + UVs in blocks, so textures repeat once per
block; disc materials map one image onto a whole wheel face). Origin: centre of the vehicle, y = 0 at the top
of the rail head, +x = forward. Track: standard gauge (1435 mm), rails 0.15 high on 0.16 sleepers, so the
rail top sits 0.31 above the ballast (the railway's gravel surface).

Each culture has its own main-line locomotive, modelled on a real engine of its region in the war years
(see LOCOS); goods wagons and coaches are shared.

    python tools/trains.py          # writes assets/octocraft/train_models/*.json
"""
import json
import math
import os

from gen_train_textures import DISC

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "train_models")
TAU = 2 * math.pi
GAUGE_HALF = 0.7175
RAIL_ABOVE_GROUND = 0.31


class M:
    """A model: textured quads plus its length over buffers (for coupling cars)."""

    def __init__(self, name, length=0.0):
        self.name, self.length, self.q = name, length, []
        self.groups = {}          # quad index -> [kind, pivot x, pivot y, value]: animated parts
        self.cur = None

    def quad(self, mat, vs, uvs):
        self.q.append((mat, [tuple(v) for v in vs], [tuple(u) for u in uvs]))
        if self.cur is not None:
            self.groups[len(self.q) - 1] = self.cur

    def grp(self, kind, px, py, value):
        """quads made inside `with m.grp(...)` animate: "w" wheels turn about the axle (px, py) with radius
        value; "l" legs swing about the hip (px, py) with phase value"""
        m = self

        class _G:
            def __enter__(self):
                m.cur = [kind, px, py, value]

            def __exit__(self, *a):
                m.cur = None
        return _G()

    def box(self, x0, y0, z0, x1, y1, z1, mat, skip=()):
        x0, x1 = sorted((x0, x1))
        y0, y1 = sorted((y0, y1))
        z0, z1 = sorted((z0, z1))
        if "x-" not in skip:
            self.quad(mat, [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)], [(z0, -y1), (z1, -y1), (z1, -y0), (z0, -y0)])
        if "x+" not in skip:
            self.quad(mat, [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)], [(z1, -y1), (z0, -y1), (z0, -y0), (z1, -y0)])
        if "y+" not in skip:
            self.quad(mat, [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], [(x0, z0), (x1, z0), (x1, z1), (x0, z1)])
        if "y-" not in skip:
            self.quad(mat, [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)], [(x0, z1), (x1, z1), (x1, z0), (x0, z0)])
        if "z-" not in skip:
            self.quad(mat, [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)], [(x1, -y1), (x0, -y1), (x0, -y0), (x1, -y0)])
        if "z+" not in skip:
            self.quad(mat, [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)], [(x0, -y1), (x1, -y1), (x1, -y0), (x0, -y0)])

    def mirror_box(self, x0, y0, za, x1, y1, zb, mat):
        """a pair of boxes either side of the centre line (za..zb on the + side)"""
        self.box(x0, y0, za, x1, y1, zb, mat)
        self.box(x0, y0, -zb, x1, y1, -za, mat)

    @staticmethod
    def _pt(axis, c1, c2, r, a, th):
        if axis == "x":
            return (a, c1 + r * math.sin(th), c2 + r * math.cos(th))
        if axis == "y":
            return (c1 + r * math.cos(th), a, c2 + r * math.sin(th))
        return (c1 + r * math.cos(th), c2 + r * math.sin(th), a)

    def cone(self, axis, c1, c2, r0, r1, a0, a1, mat, cap=None, sides=16, caps=(True, True), th0=0.0, th1=TAU):
        """A (truncated) cone / cylinder along `axis` from a0 (radius r0) to a1 (radius r1)."""
        full = abs(th1 - th0 - TAU) < 1e-6
        for i in range(sides):
            t0 = th0 + (th1 - th0) * i / sides
            t1 = th0 + (th1 - th0) * (i + 1) / sides
            rm = (r0 + r1) / 2
            self.quad(mat, [self._pt(axis, c1, c2, r0, a0, t0), self._pt(axis, c1, c2, r1, a1, t0),
                            self._pt(axis, c1, c2, r1, a1, t1), self._pt(axis, c1, c2, r0, a0, t1)],
                      [(a0, -rm * t0), (a1, -rm * t0), (a1, -rm * t1), (a0, -rm * t1)])
        if not full:
            return
        cm = cap or mat
        for k, (a, r) in enumerate(((a0, r0), (a1, r1))):
            if not caps[k] or r <= 0:
                continue
            centre = self._pt(axis, c1, c2, 0, a, 0)
            for i in range(sides):
                t0, t1 = TAU * i / sides, TAU * (i + 1) / sides
                p0, p1 = self._pt(axis, c1, c2, r, a, t0), self._pt(axis, c1, c2, r, a, t1)
                if cm in DISC:
                    uv = [(0.5, 0.5), (0.5 + 0.5 * math.cos(t0), 0.5 - 0.5 * math.sin(t0)),
                          (0.5 + 0.5 * math.cos(t1), 0.5 - 0.5 * math.sin(t1)), (0.5 + 0.5 * math.cos(t1), 0.5 - 0.5 * math.sin(t1))]
                else:
                    def w(p):
                        return (p[2], -p[1]) if axis == "x" else (p[0], p[2]) if axis == "y" else (p[0], -p[1])
                    uv = [w(centre), w(p0), w(p1), w(p1)]
                self.quad(cm, [centre, p0, p1, p1], uv)

    def cyl(self, axis, c1, c2, r, a0, a1, mat, cap=None, sides=16, caps=(True, True)):
        self.cone(axis, c1, c2, r, r, a0, a1, mat, cap, sides, caps)

    def prism(self, axis, poly, a0, a1, mat, cap=None):
        """A convex polygon (2D points in the plane across `axis`) extruded from a0 to a1."""
        def p3(p, a):
            u, v = p
            return (a, u, v) if axis == "x" else (u, a, v) if axis == "y" else (u, v, a)
        n = len(poly)
        dist = 0.0
        for i in range(n):
            p, q = poly[i], poly[(i + 1) % n]
            l = math.hypot(q[0] - p[0], q[1] - p[1])
            self.quad(mat, [p3(p, a0), p3(q, a0), p3(q, a1), p3(p, a1)], [(dist, -a0), (dist + l, -a0), (dist + l, -a1), (dist, -a1)])
            dist += l
        cm = cap or mat
        for a in (a0, a1):
            for i in range(1, n - 1):
                tri = [poly[0], poly[i], poly[i + 1], poly[i + 1]]
                self.quad(cm, [p3(p, a) for p in tri], [(p[0], -p[1]) if axis != "y" else (p[0], p[1]) for p in tri])

    def arc_roof(self, x0, x1, half, y_eave, rise, mat, thick=0.06, ends=None):
        """A curved roof across the vehicle (an arc in the y-z plane, along x), with filled ends."""
        R = (half * half + rise * rise) / (2 * rise)
        cy = y_eave + rise - R
        t0 = math.acos(min(1, half / R))
        n = 10
        pts = [(cy + R * math.sin(t0 + (math.pi - 2 * t0) * i / n), R * math.cos(t0 + (math.pi - 2 * t0) * i / n)) for i in range(n + 1)]
        for i in range(n):
            (ya, za), (yb, zb) = pts[i], pts[i + 1]
            s0 = (math.pi - 2 * t0) * R * i / n
            s1 = (math.pi - 2 * t0) * R * (i + 1) / n
            self.quad(mat, [(x0, ya, za), (x1, ya, za), (x1, yb, zb), (x0, yb, zb)], [(x0, s0), (x1, s0), (x1, s1), (x0, s1)])
            self.quad(mat, [(x0, ya - thick, za), (x1, ya - thick, za), (x1, yb - thick, zb), (x0, yb - thick, zb)],
                      [(x0, s0), (x1, s0), (x1, s1), (x0, s1)])
        em = ends or mat
        for x in (x0, x1):
            for i in range(n):
                (ya, za), (yb, zb) = pts[i], pts[i + 1]
                self.quad(em, [(x, y_eave - thick, 0), (x, ya, za), (x, yb, zb), (x, yb, zb)],
                          [(0, -y_eave), (za, -ya), (zb, -yb), (zb, -yb)])

    def shift(self, dx):
        self.q = [(m, [(x + dx, y, z) for (x, y, z) in vs], uv) for (m, vs, uv) in self.q]
        for g in {id(g): g for g in self.groups.values()}.values():
            g[1] += dx
        return self

    def add(self, other, dx=0.0):
        base = len(self.q)
        copies = {}
        for i, (m, vs, uv) in enumerate(other.q):
            self.q.append((m, [(x + dx, y, z) for (x, y, z) in vs], uv))
            g = other.groups.get(i)
            if g is not None:
                if id(g) not in copies:
                    copies[id(g)] = [g[0], g[1] + dx, g[2], g[3]]
                self.groups[base + i] = copies[id(g)]

    def bounds(self):
        xs = [v[0] for _, vs, _ in self.q for v in vs]
        return min(xs), max(xs)

    def save(self, meta=None):
        os.makedirs(OUT, exist_ok=True)
        quads = []
        for i, (m, vs, uv) in enumerate(self.q):
            q = {"m": m, "v": [round(c, 4) for v in vs for c in v], "uv": [round(c, 4) for u in uv for c in u]}
            g = self.groups.get(i)
            if g is not None:
                q["g"] = [g[0], round(g[1], 4), round(g[2], 4), round(g[3], 4)]
            quads.append(q)
        data = {"name": self.name, "length": round(self.length, 3), "quads": quads}
        if meta:
            data.update(meta)
        with open(os.path.join(OUT, self.name + ".json"), "w") as f:
            json.dump(data, f, separators=(",", ":"))
        index(self, meta)
        return len(quads)


def index(m, meta):
    """index.json: each model's size and seats, for the server (hitboxes, spacing) without the quads"""
    p = os.path.join(OUT, "index.json")
    try:
        with open(p) as f:
            idx = json.load(f)
    except (OSError, ValueError):
        idx = {}
    if not m.q:
        return
    ys = [v[1] for _, vs, _ in m.q for v in vs]
    zs = [v[2] for _, vs, _ in m.q for v in vs]
    e = {"length": round(m.length, 3), "width": round(max(zs) - min(zs), 3), "height": round(max(ys), 3)}
    for k, v in list((meta or {}).items()) + list(getattr(m, "extra", {}).items()):
        if k in ("seat", "crew", "chimney", "hit", "kind", "aircraft", "span", "pitch", "engine", "engines", "tracks", "turret", "covered") and v is not None:
            e[k] = v
    idx[m.name] = e
    with open(p, "w") as f:
        json.dump(idx, f, indent=1, sort_keys=True)


# ---------------------------------------------------------------- running gear

def wheelset(m, x, r, face, tyre="steel", axle=True):
    with m.grp("w", x, r, r):
        for s in (1, -1):
            a0, a1 = s * (GAUGE_HALF - 0.07), s * (GAUGE_HALF + 0.07)
            m.cyl("z", x, r, r, min(a0, a1), max(a0, a1), tyre, cap=face, sides=18)
        if axle:
            m.cyl("z", x, r, 0.08, -0.65, 0.65, "steel", sides=8)


def wagon_axle(m, x, r=0.5):
    """a goods-wagon wheelset with axle boxes and leaf springs outside the wheels"""
    wheelset(m, x, r, "wagon_wheel")
    m.mirror_box(x - 0.18, r - 0.18, 0.86, x + 0.18, r + 0.2, 1.02, "wagon_frame")
    m.mirror_box(x - 0.65, r + 0.2, 0.86, x + 0.65, r + 0.32, 1.02, "steel")


def bogie(m, x, wb=1.8, r=0.5):
    for dx in (-wb / 2, wb / 2):
        wheelset(m, x + dx, r, "wagon_wheel")
    m.mirror_box(x - wb / 2 - 0.45, r - 0.2, 0.84, x + wb / 2 + 0.45, r + 0.22, 0.98, "wagon_frame")
    m.box(x - 0.25, r + 0.15, -0.98, x + 0.25, r + 0.35, 0.98, "wagon_frame")


def buffers(m, x, d, beam="wagon_frame", h=1.06):
    """headstock at x (outer face), buffers pointing in direction d (+1 front, -1 rear)"""
    m.box(x - d * 0.22, 0.78, -1.45, x, 1.34, 1.45, beam)
    for z in (0.875, -0.875):
        m.cyl("x", h, z, 0.12, min(x, x + d * 0.4), max(x, x + d * 0.4), "steel", sides=10)
        m.cyl("x", h, z, 0.21, min(x + d * 0.4, x + d * 0.46), max(x + d * 0.4, x + d * 0.46), "steel", cap="buffer_head", sides=12)
    m.box(x, h - 0.08, -0.08, x + d * 0.3, h + 0.08, 0.08, "steel")


def lamp(m, x, y, z, d=1, size=0.22):
    m.box(x, y, z - size / 2, x + d * 0.18, y + size, z + size / 2, "loco_black")
    m.box(x + d * 0.18, y + 0.03, z - size / 2 + 0.03, x + d * 0.2, y + size - 0.03, z + size / 2 - 0.03, "lamp")


# ---------------------------------------------------------------- steam locomotives

def steam_loco(spec):
    """A tender steam locomotive from a spec (see LOCOS). Built from the front buffer beam (x = 0) backwards,
    then centred. Returns (loco, tender)."""
    s = dict(DEFAULTS, **spec)
    m = M(s["id"])
    body, frame, wheel, small = s["body"], s["frame"], s["wheel"], s["small_wheel"]
    dr, lr, tr = s["driver_r"], s["lead_r"], s["trail_r"]
    top = s["height"]

    # wheels, front to back
    x = -1.3
    lead = []
    for i in range(s["lead"]):
        lead.append(x)
        x -= 2 * lr + 0.6
    cyl_x = (lead[-1] if lead else -1.4) - (0.1 if lead else 0)
    first = (lead[-1] - lr - dr - 0.35) if lead else (cyl_x - 0.7 - dr - 0.2)
    drivers = [first - i * (2 * dr + 0.16) for i in range(s["drivers"])]
    trail = []
    x = drivers[-1] - dr - tr - 0.55
    for i in range(s["trail"]):
        trail.append(x)
        x -= 2 * tr + 0.4
    rear_wheel = (trail[-1] - tr) if trail else (drivers[-1] - dr)
    cab_back = rear_wheel - 0.5
    cab_front = cab_back + s["cab_len"]
    run_y = max(1.65, 2 * dr + 0.12)
    boiler_r = s["boiler_r"]
    boiler_y = min(run_y + boiler_r + 0.2, top - boiler_r - 0.75)
    sb_front, sb_back = -0.55, -0.55 - s["smokebox_len"]

    # frame, buffer beam, buffers
    m.box(cab_back, 0.85, -0.6, -0.2, 1.45, 0.6, frame)
    buffers(m, 0, 1, beam=s["beam"])
    m.box(-0.22, 1.34, -1.45, 0.0, run_y, 1.45, s["beam"])
    m.box(cab_back + 0.4, run_y - 0.08, -1.45, -0.22, run_y, 1.45, body)          # running board / front deck
    m.mirror_box(cab_back + 0.4, run_y - 0.28, 1.4, -0.22, run_y, 1.46, body)       # valance

    # wheels and motion
    for lx in lead:
        wheelset(m, lx, lr, small)
    for dx in drivers:
        wheelset(m, dx, dr, wheel, tyre=s["tyre"])
    for tx in trail:
        wheelset(m, tx, tr, small)
    m.mirror_box(drivers[-1], dr * 0.55, 0.83, drivers[0], dr * 0.55 + 0.1, 0.87, "bright_steel")     # coupling rods
    main = drivers[len(drivers) // 2]
    m.mirror_box(main, dr * 0.75, 0.88, cyl_x - 0.5, dr * 0.75 + 0.1, 0.92, "bright_steel")             # main rod
    cy = max(1.0, dr * 0.9)
    for z in (1.15, -1.15):
        m.cyl("x", cy, z, 0.36, cyl_x - 0.65, cyl_x + 0.65, body, sides=12)
    m.mirror_box(cyl_x - 0.55, cy + 0.3, 0.9, cyl_x + 0.55, run_y - 0.08, 1.35, body)                    # valve chests

    # boiler, smokebox, firebox
    m.cyl("x", boiler_y, 0, boiler_r, cab_front, sb_back, "boiler", sides=20)
    for bx in [sb_back - 1.2 * k for k in range(1, 8) if sb_back - 1.2 * k > cab_front + 0.3]:
        m.cyl("x", boiler_y, 0, boiler_r + 0.02, bx - 0.05, bx + 0.05, s["bands"], sides=20, caps=(False, False))
    m.cyl("x", boiler_y, 0, boiler_r + 0.07, sb_back, sb_front, "smokebox", sides=20)
    m.cyl("x", boiler_y, 0, boiler_r - 0.05, sb_front, sb_front + 0.06, "smokebox", cap=s["door"], sides=20)
    m.box(sb_back + 0.2, run_y, -0.5, sb_back + 1.0, boiler_y, 0.5, "smokebox")                          # saddle
    fb_x0 = cab_front - 0.15
    m.box(fb_x0 - 1.6, run_y - 0.3, -boiler_r - 0.12, fb_x0, boiler_y + boiler_r * 0.85, boiler_r + 0.12, body)   # firebox
    m.mirror_box(cab_front, boiler_y + 0.25, boiler_r - 0.02, sb_back, boiler_y + 0.29, boiler_r + 0.03, "bright_steel")  # handrails

    # chimney
    ch_x = sb_front - s["smokebox_len"] * 0.45
    ch_base = boiler_y + boiler_r - 0.05
    stack = s["stack"]
    if stack == "balloon":
        m.cyl("y", ch_x, 0, 0.26, ch_base, top - 0.75, "smokebox", sides=12)
        m.cone("y", ch_x, 0, 0.26, 0.55, top - 0.75, top - 0.35, "smokebox", sides=14, caps=(False, False))
        m.cyl("y", ch_x, 0, 0.55, top - 0.35, top, "smokebox", sides=14)
    else:
        r = 0.24 if stack == "tall" else 0.3
        m.cyl("y", ch_x, 0, r, ch_base, top - 0.08, "smokebox", sides=14)
        m.cyl("y", ch_x, 0, r + 0.06, top - 0.16, top, "smokebox", sides=14)
        if stack == "capuchon":
            m.box(ch_x + r - 0.02, top - 0.2, -r, ch_x + r + 0.06, top + 0.08, r, "smokebox")

    # domes and boiler-top fittings
    dt = top - 0.35
    domes = s["domes"]
    if domes == "slug":                                   # JNR "namekuji": one long casing
        x0, x1 = sb_back - 0.2, sb_back - 4.0
        prof = [(boiler_y + boiler_r - 0.1, -0.5), (boiler_y + boiler_r - 0.1, 0.5), (dt - 0.15, 0.42), (dt, 0.0), (dt - 0.15, -0.42)]
        m.prism("x", prof, x1, x0, body)
    else:
        spots = {"two": [(sb_back - 1.6, 0.45), (sb_back - 3.2, 0.5)], "one": [(sb_back - 2.4, 0.5)],
                 "us": [(sb_back - 1.4, 0.55), (sb_back - 3.0, 0.48)]}[domes]
        for i, (dx, r) in enumerate(spots):
            h = dt if (domes != "us" or i == 0) else dt - 0.12
            m.cyl("y", dx, 0, r, boiler_y + boiler_r - 0.2, h, body, sides=16)
            m.cyl("y", dx, 0, r * 0.7, h, h + 0.08, body, sides=16)
    if s["bell"]:
        m.box(sb_back - 0.5, boiler_y + boiler_r, -0.05, sb_back - 0.4, boiler_y + boiler_r + 0.25, 0.05, "steel")
        m.cone("y", sb_back - 0.45, 0, 0.18, 0.12, boiler_y + boiler_r + 0.15, boiler_y + boiler_r + 0.45, "brass", sides=12)
    heater = s["heater"]
    if heater == "acfi":
        m.cyl("x", boiler_y + boiler_r + 0.3, 0, 0.3, sb_back - 0.1, sb_back - 1.5, body, sides=14)
    elif heater == "front_deck":
        m.cyl("z", sb_back + 0.15, boiler_y + boiler_r + 0.15, 0.22, -0.7, 0.7, "steel", sides=12)
    elif heater == "pump":
        m.cyl("y", sb_back - 0.6, boiler_r + 0.35, 0.18, run_y, run_y + 0.9, "steel", sides=10)

    # smoke deflectors
    dfl = s["deflectors"]
    if dfl:
        zz = boiler_r + 0.42
        if dfl == "witte":
            m.mirror_box(sb_back - 0.4, run_y, zz, sb_front - 0.1, run_y + 1.3, zz + 0.05, body)
        elif dfl == "wagner":
            m.mirror_box(sb_back - 0.6, run_y, zz, sb_front, boiler_y + boiler_r + 0.15, zz + 0.05, body)
        elif dfl == "jnr":
            m.mirror_box(sb_back - 0.6, run_y + 0.5, zz, sb_front, boiler_y + boiler_r + 0.1, zz + 0.05, body)
            m.mirror_box(sb_back - 0.6, run_y, zz, sb_back + 0.6, run_y + 0.5, zz + 0.05, body)

    # lamps
    hl = s["headlight"]
    if hl == "top":
        m.box(sb_front - 0.5, boiler_y + boiler_r + 0.05, -0.28, sb_front + 0.05, boiler_y + boiler_r + 0.6, 0.28, "loco_black")
        m.box(sb_front + 0.05, boiler_y + boiler_r + 0.1, -0.22, sb_front + 0.08, boiler_y + boiler_r + 0.55, 0.22, "lamp")
    elif hl == "pair_low":
        for z in (0.75, -0.75):
            m.cyl("x", run_y + 0.28, z, 0.26, -0.45, -0.05, "loco_black", cap="lamp", sides=12)
    if hl in (None, "pair_low", "three"):
        for z in (1.0, -1.0):
            lamp(m, -0.2, run_y + 0.02, z)
        lamp(m, sb_front + 0.06, boiler_y + boiler_r - 0.25, 0)

    # pilot
    pilot = s["pilot"]
    if pilot == "cowcatcher":
        m.prism("z", [(0.0, 0.85), (1.1, 0.12), (0.0, 0.12)], -1.3, 1.3, "pilot")
        m.prism("y", [(0.0, -1.3), (1.15, 0.0), (0.0, 1.3)], 0.05, 0.14, "pilot")
    elif pilot == "plough":
        m.prism("y", [(0.0, -1.45), (1.05, 0.0), (0.0, 1.45)], 0.08, 0.95, "plough")

    # cab
    cab(m, s, cab_back, cab_front, run_y, top)

    # centre the loco on its length over buffers
    length = 0.46 - (cab_back - 0.1)
    sh = -(0.46 + (cab_back - 0.1)) / 2
    m.shift(sh)
    m.length = length
    # crew in the cab (driver left, fireman right) and the chimney top, for the game
    cx = (cab_back + cab_front) / 2 + sh
    m.extra = {"crew": [[round(cx, 3), round(run_y + 0.45, 3), -0.6], [round(cx, 3), round(run_y + 0.45, 3), 0.6]],
               "chimney": [round(ch_x + sh, 3), round(top, 3)]}
    t = tender(s)
    return m, t


def cab(m, s, x0, x1, floor, top):
    """the driver's cab: sides with windows, front spectacle plate, roof"""
    body = s["body"]
    style = s["cab"]
    half = 1.45 if style != "soviet" else 1.55
    eave = top - (0.45 if style in ("swedish",) else 0.3)
    rise = {"swedish": 0.45, "soviet": 0.18, "us": 0.22}.get(style, 0.3)
    m.box(x0, floor - 0.1, -half, x1, floor, half, body)
    # side walls with two windows
    wy0, wy1 = floor + 1.2, eave - 0.25
    for sgn in (1, -1):
        za, zb = sorted((sgn * (half - 0.06), sgn * half))
        m.box(x0, floor, za, x1, wy0, zb, body)
        m.box(x0, wy1, za, x1, eave, zb, body)
        m.box(x0, wy0, za, x0 + 0.15, wy1, zb, body)
        m.box(x1 - 0.15, wy0, za, x1, wy1, zb, body)
        mid = (x0 + x1) / 2
        m.box(mid - 0.08, wy0, za, mid + 0.08, wy1, zb, body)
        gz = sgn * (half - 0.03)
        m.box(x0 + 0.15, wy0, gz - 0.01, mid - 0.08, wy1, gz + 0.01, "glass")
        m.box(mid + 0.08, wy0, gz - 0.01, x1 - 0.15, wy1, gz + 0.01, "glass")
    # front plate (with spectacle windows); French cabs get the pointed "coupe-vent" front
    if style == "french":
        m.prism("y", [(x1, -half), (x1 + 0.5, -0.3), (x1 + 0.5, 0.3), (x1, half)], floor, eave, body)
        for sgn in (1, -1):
            m.box(x1 + 0.2, wy0 + 0.3, sgn * 0.6 - 0.25, x1 + 0.42, wy1, sgn * 0.6 + 0.25, "glass")
    else:
        m.box(x1 - 0.06, floor, -half, x1, eave, half, body)
        for sgn in (1, -1):
            m.box(x1, wy0 + 0.35, sgn * 0.95 - 0.22, x1 + 0.01, wy1, sgn * 0.95 + 0.22, "glass")
    if style in ("japanese", "soviet", "us"):            # closed rear with a doorway
        m.mirror_box(x0, floor, 0.55, x0 + 0.06, eave, half, body)
    over = 0.35 if style == "us" else 0.1
    m.arc_roof(x0 - over, x1 + 0.1, half + 0.08, eave, rise, s.get("roof", body))
    if style == "swedish":                                # round-topped Swedish cab windows: an arched upper frame
        for sgn in (1, -1):
            m.box(x0 + 0.15, wy1 - 0.12, sgn * half - 0.07, x1 - 0.15, wy1, sgn * half + 0.01, body)


def tender(s):
    kind = s["tender"]
    if kind is None:
        return None
    body = s["body"]
    t = M(s["id"] + "_tender")
    top = min(s["height"] - 0.95, 3.75)                  # tenders sit below the cab roof
    if kind == "tub":                                    # German Wannentender: a tub with a rounded bottom
        L = 4.2
        t.box(-4.4, 0.95, -1.2, 4.4, 1.25, 1.2, s["frame"])
        t.cyl("x", 2.55, 0, 1.4, -L, L, body, sides=20)
        t.box(-L, 2.55, -1.4, L, top - 0.1, 1.4, body)
        t.box(-L + 0.4, top - 0.1, -1.15, L - 0.4, top + 0.05, 1.15, "coal")
        t.box(-L, top - 0.15, -1.4, L, top - 0.1, 1.4, body)
        bogie(t, 2.6), bogie(t, -2.6)
        buffers(t, -4.4, -1, beam=s["beam"])
        t.length = 2 * 4.4 + 0.46
        t.shift(-0.23)
        return t
    L = {"box": 3.8, "us": 4.3, "jnr": 4.4, "wood": 3.9}[kind]
    t.box(-L - 0.2, 0.9, -1.25, L + 0.2, 1.3, 1.25, s["frame"])
    hi = top - (0.6 if kind == "wood" else 0)
    t.box(-L, 1.3, -1.4, L, hi, 1.4, body)
    if kind == "us":
        t.box(-L, hi, -1.45, L - 2.5, hi + 0.25, 1.45, body)
        t.box(L - 2.5, hi, -1.45, L, hi + 0.4, 1.45, body)
        t.box(-L + 0.3, hi, -1.2, L - 2.7, hi + 0.15, 1.2, "coal")
        lamp(t, -L, hi - 0.4, 0, d=-1)
    elif kind == "jnr":
        t.box(L - 2.0, hi, -1.3, L, hi + 0.3, 1.3, body)
        t.box(-L + 0.3, hi, -1.2, L - 2.0, hi + 0.2, 1.2, "coal")
    elif kind == "wood":                                  # a wood-burner's tender: stacked logs behind rails
        for row, y in enumerate((hi + 0.18, hi + 0.52, hi + 0.86)):
            for k in range(-3, 4):
                if row == 2 and abs(k) > 2:
                    continue
                t.cyl("x", y, k * 0.37 + (0.18 if row == 1 else 0), 0.18, -L + 0.2, L - 0.2, "log_bark", cap="log_end", sides=8)
        for xx in (-L, -L / 3, L / 3, L):
            t.mirror_box(xx - 0.05, hi, 1.3, xx + 0.05, hi + 1.0, 1.4, "steel")
    else:                                                 # box tender with coal rails
        t.box(-L + 0.3, hi, -1.2, L - 0.3, hi + 0.15, 1.2, "coal")
        t.mirror_box(-L, hi, 1.35, L, hi + 0.3, 1.4, body)
    if s["tender_bogies"]:
        bogie(t, L - 1.3), bogie(t, -L + 1.3)
    else:
        for x in (L - 1.0, 0, -L + 1.0):
            wagon_axle(t, x, 0.52)
    buffers(t, -L - 0.2, -1, beam=s["beam"])
    t.length = 2 * (L + 0.2) + 0.46
    t.shift(-0.23)
    return t


DEFAULTS = dict(lead=1, lead_r=0.43, drivers=4, driver_r=0.7, trail=0, trail_r=0.5, boiler_r=0.85, smokebox_len=1.8,
                cab_len=2.4, height=4.6, body="loco_black", frame="frame_red", beam="frame_red", wheel="driver_wheel",
                small_wheel="small_wheel", tyre="steel", bands="loco_black", door="smokebox_door", cab="german",
                deflectors=None, domes="two", stack="plain", headlight=None, bell=False, heater=None, pilot=None,
                tender="box", tender_bogies=False)

# the railways of 1850-1880: small boilers, tall stacks, brass domes, open or weatherboard cabs, four-wheel tenders
_P = dict(height=3.9, boiler_r=0.62, smokebox_len=1.2, cab_len=2.0, driver_r=0.8, domes="one", stack="tall",
          bands="brass", tender="box")
LOCOS = {
    "american": dict(_P, id="loco_american", label="4-4-0 \"American\" (Rogers, 1870)", lead=2, drivers=2,
                     driver_r=0.78, body="frame_red", frame="loco_black", beam="pilot", wheel="driver_wheel",
                     cab="us", headlight="top", bell=True, domes="us", stack="balloon", pilot="cowcatcher", tender="wood"),
    "british": dict(_P, id="loco_british", label="Kirtley 0-6-0 goods engine (Midland Railway, 1863)", lead=0,
                    drivers=3, driver_r=0.72, body="body_green_nl", frame="frame_red", beam="frame_red"),
    "french": dict(_P, id="loco_french", label="Crampton 4-2-0 (Chemins de fer de l'Est, 1852)", lead=2, drivers=1,
                   driver_r=1.05, body="body_green_fr", stack="capuchon", cab="french"),
    "german": dict(_P, id="loco_german", label="Prussian G 3 0-6-0 (1877)", lead=0, drivers=3, driver_r=0.67,
                   body="loco_black", frame="frame_red", stack="capuchon"),
    "austrian": dict(_P, id="loco_austrian", label="kkStB 0-6-0 goods engine (1870)", lead=0, drivers=3, driver_r=0.65,
                     body="loco_black", frame="frame_red", stack="balloon"),
    "italian": dict(_P, id="loco_italian", label="SFAI 2-4-0 (1865)", lead=1, drivers=2, driver_r=0.85,
                    body="body_green_af", frame="loco_black", stack="capuchon"),
    "spanish": dict(_P, id="loco_spanish", label="MZA 0-6-0 (1860)", lead=0, drivers=3, driver_r=0.65,
                    body="loco_black", frame="frame_red"),
    "russian": dict(_P, id="loco_russian", label="Nikolayev Railway 0-6-0 (1868)", lead=0, drivers=3, driver_r=0.7,
                    body="body_green_su", cab="soviet", stack="balloon", door="smokebox_door"),
    "swedish": dict(_P, id="loco_swedish", label="SJ Class B 2-4-0 (1866)", lead=1, drivers=2, driver_r=0.8,
                    body="body_green_af", cab="swedish", pilot="plough", stack="balloon"),
    "dutch": dict(_P, id="loco_dutch", label="HSM 2-4-0 (1865)", lead=1, drivers=2, driver_r=0.9, body="body_green_nl",
                  frame="loco_black", beam="frame_red"),
    "ottoman": dict(_P, id="loco_ottoman", label="Smyrna-Aidin 2-4-0 (British-built, 1866)", lead=1, drivers=2,
                    driver_r=0.8, body="coach_green", frame="frame_red"),
    "south_american": dict(_P, id="loco_south_american", label="Baldwin 4-4-0 wood-burner (Argentina, 1870)", lead=2,
                           drivers=2, driver_r=0.72, body="frame_red", frame="loco_black", beam="pilot",
                           wheel="driver_wheel_black", small_wheel="small_wheel_black", cab="us", headlight="top",
                           bell=True, domes="us", stack="balloon", pilot="cowcatcher", tender="wood"),
    "japanese": dict(_P, id="loco_japanese", label="JGR Class 150 2-4-0 (Vulcan Foundry, 1871)", lead=1, drivers=2,
                     driver_r=0.65, body="loco_black", frame="frame_red", cab="japanese"),
    "chinese": dict(_P, id="loco_chinese", label="Kaiping Tramway 0-6-0 \"Rocket of China\" (1881)", lead=0, drivers=3,
                    driver_r=0.6, body="loco_black", frame="frame_red", stack="balloon"),
    "indian": dict(_P, id="loco_indian", label="East Indian Railway 0-6-0 (1865)", lead=0, drivers=3, driver_r=0.72,
                   body="body_green_af", frame="loco_black", beam="frame_red", headlight="top"),
}


def garratt():
    """Beyer-Garratt 4-6-2+2-6-4 (French North Africa): two engine units (water tank ahead, coal and water
    behind) carrying a cradle with the boiler and cab slung between them. No tender."""
    s = dict(DEFAULTS, id="loco_ottoman", body="body_green_af", frame="loco_black", beam="frame_red", height=4.3,
             driver_r=0.75, boiler_r=0.95, cab="german")
    m = M(s["id"])
    body = s["body"]
    dr = s["driver_r"]
    top = s["height"]

    def unit(xf, d):
        """an engine unit whose outer buffer beam is at xf, extending inwards (d = -1: front unit going back)"""
        buffers(m, xf, -d, beam=s["beam"])
        for i in range(2):
            wheelset(m, xf + d * (1.2 + i * 1.0), 0.45, s["small_wheel"])
        xs = [xf + d * (3.0 + i * (2 * dr + 0.16)) for i in range(3)]
        for x in xs:
            wheelset(m, x, dr, s["wheel"])
        m.mirror_box(min(xs), dr * 0.55, 0.83, max(xs), dr * 0.55 + 0.1, 0.87, "bright_steel")
        cx = xf + d * 1.7
        for z in (1.15, -1.15):
            m.cyl("x", 1.0, z, 0.36, min(cx - 0.65, cx + 0.65), max(cx - 0.65, cx + 0.65), body, sides=12)
        inner = xf + d * 7.6
        m.box(xf + d * 0.2, 0.85, -0.6, inner, 1.45, 0.6, s["frame"])
        m.box(xf + d * 0.2, 1.6, -1.45, inner, 1.72, 1.45, body)
        return inner

    a = unit(0.0, -1)                           # front unit: x 0 .. -7.6
    b = unit(-25.0, 1)                          # rear unit: x -25 .. -17.4
    # front water tank (rounded top) and rear bunker
    m.box(-0.5, 1.72, -1.4, -6.6, top - 0.6, 1.4, body)
    m.arc_roof(-6.6, -0.5, 1.4, top - 0.6, 0.25, body)
    lamp(m, -0.3, 1.9, 1.0), lamp(m, -0.3, 1.9, -1.0)
    m.box(-24.5, 1.72, -1.4, -18.6, top - 0.5, 1.4, body)
    m.box(-24.2, top - 0.5, -1.2, -20.5, top - 0.3, 1.2, "coal")
    lamp(m, -24.7, 1.9, 0, d=-1)
    # cradle with the boiler between the units
    m.box(-7.4, 1.0, -1.3, -17.6, 1.6, 1.3, s["frame"])
    by = 2.65
    m.cyl("x", by, 0, s["boiler_r"], -14.6, -8.6, "boiler", sides=20)
    m.cyl("x", by, 0, s["boiler_r"] + 0.07, -8.6, -7.6, "smokebox", sides=20)
    m.cyl("x", by, 0, s["boiler_r"] - 0.05, -7.6, -7.55, "smokebox", cap=s["door"], sides=20)
    m.cyl("y", -8.2, 0, 0.3, by + 0.9, top - 0.05, "smokebox", sides=14)
    m.cyl("y", -10.6, 0, 0.48, by + 0.8, top - 0.3, body, sides=16)
    m.box(-16.2, 1.5, -1.05, -14.4, by + 0.85, 1.05, body)
    cab(m, s, -18.4, -15.8, 1.6, top)
    m.length = 25.0 + 0.92
    m.shift(12.5)
    m.extra = {"crew": [[-17.1 + 12.5, 2.05, -0.6], [-17.1 + 12.5, 2.05, 0.6]], "chimney": [-8.2 + 12.5, round(top, 3)]}
    return m


# ---------------------------------------------------------------- wagons and coaches (shared)

def covered_wagon():
    """G10-type covered goods wagon (general goods; troops in a pinch)."""
    m = M("wagon_covered", 9.1)
    m.box(-3.95, 0.8, -1.25, 3.95, 1.15, 1.25, "wagon_frame")
    m.box(-3.6, 1.15, -1.4, 3.6, 3.6, 1.4, "wagon_brown")
    for s in (1, -1):
        za, zb = sorted((s * 1.4, s * 1.46))
        m.box(-0.95, 1.2, za, 0.95, 3.5, zb, "wagon_door")
        za, zb = sorted((s * 1.42, s * 1.5))
        m.box(-2.3, 3.48, za, 2.3, 3.56, zb, "steel")
        for x in (-2.7, 2.7):
            m.box(x - 0.3, 2.95, za, x + 0.3, 3.3, zb, "wagon_frame")
        for x in (-3.6, -1.95, 1.95, 3.6):
            m.box(x - 0.05, 1.15, za, x + 0.05, 3.6, zb, "wagon_frame")
    m.arc_roof(-3.75, 3.75, 1.5, 3.6, 0.32, "wagon_roof", ends="wagon_brown")
    for x in (-2.25, 2.25):
        wagon_axle(m, x)
    buffers(m, 3.95, 1), buffers(m, -3.95, -1)
    return m


def open_wagon(load):
    """Omm-type open wagon; load: coal, ore, stone, sand or None."""
    m = M("wagon_open" + ("_" + load if load else ""), 10.1)
    m.box(-4.45, 0.8, -1.25, 4.45, 1.15, 1.25, "wagon_frame")
    m.box(-4.1, 1.15, -1.4, 4.1, 1.3, 1.4, "wagon_frame")
    for s in (1, -1):
        za, zb = sorted((s * 1.34, s * 1.4))
        m.box(-4.1, 1.3, za, 4.1, 2.75, zb, "open_side")
        za, zb = sorted((s * 1.4, s * 1.43))
        m.box(-0.75, 1.3, za, 0.75, 2.7, zb, "wagon_frame")
    for x in (-4.1, 4.04):
        m.box(x, 1.3, -1.34, x + 0.06, 2.75, 1.34, "open_side")
    if load:
        mat = "load_" + load
        m.box(-4.04, 1.3, -1.34, 4.04, 2.5, 1.34, mat)
        m.box(-3.2, 2.5, -1.0, 3.2, 2.66, 1.0, mat)
        m.box(-2.0, 2.66, -0.6, 2.0, 2.76, 0.6, mat)
    for x in (-2.5, 2.5):
        wagon_axle(m, x)
    buffers(m, 4.45, 1), buffers(m, -4.45, -1)
    return m


def tank_wagon():
    """Kesselwagen: fuel, crude oil and other liquids."""
    m = M("wagon_tank", 9.0)
    m.box(-3.9, 0.8, -1.2, 3.9, 1.15, 1.2, "wagon_frame")
    m.mirror_box(-3.9, 1.15, 1.05, 3.9, 1.22, 1.45, "deck")
    m.cyl("x", 2.25, 0, 1.05, -3.6, 3.6, "tank_black", cap="tank_end", sides=22)
    for x in (-2.6, 2.6):
        m.cyl("x", 2.25, 0, 1.08, x - 0.05, x + 0.05, "steel", sides=22, caps=(False, False))
    m.cyl("y", 0, 0, 0.4, 3.2, 3.62, "tank_black", sides=14)
    m.mirror_box(-3.9, 1.22, 1.4, 3.9, 2.05, 1.43, "steel")
    for x in (-2.0, 2.0):
        wagon_axle(m, x)
    buffers(m, 3.9, 1), buffers(m, -3.9, -1)
    return m


def flat_wagon(load):
    """SSyms-type heavy bogie flat wagon with stakes (vehicles and tanks later; crates for now)."""
    m = M("wagon_flat" + ("_" + load if load else ""), 15.0)
    m.box(-6.9, 1.15, -1.5, 6.9, 1.3, 1.5, "deck")
    m.mirror_box(-6.9, 0.75, 1.32, 6.9, 1.15, 1.48, "wagon_frame")
    m.box(-6.9, 0.85, -0.3, 6.9, 1.15, 0.3, "wagon_frame")
    for i in range(8):
        x = -6.5 + i * 13.0 / 7
        m.mirror_box(x - 0.06, 1.3, 1.44, x + 0.06, 2.0, 1.52, "steel")
    if load == "tarp":                                    # a tarpaulin over a vehicle: hull and turret
        m.box(-3.2, 1.3, -1.42, 3.2, 3.2, 1.42, "tarp")
        m.box(-1.3, 3.2, -0.95, 1.5, 3.85, 0.95, "tarp")
        m.box(1.5, 3.4, -0.12, 4.4, 3.6, 0.12, "tarp")
        for x in (-3.4, 3.4):
            m.box(x - 0.15, 1.3, -1.3, x + 0.15, 1.5, 1.3, "crate")
    elif load == "crates":
        for x0 in (-6.2, -2.0, 2.2):
            m.box(x0, 1.3, -1.35, x0 + 3.8, 2.6, 1.35, "crate")
            m.box(x0 + 0.4, 2.6, -1.0, x0 + 3.4, 3.4, 1.0, "crate")
    bogie(m, 4.8), bogie(m, -4.8)
    buffers(m, 6.9, 1), buffers(m, -6.9, -1)
    return m


def coach():
    """Bogie coach for troops and personnel, Reichsbahn bottle green."""
    m = M("coach", 20.4)
    m.box(-9.9, 0.8, -1.25, 9.9, 1.15, 1.25, "wagon_frame")
    m.box(-9.7, 1.15, -1.45, 9.7, 3.85, 1.45, "coach_green")
    for s in (1, -1):
        za, zb = sorted((s * 1.45, s * 1.47))
        for i in range(10):
            x = -7.6 + i * 1.69
            m.box(x - 0.5, 2.45, za, x + 0.5, 3.35, zb, "glass")
        for x in (-9.1, 9.1):
            m.box(x - 0.4, 1.3, za, x + 0.4, 3.5, zb, "loco_black")
            m.box(x - 0.3, 2.6, sorted((s * 1.47, s * 1.48))[0], x + 0.3, 3.3, sorted((s * 1.47, s * 1.48))[1], "glass")
    m.arc_roof(-9.8, 9.8, 1.52, 3.85, 0.42, "coach_roof", ends="coach_green")
    for x in (-9.85, 9.85):
        m.box(min(x, x + (0.3 if x > 0 else -0.3)), 1.4, -0.55, max(x, x + (0.3 if x > 0 else -0.3)), 3.5, 0.55, "tarp")
    m.box(-4, 0.55, -0.7, 4, 0.8, 0.7, "wagon_frame")
    bogie(m, 7.0, wb=2.5), bogie(m, -7.0, wb=2.5)
    buffers(m, 9.9, 1), buffers(m, -9.9, -1)
    return m


def brake_van():
    """Goods brake van with a raised lookout (the last car of a freight train)."""
    m = M("brake_van", 9.6)
    m.box(-4.2, 0.8, -1.25, 4.2, 1.15, 1.25, "wagon_frame")
    m.box(-3.8, 1.15, -1.4, 3.8, 3.5, 1.4, "wagon_brown")
    for s in (1, -1):
        za, zb = sorted((s * 1.4, s * 1.46))
        m.box(-2.6, 1.2, za, -1.4, 3.3, zb, "wagon_door")
        m.box(0.8, 2.4, za, 1.6, 3.1, zb, "glass")
    m.arc_roof(-3.9, 3.9, 1.5, 3.5, 0.3, "wagon_roof", ends="wagon_brown")
    m.box(1.4, 3.6, -1.0, 3.2, 4.3, 1.0, "wagon_brown")
    for s in (1, -1):
        m.box(1.6, 3.75, s * 1.0 - 0.01, 3.0, 4.15, s * 1.0 + 0.01, "glass")
    m.box(3.2, 3.75, -0.6, 3.21, 4.15, 0.6, "glass")
    m.arc_roof(1.3, 3.3, 1.1, 4.3, 0.15, "wagon_roof", ends="wagon_brown")
    lamp(m, -4.2, 2.8, 1.0, d=-1), lamp(m, -4.2, 2.8, -1.0, d=-1)
    for x in (-2.5, 2.5):
        wagon_axle(m, x)
    buffers(m, 4.2, 1), buffers(m, -4.2, -1)
    return m


# ---------------------------------------------------------------- track and scale figure

def track(length, sleeper_gap=0.65):
    """A straight piece of track along x on a 5-wide gravel bed (the bed is the railway's blocks in game)."""
    m = M("track", length)
    g = -RAIL_ABOVE_GROUND
    n = int(length / sleeper_gap)
    for i in range(n):
        x = -length / 2 + (i + 0.5) * sleeper_gap
        m.box(x - 0.13, g, -1.3, x + 0.13, g + 0.16, 1.3, "sleeper")
    for s in (1, -1):
        z = s * GAUGE_HALF
        m.box(-length / 2, g + 0.16, z - 0.07, length / 2, g + 0.19, z + 0.07, "rail")
        m.box(-length / 2, g + 0.19, z - 0.015, length / 2, -0.04, z + 0.015, "rail")
        m.box(-length / 2, -0.04, z - 0.035, length / 2, 0.0, z + 0.035, "rail_top")
    return m


def figure():
    """A 1.8 m soldier for scale."""
    m = M("figure", 0.5)
    m.box(-0.12, 0, -0.22, 0.12, 0.15, -0.02, "fig_boots"), m.box(-0.12, 0, 0.02, 0.12, 0.15, 0.22, "fig_boots")
    m.box(-0.11, 0.15, -0.21, 0.11, 0.88, -0.02, "fig_uniform"), m.box(-0.11, 0.15, 0.02, 0.11, 0.88, 0.21, "fig_uniform")
    m.box(-0.14, 0.88, -0.24, 0.14, 1.47, 0.24, "fig_uniform")
    m.box(-0.1, 0.9, -0.34, 0.1, 1.45, -0.24, "fig_uniform"), m.box(-0.1, 0.9, 0.24, 0.1, 1.45, 0.34, "fig_uniform")
    m.box(-0.12, 1.47, -0.12, 0.12, 1.71, 0.12, "fig_skin")
    m.box(-0.15, 1.64, -0.15, 0.15, 1.8, 0.15, "fig_helmet")
    return m


# ---------------------------------------------------------------- export

def all_models():
    out = {}
    for culture, spec in LOCOS.items():
        loco, ten = steam_loco(spec)
        out[loco.name] = (loco, {"culture": culture, "label": spec["label"], "tender": ten.name if ten else None})
        if ten:
            out[ten.name] = (ten, {})
    for m in [covered_wagon(), tank_wagon(), coach(), brake_van()] + [open_wagon(l) for l in (None, "coal", "ore", "stone", "sand")] \
            + [flat_wagon(l) for l in (None, "tarp", "crates")]:
        out[m.name] = (m, {})
    return out


if __name__ == "__main__":
    total = 0
    for name, (m, meta) in all_models().items():
        total += m.save(meta)
    print(f"{len(all_models())} train models, {total} quads -> {os.path.normpath(OUT)}")

"""Cargo ships at real scale (1 block = 1 m): each culture's typical merchant ship of the war years. Same quad
format as the trains (tools/trains.py), written to assets/octocraft/train_models/ as ship_<culture>[_loaded].

Origin: centre of the length, y = 0 at the (light) waterline, +x forward, +z to the right. The hull is lofted
from stations (fine bow with a raked stem, parallel middle body, cruiser or counter stern, sheer), with a raised
forecastle and poop (and a bridge island on three-island ships), red bottom paint, a black boot-top band, cargo
hatches under tarpaulins, masts with derricks, the house with wheelhouse and funnel, lifeboats, and a screw that
turns ("p" group). Loaded ships float 1.5 m deeper and carry deck cargo.

    python tools/ships.py
"""
import math

from trains import M
from road_vehicles import rod

# culture: dimensions (m) and fittings. layout: "mid" = three-island with the house amidships, "aft" = coaster with
# the house on the poop. holds: (forward, aft) of the house. funnel: (height, radius); motor ships are short and fat.
SHIPS = {
    "anglo_american": dict(label="Liberty ship EC2-S-C1 (USA)", L=134.6, B=17.3, F=4.2, T=4.0, layout="mid", xm=-0.06,
                           holds=(3, 2), funnel=(8.5, 1.35), masts=3, stern="cruiser", sheer=1.0),
    "north_african": dict(label="Fort-class (Britain)", L=129.5, B=17.3, F=4.0, T=4.0, layout="mid", xm=-0.05,
                          holds=(3, 2), funnel=(10.0, 1.25), masts=3, stern="cruiser", sheer=1.0),
    "central_european": dict(label="Hansa A-type (Germany)", L=92.0, B=14.0, F=3.0, T=3.2, layout="mid", xm=-0.08,
                             holds=(2, 1), funnel=(7.0, 1.4), masts=2, stern="cruiser", sheer=0.9),
    "east_asian": dict(label="Type 2A wartime standard ship (Japan)", L=125.0, B=17.4, F=3.8, T=3.8, layout="mid",
                       xm=-0.04, holds=(3, 2), funnel=(6.5, 1.5), masts=2, stern="cruiser", sheer=0.0, angular=True),
    "eastern_european": dict(label="Soviet cargo steamer (1930s)", L=100.0, B=14.5, F=3.4, T=3.4, layout="mid", xm=-0.04,
                             holds=(2, 2), funnel=(9.0, 1.3), masts=2, stern="counter", sheer=1.1),
    "french": dict(label="French cargo steamer (1930s)", L=105.0, B=15.0, F=3.4, T=3.5, layout="mid", xm=-0.03,
                   holds=(2, 2), funnel=(8.5, 1.4), masts=2, stern="cruiser", sheer=1.0),
    "low_countries": dict(label="Dutch motor coaster (1930s)", L=50.0, B=8.2, F=1.6, T=1.8, layout="aft", xm=-0.36,
                          holds=(2, 0), funnel=(3.2, 0.75), masts=2, stern="cruiser", sheer=0.9),
    "mediterranean": dict(label="Italian cargo steamer (1930s)", L=110.0, B=15.5, F=3.5, T=3.6, layout="mid", xm=-0.05,
                          holds=(2, 2), funnel=(8.0, 1.45), masts=2, stern="cruiser", sheer=1.0),
    "nordic": dict(label="Norwegian motor ship (1930s)", L=125.0, B=17.0, F=3.8, T=3.9, layout="mid", xm=-0.02,
                   holds=(3, 2), funnel=(4.5, 2.0), masts=2, stern="cruiser", sheer=0.9, rake=6.0),
    "south_american": dict(label="Tramp steamer (1920s)", L=100.0, B=14.5, F=3.3, T=3.4, layout="mid", xm=-0.03,
                           holds=(2, 2), funnel=(11.0, 1.15), masts=2, stern="counter", sheer=1.2),
}

DRAFT = 3.6                     # keel below the light waterline (loaded ships sit 1.5 m deeper)
SINK = 1.5
RAISE = 2.5                     # forecastle, bridge and poop above the well decks


def out_quad(m, mat, pts, uvs, outward):
    """a quad wound like the box faces (so lighting sees it from outside), given an outward direction"""
    a, b, c = pts[0], pts[1], pts[2]
    u = [b[i] - a[i] for i in range(3)]
    v = [c[i] - a[i] for i in range(3)]
    n = (u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
    if sum(n[i] * outward[i] for i in range(3)) > 0:
        pts, uvs = pts[::-1], uvs[::-1]
    m.quad(mat, pts, uvs)


class Hull:
    def __init__(self, s):
        self.s = s
        self.L, self.B, self.F = s["L"], s["B"], s["F"]
        L = self.L
        self.fc = 0.1 * L if s["layout"] == "mid" else 0.12 * L
        self.poop = 0.11 * L if s["layout"] == "mid" else 0.24 * L
        self.xm = s["xm"] * L
        self.house = 0.13 * L if s["layout"] == "mid" else 0.16 * L
        self.bridge = (self.xm - self.house / 2 - 2, self.xm + self.house / 2 + 2) if s["layout"] == "mid" else None

    def raised(self, x):
        L = self.L
        if x >= L / 2 - self.fc or x <= -L / 2 + self.poop:
            return RAISE
        if self.bridge and self.bridge[0] <= x <= self.bridge[1]:
            return RAISE
        return 0.0

    def deck(self, x, raised=True):
        t = x / (self.L / 2)
        sh = self.s["sheer"]
        if self.s.get("angular"):          # wartime standard ships: straight lines, a knuckle at the ends
            rise = max(0.0, abs(t) - 0.55) / 0.45 * (1.6 if t > 0 else 0.6) * sh
        else:
            rise = (t * t * 0.011 * self.L if t > 0 else t * t * 0.005 * self.L) * sh
        return self.F + rise + (self.raised(x) if raised else 0)

    def keel(self, x):
        """the bottom: flat, rising at the stern into the counter / cruiser stern over the screw"""
        t = x / (self.L / 2)
        if t < -0.78:
            u = (-t - 0.78) / 0.22
            return -DRAFT + (DRAFT - 0.8) * u ** 1.6
        if t > 0.9:
            u = (t - 0.9) / 0.1
            return -DRAFT + 0.8 * u * u            # the forefoot rounds up into the stem
        return -DRAFT

    def hb(self, x, level):
        """half-breadth at the station x for level 0 keel, 1 bilge, 2 waterline, 3 deck"""
        B2 = self.B / 2
        t = x / (self.L / 2)
        if t > 0.3:                                   # the entrance
            u = min(1.0, (t - 0.3) / 0.7)
            k = [(1 - u) ** 2.2 * 0.82, (1 - u ** 1.4) ** 1.2 * 0.95, (1 - u ** 2.0) ** 0.8, (1 - u ** 2.4) ** 0.62][level]
            if self.s.get("angular"):
                k = [(1 - u) * 0.8, (1 - u) * 0.95, 1 - u ** 1.25, 1 - u ** 1.5][level]
        elif t < -0.4:                                # the run and the stern
            u = min(1.0, (-t - 0.4) / 0.6)
            end = 0.42 if self.s["stern"] == "cruiser" else 0.3
            k = [(1 - u) ** 2.0 * 0.82, (1 - u ** 1.3) * 0.95, 1 - (1 - end * 0.7) * u ** 1.8, 1 - (1 - end) * u ** 2.2][level]
        else:
            k = [0.82, 0.97, 1.0, 1.0][level]
        return max(0.0, B2 * k)

    def stations(self):
        L = self.L
        xs = [-L / 2 + L * i / 64 for i in range(65)]
        steps = [L / 2 - self.fc, -L / 2 + self.poop] + (list(self.bridge) if self.bridge else [])
        xs = sorted(set(round(x, 3) for x in xs + [s + d for s in steps for d in (-0.01, 0.01)]))
        return xs

    def rake(self, level, x):
        """the stem rakes forward: points low down at the bow pulled aft"""
        t = x / (self.L / 2)
        if t <= 0.3:
            return 0.0
        u = min(1.0, (t - 0.3) / 0.7)
        r = self.s.get("rake", 4.0)
        return -r * u ** 3 * [1.0, 0.8, 0.45, 0.0][level]

    def counter(self, level, x):
        """a counter stern overhangs: the deck runs further aft than the waterline"""
        t = x / (self.L / 2)
        if t >= -0.85:
            return 0.0
        u = (-t - 0.85) / 0.15
        r = 3.5 if self.s["stern"] == "counter" else 2.0
        return r * u ** 2 * [1.0, 0.85, 0.55, 0.0][level]


def hull(m, h, paint, sink):
    xs = h.stations()
    rows = []                          # per station: [(x, y, hb)] for keel, bilge, boot low, boot high, deck, bulwark
    for x in xs:
        yk = h.keel(x)
        yd = h.deck(x)
        yb = min(yk + 1.4, -0.8)
        lv = [(x + h.rake(0, x) + h.counter(0, x), yk, h.hb(x, 0)),
              (x + h.rake(1, x) + h.counter(1, x), max(yb, yk + 0.05), h.hb(x, 1)),
              (x + h.rake(2, x) + h.counter(2, x), -0.7 + sink, h.hb(x, 2)),
              (x + h.rake(2, x) + h.counter(2, x), 0.45 + sink, h.hb(x, 2)),
              (x, yd, h.hb(x, 3)),
              (x, yd + 1.1, h.hb(x, 3))]
        # keep the levels in order where the stern rises
        for i in range(1, len(lv)):
            if lv[i][1] <= lv[i - 1][1]:
                lv[i] = (lv[i][0], lv[i - 1][1] + 0.02, lv[i][2])
        rows.append(lv)
    mats = ["ship_bottom", "ship_bottom", "boot_top", paint, paint]
    for i in range(len(xs) - 1):
        a, b = rows[i], rows[i + 1]
        for side in (1, -1):
            for k in range(5):
                p = [(a[k][0], a[k][1], side * a[k][2]), (b[k][0], b[k][1], side * b[k][2]),
                     (b[k + 1][0], b[k + 1][1], side * b[k + 1][2]), (a[k + 1][0], a[k + 1][1], side * a[k + 1][2])]
                out_quad(m, mats[k], p, [(p[0][0], -p[0][1]), (p[1][0], -p[1][1]), (p[2][0], -p[2][1]), (p[3][0], -p[3][1])],
                         (0, 0, side))
            # the inside of the bulwark
            p = [(a[4][0], a[4][1], side * (a[4][2] - 0.15)), (b[4][0], b[4][1], side * (b[4][2] - 0.15)),
                 (b[5][0], b[5][1], side * (b[5][2] - 0.15)), (a[5][0], a[5][1], side * (a[5][2] - 0.15))]
            out_quad(m, "ship_bulwark", p, [(q[0], -q[1]) for q in p], (0, 0, -side))
            # bulwark top rail
            p = [(a[5][0], a[5][1], side * a[5][2]), (b[5][0], b[5][1], side * b[5][2]),
                 (b[5][0], b[5][1], side * (b[5][2] - 0.15)), (a[5][0], a[5][1], side * (a[5][2] - 0.15))]
            out_quad(m, "ship_bulwark", p, [(q[0], q[2]) for q in p], (0, 1, 0))
        # flat bottom
        p = [(a[0][0], a[0][1], -a[0][2]), (b[0][0], b[0][1], -b[0][2]), (b[0][0], b[0][1], b[0][2]), (a[0][0], a[0][1], a[0][2])]
        out_quad(m, "ship_bottom", p, [(q[0], q[2]) for q in p], (0, -1, 0))
        # deck (a step up or down between twin stations is a bulkhead face)
        step = abs(a[4][0] - b[4][0]) < 0.05
        p = [(a[4][0], a[4][1], -a[4][2]), (b[4][0], b[4][1], -b[4][2]), (b[4][0], b[4][1], b[4][2]), (a[4][0], a[4][1], a[4][2])]
        if step:
            up = b[4][1] > a[4][1]
            out_quad(m, "ship_house_" + m.culture, p, [(q[2], -q[1]) for q in p], (-1 if up else 1, 0, 0))
        else:
            out_quad(m, "ship_deck", p, [(q[0], q[2]) for q in p], (0, 1, 0))
    # the stern face
    last = rows[0]
    for side in (1, -1):
        for k in range(5):
            p = [(last[k][0], last[k][1], 0), (last[k][0], last[k][1], side * last[k][2]),
                 (last[k + 1][0], last[k + 1][1], side * last[k + 1][2]), (last[k + 1][0], last[k + 1][1], 0)]
            out_quad(m, paint if k >= 2 else "ship_bottom", p, [(q[2], -q[1]) for q in p], (-1, 0, 0))
    return rows


def screw(m, h, sink):
    """the propeller (turns with the ship's travel), shaft boss and rudder under the stern"""
    L = h.L
    x = -L / 2 + 0.06 * L * 0.35 + 2.2
    r = min(2.6, DRAFT * 0.62)
    y = -DRAFT + r + 0.25
    m.cyl("x", y, 0, 0.5, x - 1.4, x + 2.5, "ship_bottom", sides=8)            # stern tube boss
    with m.grp("p", x, y, 2 * math.pi / 4.5):                                   # 4.5 m pitch
        m.cyl("x", y, 0, 0.45, x - 0.5, x + 0.3, "propeller", sides=8)
        for k in range(4):
            a = k * math.pi / 2 + 0.3
            tip = (x - 0.1, y + r * math.sin(a), r * math.cos(a))
            rod(m, (x - 0.1, y, 0), tip, 0.14, "propeller", h=1.0)
    m.box(x - 2.4, y - r - 0.1, -0.2, x - 1.0, y + r + 0.6, 0.2, "ship_bottom")   # rudder
    return x, y


def funnel(m, x, y0, H, r, c, motor):
    if motor:                                    # motor ships: a short oval funnel
        m.cone("y", x, 0, r, r * 0.92, y0, y0 + H * 0.7, "funnel_" + c, sides=14)
        m.cyl("y", x, 0, r * 0.92, y0 + H * 0.7, y0 + H * 0.82, "funnel_band_" + c, sides=14)
        m.cyl("y", x, 0, r * 0.92, y0 + H * 0.82, y0 + H, "funnel_top", sides=14, cap="funnel_top")
    else:
        m.cyl("y", x, 0, r, y0, y0 + H * 0.62, "funnel_" + c, sides=14)
        m.cyl("y", x, 0, r, y0 + H * 0.62, y0 + H * 0.76, "funnel_band_" + c, sides=14)
        m.cyl("y", x, 0, r, y0 + H * 0.76, y0 + H, "funnel_top", sides=14, cap="funnel_top")
        m.cyl("y", x - r * 0.6, 0, 0.18, y0 + H * 0.5, y0 + H + 0.6, "funnel_top", sides=6)   # steam pipe
    return (x, y0 + H)


def lifeboat(m, x, y, z, length=7.0):
    w = 1.0
    poly = [(-length / 2, 0.0), (-length / 2 + 0.6, -0.9), (length / 2 - 1.2, -0.9), (length / 2, 0.0), (length / 2 - 0.4, 0.15),
            (-length / 2 + 0.4, 0.15)]
    m.prism("z", [(x + px, y + py) for px, py in poly][:4], z - w, z + w, "lifeboat")
    m.box(x - length / 2 + 0.4, y, z - w, x + length / 2 - 0.4, y + 0.18, z + w, "lifeboat_cover")
    for dx in (-length / 2 + 0.8, length / 2 - 0.8):                         # davits
        rod(m, (x + dx, y - 2.0, z - w * 1.6 * (1 if z > 0 else -1)), (x + dx, y + 0.9, z), 0.16, "mast")


def mast(m, x, y0, H, z=0.0, booms=2, fwd=True, aft=True, kingposts=False):
    if kingposts:                                 # a pair of short posts with a boom each
        for zz in (-2.2, 2.2):
            m.cyl("y", x, zz, 0.3, y0, y0 + H * 0.45, "mast", sides=8)
            rod(m, (x, y0 + 1.2, zz), (x + 7.5, y0 + H * 0.3, zz * 0.6), 0.22, "mast")
        m.box(x - 0.25, y0 + H * 0.42, -2.4, x + 0.25, y0 + H * 0.45, 2.4, "mast")
        return
    m.cone("y", x, z, 0.42, 0.2, y0, y0 + H, "mast", sides=8)
    m.cyl("y", x, z, 0.12, y0 + H, y0 + H + 2.5, "mast", sides=6)            # topmast
    m.box(x - 0.3, y0 + H * 0.72, -1.6, x + 0.3, y0 + H * 0.74, 1.6, "mast")     # crosstrees
    m.box(x - 0.7, y0 + 3.0, -1.4, x + 0.7, y0 + 3.3, 1.4, "mast")              # derrick table
    for d, ok in ((1, fwd), (-1, aft)):
        if not ok:
            continue
        for zz in (-0.9, 0.9)[:booms]:
            rod(m, (x + d * 0.6, y0 + 3.3, zz), (x + d * 12.0, y0 + H * 0.38, zz * 2.0), 0.24, "mast")
    return (x, y0 + H + 2.5)


def hatch(m, x0, x1, y, half, loaded):
    m.box(x0, y, -half, x1, y + 0.9, half, "ship_bulwark")
    m.box(x0 + 0.15, y + 0.9, -half + 0.15, x1 - 0.15, y + 1.15, half - 0.15, "hatch_tarp")
    if loaded:                                    # deck cargo lashed on the hatch
        n = max(1, int((x1 - x0) // 3.2))
        for i in range(n):
            cx = x0 + 0.6 + (x1 - x0 - 1.2) * (i + 0.5) / n
            for zz in (-half * 0.5, half * 0.5):
                m.box(cx - 1.3, y + 1.15, zz - 1.1, cx + 1.3, y + 2.4, zz + 1.1, "crate")


def ship(culture, loaded=False):
    s = SHIPS[culture]
    h = Hull(s)
    paint = "hull_" + culture
    house = "ship_house_" + culture
    m = M("ship_" + culture + ("_loaded" if loaded else ""), s["L"])
    m.culture = culture
    sink = 0.0
    hull(m, h, paint, sink)
    screw(m, h, sink)
    L, B = h.L, h.B
    # anchors and hawse pipes
    for side in (1, -1):
        m.box(L / 2 - 6.0, h.deck(L / 2 - 6) - 2.2, side * (h.hb(L / 2 - 6, 3) - 0.1), L / 2 - 4.8, h.deck(L / 2 - 6) - 1.2,
              side * (h.hb(L / 2 - 6, 3) + 0.15), "anchor")
    # the house
    motor = s["funnel"][1] >= 1.8 or s["layout"] == "aft"
    if s["layout"] == "mid":
        xm, hl = h.xm, h.house
        y0 = h.deck(xm)
    else:
        xm, hl = -L / 2 + h.poop / 2 + 1.0, h.house
        y0 = h.deck(xm)
    hw = B / 2 - (1.4 if s["layout"] == "mid" else 0.9)
    tiers = [(xm - hl / 2, xm + hl / 2, hw), (xm - hl * 0.42, xm + hl * 0.38, hw - 1.2)]
    if s["layout"] == "mid" and L > 100:
        tiers.append((xm - hl * 0.1, xm + hl * 0.36, hw - 2.6))
    y = y0
    tier_h = 2.6
    for x0, x1, w in tiers:
        m.box(x0, y, -w, x1, y + tier_h, w, house)
        m.box(x0 - 0.02, y + 1.1, -w - 0.02, x1 + 0.02, y + 1.6, w + 0.02, "portholes", skip=("y+", "y-"))
        y += tier_h
    # wheelhouse with windows forward, wings out to the ship's side
    wx1 = tiers[-1][1]
    wx0 = wx1 - min(5.0, hl * 0.3)
    ww = min(4.5, tiers[-1][2])
    m.box(wx0, y, -ww, wx1, y + 2.6, ww, house)
    m.box(wx1, y + 1.1, -ww + 0.3, wx1 + 0.05, y + 2.1, ww - 0.3, "ship_windows")
    m.box(wx0 - 0.3, y + 2.6, -ww - 0.3, wx1 + 0.4, y + 2.8, ww + 0.3, "ship_bulwark")      # wheelhouse roof
    m.box(wx1 - 2.2, y - 0.15, -B / 2 + 0.2, wx1, y + 0.05, B / 2 - 0.2, "ship_deck")          # bridge wings
    m.box(wx1 - 2.2, y + 0.05, -B / 2 + 0.2, wx1, y + 1.1, -B / 2 + 0.35, "ship_bulwark")
    m.box(wx1 - 2.2, y + 0.05, B / 2 - 0.35, wx1, y + 1.1, B / 2 - 0.2, "ship_bulwark")
    seat = [round((wx0 + wx1) / 2 + 0.8, 3), round(y + 0.1, 3), 0.0]
    # funnel behind the wheelhouse (on the coaster: aft on the poop)
    H, r = s["funnel"]
    fx = wx0 - r - 2.0 if s["layout"] == "mid" else tiers[0][0] + r + 1.0
    # it stands on the highest deck under it (not half buried in a house)
    fy = y if fx - r >= tiers[-1][0] else y - tier_h
    if s["layout"] == "aft":
        fy = y0 + tier_h
    chimney = funnel(m, fx, fy, H, r, culture, motor)
    # ventilators
    for side in (1, -1):
        vx = fx - r - 1.5
        m.cyl("y", vx, side * 2.5, 0.35, fy, fy + 2.4, "ship_bulwark", sides=8)
        m.box(vx - 0.2, fy + 2.2, side * 2.5 - 0.5, vx + 0.55, fy + 2.9, side * 2.5 + 0.5, "ship_bulwark")
    # lifeboats on the boat deck
    by = y0 + tier_h * (2 if s["layout"] == "mid" else 1) + 0.9
    bl = min(7.5, L * 0.06) if s["layout"] == "mid" else min(5.0, h.house * 0.6)
    for side in (1, -1):
        bz = side * (tiers[1][2] - 0.4) if s["layout"] == "mid" else side * (tiers[0][2] - 0.5)
        bx = fx - r - bl / 2 - 1.0 if s["layout"] == "mid" else (tiers[1][0] + tiers[1][1]) / 2
        lifeboat(m, bx, by, bz, bl)
        if L > 100:
            lifeboat(m, fx + r + bl / 2 + 1.0, by, bz, bl)
    # holds and masts
    nf, na = s["holds"]
    mast_h = min(26.0, L * 0.2)
    tops = []
    if s["layout"] == "mid":
        wells = [(h.bridge[1] + 0.5, L / 2 - h.fc - 0.5, nf), (-L / 2 + h.poop + 0.5, h.bridge[0] - 0.5, na)]
    else:
        wells = [(-L / 2 + h.poop + 0.5, L / 2 - h.fc - 0.5, nf)]
    masts_left = s["masts"]
    for wi, (a, b, n) in enumerate(wells):
        if n <= 0:
            continue
        span = (b - a) / n
        for i in range(n):
            x0, x1 = a + span * i + 2.0, a + span * (i + 1) - 2.0
            hatch(m, x0, x1, h.deck((x0 + x1) / 2), min(B * 0.34, 5.5), loaded)
        # masts between the hatches (or at the well's end), kingposts at the rest
        for i in range(1, n) if n > 1 else [0]:
            xm_ = a + span * i if n > 1 else (a + 1.0 if wi == 0 else b - 1.0)
            if masts_left > 0:
                tops.append(mast(m, xm_, h.deck(xm_), mast_h))
                masts_left -= 1
            else:
                mast(m, xm_, h.deck(xm_), mast_h, kingposts=True)
    if s["layout"] == "aft" or masts_left > 0:                 # a foremast on the forecastle
        xf = L / 2 - h.fc * 0.6
        tops.append(mast(m, xf, h.deck(xf), mast_h * 0.85, aft=True, fwd=False))
    # stays: forestay to the stem, between the masts, backstays to the poop
    tops.sort()
    if tops:
        rod(m, (tops[-1][0], tops[-1][1] - 2.5, 0), (L / 2 - 1.0, h.deck(L / 2 - 1) + 1.0, 0), 0.06, "rigging")
        for (xa, ya), (xb, yb) in zip(tops, tops[1:]):
            rod(m, (xa, ya - 2.5, 0), (xb, yb - 2.5, 0), 0.06, "rigging")
        for side in (1, -1):
            rod(m, (tops[0][0], tops[0][1] - 3, 0), (tops[0][0] - 6, h.deck(tops[0][0] - 6) + 1.0, side * (B / 2 - 0.5)), 0.05, "rigging")
            rod(m, (tops[-1][0], tops[-1][1] - 3, 0), (tops[-1][0] - 4, h.deck(tops[-1][0] - 4) + 1.0, side * (B / 2 - 0.5)), 0.05, "rigging")
    # a flagstaff at the stern
    m.cyl("y", -L / 2 + 1.2, 0, 0.08, h.deck(-L / 2 + 1.2), h.deck(-L / 2 + 1.2) + 5.0, "mast", sides=5)
    if loaded:                                     # deeper in the water
        m.q = [(mt, [(x, yy - SINK, z) for (x, yy, z) in vs], uv) for (mt, vs, uv) in m.q]
        for g in {id(g): g for g in m.groups.values()}.values():
            g[2] -= SINK
        seat[1] = round(seat[1] - SINK, 3)
        chimney = (chimney[0], chimney[1] - SINK)
    hit = round(fy - (SINK if loaded else 0), 2)
    meta = {"label": s["label"], "crew": [seat, [seat[0], seat[1], 1.6], [seat[0], seat[1], -1.6]],
            "chimney": [round(chimney[0], 3), round(chimney[1], 3)], "hit": hit}
    return m, meta


def all_models():
    out = {}
    for c in SHIPS:
        for loaded in (False, True):
            m, meta = ship(c, loaded)
            out[m.name] = (m, meta)
    return out


if __name__ == "__main__":
    total = 0
    models = all_models()
    for name, (m, meta) in models.items():
        total += m.save(meta)
    print(f"{len(models)} ship models, {total} quads")

"""Road vehicle models at real scale (1 block = 1 m): each culture's army cargo truck and the horse-drawn
field wagon, plus a seated driver in each culture's uniform. Same quad format as the trains (tools/trains.py),
written to assets/octocraft/train_models/.

Origin: centre of the vehicle's length, y = 0 on the ground, +x forward, +z to the right. A model's "seat"
is where its driver sits (the driver models' origin is the seat under the hips).

Trucks are modelled on the main cargo truck of each culture's leading army in the war years (TRUCKS); the
wagon on the Wehrmacht's Hf.1 light field wagon with a pair of draught horses, as used by every army.

    python tools/road_vehicles.py
"""
import math

from trains import M, TAU

# ---------------------------------------------------------------- helpers


def rod(m, p0, p1, w, mat, h=None):
    """a thin square bar from p0 to p1 (any direction): straps, reins, traces, poles"""
    h = h or w
    d = [p1[i] - p0[i] for i in range(3)]
    L = math.sqrt(sum(c * c for c in d)) or 1e-6
    d = [c / L for c in d]
    up = (0, 1, 0) if abs(d[1]) < 0.9 else (1, 0, 0)
    a = [d[1] * up[2] - d[2] * up[1], d[2] * up[0] - d[0] * up[2], d[0] * up[1] - d[1] * up[0]]
    la = math.sqrt(sum(c * c for c in a))
    a = [c / la * w / 2 for c in a]
    b = [d[1] * a[2] - d[2] * a[1], d[2] * a[0] - d[0] * a[2], d[0] * a[1] - d[1] * a[0]]
    lb = math.sqrt(sum(c * c for c in b)) or 1e-6
    b = [c / lb * h / 2 for c in b]
    corners = [(1, 1), (-1, 1), (-1, -1), (1, -1)]

    def P(p, s, t):
        return tuple(p[i] + a[i] * s + b[i] * t for i in range(3))
    for k in range(4):
        s0, t0 = corners[k]
        s1, t1 = corners[(k + 1) % 4]
        m.quad(mat, [P(p0, s0, t0), P(p1, s0, t0), P(p1, s1, t1), P(p0, s1, t1)], [(0, 0), (L, 0), (L, max(w, h)), (0, max(w, h))])


def arc_band(m, cx, cy, R, thick, th0, th1, n, z0, z1, mat):
    """a curved mudguard: a band of radius R round (cx, cy) in the x-y plane from angle th0 to th1 (0 = forward)"""
    for i in range(n):
        a = th0 + (th1 - th0) * i / n
        b = th0 + (th1 - th0) * (i + 1) / n
        poly = [(cx + R * math.cos(a), cy + R * math.sin(a)), (cx + (R + thick) * math.cos(a), cy + (R + thick) * math.sin(a)),
                (cx + (R + thick) * math.cos(b), cy + (R + thick) * math.sin(b)), (cx + R * math.cos(b), cy + R * math.sin(b))]
        m.prism("z", poly, z0, z1, mat)


def wheel(m, x, r, zc, width, face, tyre="tyre", sides=14):
    """a wheel standing in the x-y plane at height r, centred on zc"""
    with m.grp("w", x, r, r):
        m.cone("z", x, r, r, r, zc - width / 2, zc + width / 2, tyre, cap=face, sides=sides)


# ---------------------------------------------------------------- trucks

# culture: the truck, in metres. bonnet = conventional (engine ahead of the cab), cabover = cab over the engine
TRUCKS = {
    "german": dict(label="Opel Blitz 3.6-36S 3-ton (Germany)", L=6.02, W=2.27, wb=3.6, r=0.47, layout="bonnet",
                             bon_len=1.45, bon_h=1.62, bon_w=0.4, grille="tall", cab_h=2.2, tilt=2.75, duals=True, fender="round"),
    "russian": dict(label="ZIS-5V 3-ton (USSR)", L=6.06, W=2.235, wb=3.81, r=0.49, layout="bonnet", bon_len=1.5,
                             bon_h=1.58, bon_w=0.42, grille="wide", cab_h=2.16, tilt=None, duals=True, fender="flat",
                             cab_round=False),
    "french": dict(label="Renault AHN 3.5-ton (France)", L=6.0, W=2.25, wb=3.7, r=0.48, layout="bonnet", bon_len=1.5,
                   bon_h=1.6, bon_w=0.42, grille="wide", cab_h=2.2, tilt=2.8, duals=True, fender="round"),
    "dutch": dict(label="FN 63C 3-ton (Belgium)", L=5.9, W=2.2, wb=3.6, r=0.47, layout="bonnet", bon_len=1.4,
                          bon_h=1.58, bon_w=0.4, grille="tall", cab_h=2.15, tilt=2.75, duals=True, fender="round"),
    "italian": dict(label="Fiat 626 NLM 3-ton (Italy)", L=6.2, W=2.3, wb=3.3, r=0.48, layout="cabover",
                          cab_h=2.62, tilt=2.9, duals=True, fender="flat"),
    "british": dict(label="Ford G8T 1½-ton (USA)", L=5.6, W=2.2, wb=3.4, r=0.45, layout="bonnet", bon_len=1.55,
                           bon_h=1.55, bon_w=0.38, grille="tall", cab_h=2.12, tilt=2.7, duals=True, fender="round", bows=True),
    "east_asian": dict(label="Isuzu Type 94 6x4 1½-ton (Japan)", L=5.4, W=1.9, wb=3.2, r=0.42, layout="bonnet", bon_len=1.35,
                       bon_h=1.45, bon_w=0.36, grille="tall", cab_h=2.05, tilt=None, duals=False, fender="round",
                       tandem=1.0, cab_canvas=True, rhd=True),
    "swedish": dict(label="Volvo LV-series 3-ton (Sweden)", L=6.2, W=2.25, wb=3.8, r=0.48, layout="bonnet", bon_len=1.55,
                   bon_h=1.65, bon_w=0.42, grille="tall", cab_h=2.22, tilt=2.8, duals=True, fender="round"),
    "ottoman": dict(label="Bedford OY 3-ton (British North Africa)", L=6.22, W=2.18, wb=4.0, r=0.5, layout="bonnet",
                          bon_len=1.45, bon_h=1.62, bon_w=0.44, grille="square", cab_h=2.2, tilt=2.9, duals=False,
                          fender="flat", cab_round=False, rhd=True),
    "south_american": dict(label="Chevrolet 1½-ton (Latin America)", L=5.75, W=2.18, wb=3.43, r=0.46, layout="bonnet",
                           bon_len=1.5, bon_h=1.55, bon_w=0.38, grille="tall", cab_h=2.1, tilt=None, duals=True,
                           fender="round", stakes=True),
}


def truck(culture, loaded=False):
    s = dict(cab_round=True, tandem=None, cab_canvas=False, rhd=False, bows=False, stakes=False)
    s.update(TRUCKS[culture])
    paint, canv, face = "truck_" + culture, "canvas_" + culture, "truck_wheel_" + culture
    L, W, r = s["L"], s["W"], s["r"]
    m = M("truck_" + culture + ("_loaded" if loaded else ""), L)
    xF = L / 2
    tz = W / 2 - 0.2                       # wheel centre line
    cab_len, Wc = 1.45, min(W - 0.2, 1.95)
    hw = Wc / 2
    if s["layout"] == "bonnet":
        x_g = xF - 0.22                    # grille face
        x_cab = x_g - s["bon_len"]         # cab front (firewall)
        xf = x_g - 0.5                     # front axle
        floor = r + 0.3
    else:                                  # cab-over: the cab sits over the front axle
        x_cab = xF - 0.08
        xf = xF - 1.0
        floor = 2 * r + 0.05
    xc0 = x_cab - cab_len
    xr = xf - s["wb"]
    rears = [xr - s["tandem"] / 2, xr + s["tandem"] / 2] if s["tandem"] else [xr]
    bed_h = 2 * r + 0.22
    bed_x1 = xc0 - 0.08

    # chassis, bumper, axles
    m.mirror_box(-L / 2 + 0.25, r - 0.05, 0.38, xF - 0.12, r + 0.17, 0.48, "chassis")
    m.box(xF - 0.14, r + 0.0, -W / 2 + 0.12, xF, r + 0.16, W / 2 - 0.12, "chassis")
    for x in [xf] + rears:
        m.cyl("z", x, r, 0.055, -tz, tz, "chassis", sides=6)
    for x in rears:
        m.box(x - 0.18, r - 0.2, -0.22, x + 0.18, r + 0.18, 0.22, "chassis")   # differential
    # wheels
    wheel(m, xf, r, tz, 0.26, face), wheel(m, xf, r, -tz, 0.26, face)
    for x in rears:
        if s["duals"]:
            for zc in (tz - 0.13, tz + 0.13, -tz + 0.13, -tz - 0.13):
                wheel(m, x, r, zc, 0.25, face)
        else:
            wheel(m, x, r, tz, 0.28, face), wheel(m, x, r, -tz, 0.28, face)

    # engine bonnet, grille, front mudguards, running boards
    belt = floor + 0.75
    if s["layout"] == "bonnet":
        bw, bh, rr = s["bon_w"], s["bon_h"], 0.12
        y0 = r + 0.1
        m.prism("x", [(y0, -bw), (y0, bw), (bh - rr, bw), (bh, bw - rr), (bh, -bw + rr), (bh - rr, -bw)], x_cab, x_g, paint)
        gw = {"tall": bw - 0.06, "wide": bw + 0.02, "square": bw + 0.06}[s["grille"]]
        gm = "grille_h" if s["grille"] == "square" else "grille"
        m.box(x_g - 0.03, y0 + 0.05, -gw, x_g + 0.05, bh - 0.04, gw, gm)
        m.box(x_g + 0.05, bh - 0.12, -0.05, x_g + 0.08, bh - 0.02, 0.05, "chrome")      # radiator cap/badge
        belt = bh + 0.05
        # headlamps on the mudguards
        for zs in (1, -1):
            m.cyl("x", r + 0.55 + 0.25, zs * (bw + 0.22), 0.11, xf + 0.05, xf + 0.3, "chassis", cap="lamp", sides=10)
        fz0, fz1 = tz - 0.2, tz + 0.2
        if s["fender"] == "round":
            for zs in (1, -1):
                z0, z1 = sorted((zs * fz0, zs * fz1))
                arc_band(m, xf, r, r + 0.08, 0.035, math.radians(10), math.radians(172), 9, z0, z1, paint)
        else:
            for zs in (1, -1):
                z0, z1 = sorted((zs * fz0, zs * fz1))
                m.box(xf - r - 0.1, 2 * r + 0.08, z0, xf + r + 0.15, 2 * r + 0.12, z1, paint)
                m.box(xf + r + 0.12, r + 0.2, z0, xf + r + 0.15, 2 * r + 0.12, z1, paint)
        # inner aprons between bonnet and mudguards; running boards to the cab
        m.mirror_box(xc0, r + 0.15, bw, x_g - 0.05, r + 0.2, tz - 0.18, "chassis")
        m.mirror_box(xc0 - 0.05, r + 0.12, tz - 0.22, xf - r - 0.05, r + 0.17, tz + 0.2, paint)
    else:
        # cab-over: grille low in the cab front, lamps beside it, mudguards on the cab sides
        m.box(x_cab - 0.02, floor + 0.05, -0.45, x_cab + 0.03, belt - 0.1, 0.45, "grille")
        for zs in (1, -1):
            m.cyl("x", floor + 0.25, zs * (hw - 0.2), 0.11, x_cab, x_cab + 0.1, "chassis", cap="lamp", sides=10)
            z0, z1 = sorted((zs * (tz - 0.2), zs * (tz + 0.2)))
            arc_band(m, xf, r, r + 0.08, 0.035, math.radians(0), math.radians(180), 9, z0, z1, paint)
        m.box(xc0, r + 0.15, -hw, x_cab, floor, hw, "chassis")      # engine box under the cab

    # cab: a shell so the driver shows through the side windows
    y1 = max(s["cab_h"], floor + 0.36 + 1.42)            # headroom for a seated player (head 1.3 over the seat)
    m.box(xc0, floor - 0.05, -hw, x_cab, floor, hw, "chassis")                       # floor
    m.box(xc0, floor, -hw, xc0 + 0.05, y1 - 0.04, hw, paint)                        # back wall
    m.box(x_cab - 0.05, floor, -hw, x_cab, belt, hw, paint)                          # firewall/front
    m.box(x_cab - 0.04, belt, -hw + 0.06, x_cab, y1 - 0.08, hw - 0.06, "glass")      # windscreen
    for zs in (1, -1):
        z0, z1 = sorted((zs * (hw - 0.05), zs * hw))
        m.box(xc0, floor, z0, x_cab, belt, z1, paint)                                # doors to the belt line
        m.box(x_cab - 0.08, belt, z0, x_cab, y1, z1, paint)                          # A pillar
        m.box(xc0, belt, z0, xc0 + 0.12, y1, z1, paint)                              # B pillar
        m.box(x_cab - 0.06, belt, sorted((zs * (hw - 0.06), zs * hw))[0], x_cab, y1 - 0.08,
              sorted((zs * (hw - 0.06), zs * hw))[1], paint)
        # door window: the frame's top rail and a pane of (see-through) glass, so the cab reads as closed
        m.box(xc0 + 0.12, y1 - 0.2, z0, x_cab - 0.08, y1 - 0.06, z1, paint)
        gz0, gz1 = sorted((zs * (hw - 0.03), zs * (hw - 0.02)))
        m.box(xc0 + 0.12, belt, gz0, x_cab - 0.08, y1 - 0.2, gz1, "glass")
        m.box(xc0 + 0.55, belt - 0.12, z0 - 0.01 if zs < 0 else z1, xc0 + 0.7, belt - 0.09,
              z0 if zs < 0 else z1 + 0.01, "chrome")                                   # door handle
    roof = canv if s["cab_canvas"] else paint
    if s["cab_round"] and not s["cab_canvas"]:
        m.arc_roof(xc0 - 0.02, x_cab + 0.03, hw + 0.02, y1 - 0.1, 0.12, roof, thick=0.05)
    else:
        m.box(xc0 - 0.02, y1 - 0.06, -hw - 0.02, x_cab + 0.04, y1, hw + 0.02, roof)
    m.box(xc0 + 0.06, floor, -hw + 0.08, xc0 + 0.55, floor + 0.42, hw - 0.08, "harness")   # seat
    m.box(xc0 + 0.06, floor + 0.42, -hw + 0.08, xc0 + 0.14, floor + 0.9, hw - 0.08, "harness")
    dz = 0.42 if s["rhd"] else -0.42
    m.cyl("x", floor + 0.85, dz, 0.2, x_cab - 0.5, x_cab - 0.47, "chassis", sides=10)      # steering wheel
    rod(m, (x_cab - 0.48, floor + 0.85, dz), (x_cab - 0.12, floor + 0.35, dz), 0.05, "chassis")

    # load bed
    m.box(-L / 2, bed_h - 0.1, -W / 2, bed_x1, bed_h, W / 2, "bed_wood")
    side = 0.55
    if s["stakes"]:
        for x in [(-L / 2) + i * ((bed_x1 + L / 2) / 5) for i in range(6)]:
            m.mirror_box(x, bed_h, W / 2 - 0.06, x + 0.08, bed_h + 0.95, W / 2, "chassis")
        for y in (bed_h + 0.25, bed_h + 0.6, bed_h + 0.9):
            m.mirror_box(-L / 2, y, W / 2 - 0.05, bed_x1, y + 0.12, W / 2 - 0.01, "bed_wood")
    else:
        m.mirror_box(-L / 2, bed_h, W / 2 - 0.05, bed_x1, bed_h + side, W / 2, "bed_wood")
        m.box(-L / 2, bed_h, -W / 2, -L / 2 + 0.05, bed_h + side, W / 2, "bed_wood")         # tailgate
        m.box(bed_x1 - 0.05, bed_h, -W / 2, bed_x1, bed_h + side + 0.35, W / 2, "bed_wood")  # headboard
    for x in rears:                                                                       # rear mudguards
        m.mirror_box(x - r - 0.15, bed_h - 0.14, tz - 0.25, x + r + 0.15, bed_h - 0.1, tz + 0.25, "chassis")
    if s["tilt"]:
        top = s["tilt"]
        eave = top - 0.3
        m.mirror_box(-L / 2, bed_h + side, W / 2 - 0.03, bed_x1, eave, W / 2, canv)
        m.box(bed_x1 - 0.04, bed_h + side, -W / 2, bed_x1, eave, W / 2, canv)
        m.box(-L / 2, bed_h + side + 0.3, -W / 2, -L / 2 + 0.03, eave, W / 2, canv)        # rear flap, rolled part open
        m.arc_roof(-L / 2, bed_x1, W / 2, eave, 0.3, canv, thick=0.04, ends=canv)
        if s["bows"]:
            for x in [(-L / 2) + i * ((bed_x1 + L / 2) / 4) for i in range(1, 4)]:
                m.arc_roof(x - 0.03, x + 0.03, W / 2 + 0.01, eave, 0.31, "chassis", thick=0.03)
    if not loaded:                                                                       # troop benches down both sides
        m.mirror_box(-L / 2 + 0.2, bed_h, W / 2 - 0.45, bed_x1 - 0.15, bed_h + 0.38, W / 2 - 0.1, "bed_wood")
    if loaded and not s["tilt"]:
        n = 4
        step = (bed_x1 + L / 2 - 0.3) / n
        for i in range(n):
            x0 = -L / 2 + 0.15 + i * step
            for zs in (-1, 1):
                z0, z1 = sorted((zs * 0.05, zs * (W / 2 - 0.12)))
                m.box(x0, bed_h, z0, x0 + step - 0.08, bed_h + 0.5, z1, "crate")
            m.box(x0 + 0.1, bed_h + 0.5, -0.6, x0 + step - 0.2, bed_h + 0.85, 0.6, "sacks")
    seat = (round(xc0 + 0.32, 3), round(floor + 0.36, 3), dz)
    crew = [list(seat), [seat[0], seat[1], -dz]]                                         # driver and his mate in the cab
    if not loaded:                                                                       # a squad of 8 on the benches
        span = bed_x1 - 0.5 - (-L / 2 + 0.5)
        for i in range(4):
            x = round(bed_x1 - 0.5 - i * span / 3, 3)
            for zs in (1, -1):
                crew.append([x, round(bed_h + 0.38, 3), round(zs * (W / 2 - 0.3), 3)])
    meta = {"culture": culture, "label": s["label"], "seat": list(seat), "crew": crew}
    if s["tilt"] and not loaded:
        meta["covered"] = True                                                           # men on the benches are out of sight
    return m, meta


# ---------------------------------------------------------------- drivers


def driver(culture):
    """a seated soldier in his field cap, hands forward on the wheel or the reins; origin under the hips"""
    m = M("driver_" + culture, 0.6)
    u = "uni_" + culture
    for zs in (1, -1):
        z0, z1 = sorted((zs * 0.03, zs * 0.2))
        m.box(-0.05, 0.0, z0, 0.45, 0.17, z1, u)                     # thigh
        m.box(0.33, -0.42, z0, 0.47, 0.04, z1, u)                    # shin
        m.box(0.32, -0.5, z0, 0.58, -0.38, z1, "fig_boots")          # boot
        za, zb = sorted((zs * 0.22, zs * 0.31))
        m.box(-0.08, 0.3, za, 0.08, 0.6, zb, u)                      # upper arm
        za, zb = sorted((zs * 0.16, zs * 0.27))
        rod(m, (0.0, 0.33, zs * 0.25), (0.38, 0.38, zs * 0.2), 0.1, u)   # forearm
        m.box(0.36, 0.33, za, 0.46, 0.42, zb, "fig_skin")            # hand
    m.box(-0.16, 0.05, -0.23, 0.1, 0.64, 0.23, u)                    # torso
    m.box(-0.07, 0.6, -0.08, 0.05, 0.64, 0.08, "fig_skin")          # neck
    m.box(-0.11, 0.64, -0.1, 0.1, 0.85, 0.1, "fig_skin")            # head
    m.box(-0.12, 0.82, -0.11, 0.12, 0.9, 0.11, u)                    # field cap
    m.box(0.1, 0.82, -0.09, 0.16, 0.85, 0.09, u)                     # peak
    return m


# ---------------------------------------------------------------- horse wagon


def horse(m, x, z, coat_mat, stride=0.0):
    """a draught horse standing at (x, z), facing +x, ~1.6 m at the withers"""
    # legs swing in a trot: diagonal pairs together (phase 0 / pi), the other horse half a stride later
    for dx, dz, k in ((0.5, 0.15, 1), (0.5, -0.15, -1), (-0.55, 0.15, -1), (-0.55, -0.15, 1)):
        lx = x + dx + k * stride
        phase = (0.0 if k > 0 else math.pi) + (math.pi / 2 if stride < 0 else 0.0)
        with m.grp("l", lx, 1.0, phase):
            m.box(lx - 0.07, 0.12, z + dz - 0.07, lx + 0.07, 1.0, z + dz + 0.07, coat_mat)
            m.box(lx - 0.09, 0.0, z + dz - 0.09, lx + 0.09, 0.13, z + dz + 0.09, "hoof")
    m.cyl("x", 1.25, z, 0.37, x - 0.72, x + 0.58, coat_mat, sides=10)       # barrel
    m.box(x + 0.45, 0.95, z - 0.28, x + 0.75, 1.5, z + 0.28, coat_mat)        # chest
    m.box(x - 0.88, 0.95, z - 0.3, x - 0.55, 1.58, z + 0.3, coat_mat)         # quarters
    m.prism("z", [(x + 0.5, 1.28), (x + 0.82, 1.3), (x + 1.02, 2.0), (x + 0.74, 2.1)], z - 0.14, z + 0.14, coat_mat)   # neck
    m.prism("z", [(x + 0.76, 2.22), (x + 0.92, 1.92), (x + 1.36, 1.6), (x + 1.42, 1.78)], z - 0.11, z + 0.11, coat_mat)  # head
    m.box(x + 0.76, 2.18, z - 0.1, x + 0.84, 2.34, z - 0.04, coat_mat), m.box(x + 0.76, 2.18, z + 0.04, x + 0.84, 2.34, z + 0.1, coat_mat)
    m.prism("z", [(x + 0.52, 1.62), (x + 0.74, 2.1), (x + 0.78, 2.22), (x + 0.47, 1.74)], z - 0.05, z + 0.05, "mane")
    m.prism("z", [(x - 0.86, 1.5), (x - 0.92, 1.55), (x - 1.02, 0.85), (x - 0.92, 0.82)], z - 0.06, z + 0.06, "mane")  # tail
    # harness: collar, belly band, bridle, traces back to the swingletree
    m.box(x + 0.62, 1.08, z - 0.2, x + 0.78, 1.72, z + 0.2, "collar")
    m.box(x + 0.22, 0.86, z - 0.39, x + 0.32, 1.64, z + 0.39, "harness")
    rod(m, (x + 0.86, 2.0, z), (x + 1.3, 1.7, z), 0.24, "harness", h=0.03)
    for zs in (0.2, -0.2):
        rod(m, (x + 0.7, 1.28, z + zs), (x - 1.25, 1.05, z + zs * 1.05), 0.03, "harness", h=0.06)


def horse_wagon(loaded=False, culture=None):
    """The Hf.1 light field wagon: wooden box body on spoked wheels (small front, large rear), a driver's box at
    the front, pulled by a pair of horses on a centre pole."""
    m = M("horse_wagon" + ("_loaded" if loaded else ""))
    wood = "wagon_wood"
    # body
    x0, x1, hz, fl = -1.55, 1.45, 0.62, 1.0
    m.box(x0, fl - 0.08, -hz, x1, fl, hz, wood)
    m.mirror_box(x0, fl, hz - 0.04, x1, fl + 0.45, hz, wood)
    m.box(x0, fl, -hz, x0 + 0.04, fl + 0.45, hz, wood)
    m.box(x1 - 0.04, fl, -hz, x1, fl + 0.6, hz, wood)
    m.mirror_box(x0, fl - 0.12, 0.3, x1, fl - 0.08, 0.36, "iron")                # under-frame
    # driver's box and footboard
    m.box(x1 - 0.35, fl + 0.45, -0.58, x1 + 0.02, fl + 0.55, 0.58, wood)
    m.box(x1 - 0.38, fl + 0.55, -0.58, x1 - 0.3, fl + 0.85, 0.58, wood)
    m.prism("z", [(x1, fl + 0.05), (x1 + 0.45, fl - 0.05), (x1 + 0.47, fl), (x1, fl + 0.1)], -0.55, 0.55, wood)
    # wheels and axles
    tz = 0.76
    for x, r, face in ((-0.95, 0.62, "spoke_wheel_big"), (1.0, 0.47, "spoke_wheel_small")):
        with m.grp("w", x, r, r):
            for zs in (1, -1):
                m.cone("z", x, r, r, r, zs * tz - 0.04, zs * tz + 0.04, "iron", cap=face, sides=16)
            m.cyl("z", x, r, 0.05, -tz, tz, "iron", sides=6)
        m.box(x - 0.08, r, -0.5, x + 0.08, fl - 0.08, 0.5, wood)                  # bolster
    # pole and swingletrees
    xh = 3.25                                                                       # horses' centre
    rod(m, (1.0, 0.75, 0), (xh + 1.0, 1.1, 0), 0.09, wood)
    for zs in (0.42, -0.42):
        m.box(xh - 1.32, 1.0, zs - 0.35, xh - 1.24, 1.08, zs + 0.35, wood)
    horse(m, xh, 0.42, "horse_bay", stride=0.06)
    horse(m, xh, -0.42, "horse_dark", stride=-0.06)
    # reins from the driver's hands to the bits
    seat = (x1 - 0.18, fl + 0.55, -0.2)
    hands = (seat[0] + 0.42, seat[1] + 0.38)
    for zs in (0.42, -0.42):
        for dz in (0.1, -0.1):
            rod(m, (hands[0], hands[1], seat[2] + dz * 0.6), (xh + 1.3, 1.72, zs + dz), 0.02, "harness")
    if loaded:
        m.box(x0 + 0.1, fl, -hz + 0.08, x1 - 0.5, fl + 0.4, hz - 0.08, "crate")
        m.arc_roof(x0 + 0.05, x1 - 0.45, hz - 0.02, fl + 0.4, 0.3, "sacks", thick=0.04, ends="sacks")
    # centre the model on its length (rear of the body to the horses' noses)
    front, back = xh + 1.45, x0
    shift = -(front + back) / 2
    m.shift(shift)
    m.length = front - back
    return m, {"label": "Hf.1 light field wagon, two-horse team", "seat": [round(seat[0] + shift, 3), seat[1], seat[2]]}


def limber():
    """A gun limber: a two-wheeled ammunition chest on its axle, a pole forward to four horses in two pairs (the wheel
    pair and the lead pair), the pintle hook at the back where the gun's trail is hooked on."""
    m = M("horse_wagon_limber")
    wood = "wagon_wood"
    r, tz = 0.68, 0.72
    with m.grp("w", 0.0, r, r):
        for zs in (1, -1):
            m.cone("z", 0.0, r, r, r, zs * tz - 0.04, zs * tz + 0.04, "iron", cap="spoke_wheel_big", sides=16)
        m.cyl("z", 0.0, r, 0.05, -tz, tz, "iron", sides=6)
    m.box(-0.45, r + 0.08, -0.55, 0.45, r + 0.62, 0.55, wood)                        # the ammunition chest
    m.box(-0.47, r + 0.62, -0.57, 0.47, r + 0.68, 0.57, "iron")                      # its lid, the gunners' seat
    m.box(-0.75, r - 0.05, -0.08, 0.6, r + 0.05, 0.08, wood)                         # the perch
    m.box(-0.85, r - 0.2, -0.04, -0.72, r + 0.02, 0.04, "iron")                      # the pintle hook
    xw, xl = 2.3, 4.6                                                                 # wheel pair, lead pair
    rod(m, (0.5, r, 0), (xw + 1.0, 1.1, 0), 0.08, wood)                               # the pole
    for zs in (0.42, -0.42):
        m.box(xw - 1.32, 1.0, zs - 0.35, xw - 1.24, 1.08, zs + 0.35, wood)
    horse(m, xw, 0.42, "horse_bay", stride=0.06)
    horse(m, xw, -0.42, "horse_dark", stride=-0.06)
    horse(m, xl, 0.42, "horse_dark", stride=-0.06)
    horse(m, xl, -0.42, "horse_bay", stride=0.06)
    for zs in (0.42, -0.42):                                                          # the lead traces past the wheelers
        rod(m, (xw + 0.7, 1.28, zs * 1.3), (xl - 1.25, 1.05, zs), 0.03, "harness", h=0.06)
    front, back = xl + 1.45, -0.9
    shift = -(front + back) / 2
    m.shift(shift)
    m.length = front - back
    seat = (round(xw - 0.1 + shift, 3), 1.75, -0.42)                                 # the driver rides the near wheeler
    return m, {"label": "Gun limber and four-horse team", "seat": list(seat)}


def all_models():
    out = {}
    for c in TRUCKS:
        for loaded in (False, True):
            if loaded and TRUCKS[c].get("tilt"):
                continue
            mm, meta = truck(c, loaded)
            out[mm.name] = (mm, meta)
        out["driver_" + c] = (driver(c), {"culture": c})
    for loaded in (False, True):
        mm, meta = horse_wagon(loaded)
        out[mm.name] = (mm, meta)
    mm, meta = limber()
    out[mm.name] = (mm, meta)
    return out


if __name__ == "__main__":
    total = 0
    models = all_models()
    for name, (m, meta) in models.items():
        total += m.save(meta)
    print(f"{len(models)} road vehicle models, {total} quads")

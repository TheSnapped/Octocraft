"""Hand-held weapons for every culture, built in Blender at real dimensions and exported straight to the game's
mesh format (assets/octocraft/train_models/wpn_<name>.json). Run headless:

    blender -b --factory-startup -P tools/blender_guns.py -- <out dir> [names...]

Each gun is modelled from its real proportions: the stock and receiver as bevelled side profiles, barrels and
jackets as tubes (perforated jackets cut with real holes), bolts, sights, bands, magazines, bipods and slings as
separate pieces. Every surface gets a finish (blued or parkerised steel, walnut, beech, birch, bakelite, brass,
leather) whose texture is tiled at one texel density (about 1000 texels a metre, the grain running along the gun),
and every vertex an ambient-occlusion shade baked by ray casting, so it holds up a hand's length from the eye.

Axes: x toward the muzzle, y up, z to the right; metres; the origin at the trigger. Moving parts carry a group:
"b" the bolt or cocking handle (slides back), "m" the magazine (drops out on a reload).
"""
import bpy, bmesh, json, math, os, random, sys
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
OUT = ARGS[0] if ARGS else "."
ONLY = set(ARGS[1:])

OBJS = []          # (object, finish, group)
FIN = ["blued"]
GRP = [None]


class fin:
    def __init__(self, f): self.f = f
    def __enter__(self): self.p = FIN[0]; FIN[0] = self.f
    def __exit__(self, *a): FIN[0] = self.p


class grp:
    """with grp(("b", px, py, travel)): parts built inside move together"""
    def __init__(self, g): self.g = g
    def __enter__(self): self.p = GRP[0]; GRP[0] = self.g
    def __exit__(self, *a): GRP[0] = self.p


def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    OBJS.clear()


def _obj(bm, bevel=0.0, seg=3, angle=40, smooth=True, recalc=True):
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-6)
    if recalc:
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    me = bpy.data.meshes.new("m"); bm.to_mesh(me); bm.free()
    o = bpy.data.objects.new("o", me); bpy.context.scene.collection.objects.link(o)
    if bevel:
        m = o.modifiers.new("b", "BEVEL"); m.width = bevel; m.segments = seg
        m.limit_method = "ANGLE"; m.angle_limit = math.radians(angle); m.use_clamp_overlap = True
        m.harden_normals = False
    OBJS.append((o, FIN[0], GRP[0]))
    return o


def prism(profile, z0, z1, bevel=0.003, seg=3):
    """a side profile (x, y points, either winding) extruded across z0..z1"""
    bm = bmesh.new()
    a = [bm.verts.new((x, y, z0)) for x, y in profile]
    b = [bm.verts.new((x, y, z1)) for x, y in profile]
    n = len(profile)
    bm.faces.new(a)
    bm.faces.new(list(reversed(b)))
    for i in range(n):
        j = (i + 1) % n
        bm.faces.new((a[i], a[j], b[j], b[i]))
    return _obj(bm, bevel, seg)


def sym_prism(profile, w, bevel=0.003, zc=0.0, seg=3):
    return prism(profile, zc - w / 2, zc + w / 2, bevel, seg)


def loft(rings, bevel=0.0, cap=True, seg=2):
    """rings of points (same count), joined in order: stocks and grips whose width changes along them"""
    bm = bmesh.new()
    R = [[bm.verts.new(p) for p in r] for r in rings]
    n = len(R[0])
    for a, b in zip(R, R[1:]):
        for i in range(n):
            j = (i + 1) % n
            bm.faces.new((a[i], a[j], b[j], b[i]))
    if cap:
        bm.faces.new(R[0]); bm.faces.new(list(reversed(R[-1])))
    return _obj(bm, bevel, seg)


def section(x, y0, y1, w0, w1, n=10, zc=0.0, round_=0.6):
    """a rounded cross-section of a stock at x: y0 bottom, y1 top, widths w0 (bottom) / w1 (top)"""
    pts = []
    cy, hh = (y0 + y1) / 2, (y1 - y0) / 2
    for i in range(n):
        a = 2 * math.pi * i / n
        s, c = math.sin(a), math.cos(a)
        # superellipse: flatter sides with rounded corners
        e = 2 / (1 + round_ * 2)
        yy = cy + hh * math.copysign(abs(s) ** e, s)
        t = (yy - y0) / max(1e-6, y1 - y0)
        hw = (w0 + (w1 - w0) * t) / 2
        zz = zc + hw * math.copysign(abs(c) ** e, c)
        pts.append((x, yy, zz))
    return pts


def tube(x0, x1, r, y=0.0, z=0.0, seg=24, r1=None, bevel=0.0, hollow=None):
    """a cylinder along x; r1 tapers it; hollow: the bore radius (the muzzle shows a dark hole)"""
    bm = bmesh.new()
    r1 = r if r1 is None else r1
    A = [bm.verts.new((x0, y + r * math.cos(2 * math.pi * i / seg), z + r * math.sin(2 * math.pi * i / seg))) for i in range(seg)]
    B = [bm.verts.new((x1, y + r1 * math.cos(2 * math.pi * i / seg), z + r1 * math.sin(2 * math.pi * i / seg))) for i in range(seg)]
    for i in range(seg):
        j = (i + 1) % seg
        bm.faces.new((A[i], B[i], B[j], A[j]))
    bm.faces.new(list(reversed(A)))
    if hollow:
        H = [bm.verts.new((x1, y + hollow * math.cos(2 * math.pi * i / seg), z + hollow * math.sin(2 * math.pi * i / seg))) for i in range(seg)]
        for i in range(seg):
            j = (i + 1) % seg
            bm.faces.new((B[i], H[i], H[j], B[j]))
        o = _obj(bm, bevel)
        with fin("bore"):
            tube(x1 - 0.03, x1 - 0.0005, hollow * 0.98, y, z, seg)
        return o
    bm.faces.new(B)
    return _obj(bm, bevel)


def box(c, s, bevel=0.002, rz=0.0, ry=0.0, rx=0.0):
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    M = Matrix.Translation(c) @ Matrix.Rotation(ry, 4, "Y") @ Matrix.Rotation(rz, 4, "Z") @ Matrix.Rotation(rx, 4, "X") @ Matrix.Diagonal((*s, 1))
    bmesh.ops.transform(bm, matrix=M, verts=bm.verts)
    return _obj(bm, bevel)


def cylz(c, r, h, seg=16, bevel=0.0):
    """a short cylinder across the gun (pins, knobs, swivels)"""
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=True, segments=seg, radius1=r, radius2=r, depth=h)
    bmesh.ops.transform(bm, matrix=Matrix.Translation(c) @ Matrix.Rotation(math.pi / 2, 4, "X"), verts=bm.verts)
    return _obj(bm, bevel)


def cyly(c, r, h, seg=16, bevel=0.0, r2=None):
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=True, segments=seg, radius1=r, radius2=r if r2 is None else r2, depth=h)
    bmesh.ops.transform(bm, matrix=Matrix.Translation(c) @ Matrix.Rotation(-math.pi / 2, 4, "X"), verts=bm.verts)
    return _obj(bm, bevel)


def sphere(c, r, seg=12):
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=seg, v_segments=max(6, seg // 2), radius=r)
    bmesh.ops.transform(bm, matrix=Matrix.Translation(c), verts=bm.verts)
    return _obj(bm)


def torus_x(x, y, z, R, r, a0=0, a1=360, seg=20, rseg=8):
    """a ring round the x axis (barrel bands) or part of one"""
    bm = bmesh.new()
    rings = []
    n = max(2, int(seg * (a1 - a0) / 360) + 1)
    for i in range(n):
        a = math.radians(a0 + (a1 - a0) * i / (n - 1))
        ring = []
        for k in range(rseg):
            b = 2 * math.pi * k / rseg
            rr = R + r * math.cos(b)
            ring.append(bm.verts.new((x + r * math.sin(b), y + rr * math.cos(a), z + rr * math.sin(a))))
        rings.append(ring)
    closed = (a1 - a0) >= 360
    pairs = list(zip(rings, rings[1:]))
    for A, B in pairs:
        for k in range(rseg):
            j = (k + 1) % rseg
            bm.faces.new((A[k], A[j], B[j], B[k]))
    return _obj(bm)


def band(x, r, w, y=0.0, z=0.0, t=0.0025):
    """a barrel band or nose cap: a short sleeve"""
    return tube(x - w / 2, x + w / 2, r + t, y, z, seg=24, bevel=0.0008)


def trigger_guard(x0, x1, y, depth, w=0.007, t=0.004):
    """the bow round the trigger, swept as a flat strap"""
    pts = []
    n = 14
    for i in range(n + 1):
        a = math.pi * i / n
        pts.append((x0 + (x1 - x0) * (1 - math.cos(a)) / 2, y - depth * math.sin(a)))
    outer = [(px, py - t / 2) for px, py in pts]
    inner = [(px, py + t / 2) for px, py in reversed(pts)]
    with fin(FIN[0]):
        prism(outer + inner, -w / 2, w / 2, bevel=0.001)
    # the trigger
    prism([(0.004, y), (0.0, y - depth * 0.75), (-0.004, y - depth * 0.7), (-0.001, y)], -0.003, 0.003, bevel=0.0008)


def perforated(x0, x1, r, y=0.0, z=0.0, hole=0.008, seg=40, stagger=True):
    """a jacket pierced with holes: a tube of small cells with every other block of cells left open (the way
    MG and SMG barrel shrouds are punched); one surface, seen from inside and out"""
    cell = 2 * math.pi * r / seg
    nx = max(4, int(round((x1 - x0) / (hole / 2))))
    dx = (x1 - x0) / nx
    k = max(1, int(round(hole / 2 / cell)))          # cells across a hole, around
    bm = bmesh.new()
    V = [[bm.verts.new((x0 + i * dx, y + r * math.cos(2 * math.pi * j / seg), z + r * math.sin(2 * math.pi * j / seg)))
          for j in range(seg)] for i in range(nx + 1)]
    for i in range(nx):
        for j in range(seg):
            # holes: 2 cells long, k*2 cells round, every other row staggered; a solid margin at each end
            bi, bj = i // 2, (j + (k if stagger and (i // 2) % 2 else 0)) // (2 * k)
            open_ = 1 <= bi < nx // 2 - 1 and (i % 2 == 0 or True) and bi % 2 == 1 and bj % 2 == 0
            if open_:
                continue
            jj = (j + 1) % seg
            bm.faces.new((V[i][j], V[i + 1][j], V[i + 1][jj], V[i][jj]))
    return _obj(bm)


def bipod(x, y, legs=0.33, spread=0.2, folded=True):
    """a two-legged bipod hinged under the barrel, folded forward along it"""
    with fin("blued"):
        box((x, y - 0.012, 0), (0.025, 0.018, 0.04), bevel=0.002)
        for s in (-1, 1):
            if folded:
                tube(x, x + legs, 0.0055, y - 0.022, s * 0.014, seg=10)
                box((x + legs, y - 0.022, s * 0.014), (0.02, 0.006, 0.018), bevel=0.001)
            else:
                pass


def sling_swivel(x, y, z=0.0):
    with fin("blued"):
        torus_x(x, y - 0.008, z, 0.007, 0.0015, seg=14, rseg=6)


# ------------------------------------------------------------------------------------------------ rifles

def stock_rifle(p):
    """a one-piece rifle stock: butt, wrist, fore-end to the nose; p: dict of the gun's dimensions"""
    wood = p.get("wood", "walnut")
    L0 = p["butt"]                      # butt plate x (negative)
    fx = p["fore"]                      # fore-end tip x
    pistol = p.get("pistol", 0.0)       # how far a pistol grip drops (0: straight English wrist)
    with fin(wood):
        rings = []
        # butt: deep at the heel, rising to the comb, narrowing into the wrist
        by = p.get("bore_y", 0.022)
        st = [  # x, bottom y, top y, width bottom, width top
            (L0, -0.135, -0.018, 0.040, 0.032),
            (L0 + 0.05, -0.128, -0.016, 0.042, 0.036),
            (L0 + 0.14, -0.106, -0.012, 0.041, 0.036),
            (L0 + 0.22, -0.084 - pistol * 0.3, -0.010, 0.036, 0.032),
            (-0.085, -0.052 - pistol, -0.006, 0.030, 0.028),
            (-0.045, -0.042 - pistol * 0.6, by - 0.004, 0.030, 0.032),
            (0.00, -0.032, by - 0.002, 0.034, 0.036),
            (0.13, -0.036, by - 0.002, 0.040, 0.038),
            (0.22, -0.028, by - 0.003, 0.036, 0.034),
            (fx - 0.08, -0.016, by - 0.003, 0.032, 0.031),
            (fx, -0.010, by - 0.004, 0.028, 0.027),
        ]
        for x, y0, y1, w0, w1 in st:
            rings.append(section(x, y0, y1, w0, w1, n=16))
        loft(rings, bevel=0.0)
        # the upper handguard over the barrel, from the rear sight to the first band
        h0 = p.get("rear_x", 0.22) + 0.04
        h1 = p.get("bands", [0.4])[0] - 0.01
        if h1 > h0 + 0.05 and not p.get("no_guard"):
            loft([section(x, by - 0.006, by + 0.0135, 0.03, 0.022, n=12) for x in (h0, (h0 + h1) / 2, h1)])
    # butt plate
    with fin("blued"):
        box((L0 - 0.004, -0.06, 0), (0.008, 0.13, 0.036), bevel=0.0025)


def bolt_action(name, p):
    """a bolt-action rifle"""
    bx = p.get("barrel_x", 0.07)
    L = p["length"]
    muzzle = L + p["butt"]
    by = p.get("bore_y", 0.022)
    stock_rifle(p)
    # receiver
    with fin(p.get("steel", "blued")):
        rec = p.get("receiver", "round")
        if rec == "hex":                                           # Mosin: a hexagonal receiver
            pts = [(-0.07, by + 0.016), (0.13, by + 0.016), (0.14, by + 0.004), (0.14, by - 0.016), (-0.07, by - 0.016)]
            prism(pts, -0.015, 0.015, bevel=0.002)
        else:
            tube(-0.07, 0.14, 0.0165, by, 0, seg=24, bevel=0.0005)
        # barrel: thicker at the chamber, tapering
        tube(0.14, muzzle, p.get("barrel_r", 0.0105), by, 0, seg=20, r1=p.get("muzzle_r", 0.0085), hollow=0.0042)
        if p.get("jacket"):                                       # Belgian M1889: a thin steel tube around the whole barrel
            tube(0.14, muzzle - 0.035, p["jacket"], by, 0, seg=20, bevel=0.0005)
        # the magazine floor plate / box
        if p.get("box_mag"):                                     # Lee-Enfield: a detachable box under the action
            with grp(("m", 0.02, by - 0.05, 0.08)):
                prism([(-0.01, -0.035), (0.075, -0.035), (0.07, -0.09), (-0.005, -0.09)], -0.013, 0.013, bevel=0.0015)
        else:
            box((0.03, -0.038, 0), (0.09, 0.006, 0.026), bevel=0.0015)
        trigger_guard(-0.035, 0.045, -0.035, 0.032)
        # rear sight (tangent leaf on the barrel)
        rs = p.get("rear_x", 0.22)
        box((rs, by + 0.016, 0), (0.06, 0.008, 0.022), bevel=0.0015)
        box((rs + 0.02, by + 0.024, 0), (0.05, 0.003, 0.012), bevel=0.0008)
        if p.get("peep") and not p.get("scope"):                                      # aperture rear sight on the receiver
            box((-0.05, by + 0.028, 0), (0.012, 0.022, 0.018), bevel=0.002)
        # front sight: a post, hooded on most
        box((muzzle - 0.025, by + 0.016, 0), (0.016, 0.012, 0.005), bevel=0.0008)
        if p.get("hood", True):
            torus_x(muzzle - 0.025, by + 0.016, 0, 0.012, 0.0014, a0=-80, a1=80, seg=12, rseg=6)
        # bands
        for bxp in p.get("bands", [0.30, 0.48]):
            band(bxp, 0.020 if bxp < muzzle - 0.2 else 0.014, 0.018, by - 0.006)
        # nose cap / bayonet lug
        tube(muzzle - p.get("cap", 0.09), muzzle - p.get("cap", 0.09) + 0.03, 0.016, by - 0.004, 0, seg=20, bevel=0.0008)
        box((muzzle - p.get("cap", 0.09) + 0.01, by - 0.02, 0), (0.03, 0.008, 0.009), bevel=0.001)
        # cleaning rod under the barrel
        tube(p["fore"] - 0.02, muzzle - 0.03, 0.0032, by - 0.018, 0, seg=8)
    # the bolt: body, handle and knob; travels back about 9 cm
    with grp(("b", -0.02, by, p.get("throw", 0.09))):
        with fin("bright"):
            tube(-0.11, 0.10, 0.0085, by + 0.002, 0, seg=16)
            hx = p.get("handle_x", -0.05)
            bent = p.get("bent", True)
            hy = by - (0.022 if bent else 0.002)
            pts = [(hx - 0.004, by + 0.004), (hx + 0.004, by + 0.004), (hx + 0.004, hy), (hx - 0.004, hy)]
            prism(pts, 0.0, 0.055, bevel=0.0012)
            sphere((hx, hy, 0.058), p.get("knob", 0.0085), seg=14)
            # the cocking piece at the back
            cyly((-0.118, by + 0.002, 0), 0.0075, 0.016, seg=12)
    sling_swivel(p["butt"] + 0.2, -0.086 - p.get("pistol", 0.0) * 0.22)     # on the stock's belly
    sling_swivel(p.get("bands", [0.3])[-1], by - 0.03)


TRACES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "gun_traces")


def traced(name, p):
    """a gun traced from a reference photograph (tools/trace_gun.py): its parts as traced, then the moving parts
    and the details that stand out sideways, from p: "bolt" (a bolt-action's handle), "scope", "cocking" (a
    cocking handle on the side), "swivels"; p["trace"] names the trace (default: the gun's own name)"""
    with open(os.path.join(TRACES, p.get("trace", name) + ".json")) as f:
        t = json.load(f)
    p["butt"], by = t["butt"], p.get("bore_y", 0.022)
    for k in ("bolt", "cocking", "sidemag", "undermag", "scope"):                         # placed from the photo, unless the entry says otherwise
        if k in t and k not in p: p[k] = t[k]
    p["length"] = t["muzzle"] - t["butt"]
    if p.get("cheek"):                                   # a cheek rest sits on the traced comb, wherever it is
        cx = t["butt"] + 0.15
        tops = [v[1] for part in t["parts"] for v in part["v"] if abs(v[0] - cx) < 0.03]
        p["cheek_y"] = max(tops) + 0.004 if tops else -0.006
    gs = t.get("groups", {})
    for part in t["parts"]:
        g = part["group"]
        grp_t = None
        if g == "m":                                      # the magazine drops out downward on a reload
            r = gs.get("m", [0, 0, 0, 0])
            grp_t = ("m", (r[0] + r[2]) / 2, (r[1] + r[3]) / 2, p.get("mag_travel", 0.1))
        elif g == "b":                                    # the bolt / cocking handle runs back
            r = gs.get("b", [0, 0, 0, 0])
            grp_t = ("b", (r[0] + r[2]) / 2, (r[1] + r[3]) / 2, p.get("throw", 0.08))
        bm = bmesh.new()
        vs = [bm.verts.new(v) for v in part["v"]]
        for q in part["q"]:
            ids = []
            for i in q:
                if i not in ids: ids.append(i)
            if len(ids) < 3: continue
            try: bm.faces.new([vs[i] for i in ids])
            except ValueError: pass
        with fin(part["finish"]), grp(grp_t):
            _obj(bm, recalc=False)                        # the tracer winds every face outward
    # a bolt-action's handle and knob, on the right, travelling with the bolt
    if p.get("bolt"):
        bx, bent, knob = p["bolt"].get("x", -0.05), p["bolt"].get("bent", True), p["bolt"].get("knob", 0.0085)
        bt = by + p["bolt"].get("dy", 0.002)
        hz = p["bolt"].get("z", 0.052 if bent else 0.058)
        hy = bt - (p["bolt"].get("drop", 0.03) if bent else 0.006)
        with grp(("b", bx, bt, p.get("throw", 0.09))), fin("bright"):
            # the root on the bolt body, then the handle out to the knob (turned down on a bent handle)
            rx = bx + (0.01 if bent else 0.0)          # the photo gives the knob; a bent handle sweeps back to it
            rod((rx, bt, 0.008), (rx, bt - 0.002, 0.022), 0.0052)
            rod((rx, bt - 0.002, 0.02), (bx, hy, hz), 0.0042)
            sphere((bx, hy, hz), knob, seg=14)
    if p.get("cocking"):                                 # a cocking knob sticking out of the receiver's side
        ck = p["cocking"]
        cx, cy, cz = (ck["x"], by + ck.get("dy", 0.0), ck.get("z", 0.03)) if isinstance(ck, dict) else ck
        with grp(("b", cx, cy, p.get("throw", 0.08))), fin("blued"):
            cylz((cx, cy, cz / 2 + 0.006), 0.0055, cz, seg=12, bevel=0.001)
    if p.get("undermag"):                                 # a box magazine hanging below the receiver
        m = p["undermag"]
        L = m.get("length", 0.2)
        with grp(("m", m["x"], by - 0.03 - L / 2, p.get("mag_travel", 0.1))), fin("blued"):
            box((m["x"], by - 0.025 - L / 2, 0), (m.get("w", 0.04), L, m.get("t", 0.025)), bevel=0.002)
    if p.get("sidemag"):                                  # a box magazine standing out of the left side
        m = p["sidemag"]
        L = m.get("length", 0.2)
        with grp(("m", m["x"], by, p.get("mag_travel", 0.1))), fin("blued"):
            box((m["x"], by, -0.018 - L / 2), (m.get("w", 0.036), m.get("t", 0.022), L), bevel=0.002)
    for sx, sy in p.get("swivels", []):
        sling_swivel(sx, sy)
    if p.get("scope") and not p["scope"].get("traced"):  # a traced scope is already in the outline
        scope(p, by)


def rod(a, b, r, seg=10):
    """a round rod between two points"""
    a, b = Vector(a), Vector(b)
    d = b - a
    ln = d.length
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=True, segments=seg, radius1=r, radius2=r, depth=ln)
    rot = Vector((0, 0, 1)).rotation_difference(d.normalized()).to_matrix().to_4x4()
    bmesh.ops.transform(bm, matrix=Matrix.Translation((a + b) / 2) @ rot, verts=bm.verts)
    return _obj(bm)


def scope(p, by):
    """a telescopic sight on top of the action: eyepiece and objective bells, the tube, windage and elevation
    turrets, and its mount (rings on bases, or a one-piece side rail / turret mount)"""
    sc = p["scope"]
    x0, x1 = sc["x"]                                   # eyepiece end, objective end
    r = sc.get("r", 0.0125)
    y = by + sc.get("h", 0.046)
    z = sc.get("z", 0.0)                               # negative: offset to the left, clear of a straight bolt
    with fin(sc.get("finish", "blued")):
        tube(x0 + 0.055, x1 - 0.06, r, y, z, seg=24)                                  # the main tube
        tube(x0, x0 + 0.055, sc.get("eye", 0.019), y, z, seg=24, r1=r, bevel=0.0008)  # eyepiece bell
        tube(x1 - 0.06, x1 - 0.035, r, y, z, seg=24, r1=sc.get("obj", 0.02))          # objective bell, flaring
        tube(x1 - 0.035, x1, sc.get("obj", 0.02), y, z, seg=24, bevel=0.0008)
        tx = (x0 + x1) / 2 + sc.get("turret_dx", 0.0)
        cyly((tx, y + r, z), sc.get("turret_r", 0.0095), 0.016, seg=16, bevel=0.001)  # elevation drum
        cylz((tx, y, z + r + 0.008), sc.get("turret_r", 0.0095), 0.016, seg=16, bevel=0.001)  # windage drum
        for mx in sc.get("rings", [x0 + 0.075, x1 - 0.08]):
            torus_x(mx, y, z, r + 0.0025, 0.0028, seg=24, rseg=8)                      # the ring round the tube
            box((mx, (y - r + by + 0.012) / 2 - 0.001, z / 2), (0.016, y - r - by - 0.006, 0.014 + abs(z)), bevel=0.0015)  # its post
            box((mx, by + 0.014, 0), (0.026, 0.006, 0.024), bevel=0.0015)            # the base on the receiver
        if sc.get("rail"):                                                            # a one-piece mount along the action
            box(((x0 + x1) / 2, by + 0.019, 0), (min(0.16, x1 - x0 - 0.1), 0.006, 0.02), bevel=0.0015)
    with fin("bore"):                                                                 # the lenses
        tube(x0 - 0.001, x0 + 0.002, sc.get("eye", 0.019) - 0.003, y, z, seg=24)
        tube(x1 - 0.002, x1 + 0.001, sc.get("obj", 0.02) - 0.003, y, z, seg=24)
    if p.get("cheek"):                                                                # a cheek rest strapped on the comb
        with fin(p.get("wood", "walnut")):
            box((p["butt"] + 0.15, p.get("cheek_y", -0.006), 0.004), (0.15, 0.022, 0.034), bevel=0.005)


def marksman(name, p):
    """a sniper's rifle: the culture's bolt-action (or its own), a turned-down bolt, a telescope on top"""
    by = p.get("bore_y", 0.022)
    bolt_action(name, p)
    scope(p, by)


def garand(name, p):
    """the M1 Garand: semi-automatic, the operating rod down the right side"""
    q = dict(p)
    q.setdefault("pistol", 0.035)
    stock_rifle(q)
    by = 0.024
    muzzle = p["length"] + p["butt"]
    with fin("park"):
        prism([(-0.08, by + 0.02), (0.15, by + 0.02), (0.16, by - 0.018), (-0.08, by - 0.022)], -0.016, 0.016, bevel=0.002)
        tube(0.15, muzzle, 0.0115, by, 0, seg=20, r1=0.009, hollow=0.0042)
        tube(0.40, muzzle - 0.03, 0.006, by - 0.02, 0, seg=12)            # gas cylinder below
        box((muzzle - 0.04, by - 0.01, 0), (0.03, 0.04, 0.024), bevel=0.003)  # gas cylinder block
        box((-0.065, by + 0.03, 0), (0.025, 0.02, 0.03), bevel=0.003)       # aperture sight ears
        torus_x(-0.065, by + 0.036, 0, 0.007, 0.0016, seg=12, rseg=6)
        box((muzzle - 0.03, by + 0.022, 0), (0.012, 0.014, 0.004), bevel=0.001)
        trigger_guard(-0.035, 0.05, -0.035, 0.034)
        box((0.02, -0.04, 0), (0.1, 0.008, 0.028), bevel=0.002)
    with fin("walnut"):                                                      # the upper handguard
        loft([section(x, by - 0.01, by + 0.018, 0.032, 0.026, n=12) for x in (0.20, 0.30, 0.40, 0.48)])
    with grp(("b", 0.0, by, 0.085)):
        with fin("park"):
            box((0.02, by + 0.004, 0.019), (0.28, 0.008, 0.006), bevel=0.0015)   # op rod
            box((0.0, by + 0.002, 0.026), (0.012, 0.012, 0.014), bevel=0.002)    # its handle
    sling_swivel(p["butt"] + 0.2, -0.086)


# ------------------------------------------------------------------------------------------------ submachine guns

def smg(name, p):
    by = 0.02
    L, muzzle = p["length"], p["length"] + p["butt"]
    st = p.get("steel", "blued")
    # receiver tube
    with fin(st):
        tube(p["butt"] + p.get("rec_from", 0.14), p.get("rec_to", 0.16), p.get("rec_r", 0.018), by, 0, seg=24, bevel=0.0006)
        if p.get("shroud"):                                       # a perforated barrel jacket
            perforated(p.get("rec_to", 0.16), muzzle - 0.01, p["shroud"], by, 0, hole=0.012)
            torus_x(muzzle - 0.01, by, 0, p["shroud"], 0.0015, seg=24, rseg=6)
            tube(p.get("rec_to", 0.16), muzzle + 0.005, 0.0075, by, 0, seg=14, hollow=0.0045)
        else:
            tube(p.get("rec_to", 0.16), muzzle, 0.0095, by, 0, seg=16, hollow=0.0045)
        if p.get("comp"):                                         # Cutts compensator
            box((muzzle + 0.02, by, 0), (0.045, 0.02, 0.022), bevel=0.003)
        trigger_guard(-0.03, 0.04, -0.03, 0.028)
        box((muzzle - 0.02, by + 0.016, 0), (0.01, 0.012, 0.004), bevel=0.0008)
        if p.get("rest_bar"):                                     # MP 40: the bar under the barrel for firing from vehicle ports
            box((p.get("rec_to", 0.16) + 0.035, by - 0.016, 0), (0.05, 0.012, 0.014), bevel=0.002)
        box((p.get("rear_x", -0.02), by + 0.022, 0), (0.016, 0.014, 0.016), bevel=0.0015)
    # magazine
    mz = p.get("mag", "stick")
    with grp(("m", p.get("mag_x", 0.07), by - 0.03, 0.16)):
        with fin(st):
            mx = p.get("mag_x", 0.07)
            if mz == "stick":
                ml = p.get("mag_len", 0.24)
                prism([(mx - 0.017, by - 0.01), (mx + 0.017, by - 0.01), (mx + 0.017, by - ml), (mx - 0.017, by - ml)], -0.012, 0.012, bevel=0.0015)
                box((mx, by - 0.005, 0), (0.044, 0.025, 0.03), bevel=0.003)   # well
            elif mz == "side":                                     # Sten, Type 100: out to the left
                ml = p.get("mag_len", 0.2)
                prism([(mx - 0.016, -0.006), (mx + 0.016, -0.006), (mx + 0.016, -ml), (mx - 0.016, -ml)], -0.012, 0.012, bevel=0.0015)
                OBJS[-1][0].data.transform(Matrix.Translation((0, by, 0)) @ Matrix.Rotation(math.pi / 2, 4, "X"))
                tube(mx - 0.022, mx + 0.022, 0.016, by, -0.025, seg=12)
            elif mz == "drum":
                cylz((mx, by - 0.075, 0), 0.075, 0.05, seg=32, bevel=0.003)
                cylz((mx, by - 0.075, 0.026), 0.03, 0.006, seg=20)
            elif mz == "angled":                                   # MAS-38: angled forward
                ml = p.get("mag_len", 0.18)
                prism([(mx - 0.016, by - 0.01), (mx + 0.016, by - 0.01), (mx + 0.05, by - ml), (mx + 0.018, by - ml)], -0.011, 0.011, bevel=0.0015)
    # cocking handle
    with grp(("b", 0.0, by, 0.07)):
        with fin(st):
            box((p.get("cock_x", 0.04), by + 0.004, p.get("cock_z", -0.022)), (0.02, 0.01, 0.018), bevel=0.002)
    # stock and grips
    stock = p.get("stock", "wood")
    if stock == "wood":
        with fin(p.get("wood", "walnut")):
            rings = []
            for x, y0, y1, w0, w1 in [(p["butt"], -0.11, 0.015, 0.038, 0.032), (p["butt"] + 0.08, -0.10, 0.012, 0.038, 0.032),
                                      (-0.09, -0.055 - p.get("pistol", 0.0), 0.004, 0.030, 0.026), (-0.03, -0.04, 0.008, 0.032, 0.030),
                                      (p.get("fore", 0.14), -0.03, 0.01, 0.036, 0.032)]:
                rings.append(section(x, y0, y1, w0, w1, n=14))
            loft(rings)
        with fin("blued"):
            box((p["butt"] - 0.004, -0.045, 0), (0.008, 0.12, 0.036), bevel=0.0025)
    elif stock == "folding":                                        # MP 40: steel struts folded under
        with fin("blued"):
            r0 = p["butt"] + p.get("rec_from", 0.14)                  # hinged at the receiver's back, folded forward
            box((r0 + 0.11, -0.008, 0.013), (0.22, 0.007, 0.006), bevel=0.0015)
            box((r0 + 0.11, -0.008, -0.013), (0.22, 0.007, 0.006), bevel=0.0015)
            box((r0 + 0.225, -0.016, 0), (0.012, 0.026, 0.05), bevel=0.002)   # the butt plate, hanging under the front
        with fin(p.get("grip", "bakelite")):
            prism([(-0.035, 0.0), (0.005, 0.0), (-0.005, -0.10), (-0.05, -0.10)], -0.016, 0.016, bevel=0.004)
            box((0.12, -0.003, 0), (0.09, 0.024, 0.034), bevel=0.005)
    elif stock == "skeleton":                                       # Sten: a tube and a plate
        with fin("blued"):
            tube(p["butt"] + 0.02, -0.06, 0.0055, -0.03, 0, seg=10)
            tube(p["butt"] + 0.02, -0.06, 0.0055, 0.0, 0, seg=10)
            box((p["butt"], -0.03, 0), (0.008, 0.08, 0.04), bevel=0.002)
            prism([(-0.035, 0.0), (0.005, 0.0), (-0.004, -0.09), (-0.03, -0.09)], -0.008, 0.008, bevel=0.002)
    if p.get("foregrip"):                                           # Thompson's vertical fore grip
        with fin(p.get("wood", "walnut")):
            prism([(0.15, -0.0), (0.19, 0.0), (0.185, -0.10), (0.148, -0.10)], -0.015, 0.015, bevel=0.006)
    if p.get("pistol_grip_wood"):
        with fin(p.get("wood", "walnut")):
            prism([(-0.04, 0.0), (0.0, 0.0), (-0.01, -0.10), (-0.055, -0.10)], -0.015, 0.015, bevel=0.006)
    if stock == "wood":
        sling_swivel(p["butt"] + 0.12, -0.084)


# ------------------------------------------------------------------------------------------------ light machine guns

def lmg(name, p):
    by = 0.03
    muzzle = p["length"] + p["butt"]
    st = p.get("steel", "blued")
    with fin(st):
        # receiver: a box
        rx0, rx1 = p.get("rec", (-0.12, 0.22))
        prism([(rx0, by + 0.03), (rx1, by + 0.03), (rx1, by - 0.03), (rx0 + 0.02, by - 0.035), (rx0, by - 0.02)],
              -p.get("rec_w", 0.026), p.get("rec_w", 0.026), bevel=0.003)
        jacket = p.get("jacket")
        if jacket:
            jx1 = p.get("jacket_to", muzzle - 0.08)
            perforated(rx1, jx1, jacket, by, 0, hole=0.014)
            torus_x(jx1, by, 0, jacket, 0.002, seg=24, rseg=6)
            torus_x(rx1, by, 0, jacket, 0.002, seg=24, rseg=6)
        if p.get("fins"):                                       # cooling fins (Bren, Madsen: rings round the barrel)
            for i in range(p["fins"]):
                x = rx1 + 0.03 + i * 0.012
                tube(x, x + 0.005, 0.017, by, 0, seg=20)
        tube(rx1, muzzle, p.get("barrel_r", 0.0115), by, 0, seg=20, r1=p.get("muzzle_r", 0.01), hollow=0.0045)
        if p.get("flash"):                                       # a coned flash hider
            tube(muzzle, muzzle + 0.06, 0.012, by, 0, seg=20, r1=0.019, hollow=0.012)
        if p.get("gas"):                                          # a gas tube under the barrel
            tube(rx1, p["gas"], 0.0085, by - 0.03, 0, seg=14)
        trigger_guard(-0.04, 0.05, -0.04, 0.03)
        box((muzzle - 0.05, by + 0.024, 0), (0.012, 0.018, 0.005), bevel=0.001)
        box((rx1 - 0.05, by + 0.04, 0), (0.04, 0.016, 0.02), bevel=0.002)      # rear sight
        if p.get("carry"):                                         # carrying handle
            box((rx1 + 0.08, by + 0.055, 0), (0.12, 0.012, 0.012), bevel=0.003)
            box((rx1 + 0.04, by + 0.04, 0), (0.012, 0.03, 0.012), bevel=0.002)
            box((rx1 + 0.12, by + 0.04, 0), (0.012, 0.03, 0.012), bevel=0.002)
    # magazine
    mz = p.get("mag", "top")
    mx = p.get("mag_x", 0.05)
    with grp(("m", mx, by + 0.04, 0.14)):
        with fin(st):
            if mz == "top":                                         # curved box on top (Bren, Madsen, Type 99, FM 24/29)
                pts = []
                for i in range(9):
                    t = i / 8
                    pts.append((mx - 0.022 + 0.09 * t * t * p.get("curve", 1), by + 0.03 + 0.2 * t))
                left = [(x - 0.0, y) for x, y in pts]
                right = [(x + 0.045, y) for x, y in reversed(pts)]
                prism(left + right, -0.012, 0.012, bevel=0.0015)
            elif mz == "pan":                                       # DP-28: the flat pan on top
                cyly((mx, by + 0.045, 0), 0.13, 0.03, seg=40, bevel=0.002)
                cyly((mx, by + 0.062, 0), 0.04, 0.008, seg=24)
            elif mz == "box":                                       # BAR: a box underneath
                prism([(mx - 0.02, by - 0.03), (mx + 0.03, by - 0.03), (mx + 0.03, by - 0.12), (mx - 0.02, by - 0.12)], -0.016, 0.016, bevel=0.0015)
            elif mz == "drum":                                      # MG 34: a belt drum on the left
                cylz((mx, by - 0.04, -0.05), 0.055, 0.07, seg=28, bevel=0.003)
            elif mz == "belt":                                      # MG 42: a belt box hanging left
                box((mx, by - 0.04, -0.06), (0.1, 0.08, 0.06), bevel=0.004)
            elif mz == "side":                                      # Breda 30: fixed box on the right
                box((mx, by, 0.05), (0.07, 0.03, 0.05), bevel=0.003)
    with grp(("b", 0.0, by, 0.1)):
        with fin(st):
            box((p.get("cock_x", 0.1), by + 0.01, p.get("cock_z", 0.032)), (0.025, 0.014, 0.02), bevel=0.002)
    # stock
    with fin("bakelite" if p.get("stock") == "bakelite" else p.get("wood", "walnut")):
        if p.get("stock", "wood") == "wood":
            rings = [section(x, y0, y1, w0, w1, n=14) for x, y0, y1, w0, w1 in [
                (p["butt"], -0.10, 0.03, 0.04, 0.032), (p["butt"] + 0.1, -0.085, 0.03, 0.04, 0.032),
                (rx0 - 0.08, -0.03, 0.03, 0.034, 0.03), (rx0, -0.015, 0.035, 0.032, 0.03)]]
            loft(rings)
            prism([(-0.045, -0.01), (0.0, -0.01), (-0.012, -0.11), (-0.058, -0.11)], -0.016, 0.016, bevel=0.006)
        elif p.get("stock") == "bakelite":
            rings = [section(x, y0, y1, w0, w1, n=14) for x, y0, y1, w0, w1 in [
                (p["butt"], -0.09, 0.03, 0.04, 0.03), (rx0 - 0.05, -0.04, 0.03, 0.032, 0.03), (rx0, -0.02, 0.03, 0.03, 0.03)]]
            loft(rings)
            prism([(-0.045, -0.01), (0.0, -0.01), (-0.012, -0.11), (-0.058, -0.11)], -0.016, 0.016, bevel=0.006)
        if p.get("handguard"):
            loft([section(x, by - 0.025, by + 0.015, 0.05, 0.044, n=14) for x in (rx1, rx1 + p["handguard"])])
    with fin("blued"):
        box((p["butt"] - 0.005, -0.03, 0), (0.01, 0.13, 0.04), bevel=0.003)
    bipod(p.get("bipod_x", muzzle - 0.15), by - 0.012, legs=p.get("legs", 0.3))
    sling_swivel(p["butt"] + 0.15, -0.085)


def flamethrower(name, p):
    """the gun of a portable flamethrower (the tanks ride on the back), after the US M2-2 and German Flammenwerfer 41:
    a fuel valve and pistol grip at the back, the fuel tube with a fore grip, the igniter at the nozzle"""
    by = 0.02
    with fin("park"):
        box((-0.13, by - 0.004, 0), (0.15, 0.05, 0.042), bevel=0.006)            # fuel valve body
        tube(-0.2, -0.05, 0.017, by - 0.004, 0, seg=16)                        # hose coupling
        tube(-0.05, 0.47, 0.0135, by, 0, seg=20)                               # fuel tube
        tube(0.0, 0.47, 0.0065, by + 0.024, 0, seg=10)                          # igniter line on top
        tube(0.40, 0.47, 0.02, by, 0, seg=20, bevel=0.002)                     # heat shield
        tube(0.47, 0.56, 0.03, by + 0.004, 0, seg=24, bevel=0.003)             # igniter cylinder
        for k in range(5):                                                     # its cartridge chambers
            a = 2 * math.pi * k / 5
            tube(0.47, 0.565, 0.006, by + 0.004 + 0.021 * math.cos(a), 0.021 * math.sin(a), seg=8)
        tube(0.56, 0.64, 0.013, by, 0, seg=20, r1=0.011, hollow=0.006)         # nozzle
        trigger_guard(-0.115, -0.045, by - 0.03, 0.03)
        box((0.15, by - 0.016, 0), (0.05, 0.016, 0.03), bevel=0.003)             # fore grip clamp
        box((0.32, by + 0.024, 0), (0.012, 0.016, 0.006), bevel=0.001)          # igniter trigger lever
    with fin("bakelite"):
        prism([(-0.1, by - 0.025), (-0.065, by - 0.025), (-0.08, by - 0.125), (-0.118, by - 0.12)], -0.016, 0.016, bevel=0.006)
        prism([(0.13, by - 0.02), (0.17, by - 0.02), (0.168, by - 0.12), (0.132, by - 0.12)], -0.017, 0.017, bevel=0.007)
    with fin("rubber"):
        tube(-0.42, -0.2, 0.013, by - 0.004, 0, seg=12)                        # the hose to the tanks


# ------------------------------------------------------------------------------------------------ the roster

RIFLE = dict(butt=-0.42, fore=0.52, bands=[0.38, 0.62], wood="walnut")
GUNS = {
    # ---- rifles
    "rifle_central_european": (bolt_action, dict(RIFLE, length=1.11, fore=0.50, bands=[0.33, 0.47], cap=0.07, wood="beech",
                                                 label="Karabiner 98k", pistol=0.03, bent=True, throw=0.09)),
    "rifle_eastern_european": (bolt_action, dict(RIFLE, length=1.23, fore=0.62, bands=[0.38, 0.58], cap=0.05, wood="birch", receiver="hex",
                                                 label="Mosin-Nagant M91/30", bent=False, hood=True, knob=0.009)),
    "rifle_north_african": (bolt_action, dict(RIFLE, length=1.13, fore=0.56, bands=[0.42], cap=0.04, wood="walnut", label="Lee-Enfield No. 4 Mk I",
                                              box_mag=True, peep=True, bent=True, handle_x=-0.02, rear_x=-0.05)),
    "rifle_low_countries": (bolt_action, dict(RIFLE, length=1.275, fore=0.6, bands=[0.42], wood="walnut", label="Mauser M1889", pistol=0.0,
                                              jacket=0.0125, box_mag=True, bent=False)),     # the barrel in a steel jacket, no handguard
    "rifle_anglo_american": (garand, dict(RIFLE, length=1.10, label="M1 Garand")),
    "rifle_mediterranean": (bolt_action, dict(RIFLE, length=1.02, fore=0.45, bands=[0.30, 0.42], wood="walnut", label="Carcano M91/38",
                                             bent=True, handle_x=-0.03, knob=0.008)),
    "rifle_east_asian": (bolt_action, dict(RIFLE, length=1.12, fore=0.53, bands=[0.34, 0.5], wood="beech", label="Arisaka Type 99",
                                           bent=False, knob=0.0075, pistol=0.015, hood=False)),
    "rifle_french": (bolt_action, dict(RIFLE, length=1.02, fore=0.44, bands=[0.32], wood="walnut", label="MAS-36", bent=True,
                                       handle_x=-0.02, peep=True, rear_x=-0.06, hood=False)),
    "rifle_nordic": (bolt_action, dict(RIFLE, length=1.125, fore=0.6, bands=[0.38, 0.56], wood="walnut", label="Gevär m/38", bent=False)),
    "rifle_south_american": (bolt_action, dict(RIFLE, length=1.24, fore=0.62, bands=[0.40, 0.58], wood="walnut", label="Mauser Modelo 1909", bent=False)),
    # ---- marksman rifles: each culture's sniper, the service rifle with a telescope (x: eyepiece, objective end)
    "marksman_central_european": (marksman, dict(RIFLE, length=1.11, fore=0.50, bands=[0.33, 0.47], cap=0.07, wood="walnut", pistol=0.03,
                                                 bent=True, label="Karabiner 98k with ZF 39", scope=dict(x=(-0.13, 0.16), rings=[-0.06, 0.1]))),
    "marksman_eastern_european": (marksman, dict(RIFLE, length=1.23, fore=0.62, bands=[0.38, 0.58], cap=0.05, wood="birch", receiver="hex",
                                                 bent=True, knob=0.009, label="Mosin-Nagant M91/30 with PU",
                                                 scope=dict(x=(-0.07, 0.11), r=0.0115, eye=0.016, obj=0.0135, rail=True, rings=[-0.02, 0.07]))),
    "marksman_north_african": (marksman, dict(RIFLE, length=1.13, fore=0.56, bands=[0.42], cap=0.04, wood="walnut", box_mag=True, peep=True,
                                              bent=True, handle_x=-0.02, rear_x=-0.05, cheek=True, label="Lee-Enfield No. 4 Mk I (T)",
                                              scope=dict(x=(-0.12, 0.17), r=0.013, obj=0.019, rail=True, rings=[-0.05, 0.1], h=0.05))),
    "marksman_low_countries": (marksman, dict(RIFLE, length=1.10, fore=0.50, bands=[0.33, 0.47], wood="walnut", pistol=0.02, bent=True,
                                              label="FN Mauser M1924/30 with telescope", scope=dict(x=(-0.12, 0.16)))),
    "marksman_anglo_american": (marksman, dict(RIFLE, length=1.10, fore=0.56, bands=[0.4], cap=0.06, wood="walnut", pistol=0.025, bent=True,
                                               hood=False, label="Springfield M1903A4", scope=dict(x=(-0.11, 0.16), r=0.011, eye=0.016,
                                               obj=0.014, rings=[-0.05, 0.09], h=0.042))),
    "marksman_mediterranean": (marksman, dict(RIFLE, length=1.02, fore=0.45, bands=[0.30, 0.42], wood="walnut", bent=True, handle_x=-0.03,
                                              knob=0.008, label="Carcano M91/41 with telescope", scope=dict(x=(-0.11, 0.14), r=0.0115, obj=0.017))),
    "marksman_east_asian": (marksman, dict(RIFLE, length=1.12, fore=0.53, bands=[0.34, 0.5], wood="beech", bent=True, knob=0.0075,
                                           pistol=0.015, hood=False, label="Arisaka Type 99 sniper", scope=dict(x=(-0.08, 0.13), r=0.012,
                                           eye=0.017, obj=0.016, rail=True, rings=[-0.03, 0.08]))),
    "marksman_french": (marksman, dict(RIFLE, length=1.30, fore=0.70, bands=[0.44, 0.66], cap=0.05, wood="walnut", bent=False, handle_x=-0.04,
                                       label="Lebel M1886/93 with APX scope", scope=dict(x=(-0.12, 0.15), r=0.0115, obj=0.016, h=0.05))),
    "marksman_nordic": (marksman, dict(RIFLE, length=1.26, fore=0.64, bands=[0.42, 0.6], wood="walnut", bent=True,
                                       label="Gevär m/41 with AGA scope", scope=dict(x=(-0.13, 0.16), r=0.0125, obj=0.019, rail=True))),
    "marksman_south_american": (marksman, dict(RIFLE, length=1.24, fore=0.62, bands=[0.40, 0.58], wood="walnut", bent=True,
                                               label="Mauser Modelo 1909 with telescope", scope=dict(x=(-0.12, 0.16)))),
    # ---- submachine guns
    "smg_central_european": (smg, dict(length=0.63, butt=-0.2, stock="folding", mag="stick", mag_len=0.25, label="MP 40", rec_from=0.02, rec_to=0.22,
                                       cock_z=-0.022, rest_bar=True)),      # 0.63 m with the stock folded under
    "smg_eastern_european": (smg, dict(length=0.84, butt=-0.38, stock="wood", wood="birch", mag="drum", shroud=0.022, holes=6, rec_from=0.26, rec_to=0.12,
                                       label="PPSh-41", mag_x=0.06)),
    "smg_anglo_american": (smg, dict(length=0.81, butt=-0.33, stock="wood", wood="walnut", mag="stick", mag_len=0.22, comp=True, foregrip=True,
                                     pistol_grip_wood=True, label="Thompson M1A1", rec_from=0.24, rec_to=0.2, fore=-0.06)),
    "smg_north_african": (smg, dict(length=0.76, butt=-0.3, stock="skeleton", mag="side", mag_len=0.22, label="Sten Mk II", shroud=0.018, holes=5,
                                    rec_from=0.2, rec_to=0.2)),
    "smg_french": (smg, dict(length=0.63, butt=-0.3, stock="wood", wood="walnut", mag="angled", label="MAS-38", rec_from=0.2, rec_to=0.12,
                             pistol=0.02)),
    "smg_mediterranean": (smg, dict(length=0.95, butt=-0.40, stock="wood", wood="walnut", mag="stick", mag_len=0.2, shroud=0.02, holes=8,
                                    label="Beretta MAB 38", rec_from=0.3, rec_to=0.14)),
    "smg_east_asian": (smg, dict(length=0.89, butt=-0.38, stock="wood", wood="beech", mag="side", mag_len=0.2, shroud=0.02, holes=6,
                                 label="Type 100", rec_from=0.28, rec_to=0.14)),
    "smg_nordic": (smg, dict(length=0.87, butt=-0.38, stock="wood", wood="birch", mag="drum", shroud=0.021, holes=7, label="Kpist m/37-39",
                             rec_from=0.28, rec_to=0.14)),
    "smg_low_countries": (smg, dict(length=0.81, butt=-0.36, stock="wood", wood="walnut", mag="side", mag_len=0.19, shroud=0.02, holes=7,
                                    label="MP 28/II", rec_from=0.26, rec_to=0.12)),
    "smg_south_american": (smg, dict(length=0.851, butt=-0.36, stock="wood", wood="walnut", mag="stick", mag_len=0.2, comp=True, foregrip=True,
                                     pistol_grip_wood=True, label="Halcón M-1943", rec_from=0.26, rec_to=0.2, fore=0.1)),
    # ---- light machine guns
    "lmg_central_european": (lmg, dict(length=1.22, butt=-0.45, stock="bakelite", jacket=0.024, holes=9, rows=6, mag="drum", label="MG 34",
                                       rec=(-0.16, 0.12), mag_x=0.0, flash=True, legs=0.3)),
    "lmg_eastern_european": (lmg, dict(length=1.27, butt=-0.45, stock="wood", wood="birch", jacket=0.025, holes=8, mag="pan", label="DP-28",
                                       rec=(-0.12, 0.12), mag_x=0.02, flash=True, gas=0.6)),
    "lmg_north_african": (lmg, dict(length=1.15, butt=-0.42, stock="wood", wood="walnut", fins=12, mag="top", label="Bren Mk I", carry=True,
                                    rec=(-0.12, 0.18), mag_x=0.0, flash=True, gas=0.55, handguard=0.0)),
    "lmg_anglo_american": (lmg, dict(length=1.21, butt=-0.48, stock="wood", wood="walnut", mag="box", label="Browning M1918A2 BAR",
                                     rec=(-0.12, 0.2), mag_x=0.04, flash=True, gas=0.58, handguard=0.24)),
    "lmg_french": (lmg, dict(length=1.08, butt=-0.42, stock="wood", wood="walnut", mag="top", label="FM 24/29", rec=(-0.12, 0.18), mag_x=0.0,
                             curve=0.2, gas=0.5, handguard=0.2)),
    "lmg_mediterranean": (lmg, dict(length=1.23, butt=-0.42, stock="wood", wood="walnut", fins=16, mag="side", label="Breda 30",
                                    rec=(-0.1, 0.16), mag_x=0.08)),
    "lmg_east_asian": (lmg, dict(length=1.19, butt=-0.44, stock="wood", wood="beech", fins=14, mag="top", label="Type 99", rec=(-0.12, 0.18),
                                 mag_x=0.0, flash=True, carry=True)),
    "lmg_nordic": (lmg, dict(length=1.16, butt=-0.45, stock="wood", wood="walnut", mag="box", label="Kulsprutegevär m/37", rec=(-0.12, 0.2),
                             mag_x=0.04, gas=0.55, handguard=0.22, fins=10)),
    "lmg_low_countries": (lmg, dict(length=1.15, butt=-0.45, stock="wood", wood="walnut", mag="box", label="FN Browning FM 30", rec=(-0.12, 0.2),
                                    mag_x=0.04, gas=0.55, handguard=0.22, fins=10, carry=True)),
    "lmg_south_american": (lmg, dict(length=1.17, butt=-0.43, stock="wood", wood="walnut", fins=14, mag="top", label="Madsen M1935", rec=(-0.12, 0.18),
                                     mag_x=0.0, curve=1.4)),
    "flamethrower": (flamethrower, dict(length=1.06, butt=-0.42, label="Flamethrower")),
}


# guns traced from reference photographs (tools/trace_gun.py, tools/gun_refs.py) take the place of the hand-built
# ones above; the hand-built entry stays for a culture whose photo isn't in yet
LABELS = {
    "rifle_central_european": "Karabiner 98k", "rifle_eastern_european": "Mosin-Nagant M91/30",
    "rifle_north_african": "Lee-Enfield No. 4 Mk I", "rifle_anglo_american": "M1 Garand", "rifle_french": "MAS-36",
    "rifle_east_asian": "Arisaka Type 38", "rifle_nordic": "Gevär m/38",
    "rifle_low_countries": "Mauser M1889",
    "rifle_mediterranean": "Carcano M1891",
    "smg_eastern_european": "PPSh-41", "smg_north_african": "Sten Mk II", "smg_anglo_american": "Thompson M1A1",
    "smg_mediterranean": "Beretta MAB 38A", "lmg_central_european": "MG 34",
    "lmg_anglo_american": "Browning M1918A2 BAR",
    "lmg_south_american": "Madsen M1935", "smg_french": "MAS-38", "lmg_nordic": "Kulsprutegevär m/37",
    "smg_central_european": "MP 40", "lmg_mediterranean": "Breda 30", "smg_nordic": "Kpist m/37-39",
    "lmg_low_countries": "FN Browning FM 30", "lmg_french": "FM 24/29",
    "lmg_east_asian": "Type 99 LMG", "smg_east_asian": "Type 100", "lmg_north_african": "Bren Mk I",
}
for _nm, _lab in LABELS.items():
    if os.path.exists(os.path.join(TRACES, _nm + ".json")):
        GUNS[_nm] = (traced, dict(label=_lab))
# snipers that are the service rifle with a telescope: the traced rifle, a turned-down bolt where the real one had it
SNIPERS = {
    "central_european": dict(label="Karabiner 98k with ZF 39", scope=dict(x=(-0.13, 0.16), rings=[-0.06, 0.1])),
    "eastern_european": dict(label="Mosin-Nagant M91/30 with PU", bolt=dict(x=0.022, bent=True, knob=0.009),
                             scope=dict(x=(-0.005, 0.165), r=0.0115, eye=0.016, obj=0.0135, rail=True, rings=[0.04, 0.12])),
    "north_african": dict(label="Lee-Enfield No. 4 Mk I (T)", cheek=True, wood="walnut",
                          scope=dict(x=(-0.12, 0.17), r=0.013, obj=0.019, rail=True, rings=[-0.05, 0.1], h=0.05)),
    "east_asian": dict(label="Arisaka Type 97 sniper", scope=dict(x=(-0.07, 0.13), r=0.012, eye=0.017, obj=0.016, rail=True,
                                                                  rings=[-0.02, 0.08], z=-0.022, h=0.04)),
    "nordic": dict(label="Gevär m/41 with AGA scope"),                       # traced with its own telescope
}
SNIPERS["anglo_american"] = dict(label="Springfield M1903A4",                 # Weaver 330C on a Redfield mount
                                 scope=dict(x=(-0.1, 0.16), r=0.0105, eye=0.015, obj=0.012, rail=True, rings=[-0.04, 0.1]))
SNIPERS["french"] = dict(label="Lebel M1886/93 with APX scope",           # the APX Mle 1917 sat on the left of the action
                         scope=dict(x=(-0.06, 0.2), r=0.011, eye=0.016, obj=0.0145, rail=True, z=-0.024, h=0.036))
for _c, _p in SNIPERS.items():
    if os.path.exists(os.path.join(TRACES, "marksman_" + _c + ".json")):     # traced with its own telescope
        GUNS["marksman_" + _c] = (traced, dict(_p))
    elif os.path.exists(os.path.join(TRACES, "rifle_" + _c + ".json")) and "scope" in _p:
        GUNS["marksman_" + _c] = (traced, dict(_p, trace="rifle_" + _c))


# ------------------------------------------------------------------------------------------------ export

def evaluated(o):
    dg = bpy.context.evaluated_depsgraph_get()
    oe = o.evaluated_get(dg)
    me = bpy.data.meshes.new_from_object(oe, preserve_all_data_layers=False, depsgraph=dg)
    me.transform(o.matrix_world)
    return me


def quads_of_scene():
    """every built object as game quads: triangulated, ambient occlusion baked per vertex, finish textures tiled"""
    meshes = []
    for o, f, g in OBJS:
        if not o.name in bpy.data.objects:
            continue
        me = evaluated(o)
        bm = bmesh.new(); bm.from_mesh(me)
        ng = [fa for fa in bm.faces if len(fa.verts) > 4]
        if ng:
            bmesh.ops.triangulate(bm, faces=ng)
        meshes.append((bm, f, g))
    # ambient occlusion: rays from every vertex against the whole gun
    allv, allf = [], []
    for bm, f, g in meshes:
        base = len(allv)
        allv += [v.co.copy() for v in bm.verts]
        bm.verts.index_update()
        allf += [[base + v.index for v in fa.verts] for fa in bm.faces]
    tree = BVHTree.FromPolygons(allv, allf, epsilon=1e-6)
    rnd = random.Random(7)
    dirs = []
    while len(dirs) < 48:
        d = Vector((rnd.uniform(-1, 1), rnd.uniform(-1, 1), rnd.uniform(-1, 1)))
        if 0.05 < d.length <= 1: dirs.append(d.normalized())
    quads = []
    S = 4.0                                      # texture tiles a metre (a 256 px tile: about 1000 texels a metre)
    for bm, f, g in meshes:
        bm.normal_update()
        ao = {}
        for v in bm.verts:
            n = v.normal
            hit = tot = 0
            for d in dirs:
                if d.dot(n) <= 0: continue
                tot += d.dot(n)
                r = tree.ray_cast(v.co + n * 0.0006, d, 0.06)
                if r[0] is not None: hit += d.dot(n)
            ao[v.index] = 1.0 - 0.6 * (hit / tot if tot else 0)
        bm.verts.index_update()
        for fa in bm.faces:
            vs = list(fa.verts)
            n = fa.normal
            # the side projection unless the face clearly looks up/down or along the gun: on rounded stocks a
            # plain "largest axis" choice flips between neighbouring faces and breaks the grain into bands
            ax = 0 if abs(n[0]) > 0.8 else 1 if abs(n[1]) > 0.86 else 2
            uv = []
            for v in vs:
                x, y, z = v.co
                if ax == 0: u_, v_ = z, y           # end faces
                elif ax == 1: u_, v_ = x, z         # top and bottom: grain along x
                else: u_, v_ = x, y                 # sides: grain along x
                uv += [round(u_ * S, 4), round(-v_ * S, 4)]
            pts = [round(c, 5) for v in vs for c in v.co]
            sh = [round(ao[v.index], 3) for v in vs]
            if len(vs) == 3:
                pts = pts[:3] + pts; uv = uv[:2] + uv; sh = sh[:1] + sh
            q = {"m": "wpn_" + f, "v": pts, "uv": uv, "c": sh}
            if g: q["g"] = list(g)
            quads.append(q)
    return quads


def export(name, spec):
    fn, p = spec
    reset()
    fn(name, p)
    quads = quads_of_scene()
    xs = [q["v"][i] for q in quads for i in range(0, 12, 3)]
    by = p.get("bore_y", 0.022 if fn in (bolt_action, marksman, traced) else 0.024 if fn is garand else 0.02 if fn is smg else 0.03)
    sight = [round(p.get("rear_x", -0.05), 3), round(by + 0.03, 4)]
    if p.get("scope"):
        sight = [round(p["scope"]["x"][0], 3), round(by + p["scope"].get("h", 0.046), 4)]
    meta = {"name": "wpn_" + name, "label": p["label"], "length": round(max(xs) - min(xs), 3), "quads": quads,
            "weapon": {"sight": sight, "muzzle": [round(p["length"] + p["butt"], 3), round(by, 4)],
                       "butt": p["butt"], **({"scope": sight[1]} if p.get("scope") else {})}}
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, "wpn_" + name + ".json"), "w") as fh:
        json.dump(meta, fh, separators=(",", ":"))
    print("wrote", name, len(quads), "faces")


for nm, sp in (GUNS.items() if __name__ == "__main__" else ()):
    if ONLY and nm not in ONLY:
        continue
    try:
        export(nm, sp)
    except Exception as e:
        import traceback; traceback.print_exc()
        print("FAILED", nm, e)

"""Hand-built vehicle meshes for the slots no CC model covers, made in Blender to the same standard as the imported
scale models (real proportions, bevelled plates, separate wheels/lamps/tools) and then fed through the same
import pipeline (tools/ww2_import.py) for paint, AO and tracks:

    blender -b --factory-startup -P tools/blender_model.py -- <out dir> [names...]

Writes <out>/<name>/hull.stl (+ turret.stl) in the mod's axes: x forward, y up, z sideways, metres, centred.
"""
import bpy, bmesh, math, os, sys
from mathutils import Matrix, Vector

PARTS = {"hull": [], "turret": []}
CUR = ["hull"]
FIN = ["paint"]          # the finish the next objects get: paint, gunmetal, wood, rubber, leather, brass ... (ww2_import.FINISH)


class fin:
    """with fin("wood"): everything built inside gets that finish instead of the paint scheme"""
    def __init__(self, name):
        self.name = name

    def __enter__(self):
        self.prev = FIN[0]; FIN[0] = self.name

    def __exit__(self, *a):
        FIN[0] = self.prev


def part(name):
    CUR[0] = name


def _obj(bm, bevel=0.0, seg=2, angle=35):
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-5)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    me = bpy.data.meshes.new("m"); bm.to_mesh(me); bm.free()
    o = bpy.data.objects.new("o", me); bpy.context.scene.collection.objects.link(o)
    if bevel:
        m = o.modifiers.new("b", "BEVEL"); m.width = bevel; m.segments = seg
        m.limit_method = "ANGLE"; m.angle_limit = math.radians(angle); m.use_clamp_overlap = True
    o["fin"] = FIN[0]
    PARTS[CUR[0]].append(o)
    return o


def loft(rings, bevel=0.02, cap=True, closed=False, seg=2):
    bm = bmesh.new()
    R = [[bm.verts.new(p) for p in r] for r in rings]
    n = len(R[0])
    pairs = list(zip(R, R[1:])) + ([(R[-1], R[0])] if closed else [])
    for a, b in pairs:
        for i in range(n):
            j = (i + 1) % n
            try:
                bm.faces.new((a[i], a[j], b[j], b[i]))
            except ValueError:
                pass
    if cap and not closed:
        for r in (R[0], R[-1]):
            try:
                bm.faces.new(r)
            except ValueError:
                pass
    return _obj(bm, bevel, seg)


def sec(x, half, zc=0.0):
    """a symmetric cross-section at x from (y, half-width) points listed bottom to top"""
    return [(x, y, zc + w) for y, w in half] + [(x, y, zc - w) for y, w in reversed(half)]


def hull(stations, bevel=0.025, zc=0.0, seg=2):
    return loft([sec(x, h, zc) for x, h in stations], bevel, seg=seg)


def _M(c, ry=0.0, rz=0.0, rx=0.0):
    return (Matrix.Translation(c) @ Matrix.Rotation(ry, 4, "Y") @ Matrix.Rotation(rz, 4, "Z")
            @ Matrix.Rotation(rx, 4, "X"))


def box(c, s, bevel=0.012, ry=0.0, rz=0.0, rx=0.0):
    bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1.0)
    bmesh.ops.transform(bm, matrix=_M(c, ry, rz, rx) @ Matrix.Diagonal((s[0], s[1], s[2], 1)), verts=bm.verts)
    return _obj(bm, bevel)


def _axis(axis):
    d = {"x": (1, 0, 0), "y": (0, 1, 0), "z": (0, 0, 1)}[axis] if isinstance(axis, str) else tuple(axis)
    return Vector((0, 0, 1)).rotation_difference(Vector(d).normalized()).to_matrix().to_4x4()


def cyl(c, r, h, axis="z", seg=16, r2=None, bevel=0.0):
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=True, cap_tris=False, segments=seg, radius1=r, radius2=r if r2 is None else r2, depth=h)
    bmesh.ops.transform(bm, matrix=Matrix.Translation(c) @ _axis(axis), verts=bm.verts)
    return _obj(bm, bevel)


def revolve(profile, c, axis="z", seg=24, bevel=0.0):
    """a closed (radius, offset-along-axis) profile spun round an axis"""
    M = Matrix.Translation(c) @ _axis(axis)
    bm = bmesh.new(); n = len(profile)
    rings = [[bm.verts.new(M @ Vector((r * math.cos(t), r * math.sin(t), a))) for r, a in profile]
             for t in (2 * math.pi * k / seg for k in range(seg))]
    for k in range(seg):
        A, B = rings[k], rings[(k + 1) % seg]
        for i in range(n):
            j = (i + 1) % n
            try:
                bm.faces.new((A[i], A[j], B[j], B[i]))
            except ValueError:
                pass
    return _obj(bm, bevel)


def sweep(path, section, bdir=(0, 0, 1), bevel=0.0, closed=False):
    """a (normal, binormal) section carried along a path; binormal fixed (z for fenders and track belts)"""
    B = Vector(bdir); rings = []
    n = len(path)
    for i, p in enumerate(path):
        p = Vector(p)
        a = Vector(path[i - 1] if (closed or i > 0) else path[0])
        b = Vector(path[(i + 1) % n] if (closed or i < n - 1) else path[-1])
        t = (b - a).normalized(); nn = t.cross(B).normalized()
        rings.append([p + nn * s + B * q for s, q in section])
    return loft(rings, bevel, cap=not closed, closed=closed)


def arc(cx, cy, r, a0, a1, n, z=0.0):
    return [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * k / (n - 1))),
             cy + r * math.sin(math.radians(a0 + (a1 - a0) * k / (n - 1))), z) for k in range(n)]


def placed(M, fn, *a, **k):
    n0 = len(PARTS[CUR[0]]); fn(*a, **k)
    for o in PARTS[CUR[0]][n0:]:
        o.data.transform(M)


# ---------------------------------------------------------------- parts every vehicle uses

def wheel(c, r, w, axis="z", lugs=20, hub=0.3, out=1):
    """tyre with tread lugs, a pressed-steel disc and a hub; built round z then turned onto its axis"""
    def build():
        ri = r * 0.6; e = min(0.05, w * 0.25)
        with fin("rubber"):
            revolve([(ri, -w / 2), (r - e, -w / 2), (r, -w / 2 + e), (r, w / 2 - e), (r - e, w / 2), (ri, w / 2)], (0, 0, 0), seg=28)
        revolve([(0.04, out * w * 0.18), (ri * 0.8, out * w * 0.32), (ri + 0.01, out * w * 0.3), (ri + 0.01, -out * w * 0.35),
                 (0.04, -out * w * 0.35)], (0, 0, 0), seg=24)
        cyl((0, 0, out * w * 0.36), r * hub * 0.55, w * 0.18, "z", seg=12, r2=r * hub * 0.4)
        for k in range(6):
            t = 2 * math.pi * k / 6
            cyl((r * hub * 0.75 * math.cos(t), r * hub * 0.75 * math.sin(t), out * w * 0.33), 0.012, 0.03, "z", seg=6)
        for k in range(lugs):
            t = 2 * math.pi * k / lugs
            for sgn in (1, -1):
                with fin("rubber"):
                    box(((r - 0.01) * math.cos(t), (r - 0.01) * math.sin(t), sgn * w * 0.24), (0.035, 0.06, w * 0.42), 0.006,
                    rz=t + sgn * 0.25)
    R = _axis(axis)
    placed(Matrix.Translation(c) @ R, build)


def lamp(c, r, d=(1, 0, 0), stalk=0.0):
    revolve([(0.01, 0.0), (r, 0.0), (r * 1.05, -0.02), (r, -0.07), (r * 0.6, -0.15), (0.01, -0.16)], c, d, seg=16)
    if stalk:
        cyl((c[0] - 0.08, c[1] - stalk / 2, c[2]), 0.018, stalk, "y", seg=8)


def mg(*a, **k):
    """a vehicle machine gun on its pintle, in gun metal"""
    with fin("gunmetal"):
        _mg(*a, **k)


def _mg(c, d=(1, 0, 0), L=0.9, post=0.0):
    d = Vector(d).normalized(); c = Vector(c)
    box(c - d * 0.15, (0.32, 0.09, 0.07), 0.01, ry=math.atan2(-d.z, d.x))
    cyl(c + d * (L * 0.3), 0.032, L * 0.45, d, seg=10)
    cyl(c + d * (L * 0.45), 0.012, L * 0.9, d, seg=8)
    box(c - d * 0.08 + Vector((0, -0.08, 0)), (0.05, 0.12, 0.04), 0.008)
    if post:
        cyl(c + Vector((0, -post / 2 - 0.04, 0)), 0.025, post, "y", seg=8)


def seat(c, w, back=0.45, h=0.12, d=0.45):
    box((c[0], c[1], c[2]), (d, h, w), 0.03)
    box((c[0] - d / 2 + 0.04, c[1] + back / 2, c[2]), (0.1, back, w), 0.03, rz=-0.18)


def steering(c, d):
    revolve([(0.16, -0.012), (0.185, -0.012), (0.185, 0.012), (0.16, 0.012)], c, d, seg=20)
    d = Vector(d).normalized()
    cyl(Vector(c) - d * 0.25, 0.02, 0.5, d, seg=8)
    box(c, (0.02, 0.32, 0.02), 0.0, rz=0.0)


def jerrycan(c, ry=0.0):
    box(c, (0.16, 0.46, 0.34), 0.02, ry=ry)
    box((c[0], c[1] + 0.25, c[2]), (0.05, 0.04, 0.22), 0.01, ry=ry)


def frame(x, y0, h, hw, tilt, bar=0.035):
    """windscreen frame leaning back by tilt"""
    s, c = math.sin(tilt), math.cos(tilt)
    box((x, y0, 0), (bar, bar, hw * 2), 0.008, rz=tilt)
    box((x - h * s, y0 + h * c, 0), (bar, bar, hw * 2), 0.008, rz=tilt)
    for z in (hw, -hw):
        box((x - h * s / 2, y0 + h * c / 2, z), (bar, h, bar), 0.008, rz=tilt)


def tub(x0, x1, yb, yt, hw, t=0.035, floor=None, bevel=0.012):
    f = yb + 0.05 if floor is None else floor
    ring = lambda x: [(x, yt, hw), (x, yb, hw), (x, yb, -hw), (x, yt, -hw), (x, yt, -hw + t), (x, f, -hw + t),
                      (x, f, hw - t), (x, yt, hw - t)]
    loft([ring(x0), ring(x1)], bevel)
    box((x0 + t / 2, (yb + yt) / 2, 0), (t, yt - yb, hw * 2), bevel)
    box((x1 - t / 2, (yb + yt) / 2, 0), (t, yt - yb, hw * 2), bevel)


def fender(cx, cy, R, z, w, a0=8, a1=172, tail=(), head=(), t=0.03):
    path = list(head) + arc(cx, cy, R, a0, a1, 16) + list(tail)
    sweep([(p[0], p[1], z) for p in path], [(0, -w / 2), (t, -w / 2), (t, w / 2), (0, w / 2)], bevel=0.01)


def hull2(pts):
    pts = sorted(set(pts))
    cross = lambda o, a, b: (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
    lo, hi = [], []
    for p in pts:
        while len(lo) >= 2 and cross(lo[-2], lo[-1], p) <= 0:
            lo.pop()
        lo.append(p)
    for p in reversed(pts):
        while len(hi) >= 2 and cross(hi[-2], hi[-1], p) <= 0:
            hi.pop()
        hi.append(p)
    return lo[:-1] + hi[:-1]


def track_unit(z, tw, wheels, sprocket, idler, rollers):
    """running gear and a belt round it (the importer swaps the belt for its scrolling loop)"""
    circ = []
    for x, y, r in wheels:
        for dz in (-tw * 0.27, tw * 0.27):
            revolve([(r * 0.3, -0.045), (r, -0.045), (r, 0.045), (r * 0.3, 0.045)], (x, y, z + dz), seg=18)
        cyl((x, y, z + tw * 0.5), r * 0.3, 0.06, "z", seg=10)
        circ.append((x, y, r + 0.04))
    x, y, r = sprocket
    revolve([(r * 0.35, -tw * 0.35), (r * 0.85, -tw * 0.35), (r * 0.85, tw * 0.35), (r * 0.35, tw * 0.35)], (x, y, z), seg=20)
    for k in range(12):
        t = 2 * math.pi * k / 12
        box((x + r * 0.9 * math.cos(t), y + r * 0.9 * math.sin(t), z), (0.07, 0.05, tw * 0.5), 0.005, rz=t)
    cyl((x, y, z + tw * 0.45), r * 0.3, 0.08, "z", seg=12)
    circ.append((x, y, r + 0.03))
    x, y, r = idler
    revolve([(r * 0.3, -tw * 0.3), (r, -tw * 0.3), (r, tw * 0.3), (r * 0.3, tw * 0.3)], (x, y, z), seg=18)
    circ.append((x, y, r + 0.04))
    for x, y, r in rollers:
        cyl((x, y, z), r, tw * 0.55, "z", seg=10)
        circ.append((x, y, r + 0.03))
    pts = [(cx + cr * math.cos(2 * math.pi * k / 24), cy + cr * math.sin(2 * math.pi * k / 24)) for cx, cy, cr in circ for k in range(24)]
    loop = hull2([(round(a, 4), round(b, 4)) for a, b in pts])
    sweep([(a, b, z) for a, b in loop], [(-0.03, -tw / 2), (0.03, -tw / 2), (0.03, tw / 2), (-0.03, tw / 2)], closed=True)


# ---------------------------------------------------------------- the vehicles

def apc_nordic():
    """Landsverk Pansarbil m/39 Lynx: 4x4, driven from either end, 20 mm Bofors in a faceted turret"""
    full = [(0.42, 0.74), (0.98, 0.80), (1.03, 1.08), (1.28, 1.10), (1.62, 0.86)]
    mid = [(0.47, 0.72), (0.95, 0.78), (1.0, 1.06), (1.22, 1.08), (1.5, 0.84)]
    nose = [(0.62, 0.56), (0.86, 0.66), (0.9, 0.98), (0.98, 1.0), (1.1, 0.74)]
    hull([(-2.55, nose), (-2.2, mid), (-1.85, full), (1.85, full), (2.2, mid), (2.55, nose)], 0.03)
    for x in (1.55, -1.55):
        for sg in (1, -1):
            wheel((x, 0.48, sg * 0.97), 0.48, 0.28, out=sg)
    for e in (1, -1):                                       # both ends are fronts
        a = math.radians(41) if e > 0 else math.radians(139)
        for z in (-0.38, 0.38):
            box((e * 2.385, 1.31, z), (0.05, 0.13, 0.26), 0.01, rz=a)
            box((e * 2.41, 1.31, z), (0.02, 0.025, 0.2), 0.0, rz=a)
        lamp((e * 2.5, 1.06, 0.8), 0.085, (e, 0, 0))
        lamp((e * 2.5, 1.06, -0.8), 0.085, (e, 0, 0))
        box((e * 2.48, 0.78, 0.0), (0.06, 0.12, 1.1), 0.01)            # towing bar
        for z in (0.55, -0.55):
            box((e * 2.6, 0.72, z), (0.12, 0.06, 0.06), 0.01)
        box((e * 1.3, 1.635, 0.0), (0.42, 0.04, 0.55), 0.012)          # roof hatch
        cyl((e * 1.3 - 0.12, 1.665, 0.18), 0.02, 0.03, "y", seg=6)
    cyl((2.45, 0.98, 0.3), 0.1, 0.12, "x", seg=14)                     # hull MG ball
    cyl((2.65, 0.98, 0.3), 0.018, 0.4, "x", seg=8)
    for sg in (1, -1):
        box((0.1, 0.7, sg * 0.81), (0.75, 0.42, 0.03), 0.01)           # side doors
        for y in (0.58, 0.82):
            cyl((-0.22, y, sg * 0.83), 0.022, 0.08, "y", seg=8)
        box((0.35, 0.72, sg * 0.835), (0.12, 0.025, 0.03), 0.005)
        box((-0.6, 1.17, sg * 1.12), (1.1, 0.05, 0.03), 0.005)        # pioneer tools on the sponson walls
        box((-0.05, 1.17, sg * 1.125), (0.32, 0.13, 0.03), 0.008)
        box((0.6, 1.12, sg * 1.12), (0.9, 0.035, 0.03), 0.005)
        for x in (-2.0, 2.0):
            box((x, 1.12, sg * 1.13), (0.35, 0.05, 0.05), 0.01)        # mudguard stays
    for i in range(6):                                                 # engine louvres on the rear deck
        box((-1.95 + i * 0.1, 1.635, 0.0), (0.05, 0.03, 0.9), 0.005)
    for z in (0.5, -0.5):
        jerrycan((-2.0, 1.44, z * 1.05), ry=math.pi / 2)
    cyl((-1.5, 1.63, 0.65), 0.05, 0.06, "y", seg=10)                   # aerial base and whip
    cyl((-1.5, 2.45, 0.65), 0.008, 1.6, "y", seg=6)
    cyl((0.15, 1.645, 0.0), 0.62, 0.05, "y", seg=28)                   # turret ring
    part("turret")
    cyl((0.15, 1.685, 0.0), 0.58, 0.04, "y", seg=28)
    T = 0.15
    hull([(T - 0.64, [(1.70, 0.48), (1.88, 0.47), (2.03, 0.36)]),
          (T - 0.48, [(1.70, 0.62), (1.9, 0.6), (2.08, 0.46)]),
          (T + 0.42, [(1.70, 0.62), (1.9, 0.6), (2.08, 0.46)]),
          (T + 0.68, [(1.70, 0.44), (1.92, 0.43), (2.0, 0.32)])], 0.03)
    box((T + 0.76, 1.86, 0.0), (0.14, 0.3, 0.38), 0.03)               # mantlet
    cyl((T + 1.0, 1.86, 0.0), 0.055, 0.4, "x", seg=12)                # recoil sleeve
    cyl((T + 1.6, 1.86, 0.0), 0.024, 1.3, "x", seg=10)                # 20 mm barrel
    cyl((T + 2.2, 1.86, 0.0), 0.036, 0.14, "x", seg=10)               # flash hider
    cyl((T + 0.98, 1.8, 0.13), 0.016, 0.34, "x", seg=8)                # coaxial MG
    box((T - 0.15, 2.09, 0.0), (0.5, 0.04, 0.5), 0.015)               # hatch
    cyl((T - 0.32, 2.12, -0.12), 0.02, 0.03, "y", seg=6)
    for z in (0.3, -0.3):
        box((T + 0.25, 2.1, z), (0.1, 0.06, 0.08), 0.008)             # periscopes
        box((T - 0.05, 1.93, z * 2.0), (0.22, 0.03, 0.03), 0.004)      # side vision slits
    box((T - 0.66, 1.92, 0.0), (0.05, 0.06, 0.3), 0.008)              # pistol port


def apc_east_asian():
    """Type 1 Ho-Ha half-track: armoured bonnet and cab, open troop compartment, leaf-sprung track units"""
    hull([(-3.0, [(0.55, 0.62), (0.92, 0.64)]), (2.8, [(0.55, 0.62), (0.92, 0.64)])], 0.02)
    for sg in (1, -1):
        track_unit(sg * 0.85, 0.3, [(x, 0.19, 0.17) for x in (-2.25, -1.75, -1.25, -0.75, -0.25)],
                   (0.35, 0.45, 0.27), (-2.75, 0.4, 0.21), [(-1.9, 0.68, 0.06), (-0.9, 0.68, 0.06)])
        for a, b in ((-2.25, -1.75), (-1.25, -0.75)):
            box(((a + b) / 2, 0.3, sg * 0.66), (0.62, 0.07, 0.05), 0.01)   # bogie leaf springs
            box(((a + b) / 2, 0.37, sg * 0.66), (0.4, 0.05, 0.05), 0.01)
        wheel((2.25, 0.45, sg * 0.82), 0.45, 0.22, out=sg)
        fender(2.25, 0.45, 0.54, sg * 0.84, 0.34, 6, 170, tail=[(1.55, 0.72), (1.2, 0.9), (0.8, 0.94)])
        box((-1.125, 0.93, sg * 0.86), (3.75, 0.035, 0.42), 0.008)       # track guards
        box((-1.2, 1.34, sg * 0.99), (3.62, 0.84, 0.035), 0.01, rx=-sg * 0.11)   # side walls lean in
        for x in (-2.4, -1.4, -0.4):
            box((x, 1.83, sg * 0.95), (0.12, 0.05, 0.08), 0.01)         # MG pintle sockets
        for x in (-2.6, -2.2):
            jerrycan((x, 1.17, sg * 0.88), ry=0.0)
        box((-1.0, 1.06, sg * 0.97), (1.4, 0.05, 0.04), 0.005)         # tools
        cyl((1.9, 0.75, sg * 0.67), 0.05, 0.8, "x", seg=10)              # exhaust
        lamp((2.62, 1.05, sg * 0.72), 0.085, (1, 0, 0), stalk=0.12)
        for i in range(5):                                                # bonnet side louvres
            box((1.8 + i * 0.16, 1.12, sg * 0.7), (0.07, 0.18, 0.02), 0.004)
        box((-1.3, 1.08, sg * 0.84), (2.6, 0.06, 0.25), 0.01)            # benches
        box((-1.3, 0.97, sg * 0.84), (2.6, 0.12, 0.06), 0.01)
    box((-1.0, 0.94, 0.0), (4.1, 0.04, 2.0), 0.01)                      # floor
    box((-3.01, 1.37, 0.0), (0.035, 0.9, 1.92), 0.01)                   # rear wall and door
    box((-3.04, 1.3, 0.0), (0.02, 0.75, 0.75), 0.006)
    for y in (1.05, 1.55):
        cyl((-3.05, y, 0.38), 0.025, 0.1, "y", seg=8)
    box((-3.06, 1.3, -0.25), (0.03, 0.03, 0.12), 0.004)
    hull([(0.58, [(0.92, 1.03), (1.76, 0.94), (1.8, 0.8)]), (0.95, [(0.92, 1.03), (1.76, 0.94), (1.8, 0.8)]),
          (1.36, [(0.92, 0.9), (1.08, 0.86), (1.1, 0.7)])], 0.025)     # armoured cab, sloped front
    for z in (-0.42, 0.36):
        box((1.17, 1.43, z), (0.05, 0.1, 0.28), 0.01, rz=0.95)          # driver and gunner visors
    box((0.75, 1.81, 0.45), (0.3, 0.03, 0.35), 0.008)                   # cab hatch
    hull([(1.3, [(0.75, 0.68), (1.15, 0.7), (1.5, 0.56)]), (2.6, [(0.75, 0.62), (1.05, 0.64), (1.32, 0.5)]),
          (2.95, [(0.7, 0.58), (0.95, 0.6), (1.18, 0.48)])], 0.03)
    for i in range(7):                                                    # armoured radiator louvres
        box((2.97, 0.8 + i * 0.05, 0.0), (0.03, 0.025, 0.9), 0.004, rz=0.5)
    box((3.0, 0.6, 0.0), (0.07, 0.1, 1.5), 0.012)                       # bumper
    mg((1.12, 1.52, 0.36), (1, -0.2, 0), 0.75)
    mg((-2.4, 1.98, 0.6), (1, 0.1, 0.25), 0.85, post=0.12)
    mg((-0.4, 1.98, -0.6), (1, 0.1, -0.25), 0.85, post=0.12)
    cyl((-2.8, 2.5, -0.85), 0.008, 1.3, "y", seg=6)                      # aerial


def _light_car(p):
    """small open military tourer: shared by the Fiat 508 Coloniale and the Kurogane"""
    r, wf, wr, tz, tw = p["r"], p["wf"], p["wr"], p["tz"], p["tw"]
    x0, xc, xh, hw = p["tail"], p["cowl"], p["nose"], p["hw"]
    for sg in (1, -1):
        box(((x0 + xh) / 2, r + 0.05, sg * 0.36), (xh - x0 - 0.2, 0.1, 0.06), 0.01)     # chassis rails
        for x in (wf, wr):
            wheel((x, r, sg * tz), r, tw, out=sg)
        if p["fender"] == "arc":
            fender(wf, r, r + 0.08, sg * tz, tw + 0.1, 5, 172, tail=[(wf - r - 0.2, r + 0.12), (xc + 0.1, 0.44)])
            fender(wr, r, r + 0.08, sg * tz, tw + 0.1, 8, 175)
        else:                                                             # flat-panelled fenders
            for x, fwd in ((wf, True), (wr, False)):
                path = [(x + r + 0.12, r + 0.02), (x + r * 0.6, r + 0.4), (x - r * 0.6, r + 0.42), (x - r - 0.1, r + 0.1)]
                if fwd:
                    path += [(x - r - 0.2, r + 0.06), (xc + 0.1, 0.44)]
                sweep([(a, b, sg * tz) for a, b in path], [(0, -(tw + 0.1) / 2), (0.03, -(tw + 0.1) / 2), (0.03, (tw + 0.1) / 2),
                                                          (0, (tw + 0.1) / 2)], bevel=0.01)
        box(((xc + wr + r) / 2 + 0.05, 0.43, sg * (hw + 0.1)), (xc - wr - r - 0.05, 0.03, 0.2), 0.008)   # running boards
        lamp((xh - 0.12, p["lamp_y"], sg * p["lamp_z"]), 0.085, (1, 0, 0), stalk=0.1)
        box((xh + 0.05, r + 0.03, sg * 0.4), (0.04, 0.12, 0.05), 0.008)                 # bumper irons
        jerrycan((xc - 0.6, 0.68, sg * (hw + 0.1)), ry=math.pi / 2) if sg > 0 else box((xc - 0.5, 0.48, -(hw + 0.1)), (0.9, 0.05, 0.05), 0.005)
    tub(x0, xc, 0.42, p["belt"], hw, floor=0.56)
    hull([(xc - 0.02, [(0.5, hw), (p["belt"], hw), (p["belt"] + 0.06, hw - 0.12)]),
          (xc + 0.1, [(0.5, p["hood_w"] + 0.02), (p["hood_y"] - 0.08, p["hood_w"] + 0.04), (p["hood_y"], p["hood_w"] - 0.1),
                      (p["hood_y"] + 0.02, 0.12)]),
          (xh, [(0.5, p["hood_w"]), (p["hood_y"] - 0.1, p["hood_w"]), (p["hood_y"] - 0.03, p["hood_w"] - 0.1),
                (p["hood_y"] - 0.01, 0.11)])], 0.03, seg=3)
    gy = (0.5 + p["hood_y"]) / 2
    box((xh + 0.02, gy, 0.0), (0.05, p["hood_y"] - 0.45, p["hood_w"] * 2 + 0.06), 0.02)   # grille shell
    if p["grille"] == "slats":
        for i in range(9):
            box((xh + 0.05, gy, -0.26 + i * 0.065), (0.025, p["hood_y"] - 0.55, 0.018), 0.003)
    else:
        for i in range(6):
            box((xh + 0.05, 0.55 + i * (p["hood_y"] - 0.6) / 5, 0.0), (0.025, 0.02, p["hood_w"] * 2 - 0.06), 0.003)
    for i in range(5):
        for sg in (1, -1):
            box((xc + 0.35 + i * 0.12, p["hood_y"] - 0.2, sg * (p["hood_w"] + 0.005)), (0.06, 0.15, 0.015), 0.003)
    box((xh + 0.14, r + 0.05, 0.0), (0.07, 0.09, hw * 2 + 0.25), 0.015)                  # bumper
    frame(xc + 0.04, p["belt"] + 0.04, p["screen_h"], hw - 0.04, math.radians(10))
    seat((xc - 0.45, 0.68, 0.27), 0.42); seat((xc - 0.45, 0.68, -0.27), 0.42)
    seat((x0 + 0.45, 0.7, 0.0), hw * 2 - 0.12)
    steering((xc - 0.12, p["belt"] + 0.12, 0.27), (-0.8, 0.6, 0))
    wheel((x0 - p["tw"] / 2 - 0.04, r + 0.42, 0.0), r, tw, axis="x", out=-1)            # spare on the tail
    if p["top"] == "folded":
        cyl((x0 + 0.15, p["belt"] + 0.1, 0.0), 0.09, hw * 2, "z", seg=14, bevel=0.02)
    else:
        top = p["belt"] + 0.62
        hull([(x0 + 0.05, [(p["belt"] + 0.02, hw + 0.02), (top - 0.1, hw + 0.02), (top, hw - 0.12)]),
              (xc + 0.02, [(p["belt"] + 0.3, hw), (top - 0.1, hw), (top, hw - 0.12)])], 0.05, seg=3)
        for x in (x0 + 0.6, xc - 0.5):                                                   # bows under the canvas
            box((x, top + 0.005, 0.0), (0.05, 0.02, hw * 2 - 0.1), 0.006)


def jeep_mediterranean():
    _light_car(dict(r=0.33, wf=1.18, wr=-1.17, tz=0.6, tw=0.16, tail=-1.76, cowl=0.42, nose=1.58, hw=0.6, belt=0.98,
                    hood_y=1.02, hood_w=0.36, grille="slats", fender="arc", top="folded", screen_h=0.4, lamp_y=0.95, lamp_z=0.47))


def jeep_east_asian():
    _light_car(dict(r=0.35, wf=1.0, wr=-1.0, tz=0.64, tw=0.17, tail=-1.78, cowl=0.35, nose=1.6, hw=0.66, belt=1.0,
                    hood_y=1.06, hood_w=0.37, grille="bars", fender="flat", top="canvas", screen_h=0.42, lamp_y=0.98, lamp_z=0.52))


def jeep_nordic():
    """Volvo TPV: 4x4 radio car, enclosed steel body behind a narrow truck bonnet"""
    r, wf, wr, tz, tw = 0.45, 1.42, -1.38, 0.8, 0.24
    for sg in (1, -1):
        box((0.0, 0.62, sg * 0.42), (4.3, 0.14, 0.08), 0.01)
        for x in (wf, wr):
            wheel((x, r, sg * tz), r, tw, lugs=22, out=sg)
        fender(wf, r, r + 0.1, sg * 0.8, 0.36, 4, 172, tail=[(wf - r - 0.3, 0.72), (0.88, 0.62)])
        sweep([(a, b, sg * 0.85) for a, b in [(wr + r + 0.12, 0.62), (wr + r + 0.05, 1.0), (wr - r - 0.1, 1.0), (wr - r - 0.14, 0.62)]],
              [(0, -0.2), (0.03, -0.2), (0.03, 0.2), (0, 0.2)], bevel=0.01)
        box(((0.88 + wr + r + 0.12) / 2, 0.6, sg * 0.88), (0.88 - wr - r - 0.12, 0.03, 0.26), 0.008)   # running board
        lamp((1.95, 1.14, sg * 0.62), 0.1, (1, 0, 0), stalk=0.12)
        for x in (0.42, -0.62):                                                     # doors: hinges and handles
            box((x, 1.12, sg * 0.955), (0.12, 0.025, 0.025), 0.004)
            for y in (0.95, 1.4):
                cyl((x + 0.45, y, sg * 0.95), 0.02, 0.09, "y", seg=8)
        box((-0.1, 1.48, sg * 0.952), (2.0, 0.025, 0.02), 0.004)                    # waist rail
        for x in (-1.9, -1.1, -0.3, 0.45):
            box((x, 1.48, sg * 0.952), (0.03, 0.03, 0.02), 0.004)
        box((-0.8, 2.27, sg * 0.75), (2.8, 0.04, 0.04), 0.006)                      # roof rack rails
    hull([(0.86, [(0.72, 0.46), (1.38, 0.48), (1.48, 0.38), (1.5, 0.25)]),
          (2.1, [(0.72, 0.44), (1.34, 0.46), (1.44, 0.36), (1.46, 0.24)])], 0.03, seg=3)
    hull([(-2.35, [(0.68, 0.88), (1.4, 0.92), (2.12, 0.86), (2.2, 0.68)]),
          (0.55, [(0.68, 0.9), (1.4, 0.95), (2.16, 0.88), (2.24, 0.7)]),
          (0.95, [(0.68, 0.9), (1.4, 0.95), (1.48, 0.9), (1.52, 0.72)])], 0.04, seg=3)
    for i in range(10):
        box((2.13, 1.08, -0.3 + i * 0.066), (0.025, 0.55, 0.02), 0.003)              # grille
    box((2.11, 1.08, 0.0), (0.04, 0.66, 0.72), 0.015)
    for i in range(6):
        for sg in (1, -1):
            box((1.2 + i * 0.12, 1.25, sg * 0.475), (0.06, 0.18, 0.015), 0.003)
    box((2.3, 0.6, 0.0), (0.08, 0.12, 1.9), 0.015)                                  # bumper and tow hooks
    for z in (0.5, -0.5):
        box((2.36, 0.6, z), (0.1, 0.08, 0.05), 0.01)
    box((-2.4, 0.66, 0.0), (0.06, 0.1, 1.8), 0.015)
    wheel((-2.36 - tw / 2, 1.25, 0.0), r, tw, axis="x", lugs=22, out=-1)            # spare on the rear door
    box((0.75, 2.02, 0.0), (0.06, 0.05, 1.7), 0.01, rz=0.35)                         # windscreen frame top
    box((-0.8, 2.29, 0.0), (0.06, 0.03, 1.5), 0.006)
    for x, h in ((-2.0, 1.5), (-1.2, 1.1)):                                          # aerials
        cyl((x, 2.24, 0.55), 0.04, 0.06, "y", seg=10)
        cyl((x, 2.27 + h / 2, 0.55), 0.008, h, "y", seg=6)
    jerrycan((-0.4, 0.83, 0.96), ry=math.pi / 2)
    jerrycan((-0.05, 0.83, 0.96), ry=math.pi / 2)


def jeep_north_african():
    """Austin 10 light utility 'Tilly': saloon front, closed cab, pick-up bed under a canvas tilt"""
    r, wf, wr, tz, tw = 0.34, 1.12, -1.28, 0.62, 0.16
    for sg in (1, -1):
        box((-0.1, 0.42, sg * 0.4), (3.6, 0.1, 0.06), 0.01)
        for x in (wf, wr):
            wheel((x, r, sg * tz), r, tw, lugs=16, out=sg)
        fender(wf, r, r + 0.09, sg * 0.64, 0.27, 0, 175, head=[(wf + r + 0.18, r - 0.05)], tail=[(wf - r - 0.25, r + 0.15), (0.45, 0.47)])
        fender(wr, r, r + 0.09, sg * 0.64, 0.27, 5, 178)
        box((-0.2, 0.45, sg * 0.74), (1.1, 0.03, 0.18), 0.008)
        lamp((1.38, 0.9, sg * 0.48), 0.09, (1, 0, 0), stalk=0.12)
        box((0.0, 1.0, sg * 0.69), (0.04, 0.03, 0.03), 0.004)                     # door handle
        box((-1.2, 0.78, sg * 0.69), (1.5, 0.04, 0.02), 0.004)                    # bed side rail
    hull([(0.5, [(0.5, 0.55), (0.98, 0.56), (1.08, 0.44), (1.12, 0.2)]),
          (1.5, [(0.52, 0.4), (0.96, 0.41), (1.04, 0.33), (1.06, 0.15)]),
          (1.68, [(0.55, 0.36), (0.88, 0.37), (0.96, 0.3), (0.98, 0.13)])], 0.04, seg=3)
    hull([(-0.45, [(0.47, 0.68), (1.08, 0.69), (1.55, 0.6), (1.66, 0.42)]),
          (0.4, [(0.47, 0.68), (1.08, 0.69), (1.55, 0.6), (1.66, 0.42)]),
          (0.55, [(0.47, 0.66), (1.08, 0.67), (1.15, 0.6), (1.18, 0.42)])], 0.04, seg=3)
    for i in range(8):
        box((1.68 - i * 0.004, 0.78, -0.18 + i * 0.052), (0.02, 0.32, 0.015), 0.003, rz=0.15)
    box((1.66, 0.78, 0.0), (0.04, 0.4, 0.48), 0.02, rz=0.15)
    box((1.85, 0.36, 0.0), (0.07, 0.08, 1.45), 0.015)
    box((-2.05, 0.4, 0.0), (0.06, 0.08, 1.4), 0.015)
    tub(-1.98, -0.45, 0.47, 1.0, 0.68, floor=0.6)
    hull([(-2.0, [(1.0, 0.69), (1.45, 0.69), (1.58, 0.58), (1.62, 0.35)]),
          (-0.47, [(1.0, 0.69), (1.45, 0.69), (1.58, 0.58), (1.62, 0.35)])], 0.05, seg=3)
    for x in (-1.85, -1.2, -0.6):
        box((x, 1.6, 0.0), (0.05, 0.03, 0.9), 0.006)
    wheel((-2.1 - tw / 2, 0.75, 0.0), r, tw, axis="x", lugs=16, out=-1)
    jerrycan((-0.3, 0.68, 0.72), ry=math.pi / 2)
    cyl((-0.3, 1.7, -0.5), 0.03, 0.05, "y", seg=8)
    cyl((-0.3, 2.3, -0.5), 0.007, 1.2, "y", seg=6)


def spaa_eastern_european():
    """4M obr. 1931 quadruple Maxim mount (turret only: it stands on the bed of the imported GAZ-AAA).
    The pedestal traverses; everything forward of x=0.12 (the four guns, frame and ring sight) elevates."""
    part("turret")
    cyl((0, 0.025, 0), 0.34, 0.05, "y", seg=8)                       # base plate
    for k in range(4):
        box((0, 0.06, 0), (0.62, 0.05, 0.06), 0.008, ry=math.pi / 4 + k * math.pi / 2)
    cyl((0, 0.45, 0), 0.075, 0.8, "y", seg=14)                       # pedestal
    cyl((0, 0.86, 0), 0.11, 0.06, "y", seg=14)                       # traverse collar
    box((0.0, 0.97, 0), (0.2, 0.14, 0.2), 0.015)                     # trunnion bracket
    for z in (0.21, -0.21):
        box((-0.22, 0.98, z), (0.36, 0.035, 0.035), 0.006, rz=-0.25)  # traverse handles
        box((-0.39, 0.93, z), (0.04, 0.12, 0.05), 0.008)
    box((-0.12, 0.84, 0), (0.12, 0.08, 0.5), 0.01)                   # shoulder bar
    # the elevating mass
    box((0.17, 1.0, 0), (0.08, 0.06, 0.9), 0.008)                     # rear frame bar
    box((0.95, 1.0, 0), (0.05, 0.05, 0.9), 0.008)                     # front frame bar
    for z in (-0.33, -0.11, 0.11, 0.33):
        box((0.4, 1.06, z), (0.44, 0.15, 0.1), 0.012)                 # receiver
        box((0.17, 1.06, z), (0.04, 0.1, 0.08), 0.006)                # spade grips
        cyl((0.9, 1.07, z), 0.058, 0.62, "x", seg=14)                 # water jacket
        for x in (0.68, 1.12):
            cyl((x, 1.07, z), 0.064, 0.03, "x", seg=14)              # jacket rings
        cyl((1.25, 1.07, z), 0.03, 0.08, "x", seg=10)                 # muzzle booster
        cyl((1.31, 1.07, z), 0.014, 0.05, "x", seg=8)
        cyl((0.66, 1.15, z + 0.03), 0.012, 0.05, "y", seg=6)          # filler cap
        box((0.4, 0.92, z + 0.06), (0.22, 0.12, 0.05), 0.006)         # belt box
    cyl((0.62, 1.25, 0), 0.012, 0.32, "y", seg=6)                     # ring sight post
    revolve([(0.17, -0.006), (0.185, -0.006), (0.185, 0.006), (0.17, 0.006)], (0.62, 1.42, 0), "x", seg=24)
    for k in range(4):
        t = k * math.pi / 4
        box((0.62, 1.42, 0), (0.006, 0.34 * abs(math.cos(t)) + 0.006, 0.34 * abs(math.sin(t)) + 0.006), 0.0, rx=0)
    box((0.2, 1.42, 0), (0.02, 0.06, 0.02), 0.0)                      # rear sight
    cyl((0.62, 1.0, 0.46), 0.028, 0.5, "y", seg=8)                     # water hose to the jackets


def spaa_mediterranean():
    """Camionetta AS42 'Sahariana': open 4x4 desert car on the AB 41 chassis, jerrycan racks and spare wheels
    along the sides, Breda 38 MGs fore and aft, a Breda 20/65 mod. 35 on a pedestal in the back"""
    hw = 0.66
    hull([(2.62, [(0.55, 0.5), (0.68, 0.56), (0.78, 0.52)]),
          (2.2, [(0.5, 0.62), (0.8, hw), (1.0, 0.63)]),
          (1.9, [(0.5, hw), (0.9, hw), (1.14, hw - 0.02)])], 0.025)
    tub(-1.25, 1.9, 0.5, 1.2, hw, floor=0.62)
    hull([(-2.55, [(0.55, 0.6), (0.9, 0.63), (1.1, 0.6)]),
          (-1.25, [(0.5, hw), (0.9, hw), (1.17, hw - 0.02)])], 0.025)
    for i in range(7):                                                # engine louvres
        box((-2.35 + i * 0.15, 1.12, 0.0), (0.07, 0.03, 0.9), 0.005)
    for x in (1.55, -1.45):
        for sg in (1, -1):
            wheel((x, 0.47, sg * 0.78), 0.47, 0.27, out=sg)
            fender(x, 0.47, 0.56, sg * 0.79, 0.3, 15, 165)
    for sg in (1, -1):
        box((-0.25, 0.56, sg * 0.75), (1.75, 0.04, 0.2), 0.008)       # running board / rack floor
        for x in (-0.95, -0.6, -0.25):
            jerrycan((x, 0.82, sg * 0.77), ry=math.pi / 2)
        box((-0.6, 1.05, sg * 0.86), (1.1, 0.03, 0.03), 0.005)        # rack rail
        wheel((0.42, 0.86, sg * 0.79), 0.42, 0.22, out=sg, lugs=16)    # spare wheel
        lamp((2.45, 0.92, sg * 0.5), 0.08, (1, 0, 0), stalk=0.1)
        jerrycan((-2.62, 0.88, sg * 0.34))
    box((2.66, 0.55, 0.0), (0.07, 0.1, 1.25), 0.01)                   # bumper
    box((1.93, 1.32, -0.3), (0.05, 0.24, 0.6), 0.01, rz=0.25)          # driver's shield
    box((1.96, 1.37, -0.3), (0.06, 0.025, 0.3), 0.0, rz=0.25)
    seat((1.35, 0.62, -0.3), 0.42)
    seat((1.35, 0.62, 0.3), 0.42)
    mg((1.72, 1.42, 0.38), post=0.22)                                 # Breda 38 front
    mg((-1.12, 1.42, -0.42), (-1, 0, 0), post=0.22)                   # Breda 38 rear
    cyl((-2.2, 1.4, 0.5), 0.008, 1.3, "y", seg=6)                      # aerial
    part("turret")
    P, F = -0.45, 0.62
    cyl((P, F + 0.2, 0), 0.24, 0.4, "y", seg=16, r2=0.11)              # pedestal
    cyl((P, F + 0.43, 0), 0.3, 0.05, "y", seg=20)                      # traversing platform
    for z in (0.36, -0.36):
        box((P - 0.2, F + 0.55, z), (0.26, 0.05, 0.2), 0.01)          # layer's and trainer's seats
        box((P - 0.08, F + 0.5, z * 0.7), (0.05, 0.12, 0.2), 0.008)
    box((P, F + 0.62, 0), (0.24, 0.26, 0.34), 0.015)                   # top carriage
    # the elevating mass (forward of P + 0.14)
    box((P + 0.19, F + 0.75, 0), (0.03, 0.55, 0.78), 0.008)            # shield
    for sg in (1, -1):
        box((P + 0.14, F + 0.75, sg * 0.45), (0.03, 0.55, 0.16), 0.008, ry=sg * 0.5)
    box((P + 0.48, F + 0.76, 0), (0.56, 0.17, 0.13), 0.012)            # receiver
    box((P + 0.42, F + 0.76, 0.12), (0.36, 0.03, 0.12), 0.004)         # strip-feed tray
    box((P + 0.52, F + 0.9, -0.1), (0.16, 0.08, 0.05), 0.006)          # sight
    cyl((P + 0.92, F + 0.76, 0), 0.05, 0.3, "x", seg=12)               # recoil sleeve
    cyl((P + 1.55, F + 0.76, 0), 0.026, 1.05, "x", seg=10)             # barrel
    cyl((P + 2.1, F + 0.76, 0), 0.04, 0.12, "x", seg=10)               # flash hider


VEHICLES = {f.__name__: f for f in (apc_nordic, apc_east_asian, jeep_mediterranean, jeep_east_asian, jeep_nordic, jeep_north_african, spaa_eastern_european, spaa_mediterranean)}


def export_parts(out, n):
    """<out>/<n>/hull.stl (+ turret.stl): everything; and with more than one finish, hull@<finish>.stl per finish"""
    d = os.path.join(out, n)
    os.makedirs(d, exist_ok=True)
    for f in os.listdir(d):
        if "@" in f and f.endswith(".stl"):
            os.remove(os.path.join(d, f))
    for p, objs in PARTS.items():
        if not objs:
            continue
        export(os.path.join(d, p + ".stl"), objs)
        groups = {}
        for o in objs:
            groups.setdefault(o.get("fin", "paint"), []).append(o)
        if len(groups) > 1 or "paint" not in groups:
            for k, g in groups.items():
                export(os.path.join(d, f"{p}@{k}.stl"), g)


def export(path, objs):
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    bpy.ops.wm.stl_export(filepath=path, export_selected_objects=True, apply_modifiers=True, ascii_format=False)


if __name__ == "__main__":
    argv = sys.argv[sys.argv.index("--") + 1:]
    out, names = argv[0], argv[1:] or list(VEHICLES)
    for n in names:
        bpy.ops.wm.read_factory_settings(use_empty=True)
        PARTS["hull"].clear(); PARTS["turret"].clear(); part("hull")
        VEHICLES[n]()
        dg = bpy.context.evaluated_depsgraph_get()
        allv = [o.matrix_world @ v.co for o in PARTS["hull"] + PARTS["turret"] for v in o.evaluated_get(dg).data.vertices]
        lo = Vector((min(v.x for v in allv), min(v.y for v in allv), min(v.z for v in allv)))
        hi = Vector((max(v.x for v in allv), max(v.y for v in allv), max(v.z for v in allv)))
        export_parts(out, n)
        print("MODEL", n, "objects", len(PARTS["hull"]) + len(PARTS["turret"]), "bbox", [round(a, 2) for a in lo], [round(a, 2) for a in hi])
    print("MODEL_DONE")

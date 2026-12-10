"""The artillery of 1850-1880, built in Blender at real size: each nation's field gun on its wooden carriage, and the
coehorn mortar. Writes assets/octocraft/train_models/fgun_<culture>.json and mortar_<culture>.json (muzzle +x, the
axle at the origin), replacing the WW2 pieces under the same names.

    blender -b --factory-startup -P tools/blender_period_artillery.py -- <out dir> [names...]

Barrel patterns:
  napoleon   the bronze smoothbore 12-pounder "Napoleon": a plain taper, a muzzle swell, the cascabel knob
  la_hitte   the French rifled bronze muzzle-loader (canon de 4 La Hitte, and its Austrian, Italian, Spanish,
             Dutch, Japanese copies): reinforce rings, lifting dolphins, a flat muzzle
  armstrong  the Armstrong RBL 12-pounder: dark wrought iron built up in coils, the screw-and-vent-piece breech
  krupp      the Krupp steel breech-loader (C/64, the Russian and Ottoman Krupps): a slim tube, a squared wedge breech
Carriages are painted in the army's colour (Austrian yellow, the Union's olive green, Prussian blue-grey...).
"""
import bpy, bmesh, json, math, os, random, sys
from mathutils import Vector
from mathutils.bvhtree import BVHTree

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import blender_guns as G
from blender_guns import box, tube
from mathutils import Matrix


def cylz(c, r, h, seg=16, bevel=0.0):
    """a cylinder across the piece (along z): axles, naves, trunnions"""
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=True, segments=seg, radius1=r, radius2=r, depth=h)
    bmesh.ops.transform(bm, matrix=Matrix.Translation(c), verts=bm.verts)
    return G._obj(bm, bevel)

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
OUT = ARGS[0] if ARGS else "."
ONLY = set(ARGS[1:])

# culture: (pattern, barrel finish, carriage finish, label)
GUNS = {
    "british": ("armstrong", "iron_black", "dark", "Armstrong RBL 12-pounder"),
    "american": ("napoleon", "bronze", "olive", "12-pounder Napoleon M1857"),
    "french": ("la_hitte", "bronze", "olive", "Canon de 4 La Hitte"),
    "german": ("krupp", "steel", "deck_blue", "Krupp 6 cm C/64"),
    "austrian": ("la_hitte", "bronze", "wood_ochre", "4-Pfünder M1863"),
    "italian": ("la_hitte", "bronze", "hull_light", "Cannone da 8 BR Ret."),
    "spanish": ("la_hitte", "bronze", "hull_light", "Cañón de 8 cm Rayado"),
    "russian": ("krupp", "bronze", "wood_green", "4-pounder M1867"),
    "swedish": ("krupp", "steel", "deck_blue", "6-pundig kanon m/1863"),
    "dutch": ("la_hitte", "bronze", "dark", "Getrokken 8 cm"),
    "ottoman": ("krupp", "steel", "olive", "Krupp 8 cm"),
    "south_american": ("krupp", "steel", "olive", "Krupp 7.85 cm"),
    "japanese": ("la_hitte", "bronze", "dark", "Yonpondo-yamahō (La Hitte 4-pounder)"),
    "chinese": ("napoleon", "bronze", "wood_red", "Bronze field gun (Jiangnan Arsenal)"),
    "indian": ("armstrong", "iron_black", "olive", "Armstrong RBL 9-pounder"),
}


def spoked(x, y, z, r, w, n=14, fin_tyre="iron_black", fin_wood=None):
    """a wooden artillery wheel: an iron tyre round the felloe, turned spokes, the nave on its axle"""
    G.FIN[0] = fin_tyre
    ring(x, y, z, r, r - 0.04, w)
    G.FIN[0] = fin_wood
    ring(x, y, z, r - 0.04, r - 0.1, w * 0.85)
    for k in range(n):
        t = 2 * math.pi * k / n
        box((x + math.cos(t) * r * 0.5, y + math.sin(t) * r * 0.5, z), (r * 0.82, 0.035, 0.035), 0.004, rz=t)
    cylz((x, y, z), 0.11, w * 2.2, seg=16, bevel=0.01)                 # the nave
    G.FIN[0] = fin_tyre
    cylz((x, y, z + (0.13 if z > 0 else -0.13)), 0.06, 0.05, seg=12)    # the axle cap


def ring(x, y, z, r0, r1, w, seg=36):
    bm = bmesh.new()
    vs = []
    for i in range(seg):
        a = 2 * math.pi * i / seg
        c, s = math.cos(a), math.sin(a)
        vs.append([bm.verts.new((x + c * rr, y + s * rr, z + dz)) for rr, dz in ((r0, -w / 2), (r0, w / 2), (r1, w / 2), (r1, -w / 2))])
    for i in range(seg):
        a, b = vs[i], vs[(i + 1) % seg]
        for k in range(4):
            bm.faces.new((a[k], b[k], b[(k + 1) % 4], a[(k + 1) % 4]))
    G._obj(bm, 0.0)


def barrel(pattern, fin, y):
    """the piece on its trunnions at (0, y): breech at -x, muzzle at +x"""
    G.FIN[0] = fin
    if pattern == "napoleon":
        tube(-0.55, 0.0, 0.135, y, r1=0.125, seg=24)                    # the reinforce
        tube(0.0, 1.05, 0.115, y, r1=0.085, seg=24)                     # the chase
        tube(1.05, 1.13, 0.1, y, r1=0.112, seg=24)                      # the muzzle swell
        tube(1.13, 1.17, 0.112, y, seg=24, hollow=0.055)
        tube(-0.62, -0.55, 0.115, y, seg=24)                            # the base ring
        G.sphere((-0.7, y, 0), 0.06)                                    # the cascabel
        tube(-0.66, -0.62, 0.03, y, seg=10)
    elif pattern == "la_hitte":
        tube(-0.5, 0.15, 0.13, y, r1=0.12, seg=24)
        tube(0.15, 1.0, 0.105, y, r1=0.085, seg=24)
        tube(1.0, 1.05, 0.092, y, seg=24, hollow=0.045)
        for x in (-0.2, 0.15):
            tube(x - 0.02, x + 0.02, 0.135, y, seg=24)                  # reinforce rings
        for zz in (0.06, -0.06):                                        # the dolphins, the lifting handles
            box((0.05, y + 0.14, zz), (0.16, 0.05, 0.025), 0.008)
        tube(-0.57, -0.5, 0.11, y, seg=24)
        G.sphere((-0.63, y, 0), 0.05)
    elif pattern == "armstrong":
        tube(-0.35, 0.35, 0.12, y, seg=24)                              # the breech coil
        for x in (-0.25, 0.0, 0.25):
            tube(x - 0.015, x + 0.015, 0.126, y, seg=24)                # coil seams
        tube(0.35, 1.25, 0.085, y, r1=0.075, seg=24)                    # the A-tube
        tube(1.25, 1.3, 0.08, y, seg=24, hollow=0.04)
        G.FIN[0] = "steel"
        box((-0.4, y + 0.06, 0), (0.1, 0.2, 0.16), 0.01)                # the vent-piece, dropped in from above
        tube(-0.72, -0.45, 0.07, y, seg=16)                             # the breech screw
        tube(-0.76, -0.72, 0.03, y, seg=10)
        box((-0.78, y, 0), (0.03, 0.03, 0.36), 0.004)                   # the tommy bar
        box((-0.2, y + 0.16, 0.06), (0.03, 0.12, 0.02), 0.003)          # the tangent sight
    else:  # krupp
        tube(-0.45, 0.1, 0.12, y, r1=0.11, seg=24)
        tube(0.1, 1.2, 0.08, y, r1=0.068, seg=24)
        tube(1.2, 1.24, 0.072, y, seg=24, hollow=0.04)
        box((-0.55, y, 0), (0.22, 0.22, 0.24), 0.012)                   # the wedge breech
        G.FIN[0] = "steel"
        box((-0.55, y, 0.15), (0.12, 0.08, 0.06), 0.006)                # the wedge's crank
        box((-0.3, y + 0.15, 0.05), (0.03, 0.1, 0.02), 0.003)
    G.FIN[0] = fin
    cylz((0, y, 0), 0.05, 0.42, seg=14)                                 # the trunnions


def field_gun(cul):
    pattern, metal, wood, label = GUNS[cul]
    R, track = 0.68, 0.76
    for sg in (1, -1):
        spoked(0, R, sg * track, R, 0.075, fin_wood=wood)
    G.FIN[0] = "iron_black"
    cylz((0, R, 0), 0.045, track * 2 + 0.1, seg=12)                     # the axletree
    G.FIN[0] = wood
    box((0, R + 0.06, 0), (0.18, 0.12, track * 2 - 0.2), 0.01)          # the axletree bed
    # the trail: two cheeks from the axle down to the ground, closed at the end by the lunette plate
    a, b = Vector((0.15, R + 0.22, 0)), Vector((-2.55, 0.14, 0))
    d = a - b
    ang = math.atan2(d.y, d.x)
    for zz in (0.17, -0.17):
        box(((a.x + b.x) / 2, (a.y + b.y) / 2, zz), (d.length, 0.26, 0.06), 0.01, rz=ang)
    for t in (0.25, 0.55, 0.85):                                        # transoms between the cheeks
        p = b + d * t
        box((p.x, p.y, 0), (0.1, 0.2, 0.3), 0.006, rz=ang)
    G.FIN[0] = "iron_black"
    box((b.x - 0.05, 0.1, 0), (0.12, 0.08, 0.42), 0.006)                # the trail plate
    G.FIN[0] = "steel"
    tube(b.x - 0.12, b.x + 0.04, 0.06, 0.18, seg=12, hollow=0.035)      # the lunette
    G.FIN[0] = wood
    box((b.x + 0.4, 0.33, 0), (0.05, 0.05, 0.7), 0.004)                 # the handspike across the trail
    # an ammunition box on the axletree each side of the cheeks (the axle-tree seats)
    for sg in (1, -1):
        box((0.0, R + 0.24, sg * 0.45), (0.38, 0.28, 0.34), 0.012)
        G.FIN[0] = "iron_black"
        box((0.0, R + 0.39, sg * 0.45), (0.4, 0.02, 0.36), 0.003)
        G.FIN[0] = wood
    G.FIN[0] = "iron_black"
    tube(-0.6, -0.5, 0.025, R + 0.2, seg=8)                             # the elevating screw under the breech
    box((-0.55, R + 0.17, 0), (0.04, 0.2, 0.04), 0.004)
    barrel(pattern, metal, R + 0.46)
    G.FIN[0] = "iron_black"
    box((-0.5, R + 0.33, 0), (0.12, 0.05, 0.18), 0.004)                 # the quoin plate the breech rests on
    return dict(label=label, L=4.0, crew=[(-0.85, 0, 0.6), (-0.85, 0, -0.6), (-1.7, 0, 0.55), (0.3, 0, 1.2)],
                chimney=[1.3, R + 0.46])


def coehorn(cul):
    """the coehorn: a little bronze mortar cast on its trunnions into an oak block with iron handles, carried
    by four men; it lobs a 24-pounder shell over a parapet"""
    pattern, metal, wood, label = GUNS[cul]
    G.FIN[0] = "wood_bright" if wood not in ("wood_ochre", "wood_red") else wood
    box((0, 0.14, 0), (0.75, 0.28, 0.48), 0.015)                        # the bed
    G.FIN[0] = "iron_black"
    for sg in (1, -1):
        for x in (-0.25, 0.25):
            box((x, 0.32, sg * 0.3), (0.04, 0.03, 0.12), 0.003)         # the carrying handles
            box((x, 0.29, sg * 0.36), (0.04, 0.06, 0.03), 0.003)
        box((0, 0.14, sg * 0.245), (0.77, 0.04, 0.012), 0.0)            # the bed's iron bands
    G.FIN[0] = "bronze"
    e = math.radians(45)
    o = Vector((-0.05, 0.36, 0))
    tmp = len(G.OBJS)
    tube(-0.18, 0.0, 0.15, 0, r1=0.15, seg=24)                          # the chamber
    tube(0.0, 0.26, 0.135, 0, r1=0.13, seg=24, hollow=0.11)
    tube(0.22, 0.28, 0.15, 0, seg=24, hollow=0.11)                      # the muzzle ring
    G.sphere((-0.18, 0, 0), 0.11)
    for o_, f, g in G.OBJS[tmp:]:                                       # stood up at 45 degrees on its trunnions
        o_.rotation_euler = (0, 0, e)
        o_.location = o
    cylz((o.x, o.y, 0), 0.045, 0.4, seg=12)
    return dict(label="Coehorn mortar (24-pounder)", L=0.8, crew=[(-0.5, 0, 0.45), (-0.8, 0, -0.5)],
                chimney=[0.25, 0.6])


def export(name, fn, cul):
    G.reset()
    meta = fn(cul)
    bpy.context.view_layer.update()
    meshes = []
    for o, f, g in G.OBJS:
        me = G.evaluated(o)
        bm = bmesh.new(); bm.from_mesh(me)
        ng = [fa for fa in bm.faces if len(fa.verts) > 4]
        if ng:
            bmesh.ops.triangulate(bm, faces=ng)
        meshes.append((bm, f))
    allv, allf = [], []
    for bm, f in meshes:
        base = len(allv)
        allv += [v.co.copy() for v in bm.verts]
        bm.verts.index_update()
        allf += [[base + v.index for v in fa.verts] for fa in bm.faces]
    tree = BVHTree.FromPolygons(allv, allf, epsilon=1e-6)
    rnd = random.Random(7)
    dirs = []
    while len(dirs) < 32:
        d = Vector((rnd.uniform(-1, 1), rnd.uniform(-1, 1), rnd.uniform(-1, 1)))
        if 0.05 < d.length <= 1: dirs.append(d.normalized())
    quads, S = [], 1.0
    lo, hi = Vector((9, 9, 9)), Vector((-9, -9, -9))
    for bm, f in meshes:
        bm.normal_update()
        ao = {}
        for v in bm.verts:
            n = v.normal
            hit = tot = 0
            for d in dirs:
                if d.dot(n) <= 0: continue
                tot += d.dot(n)
                if tree.ray_cast(v.co + n * 0.01, d, 1.0)[0] is not None: hit += d.dot(n)
            ao[v.index] = 1.0 - 0.5 * (hit / tot if tot else 0)
            for i in range(3):
                lo[i] = min(lo[i], v.co[i]); hi[i] = max(hi[i], v.co[i])
        for fa in bm.faces:
            vs = list(fa.verts)
            n = fa.normal
            ax = max(range(3), key=lambda i: abs(n[i]))
            uv = []
            for v in vs:
                x, y, z = v.co
                u_, v_ = (z, y) if ax == 0 else (x, z) if ax == 1 else (x, y)
                uv += [round(u_ * S, 4), round(-v_ * S, 4)]
            pts = [round(c, 3) for v in vs for c in v.co]
            sh = [round(ao[v.index], 2) for v in vs]
            if len(vs) == 3:
                pts = pts[:3] + pts; uv = uv[:2] + uv; sh = sh[:1] + sh
            quads.append({"m": "nav_" + f, "v": pts, "uv": uv, "c": sh})
    full = name + "_" + cul
    out = {"name": full, "label": meta["label"], "length": round(hi.x - lo.x, 3), "culture": cul, "kind": "gun",
           "quads": quads, "seat": list(meta["crew"][0]), "crew": [list(c) for c in meta["crew"]],
           "chimney": meta["chimney"], "engine": "gun"}
    with open(os.path.join(OUT, full + ".json"), "w") as fh:
        json.dump(out, fh, separators=(",", ":"))
    print("wrote", full, len(quads), "faces", "size", [round(hi[i] - lo[i], 2) for i in range(3)])


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    kinds = ["fgun"]                                   # mortars removed (2026-12-10)
    culs = [c for c in GUNS if c in ONLY] or list(GUNS)
    for k in kinds:
        for c in culs:
            try:
                export(k, field_gun if k == "fgun" else coehorn, c)
            except Exception as e:
                import traceback; traceback.print_exc()
                print("FAILED", k, c, e)

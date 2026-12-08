"""Blender stage of the mesh import (run by tools/ww2_import.py, not by hand):

    blender -b --factory-startup -P tools/blender_prep.py -- job.json

Takes scale-model STLs (m_bergman's 1:100 CAD models), turns them into game meshes in the mod's axes (x forward,
y up, z right-handed; metres; origin at the middle of the hull on the ground), seats the turret on its ring,
splits the gun from the turret at the mantlet, decimates each part, unwraps everything into one atlas and bakes
ambient occlusion from the full-detail mesh onto it. Writes <out>/<name>.obj (one material per part), <out>/<name>_ao.png
and <out>/<name>_meta.json (turret pivot, gun pivot, dimensions).

job.json: {"name", "out", "scale": 0.1, "axes": [[..],[..],[..]] (source -> ours, a rotation), "tex": 1024,
           "parts": [{"name": "hull", "files": [...], "target": 7000, "role": "hull"|"turret"|"static",
                      "gun_target": 600}]}
"""
import bpy, bmesh, json, math, sys
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

job = json.load(open(sys.argv[sys.argv.index("--") + 1]))
OUT, NAME = job["out"], job["name"]
bpy.ops.wm.read_factory_settings(use_empty=True)
A = Matrix([list(r) + [0] for r in job["axes"]] + [[0, 0, 0, 1]])
S = Matrix.Scale(job.get("scale", 0.1), 4)


def load(files, name, axes=None, scale=None):
    objs = []
    for p in files:
        bpy.ops.wm.stl_import(filepath=p)
        # hull@wood.stl: that file's faces get the finish "wood"; plain files are "paint"
        base = p.replace("\\", "/").rsplit("/", 1)[-1][:-4]
        tag = base.split("@", 1)[1] if "@" in base else "paint"
        m = bpy.data.materials.get(tag) or bpy.data.materials.new(tag)
        for o in bpy.context.selected_objects:
            o.data.materials.clear(); o.data.materials.append(m)
        objs += list(bpy.context.selected_objects)
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    if len(objs) > 1:
        bpy.ops.object.join()
    o = bpy.context.view_layer.objects.active
    o.name = name
    M = Matrix([list(r) + [0] for r in axes] + [[0, 0, 0, 1]]) if axes else A
    o.data.transform(M @ (Matrix.Scale(scale, 4) if scale else S))
    bm = bmesh.new(); bm.from_mesh(o.data)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=0.0004)
    bm.to_mesh(o.data); bm.free()
    return o


def verts(o):
    return [o.matrix_world @ v.co for v in o.data.vertices]


def shift(o, d):
    o.data.transform(Matrix.Translation(d))


def bisect(o, co, no, keep_above):
    """cut a mesh by a plane, keeping one side (and filling the cut)"""
    bm = bmesh.new(); bm.from_mesh(o.data)
    geom = bm.verts[:] + bm.edges[:] + bm.faces[:]
    r = bmesh.ops.bisect_plane(bm, geom=geom, plane_co=co, plane_no=no, clear_inner=keep_above, clear_outer=not keep_above)
    edges = [e for e in r["geom_cut"] if isinstance(e, bmesh.types.BMEdge)]
    try:
        bmesh.ops.holes_fill(bm, edges=edges, sides=0)
    except Exception:
        pass
    bm.to_mesh(o.data); bm.free()


def copy(o, name):
    c = o.copy(); c.data = o.data.copy(); c.name = name
    bpy.context.scene.collection.objects.link(c)
    return c


def place_turret(tur, px, pz, pr, body_y):
    # find the ring hole in the hull roof: rays straight down that fall much deeper than the roof around them
    bvh = BVHTree.FromObject(hull, bpy.context.evaluated_depsgraph_get())
    H = meta["hull"]; top = H["y"][1] + 1.0
    hits = []
    step = 0.05
    x = H["x"][0] * 0.7
    while x < H["x"][1] * 0.7:
        z = H["z"][0] * 0.5
        while z < H["z"][1] * 0.5:
            r = bvh.ray_cast(Vector((x, top, z)), Vector((0, -1, 0)))
            hits.append((x, z, r[0].y if r[0] is not None else -1.0))
            z += step
        x += step
    roof = sorted(h[2] for h in hits)[int(len(hits) * 0.75)]
    hole = [h for h in hits if h[2] < roof - 0.25]
    if hole:
        # group the deep hits into connected patches; the ring hole is the patch whose size best matches the plug
        key = lambda h: (round(h[0] / step), round(h[1] / step))
        cells = {key(h): h for h in hole}
        seen, groups = set(), []
        for c0 in cells:
            if c0 in seen:
                continue
            stack, g = [c0], []
            seen.add(c0)
            while stack:
                c = stack.pop(); g.append(cells[c])
                for d in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    n = (c[0] + d[0], c[1] + d[1])
                    if n in cells and n not in seen:
                        seen.add(n); stack.append(n)
            groups.append(g)
        want = math.pi * pr * pr / (step * step)
        hole = min(groups, key=lambda g: abs(math.log(len(g) / max(want, 1))))
        hx = sum(h[0] for h in hole) / len(hole); hz = sum(h[1] for h in hole) / len(hole)
        ring = [h[2] for h in hits if pr * 1.05 < math.hypot(h[0] - hx, h[1] - hz) < pr * 1.5 and h[2] > roof - 0.25]
        ry = sorted(ring)[len(ring) // 2] if ring else roof
    else:
        hx, hz, ry = 0.0, 0.0, roof
        print("WARNING no turret ring hole found")
    shift(tur, Vector((hx - px, ry - body_y, hz - pz)))
    bisect(tur, Vector((0, ry - 0.02, 0)), Vector((0, 1, 0)), True)          # drop the plug
    meta["turret"] = [round(hx, 4), round(hz, 4), round(ry, 4)]
    return hx, hz


meta = {}
parts = {p["name"]: (p, load(p["files"], p["name"], p.get("axes"), p.get("scale"))) for p in job["parts"]}
hull = next(o for p, o in parts.values() if p.get("role") == "hull")
V = verts(hull)
xs, ys, zs = [v.x for v in V], [v.y for v in V], [v.z for v in V]
centre = Vector(((min(xs) + max(xs)) / 2, min(ys), (min(zs) + max(zs)) / 2))
for p, o in parts.values():
    shift(o, -centre)
V = verts(hull)
meta["hull"] = {"x": [min(v.x for v in V), max(v.x for v in V)], "y": [0.0, max(v.y for v in V)], "z": [min(v.z for v in V), max(v.z for v in V)]}

# ---------------------------------------------------------------- the turret on its ring
for p, tur in [(p, o) for p, o in parts.values() if p.get("role") == "turret"]:
    T = verts(tur)
    ty0 = min(v.y for v in T); ty1 = max(v.y for v in T)
    low = [v for v in T if v.y < ty0 + (ty1 - ty0) * 0.12]               # the plug that fits the hull's ring hole
    px = sum(v.x for v in low) / len(low); pz = sum(v.z for v in low) / len(low)
    pr = max(math.hypot(v.x - px, v.z - pz) for v in low)
    body = [v for v in T if math.hypot(v.x - px, v.z - pz) > pr * 1.12]
    body_y = min(v.y for v in body)
    if p.get("at"):                           # seat it over a given ring position (x, z) on the roof
        hx, hz = p["at"]
        bvh = BVHTree.FromObject(hull, bpy.context.evaluated_depsgraph_get())
        rim = []
        for k in range(16):
            a = 2 * math.pi * k / 16
            r = bvh.ray_cast(Vector((hx + pr * 1.25 * math.cos(a), meta["hull"]["y"][1] + 1.0, hz + pr * 1.25 * math.sin(a))), Vector((0, -1, 0)))
            if r[0] is not None:
                rim.append(r[0].y)
        ry = sorted(rim)[len(rim) // 2]
        if p.get("sit") == "base":            # a pedestal mount standing on a bed or deck, not a turret in a ring
            shift(tur, Vector((hx - px, ry - ty0, hz - pz)))
        else:
            shift(tur, Vector((hx - px, ry - body_y, hz - pz)))
            bisect(tur, Vector((0, ry - 0.02, 0)), Vector((0, 1, 0)), True)
        meta["turret"] = [round(hx, 4), round(hz, 4), round(ry, 4)]
    elif p.get("placed"):                       # already sitting on the hull in the source files
        meta["turret"] = [round(px, 4), round(pz, 4), round(ty0, 4)]
        hx, hz = px, pz
    else:
        hx, hz = place_turret(tur, px, pz, pr, body_y)
    # the gun: going back from the muzzle, the first x where the section grows past the barrel's
    T = verts(tur)
    xmax = max(v.x for v in T)
    nb = 120
    x0 = min(v.x for v in T)
    width = [0.0] * nb
    for v in T:
        i = min(nb - 1, int((v.x - x0) / (xmax - x0) * nb))
        width[i] = max(width[i], abs(v.z - hz))
    bar = width[nb - 1] if width[nb - 1] > 0 else 0.06
    i = nb - 1
    while i > 0 and (width[i] < max(0.16, bar * 2.6) or width[i] == 0.0):
        i -= 1
    xcut = x0 + (i + 1.5) * (xmax - x0) / nb
    if p.get("gun_cut") is not None:            # where the elevating mass starts, given (from the pivot) for mounts the scan misreads
        xcut = hx + p["gun_cut"]
    gun = copy(tur, "gun")
    bisect(gun, Vector((xcut, 0, 0)), Vector((1, 0, 0)), True)
    bisect(tur, Vector((xcut, 0, 0)), Vector((1, 0, 0)), False)
    G = verts(gun)
    gy = sum(v.y for v in G) / max(1, len(G))
    meta["gun"] = [round(xcut, 4), round(gy, 4), round(xmax, 4)]
    parts["gun"] = ({"name": "gun", "target": p.get("gun_target", 500)}, gun)

# ---------------------------------------------------------------- decimate, unwrap, bake
high = []
lows = []
for name, (p, o) in parts.items():
    h = copy(o, name + "_high")
    high.append(h)
    n = len(o.data.polygons)
    tgt = p.get("target", 4000)
    if n > tgt:
        m = o.modifiers.new("dec", "DECIMATE")
        m.ratio = tgt / n
        m.use_collapse_triangulate = False
        bpy.context.view_layer.objects.active = o
        bpy.ops.object.modifier_apply(modifier="dec")
    # one material per part and finish: "turret__gunmetal" (the importer reads both back)
    for i, mt in enumerate(o.data.materials):
        tag = mt.name.split("__")[-1].split(".")[0] if mt else "paint"
        n2 = f"{name}__{tag}"
        o.data.materials[i] = bpy.data.materials.get(n2) or bpy.data.materials.new(n2)
    if not o.data.materials:
        o.data.materials.append(bpy.data.materials.get(name + "__paint") or bpy.data.materials.new(name + "__paint"))
    lows.append(o)

bpy.ops.object.select_all(action="DESELECT")
for o in lows:
    o.select_set(True)
bpy.context.view_layer.objects.active = lows[0]
bpy.ops.object.join()
low = bpy.context.view_layer.objects.active
low.name = NAME
bpy.ops.object.mode_set(mode="EDIT")
bpy.ops.mesh.select_all(action="SELECT")
bpy.ops.mesh.tris_convert_to_quads(face_threshold=math.radians(25), shape_threshold=math.radians(25))
bpy.ops.uv.smart_project(angle_limit=math.radians(60), island_margin=0.004, scale_to_bounds=False)
bpy.ops.uv.pack_islands(margin=0.004, rotate=True)
bpy.ops.object.mode_set(mode="OBJECT")
# only quads and triangles leave Blender
bm = bmesh.new(); bm.from_mesh(low.data)
big = [f for f in bm.faces if len(f.verts) > 4]
if big:
    bmesh.ops.triangulate(bm, faces=big)
bm.to_mesh(low.data); bm.free()

TEX = job.get("tex", 1024)
img = bpy.data.images.new(NAME + "_ao", TEX, TEX)
for mat in low.data.materials:
    mat.use_nodes = True
    nd = mat.node_tree.nodes.new("ShaderNodeTexImage"); nd.image = img
    mat.node_tree.nodes.active = nd
sc = bpy.context.scene
sc.render.engine = "CYCLES"; sc.cycles.samples = 24; sc.cycles.device = "CPU"
sc.render.bake.use_selected_to_active = True
sc.render.bake.cage_extrusion = 0.03
sc.render.bake.max_ray_distance = 0.08
sc.render.bake.margin = 6
sc.world = bpy.data.worlds.new("w")
bpy.ops.object.select_all(action="DESELECT")
for h in high:
    h.select_set(True)
low.select_set(True)
bpy.context.view_layer.objects.active = low
bpy.ops.object.bake(type="AO")
img.filepath_raw = f"{OUT}/{NAME}_ao.png"; img.file_format = "PNG"; img.save()
for h in high:
    bpy.data.objects.remove(h)
bpy.ops.object.select_all(action="DESELECT")
low.select_set(True)
bpy.ops.wm.obj_export(filepath=f"{OUT}/{NAME}.obj", export_selected_objects=True, export_uv=True, export_normals=False,
                      export_materials=True, export_triangulated_mesh=False, forward_axis="Y", up_axis="Z",
                      apply_modifiers=True)
meta["faces"] = len(low.data.polygons)
json.dump(meta, open(f"{OUT}/{NAME}_meta.json", "w"), indent=1)
print("PREP_DONE", NAME, meta)

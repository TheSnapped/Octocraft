"""Paints and photographs the machines of 1914-1918 (tools/ww1_land.py, tools/ww1_air.py):

    blender -b --factory-startup -P tools/blender_ww1.py -- <out dir> [names...]      <name>_front.png and <name>_back.png
    python tools/blender_ww1.py <out dir> <pictures dir>                                          the sheets: ww1_tanks, ww1_planes, ww1_guns

docs/TECH_TREE.md, "Whose equipment each culture uses", says who fields what.
"""
import math, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
KHAKI, OLIVE, FIELD, LINEN = (0.155, 0.115, 0.045), (0.075, 0.075, 0.032), (0.10, 0.115, 0.075), (0.60, 0.52, 0.36)
OCHRE, GREEN, BROWN, GREY = (0.32, 0.21, 0.08), (0.045, 0.085, 0.035), (0.105, 0.05, 0.022), (0.16, 0.17, 0.165)
PLY, SILVER, MAUVE, PALE = (0.42, 0.235, 0.085), (0.34, 0.34, 0.33), (0.115, 0.085, 0.125), (0.7, 0.69, 0.64)
FRENCH3 = [GREEN, OCHRE, BROWN]
# name: (label, sheet, the paints: one colour, or patches of several)
MODELS = {
    "mark_iv": ("Mark IV (Britain, 1917)", "tanks", {"paint": [KHAKI]}),
    "whippet": ("Whippet (Britain, 1918)", "tanks", {"paint": [KHAKI]}),
    "renault_ft": ("Renault FT (France, 1918)", "tanks", {"paint": FRENCH3}),
    "schneider": ("Schneider CA1 (France, 1917)", "tanks", {"paint": [GREY, OCHRE, GREEN, BROWN]}),
    "a7v": ("A7V (Germany, 1918)", "tanks", {"paint": [FIELD, OCHRE, BROWN]}),
    "camel": ("Sopwith Camel (Britain)", "planes", {"paint": [OLIVE], "cowl": [SILVER]}),
    "spad13": ("SPAD XIII (France)", "planes", {"paint": FRENCH3, "cowl": [LINEN], "cover": [LINEN]}),
    "nieuport17": ("Nieuport 17 (France, Russia)", "planes", {"paint": [SILVER]}),
    "fokker_d7": ("Fokker D.VII (Germany)", "planes", {"paint": [FIELD], "wing": "lozenge", "rudder": [PALE]}),
    "albatros_d3": ("Albatros D.III (Germany, Austria)", "planes", {"paint": [PLY], "wing": [GREEN, MAUVE], "tail": [GREEN], "cowl": [SILVER], "cover": [GREY]}),
    "be2c": ("B.E.2c scout (Britain)", "planes", {"paint": [LINEN], "cowl": [GREY]}),
    "rumpler_c4": ("Rumpler C.IV scout (Germany)", "planes", {"paint": [GREY], "wing": [GREEN, MAUVE], "tail": [GREEN], "rudder": [PALE], "cowl": [SILVER]}),
    "vickers": ("Vickers (Britain)", "guns", {"paint": [KHAKI]}),
    "mg08": ("MG 08 (Germany)", "guns", {"paint": [FIELD]}),
    "hotchkiss": ("Hotchkiss M1914 (France)", "guns", {"paint": [OLIVE]}),
    "stokes": ("Stokes mortar (Britain)", "guns", {"paint": [KHAKI]}),
    "minenwerfer": ("Light Minenwerfer (Germany)", "guns", {"paint": [FIELD]}),
    "pdr18": ("18-pounder (Britain)", "guns", {"paint": [KHAKI]}),
    "french75": ("75 mm M1897 (France)", "guns", {"paint": [(0.13, 0.17, 0.19)]}),
    "fk16": ("7.7 cm FK 16 (Germany)", "guns", {"paint": [FIELD, OCHRE, BROWN]}),
    "sfh13": ("15 cm howitzer sFH 13 (Germany)", "guns", {"paint": [FIELD]}),
    "how92": ("9.2-inch siege howitzer (Britain)", "guns", {"paint": [KHAKI]}),
    "lorry_1898": ("First lorries, 3 t (all, 1896)", "motors", {"paint": [(0.045, 0.085, 0.06)]}),
    "lorry_british": ("Army lorry (Britain, 1914)", "motors", {"paint": [KHAKI]}),
    "lorry_french": ("Berliet (France, 1914)", "motors", {"paint": [(0.13, 0.17, 0.19)]}),
    "lorry_german": ("Army lorry (Germany, 1914)", "motors", {"paint": [FIELD]}),
    "rolls_royce": ("Rolls-Royce armoured car (Britain, 1914)", "motors", {"paint": [GREY]}),
    "peugeot": ("Peugeot armoured car (France, 1915)", "motors", {"paint": FRENCH3}),
    "ehrhardt": ("Ehrhardt E-V/4 (Germany, 1917)", "motors", {"paint": [FIELD, OCHRE, BROWN]}),
    "bertha": ("42 cm Big Bertha (Germany)", "guns", {"paint": [FIELD]}),
}
TITLES = {"tanks": "Tanks of the Great War", "planes": "Aeroplanes of the Great War", "guns": "Machine guns, mortars and artillery of the Great War",
          "motors": "Lorries and armoured cars, 1896 to 1918"}
# finish: colour, roughness, metal
FLAT = {"gunmetal": ((0.055, 0.058, 0.062), 0.42, 0.6), "track": ((0.085, 0.075, 0.065), 0.6, 0.4), "dark": ((0.012, 0.012, 0.012), 0.9, 0), "wood": ((0.20, 0.115, 0.05), 0.7, 0),
        "varnish": ((0.16, 0.06, 0.02), 0.25, 0), "rust": ((0.16, 0.065, 0.03), 0.85, 0.1), "rubber": ((0.05, 0.048, 0.045), 0.8, 0), "leather": ((0.11, 0.05, 0.02), 0.5, 0),
        "brass": ((0.55, 0.36, 0.11), 0.3, 0.9), "canvas": ((0.42, 0.36, 0.24), 0.9, 0), "strut": ((0.17, 0.10, 0.045), 0.5, 0), "wire": ((0.12, 0.12, 0.12), 0.4, 0.8),
        "glass": ((0.5, 0.6, 0.62), 0.05, 0), "earth": ((0.09, 0.055, 0.03), 1, 0), "man": ((0.30, 0.26, 0.2), 0.9, 0), "ground": ((0.40, 0.39, 0.35), 1, 0),
        "white": ((0.74, 0.73, 0.68), 0.6, 0), "red": ((0.42, 0.025, 0.025), 0.6, 0), "navy": ((0.02, 0.04, 0.16), 0.6, 0), "sky": ((0.09, 0.22, 0.5), 0.6, 0), "black": ((0.012, 0.012, 0.014), 0.6, 0)}


def material(name, spec):
    import bpy
    m = bpy.data.materials.new(name); m.use_nodes = True
    nt = m.node_tree; b = nt.nodes["Principled BSDF"]
    if isinstance(spec, tuple):
        c, rough, metal = spec
        b.inputs["Base Color"].default_value = (*c, 1); b.inputs["Roughness"].default_value = rough; b.inputs["Metallic"].default_value = metal
        if name == "glass": b.inputs["Alpha"].default_value = 0.35
        return m
    b.inputs["Roughness"].default_value = 0.72
    geo = nt.nodes.new("ShaderNodeNewGeometry")
    loz = spec == "lozenge"
    cols = [(0.07, 0.09, 0.14), (0.11, 0.075, 0.12), (0.07, 0.10, 0.06), (0.20, 0.155, 0.08), (0.15, 0.085, 0.07)] if loz else spec
    if loz:
        tx = nt.nodes.new("ShaderNodeTexVoronoi"); tx.inputs["Scale"].default_value = 2.6
        sp = nt.nodes.new("ShaderNodeSeparateColor"); nt.links.new(tx.outputs["Color"], sp.inputs[0]); val = sp.outputs[0]
    else:
        tx = nt.nodes.new("ShaderNodeTexNoise"); tx.inputs["Scale"].default_value = 0.85; tx.inputs["Detail"].default_value = 0.6; val = tx.outputs[0]
    nt.links.new(geo.outputs["Position"], tx.inputs["Vector"])
    ramp = nt.nodes.new("ShaderNodeValToRGB"); ramp.color_ramp.interpolation = "CONSTANT"
    el, n = ramp.color_ramp.elements, len(cols)
    el[0].position = 0.0; el[0].color = (*cols[0], 1)
    if n == 1: el.remove(el[1])
    else:
        edge = (lambda i: i / n) if loz else (lambda i: 0.5 + (i / n - 0.5) * 0.36)
        el[1].position = edge(1); el[1].color = (*cols[1], 1)
        for i in range(2, n): el.new(edge(i)).color = (*cols[i], 1)
    nt.links.new(val, ramp.inputs[0])
    dirt = nt.nodes.new("ShaderNodeTexNoise"); dirt.inputs["Scale"].default_value = 5; dirt.inputs["Detail"].default_value = 6      # wear: a little unevenness
    nt.links.new(geo.outputs["Position"], dirt.inputs["Vector"])
    mr = nt.nodes.new("ShaderNodeMapRange")
    for i, v in ((1, 0.3), (2, 0.7), (3, 0.78), (4, 1.18)): mr.inputs[i].default_value = v
    nt.links.new(dirt.outputs[0], mr.inputs[0])
    mul = nt.nodes.new("ShaderNodeVectorMath"); mul.operation = "SCALE"
    nt.links.new(ramp.outputs[0], mul.inputs[0]); nt.links.new(mr.outputs[0], mul.inputs["Scale"]); nt.links.new(mul.outputs[0], b.inputs["Base Color"])
    return m


def figure(x, z):
    """a man 1.8 m tall in the game's shape, for the size"""
    from blender_model import box, fin
    with fin("man"):
        box((x, 1.575, z), (0.45, 0.45, 0.45), 0.0); box((x, 1.01, z), (0.225, 0.675, 0.45), 0.0)
        for s in (1, -1): box((x, 0.335, z + s * 0.115), (0.225, 0.67, 0.22), 0.0); box((x, 1.01, z + s * 0.34), (0.225, 0.675, 0.22), 0.0)


def shoot(out, name):
    import bpy
    from mathutils import Matrix, Vector
    import blender_model as BM
    import ww1_air, ww1_land, ww1_motor
    label, sheet, paints = MODELS[name]
    bpy.ops.wm.read_factory_settings(use_empty=True)
    BM.PARTS["hull"].clear(); BM.PARTS["turret"].clear(); BM.part("hull"); BM.FIN[0] = "paint"
    next(getattr(m, name) for m in (ww1_land, ww1_motor, ww1_air) if hasattr(m, name))()
    objs = BM.PARTS["hull"] + BM.PARTS["turret"]
    dg = bpy.context.evaluated_depsgraph_get()
    vs = [o.matrix_world @ v.co for o in objs for v in o.evaluated_get(dg).data.vertices]
    lo, hi = [min(v[i] for v in vs) for i in range(3)], [max(v[i] for v in vs) for i in range(3)]
    tris = sum(len(p.vertices) - 2 for o in objs for p in o.evaluated_get(dg).data.polygons)
    print("MODEL", name, "size", [round(hi[i] - lo[i], 2) for i in range(3)], "ground", round(lo[1], 2), "triangles", tris)
    BM.part("hull")
    if sheet == "planes": figure(lo[0] + 1.0, -2.6)
    else: figure((lo[0] + hi[0]) / 2, lo[2] - (0.9 if hi[0] - lo[0] > 3 else 0.5))
    objs = BM.PARTS["hull"] + BM.PARTS["turret"]
    vs = [o.matrix_world @ v.co for o in objs for v in o.data.vertices]
    lo, hi = [min(v[i] for v in vs) for i in range(3)], [max(v[i] for v in vs) for i in range(3)]
    mats = {}
    for o in objs:
        f = o["fin"]
        if f not in mats: mats[f] = material(f, paints[f] if f in paints else FLAT.get(f) or paints["paint"])
        o.data.materials.append(mats[f])
        o.data.polygons.foreach_set("use_smooth", [True] * len(o.data.polygons)); o.data.set_sharp_from_angle(angle=math.radians(38))
    R = Matrix.Rotation(math.radians(90), 4, "X")                   # the mod's y-up axes into Blender's
    for o in objs: o.matrix_world = R @ o.matrix_world
    sc = bpy.context.scene
    bpy.ops.mesh.primitive_plane_add(size=400, location=(0, 0, 0))
    bpy.context.object.data.materials.append(material("ground", FLAT["ground"]))
    w = bpy.data.worlds.new("w"); sc.world = w; w.use_nodes = True
    bg = w.node_tree.nodes["Background"]; bg.inputs[0].default_value = (0.75, 0.83, 0.95, 1); bg.inputs[1].default_value = 0.75
    sun = bpy.data.objects.new("sun", bpy.data.lights.new("sun", "SUN")); sc.collection.objects.link(sun)
    sun.data.energy = 3.6; sun.data.angle = 0.06; sun.rotation_euler = (math.radians(42), math.radians(12), math.radians(28))
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); sc.collection.objects.link(cam); sc.camera = cam
    cam.data.type = "ORTHO"; cam.data.clip_end = 500
    sc.render.resolution_x, sc.render.resolution_y = 1100, 760
    sc.render.engine = "CYCLES"; sc.cycles.samples = 48; sc.cycles.use_denoising = True
    sc.view_settings.view_transform = "Standard"; sc.view_settings.exposure = -0.1
    pts = [R @ v for v in vs]
    c = sum(pts, Vector()) / len(pts)
    for tag, az in (("front", -38), ("back", -142)):
        a, e = math.radians(az), math.radians(30 if sheet == "planes" else 22)
        d = Vector((math.cos(e) * math.cos(a), math.cos(e) * math.sin(a), math.sin(e)))
        cam.rotation_euler = d.to_track_quat("Z", "Y").to_euler()
        M = cam.rotation_euler.to_matrix(); q = M.transposed()
        pv = [q @ (v - c) for v in pts]
        x0, x1, y0, y1 = min(p.x for p in pv), max(p.x for p in pv), min(p.y for p in pv), max(p.y for p in pv)
        cam.data.ortho_scale = max((x1 - x0) * 1.12, (y1 - y0) * 1.14 * 1100 / 760)
        cam.location = c + d * 60 + M @ Vector(((x0 + x1) / 2, (y0 + y1) / 2, 0))
        sc.render.filepath = os.path.join(out, f"{name}_{tag}.png")
        bpy.ops.render.render(write_still=True)


def sheets(out, shots):
    """front and back of every machine of a kind, side by side"""
    from PIL import Image, ImageDraw, ImageFont
    big, small = ImageFont.truetype("arialbd.ttf", 34), ImageFont.truetype("arialbd.ttf", 22)
    W, H = 620, 428
    for kind, title in TITLES.items():
        names = [n for n, m in MODELS.items() if m[1] == kind and os.path.exists(os.path.join(shots, n + "_back.png"))]
        cols = 2                                                    # machines across, two pictures each
        rows = math.ceil(len(names) / cols)
        im = Image.new("RGB", (cols * W * 2, 64 + rows * (H + 36)), (236, 234, 228)); d = ImageDraw.Draw(im)
        d.text((16, 12), "Octocraft: " + title + " (the grey figure is 1.8 m tall)", font=big, fill=(40, 40, 40))
        for i, n in enumerate(names):
            x, y = i % cols * W * 2, 64 + i // cols * (H + 36)
            for k, t in enumerate(("front", "back")): im.paste(Image.open(os.path.join(shots, f"{n}_{t}.png")).convert("RGB").resize((W - 6, H)), (x + k * (W - 3) + 3, y + 30))
            d.text((x + 12, y + 2), MODELS[n][0], font=small, fill=(40, 40, 40))
        im.save(os.path.join(out, f"ww1_{kind}.png")); print(kind, len(names), im.size)


if __name__ == "__main__":
    if "--" not in sys.argv:
        sheets(sys.argv[1], sys.argv[2])
    else:
        import traceback
        argv = sys.argv[sys.argv.index("--") + 1:]
        os.makedirs(argv[0], exist_ok=True)
        for n in argv[1:] or MODELS:
            try: shoot(argv[0], n)
            except Exception: print("FAILED", n); traceback.print_exc()

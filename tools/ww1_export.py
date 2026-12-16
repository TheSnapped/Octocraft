"""The 1896-1918 machines (tools/ww1_*.py) as game models: lighter (no bevels, rounder things with fewer sides), with baked shading
and turning wheels, into assets/octocraft/train_models with their sizes in index.json. And their paints, 64 pixels a metre:

    blender -b --factory-startup -P tools/ww1_export.py -- [names...]
    python tools/ww1_export.py                                 (the paints)
"""
import json, math, os, random, sys

TAU = 2 * math.pi

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "octocraft")
OUT = os.path.join(ASSETS, "train_models")

# name: label, paint, kind, seats (the driver first), chimney (x, y)
MODELS = {
    "lorry_1898": ("Daimler lorry, 1896", "green", "lorry", [(1.05, 1.49, 0.25), (1.05, 1.49, -0.35)]),
    "lorry_british": ("Army lorry, 1914", "khaki", "lorry", [(0.3, 1.45, 0.25), (0.3, 1.45, -0.35)]),
    "lorry_french": ("Berliet lorry, 1914", "horizon", "lorry", [(0.3, 1.45, 0.25), (0.3, 1.45, -0.35)]),
    "lorry_german": ("Army lorry, 1914", "field", "lorry", [(0.3, 1.45, 0.25), (0.3, 1.45, -0.35)]),
    # crew-served guns, built in ww1_land: (label, paint, kind, crew, the function that builds it)
    "mg_british": ("Vickers machine gun", "khaki", "gun", [(-0.95, 0, 0.0), (-0.4, 0, 0.75)], "vickers"),
    "mg_german": ("MG 08", "field", "gun", [(-0.95, 0, 0.0), (-0.4, 0, 0.75)], "mg08"),
    "mg_french": ("Hotchkiss M1914", "horizon", "gun", [(-0.95, 0, 0.0), (-0.4, 0, 0.75)], "hotchkiss"),
    "mortar_british": ("3-inch Stokes mortar", "khaki", "gun", [(-0.9, 0, 0.35), (0.3, 0, 0.8)], "stokes"),
    "mortar_german": ("7.58 cm Minenwerfer", "field", "gun", [(-0.9, 0, 0.45), (0.3, 0, 0.8)], "minenwerfer"),
    "qfgun_british": ("QF 18-pounder", "khaki", "gun", [(-0.85, 0, 0.6), (-0.85, 0, -0.6), (-1.7, 0, 0.55), (0.3, 0, 1.2)], "pdr18"),
    "qfgun_french": ("Canon de 75 mle 1897", "horizon", "gun", [(-0.85, 0, 0.6), (-0.85, 0, -0.6), (-1.7, 0, 0.55), (0.3, 0, 1.2)], "french75"),
    "qfgun_german": ("7.7 cm FK 16", "field", "gun", [(-0.85, 0, 0.6), (-0.85, 0, -0.6), (-1.7, 0, 0.55), (0.3, 0, 1.2)], "fk16"),
    "hhow_german": ("15 cm sFH 13", "field", "gun", [(-1.0, 0, 0.75), (-1.0, 0, -0.75), (-2.0, 0, 0.6), (0.3, 0, 1.3)], "sfh13"),
}
HEAVY = [(-1.6, 0, 1.2), (-1.6, 0, -1.2), (-3.0, 0, 0.9), (0.4, 0, 1.7)]
MODELS.update({
    "siege_german": ("42 cm M-Geraet, Big Bertha", "field", "gun", HEAVY, "bertha"),
    "siege_british": ("BL 9.2-inch siege howitzer", "khaki", "gun", HEAVY, "how92"),
    "lrgun_french": ("155 mm GPF", "horizon", "gun", HEAVY, "gpf155"),
    "lrgun_german": ("15 cm Schnelladekanone", "field", "gun", HEAVY, "sk15"),
    "aagun_british": ("QF 13-pounder anti-aircraft gun", "khaki", "gun", [(-0.75, 0.2, 0.45), (-0.9, 0, -0.6)], "pdr13"),
    "aagun_german": ("7.7 cm anti-aircraft gun", "field", "gun", [(-0.75, 0.2, 0.45), (-0.9, 0, -0.6)], "flak77"),
    "fturret_british": ("Fort gun cupola", "grey", "cupola", [(-0.4, 0.4, 0)], "fort_cupola"),
    "armcar_british": ("Rolls-Royce armoured car", "khaki", "armour", [(0.3, 1.2, 0.25), (-0.25, 1.4, 0)], "rolls_royce"),
    "armcar_german": ("Ehrhardt armoured car", "field", "armour", [(0.6, 1.3, 0.3), (-0.15, 1.6, 0)], "ehrhardt"),
    "armcar_french": ("Peugeot armoured car", "horizon", "armour", [(-0.2, 1.1, 0.3), (-1.1, 1.0, 0.1)], "peugeot"),
    "tank_british": ("Mark IV tank", "khaki", "armour", [(1.7, 1.5, 0.3), (1.7, 1.5, -0.3)], "mark_iv"),
    "tank_german": ("A7V tank", "field", "armour", [(0.2, 2.2, 0.3), (0.2, 2.2, -0.3)], "a7v"),
    "tank_french": ("Schneider CA1 tank", "horizon", "armour", [(1.0, 1.2, -0.3), (0.2, 1.2, 0.3)], "schneider"),
    "ltank_french": ("Renault FT tank", "horizon", "armour", [(0.6, 0.9, 0), (0.1, 1.3, 0)], "renault_ft"),
    "ltank_british": ("Whippet tank", "khaki", "armour", [(-0.9, 1.7, 0.2), (-1.5, 1.7, -0.2)], "whippet"),
})
# a turret that turns: its pivot (x, z) and the gun's muzzle (x, y), in the builder's metres
TURRETS = {"fturret_british": (0, 0, 3.2, 0.68), "armcar_british": (-0.25, 0, 1.05, 1.96), "armcar_german": (-0.15, 0, 1.05, 2.51), "ltank_french": (0.1, 0, 1.25, 1.7)}
# the aeroplanes (tools/ww1_air.py): label, kind, seats (pilot first), builder, the paint of each finish
PLANES = {
    "recon_british": ("B.E.2c", "plane", [(-0.45, 1.55, 0), (0.95, 1.55, 0)], "be2c", {"paint": "linen", "wing": "linen", "tail": "linen", "cowl": "grey"}),
    "recon_german": ("Rumpler C.IV", "plane", [(0.35, 1.6, 0), (-0.75, 1.65, 0)], "rumpler_c4", {"paint": "grey", "wing": "camo", "tail": "pgreen", "rudder": "white"}),
    "fighter_british": ("Sopwith Camel", "plane", [(0.1, 1.35, 0)], "camel", {"paint": "olive", "wing": "olive", "tail": "olive"}),
    "fighter_french": ("SPAD XIII", "plane", [(-0.3, 1.35, 0)], "spad13", {"paint": "french", "wing": "french", "tail": "french", "cowl": "linen", "cover": "linen"}),
    "fighter_german": ("Fokker D.VII", "plane", [(-0.15, 1.35, 0)], "fokker_d7", {"paint": "field", "wing": "lozenge", "tail": "lozenge", "rudder": "white"}),
    "fighter_austrian": ("Albatros D.III", "plane", [(-0.3, 1.4, 0)], "albatros_d3", {"paint": "ply", "wing": "camo", "tail": "pgreen", "rudder": "ply"}),
    "fighter_russian": ("Nieuport 17", "plane", [(-0.1, 1.25, 0)], "nieuport17", {"paint": "silver", "wing": "silver", "tail": "silver", "cover": "silver", "cowl": "silver"}),
    "bomber_german": ("Gotha G.IV", "plane", [(1.7, 1.85, 0), (3.1, 1.75, 0), (-1.6, 1.8, 0)], "gotha_g4", {"paint": "lozenge", "wing": "lozenge", "tail": "lozenge", "rudder": "white"}),
    "bomber_british": ("Handley Page O/400", "plane", [(4.0, 2.6, 0), (5.3, 2.4, 0), (-2.4, 2.6, 0)], "handley_page", {"paint": "olive", "wing": "olive", "tail": "olive"}),
    "balloon_british": ("Caquot balloon", "balloon", [(2.0, 0.35, 0.25), (2.0, 0.35, -0.25)], "balloon", {"paint": "linen", "tail": "linen"}),
}
# sRGB colour, how worn
PAINT = {"green": ((58, 82, 66), 1), "khaki": ((112, 98, 62), 1), "horizon": ((98, 112, 118), 1), "field": ((92, 98, 78), 1), "rubber": ((58, 56, 54), 0.6),
         "wood": ((134, 96, 58), 1.2), "leather": ((84, 52, 34), 0.8), "brass": ((188, 148, 74), 0.8), "canvas": ((166, 152, 118), 0.7),
         "gunmetal": ((62, 64, 68), 0.8), "glass": ((176, 196, 200), 0.3), "dark": ((26, 26, 28), 0.4),
         "linen": ((204, 190, 154), 0.5), "grey": ((138, 144, 144), 0.6), "olive": ((86, 80, 46), 0.8), "silver": ((176, 178, 174), 0.5), "ply": ((186, 140, 78), 0.8),
         "pgreen": ((76, 88, 56), 0.7), "varnish": ((112, 66, 34), 0.6), "strut": ((120, 88, 54), 0.5), "wire": ((80, 80, 82), 0.2), "cowl": ((150, 152, 150), 0.6),
         "cover": ((150, 140, 112), 0.5), "rust": ((104, 64, 46), 1.2), "white": ((226, 224, 214), 0.3), "red": ((168, 40, 38), 0.4), "navy": ((36, 50, 104), 0.4),
         "sky": ((84, 126, 182), 0.4), "black": ((24, 24, 26), 0.3), "camo": ((76, 88, 56), 0.7), "french": ((92, 96, 60), 0.8), "lozenge": ((70, 80, 84), 0.4)}


def paints():
    import numpy as np
    from PIL import Image
    for name, (c, worn) in PAINT.items():
        r = np.random.default_rng(sum(map(ord, name)))
        n = np.zeros((64, 64))
        for cells, amp in ((4, 5), (8, 4), (16, 3), (64, 4)):          # wraps round at the edges
            g = r.standard_normal((cells, cells)); g = np.concatenate([g, g[:1]]); g = np.concatenate([g, g[:, :1]], 1)
            t = np.arange(64) * cells / 64; i = t.astype(int); f = t - i; f = f * f * (3 - 2 * f)
            a = g[i][:, i] * (1 - f) + g[i][:, i + 1] * f; b = g[i + 1][:, i] * (1 - f) + g[i + 1][:, i + 1] * f
            n += amp * worn * (a * (1 - f[:, None]) + b * f[:, None])
        if name == "wood": n += (6 * np.sin(np.arange(64) * 2 * np.pi / 64 * 5 + 2 * np.sin(np.arange(64) * 2 * np.pi / 64)))[None, :]
        base = np.broadcast_to(np.array(c, float)[None, None, :], (64, 64, 3)).copy()
        yy, xx = np.mgrid[0:64, 0:64]
        wave = np.sin(xx * TAU / 64 + 1.2 * np.sin(yy * TAU / 64)) + np.sin(yy * TAU / 64 * 2 + xx * TAU / 64) * 0.5
        if name == "camo": base[wave > 0.1] = (110, 84, 104)                    # green and mauve, as the Albatros works sprayed them
        if name == "french": base[wave > 0.5] = (150, 124, 80); base[wave < -0.6] = (84, 64, 48)
        if name == "lozenge":                                                   # the printed cloth: staggered six-sided patches of five colours
            cols = [(64, 78, 92), (92, 84, 58), (74, 92, 78), (92, 72, 84), (52, 58, 78)]
            for y in range(64):
                for x in range(64):
                    r_ = y // 8; q = ((x + (r_ % 2) * 8 + abs(y % 8 - 4) // 2) % 64) // 16
                    base[y, x] = cols[(q * 2 + r_ * 3) % 5]
        px = np.clip(base + n[:, :, None] * 1.1, 0, 255).astype("uint8")
        Image.fromarray(px, "RGB").save(os.path.join(ASSETS, "textures", "train", "mot_" + name + ".png"))
    print(len(PAINT), "paints")


def lighten(*mods):
    """fewer sides and no bevels: the same shapes for a game that draws a convoy of them"""
    import blender_model as B
    obj = B._obj
    B._obj = lambda bm, bevel=0.0, seg=2, angle=35: obj(bm, 0.0)
    few = lambda s: 18 if s >= 28 else 12 if s >= 16 else 8 if s >= 10 else min(s, 5)
    cyl, rev = B.cyl, B.revolve
    def cyl_(c, r, h, axis="z", seg=16, r2=None, bevel=0.0): return cyl(c, r, h, axis, few(seg), r2)
    def rev_(profile, c, axis="z", seg=24, bevel=0.0): return rev(profile, c, axis, few(seg))
    for m in (B, *mods):
        if hasattr(m, "cyl"): m.cyl = cyl_
        if hasattr(m, "revolve"): m.revolve = rev_
        if hasattr(m, "rivets"): m.rivets = lambda *a, **k: None


def wheels(mod, name):
    """everything a wheel function builds turns about its hub"""
    import blender_model as B
    fn = getattr(mod, name)
    def w(c, r, *a, **k):
        n = len(B.PARTS[B.CUR[0]]); fn(c, r, *a, **k)
        for o in B.PARTS[B.CUR[0]][n:]: o["wheel"] = [c[0], c[1], r]
    setattr(mod, name, w)


def export(name):
    import bmesh, bpy
    from mathutils import Vector
    from mathutils.bvhtree import BVHTree
    import blender_model as B, ww1_air, ww1_land, ww1_motor
    plane = PLANES.get(name)
    if plane: label, kind, crew, made = plane[:4]; coat = plane[4]; paint = coat["paint"]
    else: label, paint, kind, crew, *made = MODELS[name]; coat = {}
    for k in B.PARTS: B.PARTS[k].clear()
    for o in list(bpy.data.objects): bpy.data.objects.remove(o)
    B.FIN[0] = "paint"
    if plane: getattr(ww1_air, made)()
    elif made: getattr(ww1_land if hasattr(ww1_land, made[0]) else ww1_motor, made[0])()
    else: getattr(ww1_motor, name)()
    bpy.context.view_layer.update()
    meshes, allv, allf = [], [], []
    tops = {id(o) for o in B.PARTS["turret"]} if name in TURRETS else set()
    for o in B.PARTS["hull"] + B.PARTS["turret"]:
        bm = bmesh.new(); bm.from_mesh(o.data)
        ng = [f for f in bm.faces if len(f.verts) > 4]
        if ng: bmesh.ops.triangulate(bm, faces=ng)
        bmesh.ops.join_triangles(bm, faces=[f for f in bm.faces if len(f.verts) == 3], angle_face_threshold=0.02, angle_shape_threshold=3.1)
        bm.verts.index_update(); bm.normal_update()
        base = len(allv); allv += [v.co.copy() for v in bm.verts]; allf += [[base + v.index for v in f.verts] for f in bm.faces]
        meshes.append((bm, paint if o["fin"] == "paint" else coat.get(o["fin"], o["fin"]), list(o["wheel"]) if "wheel" in o else None, list(o["prop"]) if "prop" in o else None, id(o) in tops))
    tree = BVHTree.FromPolygons(allv, allf, epsilon=1e-6)
    rnd = random.Random(7); dirs = []
    while len(dirs) < 40:
        d = Vector((rnd.uniform(-1, 1), rnd.uniform(-1, 1), rnd.uniform(-1, 1)))
        if 0.05 < d.length <= 1: dirs.append(d.normalized())
    lo = [min(v[i] for v in allv) for i in range(3)]; hi = [max(v[i] for v in allv) for i in range(3)]
    mid = (lo[0] + hi[0]) / 2                                              # centred on its length, standing on y = 0
    quads = []
    tur = TURRETS.get(name)
    for bm, fin, wheel, prop, top in meshes:
        mat = "mot_" + (fin if fin in PAINT else "gunmetal")
        for fa in bm.faces:
            vs = list(fa.verts); n = fa.normal
            ax = max(range(3), key=lambda i: abs(n[i])); pts, uv, sh = [], [], []
            c = fa.calc_center_median()
            for v in vs:
                p = v.co + (c - v.co) * 0.08 + n * 0.01; hit = tot = 0
                for d in dirs:
                    k = d.dot(n)
                    if k <= 0: continue
                    tot += k
                    if tree.ray_cast(p, d, 1.2)[0] is not None: hit += k
                x, y, z = v.co
                u_, v_ = (z, y) if ax == 0 else (x, z) if ax == 1 else (x, y)
                pts += [round(x - mid, 3), round(y - lo[1], 3), round(z, 3)]; uv += [round(u_, 3), round(-v_, 3)]
                sh.append(round(1 - 0.55 * (hit / tot if tot else 0), 2))
            if len(vs) == 3: pts = pts[:3] + pts; uv = uv[:2] + uv; sh = sh[:1] + sh
            q = {"m": mat, "v": pts, "uv": uv, "c": sh}
            if wheel: q["g"] = ["w", round(wheel[0] - mid, 3), round(wheel[1] - lo[1], 3), round(wheel[2], 3)]
            if prop: q["g"] = ["p", round(prop[0] - mid, 3), round(prop[1] - lo[1], 3), 1.3, round(prop[2], 3)]       # turns with the way it makes
            if top: q["g"] = ["t", round(tur[0] - mid, 3), 0, 0, tur[1]]
            quads.append(q)
    seats = [[round(x - mid, 3), round(y - lo[1], 3), z] for x, y, z in crew]
    size = {"height": round(hi[1] - lo[1], 2), "length": round(hi[0] - lo[0], 2), "width": round(hi[2] - lo[2], 2), "seat": seats[0], "crew": seats, "kind": kind}
    if tur: size["turret"] = [round(tur[0] - mid, 3), tur[1]]; size["muzzle"] = [round(tur[2] - mid, 3), round(tur[3] - lo[1], 3)]
    json.dump({"name": name, **({"turret": size["turret"]} if tur else {}), "label": label, "length": size["length"], "kind": kind, "seat": seats[0], "quads": quads},
              open(os.path.join(OUT, name + ".json"), "w"), separators=(",", ":"))
    ip = os.path.join(OUT, "index.json"); idx = json.load(open(ip)); idx[name] = size
    json.dump(idx, open(ip, "w", newline="\n"), indent=1, sort_keys=True)
    print("WROTE", name, len(quads), "quads", size["length"], size["width"], size["height"])


if __name__ == "__main__":
    if "--" in sys.argv:
        import traceback
        import ww1_air, ww1_land, ww1_motor
        lighten(ww1_land, ww1_motor, ww1_air)
        wheels(ww1_motor, "tyred"); wheels(ww1_motor, "spoke_wheel")
        for n in sys.argv[sys.argv.index("--") + 1:] or MODELS:
            try: export(n)
            except Exception: print("FAILED", n); traceback.print_exc()
    else: paints()

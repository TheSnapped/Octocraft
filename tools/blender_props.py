"""Utility items as 3D models at real size, built with the gun kit (tools/blender_guns.py: same helpers, finishes,
baked ambient occlusion) and exported to assets/octocraft/train_models/item_<item>.json, where
client/gun/PropRenderer draws them in the hand, in the inventory, in item frames and on the ground.

    blender -b --factory-startup -P tools/blender_props.py -- <out dir> [items...]

Axes: x along the item, y up, z across; metres; the origin on the ground under the item's centre. Dimensions are
the real ones (the 20-litre Wehrmacht-pattern can, the US M1 ammunition box, the 105 mm and 75 mm rounds, the
German 3 kg box charge, SC 50 / SC 500 and AN-M65 / AN-M66 bombs and so on).
"""
import json, math, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy  # noqa: E402
from mathutils import Matrix  # noqa: E402
import blender_guns as G  # noqa: E402
from blender_guns import fin, tube, box, cylz, cyly, prism, sym_prism, torus_x, rod  # noqa: E402

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
OUT = ARGS[0] if ARGS else "."
ONLY = set(ARGS[1:])
TAU = math.pi * 2


def turn_all(m):
    """apply a transform to everything built so far (build along x, then stand it up)"""
    for o, _, _ in G.OBJS:
        o.matrix_world = m @ o.matrix_world
    bpy.context.view_layer.update()


def placed(o, m):
    o.matrix_world = m @ o.matrix_world
    bpy.context.view_layer.update()
    return o


# ------------------------------------------------------------------------------------------------ fuel and ammunition

def fuel():
    """the 20-litre "jerry can" (Wehrmacht-Einheitskanister 1939, copied by every army): 470 x 340 x 165 mm,
    pressed X stiffeners on both faces, a welded seam round the edge, three handles, the cam-lever spout"""
    H, W, D = 0.47, 0.34, 0.165
    prof = [(-W / 2, 0.012), (-W / 2 + 0.012, 0.0), (W / 2 - 0.012, 0.0), (W / 2, 0.012), (W / 2, H - 0.045),
            (W / 2 - 0.045, H), (-W / 2, H)]
    with fin("olive"):
        sym_prism(prof, D, bevel=0.012, seg=3)
        big = [(x * 1.03, y * 1.012 - 0.003) for x, y in prof]
        sym_prism(big, 0.006, bevel=0.002)                                   # the welded seam
        L, a = math.hypot(W - 0.09, H - 0.1), math.atan2(H - 0.1, W - 0.09)
        for zs in (1, -1):                                                    # the X stiffeners
            for s in (1, -1):
                box((0.0, H / 2, zs * (D / 2 + 0.003)), (L, 0.036, 0.009), bevel=0.004, rz=s * a)
            box((0.0, H / 2, zs * (D / 2 + 0.001)), (W - 0.04, 0.012, 0.004), bevel=0.0015)   # the flat round the X
        for x in (-0.11, -0.045, 0.02):                                       # three handles
            for zz in (-0.045, 0.045):
                box((x, H + 0.016, zz), (0.014, 0.032, 0.012), bevel=0.002)
            box((x, H + 0.034, 0.0), (0.016, 0.012, 0.11), bevel=0.004)
    with fin("olive"):
        sp = tube(-0.022, 0.022, 0.024, seg=20, bevel=0.002)                  # the spout on the corner
    placed(sp, Matrix.Translation((W / 2 - 0.03, H - 0.012, 0.0)) @ Matrix.Rotation(math.radians(45), 4, "Z"))
    with fin("olive"):
        cap = box((0.0, 0.0, 0.0), (0.012, 0.055, 0.05), bevel=0.004)          # cap and its cam lever
        lev = box((0.0, 0.0, 0.0), (0.012, 0.09, 0.016), bevel=0.003)
    placed(cap, Matrix.Translation((W / 2 - 0.012, H + 0.006, 0.0)) @ Matrix.Rotation(math.radians(45), 4, "Z"))
    placed(lev, Matrix.Translation((W / 2 - 0.05, H + 0.03, 0.03)) @ Matrix.Rotation(math.radians(-20), 4, "Z"))
    with fin("white"):
        box((-0.05, H * 0.86, D / 2 + 0.002), (0.09, 0.03, 0.002), bevel=0.0)   # "Wehrmacht 20 L" stamped panel


def small_arms_ammo():
    """the .30 calibre box M1 (two belts of rifle-calibre rounds): 280 x 180 x 95 mm, hinged lid with a lever
    latch at one end, folding wire handle, pressed ribs down the sides"""
    L, H, W = 0.28, 0.165, 0.095
    with fin("olive"):
        box((0, H / 2, 0), (L, H, W), bevel=0.004)
        box((0, H + 0.008, 0), (L + 0.006, 0.018, W + 0.006), bevel=0.003)    # the lid
        for zs in (1, -1):
            for x in (-0.07, 0.07):
                box((x, H * 0.45, zs * (W / 2 + 0.002)), (0.05, H * 0.6, 0.004), bevel=0.002)   # pressed panels
        box((-L / 2 - 0.004, H + 0.0, 0), (0.008, 0.012, W * 0.6), bevel=0.001)              # hinge
        lv = box((0, 0, 0), (0.008, 0.085, 0.03), bevel=0.002)                               # latch lever
    placed(lv, Matrix.Translation((L / 2 + 0.008, H - 0.02, 0)) @ Matrix.Rotation(math.radians(8), 4, "Z"))
    with fin("park"):
        for x in (-0.06, 0.06):
            box((x, H + 0.022, 0), (0.008, 0.012, 0.012), bevel=0.001)
        box((0, H + 0.028, 0), (0.13, 0.006, 0.006), bevel=0.001)            # the wire handle, folded flat
    with fin("white"):
        box((0.0, H * 0.7, W / 2 + 0.0045), (0.12, 0.02, 0.001), bevel=0.0)  # stencilled contents


def round_(case_len, case_r, rim_r, proj_len, cal, ogive, kind="he"):
    """a fixed round lying along x, base at x = 0: brass case, copper driving band, the projectile and its fuze"""
    r = cal / 2
    with fin("brass"):
        tube(0.0, 0.006, rim_r, seg=28, bevel=0.001)                          # rim
        tube(0.006, case_len * 0.92, case_r, r1=case_r * 0.97, seg=28)
        tube(case_len * 0.92, case_len, case_r * 0.97, r1=r * 1.01, seg=28)  # shoulder, crimped on the projectile
    with fin("bright"):
        cylz((0.0, 0.0, 0.0), 0.009, 0.002)                                   # primer (end face, below)
    x0 = case_len - 0.01
    body_end = x0 + proj_len - ogive
    with fin("brass"):
        tube(x0 + 0.012, x0 + 0.03, r * 1.02, seg=28)                          # driving band
    paint = "olive" if kind == "he" else "black"
    with fin(paint):
        tube(x0, body_end, r, seg=28)
        n = 7
        for i in range(n):                                                    # tangent ogive in steps
            t0, t1 = i / n, (i + 1) / n
            f = lambda t: math.sqrt(max(0.0, 1 - t * t))
            rr0, rr1 = r * f(t0) ** 0.9, r * f(t1) ** 0.9
            if kind == "he" and i == n - 2:
                break
            tube(body_end + t0 * ogive, body_end + t1 * ogive, max(rr0, 0.004), r1=max(rr1, 0.004), seg=28)
    if kind == "he":
        with fin("bright"):                                                   # point-detonating fuze
            tube(body_end + ogive * (n - 2) / n, body_end + ogive * 1.08, r * 0.42, r1=r * 0.12, seg=20)
        with fin("white"):
            tube(body_end - 0.04, body_end - 0.025, r * 1.003, seg=28)        # stencil band
    else:
        with fin("black"):
            tube(body_end + ogive * 0.95, body_end + ogive * 1.25, r * 0.3, r1=r * 0.05, seg=20)   # ballistic cap tip
        with fin("white"):
            tube(body_end - 0.03, body_end - 0.018, r * 1.003, seg=28)


def stand_up():
    turn_all(Matrix.Rotation(math.pi / 2, 4, "Z"))                            # x -> y: the round stands on its base


def artillery_shells():
    """105 mm M1 HE round for the M2A1 howitzer: 0.79 m overall, 0.37 m case"""
    round_(0.373, 0.0595, 0.066, 0.43, 0.105, 0.18, "he")
    stand_up()


def ap_shells():
    """75 mm APC M61 round: 0.68 m overall, black projectile with a ballistic cap"""
    round_(0.35, 0.0445, 0.05, 0.36, 0.075, 0.12, "ap")
    stand_up()


def shell_casings():
    """an empty 105 mm case, mouth open"""
    with fin("brass"):
        tube(0.0, 0.006, 0.066, seg=28, bevel=0.001)
        tube(0.006, 0.373, 0.0595, r1=0.057, seg=28, hollow=0.054)
    with fin("bright"):
        cylz((0.0, 0.0, 0.0), 0.009, 0.002)
    stand_up()


def explosives():
    """the German 3 kg box charge (Sprengbüchse 24-style): a steel box of cast TNT with a carrying handle and
    three threaded fuze wells in the top, 200 x 100 x 75 mm"""
    with fin("fieldgrey"):
        box((0, 0.0375, 0), (0.2, 0.075, 0.1), bevel=0.004)
        box((0, 0.0755, 0), (0.205, 0.004, 0.105), bevel=0.001)               # lid seam
        for x in (-0.07, 0.07):
            box((x, 0.088, 0), (0.008, 0.026, 0.012), bevel=0.001)
        box((0, 0.1, 0), (0.15, 0.008, 0.014), bevel=0.003)                   # handle
    with fin("brass"):
        for x in (-0.035, 0.0, 0.035):
            cyly((x, 0.078, 0.025), 0.009, 0.006)                            # fuze wells
    with fin("white"):
        box((0, 0.04, 0.0505), (0.11, 0.025, 0.001), bevel=0.0)


def medical_supplies():
    """a medical chest: pine box with corner irons, rope handles and a white-painted lid panel, 450 x 280 x 300 mm
    (no red cross: the emblem is protected, as games are asked not to use it)"""
    L, H, W = 0.45, 0.28, 0.3
    with fin("pine"):
        box((0, H / 2, 0), (L, H - 0.03, W), bevel=0.004)
        box((0, H - 0.012, 0), (L + 0.008, 0.028, W + 0.008), bevel=0.003)   # lid
        for zs in (1, -1):
            box((0, H * 0.3, zs * (W / 2 + 0.003)), (L - 0.02, 0.03, 0.006), bevel=0.002)   # battens
    with fin("park"):
        for xs in (1, -1):
            for zs in (1, -1):
                box((xs * (L / 2 - 0.012), H / 2, zs * (W / 2 - 0.012)), (0.03, H - 0.02, 0.03), bevel=0.002)
        box((L / 2 + 0.006, H - 0.04, 0), (0.008, 0.05, 0.04), bevel=0.001)  # hasp
    with fin("canvas"):
        for xs in (1, -1):                                                    # rope handles in wooden cleats
            rod((xs * (L / 2 + 0.004), H * 0.62, -0.07), (xs * (L / 2 + 0.03), H * 0.6, 0.0), 0.007)
            rod((xs * (L / 2 + 0.03), H * 0.6, 0.0), (xs * (L / 2 + 0.004), H * 0.62, 0.07), 0.007)
    with fin("white"):
        box((0, H + 0.0025, 0), (0.22, 0.002, 0.16), bevel=0.0)
        for zs in (1, -1):
            box((0, H * 0.62, zs * (W / 2 + 0.0015)), (0.16, 0.1, 0.002), bevel=0.0)


def radio_set():
    """a portable field radio in its steel case (Torn.Fu / SCR-284 class): case with the front panel open,
    dials and switches, the handset on its cord, a whip aerial in its base; 330 x 400 x 200 mm"""
    L, H, W = 0.33, 0.4, 0.2
    with fin("fieldgrey"):
        box((0, H / 2, 0), (L, H, W), bevel=0.006)
        box((0, H / 2, W / 2 + 0.002), (L - 0.03, H - 0.03, 0.004), bevel=0.001)          # front panel
        for x in (-0.12, 0.12):
            box((x, H + 0.012, 0), (0.02, 0.024, 0.02), bevel=0.002)
        box((0, H + 0.026, 0), (0.26, 0.012, 0.022), bevel=0.004)                         # handle
    with fin("black"):
        for (x, y, r) in ((-0.08, 0.28, 0.032), (0.06, 0.28, 0.024), (-0.08, 0.14, 0.02), (0.02, 0.14, 0.02)):
            cylz((x, y, W / 2 + 0.012), r, 0.02, seg=18)                                  # dials
        box((0.1, 0.13, W / 2 + 0.008), (0.06, 0.06, 0.008), bevel=0.002)                # meter
        for x in (0.06, 0.085, 0.11):
            box((x, 0.2, W / 2 + 0.01), (0.006, 0.02, 0.012), bevel=0.001)               # toggle switches
        # handset hanging on the side
        tube(-0.06, 0.06, 0.012, y=0.3, z=-W / 2 - 0.02, seg=12)
        cyly((-0.07, 0.29, -W / 2 - 0.02), 0.022, 0.02)
        cyly((0.07, 0.29, -W / 2 - 0.02), 0.02, 0.02)
        rod((0.0, 0.29, -W / 2 - 0.02), (0.1, 0.06, -W / 2 - 0.01), 0.004)               # cord
        cyly((L / 2 - 0.04, H + 0.03, -0.05), 0.016, 0.06)                              # aerial base
    with fin("park"):
        cyly((L / 2 - 0.04, H + 0.21, -0.05), 0.004, 0.3, r2=0.0025)                    # whip aerial, the first section


# ------------------------------------------------------------------------------------------------ components

def tyres():
    """a 7.50-20 lorry tyre on its steel wheel: 0.95 m across, 0.2 m wide, cross-bar tread"""
    R, w = 0.475, 0.2
    with fin("rubber"):
        torus_x(0.0, 0.0, 0.0, R - 0.085, 0.085, seg=48, rseg=12)
        n = 36
        for i in range(n):
            a = TAU * i / n
            for s in (1, -1):
                box((s * 0.05, (R - 0.006) * math.cos(a), (R - 0.006) * math.sin(a)), (0.085, 0.024, 0.045),
                    bevel=0.004, rx=a)
    with fin("olive"):
        tube(-0.07, 0.07, R - 0.15, seg=40)                                   # wheel rim
        tube(0.02, 0.08, 0.22, seg=32, r1=0.13)                               # dished centre
    with fin("park"):
        tube(0.07, 0.09, 0.08, seg=24)                                        # hub
        for i in range(8):
            a = TAU * i / 8
            tube(0.08, 0.1, 0.012, y=0.11 * math.cos(a), z=0.11 * math.sin(a), seg=6)   # wheel nuts
    turn_all(Matrix.Translation((0, R, 0)) @ Matrix.Rotation(math.pi / 2, 4, "Y"))      # stand it on its tread


def engine():
    """a six-cylinder side-valve lorry engine (Opel / Ford / ZIS class): block and head, sump, manifolds,
    carburettor, fan and belt, flywheel housing; 0.95 m long, 0.75 m high"""
    with fin("olive"):
        box((0.0, 0.42, 0), (0.78, 0.36, 0.3), bevel=0.012)                   # block
        box((0.0, 0.64, 0), (0.76, 0.08, 0.26), bevel=0.01)                   # head
        box((0.0, 0.2, 0), (0.7, 0.16, 0.26), bevel=0.02)                     # sump
        box((0.0, 0.11, 0), (0.5, 0.06, 0.2), bevel=0.02)
        tube(-0.5, -0.39, 0.27, y=0.36, seg=36)                               # bell housing
        box((0.0, 0.72, 0), (0.6, 0.04, 0.12), bevel=0.008)                   # valve/head cover ribs
    with fin("black"):
        for i in range(6):                                                    # exhaust ports and manifold
            x = -0.3 + i * 0.12
            box((x, 0.5, -0.17), (0.05, 0.05, 0.04), bevel=0.005)
        tube(-0.36, 0.36, 0.035, y=0.5, z=-0.2, seg=14)
        cyly((-0.36, 0.38, -0.2), 0.035, 0.24)                                 # downpipe
    with fin("park"):
        tube(0.39, 0.46, 0.07, y=0.42, seg=20)                                # crank pulley
        tube(0.39, 0.42, 0.09, y=0.6, seg=20)                                 # water pump / fan hub
        for a in (0.0, math.pi / 2, math.pi, 3 * math.pi / 2):
            box((0.43, 0.6 + 0.12 * math.cos(a), 0.12 * math.sin(a)), (0.01, 0.2 if a in (0.0, math.pi) else 0.06,
                0.06 if a in (0.0, math.pi) else 0.2), bevel=0.004)          # fan blades
        cyly((0.1, 0.74, 0.16), 0.04, 0.12)                                   # carburettor / air horn
        tube(0.1, 0.3, 0.02, y=0.66, z=0.16, seg=10)
    with fin("rubber"):
        box((0.43, 0.51, 0.0), (0.012, 0.22, 0.03), bevel=0.004)              # fan belt
        for zs in (1, -1):
            cylz((0.33, 0.12, zs * 0.17), 0.04, 0.03)                         # engine mounts


def aero_engine():
    """a nine-cylinder air-cooled radial (Wright Cyclone / Bristol Pegasus / Shvetsov class): finned cylinders
    round the crankcase, pushrod tubes, the reduction-gear nose and propeller shaft; 1.4 m across"""
    R0 = 0.28
    with fin("black"):
        tube(-0.12, 0.12, R0, seg=36)                                         # crankcase
        tube(0.12, 0.3, R0 * 0.8, r1=R0 * 0.45, seg=32)                       # nose case
        tube(-0.36, -0.12, R0 * 0.85, r1=R0 * 0.95, seg=32)                   # accessory case
    with fin("park"):
        tube(0.3, 0.42, 0.06, seg=16)                                          # splined propeller shaft
    for i in range(9):
        a = TAU * i / 9
        parts = []
        with fin("black"):
            parts.append(tube(R0 - 0.02, R0 + 0.28, 0.075, seg=18))           # barrel
            for k in range(9):                                               # cooling fins
                parts.append(tube(R0 + 0.03 + k * 0.026, R0 + 0.038 + k * 0.026, 0.1, seg=18))
        with fin("park"):
            parts.append(tube(R0 + 0.27, R0 + 0.42, 0.085, r1=0.06, seg=18))  # head
            parts.append(box((R0 + 0.36, 0.0, 0.05), (0.08, 0.05, 0.05), bevel=0.006))   # rocker box
            parts.append(tube(R0 + 0.0, R0 + 0.34, 0.009, z=0.075, y=0.04, seg=8))         # pushrod tube
        m = Matrix.Rotation(a, 4, "X") @ Matrix.Rotation(math.pi / 2, 4, "Z")
        for o in parts:
            placed(o, Matrix.Translation((0.0, 0.0, 0.0)) @ m)
    with fin("park"):
        torus_x(-0.13, 0.0, 0.0, R0 + 0.18, 0.035, seg=40, rseg=8)             # exhaust collector ring behind the cylinders
    turn_all(Matrix.Translation((0, R0 + 0.45, 0)))


def gun_barrel():
    """a 75 mm field gun barrel with its breech ring: 2.7 m"""
    with fin("blued"):
        box((-0.12, 0.0, 0.0), (0.26, 0.2, 0.2), bevel=0.012)                 # breech ring
        tube(0.0, 0.7, 0.07, r1=0.062, seg=28)
        tube(0.7, 2.55, 0.062, r1=0.05, seg=28, hollow=0.0375)
        tube(2.47, 2.55, 0.058, seg=28)                                        # muzzle swell
        box((-0.26, 0.0, 0.07), (0.05, 0.04, 0.03), bevel=0.003)              # breech lever
    with fin("bright"):
        tube(0.35, 0.42, 0.075, seg=28)                                        # clip band
    turn_all(Matrix.Translation((-1.15, 0.1, 0.0)))


def armour_plate():
    """a rolled homogeneous armour plate, 50 mm, flame-cut to size with two lifting eyes: 1.0 x 0.6 m"""
    with fin("park"):
        prism([(-0.5, 0.0), (0.5, 0.0), (0.5, 0.05), (-0.5, 0.05)], -0.3, 0.3, bevel=0.004)
        for x in (-0.3, 0.3):
            torus_x(x, 0.055, 0.0, 0.03, 0.009, a0=-90, a1=90, seg=12, rseg=6)
    with fin("white"):
        box((-0.25, 0.0505, 0.15), (0.2, 0.001, 0.06), bevel=0.0)             # heat-lot stencil
        box((0.32, 0.0505, -0.18), (0.1, 0.001, 0.04), bevel=0.0)


# ------------------------------------------------------------------------------------------------ aerial bombs

def bomb(L, D, nose, tail_len, fin_span, ring=True, paint="olive", band="white", lugs=True):
    """a general-purpose bomb lying along x (nose +x): body, tapered tail cone, box fin assembly"""
    r = D / 2
    x_tail = -L / 2 + tail_len
    with fin(paint):
        n = 6
        x_nose = L / 2 - nose
        tube(x_tail, x_nose, r, seg=32)
        for i in range(n):
            t0, t1 = i / n, (i + 1) / n
            f = lambda t: math.sqrt(max(0.0, 1 - t * t))
            tube(x_nose + t0 * nose, x_nose + t1 * nose, max(r * f(t0) ** 0.8, 0.01), r1=max(r * f(t1) ** 0.8, 0.01), seg=32)
        tube(-L / 2 + tail_len * 0.25, x_tail, r * 0.35, r1=r, seg=32)        # tail cone
        for k in range(4):                                                   # four fins
            a = TAU * k / 4 + TAU / 8
            o = box((0.0, 0.0, 0.0), (1.0, 1.0, 1.0), bevel=0.0)
            o.matrix_world = Matrix.Translation((-L / 2 + tail_len * 0.55, 0, 0)) @ Matrix.Rotation(-a, 4, "X") @ \
                Matrix.Translation((0, 0, fin_span / 4)) @ Matrix.Diagonal((tail_len * 0.75, 0.004, fin_span / 2, 1))
        if ring:                                                             # the box/strut ring round the fins
            tube(-L / 2 + tail_len * 0.2, -L / 2 + tail_len * 0.45, fin_span / 2 * 0.72, seg=24, hollow=fin_span / 2 * 0.7)
    bpy.context.view_layer.update()
    with fin(band):
        tube(L / 2 - nose - 0.06, L / 2 - nose - 0.04, r * 1.004, seg=32)     # colour band
        tube(x_tail + 0.05, x_tail + 0.07, r * 1.004, seg=32)
    with fin("bright"):
        tube(L / 2 - 0.005, L / 2 + 0.03, r * 0.12, seg=14)                   # nose fuze
    if lugs:
        with fin("park"):
            for x in (-0.18 * L / 1.1, 0.18 * L / 1.1):
                box((x, r + 0.012, 0), (0.03, 0.025, 0.01), bevel=0.002)      # suspension lugs
    turn_all(Matrix.Translation((0, max(r, fin_span / 2 * 0.72) + 0.01, 0)))


def aerial_bombs():
    """SC 50: 50 kg general-purpose bomb, 1.09 m, 200 mm"""
    bomb(1.09, 0.2, 0.2, 0.4, 0.28, ring=False, paint="fieldgrey", band="red")


def bomb_500kg():
    """SC 500: 2.0 m, 470 mm, box fins"""
    bomb(2.0, 0.47, 0.45, 0.8, 0.64, ring=True, paint="fieldgrey", band="red")


def bomb_1000lb():
    """AN-M65 1000 lb general-purpose bomb: 1.75 m, 480 mm"""
    bomb(1.75, 0.48, 0.42, 0.65, 0.66, ring=True, paint="olive", band="white")


def bomb_2000lb():
    """AN-M66 2000 lb general-purpose bomb: 2.3 m, 590 mm"""
    bomb(2.3, 0.59, 0.5, 0.85, 0.8, ring=True, paint="olive", band="white")


# ------------------------------------------------------------------------------------------------ hand grenades

def lathe(profile, seg=20, x=0.0, z=0.0, ribs=0, rib_depth=0.0):
    """a round body turned about the upright axis: profile [(radius, y)] bottom to top; ribs cut it into segments
    (the pineapple and the Mills bomb) by pulling the surface in along the rib lines"""
    rings = []
    for r, y in profile:
        ring = []
        for i in range(seg):
            a = TAU * i / seg
            rr = r
            if ribs and rib_depth and i % (seg // ribs) == 0:
                rr = r - rib_depth
            ring.append((x + rr * math.cos(a), y, z + rr * math.sin(a)))
        rings.append(ring)
    return G.loft(rings)


def lever(y0, y1, r, colour="olive"):
    """the striker lever (spoon) down one side, and the pin's ring"""
    with fin(colour):
        box((r + 0.004, (y0 + y1) / 2, 0), (0.004, y1 - y0, 0.016), bevel=0.001)
    with fin("bright"):
        cylz((0, y1 - 0.004, -0.018), 0.011, 0.002, seg=16)        # the pull ring


def fuze_head(y, r=0.009, h=0.022, colour="olive"):
    with fin(colour):
        cyly((0, y + h / 2, 0), r, h, seg=14)


def grenade_stick():
    """Stielhandgranate 24: a can-shaped head on a long wooden handle with a screw cap at the end"""
    with fin("fieldgrey"):
        cyly((0, 0.3275, 0), 0.035, 0.075, seg=24, bevel=0.002)
    with fin("walnut"):
        cyly((0, 0.145, 0), 0.0125, 0.29, seg=14)
    with fin("bright"):
        cyly((0, -0.005, 0), 0.014, 0.012, seg=14)                 # the cap over the pull cord
        cyly((0, 0.292, 0), 0.016, 0.006, seg=14)                  # the ferrule under the head


def pineapple(body="olive", ribs=6, rows=(0.03, 0.045, 0.06)):
    """US Mk 2: the segmented 'pineapple', its fuze and lever on top"""
    prof = [(0.004, 0.0), (0.02, 0.006), (0.027, 0.02), (0.029, 0.045), (0.027, 0.07), (0.02, 0.084), (0.011, 0.089)]
    with fin(body):
        lathe(prof, seg=24, ribs=ribs, rib_depth=0.004)
    with fin("black"):
        for y in rows:
            cyly((0, y, 0), 0.0285, 0.0026, seg=24)
    fuze_head(0.088)
    lever(0.05, 0.11, 0.009, "olive")


def mills():
    """British No. 36 Mills bomb: an oval cast-iron body cut into squares, the lever along one side, the base plug"""
    prof = [(0.012, 0.0), (0.024, 0.008), (0.03, 0.03), (0.0305, 0.05), (0.028, 0.07), (0.02, 0.088), (0.01, 0.095)]
    with fin("olive"):
        lathe(prof, seg=24, ribs=8, rib_depth=0.004)
    with fin("black"):
        for y in (0.022, 0.04, 0.058, 0.076):
            cyly((0, y, 0), 0.0302, 0.0026, seg=24)
    with fin("red"):
        cyly((0, 0.05, 0), 0.031, 0.004, seg=24)                   # the filled band
    with fin("brass"):
        cyly((0, -0.003, 0), 0.012, 0.008, seg=14)                 # the base plug
    lever(0.01, 0.1, 0.03, "olive")


def f1():
    """Soviet F-1 / French F1: a ribbed egg with a tall fuze and lever"""
    prof = [(0.008, 0.0), (0.02, 0.006), (0.027, 0.022), (0.0275, 0.045), (0.023, 0.065), (0.014, 0.076), (0.009, 0.078)]
    with fin("olive"):
        lathe(prof, seg=24, ribs=8, rib_depth=0.0035)
    with fin("black"):
        for y in (0.02, 0.036, 0.052):
            cyly((0, y, 0), 0.0275, 0.0026, seg=24)
    fuze_head(0.078, 0.008, 0.03, "bright")
    lever(0.045, 0.106, 0.008, "bright")


def srcm():
    """Italian SRCM Mod. 35: the small red 'red devil', a rounded can with its safety cap and strap"""
    with fin("red"):
        lathe([(0.004, 0.0), (0.02, 0.004), (0.0255, 0.015), (0.0255, 0.05), (0.022, 0.06), (0.014, 0.064)], seg=22)
    with fin("bright"):
        cyly((0, 0.07, 0), 0.016, 0.014, seg=18)                   # the safety cap
    with fin("leather"):
        box((0.0, 0.04, -0.026), (0.012, 0.05, 0.003), bevel=0.0005)  # the safety strap


def type97():
    """Japanese Type 97: a short ribbed cylinder with the striker cap on top"""
    with fin("black"):
        lathe([(0.004, 0.0), (0.024, 0.003), (0.025, 0.01), (0.025, 0.06), (0.022, 0.066), (0.01, 0.068)], seg=22,
              ribs=11, rib_depth=0.003)
    with fin("black"):
        for y in (0.02, 0.035, 0.05):
            cyly((0, y, 0), 0.0255, 0.0026, seg=22)
    with fin("brass"):
        cyly((0, 0.08, 0), 0.009, 0.026, seg=14)


def hand_grenade_stick(): grenade_stick()
def hand_grenade_mk2(): pineapple()
def hand_grenade_mills(): mills()
def hand_grenade_f1(): f1()
def hand_grenade_srcm(): srcm()
def hand_grenade_type97(): type97()
hand_grenade_stick.__doc__ = "Stielhandgranate 24"
hand_grenade_mk2.__doc__ = "Mk 2 fragmentation grenade"
hand_grenade_mills.__doc__ = "No. 36 Mills bomb"
hand_grenade_f1.__doc__ = "F-1 grenade"
hand_grenade_srcm.__doc__ = "SRCM Mod. 35"
hand_grenade_type97.__doc__ = "Type 97 grenade"


PROPS = {f.__name__: f for f in (fuel, small_arms_ammo, artillery_shells, ap_shells, shell_casings, explosives,
                                 medical_supplies, radio_set, tyres, engine, aero_engine, gun_barrel, armour_plate,
                                 aerial_bombs, bomb_500kg, bomb_1000lb, bomb_2000lb, hand_grenade_stick,
                                 hand_grenade_mk2, hand_grenade_mills, hand_grenade_f1, hand_grenade_srcm, hand_grenade_type97)}


def export(name, fn):
    G.reset()
    fn()
    bpy.context.view_layer.update()
    quads = G.quads_of_scene()
    xs = [q["v"][i] for q in quads for i in range(0, 12, 3)]
    ys = [q["v"][i] for q in quads for i in range(1, 12, 3)]
    zs = [q["v"][i] for q in quads for i in range(2, 12, 3)]
    lo, hi = [min(xs), min(ys), min(zs)], [max(xs), max(ys), max(zs)]
    meta = {"name": "item_" + name, "label": (fn.__doc__ or name).strip().split("\n")[0], "length": round(hi[0] - lo[0], 3),
            "quads": quads, "prop": {"min": [round(v, 4) for v in lo], "max": [round(v, 4) for v in hi]}}
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, "item_" + name + ".json"), "w") as fh:
        json.dump(meta, fh, separators=(",", ":"))
    print("wrote", name, len(quads), "faces", [round(b - a, 3) for a, b in zip(lo, hi)])


if __name__ == "__main__":
    for nm, f in PROPS.items():
        if ONLY and nm not in ONLY:
            continue
        try:
            export(nm, f)
        except Exception as e:
            import traceback; traceback.print_exc()
            print("FAILED", nm, e)

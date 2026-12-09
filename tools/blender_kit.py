"""Hand-built division kit for the slots no pack model covers: light/heavy tanks, tank destroyers and SPAA
for Japan and Sweden, a French SPAA, every motorcycle, towed AT/AA/field guns, machine guns and mortars.
Same helpers and output as tools/blender_model.py (x forward, y up, z sideways, metres):

    blender -b --factory-startup -P tools/blender_kit.py -- <out dir> [names...]
"""
import math, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy  # noqa: E402
from mathutils import Vector  # noqa: E402
from blender_model import (PARTS, part, box, cyl, revolve, hull, loft, wheel, lamp, mg, seat, jerrycan, fender,  # noqa: E402
                           track_unit, tub, export, export_parts, fin)

TAU = math.pi * 2


def rod(a, b, r, seg=8):
    """a round bar from point a to point b"""
    a, b = Vector(a), Vector(b)
    d = b - a
    cyl((a + b) / 2, r, d.length, tuple(d.normalized()), seg=seg)


def spoked(c, r, w, n=12, tyre="tyre_band", spokes="spokes"):
    """a spoked wheel: the tyre band (steel on artillery wheels, rubber on light mounts) round spokes and felloe"""
    x, y, z = c
    with fin(tyre):
        revolve([(r - 0.045, -w / 2), (r, -w / 2), (r, w / 2), (r - 0.045, w / 2)], c, "z", seg=28)
    with fin(spokes):
        revolve([(r - 0.085, -w * 0.35), (r - 0.04, -w * 0.35), (r - 0.04, w * 0.35), (r - 0.085, w * 0.35)], c, "z", seg=28)
        for k in range(n):
            t = TAU * k / n
            box((x + r * 0.55 * math.cos(t), y + r * 0.55 * math.sin(t), z), (r * 0.78, 0.03, 0.03), 0.0, rz=t)
    with fin("hub"):
        cyl(c, r * 0.17, w * 1.5, "z", seg=12)


def deg(a):
    return math.radians(a)


# ---------------------------------------------------------------- towed guns (static meshes, muzzle +x)

def towed_gun(cal, L, wr=0.45, ww=0.16, spokes=False, track=0.8, shield=(1.2, 0.85), slope=0.15, trail=2.4, split=True,
              spread=0.42, brake=False, recoil=(0.08, 1.0), breech=0.35, elev=4.0, flap=True, axle_h=None, sight=True):
    ay = wr if axle_h is None else axle_h
    for sg in (1, -1):
        if spokes:
            spoked((0, ay, sg * track), wr, ww)
        else:
            wheel((0, ay, sg * track), wr, ww, out=sg, lugs=0)
    cyl((0, ay, 0), 0.05, track * 2 - ww, "z", seg=10)                    # axle
    box((-0.05, ay + 0.12, 0), (0.55, 0.2, 0.4), 0.02)                    # saddle
    gy = ay + 0.32 + cal * 2
    e = deg(elev)
    d = Vector((math.cos(e), math.sin(e), 0))
    o = Vector((0.0, gy, 0.0))
    for z in (0.17, -0.17):
        box((0.0, ay + 0.26, z), (0.22, 0.3, 0.04), 0.01)                  # trunnion cheeks
    cyl(o + d * (recoil[1] / 2 - 0.25), recoil[0], recoil[1], tuple(d), seg=14)   # cradle and recoil cylinder
    cyl(o + d * (recoil[1] / 2 - 0.25) - Vector((0, recoil[0] * 1.2, 0)), recoil[0] * 0.6, recoil[1] * 0.9, tuple(d), seg=10)
    with fin("breech"):
        box(o - d * (0.25 + breech / 2), (breech, cal * 4.5 + 0.06, cal * 4.5 + 0.06), 0.012, rz=e)   # breech ring
        box(o - d * (0.3 + breech) + Vector((0, 0.0, 0.08)), (0.06, 0.05, 0.12), 0.006, rz=e)        # breech handle
    cyl(o + d * (L / 2), cal * 0.85, L, tuple(d), seg=12)                   # barrel
    cyl(o + d * (L * 0.18), cal * 1.25, L * 0.3, tuple(d), seg=12)         # reinforce
    if brake:
        m = o + d * (L + 0.06)
        cyl(m, cal * 1.7, cal * 4.0, tuple(d), seg=12)
        for sg in (1, -1):
            box(m + Vector((0, 0, sg * cal * 1.6)), (cal * 2.6, cal * 1.6, 0.012), 0.0, rz=e)
    else:
        cyl(o + d * (L - 0.03), cal * 1.05, 0.08, tuple(d), seg=12)        # muzzle swell
    if shield:
        sw, sh = shield
        box((0.32, ay + 0.08 + sh * 0.5, 0), (0.025, sh, sw), 0.006, rz=slope)
        for sg in (1, -1):
            box((0.28, ay + 0.08 + sh * 0.5, sg * (sw / 2 + 0.06)), (0.025, sh * 0.9, 0.14), 0.006, rz=slope, ry=sg * 0.35)
        box((0.34, gy, 0.0), (0.05, cal * 3, cal * 3), 0.0)                # barrel port
        if flap:
            box((0.36, ay - 0.15, 0), (0.025, 0.32, sw * 0.7), 0.006, rz=-0.1)
    if sight:
        with fin("optic"):
            box((-0.15, gy + 0.12, 0.2), (0.2, 0.09, 0.05), 0.008)
            cyl((-0.25, gy + 0.12, 0.2), 0.03, 0.08, "x", seg=8)
        cyl((-0.1, gy - 0.1, 0.3), 0.09, 0.02, "z", seg=14)                # elevating handwheel
    if split:
        for sg in (1, -1):
            a = Vector((-0.2, ay + 0.05, sg * 0.14))
            b = Vector((-0.2 - trail * math.cos(spread), 0.1, sg * (0.14 + trail * math.sin(spread))))
            mid = (a + b) / 2
            box(mid, (trail, 0.14, 0.12), 0.012, rz=math.atan2(a.y - b.y, trail), ry=sg * spread)
            box((b.x - 0.05, 0.12, b.z), (0.07, 0.26, 0.3), 0.008, ry=sg * spread)    # spade
            box((b.x + 0.25, 0.25, b.z - sg * 0.03), (0.04, 0.12, 0.04), 0.004, ry=sg * spread)   # handspike bracket
    else:
        a = Vector((-0.2, ay + 0.05, 0.0)); b = Vector((-0.2 - trail, 0.12, 0.0))
        box((a + b) / 2, (trail, 0.2, 0.2), 0.015, rz=math.atan2(a.y - b.y, trail))
        box((b.x - 0.05, 0.14, 0.0), (0.08, 0.3, 0.45), 0.008)
        cyl((b.x + 0.3, 0.3, 0.0), 0.02, 0.55, "z", seg=8)
    jerrycan_box((-0.9, 0.12, -0.75))


def jerrycan_box(c):
    """an ammunition crate beside the gun"""
    with fin("crate"):
        box(c, (0.55, 0.22, 0.3), 0.012)
        box((c[0], c[1] + 0.12, c[2]), (0.5, 0.03, 0.26), 0.006)
    with fin("black"):
        for sg in (1, -1):
            box((c[0] + sg * 0.29, c[1] + 0.03, c[2]), (0.03, 0.04, 0.1), 0.004)


def atgun_french():
    """Canon de 47 mm SA mle 1937 (Puteaux): long barrel, split trails, tall angled shield"""
    towed_gun(0.047, 2.5, wr=0.42, ww=0.15, track=0.72, shield=(1.1, 0.75), trail=2.3, brake=True, recoil=(0.07, 1.1), elev=3)


def atgun_east_asian():
    """Type 1 47 mm anti-tank gun"""
    towed_gun(0.047, 2.5, wr=0.4, ww=0.16, track=0.7, shield=(1.0, 0.65), slope=0.1, trail=2.1, recoil=(0.07, 1.0), elev=2)


def atgun_nordic():
    """Bofors 37 mm pansarvärnskanon m/34: spoked wheels, low shield with a turned-back top"""
    towed_gun(0.037, 1.65, wr=0.38, ww=0.09, spokes=True, track=0.62, shield=(0.95, 0.6), trail=1.9, recoil=(0.055, 0.8),
              breech=0.28, elev=3)
    box((0.29, 0.38 + 0.08 + 0.6, 0.0), (0.12, 0.025, 0.95), 0.006, rz=-0.6)


def fgun_french():
    """Canon de 75 mle 1897: wooden spoked wheels, single pole trail, the big recoil cylinder under the barrel"""
    towed_gun(0.075, 2.7, wr=0.64, ww=0.08, spokes=True, track=0.72, shield=(1.4, 0.8), slope=0.08, trail=2.6, split=False,
              recoil=(0.12, 1.6), breech=0.32, elev=6)


def fgun_mediterranean():
    """Obice da 75/18 mod. 35: short howitzer, split trails, pneumatic tyres"""
    towed_gun(0.075, 1.4, wr=0.46, ww=0.2, track=0.75, shield=(1.25, 0.7), trail=2.4, recoil=(0.1, 1.1), breech=0.32, elev=12)


def fgun_anglo_american():
    """105 mm howitzer M2A1: split trails, big pneumatic tyres, recoil sleeve under the tube"""
    towed_gun(0.105, 2.55, wr=0.52, ww=0.26, track=0.95, shield=(1.5, 0.6), slope=0.2, trail=3.0, spread=0.38,
              recoil=(0.14, 1.3), breech=0.4, elev=10)


def fgun_east_asian():
    """Type 90 75 mm field gun: spoked wheels, split trails, muzzle brake"""
    towed_gun(0.075, 2.9, wr=0.6, ww=0.1, spokes=True, track=0.8, shield=(1.3, 0.75), trail=2.9, recoil=(0.1, 1.4), brake=True,
              breech=0.34, elev=8)


def fgun_nordic():
    """7,5 cm kanon m/02-33: spoked wheels, box trail, modernised shield"""
    towed_gun(0.075, 2.3, wr=0.62, ww=0.09, spokes=True, track=0.75, shield=(1.3, 0.8), trail=2.6, split=False,
              recoil=(0.1, 1.3), breech=0.3, elev=6)


# ---------------------------------------------------------------- autocannon mounts (pedestal, gun forward of +0.14)

def autocannon(P, F, L, cal=0.02, mag="top", shield=None, seats=True, elev=0.0, ring_sight=True, flash=True):
    """pedestal mount at (P, F): the traversing part below, everything from x = P + 0.14 forward elevates"""
    cyl((P, F + 0.2, 0), 0.22, 0.4, "y", seg=16, r2=0.11)
    cyl((P, F + 0.43, 0), 0.28, 0.05, "y", seg=20)
    box((P, F + 0.62, 0), (0.24, 0.26, 0.34), 0.015)
    if seats:
        for z in (0.36, -0.36):
            box((P - 0.2, F + 0.55, z), (0.26, 0.05, 0.2), 0.01)
            box((P - 0.08, F + 0.5, z * 0.7), (0.05, 0.12, 0.2), 0.008)
            with fin("black"):
                cyl((P + 0.02, F + 0.7, z * 0.55), 0.08, 0.02, "z", seg=12)    # handwheels
    e = deg(elev)
    d = Vector((math.cos(e), math.sin(e), 0))
    o = Vector((P + 0.16, F + 0.76, 0))
    if shield:
        box(o + Vector((0.03, -0.02, 0)), (0.03, shield[1], shield[0]), 0.008)
    with fin("gunmetal"):
        box(o + d * 0.3, (0.56, 0.17, 0.13), 0.012, rz=e)                     # receiver
        if mag == "top":
            box(o + d * 0.3 + Vector((0, 0.16, 0)), (0.22, 0.16, 0.08), 0.008, rz=e)
        else:
            box(o + d * 0.25 + Vector((0, 0.0, 0.12)), (0.36, 0.03, 0.12), 0.004, rz=e)
        cyl(o + d * 0.72, 0.05, 0.3, tuple(d), seg=12)
        cyl(o + d * (0.6 + L / 2), cal * 1.3, L, tuple(d), seg=10)
        if flash:
            cyl(o + d * (0.6 + L), cal * 2.0, 0.12, tuple(d), seg=10)
    if ring_sight:
      with fin("black"):
        cyl(o + d * 0.55 + Vector((0, 0.17, -0.14)), 0.01, 0.16, "y", seg=6)
        revolve([(0.1, -0.005), (0.11, -0.005), (0.11, 0.005), (0.1, 0.005)], o + d * 0.55 + Vector((0, 0.3, -0.14)), tuple(d), seg=18)


def bofors(P, F, elev=25.0, seats=True):
    """Bofors 40 mm L/60: the upper carriage and the elevating mass, loading frame on the breech"""
    for z in (0.32, -0.32):
        box((P, F + 0.45, z), (0.6, 0.7, 0.04), 0.01)                       # side frames
    cyl((P, F + 0.05, 0), 0.5, 0.08, "y", seg=24)
    if seats:
        for z in (0.62, -0.62):
            box((P - 0.25, F + 0.45, z), (0.3, 0.05, 0.24), 0.01)
            box((P - 0.1, F + 0.32, z * 0.8), (0.05, 0.5, 0.05), 0.006)
            cyl((P + 0.15, F + 0.6, z * 0.75), 0.12, 0.025, "z", seg=14)
            with fin("black"):
              box((P + 0.05, F + 1.0, z), (0.3, 0.025, 0.025), 0.0)          # sight arms
              revolve([(0.08, -0.004), (0.09, -0.004), (0.09, 0.004), (0.08, 0.004)], (P + 0.2, F + 1.05, z), "x", seg=16)
    e = deg(elev)
    d = Vector((math.cos(e), math.sin(e), 0))
    o = Vector((P + 0.16, F + 0.75, 0))
    box(o + d * 0.25, (0.7, 0.3, 0.22), 0.015, rz=e)                       # breech casing
    box(o + d * 0.15 + Vector((-math.sin(e) * 0.3, math.cos(e) * 0.3, 0)), (0.22, 0.35, 0.16), 0.01, rz=e)   # loading frame
    cyl(o + d * 0.85, 0.075, 0.5, tuple(d), seg=14)                         # recoil spring housing
    with fin("aa_barrel"):
        cyl(o + d * 1.85, 0.035, 2.1, tuple(d), seg=12)                         # barrel
    with fin("gunmetal"):
        cyl(o + d * 2.95, 0.06, 0.28, tuple(d), seg=12, r2=0.075)               # conical flash hider


def aagun_bofors():
    """Bofors 40 mm on its four-wheel carriage, outriggers down"""
    box((0, 0.48, 0), (3.6, 0.16, 0.9), 0.02)
    for x in (1.35, -1.35):
        for sg in (1, -1):
            wheel((x, 0.38, sg * 0.72), 0.38, 0.2, out=sg, lugs=0)
            fender(x, 0.38, 0.45, sg * 0.72, 0.24, 15, 165)
    for sg in (1, -1):
        rod((0.3, 0.45, sg * 0.45), (0.3, 0.08, sg * 1.65), 0.05)          # outriggers
        cyl((0.3, 0.04, sg * 1.68), 0.15, 0.06, "y", seg=12)
        rod((-0.3, 0.45, sg * 0.45), (-0.3, 0.08, sg * 1.65), 0.05)
        cyl((-0.3, 0.04, sg * 1.68), 0.15, 0.06, "y", seg=12)
    box((1.95, 0.42, 0), (0.4, 0.06, 0.06), 0.008)                          # tow bar
    part("turret")
    bofors(0.0, 0.56)


def aagun_east_asian():
    """Type 98 20 mm AA machine cannon: two-wheel carriage on three outrigger legs"""
    for sg in (1, -1):
        wheel((0.0, 0.42, sg * 0.75), 0.36, 0.14, out=sg, lugs=0)
    cyl((0, 0.42, 0), 0.04, 1.4, "z", seg=8)
    for a in (0, 2.2, -2.2):
        rod((0, 0.45, 0), (1.3 * math.cos(a), 0.05, 1.3 * math.sin(a)), 0.045)
        cyl((1.3 * math.cos(a), 0.03, 1.3 * math.sin(a)), 0.12, 0.05, "y", seg=10)
    part("turret")
    autocannon(0.0, 0.3, 1.3, mag="top", shield=(0.7, 0.5), elev=20)


def haa_north_african():
    """QF 3.7-inch AA gun Mk I on its four-wheel mobile carriage, deployed: side outriggers out on their jacks, levelling
    jacks down at the corners, the gun on its pedestal (from the Duxford museum gun and wartime photographs)"""
    box((0, 0.62, 0), (5.2, 0.34, 0.8), 0.03)                                # the carriage girders
    box((0, 0.86, 0), (1.9, 0.16, 1.2), 0.02)                                # the pedestal seating
    for x in (2.05, -2.05):
        for sg in (1, -1):
            wheel((x, 0.55, sg * 1.0), 0.55, 0.3, out=sg, lugs=10)
            fender(x, 0.55, 0.66, sg * 1.0, 0.36, 12, 168)
    for sg in (1, -1):                                                       # side outriggers swung out
        rod((0.25, 0.6, sg * 0.4), (0.25, 0.14, sg * 2.6), 0.07)
        rod((-0.25, 0.6, sg * 0.4), (-0.25, 0.14, sg * 2.6), 0.07)
        box((0, 0.1, sg * 2.65), (0.7, 0.08, 0.5), 0.01)                      # the foot
        cyl((0, 0.5, sg * 2.6), 0.05, 0.8, "y", seg=8)                       # its jack
    for x in (2.75, -2.75):                                                  # levelling jacks at each end
        for sg in (1, -1):
            box((x, 1.0, sg * 0.42), (0.16, 1.5, 0.16), 0.01)                # the tall jack columns
            with fin("black"):
                rod((x, 1.7, sg * 0.5), (x, 1.7, sg * 1.15), 0.035)          # their screws, handles outboard
                rod((x, 1.55, sg * 1.15), (x, 1.85, sg * 1.15), 0.02)
            cyl((x, 0.08, sg * 0.42), 0.2, 0.06, "y", seg=12)
    box((3.25, 0.55, 0), (0.6, 0.08, 0.08), 0.008)                           # draw bar
    part("turret")
    P, F = 0.0, 0.94
    cyl((P, F + 0.15, 0), 0.62, 0.3, "y", seg=24)                            # the traversing ring
    box((P - 0.15, F + 0.55, 0), (1.3, 0.5, 0.95), 0.03)                     # the upper carriage body
    for z in (0.5, -0.5):                                                    # trunnion side frames, tapering up
        box((P + 0.05, F + 0.95, z), (0.75, 1.0, 0.1), 0.015)
        box((P + 0.15, F + 1.55, z), (0.42, 0.4, 0.1), 0.012)
    for z in (0.75, -0.75):                                                  # layers' seats and handwheels
        box((P - 0.55, F + 0.75, z), (0.35, 0.06, 0.3), 0.01)
        with fin("black"):
            cyl((P - 0.15, F + 1.2, z * 0.9), 0.17, 0.03, "z", seg=16)
        box((P - 0.1, F + 1.45, z * 0.85), (0.3, 0.25, 0.12), 0.01)          # dials
    box((P - 0.9, F + 0.65, 0.7), (0.45, 0.6, 0.35), 0.015)                   # fuze setter, left rear
    e = deg(22.0)
    d = Vector((math.cos(e), math.sin(e), 0))
    up = Vector((-math.sin(e), math.cos(e), 0))
    o = Vector((P + 0.16, F + 1.65, 0))
    box(o - d * 0.35, (1.2, 0.46, 0.5), 0.02, rz=e)                          # breech ring and loading tray
    box(o + d * 0.55, (1.5, 0.4, 0.42), 0.02, rz=e)                          # cradle
    for z in (0.13, -0.13):
        cyl(o + d * 0.85 + up * 0.32 + Vector((0, 0, z)), 0.09, 1.9, tuple(d), seg=12)         # recuperator / buffer above the barrel
    with fin("aa_barrel"):
        cyl(o + d * 1.45, 0.12, 0.25, tuple(d), seg=16)                        # the collar
        cyl(o + d * 3.35, 0.085, 3.6, tuple(d), seg=16, r2=0.07)              # the barrel, 4.7 m from the breech
        cyl(o + d * 5.18, 0.08, 0.08, tuple(d), seg=16)


# ---------------------------------------------------------------- machine guns (ground mounts)

def tripod(*a, **k):
    with fin("mount"):
        _tripod(*a, **k)


def _tripod(h, spread=0.65, back=0.85, poles=False):
    head = (0, h, 0)
    cyl(head, 0.055, 0.1, "y", seg=12)
    rod(head, (spread * 0.8, 0.0, 0.0), 0.022)
    for sg in (1, -1):
        rod(head, (-back, 0.0, sg * spread), 0.022)
        box((-back - 0.03, 0.02, sg * spread), (0.12, 0.03, 0.06), 0.004)
        if poles:
            with fin("wood"):
                box((-back * 0.6, h * 0.45, sg * (spread * 0.6 + 0.12)), (0.04, 0.04, 0.4), 0.004)


def mg_body(*a, **k):
    with fin("gunmetal"):
        _mg_body(*a, **k)


def _mg_body(y, recv=0.45, water=None, air=None, fins=0, grips=True, stock=False, drum=False, strip=False, shield=None, feed_box=True):
    box((-0.05, y, 0), (recv, 0.13, 0.11), 0.012)
    x0 = -0.05 + recv / 2
    if water:
        r, l = water
        with fin("jacket"):
            cyl((x0 + l / 2, y + 0.01, 0), r, l, "x", seg=16)
            for k in range(4 if r > 0.055 else 2):
                cyl((x0 + 0.08 + k * (l - 0.16) / 3, y + 0.01, 0), r + 0.006, 0.02, "x", seg=16)
        cyl((x0 + l + 0.05, y + 0.01, 0), 0.025, 0.1, "x", seg=10)
        cyl((x0 + 0.1, y + r + 0.02, 0), 0.015, 0.04, "y", seg=6)
    if air:
        r, l = air
        cyl((x0 + l / 2, y + 0.01, 0), r, l, "x", seg=12)
        for k in range(6):
            box((x0 + 0.06 + k * l / 7, y + 0.01 + r, 0), (0.03, 0.01, 0.02), 0.0)
        cyl((x0 + l + 0.03, y + 0.01, 0), r * 0.6, 0.06, "x", seg=10)
    with fin("fins"):
        for k in range(fins):
            cyl((x0 + 0.03 + k * 0.035, y + 0.01, 0), 0.06, 0.012, "x", seg=14)
    if grips:
        with fin("grips"):
            for z in (0.04, -0.04):
                box((-0.05 - recv / 2 - 0.04, y - 0.02, z), (0.05, 0.1, 0.025), 0.006)
    if stock:
      with fin("stock"):
        loft([[(-0.05 - recv / 2, y + 0.03, 0.03), (-0.05 - recv / 2, y - 0.03, 0.03), (-0.05 - recv / 2, y - 0.03, -0.03), (-0.05 - recv / 2, y + 0.03, -0.03)],
              [(-0.5 - recv / 2, y + 0.04, 0.025), (-0.5 - recv / 2, y - 0.1, 0.025), (-0.5 - recv / 2, y - 0.1, -0.025), (-0.5 - recv / 2, y + 0.04, -0.025)]], 0.008)
        box((-0.03, y - 0.1, 0), (0.04, 0.1, 0.03), 0.006)                  # pistol grip
    if drum:
        cyl((0.0, y - 0.02, 0.12), 0.07, 0.07, "z", seg=16)
    if strip:
        with fin("brass"):
            box((-0.05, y + 0.03, 0.14), (0.3, 0.012, 0.075), 0.0)          # loaded feed strip
    if shield:
        with fin("mount"):
            box((x0 + 0.15, y - 0.05, 0), (0.025, shield[1], shield[0]), 0.006, rz=0.12)
    if feed_box:
        with fin("ammo"):
            box((-0.05, 0.11, 0.38), (0.28, 0.2, 0.12), 0.01)                   # ammunition box on the ground
            box((-0.05, 0.22, 0.38), (0.06, 0.03, 0.05), 0.0)


def mg_central_european():
    """MG 34 on the Lafette 34 tripod: air-cooled, perforated jacket, drum, butt stock"""
    tripod(0.42, 0.55, 0.9)
    with fin("mount"):
        box((-0.25, 0.42, 0), (0.5, 0.05, 0.12), 0.008)                     # cradle with the buffer
    mg_body(0.5, recv=0.32, air=(0.035, 0.55), stock=True, drum=True, grips=False)
    with fin("optic"):
        box((-0.05, 0.6, 0.0), (0.14, 0.05, 0.08), 0.006)                   # MG-Zieleinrichtung 34


def mg_eastern_european():
    """Maxim M1910 on the Sokolov mount: two small wheels, U trail, flat shield, corrugated jacket"""
    for sg in (1, -1):
        spoked((0.05, 0.2, sg * 0.25), 0.2, 0.05, n=8, tyre="mount", spokes="mount")
    with fin("mount"):
        cyl((0.05, 0.2, 0), 0.025, 0.5, "z", seg=8)
        for sg in (1, -1):
            rod((0.05, 0.22, sg * 0.15), (-0.85, 0.05, sg * 0.1), 0.025)
        rod((-0.85, 0.05, 0.12), (-0.85, 0.05, -0.12), 0.025)
        box((-0.95, 0.15, 0), (0.05, 0.2, 0.3), 0.006)
        cyl((0.0, 0.32, 0), 0.04, 0.12, "y", seg=10)
    mg_body(0.42, recv=0.42, water=(0.07, 0.55), shield=(0.5, 0.42))
    box((0.0, 0.42, 0.0), (0.03, 0.1, 0.03), 0.0)
    box((0.2, 0.58, 0.0), (0.03, 0.08, 0.04), 0.0)


def mg_vickers():
    """Vickers .303 on its tripod: water jacket with the fluted barrel casing, condenser hose and can"""
    tripod(0.48, 0.62, 0.9)
    mg_body(0.58, recv=0.42, water=(0.06, 0.6))
    with fin("rubber"):
        rod((0.35, 0.52, 0.05), (0.4, 0.05, 0.35), 0.015, seg=6)            # condenser hose
    with fin("can"):
        cyl((0.42, 0.15, 0.38), 0.1, 0.3, "y", seg=12)


def mg_anglo_american():
    """Browning M1917A1: slim water jacket, low tripod, pistol-grip traverse"""
    tripod(0.42, 0.62, 0.95)
    mg_body(0.52, recv=0.45, water=(0.05, 0.56))
    with fin("rubber"):
        rod((0.3, 0.47, 0.05), (0.35, 0.05, 0.35), 0.015, seg=6)
    with fin("can"):
        cyl((0.37, 0.15, 0.38), 0.1, 0.3, "y", seg=12)


def mg_french():
    """Hotchkiss mle 1914: air-cooled, five brass cooling discs, side strip feed, high tripod"""
    tripod(0.55, 0.55, 0.85)
    mg_body(0.65, recv=0.42, air=(0.025, 0.65), fins=5, strip=True)


def mg_mediterranean():
    """Breda mod. 37: heavy air-cooled barrel, strip feed through the side, tripod"""
    tripod(0.45, 0.6, 0.85)
    mg_body(0.55, recv=0.5, air=(0.03, 0.6), strip=True, stock=False)
    with fin("gunmetal"):
        box((-0.25, 0.6, 0.0), (0.12, 0.04, 0.06), 0.006)
    with fin("grips"):
        box((0.2, 0.63, 0.0), (0.06, 0.07, 0.04), 0.006)                    # carrying handle


def mg_east_asian():
    """Type 92 heavy MG: finned barrel, side strip feed, tripod with carrying poles"""
    tripod(0.42, 0.6, 0.85, poles=True)
    mg_body(0.52, recv=0.42, air=(0.03, 0.6), fins=12, strip=True)


# ---------------------------------------------------------------- mortars

def mortar(*a, **k):
    with fin("mount"):
        _mortar(*a, **k)


def _mortar(L=1.27, cal=0.081, plate="rect", ang=58, bipod=0.5, crate=True):
    a = deg(ang)
    d = Vector((math.cos(a), math.sin(a), 0))
    base = Vector((0.0, 0.08, 0.0))
    if plate == "rect":
        box((0, 0.03, 0), (0.55, 0.06, 0.45), 0.02)
        for z in (-0.12, 0.0, 0.12):
            box((0, 0.065, z), (0.5, 0.03, 0.025), 0.004)
        for sg in (1, -1):
            box((0, 0.06, sg * 0.24), (0.12, 0.03, 0.05), 0.004)
    else:
        revolve([(0.02, 0.0), (0.32, 0.0), (0.33, 0.04), (0.08, 0.1), (0.02, 0.1)], (0, 0.0, 0), "y", seg=24)
        for k in range(4):
            box((0, 0.05, 0), (0.6, 0.04, 0.025), 0.004, ry=k * math.pi / 4)
    with fin("tube"):
        cyl(base + d * 0.03, cal * 0.8, 0.12, tuple(d), seg=12)            # breech cap and ball
        cyl(base + d * (L / 2), cal * 0.65, L, tuple(d), seg=14)            # tube
        cyl(base + d * (L - 0.02), cal * 0.75, 0.05, tuple(d), seg=14)
    c = base + d * (L * bipod)
    cyl(c, cal * 0.85, 0.08, tuple(d), seg=14)                              # collar
    foot = Vector((c.x + 0.05, 0.02, 0))
    for sg in (1, -1):
        rod(c + Vector((0, -0.05, 0)), foot + Vector((0, 0, sg * 0.35)), 0.016)
        box(foot + Vector((0, 0, sg * 0.35)), (0.08, 0.03, 0.05), 0.004)
    rod(c + Vector((0, -0.05, 0)), Vector((c.x, c.y * 0.4, 0)), 0.02)      # elevating screw
    rod((c.x, c.y * 0.4, 0.2), (c.x, c.y * 0.4, -0.2), 0.015)               # traverse
    with fin("optic"):
        box(c + Vector((-0.05, 0.05, 0.12)), (0.1, 0.08, 0.05), 0.006)       # sight
    if crate:
        with fin("crate"):
            box((-0.6, 0.1, 0.55), (0.6, 0.2, 0.3), 0.012)
        with fin("bomb"):
            for k in range(3):
                cyl((-0.75 + k * 0.15, 0.25, 0.55), cal * 0.5, 0.32, "z", seg=10)


def mortar_central_european():
    mortar(1.14, 0.081, "rect", 60, 0.55)


def mortar_eastern_european():
    mortar(1.32, 0.082, "round", 58, 0.6)


def mortar_french():
    mortar(1.27, 0.081, "rect", 55, 0.5)


def mortar_north_african():
    mortar(1.3, 0.0762, "rect", 62, 0.5)


def mortar_mediterranean():
    mortar(1.15, 0.081, "rect", 56, 0.55)


def mortar_anglo_american():
    mortar(1.26, 0.081, "rect", 60, 0.5)


def mortar_east_asian():
    mortar(1.26, 0.081, "rect", 55, 0.6)


def mortar_nordic():
    mortar(1.2, 0.081, "round", 58, 0.55)


# ---------------------------------------------------------------- motorcycles

def moto(*a, **k):
    """motorcycles: solid paint (base), no camouflage; the parts below in their own finishes"""
    with fin("base"):
        _moto(*a, **k)


def _moto(sidecar=False, engine="boxer", sc_mg=False, scabbard=False, bags=True, r=0.33, wb=1.42, tank=(0.5, 0.18, 0.24),
          bags_fin="bags", saddle="saddle", plates=False):
    zb = -0.3 if sidecar else 0.0
    xf, xr = wb / 2, -wb / 2
    if plates:                                   # number plates: on the front mudguard (read from the sides) and the tail
        with fin("black"):
            box((xf + 0.02, 2 * r + 0.1, zb), (0.24, 0.1, 0.01), 0.0)
            box((xr - r - 0.07, r + 0.12, zb), (0.01, 0.13, 0.22), 0.0)
        with fin("plate"):
            box((xf + 0.02, 2 * r + 0.1, zb), (0.225, 0.085, 0.016), 0.0)
            box((xr - r - 0.075, r + 0.12, zb), (0.012, 0.115, 0.205), 0.0)
        with fin("base"):
            box((xr - r - 0.03, r + 0.06, zb), (0.08, 0.02, 0.06), 0.0)       # plate bracket
    for x in (xf, xr):
        wheel((x, r, zb), r, 0.11, lugs=0, hub=0.3)
        fender(x, r, r + 0.05, zb, 0.15, 25 if x > 0 else 10, 165 if x > 0 else 175)
    head = Vector((xf - 0.22, 0.98, zb))
    for z in (0.07, -0.07):
        rod((xf, r, zb + z), head + Vector((0, -0.05, z)), 0.022)           # fork legs
    cyl(head, 0.04, 0.14, (-0.3, 1, 0), seg=10)
    with fin("bars"):
        box(head + Vector((0.0, 0.12, 0)), (0.04, 0.03, 0.68), 0.006)      # handlebars
    with fin("rubber"):
        for z in (0.33, -0.33):
            cyl(head + Vector((0, 0.12, z)), 0.022, 0.1, "z", seg=8)
    lamp(head + Vector((0.12, -0.03, 0)), 0.09, (1, 0, 0))
    tx, ty, tw = tank
    box((0.12, 0.84, zb), (tx, ty, tw), 0.06)                               # fuel tank
    cyl((0.12, 0.94, zb), 0.03, 0.03, "y", seg=8)
    rod(head + Vector((-0.05, -0.08, 0)), (xr + 0.25, 0.62, zb), 0.025)    # frame
    rod(head + Vector((-0.02, -0.14, 0)), (0.0, 0.32, zb), 0.025)
    rod((0.0, 0.3, zb), (xr, r, zb), 0.022)
    rod((-0.3, 0.75, zb), (xr, r, zb), 0.02)
    with fin("engine"):
        _engine(engine, zb, xr)
    _rest(sidecar, sc_mg, scabbard, bags, r, zb, xf, bags_fin, saddle)


def _engine(engine, zb, xr):
    box((0.02, 0.42, zb), (0.4, 0.22, 0.22), 0.03)                          # crankcase and gearbox
    if engine == "boxer":
        for sg in (1, -1):
            cyl((0.18, 0.46, zb + sg * 0.2), 0.065, 0.2, "z", seg=14)
            for k in range(4):
                cyl((0.18, 0.46, zb + sg * (0.13 + k * 0.04)), 0.085, 0.012, "z", seg=14)
            with fin("exhaust"):
                rod((0.25, 0.45, zb + sg * 0.25), (xr + 0.1, 0.32, zb + sg * 0.18), 0.022)
    elif engine == "vtwin":
        for a in (deg(65), deg(115)):
            dd = Vector((math.cos(a), math.sin(a), 0))
            cyl(Vector((0.02, 0.5, zb)) + dd * 0.17, 0.06, 0.24, tuple(dd), seg=14)
            for k in range(4):
                cyl(Vector((0.02, 0.5, zb)) + dd * (0.1 + k * 0.045), 0.08, 0.012, tuple(dd), seg=14)
        with fin("exhaust"):
            rod((0.1, 0.4, zb + 0.12), (xr, 0.3, zb + 0.15), 0.022)
    elif engine == "single_h":
        cyl((0.3, 0.45, zb), 0.07, 0.3, "x", seg=14)
        for k in range(5):
            cyl((0.22 + k * 0.05, 0.45, zb), 0.09, 0.012, "x", seg=14)
        with fin("exhaust"):
            rod((0.4, 0.42, zb + 0.1), (xr, 0.3, zb + 0.15), 0.022)
    else:
        cyl((0.05, 0.62, zb), 0.065, 0.24, "y", seg=14)
        for k in range(5):
            cyl((0.05, 0.54 + k * 0.045, zb), 0.085, 0.012, "y", seg=14)
        with fin("exhaust"):
            rod((0.12, 0.55, zb + 0.08), (xr, 0.3, zb + 0.15), 0.022)


def _rest(sidecar, sc_mg, scabbard, bags, r, zb, xf, bags_fin, saddle):
    with fin(saddle):
        box((-0.22, 0.86, zb), (0.3, 0.06, 0.22), 0.03)                     # saddle
    with fin("black"):
        for z in (0.06, -0.06):
            cyl((-0.22, 0.79, zb + z), 0.02, 0.08, "y", seg=6)              # saddle springs
    with fin(saddle):
        box((-0.55, 0.78, zb), (0.25, 0.05, 0.2), 0.02)                     # pillion / rack
    if bags:
        with fin(bags_fin):
            for sg in (1, -1):
                box((-0.55, 0.62, zb + sg * 0.19), (0.3, 0.25, 0.08), 0.02)   # panniers
    with fin("rubber"):
        for sg in (1, -1):
            box((0.15, 0.32, zb + sg * 0.22), (0.25, 0.02, 0.1), 0.004)      # footboards / rests
    if scabbard:
        with fin("leather"):
            rod((xf - 0.05, 0.5, zb + 0.14), (xf - 0.3, 0.95, zb + 0.16), 0.035)   # Thompson scabbard
    if sidecar:
        zs = 0.5
        hull([(-0.85, [(0.38, 0.12), (0.55, 0.24), (0.72, 0.22)]), (-0.55, [(0.33, 0.24), (0.55, 0.3), (0.74, 0.28)]),
              (0.25, [(0.33, 0.24), (0.55, 0.3), (0.74, 0.28)]), (0.7, [(0.42, 0.1), (0.55, 0.14), (0.62, 0.1)])], 0.03, zc=zs)
        with fin("rubber"):
            box((-0.35, 0.745, zs), (0.5, 0.03, 0.4), 0.008)                 # cockpit rim
        with fin(saddle):
            box((-0.45, 0.66, zs), (0.3, 0.12, 0.42), 0.03)                   # seat back
        wheel((-0.25, r, zs + 0.38), r, 0.1, lugs=0, out=1)
        fender(-0.25, r, r + 0.05, zs + 0.38, 0.14, 15, 170)
        for x in (0.35, -0.45):
            rod((x, 0.36, zb + 0.05), (x, 0.36, zs), 0.022)
        with fin("rubber"):
            cyl((-0.95, 0.62, zs), r * 0.95, 0.1, "x", seg=20)                # spare wheel on the tail
        if sc_mg:
            with fin("gunmetal"):
                cyl((0.15, 0.85, zs), 0.02, 0.22, "y", seg=8)
            mg((0.15, 0.98, zs), (1, 0, 0), 0.9)


def moto_central_european():
    moto(sidecar=True, engine="boxer", sc_mg=True, plates=True)


def moto_eastern_european():
    moto(sidecar=True, engine="boxer", sc_mg=True, tank=(0.48, 0.17, 0.22))


def moto_french():
    moto(sidecar=True, engine="boxer", tank=(0.5, 0.17, 0.22))


def moto_low_countries():
    moto(sidecar=True, engine="boxer", tank=(0.46, 0.17, 0.24))


def moto_mediterranean():
    moto(engine="single_h", tank=(0.48, 0.17, 0.22), r=0.34, plates=True)


def moto_anglo_american():
    moto(engine="vtwin", scabbard=True, tank=(0.52, 0.19, 0.26), r=0.34, wb=1.5)


def moto_north_african():
    moto(engine="single", tank=(0.46, 0.17, 0.22))


def moto_east_asian():
    moto(sidecar=True, engine="vtwin", tank=(0.52, 0.19, 0.26), r=0.34, wb=1.5)


def moto_nordic():
    moto(engine="single", tank=(0.48, 0.18, 0.22), r=0.34)


# ---------------------------------------------------------------- tanks

def body(stations, bevel=0.025):
    hull(stations, bevel)


def turret_shell(T, y0, z0, st, bevel=0.025):
    hull([(T + dx, h) for dx, h in st], bevel, zc=z0)


def ltank_east_asian():
    """Type 95 Ha-Go: bell-crank bogies with the long horizontal springs, offset one-man turret, rear-facing turret MG"""
    for sg in (1, -1):
        track_unit(sg * 0.86, 0.25, [(x, 0.24, 0.24) for x in (-1.2, -0.58, 0.28, 0.9)], (1.78, 0.52, 0.3), (-1.85, 0.42, 0.24),
                   [(-0.6, 0.84, 0.07), (0.6, 0.84, 0.07)])
        cyl((-0.15, 0.5, sg * 0.68), 0.06, 2.3, "x", seg=10)                  # bell-crank spring tubes
        for a, b in ((-1.2, -0.58), (0.28, 0.9)):
            box(((a + b) / 2, 0.38, sg * 0.7), (0.66, 0.06, 0.05), 0.008)
        box((-0.1, 1.0, sg * 0.86), (4.1, 0.03, 0.32), 0.006)                # track guards
        box((-1.3, 1.0, sg * 0.98), (0.8, 0.05, 0.03), 0.004)                 # tools
    body([(2.2, [(0.38, 0.62), (0.62, 0.64), (0.66, 0.66), (0.82, 0.62)]),
          (1.8, [(0.35, 0.66), (0.92, 0.68), (0.95, 0.98), (1.18, 0.96)]),
          (1.32, [(0.35, 0.66), (0.92, 0.68), (0.95, 0.98), (1.5, 0.95)]),
          (-0.32, [(0.35, 0.66), (0.92, 0.68), (0.95, 0.98), (1.5, 0.95)]),
          (-0.45, [(0.35, 0.66), (0.92, 0.68), (0.95, 0.98), (1.25, 0.96)]),
          (-2.05, [(0.38, 0.66), (0.92, 0.68), (0.95, 0.98), (1.15, 0.94)]),
          (-2.2, [(0.5, 0.62), (0.85, 0.64), (0.9, 0.85), (1.02, 0.82)])])
    box((1.42, 1.38, 0.35), (0.05, 0.12, 0.3), 0.008, rz=0.5)                # driver's visor
    cyl((1.42, 1.22, -0.4), 0.09, 0.1, "x", seg=12)                          # hull MG
    cyl((1.6, 1.22, -0.4), 0.016, 0.4, "x", seg=8)
    for i in range(6):
        box((-1.0 - i * 0.16, 1.27, 0.0), (0.08, 0.03, 1.0), 0.004)          # engine deck louvres
    cyl((-2.3, 0.95, 0.0), 0.14, 1.2, "z", seg=14)                            # muffler
    for sg in (1, -1):
        lamp((2.0, 0.98, sg * 0.5), 0.07, (1, 0, 0))
        box((2.25, 0.45, sg * 0.45), (0.1, 0.08, 0.06), 0.008)               # towing hooks
    cyl((0.35, 1.52, 0.15), 0.5, 0.04, "y", seg=24)                         # ring
    part("turret")
    T, z0 = 0.35, 0.15
    cyl((T, 1.56, z0), 0.47, 0.05, "y", seg=24)
    turret_shell(T, 1.56, z0, [(-0.52, [(1.56, 0.3), (1.98, 0.26)]), (-0.22, [(1.56, 0.47), (2.02, 0.4)]),
                               (0.28, [(1.56, 0.47), (2.02, 0.4)]), (0.5, [(1.56, 0.32), (1.96, 0.28)])])
    box((T + 0.55, 1.78, z0), (0.12, 0.22, 0.22), 0.015)
    cyl((T + 1.05, 1.78, z0), 0.026, 0.95, "x", seg=10)
    mg((T - 0.4, 1.8, z0 - 0.3), (-1, 0, -0.7), 0.6)                        # rear turret MG
    box((T - 0.05, 2.04, z0), (0.36, 0.03, 0.3), 0.008)                      # hatch


def ltank_nordic():
    """Stridsvagn m/38 (Landsverk L-60): torsion-bar road wheels, faceted turret with a long bustle, 37 mm Bofors"""
    _l60_hull()
    part("turret")
    T = 0.15
    cyl((T, 1.27, 0), 0.58, 0.05, "y", seg=24)
    turret_shell(T, 1.27, 0.0, [(-0.95, [(1.3, 0.35), (1.62, 0.3)]), (-0.62, [(1.3, 0.56), (1.7, 0.46)]),
                                (0.45, [(1.3, 0.62), (1.72, 0.5)]), (0.75, [(1.3, 0.38), (1.68, 0.3)])])
    box((T + 0.82, 1.5, 0), (0.14, 0.3, 0.36), 0.02)                         # mantlet
    cyl((T + 1.65, 1.5, 0.0), 0.025, 1.6, "x", seg=10)
    cyl((T + 1.0, 1.5, 0.0), 0.045, 0.3, "x", seg=12)
    cyl((T + 1.05, 1.42, 0.13), 0.015, 0.4, "x", seg=8)                      # coaxial MG
    box((T - 0.2, 1.74, 0.0), (0.45, 0.03, 0.45), 0.01)
    for z in (0.3, -0.3):
        box((T + 0.25, 1.76, z), (0.08, 0.06, 0.07), 0.006)


def _l60_hull():
    for sg in (1, -1):
        track_unit(sg * 0.86, 0.26, [(x, 0.3, 0.3) for x in (-1.35, -0.55, 0.25, 1.05)], (1.95, 0.55, 0.3), (-2.15, 0.5, 0.26),
                   [(-0.95, 0.84, 0.07), (0.65, 0.84, 0.07)])
        for x in (-1.35, -0.55, 0.25, 1.05):
            box((x + 0.18, 0.42, sg * 0.66), (0.4, 0.07, 0.05), 0.008, rz=-0.4)   # torsion arms
        box((-1.6, 1.04, sg * 0.99), (1.0, 0.05, 0.03), 0.004)
    body([(2.35, [(0.42, 0.6), (0.68, 0.62), (0.7, 0.64), (0.78, 0.62)]),
          (1.9, [(0.38, 0.64), (0.9, 0.66), (0.93, 1.0), (1.22, 0.98)]),
          (-1.95, [(0.38, 0.64), (0.9, 0.66), (0.93, 1.0), (1.25, 0.98)]),
          (-2.3, [(0.48, 0.62), (0.9, 0.64), (0.93, 0.9), (1.08, 0.88)])])
    box((1.55, 1.15, 0.3), (0.05, 0.12, 0.3), 0.008, rz=0.9)
    for i in range(5):
        box((-1.1 - i * 0.16, 1.26, 0.0), (0.08, 0.03, 1.0), 0.004)
    for sg in (1, -1):
        lamp((2.05, 1.08, sg * 0.75), 0.08, (1, 0, 0))
    cyl((-2.3, 0.85, 0.5), 0.08, 0.5, "x", seg=12)
    cyl((0.15, 1.25, 0.0), 0.6, 0.04, "y", seg=24)


def _m42_hull(engine_deck=True):
    for sg in (1, -1):
        track_unit(sg * 1.0, 0.35, [(x, 0.28, 0.28) for x in (-1.65, -1.05, -0.35, 0.25, 0.95, 1.55)], (2.25, 0.66, 0.33),
                   (-2.3, 0.6, 0.28), [(-1.3, 0.98, 0.07), (0.0, 0.98, 0.07), (1.25, 0.98, 0.07)])
        for a, b in ((-1.65, -1.05), (-0.35, 0.25), (0.95, 1.55)):
            box(((a + b) / 2, 0.42, sg * 0.78), (0.62, 0.12, 0.06), 0.01)
        box((-1.5, 1.2, sg * 1.16), (1.2, 0.05, 0.03), 0.004)
    body([(2.65, [(0.45, 0.7), (0.92, 0.72), (0.96, 0.74), (1.05, 0.72)]),
          (2.15, [(0.4, 0.72), (0.98, 0.74), (1.0, 1.16), (1.42, 1.14)]),
          (-2.3, [(0.4, 0.72), (0.98, 0.74), (1.0, 1.16), (1.44, 1.14)]),
          (-2.62, [(0.5, 0.72), (0.98, 0.74), (1.0, 1.1), (1.3, 1.06)])])
    for sg in (1, -1):
        lamp((2.3, 1.2, sg * 0.85), 0.085, (1, 0, 0))
        box((2.7, 0.55, sg * 0.5), (0.12, 0.08, 0.08), 0.008)
    if engine_deck:
        for i in range(6):
            box((-1.3 - i * 0.17, 1.45, 0.0), (0.09, 0.03, 1.2), 0.004)
    cyl((-2.65, 0.95, 0.6), 0.1, 0.5, "x", seg=12)
    jerrycan((-2.0, 1.6, 0.85))


def htank_nordic():
    """Stridsvagn m/42: 22 t, six road wheels in pairs, big cast-and-welded turret, 75 mm L/31 and two coaxial MGs"""
    _m42_hull()
    box((1.85, 1.3, 0.4), (0.05, 0.14, 0.36), 0.008, rz=0.9)
    cyl((0.05, 1.43, 0.0), 0.78, 0.04, "y", seg=28)
    part("turret")
    T = 0.05
    cyl((T, 1.47, 0), 0.75, 0.05, "y", seg=28)
    turret_shell(T, 1.47, 0.0, [(-1.1, [(1.5, 0.45), (1.98, 0.38)]), (-0.75, [(1.5, 0.75), (2.05, 0.6)]),
                                (0.55, [(1.5, 0.8), (2.08, 0.64)]), (0.9, [(1.5, 0.52), (2.02, 0.42)])])
    box((T + 0.98, 1.76, 0.0), (0.18, 0.42, 0.62), 0.03)
    cyl((T + 2.0, 1.76, 0.0), 0.045, 1.9, "x", seg=12)
    cyl((T + 1.2, 1.76, 0.0), 0.08, 0.3, "x", seg=12)
    for z in (0.22, -0.22):
        cyl((T + 1.2, 1.7, z), 0.016, 0.4, "x", seg=8)
    cyl((T - 0.45, 2.16, 0.32), 0.24, 0.22, "y", seg=18)                     # commander's cupola
    box((T - 0.45, 2.28, 0.32), (0.32, 0.03, 0.32), 0.008)
    box((T - 0.1, 2.1, -0.3), (0.4, 0.03, 0.36), 0.008)
    for z in (-0.65, 0.65):
        box((T - 0.95, 1.8, z * 0.8), (0.3, 0.25, 0.05), 0.008)             # stowage bins


def td_nordic():
    """Pansarvärnskanonvagn m/43: m/42 chassis under a fixed sloped casemate with a long 75 mm gun"""
    _m42_hull(engine_deck=False)
    hull([(2.15, [(1.15, 1.0), (1.3, 0.95)]), (1.55, [(1.15, 1.08), (1.95, 0.85)]),
          (-0.6, [(1.15, 1.08), (2.05, 0.85)]), (-1.0, [(1.15, 1.06), (1.85, 0.85)])], 0.03)
    for i in range(6):
        box((-1.3 - i * 0.17, 1.45, 0.0), (0.09, 0.03, 1.2), 0.004)
    revolve([(0.02, -0.15), (0.32, -0.15), (0.34, 0.0), (0.3, 0.15), (0.02, 0.15)], (1.62, 1.55, 0.15), "x", seg=20)   # gun mantlet
    cyl((3.3, 1.55, 0.15), 0.048, 3.3, "x", seg=12)
    cyl((4.95, 1.55, 0.15), 0.075, 0.25, "x", seg=12)
    box((0.6, 2.02, -0.35), (0.45, 0.03, 0.4), 0.008)
    cyl((-0.2, 2.06, 0.45), 0.2, 0.18, "y", seg=16)
    box((1.5, 1.6, -0.55), (0.06, 0.12, 0.2), 0.006, rz=0.5)


def td_east_asian():
    """Type 1 Ho-Ni I: Chi-Ha chassis, open-backed three-sided shield over a Type 90 75 mm gun"""
    for sg in (1, -1):
        track_unit(sg * 0.98, 0.33, [(x, 0.27, 0.27) for x in (-1.85, -1.2, -0.55, 0.1, 0.75, 1.4)], (2.25, 0.62, 0.33),
                   (-2.45, 0.5, 0.27), [(-1.6, 0.92, 0.07), (-0.6, 0.92, 0.07), (0.4, 0.92, 0.07), (1.4, 0.92, 0.07)])
        cyl((-0.22, 0.52, sg * 0.75), 0.06, 2.6, "x", seg=10)
        box((-0.1, 1.12, sg * 0.98), (5.0, 0.03, 0.36), 0.006)
    body([(2.6, [(0.42, 0.72), (0.66, 0.74), (0.7, 0.76), (0.82, 0.72)]),
          (2.1, [(0.38, 0.74), (0.98, 0.76), (1.02, 1.1), (1.2, 1.08)]),
          (-2.4, [(0.38, 0.74), (0.98, 0.76), (1.02, 1.1), (1.25, 1.08)]),
          (-2.65, [(0.48, 0.72), (0.98, 0.74), (1.02, 1.0), (1.12, 0.98)])])
    box((1.25, 1.68, 0.0), (0.04, 0.95, 1.5), 0.008, rz=0.32)               # front shield
    # side shields: trapezoids, the front edge raked to meet the sloped front plate, the top falling a little to the
    # rear and the rear edge cut back towards the top
    side = [(-0.3, 1.21), (1.4, 1.21), (1.1, 2.15), (0.15, 2.04)]
    for sg in (1, -1):
        loft([[(x, y, sg * 0.767) for x, y in side], [(x, y, sg * 0.733) for x, y in side]], 0.006)
    box((0.5, 1.2, 0.0), (1.8, 0.05, 1.5), 0.006)                            # fighting floor
    cyl((0.6, 1.6, 0.0), 0.1, 1.0, "x", seg=12)                              # recoil cylinders
    box((0.05, 1.6, 0.0), (0.4, 0.22, 0.22), 0.012)                          # breech
    box((1.35, 1.6, 0.0), (0.12, 0.34, 0.36), 0.015)
    cyl((2.6, 1.62, 0.0), 0.045, 2.4, "x", seg=12)
    cyl((3.85, 1.62, 0.0), 0.075, 0.24, "x", seg=12)
    for i in range(6):
        box((-1.0 - i * 0.18, 1.12, 0.0), (0.09, 0.03, 1.1), 0.004)
    cyl((-2.5, 1.0, -0.55), 0.13, 0.55, "x", seg=14)


# ---------------------------------------------------------------- SPAA

def spaa_nordic():
    """Luftvärnskanonvagn fm/43 (Landsverk L-62 Anti II): L-60 chassis, open-topped turret, 40 mm Bofors"""
    _l60_hull()
    part("turret")
    T = 0.15
    cyl((T, 1.27, 0), 0.58, 0.05, "y", seg=24)
    # open-topped turret: an armoured ring wall
    ring_o = [(T + 0.75 * math.cos(t), 0.0, 0.75 * math.sin(t)) for t in (TAU * k / 16 for k in range(16))]
    ring_i = [(T + 0.71 * math.cos(t), 0.0, 0.71 * math.sin(t)) for t in (TAU * k / 16 for k in range(16))]
    for lo, hi in ((1.3, 1.95),):
        for k in range(16):
            a, b = ring_o[k], ring_o[(k + 1) % 16]
            c, d = ring_i[(k + 1) % 16], ring_i[k]
            loft([[(a[0], lo, a[2]), (b[0], lo, b[2]), (c[0], lo, c[2]), (d[0], lo, d[2])],
                  [(a[0], hi, a[2]), (b[0], hi, b[2]), (c[0], hi, c[2]), (d[0], hi, d[2])]], 0.0)
    bofors(T, 1.3, elev=25, seats=False)


def _truck(L=5.6, axles=((1.85,), (-1.0, -2.05)), r=0.45, bed_y=1.15, cab="closed"):
    """a 1930s army lorry: bonnet, cab, flat bed (no sides past the gun), spare wheel"""
    for (xs, tw) in ((axles[0], 0.85), (axles[1], 0.82)):
        for x in xs:
            for sg in (1, -1):
                wheel((x, r, sg * tw), r, 0.24, out=sg, lugs=14)
    box((0.0, r + 0.2, 0), (L - 0.4, 0.14, 0.8), 0.01)                       # chassis rails
    hull([(L / 2 - 0.05, [(r + 0.2, 0.38), (r + 0.75, 0.36), (r + 0.85, 0.3)]),
          (L / 2 - 1.15, [(r + 0.2, 0.42), (r + 0.85, 0.4), (r + 0.95, 0.34)])], 0.03)   # bonnet
    for i in range(7):
        box((L / 2, r + 0.4 + i * 0.06, 0), (0.03, 0.03, 0.6), 0.004)        # radiator grille
    for sg in (1, -1):
        fender(axles[0][0], r, r + 0.08, sg * 0.85, 0.32, 5, 175, tail=[(axles[0][0] - r - 0.4, r + 0.3), (L / 2 - 1.75, r + 0.32)])
        lamp((L / 2 - 0.2, r + 0.75, sg * 0.55), 0.08, (1, 0, 0))
        box((L / 2 - 1.7, r + 0.32, sg * 0.95), (0.6, 0.03, 0.2), 0.006)    # running boards
    cx = L / 2 - 1.55
    if cab == "closed":
        hull([(cx + 0.35, [(r + 0.3, 0.9), (r + 1.4, 0.85)]), (cx - 0.5, [(r + 0.3, 0.9), (r + 1.45, 0.85)])], 0.03)
        with fin("black"):
            for sg in (1, -1):
                box((cx + 0.37, r + 1.15, sg * 0.39), (0.03, 0.34, 0.7), 0.0)               # split windscreen
                box((cx - 0.02, r + 1.13, sg * 0.86), (0.5, 0.3, 0.02), 0.0)               # door windows
            box((cx - 0.51, r + 1.17, 0), (0.02, 0.22, 0.8), 0.0)                          # back window
        box((cx + 0.375, r + 1.15, 0), (0.035, 0.38, 0.06), 0.004)                         # windscreen pillar
        box((cx + 0.05, r + 1.47, 0), (1.0, 0.035, 1.86), 0.008)                           # roof, a little proud
        box((cx + 0.42, r + 1.42, 0), (0.14, 0.025, 1.6), 0.004, rz=-0.25)                  # sun visor
        for sg in (1, -1):
            box((cx - 0.42, r + 0.85, sg * 0.86), (0.015, 0.95, 0.02), 0.0)                 # door seams
            box((cx + 0.28, r + 0.85, sg * 0.865), (0.015, 0.95, 0.02), 0.0)
            box((cx - 0.3, r + 0.95, sg * 0.88), (0.12, 0.025, 0.03), 0.004)                # door handle
    else:
        tub(cx - 0.5, cx + 0.35, r + 0.3, r + 0.95, 0.9, floor=r + 0.35)
        box((cx + 0.33, r + 1.15, 0), (0.04, 0.42, 1.5), 0.006, rz=0.15)     # windscreen frame
        with fin("seat"):
            seat((cx - 0.25, r + 0.5, 0), 1.5)
        with fin("black"):
            cyl((cx + 0.05, r + 1.0, 0.4), 0.17, 0.03, "x", seg=14)                         # steering wheel
            rod((cx + 0.05, r + 1.0, 0.4), (cx + 0.3, r + 0.45, 0.4), 0.02)
        with fin("canvas"):
            box((cx - 0.58, r + 1.05, 0), (0.22, 0.18, 1.7), 0.04)                          # the hood, folded down
    bx0, bx1 = -L / 2 + 0.05, cx - 0.55
    box(((bx0 + bx1) / 2, bed_y - 0.03, 0), (bx1 - bx0, 0.06, 2.0), 0.01)
    # the bed's sub-frame: two bearers on the chassis and cross-bearers under the floor
    sub = bed_y - 0.06 - (r + 0.27)
    if sub > 0.02:
        for sg in (1, -1):
            box(((bx0 + bx1) / 2, r + 0.27 + sub / 2, sg * 0.4), (bx1 - bx0 - 0.1, sub, 0.12), 0.004)
    k = max(2, int((bx1 - bx0) / 0.7))
    for i in range(k + 1):
        box((bx0 + 0.08 + i * (bx1 - bx0 - 0.16) / k, bed_y - 0.1, 0), (0.07, 0.08, 1.95), 0.004)
    for sg in (1, -1):
        box(((bx0 + bx1) / 2, bed_y + 0.12, sg * 0.99), (bx1 - bx0, 0.25, 0.03), 0.006)
        for yy in (bed_y + 0.04, bed_y + 0.12, bed_y + 0.2):
            box(((bx0 + bx1) / 2, yy, sg * 1.006), (bx1 - bx0 - 0.04, 0.012, 0.008), 0.0)   # plank lines
        for i in range(4):
            box((bx0 + 0.15 + i * (bx1 - bx0 - 0.3) / 3, bed_y + 0.1, sg * 1.012), (0.05, 0.3, 0.02), 0.003)  # stakes
        if len(axles[1]) == 1:
            fender(axles[1][0], r, r + 0.06, sg * 0.82, 0.3, 5, 175)
        else:                                                                   # one flat wing over the tandem
            a0, a1 = max(axles[1]), min(axles[1])
            box(((a0 + a1) / 2, 2 * r + 0.1, sg * 0.82), (a0 - a1 + 2 * r + 0.2, 0.03, 0.32), 0.006)
            with fin("black"):
                box((a1 - r - 0.12, r + 0.25, sg * 0.82), (0.02, 0.35, 0.28), 0.0)          # mud flap
    box((bx0 + 0.02, bed_y + 0.12, 0), (0.03, 0.25, 2.0), 0.006)
    box((bx1 - 0.6, r + 0.15, 0.62), (0.5, 0.28, 0.28), 0.008)                              # tool locker under the bed
    return (bx0 + bx1) / 2, bed_y


def spaa_east_asian():
    """Type 98 20 mm AA machine cannon on an Isuzu Type 94 6x4 lorry"""
    bx, by = _truck(cab="closed")
    part("turret")
    autocannon(bx - 0.2, by, 1.3, mag="top", shield=(0.7, 0.5), elev=15)


def spaa_french():
    """Laffly S20TL lorry with a 25 mm Hotchkiss CA mle 1938 on the bed"""
    bx, by = _truck(L=5.2, axles=((1.6,), (-1.35,)), r=0.47, bed_y=1.2, cab="open")
    for sg in (1, -1):
        wheel((0.75, 0.62, sg * 1.0), 0.3, 0.14, out=sg, lugs=12)          # the Laffly's free-turning ditch wheels
    part("turret")
    autocannon(bx - 0.1, by, 1.5, cal=0.025, mag="top", shield=(0.8, 0.55), elev=15)


VEHICLES = {f.__name__: f for f in (
    atgun_french, atgun_east_asian, atgun_nordic, fgun_french, fgun_mediterranean, fgun_anglo_american, fgun_east_asian,
    fgun_nordic, aagun_bofors, aagun_east_asian, mg_central_european, mg_eastern_european, mg_vickers, mg_anglo_american,
    mg_french, mg_mediterranean, mg_east_asian, mortar_central_european, mortar_eastern_european, mortar_french,
    mortar_north_african, mortar_mediterranean, mortar_anglo_american, mortar_east_asian, mortar_nordic,
    moto_central_european, moto_eastern_european, moto_french, moto_low_countries, moto_mediterranean, moto_anglo_american,
    moto_north_african, moto_east_asian, moto_nordic, ltank_east_asian, ltank_nordic, htank_nordic, td_nordic, td_east_asian,
    spaa_nordic, spaa_east_asian, spaa_french, haa_north_african)}


if __name__ == "__main__":
    argv = sys.argv[sys.argv.index("--") + 1:]
    out, names = argv[0], argv[1:] or list(VEHICLES)
    for n in names:
        bpy.ops.wm.read_factory_settings(use_empty=True)
        PARTS["hull"].clear(); PARTS["turret"].clear(); part("hull")
        VEHICLES[n]()
        export_parts(out, n)
        print("MODEL", n, len(PARTS["hull"]) + len(PARTS["turret"]))
    print("MODEL_DONE")

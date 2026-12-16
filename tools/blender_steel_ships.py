"""The later ships of the tech tree (1855-1912), built like tools/blender_period_ships.py and exported the same way.

    blender -b --factory-startup -P tools/blender_steel_ships.py -- <out dir> [classes...] [cultures...] [generic]

  steam_corvette   1855: a small wooden screw warship, three masts and a funnel, pivot guns on the open deck
  steel_steamer    1881: a plumb-stemmed cargo and passenger steamer, one tall funnel, derrick masts
  torpedo_cruiser  1886: long, low, ram-bowed, two raked funnels, torpedo tubes on deck
  battleship       1892: the pre-dreadnought: twin barbettes fore and aft, side-by-side funnels, fighting tops, casemates
  submarine        1906: the early U-boat: a round hull, a little tower, a periscope
  dreadnought      1906: five twin turrets, a tripod mast, two funnels, no ram
  destroyer        1907: a turtle-backed bow, four funnels, tubes, a light gun at each end
  troopship        1912: a liner: four funnels, white upper works, rows of boats
"""
import math, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import blender_period_ships as P
import blender_guns as G
import blender_warships as W
from blender_guns import fin, grp, box, cyly, tube, prism
from blender_warships import hull, deck_y, house, funnel, screws, boat, turret, mount, torpedo_tubes, casemates, L_SHAFT


def iron_hull(L, B, T, deck="deck_teak", water=0.0, upper=None, **kw):
    """a steel hull: red below the waterline, the navy's side colour, and the top strakes above y = upper in white"""
    W.HULL[0] = "hull"; W.DECK[0] = deck
    hull(L, B, T, **kw)
    P.paint_hull_now(lambda c, n: deck if n.y > 0.6 and c.y > 0.5 else "bottom" if c.y < water else "upper" if upper and c.y > upper else "hull")
    P.keep_hull()
    return deck_y(0)


def rail(x0, x1, y, z, h=1.0):
    """a railing that follows the deck edge: y below the weather deck means the deck itself"""
    s = 1 if z > 0 else -1; n = max(2, int((x1 - x0) / 4.5)); pts = []
    for i in range(n + 1):
        x = x0 + (x1 - x0) * i / n; dy = deck_y(x); w = P.side_z(x, dy - 0.35) if abs(z) > 1.2 else abs(z)
        if w is None: continue
        pts.append((x, dy if abs(z) > 1.2 else y, s * max(0.15, w - 0.2)))
    with fin("steel"):
        for a, b in zip(pts, pts[1:]):
            W.strut(P.Vector((a[0], a[1] + h, a[2])), P.Vector((b[0], b[1] + h, b[2])), 0.04)
            W.strut(P.Vector((a[0], a[1], a[2])), P.Vector((a[0], a[1] + h, a[2])), 0.035)


def pole(x, y, h, yard=None, top=None, r=0.28, rake=0.0):
    """a signal or derrick mast, with a fighting top at a share of its height"""
    with fin("spar"):
        cyly((x, y + h / 2, 0), r, h, seg=10, r2=r * 0.5)
        if yard: box((x, y + h * 0.8, 0), (0.18, 0.18, yard), bevel=0)
    if top:
        with fin("funnel"): cyly((x, y + h * top, 0), 1.5, 1.3, seg=16)
        with fin("dark"):
            for s in (-1, 1): tube(x, x + 1.9, 0.07, y + h * top + 0.9, s * 0.8, seg=6)
    for s in (-1, 1): P.line_((x, y + h * 0.85, 0), (x - 5, y, s * 3.2), 0.05)


def stack(x, y, h, r, rake=0.06, z=0.0):
    with fin("funnel"): return funnel(x, y, h, r, r * 0.9, rake=rake, z=z)


def vents(xs, y, z):
    """the cowl ventilators round the funnels"""
    with fin("funnel"):
        for x in xs:
            for s in (-1, 1): cyly((x, y + 1.0, s * z), 0.3, 2.0, seg=8); box((x + 0.25, y + 2.1, s * z), (0.7, 0.7, 0.7), bevel=0.15)


def side_guns(xs, y, B, cal=0.12, out=0.3):
    for x in xs:
        for s in (-1, 1):
            with fin("dark"): cyly((x, y + 0.5, s * (B / 2 - 1.1)), 0.45, 1.0, seg=10)
            with fin("hull_light"): box((x + 0.5, y + 1.3, s * (B / 2 - 1.1)), (0.12, 1.5, 1.7), bevel=0.03)
            with fin("dark"): tube(x - 0.5, x + 3.2, cal, y + 1.3, s * (B / 2 - 1.1), seg=8, r1=cal * 0.6)


def steam_corvette(p):
    L, B, T = 60.0, 10.2, 4.6
    W.HULL[0] = "hull"; W.DECK[0] = "deck_teak"
    hull(L, B, T, Fb=5.6, Fm=4.2, Fs=5.0, entrance=0.4, run=0.34, rake=6.0, flare=0.1, stern="cruiser", box=0.28, keel_rise=0.45)
    P.STRAKE[0] = [(2.6, 3.4, "strake")]; P.WATER[0] = 0.4
    P.paint_hull_now(P.paint_wood); P.keep_hull()
    D = deck_y(0)
    with fin("spar"): tube(L / 2 - 4, L / 2 + 11, 0.36, D + 2.0, 0, seg=10, r1=0.16)
    top = stack(1, D, 8, 1.15, 0.04)
    sails = [(0.06, 0.32), (0.35, 0.6), (0.63, 0.82)]
    m = [P.ship_mast(x, deck_y(x), h, sails, B * 0.95, rake=0.05) for x, h in ((17, 31), (-7, 34), (-21, 26))]
    P.fore_and_aft(L / 2 + 9, D + 3.8, m[0][0] + 0.8, m[0][1] - 5, m[0][0] + 0.8, D + 8)
    for a, b in zip(m, m[1:]): P.line_((a[0], a[1] - 1, 0), (b[0] + 1, b[1] - 10, 0), 0.06)
    side_guns((10, 5, -3, -12), D, B, 0.16)
    W.TURRETS.append((24.0, 0.0))
    with grp(("n", 24.0, D + 1.4, 24.0, 0.0)):
        with fin("dark"): tube(22.6, 26.4, 0.28, deck_y(24) + 1.2, 0, seg=12, r1=0.17)
    for s in (-1, 1): rail(-L / 2 + 2, L / 2 - 6, D, s * (B / 2 - 0.2), h=1.0); boat(-15, D + 1.4, s * 3.6, l=6, w=1.7)
    P.ensign(P.CUL[0], -L / 2 - 0.8, deck_y(-L / 2) + 0.6)
    L_SHAFT[0] = 5; screws(-L / 2 + 3, 1, B, T, 1.3)
    return dict(label="Steam corvette", L=L, crew=[(-L / 2 + 6, deck_y(-L / 2 + 6) + 0.1, 0), (4, D + .1, 2), (4, D + .1, -2)], chimney=[top], hit=D + 3)


def steel_steamer(p):
    L, B, T = 98.0, 12.6, 6.2
    D = iron_hull(L, B, T, Fb=7.4, Fm=5.6, Fs=6.4, entrance=0.26, run=0.28, rake=1.0, flare=0.05, stern="cruiser", box=0.45, keel_rise=0.3, upper=4.7)
    with fin("white"):
        house(-12, 14, D, 2.7, 9.4, taper=0.1, windows=True); house(6, 13, D + 2.7, 2.4, 8, taper=0.2, windows=True)
    with fin("deck_teak"):
        house(-L / 2 + 2, -L / 2 + 13, deck_y(-L / 2 + 8), 1.9, B * 0.7, bevel=0.05); house(L / 2 - 16, L / 2 - 6, deck_y(L / 2 - 11), 1.0, B * 0.55, bevel=0.05)
        for x in (24, 33, -22, -32): box((x, deck_y(x) + 0.5, 0), (5.2, 1.0, 4.6), bevel=0.05)
    t = stack(0, D + 2.7, 11, 1.7, 0.05); vents((5, -5), D + 2.7, 3.4)
    for x, h in ((28.5, 27), (-27, 25)):
        pole(x, deck_y(x), h, r=0.34)
        for s in (-1, 1):
            P.spar((x + s * 0.6, deck_y(x) + 2.5, 0), (x + s * 7, deck_y(x) + 10, 0), 0.14); P.line_((x, deck_y(x) + h * 0.7, 0), (x + s * 7, deck_y(x) + 10, 0), 0.05)
    for s in (-1, 1):
        rail(-L / 2 + 3, L / 2 - 4, D, s * (B / 2 - 0.2), h=1.0)
        for x in (-9, -2): boat(x, D + 3.4, s * 4.8, l=6.5, w=1.9)
    P.ensign(P.CUL[0], -L / 2 + 0.5, deck_y(-L / 2) + 0.6)
    L_SHAFT[0] = 6; screws(-L / 2 + 3.4, 1, B, T, 2.0)
    return dict(label="Steel steamer", L=L, crew=[(11, D + 5.2, 0), (20, D + .1, 2), (20, D + .1, -2)], chimney=[t], hit=D + 5, scale=0.48)


def torpedo_cruiser(p):
    L, B, T = 76.0, 9.6, 3.8
    D = iron_hull(L, B, T, deck="deck_lino", Fb=4.6, Fm=3.2, Fs=3.4, entrance=0.38, run=0.34, rake=-3.5, flare=0.05, stern="cruiser", box=0.25, keel_rise=0.3)
    with fin("hull_light"):
        house(17, 25, D, 2.3, 5.2, taper=0.2, windows=True); box((20, D + 2.5, 0), (9, 0.25, 8), bevel=0); house(-17, -8, D, 1.8, 4.6)
    t = stack(9, D, 8.5, 1.15, 0.16); stack(0, D, 8.5, 1.15, 0.16); vents((13, 4.5, -4), D, 2.4)
    pole(15, D + 0.2, 20, yard=6, top=0.5); pole(-14, D + 1.5, 18, yard=5)
    side_guns((11, -6), D, B, 0.10)
    turret(28, deck_y(28) + 0.2, 1, 0.12, 1, w=2.5, l=2.4, h=1.8, barrel=3.9); turret(-26, deck_y(-26) + 0.2, 1, 0.12, -1, w=2.5, l=2.4, h=1.8, barrel=3.9)
    for s in (-1, 1):
        torpedo_tubes(-20.5, D, n=1, z=s * 2.4); torpedo_tubes(4.5, D, n=1, z=s * 3.6)
        rail(-L / 2 + 3, L / 2 - 8, D, s * (B / 2 - 0.2), h=0.9); boat(-10, D + 2.4, s * 3.4, l=6, w=1.6)
    P.ensign(P.CUL[0], -L / 2 + 0.5, D + 0.4)
    L_SHAFT[0] = 6; screws(-L / 2 + 3.4, 2, B * 0.45, T, 1.2)
    return dict(label="Torpedo cruiser", L=L, crew=[(20, D + 2.7, 0), (-4, D + .1, 2), (-4, D + .1, -2)], chimney=[t], hit=D + 3)


def battleship(p):
    L, B, T = 119.0, 22.0, 7.8
    D = iron_hull(L, B, T, Fb=6.4, Fm=5.0, Fs=5.2, entrance=0.25, run=0.26, rake=-4.5, flare=0.0, stern="cruiser", box=0.4, keel_rise=0.25)
    with fin("hull_light"):
        prism([(-27, D), (27, D), (27, D + 2.6), (-27, D + 2.6)], -B / 2 + 2.0, B / 2 - 2.0, bevel=0.08)
        house(15, 25, D + 2.6, 2.8, 8, taper=0.2, windows=True); box((20, D + 5.6, 0), (9, 0.3, 17), bevel=0)
        house(-25, -17, D + 2.6, 2.4, 7, taper=0.2, windows=True); box((-21, D + 5.1, 0), (7, 0.3, 12), bevel=0)
    S = D + 2.6
    t = stack(5, S, 13, 1.9, 0.0, 2.9); t2 = stack(5, S, 13, 1.9, 0.0, -2.9); vents((11, 0, -5, -10), S, 5.4)
    pole(17, S + 3, 25, yard=9, top=0.42, r=0.5); pole(-21, S + 2.6, 24, yard=8, top=0.42, r=0.5)
    turret(36, deck_y(36) + 1.2, 2, 0.305, 1, w=8.0, l=9.4, h=2.8, barrel=9.5); turret(-36, deck_y(-36) + 1.2, 2, 0.305, -1, w=8.0, l=9.4, h=2.8, barrel=9.5)
    casemates((20, 7, -7, -20), B, below=1.6); side_guns((12, 2, -8, -14), S, B - 3.4, 0.08)
    for s in (-1, 1):
        rail(-L / 2 + 4, L / 2 - 5, D, s * (B / 2 - 0.4), h=0.9)
        for x in (-3, -11): boat(x, S + 2.3, s * 6.2, l=9, w=2.4)
    P.ensign(P.CUL[0], -L / 2 + 1, D + 0.4)
    L_SHAFT[0] = 8; screws(-L / 2 + 4.5, 2, B * 0.45, T, 2.2)
    return dict(label="Battleship", L=L, crew=[(21, D + 5.9, 0), (21, D + 5.9, 5), (21, D + 5.9, -5)], chimney=[t, t2], hit=D + 6, scale=0.45)


def dreadnought(p):
    L, B, T = 160.0, 25.0, 8.2
    D = iron_hull(L, B, T, Fb=8.6, Fm=5.8, Fs=5.6, entrance=0.27, run=0.27, rake=-1.5, flare=0.06, stern="cruiser", box=0.36, keel_rise=0.2)
    S = D + 2.7
    with fin("hull_light"):
        prism([(-18, D), (38, D), (38, S), (-18, S)], -5.8, 5.8, bevel=0.08)
        house(28, 38, S, 5.4, 8, taper=0.6); house(29, 37, S + 5.4, 2.6, 7, taper=0.2, windows=True); box((33, S + 5.4, 0), (9, 0.3, 15), bevel=0)
        house(-34, -25, D, 4.6, 7, taper=0.4, windows=True)
    t = stack(21, S, 14, 2.1, 0.0); t2 = stack(-5, S, 14, 2.5, 0.0); vents((14, 2, -13), S, 3.8)
    with fin("spar"):
        cyly((25.5, S + 15, 0), 0.55, 30, seg=12, r2=0.35)
        for s in (-1, 1): W.strut(P.Vector((29.5, S, s * 3.8)), P.Vector((25.8, S + 24, 0)), 0.4)
        box((25.5, S + 27, 0), (0.25, 0.25, 11), bevel=0)
    with fin("hull_light"): cyly((25.5, S + 24.6, 0), 2.1, 2.0, seg=18)
    pole(-29, D + 4.6, 23, yard=9, r=0.45)
    g = dict(w=8.4, l=10.4, h=2.9, barrel=11.5)
    turret(52, deck_y(52) + 0.9, 2, 0.305, 1, **g)
    turret(8, D + 0.5, 2, 0.305, 1, z=8.2, **dict(g, w=7.4)); turret(8, D + 0.5, 2, 0.305, 1, z=-8.2, **dict(g, w=7.4))
    turret(-21, D + 2.6, 2, 0.305, -1, **g); turret(-48, deck_y(-48) + 0.6, 2, 0.305, -1, **g)
    side_guns((34, 30, -27, -31), D, B * 0.62, 0.06)
    for s in (-1, 1):
        rail(-L / 2 + 5, L / 2 - 6, D, s * (B / 2 - 0.4), h=0.9)
        for x in (-12, 15): boat(x, S + 1.6, s * 4.4, l=9, w=2.4)
        for k in range(7):                                        # the torpedo-net booms along her side
            P.spar((-42 + k * 12, 1.2, s * (B / 2 - 0.1)), (-34 + k * 12, D - 0.7, s * (B / 2 + 0.15)), 0.13)
    P.ensign(P.CUL[0], -L / 2 + 1, D + 0.4)
    L_SHAFT[0] = 10; screws(-L / 2 + 6, 4, B * 0.45, T, 2.0)
    return dict(label="Dreadnought", L=L, crew=[(33, S + 8.3, 0), (31, S + 5.7, 5), (31, S + 5.7, -5)], chimney=[t, t2], hit=D + 8, scale=0.42)


def destroyer(p):
    L, B, T = 78.0, 7.6, 2.8
    D = iron_hull(L, B, T, deck="deck_steel", Fb=4.6, Fm=2.8, Fs=2.6, entrance=0.36, run=0.34, rake=1.5, flare=0.08, stern="cruiser", box=0.3, keel_rise=0.25)
    with fin("hull"):                                             # the turtle-back over the forecastle
        prism([(20, D), (33, D + 1.0), (33, D + 1.4), (20, D + 2.1)], -2.5, 2.5, bevel=0.4)
        house(17.5, 21.5, D, 2.4, 4.4, taper=0.2, windows=True)
    with fin("steel"): box((19, D + 2.6, 0), (6, 0.2, 6), bevel=0)
    tops = [stack(x, D, 6.6, 0.85 if k % 3 == 0 else 1.05, 0.08) for k, x in enumerate((13, 6.5, 0, -6.5))]
    vents((9.7, 3.2, -3.2), D, 2.0)
    pole(16, D + 2.4, 13, yard=4.5, r=0.2); pole(-20, D, 8, r=0.16)
    turret(19.4, D + 2.6, 1, 0.10, 1, w=2.1, l=2.0, h=1.4, barrel=3.8); turret(-30, deck_y(-30) + 0.4, 1, 0.10, -1, w=2.1, l=2.0, h=1.4, barrel=3.8)
    side_guns((10, -9.5), D, B, 0.07)
    torpedo_tubes(-13.5, D, n=2); torpedo_tubes(-23, D, n=2)
    with fin("dark"): box((-36, D + 0.4, 1.7), (2.4, 0.8, 0.8), bevel=0.05); box((-36, D + 0.4, -1.7), (2.4, 0.8, 0.8), bevel=0.05)
    for s in (-1, 1): rail(-L / 2 + 2, 19, D, s * (B / 2 - 0.2), h=0.9); boat(-1 + s * 3, D + 1.4, s * 2.7, l=5, w=1.4)
    P.ensign(P.CUL[0], -L / 2 + 0.5, D + 0.4)
    L_SHAFT[0] = 6; screws(-L / 2 + 3.6, 3, B * 0.45, T, 0.9)
    return dict(label="Destroyer", L=L, crew=[(19, D + 2.8, 1.5), (-17, D + .1, 1.6), (-17, D + .1, -1.6)], chimney=tops, hit=D + 3)


def submarine(p):
    L, B, T = 43.0, 4.2, 2.9
    D = iron_hull(L, B, T, deck="hull", water=-0.5, Fb=1.5, Fm=1.0, Fs=0.5, entrance=0.36, run=0.42, rake=2.0, flare=0.0, stern="cruiser", box=0.5, keel_rise=0.6)
    with fin("deck_steel"): prism([(-17, D - 0.05), (19, D + 0.05), (20, D + 0.35), (-18, D + 0.25)], -0.95, 0.95, bevel=0.04)
    with fin("hull"):
        cyly((1.5, D + 1.4, 0), 1.0, 2.4, seg=20); box((-0.6, D + 0.95, 0), (2.6, 1.5, 1.5), bevel=0.35); cyly((1.5, D + 2.65, 0), 1.12, 0.16, seg=20)
    with fin("steel"):
        cyly((0.3, D + 4.2, 0), 0.09, 4.2, seg=8); cyly((-1.2, D + 3.6, 0), 0.07, 3.4, seg=8); box((0.45, D + 6.25, 0), (0.4, 0.22, 0.2), bevel=0)
        for s in (-1, 1): rail(-16, 18, D + 0.25, s * 0.95, h=0.8)
    W.TURRETS.append((7.0, 0.0))
    with grp(("t", 7.0, D, 0.0, 0.0)):
        with fin("dark"): cyly((7, D + 0.8, 0), 0.3, 1.1, seg=10)
    with grp(("n", 7.0, D + 1.4, 7.0, 0.0)):
        with fin("dark"): tube(6.0, 9.4, 0.11, D + 1.4, 0, seg=10, r1=0.06)
    with fin("hull"): box((15.5, -0.9, 0), (1.5, 0.12, 6.6), bevel=0.03); box((-18.5, -1.5, 0), (1.5, 0.12, 5.6), bevel=0.03)
    with fin("dark"):
        for s in (-1, 1): tube(L / 2 - 4.2, L / 2 - 1.9, 0.27, -0.7, s * 0.62, seg=10)
    P.ensign(P.CUL[0], -L / 2 + 2, D + 0.3, staff=2.0)
    L_SHAFT[0] = 4; screws(-L / 2 + 2.6, 2, B * 0.45, T, 0.7)
    return dict(label="Submarine", L=L, crew=[(1.5, D + 2.8, 0), (10, D + .4, 0.4)], chimney=None, hit=D + 2.6)


def troopship(p):
    L, B, T = 176.0, 20.0, 7.6
    D = iron_hull(L, B, T, Fb=12.4, Fm=9.4, Fs=10.2, entrance=0.28, run=0.28, rake=1.5, flare=0.03, stern="cruiser", box=0.42, keel_rise=0.2, upper=8.2)
    with fin("white"):
        house(-46, 42, D, 2.8, 17, taper=0.1, windows=True); house(-40, 38, D + 2.8, 2.7, 16, taper=0.1, windows=True)
        house(28, 37, D + 5.5, 2.6, 12, taper=0.2, windows=True); house(-64, -52, deck_y(-58), 2.6, 12, windows=True)
        box((34, D + 8.2, 0), (4.5, 0.2, 19), bevel=0)
    with fin("deck_teak"):
        box((-1, D + 5.6, 0), (78, 0.18, 16.6), bevel=0)
        for x in (54, 63, -70): box((x, deck_y(x) + 0.5, 0), (5, 1, 5), bevel=0.05)
    S = D + 5.6
    tops = [stack(x, S, 12.5, 2.2, 0.1) for x in (22, 7, -8, -23)]
    vents((15, 0, -15, -30), S, 4.4)
    pole(57, deck_y(57), 33, r=0.4); pole(-58, deck_y(-58) + 2.6, 30, r=0.38)
    P.line_((57, deck_y(57) + 31, 0), (-58, deck_y(-58) + 31, 0), 0.05)     # the wireless aerial
    for s in (-1, 1):
        rail(-L / 2 + 4, L / 2 - 6, D, s * (B / 2 - 0.3), h=1.0)
        for k in range(8): boat(23 - k * 8.2, S + 1.7, s * 7.6, l=7, w=2.0)
    P.ensign(P.CUL[0], -L / 2 + 1, deck_y(-L / 2) + 0.6)
    L_SHAFT[0] = 10; screws(-L / 2 + 5, 3, B * 0.45, T, 2.3)
    return dict(label="Troopship", L=L, crew=[(33, D + 8.4, 0), (46, deck_y(46) + .1, 3), (46, deck_y(46) + .1, -3)], chimney=tops, hit=D + 8, scale=0.4)


SHIPS = {f.__name__: f for f in (steam_corvette, steel_steamer, torpedo_cruiser, battleship, submarine, dreadnought, destroyer, troopship)}
GREY = {"french": "hull_french", "german": "hull_german", "dutch": "hull_dutch", "italian": "hull_italian", "russian": "hull_russian",
        "swedish": "hull_swedish", "ottoman": "hull_ottoman", "south_american": "hull_south_american"}
LIGHT = {c: "hull_light_" + c for c in ("dutch", "french", "german", "italian", "ottoman", "russian", "south_american", "swedish")}
# the navies' Victorian livery for the ships of the 1880s and 90s: side, upper works, funnels
VICTORIAN = {"british": ("iron_black", "white", "buff"), "american": ("white", "buff", "buff"), "french": ("iron_black", "hull_light", "dark"), "german": ("hull_light", "hull_light", "buff"),
             "austrian": ("iron_black", "buff", "buff"), "italian": ("iron_black", "buff", "buff"), "spanish": ("iron_black", "white", "dark"), "russian": ("iron_black", "white", "buff"),
             "swedish": ("white", "white", "buff"), "dutch": ("hull_light", "buff", "buff"), "ottoman": ("iron_black", "white", "dark"), "south_american": ("white", "buff", "buff"),
             "japanese": ("iron_black", "white", "dark"), "chinese": ("iron_black", "buff", "buff")}


def pal(name, c):
    c = c or "british"
    if name == "steam_corvette": return dict(P.pal(c))
    side, up, fun = VICTORIAN[c]
    if name in ("torpedo_cruiser", "battleship"): return {"hull": side, "hull_light": up, "funnel": fun, "bottom": "red", "upper": side}
    if name in ("steel_steamer", "troopship"): return {"hull": "iron_black", "hull_light": "white", "funnel": "buff" if c in ("british", "german", "austrian", "dutch", "swedish", "italian") else "red", "bottom": "red", "upper": "white"}
    g, l = GREY.get(c, "hull"), LIGHT.get(c, "hull_light")
    if name == "destroyer" and c in ("british", "german"): g = "hull_dark"
    if name == "submarine": g = "hull_dark" if c != "british" else "hull_dark_british"
    return {"hull": g, "hull_light": l, "funnel": l, "bottom": "red", "upper": g}


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    W.OUT = args[0]; only = set(args[1:])
    culs = [c for c in VICTORIAN if c in only]
    if not culs and "generic" not in only: culs = list(VICTORIAN)
    for nm in [n for n in SHIPS if n in only] or SHIPS:
        for c in ([None] if "generic" in only or len(culs) == len(VICTORIAN) else []) + culs:
            try:
                P.CUL[0] = c; W.CULTURES = {c: {"pal": pal(nm, c)}}
                W.export(nm, SHIPS[nm], c)
            except Exception as e:
                import traceback; traceback.print_exc(); print("FAILED", nm, c, e)

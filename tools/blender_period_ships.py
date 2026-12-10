"""The ships of 1850-1880, built in Blender at real size and exported to the game's mesh format
(assets/octocraft/train_models/ship_<class>.json; ships are drawn at half size, landing boats at full size).

    blender -b --factory-startup -P tools/blender_period_ships.py -- <out dir> [classes...] [cultures...] [generic]

Classes:
  clipper        a three-masted clipper (cargo, troops, colonists): black hull, gilt line, copper bottom, full sail
  steam_clipper  an auxiliary steam clipper: two masts, a funnel between them, a white strake with painted ports
  man_of_war     a two-decker sailing warship (a ship of the line or big frigate): ochre strakes chequered with gun ports,
                 a broadside of muzzles on each side, a stern gallery
  ironclad       a mastless turret ship of the 1870s (Devastation, Peter the Great, Duilio): low freeboard, a breastwork,
                 two twin turrets, two funnels, a ram bow
  longboat       the flat-bottomed landing boat rowed ashore (Aboukir Bay, 1801; still the way in 1880): 36 men
  flatboat       the horse and gun flatboat: a square-ended scow with a wooden bow ramp (and its _open variant)

Each culture's version flies its ensign and wears its navy's strake colour (the British ochre "Nelson chequer", the
Americans' white, the French black...). Reuses the warship pipeline (tools/blender_warships.py): the hull loft, the
fittings and the exporter with baked ambient occlusion.
"""
import bpy, math, os, sys
from mathutils import Vector
from mathutils.bvhtree import BVHTree

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import blender_guns as G
from blender_guns import fin, grp, box, cyly, tube, prism, loft
import blender_warships as W
from blender_warships import hull, deck_y, house, funnel, rail, screws, boat, ramp, craft_hull, L_SHAFT

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
OUT = ARGS[0] if ARGS else "."
ONLY = set(ARGS[1:])
W.OUT = OUT


# ------------------------------------------------------------------------------------------------ painting

STRAKE = [[]]          # (y0, y1, finish) bands painted along the side, by height
WATER = [0.4]          # copper below this height


def paint_wood(c, n):
    """a wooden hull's finish from a face's centre and normal: deck, copper bottom, the strakes, black sides"""
    if n.y > 0.6 and c.y > 0.5:
        return W.DECK[0]
    if c.y < WATER[0]:
        return "bottom"
    for y0, y1, f in STRAKE[0]:
        if y0 <= c.y < y1:
            return f
    return "hull"


def paint_hull_now(painter):
    o, _, g = G.OBJS[-1]
    G.OBJS[-1] = (o, painter, g)


def side_z(x, y):
    """the hull's half-breadth at (x, y): a ray from far to starboard onto the hull just built"""
    o = HULL_OBJ[0]
    hit = HULL_TREE[0].ray_cast(Vector((x, y, 60)), Vector((0, 0, -1)), 120)
    return hit[0].z if hit[0] is not None else None


HULL_OBJ, HULL_TREE = [None], [None]


def keep_hull():
    o = G.OBJS[-1][0]
    me = G.evaluated(o)
    import bmesh
    bm = bmesh.new(); bm.from_mesh(me)
    HULL_OBJ[0] = o
    HULL_TREE[0] = BVHTree.FromBMesh(bm)


# ------------------------------------------------------------------------------------------------ rigging

def sail(x, y0, y1, w0, w1, belly=0.6, t=0.08, rows=4):
    """a square sail hung from its yard: w1 wide at the head (y1), w0 at the foot (y0), bellied forward"""
    rings = []
    for k in range(rows + 1):
        f = k / rows
        y = y0 + (y1 - y0) * f
        w = w0 + (w1 - w0) * f
        bow = belly * math.sin(math.pi * min(0.95, max(0.05, f)))
        pts = []
        n = 8
        for i in range(n + 1):                                   # the front face, port to starboard
            z = -w / 2 + w * i / n
            pts.append((x + t + bow * (1 - (2 * z / w) ** 2), y, z))
        for i in range(n, -1, -1):                               # the back face
            z = -w / 2 + w * i / n
            pts.append((x - t + bow * (1 - (2 * z / w) ** 2), y, z))
        rings.append(pts)
    with fin("sail"):
        loft(rings, cap=True)


def fore_and_aft(xa, ya, xb, yb, xc, yc, t=0.06):
    """a triangular staysail or jib: a thin plate through three points in the ship's centre plane"""
    with fin("sail"):
        prism([(xa, ya), (xb, yb), (xc, yc)], -t, t, bevel=0)


def spar(a, b, r):
    with fin("spar"):
        W.strut(Vector(a), Vector(b), r)


def line_(a, b, r=0.05):
    with fin("rope"):
        W.strut(Vector(a), Vector(b), r)


def ship_mast(x, deck, h, courses, breadth, rake=0.0, top_w=0.55, shrouds=True):
    """a mast of h metres above the deck with its square sails: courses (a list of sail heights from the bottom up,
    as fractions of h) widths narrowing toward the top; shrouds down to the chain-wales on each side"""
    xt = x - rake * h
    with fin("spar"):
        cyly((x - rake * h / 2, deck + h / 2, 0), 0.45, h, seg=10, r2=0.18)
        box((x - rake * h * 0.3, deck + h * 0.3, 0), (1.6, 0.25, 1.6), bevel=0)           # the tops
        box((x - rake * h * 0.62, deck + h * 0.62, 0), (1.1, 0.2, 1.1), bevel=0)
    w = breadth * 1.9
    for i, (f0, f1) in enumerate(courses):
        ya, yb = deck + h * f0, deck + h * f1
        ww = w * (1 - (1 - top_w) * i / max(1, len(courses) - 1))
        wn = w * (1 - (1 - top_w) * (i + 1) / max(1, len(courses)))
        xx = x - rake * (yb - deck) + 0.6
        spar((xx - 0.3, yb, -ww / 2 - 0.6), (xx - 0.3, yb, ww / 2 + 0.6), 0.16)            # the yard
        sail(xx, ya + 0.3, yb - 0.2, wn, ww)
    if shrouds:
        for s in (-1, 1):
            for k in range(3):
                line_((x - 1.5 + k * 1.5, deck + 0.5, s * breadth / 2), (xt + 0.4 * (k - 1), deck + h * 0.6, s * 0.6), 0.06)
    return (xt, deck + h)


def ensign(cul, x, y, staff=4.0):
    """the ensign on a staff over the stern: a 4 m flag on the tile grid, so the texture fits it exactly"""
    with fin("spar"):
        cyly((x, y + staff / 2, 0), 0.12, staff + 4, seg=8)
    if not cul:
        return
    x0 = math.floor(x / 4) * 4 - 4                                # the flag streams aft from the staff
    y0 = math.floor((y + staff) / 4) * 4
    with fin("flag_" + cul):
        box((x0 + 2, y0 + 2, 0), (4, 4, 0.05), bevel=0)


CUL = [None]


# ------------------------------------------------------------------------------------------------ the ships

def clipper(p, steam=False):
    L, B, T = 64.0, 11.0, 5.5
    W.HULL[0] = "hull"; W.DECK[0] = "deck_teak"
    hull(L, B, T, Fb=7.2, Fm=5.4, Fs=6.4, entrance=0.42, run=0.34, rake=7.0, flare=0.12, stern="cruiser", box=0.25, keel_rise=0.5)
    STRAKE[0] = [(5.0, 5.5, "gilt")] if not steam else [(3.3, 4.6, "strake")]
    WATER[0] = 0.5
    paint_hull_now(paint_wood)
    keep_hull()
    D = deck_y(0)
    with fin("spar"):                                             # the bowsprit and jib-boom
        tube(L / 2 - 4, L / 2 + 14, 0.4, D + 2.2, 0, seg=10, r1=0.18)
    with fin("hull_light"):                                       # the deckhouse and the poop
        house(-4, 6, D, 2.4, 4.6, taper=0.1, bevel=0.05)
    with fin("deck_teak"):
        house(-L / 2 + 1, -L / 2 + 10, deck_y(-L / 2 + 5), 1.4, B * 0.85, bevel=0.05)
    with fin("spar"):                                             # the wheel
        cyly((-L / 2 + 4, deck_y(-L / 2 + 4) + 2.6, 0), 0.7, 0.12, seg=12)
    for s in (-1, 1):
        boat(-10, D + 1.2, s * 2.6, l=6.5, w=1.8)
    rail(-L / 2 + 2, L / 2 - 6, D, B / 2 - 0.2, h=0.9); rail(-L / 2 + 2, L / 2 - 6, D, -B / 2 + 0.2, h=0.9)
    sails = [(0.04, 0.26), (0.28, 0.48), (0.5, 0.68), (0.7, 0.84), (0.86, 0.96)]
    chimney = None
    if steam:
        masts = [(17, 36), (-15, 32)]
        with fin("funnel"):
            top = funnel(0, D + 2.4, 9, 1.1, 1.1, rake=0.08)
        chimney = [top]
        L_SHAFT[0] = 5; screws(-L / 2 + 3.2, 1, B, T, 1.2)
    else:
        masts = [(18, 40), (2, 44), (-15, 36)]
    tops = [ship_mast(x, deck_y(x), h, sails[:4 if h < 38 else 5], B, rake=0.04) for x, h in masts]
    fx, fy = tops[0]
    fore_and_aft(L / 2 + 12, D + 4.5, fx + 0.8, fy - 6, fx + 0.6, D + 10)               # the jibs
    fore_and_aft(L / 2 + 6, D + 3.2, fx + 0.6, fy - 14, fx + 0.6, D + 6)
    for (xa, ya), (xb, yb) in zip(tops, tops[1:]):                                       # stays between the mastheads
        line_((xa, ya - 1, 0), (xb + 1, yb - 12, 0), 0.06)
    line_((fx, fy - 1, 0), (L / 2 + 14, D + 2.3, 0), 0.07)
    mx = masts[-1][0]                                                                    # the spanker on the mizzen
    fore_and_aft(mx - 0.6, D + 3, mx - 0.6, D + 18, -L / 2 + 2, D + 4)
    ensign(CUL[0], -L / 2 - 1.5, deck_y(-L / 2) + 1.0)
    label = "Auxiliary steam clipper" if steam else "Clipper"
    return dict(label=label, L=L, crew=[(-L / 2 + 4.5, deck_y(-L / 2 + 4) + 1.6, 0), (2, D + 0.1, 1.4), (2, D + 0.1, -1.4),
                                        (12, D + 0.1, 1.6), (12, D + 0.1, -1.6)],
                chimney=chimney, hit=D + 3)


def man_of_war(p):
    L, B, T = 62.0, 16.0, 7.0
    W.HULL[0] = "hull"; W.DECK[0] = "deck_teak"
    hull(L, B, T, Fb=11.0, Fm=9.6, Fs=12.6, entrance=0.3, run=0.26, rake=4.0, flare=-0.08, stern="transom", box=0.35, keel_rise=0.45)
    decks = [(3.4, 4.6), (6.2, 7.4)]                                # the gun decks' strakes
    STRAKE[0] = [(a, b, "strake") for a, b in decks]
    WATER[0] = 0.6
    paint_hull_now(paint_wood)
    keep_hull()
    D = deck_y(0)
    # the gun ports along each strake, a muzzle run out of each: a broadside of 2 x 13 a side
    for a, b in decks:
        ym = (a + b) / 2
        for i in range(13):
            x = -L / 2 + 10 + i * 3.4
            for s in (-1, 1):
                z = side_z(x, ym)
                if z is None: continue
                with fin("dark"):
                    box((x, ym, s * (z + 0.02)), (1.0, 0.85, 0.12), bevel=0)
                with fin("iron_black"):
                    box((x, ym, s * (z + 0.7)), (0.32, 0.32, 1.5), bevel=0)
    with fin("strake"):                                             # the stern gallery: windows in a band across the stern
        box((-L / 2 + 0.2, 10.2, 0), (0.4, 1.4, B * 0.7), bevel=0)
    with fin("glass"):
        for k in range(5):
            box((-L / 2 + 0.05, 10.2, -B * 0.28 + k * B * 0.14), (0.2, 0.9, 1.2), bevel=0)
    with fin("deck_teak"):                                          # the quarterdeck and forecastle
        house(-L / 2 + 1, -L / 2 + 18, deck_y(-L / 2 + 9), 1.2, B * 0.92, bevel=0.05)
        house(L / 2 - 14, L / 2 - 3, deck_y(L / 2 - 8), 1.0, B * 0.75, bevel=0.05)
    with fin("spar"):
        tube(L / 2 - 4, L / 2 + 16, 0.55, D + 3.5, 0, seg=10, r1=0.22)
        cyly((-L / 2 + 6, deck_y(-L / 2 + 6) + 2.0, 0), 0.8, 0.14, seg=12)              # the wheel
    for s in (-1, 1):
        boat(-4, D + 1.0, s * 3.4, l=7.5, w=2.0)
    sails = [(0.04, 0.24), (0.26, 0.48), (0.5, 0.68), (0.7, 0.84)]
    masts = [(18, 46), (1, 52), (-17, 40)]
    tops = [ship_mast(x, deck_y(x), h, sails, B, rake=0.03) for x, h in masts]
    fx, fy = tops[0]
    fore_and_aft(L / 2 + 14, D + 5, fx + 0.8, fy - 8, fx + 0.6, D + 12)
    line_((fx, fy - 1, 0), (L / 2 + 16, D + 3.6, 0), 0.08)
    for (xa, ya), (xb, yb) in zip(tops, tops[1:]):
        line_((xa, ya - 1, 0), (xb + 1, yb - 14, 0), 0.07)
    mx = masts[-1][0]
    fore_and_aft(mx - 0.7, D + 4, mx - 0.7, D + 20, -L / 2 + 1, D + 5)
    ensign(CUL[0], -L / 2 - 2.0, deck_y(-L / 2) + 1.2, staff=5)
    W.TURRETS.append((0.0, 0.0))                                   # the broadside: laid as one battery from amidships
    return dict(label="Man-of-war (two-decker)", L=L, crew=[(-L / 2 + 7, deck_y(-L / 2 + 6) + 1.3, 0), (-20, D + 0.1, 2), (-20, D + 0.1, -2),
                                                             (10, D + 0.1, 2), (10, D + 0.1, -2)],
                chimney=None, hit=D + 3, muzzle=[B / 2 + 1.5, 5.4])


def round_turret(x, y, cal, r=4.2, h=3.2):
    """a round turret on the deck: two rifled muzzle-loaders through ports in its face"""
    W.TURRETS.append((x, 0.0))
    with grp(("t", x, y, 0.0, 0.0)):
        with fin("iron_black"):
            cyly((x, y + h / 2, 0), r, h, seg=28)
        with fin("hull_light"):
            cyly((x, y + h + 0.1, 0), r * 0.98, 0.2, seg=28)
        with fin("dark"):
            for s in (-1, 1):
                box((x + r - 0.05, y + h * 0.48, s * 1.1), (0.2, 1.0, 1.0), bevel=0)
    tx, ty = x + r, y + h * 0.48
    with grp(("n", tx, ty, x, 0.0)):
        with fin("iron_black"):
            for s in (-1, 1):
                tube(tx - 0.6, tx + cal * 12, cal * 1.6, ty, s * 1.1, seg=14, r1=cal * 1.1)
    return (tx, ty)


def ironclad(p):
    L, B, T = 87.0, 19.0, 8.0
    W.HULL[0] = "hull"; W.DECK[0] = "deck_teak"
    hull(L, B, T, Fb=2.2, Fm=1.6, Fs=1.6, entrance=0.22, run=0.24, rake=-5.0, flare=0.0, stern="cruiser", box=0.45, keel_rise=0.25)
    STRAKE[0] = []
    WATER[0] = -0.4
    paint_hull_now(lambda c, n: "deck_teak" if n.y > 0.6 and c.y > 0.5 else "bottom" if c.y < -0.4 else "iron_black")
    keep_hull()
    D = deck_y(0)
    with fin("iron_black"):                                        # the breastwork amidships, armoured
        prism([(-22, D), (22, D), (22, D + 3.4), (-22, D + 3.4)], -B / 2 + 1.6, B / 2 - 1.6, bevel=0.1)
    with fin("hull_light"):                                        # the superstructure and flying deck on the breastwork
        house(-10, 10, D + 3.4, 2.6, 7, taper=0.3, windows=True)
        box((0, D + 6.4, 0), (30, 0.3, 11), bevel=0)
    with fin("funnel"):
        t1 = funnel(4, D + 6.0, 9, 1.5, 1.2, rake=0.0)
        t2 = funnel(-4, D + 6.0, 9, 1.5, 1.2, rake=0.0)
    with fin("spar"):
        cyly((0, D + 6.4 + 11, 0), 0.4, 22, seg=10, r2=0.2)        # the signal mast
        box((0, D + 6.4 + 17, 0), (0.3, 0.3, 12), bevel=0)
    for s in (-1, 1):
        boat(-6, D + 6.8, s * 4.6, l=8, w=2.2)
    round_turret(30, D, 0.30)
    round_turret(-30, D, 0.30)
    for xx in (30, -30):
        pass
    rail(-L / 2 + 2, -36, D, B / 2 - 0.4, h=0.8); rail(-L / 2 + 2, -36, D, -B / 2 + 0.4, h=0.8)
    ensign(CUL[0], -L / 2 + 1.5, D + 0.5, staff=4)
    L_SHAFT[0] = 6; screws(-L / 2 + 3.5, 2, B, T, 1.6)
    return dict(label="Ironclad turret ship", L=L, crew=[(0, D + 6.5, 0), (0, D + 6.5, 2), (0, D + 6.5, -2)],
                chimney=[t1, t2], hit=D + 4)


def longboat(p):
    """the flat landing boat: an open, flat-floored boat pulled by oars, 36 soldiers on the thwarts, a coxswain aft"""
    L, B = 11.0, 3.0
    W.HULL[0] = "hull"; W.DECK[0] = "deck_teak"
    D, G_ = 0.2, 1.05
    craft_hull(L, B, -0.5, -0.4, D, G_, bow_rise=1.8, wall=0.12)
    with fin("deck_teak"):
        box((0, D + 0.02, 0), (L - 1.2, 0.04, B - 0.3), bevel=0)
        for i in range(7):                                          # the thwarts
            box((-L / 2 + 1.6 + i * 1.35, D + 0.45, 0), (0.25, 0.06, B - 0.3), bevel=0)
    with fin("spar"):
        for i in range(6):                                          # the oars, out on both sides
            x = -L / 2 + 2.2 + i * 1.35
            for s in (-1, 1):
                W.strut(Vector((x, G_ + 0.1, s * (B / 2 - 0.4))), Vector((x + 0.4, -0.05, s * (B / 2 + 2.8))), 0.05)
        box((-L / 2 + 0.2, 0.2, 0), (0.6, 1.0, 0.08), bevel=0)    # the rudder
    crew = [(-L / 2 + 0.9, D + 0.5, 0)]
    for r in range(12):
        for c in (-0.85, 0.0, 0.85):
            crew.append((4.0 - r * 0.62, D + 0.05, c))
    return dict(label="Landing boat", L=L, crew=crew, chimney=None, hit=G_, ramp=[L / 2, D], beach=True, scale=1.0)


def flatboat(p, opened=False):
    """a horse and gun flatboat: a square-ended scow, rails, a wooden ramp at the bow; pulled by sweeps or towed"""
    L, B = 17.0, 6.0
    W.HULL[0] = "hull"; W.DECK[0] = "deck_teak"
    D, G_ = 0.4, 1.4
    craft_hull(L, B, -0.7, -0.5, D, G_, bow_rise=2.0, wall=0.2)
    with fin("deck_teak"):
        box((0.4, D + 0.02, 0), (L - 3.0, 0.04, B - 0.5), bevel=0)
    with fin("spar"):
        for s in (-1, 1):
            for i in range(4):                                      # the sweeps
                x = -L / 2 + 2.5 + i * 3.5
                W.strut(Vector((x, G_ + 0.1, s * (B / 2 - 0.3))), Vector((x + 0.8, -0.05, s * (B / 2 + 4.0))), 0.07)
        box((-L / 2 + 0.2, 0.3, 0), (0.7, 1.2, 0.1), bevel=0)
    ramp(L / 2 - 0.1, D, 3.6, 2.4, opened, t=0.18)
    crew = [(-L / 2 + 1.0, D + 0.5, 0)]
    return dict(label="Horse and gun flatboat", L=L, crew=crew, chimney=None, hit=G_, ramp=[L / 2, D], beach=True, scale=1.0)


SHIPS = {"clipper": clipper, "steam_clipper": lambda p: clipper(p, True), "man_of_war": man_of_war, "ironclad": ironclad,
         "longboat": longboat, "flatboat": flatboat, "flatboat_open": lambda p: flatboat(p, True)}
GENERIC_ONLY = {"longboat", "flatboat", "flatboat_open"}


# ------------------------------------------------------------------------------------------------ the navies' paint

# strake: the band colour along the gun decks (men-of-war) or the steamer's painted ports; funnel; hull side
NAVIES = {
    "british": ("wood_ochre", "buff"), "american": ("wood_white", "dark"), "french": ("wood_black", "dark"),
    "german": ("wood_white", "buff"), "austrian": ("wood_white", "buff"), "italian": ("wood_white", "dark"),
    "spanish": ("wood_white", "dark"), "russian": ("wood_white", "dark"), "swedish": ("wood_white", "buff"),
    "dutch": ("wood_white", "dark"), "ottoman": ("wood_red", "dark"), "south_american": ("wood_white", "buff"),
    "japanese": ("wood_white", "dark"), "chinese": ("wood_red", "dark"), "indian": ("wood_ochre", "buff"),
}


def pal(c):
    strake, fun = NAVIES.get(c, ("wood_white", "dark"))
    return {"hull": "wood_black", "hull_light": "wood_white", "strake": strake, "gilt": "bronze", "funnel": fun,
            "bottom": "copper", "boot": "copper"}


W.CULTURES = {c: {"pal": pal(c)} for c in NAVIES}
GENERIC_PAL = pal("british")


def export(name, cul):
    CUL[0] = cul
    W.CULTURES[None] = {"pal": GENERIC_PAL}
    if name == "ironclad":                                     # iron: red below the waterline, not copper
        for c in W.CULTURES.values():
            c["pal"] = dict(c["pal"], bottom="red", hull_light="white")
    W.export(name, SHIPS[name], cul)
    for c in W.CULTURES:                                       # back to the wooden ships' paint
        W.CULTURES[c]["pal"] = pal(c) if c else GENERIC_PAL


if __name__ == "__main__":
    classes = [a for a in ONLY if a in SHIPS] or list(SHIPS)
    culs = [a for a in ONLY if a in NAVIES]
    generic = "generic" in ONLY or not culs
    if not culs and "generic" not in ONLY:
        culs = list(NAVIES)
    for nm in classes:
        for cul in ([None] if generic else []) + ([] if nm in GENERIC_ONLY else culs):
            try:
                export(nm, cul)
            except Exception as e:
                import traceback; traceback.print_exc()
                print("FAILED", nm, cul, e)

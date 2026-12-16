"""1850-1880 hand weapons for every culture, built in Blender at real dimensions with the helpers of
blender_guns.py and exported to the game's mesh format (assets/octocraft/train_models/wpn_<kind>_<culture>.json):

    blender -b --factory-startup -P tools/blender_period_guns.py -- <out dir> [names...]

kinds: rifle (the service breech-loader), smg (the cavalry carbine), musket (the muzzle-loading rifle-musket),
marksman (the service rifle with a long sharpshooter's telescope), magazine (the smokeless repeater of 1886-1909).

Breech actions, from period photographs and museum specimens:
  martini   Martini-Henry / Peabody-Martini: a box frame, the lever behind the trigger guard, no hammer
  trapdoor  Springfield 1873 / Snider-Enfield: a breechblock hinged at the front (Springfield) or the side
            (Snider) over the chamber, a side hammer on a lock plate
  bolt      Chassepot, Mauser 1871, Vetterli, Berdan II, Beaumont, Murata: single-shot turning bolts
  rolling   Remington rolling block: a flat frame, the hammer and the rolling breechblock on two pins
  werndl    Werndl M1867: a drum breech turned by a thumb lever, a side hammer
  flint     the smoothbore of 1836 (Brown Bess, Charleville 1822, Potsdam 1809): a flintlock's cock, frizzen and pan
  match     the matchlock still carried in Japan and China in 1836: a serpentine with its slow match, a short curved stock
  musket    Enfield P1853 rifle-musket: percussion lock, three bands, brass furniture, the ramrod
Axes as in blender_guns.py: x toward the muzzle, y up, z to the right; metres; the origin at the trigger.
"""
import os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import blender_guns as G                                    # noqa: E402  (helpers only: its export loop is skipped)
from blender_guns import (fin, grp, prism, tube, box, cylz, cyly, sphere, torus_x, band, trigger_guard,  # noqa: E402
                          sling_swivel, stock_rifle, scope, bolt_action)

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
G.OUT = ARGS[0] if ARGS else "."
ONLY = set(ARGS[1:])


def hammer(x, by, z=0.019, fin_="bright"):
    """a side hammer: the body on its tumbler pin and the spur curling back"""
    with fin(fin_):
        cylz((x, by - 0.012, z), 0.007, 0.006, seg=12)
        prism([(x - 0.004, by - 0.012), (x + 0.006, by - 0.012), (x + 0.012, by + 0.012), (x + 0.004, by + 0.016),
               (x - 0.016, by + 0.018), (x - 0.02, by + 0.012), (x - 0.008, by + 0.008)], z - 0.003, z + 0.003, bevel=0.001)


def lock_plate(x0, x1, by, z=0.0165, fin_="blued"):
    with fin(fin_):
        prism([(x0, by - 0.022), (x1, by - 0.018), (x1 + 0.01, by - 0.006), (x0 + 0.01, by - 0.004)], z - 0.002, z + 0.002,
              bevel=0.0008)


def furniture(p, by, muzzle):
    """barrel, sights, bands, nose cap, ramrod, guard and swivels common to every action"""
    metal = "brass" if p.get("brass") else p.get("steel", "blued")
    with fin(p.get("steel", "blued")):
        tube(p.get("barrel_x", 0.10), muzzle, p.get("barrel_r", 0.011), by, 0, seg=20, r1=p.get("muzzle_r", 0.0085),
             hollow=0.0055)
        rs = p.get("rear_x", 0.2)
        if not p.get("smooth"):                                                      # the ladder rear sight (a smoothbore has none)
            box((rs, by + 0.014, 0), (0.07, 0.007, 0.022), bevel=0.0015)
            box((rs + 0.012, by + 0.026, 0), (0.006, 0.02, 0.02), bevel=0.001)
        box((muzzle - 0.03, by + 0.013, 0), (0.012, 0.009, 0.004), bevel=0.0008)     # the front sight blade
        if p.get("rod", True):
            tube(p["fore"] - 0.02, muzzle - 0.02, 0.0032, by - 0.017, 0, seg=8)        # cleaning rod / ramrod
        box((muzzle - 0.06, by - 0.018, 0.012), (0.03, 0.007, 0.008), bevel=0.001)   # the bayonet lug
    with fin(metal):
        for bx in p.get("bands", [0.4, 0.62]):
            band(bx, 0.019 if bx < muzzle - 0.25 else 0.015, 0.016, by - 0.006)
        tube(p["fore"] - 0.012, p["fore"] + 0.012, 0.0145, by - 0.004, 0, seg=18)      # the nose cap
        trigger_guard(-0.04, 0.05, -0.036, 0.032)
        box((p["butt"] - 0.004, -0.06, 0), (0.009, 0.13, 0.037), bevel=0.0025)       # butt plate
    sling_swivel(p["butt"] + 0.22, -0.088)
    sling_swivel(p.get("bands", [0.4])[0], by - 0.03)


def single_shot(name, p):
    by = p.get("bore_y", 0.022)
    muzzle = p["length"] + p["butt"]
    a = p["action"]
    if a == "bolt":
        q = dict(p, bent=p.get("bent", False), throw=p.get("throw", 0.08), hood=False)
        bolt_action(name, q)
        return
    stock_rifle(dict(p, no_guard=True))
    furniture(p, by, muzzle)
    steel = p.get("steel", "blued")
    if a == "martini":
        with fin(steel):
            prism([(-0.06, by + 0.02), (0.1, by + 0.02), (0.1, -0.042), (0.03, -0.048), (-0.06, -0.03)], -0.017, 0.017,
                  bevel=0.002)                                                    # the box frame
            cylz((0.0, by - 0.012, 0.0), 0.006, 0.038, seg=10)                    # the breechblock pin
            sphere((0.045, by + 0.01, 0.019), 0.004, seg=8)                       # the cocking indicator
        with grp(("b", -0.02, -0.06, 0.0)), fin(steel):                            # the lever, back along the wrist
            prism([(-0.035, -0.046), (0.02, -0.05), (0.02, -0.056), (-0.2, -0.07), (-0.21, -0.064), (-0.04, -0.052)],
                  -0.004, 0.004, bevel=0.0012)
    elif a == "trapdoor":
        snider = p.get("snider", False)
        with fin(steel):
            tube(-0.02, p.get("barrel_x", 0.10), 0.0155, by, 0, seg=20)                # the receiver
        with fin("bright"):
            if snider:                                                             # side-hinged block, hinge on the right
                box((0.04, by + 0.006, 0.0), (0.075, 0.022, 0.026), bevel=0.003)
                tube(0.0, 0.085, 0.004, by + 0.006, 0.016, seg=8)
            else:                                                                  # Allin trapdoor, hinged at the front
                prism([(-0.015, by + 0.012), (0.09, by + 0.014), (0.095, by + 0.024), (0.0, by + 0.028)], -0.012, 0.012,
                      bevel=0.002)
                cylz((0.09, by + 0.016, 0.0), 0.005, 0.03, seg=10)
                box((-0.012, by + 0.03, 0), (0.012, 0.006, 0.01), bevel=0.001)     # the thumb-piece
        lock_plate(-0.12, 0.0, by)
        hammer(-0.03, by)
    elif a == "rolling":
        with fin(steel):
            prism([(-0.05, by + 0.016), (0.075, by + 0.016), (0.075, -0.036), (-0.05, -0.03)], -0.016, 0.016,
                  bevel=0.002)                                                    # the flat frame
        with fin("bright"):
            cylz((0.03, by - 0.004, 0), 0.019, 0.026, seg=18, bevel=0.001)        # the rolling breechblock
            box((0.026, by + 0.02, 0), (0.014, 0.012, 0.012), bevel=0.001)        # its thumb spur
            cylz((-0.008, by - 0.01, 0), 0.016, 0.024, seg=18, bevel=0.001)       # the hammer
            prism([(-0.03, by + 0.004), (-0.012, by + 0.006), (-0.02, by + 0.024), (-0.034, by + 0.022)], -0.005, 0.005,
                  bevel=0.001)
            cylz((0.03, by - 0.004, 0), 0.004, 0.036, seg=8)                      # the two pins
            cylz((-0.008, by - 0.01, 0), 0.004, 0.036, seg=8)
    elif a == "werndl":
        with fin(steel):
            box((0.035, by - 0.004, 0), (0.12, 0.04, 0.034), bevel=0.003)          # the receiver
        with fin("bright"):
            tube(-0.005, 0.07, 0.017, by + 0.008, 0.004, seg=20, bevel=0.001)     # the drum breech
            box((0.0, by + 0.026, 0.008), (0.018, 0.01, 0.024), bevel=0.001)      # its thumb lever
        lock_plate(-0.12, -0.01, by)
        hammer(-0.035, by)
    elif a == "musket":
        with fin(steel):
            box((0.03, by + 0.004, 0.0), (0.05, 0.02, 0.026), bevel=0.003)        # the breech and bolster
            cyly((0.012, by + 0.016, 0.012), 0.0035, 0.012, seg=8)               # the nipple
        lock_plate(-0.14, 0.03, by)
        hammer(0.0, by + 0.004, z=0.016)
    elif a == "flint":
        with fin(steel):
            box((0.03, by + 0.002, 0.0), (0.06, 0.022, 0.028), bevel=0.003)       # the breech
        lock_plate(-0.085, 0.06, by, fin_="bright")
        with fin("bright"):
            cylz((-0.035, by - 0.012, 0.0205), 0.008, 0.007, seg=12)              # the cock: a swan neck on its pin, the jaws at the top
            prism([(-0.041, by - 0.012), (-0.029, by - 0.012), (-0.028, by + 0.010), (-0.018, by + 0.026), (-0.030, by + 0.030),
                   (-0.044, by + 0.012)], 0.017, 0.023, bevel=0.001)
            box((-0.016, by + 0.026, 0.02), (0.022, 0.005, 0.014), bevel=0.001); box((-0.016, by + 0.038, 0.02), (0.022, 0.005, 0.014), bevel=0.001)
            cyly((-0.022, by + 0.038, 0.02), 0.0025, 0.022, seg=8)                # the jaw screw
            prism([(0.012, by + 0.010), (0.040, by + 0.008), (0.040, by + 0.013), (0.020, by + 0.016), (0.016, by + 0.046), (0.009, by + 0.044)],
                  0.014, 0.027, bevel=0.001)                                      # the frizzen, shut over the pan
            prism([(0.030, by - 0.008), (0.062, by - 0.004), (0.062, by), (0.030, by - 0.002)], 0.017, 0.021, bevel=0.0006)      # its spring
        with fin("brass" if p.get("brass") else "bright"):
            box((0.022, by + 0.002, 0.022), (0.030, 0.010, 0.014), bevel=0.002)   # the pan
        with fin("fieldgrey"):
            prism([(-0.014, by + 0.0285), (0.006, by + 0.031), (-0.014, by + 0.0355)], 0.015, 0.025, bevel=0.0005)               # the flint
    elif a == "match":
        with fin("brass"):
            prism([(-0.075, by - 0.02), (0.05, by - 0.016), (0.055, by - 0.004), (-0.07, by - 0.004)], 0.015, 0.0185, bevel=0.0008)  # the brass plate
            prism([(0.030, by - 0.008), (0.042, by - 0.008), (0.036, by + 0.022), (0.012, by + 0.034), (0.008, by + 0.028), (0.026, by + 0.016)],
                  0.019, 0.024, bevel=0.001)                                      # the serpentine, bowing back to the pan
            box((0.006, by + 0.004, 0.02), (0.026, 0.010, 0.014), bevel=0.002)    # the pan and its cover
        with fin("canvas"):
            tube(-0.010, 0.016, 0.0028, by + 0.031, 0.0215, seg=8)                # the slow match
            for k in range(5): torus_x(-0.11 - k * 0.009, by - 0.042, 0, 0.029, 0.0032)      # the rest of it round the wrist
    if p.get("scope"):
        scope(p, by)


def magazine_rifle(name, p):
    """the smokeless repeaters of 1886-1909: a bolt action and, below it, the magazine as each of them had it"""
    muzzle = p["length"] + p["butt"]
    bolt_action(name, dict(p, cap=p.get("cap", muzzle - p["fore"] + 0.012)))       # the nose cap sits on the end of the wood
    by = p.get("bore_y", 0.022)
    if p.get("full_guard"):                                 # the Lee-Enfield: wood over the barrel to the very nose
        with fin(p["wood"]):
            for x0, x1 in ((0.262, p["bands"][0] - 0.01), (p["bands"][0] + 0.012, p["fore"] - 0.004)):
                G.loft([G.section(x, by - 0.006, by + 0.0155, 0.032, 0.024, n=12) for x in (x0, (x0 + x1) / 2, x1)])
    with fin(p.get("steel", "blued")):
        if p.get("clipbox"):                                # Mannlicher, Carcano, Mosin, early Mauser: a fixed box before the guard
            x0, x1, depth = p["clipbox"]
            prism([(x0, -0.028), (x1, -0.028), (x1 - 0.006, -0.036 - depth * 0.8), (x0 + 0.012, -0.036 - depth)], -0.0115, 0.0115, bevel=0.0015)
        if p.get("cover"):                                  # Arisaka: the sliding dust cover over the bolt
            tube(-0.075, 0.12, 0.0185, by, 0, seg=20, bevel=0.0005)
        if p.get("lebel"):                                  # Lebel: a deep steel receiver, the butt and the fore-end joined to it
            prism([(-0.075, by + 0.012), (0.115, by + 0.012), (0.115, -0.034), (-0.05, -0.04), (-0.075, -0.03)], -0.0185, 0.0185, bevel=0.002)
        if p.get("rod_hook"):                               # the stacking rod beside the muzzle
            tube(p["fore"], p["length"] + p["butt"] - 0.02, 0.003, by - 0.012, 0.012, seg=8)


R = dict(butt=-0.43, wood="walnut", pistol=0.0)
M = dict(R, bent=False, knob=0.0085)
MAUSER = dict(M, length=1.235, fore=0.64, bands=[0.38, 0.58], clipbox=(0.0, 0.085, 0.034))
MANNLICHER = dict(M, length=1.272, fore=0.66, bands=[0.40, 0.60], clipbox=(0.0, 0.095, 0.052), handle_x=-0.035, hood=False)
# the Maxim's and Vickers' age: each culture's own, or the one it was sold (docs/TECH_TREE.md, "Weapons by culture")
MAGAZINES = {
    "british": dict(M, length=1.13, fore=0.655, bands=[0.36], box_mag=True, full_guard=True, bent=True, handle_x=-0.055, hood=False, label="SMLE Mk III"),
    "american": dict(M, length=1.097, fore=0.56, bands=[0.32, 0.52], bent=True, handle_x=-0.05, label="Springfield M1903"),
    "french": dict(M, length=1.307, fore=0.70, bands=[0.44, 0.66], lebel=True, no_guard=True, hood=False, handle_x=-0.04, rod_hook=True, label="Lebel Mle 1886/93"),
    "german": dict(M, length=1.25, fore=0.64, bands=[0.38, 0.60], pistol=0.02, hood=False, label="Gewehr 98"),
    "austrian": dict(MANNLICHER, label="Mannlicher M1895"),
    "italian": dict(M, length=1.285, fore=0.68, bands=[0.40, 0.62], clipbox=(-0.005, 0.085, 0.046), handle_x=-0.035, hood=False, label="Carcano M1891"),
    "spanish": dict(MAUSER, clipbox=None, label="Mauser M1893"),
    "russian": dict(M, length=1.306, fore=0.72, bands=[0.42, 0.64], receiver="hex", clipbox=(0.0, 0.085, 0.044), wood="birch", knob=0.009, hood=False,
                    label="Mosin-Nagant M1891"),
    "swedish": dict(MAUSER, length=1.26, clipbox=None, steel="blued", label="Mauser m/96"),
    "dutch": dict(MANNLICHER, length=1.295, clipbox=(0.0, 0.09, 0.046), label="Mannlicher M.95"),
    "ottoman": dict(MAUSER, clipbox=None, pistol=0.02, label="Mauser M1903"),
    "south_american": dict(MAUSER, length=1.24, clipbox=None, pistol=0.02, hood=False, label="Mauser Modelo 1909"),
    "japanese": dict(M, length=1.275, fore=0.68, bands=[0.40, 0.62], wood="beech", cover=True, knob=0.0095, label="Arisaka Type 38"),
    "chinese": dict(MAUSER, length=1.245, jacket=0.0125, label="Hanyang 88"),
}
RIFLES = {
    "british": dict(R, action="martini", length=1.25, fore=0.66, bands=[0.62], label="Martini-Henry Mk II"),
    "american": dict(R, action="trapdoor", length=1.32, fore=0.76, bands=[0.42, 0.7], label="Springfield Model 1873"),
    "french": dict(R, action="bolt", length=1.31, fore=0.72, bands=[0.42, 0.62], bent=True, knob=0.0085,
                   label="Chassepot Mle 1866"),
    "german": dict(R, action="bolt", length=1.345, fore=0.76, bands=[0.44, 0.66], label="Mauser Gewehr 71"),
    "austrian": dict(R, action="werndl", length=1.28, fore=0.72, bands=[0.42, 0.64], label="Werndl M1867"),
    "italian": dict(R, action="bolt", length=1.345, fore=0.76, bands=[0.44, 0.66], label="Vetterli M1870"),
    "spanish": dict(R, action="rolling", length=1.30, fore=0.74, bands=[0.42, 0.66], label="Remington M1871"),
    "russian": dict(R, action="bolt", length=1.35, fore=0.78, bands=[0.44, 0.68], knob=0.009, label="Berdan II M1870"),
    "swedish": dict(R, action="rolling", length=1.25, fore=0.70, bands=[0.42, 0.62], label="Remington m/1867"),
    "dutch": dict(R, action="bolt", length=1.32, fore=0.74, bands=[0.42, 0.66], label="Beaumont M1871"),
    "ottoman": dict(R, action="martini", length=1.25, fore=0.66, bands=[0.42, 0.62], label="Peabody-Martini M1874"),
    "south_american": dict(R, action="rolling", length=1.30, fore=0.74, bands=[0.42, 0.66], label="Remington Rolling Block"),
    "japanese": dict(R, action="bolt", length=1.27, fore=0.70, bands=[0.42, 0.62], wood="beech", label="Murata Type 13"),
    "chinese": dict(R, action="musket", length=1.40, fore=0.84, bands=[0.38, 0.6, 0.8], brass=True,
                    label="Enfield Pattern 1853 rifle-musket"),
    "indian": dict(R, action="trapdoor", snider=True, length=1.25, fore=0.70, bands=[0.4, 0.62], brass=True,
                   label="Snider-Enfield Mk III"),
}
CARBINE_NAMES = {"british": "Martini-Henry cavalry carbine", "american": "Springfield 1873 carbine",
                 "french": "Chassepot carbine", "german": "Mauser Karabiner 71", "austrian": "Werndl carbine",
                 "italian": "Vetterli carbine", "spanish": "Remington carbine", "russian": "Berdan cavalry carbine",
                 "swedish": "Remington carbine m/1870", "dutch": "Beaumont carbine", "ottoman": "Peabody-Martini carbine",
                 "south_american": "Remington carbine", "japanese": "Murata carbine",
                 "chinese": "Enfield cavalry carbine", "indian": "Snider-Enfield carbine"}
MUSKETS = {"british": "Enfield Pattern 1853 rifle-musket", "american": "Springfield Model 1861 rifle-musket",
           "french": "Fusil d'infanterie Mle 1857", "german": "Prussian Minie rifle M1855", "austrian": "Lorenz M1854",
           "italian": "Piedmontese M1860 rifle-musket", "spanish": "Fusil rayado Modelo 1859", "russian": "Six-line rifle M1856",
           "swedish": "Rifle-musket m/1860", "dutch": "Rifle-musket M1855", "ottoman": "Enfield P1853 (Ottoman contract)",
           "south_american": "Enfield P1853 rifle-musket", "japanese": "Enfield P1853 (Minie-ju)",
           "chinese": "Tower percussion musket", "indian": "Enfield Pattern 1853 rifle-musket"}

SMOOTHBORES = {"british": "India Pattern musket (Brown Bess)", "american": "Springfield Model 1822 musket", "french": "Fusil Mle 1822",
               "german": "Potsdam musket M1809", "austrian": "Infantry musket M1798", "italian": "Piedmontese musket M1814",
               "spanish": "Fusil Modelo 1828", "russian": "Infantry musket M1828", "swedish": "Musket m/1815", "dutch": "Infantry musket M1815",
               "ottoman": "Nizam flintlock musket", "south_american": "India Pattern musket (Brown Bess)", "japanese": "Tanegashima matchlock",
               "chinese": "Green Standard matchlock"}

def bayonet(name, p):
    """a bayonet on its own, at the place it takes on the gun: the origin is the muzzle, on the bore's axis"""
    k = p["kind"]
    if k == "socket":                                     # the ring bayonet: a sleeve round the barrel, an elbow, a three-edged blade
        with fin("bright"):
            tube(-0.072, 0.004, 0.0135, 0, 0, seg=18, hollow=0.0105)
            tube(-0.04, -0.034, 0.0155, 0, 0, seg=18, hollow=0.0130)
            grp_path = [(-0.004, 0, 0.012), (0.012, 0, 0.026), (0.03, 0, 0.0285)]
            for q, r in zip(grp_path, grp_path[1:]):
                G.rod(q, r, 0.0052, seg=10)
            blade([(0.026, 0.0075), (0.06, 0.0085), (0.36, 0.0062), (0.43, 0.0035), (0.447, 0.0004)], 0.0285)
    else:
        sabre = k == "sabre"
        L, y, w = (0.57, -0.027, 0.0135) if sabre else (0.385, -0.027, 0.0120)
        with fin("brass" if sabre else "walnut"):         # the grip lies along the barrel, under it
            prism([(-0.128, y - 0.012), (-0.118, y - 0.017), (-0.07, y - 0.012), (-0.012, y - 0.014), (-0.006, y - 0.012), (-0.006, y + 0.009),
                   (-0.128, y + 0.009)], -0.0095, 0.0095, bevel=0.003)
        with fin("bright"):
            box((-0.002, y - 0.004, 0), (0.007, 0.052 if sabre else 0.04, 0.013), bevel=0.0015)   # the crossguard
            torus_x(-0.002, 0, 0, 0.0105, 0.0028, seg=18)                                         # the muzzle ring
            if not sabre:
                box((-0.13, y - 0.002, 0), (0.012, 0.026, 0.017), bevel=0.003)                    # the pommel
            n, up, lo = 16, [], []
            for i in range(n + 1):
                t = i / n
                x = t * L
                bend = (0.010 * __import__("math").sin(t * 6.283) if sabre else 0)                # the yataghan's double curve
                half = w * (1 - 0.12 * t) * (1 if t < 0.86 else max(0.02, (1 - t) / 0.14))
                up.append((x, y + bend + (half if sabre else half * (1 if t < 0.86 else 1))))
                lo.append((x, y + bend - half))
            prism(up + lo[::-1], -0.0022, 0.0022, bevel=0.0009)
            with fin("steel_dark" if "steel_dark" in getattr(G, "FINISHES", {}) else "bright"):
                for z in (-0.0024, 0.0024):                                                       # the fuller
                    box((L * 0.4, y + 0.003, z), (L * 0.62, 0.004, 0.0006), bevel=0)


def blade(st, z):
    """a hollow-ground triangular blade: rings of three edges along x, at z off the bore"""
    import math
    G.loft([[(x, r * math.sin(math.radians(a)), z + r * math.cos(math.radians(a))) for a in (90, 210, 330)] for x, r in st], bevel=0)


GUNS = {"bayonet_" + k: (bayonet, {"kind": k, "label": label, "length": 0.5, "butt": -0.1}) for k, label in
        (("socket", "Socket bayonet"), ("sabre", "Sword bayonet"), ("knife", "Knife bayonet"))}
for c, label in SMOOTHBORES.items():
    matchlock = c in ("japanese", "chinese")
    brass = c in ("british", "german", "ottoman", "south_american", "dutch", "japanese")
    GUNS["smoothbore_" + c] = (single_shot, dict(R, action="match" if matchlock else "flint", length=1.32 if matchlock else 1.45, fore=0.86 if matchlock else 0.88,
                                                 butt=-0.36 if matchlock else -0.43, bands=[0.5] if matchlock else [0.36, 0.6, 0.84], barrel_r=0.0135, muzzle_r=0.0115,
                                                 rear_x=0.14, smooth=True, barrel_x=0.03, brass=brass, steel="blued" if matchlock else "bright",
                                                 wood="beech" if c in ("japanese", "russian", "austrian") else "walnut", label=label))
for c, p in RIFLES.items():
    GUNS["rifle_" + c] = (single_shot, p)
    # (no carbines or sharpshooter's rifles: only the breech-loader and the rifle-musket, 2026-12-10)
    # the muzzle-loading rifle-musket: long, three bands, a percussion lock and the ramrod under the barrel
    GUNS["musket_" + c] = (single_shot, dict(R, action="musket", length=1.40, fore=0.84, bands=[0.38, 0.6, 0.8],
                                             brass=c in ("british", "indian", "ottoman", "chinese", "japanese", "south_american"),
                                             wood=p.get("wood", R.get("wood")), label=MUSKETS[c]))
for c, p in MAGAZINES.items():
    GUNS["magazine_" + c] = (magazine_rifle, p)


def export(name, spec):
    fn, p = spec
    if fn is bayonet:
        G.export(name, spec)
    elif fn in (single_shot, magazine_rifle):                # the base exporter keys bore height off its own builders
        G.export(name, (G.bolt_action if False else fn, dict(p, bore_y=p.get("bore_y", 0.022))))
    else:
        G.export(name, (fn, dict(p, bore_y=0.03)))


for nm, sp in GUNS.items():
    if ONLY and nm not in ONLY:
        continue
    try:
        export(nm, sp)
    except Exception as e:
        import traceback; traceback.print_exc()
        print("FAILED", nm, e)

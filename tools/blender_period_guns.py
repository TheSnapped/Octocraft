"""1850-1880 hand weapons for every culture, built in Blender at real dimensions with the helpers of
blender_guns.py and exported to the game's mesh format (assets/octocraft/train_models/wpn_<kind>_<culture>.json):

    blender -b --factory-startup -P tools/blender_period_guns.py -- <out dir> [names...]

kinds: rifle (the service breech-loader), smg (the cavalry carbine), musket (the muzzle-loading rifle-musket),
marksman (the service rifle with a long sharpshooter's telescope).

Breech actions, from period photographs and museum specimens:
  martini   Martini-Henry / Peabody-Martini: a box frame, the lever behind the trigger guard, no hammer
  trapdoor  Springfield 1873 / Snider-Enfield: a breechblock hinged at the front (Springfield) or the side
            (Snider) over the chamber, a side hammer on a lock plate
  bolt      Chassepot, Mauser 1871, Vetterli, Berdan II, Beaumont, Murata: single-shot turning bolts
  rolling   Remington rolling block: a flat frame, the hammer and the rolling breechblock on two pins
  werndl    Werndl M1867: a drum breech turned by a thumb lever, a side hammer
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
        box((rs, by + 0.014, 0), (0.07, 0.007, 0.022), bevel=0.0015)                 # the ladder rear sight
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
    if p.get("scope"):
        scope(p, by)


R = dict(butt=-0.43, wood="walnut", pistol=0.0)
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

GUNS = {}
for c, p in RIFLES.items():
    GUNS["rifle_" + c] = (single_shot, p)
    short = dict(p, length=round(p["length"] * 0.74, 3), fore=round(p["fore"] * 0.62, 3), bands=[round(p["fore"] * 0.45, 3)],
                 label=CARBINE_NAMES[c])
    GUNS["smg_" + c] = (single_shot, short)
    # the sharpshooter's rifle: the service rifle with a long brass-bodied telescope along the left of the barrel
    GUNS["marksman_" + c] = (single_shot, dict(p, label=p["label"] + " with telescope",
                                               scope=dict(x=(-0.16, 0.42), r=0.0085, eye=0.012, obj=0.013, z=-0.018,
                                                          h=0.03, rings=[-0.06, 0.3], finish="brass")))
    # the muzzle-loading rifle-musket: long, three bands, a percussion lock and the ramrod under the barrel
    GUNS["musket_" + c] = (single_shot, dict(R, action="musket", length=1.40, fore=0.84, bands=[0.38, 0.6, 0.8],
                                             brass=c in ("british", "indian", "ottoman", "chinese", "japanese", "south_american"),
                                             wood=p.get("wood", R.get("wood")), label=MUSKETS[c]))


def export(name, spec):
    fn, p = spec
    if fn in (single_shot,):                # the base exporter keys bore height off its own builders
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

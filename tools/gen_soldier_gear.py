"""Soldiers' helmets and field kit as extra cuboids on the player model, in the skin's own pixel style (the "3D skin"
look: boxes a pixel or two proud of the head and body, painted pixel by pixel), one set per army.

    python tools/gen_soldier_gear.py

Writes
  assets/octocraft/gear/<culture>.json                 the cubes, per body part (head, body, right_leg, left_leg)
  assets/octocraft/textures/entity/soldier_gear/<culture>.png   their texture (128 x 128, box UV like a skin)

client/SoldierRenderer draws them on the soldier, each set following its part as it turns and swings.

Units and axes are the player model's: pixels, y down, the face looking to -z, +x the soldier's LEFT. The head
spans x -4..4, y -8..0, z -4..4 about the neck; the body x -4..4, y 0..12, z -2..2 from the neck down; each leg
x -2..2, y 0..12, z -2..2 from the hip. Shapes follow the reference photographs in octocraft_refs/soldiers.
"""
import json
import os
import random

from gen_skins import rgb, shade
from gen_soldier_skins import UNIFORMS

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft")
TW = TH = 128


class Cube:
    def __init__(self, part, o, s, mat, grow=(0, 0, 0), detail=None, rot=None, pivot=None):
        self.part, self.o, self.s, self.mat = part, o, s, mat
        self.grow = grow if isinstance(grow, (tuple, list)) else (grow, grow, grow)
        self.detail, self.rot, self.pivot = detail, rot, pivot
        self.uv = None


def C(part, o, s, mat, grow=0, **kw):
    return Cube(part, o, s, mat, grow, **kw)


# ------------------------------------------------------------------------------------------------ helmets

def vents(face, x, y, w, h):
    """the Stahlhelm's ventilation lug high on each side of the shell, and the army eagle decal on the left"""
    if face in ("left", "right") and y == 1 and x == w // 2 + 1:
        return "dark"
    if face == "left" and y == 1 and x in (w // 2 - 2, w // 2 - 1):
        return "decal"


def m33_side(face, x, y, w, h):
    """the M33's vent hole halfway up each side, and the branch badge stencilled in black on the front"""
    if face in ("left", "right") and y == 1 and x == w // 2:
        return "dark"
    if face == "front" and y in (0, 1) and x in (w // 2 - 1, w // 2):
        return "dark"


def rivet_front(face, x, y, w, h):
    if face == "front" and y == h - 1 and x == w // 2:
        return "dark"


def star(face, x, y, w, h):
    cx = w // 2 - 1                      # a five-pixel star: a plus on the front of the shell
    if face == "front" and (x, y) in ((cx, 0), (cx - 1, 1), (cx, 1), (cx + 1, 1), (cx, 2)):
        return "badge"


def rim_line(face, x, y, w, h):
    """a rolled edge: the bottom row of the side faces a shade darker"""
    if face in ("front", "back", "left", "right") and y == h - 1:
        return "edge"


def both(*fs):
    def f(*a):
        for g in fs:
            r = g(*a)
            if r: return r
    return f


def stahlhelm(swedish=False):
    """M35/M40: a deep stepped dome, a short visor over the brows, the skirt flared out over the ears and down
    the neck. The Swedish m/37 has the same outline without the step and the flare."""
    H = "head"
    cs = [C(H, (-3, -9, -3), (6, 1, 6), "helm", 0.35),                       # the crown
          C(H, (-4, -8, -4), (8, 3, 8), "helm", 0.55, detail=None if swedish else vents),   # the shell
          C(H, (-4, -5, -5.4), (8, 1, 1), "helm", (0.4, 0, 0), detail=rim_line),            # the visor
          C(H, (-5.3, -5, -3), (1, 4, 8), "helm", detail=rim_line),             # skirt over the right ear
          C(H, (4.3, -5, -3), (1, 4, 8), "helm", detail=rim_line),              # and the left
          C(H, (-5.3, -5, 4.3), (11, 4, 1), "helm", (0.2, 0, 0), detail=rim_line)]  # down the neck
    if not swedish:
        cs += [C(H, (-6, -2, -2), (1, 1, 6), "helm", (0, 0, 0)),               # the flared lip
               C(H, (5, -2, -2), (1, 1, 6), "helm", (0, 0, 0)),
               C(H, (-5, -2, 5), (10, 1, 1), "helm")]
    return cs


def m37():
    """Swedish m/37: a smooth round dome with a short, even outward flare all round, a touch longer at the back"""
    H = "head"
    return [C(H, (-3, -9, -3), (6, 1, 6), "helm", 0.4),
            C(H, (-4, -8, -4), (8, 3, 8), "helm", 0.6, detail=rivet_front),
            C(H, (-4, -5, -5.1), (8, 1, 1), "helm", (0.6, -0.1, 0), detail=rim_line),
            C(H, (-5.1, -5, -3), (1, 3, 8), "helm", (0, 0, 0.1)),
            C(H, (4.1, -5, -3), (1, 3, 8), "helm", (0, 0, 0.1)),
            C(H, (-5, -5, 4.1), (10, 3, 1), "helm", (0.1, 0, 0)),
            C(H, (-5.5, -2.4, -3), (1, 1, 8), "helm", (0, -0.25, 0)),
            C(H, (4.5, -2.4, -3), (1, 1, 8), "helm", (0, -0.25, 0)),
            C(H, (-5, -2, 4.6), (10, 1, 1), "helm", (0.5, -0.2, 0.1))]


def brodie():
    """British Mk II: a shallow bowl on the crown and a wide flat brim all round"""
    H = "head"
    return [C(H, (-3, -10, -3), (6, 1, 6), "helm", 0.3),
            C(H, (-4, -9, -4), (8, 1, 8), "helm", 0.5),
            C(H, (-6, -8, -6), (12, 1, 12), "helm", (0.4, -0.25, 0.4), detail=rim_line)]


def m1():
    """US M1: a deep round dome, the rim level at the brows, lower over the ears and the neck"""
    H = "head"
    return [C(H, (-3, -9, -3), (6, 1, 6), "helm", 0.4),
            C(H, (-4, -8, -4), (8, 3, 8), "helm", 0.6),
            C(H, (-4, -5, -5.3), (8, 1, 1), "helm", (0.5, -0.1, 0), detail=rim_line),
            C(H, (-5.1, -5, -3), (1, 3, 8), "helm", (0, 0, 0.1), detail=rim_line),
            C(H, (4.1, -5, -3), (1, 3, 8), "helm", (0, 0, 0.1), detail=rim_line),
            C(H, (-5, -5, 4.1), (10, 3, 1), "helm", (0.1, 0, 0), detail=rim_line)]


def ssh40():
    """Soviet SSh-40: a round dome, a short brow, the sides well down past the ears, a small flare all round"""
    H = "head"
    return [C(H, (-3, -9, -3), (6, 1, 6), "helm", 0.4),
            C(H, (-4, -8, -4), (8, 3, 8), "helm", 0.6),
            C(H, (-4, -5, -5.2), (8, 1, 1), "helm", (0.6, 0, 0), detail=rim_line),
            C(H, (-5.1, -5, -3), (1, 4, 8), "helm", (0, 0, 0.1)),
            C(H, (4.1, -5, -3), (1, 4, 8), "helm", (0, 0, 0.1)),
            C(H, (-5, -5, 4.1), (10, 4, 1), "helm", (0.1, 0, 0)),
            C(H, (-5.6, -1.6, -3), (1, 1, 8), "helm", (0, -0.2, 0)),
            C(H, (4.6, -1.6, -3), (1, 1, 8), "helm", (0, -0.2, 0)),
            C(H, (-5, -1.6, 4.6), (10, 1, 1), "helm", (0.4, -0.2, 0))]


def adrian(badge=True, wide=0.0):
    """French M26 / Belgian M31 Adrian: a round crown with the comb along the top, and a riveted brim with a long
    peak in front and behind and a narrow one at the sides"""
    H = "head"
    cs = [C(H, (-3, -9, -3), (6, 1, 6), "helm", 0.35),
          C(H, (-4, -8, -4), (8, 3, 8), "helm", 0.5),
          C(H, (-1, -10.1, -4), (2, 1, 8), "helm", (-0.2, 0, 0), detail=rim_line),       # the comb
          C(H, (-4.5, -5.6, -7), (9, 1, 3), "helm", (wide, -0.25, wide), detail=rim_line),       # the front peak
          C(H, (-4.5, -5.6, 4), (9, 1, 3), "helm", (wide, -0.25, wide), detail=rim_line),        # the back peak
          C(H, (-5.5, -5.6, -4), (1, 1, 8), "helm", (wide, -0.25, 0), detail=rim_line),
          C(H, (4.5, -5.6, -4), (1, 1, 8), "helm", (wide, -0.25, 0), detail=rim_line)]
    if badge:
        cs.append(C(H, (-0.5, -7.2, -4.75), (1, 2, 1), "badge", (-0.1, -0.2, -0.35)))   # the grenade badge
    return cs


def m33():
    """Italian M33: a smooth round dome, low over the sides and the neck, with a slight flare and no brim"""
    H = "head"
    return [C(H, (-3, -9, -3), (6, 1, 6), "helm", 0.4),
            C(H, (-4, -8, -4), (8, 3, 8), "helm", 0.6, detail=m33_side),
            C(H, (-4, -5, -5.1), (8, 1, 1), "helm", (0.6, -0.2, 0), detail=rim_line),
            C(H, (-5.1, -5, -2), (1, 4, 7), "helm", (0, 0, 0.1), detail=rim_line),
            C(H, (4.1, -5, -2), (1, 4, 7), "helm", (0, 0, 0.1), detail=rim_line),
            C(H, (-5, -5, 4.1), (10, 5, 1), "helm", (0.1, 0, 0), detail=rim_line)]


def type90():
    """Japanese Type 90: a round dome with a narrow brim turned out all round and the star on the front"""
    H = "head"
    return [C(H, (-3, -9, -3), (6, 1, 6), "helm", 0.4),
            C(H, (-4, -8, -4), (8, 3, 8), "helm", 0.6, detail=star),
            C(H, (-5, -5, -5.6), (10, 1, 1), "helm", (0.2, -0.25, 0)),
            C(H, (-5, -4.5, 4.6), (10, 1, 1), "helm", (0.2, -0.25, 0)),
            C(H, (-5.6, -4.8, -5), (1, 1, 10), "helm", (0, -0.25, 0.2)),
            C(H, (4.6, -4.8, -5), (1, 1, 10), "helm", (0, -0.25, 0.2))]


# ------------------------------------------------------------------------------------------------ 1850-1880 headgear
# "helm" is the headgear's main colour, "head2" its band / plate / trim (UNIFORMS helmet and head2)

def plate(face, x, y, w, h):
    """a brass plate or cockade on the front"""
    if face == "front" and x in (w // 2 - 1, w // 2) and 1 <= y <= h - 2:
        return "badge"


def band(face, x, y, w, h):
    if face != "top" and face != "bottom" and y == h - 1:
        return "trim"


def shako():
    """a stiff cylindrical shako (British 1869, Austrian, Swedish m/1845, Dutch): taller than the head, a flat top,
    a peak, a brass plate and a pompon"""
    H = "head"
    return [C(H, (-4, -13, -4), (8, 5, 8), "helm", (0.35, 0, 0.35), detail=both(plate, band)),
            C(H, (-4, -8.4, -5.6), (8, 1, 2), "boot", (0.3, -0.3, 0)),                     # the leather peak
            C(H, (-0.5, -14.5, -4.6), (1, 2, 1), "trim", (0.1, 0, 0.1))]                    # the pompon


def kepi(tall=True):
    """the kepi (French, American forage cap, Italian, Spanish ros, Japanese): a crown sloping forward over a band,
    a short flat peak"""
    H = "head"
    cs = [C(H, (-4, -10, -4), (8, 2, 8), "trim", (0.4, 0, 0.4)),                              # the band
          C(H, (-3.5, -12 if tall else -11, -3.2), (7, 2 if tall else 1, 7), "helm", (0.3, 0, 0.2)),   # the crown
          C(H, (-4, -8.2, -5.8), (8, 1, 2), "boot", (0.3, -0.35, 0))]                         # the peak
    return cs


def pickelhaube():
    """Prussian M1867/1871 leather helmet: a round black shell, front and rear peaks, the brass eagle plate, the
    spike on a cross base"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 3, 8), "helm", 0.6, detail=plate),
            C(H, (-3, -11, -3), (6, 1, 6), "helm", 0.4),
            C(H, (-4, -7.4, -6), (8, 1, 2), "helm", (0.4, -0.3, 0)),                           # front peak
            C(H, (-4, -7.4, 4.2), (8, 1, 2), "helm", (0.4, -0.3, 0)),                          # neck peak
            C(H, (-1, -12, -1), (2, 1, 2), "trim", 0.1),                                       # the cross base
            C(H, (-0.5, -14.5, -0.5), (1, 3, 1), "trim", (0, 0, 0))]                           # the spike


def cap():
    """Russian peaked cap (furazhka) of the 1870s: a wide flat top over a coloured band, a small black peak"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 2, 8), "trim", (0.4, 0, 0.4)),
            C(H, (-5, -11, -5), (10, 1, 10), "helm", (0.2, 0, 0.2)),
            C(H, (-4, -8.2, -5.6), (8, 1, 2), "boot", (0.3, -0.35, 0))]


def fez():
    """the Ottoman fez: a red truncated cone, flat top, a black tassel to the back"""
    H = "head"
    return [C(H, (-3.5, -11, -3.5), (7, 3, 7), "helm", (0.3, 0, 0.3)),
            C(H, (-3, -12, -3), (6, 1, 6), "helm", 0.1),
            C(H, (-0.5, -12, 2.5), (1, 4, 1), "trim", -0.1)]


def turban():
    """a sepoy's turban: wound bands round the head, a coloured end"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 2, 8), "helm", (0.6, 0, 0.6),
              detail=lambda f, x, y, w, h: "edge" if (x + y) % 3 == 0 and f != "top" else None),
            C(H, (-3.5, -12, -3.5), (7, 2, 7), "helm", (0.4, 0, 0.4)),
            C(H, (-1, -12.6, -4.2), (2, 2, 1), "trim", 0.1)]


def kasa():
    """the Qing soldier's conical rattan hat with a red tassel at the crown"""
    H = "head"
    return [C(H, (-7, -8.5, -7), (14, 1, 14), "helm", (0, -0.2, 0)),
            C(H, (-5, -9.5, -5), (10, 1, 10), "helm", 0),
            C(H, (-3, -10.5, -3), (6, 1, 6), "helm", 0),
            C(H, (-1, -11.5, -1), (2, 1, 2), "trim", 0.2)]


def busby():
    """the hussar's or gunner's fur busby, the coloured bag falling to the side, a plume in front"""
    H = "head"
    return [C(H, (-4, -13, -4), (8, 5, 8), "helm", (0.45, 0, 0.45), detail=lambda f, x, y, w, h: "edge" if (x * 3 + y) % 4 == 0 else None),
            C(H, (2.5, -13, -2), (2, 4, 4), "trim", 0),
            C(H, (-0.5, -16, -4.4), (1, 3, 1), "trim", 0.1)]


def dragoon():
    """the dragoon or Household Cavalry helmet: a metal skull, a crest and a falling horsehair plume"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 3, 8), "helm", 0.55, detail=plate),
            C(H, (-4, -7.4, -6), (8, 1, 2), "helm", (0.4, -0.3, 0)),
            C(H, (-0.5, -12, -3), (1, 2, 6), "badge", 0.1),
            C(H, (-1, -12, 2), (2, 7, 2), "trim", 0.2)]


def crested():
    """the cuirassier's or dragoon's steel helmet with a high crest and a horsetail"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 3, 8), "helm", 0.55),
            C(H, (-4, -7.4, -6), (8, 1, 2), "helm", (0.4, -0.3, 0)),
            C(H, (-0.5, -13, -4), (1, 3, 8), "badge", 0.1),
            C(H, (-1, -12, 3.5), (2, 7, 1), "trim", 0.2)]


def czapka():
    """the uhlan's czapka: a skull cap and the square mortarboard top"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 2, 8), "helm", 0.45, detail=plate), C(H, (-3, -12, -3), (6, 2, 6), "helm", 0),
            C(H, (-4.5, -13, -4.5), (9, 1, 9), "trim", 0), C(H, (-4, -7.6, -6), (8, 1, 2), "boot", (0.3, -0.35, 0))]


def ballhelm():
    """the Prussian gunner's pickelhaube: a ball in place of the spike"""
    cs = pickelhaube()[:-1]
    return cs + [C("head", (-1, -14, -1), (2, 2, 2), "trim", 0)]


def pickelhaube_plume():
    """the Guard's pickelhaube with the parade plume falling from the spike"""
    return pickelhaube() + [C("head", (-1.5, -16, -1.5), (3, 4, 3), "gaiter", 0.2)]


def feather_bonnet():
    """the Highland feather bonnet: a tall drum of black ostrich plumes, the diced band, the hackle"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 2, 8), "trim", 0.4, detail=lambda f, x, y, w, h: "dark" if (x // 2 + y) % 2 else None),
            C(H, (-4, -16, -4), (8, 6, 8), "helm", 0.7, detail=lambda f, x, y, w, h: "light" if (x * 3 + y) % 5 == 0 else None),
            C(H, (2.5, -15, -3), (2, 4, 1), "badge", 0)]


def slouch():
    """the Hardee or slouch hat, the brim turned up on one side"""
    H = "head"
    return [C(H, (-6, -7.6, -6), (12, 1, 12), "helm", (0, -0.4, 0)), C(H, (-4, -11, -4), (8, 3, 8), "helm", 0.3, detail=band),
            C(H, (-6, -10, -2), (1, 3, 5), "helm", 0)]


def corsican():
    """the Austrian jäger's corsican hat: the brim up on the left, a bunch of black cock feathers"""
    H = "head"
    return [C(H, (-6, -7.6, -6), (12, 1, 12), "helm", (0, -0.4, 0)), C(H, (-4, -11, -4), (8, 3, 8), "helm", 0.3),
            C(H, (3, -13, -2), (2, 5, 4), "trim", 0.2)]


def bersaglieri():
    """the bersaglieri's round hat with its great plume of capercaillie feathers over the right side"""
    H = "head"
    return [C(H, (-6, -7.6, -6), (12, 1, 12), "helm", (0, -0.4, 0)), C(H, (-4, -10, -4), (8, 2, 8), "helm", 0.3),
            C(H, (-6, -12, -2), (3, 4, 6), "trim", 0.3, detail=lambda f, x, y, w, h: "light" if (x + y) % 3 == 0 else None)]


def chechia():
    """the zouave's red chechia with its long tassel, a turban wound round it"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 2, 8), "helm", 0.5), C(H, (-3, -11, -3), (6, 1, 6), "helm", 0.2),
            C(H, (-1, -11, 2), (2, 6, 1), "trim", 0)]


def papakha():
    H = "head"
    return [C(H, (-4, -12, -4), (8, 4, 8), "helm", 0.6, detail=lambda f, x, y, w, h: "edge" if (x * 3 + y * 5) % 4 == 0 else None),
            C(H, (-3, -12.6, -3), (6, 1, 6), "trim", 0)]


def gaucho_hat():
    H = "head"
    return [C(H, (-6, -7.6, -6), (12, 1, 12), "helm", (0, -0.4, 0)), C(H, (-4, -9.6, -4), (8, 2, 8), "helm", 0.3)]


def jingasa():
    H = "head"
    return [C(H, (-7, -8.6, -7), (14, 1, 14), "helm", (0, -0.3, 0)), C(H, (-3, -9.6, -3), (6, 1, 6), "helm", 0),
            C(H, (-1, -9.4, -7.2), (2, 1, 1), "trim", 0)]


def qing_official():
    H = "head"
    return [C(H, (-5, -9.4, -5), (10, 2, 10), "helm", 0.1), C(H, (-4, -10.6, -4), (8, 1, 8), "trim", 0.2),
            C(H, (-1, -12.2, -1), (2, 2, 2), "badge", 0.1)]


def sarik():
    H = "head"
    return [C(H, (-4, -10, -4), (8, 2, 8), "helm", 0.8, detail=lambda f, x, y, w, h: "edge" if (x + y) % 3 == 0 and f != "top" else None),
            C(H, (-3, -12, -3), (6, 2, 6), "trim", 0.2)]


def bell_shako():
    """the bell-topped shako of the 1820s and 1830s (British 1829, French, American 1832): wider at the top than at the head,
    the plate, the peak and a ball tuft"""
    H = "head"
    return [C(H, (-4, -11, -4), (8, 3, 8), "helm", (0.35, 0, 0.35), detail=plate),
            C(H, (-5, -13.6, -5), (10, 3, 10), "helm", (0, 0, 0), detail=lambda f, x, y, w, h: "light" if f not in ("top", "bottom") and y == 0 else None),
            C(H, (-4, -8.4, -5.6), (8, 1, 2), "boot", (0.3, -0.3, 0)),
            C(H, (-1, -16.4, -5), (2, 3, 2), "trim", 0)]


def tall_shako():
    """the tall straight shako (Prussian, Austrian, Russian, Swedish of the 1830s) with its cockade and pompon"""
    H = "head"
    return [C(H, (-4, -14, -4), (8, 6, 8), "helm", (0.35, 0, 0.35), detail=plate),
            C(H, (-4, -15, -4), (8, 1, 8), "helm", (0.6, -0.2, 0.6)),
            C(H, (-4, -8.4, -5.6), (8, 1, 2), "boot", (0.3, -0.3, 0)),
            C(H, (-1, -17, -4.8), (2, 2, 2), "trim", 0)]


def plume_shako():
    """the Guard's shako with its tall plume"""
    return tall_shako()[:-1] + [C("head", (-1, -21, -4.8), (2, 7, 2), "trim", 0.1)]


def crested_roman():
    """the heavy cavalry's helmet of the 1830s: a metal skull, a high comb and a fur or horsehair crest along it"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 3, 8), "helm", 0.55, detail=plate),
            C(H, (-4, -7.4, -6), (8, 1, 2), "helm", (0.4, -0.3, 0)),
            C(H, (-0.5, -13, -4.4), (1, 3, 9), "badge", 0.1),
            C(H, (-1.5, -15, -5), (3, 3, 10), "trim", 0.3), C(H, (-1.5, -12.5, 4.2), (3, 7, 1), "trim", 0.3)]


def chapeau():
    """the officer's cocked hat, worn fore and aft, with its plume"""
    H = "head"
    return [C(H, (-4, -9, -4), (8, 2, 8), "helm", 0.4), C(H, (-1.5, -11, -6), (3, 3, 12), "helm", 0.1),
            C(H, (-2.5, -10, -4), (5, 2, 8), "helm", 0.1), C(H, (-0.5, -13, -4), (1, 2, 6), "trim", 0.3)]


def service_cap():
    """the peaked service cap of 1905-1918: a wide soft top, the band in the cloth, a badge, a short peak"""
    H = "head"
    return [C(H, (-4, -9.6, -4), (8, 2, 8), "helm", (0.4, 0, 0.4), detail=plate2),
            C(H, (-5, -10.8, -5), (10, 1, 10), "helm", (0.1, 0.15, 0.1), detail=rim_line),
            C(H, (-4, -8, -5.8), (8, 1, 2), "boot", (0.3, -0.35, 0))]


def plate2(face, x, y, w, h):
    if face == "front" and x in (w // 2 - 1, w // 2):
        return "trim"


def field_cap():
    """the Austro-Hungarian field cap: a soft cloth cap, its flaps buttoned up in front, a cloth peak"""
    H = "head"
    return [C(H, (-4, -11, -4), (8, 3, 8), "helm", 0.35, detail=lambda f, x, y, w, h: "trim" if f == "front" and y == 0 and x in (3, 4) else ("edge" if y == 1 and f != "top" else None)),
            C(H, (-4, -8.2, -5.6), (8, 1, 2), "helm", (0.2, -0.3, 0), detail=rim_line)]


def alpine():
    """the mountain troops' field cap with blackcock feathers at the side"""
    return field_cap() + [C("head", (3.6, -15, 0), (1, 6, 2), "trim", 0.1)]


def campaign_hat():
    """the American campaign hat: a flat brim, a tall crown pinched into four, the coloured cord"""
    H = "head"
    return [C(H, (-6, -7.8, -6), (12, 1, 12), "helm", (0.3, -0.35, 0.3), detail=rim_line), C(H, (-4, -10, -4), (8, 2, 8), "helm", 0.25, detail=band),
            C(H, (-3, -12, -3), (6, 2, 6), "helm", 0.2, detail=lambda f, x, y, w, h: "edge" if x in (w // 2 - 1, w // 2) else None)]


def glengarry():
    """the Highlanders' glengarry: a boat of dark cloth fore and aft, the badge, ribbons behind"""
    H = "head"
    return [C(H, (-3, -10.4, -4), (6, 3, 8), "helm", (0.6, 0, 0.6)), C(H, (-0.5, -11, -3), (1, 1, 6), "trim", 0), C(H, (3, -9.6, -2.5), (1, 2, 2), "badge", 0),
            C(H, (-1, -8, 4.4), (2, 4, 1), "helm", (0, 0, -0.3))]


def tricorne():
    """the Swedish m/1910 hat: a three-cornered brim turned up against a low crown"""
    H = "head"
    return [C(H, (-4, -10, -4), (8, 3, 8), "helm", 0.3), C(H, (-6, -8, -5), (12, 1, 10), "helm", (0, -0.3, 0)),
            C(H, (-6, -10.6, -3), (1, 3, 8), "helm", 0.05, detail=rim_line, rot=(0, 0.35, 0), pivot=(-5.5, -9, 5)),
            C(H, (5, -10.6, -3), (1, 3, 8), "helm", 0.05, detail=rim_line, rot=(0, -0.35, 0), pivot=(5.5, -9, 5)),
            C(H, (-5, -10.6, 4.6), (10, 3, 1), "helm", 0.05, detail=rim_line), C(H, (-1, -10, -4.6), (2, 2, 1), "trim", 0)]


def kabalak():
    """the Ottoman kabalak: khaki cloth wound round a wicker frame, pinched to a ridge on top"""
    H = "head"
    wound = lambda f, x, y, w, h: "edge" if f != "top" and (x + y * 3) % 5 == 0 else None
    return [C(H, (-4, -9.6, -4), (8, 3, 8), "helm", 0.75, detail=wound), C(H, (-3, -11.4, -4), (6, 1, 8), "helm", 0.35, detail=wound),
            C(H, (-1, -12.2, -4), (2, 1, 8), "helm", 0.1), C(H, (-4, -6.6, -5.6), (8, 1, 1), "helm", (0.3, -0.2, 0))]


def stahlhelm16():
    """the German M1916: as stahlhelm, with the stout lug on each side that held the brow plate"""
    cs = stahlhelm()
    cs[1].detail = None
    return cs + [C("head", (-5.4, -7.6, -0.8), (1, 1, 1), "helm", 0), C("head", (4.4, -7.6, -0.8), (1, 1, 1), "helm", 0)]


def adrian_star():
    return adrian(False) + [C("head", (-1, -7.4, -4.9), (2, 2, 1), "badge", (-0.2, -0.2, -0.3))]


def adrian_plume():
    """the bersagliere's steel helmet, the feathers still on its right side"""
    return adrian(False) + [C("head", (-6, -9, -2), (2, 6, 4), "trim", 0.2), C("head", (-6.5, -4, -1), (2, 3, 3), "trim", 0.1)]


HELMETS = {"service_cap": service_cap, "field_cap": field_cap, "alpine": alpine, "campaign_hat": campaign_hat, "glengarry": glengarry,
           "tricorne": tricorne, "kabalak": kabalak, "brodie": brodie, "stahlhelm": stahlhelm16, "adrian": adrian, "round_helm": m37,
           "adrian_plain": lambda: adrian(False), "adrian_star": adrian_star, "adrian_plume": adrian_plume,
           "bell_shako": bell_shako, "tall_shako": tall_shako, "plume_shako": plume_shako, "crested_roman": crested_roman,
           "chapeau": chapeau, "shako": shako, "kepi": kepi, "pickelhaube": pickelhaube, "cap": cap, "fez": fez, "turban": turban,
           "kasa": kasa, "busby": busby, "dragoon": dragoon, "crested": crested, "czapka": czapka, "ballhelm": ballhelm,
           "pickelhaube_plume": pickelhaube_plume, "feather_bonnet": feather_bonnet, "slouch": slouch,
           "corsican": corsican, "bersaglieri": bersaglieri, "chechia": chechia, "papakha": papakha,
           "gaucho": gaucho_hat, "jingasa": jingasa, "qing_official": qing_official, "sarik": sarik}


# ------------------------------------------------------------------------------------------------ field kit

B = "body"
R, L = -1, 1          # the soldier's right is -x, his left +x


def flap(face, x, y, w, h):
    """a pouch: the lid over the top third with a dark line under it and a stud"""
    if face == "front":
        if y == max(1, h // 3): return "edge"
        if y < max(1, h // 3): return "light"
        if x == w // 2 and y == max(1, h // 3) + 1: return "metal"


def buckle(face, x, y, w, h):
    if face == "front" and 0 < x < w - 1: return "metal"


def belt(mat="web", y=8, metal_buckle=True):
    return [C(B, (-4, y, -2), (8, 1, 4), mat, (0.35, 0.15, 0.35)),
            C(B, (-1, y - 0.25, -2.9), (2, 1, 1), "metal" if metal_buckle else mat, (0, 0.25, -0.3))]


def pouches(n, x0, step, y=8, w=2, h=2, mat="web", z=-3.0, d=1):
    """n pouches along the belt at the front from x0, step apart"""
    return [C(B, (x0 + i * step, y - 0.3, z), (w, h, d), mat, (0, 0, 0.05), detail=flap) for i in range(n)]


def strap(x, mat="web", front=True, back=True, top=0):
    """a brace from the belt up over the shoulder and down the back"""
    cs = []
    if front: cs.append(C(B, (x, top, -2.4), (1, 8 - top, 1), mat, (0, 0, -0.3)))
    cs.append(C(B, (x, -0.4, -2), (1, 1, 4), mat, (0, -0.3, 0.3)))
    if back: cs.append(C(B, (x, top, 1.4), (1, 8 - top, 1), mat, (0, 0, -0.3)))
    return cs


def pack(x, y, w, h, d, mat, roll=None):
    cs = [C(B, (x, y, 2.2), (w, h, d), mat, 0.1, detail=flap)]
    if roll:
        cs.append(C(B, (x - 0.5, y - 2, 2.4), (w + 1, 2, 2), roll, 0.1))
    return cs


def canteen(side, mat="felt", z=1.4):
    return [C(B, (side * 4.6 - 1, 8.5, z), (2, 3, 2), mat, (-0.1, 0, -0.2)),
            C(B, (side * 4.6 - 0.5, 7.6, z + 0.5), (1, 1, 1), "metal", -0.1)]


def side_bag(side, mat, y=8.5):
    return [C(B, (side * 4.3 - (1.5 if side > 0 else 1.5), y, 0.6), (3, 3, 2), mat, (0, 0, 0.1), detail=flap)]


def german():
    cs = belt("web", metal_buckle=True)
    cs += pouches(2, -3.9, 1.45, w=1, h=2) + pouches(2, 2.4, 1.45, w=1, h=2)
    # the Y-straps: over both shoulders to the pouches, meeting at a ring on the back, one strap down the spine
    cs += strap(-2.6, back=False) + strap(1.6, back=False)
    cs += [C(B, (-2.6, 0, 1.4), (1, 3, 1), "web", (0, 0, -0.3), rot=(0, 0, -0.5), pivot=(-2.1, 0, 1.9)),
           C(B, (1.6, 0, 1.4), (1, 3, 1), "web", (0, 0, -0.3), rot=(0, 0, 0.5), pivot=(2.1, 0, 1.9)),
           C(B, (-0.5, 2.5, 1.4), (1, 6, 1), "web", (0, 0, -0.3)),
           C(B, (-0.5, 2.2, 1.6), (1, 1, 1), "metal", -0.2)]
    cs += [C(B, (-1.5, 1.2, 2.2), (3, 2, 1), "messtin", 0.1)]                                   # the mess tin, high
    cs += [C(B, (-4.1, 9.0, 1.5), (3, 3, 2), "canvas", 0.1, detail=flap)]                     # the bread bag, right rear
    cs += canteen(R, "felt", z=2.6)
    cs += [C(B, (-3.0, 6.6, 2.3), (6, 2, 2), "can", 0,                                         # the gas-mask canister
             detail=lambda f, x, y, w, h: "edge" if f in ("front", "back", "top", "bottom") and x in (1, 4) else None)]
    cs += [C(B, (2.8, 8.8, 1.0), (1, 3, 2), "web", 0.1),                                       # the shovel, left rear
           C(B, (2.8, 11.8, 1.5), (1, 2, 1), "wood", -0.2)]
    cs += bayonet(L)
    return cs


def bayonet(side, z=0.4):
    """the bayonet in its frog on the hip, hilt up"""
    x = side * 4.3 - 0.5
    return [C(B, (x, 8.6, z), (1, 4, 1), "blade", (0, 0, -0.2)), C(B, (x, 8.0, z), (1, 1, 1), "wood", (0, 0, -0.1))]


def british():
    cs = belt("web", metal_buckle=False)
    cs += [C(B, (-3.8, 3, -3.4), (3, 3, 1), "web", (0, 0, 0.2), detail=flap),                  # the basic pouches
           C(B, (0.8, 3, -3.4), (3, 3, 1), "web", (0, 0, 0.2), detail=flap)]
    cs += strap(-2.8, front=True, back=True, top=0) + strap(1.8, front=True, back=True, top=0)
    cs += pack(-3, 1, 6, 5, 2, "web")
    cs += canteen(R, "felt", z=1.6)
    cs += bayonet(L)
    return cs


def american():
    cs = belt("web", metal_buckle=True)
    cs += pouches(3, -4.1, 1.1, w=1, h=2, d=1, z=-2.9) + pouches(3, 1.9, 1.1, w=1, h=2, d=1, z=-2.9)
    cs += strap(-2.6) + strap(1.6)
    cs += pack(-2.5, 1, 5, 7, 2, "web", roll="wool")                                         # the M1928 haversack
    cs += [C(B, (-1, 8.5, 4.3), (2, 3, 1), "metal", -0.1)]                                     # the shovel on it
    cs += canteen(R, "felt", z=1.0)
    return cs


def soviet():
    cs = belt("web", metal_buckle=True)
    cs += pouches(1, -3.6, 0, w=2, h=2) + pouches(1, 1.6, 0, w=2, h=2)
    cs += [C(B, (-3, 4, 2.2), (6, 4, 2), "canvas", 0.2,                                       # the veshmeshok
             detail=lambda f, x, y, w, h: "edge" if y == 0 and f != "top" else None)]
    # the greatcoat roll (skatka) over the left shoulder, across the chest and the back to the right hip
    cs += [C(B, (2.2, -0.3, -3.6), (2, 13, 2), "greatcoat", 0.2, rot=(0, 0, 0.55), pivot=(3.2, -0.3, -2.6)),
           C(B, (2.2, -0.3, 1.6), (2, 13, 2), "greatcoat", 0.2, rot=(0, 0, 0.55), pivot=(3.2, -0.3, 2.6)),
           C(B, (2.2, -1.4, -2.2), (2, 2, 5), "greatcoat", (0.2, 0.2, 0.3))]
    cs += canteen(R, "canvas", z=1.2)
    cs += side_bag(L, "canvas")
    return cs


def french():
    cs = belt("web", metal_buckle=True)
    cs += pouches(1, -3.8, 0, w=2, h=2) + pouches(1, 1.8, 0, w=2, h=2)
    cs += [C(B, (-1.5, 7.7, 2.2), (3, 2, 1), "web", 0.05, detail=flap)]                        # the rear pouch
    cs += strap(-3) + strap(2)
    cs += [C(B, (-4.5, 9, 0.2), (2, 3, 3), "canvas", 0.1, detail=flap),                       # the musettes
           C(B, (2.5, 9, 0.2), (2, 3, 3), "canvas", 0.1, detail=flap)]
    cs += [C(B, (-5.2, 7.6, 1.8), (1, 3, 3), "felt", 0.1)]                                     # the round bidon
    cs += pack(-3, 1, 6, 5, 2, "canvas", roll="roll")
    return cs


def italian():
    cs = belt("web", metal_buckle=True)
    cs += pouches(2, -3.9, 1.5, w=1, h=2, d=1) + pouches(2, 2.4, 1.5, w=1, h=2, d=1)
    cs += strap(-2.6) + strap(1.6)
    cs += side_bag(L, "canvas")
    cs += canteen(R, "felt", z=1.4)
    cs += bayonet(L, z=1.8)
    return cs


def belgian():
    """Belgian 1940: brown leather belt and two front pouches, haversack and water bottle on the right, bayonet left"""
    cs = belt("web", metal_buckle=True)
    cs += pouches(1, -3.7, 0, w=2, h=2) + pouches(1, 1.7, 0, w=2, h=2)
    cs += strap(-2.6) + strap(1.6)
    cs += side_bag(R, "canvas")
    cs += canteen(R, "felt", z=2.3)
    cs += bayonet(L)
    return cs


def japanese():
    cs = belt("web", metal_buckle=True)
    cs += pouches(1, -3.6, 0, w=2, h=2) + pouches(1, 1.6, 0, w=2, h=2)
    cs += [C(B, (-1.5, 7.7, 2.2), (3, 2, 1), "web", 0.1, detail=flap)]                        # the reserve pouch
    # no Y-straps: the haversack's sling over the right shoulder and the canteen's over the left cross on the chest
    cs += [C(B, (-3.1, -0.2, -2.8), (1, 11, 1), "canvas", (0, 0, -0.3), rot=(0, 0, -0.62), pivot=(-2.6, -0.2, -2.3)),
           C(B, (2.1, -0.2, -2.8), (1, 11, 1), "canvas", (0, 0, -0.3), rot=(0, 0, 0.62), pivot=(2.6, -0.2, -2.3))]
    cs += side_bag(L, "canvas")
    cs += canteen(R, "felt", z=1.0)
    cs += pack(-3, 1.5, 6, 5, 2, "canvas", roll="roll")
    cs += bayonet(L, z=1.8)
    return cs


def swedish():
    """Swedish m/39: brown leather belt and front pouches, haversack and water bottle on the right, bayonet left"""
    cs = belt("web", metal_buckle=True)
    cs += pouches(2, -3.9, 1.5, w=1, h=2, d=1) + pouches(2, 2.4, 1.5, w=1, h=2, d=1)
    cs += strap(-2.6) + strap(1.6)
    cs += side_bag(R, "canvas")
    cs += canteen(R, "felt", z=2.3)
    cs += bayonet(L)
    return cs


def argentine():
    """Argentine: brown leather belt and front pouches for the Mauser's clips, water bottle right, bayonet left"""
    cs = belt("web", metal_buckle=True)
    cs += pouches(2, -3.9, 1.5, w=1, h=2, d=1) + pouches(2, 2.4, 1.5, w=1, h=2, d=1)
    cs += strap(-2.6) + strap(1.6)
    cs += canteen(R, "felt", z=1.6)
    cs += bayonet(L)
    return cs


def plain(roll="roll"):
    cs = belt("web", metal_buckle=True)
    cs += pouches(2, -3.9, 1.5, w=1, h=2, d=1) + pouches(2, 2.4, 1.5, w=1, h=2, d=1)
    cs += strap(-2.6) + strap(1.6)
    cs += pack(-3, 1.5, 6, 5, 2, "canvas", roll=roll)
    cs += canteen(R, "felt", z=1.6)
    return cs


def period(knapsack=True, cross=True, side=True):
    """1850-1880 infantry kit: the waist belt with its plate, a cartridge box at the back, the bayonet in its frog,
    crossbelts or braces, a knapsack with the greatcoat (or blanket) rolled on top, a haversack and a canteen"""
    cs = belt("web", metal_buckle=True)
    cs += [C(B, (-1.5, 6.4, 2.2), (3, 2, 1), "web", 0.1, detail=flap)]                         # the cartridge box
    cs += [C(B, (-3.5, 6.6, -2.8), (2, 1, 1), "web", 0.1), C(B, (1.5, 6.6, -2.8), (2, 1, 1), "web", 0.1)]  # front pouches
    if cross:
        cs += [C(B, (-3.1, -0.2, -2.8), (1, 11, 1), "web", (0, 0, -0.3), rot=(0, 0, -0.62), pivot=(-2.6, -0.2, -2.3)),
               C(B, (2.1, -0.2, -2.8), (1, 11, 1), "web", (0, 0, -0.3), rot=(0, 0, 0.62), pivot=(2.6, -0.2, -2.3))]
    else:
        cs += strap(-2.6) + strap(1.6)
    if knapsack:
        cs += pack(-3, 1, 6, 5, 2, "canvas", roll="greatcoat")
    if side:
        cs += side_bag(R, "canvas")
        cs += canteen(R, "felt", z=2.3)
    cs += bayonet(L)
    return cs


KITS = {
    "british": lambda: period(),
    "american": lambda: period(knapsack=False, cross=False),     # blanket roll over the shoulder instead
    "french": lambda: period(),
    "german": lambda: period(cross=False),
    "austrian": lambda: period(),
    "italian": lambda: period(),
    "spanish": lambda: period(knapsack=False),
    "russian": lambda: period(knapsack=False, cross=False) + [
        C(B, (2.2, -0.3, -3.6), (2, 13, 2), "greatcoat", 0.2, rot=(0, 0, 0.55), pivot=(3.2, -0.3, -2.6)),
        C(B, (2.2, -0.3, 1.6), (2, 13, 2), "greatcoat", 0.2, rot=(0, 0, 0.55), pivot=(3.2, -0.3, 2.6))],
    "swedish": lambda: period(),
    "dutch": lambda: period(),
    "ottoman": lambda: period(knapsack=False),
    "south_american": lambda: period(knapsack=False),
    "japanese": lambda: period(),
    "chinese": lambda: period(knapsack=False, cross=False, side=False),
    "indian": lambda: period(knapsack=False),
}


def sabre(side=L):
    """the sabre in its steel scabbard slung from the belt on the left hip"""
    x = side * 4.4 - 0.5
    return [C(B, (x, 8, -0.5), (1, 9, 1), "metal", (0, 0, -0.15), rot=(0.35, 0, 0), pivot=(x + 0.5, 8, 0)),
            C(B, (x, 7, -1.2), (1, 2, 1), "badge", -0.1)]


def gas_mask(kind):
    """how the gas mask is carried: the satchel on the breast, the fluted tin, or a bag at the side"""
    if kind == "chest":
        return [C(B, (-2.5, 1.6, -4.2), (5, 4, 2), "canvas", 0, detail=flap)]
    if kind == "tin":
        return [C(B, (-6, 7.6, 1), (2, 4, 2), "can", 0, detail=lambda f, x, y, w, h: "edge" if y % 2 else None)]
    if kind == "bag":
        return [C(B, (-6.2, 7.4, -1.6), (2, 3, 4), "canvas", 0, detail=flap)]
    return []


def field_kit(kind, u):
    """1914-1918: rifle (pouches, braces, pack, water bottle, spade), trooper, gunner, field_officer (Sam Browne), storm (two bags
    of grenades, no pack)"""
    g = gas_mask(u.get("gas"))
    if kind == "trooper":                      # a cartridge bandolier across the breast, the sword
        return belt("web") + [C(B, (-3.1, -0.2, -2.8), (1, 11, 1), "web", (0.3, 0, -0.2), rot=(0, 0, -0.62), pivot=(-2.6, -0.2, -2.3), detail=lambda f, x, y, w, h: "edge" if y % 2 else None)] + sabre() + g
    if kind == "gunner":
        return belt("web") + side_bag(R, "canvas") + bayonet(L) + (g if u.get("gas") != "bag" else [])
    if kind == "field_officer":
        return belt("web") + [C(B, (-3.1, -0.2, -2.8), (1, 11, 1), "web", (0, 0, -0.3), rot=(0, 0, -0.62), pivot=(-2.6, -0.2, -2.3)),
                              C(B, (-5.4, 7.6, -1), (1, 4, 2), "web", 0.1, detail=flap), C(B, (4, 8, -1), (1, 3, 3), "canvas", 0.1, detail=flap)] + g
    cs = belt("web") + pouches(2, -3.9, 1.5, w=1, h=2, d=1) + pouches(2, 2.4, 1.5, w=1, h=2, d=1) + strap(-2.6) + strap(1.6) + bayonet(L)
    if kind == "storm":
        return cs + [C(B, (-6, 2, -1.5), (2, 5, 3), "canvas", 0, detail=flap), C(B, (4, 2, -1.5), (2, 5, 3), "canvas", 0, detail=flap)] + g
    if u.get("roll"):                          # the Russian greatcoat rolled over the shoulder
        cs += [C(B, (2.2, -0.3, -3.6), (2, 13, 2), "greatcoat", 0.2, rot=(0, 0, 0.55), pivot=(3.2, -0.3, -2.6)),
               C(B, (2.2, -0.3, 1.6), (2, 13, 2), "greatcoat", 0.2, rot=(0, 0, 0.55), pivot=(3.2, -0.3, 2.6))]
    else:
        cs += pack(-3, 1, 6, 6, 2, "canvas", roll="greatcoat")
    return cs + (canteen(R, "felt", z=2.3) if u.get("gas") != "tin" else []) + [C(B, (3.8, 8.4, 1.6), (1, 4, 2), "metal", (0, 0, 0))] + g


def dress_kit(kind, culture):
    """the field kit of a dress: cavalry (crossbelt, pouch and sabre), artillery (belt, pouch, the short sword),
    officer (sash belt, sabre, a pistol holster), light (light infantry: no knapsack); None: the army's own"""
    if kind == "cavalry":
        return belt("web") + [C(B, (-3.1, -0.2, -2.8), (1, 11, 1), "web", (0, 0, -0.3), rot=(0, 0, -0.62), pivot=(-2.6, -0.2, -2.3)),
                              C(B, (-1.5, 6.4, 2.2), (3, 2, 1), "web", 0.1, detail=flap)] + sabre()
    if kind == "artillery":
        return belt("web") + [C(B, (-1.5, 6.4, 2.2), (3, 2, 1), "web", 0.1, detail=flap)] + side_bag(R, "canvas") + bayonet(L)
    if kind == "officer":
        return sabre() + [C(B, (-4.6, 8, -1), (1, 3, 2), "boot", 0, detail=flap)]
    if kind == "light":
        return period(knapsack=False)
    if kind == "foot":                         # the Japanese foot: a sword through the sash, a cartridge box
        return [C(B, (-1.5, 6.4, 2.2), (3, 2, 1), "web", 0.1, detail=flap)] + sabre()
    if kind == "crossed":                      # 1836: the crossed belts are on the coat, the knapsack high on the back
        return [C(B, (-2.5, 7.4, 2.2), (4, 3, 1), "boot", 0.1, detail=flap), C(B, (-4, 0, 2.2), (8, 6, 2), "boot", 0.05),
                C(B, (-4, -2.2, 2.2), (8, 2, 2), "greatcoat", 0.1)] + side_bag(R, "canvas") + bayonet(L)
    return KITS[culture]()


def legs(kind):
    """boots, puttees or gaiters as a skin-tight sleeve round the lower leg, a turn-down or a rolled top"""
    cs = []
    for part in ("right_leg", "left_leg"):
        if kind == "tall":                     # riding boots to the knee, the top cut high in front
            cs += [C(part, (-2, 5, -2), (4, 7, 4), "boot", 0.3), C(part, (-2, 4, -2.6), (4, 1, 1), "boot", (0.3, 0.2, 0))]
        if kind == "spats":
            cs += [C(part, (-2, 9, -2), (4, 3, 4), "gaiter", 0.25)]
        if kind == "puttees":
            cs += [C(part, (-2, 5, -2), (4, 5, 4), "puttee", 0.22, detail=lambda f, x, y, w, h: "edge" if y % 2 == 0 else None),
                   C(part, (-2, 10, -2), (4, 2, 4), "boot", 0.3)]
        if kind == "boots":                    # marching boots to mid-calf
            cs += [C(part, (-2, 7, -2), (4, 5, 4), "boot", 0.3), C(part, (-2, 11, -3), (4, 1, 1), "boot", (0.3, 0.3, 0))]
        elif kind == "gaiters":                # canvas leggings laced up the side
            cs += [C(part, (-2, 7, -2), (4, 4, 4), "gaiter", 0.25, detail=lambda f, x, y, w, h: "edge" if f in ("left", "right") and x == w // 2 else None),
                   C(part, (-2, 11, -2), (4, 1, 4), "boot", 0.3)]
        # "shoes" and "cloth": trousers to the shoe, painted on the skin only
    return cs


# ------------------------------------------------------------------------------------------------ texture

# colours from the reference notes (octocraft_refs/soldiers/NOTES.md): helmet paint and webbing per army
def palette(u, culture):
    helm = rgb(u["helmet"])
    web = rgb(u["web"])
    cloth = rgb(u["cloth"])
    canvas = {"german": "#6e6e55", "italian": "#6e6e55", "french": "#9c8b62", "russian": "#8b7c55",
              "east_asian": "#8f8160", "ottoman": "#c9bc93", "dutch": "#7a7356"}.get(culture, "#8e8560")
    felt = {"german": "#6b5940", "french": "#6c7680", "russian": "#7a6c48"}.get(culture, "#7c6c48")
    boot = "#2a211b" if culture in ("german", "swedish", "russian") else "#4a3424"
    return {"helm": helm, "web": web, "canvas": rgb(canvas), "felt": rgb(felt), "metal": rgb("#6e6e6a"),
            "can": rgb("#4e5546"), "wood": rgb("#7a5634"), "wool": rgb("#5e5a40"),
            "roll": shade(cloth, 0.85), "greatcoat": rgb("#6b5e4c"), "messtin": rgb("#4e5341"), "blade": rgb("#1e1e1e"),
            "decal": rgb("#b8b8b0"), "trim": rgb(u["head2"]), "badge": rgb("#c8a040"),
            "boot": rgb(boot), "gaiter": rgb(u.get("gaiter") or "#e8e4d8"), "puttee": shade(cloth, 0.88)}


def paint(img, cube, pal, rnd):
    dx, dy, dz = cube.s
    u, v = cube.uv
    faces = {"top": (u + dz, v, dx, dz), "bottom": (u + dz + dx, v, dx, dz), "right": (u, v + dz, dz, dy),
             "front": (u + dz, v + dz, dx, dy), "left": (u + dz + dx, v + dz, dz, dy),
             "back": (u + 2 * dz + dx, v + dz, dx, dy)}
    base = pal[cube.mat]
    for face, (x0, y0, w, h) in faces.items():
        f = {"top": 1.12, "bottom": 0.7, "front": 1.0, "back": 0.86, "left": 0.92, "right": 0.92}[face]
        for y in range(h):
            for x in range(w):
                c = shade(base, f * rnd.uniform(0.93, 1.06))
                k = cube.detail(face, x, y, w, h) if cube.detail else None
                if k == "dark": c = shade(base, 0.55)
                elif k == "edge": c = shade(base, f * 0.75)
                elif k == "light": c = shade(base, f * 1.1)
                elif k == "metal": c = pal["metal"]
                elif k == "badge": c = pal["badge"]
                elif k == "decal": c = pal["decal"]
                elif k == "trim": c = pal["trim"]
                img[int(y0 + y)][int(x0 + x)] = c


def pack_uv(cubes):
    """shelf-pack each cube's box-UV rectangle (2(dx+dz) wide, dz+dy tall) into the texture"""
    x = y = row = 0
    for c in sorted(cubes, key=lambda c: -(c.s[2] + c.s[1])):
        dx, dy, dz = c.s
        w, h = 2 * (dx + dz), dz + dy
        if x + w > TW:
            x, y, row = 0, y + row, 0
        c.uv = (x, y)
        x += w
        row = max(row, h)
    if y + row > TH:
        raise SystemExit("gear texture overflow")


def main():
    import sys
    from gen_soldier_skins import ERAS
    eras = [a for a in sys.argv[1:] if a in ERAS]               # naming an era writes only that one
    if not eras:
        write(None)
    for era in eras or ERAS:
        write(era)


def write(era):
    from gen_textures import png
    from gen_soldier_skins import dress_kinds, uniform_for, ERAS
    gdir = os.path.join(ROOT, "gear", era or "")
    tdir = os.path.join(ROOT, "textures", "entity", "soldier_gear", era or "")
    os.makedirs(gdir, exist_ok=True)
    os.makedirs(tdir, exist_ok=True)
    k = 0
    if era:
        jobs = [(c, d) for c in ERAS[era] for d in [None] + dress_kinds(c) if ERAS[era][c].get(d or "infantry")]
    else:
        jobs = [(c, None) for c in UNIFORMS] + [(c, d) for c in UNIFORMS for d in dress_kinds(c)]
    for culture, dress in jobs:
        u = uniform_for(culture, dress, era)
        key = culture if dress is None else culture + "_" + dress
        kit = u.get("kit")
        if era == "1836" and kit is None and u.get("cross"):
            kit = "crossed"
        cubes = HELMETS[u["shape"]]() + (field_kit(kit, u) if kit in ("rifle", "trooper", "gunner", "field_officer", "storm") else dress_kit(kit, culture)) + legs(u["leg"])
        for c in cubes:
            c.s = tuple(int(v) for v in c.s)
        pack_uv(cubes)
        img = [[(0, 0, 0, 0) for _ in range(TW)] for _ in range(TH)]
        rnd = random.Random(culture)
        pal = palette(u, culture)
        for c in cubes:
            paint(img, c, pal, rnd)
        png(os.path.join(tdir, key + ".png"), img)
        parts = {}
        for c in cubes:
            e = {"o": [round(v, 3) for v in c.o], "s": list(c.s), "uv": list(c.uv), "g": [round(v, 3) for v in c.grow]}
            if c.rot: e["rot"], e["pivot"] = list(c.rot), list(c.pivot)
            parts.setdefault(c.part, []).append(e)
        with open(os.path.join(gdir, key + ".json"), "w") as fh:
            json.dump({"tw": TW, "th": TH, "parts": parts}, fh, indent=1)
        k += 1
    print("soldier gear", era or "1854", k)


if __name__ == "__main__":
    main()

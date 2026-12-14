"""3D headgear for the townsfolk and native peoples: the brims, crowns, cones and plumes a 64x64 skin cannot hold
(a silk hat's tall crown, a sombrero's brim, the kasa's cone, the poke bonnet framing the face, the kokoshnik, the
Manchu liangbatou), as cubes on the head in the skin's pixel style, the way the soldiers' helmets are drawn
(tools/gen_soldier_gear.py, client/SoldierRenderer.GearLayer).

Used by gen_skins.py: every person whose last hat() is one of SHAPES gets
  assets/octocraft/gear/citizen/<style>_<n>.json                 the cubes (part "head")
  assets/octocraft/textures/entity/citizen_gear/<style>_<n>.png  their texture (64x64 box UV)
and client/CitizenRenderer draws them (CitizenGearLayer); a skin without a file is drawn bare as before.

Units are the player model's: pixels, y down, the face looking to -z. The head spans x -4..4, y -8..0, z -4..4.
"""
import json
import os
import random

from skinlib import rgb, shade

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "octocraft")
GEAR_DIR = os.path.join(ROOT, "gear", "citizen")
TEX_DIR = os.path.join(ROOT, "textures", "entity", "citizen_gear")
SOLDIER_GEAR_DIR = os.path.join(ROOT, "gear")
SOLDIER_TEX_DIR = os.path.join(ROOT, "textures", "entity", "soldier_gear")
TW = TH = 64


class Cube:
    def __init__(self, o, s, mat, grow=0.0, detail=None, rot=None, pivot=None):
        self.o, self.s, self.mat = o, tuple(int(v) for v in s), mat
        self.grow = grow if isinstance(grow, (tuple, list)) else (grow, grow, grow)
        self.detail, self.rot, self.pivot = detail, rot, pivot
        self.uv = None


C = Cube


def band(face, x, y, w, h):
    """the lowest row of the sides in the band colour"""
    return "b" if face not in ("top", "bottom") and y == h - 1 else None


def weave(face, x, y, w, h):
    return "d" if (x + y) % 2 == 0 else None


def ribs(face, x, y, w, h):
    """the kasa's or a cone's radial ribs on top"""
    if face == "top" and (x == y or x == w - 1 - y or x == w // 2):
        return "d"
    return None


def fur(face, x, y, w, h):
    return "d" if (x * 3 + y * 5) % 4 == 0 else None


def both(*fs):
    def f(face, x, y, w, h):
        for g in fs:
            k = g(face, x, y, w, h)
            if k:
                return k
        return None
    return f


def brim_hat(crown_h, brim_w, crown_w=8, top_inset=False, dent=False, y_brim=-7.2):
    """a felt or straw hat: a flat brim brim_w across and a crown crown_h high"""
    cs = [C((-brim_w / 2, y_brim, -brim_w / 2), (brim_w, 1, brim_w), "a", (0, -0.4, 0), detail=lambda f, x, y, w, h: "d" if f == "top" and (x in (0, w - 1) or y in (0, h - 1)) else None),
          C((-crown_w / 2, y_brim - crown_h, -crown_w / 2), (crown_w, crown_h, crown_w), "a", (0.3, 0, 0.3), detail=both(band, (lambda f, x, y, w, h: "d" if f == "top" and x == w // 2 else None) if dent else (lambda *a: None)))]
    if top_inset:
        cs.append(C((-crown_w / 2 + 1, y_brim - crown_h - 1, -crown_w / 2 + 1), (crown_w - 2, 1, crown_w - 2), "a", 0))
    return cs


def shape(kind):
    """kind -> list of cubes, or None (drawn on the skin only)"""
    if kind == "tophat":
        return [C((-5, -7.4, -5), (10, 1, 10), "a", (0, -0.45, 0)),
                C((-4, -14, -4), (8, 6, 8), "a", (0.25, 0, 0.25), detail=lambda f, x, y, w, h: "b" if f not in ("top", "bottom") and y == h - 2 else ("l" if f == "front" and x == 1 and y < h - 2 else None))]
    if kind == "welsh":                                            # taller, the crown tapering a little
        return [C((-6, -7.4, -6), (12, 1, 12), "a", (0, -0.45, 0)),
                C((-4, -13, -4), (8, 5, 8), "a", (0.2, 0, 0.2)),
                C((-3, -15, -3), (6, 2, 6), "a", (0.3, 0, 0.3))]
    if kind == "bowler":
        return [C((-5, -7.2, -5), (10, 1, 10), "a", (0, -0.4, 0)),
                C((-4, -10.5, -4), (8, 3, 8), "a", (0.3, 0, 0.3), detail=band),
                C((-3, -11.3, -3), (6, 1, 6), "a", (0.2, 0, 0.2))]
    if kind in ("slouch", "wideawake"):
        return brim_hat(3, 12, dent=True)
    if kind == "stetson":
        return brim_hat(4, 13, dent=True)
    if kind == "gaucho":                                           # the flat-crowned, flat-brimmed hat
        return brim_hat(2, 12)
    if kind in ("calanes",):                                       # a short crown, the brim turned up
        return [C((-5, -7.4, -5), (10, 1, 10), "a", (0, -0.2, 0)), C((-4, -10, -4), (8, 2, 8), "a", (0.3, 0, 0.3), detail=band),
                C((-5, -8.4, -5), (10, 1, 10), "a", (0, -0.3, 0), detail=lambda f, x, y, w, h: None if f == "top" and 1 <= x <= w - 2 and 1 <= y <= h - 2 else None)]
    if kind == "breton":                                           # the wide flat Breton hat, its velvet ribbons behind
        return brim_hat(2, 13) + [C((-1, -8, 4.2), (2, 6, 1), "b", 0)]
    if kind == "tyrolean":                                         # the tapered Alpine hat with the cord and a gamsbart
        return [C((-5.5, -7.4, -5.5), (11, 1, 11), "a", (0, -0.4, 0)),
                C((-4, -10.5, -4), (8, 3, 8), "a", (0.2, 0, 0.2), detail=band),
                C((-3, -12, -3), (6, 2, 6), "a", 0.1),
                C((3.6, -13.5, 0), (1, 4, 2), "t", 0, detail=fur)]
    if kind == "hungarian":                                        # the round black hat with a low crown
        return brim_hat(2, 11)
    if kind in ("straw",):
        return [C((-6.5, -7.2, -6.5), (13, 1, 13), "a", (0, -0.4, 0), detail=weave),
                C((-4, -10, -4), (8, 3, 8), "a", (0.3, 0, 0.3), detail=both(band, weave))]
    if kind == "boater":
        return [C((-5.5, -7.6, -5.5), (11, 1, 11), "a", (0, -0.45, 0), detail=weave),
                C((-4, -9.6, -4), (8, 2, 8), "a", (0.3, 0, 0.3), detail=both(band, weave))]
    if kind == "sombrero":                                         # the wide brim, a tall tapering crown
        return [C((-8, -7.4, -8), (16, 1, 16), "a", (0, -0.4, 0), detail=lambda f, x, y, w, h: "b" if f == "top" and (x in (0, w - 1) or y in (0, h - 1)) else None),
                C((-4, -10.5, -4), (8, 3, 8), "a", (0.2, 0, 0.2), detail=band),
                C((-3, -12.5, -3), (6, 2, 6), "a", 0.1)]
    if kind in ("kasa", "bark_hat"):                               # the shallow cone of sedge, bamboo or spruce root
        return [C((-8, -8.3, -8), (16, 1, 16), "a", (0, -0.3, 0), detail=both(ribs, weave)),
                C((-6, -9.3, -6), (12, 1, 12), "a", 0, detail=both(ribs, weave)),
                C((-4, -10.3, -4), (8, 1, 8), "a", 0, detail=ribs),
                C((-2, -11.3, -2), (4, 1, 4), "b", 0)]
    if kind == "jingasa":
        return [C((-7, -8.6, -7), (14, 1, 14), "a", (0, -0.3, 0)), C((-3, -9.6, -3), (6, 1, 6), "a", 0, detail=lambda f, x, y, w, h: "t" if f == "top" and x in (2, 3) and y in (2, 3) else None)]
    if kind == "bonnet":                                           # the poke bonnet: a crown behind, a brim round the face
        return [C((-4, -9, -3), (8, 3, 8), "a", 0.45, detail=band),
                C((-5, -10, -6), (10, 1, 5), "a", 0, detail=lambda f, x, y, w, h: "l" if f == "bottom" else None),
                C((-5, -9, -6), (1, 6, 3), "a", 0, detail=lambda f, x, y, w, h: "l" if f == "right" else None),
                C((4, -9, -6), (1, 6, 3), "a", 0, detail=lambda f, x, y, w, h: "l" if f == "left" else None),
                C((-4, -2, -4.7), (1, 2, 1), "b", 0), C((3, -2, -4.7), (1, 2, 1), "b", 0)]
    if kind == "sunbonnet":                                        # deep and quilted, a curtain over the neck
        return [C((-5, -9, -7), (10, 1, 6), "a", 0, detail=weave),
                C((-5, -9, -7), (1, 7, 5), "a", 0), C((4, -9, -7), (1, 7, 5), "a", 0),
                C((-4, -9, -2), (8, 3, 7), "a", 0.45),
                C((-5, -6, 4), (10, 5, 1), "a", 0)]
    if kind == "fez":
        return [C((-3, -11, -3), (6, 3, 6), "a", (0.4, 0, 0.4), detail=lambda f, x, y, w, h: "l" if f == "front" and x == 1 else None),
                C((-0.5, -11.6, 2), (1, 5, 1), "b", -0.1)]
    if kind == "sarik":                                            # the turban wound round a fez
        return [C((-4, -10, -4), (8, 2, 8), "a", 0.8, detail=lambda f, x, y, w, h: "d" if (x + y) % 3 == 0 and f != "top" else None),
                C((-3, -12, -3), (6, 2, 6), "b", 0.2)]
    if kind in ("pagri", "turban"):
        return [C((-4, -10, -4), (8, 3, 8), "a", 0.7, detail=lambda f, x, y, w, h: "b" if (x - y) % 4 == 0 else ("d" if (x + y) % 3 == 0 else None)),
                C((-3, -11, -3), (6, 1, 6), "a", 0.5)]
    if kind == "safa":                                             # the Rajput safa: a full wrap, the tail hanging
        return [C((-4, -10, -4), (8, 3, 8), "a", 0.8, detail=lambda f, x, y, w, h: "b" if (x - y) % 4 == 0 else None),
                C((-3, -12, -3), (6, 2, 6), "a", 0.4),
                C((-1, -8, 4.6), (2, 9, 1), "b", 0)]
    if kind == "dastar":                                           # the Sikh dastar: high, peaked over the brow
        return [C((-4, -10, -4), (8, 3, 8), "a", 0.7, detail=lambda f, x, y, w, h: "d" if f == "front" and (x == w // 2 or x == w // 2 - 1) and y < h - 1 else None),
                C((-3, -12, -3), (6, 2, 6), "a", 0.4)]
    if kind == "kokoshnik":                                        # the tall crescent before the head, pearls and gold
        return [C((-4.5, -13, -4.8), (9, 5, 1), "a", 0.2, detail=lambda f, x, y, w, h: "t" if f == "front" and y == h - 1 and x % 2 else ("b" if f == "front" and ((x + y) % 3 == 0 or y == 0) else None)),
                C((-3, -14, -4.8), (6, 1, 1), "a", 0.2)]
    if kind == "papakha":
        return [C((-4, -12, -4), (8, 4, 8), "a", 0.6, detail=fur)]
    if kind == "liangbatou":                                       # the Manchu lady's wide board on a stand
        return [C((-3, -10, -2), (6, 2, 4), "a", 0.3),
                C((-7, -13, -1), (14, 3, 2), "a", 0, detail=lambda f, x, y, w, h: "b" if f == "front" and x in (2, 3, 10, 11) and y == 1 else None)]
    if kind == "bollenhut":                                        # the Black Forest hat and its fourteen pompoms
        cs = [C((-6, -7.6, -6), (12, 1, 12), "a", (0, -0.4, 0)), C((-4, -9.6, -4), (8, 2, 8), "a", 0.2)]
        for x, z in ((-3, -3), (1, -3), (-3, 1), (1, 1), (-1, -1)):
            cs.append(C((x, -12, z), (2, 2, 2), "b", 0.4, detail=fur))
        for x in (-5, -1, 3):
            cs.append(C((x, -9.6, -6), (2, 2, 2), "b", 0.3, detail=fur))
        return cs
    if kind in ("balmoral", "tam"):
        return [C((-4.5, -9.4, -4.5), (9, 1, 9), "a", 0.3, detail=lambda f, x, y, w, h: "d" if f == "top" and (x + y) % 4 == 0 else None),
                C((-1, -10.6, -1), (2, 1, 2), "t", 0.1)]
    if kind in ("boina", "beret"):
        return [C((-4.5, -9, -4.5), (9, 1, 9), "a", 0.4), C((-0.5, -10, -0.5), (1, 1, 1), "a", 0)]
    if kind == "phrygian":                                         # the stocking cap falling back
        return [C((-3.5, -10, -3.5), (7, 2, 7), "a", 0.5), C((-2, -11, 0), (4, 2, 5), "a", 0.2)]
    if kind == "barretina":                                        # the Catalan cap falling to the side
        return [C((-3.5, -10, -3.5), (7, 2, 7), "a", 0.5), C((2, -11, -2), (4, 2, 4), "a", 0.2)]
    if kind == "mantilla":                                         # the high comb (peineta) under the lace
        return [C((-4, -12, -0.5), (8, 4, 1), "s", 0, detail=lambda f, x, y, w, h: "x" if f in ("front", "back") and y == 0 and x % 2 else ("d" if (x * 2 + y) % 3 == 0 else None))]
    if kind == "topknot":                                          # the chonmage: the oiled queue folded forward on the crown
        return [C((-1, -9, -3), (2, 1, 6), "a", 0.1, detail=lambda f, x, y, w, h: "d" if f == "top" and y % 2 else None),
                C((-1, -9.5, -3.6), (2, 1, 1), "a", 0.15)]
    if kind == "kanzashi":                                         # the shimada's mound of hair, the comb and the pins
        return [C((-3, -11, -2), (6, 3, 6), "a", 0.2, detail=lambda f, x, y, w, h: "d" if y == 1 else None),
                C((-2, -11.5, -3.2), (4, 1, 1), "b", 0),
                C((-4.5, -10.5, -1), (9, 1, 1), "b", -0.2)]
    if kind == "guapi":                                            # the melon cap and its knot
        return [C((-4, -9, -4), (8, 1, 8), "a", 0.45, detail=lambda f, x, y, w, h: "l" if f == "top" and (x == w // 2 or y == h // 2) else None),
                C((-1, -10.2, -1), (2, 1, 2), "b", 0.1)]
    if kind == "qing_official":                                    # the cone of the summer hat, the fringe and the button
        return [C((-5, -9.4, -5), (10, 2, 10), "a", 0.1, detail=weave),
                C((-4, -10.6, -4), (8, 1, 8), "b", 0.2),
                C((-1, -12.2, -1), (2, 2, 2), "t", 0.1)]
    if kind == "keffiyeh":                                         # the agal's double black cord
        return [C((-4, -8.5, -4), (8, 1, 8), "b", 0.75)]
    if kind == "kartuz":                                           # the peaked cloth cap
        return [C((-4, -9.2, -4), (8, 2, 8), "a", (0.5, 0, 0.5), detail=band), C((-4, -7.6, -6.2), (8, 1, 2), "k", (0, -0.4, 0))]
    if kind == "flatcap":
        return [C((-4, -8.8, -4.2), (8, 1, 9), "a", (0.55, 0.2, 0.4)), C((-4, -7.9, -6.1), (8, 1, 2), "a", (0.3, -0.4, 0))]
    if kind == "mobcap":
        return [C((-4, -9, -4), (8, 2, 8), "a", (0.7, 0.1, 0.7), detail=lambda f, x, y, w, h: "l" if f != "top" and y == h - 1 and x % 2 == 0 else None)]
    if kind == "povoinik":
        return [C((-4, -9, -4), (8, 2, 8), "a", 0.55, detail=band)]
    if kind == "winged":                                           # the Volendam cap's stiff wings
        return [C((-4, -9, -4), (8, 2, 8), "a", 0.5),
                C((-6, -10, -3), (2, 5, 3), "a", 0), C((4, -10, -3), (2, 5, 3), "a", 0)]
    if kind == "alsatian":                                         # the great black bow
        return [C((-8, -12, -1.5), (16, 3, 2), "a", 0, detail=lambda f, x, y, w, h: "d" if x in (7, 8) else None),
                C((-1, -12.4, -2), (2, 4, 3), "b", 0)]
    if kind == "coiffe":                                           # a stiff lace crown standing above the bun
        return [C((-3, -11, -1), (6, 3, 4), "a", 0.2, detail=lambda f, x, y, w, h: "l" if (x + y) % 2 else None)]
    if kind == "montera":                                          # the Andean flat montera
        return [C((-6, -9.2, -6), (12, 1, 12), "a", 0, detail=lambda f, x, y, w, h: "b" if f == "top" and (x in (0, w - 1) or y in (0, h - 1) or x == y) else None),
                C((-3, -10.2, -3), (6, 1, 6), "a", 0)]
    if kind == "isicholo":                                         # the Zulu married woman's flared hat
        return [C((-4, -9.5, -4), (8, 2, 8), "a", 0.4), C((-6, -12, -6), (12, 2, 12), "a", 0, detail=lambda f, x, y, w, h: "b" if f == "top" and (x + y) % 3 == 0 else None)]
    if kind == "headring":
        return [C((-3, -9, -3), (6, 1, 6), "a", 0.3)]
    if kind == "feather":                                          # one eagle feather upright behind
        return [C((-0.5, -13, 3.6), (1, 5, 1), "t", 0, detail=lambda f, x, y, w, h: "d" if y == 0 else None)]
    if kind == "feathers":                                         # a fan of feathers behind the head
        return [C((x, -13, 3.6), (1, 5, 1), "t", 0, detail=lambda f, x_, y, w, h: "d" if y == 0 else None) for x in (-3.5, -1.5, 0.5, 2.5)]
    if kind == "warbonnet":                                        # the Plains war bonnet: a crown of eagle feathers
        cs = []
        for i, (x, z) in enumerate(((-4.5, -2), (-4.5, 1), (-3, 3.5), (-0.5, 4.4), (2, 3.5), (3.5, 1), (3.5, -2))):
            cs.append(C((x, -14, z), (1, 6, 1), "t", 0, detail=lambda f, x_, y, w, h: "d" if y <= 1 else None))
        cs.append(C((-0.5, -6, 4.6), (1, 12, 1), "t", 0, detail=lambda f, x_, y, w, h: "d" if y % 3 == 0 else None))   # the trailer
        return cs + [C((-4, -8.8, -4), (8, 1, 8), "b", 0.6)]
    if kind == "roach":                                            # the porcupine-hair roach crest
        return [C((-1, -10.5, -3), (2, 2, 7), "b", 0, detail=fur), C((-0.5, -12, 2), (1, 3, 1), "t", 0)]
    if kind == "fourwinds":                                        # the Sami cap's four points
        return [C((-4, -9.5, -4), (8, 2, 8), "a", 0.4, detail=band),
                C((-4, -11, -4), (8, 1, 8), "b", 0.2), C((-5, -11.6, -5), (2, 1, 2), "t", 0), C((3, -11.6, -5), (2, 1, 2), "t", 0),
                C((-5, -11.6, 3), (2, 1, 2), "t", 0), C((3, -11.6, 3), (2, 1, 2), "t", 0)]
    if kind == "gele":                                             # the tied headwrap's high fold
        return [C((-4, -10, -4), (8, 3, 8), "a", 0.6, detail=lambda f, x, y, w, h: "b" if (x + y) % 3 == 0 else None),
                C((-5, -12, -2), (10, 2, 4), "a", 0.2, detail=lambda f, x, y, w, h: "b" if (x + y) % 3 == 0 else None)]
    if kind == "chullo":                                           # the knitted cap's pompom
        return [C((-1, -10.4, -1), (2, 2, 2), "b", 0, detail=fur)]
    if kind == "gat":                                              # the Korean gat: horsehair, a tall narrow crown, a wide brim
        return [C((-7, -7.6, -7), (14, 1, 14), "a", (0, -0.45, 0), detail=lambda f, x, y, w, h: "l" if f == "top" and (x + y) % 3 == 0 else None),
                C((-3, -12, -3), (6, 4, 6), "a", 0.1, detail=lambda f, x, y, w, h: "l" if (x + y) % 3 == 0 else None)]
    if kind == "kolah":                                            # the Qajar's tall black lambskin hat
        return [C((-4, -13, -4), (8, 5, 8), "a", 0.35, detail=fur), C((-3, -14, -3), (6, 1, 6), "a", 0.2)]
    if kind == "tengaade":                                         # the Fulani herdsman's conical hat, leather-bound
        return [C((-6.5, -7.6, -6.5), (13, 1, 13), "a", (0, -0.4, 0), detail=both(weave, lambda f, x, y, w, h: "b" if f == "top" and (x in (0, w - 1) or y in (0, h - 1)) else None)),
                C((-3.5, -10.6, -3.5), (7, 3, 7), "a", 0.1, detail=weave), C((-2, -12.6, -2), (4, 2, 4), "b", 0),
                C((-0.5, -13.6, -0.5), (1, 1, 1), "b", 0)]
    if kind == "songkok":                                          # the Malay velvet cap; the Yoruba fila (floppy)
        return [C((-4, -10, -4), (8, 2, 8), "a", (0.45, 0, 0.45))]
    if kind == "fila":
        return [C((-4, -10, -4), (8, 2, 8), "a", (0.45, 0, 0.45), detail=lambda f, x, y, w, h: "b" if (x + y) % 3 == 0 else None),
                C((1, -11, -4), (4, 1, 6), "a", 0.2)]
    if kind == "gaung":                                            # the Burmese gaung baung, its knot at the side
        return [C((-4, -9.6, -4), (8, 2, 8), "a", 0.55, detail=lambda f, x, y, w, h: "d" if (x + y) % 3 == 0 else None),
                C((4.2, -10.5, -2), (2, 2, 3), "a", 0)]
    if kind == "cocar":                                            # the Amazonian feather crown: a ring of upright plumes
        cs = [C((-4, -9, -4), (8, 1, 8), "b", 0.6)]
        cols = ("a", "t", "b")
        for i, (x, z) in enumerate(((-4.5, -4.5), (-2, -4.8), (0.5, -4.8), (3, -4.5), (-4.6, -1), (3.6, -1), (-4.6, 2), (3.6, 2), (-1, 4), (1, 4))):
            cs.append(C((x, -13, z), (1, 4, 1), cols[i % 3], 0))
        return cs
    if kind == "horned":                                           # the Sami women's horn hat (ládjogahpir), the crest forward
        return [C((-4, -9.5, -4), (8, 2, 8), "a", 0.5, detail=band), C((-1.5, -13, -4.5), (3, 4, 6), "a", 0, detail=lambda f, x, y, w, h: "b" if y == h - 1 else None)]
    if kind == "whorls":                                           # the Hopi maiden's squash-blossom whorls
        return [C((-7, -8, -1), (2, 4, 3), "a", 0.1, detail=fur), C((5, -8, -1), (2, 4, 3), "a", 0.1, detail=fur)]
    if kind == "gustoweh":                                         # the Haudenosaunee feathered cap
        return [C((-4, -9.2, -4), (8, 1, 8), "a", 0.5, detail=band), C((-0.5, -13, 0), (1, 4, 1), "t", 0),
                C((-2, -10.2, -2), (4, 1, 4), "t", 0.1, detail=fur)]
    if kind == "nonla":                                            # the Vietnamese palm-leaf cone, steeper than the kasa
        return [C((-7, -8.4, -7), (14, 1, 14), "a", (0, -0.3, 0), detail=ribs), C((-5, -9.4, -5), (10, 1, 10), "a", 0, detail=ribs),
                C((-3, -10.4, -3), (6, 1, 6), "a", 0), C((-1, -11.4, -1), (2, 1, 2), "a", 0)]
    if kind == "mongol":                                           # the Mongol hat: a fur-trimmed brim turned up, a red-tasselled crown
        return [C((-4, -9, -4), (8, 2, 8), "b", 0.7, detail=fur), C((-3, -12, -3), (6, 3, 6), "a", 0.2),
                C((-0.5, -13, -0.5), (1, 1, 1), "t", 0.2)]
    if kind == "hood":                                             # the fur ruff of a parka hood round the face
        return [C((-5, -9, -5.2), (10, 1, 1), "b", 0.3, detail=fur), C((-5, -9, -5.2), (1, 10, 1), "b", 0.3, detail=fur),
                C((4, -9, -5.2), (1, 10, 1), "b", 0.3, detail=fur), C((-4, -9, -4), (8, 3, 9), "a", 0.6)]
    return None


def write(key, kind, c1, c2=None, c3=None, gear_dir=GEAR_DIR, tex_dir=TEX_DIR):
    """write the gear for one skin (key "<style>_<n>"); returns False if the hat is drawn on the skin only. A native
    warrior's is also written as soldier gear (gear/<key>.json, textures/entity/soldier_gear/<key>.png)."""
    cubes = shape(kind) if kind else None
    path_j = os.path.join(gear_dir, key + ".json")
    path_t = os.path.join(tex_dir, key + ".png")
    if not cubes:
        for p in (path_j, path_t):
            if os.path.exists(p):
                os.remove(p)
        return False
    from gen_textures import png
    a = rgb(c1)
    pal = {"a": a, "b": rgb(c2) if c2 else shade(a, 0.65), "t": rgb(c3) if c3 else shade(a, 1.25),
           "d": shade(a, 0.82), "l": shade(a, 1.15), "k": rgb("#141414"), "s": rgb("#6a3a1a")}
    pack(cubes)
    img = [[(0, 0, 0, 0) for _ in range(TW)] for _ in range(TH)]
    rnd = random.Random(key)
    for c in cubes:
        paint(img, c, pal, rnd)
    os.makedirs(gear_dir, exist_ok=True)
    png(path_t, img)
    parts = {"head": []}
    for c in cubes:
        e = {"o": [round(v, 3) for v in c.o], "s": list(c.s), "uv": list(c.uv), "g": [round(v, 3) for v in c.grow]}
        if c.rot:
            e["rot"], e["pivot"] = list(c.rot), list(c.pivot)
        parts["head"].append(e)
    with open(path_j, "w") as fh:
        json.dump({"tw": TW, "th": TH, "parts": parts}, fh, separators=(",", ":"))
    return True


def paint(img, cube, pal, rnd):
    dx, dy, dz = cube.s
    u, v = cube.uv
    fs = {"top": (u + dz, v, dx, dz), "bottom": (u + dz + dx, v, dx, dz), "right": (u, v + dz, dz, dy),
          "front": (u + dz, v + dz, dx, dy), "left": (u + dz + dx, v + dz, dz, dy), "back": (u + 2 * dz + dx, v + dz, dx, dy)}
    base = pal[cube.mat]
    for face, (x0, y0, w, h) in fs.items():
        f = {"top": 1.1, "bottom": 0.72, "front": 1.0, "back": 0.86, "left": 0.92, "right": 0.92}[face]
        for y in range(h):
            for x in range(w):
                k = cube.detail(face, x, y, w, h) if cube.detail else None
                col = pal[k] if k in pal and k not in ("d", "l") else base
                if k == "d":
                    col = shade(base, 0.8)
                elif k == "l":
                    col = shade(base, 1.18)
                img[int(y0 + y)][int(x0 + x)] = (0, 0, 0, 0) if k == "x" else shade(col, f * rnd.uniform(0.94, 1.05))


def pack(cubes):
    """shelf-pack each cube's box-UV rectangle (2(dx+dz) wide, dz+dy tall)"""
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
        raise SystemExit("citizen gear texture overflow")

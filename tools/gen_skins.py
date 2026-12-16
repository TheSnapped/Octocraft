"""Generates the townsfolk's and the native peoples' skins (64x64 player layout): twelve people per culture as they
dressed between the 1830s and the 1880s, by class and trade (labourers, craftsmen, countryfolk in their regional
dress, gentlemen and clerks, servants, ladies), with the skin tones and hair of the culture's people; six per native
style (three men first: the warriors wear skins 0-2, see tools/natives.py).

    python -E tools/gen_skins.py            (then tools/render_skins.py for the contact sheets)

Writes src/main/resources/assets/octocraft/textures/entity/citizen/<style>_<n>.png and, for the native styles, the
warrior skins textures/entity/soldier/native_<style>_<n>.png (n = 0..2), and sets "citizen_skins" in
data/octocraft/town_style/<style>.json to the number of people drawn (Citizens and Convoys pick one at random).

Each culture is a list of people: M(...) a man, F(...) a woman, each a function dressing a Folk (skinlib.Person) whose
skin, hair and beard are drawn from the culture's KIT (several tones per population; override per person). To add a
person, append to the culture's list: the skin count follows.
"""
import os
import random
import re

from skinlib import Person, Skin, rgb, shade, mix, seed_of, PARTS, faces, LINEN   # noqa: F401 (re-exported)
from gen_textures import png  # noqa: F401
import skingear

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
OUT = os.path.join(RES, "assets", "octocraft", "textures", "entity", "citizen")
SOLDIER_OUT = os.path.join(RES, "assets", "octocraft", "textures", "entity", "soldier")
STYLE_DIR = os.path.join(RES, "data", "octocraft", "town_style")

# ---------------------------------------------------------------- skin tones and hair, by population
NW_EU = ["#f2d0b4", "#eec4a4", "#e8ba98", "#f0c6a6", "#e6b498"]
C_EU = ["#ecc4a2", "#e6b896", "#e0b08c", "#eec8a8"]
S_EU = ["#e0b088", "#d6a47c", "#ccA070", "#e4b892", "#c8946a"]
SLAV = ["#f0cdb0", "#eac0a0", "#e4b694", "#dcae8a"]
TURK = ["#d8a47c", "#cc9870", "#c08a62", "#e0b08a"]
ARAB = ["#b88058", "#c48c62", "#a87450"]
SAS = ["#a8764e", "#9a6844", "#8a5a3a", "#b8845a", "#7a4e32"]
EAS = ["#ecc8a0", "#e4bc92", "#dcb088", "#d4a67e"]
AFR = ["#6e4630", "#5a3826", "#7e5438", "#4a2e20", "#8a5e40"]
MEST = ["#c08a60", "#b07a52", "#c8946a", "#a87048"]
INDIG = ["#a86e46", "#9a6440", "#b07a52", "#8e5a38"]
CRIOLLO = ["#e0b08a", "#d6a47c"]

BLOND = ["#d8b870", "#c8a060", "#e0c890", "#b89058"]
BROWN = ["#6a4a2a", "#5a3a22", "#7a5230", "#4a3220"]
DARK = ["#3a2a1e", "#2a1e16", "#32241a"]
BLACK = ["#161210", "#1e1814", "#120e0c"]
RED = ["#9a4a22", "#b0602a", "#8a3a1a"]
GREY = "#b8b4ac"

KIT = {
    "british": dict(skin=NW_EU, hair=BROWN + DARK + BLOND[:2] + RED, beards=[None, "chops", "moustache", "full", "chops", None]),
    "american": dict(skin=NW_EU + C_EU, hair=BROWN + DARK + BLOND + RED[:1], beards=[None, "full", "chinstrap", "moustache", "goatee", None]),
    "french": dict(skin=C_EU + S_EU[:2], hair=DARK + BROWN + BLACK[:1], beards=[None, "imperial", "moustache", "full", None]),
    "german": dict(skin=NW_EU + C_EU, hair=BLOND + BROWN + DARK[:1], beards=[None, "moustache", "full", "chops", "walrus"]),
    "austrian": dict(skin=C_EU + SLAV, hair=BROWN + DARK + BLOND[:2], beards=[None, "chops", "moustache", "walrus", "full"]),
    "italian": dict(skin=S_EU + C_EU[:2], hair=BLACK + DARK + BROWN[:2], beards=[None, "moustache", "full", "imperial", None]),
    "spanish": dict(skin=S_EU, hair=BLACK + DARK, beards=[None, "moustache", "chops", "full", None]),
    "russian": dict(skin=SLAV + C_EU[:2], hair=BLOND + BROWN + DARK[:1], beards=["full", "long", "full", "moustache", None]),
    "swedish": dict(skin=NW_EU, hair=BLOND + BLOND + BROWN[:2], beards=[None, "full", "chinstrap", "moustache", None]),
    "dutch": dict(skin=NW_EU, hair=BLOND + BROWN, beards=[None, "chinstrap", "full", "moustache", None]),
    "ottoman": dict(skin=TURK + ARAB[:1], hair=BLACK + DARK, beards=["moustache", "full", "moustache", "full", None]),
    "south_american": dict(skin=MEST + CRIOLLO + INDIG[:2], hair=BLACK + DARK, beards=[None, "moustache", "full", None, "goatee"]),
    "japanese": dict(skin=EAS, hair=BLACK, beards=[None, None, None, "stubble"], east=True),
    "chinese": dict(skin=EAS, hair=BLACK, beards=[None, None, "thin", None], east=True),
    "indian": dict(skin=SAS, hair=BLACK + DARK[:1], beards=["moustache", "full", "moustache", None, "full"]),
}


class Folk(Person):
    """a Person with the culture's face drawn for it: H hair colour, B beard, E eyes, EAST the East Asian eye"""
    H, B, E, EAST = "#3a2a1a", None, "#3b2a1a", False

    def face(self, style="short", beard="kit", grey=False, hair=None):
        return self.head(hair or self.H, style, self.B if beard == "kit" else beard, self.E, self.EAST, grey)


def M(fn, skin=None, hair=None):
    return ("m", fn, skin, hair)


def F(fn, skin=None, hair=None):
    return ("f", fn, skin, hair)


class Folk1836(Folk):
    """the same people a generation earlier (docs/TECH_TREE.md, "Homespun"): tailcoats, cravats and silk hats for frock coats,
    lounge suits and bowlers; gigot sleeves, a white pelerine collar, an ankle-length bell skirt and a poke bonnet for the
    crinoline, the bustle and the little hats. Folk dress, robes and work clothes that didn't change stay as they are"""
    PALE = ["#c8bca0", "#b8b4a8", "#d8ccb0", "#a8a498"]
    WAISTCOATS = ["#c8a868", "#a8443a", "#d8d0b8", "#5a7a6a", "#8a6a9a"]
    SOFT = ["#a85a5a", "#5a7aa0", "#b08a4a", "#6a8a6a", "#9a6a8a"]

    sex = "m"

    def coat(self, kind, c, *a, **kw):
        if kind in ("sack", "shooting", "frock", "frock_db", "overcoat"):
            kind = "tail"
            if sum(rgb(c)[:3]) < 130:                          # black is for later: blue, bottle green, brown
                c = self.pick(["#23305a", "#24402e", "#4a3222", "#2a2a30"])
        return super().coat(kind, c, *a, **kw)

    def vest(self, c, button="#a08850", back=None, kind="v", trim=None):
        if kind == "v":
            c = self.pick(self.WAISTCOATS)
        return super().vest(c, button, back, kind, trim)

    def neck(self, kind, c="#1e1e1e", c2=None):
        return super().neck("cravat", "#f0ece0" if sum(rgb(c)[:3]) < 110 else c) if kind in ("tie", "bow") else super().neck(kind, c, c2)

    def legs(self, kind, c, c2=None, feet="shoes", fc=None, c3=None):
        if kind in ("striped", "checked") and feet == "shoes":
            kind, c, c2 = "trousers", self.pick(self.PALE), None
        return super().legs(kind, c, c2, feet, fc, c3)

    def bodice(self, c, c2=None, kind="high", sleeves="long", chemise=LINEN, cuff=None, waist=8):
        if kind not in ("high", "pagoda", "jacket"):
            return super().bodice(c, c2, kind, sleeves, chemise, cuff, waist)
        lady = kind != "high"
        if lady:
            c = self.gown = self.pick(self.SOFT)
        super().bodice(c, None, "high", sleeves, chemise, cuff, waist)
        a = rgb(c)
        for p in ("rarm", "larm"):                             # the gigot sleeve: full to the elbow, tight below
            self.s.paint(p, lambda f, x, y, w, h: None if f == "bottom" else (a if f == "top" else
                         (shade(a, 0.86) if (x + y) % 3 == 0 else shade(a, 1.06)) if y <= (5 if lady else 3) else None), overlay=True)
        if lady:                                               # the pelerine, and a ribbon at the waist
            w1 = rgb("#f4f0e6")
            self.s.paint("body", lambda f, x, y, w, h: w1 if f == "top" or y == 0 or (y == 1 and x not in (3, 4)) or (y == 2 and x in (0, 1, 6, 7)) else None,
                         overlay=True, only=("top",) + ("front", "back", "left", "right"))
            self.s.paint("body", lambda f, x, y, w, h: shade(a, 0.6) if y == waist - 1 else None, only=("front", "back", "left", "right"))
        return self

    def skirt(self, c, c2=None, kind="plain", feet="shoes", fc=None, hem=None, length=11, flare=True, waist=8, belt=None):
        if kind in ("crinoline", "bustle"):
            g = getattr(self, "gown", c)
            return super().skirt(g, None, "flounced" if kind == "crinoline" else "plain", "shoes", "#2a2220", None, 10, flare, waist, belt)
        return super().skirt(c, c2, kind, feet, fc, hem, length, flare, waist, belt)

    def hat(self, kind, c1="#1e1e1e", c2=None, c3=None):
        if kind in ("boater", "bonnet") and self.sex == "f":    # the poke bonnet in silk, its ribbon and the white frill inside
            g = getattr(self, "gown", "#7a4a5a")
            return super().hat("bonnet", "#%02x%02x%02x" % shade(g, 0.62)[:3], "#e8d8a8", "#f0ece0")
        if kind == "bowler":
            kind, c1, c2, c3 = "tophat", self.pick(["#1a1a1a", "#5a5048", "#8a8478"]), None, None
        if kind == "stetson":
            kind = "slouch"
        return super().hat(kind, c1, c2, c3)


class Folk1890(Folk):
    """the same people a generation later (docs/TECH_TREE.md, "Department stores"): ready-made lounge suits, stiff collars and
    bowlers for frock coats and silk hats; a blouse with sleeves full at the shoulder, a plain gored skirt and a straw boater for
    the crinoline, the bustle and the bonnet. Folk dress, robes and work clothes stay"""
    SUITS = ["#3a3a42", "#4a4238", "#2c3038", "#54504a", "#3c342c"]
    SKIRTS = ["#2a2a34", "#4a3a30", "#33403a", "#4a2a34", "#3a3a3a"]
    BLOUSES = ["#f2eee2", "#e8dcc0", "#d8c8d8", "#c8d4dc", "#f2eee2"]
    LADIES_HAT = "boater"
    sex = "m"

    def coat(self, kind, c, *a, **kw):
        if kind in ("frock", "frock_db") and self.hatless_():
            kind, c = "sack", self.pick(self.SUITS)
            self.suit = c
        return super().coat(kind, c, *a, **kw)

    def hatless_(self):
        """the silk hat and frock coat are left to the best-dressed: one gentleman in three"""
        if not hasattr(self, "modern_"): self.modern_ = self.pick((True, True, False))
        return self.modern_

    def neck(self, kind, c="#1e1e1e", c2=None):
        return super().neck("tie" if kind in ("cravat", "stock", "bow") and self.hatless_() else kind, c if sum(rgb(c)[:3]) > 110 else self.pick(["#2a2a4a", "#6a2a2a", "#2a4a3a", "#1e1e22"]), c2)

    def legs(self, kind, c, c2=None, feet="shoes", fc=None, c3=None):
        if kind in ("striped", "checked") and feet == "shoes":
            kind, c2 = "trousers", None
        return super().legs(kind, c, c2, feet, fc, c3)

    def bodice(self, c, c2=None, kind="high", sleeves="long", chemise=LINEN, cuff=None, waist=8):
        if kind not in ("pagoda", "jacket"):
            return super().bodice(c, c2, kind, sleeves, chemise, cuff, waist)
        self.lady = True
        b = self.blouse = self.pick(self.BLOUSES)
        super().bodice(b, "#8a8478", "high", sleeves, chemise, None, waist)
        a = rgb(b)
        for p in ("rarm", "larm"):                             # full at the shoulder, close from the elbow
            self.s.paint(p, lambda f, x, y, w, h: None if f == "bottom" else a if f == "top" else
                         (shade(a, 0.9) if (x + y) % 3 == 0 else a) if y <= 3 else None, overlay=True)
        return self

    def skirt(self, c, c2=None, kind="plain", feet="shoes", fc=None, hem=None, length=11, flare=True, waist=8, belt=None):
        if kind in ("crinoline", "bustle"):
            c = self.gown = self.pick(self.SKIRTS) if getattr(self, "lady", False) else c
            return super().skirt(c, None, "plain", "shoes", "#1e1a18", None, length, True, waist, "#1e1a18")
        return super().skirt(c, c2, kind, feet, fc, hem, length, flare, waist, belt)

    def shawl(self, c, c2=None, kind="crossed"):
        return self if getattr(self, "lady", False) else super().shawl(c, c2, kind)

    def hat(self, kind, c1="#1e1e1e", c2=None, c3=None):
        if self.sex == "f" and getattr(self, "lady", False) and kind in ("bonnet", "boater"):
            return super().hat(self.LADIES_HAT, "#d8c890", getattr(self, "gown", "#2a2a34"))
        if kind == "tophat" and self.hatless_():
            return super().hat("bowler", self.pick(["#1a1a1a", "#1e1e22", "#3a2e24"]))
        return super().hat(kind, c1, c2, c3)


class Folk1912(Folk1890):
    """just before the Great War ("Modern dress"): plain suits, soft caps and straw hats, no frock coats at all; narrow skirts above
    the ankle, a tailored jacket over the blouse and a wide hat"""
    SUITS = ["#4a4e58", "#5a5042", "#3a3e46", "#6a6254", "#2e3a4a"]
    SKIRTS = ["#3a4252", "#5a4a3e", "#4a5244", "#5a3a44", "#2e2e36"]

    def hatless_(self): return True

    def coat(self, kind, c, *a, **kw):
        if kind in ("sack", "overcoat", "shooting") and sum(rgb(c)[:3]) < 190:
            c = self.pick(self.SUITS)
        return super().coat(kind, c, *a, **kw)

    def bodice(self, c, c2=None, kind="high", sleeves="long", chemise=LINEN, cuff=None, waist=8):
        if kind in ("pagoda", "jacket"):
            self.lady = True
            self.gown = self.pick(self.SKIRTS)
            Folk.bodice(self, self.BLOUSES[0], None, "high", sleeves, chemise, None, waist)
            g = rgb(self.gown)                                 # the tailored jacket, open on the blouse
            self.s.tpl("body", "front", ["CL....LC", "CCL..LCC", "CCL..LCC", "CCCLLCCC", "CCCBBCCC", "CCCCCCCC", "CCCBBCCC", "CCCCCCCC", "CCCCCCCC", "CCCCCCCC"],
                       {"C": g, "L": shade(g, 1.25), "B": shade(g, 0.6)})
            self.s.paint("body", lambda f, x, y, w, h: g if y <= 9 else None, only=("back", "left", "right", "top"))
            self.sleeves(self.gown, "long", cuff="#f2eee2")
            return self
        return super().bodice(c, c2, kind, sleeves, chemise, cuff, waist)

    def skirt(self, c, c2=None, kind="plain", feet="shoes", fc=None, hem=None, length=11, flare=True, waist=8, belt=None):
        if kind in ("crinoline", "bustle"):
            return Folk.skirt(self, getattr(self, "gown", c), None, "plain", "shoes", "#2a2220", None, 10, False, 10, None)
        if kind in ("plain", "checked") and length == 11:          # working women's skirts clear the ground too
            length = 10
        return super().skirt(c, c2, kind, feet, fc, hem, length, flare, waist, belt)

    def hat(self, kind, c1="#1e1e1e", c2=None, c3=None):
        if self.sex == "f" and getattr(self, "lady", False) and kind in ("bonnet", "boater"):
            return Folk.hat(self, "slouch", "#%02x%02x%02x" % shade(self.gown, 0.7)[:3], "#e8dcc0")
        if kind in ("tophat", "bowler"):
            k = self.pick(("flatcap", "boater", "bowler"))
            return Folk.hat(self, k, {"flatcap": self.pick(["#5a5248", "#4a4e50", "#6a5a44"]), "boater": "#dccb92", "bowler": "#2a2a2c"}[k], "#1e2a4a" if k == "boater" else None)
        return super().hat(kind, c1, c2, c3)


def make(style, i, entry, kit, folk=None):
    sex, fn, skins, hairs = entry
    r = random.Random(seed_of(style, i, "face"))
    folk = folk or Folk
    folk.sex = sex
    p = folk(seed_of(style, i), r.choice(skins or kit["skin"]))
    p.H = r.choice(hairs or kit["hair"])
    p.B = r.choice(kit.get("beards", [None])) if sex == "m" else None
    p.EAST = kit.get("east", False)
    dark = rgb(p.H)[0] < 70
    p.E = r.choice(["#2a1e14", "#3b2a1a"] if dark or p.EAST else ["#3b2a1a", "#3a5a7a", "#4a6a4a", "#5a4a2a", "#3a4a6a"])
    fn(p)
    return p


# ================================================================ the cultures
# Sources: period photographs (carte-de-visite studios, Thomson, Beato, Bourne, the Sébah & Joaillier costume plates,
# the Ottoman "Elbise-i Osmaniyye" of 1873), Prokudin-Gorsky's colour plates, genre painting (Frith, Millet, Repin),
# Racinet's "Le Costume historique" and the costume collections of the V&A, the Nordiska museet and the Rijksmuseum.

STYLES = {}

STYLES["british"] = [
    # a navvy or dock labourer: cloth cap, neckerchief, waistcoat over shirtsleeves, moleskin trousers, hobnail boots
    M(lambda p: p.face("short").shirt(LINEN, sleeves="rolled").vest("#5a4632", kind="open").neck("kerchief", "#a8322c")
      .legs("trousers", "#8a7656", feet="boots").waist_down("#8a7656").belt("#3a2a1c", y=8).hat("flatcap", "#4a4036")),
    # the countryman in his smock-frock and billycock, leather gaiters
    M(lambda p: p.face("short", "chops").legs("breeches", "#6a5a40", "#8a6a44", feet="boots")
      .smock("#d8d0b4", length=7).hat("bowler", "#4a3a2a")),
    # a gentleman: silk hat, black frock coat, a figured waistcoat, black cravat, grey striped trousers
    M(lambda p: p.face("parted", "chops").shirt(LINEN).vest("#6a5a48").neck("cravat", "#151515")
      .legs("striped", "#5a5a60", "#46464c", feet="shoes").coat("frock", "#1c1c20").hat("tophat", "#141414", "#2a2a2a")),
    # a clerk of the 1870s: bowler, lounge suit, a necktie
    M(lambda p: p.face("parted", "moustache").shirt(LINEN).vest("#3a3a40").neck("tie", "#2a2a4a")
      .legs("checked", "#5a5248", "#4a4238", feet="shoes").coat("sack", "#3a3a40").hat("bowler", "#1a1a1a")),
    # a Metropolitan police constable (1829-63): blue tailcoat, silk hat with a leather crown
    M(lambda p: p.face("short", "chops").shirt(LINEN).vest("#1e2436", kind="high", button="#c8c8c8")
      .neck("stock", "#141414").legs("trousers", "#1e2436", feet="boots").coat("frock_db", "#1e2436", button="#c8c8c8")
      .hat("tophat", "#161616", "#1e1e1e")),
    # a Highlander in tweed and tartan: Balmoral bonnet, kilt, hose, the plaid over the shoulder
    M(lambda p: p.face("short", "full").shirt(LINEN).vest("#5a5a42").legs("kilt", "#1e3a2a", "#22264a", c3="#d8d0bc", feet="shoes")
      .coat("sack", "#6a6a4a").shawl("#2a3a5a", "#1e3a2a", kind="plaid").hat("balmoral", "#1e2438", "#c8302a", "#c8302a")),
    # a fisherman: the knitted guernsey, sea boots, a full beard
    M(lambda p: p.face("short", "full").shirt("#232a40").legs("trousers", "#2a2a2e", feet="tall", fc="#1a1a1a")
      .waist_down("#2a2a2e").hat("flatcap", "#2a2e3a").arm_trim("#1c2236", ys=(9,))),
    # a Lancashire mill girl: the shawl over the head, a print dress, a pinafore, clogs
    F(lambda p: p.face("centre").bodice("#5a4a6a", kind="high").skirt("#5a4a6a", feet="clogs", fc="#3a2a1c")
      .apron("#e8e4d8", kind="bib").shawl("#5a5a5a", "#3a3a3a", kind="shoulders").hat("headscarf", "#5a5a5a", c3="#3a3a3a")),
    # a housemaid: black dress, white apron and cap
    F(lambda p: p.face("bun").bodice("#1e1e22", kind="high", cuff="#f0f0ea").skirt("#1e1e22")
      .apron("#f4f2ec", kind="pinafore").hat("mobcap", "#f4f2ec", c3="#e0dcd0")),
    # a lady of the 1860s: poke bonnet, mauve crinoline, Paisley shawl
    F(lambda p: p.face("centre").bodice("#7a4a8a", kind="pagoda").skirt("#7a4a8a", kind="crinoline", hem="#5a3a6a")
      .shawl("#c8a060", "#8a3a2a", kind="long").hat("bonnet", "#e8dcc4", "#7a4a8a", "#f0ece0")),
    # a lady of the 1870s: a small hat, the bustle dress in aniline blue
    F(lambda p: p.face("bun").bodice("#2a4a7a", kind="jacket", c2="#1a2a4a").skirt("#2a4a7a", kind="bustle")
      .hat("boater", "#1a2a4a", "#a8322c")),
    # a Welsh countrywoman: the tall black hat over a frilled cap, red flannel shawl, checked apron, striped petticoat
    F(lambda p: p.face("centre").bodice("#3a2a2a", kind="high").skirt("#a8322c", "#2a2a2a", kind="banded")
      .apron("#e8e4d8", stripes="#2a2a2a").shawl("#b02a2a", kind="crossed").hat("welsh", "#141414", "#f0ece0")),
]

STYLES["american"] = [
    # a farmer: straw hat, a homespun shirt and braces, denim trousers, boots
    M(lambda p: p.face("short").shirt("#c8b89a", sleeves="rolled").braces("#3a2e24")
      .legs("trousers", "#3a4a6a", feet="boots").waist_down("#3a4a6a").hat("straw", "#d8c48a", "#6a4a2a")),
    # a frontiersman: slouch hat, fringed buckskin, a full beard
    M(lambda p: p.face("long", "full").shirt("#8a3a2a").legs("leggings", "#9a7448", "#7a5a3a", feet="moccasins")
      .coat("buckskin", "#a88660", "#8a6a44").belt("#3a2a1a", y=8).hat("slouch", "#5a4a3a")),
    # a cowboy of the 1870s: wide hat, bandana, vest, leather chaps, boots
    M(lambda p: p.face("short", "moustache").shirt("#8a5a3a").vest("#2a2a2a", kind="open").neck("kerchief", "#a8322c")
      .legs("chaps", "#5a5a6a", "#6a4a2a", feet="tall", fc="#3a2a1a").belt("#3a2a1a", y=8, buckle="#c8c8c8")
      .hat("stetson", "#8a7458", "#3a2a1a")),
    # a city gentleman: silk hat, frock coat, a chin beard
    M(lambda p: p.face("parted", "chinstrap").shirt(LINEN).vest("#2a2a30").neck("bow", "#151515")
      .legs("trousers", "#4a4a50", feet="shoes").coat("frock", "#1e1e24").hat("tophat", "#161616")),
    # a store clerk: sack coat, bowler
    M(lambda p: p.face("parted", "moustache").shirt(LINEN).vest("#6a5a3a").neck("tie", "#7a2a2a")
      .legs("trousers", "#5a5040", feet="shoes").coat("sack", "#4a4236").hat("bowler", "#3a2a1e")),
    # a freedman field hand: straw hat, osnaburg shirt, braces
    M(lambda p: p.face("cropped").shirt("#d8ccb0", sleeves="rolled").braces("#5a4a3a")
      .legs("trousers", "#6a5a44", feet="boots").waist_down("#6a5a44").hat("straw", "#c8b47a", "#3a2a1a"), skin=AFR, hair=BLACK),
    # a railroad worker: bib overalls, cap
    M(lambda p: p.face("short", "moustache").shirt("#8a8aa8").apron("#2c3a5a", kind="bib").legs("trousers", "#2c3a5a", feet="boots")
      .waist_down("#2c3a5a").hat("kartuz", "#3a3a4a")),
    # a Chinese railroad labourer in California (the 1860s): the queue, a quilted jacket, a bamboo hat
    M(lambda p: p.face("queue", None).tunic("#2a3a5a", length=2, fasten="diagonal", collar="stand")
      .legs("trousers", "#2a2a30", feet="cloth").hat("kasa", "#c8b070", "#6a4a2a"), skin=EAS, hair=BLACK),
    # a prairie wife: sunbonnet, calico dress, apron
    F(lambda p: p.face("centre").bodice("#5a6a8a", kind="high").skirt("#5a6a8a", "#4a5a7a", kind="checked")
      .apron("#e8e0cc").hat("sunbonnet", "#c8a8a0")),
    # a city lady of the 1860s: bonnet, a striped silk crinoline
    F(lambda p: p.face("centre").bodice("#4a6a5a", kind="pagoda").skirt("#4a6a5a", "#3a5a4a", kind="crinoline")
      .shawl("#2a2a2a", kind="shoulders").hat("bonnet", "#e0d4bc", "#4a6a5a")),
    # a woman of the 1870s: the bustle in plum
    F(lambda p: p.face("bun").bodice("#6a2a3a", kind="jacket").skirt("#6a2a3a", kind="bustle").hat("boater", "#2a1a1a", "#6a2a3a")),
    # a freedwoman: the headwrap, a work dress and apron
    F(lambda p: p.face("bun").bodice("#7a6a4a", kind="high").skirt("#7a6a4a", "#6a5a3a", kind="checked")
      .apron("#ece6d6").hat("headscarf", "#b03a2a", c3="#e8c040"), skin=AFR, hair=BLACK),
]

STYLES["french"] = [
    # the workman in the blue linen blouse and the casquette
    M(lambda p: p.face("short", "moustache").legs("trousers", "#4a4a4a", feet="shoes").smock("#3a5a9a", "#e8e8f0", length=4, kind="blouse")
      .neck("kerchief", "#a8322c").hat("flatcap", "#1e1e24")),
    # a peasant of the Beauce: the blouse, sabots, a broad felt hat
    M(lambda p: p.face("short", "stubble").legs("trousers", "#6a5a44", feet="clogs").smock("#2a4a8a", "#e8e8f0", length=5, kind="blouse")
      .hat("slouch", "#3a3a3a")),
    # a Breton: the wide flat hat with velvet ribbons, the embroidered waistcoat (chupen), bragou-braz
    M(lambda p: p.face("long", None).shirt(LINEN).vest("#1e1e3a", "#c8a040", kind="bolero", trim="#d8a040")
      .legs("salvar", "#e8e4d8", "#1e1e22", feet="clogs").waist_down("#e8e4d8").belt("#1e1e22", y=7, h=2)
      .hat("breton", "#141414", "#3a2a5a")),
    # a bourgeois of the Second Empire: silk hat, frock coat, the imperial
    M(lambda p: p.face("parted", "imperial").shirt(LINEN).vest("#8a7a5a").neck("cravat", "#151515")
      .legs("trousers", "#5a5a62", feet="shoes").coat("frock", "#1e1e2a").hat("tophat", "#161616")),
    # a commercial clerk: lounge suit, bowler (le melon)
    M(lambda p: p.face("parted", "moustache").shirt(LINEN).vest("#4a4a52").neck("bow", "#1a1a2a")
      .legs("trousers", "#4a4a52", feet="shoes").coat("sack", "#2a2a36").hat("bowler", "#1a1a1a")),
    # a Basque or Provençal labourer: the beret, a red sash
    M(lambda p: p.face("short", None).shirt(LINEN, sleeves="rolled").legs("trousers", "#3a3a4a", feet="sandals", fc="#c8b890")
      .waist_down("#3a3a4a").belt("#a8322c", y=7, h=2, kind="sash").hat("boina", "#1e2238")),
    # a gendarme? no: a cook in whites and toque-less cap (a baker)
    M(lambda p: p.face("short", "moustache").shirt("#f0ede4", sleeves="rolled").apron("#f4f2ec", kind="smith")
      .legs("checked", "#6a6a6a", "#3a3a3a", feet="shoes").hat("beret", "#f0ede4")),
    # a Breton woman: the white lace coiffe, black dress, embroidered apron
    F(lambda p: p.face("bun").bodice("#141418", kind="high").skirt("#141418").apron("#2a3a6a", stripes=None)
      .shawl("#1e1e22", kind="crossed").hat("coiffe", "#f6f4ee")),
    # an Alsatian girl: the great black bow, red skirt, black bodice
    F(lambda p: p.face("braids").bodice("#141418", "#c8a040", kind="folk").skirt("#a8222a", kind="pleated")
      .apron("#2a2a30").hat("alsatian", "#141414", "#a8222a")),
    # a Parisian lady of the 1860s: the crinoline in green silk, a small bonnet
    F(lambda p: p.face("centre").bodice("#2a6a5a", kind="pagoda").skirt("#2a6a5a", kind="crinoline", hem="#1a4a3a")
      .hat("bonnet", "#f0e8d8", "#2a6a5a")),
    # a Parisian lady of the 1870s: the bustle, a hat with a feather
    F(lambda p: p.face("bun").bodice("#8a2a4a", kind="jacket").skirt("#8a2a4a", kind="bustle").hat("boater", "#1a1a1a", "#c8a040")),
    # a market woman (la marchande): headscarf, shawl, apron, sabots
    F(lambda p: p.face("bun").bodice("#5a3a2a", kind="high").skirt("#3a4a6a", kind="plain", feet="clogs")
      .apron("#c8c0a8").shawl("#a8322c", "#7a1a1a", kind="crossed").hat("headscarf", "#e8e0cc")),
]

STYLES["german"] = [
    # a factory hand: cap, waistcoat, shirtsleeves, boots
    M(lambda p: p.face("short", "moustache").shirt(LINEN, sleeves="rolled").vest("#3a3a3a", kind="v")
      .legs("trousers", "#4a4238", feet="boots").waist_down("#4a4238").hat("kartuz", "#2a2e3a")),
    # a smith or miner: leather apron
    M(lambda p: p.face("short", "full").shirt("#8a8070", sleeves="rolled").apron("#5a3a22", kind="smith")
      .legs("trousers", "#2e2e30", feet="boots").hat("flatcap", "#2a2a2a")),
    # a Bavarian countryman: the green hat with a gamsbart, short jacket, leather breeches, white stockings
    M(lambda p: p.face("short", "walrus").shirt(LINEN).vest("#7a2a2a", kind="high", button="#c8c8c8")
      .legs("breeches", "#5a4430", "#ece6d6", feet="shoes").braces("#3a5a2a").coat("jacket", "#4a5a3a", sleeves="long")
      .hat("tyrolean", "#3a4a2a", "#1e1e1e", "#e8e0c8")),
    # a Black Forest farmer: the broad black hat, red waistcoat, long black coat
    M(lambda p: p.face("short", "chinstrap").shirt(LINEN).vest("#a8222a", kind="high", button="#e0c860")
      .legs("breeches", "#1e1e1e", "#ece6d6", feet="shoes").coat("frock", "#1e1e22").hat("slouch", "#141414")),
    # a Bürger: frock coat, silk hat
    M(lambda p: p.face("parted", "chops").shirt(LINEN).vest("#6a2a2a").neck("cravat", "#151515")
      .legs("trousers", "#55585c", feet="shoes").coat("frock", "#2e3038").hat("tophat", "#161616")),
    # a Prussian official in civilian dress: dark coat, peaked cap, moustache
    M(lambda p: p.face("cropped", "walrus").shirt(LINEN).neck("stock", "#141414")
      .legs("trousers", "#2a2a2e", feet="boots").coat("overcoat", "#22283a", button="#c8a850").hat("kartuz", "#22283a")),
    # a student (the Burschenschaft cap) in a velvet jacket
    M(lambda p: p.face("long", None).shirt(LINEN).neck("bow", "#1e1e1e").legs("trousers", "#4a4a50", feet="boots")
      .coat("sack", "#3a2a4a").hat("boina", "#a8222a", "#e8e0c8")),
    # the Black Forest girl: the Bollenhut with red pompoms, black bodice, white blouse
    F(lambda p: p.face("braids").bodice("#141418", "#a8222a", kind="folk").skirt("#141418", kind="pleated")
      .apron("#2a2a5a").hat("bollenhut", "#f0ece0", "#c8222a")),
    # a Hessian countrywoman: short pleated skirt, red stockings
    F(lambda p: p.face("bun").bodice("#2a3a6a", "#c8a040", kind="folk").skirt("#1e1e22", kind="pleated", length=9)
      .legs_lower("#a8222a").apron("#3a5a3a").hat("povoinik", "#1e1e22", "#a8222a")),
    # a maid: dark dress, white apron
    F(lambda p: p.face("bun").bodice("#3a3a4a", kind="high").skirt("#3a3a4a").apron("#f0ece0", kind="bib").hat("mobcap", "#f0ece0")),
    # a Bürgersfrau of the 1860s: bonnet, crinoline
    F(lambda p: p.face("centre").bodice("#4a3a5a", kind="pagoda").skirt("#4a3a5a", kind="crinoline")
      .shawl("#7a5a3a", "#5a3a2a", kind="long").hat("bonnet", "#e8dcc4", "#4a3a5a")),
    # a lady of the 1870s: bustle
    F(lambda p: p.face("bun").bodice("#5a2a2a", kind="jacket").skirt("#5a2a2a", kind="bustle").hat("boater", "#2a1a1a", "#5a2a2a")),
]

STYLES["austrian"] = [
    # a Tyrolean: green felt hat with a feather, the red waistcoat, braces, leather breeches, white stockings
    M(lambda p: p.face("short", "full").shirt(LINEN).vest("#a8222a", kind="v", button="#c8c8c8")
      .legs("breeches", "#4a3a26", "#ece6d6", feet="shoes").braces("#2a4a2a").belt("#2a1e14", y=8, h=2, buckle="#c8a040")
      .hat("tyrolean", "#2a3a22", "#a8222a", "#f0ece0")),
    # a Styrian: the grey loden jacket with green facings
    M(lambda p: p.face("short", "moustache").shirt(LINEN).vest("#3a4a2a").legs("breeches", "#3a2e20", "#5a6a4a", feet="boots")
      .coat("shooting", "#6a6a62", "#2a4a2a").hat("tyrolean", "#4a4a44", "#2a4a2a", "#e8e0c8")),
    # a Hungarian peasant: the round black hat, wide white gatya, black waistcoat, the big moustache
    M(lambda p: p.face("long", "walrus").shirt(LINEN, sleeves="wide").vest("#1e1e22", kind="high", button="#c8c8c8")
      .legs("gatya", "#f0ece0", feet="tall").hat("hungarian", "#1a1a1a")),
    # a Hungarian gentleman: the braided dolman (the national dress after 1860)
    M(lambda p: p.face("short", "walrus").shirt(LINEN).legs("trousers", "#1e2a4a", feet="tall")
      .coat("hussar", "#1e1e22", "#c8a040").hat("hungarian", "#1a1a1a")),
    # a Viennese gentleman: silk hat, frock coat, mutton chops (the Franz Joseph)
    M(lambda p: p.face("parted", "chops").shirt(LINEN).vest("#d8d0b8").neck("cravat", "#151515")
      .legs("trousers", "#6a6a70", feet="shoes").coat("frock", "#1e2a22").hat("tophat", "#161616")),
    # a workman: cap, waistcoat
    M(lambda p: p.face("short", "moustache").shirt("#c8c0a8", sleeves="rolled").vest("#4a3a2a")
      .legs("trousers", "#4a4a44", feet="boots").waist_down("#4a4a44").hat("flatcap", "#3a3a30")),
    # a Bohemian or Galician peasant: the long white coat (sukmana), boots
    M(lambda p: p.face("long", None).shirt(LINEN).legs("trousers", "#e8e0cc", feet="tall")
      .coat("caftan", "#d8ccb0", "#7a2a2a").belt("#a8222a", y=8, h=1).hat("slouch", "#2a2a2a")),
    # the dirndl: bodice, full skirt, apron, the blouse
    F(lambda p: p.face("braids").bodice("#2a5a3a", "#c8a040", kind="folk").skirt("#7a2a3a", kind="pleated")
      .apron("#3a4a8a").shawl("#e8d8a0", kind="crossed")),
    # a Tyrolean woman: the black hat, a shawl
    F(lambda p: p.face("bun").bodice("#1e1e22", kind="folk", c2="#a8222a").skirt("#2a2a3a", kind="pleated")
      .apron("#4a2a5a").shawl("#a8222a", "#5a1a1a", kind="crossed").hat("tyrolean", "#1a1a1a", "#c8a040", "#c8a040")),
    # a Hungarian countrywoman: the red embroidered skirt and the headscarf
    F(lambda p: p.face("braids").bodice("#1e1e22", "#c8302a", kind="folk", sleeves="elbow").skirt("#a8222a", "#1e1e22", kind="flounced")
      .apron("#1e1e22").hat("headscarf", "#a8222a", c3="#e8c040")),
    # a Viennese lady of the 1860s: the yellow silk crinoline
    F(lambda p: p.face("centre").bodice("#c8a840", kind="pagoda").skirt("#c8a840", kind="crinoline", hem="#a8882a")
      .hat("bonnet", "#f0e8d8", "#3a5a8a")),
    # a maid
    F(lambda p: p.face("bun").bodice("#2a2a3a", kind="high").skirt("#2a2a3a").apron("#f0ece0", kind="pinafore").hat("mobcap", "#f0ece0")),
]

STYLES["italian"] = [
    # a contadino: straw hat, waistcoat, sash, rolled sleeves
    M(lambda p: p.face("short", "moustache").shirt(LINEN, sleeves="rolled").vest("#5a3a2a", kind="open")
      .legs("trousers", "#6a5a44", feet="boots").waist_down("#6a5a44").belt("#a8322c", y=8, h=1, kind="sash").hat("straw", "#d8c48a", "#3a2a1a")),
    # a Neapolitan fisherman: the red knitted cap, bare feet, rolled trousers
    M(lambda p: p.face("curly", "stubble").shirt("#e8e0cc", sleeves="rolled", open_neck=True)
      .legs("trousers", "#3a4a6a", feet="barefoot").waist_down("#3a4a6a").belt("#a8322c", y=8, h=1)
      .hat("phrygian", "#b02a2a")),
    # a Calabrian or Abruzzese shepherd: the conical hat, a sheepskin, cioce sandals with leg wraps
    M(lambda p: p.face("long", "full").shirt(LINEN).vest("#1e1e22", kind="bolero", trim="#a8322c")
      .legs("wrapped", "#2a2a2a", "#5a3a2a", c3="#e8e0cc", feet="sandals").hat("slouch", "#2a2a2a")),
    # a signore: silk hat, frock coat
    M(lambda p: p.face("parted", "imperial").shirt(LINEN).vest("#5a4a3a").neck("cravat", "#151515")
      .legs("trousers", "#5a5a5e", feet="shoes").coat("frock", "#22222a").hat("tophat", "#161616")),
    # a Garibaldino: the red shirt, a slouch hat
    M(lambda p: p.face("short", "full").shirt("#b0222a").neck("kerchief", "#1e1e22").legs("trousers", "#5a5a62", feet="boots")
      .belt("#3a2a1a", y=8).hat("slouch", "#2a2a2a")),
    # a clerk: bowler, lounge suit
    M(lambda p: p.face("parted", "moustache").shirt(LINEN).vest("#3a3a3a").neck("tie", "#3a2a2a")
      .legs("trousers", "#5a5040", feet="shoes").coat("sack", "#3a3a30").hat("bowler", "#1a1a1a")),
    # a gondolier of Venice: straw boater with a ribbon, white shirt, sash
    M(lambda p: p.face("short", None).shirt("#f0ece4").legs("trousers", "#1e1e22", feet="shoes").waist_down("#1e1e22")
      .belt("#a8322c", y=8, h=1, kind="sash").hat("boater", "#e0cc8a", "#1e2a5a")),
    # a Ciociara: the folded white head-cloth (tovaglia), the laced bodice, apron
    F(lambda p: p.face("bun").bodice("#a8222a", "#1e1e22", kind="folk").skirt("#2a3a6a", kind="pleated", feet="sandals")
      .apron("#e8c040", stripes="#a8222a").hat("kerchief_back", "#f4f0e6")),
    # a Venetian woman: the black zendale shawl over the head
    F(lambda p: p.face("bun").bodice("#3a3a4a", kind="high").skirt("#3a3a4a").hat("zendale", "#141416")),
    # a peasant woman: headscarf, shawl, apron
    F(lambda p: p.face("bun").bodice("#6a4a3a", kind="high").skirt("#8a5a2a", kind="plain")
      .apron("#2a3a5a").shawl("#c8a040", "#8a5a1a", kind="crossed").hat("headscarf", "#c8302a", c3="#e8c040")),
    # a signora of the 1860s: crinoline
    F(lambda p: p.face("centre").bodice("#2a5a5a", kind="pagoda").skirt("#2a5a5a", kind="crinoline").hat("mantilla", "#1a1a1a")),
    # a lady of the 1870s: bustle
    F(lambda p: p.face("bun").bodice("#6a3a2a", kind="jacket").skirt("#6a3a2a", kind="bustle").hat("boater", "#2a1a1a", "#6a3a2a")),
]

STYLES["spanish"] = [
    # an Andalusian majo: the calañés hat, short jacket, red faja, breeches and leather gaiters
    M(lambda p: p.face("short", "chops").shirt(LINEN).vest("#2a2a2a", kind="bolero", trim="#c8a040")
      .legs("breeches", "#1e1e22", "#8a6a44", feet="boots", fc="#7a5a3a").belt("#a8222a", y=7, h=2, kind="sash")
      .coat("bolero", "#6a4a2a", "#c8a040").hat("calanes", "#1a1a1a")),
    # a Catalan peasant: the red barretina, a sash, espadrilles
    M(lambda p: p.face("short", None).shirt(LINEN, sleeves="rolled").vest("#2a2a3a", kind="open")
      .legs("trousers", "#4a3a2a", feet="sandals", fc="#e8e0cc").waist_down("#4a3a2a").belt("#7a1a1a", y=7, h=2, kind="sash")
      .hat("barretina", "#a8222a", "#7a1a1a")),
    # a Basque: the boina, a blouse, espadrilles
    M(lambda p: p.face("short", None).shirt("#2a3a6a").legs("trousers", "#3a3a3a", feet="sandals", fc="#e8e0cc")
      .waist_down("#3a3a3a").belt("#a8222a", y=8, h=1, kind="sash").hat("boina", "#1a1e2e")),
    # a Castilian countryman: the capa (a long dark cloak), a wide hat
    M(lambda p: p.face("short", "full").shirt(LINEN).legs("breeches", "#3a2a1a", "#3a3a3a", feet="boots")
      .coat("overcoat", "#3a2a22").shawl("#3a2a22", kind="shoulders").hat("slouch", "#1e1e1e")),
    # a caballero: silk hat, frock coat
    M(lambda p: p.face("parted", "chops").shirt(LINEN).vest("#1e1e22").neck("cravat", "#151515")
      .legs("trousers", "#3a3a3e", feet="shoes").coat("frock", "#1e1e22").hat("tophat", "#161616")),
    # a muleteer (arriero): the kerchief round the head, the sash, a striped blanket over the shoulder
    M(lambda p: p.face("short", "stubble").shirt(LINEN, sleeves="rolled").legs("trousers", "#5a4a3a", feet="sandals")
      .waist_down("#5a4a3a").belt("#a8222a", y=7, h=2, kind="sash").poncho("#a8322c", "#2a2a2a", "#e8c040", kind="serape")
      .hat("kerchief_back", "#a8322c")),
    # a priest: the cassock and the shovel hat
    M(lambda p: p.face("short", None).tunic("#141416", length=11, fasten="centre", collar="stand", buttons="#3a3a3a")
      .robe_legs("#141416", feet="shoes").hat("slouch", "#141416")),
    # a lady with the mantilla and fan: black lace over the comb
    F(lambda p: p.face("centre").bodice("#1e1e22", kind="high").skirt("#1e1e22", kind="flounced").hat("mantilla", "#141414")),
    # a lady in white mantilla (the festive blanca), red dress
    F(lambda p: p.face("centre").bodice("#a8222a", kind="pagoda").skirt("#a8222a", kind="crinoline").hat("mantilla", "#f0ece4")),
    # a gitana / Andalusian woman: the flounced polka-dot dress and a shawl
    F(lambda p: p.face("bun").bodice("#c8302a", kind="high").skirt("#c8302a", "#f0e8d8", kind="flounced", hem="#f0e8d8")
      .shawl("#141414", kind="crossed").hat("flowers", "#e8302a")),
    # a peasant woman: headscarf, apron
    F(lambda p: p.face("bun").bodice("#3a3a2a", kind="high").skirt("#5a3a2a").apron("#2a2a3a")
      .shawl("#7a5a2a", kind="crossed").hat("headscarf", "#1e1e22")),
    # a maid: the dark dress
    F(lambda p: p.face("bun").bodice("#2a2a2e", kind="high").skirt("#2a2a2e").apron("#f0ece4", kind="bib")),
]

STYLES["russian"] = [
    # a muzhik: the red kosovorotka belted with a cord, portki, onuchi and bast lapti, the beard
    M(lambda p: p.face("cropped", "full").legs("wrapped", "#5a5a5a", "#6a5a3a", c3="#d8d0bc", feet="lapti")
      .tunic("#b02a2a", trim="#e8c040", length=3, fasten="side", collar="round").belt("#2a2a5a", y=8, kind="cord", c2="#e8c040")
      .hat("kartuz", "#2a2a2e")),
    # a peasant in a white shirt, a felt hat
    M(lambda p: p.face("cropped", "long").legs("wrapped", "#4a4a4a", "#5a4a30", c3="#e0d8c4", feet="lapti")
      .tunic("#ece6d6", trim="#b02a2a", length=3, fasten="side", collar="round").belt("#b02a2a", y=8, kind="cord")
      .hat("slouch", "#5a4a3a")),
    # a merchant: the blue poddyovka, high boots, the kartuz, a long beard
    M(lambda p: p.face("parted", "long").shirt("#e8e0cc").legs("trousers", "#1e1e22", feet="tall")
      .coat("caftan", "#1e2a4a").belt("#1e1e22", y=8).hat("kartuz", "#1e1e22")),
    # a coachman (yamshchik): the padded caftan, the low hat, the sash
    M(lambda p: p.face("parted", "full").legs("trousers", "#1e1e22", feet="tall").shirt("#b02a2a")
      .coat("caftan", "#2a2a3a").belt("#c8302a", y=8, h=1, kind="sash").hat("slouch", "#1e1e1e")),
    # a civil servant: the uniform coat of the Table of Ranks, the cap with a cockade
    M(lambda p: p.face("short", "chops").shirt(LINEN).legs("trousers", "#2a2a2e", feet="shoes")
      .coat("frock_db", "#1e3a2e", button="#c8a850").hat("kartuz", "#1e3a2e")),
    # a gentleman: silk hat, overcoat
    M(lambda p: p.face("parted", "full").shirt(LINEN).neck("cravat", "#151515").legs("trousers", "#4a4a50", feet="shoes")
      .coat("frock", "#22222a").hat("tophat", "#161616")),
    # a Tatar: the embroidered skullcap, a long chapan
    M(lambda p: p.face("shaved", "goatee").shirt(LINEN).legs("trousers", "#2a2a2a", feet="tall")
      .coat("caftan", "#3a5a3a", "#c8a040").belt("#c8a040", y=8, kind="sash").hat("tyubeteika", "#2a2a4a", "#c8a040"),
      skin=TURK + SLAV[:2], hair=BLACK),
    # a Cossack or Caucasian: the cherkeska with gazyri, the papakha
    M(lambda p: p.face("short", "moustache").shirt("#1e1e22").legs("trousers", "#1e1e22", feet="tall")
      .coat("cherkeska", "#5a4a3a", "#e8e0c8").belt("#1e1e22", y=8, buckle="#c8c8c8").hat("papakha", "#2a2a2a", "#a8222a")),
    # a peasant woman: the sarafan and the kokoshnik for a holiday
    F(lambda p: p.face("plait").bodice("#a8222a", "#e8c040", kind="sarafan").skirt("#a8222a", "#e8c040", kind="plain", hem="#e8c040")
      .hat("kokoshnik", "#a8222a", "#e8c040", "#f0f0e8")),
    # a married peasant woman: the povoinik and a printed platok, the blue sarafan
    F(lambda p: p.face("bun").bodice("#2a3a7a", "#c8302a", kind="sarafan").skirt("#2a3a7a", kind="plain")
      .apron("#ece6d6").hat("platok", "#c8302a", "#1e1e22", "#e8c040")),
    # a merchant's wife: the shawl, a silk dress
    F(lambda p: p.face("centre").bodice("#5a2a5a", kind="high").skirt("#5a2a5a", kind="crinoline")
      .shawl("#c8302a", "#e8c040", kind="long").hat("platok", "#c8302a", "#1e1e22", "#e8c040")),
    # a lady of St Petersburg: bustle, a fur-trimmed jacket
    F(lambda p: p.face("bun").bodice("#2a3a2a", kind="jacket").skirt("#2a3a2a", kind="bustle").hat("papakha", "#3a2a1e", "#2a3a2a")),
]

STYLES["swedish"] = [
    # a Dalarna man (Leksand): the blue coat, yellow leather breeches, red-tasselled stockings, the round hat
    M(lambda p: p.face("long", None).shirt(LINEN).vest("#a8222a", kind="high", button="#c8c8c8")
      .legs("breeches", "#c8a050", "#ece6d6", feet="shoes").coat("frock", "#1e2a5a").hat("slouch", "#1a1a1a")),
    # a farmhand: the knitted cap, a homespun waistcoat
    M(lambda p: p.face("short", "chinstrap").shirt(LINEN, sleeves="rolled").vest("#4a4a3a")
      .legs("trousers", "#4a4038", feet="boots").waist_down("#4a4038").hat("tam", "#a8222a", "#a8222a", "#e8e0cc")),
    # a sawmill or iron-works hand
    M(lambda p: p.face("short", "full").shirt("#5a6a8a", sleeves="rolled").apron("#5a3a22", kind="smith")
      .legs("trousers", "#2e2e30", feet="boots").hat("flatcap", "#2a2a2a")),
    # a Stockholm burgher: silk hat, frock coat
    M(lambda p: p.face("parted", "chops").shirt(LINEN).vest("#4a4a4a").neck("cravat", "#151515")
      .legs("trousers", "#5a5c62", feet="shoes").coat("frock", "#22283a").hat("tophat", "#161616")),
    # a clerk
    M(lambda p: p.face("parted", "moustache").shirt(LINEN).vest("#3a3a40").neck("tie", "#1e1e2a")
      .legs("trousers", "#4a4a50", feet="shoes").coat("sack", "#3a3a40").hat("bowler", "#1a1a1a")),
    # a fisherman of the west coast: sou'wester-ish cap, the knitted jersey, sea boots
    M(lambda p: p.face("short", "chinstrap").shirt("#2a3050").legs("trousers", "#2a2a2e", feet="tall", fc="#1a1a1a")
      .waist_down("#2a2a2e").hat("kartuz", "#2a2e3a")),
    # a Dalarna woman (Rättvik): the striped apron, the red bodice, the white cap
    F(lambda p: p.face("plait").bodice("#a8222a", "#2a4a8a", kind="folk").skirt("#1e1e22", kind="plain")
      .apron("#c8302a", stripes="#2a3a7a").hat("mobcap", "#f4f0e6")),
    # a girl in Swedish folk dress: the yellow apron, the red cap
    F(lambda p: p.face("plait").bodice("#2a3a6a", "#c8302a", kind="folk").skirt("#1e3a5a", kind="plain")
      .apron("#e8c040", stripes="#3a6a3a").hat("povoinik", "#c8302a", "#e8c040")),
    # a servant: headscarf, apron
    F(lambda p: p.face("bun").bodice("#3a3a4a", kind="high").skirt("#3a3a4a").apron("#ece6d6").hat("headscarf", "#f0ece0")),
    # a burgher's wife: the 1860s crinoline
    F(lambda p: p.face("centre").bodice("#4a5a3a", kind="pagoda").skirt("#4a5a3a", kind="crinoline")
      .hat("bonnet", "#e8dcc4", "#4a5a3a")),
    # a lady of the 1870s
    F(lambda p: p.face("bun").bodice("#3a2a4a", kind="jacket").skirt("#3a2a4a", kind="bustle").hat("boater", "#1a1a1a", "#3a2a4a")),
    # a Sami woman at the winter market: the blue gákti with red and yellow bands
    F(lambda p: p.face("braids").tunic("#2a4aa8", trim="#c8302a", length=6, fasten="none", collar="stand", hem="#e8c040")
      .belt("#c8302a", y=8, buckle="#c8c8c8").legs("trousers", "#2a2a3a", feet="mukluks").hat("bonnet", "#2a4aa8", "#c8302a", "#e8c040"),
      skin=SLAV, hair=DARK),
]

STYLES["dutch"] = [
    # a Volendam fisherman: the baggy dark trousers, a short jacket with silver buttons, a round cap, klompen
    M(lambda p: p.face("short", None).shirt("#a8322c").vest("#1e1e22", kind="double", button="#d8d8d8")
      .legs("salvar", "#1e1e22", "#1e1e22", feet="clogs").hat("kartuz", "#1e1e22")),
    # a farmer: the cap, a smock, klompen
    M(lambda p: p.face("short", "chinstrap").legs("trousers", "#3a3a3e", feet="clogs").smock("#5a6e86", length=4, kind="blouse")
      .hat("flatcap", "#26324a")),
    # a dockworker: the cap, a striped shirt
    M(lambda p: p.face("short", "moustache").shirt("#e8e4dc", sleeves="rolled").legs("trousers", "#4a4a50", feet="clogs")
      .waist_down("#4a4a50").braces("#2a2a2a").hat("flatcap", "#3a3a3a")),
    # a merchant of Amsterdam: silk hat, frock coat
    M(lambda p: p.face("parted", "chinstrap").shirt(LINEN).vest("#2a2a2a").neck("cravat", "#151515")
      .legs("trousers", "#3c3e44", feet="shoes").coat("frock", "#1a1a1e").hat("tophat", "#161616")),
    # a clerk
    M(lambda p: p.face("parted", "moustache").shirt(LINEN).vest("#3a3a3a").neck("tie", "#2a2a2a")
      .legs("trousers", "#4a4a44", feet="shoes").coat("sack", "#2a2a30").hat("bowler", "#1a1a1a")),
    # a Zeeland farmer: the round hat, a short jacket with silver buttons
    M(lambda p: p.face("short", None).shirt(LINEN).vest("#1e1e22", kind="high", button="#e0e0d8")
      .legs("trousers", "#1e1e22", feet="shoes").belt("#1e1e22", y=8, buckle="#e0e0d8").hat("bowler", "#1a1a1a")),
    # a Volendam woman: the winged lace cap, striped skirt, the coral necklace
    F(lambda p: p.face("bun").bodice("#1e1e22", kind="folk", chemise="#c8a8a0", c2="#2a2a6a").skirt("#1e1e22", "#3a2a5a", kind="striped", feet="clogs")
      .apron("#2a3a6a", stripes="#1e2a4a").necklace("#c8302a", y=1).hat("winged", "#f6f4ee")),
    # a Zeeland woman: the lace cap with the gold spirals at the temples, the coral, the bodice
    F(lambda p: p.face("bun").bodice("#2a4a2a", "#c8302a", kind="folk", sleeves="short").skirt("#1e1e22", kind="pleated")
      .apron("#1e2a4a").necklace("#c8302a", "#e8c040", y=0).hat("coiffe", "#f6f4ee", "#d8b040")),
    # a Friesian woman: the gold helmet under a lace cap
    F(lambda p: p.face("centre").bodice("#3a2a3a", kind="high").skirt("#3a2a3a").shawl("#7a3a3a", "#c8a040", kind="crossed")
      .hat("coiffe", "#f0ece4", "#e8c040")),
    # a maid
    F(lambda p: p.face("bun").bodice("#2a3a5a", kind="high").skirt("#2a3a5a", "#24324e", kind="checked").apron("#f0ece4", kind="bib")
      .hat("mobcap", "#f4f2ec")),
    # a burgher's wife: black silk, the crinoline
    F(lambda p: p.face("centre").bodice("#1e1e22", kind="pagoda").skirt("#1e1e22", kind="crinoline").hat("bonnet", "#f4f0e6", "#1e1e22")),
    # a Javanese servant in the Indies: the kebaya and batik sarong (the Dutch towns of the East)
    F(lambda p: p.face("bun").tunic("#f0ece4", length=3, fasten="centre", collar="v").skirt("#6a3a1a", "#2a1a10", kind="wrap", feet="sandals")
      .shawl("#a8322c", kind="plaid"), skin=["#b8845a", "#a8764e"], hair=BLACK),
]

STYLES["ottoman"] = [
    # a Turkish villager: the fez wrapped in a cloth, the short jacket (cepken), the sash, şalvar
    M(lambda p: p.face("shaved", "moustache").shirt(LINEN).vest("#3a5a3a", kind="bolero", trim="#c8a040")
      .legs("salvar", "#2a3a6a", "#1e2a4a", feet="slippers", fc="#8a3a2a").belt("#a8322c", y=7, h=2, kind="sash", c2="#e8c040")
      .coat("cepken", "#5a3a2a", "#c8a040").hat("sarik", "#e8e0cc", "#a8222a")),
    # a porter (hamal): the saddle, a fez, şalvar
    M(lambda p: p.face("shaved", "full").shirt("#d8ccb0", sleeves="rolled").vest("#6a4a2a", kind="open")
      .legs("salvar", "#5a4a3a", feet="slippers", fc="#5a3a1e").belt("#2a2a2a", y=7, h=2, kind="sash").hat("fez", "#a02828", "#1a1a1a")),
    # an effendi of the Tanzimat: the fez and the black stambouline
    M(lambda p: p.face("short", "full").shirt(LINEN).legs("trousers", "#1e1e22", feet="shoes")
      .coat("stambouline", "#1a1a22").hat("fez", "#a82424", "#141414")),
    # an alim (a scholar): the white turban, the long robe (cübbe)
    M(lambda p: p.face("shaved", "long", grey=True).shirt(LINEN).robe_legs("#3a4a3a", feet="slippers", fc="#c8a040")
      .coat("entari", "#3a4a3a", "#ece6d6").belt("#ece6d6", y=8, h=1, kind="sash").hat("sarik", "#f4f0e6", "#3a6a3a")),
    # an Arab of Syria or the Hejaz: the keffiyeh and agal, the bisht over the thobe
    M(lambda p: p.face("short", "full").shirt("#f0ece0").robe_legs("#f0ece0", feet="sandals")
      .coat("entari", "#5a3a22", "#c8a040").hat("keffiyeh", "#f0ece4", "#141414"), skin=ARAB, hair=BLACK),
    # an Albanian or Greek: the white fustanella, the embroidered jacket, the red fez
    M(lambda p: p.face("short", "moustache").shirt(LINEN, sleeves="wide").vest("#a8222a", kind="bolero", trim="#c8a040")
      .legs("fustanella", "#f4f0e6", "#e8e4d8", feet="opanci").belt("#a8222a", y=7, h=2, kind="sash")
      .coat("cepken", "#1e2a4a", "#c8a040").hat("fez", "#b02a2a", "#1a1a2a"), skin=C_EU + TURK[:1]),
    # a Kurd or Anatolian herdsman: a felt cap wound with a scarf, a striped robe
    M(lambda p: p.face("short", "full").shirt(LINEN).legs("salvar", "#5a4a3a", feet="opanci")
      .tunic("#6a4a2a", trim="#c8a040", length=5, fasten="none", collar="v").belt("#a8322c", y=7, h=2, kind="sash")
      .hat("sarik", "#8a2a2a", "#3a2a1a")),
    # a coffee-house waiter: the fez, white shirt, embroidered vest
    M(lambda p: p.face("short", "moustache").shirt(LINEN).vest("#2a2a5a", kind="bolero", trim="#c8a040")
      .legs("salvar", "#1e1e22", feet="slippers", fc="#c8302a").belt("#a8322c", y=8, kind="sash").hat("fez", "#a82424", "#141414"),
      skin=TURK + ARAB),
    # a lady of Istanbul outdoors: the ferace and the white yaşmak
    F(lambda p: p.face("bun").shirt("#5a6a3a").robe_legs("#5a6a3a", feet="slippers", fc="#c8a040").coat("stambouline", "#5a6a3a")
      .hat("yashmak", "#f6f4ee")),
    # a woman at home: the entari over şalvar, a headscarf (yemeni) with a printed edge
    F(lambda p: p.face("braids").shirt("#f0ece0").legs("salvar", "#a8322c", feet="slippers", fc="#c8a040")
      .coat("entari", "#2a4a7a", "#c8a040").belt("#c8a040", y=7, h=1, kind="sash").hat("headscarf", "#e8c040", c3="#a8222a")),
    # a village woman: the şalvar, an apron, the headscarf tied back
    F(lambda p: p.face("bun").shirt(LINEN).legs("salvar", "#7a2a3a", feet="opanci").apron("#c8302a", stripes="#2a2a5a", y=8)
      .vest("#1e1e22", kind="bolero", trim="#c8a040").hat("kerchief_back", "#ece6d6")),
    # an Arab woman: the black abaya over the head
    F(lambda p: p.face("bun").bodice("#2a2a5a", kind="high").skirt("#2a2a5a").hat("chador", "#141416"), skin=ARAB, hair=BLACK),
]

STYLES["south_american"] = [
    # a gaucho: the wide-brimmed hat, the poncho, the chiripá over fringed calzoncillos, the botas de potro
    M(lambda p: p.face("long", "full").shirt(LINEN).legs("chiripa", "#5a2a2a", "#3a1a1a", c3="#f0ece4", feet="boots", fc="#c8a070")
      .belt("#3a2a1a", y=8, h=2, buckle="#d8d8d8").poncho("#8a2a2a", "#1e1e22", "#e8c040", kind="stripes")
      .hat("gaucho", "#1e1e1e")),
    # a llanero / huaso: the straw hat, white shirt, the poncho over the shoulder
    M(lambda p: p.face("short", "moustache").shirt(LINEN).legs("trousers", "#ece6d6", feet="sandals")
      .poncho("#a8322c", "#2a3a6a", "#e8c040", kind="serape").hat("sombrero", "#d8c48a", "#3a2a1a")),
    # an Andean peasant: the chullo, the poncho, sandals (ojotas)
    M(lambda p: p.face("long", None).shirt("#ece6d6").legs("trousers", "#3a2a1e", feet="sandals")
      .poncho("#a8222a", "#2a2a5a", "#e8c040", kind="bands").hat("chullo", "#a8222a", "#ece6d6"), skin=INDIG, hair=BLACK),
    # a criollo gentleman: the silk hat, frock coat
    M(lambda p: p.face("parted", "chops").shirt(LINEN).vest("#e8e0cc").neck("cravat", "#151515")
      .legs("trousers", "#e0dacb", feet="shoes").coat("frock", "#1e1e24").hat("tophat", "#161616"), skin=CRIOLLO),
    # a merchant: white linen suit, straw hat (the tropics)
    M(lambda p: p.face("parted", "moustache").shirt(LINEN).vest("#e8e0cc").neck("bow", "#1e1e1e")
      .legs("trousers", "#e8e2d2", feet="shoes").coat("sack", "#ece6d6").hat("boater", "#e0cc8a", "#1e1e1e")),
    # a Brazilian labourer: white cotton, barefoot, a straw hat
    M(lambda p: p.face("cropped", None).shirt("#ece6d6", sleeves="rolled").legs("trousers", "#ece6d6", feet="barefoot")
      .waist_down("#ece6d6").belt("#5a3a1e", y=8).hat("straw", "#c8b47a", "#3a2a1a"), skin=AFR, hair=BLACK),
    # a vaquero / charro: the sombrero, the short jacket, the sash
    M(lambda p: p.face("short", "moustache").shirt(LINEN).legs("trousers", "#3a2a1e", "#d8d8d8", feet="tall", fc="#5a3a1e")
      .belt("#a8222a", y=8, h=1, kind="sash").coat("bolero", "#3a2a1e", "#d8d8d8").hat("sombrero", "#2a2016", "#d8d8d8"), skin=MEST),
    # a Baiana: the turban, white lace blouse, the full skirt, the striped cloth (pano da costa)
    F(lambda p: p.face("bun").bodice("#f4f0e6", kind="folk", chemise="#f4f0e6", c2="#f4f0e6").skirt("#f4f0e6", kind="flounced")
      .shawl("#2a4a8a", "#c8302a", kind="plaid").necklace("#e8c040", "#c8302a", y=1).hat("gele", "#f4f0e6", "#e0dcd0"), skin=AFR, hair=BLACK),
    # an Andean woman: the pollera skirts, the shawl (lliclla), the montera
    F(lambda p: p.face("braids").bodice("#a8222a", kind="high").skirt("#2a6a3a", "#a8222a", kind="banded")
      .shawl("#c8302a", "#2a2a5a", kind="crossed").hat("montera", "#1e1e1e", "#c8302a"), skin=INDIG, hair=BLACK),
    # a tapada of Lima: the saya and the manto (the 1830s-50s)
    F(lambda p: p.face("bun").bodice("#141416", kind="high").skirt("#3a2a2a", kind="pleated").hat("manto", "#141416")),
    # a criolla lady: the crinoline, a mantilla
    F(lambda p: p.face("centre").bodice("#3a6a9a", kind="pagoda").skirt("#3a6a9a", kind="crinoline").hat("mantilla", "#141414"), skin=CRIOLLO),
    # a mestiza: the rebozo over the head, the white blouse, a red skirt
    F(lambda p: p.face("braids").bodice("#ece6d6", kind="folk", chemise="#ece6d6", c2="#ece6d6").skirt("#a8222a", kind="plain", feet="sandals")
      .hat("rebozo", "#2a3a5a", c3="#ece6d6"), skin=MEST),
]

STYLES["japanese"] = [
    # a farmer: the sedge kasa, a short kimono tucked up, momohiki, the straw rain cape is for winter
    M(lambda p: p.face("topknot", None).kimono("#2e3a5e", collar="#e8e4d8", obi="#5a4a3a", men=True, sleeves="long", feet="sandals")
      .legs("momohiki", "#24262c", feet="sandals").hat("kasa", "#c8b070", "#8a6a3a")),
    # an artisan: the happi coat, momohiki, the hachimaki
    M(lambda p: p.face("topknot", None).tunic("#26355a", trim="#e8e4d8", length=3, fasten="none", collar="v")
      .belt("#a02a2a", y=7, h=1).legs("momohiki", "#1e2028", feet="tabi", fc="#2a2a3a").hat("hachimaki", "#f4f0e6", "#f4f0e6")),
    # a merchant: kimono and haori with the crest, tabi and geta
    M(lambda p: p.face("topknot", None).kimono("#5a4a3a", collar="#e8e4d8", obi="#2a2a2a", men=True, haori="#1e1e22", kamon="#e8e4d8")),
    # a samurai: kimono, haori, hakama (the two swords left at the door)
    M(lambda p: p.face("topknot", None).kimono("#2e3440", collar="#e8e4d8", obi="#6a5a3a", men=True, haori="#141418",
                                                 hakama="#4a4a5a", feet="geta")),
    # a rickshaw puller of the 1870s: the bowl hat, a short coat, bare legs
    M(lambda p: p.face("cropped", None).tunic("#2a3a6a", trim="#ece6d6", length=1, fasten="none", collar="v")
      .belt("#ece6d6", y=8).legs("momohiki", "#1e2a4a", feet="sandals").hat("jingasa", "#3a3a4a", c3="#e8e4d8")),
    # a Meiji gentleman: the western suit and bowler, the hair cut short (the 1870s)
    M(lambda p: p.face("parted", "moustache").shirt(LINEN).vest("#2a2a2a").neck("bow", "#1e1e1e")
      .legs("trousers", "#3a3a40", feet="shoes").coat("frock", "#1e1e22").hat("bowler", "#1a1a1a")),
    # a fisherman: the tenugui round the head, a short kimono
    M(lambda p: p.face("topknot", None).kimono("#3a4a6a", collar="#ece6d6", obi="#ece6d6", men=True, sleeves="rolled", feet="barefoot")
      .legs("momohiki", "#2a3a5a", feet="barefoot").hat("tenugui", "#ece6d6", "#2a3a5a")),
    # a townswoman: the shimada with comb and pins, a striped kimono, the obi
    F(lambda p: p.face("bun").kimono("#5a3a4a", collar="#f4f0e6", obi="#c8a838", obi2="#a8322c", pattern="#7a5a6a")
      .hat("kanzashi", "#141210", "#c8302a")),
    # a young woman: the bright furisode, the wide obi
    F(lambda p: p.face("bun").kimono("#a8322c", collar="#f4f0e6", obi="#e8c040", obi2="#2a4a8a", pattern="#e8a0a0")
      .hat("kanzashi", "#141210", "#e8c040")),
    # a farm woman: the tenugui over the hair, the tasuki-tied sleeves, an apron, momohiki
    F(lambda p: p.face("bun").kimono("#3a4a5a", collar="#ece6d6", obi="#5a4a3a", men=True, sleeves="rolled", feet="sandals")
      .apron("#2a3a5a", y=8).legs("momohiki", "#2a3a5a", "#c8ccd8", feet="sandals").hat("tenugui", "#ece6d6", "#2a3a5a", "#2a3a5a")),
    # a samurai lady: dark kimono, the haori
    F(lambda p: p.face("bun").kimono("#2a2a3a", collar="#f4f0e6", obi="#8a6a3a", obi2="#c8a838", pattern="#3a3a5a")
      .hat("kanzashi", "#141210", "#c8a838")),
    # a tea-house girl: the kasa, a light kimono
    F(lambda p: p.face("bun").kimono("#5a7a8a", collar="#f4f0e6", obi="#a8322c", obi2="#e8c040", pattern="#e8e4d8")
      .hat("kasa", "#d8c080", "#a8322c")),
]

STYLES["chinese"] = [
    # a coolie: the bamboo hat, a short jacket fastened at the side, rolled trousers, straw sandals
    M(lambda p: p.face("queue", None).tunic("#3a4a6a", length=1, fasten="diagonal", collar="stand", sleeves="rolled")
      .legs("trousers", "#2a2a30", feet="sandals").hat("kasa", "#c8b070", "#8a6a3a")),
    # a farmer: the quilted jacket, the conical hat, cloth shoes
    M(lambda p: p.face("queue", None).tunic("#2a3a5a", trim="#1e2a3a", length=1, fasten="diagonal", collar="stand")
      .legs("trousers", "#1e1e24", feet="cloth").hat("kasa", "#b89a60", "#6a4a2a")),
    # a merchant: the changshan, the magua riding jacket, the melon cap with its red knot
    M(lambda p: p.face("queue", None).tunic("#4a6a8a", length=11, fasten="diagonal", collar="stand", sleeves="long")
      .robe_legs("#4a6a8a", kind="changshan", feet="cloth").coat("magua", "#1e1e24", "#2a2a2e", button="#c8a040")
      .hat("guapi", "#141414", "#c8302a")),
    # a scholar-official: the official hat with its red fringe and button, a dark surcoat with the rank badge
    M(lambda p: p.face("queue", "thin", grey=True).tunic("#2a3a5a", length=11, fasten="diagonal", collar="stand")
      .robe_legs("#2a3a5a", kind="changshan", feet="cloth", fc="#141414").coat("magua", "#141418", "#1e1e22", button="#c8a040")
      .rank_badge("#c8a040", "#2a4a8a").hat("qing_official", "#c8302a", "#e8dcc4", "#2a4aa8")),
    # a shopkeeper: the long gown in grey, the cap
    M(lambda p: p.face("queue", None).tunic("#6a6a6a", length=11, fasten="diagonal", collar="stand", trim="#3a3a3a")
      .robe_legs("#6a6a6a", kind="changshan", feet="cloth").hat("guapi", "#141414", "#141414")),
    # a boatman of the Pearl River: bare to the waist, a cloth round the head
    M(lambda p: p.face("queue", None).legs("trousers", "#2a2a30", feet="barefoot").belt("#3a3a4a", y=8, h=1)
      .hat("tenugui", "#ece6d6", "#3a3a4a")),
    # a Manchu bannerman: the riding jacket over a long robe, boots
    M(lambda p: p.face("queue", "thin").tunic("#7a5a3a", length=11, fasten="diagonal", collar="stand")
      .robe_legs("#7a5a3a", kind="changshan", feet="tall", fc="#141414").coat("magua", "#2a2a4a", button="#c8a040")
      .hat("guapi", "#2a2a2a", "#c8302a")),
    # a Han woman: the ao jacket with its trimmed border, the pleated skirt, the hair in a bun with pins
    F(lambda p: p.face("bun").tunic("#5a7a9a", trim="#1e2a3a", length=3, fasten="diagonal", collar="stand", sleeves="wide", hem="#1e2a3a")
      .skirt("#1e2a3a", kind="pleated", feet="cloth", fc="#a8322c", flare=False)),
    # a lady in red: the jacket with the broad embroidered border
    F(lambda p: p.face("bun").tunic("#a8222a", trim="#e8c040", length=4, fasten="diagonal", collar="stand", sleeves="wide", hem="#e8c040")
      .skirt("#2a2a5a", kind="pleated", feet="cloth", fc="#a8322c", flare=False).earrings("#e8c040")),
    # a Manchu lady: the liangbatou headdress, the long robe, platform shoes
    F(lambda p: p.face("bun").tunic("#2a6a5a", trim="#e8c040", length=11, fasten="diagonal", collar="stand", sleeves="wide")
      .robe_legs("#2a6a5a", kind="changshan", feet="cloth", fc="#f0ece0").hat("liangbatou", "#141414", "#c8302a")),
    # a peasant woman: the blue cotton jacket and trousers, the head cloth
    F(lambda p: p.face("bun").tunic("#3a5a8a", trim="#1e2a3a", length=2, fasten="diagonal", collar="stand")
      .legs("trousers", "#1e2a3a", feet="cloth").apron("#1e2a3a", y=8).hat("headscarf", "#2a3a5a")),
    # a boatwoman (Tanka): the wide bamboo hat, black jacket and trousers
    F(lambda p: p.face("bun").tunic("#1e1e24", length=2, fasten="diagonal", collar="stand", sleeves="rolled")
      .legs("trousers", "#1e1e24", feet="barefoot").hat("kasa", "#c8b070", "#1e1e24")),
]

STYLES["indian"] = [
    # a ryot (cultivator): the dhoti, a cloth over the shoulder, a loose pagri
    M(lambda p: p.face("short", "moustache").legs("dhoti", "#ece6d6", feet="barefoot").shawl("#ece6d6", kind="plaid")
      .hat("pagri", "#ece6d6", "#d8d0c0")),
    # a Rajput: the bright safa, the angarkha tied at the side, the churidar
    M(lambda p: p.face("short", "full").legs("trousers", "#f0ece4", feet="slippers", fc="#c8a040")
      .coat("angarkha", "#f0ece4", "#c8a040").belt("#c8302a", y=8, h=1, kind="sash").hat("safa", "#e87a1a", "#c8302a")),
    # a Sikh: the dastar, the kurta, the full beard
    M(lambda p: p.face("short", "long").tunic("#ece6d6", length=6, fasten="centre", collar="round")
      .legs("pajama", "#ece6d6", feet="slippers", fc="#5a3a1e").hat("dastar", "#2a3a7a")),
    # a Muslim gentleman: the achkan and a white cap
    M(lambda p: p.face("short", "full").legs("pajama", "#f0ece4", feet="slippers", fc="#c8a040")
      .coat("achkan", "#2a3a2a", "#c8a040", button="#c8a040").hat("kufi", "#f0ece4", "#c8a040")),
    # a Bengali babu: the dhoti to the ankle, the kurta, the shawl, no hat
    M(lambda p: p.face("parted", "moustache").tunic("#f4f0e6", length=5, fasten="centre", collar="round")
      .legs("dhoti_long", "#f4f0e6", feet="slippers", fc="#1e1e1e").shawl("#c8a060", "#8a5a2a", kind="plaid")),
    # a bazaar porter: the lungi, bare chest, a head cloth
    M(lambda p: p.face("short", None).legs("lungi", "#2a4a8a", "#a8322c", feet="barefoot").belt("#ece6d6", y=8, h=1)
      .hat("pagri", "#c8302a")),
    # a Parsi or Gujarati merchant: the long white coat (angarkha) and the dark pagri
    M(lambda p: p.face("short", "moustache").legs("pajama", "#f0ece4", feet="slippers", fc="#1e1e1e")
      .coat("achkan", "#f4f0e6", "#e8e0cc", button="#c8c8c8").hat("pagri", "#3a2a3a", "#c8a040")),
    # a village woman: the sari, the pallu over the head
    F(lambda p: p.face("bun").sari("#c8302a", "#e8c040", blouse="#2a4a8a", head=True)),
    # a townswoman: a green sari with a gold border, bangles
    F(lambda p: p.face("bun").sari("#2a6a4a", "#e8c040", blouse="#a8322c").earrings("#e8c040")),
    # a Rajasthani woman: the ghagra (a full skirt), the choli, the odhni veil
    F(lambda p: p.face("bun").bodice("#a8322c", kind="choli").skirt("#e87a1a", "#a8222a", kind="border", feet="barefoot", hem="#e8c040")
      .hat("odhni", "#c8302a", "#e8c040", "#e8c040").earrings("#e8c040")),
    # a Muslim woman: the kurta and pyjama, the dupatta
    F(lambda p: p.face("bun").tunic("#5a3a7a", trim="#c8a040", length=6, fasten="centre", collar="round")
      .legs("pajama", "#ece6d6", feet="slippers", fc="#c8a040").hat("dupatta", "#ece6d6")),
    # a Tamil woman: the dark sari, the pallu round the waist
    F(lambda p: p.face("bun").sari("#6a2a4a", "#c8a040", blouse="#6a2a4a").earrings("#e8c040"), skin=SAS[2:]),
]


# ================================================================ the native peoples: tools/skins_native.py (NATIVE, NATIVE_KIT)


# people of 1836 who need more than Folk1836 does by itself: the trades and fashions that were not there yet
P1836 = {
    "japanese": {5: M(lambda p: p.face("topknot", None).kimono("#5a4632", collar="#ece6d6", obi="#2a2a3a", men=True, haori="#3a4a3a"))},   # a merchant
    "italian": {4: M(lambda p: p.face("short", "full").shirt("#e0d6bc").vest("#4a5a3a", kind="high").legs("breeches", "#5a4a3a", "#d8d0bc", feet="shoes")
                     .belt("#8a2a24", y=8, kind="sash").hat("slouch", "#3a2e24"))},                      # a muleteer
    "american": {
        # for the cowboy: a backwoodsman in a hunting shirt and fur cap; for the railroad man: a riverboat hand; for the Chinese
        # labourer (who came after 1848): a Yankee pedlar
        2: M(lambda p: p.face("long", "full").shirt("#b8a888").legs("leggings", "#7a5a3a", "#5a4028", feet="moccasins")
             .coat("buckskin", "#8a6a44", "#6a4c2e").belt("#2a1e14", y=8).hat("papakha", "#5a4632")),
        6: M(lambda p: p.face("short", "chops").shirt("#a83a30", sleeves="rolled").braces("#2a2420")
             .legs("trousers", "#d8ccb0", feet="boots").waist_down("#d8ccb0").hat("straw", "#d8c48a", "#1e1e1e")),
        7: M(lambda p: p.face("parted", "chops").shirt(LINEN).vest("#c8a868").neck("cravat", "#f0ece0")
             .legs("trousers", "#a8987a", feet="shoes").coat("tail", "#4a3a2a").hat("tophat", "#8a8478"), skin=NW_EU, hair=BROWN),
    },
}


def set_count(style, n):
    """write citizen_skins = n into the town style's JSON, keeping the file's own layout"""
    path = os.path.join(STYLE_DIR, style + ".json")
    if not os.path.exists(path):
        return
    with open(path, encoding="utf-8") as f:
        text = f.read()
    new = re.sub(r'("citizen_skins"\s*:\s*)\d+', lambda m: m.group(1) + str(n), text)
    if new != text:
        with open(path, "w", encoding="utf-8", newline="") as f:
            f.write(new)


def all_styles():
    from skins_native import NATIVE
    out = dict(STYLES)
    for k, v in NATIVE.items():
        out["native_" + k] = v
    return out


def main_era(era, folk, entries, before):
    """the cultures' people of an era into citizen/<era>: only those who look different from the ones {@code before} them"""
    n = 0
    for style, people in STYLES.items():
        if style == "indian":                                    # native peoples, not a playable culture
            continue
        for i, entry in enumerate(people):
            e = entries.get(style, {}).get(i, entry)
            p, q = make(style, i, e, KIT[style], folk), make(style, i, entry, KIT[style], before)
            out = os.path.join(OUT, era, f"{style}_{i}.png")
            if p.s.px == q.s.px and p.hats == q.hats:
                if os.path.exists(out):
                    os.remove(out)
                continue
            os.makedirs(os.path.dirname(out), exist_ok=True)
            p.save(out)
            hat = p.hats[-1] if p.hats else (None, None, None, None)
            for d in (skingear.GEAR_DIR, skingear.TEX_DIR):
                os.makedirs(os.path.join(d, era), exist_ok=True)
            skingear.write(f"{style}_{i}", *hat, gear_dir=os.path.join(skingear.GEAR_DIR, era), tex_dir=os.path.join(skingear.TEX_DIR, era))
            n += 1
    print("people of", era, "written:", n)


ERAS = {"1836": (Folk1836, P1836, Folk), "1890": (Folk1890, {}, Folk), "1912": (Folk1912, {}, Folk1890)}


def main(only=None):
    n = 0
    for style, people in all_styles().items():
        if only and style not in only:
            continue
        from skins_native import NATIVE_KIT
        kit = KIT.get(style) or NATIVE_KIT.get(style[len("native_"):], KIT["british"])
        for i, entry in enumerate(people):
            p = make(style, i, entry, kit)
            p.save(os.path.join(OUT, f"{style}_{i}.png"))
            hat = p.hats[-1] if p.hats else (None, None, None, None)
            if skingear.shape(hat[0]) is None and getattr(p, "style", None) == "topknot":
                hat = ("topknot", "#%02x%02x%02x" % p.hair[:3], None, None)
            skingear.write(f"{style}_{i}", *hat)
            if style.startswith("native_") and i < 3:              # the warriors: the first three, the men
                p.save(os.path.join(SOLDIER_OUT, f"{style}_{i}.png"))
                skingear.write(f"{style}_{i}", *hat, gear_dir=skingear.SOLDIER_GEAR_DIR, tex_dir=skingear.SOLDIER_TEX_DIR)
            n += 1
        set_count(style, len(people))
    print("skins written:", n)


if __name__ == "__main__":
    import sys
    args = sys.argv[1:]
    if not args or not set(args) <= set(ERAS):
        main(args or None)
    for era in (e for e in ERAS if not args or e in args):
        main_era(era, *ERAS[era])

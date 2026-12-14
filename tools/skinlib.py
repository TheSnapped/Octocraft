"""Pixel painting for the people's skins (64x64 player layout, classic 4-pixel arms): the Skin canvas and the Person
builder that dresses one figure garment by garment.

Used by gen_skins.py (townsfolk and native peoples) and gen_soldier_skins.py (the armies). Coordinates are per face:
x left to right as seen from outside the face, y top to bottom. The body front is 8x12 (the shoulders at y 0, the
waist at y 7-8, the crotch at y 11), an arm or leg front 4x12 (the hand at y 10-11, the knee at y 6, the foot at
y 11), the head front 8x8 (the hairline at y 1, the eyes at y 4, the mouth at y 6). The overlay layer is the second
skin, half a pixel proud of the first: hats, shawls, coat skirts over the thighs and full skirts go there.

Templates are lists of strings, one character per pixel, looked up in a palette; a character not in the palette
(".") leaves the pixel as it was.
"""
import os
import random
import zlib

from gen_textures import png

CLEAR = (0, 0, 0, 0)

# part -> (u, v, w, h, d) for the base layer and the overlay layer
PARTS = {
    "head": ((0, 0, 8, 8, 8), (32, 0, 8, 8, 8)),
    "body": ((16, 16, 8, 12, 4), (16, 32, 8, 12, 4)),
    "rarm": ((40, 16, 4, 12, 4), (40, 32, 4, 12, 4)),
    "larm": ((32, 48, 4, 12, 4), (48, 48, 4, 12, 4)),
    "rleg": ((0, 16, 4, 12, 4), (0, 32, 4, 12, 4)),
    "lleg": ((16, 48, 4, 12, 4), (0, 48, 4, 12, 4)),
}
SIDES = ("front", "back", "left", "right")
ALL = ("top", "bottom") + SIDES


def faces(u, v, w, h, d):
    """face -> (x0, y0, width, height) in the texture. For a limb, "right" is the face on the figure's right side."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def rgb(h):
    if isinstance(h, tuple):
        return h if len(h) == 4 else h + (255,)
    h = h.lstrip("#")
    if len(h) == 3:
        h = "".join(ch * 2 for ch in h)
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)


def shade(c, f):
    c = rgb(c)
    return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (c[3],)


def mix(a, b, t=0.5):
    a, b = rgb(a), rgb(b)
    return tuple(int(a[i] * (1 - t) + b[i] * t) for i in range(3)) + (255,)


def seed_of(*keys):
    """a stable seed (Python's own hash() of a string changes from run to run)"""
    return zlib.crc32("/".join(str(k) for k in keys).encode())


def outer(part):
    """the side face of a limb that looks away from the body"""
    return "right" if part in ("rarm", "rleg") else "left"


def inner(part):
    return "left" if part in ("rarm", "rleg") else "right"


class Skin:
    def __init__(self, seed, texture=0.06):
        self.px = [[CLEAR for _ in range(64)] for _ in range(64)]
        self.r = random.Random(seed)
        self.texture = texture

    def rect(self, part, face, overlay=False):
        return faces(*PARTS[part][1 if overlay else 0])[face]

    def put(self, part, face, x, y, c, overlay=False, noise=True):
        x0, y0, w, h = self.rect(part, face, overlay)
        if not (0 <= x < w and 0 <= y < h):
            return
        if c is None:
            return
        c = rgb(c)
        if c[3] == 0:
            self.px[y0 + y][x0 + x] = CLEAR
            return
        if face in ("left", "right", "back"):
            c = shade(c, 0.92)                                     # a touch of form shading
        elif face == "bottom":
            c = shade(c, 0.8)
        if noise and self.texture:
            c = shade(c, 1 - self.texture / 2 + self.r.random() * self.texture)
        self.px[y0 + y][x0 + x] = c

    def get(self, part, face, x, y, overlay=False):
        x0, y0, w, h = self.rect(part, face, overlay)
        return self.px[y0 + y][x0 + x]

    def paint(self, part, fn, overlay=False, only=ALL):
        """fn(face, x, y, w, h) -> colour or None (keep)."""
        for face in only:
            x0, y0, w, h = self.rect(part, face, overlay)
            for y in range(h):
                for x in range(w):
                    self.put(part, face, x, y, fn(face, x, y, w, h), overlay)

    def fill(self, part, c, only=ALL, overlay=False, y0=0, y1=99):
        self.paint(part, lambda f, x, y, w, h: c if (f in ("top", "bottom") or y0 <= y <= y1) else None, overlay, only)

    def tpl(self, part, face, rows, pal, overlay=False, dy=0, mirror=False):
        for y, row in enumerate(rows):
            if mirror:
                row = row[::-1]
            for x, ch in enumerate(row):
                if ch in pal and pal[ch] is not None:
                    self.put(part, face, x, y + dy, pal[ch], overlay)

    def save(self, path):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        png(path, self.px)


# ------------------------------------------------------------------------------------------------ the person

WHITE_EYE = (236, 234, 226, 255)
LINEN = "#ece6d6"


class Person:
    """dress a figure: head(), then the garments from the skin outward. Every method returns the person."""

    def __init__(self, seed, skin="#e8b896"):
        self.s = Skin(seed)
        self.r = random.Random(seed + 1)
        self.sk = rgb(skin)
        self.hair = rgb("#3a2a1a")
        self.skirt_ = False                                         # set by the long-skirted garments
        self.hats = []                                              # (kind, c1, c2, c3): the 3D headgear follows them
        self.bare_body()

    def pick(self, seq):
        return seq[self.r.randrange(len(seq))]

    # ---- the body under the clothes
    def bare_body(self):
        s, sk = self.s, self.sk
        for p in ("body", "rarm", "larm", "rleg", "lleg"):
            s.fill(p, sk)
        s.fill("body", shade(sk, 0.85), only=("front",), y0=11, y1=11)
        return self

    def head(self, hair="#3a2a1a", style="short", beard=None, eyes="#3b2a1a", east=False, grey=False):
        s, sk = self.s, self.sk
        self.style = style
        hr = rgb(hair)
        if grey:
            hr = mix(hr, "#c8c4bc", 0.7)
        self.hair = hr
        ey = rgb(eyes)
        dark = shade(sk, 0.82)

        def f(face, x, y, w, h):
            if face == "top":
                if style in ("bald", "shaved"):
                    return shade(sk, 1.02)
                if style == "topknot":                             # chonmage: a shaved pate, the knot laid forward
                    return hr if x in (3, 4) or y >= 6 else shade(sk, 1.0)
                if style == "queue":                               # the Qing queue: the front shaved
                    return hr if y >= 4 else shade(sk, 0.97)
                return hr
            if face == "bottom":
                return dark
            if face == "front":
                if style in ("bald",):
                    hairline = -1
                elif style in ("queue", "topknot", "shaved"):
                    hairline = -1
                elif style in ("long", "bun", "centre", "braids", "loose", "plait", "curly_long"):
                    hairline = 1
                else:
                    hairline = 1 if style != "cropped" else 0
                if y <= hairline:
                    if style == "centre" and y == 1 and x in (3, 4):
                        return shade(hr, 0.8)                      # the centre parting
                    if style == "parted" and y == 1 and x == 2:
                        return shade(sk, 0.95)
                    return hr
                if style in ("long", "loose", "curly_long") and x in (0, 7) and y <= 6:
                    return hr
                if style in ("bun", "centre", "braids", "plait") and x in (0, 7) and y == 2:
                    return hr
                if style in ("topknot", "queue") and x in (0, 7) and 1 <= y <= 3:
                    return hr                                      # the hair left at the temples
                if y == 4 and x in (1, 6):
                    return shade(sk, 0.86) if east else WHITE_EYE
                if y == 4 and x in (2, 5):
                    return ey
                if y == 3 and x in (1, 2, 5, 6):
                    return shade(hr, 0.85) if not grey else mix(hr, sk, 0.4)   # brows
                if y == 5 and x in (3, 4):
                    return shade(sk, 0.9)                          # the nose
                if y == 6 and x in (3, 4):
                    return mix(shade(sk, 0.78), "#9a4a40", 0.25)   # the mouth
                return sk
            # sides and back
            side = face in ("left", "right")
            if style in ("bald", "shaved"):
                if side and y in (3, 4) and ((face == "right" and x == 1) or (face == "left" and x == 2)):
                    return dark                                    # the ear
                return hr if (y in (3, 4, 5) and (face == "back" or (side and x in ((0, 1) if face == "left" else (2, 3)) ) ) and style == "bald") else sk
            if style == "topknot":
                if face == "back":
                    return hr if y <= 5 else sk
                return hr if (y >= 2 and y <= 5 and ((face == "left" and x >= 2) or (face == "right" and x <= 1))) else (hr if y == 0 else sk)
            if style == "queue":
                if face == "back":
                    return hr if y <= 7 and (y >= 1 or 2 <= x <= 5) else sk
                return hr if 1 <= y <= 4 and ((face == "left" and x >= 2) or (face == "right" and x <= 1)) else sk
            if style in ("long", "loose", "curly_long", "braids", "plait"):
                return hr
            if style in ("bun", "centre"):
                return hr if (face == "back" or y <= 5 or (face == "left" and x >= 2) or (face == "right" and x <= 1)) else sk
            if style == "cropped":
                if face == "back":
                    return hr if y <= 5 else sk
                return hr if y <= 2 or (y <= 4 and ((face == "left" and x >= 2) or (face == "right" and x <= 1))) else sk
            # short, parted, curly
            if face == "back":
                return hr if y <= 6 else sk
            if side and y in (3, 4) and ((face == "right" and x == 1) or (face == "left" and x == 2)):
                return dark                                        # the ear
            return hr if y <= 2 or (y <= 5 and ((face == "left" and x >= 3) or (face == "right" and x <= 0))) else sk

        s.paint("head", f)
        if style == "curly":
            s.paint("head", lambda fa, x, y, w, h: shade(hr, 1.15) if fa != "bottom" and (x + y * 2) % 3 == 0 and (fa == "top" or y <= 1) else None)
        if style == "bun":                                         # the knot at the back of the head
            s.paint("head", lambda fa, x, y, w, h: shade(hr, 0.85) if (fa == "back" and 1 <= y <= 4 and 2 <= x <= 5) else None, overlay=True)
        if style == "centre":                                      # smooth bands over the ears to a low chignon
            s.paint("head", lambda fa, x, y, w, h: shade(hr, 0.85) if (fa == "back" and 4 <= y <= 6 and 2 <= x <= 5) else None, overlay=True)
        if style == "queue":                                       # the braid down the back
            s.paint("body", lambda fa, x, y, w, h: (shade(hr, 0.9) if y % 2 else hr) if (fa == "back" and x in (3, 4) and y <= 9) else None, overlay=True)
        if style == "braids":                                      # two plaits forward over the shoulders
            s.paint("body", lambda fa, x, y, w, h: hr if (fa == "front" and x in (0, 7) and y <= 6) else None, overlay=True)
        if style == "plait":                                       # one plait down the back
            s.paint("body", lambda fa, x, y, w, h: (shade(hr, 0.88) if y % 2 else hr) if (fa == "back" and x in (3, 4) and y <= 6) else None, overlay=True)
        if style in ("long", "loose", "curly_long"):
            s.paint("body", lambda fa, x, y, w, h: hr if (fa == "back" and y <= (3 if style == "long" else 5)) else None, overlay=True)
        if style == "topknot":                                     # the oiled knot folded forward on the crown
            s.paint("head", lambda fa, x, y, w, h: shade(hr, 0.8) if fa == "top" and x in (3, 4) and 2 <= y <= 6 else None, overlay=True)
        if beard:
            self.beard(beard)
        return self

    def beard(self, kind, c=None):
        s, sk = self.s, self.sk
        hr = rgb(c) if c else self.hair
        lip = mix(shade(sk, 0.78), "#9a4a40", 0.25)

        def f(face, x, y, w, h):
            if face == "front":
                if kind == "stubble":
                    return mix(sk, hr, 0.3) if y >= 6 or (y == 5 and x in (0, 7)) else None
                if kind in ("moustache", "imperial", "walrus"):
                    if y == 6 and 2 <= x <= 5:
                        return hr if kind != "walrus" else shade(hr, 0.95)
                    if kind == "walrus" and y == 7 and x in (2, 5):
                        return hr
                    if kind == "imperial" and y == 7 and x in (3, 4):
                        return hr
                    return None
                if kind == "goatee":
                    return hr if (y == 7 and x in (3, 4)) or (y == 6 and x in (2, 5)) else None
                if kind == "chops":                               # mutton chops joined by the moustache
                    if x in (0, 7) and 3 <= y <= 7:
                        return hr
                    if x in (1, 6) and 5 <= y <= 7:
                        return hr
                    if y == 6 and 2 <= x <= 5:
                        return hr
                    return None
                if kind == "chinstrap":                           # the Shenandoah / Lincoln: no moustache
                    return hr if (x in (0, 7) and y >= 4) or y == 7 else None
                if kind in ("full", "long", "thin"):
                    if kind == "thin":                            # a sparse moustache and chin tuft (the Qing elder)
                        return hr if (y == 6 and x in (2, 5)) or (y == 7 and x in (3, 4)) else None
                    if y == 6 and x in (3, 4):
                        return shade(hr, 0.8)
                    if y >= 6 or (x in (0, 7) and y >= 4) or (x in (1, 6) and y >= 5):
                        return hr
                    return None
            if face in ("left", "right") and kind in ("full", "long", "chops", "chinstrap"):
                near = x >= 2 if face == "right" else x <= 1      # the half toward the face
                return hr if near and y >= 4 else None
            return None

        s.paint("head", f, only=SIDES)
        if kind == "long":                                         # the beard down over the chest
            s.paint("body", lambda fa, x, y, w, h: (hr if (y <= 2 and 1 <= x <= 6) or (y == 3 and 2 <= x <= 5) else None) if fa == "front" else None, overlay=True)
        return self

    def tattoo(self, c="#2a3048", kind="moko"):
        """Maori moko (curved lines on the face) or a simple chin tattoo"""
        s = self.s
        pts = {"moko": [(1, 2), (2, 2), (5, 2), (6, 2), (0, 5), (1, 6), (6, 6), (7, 5), (2, 7), (5, 7), (3, 5), (4, 5)],
               "chin": [(3, 7), (4, 7), (2, 7), (5, 7)], "lines": [(1, 5), (6, 5), (1, 6), (6, 6)]}[kind]
        for x, y in pts:
            s.put("head", "front", x, y, mix(self.sk, c, 0.6))
        return self

    def paint_face(self, c, rows=(5,)):
        for y in rows:
            for x in range(8):
                self.s.put("head", "front", x, y, mix(self.s.get("head", "front", x, y), c, 0.55))
        return self

    def earrings(self, c="#d8b040"):
        self.s.put("head", "right", 2, 5, c, overlay=True)
        self.s.put("head", "left", 1, 5, c, overlay=True)
        return self

    def necklace(self, c="#d8b040", c2=None, y=1, kind="beads"):
        s = self.s
        for x in range(1, 7):
            yy = y + (1 if 2 <= x <= 5 else 0) + (1 if kind == "long" and 3 <= x <= 4 else 0)
            col = c2 if (c2 and x % 2) else c
            s.put("body", "front", x, yy, col, overlay=True)
        if kind == "collar":                                      # the wide beaded collar (Maasai, Zulu)
            for x in range(8):
                s.put("body", "front", x, 0, c2 or c, overlay=True)
                s.put("body", "back", x, 0, c2 or c, overlay=True)
            for x in range(1, 7):
                s.put("body", "front", x, 2, c, overlay=True)
        return self

    # ---- headgear (the overlay layer of the head)
    def hat(self, kind, c1="#1e1e1e", c2=None, c3=None):
        s = self.s
        self.hats.append((kind, c1, c2, c3))
        a = rgb(c1)
        b = rgb(c2) if c2 else shade(a, 0.7)
        t = rgb(c3) if c3 else shade(a, 1.2)
        lo, hi = shade(a, 0.78), shade(a, 1.15)

        def f(face, x, y, w, h):
            side = face in ("left", "right")
            if kind == "tophat":                                   # the silk hat: crown, band, the curled brim
                if face == "top":
                    return hi if (x, y) in ((2, 2), (3, 2)) else a
                if face == "front":
                    return (b if y == 2 else (hi if x == 2 and y == 0 else a)) if y <= 2 else (lo if y == 3 and x in (0, 7) else None)
                return (b if y == 2 else a) if y <= 2 else (lo if y == 3 else None)
            if kind == "bowler":                                   # the billycock: round crown, curled brim
                if face == "top":
                    return hi if 2 <= x <= 5 and 2 <= y <= 5 else a
                return (b if y == 1 else a) if y <= 1 else (lo if y == 2 else None)
            if kind == "flatcap":                                  # cloth cap with a short peak
                if face == "top":
                    return a if (x + y) % 3 else shade(a, 0.9)
                if face == "front":
                    return a if y == 0 else (lo if y == 1 else None)
                return a if y <= 1 else None
            if kind == "kartuz":                                   # the Russian peaked cloth cap, high crown
                if face == "top":
                    return a
                if face == "front":
                    return a if y <= 1 else (rgb("#141414") if y == 2 and 1 <= x <= 6 else None)
                return a if y <= 1 else None
            if kind in ("slouch", "wideawake", "stetson", "sombrero", "calanes", "breton", "tyrolean", "hungarian", "gaucho"):
                # felt hats with a brim: the brim drawn as the lowest painted row all round
                brim = {"slouch": 2, "wideawake": 2, "stetson": 2, "sombrero": 2, "calanes": 1, "breton": 2,
                        "tyrolean": 2, "hungarian": 1, "gaucho": 1}[kind]
                if face == "top":
                    if kind == "stetson":
                        return lo if x in (3, 4) and 1 <= y <= 6 else a   # the crease
                    if kind == "sombrero":
                        return (b if (x + y) % 4 == 0 else a)
                    return a
                if y < brim:
                    if kind == "tyrolean" and y == brim - 1:
                        return b                                   # the cord band
                    if kind == "sombrero" and y == 1:
                        return b
                    if kind == "breton" and y == 1:
                        return b                                   # velvet ribbons
                    return a
                if y == brim:
                    if kind == "tyrolean" and face == "right" and x == 1:
                        return t                                   # the tuft (gamsbart) or feather at the side
                    return lo if face == "front" else shade(a, 0.9)
                if kind == "tyrolean" and face == "right" and x == 1 and y == brim + 1:
                    return t
                if kind == "breton" and face == "back" and y <= 5 and x in (3, 4):
                    return b                                       # ribbons hanging behind
                if kind == "gaucho" and face == "back":
                    return None
                return None
            if kind == "straw":                                    # a farmer's straw hat, the plaited weave
                if face == "top":
                    return a if (x + y) % 2 else shade(a, 0.88)
                if y <= 1:
                    return b if y == 1 else (a if x % 2 else shade(a, 0.9))
                return shade(a, 0.85) if y == 2 else None
            if kind == "boater":
                if face == "top":
                    return a if (x + y) % 2 else shade(a, 0.9)
                return (b if y == 1 else a) if y <= 1 else (shade(a, 0.85) if y == 2 else None)
            if kind == "bonnet":                                   # the poke bonnet framing the face, ribbons
                if face == "top":
                    return a
                if face == "front":
                    if y <= 1:
                        return a if y == 0 else t
                    if x in (0, 7) and y <= 5:
                        return a
                    if y == 7 and x in (1, 6):
                        return b                                   # the ribbon tied under the chin
                    return None
                if face == "back":
                    return (b if y == 3 else a) if y <= 5 else None
                return (b if y == 3 else a) if y <= 6 else None
            if kind == "sunbonnet":                                # the prairie sunbonnet: a deep brim, a neck curtain
                if face == "top":
                    return a if y % 2 else shade(a, 0.9)
                if face == "front":
                    return (a if y == 0 else lo) if y <= 1 else (a if x in (0, 7) and y <= 6 else None)
                return a if y <= 7 else None
            if kind == "mobcap":                                   # a white linen house cap, the frill round the face
                if face == "top":
                    return a
                if face == "front":
                    return (t if (x % 2 == 0 and y == 1) else a) if y <= 1 else None
                return a if y <= 4 else None
            if kind == "widow":                                    # cap with a black ribbon (also the elder's)
                if face == "top":
                    return a
                if face == "front":
                    return a if y <= 1 else (b if y == 7 and x in (1, 6) else None)
                return (b if y == 2 else a) if y <= 4 else None
            if kind in ("headscarf", "platok", "babushka", "tenugui", "dupatta", "odhni", "rebozo", "veil", "chador", "zendale"):
                # a cloth over the head; the platok is tied under the chin and printed; a dupatta or odhni hangs loose
                pattern = kind in ("platok", "odhni") or c3 is not None and kind != "dupatta"
                col = (t if (x + y) % 3 == 0 else a) if pattern else a
                if face == "top":
                    return col
                if face == "front":
                    if y <= 1:
                        return col if (y == 0 or kind != "tenugui") else lo
                    if kind in ("platok", "babushka", "chador") and x in (0, 7) and y <= 6:
                        return col
                    if kind in ("platok", "babushka") and y == 7 and x in (2, 5):
                        return b                                   # the knot under the chin
                    if kind in ("dupatta", "odhni", "rebozo", "veil", "zendale", "chador") and x in (0, 7) and y <= 7:
                        return col
                    return None
                if kind == "tenugui":
                    return col if y <= 2 else None
                return col
            if kind == "kerchief_back":                            # tied behind the head (the Andalusian, the field worker)
                if face == "top":
                    return a
                if face == "front":
                    return a if y <= 1 else None
                if face == "back":
                    return a if y <= 3 or (x in (3, 4) and y <= 6) else None
                return a if y <= 3 else None
            if kind == "fez":                                      # red felt, a black silk tassel to the back
                if face == "top":
                    return b if 3 <= x <= 4 and 3 <= y <= 4 else a
                if face == "back" and x in (3, 4) and y <= 6:
                    return b
                if face == "right" and x == 3 and 1 <= y <= 5:
                    return b
                return (hi if face == "front" and x == 2 else a) if y <= 2 else None
            if kind == "sarik":                                    # the Ottoman turban: a white wrap round a fez top
                if face == "top":
                    return b if 2 <= x <= 5 and 2 <= y <= 5 else a
                return (shade(a, 0.88) if (x + y) % 3 == 0 else a) if y <= 2 else None
            if kind in ("pagri", "safa", "dastar", "turban"):
                # Indian turbans: the pagri's bands wound across, the Rajput safa's bright cloth, the Sikh dastar's
                # point at the brow; c2 is the stripe or the end hanging behind
                if face == "top":
                    return a if kind != "turban" or (x + y) % 3 else shade(a, 0.88)
                if face == "front":
                    if kind == "dastar":
                        return a if y <= 2 or (y == 3 and x in (3, 4) and False) else None
                    if y <= 2:
                        return (b if (x - y) % 4 == 0 and c2 else (shade(a, 0.86) if (x + y) % 3 == 0 else a))
                    return None
                if face == "back" and kind in ("safa", "pagri") and c2 and x in (2, 3) and y <= 7:
                    return b                                       # the loose end
                if y <= 3:
                    return (b if (x + y) % 4 == 0 and c2 else (shade(a, 0.86) if (x + y) % 3 == 0 else a))
                return None
            if kind == "keffiyeh":                                 # the Arab head cloth and the black agal cord
                if face == "top":
                    return a
                if face == "front":
                    if y == 1:
                        return b
                    return a if y == 0 or (x in (0, 7) and y <= 7) else None
                if y == 1:
                    return b
                return a
            if kind == "kasa":                                     # the Japanese sedge or the Chinese bamboo hat
                if face == "top":
                    return a if (x + y) % 2 else shade(a, 0.88)
                if y == 0:
                    return shade(a, 0.95)
                if y == 1:
                    return lo
                return None
            if kind == "jingasa":                                  # a lacquered flat hat (the samurai on the road)
                if face == "top":
                    return t if (x, y) in ((3, 3), (4, 4)) else a
                return a if y <= 1 else None
            if kind == "guapi":                                    # the Chinese melon cap: six black panels, a red knot
                if face == "top":
                    return b if 3 <= x <= 4 and 3 <= y <= 4 else (shade(a, 1.2) if x in (2, 5) or y in (2, 5) else a)
                return a if y <= 1 else None
            if kind == "qing_official":                            # the warm-season official hat: red fringe, a button
                if face == "top":
                    return t if 3 <= x <= 4 and 3 <= y <= 4 else b
                if y == 0:
                    return b
                return a if y == 1 else None
            if kind == "liangbatou":                               # the Manchu lady's wide black board with flowers
                if face == "top":
                    return a
                if face == "front":
                    return (b if x in (1, 5) else a) if y <= 1 else None
                if side:
                    return a if y <= 1 else None
                return a if y <= 4 else None
            if kind == "kokoshnik":                                # the tall festive crescent, pearls and gold
                if face == "top":
                    return a
                if face == "front":
                    if y <= 1:
                        return b if (x + y) % 2 else a
                    if y == 2:
                        return t if x % 2 else a                   # the pearl fringe
                    return None
                if face == "back":
                    return a if y <= 7 else None                   # the veil behind
                return a if y <= 2 else None
            if kind == "povoinik":                                 # a married peasant woman's cap, hair hidden
                if face == "top":
                    return a
                if face == "front":
                    return (b if y == 1 else a) if y <= 1 else None
                return (b if y == 2 else a) if y <= 4 else None
            if kind == "papakha":                                  # a tall sheepskin cap
                if face == "top":
                    return b if 1 <= x <= 6 and 1 <= y <= 6 else a
                return (a if (x * 3 + y) % 4 else shade(a, 0.7)) if y <= 2 else None
            if kind == "tyubeteika":                               # the Tatar or Central Asian skullcap, embroidered
                if face == "top":
                    return b if (x + y) % 3 == 0 else a
                return (b if x % 3 == 0 else a) if y == 0 else None
            if kind in ("boina", "beret", "tam"):
                if face == "top":
                    return t if kind == "tam" and 3 <= x <= 4 and 3 <= y <= 4 else a
                if face == "front":
                    return (b if kind == "tam" else a) if y == 0 else None
                return a if y <= (1 if kind != "boina" else 0) else None
            if kind == "barretina":                                # the Catalan red stocking cap falling to the side
                if face == "top":
                    return a
                if face == "right":
                    return a if y <= 3 else None
                return (b if y == 1 and kind == "barretina" else a) if y <= 1 else None
            if kind == "phrygian":                                 # the Neapolitan fisherman's red knitted cap
                if face == "top":
                    return a
                if face == "back":
                    return a if y <= 3 else None
                return a if y <= 1 else None
            if kind == "balmoral":                                 # the Scots bonnet: a diced band, a toorie
                if face == "top":
                    return t if 3 <= x <= 4 and 3 <= y <= 4 else a
                return ((b if x % 2 else rgb("#e8e4d8")) if y == 1 else a) if y <= 1 else None
            if kind == "welsh":                                    # the Welsh tall black hat over a white cap
                if face == "top":
                    return a
                if face == "front":
                    return (a if y <= 1 else (b if y == 2 else None)) if not (y == 2 and x in (0, 7)) else b
                return a if y <= 2 else (b if y == 3 else None)
            if kind == "bollenhut":                                # the Black Forest straw hat with red pompoms
                if face == "top":
                    return b if (x in (1, 2, 5, 6) and y in (1, 2, 5, 6)) or (x in (3, 4) and y in (3, 4)) else a
                if face == "front":
                    return (b if x in (1, 2, 5, 6) else a) if y == 0 else (a if y == 1 else None)
                return (b if x % 3 == 1 else a) if y == 0 else (a if y == 1 else None)
            if kind == "coiffe":                                   # Breton/Dutch white lace cap: c2 gold temple pins
                if face == "top":
                    return a
                if face == "front":
                    if y <= 1:
                        return a if (x + y) % 2 else shade(a, 0.94)
                    if x in (0, 7) and 2 <= y <= 3 and c2:
                        return b                                   # the oorijzer's gold spirals
                    return None
                return a if y <= 5 else None
            if kind == "winged":                                   # the Volendam/Alsatian cap with wings or a bow
                if face == "top":
                    return a
                if face == "front":
                    return a if y <= 1 or (x in (0, 7) and y <= 3) else None
                if face in ("left", "right"):
                    return a if y <= 4 else None
                return a if y <= 3 else None
            if kind == "alsatian":                                 # the great black bow of the Alsatian girl
                if face == "top":
                    return a
                if face == "front":
                    return (b if 3 <= x <= 4 else a) if y == 0 else None
                return a if y <= 1 else None
            if kind == "mantilla":                                 # black lace over a high comb, falling to the shoulders
                lace = a if (x + y) % 2 else shade(a, 1.6)
                if face == "top":
                    return lace
                if face == "front":
                    return lace if y == 0 or (x in (0, 7) and y <= 7) else None
                return lace
            if kind == "manto":                                    # the tapada of Lima: the manto drawn over all but one eye
                if face == "top":
                    return a
                if face == "front":
                    if y <= 3 or y >= 5:
                        return a
                    return a if x not in (1, 2) else None
                return a
            if kind == "yashmak":                                  # the Ottoman lady's white muslin veil: eyes only
                if face == "top":
                    return a
                if face == "front":
                    if y == 4 and 1 <= x <= 6:
                        return None
                    if y == 3 and 1 <= x <= 6:
                        return None
                    return a
                return a
            if kind == "kanzashi":                                 # the shimada with its comb and pins
                if face == "top":
                    return a if 2 <= x <= 5 and 1 <= y <= 3 else None
                if face == "front":
                    return b if y == 0 and x in (1, 6) else None
                if face in ("left", "right") and y == 1 and x in (1, 2):
                    return b
                return None
            if kind == "flowers":                                  # flowers in the hair (Polynesia, Mexico)
                if face == "front":
                    return a if (y == 1 and x in (0, 1)) or (y == 2 and x == 0) else None
                if face == "right":
                    return a if y in (1, 2) and x in (2, 3) else None
                return None
            if kind in ("headband", "hachimaki", "feather", "feathers", "warbonnet", "roach", "cocar", "gustoweh"):
                # a band round the brow; feathers rising at the back (one eagle feather, or a crest)
                if kind == "roach" and face == "top":
                    return b if x in (3, 4) else None
                if face == "back":
                    if kind == "feather" and x in (3, 4) and y <= 2:
                        return t
                    if kind == "feathers" and y <= 2 and x % 2 == 0:
                        return t
                    if kind == "roach" and x in (3, 4) and y <= 5:
                        return b
                if face in ("top", "bottom"):
                    return None
                if kind == "feathers" and face in SIDES and y == 0 and x % 2 == 0:
                    return t
                return (b if (x % 2 and kind in ("headband", "feather", "feathers", "warbonnet")) else a) if y == 2 else None
            if kind == "hood":                                     # fur-trimmed parka hood
                if face == "top":
                    return a
                if face == "front":
                    return b if (y == 0 or x in (0, 7)) else None
                return a
            if kind == "ruff":                                     # a fur ruff or parka hood edge only
                if face == "front":
                    return b if (y == 0 or x in (0, 7)) else None
                return None
            if kind == "fourwinds":                                # the Sami gákti cap of four winds
                if face == "top":
                    return b if (x in (0, 7) or y in (0, 7)) else a
                if face == "front":
                    return (t if y == 2 else a) if y <= 2 else None
                return (t if y == 2 else a) if y <= 2 else None
            if kind == "gele":                                     # the Yoruba woman's tied headwrap, a high fold
                if face == "top":
                    return b if (x + y) % 3 == 0 else a
                if face == "front":
                    return (b if (x + y) % 3 == 0 else a) if y <= 1 else None
                return (b if (x + y) % 3 == 0 else a) if y <= 3 else None
            if kind == "kufi":                                     # a white or embroidered skullcap
                if face == "top":
                    return a if (x + y) % 3 else b
                return a if y == 0 else None
            if kind == "tagelmust":                                # the Tuareg's indigo veil and turban: eyes only
                if face == "top":
                    return a
                if face == "front":
                    return None if y in (3, 4) and 1 <= x <= 6 else a
                return a
            if kind == "bark_hat":                                 # the woven spruce-root or cedar-bark hat
                if face == "top":
                    return (b if (x + y) % 4 == 0 else a) if not (3 <= x <= 4 and 3 <= y <= 4) else t
                if y <= 1:
                    return b if (x + y) % 3 == 0 else a
                return lo if y == 2 else None
            if kind == "tiputa_cap" or kind == "chullo":           # the Andean knitted cap with earflaps
                if face == "top":
                    return b if (x + y) % 2 else a
                if face == "front":
                    return (b if x % 2 else a) if y <= 1 else None
                if side:
                    return (b if (x + y) % 2 else a) if y <= 5 else None
                return (b if (x + y) % 2 else a) if y <= 3 else None
            if kind == "montera":                                  # the Andean flat montera, a stiff embroidered disc
                if face == "top":
                    return b if (x in (0, 7) or y in (0, 7)) else a
                return (b if y == 1 else a) if y <= 1 else None
            if kind == "headring":                                 # the Zulu married man's isicoco ring of gum
                if face in ("top", "bottom"):
                    return None
                return a if y == 0 else None
            if kind == "isicholo":                                 # the Zulu married woman's flared ochre hat
                if face == "top":
                    return a if (x + y) % 3 else b
                return (b if y == 0 else a) if y <= 1 else None
            if kind in ("gat", "kolah", "songkok", "fila", "gaung", "mongol", "horned", "tengaade", "nonla", "whorls_"):
                # caps whose shape is the 3D gear's (tools/skingear.py): the skin holds their lower band
                if face == "top":
                    return a
                return a if y <= 1 else None
            return None

        s.paint("head", f, overlay=True)
        if kind in ("dupatta", "odhni", "rebozo", "veil", "chador", "zendale", "mantilla", "manto"):
            # the cloth falls behind over the shoulders
            col = a
            s.paint("body", lambda fa, x, y, w, h: col if (fa == "back" and y <= (11 if kind in ("chador", "manto") else 6))
                    or (fa in ("left", "right") and y <= (11 if kind in ("chador", "manto") else 3)) else None, overlay=True)
            if kind in ("chador", "manto"):
                s.paint("body", lambda fa, x, y, w, h: col if fa == "front" and (x in (0, 1, 6, 7) or y <= 1) else None, overlay=True)
        if kind == "kokoshnik":
            s.paint("body", lambda fa, x, y, w, h: a if fa == "back" and y <= 7 else None, overlay=True)
        if kind == "breton":
            s.paint("body", lambda fa, x, y, w, h: b if fa == "back" and x in (3, 4) and y <= 4 else None, overlay=True)
        if kind == "alsatian":                                     # the bow's wings stand out at the sides
            for fa in ("left", "right"):
                for y in range(0, 3):
                    for x in range(4):
                        s.put("head", fa, x, y, a, overlay=True)
        if kind == "yashmak":
            s.paint("body", lambda fa, x, y, w, h: a if (fa != "bottom" and y <= 1) else None, overlay=True)
        return self

    # ---- the body: garments painted on the base layer, from the shirt outward
    def shirt(self, c=LINEN, collar=None, sleeves="long", cuff=None, open_neck=False):
        """a shirt (or blouse, or bodice) over the whole torso and arms. sleeves: long, rolled (forearms bare),
        short, none (bare arms)"""
        s = self.s
        a = rgb(c)
        s.fill("body", a)
        if open_neck:
            s.tpl("body", "front", ["..HHHH..", "...HH..."], {"H": self.sk})
        if collar:
            s.tpl("body", "front", ["..c..c.."], {"c": collar})
        self.sleeves(c, sleeves, cuff)
        return self

    def sleeves(self, c, kind="long", cuff=None, upto=None):
        s, sk = self.s, self.sk
        a = rgb(c)
        cf = rgb(cuff) if cuff else None
        end = {"long": 9, "rolled": 5, "short": 3, "elbow": 6, "none": -1, "wide": 10}[kind] if upto is None else upto

        def f(face, x, y, w, h):
            if face == "top":
                return a if end >= 0 else sk
            if face == "bottom":
                return a if kind == "wide" else sk
            if y > end:
                return sk
            if cf and y == end:
                return cf
            if kind == "rolled" and y == end:
                return shade(a, 0.85)
            return a

        s.paint("rarm", f)
        s.paint("larm", f)
        if kind == "wide":                                         # kimono and Qing sleeves hang loose: the overlay
            for p in ("rarm", "larm"):
                s.paint(p, lambda fa, x, y, w, h: (a if 3 <= y <= 10 else None) if fa in ("front", "back", "bottom") or fa == "right" and p == "rarm" or fa == "left" and p == "larm" else None, overlay=True)
        return self

    def arm_trim(self, c, ys=(0,), faces_=SIDES, overlay=False):
        for p in ("rarm", "larm"):
            for fa in faces_:
                for y in ys:
                    for x in range(4):
                        self.s.put(p, fa, x, y, c, overlay)
        return self

    def tpl_body(self, front, pal, back=None, sides=None, overlay=False, mirror_back=False):
        s = self.s
        s.tpl("body", "front", front, pal, overlay)
        if back:
            s.tpl("body", "back", back, pal, overlay)
        if sides:
            s.tpl("body", "left", sides, pal, overlay)
            s.tpl("body", "right", [r[::-1] for r in sides], pal, overlay)
        return self

    def neck(self, kind, c="#1e1e1e", c2=None):
        """cravat, stock, bow, tie, kerchief, scarf (cossack/gaucho), collar (a white standing collar only)"""
        s = self.s
        a = rgb(c)
        w = rgb(LINEN if c2 is None else c2)
        t = {"cravat": ["..wNNw..", "...NN...", "...nn..."],
             "stock": ["..wNNw..", "..NNNN.."],
             "bow": ["..wwww..", "..NnnN.."],
             "tie": ["..wNNw..", "...Nn...", "...Nn...", "...n...."],
             "kerchief": [".NNNNNN.", "..NnnN..", "...NN..."],
             "scarf": ["NNNNNNNN", "...NN...", "...Nn...", "....N..."],
             "collar": ["..w..w.."]}[kind]
        s.tpl("body", "front", t, {"N": a, "n": shade(a, 0.8), "w": w})
        if kind in ("kerchief", "scarf"):
            s.tpl("body", "back", ["NNNNNNNN"], {"N": a})
            s.tpl("body", "left", ["NNNN"], {"N": a})
            s.tpl("body", "right", ["NNNN"], {"N": a})
        return self

    def vest(self, c, button="#a08850", back=None, kind="v", trim=None):
        """a waistcoat over the shirt: v (the town waistcoat, a V opening), high (buttoned to the collar), open
        (hanging open), bolero (a short embroidered vest to the ribs)"""
        a = rgb(c)
        pal = {"V": a, "v": rgb(button), "t": rgb(trim) if trim else shade(a, 1.25)}
        front = {"v": ["VV....VV", "VVV..VVV", "VVVVvVVV", "VVVVVVVV", "VVVVvVVV", "VVVVVVVV", "VVVVvVVV", "VVVVVVVV",
                       "VVVvVVVV"],
                 "high": ["VVV..VVV", "VVVVvVVV", "VVVVVVVV", "VVVVvVVV", "VVVVVVVV", "VVVVvVVV", "VVVVVVVV", "VVVVvVVV",
                          "VVVVVVVV"],
                 "open": ["VV....VV", "VVt..tVV", "VVt..tVV", "VVt..tVV", "VVt..tVV", "VVt..tVV", "VVt..tVV", "VVt..tVV",
                          "VVt..tVV"],
                 "bolero": ["VVt..tVV", "VVt..tVV", "VVt..tVV", "VVt..tVV", "VVtvvtVV", "tttttttt"],
                 "double": ["VV....VV", "VVV..VVV", "VVvVVvVV", "VVVVVVVV", "VVvVVvVV", "VVVVVVVV", "VVvVVvVV", "VVVVVVVV",
                            "VVVVVVVV"]}[kind]
        self.s.tpl("body", "front", front, pal)
        n = len(front)
        bk = rgb(back) if back else shade(a, 0.75)
        self.s.paint("body", lambda f, x, y, w, h: (bk if f == "back" else a) if y < n else None, only=("back", "left", "right"))
        return self

    def braces(self, c="#3a2e24"):
        self.s.tpl("body", "front", ["..b..b..", "..b..b..", "..b..b..", "..b..b..", "..b..b..", "..b..b..", "..b..b..",
                                     "..b..b.."], {"b": c})
        self.s.tpl("body", "back", ["...bb...", "...bb...", "..b..b..", "..b..b..", "..b..b..", "..b..b..", ".b....b.",
                                    ".b....b."], {"b": c})
        return self

    def belt(self, c="#3a2a1c", y=8, h=1, buckle=None, kind="belt", c2=None):
        """a belt, a sash (kusak, faja, cummerbund, obi: h rows, c2 stripes) or a cord (the Russian poyas)"""
        a = rgb(c)
        b = rgb(c2) if c2 else shade(a, 0.8)
        for fa in SIDES:
            for yy in range(y, y + h):
                for x in range(8 if fa in ("front", "back") else 4):
                    col = a
                    if kind == "sash" and c2 and (yy - y) % 2 == 1:
                        col = b
                    if kind == "cord" and fa == "front" and x == 5 and yy == y:
                        col = b
                    self.s.put("body", fa, x, yy, col)
        if kind == "cord":                                         # the tassels hanging at the left hip
            self.s.put("body", "front", 5, y + 1, b)
            self.s.put("body", "front", 5, y + 2, b)
        if kind == "sash" and c2 is None and h >= 2:
            self.s.put("body", "front", 6, y + h, a)               # the knotted end
            self.s.put("body", "front", 6, y + h + 1, a)
        if buckle:
            self.s.put("body", "front", 3, y, buckle)
            self.s.put("body", "front", 4, y, buckle)
        return self

    def waist_down(self, c, y=9):
        """trousers seen below the shirt or waistcoat on the torso"""
        self.s.fill("body", c, only=SIDES, y0=y, y1=11)
        return self

    def coat(self, kind, c, c2=None, c3=None, button=None, sleeves="long", cuff=None):
        """the outer garment over shirt and waistcoat:
        frock (to the knee, open at the chest, the skirts over the thighs), tail (the old tailcoat: cut away at the
        waist, the tails behind), sack (the lounge jacket of the 1860s-80s), jacket (a short open work jacket),
        overcoat (double-breasted to the knee), stambouline (the Ottoman effendi's black frock buttoned to the neck),
        cutaway, shooting (the Norfolk-ish country jacket), reefer (the sailor's pea jacket), frock_db
        (double-breasted), caftan (the Russian merchant's poddyovka), hussar (a braided short coat: the Hungarian
        dolman), buckskin (the frontier's fringed hunting shirt)"""
        s = self.s
        a = rgb(c)
        pal = {"C": a, "c": shade(a, 0.78), "L": rgb(c2) if c2 else shade(a, 1.18), "B": rgb(button) if button else shade(a, 0.6),
               "T": rgb(c3) if c3 else shade(a, 0.7), "F": rgb(c2) if c2 else shade(a, 1.3)}
        T = {
            "frock": ["CL....LC", "CCL..LCC", "CCL..LCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC",
                      "CCCccCCC", "CCCccCCC", "CCC..CCC", "CCC..CCC"],
            "frock_db": ["CL....LC", "CCL..LCC", "CBCLLCBC", "CCCcCCCC", "CBCcCCBC", "CCCcCCCC", "CBCcCCBC", "CCCcCCCC",
                         "CCCccCCC", "CCCccCCC", "CCC..CCC", "CCC..CCC"],
            "sack": ["CL....LC", "CCL..LCC", "CCCLcCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC",
                     "CCCcCCCC", "CCCcCCCC", "CCc..cCC", "CC....CC"],
            "jacket": ["CCc..cCC", "CCc..cCC", "CCc..cCC", "CCc..cCC", "CCc..cCC", "CCc..cCC", "CCc..cCC", "CCc..cCC",
                       "CCc..cCC", "CCc..cCC", "CCc..cCC"],
            "tail": ["CL....LC", "CCL..LCC", "CCL..LCC", "CCCL.CCC", "CBC..CBC", "CCC..CCC", "CC....CC", "C......C"],
            "overcoat": ["CCLLLLCC", "CCCLLCCC", "CBCcCCBC", "CCCcCCCC", "CBCcCCBC", "CCCcCCCC", "CBCcCCBC", "CCCcCCCC",
                         "CCCcCCCC", "CCCcCCCC", "CCCcCCCC", "CCCcCCCC"],
            "stambouline": ["CCCLLCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC",
                            "CCCcCCCC", "CCCcCCCC", "CCCcCCCC", "CCCcCCCC"],
            "reefer": ["CL....LC", "CCL..LCC", "CBCLLCBC", "CCCCCCCC", "CBCcCCBC", "CCCcCCCC", "CBCcCCBC", "CCCcCCCC",
                       "CCCcCCCC", "CCCcCCCC", "CCCcCCCC"],
            "caftan": ["CCC..CCC", "CCCCcCCC", "CCCcCCCC", "CCCCcCCC", "CCCcCCCC", "CCCCcCCC", "CCCcCCCC", "CCCCcCCC",
                       "CCCcCCCC", "CCCcCCCC", "CCCcCCCC", "CCCcCCCC"],
            "hussar": ["CCCLLCCC", "CLCcBCLC", "CLLcLLLC", "CLCcBCLC", "CLLcLLLC", "CLCcBCLC", "CLLcLLLC", "CCCcCCCC"],
            "buckskin": ["CC....CC", "CCC..CCC", "CCCLLCCC", "CCCCCCCC", "CCCCCCCC", "CCCCCCCC", "CCCCCCCC", "CCCCCCCC",
                         "CCCCCCCC", "CCCCCCCC", "LCLCLCLC"],
            "shooting": ["CL....LC", "CCL..LCC", "CLCcBCLC", "CLCcCCLC", "CLCcBCLC", "CLCcCCLC", "CCCBBCCC", "CLCcCCLC",
                         "CLCcCCLC", "CLCcCCLC", "CCc..cCC"],
            "bolero": ["CCF..FCC", "CCF..FCC", "CCF..FCC", "CCF..FCC", "CCF..FCC", "FF....FF"],
            "cepken": ["CF....FC", "CF....FC", "CF....FC", "CF....FC", "CF....FC", "CF....FC"],
            "magua": ["CCCLLCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC",
                      "CCCcCCCC", "CCCcCCCC", "LLLLLLLL"],
            "achkan": ["CCCLLCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC", "CCCcCCCC", "CCCcBCCC",
                       "CCCcCCCC", "CCCcCCCC", "CCCcCCCC", "CCCcCCCC"],
            "angarkha": ["CCCLLCCC", "CCCCLCCC", "CCCCCLCC", "CCCCCLCC", "CCCCCCLC", "CCCCCCLC", "CCCCCCCC", "CCCCCCCC",
                         "CCCCCCCC", "CCCCCCCC", "CCCCCCCC", "CCCCCCCC"],
            "cherkeska": ["CL....LC", "GG....GG", "GG....GG", "GGL..LGG", "CCL..LCC", "CCCLLCCC", "CCCcCCCC",
                          "CCCcCCCC", "CCCcCCCC", "CCCcCCCC", "CCCcCCCC", "CCCcCCCC"],
            "entari": ["CL....LC", "CCL..LCC", "CCL..LCC", "CCL..LCC", "CCL..LCC", "CCL..LCC", "CCL..LCC", "CCL..LCC",
                       "CCL..LCC", "CCL..LCC", "CCL..LCC", "CCL..LCC"],
            "haori": ["CCc..cCC", "CCc..cCC", "CFc..cFC", "CCc..cCC", "CCcFFcCC", "CCc..cCC", "CCc..cCC", "CCc..cCC",
                      "CCc..cCC", "CCc..cCC", "CCc..cCC", "CCc..cCC"],
        }[kind]
        pal["G"] = rgb(c2) if c2 else rgb("#d8d4c4")
        s.tpl("body", "front", T, pal)
        n = len(T)
        long_ = kind in ("frock", "frock_db", "overcoat", "stambouline", "caftan", "achkan", "angarkha", "cherkeska",
                         "entari", "haori")

        def back(face, x, y, w, h):
            if y >= n:
                return None
            if face == "back":
                if kind in ("frock", "frock_db", "tail", "sack") and y == 7 and x in (2, 5):
                    return pal["B"]                                # the hip buttons
                if kind in ("frock", "frock_db", "tail", "overcoat", "caftan", "stambouline") and y >= 8 and x in (3, 4):
                    return pal["c"]                                # the vent
                if kind == "caftan" and y == 7:
                    return pal["c"]                                # the gathered waist
                if kind == "buckskin" and y == 10:
                    return pal["L"] if x % 2 == 0 else a
            if kind == "hussar" and face in ("left", "right") and y % 2 == 1 and y < 7:
                return pal["L"]
            return a

        s.paint("body", back, only=("back", "left", "right", "top"))
        if kind == "tail":                                         # the waist front shows the waistcoat; tails behind
            self.coat_skirt(a, length=7, front=False)
        elif long_:
            ln = {"caftan": 8, "achkan": 8, "angarkha": 8, "entari": 11, "haori": 4, "cherkeska": 8}.get(kind, 7)
            self.coat_skirt(a, length=ln, open_front=kind not in ("overcoat", "stambouline", "caftan", "achkan", "angarkha"))
        elif kind in ("sack", "shooting", "buckskin"):
            self.coat_skirt(a, length=1, open_front=True,
                            fringe=pal["L"] if kind == "buckskin" else None)
        if sleeves:
            self.sleeves(c, sleeves, cuff)
            if kind == "buckskin":                                 # the fringe down the sleeve's outer seam
                for p in ("rarm", "larm"):
                    for y in range(0, 10, 2):
                        s.put(p, outer(p), 1, y, pal["L"], overlay=True)
                        s.put(p, outer(p), 2, y + 1, pal["L"], overlay=True)
            if kind == "hussar":
                self.arm_trim(pal["L"], ys=(8,))
        return self

    def tunic(self, c, trim=None, length=2, fasten="centre", collar="round", sleeves="long", buttons=None, cuff=None,
              hem=None):
        """a shirt or gown worn outside the trousers, hanging length rows over the thighs (11: to the ankle):
        fasten centre (the kurta's placket), side (the kosovorotka's at the left of the collar), diagonal (the Chinese
        jacket's and changshan's across to the right armpit), none; collar round, stand (a standing band), v, none;
        trim colours the collar and the fastening (embroidery, binding)"""
        s = self.s
        a = rgb(c)
        tr = rgb(trim) if trim else shade(a, 0.75)
        bt = rgb(buttons) if buttons else tr
        s.fill("body", a)
        if collar == "stand":
            s.tpl("body", "front", ["TTTTTTTT"], {"T": tr})
            s.paint("body", lambda f, x, y, w, h: tr if y == 0 else None, only=("back", "left", "right"))
        elif collar == "round":
            s.tpl("body", "front", ["TT....TT".replace(".", "T") if trim else "........"], {"T": tr})
        elif collar == "v":
            s.tpl("body", "front", ["..HHHH..", "...HH..."], {"H": self.sk})
        if fasten == "centre":
            s.tpl("body", "front", ["", "....T...", "....B...", "....T...", "....B..."], {"T": tr, "B": bt})
        elif fasten == "side":
            s.tpl("body", "front", ["", "..T.....", "..B.....", "..T.....", "..B....."], {"T": tr, "B": bt})
        elif fasten == "diagonal":
            s.tpl("body", "front", ["", "...TT...", ".....T..", "......TB", ".......B"], {"T": tr, "B": bt})
        if hem and length < 3:
            s.tpl("body", "front", ["", "", "", "", "", "", "", "", "", "", "", "HHHHHHHH"], {"H": hem})
        self.sleeves(c, sleeves, cuff)
        if length > 0:
            self.coat_skirt(a, length=length, open_front=False, slit=fasten == "diagonal" and length > 8,
                            fringe=None)
            if hem:
                for p in ("rleg", "lleg"):
                    s.paint(p, lambda f, x, y, w, h: rgb(hem) if y == length - 1 and f not in ("top", "bottom", inner(p)) else None, overlay=True)
        return self

    def smock(self, c, trim=None, length=6, kind="smock", sleeves="long"):
        """the English countryman's smock-frock (smocking gathered across the chest, a broad collar) or the French
        blouse (the blue linen blouse of carters and workmen, embroidered at the yoke)"""
        s = self.s
        a = rgb(c)
        tr = rgb(trim) if trim else shade(a, 0.8)
        s.fill("body", a)
        if kind == "smock":
            s.tpl("body", "front", ["TT....TT", "TTT..TTT", "..s.s...", ".s.s.s..", "..s.s.s.", ".s.s.s.."],
                  {"T": tr, "s": shade(a, 0.82)})
            s.tpl("body", "back", ["TTTTTTTT", "TTTTTTTT", "..s.s.s.", ".s.s.s.."], {"T": tr, "s": shade(a, 0.82)})
        else:
            s.tpl("body", "front", ["t.t..t.t", ".t.HH.t.", "...HH...", "....s..."], {"t": tr, "s": shade(a, 0.8), "H": self.sk})
            s.tpl("body", "back", ["t.t.t.t.", ".t.t.t.t"], {"t": tr})
        self.sleeves(c, sleeves)
        if kind == "smock":
            self.arm_trim(shade(a, 0.82), ys=(8,))
        self.coat_skirt(a, length=length, open_front=False)
        return self

    def coat_skirt(self, c, length=7, open_front=True, front=True, fringe=None, back_only=False, slit=False):
        """coat skirts over the thighs on the legs' overlay, rows 0..length-1 (to the knee at 6-7)"""
        s = self.s
        a = rgb(c)
        for p in ("rleg", "lleg"):
            def f(face, x, y, w, h, p=p):
                if y >= length:
                    return None
                if fringe is not None and y == length - 1:
                    return fringe if x % 2 == 0 else None
                if face == "front":
                    if not front:
                        return None
                    if open_front:
                        gap = (3,) if p == "rleg" else (0,)
                        if x in gap:
                            return None
                    if slit and x in ((3,) if p == "rleg" else (0,)) and y >= 2:
                        return None
                    return a if x not in ((2,) if p == "rleg" else (1,)) or y < 1 else shade(a, 0.9)
                if face == "back":
                    return a if not (x == (3 if p == "rleg" else 0) and y >= 1) else shade(a, 0.75)
                if face == inner(p):
                    return a if y <= 1 else None
                if face == outer(p):
                    return a
                if face == "top":
                    return a
                return None

            s.paint(p, f, overlay=True)
        return self

    def apron(self, c, kind="waist", top=None, stripes=None, y=7, length=10):
        """an apron: waist (from the waist to the knee), bib (from the chest), smith (leather, long), pinafore
        (bib and straps over the shoulders)"""
        s = self.s
        a = rgb(c)
        st = rgb(stripes) if stripes else None
        y0 = {"waist": y, "bib": 1, "smith": 1, "pinafore": 0}[kind]
        rows = []
        for yy in range(12):
            if yy < y0:
                rows.append("........")
            elif kind == "pinafore" and yy <= 2:
                rows.append(".A....A.")
            elif yy == y0 and kind in ("waist",):
                rows.append("KKKKKKKK")
            else:
                rows.append(".AAAAAA." if kind != "smith" else "AAAAAAAA")
        pal = {"A": a, "K": shade(a, 0.85)}
        if st:
            s.paint("body", lambda f, x, yy, w, h: (st if x % 2 else a) if f == "front" and yy >= y0 and 1 <= x <= 6 and not (kind == "pinafore" and yy <= 2) else None)
        else:
            s.tpl("body", "front", rows, pal)
        if kind == "waist":
            s.paint("body", lambda f, x, yy, w, h: shade(a, 0.85) if yy == y0 and f in ("back", "left", "right") else None)
        legrows = length
        for p in ("rleg", "lleg"):
            def f(face, x, yy, w, h, p=p):
                if face != "front" or yy >= legrows:
                    return None
                if (p == "rleg" and x == 0) or (p == "lleg" and x == 3):
                    return None
                return (st if (x + (0 if p == "rleg" else 1)) % 2 else a) if st else a
            s.paint(p, f, overlay=True)
        return self

    def shawl(self, c, c2=None, kind="shoulders", fringe=None):
        """a shawl on the overlay: shoulders (round the shoulders, the point behind), crossed (crossed on the chest
        and tied behind: the fichu), plaid (a checked plaid over one shoulder), long (to the hips, Paisley)"""
        s = self.s
        a = rgb(c)
        b = rgb(c2) if c2 else shade(a, 0.75)
        fr = rgb(fringe) if fringe else None

        def check(x, y):
            if not c2:
                return a
            if kind == "plaid":
                return b if (x % 3 == 0 or y % 3 == 0) else a
            return b if (x * 3 + y * 2) % 5 == 0 else a            # a printed or Paisley figure

        if kind == "crossed":
            front = ["SSSSSSSS", "SSS..SSS", "SSS..SSS", ".SSSSSS.", "..SSSS..", "..S..S.."]
        elif kind == "plaid":
            front = ["SSS.....", ".SSS....", "..SSS...", "...SSS..", "....SSS.", ".....SSS", "......SS"]
        elif kind == "long":
            front = ["SSS..SSS", "SS....SS", "SS....SS", "SS....SS", "SS....SS", "SS....SS", "SS....SS", "SS....SS",
                     "SS....SS"]
        else:
            front = ["SSSSSSSS", "SSS..SSS", "SS....SS", "S......S"]
        for y, row in enumerate(front):
            for x, ch in enumerate(row):
                if ch == "S":
                    s.put("body", "front", x, y, check(x, y), overlay=True)
        nb = {"crossed": 6, "plaid": 9, "long": 10, "shoulders": 8}[kind]
        for y in range(nb):
            for x in range(8):
                if kind == "shoulders" and abs(x - 3.5) > (nb - y) * 0.6 + 0.5:
                    continue
                if kind == "crossed" and y >= 4 and abs(x - 3.5) > (nb - y) + 0.5:
                    continue
                s.put("body", "back", x, y, check(x, y), overlay=True)
            if fr and kind in ("shoulders",) and y == nb - 1:
                pass
        for fa in ("left", "right"):
            for y in range({"crossed": 3, "plaid": 9, "long": 9, "shoulders": 4}[kind]):
                if kind == "plaid" and fa == "right":
                    continue
                for x in range(4):
                    s.put("body", fa, x, y, check(x, y), overlay=True)
        for p in ("rarm", "larm"):                                 # over the top of the arms
            if kind == "plaid" and p == "rarm":
                continue
            for fa in ("top",):
                for x in range(4):
                    for y in range(4):
                        s.put(p, fa, x, y, a, overlay=True)
            for fa in SIDES:
                for x in range(4):
                    for y in range(2 if kind != "long" else 6):
                        s.put(p, fa, x, y, check(x, y), overlay=True)
        if fr:
            s.put("body", "back", 3, nb, fr, overlay=True)
            s.put("body", "back", 4, nb, fr, overlay=True)
        return self

    def poncho(self, c, c2=None, c3=None, length=4, kind="stripes"):
        """the poncho (gaucho, Andes, Mapuche): over the torso and the upper arms, stripes or a stepped border;
        kind "serape" hangs over one shoulder"""
        s = self.s
        a, b = rgb(c), rgb(c2) if c2 else shade(rgb(c), 0.7)
        t = rgb(c3) if c3 else b

        def col(x, y, face):
            if kind == "stripes":
                return b if x % 4 == 1 else (t if x % 4 == 3 else a)
            if kind == "bands":
                return b if y % 4 == 3 else (t if y % 4 == 1 and c3 else a)
            if kind == "border":
                return b if y in (10, 11) else a
            return a

        for fa in SIDES:
            for y in range(12):
                for x in range(8 if fa in ("front", "back") else 4):
                    if kind == "serape" and fa in ("front", "back") and x + y < 4:
                        continue
                    if fa == "front" and y == 0 and x in (3, 4):
                        continue                                   # the neck slit
                    s.put("body", fa, x, y, col(x, y, fa), overlay=True)
        for p in ("rarm", "larm"):
            for fa in ALL:
                if fa == "bottom":
                    continue
                for x in range(4):
                    for y in range(length if fa != "top" else 4):
                        s.put(p, fa, x, y, col(x, y, fa), overlay=True)
        for p in ("rleg", "lleg"):                                 # the hem over the hips
            for fa in SIDES:
                if fa == inner(p):
                    continue
                for x in range(4):
                    for y in range(2):
                        s.put(p, fa, x, y, col(x, y + 12, fa), overlay=True)
        return self

    # ---- the legs
    def legs(self, kind, c, c2=None, feet="shoes", fc=None, c3=None):
        """trousers, striped (checked or striped trousers), breeches (knee breeches with stockings c2), salvar (the
        Ottoman baggy trousers), gatya (the Hungarian wide linen trousers), dhoti, lungi, pajama (loose, gathered at
        the ankle), hakama, momohiki (tight work leggings), kilt (tartan c2, hose c3), chaps (leather over c), wrapped
        (the onuchi leg wraps), fustanella (the white kilt), leggings (native hide leggings with a fringe),
        breechcloth (a cloth between bare legs, c2 the flap), chiripa (the gaucho's wrap over white calzoncillos)"""
        s, sk = self.s, self.sk
        a = rgb(c)
        b = rgb(c2) if c2 else shade(a, 0.8)
        t = rgb(c3) if c3 else shade(a, 1.15)

        def f(face, x, y, w, h):
            if face == "top":
                return a if kind not in ("breechcloth",) else sk
            if face == "bottom":
                return None
            if kind == "trousers":
                return a if not (face == "front" and x == 1 and y >= 7) else shade(a, 0.92)    # the crease
            if kind == "striped":
                return b if x % 2 == 0 else a
            if kind == "checked":
                return b if (x + y) % 3 == 0 or x % 3 == 0 else a
            if kind == "breeches":                                 # knee breeches, stockings below
                if y <= 6:
                    return a if not (y == 6 and face == "front" and x == 1) else t
                return b
            if kind == "salvar":                                   # baggy to the calf, gathered at the ankle
                if y >= 9:
                    return b if y == 9 else (sk if kind == "salvar" and False else shade(a, 0.9))
                return shade(a, 0.85) if (x + y) % 4 == 0 and face == "front" else a
            if kind == "gatya":                                    # wide white linen, flaring at the hem
                return shade(a, 0.88) if x % 2 and face == "front" else a
            if kind == "dhoti":                                    # tucked between the legs: pleats, calves bare
                if y >= 9:
                    return sk
                return shade(a, 0.86) if (face == "front" and x % 2 == 0 and y >= 2) else a
            if kind == "dhoti_long":
                return shade(a, 0.86) if (face == "front" and x % 2 == 0 and y >= 2) else a
            if kind == "lungi":                                    # a wrapped cloth to the ankle (checked c2)
                if y >= 10:
                    return sk
                return b if (c2 and (x + y) % 3 == 0) else a
            if kind == "pajama":
                return (b if y == 10 else a) if y <= 10 else a
            if kind == "hakama":                                   # wide pleated: the pleat lines
                if face == "front" and x % 2 == 0:
                    return shade(a, 0.82)
                return a if not c2 or (x + y) % 5 else b
            if kind == "momohiki":
                return a
            if kind == "kilt":                                     # the kilt to the knee, hose and flashes below
                if y <= 5:
                    return b if (x % 3 == 0 or y % 3 == 0) else a
                if y == 7:
                    return rgb("#c8302a") if x in (1, 2) and face == "front" else t
                return t
            if kind == "chaps":
                if face == outer_face(face) and False:
                    return b
                return b if (face != "back" and y <= 9) else a
            if kind == "wrapped":                                  # breeches above, the white leg wraps and their cords
                if y <= 5:
                    return a
                if (x + y) % 3 == 0:
                    return b                                       # the lapti's cords
                return t
            if kind == "fustanella":                               # the pleated white kilt to the knee, stockings
                if y <= 6:
                    return shade(a, 0.86) if x % 2 == 0 else a
                return b
            if kind == "leggings":                                 # hide leggings, the fringe at the outer seam
                if face in ("left", "right") and x in (1, 2) and y % 2 == 0:
                    return b
                return a
            if kind == "breechcloth":                              # bare thighs: the cloth's flap front and back
                if face in ("front", "back") and y <= 5 and (1 if True else 0):
                    return None
                return sk
            if kind == "bare":
                return sk
            if kind == "chiripa":                                  # a cloth wrapped as baggy breeches; white fringed
                if y <= 6:                                         # calzoncillos showing below to the boot
                    return a if (x + y) % 5 else b
                return t
            return a

        def outer_face(fa):
            return fa

        s.paint("rleg", f)
        s.paint("lleg", f)
        if kind == "breechcloth":                                  # the flap: a hanging panel front and back
            bc = b
            for p, xs in (("rleg", (2, 3)), ("lleg", (0, 1))):
                for fa in ("front", "back"):
                    for y in range(8):
                        for x in xs:
                            s.put(p, fa, x, y, bc if y > 0 else shade(bc, 0.8), overlay=True)
        if kind == "chaps":                                        # leather chaps: open at the back, a belt
            for p in ("rleg", "lleg"):
                s.paint(p, lambda fa, x, y, w, h: b if fa in ("front", "left", "right") and y <= 10 else None, overlay=True)
        if kind == "salvar":                                       # the baggy seat stands out
            for p in ("rleg", "lleg"):
                s.paint(p, lambda fa, x, y, w, h: (a if fa != "front" or (x + y) % 4 else shade(a, 0.85)) if y <= 7 and fa not in ("bottom", "top", inner(p)) else None, overlay=True)
        if kind == "gatya" or kind == "fustanella":                # flaring hem
            for p in ("rleg", "lleg"):
                s.paint(p, lambda fa, x, y, w, h: (shade(a, 0.9) if x % 2 else a) if fa not in ("top", "bottom") and (4 <= y <= (10 if kind == "gatya" else 6)) else None, overlay=True)
        self.feet(feet, fc)
        if kind in ("dhoti", "lungi", "hakama", "dhoti_long", "kilt", "fustanella", "chiripa"):
            self.joined_front(a if kind != "kilt" else b, upto={"dhoti": 8, "lungi": 9, "dhoti_long": 10, "hakama": 10, "kilt": 5,
                                                                "fustanella": 6, "chiripa": 5}[kind])
        return self

    def joined_front(self, c, upto=11):
        """cloth hanging between the legs (dhoti folds, skirts, the hakama): fill the inner leg faces' front columns"""
        a = rgb(c)
        for p in ("rleg", "lleg"):
            self.s.paint(p, lambda fa, x, y, w, h: a if fa == inner(p) and y <= upto else None)
        return self

    def feet(self, kind="shoes", c=None):
        """shoes, boots (to mid-calf), tall (riding boots to the knee), barefoot, sandals, clogs (wooden sabots,
        klompen), geta (white tabi on geta), tabi, cloth (Chinese cloth shoes, white soles), slippers (Ottoman
        pointed yellow or red), lapti (bast shoes), moccasins, mukluks, spats, gaiters, opanci"""
        s, sk = self.s, self.sk
        col = rgb(c) if c else rgb({"shoes": "#221c18", "boots": "#2a211a", "tall": "#1e1a16", "sandals": "#7a5a3a",
                                     "clogs": "#c8a870", "geta": "#ecebe4", "tabi": "#ecebe4", "cloth": "#1e1e22",
                                     "slippers": "#c8a040", "lapti": "#b89a60", "moccasins": "#9a7448",
                                     "mukluks": "#7a5a3a", "gaiters": "#e8e4d8", "opanci": "#6a4a2a",
                                     "barefoot": "#000"}.get(kind, "#221c18"))

        def f(face, x, y, w, h):
            if face == "bottom":
                return col if kind != "barefoot" else shade(sk, 0.8)
            if face == "top":
                return None
            if kind == "barefoot":
                return sk if y == 11 else None
            if kind == "sandals":
                return (col if x in (0, 3) or face != "front" else sk) if y == 11 else None
            if kind == "shoes":
                return col if y == 11 else None
            if kind == "boots":
                return col if y >= 8 else None
            if kind == "tall":
                return (shade(col, 1.25) if y == 4 else col) if y >= 4 else None
            if kind == "clogs":
                return (shade(col, 0.85) if face == "front" and x in (1, 2) else col) if y == 11 else None
            if kind == "geta":
                return col if y == 11 else (col if y == 10 and face != "front" else None)
            if kind == "tabi":
                return col if y >= 10 else None
            if kind == "cloth":
                return rgb("#ecebe4") if y == 11 and face != "front" else (col if y >= 10 else None)
            if kind == "slippers":
                return col if y == 11 else None
            if kind == "lapti":
                return (col if (x + y) % 2 else shade(col, 0.85)) if y >= 10 else None
            if kind == "moccasins":
                return (rgb("#c8302a") if face == "front" and y == 10 and x in (1, 2) else col) if y >= 10 else None
            if kind == "mukluks":
                return (rgb("#e8e0cc") if y == 6 else col) if y >= 6 else None
            if kind == "gaiters":                                  # white spats/gaiters over black shoes
                return rgb("#1e1a16") if y == 11 else (col if y >= 8 else None)
            if kind == "opanci":
                return col if y == 11 else (rgb("#e8e4d8") if y == 10 else None)
            return col if y == 11 else None

        if kind:
            s.paint("rleg", f)
            s.paint("lleg", f)
        return self

    # ---- women's dress and robes that cover the legs
    def skirt(self, c, c2=None, kind="plain", feet="shoes", fc=None, hem=None, length=11, flare=True, waist=8, belt=None):
        """a skirt over both legs to the floor (length 11: the shoe's toe shows) or shorter. kind: plain, flounced
        (tiered), striped (vertical, folk), banded (horizontal bands, the Swedish/Andean), checked, pleated,
        crinoline (a full bell on the overlay), bustle (the 1870s: drawn back, a bustle behind), border (a deep hem
        border), wrap (a wrap skirt: the overlap line, sarong/sinh)"""
        s, sk = self.s, self.sk
        a = rgb(c)
        b = rgb(c2) if c2 else shade(a, 0.78)
        hm = rgb(hem) if hem else None
        self.skirt_ = True
        if waist is not None:                                      # the skirt from the waist over the hips
            s.paint("body", lambda f, x, y, w, h: (shade(a, 0.85) if y == waist and belt is None else (rgb(belt) if y == waist else
                    (b if kind in ("striped",) and x % 3 == 0 else a))) if y >= waist else None, only=SIDES)

        def colour(x, y, face, p):
            gx = x if p == "rleg" else x + 4                       # a continuous pattern across both legs
            if hm and y >= length - 1:
                return hm
            if kind == "flounced":
                return shade(a, 0.82) if y in (3, 7) else a
            if kind == "striped":
                return b if gx % 3 == 0 else a
            if kind == "banded":
                return b if y % 3 == 2 else a
            if kind == "checked":
                return b if (gx % 3 == 0 or y % 3 == 0) else a
            if kind == "pleated":
                return shade(a, 0.84) if gx % 2 == 0 else a
            if kind == "border":
                return b if y >= length - 3 else a
            if kind == "wrap":
                return b if (face == "front" and p == "lleg" and x == 1) or (c2 and y % 4 == 3 and kind != "wrap") else a
            if kind == "bustle":
                return shade(a, 0.84) if face == "front" and y in (2, 3) else a
            if kind == "crinoline":
                return shade(a, 0.9) if y in (4, 8) else a
            return a

        for p in ("rleg", "lleg"):
            def f(face, x, y, w, h, p=p):
                if face == "top":
                    return a
                if face == "bottom":
                    return None
                if y >= length:
                    return None if length >= 11 else sk
                return colour(x, y, face, p)

            s.paint(p, f)
        if length >= 11:
            self.feet(feet, fc)
            # only the toe shows under a floor-length skirt
            for p in ("rleg", "lleg"):
                for fa in ("left", "right", "back"):
                    for x in range(4):
                        s.put(p, fa, x, 11, colour(x, 11, fa, p) if not hm else hm)
        else:
            self.feet(feet, fc)
        self.joined_front(a, upto=length - 1)
        if flare and kind in ("crinoline", "flounced", "bustle", "plain", "pleated", "border", "banded", "checked", "striped"):
            # the skirt's fullness: the overlay, a half pixel proud, from the hip down
            y0 = {"crinoline": 2, "bustle": 4}.get(kind, 5)
            for p in ("rleg", "lleg"):
                def g(face, x, y, w, h, p=p):
                    if face in ("top", "bottom") or y < y0 or y >= length:
                        return None
                    if kind == "bustle" and face != "back" and y < 7:
                        return None
                    return colour(x, y, face, p)
                s.paint(p, g, overlay=True)
        if kind == "bustle":                                       # the bustle behind, over the body's back
            s.paint("body", lambda fa, x, y, w, h: (shade(a, 0.9) if y == 10 else a) if fa == "back" and y >= 8 else None, overlay=True)
        return self

    def bodice(self, c, c2=None, kind="high", sleeves="long", chemise=LINEN, cuff=None, waist=8):
        """a woman's bodice to the waist: high (the 1840s-70s day dress: high neck, white collar, buttons down the
        front), folk (a laced bodice over the white chemise), sarafan (the Russian pinafore's straps and its braided
        front over the blouse), pagoda (high, with wide sleeves over white undersleeves), jacket (the 1870s cuirass,
        a short basque over the hips), choli (the short Indian blouse, midriff bare)"""
        s = self.s
        a = rgb(c)
        b = rgb(c2) if c2 else shade(a, 0.7)
        ch = rgb(chemise)
        if kind in ("high", "pagoda", "jacket"):
            s.fill("body", a, y1=waist - 1)
            s.tpl("body", "front", ["..wwww..", "....b...", "........", "....b...", "........", "....b...", ".......",
                                    "...bb..."], {"w": rgb(LINEN), "b": b})
            self.sleeves(c, "long" if kind != "pagoda" else "elbow", cuff=cuff or (LINEN if kind != "jacket" else None))
            if kind == "pagoda":                                   # the white undersleeve below the pagoda sleeve
                for p in ("rarm", "larm"):
                    s.paint(p, lambda f, x, y, w, h: ch if 7 <= y <= 9 and f not in ("top", "bottom") else None)
                    s.paint(p, lambda f, x, y, w, h: a if 4 <= y <= 7 and f in ("front", "back", outer(p)) else None, overlay=True)
            if kind == "jacket":
                self.coat_skirt(a, length=2, open_front=False)
        elif kind == "folk":
            s.fill("body", ch, y1=waist - 1)
            s.tpl("body", "front", [".AA..AA.", ".AA..AA.", "AAAbbAAA", "AAAbbAAA", "AAAbbAAA", "AAAbbAAA",
                                    "AAAbbAAA", "AAAAAAAA"], {"A": a, "b": b})
            s.paint("body", lambda f, x, y, w, h: a if y >= 2 and y < waist or (y < 2 and f == "back" and x in (1, 2, 5, 6)) else None, only=("back", "left", "right"))
            self.sleeves(chemise, sleeves)
        elif kind == "sarafan":
            s.fill("body", ch)
            s.tpl("body", "front", [".A....A.", ".A....A.", "AAAbbAAA", "AAAbbAAA", "AAAboAAA", "AAAbbAAA", "AAAboAAA",
                                    "AAAbbAAA", "AAAboAAA", "AAAbbAAA", "AAAbbAAA", "AAAbbAAA"],
                  {"A": a, "b": b, "o": shade(b, 1.25)})
            s.paint("body", lambda f, x, y, w, h: a if y >= 2 or (f == "back" and x in (1, 6)) else None, only=("back", "left", "right"))
            self.sleeves(chemise, sleeves)
        elif kind == "choli":
            s.fill("body", a, y1=3)
            s.paint("body", lambda f, x, y, w, h: self.sk if 4 <= y <= 6 else None, only=SIDES)
            s.tpl("body", "front", ["..HHHH..", "...HH..."], {"H": self.sk})
            self.sleeves(c, sleeves if sleeves != "long" else "short")
        return self

    def drape(self, c, c2=None, c3=None, pattern="plain", shoulder="left", length=7):
        """a cloth worn as a toga or a cloak on the overlay: shoulder left (over the left shoulder, the right shoulder
        and arm bare: kente, the shuka), both (round both shoulders: the shamma, a blanket, a cloak), cape (over the
        shoulders and down the back only). pattern: plain, kente (blocks of colour), stripes, plaid, border (a
        coloured band at the hem: the shamma's tibeb), chilkat (the Northwest form-line), buttons (the button
        blanket's red border and pearl buttons), tassels (the Maori korowai), fur"""
        s = self.s
        a = rgb(c)
        b = rgb(c2) if c2 else shade(a, 0.7)
        t = rgb(c3) if c3 else shade(a, 1.25)

        def col(x, y):
            if pattern == "kente":
                blk = ((x // 2) + (y // 3)) % 3
                return (a, b, t)[blk] if (y % 3) else shade(b, 0.7)
            if pattern == "stripes":
                return b if x % 3 == 0 else a
            if pattern == "plaid":
                return b if (x % 3 == 0 or y % 3 == 0) else a
            if pattern == "border":
                return b if y in (length + 10, length + 9) else a
            if pattern == "chilkat":
                if (x, y % 6) in ((2, 1), (5, 1), (3, 3), (4, 3)):
                    return t
                return b if (x + y) % 5 == 0 or y % 6 == 5 else a
            if pattern == "buttons":
                return b if (x in (0, 7) or y == 0) else (t if (x + y) % 4 == 0 and y < 4 else a)
            if pattern == "tassels":
                return b if (x + y * 2) % 4 == 0 else a
            if pattern == "fur":
                return shade(a, 0.82) if (x * 3 + y) % 4 == 0 else a
            return a

        rows = []
        for y in range(12):
            if shoulder == "left":                                 # from the left shoulder (viewer's right) down across
                x0 = max(0, 5 - y) if y < 5 else 0
                rows.append([x >= x0 for x in range(8)])
            elif shoulder == "cape":
                rows.append([x in (0, 7) and y < 8 for x in range(8)])
            else:
                rows.append([y < 1 or x in (0, 1, 6, 7) or y >= 7 for x in range(8)])
        for y in range(12):
            for x in range(8):
                if rows[y][x]:
                    s.put("body", "front", x, y, col(x, y), overlay=True)
        for fa in ("back", "left", "right"):
            if shoulder == "left" and fa == "right":
                for y in range(5, 12):
                    for x in range(4):
                        s.put("body", fa, x, y, col(x, y), overlay=True)
                continue
            for y in range(12):
                for x in range(8 if fa == "back" else 4):
                    s.put("body", fa, x, y, col(x, y), overlay=True)
        arms_ = ("larm",) if shoulder == "left" else ("rarm", "larm")
        for p in arms_:
            for fa in ALL:
                if fa == "bottom":
                    continue
                for y in range(4 if fa != "top" else 4):
                    for x in range(4):
                        if fa == inner(p) and y > 1:
                            continue
                        s.put(p, fa, x, y, col(x, y), overlay=True)
        if length:
            for p in ("rleg", "lleg"):
                def f(face, x, y, w, h, p=p):
                    if y >= length or face in ("top", "bottom"):
                        return None
                    if shoulder == "cape" and face == "front":
                        return None
                    if face == inner(p) and shoulder != "both":
                        return None
                    return col(x + (0 if p == "rleg" else 4), y + 12)
                s.paint(p, f, overlay=True)
        return self

    def bodypaint(self, c, pattern="stripes", parts=("body", "rarm", "larm", "rleg", "lleg"), face_too=False):
        """body paint: urucum red, genipap black (stripes, dots, bands), the Plains warrior's hand print"""
        s = self.s
        a = rgb(c)
        for p in parts:
            def f(fa, x, y, w, h):
                if fa in ("top", "bottom"):
                    return None
                cur = s.get(p, fa, x, y)
                if cur[:3] != self.sk[:3] and abs(cur[0] - self.sk[0]) > 14:
                    return None                                    # only on bare skin
                if pattern == "stripes" and (x + y) % 4 == 0:
                    return a
                if pattern == "bands" and y % 4 == 1:
                    return a
                if pattern == "dots" and (x * 3 + y * 2) % 7 == 0:
                    return a
                if pattern == "solid":
                    return mix(cur, a, 0.6)
                return None
            s.paint(p, f, only=SIDES)
        if face_too:
            for x in range(8):
                s.put("head", "front", x, 5, mix(s.get("head", "front", x, 5), a, 0.7))
        return self

    def dots(self, c, part="body", rows=range(0, 6), step=2, faces_=("front", "back")):
        """rows of dots: elk teeth on a Plains dress, buttons, cowrie shells"""
        for fa in faces_:
            for y in rows:
                for x in range(8 if part == "body" else 4):
                    if (x + y) % step == 0:
                        self.s.put(part, fa, x, y, c)
        return self

    def legs_lower(self, c, y0=9, y1=10):
        """stockings showing below a short skirt"""
        for p in ("rleg", "lleg"):
            self.s.fill(p, c, only=SIDES, y0=y0, y1=y1)
        return self

    def rank_badge(self, c, c2):
        """the Qing official's mandarin square on the chest and the back"""
        for fa in ("front", "back"):
            self.s.tpl("body", fa, ["", "", "", "..bbbb..", "..bccb..", "..bccb..", "..bbbb.."], {"b": c, "c": c2}, overlay=True)
        return self

    def sari(self, c, border="#e8c040", blouse="#a8322c", head=False):
        """the sari: the choli blouse, the pleated wrap to the feet with its border, the pallu drawn across the
        breast from the left shoulder (and over the head)"""
        s = self.s
        a, b = rgb(c), rgb(border)
        self.bodice(blouse, kind="choli")
        for y in range(12):                                        # the pallu: a broad band from shoulder to hip
            cx = 6.5 - y * 0.55
            for x in range(8):
                d = x - cx
                if -1.5 <= d <= 1.5:
                    s.put("body", "front", x, y, b if d < -0.9 and y > 0 else a)
            if y >= 7:
                for x in range(8):
                    if x - cx > 1.5:
                        s.put("body", "front", x, y, a)
                        if y == 7:
                            s.put("body", "front", x, y, shade(a, 0.85))
        s.paint("body", lambda f, x, y, w, h: a if f == "back" or (f == "left" and True) or y >= 7 else None, only=("back", "left", "right"))
        s.paint("body", lambda f, x, y, w, h: b if f == "back" and x == 0 else None, only=("back",))
        self.skirt(c, kind="pleated", feet="barefoot", hem=border, waist=None)
        for p in ("larm",):                                        # over the left shoulder
            s.paint(p, lambda f, x, y, w, h: a if y <= 1 and f != "bottom" else None, overlay=True)
        if head:
            self.hat("dupatta", c)
            s.paint("head", lambda f, x, y, w, h: b if f == "front" and ((y == 0) or (x == 0 and y <= 7)) else None, overlay=True)
        return self

    def robe_legs(self, c, c2=None, kind="kimono", feet="geta", fc=None, length=11):
        """a robe to the ankle over both legs: kimono (the overlap line, right over left), changshan (side slits),
        entari, kurta (to the knee over c2 trousers), thobe, kaftan"""
        s, sk = self.s, self.sk
        a = rgb(c)
        b = rgb(c2) if c2 else shade(a, 0.8)
        for p in ("rleg", "lleg"):
            def f(face, x, y, w, h, p=p):
                if face == "top":
                    return a
                if face == "bottom" or y >= length:
                    return None
                if kind == "kimono" and face == "front" and p == "lleg" and x == 0:
                    return shade(a, 0.75)                          # the overlap
                if kind in ("kimono",) and y >= length - 1 and face == "front" and c2:
                    return b                                       # the hem lining showing
                if kind == "changshan" and face == outer(p) and y >= 7 and x in (1, 2):
                    return shade(a, 0.7)                           # the side slit
                return a
            s.paint(p, f)
        self.joined_front(a, upto=length - 1)
        self.feet(feet, fc)
        return self

    def kimono(self, c, collar="#ece6d6", obi="#c8a838", obi2=None, pattern=None, men=False, sleeves="wide", haori=None,
               kamon=None, feet="geta", hakama=None):
        """the kimono: the collar crossed left over right with the white under-collar, the obi (a wide one for
        women, the narrow kaku-obi for men), wide hanging sleeves; a haori jacket with crests over it; hakama"""
        s = self.s
        a = rgb(c)
        p = rgb(pattern) if pattern else None
        s.fill("body", a)
        if p:
            s.paint("body", lambda f, x, y, w, h: p if (x * 2 + y * 3) % 7 == 0 else None, only=SIDES)
        # the collar: from the right shoulder (viewer's left) down to the left hip
        col = rgb(collar)
        s.tpl("body", "front", [".wssssw.", "..wssw..", "..wwcc..", "....c...", "...c....", "..c.....", ".c......",
                                "c......."], {"w": col, "s": self.sk, "c": shade(a, 0.72)})
        ob = rgb(obi)
        o2 = rgb(obi2) if obi2 else shade(ob, 0.75)
        rows = (8,) if men else (5, 6, 7, 8)
        for fa in SIDES:
            for y in rows:
                for x in range(8 if fa in ("front", "back") else 4):
                    col_ = ob
                    if not men and y == 6 and fa == "front":
                        col_ = o2                                  # the obijime cord
                    s.put("body", fa, x, y, col_)
        if not men:                                                # the musubi knot at the back
            s.tpl("body", "back", ["", "", "", "", ".KKKKKK.", "KKKKKKKK", "KKKKKKKK", "KKKKKKKK", ".KKKKKK.", "..KKKK.."],
                  {"K": o2}, overlay=True)
        self.sleeves(c, sleeves)
        if p:
            for pa in ("rarm", "larm"):
                s.paint(pa, lambda f, x, y, w, h: p if (x * 2 + y * 3) % 7 == 0 and y < 10 else None, only=SIDES)
        if hakama:
            self.legs("hakama", hakama, feet=feet if feet else "tabi")
            s.fill("body", hakama, only=SIDES, y0=8, y1=11)
        else:
            self.robe_legs(c, kind="kimono", feet=feet, c2=collar if not men else None)
            if p:
                for pa in ("rleg", "lleg"):
                    s.paint(pa, lambda f, x, y, w, h: p if (x * 2 + y * 3) % 7 == 0 and y < 10 else None, only=SIDES)
        if haori:
            h_ = rgb(haori)
            s.tpl("body", "front", ["HHc..cHH", "HHc..cHH", "HwH..HwH", "HHc..cHH", "HHcttcHH", "HHc..cHH", "HHc..cHH",
                                    "HHc..cHH", "HHc..cHH", "HHc..cHH", "HHc..cHH", "HHc..cHH"],
                  {"H": h_, "c": shade(h_, 0.8), "w": kamon or "#e8e4d8", "t": "#e8e4d8"}, overlay=True)
            s.paint("body", lambda f, x, y, w, h: (rgb(kamon or "#e8e4d8") if f == "back" and y == 1 and x in (3, 4) else h_) if f != "front" else None, overlay=True)
            self.coat_skirt(h_, length=3)
        return self

    def save(self, path):
        self.s.save(path)
        return self

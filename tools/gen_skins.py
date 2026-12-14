"""Generates citizen skins (64x64, standard player skin layout), four 1850-1880 outfits per culture.

    python tools/gen_skins.py

Writes src/main/resources/assets/octocraft/textures/entity/citizen/<style>_<n>.png. The number of skins per
style must match "citizen_skins" in data/octocraft/town_style/<style>.json.
"""
import os
import random

from gen_textures import png

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "textures", "entity", "citizen")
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


def faces(u, v, w, h, d):
    """face -> (x0, y0, width, height) in the texture."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def rgb(h):
    h = h.lstrip("#")
    if len(h) == 3:
        h = "".join(ch * 2 for ch in h)
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (c[3],)


class Skin:
    def __init__(self, seed):
        self.px = [[CLEAR for _ in range(64)] for _ in range(64)]
        self.r = random.Random(seed)

    def paint(self, part, fn, overlay=False):
        """fn(face, x, y, w, h) -> colour or None (keep)."""
        u, v, w, h, d = PARTS[part][1 if overlay else 0]
        for face, (x0, y0, fw, fh) in faces(u, v, w, h, d).items():
            for y in range(fh):
                for x in range(fw):
                    c = fn(face, x, y, fw, fh)
                    if c is None:
                        continue
                    if c[3] and face in ("left", "right", "back"):
                        c = shade(c, 0.9)                          # a touch of form shading
                    if c[3]:
                        c = shade(c, 0.95 + self.r.random() * 0.08)  # cloth texture
                    self.px[y0 + y][x0 + x] = c

    def save(self, name):
        os.makedirs(OUT, exist_ok=True)
        png(os.path.join(OUT, name + ".png"), self.px)


# ---------------------------------------------------------------- body pieces

def head(s, skin, hair, style="short", eyes="#3b2a1a"):
    sk, hr, ey = rgb(skin), rgb(hair), rgb(eyes)

    def f(face, x, y, w, h):
        if face == "top":
            return hr
        if face == "bottom":
            return shade(sk, 0.85)
        long_back = style in ("long", "bun")
        if face == "front":
            if y == 0 or (y == 1 and style != "bald"):
                return hr
            if style == "long" and x in (0, 7) and y < 6:
                return hr
            if y == 4 and x in (1, 5):
                return (240, 240, 235, 255)
            if y == 4 and x in (2, 6):
                return ey
            if y == 3 and x in (1, 2, 5, 6):
                return shade(hr, 0.9)                              # brows
            if y == 6 and x in (3, 4):
                return shade(sk, 0.75)
            return sk
        if face in ("left", "right"):
            return hr if y < (6 if long_back else 3) else sk
        if face == "back":
            return hr if y < (8 if long_back else 6) else sk

    s.paint("head", f)
    if style == "queue":                                            # shaved forehead, long braid down the back
        s.paint("head", lambda face, x, y, w, h: sk if (face == "front" and y <= 1) else None)
        s.paint("body", lambda face, x, y, w, h: hr if (face == "back" and x in (3, 4) and y <= 7) else None, overlay=True)
    if style == "bun":
        s.paint("head", lambda face, x, y, w, h: hr if (face == "back" and 1 <= y <= 3 and 2 <= x <= 5) else None, overlay=True)


def hat(s, kind, c1, c2="#222222"):
    a, b = rgb(c1), rgb(c2)

    def f(face, x, y, w, h):
        if kind == "flatcap":                                       # flat cap with a short brim
            if face == "top":
                return a
            if face == "front":
                return a if y == 0 else (shade(a, 0.8) if y == 1 else None)
            return a if y <= 1 else None
        if kind == "fedora":
            if face == "top":
                return a if 1 <= x <= 6 and 1 <= y <= 6 else shade(a, 0.85)
            return (b if y == 2 else a) if y <= 2 else None
        if kind == "beret":
            if face == "top":
                return a
            return a if y == 0 else None
        if kind == "headscarf":
            if face == "top":
                return a
            if face == "front":
                return a if y <= 1 else None
            if face == "back":
                return a if y <= 6 else None
            return a if y <= 4 else None
        if kind == "fieldcap":                                      # soft field cap with a neck flap gap
            if face == "top":
                return a
            if face == "front":
                return a if y <= 1 else (shade(a, 0.75) if y == 2 else None)
            return a if y <= 2 else None
        if kind == "tophat":                                        # tall silk hat: the band, then the crown on the overlay
            if face == "top":
                return a
            return (b if y == 1 else a) if y <= 1 else None
        if kind == "bowler":
            if face == "top":
                return a
            return a if y <= 1 else (shade(a, 0.7) if y == 2 and face == "front" else None)
        if kind == "bonnet":                                        # poke bonnet framing the face, ribbon under the chin
            if face == "top":
                return a
            if face == "front":
                return a if (y <= 1 or x in (0, 7)) and y <= 5 else (b if y == 7 and x in (2, 5) else None)
            return a if y <= 5 else None
        if kind == "fez":
            if face == "top":
                return b if 3 <= x <= 4 and 3 <= y <= 4 else a
            return a if y <= 2 else (b if face == "back" and x == 3 and y <= 5 else None)
        if kind == "turban":
            if face == "top":
                return a
            return (shade(a, 0.85) if (x + y) % 3 == 0 else a) if y <= 2 else None
        if kind == "kasa":                                          # straw hat, its brim drawn as a band
            if face == "top":
                return a if (x + y) % 2 else shade(a, 0.9)
            return a if y <= 1 else None
        if kind == "kerchief":                                      # neckerchief only (painted at the chin)
            return a if face not in ("top", "bottom") and y == 7 else None
        if kind == "papakha":                                       # tall fur cap
            if face == "top":
                return b
            return (a if (x + y) % 2 else shade(a, 0.8)) if y <= 2 else None
        if kind == "feather":                                       # a beaded headband, an eagle feather at the back
            if face == "back":
                return b if x in (3, 4) and y <= 2 else (a if y == 3 else None)
            return a if face not in ("top", "bottom") and y == 3 else None
        if kind == "hood":                                          # fur-trimmed parka hood
            if face == "top":
                return a
            if face == "front":
                return b if (y == 0 or x in (0, 7)) else None
            return a
        if kind == "hachimaki":
            return b if face != "top" and face != "bottom" and y == 1 else None
        if kind == "bandana":                                       # red polka-dot work bandana
            if face == "top":
                return b if (x + y) % 3 == 0 else a
            if face == "front":
                return (b if x % 3 == 0 else a) if y == 0 else None
            return (b if (x + y) % 3 == 0 else a) if y <= 2 else None
        return None

    s.paint("head", f, overlay=True)


def torso(s, kind, main, second="#e8e4d8", third="#7a1f1f"):
    m, n, t = rgb(main), rgb(second), rgb(third)

    def f(face, x, y, w, h):
        if face in ("top", "bottom"):
            return m
        if kind == "suit":                                          # jacket, shirt V, tie, buttons
            if face == "front":
                if x in (3, 4) and y <= 3:
                    return t if y >= 1 else n
                if x in (2, 5) and y <= 1:
                    return n
                if x == 4 and y in (6, 9):
                    return shade(m, 0.6)
            return m
        if kind == "overalls":                                      # work shirt with bib overalls
            if face == "front":
                if y <= 2:
                    return t if x in (1, 6) else n
                return m if not (y == 4 and x in (2, 5)) else shade(m, 0.7)
            if face == "back":
                return t if y <= 2 and x in (2, 5) else (n if y <= 2 else m)
            return n if y <= 2 else m
        if kind == "dress":
            if face == "front" and y <= 1 and x in (3, 4):
                return n                                            # collar
            if y == 6:
                return t                                            # belt
            return m
        if kind == "kimono":                                        # crossed collar and an obi sash
            if face == "front":
                if y in (6, 7, 8):
                    return t
                if (x == 4 - y // 2 or x == 3 + y // 2) and y < 6:
                    return n
            if y in (6, 7, 8):
                return t
            return m
        if kind == "tunic":                                         # national-uniform tunic: standing collar, pockets
            if face == "front":
                if y == 0:
                    return shade(m, 0.8)
                if (y in (2, 3) and x in (1, 2, 5, 6)) or (y in (8, 9) and x in (1, 2, 5, 6)):
                    return shade(m, 0.85)
                if x == 4 and y in (2, 5, 8):
                    return (200, 180, 90, 255)
            return m
        if kind == "happi":                                         # festival/work coat with collar band
            if face == "front" and x in (2, 5):
                return n
            if face == "front" and y == 7:
                return t
            return m
        if kind == "coat":                                          # long overcoat, double-breasted
            if face == "front" and x in (2, 5) and y in (3, 6, 9):
                return shade(m, 0.6)
            if face == "front" and y <= 1 and x in (3, 4):
                return n
            return m
        if kind == "frock":                                         # frock coat over a waistcoat, white shirt, cravat
            if face == "front":
                if x in (3, 4) and y <= 1:
                    return n
                if x in (3, 4) and y == 2:
                    return t
                if x in (3, 4) and y <= 6:
                    return t if y in (3, 5) else shade(t, 0.8)
            return m
        if kind == "smock":                                         # countryman's smock, gathered across the chest
            if face == "front" and 1 <= y <= 4 and x % 2 == 0:
                return shade(m, 0.85)
            return m
        if kind == "bodice":                                        # dress bodice under a shawl crossed on the chest
            if face == "front":
                if (x == y or x == 7 - y) and y <= 5:
                    return n
                if y <= 2:
                    return n
            if face in ("back", "left", "right") and y <= 3:
                return n
            return m
        if kind == "sari":                                          # sari over a short blouse, the pallu over one shoulder
            if face == "front":
                if x - 2 <= y // 2 <= x and y <= 11:
                    return n
                return m if y > 4 else t
            if face == "back" and x >= 5:
                return n
            return m
        if kind == "kurta":                                         # long kurta with a placket
            if face == "front" and x == 4 and y <= 4:
                return shade(m, 0.8)
            return m
        if kind == "changshan":                                     # long gown with a side fastening
            if face == "front" and (x == 7 - y // 2) and y <= 6:
                return n
            if face == "front" and y == 0:
                return n
            return m
        if kind == "bare":                                          # bare chest, a bead or bone necklace, a cloth belt
            if face == "front" and y in (1, 2) and 1 <= x <= 6 and (x + y) % 2:
                return n
            if y >= 10:
                return t
            return m                                                # skin: the base layer must be opaque (no holes)
        if kind == "workshirt":
            if face == "front" and x == 4 and y in (1, 4, 7):
                return shade(m, 0.7)
            if face == "front" and y <= 1 and x in (2, 3, 4, 5):
                return shade(m, 1.12)
            return m
        return m

    s.paint("body", f)


def arms(s, sleeve, skin, short=False, cuff=None):
    sl, sk = rgb(sleeve), rgb(skin)
    cf = rgb(cuff) if cuff else None

    def f(face, x, y, w, h):
        if face == "top":
            return sl
        if face == "bottom":
            return sk
        if short and y >= 4:
            return sk
        if y >= 10:
            return sk
        if cf and y == 9:
            return cf
        return sl

    s.paint("rarm", f)
    s.paint("larm", f)


def legs(s, kind, main, shoes="#2a2520", third=None, skin="#e0b090"):
    m, sh = rgb(main), rgb(shoes)
    t = rgb(third) if third else m
    sk = rgb(skin)

    def f(face, x, y, w, h):
        if face == "top":
            return m
        if face == "bottom":
            return sh
        if kind == "trousers":
            return sh if y >= 11 else m
        if kind == "skirt":                                         # knee-length skirt, stockings, shoes
            if y <= 6:
                return m
            return sh if y >= 11 else shade(sk, 0.9)
        if kind == "robe":                                          # ankle-length robe, white tabi
            if y >= 11:
                return (235, 235, 230, 255)
            return m
        if kind == "puttees":                                       # trousers with wrapped lower legs
            if y >= 11:
                return sh
            if y >= 7:
                return t if (x + y) % 2 else shade(t, 0.85)
            return m
        if kind == "longskirt":                                     # floor-length skirt over petticoats
            return sh if y == 11 and x % 2 else m
        if kind == "boots":                                         # trousers tucked into high boots
            return sh if y >= 7 else m
        if kind == "hakama":
            return sh if y >= 11 else (shade(m, 0.85) if x % 2 else m)
        if kind == "monpe":                                         # patterned work trousers gathered at the ankle
            if y >= 11:
                return sh
            return t if (x * 3 + y) % 5 == 0 else m
        return m

    s.paint("rleg", f)
    s.paint("lleg", f)


# ---------------------------------------------------------------- outfits

def outfit(seed, skin, hair, hair_style, hat_kind, hat_c, hat_c2, torso_kind, t_main, t_second, t_third,
           sleeve, short, cuff, leg_kind, l_main, shoes, l_third=None):
    s = Skin(seed)
    head(s, skin, hair, hair_style)
    if hat_kind:
        hat(s, hat_kind, hat_c, hat_c2)
    torso(s, torso_kind, t_main, t_second, t_third)
    arms(s, sleeve, skin, short, cuff)
    legs(s, leg_kind, l_main, shoes, l_third, skin)
    return s


def o(skin, hair, hs, hat, hc, hc2, torso, t1, t2, t3, sleeve, leg, l1, shoes, short=False, cuff=None, l3=None):
    return dict(skin=skin, hair=hair, hair_style=hs, hat_kind=hat, hat_c=hc, hat_c2=hc2, torso_kind=torso, t_main=t1,
                t_second=t2, t_third=t3, sleeve=sleeve, short=short, cuff=cuff, leg_kind=leg, l_main=l1, shoes=shoes,
                l_third=l3)


FAIR, MID, OLIVE, BROWN, DARK = "#f0c8a4", "#e2b48c", "#c8946a", "#a8764e", "#7a5234"
EAST = "#e2bc92"

# four people per culture from period photographs and genre paintings of 1850-1880: a working man, a working woman, a
# townsman or official and a townswoman (top hats, bowlers, frock coats, crinolines and bonnets in the West)
STYLES = {
    "british": [
        o(FAIR, "#5a3a22", "short", "flatcap", "#4a4036", "#222", "workshirt", "#8a6a4a", "#8a6a4a", "#8a6a4a", "#8a6a4a",
          "trousers", "#4a4038", "#201a16", cuff="#e8e4d8"),
        o(FAIR, "#7a4a22", "bun", "bonnet", "#e8e0cc", "#6a2a2a", "bodice", "#5a3a5a", "#c8b89a", "#5a3a5a", "#5a3a5a",
          "longskirt", "#5a3a5a", "#2a1a12"),
        o(FAIR, "#3a2a1e", "short", "tophat", "#151515", "#2a2a2a", "frock", "#1e1e22", "#f4f0e6", "#6a5a4a", "#1e1e22",
          "trousers", "#5a5a5e", "#151210"),
        o(FAIR, "#a0602a", "bun", None, "#000", "#000", "dress", "#2e4a6a", "#f4f0e6", "#2e4a6a", "#2e4a6a",
          "longskirt", "#2e4a6a", "#2a1a12"),
    ],
    "american": [
        o(MID, "#5a3a22", "short", "bowler", "#3a2a1e", "#222", "workshirt", "#a8322c", "#a8322c", "#a8322c", "#a8322c",
          "boots", "#3a3a3e", "#3a2416"),
        o(FAIR, "#7a4a22", "bun", "bonnet", "#c8b890", "#3a5a8a", "dress", "#6a7a5a", "#f4f0e6", "#6a7a5a", "#6a7a5a",
          "longskirt", "#6a7a5a", "#2a1a12"),
        o(FAIR, "#3a2a1e", "short", "tophat", "#2a2a2a", "#151515", "frock", "#2a2a30", "#f4f0e6", "#8a6a3a", "#2a2a30",
          "trousers", "#4a4a50", "#151210"),
        o(DARK, "#141210", "short", "flatcap", "#4a4036", "#222", "overalls", "#3a5a8a", "#d8d0c0", "#2c4466", "#d8d0c0",
          "trousers", "#3a5a8a", "#201a16"),
    ],
    "french": [
        o(MID, "#22180f", "short", "beret", "#1e1e24", "#222", "smock", "#3a5a9a", "#3a5a9a", "#3a5a9a", "#3a5a9a",
          "trousers", "#4a4038", "#1c1814"),
        o(FAIR, "#2a1a12", "bun", "headscarf", "#f0ece0", "#222", "bodice", "#7a2a36", "#e8d8b8", "#7a2a36", "#7a2a36",
          "longskirt", "#5a3a2a", "#2a1a12"),
        o(FAIR, "#3a2a1e", "short", "tophat", "#222226", "#151515", "frock", "#2a2a3a", "#f4f0e6", "#a08a5a", "#2a2a3a",
          "trousers", "#6a6a6e", "#151210"),
        o(FAIR, "#5a3a22", "bun", None, "#000", "#000", "dress", "#5a7a6a", "#f4f0e6", "#3a4a3a", "#5a7a6a",
          "longskirt", "#5a7a6a", "#2a1a12"),
    ],
    "german": [
        o(FAIR, "#c8a060", "short", "flatcap", "#2a3a5a", "#222", "workshirt", "#ece6d6", "#ece6d6", "#3a3a3a", "#ece6d6",
          "boots", "#4a4038", "#1c1814", cuff="#5a4a3a"),
        o(FAIR, "#c8a060", "bun", "headscarf", "#3a5a3a", "#222", "bodice", "#2a2a3a", "#e8e0cc", "#a8322c", "#e8e0cc",
          "longskirt", "#7a2a2a", "#2a1a12"),
        o(FAIR, "#7a5a30", "short", "tophat", "#2a2a2c", "#151515", "frock", "#3a3a40", "#f4f0e6", "#6a2a2a", "#3a3a40",
          "trousers", "#55585c", "#151210"),
        o(FAIR, "#7a4a22", "bun", None, "#000", "#000", "dress", "#4a3a5a", "#f4f0e6", "#4a3a5a", "#4a3a5a",
          "longskirt", "#4a3a5a", "#2a1a12"),
    ],
    "austrian": [
        o(MID, "#4a3020", "short", "flatcap", "#3a4a2a", "#222", "workshirt", "#ece6d6", "#ece6d6", "#3a5a2a", "#ece6d6",
          "boots", "#5a4a34", "#1c1814", cuff="#3a5a2a"),
        o(FAIR, "#7a4a22", "bun", "headscarf", "#a8322c", "#222", "bodice", "#2a4a3a", "#f0ece0", "#a8322c", "#f0ece0",
          "longskirt", "#7a2a2a", "#2a1a12"),
        o(FAIR, "#3a2a1e", "short", "tophat", "#2a2a2c", "#151515", "frock", "#2a3a2a", "#f4f0e6", "#c8a838", "#2a3a2a",
          "trousers", "#6a6a6e", "#151210"),
        o(FAIR, "#5a3a22", "bun", "bonnet", "#e8d8b8", "#3a5a8a", "dress", "#c8a840", "#f4f0e6", "#c8a840", "#c8a840",
          "longskirt", "#c8a840", "#2a1a12"),
    ],
    "italian": [
        o(OLIVE, "#1a1410", "short", "kerchief", "#a8322c", "#222", "workshirt", "#ece6d6", "#ece6d6", "#ece6d6", "#ece6d6",
          "trousers", "#4a3a2a", "#2a1c14", short=True),
        o(OLIVE, "#1a1410", "bun", "headscarf", "#1e1c1c", "#222", "bodice", "#262428", "#e8e4d8", "#262428", "#262428",
          "longskirt", "#5a2a2a", "#1a1410"),
        o(OLIVE, "#1a1410", "short", "tophat", "#2a2a2c", "#151515", "frock", "#2a2a2e", "#f4f0e6", "#6a6a3a", "#2a2a2e",
          "trousers", "#5a5a5e", "#151210"),
        o(OLIVE, "#3a2414", "bun", None, "#000", "#000", "dress", "#3a6a5a", "#f4f0e6", "#3a6a5a", "#3a6a5a",
          "longskirt", "#3a6a5a", "#5a3a1e"),
    ],
    "spanish": [
        o(OLIVE, "#1a1410", "short", "kerchief", "#a8322c", "#222", "workshirt", "#ece6d6", "#ece6d6", "#2a2a2a", "#ece6d6",
          "trousers", "#2a2a2e", "#3a2416", cuff="#a8322c"),
        o(OLIVE, "#1a1410", "bun", "headscarf", "#1e1c1c", "#222", "bodice", "#262428", "#a8322c", "#262428", "#262428",
          "longskirt", "#262428", "#1a1410"),
        o(OLIVE, "#1a1410", "short", "bowler", "#1e1c1c", "#151515", "frock", "#2a2a2e", "#f4f0e6", "#a8322c", "#2a2a2e",
          "trousers", "#3a3a3e", "#151210"),
        o(OLIVE, "#1a1410", "bun", "headscarf", "#141414", "#222", "dress", "#a8322c", "#141414", "#a8322c", "#a8322c",
          "longskirt", "#a8322c", "#1a1410"),
    ],
    "russian": [
        o(FAIR, "#7a5a30", "short", "flatcap", "#2a2a2a", "#222", "workshirt", "#a8322c", "#a8322c", "#2a2a2a", "#a8322c",
          "boots", "#2e2e30", "#1a1612"),
        o(FAIR, "#c8a060", "long", "headscarf", "#b8302a", "#222", "bodice", "#2e5a3a", "#f0ece0", "#b8302a", "#f0ece0",
          "longskirt", "#2e5a3a", "#2a1c14"),
        o(FAIR, "#3a2a1e", "short", "papakha", "#2a2a2a", "#3a3a3a", "coat", "#2a2a2e", "#e8e4d8", "#222", "#2a2a2e",
          "boots", "#3a3c40", "#151210"),
        o(FAIR, "#7a4a22", "bun", "bonnet", "#5a3a5a", "#e8e0cc", "dress", "#5a3a5a", "#f4f0e6", "#5a3a5a", "#5a3a5a",
          "longskirt", "#5a3a5a", "#2a1a12"),
    ],
    "swedish": [
        o(FAIR, "#e0c890", "short", "flatcap", "#26324a", "#222", "workshirt", "#26344e", "#26344e", "#26344e", "#26344e",
          "trousers", "#4a4038", "#2a2018", cuff="#e8e4d8"),
        o(FAIR, "#ead29a", "long", "headscarf", "#f4f0e6", "#222", "bodice", "#2a2a3a", "#f4f0e6", "#a8322c", "#f4f0e6",
          "longskirt", "#3a5a9a", "#2a2018"),
        o(FAIR, "#d8b880", "short", "tophat", "#2a2a2c", "#151515", "frock", "#2a3040", "#f4f0e6", "#5a5a5a", "#2a3040",
          "trousers", "#5a5c62", "#151210"),
        o(FAIR, "#d8b880", "bun", "bonnet", "#e8e0cc", "#3a5a8a", "dress", "#5a6a4a", "#f4f0e6", "#5a6a4a", "#5a6a4a",
          "longskirt", "#5a6a4a", "#2a2018"),
    ],
    "dutch": [
        o(FAIR, "#c8a060", "short", "flatcap", "#26324a", "#222", "workshirt", "#5a6e86", "#5a6e86", "#5a6e86", "#5a6e86",
          "trousers", "#2c3038", "#4a3a20"),
        o(FAIR, "#d0a868", "long", "headscarf", "#ece8dc", "#222", "bodice", "#6a4a32", "#f0ece0", "#2a4a6a", "#6a4a32",
          "longskirt", "#2a4a6a", "#4a3a20"),
        o(FAIR, "#8a6a40", "short", "tophat", "#151515", "#2a2a2a", "frock", "#1e1e22", "#f4f0e6", "#5a5a5a", "#1e1e22",
          "trousers", "#3c3e44", "#151210"),
        o(FAIR, "#c8a060", "bun", "bonnet", "#f4f0e6", "#f4f0e6", "dress", "#262428", "#f4f0e6", "#262428", "#262428",
          "longskirt", "#262428", "#151210"),
    ],
    "ottoman": [
        o(BROWN, "#1a1410", "short", "turban", "#e8e0cc", "#222", "coat", "#c8b89a", "#e8e0cc", "#6a5a40", "#c8b89a",
          "trousers", "#5a4a3a", "#5a3a1e"),
        o(OLIVE, "#1a1410", "long", "headscarf", "#f0ece0", "#222", "dress", "#5a6a86", "#f0ece0", "#3a4a66", "#5a6a86",
          "robe", "#5a6a86", "#6a4a2a"),
        o(OLIVE, "#1a1410", "short", "fez", "#a02828", "#1a1a1a", "frock", "#1e2a3a", "#f4f0e6", "#2a3a4a", "#1e2a3a",
          "trousers", "#2a2a2e", "#151210"),
        o(BROWN, "#141210", "short", "fez", "#9a2626", "#1a1a1a", "workshirt", "#e8e2d2", "#e8e2d2", "#a8322c", "#e8e2d2",
          "trousers", "#3a4a6a", "#5a3a1e", short=True),
    ],
    "south_american": [
        o(OLIVE, "#1a1410", "short", "bowler", "#1e1c1c", "#a8322c", "workshirt", "#ece6d6", "#ece6d6", "#a8322c", "#ece6d6",
          "boots", "#2e2a26", "#3a2416"),
        o(BROWN, "#1a1410", "long", "headscarf", "#a8322c", "#222", "bodice", "#2a6a5a", "#e8c840", "#a8322c", "#2a6a5a",
          "longskirt", "#a8322c", "#5a3a1e"),
        o(MID, "#2a1c12", "short", "tophat", "#2a2a2a", "#151515", "frock", "#2a2a30", "#f4f0e6", "#e8e4d8", "#2a2a30",
          "trousers", "#e0dacb", "#3a2416"),
        o(DARK, "#141210", "bun", "headscarf", "#f4f0e6", "#222", "dress", "#ece6d6", "#f4f0e6", "#3a6a9a", "#ece6d6",
          "longskirt", "#3a6a9a", "#3a2416"),
    ],
    "japanese": [
        o(EAST, "#141210", "bun", "hachimaki", "#f4f0e6", "#f4f0e6", "happi", "#26355a", "#e8e4d8", "#a02a2a", "#26355a",
          "trousers", "#24262c", "#3a2a1c"),
        o(EAST, "#141210", "bun", None, "#000", "#000", "kimono", "#6a3a4a", "#f4f0e6", "#c8a838", "#6a3a4a",
          "robe", "#6a3a4a", "#6a3a4a"),
        o(EAST, "#141210", "bun", None, "#000", "#000", "kimono", "#2e3440", "#d8d4c8", "#6a5a3a", "#2e3440",
          "hakama", "#4a4a5a", "#2e3440"),
        o(EAST, "#141210", "short", "kasa", "#c8b070", "#8a6a3a", "kimono", "#5a6a7a", "#d8d4c8", "#3a3a4a", "#5a6a7a",
          "monpe", "#2e3a5e", "#3a2a1c", l3="#c8ccd8"),
    ],
    "chinese": [
        o(EAST, "#141210", "queue", "kasa", "#c8b070", "#8a6a3a", "workshirt", "#3a4a6a", "#3a4a6a", "#3a4a6a", "#3a4a6a",
          "trousers", "#2a2a2e", "#2a2018", short=False),
        o(EAST, "#141210", "bun", None, "#000", "#000", "changshan", "#5a7a9a", "#f4f0e6", "#5a7a9a", "#5a7a9a",
          "trousers", "#2a2a3a", "#3a2a1c"),
        o(EAST, "#141210", "queue", "fez", "#1e1e22", "#a8322c", "changshan", "#3a4a6a", "#1e1e22", "#3a4a6a", "#3a4a6a",
          "robe", "#3a4a6a", "#1e1e22"),
        o(EAST, "#141210", "bun", None, "#000", "#000", "changshan", "#a8322c", "#e8c840", "#a8322c", "#a8322c",
          "trousers", "#2a2a3a", "#3a2a1c"),
    ],
    "indian": [
        o(BROWN, "#141210", "short", "turban", "#f0ece0", "#222", "kurta", "#ece6d6", "#ece6d6", "#ece6d6", "#ece6d6",
          "robe", "#ece6d6", "#5a3a1e"),
        o(BROWN, "#141210", "long", None, "#000", "#000", "sari", "#c8302a", "#e8c040", "#c8302a", "#c8302a",
          "longskirt", "#c8302a", "#5a3a1e", short=True),
        o(BROWN, "#141210", "short", "turban", "#c8302a", "#222", "kurta", "#2a4a6a", "#2a4a6a", "#2a4a6a", "#2a4a6a",
          "trousers", "#ece6d6", "#5a3a1e"),
        o(DARK, "#141210", "long", None, "#000", "#000", "sari", "#2a6a5a", "#e8c040", "#2a6a5a", "#2a6a5a",
          "longskirt", "#2a6a5a", "#5a3a1e", short=True),
    ],
}


# ---- native peoples (AI tribes): three outfits each, from 1850-1880 photographs and museum dress
RED_BROWN, COPPER = "#b07a52", "#9a6440"
BUCK, BUCK2, HIDE = "#b8925e", "#9a7448", "#7a5a3a"
NATIVE = {
    "plains": [o(RED_BROWN, "#141210", "long", "feather", "#c8302a", "#f0ece0", "smock", BUCK, BUCK, BUCK, BUCK, "trousers", BUCK2, "#7a5a3a"),
               o(RED_BROWN, "#141210", "long", None, "#000", "#000", "smock", BUCK, "#3a6aa8", BUCK, BUCK, "longskirt", BUCK, "#7a5a3a"),
               o(RED_BROWN, "#141210", "long", "feather", "#2a4a8a", "#f0ece0", "coat", "#8a2a2a", "#e8e0c8", "#222", "#8a2a2a", "trousers", BUCK2, "#7a5a3a")],
    "woodland": [o(RED_BROWN, "#141210", "long", "feather", "#2a6a3a", "#e8e0c8", "smock", HIDE, "#c8302a", HIDE, HIDE, "trousers", "#2a3a4a", "#7a5a3a"),
                 o(RED_BROWN, "#141210", "long", None, "#000", "#000", "bodice", "#2a3a5a", "#c8302a", "#2a3a5a", "#2a3a5a", "longskirt", "#2a3a5a", "#7a5a3a"),
                 o(RED_BROWN, "#141210", "short", "headscarf", "#c8302a", "#222", "workshirt", "#c8b89a", "#c8b89a", "#c8b89a", "#c8b89a", "trousers", HIDE, "#7a5a3a")],
    "northwest": [o(COPPER, "#141210", "long", "kasa", "#a8885a", "#6a4a2a", "coat", "#1a2030", "#c8302a", "#c8302a", "#1a2030", "robe", "#1a2030", "#3a2a1c"),
                  o(COPPER, "#141210", "long", None, "#000", "#000", "changshan", "#a88a5a", "#c8302a", "#a88a5a", "#a88a5a", "robe", "#a88a5a", "#3a2a1c"),
                  o(COPPER, "#141210", "long", None, "#000", "#000", "workshirt", "#c8b89a", "#c8b89a", "#c8b89a", "#c8b89a", "trousers", "#3a3a3a", "#3a2a1c")],
    "pueblo": [o(COPPER, "#141210", "bun", "headscarf", "#c8302a", "#222", "workshirt", "#ece6d6", "#ece6d6", "#ece6d6", "#ece6d6", "trousers", "#ece6d6", "#8a5a3a"),
               o(COPPER, "#141210", "bun", None, "#000", "#000", "sari", "#1a1a1a", "#c8302a", "#1a1a1a", "#1a1a1a", "skirt", "#1a1a1a", "#ece6d6", short=True),
               o(COPPER, "#141210", "short", "headscarf", "#2a6a8a", "#222", "kurta", "#8a2a2a", "#8a2a2a", "#8a2a2a", "#8a2a2a", "trousers", "#ece6d6", "#8a5a3a")],
    "southeast": [o(COPPER, "#141210", "short", "turban", "#c8302a", "#222", "kurta", "#d8a83a", "#c8302a", "#2a4a8a", "#d8a83a", "trousers", "#3a3a5a", "#5a3a1e"),
                  o(COPPER, "#141210", "bun", None, "#000", "#000", "bodice", "#2a6a8a", "#c8302a", "#2a6a8a", "#2a6a8a", "longskirt", "#c8302a", "#5a3a1e"),
                  o(COPPER, "#141210", "short", "turban", "#2a6a3a", "#222", "kurta", "#c8302a", "#d8a83a", "#c8302a", "#c8302a", "trousers", "#3a3a5a", "#5a3a1e")],
    "arctic": [o(MID, "#141210", "short", "hood", "#e0d8c4", "#f4f0e6", "smock", "#c8b08a", "#c8b08a", "#c8b08a", "#c8b08a", "boots", "#8a6a4a", "#5a4030"),
               o(MID, "#141210", "bun", "hood", "#a88a62", "#f4f0e6", "smock", "#a88a62", "#a88a62", "#a88a62", "#a88a62", "boots", "#6a5038", "#5a4030"),
               o(MID, "#141210", "short", "hood", "#5a4a3a", "#d8d0c0", "smock", "#5a4a3a", "#5a4a3a", "#5a4a3a", "#5a4a3a", "boots", "#3a3028", "#2a2018")],
    "zulu": [o(DARK, "#100c0a", "short", "feather", "#1a1a1a", "#f0ece0", "bare", DARK, "#e8e0c8", "#5a3a22", DARK, "skirt", "#5a3a22", DARK),
             o(DARK, "#100c0a", "short", None, "#000", "#000", "bare", DARK, "#c8302a", "#7a5a3a", DARK, "skirt", "#7a5a3a", DARK),
             o(DARK, "#100c0a", "bun", "kasa", "#c8302a", "#7a2a1a", "bare", DARK, "#3a6aa8", "#3a2a1a", DARK, "longskirt", "#3a2a1a", DARK)],
    "maasai": [o(DARK, "#100c0a", "short", None, "#000", "#000", "sari", "#c8302a", "#2a4a8a", "#c8302a", DARK, "robe", "#c8302a", "#5a3a1e", short=True),
               o(DARK, "#100c0a", "short", "kerchief", "#e8e0c8", "#222", "sari", "#a82a2a", "#e8e0c8", "#a82a2a", DARK, "robe", "#a82a2a", "#5a3a1e", short=True),
               o(DARK, "#100c0a", "short", None, "#000", "#000", "bare", DARK, "#2a6aa8", "#c8302a", DARK, "robe", "#c8302a", "#5a3a1e")],
    "maori": [o(BROWN, "#141210", "bun", "feather", "#1a1a1a", "#f0ece0", "smock", "#c8b48a", "#c8b48a", "#c8b48a", "#c8b48a", "skirt", "#8a6a3a", BROWN),
              o(BROWN, "#141210", "long", None, "#000", "#000", "bodice", "#3a3a3a", "#c8b48a", "#3a3a3a", "#3a3a3a", "longskirt", "#3a3a3a", "#3a2a1c"),
              o(BROWN, "#141210", "short", None, "#000", "#000", "bare", BROWN, "#2a8a6a", "#8a6a3a", BROWN, "skirt", "#8a6a3a", BROWN)],
    "amazon": [o(COPPER, "#100c0a", "long", "feather", "#d8a83a", "#c8302a", "bare", COPPER, "#e8e0c8", "#c8302a", COPPER, "skirt", "#c8302a", COPPER),
               o(COPPER, "#100c0a", "long", None, "#000", "#000", "bare", COPPER, "#d8a83a", "#5a3a22", COPPER, "skirt", "#5a3a22", COPPER),
               o(COPPER, "#100c0a", "short", "feather", "#2a8a4a", "#d8a83a", "bare", COPPER, "#e8e0c8", "#7a5a3a", COPPER, "skirt", "#7a5a3a", COPPER)],
    "mapuche": [o(COPPER, "#141210", "long", "headscarf", "#c8302a", "#222", "smock", "#2a2a3a", "#c8302a", "#2a2a3a", "#2a2a3a", "trousers", "#3a3a3a", "#3a2a1c"),
                o(COPPER, "#141210", "long", None, "#000", "#000", "sari", "#1a1a2a", "#c8c8d0", "#1a1a2a", "#1a1a2a", "longskirt", "#1a1a2a", "#3a2a1c"),
                o(COPPER, "#141210", "short", "headscarf", "#2a4a8a", "#222", "smock", "#8a6a3a", "#e8e0c8", "#8a6a3a", "#8a6a3a", "trousers", "#3a3a3a", "#3a2a1c")],
    "polynesian": [o(BROWN, "#141210", "short", None, "#000", "#000", "bare", BROWN, "#e8e0c8", "#c8a878", BROWN, "skirt", "#c8a878", BROWN),
                   o(BROWN, "#141210", "long", "kerchief", "#c8302a", "#222", "dress", "#e8e0c8", "#c8302a", "#e8e0c8", BROWN, "skirt", "#c8a878", BROWN),
                   o(BROWN, "#141210", "short", None, "#000", "#000", "bare", BROWN, "#d8a83a", "#5a3a22", BROWN, "skirt", "#5a3a22", BROWN)],
    "sami": [o(FAIR, "#5a3a22", "short", "fez", "#2a4aa8", "#c8302a", "kurta", "#2a4aa8", "#c8302a", "#d8a83a", "#2a4aa8", "boots", "#3a3a5a", "#6a5038"),
             o(FAIR, "#7a4a22", "bun", "bonnet", "#c8302a", "#d8a83a", "kurta", "#2a4aa8", "#c8302a", "#d8a83a", "#2a4aa8", "longskirt", "#2a4aa8", "#6a5038"),
             o(FAIR, "#3a2a1e", "short", "papakha", "#e0d8c4", "#c8302a", "smock", "#c8b08a", "#c8b08a", "#c8b08a", "#c8b08a", "boots", "#3a3a5a", "#6a5038")],
    "mongol": [o(MID, "#141210", "queue", "papakha", "#8a5a2a", "#c8302a", "changshan", "#2a4a8a", "#d8a83a", "#2a4a8a", "#2a4a8a", "boots", "#2a4a8a", "#3a2a1c"),
               o(MID, "#141210", "bun", "papakha", "#5a3a22", "#c8302a", "changshan", "#8a2a3a", "#d8a83a", "#8a2a3a", "#8a2a3a", "boots", "#8a2a3a", "#3a2a1c"),
               o(MID, "#141210", "short", "fez", "#d8a83a", "#c8302a", "changshan", "#6a4a2a", "#e8e0c8", "#6a4a2a", "#6a4a2a", "boots", "#6a4a2a", "#3a2a1c")],
    "desert": [o(OLIVE, "#141210", "short", "headscarf", "#ece6d6", "#222", "kurta", "#ece6d6", "#ece6d6", "#ece6d6", "#ece6d6", "robe", "#ece6d6", "#8a5a3a"),
               o(OLIVE, "#141210", "long", "headscarf", "#1a1a2a", "#222", "kurta", "#1a1a2a", "#1a1a2a", "#1a1a2a", "#1a1a2a", "robe", "#1a1a2a", "#8a5a3a"),
               o(BROWN, "#141210", "short", "turban", "#2a3a6a", "#222", "kurta", "#2a3a6a", "#2a3a6a", "#2a3a6a", "#2a3a6a", "robe", "#2a3a6a", "#8a5a3a")],
    "ainu": [o(MID, "#141210", "long", "hachimaki", "#2a2a3a", "#2a2a3a", "kimono", "#a8906a", "#1a1a2a", "#1a1a2a", "#a8906a", "robe", "#a8906a", "#5a4030"),
             o(MID, "#141210", "long", "kerchief", "#2a2a3a", "#222", "kimono", "#2a2a3a", "#e8e0c8", "#e8e0c8", "#2a2a3a", "robe", "#2a2a3a", "#5a4030"),
             o(MID, "#141210", "long", None, "#000", "#000", "kimono", "#8a7a5a", "#2a3a5a", "#2a3a5a", "#8a7a5a", "robe", "#8a7a5a", "#5a4030")],
    "dayak": [o(MID, "#141210", "short", "feather", "#1a1a1a", "#f0ece0", "bare", MID, "#d8a83a", "#c8302a", MID, "skirt", "#c8302a", MID),
              o(MID, "#141210", "long", None, "#000", "#000", "bodice", "#1a1a1a", "#d8a83a", "#1a1a1a", MID, "skirt", "#1a1a1a", MID),
              o(MID, "#141210", "short", "kasa", "#c8a868", "#6a4a2a", "bare", MID, "#e8e0c8", "#3a3a5a", MID, "skirt", "#3a3a5a", MID)],
    # the hill and forest peoples of India (Bhil, Gond, Santal, Naga...): dhoti and turban, bare chest, the sari
    "indian": [o(DARK, "#141210", "short", "turban", "#e8d8b0", "#222", "bare", DARK, "#c8302a", "#e8e0c8", DARK, "skirt", "#e8e0c8", DARK),
               o(BROWN, "#141210", "long", None, "#000", "#000", "sari", "#2a6a3a", "#e8c040", "#2a6a3a", BROWN, "longskirt", "#2a6a3a", "#5a3a1e", short=True),
               o(BROWN, "#141210", "short", "headscarf", "#c8302a", "#222", "bare", BROWN, "#e8c040", "#7a5a3a", BROWN, "skirt", "#d8c8a0", BROWN)],
    # the native states (2026-12-13): the princely states' sowars and courtiers, the Islamic states, Qing and Joseon,
    # the Japanese domains, the indigenous pueblos of Latin America
    "princely": [o(BROWN, "#141210", "short", "turban", "#e8c040", "#222", "kurta", "#c8302a", "#e8c040", "#c8302a", "#c8302a", "trousers", "#ece6d6", "#5a3a1e"),
                 o(BROWN, "#141210", "long", None, "#000", "#000", "sari", "#8a2a6a", "#e8c040", "#8a2a6a", "#8a2a6a", "longskirt", "#8a2a6a", "#5a3a1e", short=True),
                 o(BROWN, "#141210", "short", "turban", "#ece6d6", "#222", "coat", "#2a4a2a", "#e8c040", "#ece6d6", "#2a4a2a", "trousers", "#ece6d6", "#5a3a1e")],
    "islamic": [o(OLIVE, "#141210", "short", "fez", "#a8322c", "#1e1e22", "robe", "#ece6d6", "#2a4a6a", "#ece6d6", "#ece6d6", "robe", "#ece6d6", "#8a5a3a"),
                o(OLIVE, "#141210", "long", "headscarf", "#2a2a3a", "#222", "robe", "#2a2a3a", "#2a2a3a", "#2a2a3a", "#2a2a3a", "robe", "#2a2a3a", "#5a3a1e"),
                o(BROWN, "#141210", "short", "turban", "#ece6d6", "#222", "coat", "#6a4a2a", "#e8c040", "#6a4a2a", "#6a4a2a", "trousers", "#ece6d6", "#8a5a3a")],
    "sinic": [o(EAST, "#141210", "queue", "kasa", "#c8b070", "#8a6a3a", "changshan", "#2a3a5a", "#2a3a5a", "#2a3a5a", "#2a3a5a", "trousers", "#2a2a2e", "#2a2018"),
              o(EAST, "#141210", "bun", None, "#000", "#000", "changshan", "#6a8aa8", "#f4f0e6", "#6a8aa8", "#6a8aa8", "trousers", "#2a2a3a", "#3a2a1c"),
              o(EAST, "#141210", "queue", "fez", "#1e1e22", "#a8322c", "coat", "#a8322c", "#e8c040", "#1e1e22", "#a8322c", "trousers", "#1e1e22", "#1e1e22")],
    "daimyo": [o(EAST, "#141210", "bun", "hachimaki", "#f4f0e6", "#f4f0e6", "kimono", "#2e3440", "#d8d4c8", "#6a5a3a", "#2e3440", "hakama", "#4a4a5a", "#2e3440"),
               o(EAST, "#141210", "bun", None, "#000", "#000", "kimono", "#7a2a3a", "#f4f0e6", "#c8a838", "#7a2a3a", "robe", "#7a2a3a", "#7a2a3a"),
               o(EAST, "#141210", "short", "kasa", "#c8b070", "#8a6a3a", "happi", "#26355a", "#e8e4d8", "#a02a2a", "#26355a", "trousers", "#24262c", "#3a2a1c")],
    "latin": [o(COPPER, "#141210", "short", "kasa", "#d8c890", "#6a4a2a", "workshirt", "#ece6d6", "#ece6d6", "#ece6d6", "#ece6d6", "trousers", "#ece6d6", "#8a5a3a"),
              o(COPPER, "#141210", "long", "headscarf", "#2a4a8a", "#222", "bodice", "#c8302a", "#e8c040", "#c8302a", "#c8302a", "longskirt", "#1a1a2a", "#5a3a1e"),
              o(COPPER, "#141210", "short", "kasa", "#3a2a1c", "#c8302a", "smock", "#8a2a2a", "#2a6a3a", "#e8c040", "#8a2a2a", "trousers", "#3a3a3a", "#3a2a1c")],
    # the new native architecture's peoples
    "sahel": [o(DARK, "#100c0a", "short", "turban", "#2a3a8a", "#222", "robe", "#2a3a8a", "#ece6d6", "#2a3a8a", "#2a3a8a", "robe", "#2a3a8a", "#5a3a1e"),
              o(DARK, "#100c0a", "long", "headscarf", "#e8c040", "#222", "sari", "#c8642a", "#e8c040", "#c8642a", DARK, "longskirt", "#c8642a", "#5a3a1e", short=True),
              o(DARK, "#100c0a", "short", "turban", "#ece6d6", "#222", "robe", "#ece6d6", "#2a6a3a", "#ece6d6", "#ece6d6", "robe", "#ece6d6", "#5a3a1e")],
    "ethiopian": [o(BROWN, "#141210", "short", None, "#000", "#000", "robe", "#ece6d6", "#c8302a", "#ece6d6", "#ece6d6", "trousers", "#ece6d6", BROWN),
                  o(BROWN, "#141210", "long", "headscarf", "#ece6d6", "#222", "dress", "#ece6d6", "#2a6a3a", "#ece6d6", "#ece6d6", "longskirt", "#ece6d6", BROWN),
                  o(BROWN, "#141210", "short", "kerchief", "#c8302a", "#222", "coat", "#3a2a1c", "#ece6d6", "#c8302a", "#3a2a1c", "trousers", "#ece6d6", BROWN)],
    "persian": [o(OLIVE, "#141210", "short", "papakha", "#1a1a1a", "#1a1a1a", "coat", "#2a2a4a", "#ece6d6", "#8a2a2a", "#2a2a4a", "trousers", "#1a1a1a", "#3a2a1c"),
                o(OLIVE, "#141210", "long", "headscarf", "#1a1a1a", "#222", "robe", "#1a1a1a", "#1a1a1a", "#1a1a1a", "#1a1a1a", "robe", "#1a1a1a", "#3a2a1c"),
                o(OLIVE, "#141210", "short", "turban", "#ece6d6", "#222", "changshan", "#2a6a5a", "#c8302a", "#e8c040", "#2a6a5a", "boots", "#2a6a5a", "#3a2a1c")],
    "seasian": [o(MID, "#141210", "short", None, "#000", "#000", "workshirt", "#3a4a6a", "#3a4a6a", "#3a4a6a", "#3a4a6a", "skirt", "#8a2a5a", MID),
                o(MID, "#141210", "bun", None, "#000", "#000", "bodice", "#c8642a", "#e8c040", "#c8642a", MID, "longskirt", "#6a2a5a", MID),
                o(MID, "#141210", "short", "headscarf", "#e8c040", "#222", "kurta", "#ece6d6", "#ece6d6", "#ece6d6", "#ece6d6", "skirt", "#2a5a3a", MID)],
    "westafrican": [o(DARK, "#100c0a", "short", None, "#000", "#000", "sari", "#e8c040", "#2a6a3a", "#c8302a", DARK, "robe", "#e8c040", "#5a3a1e", short=True),
                    o(DARK, "#100c0a", "bun", "headscarf", "#2a4a8a", "#222", "sari", "#2a4a8a", "#e8c040", "#2a4a8a", DARK, "longskirt", "#2a4a8a", DARK, short=True),
                    o(DARK, "#100c0a", "short", None, "#000", "#000", "bare", DARK, "#c8302a", "#3a2a1c", DARK, "skirt", "#c8302a", DARK)],
}
for k, v in NATIVE.items():
    STYLES["native_" + k] = v

if __name__ == "__main__":
    for style, outfits in STYLES.items():
        for i, o in enumerate(outfits):
            outfit(len(style) * 31 + i, **o).save(f"{style}_{i}")
    print("skins written")

"""Generates citizen skins (64x64, standard player skin layout), four 1940s outfits per town style.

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


STYLES = {
    "low_countries": [
        # dock worker: navy wool cap, blue-grey workshirt, dark trousers
        dict(skin="#efc6a2", hair="#c8a060", hair_style="short", hat_kind="flatcap", hat_c="#26324a", hat_c2="#222",
             torso_kind="workshirt", t_main="#5a6e86", t_second="#5a6e86", t_third="#5a6e86", sleeve="#5a6e86", short=False,
             cuff=None, leg_kind="trousers", l_main="#2c3038", shoes="#2a2018"),
        # woman: white cap (headscarf), brown dress, apron colours
        dict(skin="#f4d0b0", hair="#d0a868", hair_style="long", hat_kind="headscarf", hat_c="#ece8dc", hat_c2="#222",
             torso_kind="dress", t_main="#6a4a32", t_second="#f0ece0", t_third="#ece8dc", sleeve="#6a4a32", short=False,
             cuff=None, leg_kind="skirt", l_main="#6a4a32", shoes="#2a2018"),
        # clerk: grey fedora, charcoal suit, orange tie
        dict(skin="#ecc19c", hair="#8a6a40", hair_style="short", hat_kind="fedora", hat_c="#5a5a5a", hat_c2="#151515",
             torso_kind="suit", t_main="#3c3e44", t_second="#e8e4d8", t_third="#c86a20", sleeve="#3c3e44", short=False,
             cuff=None, leg_kind="trousers", l_main="#3c3e44", shoes="#151210"),
        # factory man: brown overalls over a striped shirt
        dict(skin="#e0b090", hair="#4a3020", hair_style="short", hat_kind="flatcap", hat_c="#4a4036", hat_c2="#222",
             torso_kind="overalls", t_main="#6a5038", t_second="#d8d0c0", t_third="#4e3a28", sleeve="#d8d0c0", short=False,
             cuff=None, leg_kind="trousers", l_main="#6a5038", shoes="#201a16"),
    ],
    "french": [
        # worker: beret, blue work jacket (bleu de travail)
        dict(skin="#d9a982", hair="#22180f", hair_style="short", hat_kind="beret", hat_c="#1e1e24", hat_c2="#222",
             torso_kind="workshirt", t_main="#2f4f86", t_second="#2f4f86", t_third="#2f4f86", sleeve="#2f4f86", short=False,
             cuff=None, leg_kind="trousers", l_main="#2a467a", shoes="#1c1814"),
        # woman: wine-red dress, dark hair
        dict(skin="#f0c8a4", hair="#2a1a12", hair_style="long", hat_kind=None, hat_c="#000", hat_c2="#000",
             torso_kind="dress", t_main="#7a2a36", t_second="#f0ece0", t_third="#2a2a2a", sleeve="#7a2a36", short=True,
             cuff=None, leg_kind="skirt", l_main="#7a2a36", shoes="#2a1a12"),
        # gentleman: black fedora, long camel overcoat
        dict(skin="#ecc19c", hair="#3a2a1e", hair_style="short", hat_kind="fedora", hat_c="#222226", hat_c2="#5a1a1a",
             torso_kind="coat", t_main="#a08560", t_second="#e8e4d8", t_third="#222", sleeve="#a08560", short=False,
             cuff=None, leg_kind="trousers", l_main="#4a4038", shoes="#151210"),
        # baker / shop assistant: white shirt, black waistcoat look (suit), beret
        dict(skin="#e8bb94", hair="#5a3a22", hair_style="short", hat_kind="beret", hat_c="#3a2f2a", hat_c2="#222",
             torso_kind="suit", t_main="#26262a", t_second="#f4f0e6", t_third="#26262a", sleeve="#f0ece4", short=False,
             cuff=None, leg_kind="trousers", l_main="#3a3c40", shoes="#151210"),
    ],
    "central_european": [
        # factory man: tweed flat cap, brown jacket, shirt and tie, grey trousers
        dict(skin="#e8bb94", hair="#4a3020", hair_style="short", hat_kind="flatcap", hat_c="#6b6458", hat_c2="#222",
             torso_kind="suit", t_main="#5a4632", t_second="#e8e4d8", t_third="#6a2020", sleeve="#5a4632", short=False,
             cuff=None, leg_kind="trousers", l_main="#55585c", shoes="#201a16"),
        # woman: red headscarf, blue dress with belt
        dict(skin="#f0c8a4", hair="#7a4a22", hair_style="long", hat_kind="headscarf", hat_c="#a8322c", hat_c2="#222",
             torso_kind="dress", t_main="#3e5a8a", t_second="#f0ece0", t_third="#2a2a2a", sleeve="#3e5a8a", short=True,
             cuff=None, leg_kind="skirt", l_main="#3e5a8a", shoes="#3a2a1c"),
        # rail/postal worker: grey-green tunic and field cap
        dict(skin="#e6c09a", hair="#3a2a1a", hair_style="short", hat_kind="fieldcap", hat_c="#4e5a4a", hat_c2="#222",
             torso_kind="tunic", t_main="#5a6650", t_second="#5a6650", t_third="#5a6650", sleeve="#5a6650", short=False,
             cuff=None, leg_kind="trousers", l_main="#3e463a", shoes="#1c1814"),
        # clerk: fedora and dark grey overcoat
        dict(skin="#ecc19c", hair="#3a2a1e", hair_style="short", hat_kind="fedora", hat_c="#3a3630", hat_c2="#151515",
             torso_kind="coat", t_main="#45474a", t_second="#e8e4d8", t_third="#222", sleeve="#45474a", short=False,
             cuff=None, leg_kind="trousers", l_main="#3a3c40", shoes="#151210"),
    ],
    "mediterranean": [
        # labourer: white shirt with rolled sleeves, braces look (overalls), dark trousers
        dict(skin="#c8946a", hair="#1a1410", hair_style="short", hat_kind="flatcap", hat_c="#5a5048", hat_c2="#222",
             torso_kind="overalls", t_main="#3a3a3e", t_second="#f0ece4", t_third="#3a3a3e", sleeve="#f0ece4", short=True,
             cuff=None, leg_kind="trousers", l_main="#3a3a3e", shoes="#2a1c14"),
        # woman: black headscarf, black dress (widow's black / southern village)
        dict(skin="#d4a078", hair="#1a1410", hair_style="bun", hat_kind="headscarf", hat_c="#1e1c1c", hat_c2="#222",
             torso_kind="dress", t_main="#262428", t_second="#e8e4d8", t_third="#262428", sleeve="#262428", short=False,
             cuff=None, leg_kind="skirt", l_main="#262428", shoes="#1a1410"),
        # young woman: yellow summer dress
        dict(skin="#d8a880", hair="#3a2414", hair_style="long", hat_kind=None, hat_c="#000", hat_c2="#000",
             torso_kind="dress", t_main="#d0a838", t_second="#f4f0e6", t_third="#6a4a20", sleeve="#d0a838", short=True,
             cuff=None, leg_kind="skirt", l_main="#d0a838", shoes="#5a3a1e"),
        # gentleman: straw-coloured fedora, cream linen suit
        dict(skin="#d0a07a", hair="#1a1410", hair_style="short", hat_kind="fedora", hat_c="#d8c890", hat_c2="#3a2a1a",
             torso_kind="suit", t_main="#e0d6bc", t_second="#f4f0e6", t_third="#4a3a6a", sleeve="#e0d6bc", short=False,
             cuff=None, leg_kind="trousers", l_main="#d0c6ac", shoes="#5a3a1e"),
    ],
    "anglo_american": [
        # businessman: brown fedora, tan suit, red tie
        dict(skin="#efc4a0", hair="#5a3a22", hair_style="short", hat_kind="fedora", hat_c="#6a4a30", hat_c2="#2a1a10",
             torso_kind="suit", t_main="#a8926a", t_second="#f4f0e6", t_third="#a02a2a", sleeve="#a8926a", short=False,
             cuff=None, leg_kind="trousers", l_main="#8e7a58", shoes="#3a2416"),
        # woman: curled hair, green dress
        dict(skin="#f2cba8", hair="#a0602a", hair_style="long", hat_kind=None, hat_c="#000", hat_c2="#000",
             torso_kind="dress", t_main="#3f7a52", t_second="#f4f0e6", t_third="#2a2a2a", sleeve="#3f7a52", short=True,
             cuff=None, leg_kind="skirt", l_main="#3f7a52", shoes="#5a1e1e"),
        # factory worker: denim overalls over a red plaid shirt, cap
        dict(skin="#c99a70", hair="#2a1c12", hair_style="short", hat_kind="flatcap", hat_c="#3a4a6a", hat_c2="#222",
             torso_kind="overalls", t_main="#3a5a8a", t_second="#b03a30", t_third="#2c4466", sleeve="#b03a30", short=False,
             cuff="#8a2a22", leg_kind="trousers", l_main="#3a5a8a", shoes="#2a2018"),
        # war worker: red polka-dot bandana, blue work shirt, trousers
        dict(skin="#f0c6a2", hair="#3a2414", hair_style="bun", hat_kind="bandana", hat_c="#c0302a", hat_c2="#f4f0e6",
             torso_kind="workshirt", t_main="#4a6a9a", t_second="#4a6a9a", t_third="#4a6a9a", sleeve="#4a6a9a", short=True,
             cuff=None, leg_kind="trousers", l_main="#2e3e5a", shoes="#2a2018"),
    ],
    "east_asian": [
        # man in khaki national-uniform tunic, field cap, puttees
        dict(skin="#e6bf94", hair="#141210", hair_style="short", hat_kind="fieldcap", hat_c="#7a7048", hat_c2="#222",
             torso_kind="tunic", t_main="#857a50", t_second="#857a50", t_third="#857a50", sleeve="#857a50", short=False,
             cuff=None, leg_kind="puttees", l_main="#7a7048", shoes="#2a2018", l_third="#9a8e60"),
        # woman: light kimono top, indigo monpe trousers, hair bun
        dict(skin="#f0cfaa", hair="#141210", hair_style="bun", hat_kind=None, hat_c="#000", hat_c2="#000",
             torso_kind="kimono", t_main="#c9b48a", t_second="#f4f0e6", t_third="#6a3a4a", sleeve="#c9b48a", short=False,
             cuff=None, leg_kind="monpe", l_main="#2e3a5e", shoes="#3a2a1c", l_third="#c8ccd8"),
        # man in dark kimono with obi and white tabi
        dict(skin="#e2b88c", hair="#141210", hair_style="short", hat_kind=None, hat_c="#000", hat_c2="#000",
             torso_kind="kimono", t_main="#2e3440", t_second="#d8d4c8", t_third="#6a5a3a", sleeve="#2e3440", short=False,
             cuff=None, leg_kind="robe", l_main="#2e3440", shoes="#2e3440"),
        # worker: indigo happi coat, white headband, dark trousers
        dict(skin="#d6aa7e", hair="#141210", hair_style="short", hat_kind="hachimaki", hat_c="#f4f0e6", hat_c2="#f4f0e6",
             torso_kind="happi", t_main="#26355a", t_second="#e8e4d8", t_third="#a02a2a", sleeve="#26355a", short=False,
             cuff=None, leg_kind="trousers", l_main="#24262c", shoes="#3a2a1c"),
    ],
    "eastern_european": [
        # peasant worker: flat cap, embroidered white shirt (workshirt), dark trousers tucked into boots
        dict(skin="#efc6a2", hair="#7a5a30", hair_style="short", hat_kind="flatcap", hat_c="#3a3a3a", hat_c2="#222",
             torso_kind="workshirt", t_main="#ece6d6", t_second="#ece6d6", t_third="#a8322c", sleeve="#ece6d6", short=False,
             cuff="#a8322c", leg_kind="trousers", l_main="#2e2e30", shoes="#1a1612"),
        # woman: flowered red headscarf, dark green dress with white blouse
        dict(skin="#f2cba8", hair="#c8a060", hair_style="long", hat_kind="headscarf", hat_c="#b8302a", hat_c2="#222",
             torso_kind="dress", t_main="#2e5a3a", t_second="#f0ece0", t_third="#b8302a", sleeve="#f0ece0", short=False,
             cuff=None, leg_kind="skirt", l_main="#2e5a3a", shoes="#2a1c14"),
        # factory worker: grey-green quilted jacket and field cap
        dict(skin="#e8bb94", hair="#4a3420", hair_style="short", hat_kind="fieldcap", hat_c="#5a6048", hat_c2="#222",
             torso_kind="tunic", t_main="#5e6450", t_second="#5e6450", t_third="#5e6450", sleeve="#5e6450", short=False,
             cuff=None, leg_kind="trousers", l_main="#3a3c34", shoes="#1c1814"),
        # clerk: dark fedora, long grey overcoat
        dict(skin="#ecc19c", hair="#2a2016", hair_style="short", hat_kind="fedora", hat_c="#2a2a2c", hat_c2="#151515",
             torso_kind="coat", t_main="#55575c", t_second="#e8e4d8", t_third="#222", sleeve="#55575c", short=False,
             cuff=None, leg_kind="trousers", l_main="#3a3c40", shoes="#151210"),
    ],
    "nordic": [
        # fisherman: navy knitted sweater, flat cap
        dict(skin="#f4d2b4", hair="#e0c890", hair_style="short", hat_kind="flatcap", hat_c="#26324a", hat_c2="#222",
             torso_kind="workshirt", t_main="#26344e", t_second="#26344e", t_third="#26344e", sleeve="#26344e", short=False,
             cuff="#e8e4d8", leg_kind="trousers", l_main="#3a3c40", shoes="#2a2018"),
        # woman: blonde, blue dress with white apron
        dict(skin="#f6d8bc", hair="#ead29a", hair_style="long", hat_kind=None, hat_c="#000", hat_c2="#000",
             torso_kind="dress", t_main="#3a5a9a", t_second="#f4f0e6", t_third="#f4f0e6", sleeve="#3a5a9a", short=False,
             cuff=None, leg_kind="skirt", l_main="#3a5a9a", shoes="#2a2018"),
        # timber worker: red check shirt under overalls
        dict(skin="#efc6a2", hair="#c89a5a", hair_style="short", hat_kind="flatcap", hat_c="#5a4a3a", hat_c2="#222",
             torso_kind="overalls", t_main="#4a5a6a", t_second="#a8322c", t_third="#3a4a5a", sleeve="#a8322c", short=False,
             cuff=None, leg_kind="trousers", l_main="#4a5a6a", shoes="#2a2018"),
        # clerk: grey suit and fedora
        dict(skin="#f2cba8", hair="#d8b880", hair_style="short", hat_kind="fedora", hat_c="#4a4a4e", hat_c2="#151515",
             torso_kind="suit", t_main="#5a5c62", t_second="#f4f0e6", t_third="#26344e", sleeve="#5a5c62", short=False,
             cuff=None, leg_kind="trousers", l_main="#5a5c62", shoes="#151210"),
    ],
    "north_african": [
        # man in a long striped djellaba with a red fez
        dict(skin="#b8835a", hair="#1a1410", hair_style="short", hat_kind="beret", hat_c="#a02828", hat_c2="#1a1a1a",
             torso_kind="coat", t_main="#c8b89a", t_second="#e8e0cc", t_third="#6a5a40", sleeve="#c8b89a", short=False,
             cuff=None, leg_kind="robe", l_main="#c8b89a", shoes="#e0d8c0"),
        # woman: white headscarf, long blue-grey robe
        dict(skin="#c8946a", hair="#1a1410", hair_style="long", hat_kind="headscarf", hat_c="#f0ece0", hat_c2="#222",
             torso_kind="dress", t_main="#5a6a86", t_second="#f0ece0", t_third="#3a4a66", sleeve="#5a6a86", short=False,
             cuff=None, leg_kind="robe", l_main="#5a6a86", shoes="#6a4a2a"),
        # labourer: white head wrap, white shirt, wide brown trousers
        dict(skin="#a8764e", hair="#141210", hair_style="short", hat_kind="hachimaki", hat_c="#f0ece0", hat_c2="#f0ece0",
             torso_kind="workshirt", t_main="#e8e2d2", t_second="#e8e2d2", t_third="#e8e2d2", sleeve="#e8e2d2", short=True,
             cuff=None, leg_kind="trousers", l_main="#7a5a3a", shoes="#5a3a1e"),
        # merchant: fez and cream suit
        dict(skin="#c08c62", hair="#1a1410", hair_style="short", hat_kind="beret", hat_c="#9a2626", hat_c2="#1a1a1a",
             torso_kind="suit", t_main="#e0d6bc", t_second="#f4f0e6", t_third="#2a4a3a", sleeve="#e0d6bc", short=False,
             cuff=None, leg_kind="trousers", l_main="#d0c6ac", shoes="#5a3a1e"),
    ],
    "south_american": [
        # gaucho / farm hand: black hat, white shirt, red neckerchief (third), dark bombachas
        dict(skin="#c8946a", hair="#1a1410", hair_style="short", hat_kind="fedora", hat_c="#1e1c1c", hat_c2="#a8322c",
             torso_kind="workshirt", t_main="#ece6d6", t_second="#ece6d6", t_third="#a8322c", sleeve="#ece6d6", short=False,
             cuff=None, leg_kind="trousers", l_main="#2e2a26", shoes="#3a2416"),
        # woman: bright yellow dress, dark hair
        dict(skin="#d4a078", hair="#1a1410", hair_style="long", hat_kind=None, hat_c="#000", hat_c2="#000",
             torso_kind="dress", t_main="#d8b030", t_second="#f4f0e6", t_third="#a8322c", sleeve="#d8b030", short=True,
             cuff=None, leg_kind="skirt", l_main="#d8b030", shoes="#5a3a1e"),
        # port worker: blue overalls, cap
        dict(skin="#a87a52", hair="#141210", hair_style="short", hat_kind="flatcap", hat_c="#3a4a6a", hat_c2="#222",
             torso_kind="overalls", t_main="#3a5a8a", t_second="#e8e2d2", t_third="#2c4466", sleeve="#e8e2d2", short=True,
             cuff=None, leg_kind="trousers", l_main="#3a5a8a", shoes="#2a2018"),
        # gentleman: straw fedora, white linen suit
        dict(skin="#d8a880", hair="#2a1c12", hair_style="short", hat_kind="fedora", hat_c="#d8c890", hat_c2="#2a2a2a",
             torso_kind="suit", t_main="#ece6d6", t_second="#f4f0e6", t_third="#2a3a6a", sleeve="#ece6d6", short=False,
             cuff=None, leg_kind="trousers", l_main="#e0dacb", shoes="#3a2416"),
    ],
}

if __name__ == "__main__":
    for style, outfits in STYLES.items():
        for i, o in enumerate(outfits):
            outfit(len(style) * 31 + i, **o).save(f"{style}_{i}")
    print("skins written")

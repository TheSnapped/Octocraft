"""Generates soldier skins (64x64 player layout): an 1850-1880 line-infantry uniform per culture, three faces each, with the
steel helmet (or field cap) of that army, webbing and boots or puttees.

    python tools/gen_soldier_skins.py

Writes src/main/resources/assets/octocraft/textures/entity/soldier/<culture>_<n>.png (n = 0..2).
"""
import os

import gen_skins as g
from gen_skins import Skin, rgb, shade, head, arms, legs

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "textures", "entity", "soldier")

# culture -> 1850-1880 line infantry: coat, trousers, facings (collar and cuffs), belts (white buff or black leather),
# headgear (a 3D model in gen_soldier_gear.py; "helmet"/"head2" are its colours), legs. From period photographs and
# uniform plates of the Crimean, American Civil, Austro-Prussian, Franco-Prussian, Russo-Turkish, Paraguayan and
# Boshin wars and the Indian Mutiny.
def U(coat, trousers, facing, web, shape, helmet, head2, leg, stripe=None, buttons="#c8a850"):
    return dict(cloth=coat, trousers=trousers, collar=facing, web=web, shape=shape, helmet=helmet, head2=head2,
                leg=leg, stripe=stripe, buttons=buttons)


UNIFORMS = {
    "british": U("#b0222a", "#22253a", "#2a3a7a", "#e8e4d8", "shako", "#1e2238", "#c8a850", "shoes", stripe="#b0222a"),
    "american": U("#262c4a", "#7c98b8", "#262c4a", "#1c1a18", "kepi", "#262c4a", "#262c4a", "shoes"),
    "french": U("#23284a", "#b02a2a", "#b02a2a", "#1c1a18", "kepi", "#b02a2a", "#23284a", "gaiters"),
    "german": U("#1e2a4a", "#26262c", "#b02a2a", "#1c1a18", "pickelhaube", "#1a1a1a", "#c8a850", "boots",
                stripe="#b02a2a"),
    "austrian": U("#e6e2d4", "#8aa8c8", "#a82a2a", "#1c1a18", "shako", "#1a1a1a", "#c8a850", "shoes"),
    "italian": U("#262c4a", "#7c8898", "#b02a2a", "#1c1a18", "kepi", "#262c4a", "#262c4a", "shoes", buttons="#d8d8d0"),
    "spanish": U("#262c4a", "#b02a2a", "#b02a2a", "#1c1a18", "kepi", "#262c4a", "#b02a2a", "gaiters"),
    "russian": U("#2a3a2c", "#2a3a2c", "#b02a2a", "#d8d4c4", "cap", "#2a3a2c", "#b02a2a", "boots"),
    "swedish": U("#232a44", "#6a7a8a", "#c8a838", "#e8e4d8", "shako", "#1a1a1a", "#c8a850", "shoes", buttons="#e0e0d8"),
    "dutch": U("#20253a", "#20253a", "#b02a2a", "#e8e4d8", "shako", "#1a1a1a", "#c8a850", "shoes"),
    "ottoman": U("#1e2440", "#1e2440", "#b02a2a", "#1c1a18", "fez", "#a82424", "#1a1a1a", "gaiters"),
    "south_american": U("#262c4a", "#e8e4d8", "#c8a838", "#1c1a18", "kepi", "#262c4a", "#c8a838", "shoes"),
    "japanese": U("#1c1e2a", "#1c1e2a", "#c8a838", "#1c1a18", "kepi", "#1c1e2a", "#c8a838", "boots", stripe="#c8a838"),
    "chinese": U("#a82a2a", "#1e2440", "#1e2440", "#4a3420", "kasa", "#c8b070", "#a82a2a", "cloth"),
    "indian": U("#b0222a", "#e8e4d8", "#e8c040", "#e8e4d8", "turban", "#e8e4d8", "#2a3a7a", "shoes"),
}

FACES = [("#e8b890", "#3a2a1a"), ("#d8a070", "#1e1610"), ("#f0c8a8", "#8a6a3a")]
EAST_ASIAN_FACES = [("#e0b888", "#141010"), ("#d8ac7c", "#141010"), ("#e8c098", "#1e1814")]
NORTH_AFRICAN_FACES = [("#b07850", "#141010"), ("#c08860", "#1e1610"), ("#e0b088", "#3a2a1a")]
SOUTH_ASIAN_FACES = [("#9a6a44", "#141010"), ("#8a5a38", "#141010"), ("#a8764e", "#1e1610")]
LATIN_FACES = [("#c8946a", "#141010"), ("#e0b088", "#3a2a1a"), ("#a8764e", "#141010")]
FACES_FOR = {"japanese": EAST_ASIAN_FACES, "chinese": EAST_ASIAN_FACES, "ottoman": NORTH_AFRICAN_FACES,
             "indian": SOUTH_ASIAN_FACES, "south_american": LATIN_FACES}


def helmet(s, shape, colour):
    a = rgb(colour)
    hi, lo = shade(a, 1.12), shade(a, 0.78)

    def f(face, x, y, w, h):
        if face == "top":
            # a dome: lighter in the middle
            return hi if 2 <= x <= 5 and 2 <= y <= 5 else a
        if face == "bottom":
            return None
        if shape == "fieldcap":                                       # soft cap with a star and a sun flap at the back
            if face == "front":
                if y == 1 and x in (3, 4):
                    return (200, 170, 60, 255)
                return a if y <= 1 else (lo if y == 2 else None)
            if face == "back":
                return a if y <= 5 else None
            return a if y <= 2 or (face in ("left", "right") and x >= 4 and y <= 5) else None
        if shape == "brodie":                                         # the flat "soup bowl": a wide rim, shallow
            return (lo if y == 2 else a) if y <= 2 else None
        if shape == "adrian":                                         # crested, with front and back peaks
            if face == "front":
                return (lo if y == 2 else a) if y <= 2 else None
            return a if y <= 2 else None
        if shape == "stahlhelm":                                      # flared over the ears and the neck
            if face == "front":
                return (lo if y == 2 else a) if y <= 2 else None
            if face in ("left", "right"):
                return (lo if y == 4 else a) if y <= 4 else None
            return (lo if y == 5 else a) if y <= 5 else None
        if shape == "ssh":                                            # deep, rounded, a small brim
            if face == "front":
                return (lo if y == 2 else a) if y <= 2 else None
            return (lo if y == 3 else a) if y <= 3 else None
        if shape == "m33":                                            # deep with a short brim
            if face == "front":
                return (lo if y == 2 else a) if y <= 2 else None
            return a if y <= 3 else None
        return None

    s.paint("head", f, overlay=True)


def uniform(s, u):
    """a single-breasted tunic or coatee: a button row, facing-coloured collar and cuffs, the waist belt"""
    m, web, collar, btn = rgb(u["cloth"]), rgb(u["web"]), rgb(u["collar"]), rgb(u["buttons"])

    def body(face, x, y, w, h):
        if face in ("top", "bottom"):
            return m
        if face == "front":
            if y == 0:
                return collar
            if y == 7:
                return rgb("#b0a070") if x in (3, 4) else web          # the waist belt and its plate
            if x == 4 and y in (2, 4, 6, 9):
                return btn
            if x == 3 and y >= 1:
                return shade(m, 0.85)                                  # the front edge
            if y >= 10:
                return shade(m, 0.9)                                   # skirts
            return m
        if face == "back":
            if y == 7:
                return web
            if y >= 9 and x in (3, 4):
                return shade(m, 0.8)                                   # the skirt vent
            return m
        if face in ("left", "right") and y == 0:
            return collar
        return web if y == 7 else m

    s.paint("body", body)


def arms_for(s, u, skin):
    m, cuff, sk = rgb(u["cloth"]), rgb(u["collar"]), rgb(skin)

    def f(face, x, y, w, h):
        if face == "top":
            return shade(m, 1.05)
        if face == "bottom" or y >= 10:
            return sk
        if y in (8, 9):
            return cuff
        return m

    s.paint("rarm", f)
    s.paint("larm", f)


def legs_for(s, u, skin):
    kind = u["leg"]
    m = rgb(u["trousers"])
    stripe = rgb(u["stripe"]) if u.get("stripe") else None
    boot = rgb("#1e1a16")

    def f(face, x, y, w, h):
        if face == "top":
            return m
        if face == "bottom":
            return boot
        if kind == "boots":                                            # trousers into high boots
            return boot if y >= 7 else m
        if kind == "gaiters":                                          # white canvas or leather gaiters over shoes
            if y >= 11:
                return boot
            if y >= 8:
                return rgb("#e8e4d8") if u["web"] != "#1c1a18" or face != "front" or x != 1 else rgb("#d0ccc0")
        if kind == "cloth":                                            # Chinese cloth boots with white soles
            if y == 11:
                return rgb("#e8e4d8")
            if y >= 8:
                return rgb("#1e1e22")
        if y >= 11:
            return boot
        if stripe and face in ("left", "right") and x == 1:
            return stripe                                              # the trouser stripe
        return m

    s.paint("rleg", f)
    s.paint("lleg", f)


def main():
    os.makedirs(OUT, exist_ok=True)
    for culture, u in UNIFORMS.items():
        faces = FACES_FOR.get(culture, FACES)
        for n, (skin, hair) in enumerate(faces):
            s = Skin(hash((culture, n)) & 0xFFFF)
            head(s, skin, hair, "short")
            # the helmet is a 3D model now (tools/blender_gear.py), drawn over the bare head; helmet() is kept for
            # the painted look should it ever be wanted again
            uniform(s, u)
            arms_for(s, u, skin)
            legs_for(s, u, skin)
            g.png(os.path.join(OUT, f"{culture}_{n}.png"), s.px)
    print("soldier skins:", len(UNIFORMS) * 3)


if __name__ == "__main__":
    main()

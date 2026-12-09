"""Generates soldier skins (64x64 player layout): a 1940s field uniform per culture, three faces each, with the
steel helmet (or field cap) of that army, webbing and boots or puttees.

    python tools/gen_soldier_skins.py

Writes src/main/resources/assets/octocraft/textures/entity/soldier/<culture>_<n>.png (n = 0..2).
"""
import os

import gen_skins as g
from gen_skins import Skin, rgb, shade, head, arms, legs

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "textures", "entity", "soldier")

# culture -> uniform, helmet, helmet shape, legs (boots/puttees), webbing, collar
UNIFORMS = {
    "central_european": dict(cloth="#5d6350", helmet="#4c5244", shape="stahlhelm", leg="boots", web="#2a2620", collar="#3e4a3a"),
    "anglo_american": dict(cloth="#6e6240", helmet="#4b5135", shape="brodie", leg="gaiters", web="#9a8a5a", collar="#6e6240"),
    "eastern_european": dict(cloth="#7c7452", helmet="#4a5a3a", shape="ssh", leg="boots", web="#4a3a26", collar="#8a2a2a"),
    "french": dict(cloth="#8a7d55", helmet="#5a5f48", shape="adrian", leg="puttees", web="#3a2e20", collar="#2a3a6a"),
    "low_countries": dict(cloth="#6b6d55", helmet="#55584a", shape="adrian", leg="puttees", web="#3a2e20", collar="#6b6d55"),
    "mediterranean": dict(cloth="#7b7a5c", helmet="#5f6248", shape="m33", leg="puttees", web="#4a3a26", collar="#7b7a5c"),
    "east_asian": dict(cloth="#8a7a4a", helmet="#6a6440", shape="fieldcap", leg="puttees", web="#4a3a26", collar="#8a7a4a"),
    "nordic": dict(cloth="#6c6e66", helmet="#585a52", shape="stahlhelm", leg="boots", web="#2a2620", collar="#6c6e66"),
    "north_african": dict(cloth="#b09a6a", helmet="#a08a5a", shape="brodie", leg="puttees", web="#7a6440", collar="#b09a6a"),
    "south_american": dict(cloth="#5f6a45", helmet="#4e5838", shape="m33", leg="gaiters", web="#4a3a26", collar="#5f6a45"),
}

FACES = [("#e8b890", "#3a2a1a"), ("#d8a070", "#1e1610"), ("#f0c8a8", "#8a6a3a")]
EAST_ASIAN_FACES = [("#e0b888", "#141010"), ("#d8ac7c", "#141010"), ("#e8c098", "#1e1814")]
NORTH_AFRICAN_FACES = [("#b07850", "#141010"), ("#c08860", "#1e1610"), ("#e0b088", "#3a2a1a")]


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
    m, web, collar = rgb(u["cloth"]), rgb(u["web"]), rgb(u["collar"])
    brass = (176, 150, 80, 255)

    def body(face, x, y, w, h):
        if face in ("top", "bottom"):
            return m
        if face == "front":
            if y == 0:
                return collar                                         # collar patch
            if y == 7:
                return brass if x in (3, 4) else web                  # belt and buckle
            if (x == 1 or x == 6) and y <= 6:
                return web                                            # Y-straps
            if y in (8, 9) and x in (1, 2, 5, 6):
                return shade(m, 0.85)                                 # pockets
            if x in (1, 2, 5, 6) and y in (2, 3):
                return shade(m, 0.85)
            if y == 8 and x in (0, 7):
                return shade(web, 1.2)                                # ammunition pouches
            return m
        if face == "back":
            if y == 7:
                return web
            if x in (2, 5) and y <= 6:
                return web                                            # straps crossing
            if 2 <= x <= 5 and 8 <= y <= 10:
                return shade(web, 0.9)                                # the bread bag / entrenching tool
            return m
        return web if y == 7 else m

    s.paint("body", body)


def legs_for(s, u, skin):
    kind = u["leg"]
    m = rgb(u["cloth"])
    boot = rgb("#221c16")
    puttee = shade(m, 0.92)
    gaiter = rgb("#a89868") if kind == "gaiters" else puttee

    def f(face, x, y, w, h):
        if face == "top":
            return m
        if face == "bottom":
            return boot
        if kind == "boots":                                           # jackboots to below the knee
            return boot if y >= 7 else m
        if kind == "gaiters":                                         # canvas leggings over ankle boots
            if y >= 11:
                return boot
            return gaiter if y >= 8 else m
        if y >= 11:
            return boot
        if y >= 7:                                                    # wrapped puttees
            return puttee if (x + y) % 2 else shade(puttee, 0.85)
        return m

    s.paint("rleg", f)
    s.paint("lleg", f)


def main():
    os.makedirs(OUT, exist_ok=True)
    for culture, u in UNIFORMS.items():
        faces = EAST_ASIAN_FACES if culture == "east_asian" else NORTH_AFRICAN_FACES if culture == "north_african" else FACES
        for n, (skin, hair) in enumerate(faces):
            s = Skin(hash((culture, n)) & 0xFFFF)
            head(s, skin, hair, "short")
            # the helmet is a 3D model now (tools/blender_gear.py), drawn over the bare head; helmet() is kept for
            # the painted look should it ever be wanted again
            uniform(s, u)
            arms(s, u["cloth"], skin, False, None)
            legs_for(s, u, skin)
            g.png(os.path.join(OUT, f"{culture}_{n}.png"), s.px)
    print("soldier skins:", len(UNIFORMS) * 3)


if __name__ == "__main__":
    main()

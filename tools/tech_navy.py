"""The tech tree's later ships and sea mines: names, icons, item models, tags and the Naval Dockyard's recipes.

    python tools/tech_navy.py
"""
import json, os
from gen_period_items import put, hull_px, sails, DARK
from gen_item_textures import OUT, blank, outline, lit
from gen_textures import png
from tech_industry import ASSETS, DATA, write

def ns(d): return {(k if ":" in k else "octocraft:" + k): v for k, v in d.items()}


GREY, BLACK, WHITE, BUFF, STEEL = (118, 126, 134), (36, 36, 40), (232, 230, 222), (198, 162, 100), (70, 74, 80)


def block(px, x0, x1, y0, y1, c):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1): put(px, x, y, lit(c, x, y, 0.25))


def ship(hull, funnels, up=None, guns=(), masts=(), fc=BUFF, x=(1, 15), y=11, low=13, canvas=()):
    px = blank()
    if canvas: sails(px, canvas, 2, 9)
    for m in masts: block(px, m, m, 2, y - 1, (92, 64, 40))
    if up: block(px, up[0], up[1], y - 2, y - 1, up[2])
    for f in funnels: block(px, f, f, 5 if up else 6, y - (3 if up else 1), fc); put(px, f, 5 if up else 6, DARK)
    for g, d in guns:
        block(px, g, g + 1, y - 2, y - 1, STEEL if hull == BLACK else (90, 98, 106)); put(px, g + (2 if d > 0 else -1), y - 2, DARK)
    hull_px(px, x[0], x[1], y, low, hull, band=(150, 50, 40) if hull == BLACK else None)
    for q in range(x[0] + 1, x[1]): put(px, q, low, (140, 40, 34))
    return outline(px)


def submarine():
    px = blank()
    block(px, 7, 9, 6, 8, GREY); put(px, 8, 3, DARK), put(px, 8, 4, DARK), put(px, 8, 5, DARK), put(px, 9, 3, DARK)
    for y, (a, b) in zip(range(9, 13), ((2, 13), (1, 14), (1, 14), (3, 12))): block(px, a, b, y, y, GREY if y < 11 else (140, 44, 38))
    put(px, 0, 10, (190, 150, 70)), put(px, 12, 8, DARK), put(px, 11, 8, DARK)
    return outline(px)


def mine():
    px = blank()
    for y in range(16):
        for x in range(16):
            if (x - 7.5) ** 2 + (y - 7.5) ** 2 <= 21: put(px, x, y, lit((60, 64, 72), x, y, 0.5))
    for x, y in ((7, 2), (8, 2), (3, 4), (12, 4), (2, 8), (13, 8), (4, 12), (11, 12)): put(px, x, y, (196, 168, 90))
    for y in (13, 14): put(px, 7 + y % 2, y, (110, 110, 116))
    return outline(px)


def balloon():
    px = blank()
    for y in range(16):
        for x in range(16):
            if ((x - 8.5) / 6.6) ** 2 + ((y - 4.5) / 3.6) ** 2 <= 1: put(px, x, y, lit((206, 192, 154), x, y, 0.5))
    for x, y in ((1, 2), (1, 3), (0, 6), (1, 6), (2, 7)): put(px, x, y, (170, 156, 120))
    for x, y in ((5, 9), (11, 9), (6, 10), (10, 10), (7, 11), (9, 11)): put(px, x, y, DARK)
    block(px, 7, 9, 12, 14, (150, 108, 62))
    return outline(px)


SHIPS = {
    "steam_corvette": ("Steam Corvette", lambda: ship(BLACK, (7,), canvas=(4, 11)), "Steam corvettes", 420, {"naval_timber": 90, "rope": 24, "#octocraft:cloth": 30, "cannon": 8, "steam_engine": 1}),
    "steel_steamer": ("Steel Steamer", lambda: ship(BLACK, (8,), (5, 11, WHITE), masts=(3, 13)), "Steel steamers", 600, {"steel_ingot": 220, "naval_timber": 30, "steam_engine": 3}),
    "torpedo_cruiser": ("Torpedo Cruiser", lambda: ship(GREY, (6, 9), guns=((12, 1),), masts=(4, 11)), "Torpedo cruisers", 720, {"steel_ingot": 180, "brass_ingot": 12, "steam_engine": 3, "gun_barrel": 4, "explosives": 6}),
    "battleship": ("Battleship", lambda: ship(BLACK, (7, 9), (5, 11, WHITE), guns=((12, 1), (3, -1)), masts=(5, 11)), "Battleships", 3000, {"steel_ingot": 500, "nickel_steel": 260, "steam_engine": 6, "gun_barrel": 16}),
    "submarine": ("Submarine", submarine, "Submarines", 900, {"steel_ingot": 90, "brass_ingot": 12, "petrol_engine": 2, "explosives": 8}),
    "dreadnought": ("Dreadnought", lambda: ship(GREY, (6, 10), (5, 11, GREY), guns=((12, 1), (3, -1), (8, 1)), masts=(7,), fc=GREY), "Dreadnoughts", 4200, {"steel_ingot": 800, "nickel_steel": 480, "steam_engine": 12, "gun_barrel": 30}),
    "destroyer": ("Destroyer", lambda: ship(GREY, (5, 7, 9, 11), guns=((13, 1),), fc=GREY, y=10, low=12), "Destroyers", 720, {"steel_ingot": 150, "brass_ingot": 10, "steam_engine": 5, "gun_barrel": 3, "explosives": 8}),
    "troopship": ("Troopship", lambda: ship(BLACK, (4, 6, 8, 10), (2, 12, WHITE), masts=(14,)), "Troopships", 1500, {"steel_ingot": 460, "naval_timber": 60, "steam_engine": 8}),
}


def main():
    p = os.path.join(DATA, "town_building", "naval_dockyard.json"); j = json.load(open(p, encoding="utf8"))
    recs = [{"id": k, "name": v[2], "cycle_seconds": v[3], "power": 0, "inputs": ns(v[4]), "outputs": ns({k: 1})} for k, v in SHIPS.items()]
    recs.append({"id": "sea_mines", "name": "Sea mines", "cycle_seconds": 60, "power": 0, "inputs": ns({"steel_ingot": 6, "explosives": 4}), "outputs": ns({"sea_mines": 6})})
    old = j["production"]["recipes"]; have = {r["id"] for r in recs}
    j["production"]["recipes"] = [r for r in old if r["id"] not in have] + recs
    extra = "With the technologies, the steel steamers, torpedo craft, battleships and submarines of the next half century, and sea mines."
    if extra not in j["description"]: j["description"] += " " + extra
    write(p, j)
    names = {k: (v[0], v[1]) for k, v in SHIPS.items()}; names["sea_mines"] = ("Sea Mines", mine); names["observation_balloon"] = ("Observation Balloon", balloon)
    p = os.path.join(DATA, "tags", "item", "equipment", "naval.json"); j = json.load(open(p, encoding="utf8"))
    for k in names:
        if k != "observation_balloon" and "octocraft:" + k not in j["values"]: j["values"].append("octocraft:" + k)
    write(p, j)
    p = os.path.join(ASSETS, "lang", "en_us.json"); j = json.load(open(p, encoding="utf8"))
    for k, (name, icon) in names.items():
        j["item.octocraft." + k] = name
        write(os.path.join(ASSETS, "models", "item", k + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "octocraft:item/" + k}})
        png(os.path.join(OUT, k + ".png"), icon())
    write(p, j)

    p = os.path.join(DATA, "tags", "item", "equipment", "vehicle.json"); j = json.load(open(p, encoding="utf8"))
    if "octocraft:observation_balloon" not in j["values"]: j["values"].append("octocraft:observation_balloon"); write(p, j)
    p = os.path.join(DATA, "town_building", "textile_mill.json"); j = json.load(open(p, encoding="utf8"))
    j["production"]["recipes"] = [r for r in j["production"]["recipes"] if r["id"] != "observation_balloon"] + [
        {"id": "observation_balloon", "name": "Observation balloons", "family": "balloon", "cycle_seconds": 180, "inputs": ns({"#octocraft:cloth": 80, "rope": 20}), "outputs": ns({"observation_balloon": 1})}]
    write(p, j)


if __name__ == "__main__": main()

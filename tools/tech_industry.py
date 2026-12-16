"""Goods, recipes and works that come with the tech tree from 1870 on (docs/TECH_TREE.md): oil, nickel, bauxite, chromium and
tungsten, and what is made of them. Adds to the data files, icons, models and names; running it again changes nothing.

    python tools/tech_industry.py
"""
import json
import os

from gen_item_textures import OUT, barrel, blank, ingot, lit, lumps, outline
from gen_textures import png

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
DATA = os.path.join(ROOT, "data", "octocraft")
ASSETS = os.path.join(ROOT, "assets", "octocraft")


def engine():
    """a petrol engine: four cylinders on a crankcase, a flywheel"""
    px = blank()
    for x in range(2, 12):
        for y in range(9, 13):
            px[y][x] = lit((104, 108, 112), x, y, 0.3)
    for i in range(4):
        for x in range(2 + i * 3 - i // 2, 4 + i * 3 - i // 2):
            for y in range(4, 9):
                px[y][x] = lit((150, 92, 58) if y % 2 else (120, 72, 46), x, y, 0.3)
    for x in range(10, 16):
        for y in range(6, 14):
            if 4 <= (x - 12.5) ** 2 + (y - 9.5) ** 2 <= 10:
                px[y][x] = lit((70, 72, 78), x, y, 0.3)
    return outline(px)


def lorry(body, load):
    """a lorry from the side, nose to the right"""
    px = blank()
    def rect(x0, y0, x1, y1, c, n=0.1):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1): px[y][x] = lit(c, x, y, n)
    rect(1, 3, 9, 8, load); rect(1, 9, 14, 9, (70, 66, 60)); rect(10, 5, 11, 8, body); rect(12, 7, 14, 8, body)
    for cx in (3, 12):
        for y in range(-2, 3):
            for x in range(-2, 3):
                if x * x + y * y <= 5 and 0 <= cx + x < 16: px[11 + y][cx + x] = lit((46, 44, 44) if x * x + y * y > 1 else (150, 130, 90), cx + x, 11 + y, 0.05)
    return outline(px)


ITEMS = {
    "crude_oil": ("Crude Oil", lambda: barrel((70, 52, 38), (40, 40, 44, 255))),
    "kerosene": ("Kerosene", lambda: barrel((60, 96, 140), (190, 190, 180, 255))),
    "petrol": ("Petrol", lambda: barrel((150, 46, 40), (60, 60, 64, 255))),
    "raw_nickel": ("Nickel Ore", lambda: lumps((150, 160, 110), 41)),
    "nickel_steel": ("Nickel Steel", lambda: ingot((150, 160, 172), (214, 222, 232, 255))),
    "bauxite": ("Bauxite", lambda: lumps((176, 92, 56), 42)),
    "aluminium_ingot": ("Aluminium", lambda: ingot((204, 210, 216), (248, 250, 252, 255))),
    "chromium": ("Chromium Ore", lambda: lumps((74, 70, 76), 43)),
    "tungsten": ("Tungsten Ore", lambda: lumps((96, 84, 70), 44)),
    "tool_steel": ("Tool Steel", lambda: ingot((92, 98, 110), (150, 158, 174, 255))),
    "petrol_engine": ("Petrol Engine", engine),
    "fertiliser": ("Synthetic Fertiliser", lambda: lumps((214, 210, 190), 45)),
    "lorry": ("Lorry", lambda: lorry((58, 90, 70), (140, 102, 62))),
    "heavy_lorry": ("Heavy Lorry", lambda: lorry((120, 106, 68), (172, 158, 122))),
    "aeroplane": ("Scout Aeroplane", lambda: aeroplane((206, 190, 146), "scout")),
    "fighter_plane": ("Fighter", lambda: aeroplane((112, 120, 74), "fighter")),
    "bomber_plane": ("Bomber", lambda: aeroplane((96, 98, 84), "bomber")),
    "aerial_bombs": ("Aerial Bombs", lambda: bomb()),
    "armoured_car": ("Armoured Car", lambda: tank("car")), "tank": ("Tank", lambda: tank("heavy")), "light_tank": ("Light Tank", lambda: tank("light")),
    "anti_aircraft_gun": ("Anti-Aircraft Gun", lambda: big_gun("sky")), "siege_howitzer": ("Siege Howitzer", lambda: big_gun("siege")),
    "long_range_gun": ("Long-Range Gun", lambda: big_gun("long")),
}


def aeroplane(body, kind):
    """a biplane from the side, nose to the right (the bomber has its engines between longer wings)"""
    px = blank()
    def rect(x0, y0, x1, y1, c, n=0.1):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1): px[y][x] = lit(c, x, y, n)
    big = kind == "bomber"
    wood, dark = (120, 84, 48), (50, 48, 48)
    rect(1, 8, 13, 9, body); rect(9, 7, 13, 10, body)
    rect(0, 5, 2, 8, body)                                        # the tail
    a, c = (4, 13) if big else (6, 12)
    rect(a, 3, c, 3, body); rect(a, 11, c, 11, body)              # two wings
    for x in (a + 1, c - 1): rect(x, 4, x, 6, wood)
    rect(14, 5 if kind != "fighter" else 6, 14, 12 if kind != "fighter" else 11, wood)
    if kind == "fighter": rect(10, 6, 12, 6, dark)                # the gun on the cowling
    if big: rect(6, 5, 9, 6, dark)
    for x in (8, 11): rect(x, 12, x + 1, 13, dark)
    return outline(px)


def tank(kind):
    """from the side, nose to the right: the rhomboid heavy, the little one with a turret, the car"""
    px = blank()
    def rect(x0, y0, x1, y1, c, n=0.15):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1): px[y][x] = lit(c, x, y, n)
    if kind == "heavy":
        for y, (a, b) in enumerate([(5, 14), (3, 15), (2, 15), (1, 14), (1, 13), (2, 12), (3, 11)]): rect(a, 5 + y, b, 5 + y, (58, 54, 50) if y in (0, 6) else (112, 98, 62))
        rect(9, 3, 12, 4, (112, 98, 62)); rect(5, 7, 9, 9, (138, 122, 80)); rect(10, 8, 13, 8, (50, 52, 58))
    elif kind == "light":
        rect(2, 8, 13, 9, (98, 112, 118)); rect(1, 10, 14, 13, (52, 50, 48)); rect(6, 4, 10, 7, (116, 130, 136)); rect(11, 5, 13, 5, (50, 52, 58))
        for x in (3, 6, 9, 12): rect(x, 11, x + 1, 12, (130, 110, 70))
    else:
        rect(1, 8, 14, 10, (112, 98, 62)); rect(4, 5, 10, 7, (124, 110, 72)); rect(5, 2, 9, 4, (136, 120, 80)); rect(10, 3, 12, 3, (50, 52, 58))
        for cx in (3, 12):
            for y in range(-2, 3):
                for x in range(-2, 3):
                    if x * x + y * y <= 5: px[12 + y][cx + x] = lit((46, 44, 44) if x * x + y * y > 1 else (150, 130, 90), cx + x, 12 + y, 0.05)
    return outline(px)


def big_gun(kind):
    """a siege howitzer, a long gun, a gun pointing at the sky"""
    px = blank()
    n, w, up = {"siege": (9, 4, 0.9), "long": (13, 2, 0.35), "sky": (10, 2, 1.1)}[kind]
    for i in range(n):
        for j in range(w):
            x, y = (4 if kind != "long" else 2) + i, 10 - int(i * up) + j - w // 2
            if 0 <= x < 16 and 0 <= y < 16: px[y][x] = lit((92, 98, 78), x, y, 0.35)
    if kind == "sky":
        for k in range(5): px[10 + k][6] = px[10 + k][7] = (84, 88, 66, 255)
        for x in range(2, 12): px[14][x] = (70, 74, 56, 255)
    else:
        for k in range(6): px[min(14, 10 + k // 2 + 1)][max(0, 5 - k)] = (70, 74, 56, 255)
        for y in range(16):
            for x in range(16):
                r = ((x - 7) ** 2 + (y - 11) ** 2) ** 0.5
                if 2.2 < r < 4 or r < 0.9: px[y][x] = lit((70, 66, 60) if kind == "siege" else (120, 80, 44), x, y, 0.3)
    return outline(px)


def bomb():
    px = blank()
    for i in range(16):
        for j in range(16):
            u, v = (i + j) - 15, i - j                            # nose down to the right
            if -8 <= u <= 9 and abs(v) <= (4 if abs(u) < 5 else 2): px[j][i] = lit((84, 88, 72), i, j, 0.35)
            elif -13 <= u < -8 and abs(v) <= 5 and (abs(v) > 3 or abs(v) < 2): px[j][i] = lit((120, 116, 100), i, j, 0.2)
    return outline(px)


def rec(id, inputs, outputs, design, name=None, seconds=20, family=None, **more):
    ns = lambda m: {(k if ":" in k else "octocraft:" + k): v for k, v in m.items()}
    r = {"id": id}
    if name: r["name"] = name
    if family: r["family"] = family
    r["cycle_seconds"] = seconds
    if inputs: r["inputs"] = ns(inputs)
    r["outputs"] = ns(outputs)
    r["design"] = design
    r.update(more)
    return r


def building(name, structures, recipes, words=None):
    p = os.path.join(DATA, "town_building", name + ".json")
    j = json.load(open(p, encoding="utf8"))
    designs = j["structures"][""]
    for s in structures:
        if s not in designs: designs.append(s)
    have = {r["id"]: i for i, r in enumerate(j["production"]["recipes"])}
    for r in recipes:
        if isinstance(r["design"], str): r["design"] = designs.index(r["design"])
        if r["id"] in have: j["production"]["recipes"][have[r["id"]]] = r
        else: j["production"]["recipes"].append(r)
    if words and words not in j["description"]: j["description"] += " " + words
    write(p, j)


def write(p, j):
    with open(p, "w", encoding="utf8", newline="\n") as f:
        json.dump(j, f, indent=2, ensure_ascii=False)


def main():
    building("mine", ["octocraft:motor/oil_well"], [
        rec("oil_well", {}, {"crude_oil": 6}, "octocraft:motor/oil_well", family="oil", deposit="oil"),
        rec("nickel_mine", {}, {"raw_nickel": 4}, 2, seconds=30, family="mine", deposit="nickel"),
        rec("bauxite_mine", {}, {"bauxite": 6}, 11, family="mine", deposit="bauxite"),
        rec("chromium_mine", {}, {"chromium": 3}, 1, seconds=30, family="mine", deposit="chromium"),
        rec("tungsten_mine", {}, {"tungsten": 3}, 3, seconds=30, family="mine", deposit="tungsten"),
    ])
    R = "octocraft:motor/oil_refinery"
    building("works", [R], [
        rec("kerosene", {"crude_oil": 4, "minecraft:coal": 1}, {"kerosene": 3}, R, "Kerosene", family="oil"),
        rec("petrol", {"crude_oil": 4, "minecraft:coal": 1}, {"petrol": 2, "kerosene": 1}, R, "Petrol", family="oil"),
        rec("petrol_cracking", {"crude_oil": 5, "minecraft:coal": 1}, {"petrol": 4, "kerosene": 1}, R, "Petrol by cracking", family="oil", power=2),
        rec("synthetic_fertiliser", {"coke": 2}, {"fertiliser": 4}, R, "Synthetic fertiliser", seconds=30, family="oil", power=6),
    ], "With the technology, kerosene and petrol from crude oil.")
    S = "octocraft:motor/aluminium_smelter"
    building("foundry", [S], [
        rec("nickel_steel", {"steel_ingot": 4, "raw_nickel": 1, "coke": 1}, {"nickel_steel": 4}, 1, "Nickel steel", family="foundry"),
        rec("tool_steel", {"steel_ingot": 4, "chromium": 1, "tungsten": 1}, {"tool_steel": 4}, 1, "Tool steel", family="foundry", power=2),
        rec("aluminium", {"bauxite": 4, "coke": 1}, {"aluminium_ingot": 2}, S, "Aluminium", seconds=30, family="smelting", power=6),
        rec("petrol_engine", {"steel_ingot": 4, "brass_ingot": 1, "minecraft:iron_ingot": 2}, {"petrol_engine": 1}, 5, "Petrol engines", seconds=60, family="engineering"),
        rec("lorry", {"petrol_engine": 1, "steel_ingot": 6, "minecraft:oak_planks": 10, "latex": 2}, {"lorry": 1}, 5, "Lorries", seconds=120, family="engineering"),
        rec("heavy_lorry", {"petrol_engine": 1, "steel_ingot": 12, "minecraft:oak_planks": 8, "latex": 4}, {"heavy_lorry": 1}, 5, "Heavy lorries", seconds=150, family="engineering"),
    ])
    W = {"minecraft:oak_planks": 16, "#octocraft:cloth": 8}       # a frame of ash and spruce, covered in linen
    building("foundry", [], [
        rec("aeroplane", {"petrol_engine": 1, "steel_ingot": 2, **W}, {"aeroplane": 1}, 5, "Scout aeroplanes", seconds=150, family="engineering"),
        rec("fighter_plane", {"petrol_engine": 1, "steel_ingot": 4, "machine_gun": 1, **W}, {"fighter_plane": 1}, 5, "Fighters", seconds=180, family="engineering"),
        rec("bomber_plane", {"petrol_engine": 2, "aluminium_ingot": 6, "machine_gun": 2, "minecraft:oak_planks": 40, "#octocraft:cloth": 20}, {"bomber_plane": 1}, 5, "Bombers", seconds=360, family="engineering"),
        rec("armoured_car", {"petrol_engine": 1, "steel_ingot": 14, "latex": 2, "machine_gun": 1}, {"armoured_car": 1}, 5, "Armoured cars", seconds=180, family="engineering"),
        rec("tank", {"petrol_engine": 2, "nickel_steel": 16, "steel_ingot": 30, "machine_gun": 3, "gun_barrel": 1}, {"tank": 1}, 5, "Tanks", seconds=420, family="engineering"),
        rec("light_tank", {"petrol_engine": 1, "nickel_steel": 8, "steel_ingot": 12, "machine_gun": 1}, {"light_tank": 1}, 5, "Light tanks", seconds=240, family="engineering"),
    ], "With the technology, aeroplanes and tanks.")
    building("armoury", [], [
        rec("aerial_bombs", {"minecraft:iron_ingot": 2, "minecraft:gunpowder": 2}, {"aerial_bombs": 4}, 2, "Aerial bombs", seconds=30, family="munitions"),
        rec("anti_aircraft_gun", {"steel_ingot": 7, "nickel_steel": 2, "brass_ingot": 1}, {"anti_aircraft_gun": 1}, 0, "Anti-aircraft guns", seconds=100, family="ordnance"),
        rec("siege_howitzer", {"steel_ingot": 40, "nickel_steel": 16}, {"siege_howitzer": 1}, 0, "Siege howitzers", seconds=420, family="ordnance"),
        rec("long_range_gun", {"steel_ingot": 26, "nickel_steel": 12}, {"long_range_gun": 1}, 0, "Long-range guns", seconds=330, family="ordnance"),
    ])
    write(os.path.join(DATA, "town_building", "airfield.json"), {
        "name": "Airfield", "category": "military", "structure": "octocraft:motor/airfield",
        "description": "A mown field with canvas hangars. Squadrons of aeroplanes fly from it on petrol and bombs out of the town's stockpile. Built out in your territory (over 192 blocks from the town) it keeps its own store, which the town's wagons keep stocked.",
        "national": True, "min_tier": "town", "cost": {"wood": 320, "stone": 60, "metal": 40},
        "effects": {"jobs": 6}})
    p = os.path.join(DATA, "tags", "item", "equipment", "vehicle.json")
    j = json.load(open(p, encoding="utf8"))
    for k in ("aeroplane", "fighter_plane", "bomber_plane", "aerial_bombs", "armoured_car", "tank", "light_tank"):
        if "octocraft:" + k not in j["values"]: j["values"].append("octocraft:" + k)
    write(p, j)
    p = os.path.join(DATA, "tags", "item", "equipment", "artillery.json")
    j = json.load(open(p, encoding="utf8"))
    for k in ("anti_aircraft_gun", "siege_howitzer", "long_range_gun"):
        if "octocraft:" + k not in j["values"]: j["values"].append("octocraft:" + k)
    write(p, j)
    write(os.path.join(DATA, "town_building", "power_station.json"), {
        "name": "Power Station", "category": "industry", "structure": "octocraft:motor/power_station",
        "description": "Dynamos behind tall windows. Burns coal and gives the town power for electric workshops (building level III) and for aluminium.",
        "min_tier": "town", "cost": {"brick": 260, "stone": 140, "metal": 120, "glass": 40},
        "effects": {"power": 24},
        "production": {"workers": 5, "cycle_seconds": 20, "inputs": {"minecraft:coal": 3}, "outputs": {}}})
    carrier = lambda name, **k: {"name": name, "mode": "road", **k, "terminal": "octocraft:supply_depot"}
    petrol = {"fuel": "octocraft:petrol"}
    write(os.path.join(DATA, "logistics_carrier", "lorry.json"),
          {**carrier("Lorry", speed=5.0, offroad_speed=1.6, capacity=768, **petrol), "fuel_per_1000_blocks": 4, "fleet": 8, "order": 5, "colour": 0x4C7A5A, "vehicle": "octocraft:lorry"})
    write(os.path.join(DATA, "logistics_carrier", "heavy_lorry.json"),
          {**carrier("Heavy Lorry", speed=5.5, offroad_speed=1.8, capacity=1280, **petrol), "fuel_per_1000_blocks": 6, "fleet": 8, "order": 6, "colour": 0x8C7C4A, "vehicle": "octocraft:heavy_lorry"})
    write(os.path.join(DATA, "logistics_carrier", "oil_steamer.json"),
          {"name": "Oil-fired Steamer", "mode": "sea", "speed": 9.6, "capacity": 14000, "fuel": "octocraft:crude_oil", "fuel_per_1000_blocks": 8,
           "terminal": "octocraft:port", "fleet": 1, "order": 7, "colour": 0x50707C})
    road = json.load(open(os.path.join(DATA, "town_road", "paved_road.json"), encoding="utf8"))
    road.update(name="Tarmac Road", surface="minecraft:cyan_terracotta", order=4, speed=1.25, cost_per_10_blocks={"stone": 18})
    write(os.path.join(DATA, "town_road", "tarmac_road.json"), road)
    p = os.path.join(DATA, "building_supply", "luxury.json")
    j = json.load(open(p, encoding="utf8"))
    j["items"]["octocraft:kerosene"] = 2                          # lamp oil
    write(p, j)
    p = os.path.join(ASSETS, "lang", "en_us.json")
    j = json.load(open(p, encoding="utf8"))
    for k, (name, icon) in ITEMS.items():
        j["item.octocraft." + k] = name
        write(os.path.join(ASSETS, "models", "item", k + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "octocraft:item/" + k}})
        png(os.path.join(OUT, k + ".png"), icon())
    write(p, j)


if __name__ == "__main__":
    main()

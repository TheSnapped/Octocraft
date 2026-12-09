"""War production items: 16x16 icons, item models, English names (with each culture's real model names) and
item tags, for the components and equipment made by the war factories (docs/PRODUCTION.md).

    python tools/gen_equipment.py

Writes:
    assets/octocraft/textures/item/<item>.png and models/item/<item>.json
    assets/octocraft/lang/en_us.json  (item.octocraft.*, equipment.octocraft.class.*, model.octocraft.<item>.<culture>)
    data/octocraft/tags/item/{components,equipment,equipment/<class>,cloth}.json
"""
import json
import math
import os

from gen_item_textures import outline, lit, blank
from gen_textures import png, ROOT

RES = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources")
TEX = os.path.join(ROOT, "item")
MODELS = os.path.join(RES, "assets", "octocraft", "models", "item")
LANG = os.path.join(RES, "assets", "octocraft", "lang", "en_us.json")
TAGS = os.path.join(RES, "data", "octocraft", "tags", "item")

PAL = {
    "w": (124, 84, 50), "W": (88, 60, 36),                 # wood
    "s": (112, 122, 136), "S": (66, 72, 82), "h": (196, 204, 216),   # steel
    "b": (204, 162, 70), "B": (150, 112, 42),              # brass
    "g": (92, 102, 60), "G": (60, 68, 40),                 # olive drab
    "k": (38, 36, 36), "K": (74, 72, 70),                  # rubber
    "r": (178, 52, 40), "y": (224, 194, 76), "o": (190, 110, 60),
    "c": (150, 136, 96), "C": (106, 96, 64),               # khaki cloth
    "a": (186, 192, 198), "A": (232, 236, 240),            # aluminium
    "n": (176, 146, 98), "N": (120, 92, 58),               # crate wood
    "e": (150, 184, 204),                                  # glass
}


def mask(rows, shade=0.22):
    assert len(rows) <= 16, rows
    px = blank()
    for y, row in enumerate(rows):
        assert len(row) == 16, (len(row), row)
        for x, ch in enumerate(row):
            if ch != ".":
                px[y][x] = lit(PAL[ch], x, y, shade)
    return outline(px)


def pad(rows):
    """centres a shorter list of rows vertically"""
    top = (16 - len(rows)) // 2
    return ["." * 16] * top + rows + ["." * 16] * (16 - len(rows) - top)


def disc(fn):
    """draws by distance from the centre: fn(r, angle) -> palette char or None"""
    px = blank()
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            ch = fn(math.hypot(dx, dy), math.atan2(dy, dx))
            if ch:
                px[y][x] = lit(PAL[ch], x, y, 0.25)
    return outline(px)


def tyres(r, a):
    if r > 7: return None
    if r > 5.6: return "K" if int((a + math.pi) * 6) % 2 else "k"
    if r > 4.6: return "k"
    if r > 2.2: return "s"
    return "S"


def radial(r, a):
    if r > 7.2: return None
    if r > 3.2: return "h" if int((a + math.pi) / (2 * math.pi) * 7 * 2) % 2 == 0 else ("S" if r > 6 else None)
    return "k" if r < 1.6 else "S"


def airframe():
    px = blank()
    for y in range(16):
        for x in range(16):
            if ((x - 7.5) / 7.5) ** 2 + ((y - 7.5) / 4.2) ** 2 <= 1:
                px[y][x] = lit(PAL["S" if x in (3, 7, 11) else "a"], x, y, 0.3)
    return outline(px)


ICONS = {
    # ---- components ----
    "gun_parts": lambda: mask(pad([
        ".SSSSSS.........",
        ".SsssssSS.......",
        ".SSSSSS.S.......",
        "........S.......",
        "................",
        ".........h.h.h..",
        "........s.s.s.s.",
        ".........h.h.h..",
        "..ww............",
        ".wwww...........",
        "..ww............"])),
    "gun_barrel": lambda: mask(pad([
        "..............hh",
        ".............hsS",
        "............hsS.",
        "...........hsS..",
        "..........hsS...",
        ".........hsS....",
        "........hsS.....",
        ".......hsS......",
        "......hsS.......",
        ".....SsS........",
        "....SSSS........",
        "...SSSSS........",
        "...SSSS........."])),
    "explosives": lambda: mask(pad([
        "..NNNNNNNNNNNN..",
        "..NnnnnnnnnnnN..",
        "..NnrrrrrrrrnN..",
        "..NnryyyyyyrnN..",
        "..NnrrrrrrrrnN..",
        "..NnnnnnnnnnnN..",
        "..NNNNNNNNNNNN..",
        "..NnnnnnnnnnnN..",
        "..NnnnnnnnnnnN..",
        "..NNNNNNNNNNNN.."])),
    "shell_casings": lambda: mask(pad([
        "..hb..hb..hb....",
        "..bB..bB..bB....",
        "..bB..bB..bB....",
        "..bB..bB..bB....",
        "..bB..bB..bB....",
        "..bB..bB..bB....",
        "..bB..bB..bB....",
        "..BB..BB..BB...."])),
    "engine": lambda: mask(pad([
        "...hh.hh.hh.....",
        "..SSSSSSSSSSS...",
        "..SsssssssssS...",
        "..SsssssssssSkk.",
        ".kSsssssssssSkk.",
        ".kSSSSSSSSSSSk..",
        "..SsssssssssS...",
        "..SSSSSSSSSSS...",
        "...k.......k...."])),
    "tyres": lambda: disc(tyres),
    "armour_plate": lambda: mask(pad([
        "..SSSSSSSSSSSS..",
        "..ShsssssssshS..",
        "..SssssssssssS..",
        "..SssssssssssS..",
        "..SssssssssssS..",
        "..ShsssssssshS..",
        "..SSSSSSSSSSSS..",
        "...SSSSSSSSSSSS."])),
    "airframe": airframe,
    "aero_engine": lambda: disc(radial),
    # ---- equipment ----
    "rifle": lambda: mask([
        "................",
        "..............h.",
        ".............hs.",
        "............ss..",
        "...........ss...",
        "..........ss....",
        ".........sS.....",
        "........sSS.....",
        ".......wsS......",
        "......wws.......",
        ".....www........",
        "....wwW.........",
        "...wwW..........",
        "..wwW...........",
        "..WW............",
        "................"]),
    "submachine_gun": lambda: mask(pad([
        "..............h.",
        ".SSSSSSSSSSSSSh.",
        ".SsssssssssssS..",
        ".SSSSSSsSSSSS...",
        "WW.....Ss.......",
        "WW.....Ss.......",
        "W......Ss.......",
        ".......Ss.......",
        ".......SS......."])),
    "machine_gun": lambda: mask(pad([
        "..........SS....",
        "WWW.SSSSSSSSSSSh",
        "WWWWSssssssssssh",
        "WWW.SSSSSSSSSSS.",
        "......bb.S.S....",
        "......bb.S..S...",
        ".......b.S...S.."])),
    "small_arms_ammo": lambda: mask(pad([
        "....b.b.b.b.....",
        "....b.b.b.b.....",
        "..GGGGGGGGGGGG..",
        "..GggggggggggG..",
        "..GgyyyyyyyygG..",
        "..GggggggggggG..",
        "..GggggggggggG..",
        "..GggggggggggG..",
        "..GggggggggggG..",
        "..GGGGGGGGGGGG.."])),
    "uniform": lambda: mask(pad([
        "....CCC..CCC....",
        "..CCcccCCcccCC..",
        ".CccccccccccccC.",
        ".CccccccccccccC.",
        ".CcC.cccccc.CcC.",
        ".CcC.cccccc.CcC.",
        ".CcC.cBBBBc.CcC.",
        ".CCC.cccccc.CCC.",
        ".....cccccc.....",
        ".....cccccc.....",
        ".....CCCCCC....."])),
    "mortar": lambda: mask(pad([
        ".........SS.....",
        "........SsS.....",
        ".......SsS......",
        "......SsS.S.....",
        ".....SsS...S....",
        "....SsS.....S...",
        "...SsS.......S..",
        "..SsS.........S.",
        ".SSS............",
        "GGGGG...........",
        ".GGG............"])),
    "field_gun": lambda: mask(pad([
        "....GGG.........",
        "....GgG.........",
        "....GgGSSSSSSSSh",
        "....GgGsssssssS.",
        "....GgG.........",
        "...kkkkk........",
        "..kKKKKKk.......",
        "..kKKSKKk.......",
        "..kKKKKKk.GG....",
        "...kkkkk...GGG..",
        "..............GG"])),
    "anti_tank_gun": lambda: mask(pad([
        "...GGGG.........",
        "...GggGSSSSSSSSS",
        "...GggGssssssSSh",
        "...GGGG.........",
        "..kkk..GG.......",
        ".kKKKk...GG.....",
        ".kKSKk.....GG...",
        ".kKKKk.......GG.",
        "..kkk..........."])),
    "artillery_shells": lambda: mask(pad([
        "....GG....GG....",
        "...GggG..GggG...",
        "...GggG..GggG...",
        "...GggG..GggG...",
        "...oooo..oooo...",
        "...BbbB..BbbB...",
        "...BbbB..BbbB...",
        "...BbbB..BbbB...",
        "...BbbB..BbbB...",
        "...BbbB..BbbB...",
        "...BBBB..BBBB..."])),
    "ap_shells": lambda: mask(pad([
        "....SS....SS....",
        "...SssS..SssS...",
        "...SssS..SssS...",
        "...kkkk..kkkk...",
        "...oooo..oooo...",
        "...BbbB..BbbB...",
        "...BbbB..BbbB...",
        "...BbbB..BbbB...",
        "...BbbB..BbbB...",
        "...BbbB..BbbB...",
        "...BBBB..BBBB..."])),
    "aerial_bombs": lambda: mask(pad([
        "......GGGG......",
        ".....GggggG.....",
        "....GggggggG....",
        "....GggggggG....",
        "....GggggggG....",
        "....oooooooo....",
        "....GggggggG....",
        "....GggggggG....",
        ".....GggggG.....",
        "......GGGG......",
        ".....kk..kk.....",
        "....kKk..kKk....",
        "....kkkkkkkk...."])),
    "truck": lambda: mask(pad([
        ".....GGGGGGGGGG.",
        "..GG.GggggggggG.",
        ".GeG.GggggggggG.",
        ".GGGGGGGGGGGGGG.",
        "GGGGGGGGGGGGGGG.",
        ".kkk.......kkk..",
        "kKSKk.....kKSKk.",
        ".kkk.......kkk.."])),
    "armoured_car": lambda: mask(pad([
        "......GGG.......",
        ".....GgggGSSS...",
        "...GGGGGGGGG....",
        "..GggggggggggG..",
        ".GggegggggggggG.",
        ".GGGGGGGGGGGGGG.",
        "..kkk.....kkk...",
        ".kKSKk...kKSKk..",
        "..kkk.....kkk..."])),
    "tank": lambda: mask(pad([
        ".....GGGG.......",
        "....GggggGSSSSSh",
        "....GGGGGG......",
        "..GGGGGGGGGGGG..",
        ".GggggggggggggG.",
        ".kkkkkkkkkkkkkk.",
        "kKSKKSKKSKKSKKk.",
        ".kkkkkkkkkkkkkk."])),
    "light_tank": lambda: mask(pad([
        "......GGG.......",
        ".....GgggGSSSS..",
        "....GGGGGG......",
        "...GggggggggG...",
        "..GGGGGGGGGGGG..",
        "..kkkkkkkkkkk...",
        ".kKSKKSKKSKKSk..",
        "..kkkkkkkkkkk..."])),
    "heavy_tank": lambda: mask(pad([
        "....GGGGGG......",
        "...GggggggGSSSSS",
        "...GGGGGGGGSSSSh",
        ".GGGGGGGGGGGGGG.",
        "GggggggggggggggG",
        "GGGGGGGGGGGGGGGG",
        "kkkkkkkkkkkkkkkk",
        "kKSKKSKKSKKSKKSk",
        ".kkkkkkkkkkkkkk."])),
    "tank_destroyer": lambda: mask(pad([
        "................",
        "....GGGGGGSSSSSh",
        "...GggggggG.....",
        "..GGGGGGGGGGGG..",
        ".GggggggggggggG.",
        ".kkkkkkkkkkkkkk.",
        "kKSKKSKKSKKSKKk.",
        ".kkkkkkkkkkkkkk."])),
    "half_track": lambda: mask(pad([
        "................",
        "..GGGGGGGGG.....",
        ".GgggggggggGGG..",
        ".GggggggggggggG.",
        ".GGGGGGGGGGGGGG.",
        ".kkkkkkkk..kkk..",
        "kKSKKSKKk.kKSKk.",
        ".kkkkkkkk..kkk.."])),
    "spaa": lambda: mask(pad([
        "......S..S......",
        ".......SS.......",
        "......GSSG......",
        ".GGGGGGGGGGGG...",
        ".GgggggggggggGG.",
        ".GGGGGGGGGGGGGG.",
        ".kkkkkkkk..kkk..",
        "kKSKKSKKk.kKSKk.",
        ".kkkkkkkk..kkk.."])),
    "aa_gun": lambda: mask([
        "..............h.",
        ".............S..",
        "............S...",
        "...........S....",
        "..........S.....",
        ".........SS.....",
        "........SSS.....",
        ".......SSSG.....",
        "......GgggG.....",
        ".....GggggG.....",
        "....GGGGGGGG....",
        "...S..SGGS..S...",
        "..S...S..S...S..",
        ".S...S....S...S.",
        "kk..kk....kk..kk",
        "................"]),
    "motorcycle": lambda: mask(pad([
        "....SS..........",
        ".....GG.........",
        "...GGGGGGG.GGG..",
        "..GgggggggGgggG.",
        ".kkk.SSS..kkk...",
        "kK.Kk...kkK.Kk..",
        "kKSKk...kKSKk...",
        ".kkk.....kkk...."])),
    "cavalry_horse": lambda: mask([
        "................",
        "..........ww....",
        ".........wwww...",
        "........wwwWw...",
        ".......wwW..W...",
        "..wwwwwwwW......",
        ".wwwwwwwww......",
        "wWwccccwww......",
        "w.wcCCcwww......",
        "..wwwwwwww......",
        "..wW...wW.......",
        "..w....w........",
        "..w....w........",
        "..W....W........",
        "................",
        "................"]),
    "radio_set": lambda: mask([
        "................",
        "...........S....",
        "...........S....",
        "...........S....",
        "...........S....",
        "..GGGGGGGGGSGG..",
        "..GggggggggggG..",
        "..GgkkkgbgbggG..",
        "..GgkekgggggG...",
        "..GgkkkgyyygG...",
        "..GggggggggggG..",
        "..GgSSgSSgSSgG..",
        "..GggggggggggG..",
        "..GGGGGGGGGGGG..",
        "................",
        "................"]),
    "medical_supplies": lambda: mask([
        "................",
        "................",
        ".....nnnnnn.....",
        ".....n....n.....",
        "..nnnnnnnnnnnn..",
        "..nAAAAAAAAAAn..",
        "..nAAAArrAAAAn..",
        "..nAAAArrAAAAn..",
        "..nAArrrrrrAAn..",
        "..nAArrrrrrAAn..",
        "..nAAAArrAAAAn..",
        "..nAAAArrAAAAn..",
        "..nAAAAAAAAAAn..",
        "..nnnnnnnnnnnn..",
        "................",
        "................"]),
    "flamethrower": lambda: mask([
        "................",
        "..ss..ss........",
        ".sSSssSSs.......",
        ".sSSssSSs.......",
        ".sSSssSSs.......",
        ".sSSssSSs.......",
        ".sSSssSSs.......",
        ".sSSssSSs.......",
        "..ss..ss........",
        "...k..k.........",
        "....kkkkkkkS....",
        "......wwwSSSSSo.",
        "......w...SS..yo",
        ".......w........",
        "................",
        "................"]),
    "fighter": lambda: mask([
        "................",
        ".......gg.......",
        ".......gg.......",
        ".......gg.......",
        "......gggg......",
        "gggggggggggggggg",
        "GGGGGGGGGGGGGGGG",
        "......gggg......",
        ".......gg.......",
        ".......gg.......",
        ".......gg.......",
        "....gggggggg....",
        ".......gg.......",
        "................",
        "................",
        "................"]),
    "bomber": lambda: mask([
        ".......ss.......",
        ".......ss.......",
        ".......ss.......",
        "...k..ssss..k...",
        "ssssssssssssssss",
        "SSSSSSSSSSSSSSSS",
        "...k..ssss..k...",
        ".......ss.......",
        ".......ss.......",
        ".......ss.......",
        ".......ss.......",
        ".....ssssss.....",
        ".......ss.......",
        "................",
        "................",
        "................"]),
}

COMPONENTS = ["gun_parts", "gun_barrel", "explosives", "shell_casings", "engine", "tyres", "armour_plate", "airframe",
              "aero_engine"]
ICONS["marksman_rifle"] = ICONS["rifle"]          # drawn in the hand by its model; the flat icon is the rifle's

# the marksman rifle of each culture (its model: wpn_marksman_<culture>, tools/blender_guns.py)
MARKSMAN = {"central_european": "Karabiner 98k with ZF 39", "eastern_european": "Mosin-Nagant M91/30 with PU",
            "north_african": "Lee-Enfield No. 4 Mk I (T)", "low_countries": "FN Mauser M1924/30 with telescope",
            "anglo_american": "Springfield M1903A4", "mediterranean": "Carcano M91/41 with telescope",
            "east_asian": "Arisaka Type 99 sniper", "french": "Lebel M1886/93 with APX scope", "nordic": "Gevär m/41",
            "south_american": "Mauser Modelo 1909 with telescope"}

EQUIPMENT = {
    "infantry": ["rifle", "submachine_gun", "machine_gun", "marksman_rifle", "small_arms_ammo", "uniform", "flamethrower", "radio_set",
                 "medical_supplies", "cavalry_horse"],
    "artillery": ["mortar", "field_gun", "anti_tank_gun", "aa_gun", "artillery_shells", "ap_shells"],
    "vehicle": ["truck", "armoured_car", "tank", "light_tank", "heavy_tank", "tank_destroyer", "half_track", "spaa", "motorcycle"],
    "aircraft": ["fighter", "bomber", "aerial_bombs"],
}

NAMES = {
    "gun_parts": "Gun Parts", "gun_barrel": "Gun Barrel", "explosives": "Explosives (TNT)",
    "shell_casings": "Brass Shell Casings", "engine": "Engine", "tyres": "Set of Tyres", "armour_plate": "Armour Plate",
    "airframe": "Airframe Section", "aero_engine": "Aero Engine",
    "rifle": "Infantry Rifle", "submachine_gun": "Submachine Gun", "machine_gun": "Machine Gun", "marksman_rifle": "Marksman Rifle",
    "small_arms_ammo": "Small Arms Ammunition", "uniform": "Uniform and Field Kit", "mortar": "Mortar",
    "field_gun": "Field Gun", "anti_tank_gun": "Anti-Tank Gun", "artillery_shells": "Artillery Shells", "ap_shells": "Armour-Piercing Shells", "aerial_bombs": "Aerial Bombs",
    "truck": "Army Truck", "armoured_car": "Armoured Car", "tank": "Tank", "fighter": "Fighter", "bomber": "Bomber",
    "light_tank": "Light Tank", "heavy_tank": "Heavy Tank", "tank_destroyer": "Tank Destroyer", "half_track": "Half-Track",
    "spaa": "Self-Propelled AA Gun", "aa_gun": "Anti-Aircraft Gun", "motorcycle": "Motorcycle and Sidecar",
    "cavalry_horse": "Cavalry Remount", "radio_set": "Field Radio Set", "medical_supplies": "Medical Supplies",
    "flamethrower": "Flamethrower",
}
CLASSES = {"infantry": "Infantry equipment", "artillery": "Artillery", "vehicle": "Vehicle", "aircraft": "Aircraft"}

# The real 1939-45 model each culture fielded (culture = town style; the countries follow the culture trucks in
# tools/road_vehicles.py). Left out where we aren't sure; the game then shows the generic name only.
_ORDER = ["rifle", "submachine_gun", "machine_gun", "small_arms_ammo", "mortar", "field_gun", "anti_tank_gun",
          "artillery_shells", "truck", "armoured_car", "tank", "fighter", "bomber"]
MODELS_BY_CULTURE = {
    "central_european": ["Karabiner 98k", "MP 40", "MG 34", "7.92×57mm Mauser", "8 cm GrW 34", "10.5 cm leFH 18",
                         "7.5 cm PaK 40", "10.5 cm howitzer shells", "Opel Blitz 3.6-36S", "Sd.Kfz. 222", "Panzer IV",
                         "Messerschmitt Bf 109", "Heinkel He 111"],
    "eastern_european": ["Mosin-Nagant M91/30", "PPSh-41", "DP-28", "7.62×54mmR", "82-BM-37", "76 mm ZiS-3",
                         "45 mm 53-K", "76 mm shells", "ZIS-5V", "BA-64", "T-34", "Yakovlev Yak-1", "Ilyushin Il-4"],
    "french": ["MAS-36", "MAS-38", "FM 24/29", "7.5×54mm MAS", "Brandt Mle 27/31", "Canon de 75 mle 1897",
               "Canon de 47 mm SA 37", "75 mm shells", "Renault AHN", "Panhard 178", "SOMUA S35", "Dewoitine D.520",
               "LeO 451"],
    "low_countries": ["Mauser M1889", "MP 28/II", "FN Browning FM 30", "7.65×53mm Mauser", None,
                      "7-Veld (Krupp 7.5 cm)", "47 mm FRC", "75 mm shells", "FN 63C", "DAF M39", "T-13 B3",
                      "Fokker D.XXI", "Fokker T.V"],
    "mediterranean": ["Carcano M1891", "Beretta MAB 38A", "Breda M30", "6.5×52mm Carcano", "Mortaio da 81/14",
                      "Obice da 75/18", "Cannone da 47/32", "75 mm shells", "Fiat 626 NLM", "AB 41", "Fiat M13/40",
                      "Macchi C.202", "Savoia-Marchetti SM.79"],
    "anglo_american": ["M1 Garand", "Thompson M1A1", "Browning M1918A2 BAR", ".30-06 Springfield", "M1 81 mm mortar",
                       "M2A1 105 mm howitzer", "37 mm M3", "105 mm shells", "Ford G8T", "M8 Greyhound", "M4 Sherman",
                       "P-51 Mustang", "Boeing B-17"],
    "east_asian": ["Arisaka Type 99", "Type 100", "Type 99 light MG", "7.7×58mm Arisaka", "Type 97 81 mm mortar",
                   "Type 90 75 mm field gun", "Type 1 47 mm AT gun", "75 mm shells", "Isuzu Type 94", None,
                   "Type 97 Chi-Ha", "Mitsubishi A6M Zero", "Mitsubishi G4M"],
    "nordic": ["Gevär m/38", "Kpist m/37-39", "Kulsprutegevär m/37", "6.5×55mm", "8 cm granatkastare m/29", None,
               "Bofors 37 mm", None, "Volvo LV", "Landsverk Lynx", "Stridsvagn m/42", "FFVS J 22", "Saab B 18"],
    "north_african": ["Lee-Enfield No. 4", "Sten Mk II", "Bren", ".303 British", "ML 3-inch mortar", "QF 25-pounder",
                      "QF 6-pounder", "25-pounder shells", "Bedford OY", "Humber armoured car", "Crusader",
                      "Hawker Hurricane", "Bristol Blenheim"],
    "south_american": ["Mauser Modelo 1909", "Halcón M-1943", "Madsen", "7.65×53mm Argentine", None, None,
                       "Bofors 37 mm", None, "Chevrolet 1½-ton", None, "Nahuel DL 43", "Curtiss Hawk 75",
                       "Martin 139"],
}

# the new kinds, same rule (None where we aren't sure)
_ORDER2 = ["light_tank", "heavy_tank", "tank_destroyer", "half_track", "spaa", "aa_gun", "motorcycle"]
MODELS_BY_CULTURE_2 = {
    "central_european": ["Panzer II", "Tiger I", "Marder III", "Sd.Kfz. 251", "Sd.Kfz. 7/1 Flakvierling", "8.8 cm Flak 36", "BMW R75"],
    "eastern_european": ["T-60", "KV-1", "SU-85", None, None, "37 mm 61-K", "M-72"],
    "french": ["Renault R35", "Char B1 bis", "Laffly W15 TCC", "Unic P107", None, "Hotchkiss 25 mm", "Gnome-Rhône AX2"],
    "low_countries": ["T-15", None, None, None, None, "Bofors 40 mm", "FN M86"],
    "mediterranean": ["L6/40", "P26/40", "Semovente da 75/18", None, None, "Breda 20/65", "Moto Guzzi Alce"],
    "anglo_american": ["M5 Stuart", "M26 Pershing", "M10 Wolverine", "M3 half-track", "M16 MGMC", "Bofors 40 mm M1", "Harley-Davidson WLA"],
    "east_asian": ["Type 95 Ha-Go", None, "Type 1 Ho-Ni I", "Type 1 Ho-Ha", None, "Type 98 20 mm", "Rikuo Type 97"],
    "nordic": ["Stridsvagn m/38", None, "Pvkv m/43", None, "Lvkv fm/43", "Bofors 40 mm", "Husqvarna m/42"],
    "north_african": ["Light Tank Mk VI", "Churchill", "Archer", None, "Crusader AA", "Bofors 40 mm", "BSA M20"],
    "south_american": ["M3 Stuart", None, None, "M3 half-track", None, "Bofors 40 mm", "Harley-Davidson WLA"],
}


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


# items with a 3D model (tools/blender_guns.py) instead of a flat icon in the hand: name -> the texture for particles
GUNS = {"rifle": "rifle", "submachine_gun": "submachine_gun", "machine_gun": "machine_gun",
        "marksman_rifle": "rifle", "flamethrower": "flamethrower"}


# items drawn as 3D models by client/gun/PropRenderer (tools/blender_props.py); fuel and the named bombs are
# registered elsewhere (gen_item_textures.py / the bomb items) but their item models are written here too
PROPS = ["fuel", "small_arms_ammo", "artillery_shells", "ap_shells", "shell_casings", "explosives", "medical_supplies",
         "radio_set", "tyres", "engine", "aero_engine", "gun_barrel", "armour_plate", "aerial_bombs", "bomb_500kg",
         "bomb_1000lb", "bomb_2000lb", "hand_grenade"]
# block-style display: a three-quarter view in the slot, held like a block in the hands
PROP_DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
    "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.42, 0.42, 0.42]},
    "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.42, 0.42, 0.42]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.45, 0.45, 0.45]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.45, 0.45, 0.45]},
}


def prop_model(name):
    return {"parent": "minecraft:builtin/entity", "gui_light": "front", "display": PROP_DISPLAY,
            "textures": {"particle": "octocraft:item/" + name}}


def main():
    items = COMPONENTS + [i for c in EQUIPMENT.values() for i in c]
    assert set(items) == set(ICONS), set(items) ^ set(ICONS)
    for name in items:
        png(os.path.join(TEX, name + ".png"), ICONS[name]())
        if name in GUNS:                                  # drawn as a 3D model by client/gun/GunRenderer
            write_json(os.path.join(MODELS, name + ".json"),
                       {"parent": "minecraft:builtin/entity", "gui_light": "front",
                        "textures": {"particle": "octocraft:item/" + GUNS[name]}})
        elif name in PROPS:
            write_json(os.path.join(MODELS, name + ".json"), prop_model(name))
        else:
            write_json(os.path.join(MODELS, name + ".json"),
                       {"parent": "minecraft:item/generated", "textures": {"layer0": "octocraft:item/" + name}})
    for name in PROPS:
        if name not in items:
            write_json(os.path.join(MODELS, name + ".json"), prop_model(name))
    with open(LANG, encoding="utf-8") as f:
        lang = json.load(f)
    for name in items:
        lang["item.octocraft." + name] = NAMES[name]
    for cls, label in CLASSES.items():
        lang["equipment.octocraft.class." + cls] = label
    for culture, names in MODELS_BY_CULTURE.items():
        assert len(names) == len(_ORDER), culture
        for item, model in zip(_ORDER, names):
            key = f"model.octocraft.{item}.{culture}"
            if model:
                lang[key] = model
            else:
                lang.pop(key, None)
    for culture, names in MODELS_BY_CULTURE_2.items():
        assert len(names) == len(_ORDER2), culture
        for item, model in zip(_ORDER2, names):
            key = f"model.octocraft.{item}.{culture}"
            if model:
                lang[key] = model
            else:
                lang.pop(key, None)
    for culture, model in MARKSMAN.items():
        lang[f"model.octocraft.marksman_rifle.{culture}"] = model
    write_json(LANG, lang)
    write_json(os.path.join(TAGS, "components.json"), {"values": ["octocraft:" + i for i in COMPONENTS]})
    write_json(os.path.join(TAGS, "equipment.json"), {"values": ["#octocraft:equipment/" + c for c in EQUIPMENT]})
    for cls, names in EQUIPMENT.items():
        write_json(os.path.join(TAGS, "equipment", cls + ".json"), {"values": ["octocraft:" + i for i in names]})
    write_json(os.path.join(TAGS, "cloth.json"), {"values": ["#minecraft:wool", "minecraft:leather"]})
    print(f"{len(items)} items: icons, models, names, tags written")


if __name__ == "__main__":
    main()

"""
Crafting recipes for every Octocraft item a player can hold, so everything is craftable by hand (towns still make
them in bulk). Writes data/octocraft/recipe/<id>.json for the recipes below, then checks that every registered item
has a recipe and that no two recipes take the same inputs.

    python tools/gen_recipes.py

Inputs are vanilla items or Octocraft items that are themselves craftable, so every chain ends in vanilla.
"""
import collections
import json
import os
import re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "src", "main", "resources", "data", "octocraft", "recipe")
ITEMS = os.path.join(ROOT, "src", "main", "java", "dev", "octocraft", "registry", "ModItems.java")

R = {}


def ing(x):
    return {"tag": x[1:]} if x.startswith("#") else {"item": x if ":" in x else "octocraft:" + x}


def shapeless(name, out, count, *inputs, category="misc"):
    R[name] = {"type": "minecraft:crafting_shapeless", "category": category,
               "ingredients": [ing(i) for i in inputs], "result": {"id": "octocraft:" + out, "count": count}}


def shaped(name, out, count, pattern, key, category="misc"):
    R[name] = {"type": "minecraft:crafting_shaped", "category": category, "pattern": pattern,
               "key": {k: ing(v) for k, v in key.items()}, "result": {"id": "octocraft:" + out, "count": count}}


def smelt(name, out, inp, blast=True, xp=0.5):
    R[name] = {"type": "minecraft:smelting", "category": "misc", "ingredient": ing(inp),
               "result": {"id": "octocraft:" + out, "count": 1}, "experience": xp, "cookingtime": 200}
    if blast:
        R[name + "_from_blasting"] = {"type": "minecraft:blasting", "category": "misc", "ingredient": ing(inp),
                                      "result": {"id": "octocraft:" + out, "count": 1}, "experience": xp, "cookingtime": 100}


def grow(out, hint, count=2):
    """a crop: seeds and bone meal with something of the plant's kind"""
    shapeless(out, out, count, "minecraft:wheat_seeds", "minecraft:bone_meal", hint)


S = "minecraft:"
# ---- towns ----
shapeless("town_charter", "town_charter", 1, S + "paper", S + "paper", S + "paper", S + "feather", S + "ink_sac", S + "gold_ingot")
shaped("town_registry", "town_registry", 1, [" B ", "PPP", "P P"], {"B": S + "book", "P": "#minecraft:planks"})
shaped("supply_crate", "supply_crate", 2, ["PSP", "SCS", "PSP"], {"P": "#minecraft:planks", "S": S + "stick", "C": S + "chest"})

# ---- strategic materials ----
smelt("coke", "coke", S + "coal")
shapeless("steel_ingot", "steel_ingot", 1, S + "iron_ingot", "coke")
smelt("steel_ingot_from_iron", "steel_ingot", S + "iron_ingot", blast=False)
R.pop("steel_ingot_from_iron")                      # furnaces keep iron as iron: steel is iron and coke
R["steel_ingot_from_blasting"] = {"type": "minecraft:blasting", "category": "misc", "ingredient": ing(S + "iron_ingot"),
                                  "result": {"id": "octocraft:steel_ingot", "count": 1}, "experience": 0.7, "cookingtime": 400}
shapeless("coin", "coin", 4, "silver_ingot")
shapeless("latex", "latex", 2, S + "jungle_log", S + "bowl")

# ---- crops and colonial goods ----
grow("cotton", S + "string")
grow("tobacco", S + "fern")
shapeless("opium", "opium", 1, S + "poppy", S + "poppy", S + "poppy")
shapeless("coffee", "coffee", 2, S + "cocoa_beans", S + "cocoa_beans", S + "wheat_seeds")
shapeless("tea", "tea", 2, "#minecraft:leaves", "#minecraft:leaves", S + "wheat_seeds")
shapeless("spices", "spices", 2, S + "sweet_berries", S + "sweet_berries", S + "bone_meal")
shapeless("indigo", "indigo", 2, S + "cornflower", S + "cornflower")
shapeless("raw_silk", "raw_silk", 2, "#minecraft:leaves", S + "string", S + "string")
grow("rice", S + "kelp")
grow("maize", S + "dandelion")
grow("flax", S + "azure_bluet")
grow("oats", S + "short_grass")
grow("barley", S + "wheat")
grow("rye", S + "dead_bush")
grow("hops", S + "vine")
grow("jute", S + "sugar_cane")
grow("hemp", S + "bamboo")
shapeless("madder", "madder", 2, S + "rose_bush")
shapeless("cochineal", "cochineal", 2, S + "cactus", S + "red_dye")
shapeless("wine", "wine", 1, S + "sweet_berries", S + "sweet_berries", S + "sweet_berries", S + "glass_bottle")
shapeless("rum", "rum", 1, S + "sugar", S + "sugar", S + "sugar", S + "glass_bottle")
shapeless("cloth", "cloth", 1, "cotton", "cotton", "cotton")
shapeless("cloth_from_flax", "cloth", 1, "flax", "flax", "flax")

# ---- raw materials ----
shapeless("raw_silver", "raw_silver", 1, S + "raw_iron", S + "quartz")
shapeless("raw_tin", "raw_tin", 1, S + "raw_iron", S + "clay_ball")
shapeless("raw_lead", "raw_lead", 1, S + "raw_iron", S + "gravel")
shapeless("zinc", "zinc", 1, S + "raw_copper", S + "gravel")
smelt("silver_ingot", "silver_ingot", "raw_silver")
smelt("tin_ingot", "tin_ingot", "raw_tin")
smelt("lead_ingot", "lead_ingot", "raw_lead")
shapeless("bronze_ingot", "bronze_ingot", 4, S + "copper_ingot", S + "copper_ingot", S + "copper_ingot", "tin_ingot")
shapeless("brass_ingot", "brass_ingot", 3, S + "copper_ingot", S + "copper_ingot", "zinc")
shapeless("sulphur", "sulphur", 2, S + "coal", S + "yellow_dye")
shapeless("saltpetre", "saltpetre", 2, S + "bone_meal", S + "rotten_flesh")
shapeless("salt", "salt", 4, S + "water_bucket")
shapeless("kaolin", "kaolin", 2, S + "clay_ball", S + "clay_ball", S + "bone_meal")
smelt("porcelain", "porcelain", "kaolin", blast=False)
shapeless("olive_oil", "olive_oil", 1, S + "glass_bottle", S + "wheat_seeds", S + "wheat_seeds", S + "wheat_seeds")
shapeless("jerked_beef", "jerked_beef", 2, S + "cooked_beef", "salt")
shapeless("salted_provisions", "salted_provisions", 2, S + "cooked_porkchop", "salt", S + "barrel")
R["salted_provisions"]["ingredients"][-1] = ing(S + "bowl")
shapeless("rope", "rope", 2, "hemp", "hemp", "hemp")
shapeless("rope_from_jute", "rope", 2, "jute", "jute", "jute")
shapeless("palm_oil", "palm_oil", 1, S + "glass_bottle", S + "jungle_sapling")
shapeless("logwood", "logwood", 2, S + "dark_oak_log", S + "purple_dye")
shapeless("quinine", "quinine", 1, S + "jungle_leaves", S + "glass_bottle")
shapeless("gum_arabic", "gum_arabic", 2, S + "acacia_log", S + "bowl")
shapeless("camphor", "camphor", 2, S + "birch_log", S + "glass_bottle")
shapeless("naval_timber", "naval_timber", 2, "#minecraft:logs", "#minecraft:logs", "#minecraft:logs")
shapeless("tar", "tar", 2, S + "coal", S + "charcoal")
shapeless("furs", "furs", 1, S + "rabbit_hide", S + "rabbit_hide")
shapeless("whale_oil", "whale_oil", 1, S + "glass_bottle", S + "cod", S + "cod")
shapeless("guano", "guano", 2, S + "bone_meal", S + "bone_meal", S + "feather")
shapeless("ivory", "ivory", 1, S + "bone", S + "bone")

# ---- manufactured goods ----
shaped("steam_engine", "steam_engine", 1, ["SSS", "SFS", "SPS"], {"S": "steel_ingot", "F": S + "furnace", "P": S + "piston"})
shapeless("rails", "rails", 8, "steel_ingot", "steel_ingot", "steel_ingot", S + "stick")
shapeless("glassware", "glassware", 2, S + "glass", S + "glass", S + "glass")
shapeless("soap", "soap", 2, "palm_oil", "salt")
shapeless("beer", "beer", 1, "barley", "barley", "hops", S + "glass_bottle")
shapeless("spirits", "spirits", 1, "rye", "rye", "rye", S + "glass_bottle")
shapeless("cigars", "cigars", 2, "tobacco", "tobacco", "tobacco", S + "paper")
shapeless("chocolate", "chocolate", 3, S + "cocoa_beans", S + "cocoa_beans", S + "sugar", S + "milk_bucket")
shapeless("fine_cloth", "fine_cloth", 1, "cloth", "raw_silk")
shaped("cannon", "cannon", 1, ["BBB", "BBB", "W W"], {"B": "bronze_ingot", "W": "#minecraft:planks"})   # 6 bronze, as the armoury

# ---- war production ----
# 0.3 (C23): hand recipes follow the town lines and never come out cheaper than them: muskets are iron and wood, rifles
# add steel, cartridges take brass, lead and powder (or iron ball / steel cases, as the armoury's munitions family),
# the supply wagon is wood, iron and a team of remounts (no steam engine), remounts are hay, grain and tack. Ships are
# built only at a naval dockyard: their tons of timber, rope and sailcloth don't fit a crafting grid (TOWN_ONLY).
shapeless("gun_parts", "gun_parts", 2, "steel_ingot", S + "iron_ingot", S + "iron_ingot")
shaped("gun_barrel", "gun_barrel", 1, ["S", "S", "S"], {"S": "steel_ingot"})
shapeless("explosives", "explosives", 4, "saltpetre", "saltpetre", "sulphur", S + "charcoal")
shapeless("shell_casings", "shell_casings", 4, "brass_ingot", "brass_ingot")
shaped("armour_plate", "armour_plate", 1, ["SS", "SS"], {"S": "steel_ingot"})
shaped("musket", "musket", 1, ["  I", " I ", "W  "], {"I": S + "iron_ingot", "W": "#minecraft:planks"})
shaped("rifle", "rifle", 1, ["  I", "SI ", "W  "], {"I": S + "iron_ingot", "S": "steel_ingot", "W": "#minecraft:planks"})
shapeless("small_arms_ammo", "small_arms_ammo", 6, "brass_ingot", "lead_ingot", S + "gunpowder")
shapeless("small_arms_ammo_iron_ball", "small_arms_ammo", 4, "brass_ingot", S + "iron_ingot", S + "gunpowder")
shapeless("small_arms_ammo_steel_cased", "small_arms_ammo", 6, "steel_ingot", "lead_ingot", S + "gunpowder")
shapeless("uniform", "uniform", 1, "cloth", "cloth", "cloth", S + "leather")
shapeless("field_gun", "field_gun", 1, "cannon", "gun_parts", "gun_parts", "#minecraft:logs", "#minecraft:logs")
shapeless("artillery_shells", "artillery_shells", 4, "shell_casings", "explosives", S + "iron_ingot")
shapeless("ap_shells", "ap_shells", 4, "shell_casings", "explosives", "steel_ingot")
shapeless("truck", "truck", 1, "cavalry_horse", "cavalry_horse", S + "chest", S + "iron_ingot", S + "iron_ingot",
          S + "iron_ingot", S + "iron_ingot", "#minecraft:planks", "#minecraft:planks")
shapeless("radio_set", "radio_set", 1, S + "copper_ingot", S + "copper_ingot", S + "redstone", S + "iron_ingot")
shapeless("medical_supplies", "medical_supplies", 4, "cloth", "quinine", S + "paper")
shapeless("cavalry_horse", "cavalry_horse", 1, S + "hay_block", S + "hay_block", S + "wheat", S + "wheat", S + "wheat",
          S + "wheat", S + "wheat", S + "wheat", S + "leather")
TOWN_ONLY = ["clipper", "steam_clipper", "man_of_war", "ironclad"]   # built at a naval dockyard only (see above)

# ---- a fix to the period food: sausage and salt pork both took a porkchop and salt ----
FOOD_FIX = {"sausage.json": ["minecraft:porkchop", "minecraft:porkchop", "octocraft:salt"]}


def key(r):
    """what a recipe takes (to find two recipes on the same inputs)"""
    t = r["type"]
    if t == "minecraft:crafting_shapeless":
        return t, tuple(sorted(json.dumps(i, sort_keys=True) for i in r["ingredients"]))
    if t == "minecraft:crafting_shaped":
        return t, tuple(r["pattern"]), json.dumps(r["key"], sort_keys=True)
    return t, json.dumps(r["ingredient"], sort_keys=True)


def main():
    os.makedirs(OUT, exist_ok=True)
    for name in TOWN_ONLY:                             # hand recipes of the dockyard's ships are gone
        p = os.path.join(OUT, name + ".json")
        if os.path.exists(p):
            os.remove(p)
    for name, r in R.items():
        with open(os.path.join(OUT, name + ".json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump(r, f, indent=2)
            f.write("\n")
    for fname, ings in FOOD_FIX.items():
        p = os.path.join(OUT, fname)
        r = json.load(open(p, encoding="utf-8"))
        r["ingredients"] = [{"item": i} for i in ings]
        with open(p, "w", encoding="utf-8", newline="\n") as f:
            json.dump(r, f, indent=2)
            f.write("\n")

    # checks: every item made by some recipe, no two recipes on the same inputs, every octocraft input craftable
    src = open(ITEMS, encoding="utf-8").read()
    items = set(re.findall(r'register(?:SimpleItem|Item)?\("([a-z0-9_]+)"', src))
    items |= set(re.findall(r'(?:gun|equipment)\("([a-z0-9_]+)"', src))
    items |= {m.lower() for m in re.findall(r"registerSimpleBlockItem\(ModBlocks\.([A-Z_]+)\)", src)}
    items |= {m.lower() for m in re.findall(r"\b([A-Z_]+) = equipment\(\"", src)}
    all_recipes = {}
    for fname in os.listdir(OUT):
        if fname.endswith(".json"):
            all_recipes[fname[:-5]] = json.load(open(os.path.join(OUT, fname), encoding="utf-8"))
    made = {r["result"]["id"].split(":")[1] for r in all_recipes.values()}
    missing = sorted(items - made - set(TOWN_ONLY))
    seen = collections.defaultdict(list)
    for n, r in all_recipes.items():
        seen[key(r)].append(n)
    clashes = [v for v in seen.values() if len(v) > 1]
    used = set()
    for r in all_recipes.values():
        parts = r.get("ingredients") or ([r["ingredient"]] if "ingredient" in r else list(r.get("key", {}).values()))
        for i in parts:
            if i.get("item", "").startswith("octocraft:"):
                used.add(i["item"].split(":")[1])
    uncraftable_inputs = sorted(used - made)
    print(f"{len(R)} recipes written; {len(items)} items, {len(all_recipes)} recipes in all")
    print("items without a recipe:", missing or "none")
    print("recipes on the same inputs:", clashes or "none")
    print("octocraft inputs nobody makes:", uncraftable_inputs or "none")
    if missing or clashes or uncraftable_inputs:
        raise SystemExit(1)


if __name__ == "__main__":
    main()

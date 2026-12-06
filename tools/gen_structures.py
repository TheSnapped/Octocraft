"""Generates all Octocraft building structures (vanilla .nbt structure files) from code.

    python tools/gen_structures.py

Writes src/main/resources/data/octocraft/structure/<path>.nbt. Designs live in bld_*.py, helpers in
structlib.py. You can also build in game, save with a vanilla Structure Block and drop the .nbt in place.
"""
import bld_anglo
import bld_eastasian
import bld_industry
import bld_western

BUILDINGS = {
    "western_european/town_hall": bld_western.we_town_hall,
    "western_european/housing": bld_western.we_housing,
    "western_european/canteen": bld_western.we_canteen,
    "anglo_american/town_hall": bld_anglo.town_hall,
    "anglo_american/housing": bld_anglo.housing,
    "anglo_american/canteen": bld_anglo.diner,
    "east_asian/town_hall": bld_eastasian.town_hall,
    "east_asian/housing": bld_eastasian.housing,
    "east_asian/canteen": bld_eastasian.canteen,
    "industry/supply_depot": bld_western.supply_depot,
    "industry/charcoal_kiln": bld_western.charcoal_kiln,
    "industry/iron_foundry": bld_western.iron_foundry,
    "industry/small_arms_works": bld_industry.small_arms_works,
    "industry/tank_works": bld_industry.tank_works,
}

if __name__ == "__main__":
    for path, fn in BUILDINGS.items():
        fn().save(path)

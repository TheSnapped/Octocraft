"""Generates all Octocraft building structures (vanilla .nbt structure files) from code.

    python tools/gen_structures.py            # everything
    python tools/gen_structures.py french     # only paths containing "french"

Writes src/main/resources/data/octocraft/structure/<style>/<building>.nbt and checks every building for
floating blocks, unsupported attachments, holes in roofs/walls and unknown blocks (structcheck.py). The
run fails if any building has a problem. Designs: kits.py (style kits + townhouse engine), civic.py (civic
buildings from a kit), bld_europe.py, bld_anglo.py, bld_eastasian.py, bld_industry.py.
"""
import os
import shutil
import sys

import bld_anglo
import bld_eastasian
import bld_europe
import bld_food
import bld_industry
import bld_infra
import bld_military
import bld_defence
import bld_resources
import civic
import kits
import structlib

EUROPE = ["low_countries", "french", "central_european", "mediterranean",
          "eastern_european", "nordic", "north_african", "south_american"]
CIVIC = ["school", "clinic", "pub", "police_station", "market", "park"]
INDUSTRY = ["supply_depot", "motor_pool", "charcoal_kiln", "iron_foundry", "quarry", "sawmill", "brickworks", "glassworks",
            "small_arms_works", "tank_works", "munitions_plant", "explosives_works", "vehicle_plant", "aircraft_factory",
            "artillery_works", "clothing_factory"]


def _civic(name, style):
    return lambda: getattr(civic, name)(kits.KITS[style])


BUILDINGS = {}
for st in EUROPE:
    for v in range(3):
        BUILDINGS[f"{st}/housing_{v}"] = bld_europe.housing(st, v)
    for n in ["town_hall", "canteen", "church"] + CIVIC:
        BUILDINGS[f"{st}/{n}"] = _civic(n, st)
BUILDINGS.update({
    "anglo_american/housing_0": bld_anglo.housing,
    "anglo_american/housing_1": bld_anglo.housing_brownstone,
    "anglo_american/housing_2": bld_anglo.housing_painted,
    "anglo_american/town_hall": bld_anglo.town_hall,
    "anglo_american/canteen": bld_anglo.diner,
    "anglo_american/church": bld_anglo.church,
    "east_asian/housing_0": bld_eastasian.housing,
    "east_asian/housing_1": bld_eastasian.housing_nagaya,
    "east_asian/housing_2": bld_eastasian.housing_shophouse,
    "east_asian/town_hall": bld_eastasian.town_hall,
    "east_asian/canteen": bld_eastasian.canteen,
    "east_asian/church": bld_eastasian.temple,
})
for st in ["anglo_american", "east_asian"]:
    for n in CIVIC:
        BUILDINGS[f"{st}/{n}"] = _civic(n, st)
for n in INDUSTRY:
    BUILDINGS[f"industry/{n}"] = getattr(bld_industry, n)
BUILDINGS["infra/airfield"] = bld_infra.airfield
BUILDINGS["infra/port"] = bld_infra.port
BUILDINGS["infra/naval_dockyard"] = bld_infra.naval_dockyard
BUILDINGS["infra/railway_station"] = bld_infra.railway_station
BUILDINGS["infra/timber_cottages"] = bld_infra.timber_cottages
for n in bld_military.ALL:
    BUILDINGS[f"military/{n}"] = getattr(bld_military, n)
for n in bld_defence.ALL:
    BUILDINGS[f"defence/{n}"] = getattr(bld_defence, n)
for n in bld_resources.ALL:
    BUILDINGS[f"resources/{n}"] = getattr(bld_resources, n)
for n in bld_food.ALL:
    BUILDINGS[f"food/{n}"] = getattr(bld_food, n)

if __name__ == "__main__":
    only = sys.argv[1:]
    if not only and os.path.isdir(structlib.OUT):
        shutil.rmtree(structlib.OUT)          # full run: drop files of buildings that no longer exist
    for path, fn in BUILDINGS.items():
        if not only or any(o in path for o in only):
            fn().save(path)
    bld_defence.write_garrison(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources"))
    if structlib.PROBLEMS:
        print()
        print("STRUCTURE CHECK FAILED")
        for path, probs in structlib.PROBLEMS.items():
            print(f"  {path}:")
            for p in probs:
                print(f"    - {p}")
        sys.exit(1)
    print()
    print(f"structure check: all {len(BUILDINGS) if not only else 'selected'} buildings clean")

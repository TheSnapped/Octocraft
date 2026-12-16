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
import bld_chinese
import bld_indian
import bld_native
import bld_native_states
import bld_europe
import bld_food
import bld_industry
import bld_infra
import bld_military
import bld_defence
import bld_resources
import bld_plantation
import bld_works
import bld_motor
import bld_landmarks
import bld_culture
import civic
import kits
import structlib

EUROPE = ["dutch", "french", "german", "austrian", "italian", "spanish", "british",
          "russian", "swedish", "ottoman", "south_american"]
CIVIC = ["school", "clinic", "pub", "police_station", "market", "park"]
INDUSTRY = ["supply_depot", "warehouse", "charcoal_kiln", "iron_foundry", "quarry", "sawmill", "brickworks", "glassworks",
            "clothing_factory"]                 # the WW2 arms plants were removed (2026-12-10)


def _civic(name, style):
    return lambda: getattr(civic, name)(kits.KITS[style])


BUILDINGS = {}
for st in EUROPE:
    for v in range(3):
        BUILDINGS[f"{st}/housing_{v}"] = bld_europe.housing(st, v)
    for n in ["town_hall", "canteen", "church"] + CIVIC:
        BUILDINGS[f"{st}/{n}"] = _civic(n, st)
BUILDINGS.update({
    "american/housing_0": bld_anglo.housing_new_england,
    "american/housing_1": bld_anglo.housing_federal,
    "american/housing_2": bld_anglo.housing_brownstone,
    "american/town_hall": bld_anglo.town_hall,
    "american/canteen": bld_anglo.coaching_inn,
    "american/church": bld_anglo.church,
    "british/canteen": lambda: bld_anglo.coaching_inn(kits.KITS["british"]),
    "japanese/housing_0": bld_eastasian.housing,
    "japanese/housing_1": bld_eastasian.housing_nagaya,
    "japanese/housing_2": bld_eastasian.housing_shophouse,
    "japanese/town_hall": bld_eastasian.town_hall,
    "japanese/canteen": bld_eastasian.canteen,
    "japanese/church": bld_eastasian.temple,
})
for st, mod in (("chinese", bld_chinese), ("indian", bld_indian)):
    BUILDINGS[f"{st}/housing_0"] = mod.housing
    BUILDINGS[f"{st}/housing_1"] = mod.housing_huizhou if st == "chinese" else mod.housing_bazaar
    BUILDINGS[f"{st}/housing_2"] = mod.housing_shophouse if st == "chinese" else mod.housing_village
    BUILDINGS[f"{st}/town_hall"] = mod.town_hall
    BUILDINGS[f"{st}/canteen"] = mod.canteen
    BUILDINGS[f"{st}/church"] = mod.church
for st in ["american", "japanese", "chinese", "indian"]:
    for n in CIVIC:
        BUILDINGS[f"{st}/{n}"] = _civic(n, st)
for n in INDUSTRY:
    BUILDINGS[f"industry/{n}"] = getattr(bld_industry, n)
BUILDINGS["indian/bazaar"] = bld_indian.bazaar
BUILDINGS["infra/port"] = bld_infra.port
BUILDINGS["infra/naval_dockyard"] = bld_infra.naval_dockyard
BUILDINGS["infra/railway_station"] = bld_infra.railway_station
BUILDINGS["infra/timber_cottages"] = bld_infra.timber_cottages
for n in bld_military.ALL:
    BUILDINGS[f"military/{n}"] = getattr(bld_military, n)
for n in bld_defence.ALL:
    BUILDINGS[f"defence/{n}"] = getattr(bld_defence, n)
for n in ("coke_ovens", "steelworks"):           # the rest (oil, bauxite, rubber, synthetics, power) were WW2
    BUILDINGS[f"resources/{n}"] = getattr(bld_resources, n)
for n in ("livestock_farm",):                      # the others moved to farm/ and works/
    BUILDINGS[f"food/{n}"] = getattr(bld_food, n)

BUILDINGS.update(bld_native.buildings())
BUILDINGS.update(bld_native_states.buildings())
BUILDINGS.update(bld_landmarks.buildings())
BUILDINGS.update(bld_culture.buildings())

for n, fn in bld_plantation.ALL.items():
    BUILDINGS[f"farm/{n}"] = fn
for n, fn in bld_works.ALL.items():
    BUILDINGS[f"works/{n}"] = fn
for n, fn in bld_motor.ALL.items():                  # 1870 to 1913, with the tech tree
    BUILDINGS[f"motor/{n}"] = fn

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
    import entrancecheck                       # and every building can still be walked into and out of
    import watercheck                          # and its water stays in it
    if entrancecheck.main(only) | watercheck.main(only):
        sys.exit(1)

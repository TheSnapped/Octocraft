# War production: production lines, components and equipment

Status: first version (branch `feature/town-building`). Recipes and numbers are data and meant to be tuned.
Builds on the materials of RESOURCES.md (steel, coke, fuel, aluminium, rubber, copper, coal, power).

## How it plays

- A **war factory has production lines**: 1 to 3, each opened by a town level (e.g. Small Arms Works: line 1 at
  Town, line 2 at City, line 3 at Metropolis). Click the factory in the eagle view: every line shows its product
  with `<` `>` arrows to change it (or set it **Idle**), what it takes and gives per cycle, the cycle time and
  power, its status and, while retooling, a progress bar.
- **Retooling.** A line that switches products starts at 25 % output and works its way up to 100 % over
  `production.retoolMinutes` of work (common config, default 5). A product of the same **family** (rifles and
  machine guns, trucks and armoured cars...) keeps 60 % of the line's efficiency. A new factory's first line
  starts on its first product, also retooling.
- **Workers** are hired per running line (`workers` in the JSON). An idle line hires nobody; a factory with every
  line idle has no job row and says "Idle: click the building and choose what its lines make".
- **Lines feed each other.** A line takes its inputs from the factory's input bin *or* straight from what the
  factory's other lines made (gun parts -> rifles in one Small Arms Works). The factory keeps two cycles' worth
  for its own lines; the rest (and everything once the output bin is 3/4 full) is hauled out. Between
  factories, goods go through the stockpile with the haulers, and an output another factory is waiting for
  (barrels for the tank works) is fetched first.
- **Haulers are the limit of a big war economy.** In the test metropolis (8 factories, 22 running lines, 27
  haulers) most stops after a few minutes are "waiting for haulers". Keep factories close to a Supply Depot, and
  keep the stockpile below its storage limit: haulers can't unload into a full stockpile and wait.
- **Power** is per recipe (e.g. gun barrels 10 MW, airframes 20 MW), taken in building order while the line runs.
- Fixed-recipe buildings (mines, kilns, steelworks...) are unchanged: they are a factory with one line.

## The chains

| Factory | Opens | Lines | Products (per cycle) |
|---|---|---|---|
| Clothing Factory | settlement | settlement, town | Uniforms: 2 cloth (wool or leather) -> 4 uniforms |
| Small Arms Works | town | town, city, metropolis | Gun parts: 2 steel -> 4 · Rifles: 2 gun parts + 1 planks -> 4 · SMGs: 3 gun parts -> 3 · MGs: 4 gun parts + 1 steel -> 2 |
| Explosives Works | town | town, city | TNT from coal tar: 3 coal -> 2 explosives (10 MW) · TNT from petroleum: 1 fuel -> 2 (10 MW) |
| Munitions Plant | town | town, city, metropolis | Brass casings: 2 copper -> 8 · Small arms ammo: 2 casings + 1 explosives -> 8 · Artillery shells: 2 casings + 2 explosives + 1 steel -> 4 |
| Artillery Works | town | town, city, metropolis | Gun barrels: 4 steel + 1 coke -> 1 (10 MW) · Mortars: 2 gun parts + 1 steel -> 2 · AT guns: barrel + gun parts + 2 steel -> 1 · Field guns: barrel + 2 gun parts + 3 steel -> 1 |
| Vehicle Plant | city | city, city, metropolis | Engines: 4 steel + 1 copper -> 1 (10 MW) · Tyres: 2 rubber -> 2 · Trucks: engine + tyres + 3 steel + 2 planks -> 1 · Armoured cars: engine + tyres + 2 armour + 1 MG -> 1 |
| Tank Works | city | city, city, metropolis | Armour plate: 4 steel + 1 coke -> 2 (15 MW) · Engines (as above) · Tanks: engine + 4 armour + barrel + MG + 2 steel -> 1 (10 MW) |
| Aircraft Factory | city | city, city, metropolis | Airframes: 3 aluminium + 1 planks -> 1 (20 MW) · Aero engines: 2 aluminium + 2 steel + 1 copper -> 1 (20 MW) · Fighters: airframe + aero engine + 2 MGs -> 1 · Bombers: 2 airframes + 2 aero engines + 2 MGs -> 1 |

Also new: the **Quarry** (-> 12 cobblestone per 20 s) and the **Sawmill** (4 logs -> 20 planks).

The cycle times and amounts are first guesses. Cross-factory parts (explosives, barrels, MGs for vehicles and
aircraft) must be hauled, so factory placement and enough haulers and storage matter.

## Items (for the division side)

Components (`#octocraft:components`): gun parts, gun barrel, explosives, shell casings, engine, tyres, armour
plate, airframe, aero engine.

Equipment (`#octocraft:equipment`, by class `#octocraft:equipment/infantry|artillery|vehicle|aircraft`):

| Class | Items |
|---|---|
| infantry | `rifle`, `submachine_gun`, `machine_gun`, `small_arms_ammo`, `uniform` |
| artillery | `mortar`, `field_gun`, `anti_tank_gun`, `artillery_shells` |
| vehicle | `truck`, `armoured_car`, `tank` |
| aircraft | `fighter`, `bomber` |

**@Mayo19x:** one item per class for every nation, same everywhere, so a division template can ask for e.g.
`octocraft:rifle` x 300 + `octocraft:machine_gun` x 30. Stats (soft attack, armour...) are not in the items:
they belong to your division designer. The items are plain stackable items in town stockpiles, so supply lines
and the logistics carriers can move them like anything else.

**Culture names.** Each culture's real model shows in the item tooltip (the player's nation's culture) and in the
factory's line panel (the town's culture): a rifle is a *Karabiner 98k* in a Central European nation, an *M1
Garand* in an Anglo-American one, an *Arisaka Type 99* in an East Asian one. Language keys
`model.octocraft.<item>.<culture>` (en_us.json); a missing key just shows the generic name. Countries follow the
culture trucks (Central European = Germany, Eastern European = USSR, Anglo-American = USA, North African =
British kit, South American = Argentina, ...). Names we weren't sure of are left out.

## Data format

A factory lists its products under `production.recipes` and its lines under `production.lines` (format in the
comment at the top of `town/BuildingType.java`):

```json
"production": {
  "workers": 5,
  "lines": ["town", "city", "metropolis"],
  "recipes": [
    { "id": "gun_parts", "name": "Gun parts", "family": "small_arms", "cycle_seconds": 20,
      "inputs": { "octocraft:steel_ingot": 2 }, "outputs": { "octocraft:gun_parts": 4 } },
    { "id": "rifle", "name": "Rifles", "family": "small_arms", "cycle_seconds": 20, "power": 0,
      "inputs": { "octocraft:gun_parts": 2, "#minecraft:planks": 1 }, "outputs": { "octocraft:rifle": 4 } }
  ]
}
```

Items, icons, names and tags are generated by `python tools/gen_equipment.py` (edit the tables there, then run
it). The Artillery Works and Clothing Factory buildings are in `tools/bld_industry.py`.

## Code map

| Where | What |
|---|---|
| `town/BuildingType.java` | `Recipe`, `Production.lines/recipes`, `selectable()`, `lineTier(i)` |
| `town/Lines.java` | running lines, workers per line, combined inputs, `set` (retooling), `retool` |
| `town/PlacedBuilding.java` | `Line` state per building (recipe, cycle, efficiency, staffed, status), saved and synced |
| `town/TownService.java` | `produce` / `runLine` (one second of every line), `setLine` |
| `town/Hauling.java`, `town/Labour.java` | inputs and job places from the running lines; goods for sibling lines stay |
| `network/SetLinePayload.java` | client -> server: set a line's product |
| `client/town/TownBuildMode.java` | `drawLines` (line panel), `stepLine` (arrows) |
| `war/EquipmentItem.java`, `registry/ModItems.java` | the items; tooltip with the culture model name |

Test: `./gradlew runDevtest -Ptests=production` builds a metropolis with every war factory, sets all lines and
logs every line and the goods made after 20 s, 2 and 6 minutes (screenshots `oc_prod_*`). Last run, after 6
minutes: 68 rifles, 7 MGs, 112 ammo, 36 shells, 56 uniforms, 8 trucks, 1 tank, 4 fighters.

## Not done yet

- Divisions don't use the equipment yet (Mayo19x's phase 4).
- No aviation fuel, optics or radios; chemistry is one step (coal or fuel -> TNT).
- Balance: amounts, cycle times and line counts are first guesses.

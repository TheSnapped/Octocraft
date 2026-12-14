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
- **Lines feed each other through the stockpile** (0.3: there are no haulers and no factory bins any more). At the
  end of a cycle the line's own workers take its inputs from the stockpile and put its outputs into it. Each cycle
  costs its work (`cycle_seconds`, slowed by retooling, damage, staffing, hunger and laws, times the
  `production.productionRate` config, default **0.8**) plus the walk for its goods: the round trip to the nearest
  store (town hall, Supply Depot, Warehouse; faster on town roads) x the cycle's items / (16 x workers). So a
  factory far from a store is slower, and a warehouse by the works pays. A full stockpile stops a line ("stockpile
  full: build a depot or warehouse").
- **Stop at N in stock** (C15): each line (a fixed-recipe building's one line too) has a cap, set with -/+ in the
  building panel (no cap, 32, 64 ... 25,000): the line stands while the stockpile holds that many of its first
  product.
- **Pause** (C17): every building that makes something has a Running / PAUSED button. Paused, its lines stand and
  its job places go away, so its workers move to other jobs.
- **Ledger** (C17): every item made and used, per town per day (last 5 days), in `TownState.ledger`: production,
  gathering, land work (made); production inputs, food, luxuries, construction supplies fetched (used). The TOWN
  panel in the eagle view shows today and the day before.
- **Power** is per recipe, taken in building order while the line runs.
- Fixed-recipe buildings (mines, kilns, steelworks...) are a factory with one line.
- **Bonded workers** (slavery) are put only on plantations and mines (they are those buildings' extra hands); a town
  without either can't use them. They eat 1.5 rations each (their guards' share).

## 0.3 military and farm lines (C13, C23-C25, B9)

| Building | Line | Per cycle |
|---|---|---|
| Armoury | Rifle-muskets | 2 iron + 1 planks -> 2 muskets, 15 s (cheaper than rifles) |
| Armoury | Breech-loading rifles | 2 iron + 1 steel + 1 planks -> 2 rifles, 20 s |
| Armoury | Cartridges (munitions family) | 1 brass + 1 lead + 1 powder -> 8 |
| Armoury | Cartridges, iron ball | 1 brass + 1 iron + 1 powder -> 6 (no lead) |
| Armoury | Cartridges, steel-cased | 1 steel + 1 lead + 1 powder -> 8 (no brass) |
| Armoury | Supply wagons | 8 planks + 4 iron + 2 cavalry remounts -> 1 Supply Wagon (`octocraft:truck`), 60 s |
| Farm | Poultry | -> 3 chicken, 4 eggs, 2 feathers, 20 s (look: `farm/poultry_farm`) |
| Farm | Stud farm | 2 hay + 6 wheat -> 1 cavalry remount, 60 s (the armoury no longer makes horses) |
| Farm | Saltpetre beds | 1 hay (straw and manure) -> 2 saltpetre, 40 s, anywhere (a deposit mine: 4 per 30 s) |
| Naval Dockyard | ships | fewer kinds, all European: clipper = timber, rope, sailcloth; steam clipper + an engine; man-of-war + 20 cannon; steam frigate = timber, rope, sailcloth, 10 cannon, an engine; ironclad = steel, timber, 4 engines, 12 cannon; monitor = steel, timber, an engine, 2 cannon |

Hand crafting follows the lines and is never cheaper (`tools/gen_recipes.py`): muskets iron + planks, rifles add
steel, cartridges brass + lead + powder (6; iron-ball 4, steel-cased 6), cannon 6 bronze, the supply wagon 2
remounts + 4 iron + planks + a chest (no steam engine), remounts 2 hay + 6 wheat + leather. Ships are built only at a
dockyard (no hand recipe: their tons of timber don't fit a grid). The farm and armoury lines are mirrored in
`tools/consolidate_buildings.py` (GROUPS).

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

The cycle times and amounts are first guesses. Cross-factory parts go through the stockpile, carried by each
factory's own workers, so factory placement near a store and enough storage matter.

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
| `town/Hauling.java`, `town/Labour.java` | the walking times of carrying (sites, lines, gathering); job places from the running lines |
| `network/TownOpPayload.java` | client -> server: discard stock, pause a building, a line's cap |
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

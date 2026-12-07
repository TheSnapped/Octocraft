# Town building (city builder framework)

Status: framework, branch `feature/town-building`. Everything below is meant to be changed; most of it is
data (JSON + structure files), not Java.

## How it plays

1. **Get a town.** Use a **Town Charter** on the ground: a window asks for the name, then a town hall is
   built facing you. A nation's towns are always built in its **culture's style** (Low Countries, French,
   Central European, Eastern European, Nordic, Mediterranean, North African, Anglo-American, South American,
   East Asian); there is no choice. Only a player without a nation picks a style in that window.
   Or find an **abandoned town centre** in the world and use the charter on its **Registry Desk** to take
   it over (its style is detected from the building).
2. **Press `B`** for the eagle view: a top-down camera over your town (WASD / screen edges pan, Q/E or
   middle-drag rotate, scroll zoom, Esc or `B` leaves). First person stays for looking around.
3. **Build.** Pick a building on the left (categories fold open; scroll the list with the mouse wheel),
   place the ghost on town land (`R` rotates, Shift+click keeps placing). Buildings with several designs
   (housing has three per style) pick one at random; `V` cycles, Shift+`V` goes back. The site is built
   block by block in the town's style, paid from the **town stockpile**.
4. **Roads.** Pick a road type under ROADS, set the width with keys `2`-`5` (or the panel buttons), click
   start and end. Segments chain from the last end; Shift snaps to 45°. Right-click cancels. Roads follow
   the terrain and wider roads get a curb/edge block. Max 64 blocks per segment. The road ghost is a
   flat plate on the ground.
   **Long roads and railways** are drawn on the world map (N): **Roads & Rail** at the bottom left, pick
   the type and width, click waypoints (they snap to your towns, your lines' ends and points along your
   lines, for junctions), then **Build**. Right-click undoes a point, Shift+right-click removes one of your
   lines (unbuilt stretches are refunded; built road stays), Esc clears. Each leg is a straight line through
   your own or unclaimed land (never another nation's), max 64 points and 40,000 blocks per line. It's cut
   into stretches of up to 128 blocks, each handed to the nation's nearest town that may build the type; that
   town's builders lay its stretches one after another and its haulers carry the supplies out to the work
   face, so lines far from towns go slower. Finished stretches show on everyone's map, your unbuilt ones
   dashed. **Water is bridged** (any road, town or world map): a deck just above the surface, piers down to
   the bed every 8 blocks on the centre line, railings on both sides of a track and on roads 4+ wide. Each
   bridge column adds the type's `bridge_cost_per_10_blocks` / 10 on top of the road cost.
**Logistics between towns.** Open **Logistics** on the world map (bottom left). A **supply line** moves one
   item from one of your towns to another: *keep stocked at N* (tops the destination up) or *send N per day*,
   by a chosen carrier or the fastest available. Each town also has **auto-supply** (on by default): when its
   construction is short of a building supply, the nation's other towns with a surplus send it. Carriers
   (`logistics_carrier/*.json`) need a terminal in both towns, and each terminal is the base for a fleet:
   Supply Depot - 4 horse wagons (roads or across country, no fuel), Motor Pool - 6 trucks (roads, fuel),
   Railway Station - 2 freight trains (railways only, coal, up to 60,000 items: about 40 wagons), Port - 2
   cargo ships (sea lanes found over the sea mask, coal). Goods physically leave the source stockpile,
   travel the real path at the carrier's speed (road types have a `speed` factor) and are unloaded at the
   destination (what doesn't fit goes back); the vehicles then return home. The road and rail networks are
   your nation's finished world-map lines plus town roads; ends within 4 blocks join and a line ending on
   another forms a junction. Terminals must be within 96 blocks of a road (24 of a railway). Shipments show
   on the world map (hover for cargo and time) and, near players, in the world: real-scale models drawn
   along the shipment's path (`client.rail`). Trains are the nation's culture's locomotive and tender with
   wagons chosen by cargo (`rail.Consist`: tank, open with coal/ore/stone/sand, covered; ~1500 items a
   wagon, up to 40, brake van last). Trucks are each culture's army cargo truck (Opel Blitz, ZIS-5V,
   Renault AHN, FN 63C, Fiat 626, Ford G8T, Isuzu Type 94, Volvo LV, Bedford OY, Chevrolet), wagons the Hf.1
   field wagon with a two-horse team; drivers wear the culture's uniform colour. Railways are 5 wide; their
   centre line is a `track_bed` block whose block entity holds its piece of the true line, and
   `TrackRenderer` draws sleepers and standard-gauge rails along it, ramping over block steps.
   Models are made by Python (`tools/trains.py`, `tools/road_vehicles.py`, textures `tools/gen_train_textures.py`)
   into `assets/octocraft/train_models/*.json` (quads, UVs in metres; textures repeat); previews:
   `python tools/render_trains.py <dir>` and `python tools/render_road.py <dir>`.
5. **Stockpile and building supplies.** Deliver items to a **Supply Crate** (right-click or hoppers).
   Costs are in **building supplies** (wood, stone, brick, glass, metal); each counts several items, e.g.
   brick = bricks block 4, brick 1, mud bricks 4, terracotta 4. Supply totals show first in the stock bar.
6. **Town levels.** Settlement → Town → City → Metropolis. The **Develop** button (top right) shows what
   the next level needs (population, buildings) and costs; "Develop now" pays and expands the town land.
   Levels also unlock buildings and road types.
7. **Citizens.** Residents walk around town (one entity per resident, capped by config) in clothing that
   matches the town's style. They only exist while a player is nearby and are not saved.
8. **Jobs.** The **JOBS** button (top bar, left of Develop) lists the town's work: every construction site
   and road, every production line, gathering wood and stone, and services (the buildings' `jobs`). Each row
   shows villagers on it / places. Jobs fill **automatically** (fixed jobs first, then everyone else spread
   one at a time over the rest); `-`/`+` **fixes** a number, the AUTO/FIXED tag switches back. So a new
   settlement of 4 can put 2 on gathering and 2 on its first houses.
9. **Hauling.** Goods move physically: gathered goods pile up at the gathering grounds, factories have input
   and output bins, building sites only use materials that were carried there. **Haulers** (the first job
   filled) walk loads of 16 items (32 supply units for sites) between the nearest storage building (town
   hall, depots) and the other end, faster along finished roads. Trips are saved. The job's places are an
   estimate of what the town's flows need. Status lines say what waits: "Waiting for brick to be hauled
   here", "Output full: needs haulers", "Gathering grounds full: needs haulers".
10. **Food.** Everyone eats 0.2 food units a minute from the stockpile (bread 2, beef 3, cod 2, berries 1...,
   the `food` building supply). Sources: foraging (a gathering job), wheat farm → bakery (wheat + firewood →
   bread), livestock farm (beef, leather), fishery (needs water). A capital starts with 60 bread and convoys
   carry food. Without food the town goes **hungry**: hunger rises over two minutes, everyone works up to
   half as fast, happiness falls (up to -30) and the town stops growing. Nobody dies; hunger fades over a
   minute once food is back.
11. **Homes and night.** Citizens have a home (a housing building). At night most walk home and go inside;
   a few stay out.
   - Construction speed = builders on the site (4 on a building / 3 on a road = one block per build tick).
     A site nobody is assigned to waits ("No builders assigned").
   - Gatherers bring raw materials into the stockpile, up to 6 per resource. Per worker per minute on
     average land: timber 2 logs, stone 6 cobblestone, clay 4 clay balls, sand 6, iron ore 1.5 raw iron.
   - **Land richness** scales that from 0.5x (poor) to 2x (rich), from a survey of the town's land every few
     minutes: trees for timber, bare rock for stone, water/swamp/river/clay for clay, sand/beach/desert for
     sand, hills/mountains/rugged ground for iron. Every town can gather everything, so a first settlement
     works anywhere; the job list marks "(rich land)" / "(poor land)".
   - Production lines run at staffed/needed speed as before.
9. **The supply chain.** Brick, glass and metal are made, not gathered:
   | Gather | Factory | Recipe (per cycle) | Supply |
   |---|---|---|---|
   | timber | Charcoal Kiln | 4 logs -> 4 charcoal | fuel |
   | clay + fuel | Brickworks | 4 clay + 1 coal/charcoal -> 4 brick | brick |
   | sand + fuel | Glassworks | 2 sand + 1 coal/charcoal -> 2 glass | glass |
   | iron ore + fuel | Iron Foundry | 3 raw iron + 1 coal/charcoal -> 3 iron ingots | metal |

   Bootstrapping: **Timber Cottages** (housing 8), the Charcoal Kiln and the Brickworks cost only wood and
   stone, so a new settlement goes gather -> cottages + kiln + brickworks -> bricks -> proper housing,
   glassworks, foundry. Clay balls no longer count as brick: clay has to be fired.
   The glassworks is available to settlements: the canteen needed to become a town costs glass.
   - Walking citizens go to their job's post (the site, the factory door, trees or bare stone on the town's
     land) and work there; the rest wander. Tuning: `town/Labour.java`.

## Debug commands (operators, permission level 2)

They act on the town you stand in, else the nearest town.

| Command | What |
|---|---|
| `/octocraft town supplies <amount> [supply]` | add building supplies (all, or one: wood, stone, brick, glass, metal) |
| `/octocraft town finish` | finish every construction site and road at once |
| `/octocraft town population <count>` | set the population |
| `/octocraft town tier <tier>` | set the level (settlement, town, city, metropolis) and expand the land |
| `/octocraft town info` | print stats, supplies and sites |
| `/octocraft town give <item> <amount>` | put any item into the stockpile (e.g. coal for trains) |
| `/octocraft train spawn [culture] [cargo]` | a test train down the nearest railway, past you (cargo: coal, ore, stone, sand, oil, goods, mixed); moves nothing real |
| `/octocraft convoy spawn <wagon\|truck> [culture]` | a test convoy of 4 down the nearest road |
| `/octocraft train clear` / `convoy clear` | remove test trains and convoys |

## Buildings

| Category | Buildings |
|---|---|
| Housing | Workers' Housing (3 designs per style) |
| Services | Workers' Canteen, Market Hall, Park, Pub, Church, School, Clinic, Police Station |
| Industry | Charcoal Kiln, Iron Foundry, Quarry, Sawmill, Brickworks, Glassworks |
| Military | Clothing Factory, Small Arms Works, Explosives Works, Munitions Plant, Artillery Works, Vehicle Plant, Tank Works, Aircraft Factory |
| Logistics | Supply Depot |

Services and housing have their own design per style; industry and military share one design. The military
factories have **production lines** where the player picks each line's product: see **docs/PRODUCTION.md**.

## Config (`config/octocraft-common.toml`)

| Key | Default | What |
|---|---|---|
| `towns.charterFoundsTowns` | true | Charter on the ground founds a new town |
| `towns.generateTownCentres` | true | Abandoned town centres generate in new chunks |
| `towns.minChunksBetweenTowns` | 12 | Spacing between town centres |
| `towns.growthSeconds` | 20 | Seconds between population changes |
| `towns.citizensPerTown` | 24 | Max walking citizens per town (0 = none) |
| `construction.ticksPerBlock` | 4 | Build speed (20 ticks = 1 s) |
| `construction.requireMaterials` | true | Construction uses the stockpile |

## Data folders (all in `src/main/resources/data/octocraft/`, `/reload` picks up changes)

| Folder | One file = | Key fields |
|---|---|---|
| `building_supply/` | a supply category | `name`, `icon`, `order`, `items` (item or `#tag` → units) |
| `town_level/` | a level (`town`, `city`, `metropolis`) | `description`, `population`, `buildings` (id → count), `cost` (supply → amount) |
| `town_road/` | a road type | `name`, `surface`, `edge`, `edge_min_width`, `min_tier`, `order`, `cost_per_10_blocks`, `bridge_deck`, `bridge_pier`, `bridge_railing` (blocks; spruce if absent), `bridge_cost_per_10_blocks` (default wood 10) |
| `town_style/` | a style | `name`, `description`, `order`, `citizen_skins` |
| `town_building/` | a building | see below |
| `structure/<style>/` | building templates per style | `.nbt`, front door faces south (+Z), y=0 is the foundation |

Building example (format documented at the top of `town/BuildingType.java`):

```json
{
  "name": "Workers' Housing",
  "category": "housing",
  "structures": {
    "low_countries": ["octocraft:low_countries/housing_0", "octocraft:low_countries/housing_1"],
    "east_asian": "octocraft:east_asian/housing_0"
  },
  "description": "Homes for factory workers, built in the town's style.",
  "min_tier": "settlement",
  "cost": { "brick": 120, "stone": 60, "wood": 90, "glass": 20 },
  "effects": { "housing": 24 }
}
```

- Use `"structure"` instead of `"structures"` for one template shared by all styles (the factories do this).
- A style maps to one template or a list of designs (the player cycles them with `V`).
- A style without its own template falls back to another one.
- `production` with `recipes` and `lines` makes a factory with selectable production lines (docs/PRODUCTION.md).
  Without `inputs`/`outputs`/`recipes` it hires workers and shows "awaiting production orders".
- Effect keys: `housing`, `jobs`, `storage`, `quality_of_life`, `happiness` (see `town/TownStats.java`).

**New style:** add `town_style/<id>.json`, templates in `structure/<id>/`, list them under `structures`
in each building, and skins `assets/octocraft/textures/entity/citizen/<id>_<n>.png` (n = 0 to
`citizen_skins`-1, standard 64x64 player skin layout).

**Generators:** the bundled buildings and skins are made by Python scripts in `tools/`:
`python tools/gen_structures.py [filter]` builds every building, and `python tools/gen_skins.py` the
citizen skins. You can also build in game and save with a vanilla Structure Block.

| File | What |
|---|---|
| `kits.py` | style kits (materials, windows, shutters, roofs) and the `townhouse()` engine: rows of narrow houses with mansard, eaves, flat or stepped/bell gable tops |
| `civic.py` | town hall, canteen, church, school, clinic, pub, police station, market, park from a kit |
| `bld_europe.py` | the three housing designs of each row-house style (European, North African, South American) |
| `bld_food.py` | wheat farm, livestock farm, bakery, fishery |
| `bld_anglo.py`, `bld_eastasian.py` | hand-made Anglo-American and East Asian buildings |
| `bld_industry.py` | industry and military halls |
| `structlib.py` | block helpers (lanterns, ladders, furniture, roofs, towers) |
| `structcheck.py` | **visual check**, run on every saved building; the run fails if anything is wrong |

The check finds: unknown blocks or block states (against `blockstates.json` from the game jar), floating
blocks (not connected to the ground), lanterns/banners/ladders/doors with nothing to hang on, empty cells
in the foundation, and holes in walls and roofs. For the hole check a building declares its rooms with
`b.room(...)` and roof spaces with `b.attic(...)`; every column of a room must be closed up to the roof.
Intentional openings (doorways, gates, chimneys) are declared with `b.opening(...)`, open-air buildings
(market, park) set `b.open_air = True`.

## Code map

| Package | What |
|---|---|
| `world` | **Shared contract.** `TownRecord` (id, name, nation, centre, claims, tier), `SettlementTier` (settlement/town/city/metropolis, claim radius) and `OctoWorld` (saved per world, synced). Nation = founder's player UUID until nations exist. |
| `town` | City builder: `Defs` (supplies, levels, roads, styles from JSON), `BuildingType(s)`, `TownState` (stockpile, buildings, roads, style, population), `TownService` (found, take over, construct, roads, develop, produce, grow, sync), `Placement` (shared client/server rules), `PlacedRoad`, `Ground`. |
| `citizen` | `CitizenEntity` (walks between buildings) and `Citizens` (spawns/removes them to match population). |
| `client.camera` | **Shared top-down camera.** `TopDownCamera`, `CameraMode` (interface), `TopDownScreen` (input). |
| `client.town` | `TownBuildMode`: the town-planning mode (HUD, ghosts, roads, develop panel). |
| `client` | `StylePickerScreen` (founding), `CitizenRenderer`. |
| `command` | `TownCommands`, `TrainCommands`: the debug commands. |
| `logistics` | `LogisticsService` (supply lines, auto-supply, dispatch, freight movement), `Network` (road/rail graph, Dijkstra), `SeaRoutes`. |
| `rail` | `TrackBedBlock(Entity)` (railway centre line), `Consist` (wagons for a cargo). |
| `client.rail` | `TrainModels` (model loader), `TrackRenderer`, `TrainRenderer`, `RoadVehicleRenderer`. |
| `worldgen` | Abandoned town centre structure (random style; biomes and spacing in `data/octocraft/worldgen`). |

### For the strategic map: adding a camera mode

Implement `CameraMode` (all methods are optional) and enter it:

```java
TopDownCamera.INSTANCE.enter(new StrategicMapMode(), x, z);
```

The camera does movement, picking (`cam.pick(mouseX, mouseY)`) and the input screen; the mode draws its
world overlay in `renderWorld` and its UI in `renderHud`. Town roads are 2-5 blocks wide like map roads,
and `Ground.groundY` is the shared "surface height" helper.

## Testing

`./gradlew runDevtest -Ptests=<scenarios>` (comma-separated):

| Scenario | What |
|---|---|
| `town` | flat world: found, place 5 buildings, two roads, build, develop to Town, small arms works, debug commands |
| `styles` | one finished town per style with citizens, street and eagle screenshots |
| `picker` | the style picker window |
| `gallery` | every design of every building, one screenshot each (`oc_gal_*`) |
| `ui` | the HUD at 1600x900, 1280x720, 1024x768 and 1920x1080 (menus, level panel, tooltip) |
| `worldgen` | normal world: locate and take over a generated centre |
| `production` | a metropolis with every war factory: sets all production lines, logs what each line makes over 6 minutes |

The city-builder scenarios found towns without a nation (they turn `townsNeedNation` off in memory for the run).
Screenshots go to `run-devtest/screenshots/oc_*.png`, results to the log (`DEVTEST` lines).

## Not done yet / open questions

- Charter and town ownership: to be settled when merging with the map/RTS branch.
- War production balance (amounts, cycle times, line counts) is a first guess; see docs/PRODUCTION.md.
- Road access is not required for buildings yet.
- Work is by rate (a walker at a site doesn't place the blocks itself, haulers' trips are simulated in
  `Hauling` and the walkers only show them); the numbers live in `TownState` (`assigned`, `workers`, `trips`)
  and `Labour`.
- Vehicles glide (no leg or wheel animation yet), drive on the road's centre line and float over trees or
  overhangs (heights from the heightmap). Ships have no model yet. Railway beds follow the terrain block by
  block (no levelling). Railways built before the track bed keep vanilla rails until rebuilt.
- Model files are JSON (~7 MB); a binary format would shrink them.
- World-map lines are straight between waypoints (no auto-routing) and can't cross foreign land yet (no
  transit agreements).

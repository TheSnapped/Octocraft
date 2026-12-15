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
   place the ghost on town land (`R` rotates, Shift+click keeps placing). The site gets a level pad at the median ground
   height under it: foundations filled down to the ground and trees and natural ground over it cleared when it's placed,
   the rest dug out as it's built; sites where the ground varies by more than `buildingMaxRelief` (8) blocks are refused. Buildings with several designs
   (housing has three per style) pick one at random; `V` cycles, Shift+`V` goes back. The site is built
   block by block in the town's style, paid from the **town stockpile**.
4. **Roads.** Pick a road type under ROADS, set the width with keys `2`-`5` (or the panel buttons), click
   start and end. Segments chain from the last end; Shift snaps to 45°. Right-click cancels. When work starts
   the road is surveyed: one height line along it (the ground averaged over 3 blocks either way, never a step of
   more than a block, straight across water from bank to bank so bridge ends ramp up to the deck). The whole width
   is laid at that height, built up with dirt below and cleared of natural ground, plants and tree trunks above (4
   blocks, further up a trunk or a cutting); anything built (a player's blocks, another road where two cross) is
   left alone. **Steep ground:** where it's steeper than `roadMaxGrade` (0.3 per block, plus `roadMaxBump` 3) the line
   keeps to that grade by itself. Hills and valleys that stand in the way are taken whole, straight through or over:
   - a **viaduct** where the line runs more than 5 blocks over the ground: the bridge deck, railings, and piers every 8 blocks;
   - a **cutting** through a rise, or a **tunnel** where there are 3 or more blocks of rock over the headroom (4 blocks,
     5 for railways). Tunnels have a brick roof, walls bricked off against water, lava, sand and gravel, and a lantern
     every 12 blocks. They pass under ponds on the hill. Wagons and trains drive through them.
   Viaducts cost the same as bridges; each 10 tunnel columns cost 12 stone and 4 wood on top of the road. The road panel
   shows the lengths before you build. A road is refused only when its two ends are too far apart in height for its
   length ("Too steep: its ends are N blocks apart in height over M"). World-map lines are surveyed when the builders
   get to each stretch, and stretches meet at the same height. `roadStructures = false` in the config brings back the
   old rule (steep ground refuses the road). Wider roads get a curb/edge
   block. Max 64 blocks per segment. The road ghost is a
   flat plate on the ground.
   **Long roads and railways** are drawn on the world map (N): **Roads & Rail** at the bottom left, pick
   the type and width, click waypoints (they snap to your towns, your lines' ends and points along your
   lines, for junctions), then **Build**. Right-click undoes a point, Shift+right-click removes one of your
   lines (unbuilt stretches are refunded; built road stays), Esc clears. Each leg is a straight line through
   your own or unclaimed land (never another nation's), max 64 points and 40,000 blocks per line. It's cut
   into stretches of up to 128 blocks, each handed to the nation's nearest town that may build the type; that
   town's builders lay its stretches one after another and fetch the supplies out to the work face
   themselves, so lines far from towns go slower. Finished stretches show on everyone's map, your unbuilt ones
   dashed. **Water is bridged** (any road, town or world map): a deck just above the surface, piers down to
   the bed every 8 blocks on the centre line, railings on both sides of a track and on roads 4+ wide. Each
   bridge column adds the type's `bridge_cost_per_10_blocks` / 10 on top of the road cost.
**Logistics between towns.** Open **Logistics** on the world map (bottom left). A **supply line** moves
   goods from one of your towns to another (or a trade partner's): *keep stocked at N* (tops the destination
   up) or *send N per day*, by a chosen carrier or the fastest available. A line may carry **several kinds of
   goods** (up to 8): pick an item and amount, *+ Add to cargo*, repeat; each dispatch fills the vehicles up
   to their capacity across all of them (old single-item lines load as one-entry lines). **Leaves from**
   picks which of the source town's depots, stations or ports the vehicles start from (default *any*: the one
   with most vehicles in); fleets are counted per terminal. The form's choices are drop-down lists
   (`client/Dropdown`), and the lines and towns lists scroll (`client/Scroller`). Each town has
   **auto-supply**: when its construction is short of a building supply, other towns with a surplus send it.
   *Off*, *domestic* (default: the nation's own towns) or *domestic + allies*: allies' and trade partners'
   towns may send too, but only towns that are themselves set to *domestic + allies* (the setting is also the
   town's consent to share). Their own wagons bring it. Carriers
   (`logistics_carrier/*.json`) need a terminal in both towns, and each terminal is the base for a fleet:
   Supply Depot - 4 horse wagons (roads, no fuel), Motor Pool - 6 trucks (roads, fuel),
   Railway Station - 2 freight trains (railways only, coal, up to 60,000 items: about 40 wagons), Port - 2
   **steamers** (the steam clipper; sea lanes found over the sea mask, 15 coal per 1000 blocks) and 2 sailing
   **clippers** (no coal, slower; wind isn't simulated). A remote supply depot's panel has a tick box per item:
   untick to keep it out (a depot for one resource); unticked items are kept at 0 and not delivered.
   **Riding along**: right-click a moving convoy vehicle of your nation (or an ally's) to take a free seat (a
   place beside a wagon's driver, the guard's van of a goods train, a merchant ship's crew places); sneak to
   get off. When the vehicle goes (trip over, out of sight, dropped out) riders are set down on dry ground
   near by. Goods physically leave the source stockpile,
   travel the real path at the carrier's speed (road types have a `speed` factor) and are unloaded at the
   destination (what doesn't fit goes back); the vehicles then return home. The road and rail networks are
   your nation's finished world-map lines plus town roads; ends within 4 blocks join and a line ending on
   another forms a junction, as do lines crossing in an X. Road carriers keep to the roads: terminals must be within 32 blocks of a road (24 of a railway), and the short way from the yard to the road is found over the ground at dispatch (round buildings, water and trunks; no way, no trip). Shipments show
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
   Storage: town hall 2,000, market 500, port 3,000, **Supply Depot 25,000** (a forward depot over 192 blocks
   out keeps its own store of 25,000), **Warehouse 50,000** (from town level; brick bonded store,
   `structure/industry/warehouse`). In the stock bar: left-click takes a stack, right-click one, **shift +
   right-click twice throws all of that item out**. Items nothing in the economy uses (no production line,
   supply, unit, garrison or vehicle takes them: `town/Uses`) show their count in red; the TOWN panel lists them
   with a "throw all of these out" button.
   **Never spend (0.3):** a building supply is paid with the most valuable matching items first; **Ctrl + click**
   a good in the stock bar to keep it back from every generic supply (e.g. no gold for "metal"), again to allow
   it. Kept-back goods show a red x; the supply tooltips and the TOWN panel list them (click there to allow).
   Saved per town (`neverSpend`).
   **Stock at a glance (0.3):** hover a town in the *Towns* screen, or hover / click (pins it) an own town's dot
   on the world map, for its supplies, its biggest stocks and today's made / used (from the ledger). No build
   menu needed; it uses the town data the client already has (`client/TownStockPanel`).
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
   **Priority (0.3):** a construction site, repair, road or earthwork has High / Normal / Low priority (buttons
   in its panel, ▲/▼ in the jobs list). High sites get their full crews before anyone is spread and fetch
   supplies first when stock is short; Low sites get builders only once every other site has its crew.
   **Names (0.3):** a placed building can be renamed (Rename in its panel; blank = its type's name); the name
   shows in its panel, tooltips, job rows and the bottleneck list.
   **Pathways (0.3):** when a building is finished the town queues a narrow (1 wide) dirt path from its door to
   the nearest road or the town hall door, routed around building footprints (grid A*, `town/TownPaths`), as a
   Low priority road site; it costs builders and stone like any road. TOWN panel: *Pathways to new buildings*
   on/off (default on, saved per town). Buildings finished before 0.3 get none.
9. **Carrying (no haulers since 0.3).** Every job carries its own goods (`town/Hauling`). The stockpile
   stands at the town hall, the depots and the warehouses; workers walk to the nearest of them, faster along
   finished town roads (4.5 blocks/s off road, 7 on, times `citizenSpeed`; 1.5x faster since 0.3), so roads and a store near the
   works still pay.
   - **Builders** (new buildings, repairs, roads) fetch their site's supplies: when a supply the site still
     needs runs low on the site and the stockpile has some, half the crew walks to the nearest store and back
     (the site goes on at half speed meanwhile) and brings 32 units a builder of each supply still needed.
     Status: "Waiting for Brick (builders fetching it from the stockpile)" / "(none in the stockpile)".
   - **Production workers** take each cycle's inputs from the stockpile and put the outputs back: a cycle
     costs its work plus the walk for its goods (round trip x items / (16 x workers)).
   - **Gatherers** and **land labourers** carry what they fell or dig in loads of 16 between the work and the
     store; with the stockpile full they wait ("Stockpile full: gatherers wait").
   - Old saves: goods at the gathering grounds, in factories' bins and in haulers' arms go back into the
     stockpile on load; a repair's leftovers saved under a supply id ("wood", the "air" items) are turned back
     into items at the first tick, and anything else that isn't an item is dropped (logged).
10. **Food.** Everyone eats 0.2 food units a minute from the stockpile (bread 2, beef 3, cod 2, berries 1...,
   the `food` building supply), times `foodConsumption`. Meals go round the foods in stock one item at a time,
   so a town with bread, fish and cheese eats all three; what was eaten in the last ten minutes or so counts for
   the **food variety** need. Sources: foraging (a gathering job), farm lines (grain, potatoes, cattle, sheep,
   dairy, **poultry**: chicken, eggs, feathers), the kitchen's dishes, fisheries (need water). A capital starts
   with 60 bread and convoys carry food. Without food the town goes **hungry**: hunger rises over two minutes,
   everyone works up to half as fast, the "enough food" need costs up to -30 and the town stops growing. Nobody
   dies; hunger fades over a minute once food is back. Bonded workers eat 1.5 rations each (theirs and their
   guards' share).
   **Luxuries** (tobacco, coffee, tea, sugar, wine, cigars...: the `luxury` supply) are used at 0.3 units a
   person a minute (a town of 100 goes through ~15 pieces a minute). Supplied, satisfaction rises over two
   minutes and gives up to +12 happiness and up to +10 % work speed (all work); without, it fades over four.
11. **Happiness** (one score, 0-100; quality of life was folded into it in 0.3). Above 50 the town grows,
   below 30 people leave. It is 45 plus its named **needs** (`town/TownStats.NEEDS`), each worth points when
   met and costing some when not:

   | Need | Met by | Met | Missing |
   |---|---|---|---|
   | Enough food | not going hungry | +10 | -30 |
   | Food variety | 4+ different foods eaten lately | +8 | -4 |
   | Healthcare | Clinic (150 people each) | +8 | -5 |
   | Order | Police Station (200) | +6 | -4 |
   | Education | School (150) | +6 | -3 |
   | Faith and leisure | Church (200), Pub, Park, Workers' Canteen (100), Market (150) | +10 | -5 |
   | Luxuries | the luxury supply | +12 | 0 |

   Coverage is partial (people served / population). The service needs (variety to leisure) are expected
   only of a grown town: their malus is nothing at 12 people and full at 60. Then: out of work up to -30,
   overcrowding -30, the nation's laws (`HAPPINESS` modifier) and -10 with an unpaid treasury, and the
   buildings' flat `happiness` effects (the dockyard's -4). The building effect `serves` (people covered) replaced
   `quality_of_life`. Hover Happiness in the top bar, or open **TOWN**, for the breakdown. No fire brigade.
12. **Homes and night.** Citizens have a home (a housing building). At night most walk home and go inside;
   a few stay out.
   - Construction speed = builders on the site (4 on a building / 3 on a road = one block per build tick).
     A site nobody is assigned to waits ("No builders assigned").
   - Gatherers bring raw materials into the stockpile, up to 6 per resource. Per worker per minute on
     average land: timber 2 logs, stone 6 cobblestone, clay 4 clay balls, sand 6, iron ore 1.5 raw iron.
   - **Land richness** scales that from 0.5x (poor) to 2x (rich), from a survey of the town's land every few
     minutes: trees for timber, bare rock for stone, water/swamp/river/clay for clay, sand/beach/desert for
     sand, hills/mountains/rugged ground for iron. Every town can gather everything, so a first settlement
     works anywhere; the job list marks "(rich land)" / "(poor land)".
   - Production lines run at staffed/needed speed, times the `productionRate` config (default 0.8).
   - **Pause** (building panel, any building that makes something, fixed recipe or not): its lines stand and its
     workers go to other jobs. **Stop at** (per line, -/+): the line stands while the stockpile holds that many
     of its product (0 = no cap).
   - **Ledger:** what each town made and used, per item per day (the last 5 days; `TownState.ledger`, synced
     every 10 s). The TOWN panel shows today and the day before.
   - **Bonded workers** (slavery) work only on plantations and mines; with neither they stand idle (and still eat).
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
| `/octocraft ship spawn [culture]` | a test ship in from the open sea to the nearest quay; turns round and leaves |
| `/octocraft ship drive [culture]` | a ship of your own at the nearest deep water, to steer |
| `/octocraft combat spawn <tank\|apc\|jeep\|cas\|fighter\|bomber\|recon> [culture]` | a combat vehicle beside you: right-click to climb in and drive; tanks and armoured cars aim their turret where you look |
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
| `towns.minChunksBetweenTowns` | 13 | Spacing between town centres (claim radius 3/4/6/8 by level) |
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
- Effect keys: `housing`, `jobs`, `storage`, `serves` (people a service covers for its happiness need), `happiness`
  (flat points), `soldiers`, `power` (see `town/TownStats.java`).
- Placement: a building that doesn't need water may not stand on more than 50 % open water (`Placement.MAX_WATER`);
  ports, fisheries and dockyards need their `needs_water` share.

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

## Vehicles: convoys, trains and driving

Shipments move as real vehicles wherever a player is near (within 128 blocks; elsewhere they are only a position
on the map). Every truck, wagon, engine, tender and wagon is its own entity (`VehicleEntity`) with hitboxes along
its length (`VehiclePart`), placed on the route each tick by `Convoys` from the shipment's timeline.

- **Crews.** Citizens of the sending town ride in the seats: a driver per truck, wagon or ship, a driver and
  fireman on the engine. When a shipment leaves with a player near, its vehicles stand lined up at the yard
  while the crew walk out of the building and climb aboard (at most 30 s); back home they stand a moment and the
  crew get down and walk in. Killing them costs the town population. A truck or wagon whose driver dies is left on the road
  (its share of the load with it) while the rest drive on; a train stops when both engine crew are dead.
- **Damage.** Vehicles take hits (engine 300, tender 150, truck 60, wagon 30, other cars 120) and are wrecked:
  the crew bail out, half that vehicle's load is lost and the shipment stops. The owner's nation gets a red
  chat warning with the place (at most every 30 s) when a player, soldier, vehicle or someone's explosion hits it;
  crew don't drown, suffocate or take fall damage.
- **Looting.** Right-click a stopped or wrecked vehicle to open its load as a chest. Stopped shipments are
  written off after two days (48 000 ticks) or as soon as they're empty.
- **Terminals.** Trucks and wagons stop 3 blocks out from the depot's front door; trains stop on the line beside
  the station; ships lie at the quay (the deep water nearest the port). They brake in, stand while unloading
  (road 6 s, rail 20 s, sea 30 s), road vehicles and ships turn round in place, then go back the way they came.
- **Running round.** Lay a second railway alongside the station line (3-6 blocks off, as long as the train) and
  it is a run-around loop: the engine uncouples, pulls forward, backs over the crossover onto the loop, runs
  back past its train, crosses back behind it and couples on, then hauls the train home tender-first
  (`RunAround`). Without a loop the engine pushes its train home.
- **Ships.** Each culture's typical merchant ship of the war years at real size (Liberty ship, Fort ship, Hansa
  A, Type 2A wartime standard ship, a Dutch motor coaster, a Norwegian motor ship, Soviet, French, Italian and
  tramp steamers); loaded ships sit 1.5 m deeper with deck cargo. They sail out of the harbour along a channel
  found over real water (`Harbour`), then the sea lanes. Funnel smoke, bow wave and wake, they ride the swell,
  the screw turns. Take one from a port with **Drive**: W/S engine ahead / astern, A/D helm; she gathers way and
  stops slowly and won't sail onto land.
- **Ground.** Road vehicles follow the ground under their wheels (not tree tops or overhangs), ease over block
  steps and lean with slopes across the road.
- **Sound.** Engines chuff by the turn of the wheels, whistle leaving and squeal braking; wheels click over rail
  joints; hooves beat with the trot and wagons creak; trucks and ships run engine loops that follow their speed;
  ships sound their horn leaving and arriving. All synthesised by `tools/gen_sounds.py`.
- **Animation.** Wheels turn by distance over radius, horses trot (2.6 m stride), engines smoke. The model
  files carry the moving parts as groups (`"g": [kind, pivot x, pivot y, value]`).

**Driving your own.** Logistics screen, **Drive** next to a town, while you stand at that town's depot, motor
pool or station. It takes one of the town's vehicles (it counts as out).
- Trucks and wagons appear at the terminal. Right-click to get in, WASD to drive (they climb one-block steps
  and stop at walls), sneak to get out. Sneak + right-click: load from the stockpile of the own town whose
  terminal you're at, unload everything, open the load as a chest, or **Park** (back into the fleet, load into
  the stockpile).
- Trains: pick a destination station; the train waits at yours. Climb onto the engine: W throttle, S brake /
  reverse, nothing = coast; get off and the brakes go on. It runs along the railway between the two stations.
- **Capture.** Climb into an enemy truck or wagon whose driver you killed (or one a player left) and it's yours,
  load included; its owners are told. Trains can't be taken (stop and loot them).
- Your vehicles are saved with the world; a wreck of one stays where it lies, lootable.

Code: `vehicle/` (`VehicleEntity`, `VehiclePart`, `VehicleSizes`, `Convoys`, `RunAround`), `logistics/Harbour`,
`client/rail/VehicleSounds`, `registry/ModSounds`, `client/rail/VehicleRenderer`,
`client/rail/VehicleScreens` (keys, vehicle screen, drive screen), `Freight.PLAYER` / `ABANDONED`, packets
`VehicleAction` / `OpenVehicle`. Models: `tools/trains.py`, `tools/road_vehicles.py`, `tools/ships.py`; textures
`tools/gen_train_textures.py`; sounds `tools/gen_sounds.py`. Sample clips: `python tools/render_anim.py <out dir>
[clip ...]` (needs ffmpeg).

## Combat vehicles

Each culture has a tank, an armoured personnel carrier (half-track, tracked carrier or armoured car), a light
car, a close air support plane, a fighter, a bomber and a reconnaissance plane, each modelled on its region's
type of the war years (labels in `tools/combat.py`: Panzer IV, T-34/76, SOMUA S35, Sherman, Chi-Ha, Crusader,
Sd.Kfz. 251, M3 half-track, Universal Carrier, Willys MB, Kübelwagen, Ju 87, Il-2, P-47, Bf 109, Spitfire,
Zero, He 111, B-17, Lancaster, SM.79, Storch, Lysander, Po-2 ...). Models `<type>_<culture>` at real scale.

- **Animations.** Road wheels, sprockets and idlers turn with travel and the track texture runs round the
  track loop; the turret traverses towards where the driver looks (1.6 degrees a tick for tanks) and the gun
  elevates with the view (-8 to +20 degrees); propellers run up while someone is at the controls; tail-draggers
  sit back on their tail wheel; retractable landing gear is its own group (hidden with the gear up, for
  flight).
- **Sound** (`tools/gen_combat_sounds.py`, `octocraft:combat.*`): tank engine and track clatter loops, the
  turret motor while it traverses, half-track and light car engines, radial and inline aero engines and the
  drone of the multi-engined. Also made, for combat when it comes: tank and light guns, machine-gun and
  aircraft cannon bursts, a dive siren, a falling bomb and explosions.
- **Driving.** Tanks reach ~30 km/h and turn on the spot; light cars ~70 km/h; aircraft taxi only.
- Health: tank 900, APC 300, bomber 320, CAS 180, fighter 110, recon 60, light car 45.
- Previews: `python tools/render_combat.py <out dir>` (sheets per type, aircraft in flight, animated parts).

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
| `client.rail` | `TrainModels` (model loader), `TrackRenderer`, `VehicleRenderer`, `VehicleScreens`. |
| `vehicle` | `VehicleEntity`, `VehiclePart` (hitboxes), `VehicleSizes`, `Convoys` (shipments as entities, crews, damage, looting, players' vehicles). |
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
- Work is by rate (a walker at a site doesn't place the blocks itself, the builders' fetching is simulated in
  `Hauling` and half a fetching crew's walkers only show it); the numbers live in `TownState` (`assigned`, `workers`, `fetching`)
  and `Labour`.
- Convoy vehicles drive on the road's centre line. Ships turn round in place at the quay whatever the room;
  out at sea, where the lane crosses land at chunk scale, they keep to the sea level. Railway beds follow the terrain block by
  block (no levelling). Railways built before the track bed keep vanilla rails until rebuilt.
- Model files are JSON (~7 MB); a binary format would shrink them.
- Combat vehicles drive and aim but don't fire yet (the gun, machine-gun and bomb sounds are ready), and
  aircraft only taxi: flight, weapons and damage between units are the next step.
- World-map lines are straight between waypoints (no auto-routing) and can't cross foreign land yet (no
  transit agreements).

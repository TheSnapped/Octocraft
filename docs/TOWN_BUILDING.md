# Town building (city builder framework)

Status: framework, branch `feature/town-building`. Everything below is meant to be changed; most of it is
data (JSON + structure files), not Java.

## How it plays

1. **Get a town.** Use a **Town Charter** on the ground: a window asks for the name and the **style**
   (Western European, Anglo-American, East Asian), then a town hall in that style is built facing you.
   Or find an **abandoned town centre** in the world and use the charter on its **Registry Desk** to take
   it over (its style is detected from the building).
2. **Press `B`** for the eagle view: a top-down camera over your town (WASD / screen edges pan, Q/E or
   middle-drag rotate, scroll zoom, Esc or `B` leaves). First person stays for looking around.
3. **Build.** Pick a building on the left, place the ghost on town land (`R` rotates, Shift+click keeps
   placing). The site is built block by block in the town's style, paid from the **town stockpile**.
4. **Roads.** Pick a road type under ROADS, set the width with keys `2`-`5` (or the panel buttons), click
   start and end. Segments chain from the last end; Shift snaps to 45°. Right-click cancels. Roads follow
   the terrain and wider roads get a curb/edge block. Max 64 blocks per segment.
5. **Stockpile and building supplies.** Deliver items to a **Supply Crate** (right-click or hoppers).
   Costs are in **building supplies** (wood, stone, brick, glass, metal); each counts several items, e.g.
   brick = bricks block 4, brick 1, mud bricks 4, terracotta 4. Supply totals show first in the stock bar.
6. **Town levels.** Settlement → Town → City → Metropolis. The **Develop** button (top right) shows what
   the next level needs (population, buildings) and costs; "Develop now" pays and expands the town land.
   Levels also unlock buildings and road types.
7. **Citizens.** Residents walk around town (one entity per resident, capped by config) in clothing that
   matches the town's style. They only exist while a player is nearby and are not saved.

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
| `town_road/` | a road type | `name`, `surface`, `edge`, `edge_min_width`, `min_tier`, `order`, `cost_per_10_blocks` |
| `town_style/` | a style | `name`, `description`, `order`, `citizen_skins` |
| `town_building/` | a building | see below |
| `structure/<style>/` | building templates per style | `.nbt`, front door faces south (+Z), y=0 is the foundation |

Building example (format documented at the top of `town/BuildingType.java`):

```json
{
  "name": "Workers' Housing",
  "category": "housing",
  "structures": {
    "western_european": "octocraft:western_european/housing",
    "anglo_american": "octocraft:anglo_american/housing",
    "east_asian": "octocraft:east_asian/housing"
  },
  "description": "Homes for factory workers, built in the town's style.",
  "min_tier": "settlement",
  "cost": { "brick": 120, "stone": 60, "wood": 90, "glass": 20 },
  "effects": { "housing": 24 }
}
```

- Use `"structure"` instead of `"structures"` for one template shared by all styles (the factories do this).
- A style without its own template falls back to another one.
- `production` without `inputs`/`outputs` gives a building that hires workers and shows "awaiting
  production orders" (small arms works, tank works: recipes still to be decided).
- Effect keys: `housing`, `jobs`, `storage`, `quality_of_life`, `happiness` (see `town/TownStats.java`).

**New style:** add `town_style/<id>.json`, templates in `structure/<id>/`, list them under `structures`
in each building, and skins `assets/octocraft/textures/entity/citizen/<id>_<n>.png` (n = 0 to
`citizen_skins`-1, standard 64x64 player skin layout).

**Generators:** the bundled buildings and skins are made by Python scripts in `tools/`:
`python tools/gen_structures.py` (buildings, one file per style: `bld_western.py`, `bld_anglo.py`,
`bld_eastasian.py`, `bld_industry.py`, helpers in `structlib.py`) and `python tools/gen_skins.py`. You can
also build in game and save with a vanilla Structure Block.

## Code map

| Package | What |
|---|---|
| `world` | **Shared contract.** `TownRecord` (id, name, nation, centre, claims, tier), `SettlementTier` (settlement/town/city/metropolis, claim radius) and `OctoWorld` (saved per world, synced). Nation = founder's player UUID until nations exist. |
| `town` | City builder: `Defs` (supplies, levels, roads, styles from JSON), `BuildingType(s)`, `TownState` (stockpile, buildings, roads, style, population), `TownService` (found, take over, construct, roads, develop, produce, grow, sync), `Placement` (shared client/server rules), `PlacedRoad`, `Ground`. |
| `citizen` | `CitizenEntity` (walks between buildings) and `Citizens` (spawns/removes them to match population). |
| `client.camera` | **Shared top-down camera.** `TopDownCamera`, `CameraMode` (interface), `TopDownScreen` (input). |
| `client.town` | `TownBuildMode`: the town-planning mode (HUD, ghosts, roads, develop panel). |
| `client` | `StylePickerScreen` (founding), `CitizenRenderer`. |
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
| `town` | flat world: found, place 5 buildings, two roads, build, develop to Town, small arms works |
| `styles` | one finished town per style with citizens, street and eagle screenshots |
| `picker` | the style picker window |
| `worldgen` | normal world: locate and take over a generated centre |

Screenshots go to `run-devtest/screenshots/oc_*.png`, results to the log (`DEVTEST` lines).

## Not done yet / open questions

- Charter and town ownership: to be settled when merging with the map/RTS branch.
- War-material recipes for the small arms and tank works.
- Road access is not required for buildings yet.
- Citizens don't have jobs or homes as individuals; they are visual, the numbers live in `TownState`.
- Roads are segments within a town; connecting to map roads is up to the map side.

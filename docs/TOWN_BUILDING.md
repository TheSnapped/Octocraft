# Town building (city builder framework)

Status: first framework, branch `feature/town-building`. Everything below is meant to be changed.

## How it plays

1. **Get a town.** Either use a **Town Charter** on the ground (places a prebuilt town hall facing you and
   founds the town), or find an **abandoned town centre** in the world and use the charter on its
   **Registry Desk** to take it over. Rename the charter in an anvil to name the town.
2. **Press `B`** for the eagle view: a top-down camera over your town (WASD / screen edges pan, Q/E or
   middle-drag rotate, scroll zoom, Esc or `B` leaves). First person stays for looking around.
3. **Build.** Pick a building on the left, place the green ghost on town land (`R` rotates, Shift+click
   keeps placing). The site is then built block by block, paid from the **town stockpile**.
4. **Stockpile.** Deliver items to a **Supply Crate** (right-click, or hoppers). Take items out with a
   click on the stock bar at the bottom of the eagle view.
5. **Town numbers.** Housing brings citizens (if they're happy), citizens fill jobs, staffed production
   lines turn inputs into outputs, services raise quality of life. Population sets the tier
   (camp → village → town → city), and the tier sets the claim radius and unlocks buildings.

## Config (`config/octocraft-common.toml`)

| Key | Default | What |
|---|---|---|
| `towns.charterFoundsTowns` | true | Charter on the ground founds a new town |
| `towns.generateTownCentres` | true | Abandoned town centres generate in new chunks |
| `towns.minChunksBetweenTowns` | 12 | Spacing between town centres |
| `towns.growthSeconds` | 20 | Seconds between population changes |
| `construction.ticksPerBlock` | 4 | Build speed (20 ticks = 1 s) |
| `construction.requireMaterials` | true | Construction uses the stockpile |

## Adding or changing a building (no Java needed)

1. Build it in game and save it with a vanilla Structure Block, or add a function to
   `tools/gen_structures.py` and run `python tools/gen_structures.py`. The front door faces south (+Z) and
   y=0 is the foundation layer.
2. Put the `.nbt` in `src/main/resources/data/octocraft/structure/`.
3. Add `src/main/resources/data/octocraft/town_building/<name>.json`. The format is documented at the top of
   `town/BuildingType.java`:

```json
{
  "name": "Charcoal Kiln",
  "category": "industry",
  "structure": "octocraft:charcoal_kiln",
  "description": "Burns logs down to charcoal.",
  "min_tier": "camp",
  "cost": { "minecraft:bricks": 70, "#minecraft:planks": 20 },
  "effects": { "happiness": -1 },
  "production": { "workers": 2, "cycle_seconds": 20,
                  "inputs": { "#minecraft:logs_that_burn": 4 }, "outputs": { "minecraft:charcoal": 4 } }
}
```

`/reload` picks up JSON changes. Effect keys: `housing`, `jobs`, `storage`, `quality_of_life`,
`happiness` (see `town/TownStats.java`; unknown keys are kept for future systems). The formulas for
happiness, quality of life and growth are in `TownStats` and `TownService.grow`.

## Code map

| Package | What |
|---|---|
| `world` | **Shared contract.** `TownRecord` (id, name, nation, centre, claims, tier) and `OctoWorld` (saved per world, synced to all clients). Nation = founder's player UUID until nations exist. |
| `town` | City builder: `BuildingType(s)` (JSON + structure), `TownState` (stockpile, buildings, population), `TownService` (found, take over, construct, produce, grow, sync), `Placement` (shared client/server rules). |
| `client.camera` | **Shared top-down camera.** `TopDownCamera` (pan/zoom/rotate, cursor ray picking), `CameraMode` (interface), `TopDownScreen` (input). |
| `client.town` | `TownBuildMode`: the town-planning mode (HUD, ghosts, placement). |
| `worldgen` | Abandoned town centre structure (biomes and spacing in `data/octocraft/worldgen`). |

### For the strategic map: adding a camera mode

Implement `CameraMode` (all methods are optional) and enter it:

```java
TopDownCamera.INSTANCE.enter(new StrategicMapMode(), x, z);
```

The camera does movement, picking (`cam.pick(mouseX, mouseY)`) and the input screen; the mode draws its
world overlay in `renderWorld` and its UI in `renderHud`. Town borders are drawn by `TownBuildMode` for
now; once the map mode draws political borders, that can move there.

## Testing

`./gradlew runDevtest -Ptests=town` (flat world: found, place 5 buildings, build, produce) or
`-Ptests=worldgen` (normal world: locate and take over a generated centre). Screenshots go to
`run-devtest/screenshots/oc_*.png`, results to the log (`DEVTEST` lines).

## Not done yet / open questions

- Citizens are a number, not entities yet (roadmap Phase 2); builders don't walk to sites.
- No culture groups / blueprint sets yet; all buildings use one WW2 European look.
- War-material production lines (what they make with vanilla items + oil) are still to be decided.
- Demolishing removes the building's blocks without refunding materials.

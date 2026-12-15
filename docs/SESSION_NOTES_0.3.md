# 0.3 playtest update: session notes and what's left

Written 2026-12-13 at the end of the work session on the laptop. Branch: **`feature/playtest-0.3`** (pushed to GitHub). It is not merged into `feature/1830s` yet; merge it after the checks below.

- What changed: [CHANGELOG.md](../CHANGELOG.md).
- The original list and review: [PLAYTEST_REVIEW.md](PLAYTEST_REVIEW.md).
- Map pictures: [docs/maps/](maps/).

## Decisions made this session
- **WW1 tech tree:** dropped.
- **Natives are the barbarians.** Their weapons are melee and bows only, everywhere. Conquest means taking their land.
- **India:** no longer a playable culture; its peoples are natives with no firearms.
- **Slavery:** a plantation economy plus captives taken from natives. The trade in people between nations stays (decided 2026-12-14; this replaces "people are never traded").
- **Haulers:** removed. A building's own workers fetch what they need.
- **Logistics:** bug fixes only, no revamp.
- **Happiness and QoL:** merged into one score. There is no fire brigade.
- **Storage:** the supply depot holds 25,000; the new Warehouse holds 50,000.
- **Claims:** tripled (1,200 + 6 per resident). Nation names are drawn HOI4-style.
- **Map:** switching to 1:500. Resources are revised for 1850–1880, with iron and coal reachable in Europe and North America for playability.
- **Left for Mayo19x (military and diplomacy):**
  - **B7** horses never eat fodder
  - **B8** heavy cavalry can't be raised
  - **C26** food upkeep for battalions
  - **C27** the supply wagon requirement (the wagon itself can now be built)
  - **C30** tribute
  - **C31** the puppet nation test
  - **Q2** AI nations
  - **Q9** cavalry and dragoons
  - **Q10** generals

## What's left

### 1. Devtests: done
The first full run (`runDevtest -Ptests=all`) stopped at scenario 52 of 55 because the laptop ran out of memory (16 GB). Most of its failures were not bugs: the game window lost focus, Minecraft's pause menu froze the world, and later scenarios collided with earlier towns of the same name or place. The test driver now disables pause-on-lost-focus and gives every scenario its own names and places. A few scenarios were brought up to date with 0.3 (tripled claims, the 1850-1880 resource map, bonded workers counted apart). No gameplay bug was found.

Results, run in groups of 2-3:
- **Pass:** repair, landwork, rural, tribes, tribeslope, conquest, slavery, economy, laws, towing, beachhead, beachfight, blockade, maplabels, townorders, claims, town, and the rest of the first run's passes.
- **No verdict, logs look right:** coal, supply03, kit (these scenarios only log). In kit, `fgun_british` doesn't spawn on the first step, which looks like chunk-load timing.
- **Still failing (military, for Mayo19x); they fail the same way on the branch base 5e02e67:**
  - **allycoal:** the scenario's fleet is two sailing men-of-war, which burn no coal. It needs a steam ship class.
    *Fixed (military work): the fleet is an ironclad and a steam clipper. To be re-run.*
  - **beachcliff:** `DivisionVehicles` "fallen far behind: catch up out of sight" puts the field gun on top of the cliff.
    *Fixed (military work): catch-up only onto ground reachable over the ground, and no hauling a gun up a cliff. To be re-run.*
- **New military scenarios (to run):** fodder, rations, cavalry, generals, generalcommand.

**Run on the main PC, 2026-12-14, all pass:** allycoal, beachcliff, fodder, rations, cavalry, generals, generalcommand, generalskills, bondedtrade, nativestates, nativediplo, subjects, fasttravel, navalsail, broadside, boarding, barracks, blockade, remote, seasons, frigates, shipnames, admirals, armybuilder, detach, formations, facing, morale, firecontrol, charge, orderqueue, milpath, uiwidgets, roadworks, settlership. Two needed a fix first: barracks (idle return after a very short march) and remote (the test built no road for the wagons).

When a long run needs a mod update prompt skipped (Distant Horizons 3.4.1 appeared during the session), the driver closes it.

Run tests in small groups:
```
$env:JAVA_HOME='C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot'; $env:Path="$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat runDevtest '-Ptests=tribes,conquest,slavery' --console=plain
```
Quote `-Ptests=...` in PowerShell, because of the commas. Results are logged as `DEVTEST ... PASS/FAIL`; screenshots go to `run-devtest/screenshots`.

### 2. The 1:500 world (on the laptop, not in git)
- **Download:** `earth_1-500_osm-based_with-features_1-19-4.zip.001` to `.021` (97 GB, from MediaFire), plus `earth_1-500_mod-compatible_with-features_1-19-4.png` (the map image).
- **Unpacked world:** `C:\Users\scorp\OctocraftMaps\world_1-500\earth_1-500_osm-based_with-features_1-19-4` (119 GB, 10,804 regions, x -73..72, z -37..36).
- **Upgrade to 1.21.1:** about 6% done. It was stopped for lack of memory. To resume, run this in `C:\Users\scorp\OctocraftMaps\upgrade` (the EULA is already accepted; chunks already done are skipped):
  ```
  Get-Content stop.txt | & 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot\bin\java.exe' -Xms1G -Xmx3G -jar server-1.21.1.jar --forceUpgrade --nogui
  ```
  It takes about 12–20 hours with the PC otherwise idle.
- **World map tiles** (645 MB) and the **sea mask** are in `C:\Users\scorp\OctocraftMaps\1-500\` (`worldmap\`, `seamask.png`, `seamask.json`). They are too big for git. Copy them to the other PC on a drive, or regenerate them:
  ```
  cd tools\map; $env:OCTO_SCALE='500'; $env:OCTO_EARTH_DIR='<folder with the .png>'
  python export_seamask.py <out>; python export_worldmap.py <out>\worldmap
  ```
  This needs `pip install pyvips[binary] numpy scipy pillow scikit-image`.
- **Switching the game to 1:500:**
  1. Set config `map.scale = 500`.
  2. Put the tiles in `config/octocraft/worldmap` and the sea mask in `config/octocraft/`.
  3. Use the upgraded world.

  **Decided (2026-12-13):** the 1:500 tiles (about 645 MB) and sea mask ship in the modpack's `config/octocraft/` folder, not in the jar. Keep the default scale at 1000 until the switch.
- **Calibration:** the 1:500 map is 73,728 blocks round the equator, with latitude ×1.0006, measured on 19 islands with an RMS error of 9 blocks (`tools/map/calibrate_islands.py`). The old 1:1000 map's longitude may be about 0.4% short far from Europe; it was only checked around Gibraltar.
- **Map pictures:** `tools/map/render_overlays.py <tiles> <out> <seamask dir>` with `OCTO_SCALE=500`. Full-size pictures are on the laptop's Desktop in `OCTOCRAFT MAIN\1-500 map pictures`; small copies are in `docs/maps/`.

### 3. Not done (say if you want them)
- **C36:** better building and NPC models (art work).
- **No wind anywhere in the mod** (2026-12-14): removed from sea battles too; merchant ships never had it.

Done since (2026-12-14, see the changelog): road viaducts, cuttings and tunnels (Q12), sending settlers from the world map, and the settlers' ship. Devtests: `roadworks`, `settlership`.
- **In-game checks:** label looks, dropdown and scroll at small GUI scales, the riding seats, the footpath cost, and the balance of luxuries and happiness.

### 4. Finish
1. Devtests are green (above).
2. Check in game on the main PC.
3. Merge `feature/playtest-0.3` into `feature/1830s`.
4. Push.
5. Delete the branch.

The version is set to 0.3.0.

## Setting up the main PC
- **JDK 21:** `winget install Microsoft.OpenJDK.21`, then set `JAVA_HOME`.
- **Python 3.12:** needed for `tools/`. Packages: `numpy scipy pillow scikit-image pyvips[binary] opencv-python-headless`.
- **Git author:** use `Mayo19x <Mayo19x@users.noreply.github.com>`.
- **Get the branch:**
  ```
  git fetch origin
  git checkout feature/playtest-0.3
  ```

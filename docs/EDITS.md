# Edits

Changes asked for while the tech tree is being built (from 15 December 2026).

| Date | Edit | Done |
|---|---|---|
| 15 Dec | City names on the map fade out as you zoom out, as country names do | before the 0.3.0 launch |
| 15 Dec | Design the trenches from real WW1 photographs (public domain, as reference only) | done |
| 15 Dec | Changelog: a section on the technology and WW1 update and how it will look | done |
| 15 Dec | Trench systems are built on the map with a tool like the road builder, for wide, deep defences along the whole front | done: one to three lines, saps, wire and dugouts |
| 15 Dec | The front line system comes back, as a technology | done |
| 15 Dec | The air tab of the WW2 version comes back on the map, found by research in the air branch | done |
| 15 Dec | Fix the clipping in the UI: text and buttons cut off or running over each other, on every screen | done for the screens checked so far; the rest before release |
| 15 Dec | Tech screen: whole height used, icons, ages along the top, a panel with what each one gives and needs | done |
| 15 Dec | Minecraft music replaced by classical music of the period (Tchaikovsky, Clair de Lune, Liebestraum and so on), from free recordings only | done |
| 15 Dec | A main menu made for the mod, titled Octocraft, instead of Minecraft's (with the classical music playing) | done |
| 15 Dec | Infantry have bayonets (and other hand weapons) and mount them for close combat | done |

- **15 Dec, 11:34**: "add the songs from this playlist to the mod" (Nathan Lay, *Remembrance*, Sony 2017). The album itself is copyrighted, so the same songs go in from discs of 1913-1919: Abide with Me, Keep the Home Fires Burning, Tipperary, Pack Up Your Troubles, Roses of Picardy. Not added: The Band Played Waltzing Matilda (Eric Bogle, 1971, protected), and the album's own recordings.
- **15 Dec, 15:02**: explorers as a job: send villagers out to explore the map, discovering and loading chunks for the player. Goes on the live server BEFORE the tech tree (0.3.3), and into 0.4.0 as well.
- **15 Dec, 15:41**: the player orders explorers to specific regions ("the British Isles, central Europe, or the Americas etc."): an Explorers screen with named regions by continent, and "Explore <region>" in the map menu.
- **15 Dec, 16:10**: natives declared war on the European powers far too early. A native people now never begins or joins a war against a nation that is not native; only that nation can declare it. Wars they began under the old rule end at the first review. In 0.3.3 and 0.4.0.
- **15 Dec, 16:15**: kicked for "Flying is not enabled" in build mode: the client sends no movement while its camera is away, so a jump counted as flying. Fixed on the server (FloatingKickMixin); BodyHold never held the body and now does.
- **15 Dec, 16:25**: white peace, once per world, between every native people and every other nation.
- **15 Dec, 16:35**: an exportable pack for players: `release/0.3.3/Octocraft-0.3.3.mrpack`.
- **15 Dec, 17:00**: the jobs list showed Production, Construction, Production, Construction: every kind of job is now under one heading (TownBuildMode, 0.4.0 and the 0.3.x source).
- **15 Dec, 18:20**: up to 10 or more idle workers at any time: only 90% of the people ever took a job. Now everyone does; only heavy conscription laws keep some home, and the Jobs tab says so.
- **15 Dec, 20:00**: lower luxury use (0.3 to 0.1 units a person a minute); players can keep any food or luxury from the population to stockpile it (TOWN panel, USED / KEPT).
- **15 Dec, 20:30**: players built works for wood and stone and mined them for bricks: blocks the town's builders placed now drop nothing (town/Fabric.java: mining, explosions, pistons, ruins). Roads and railways fade out on the world map when zoomed out, like the names.
- **15 Dec, 21:00**: "cannot see my clipper in person", "i want all boats and military units to spawn in the real world", "the player should be able to drive the boats and use military weapons": vehicle/FleetShips.java (fleet ships in the world, helm, guns, marines, troops aboard, damage), war/Parade.java (stationed divisions by their barracks), VehicleEntity resync after a driver gets off.
- **15 Dec, 22:00**: "make sure the third person view on the boats looks good": VehicleCamera frames the whole ship, masts and all, from astern and ahead, opens by itself at the helm; first person no longer inside the hull.
- **15 Dec, 23:00**: "defences should be able to be built anywhere in the nation": all defence buildings are `national`; the server refuses sites on another town's buildings or roads.
- **15 Dec, 23:00**: "triple the size of the starfort and improve its textures": new `bastion_fort` (69x69, named Star Fort); the old 23x23 `star_fort` stays for forts already built but can't be placed.
- **15 Dec, 23:00**: "scroll through the towns stockpile on the build menu screen at the bottom": wheel or bar on the STOCK strip.
- **16 Dec**: "with autosupply you can choose what depot it is shipped from": the Auto-supply menu lists the other towns' depots, stations and ports.
- **16 Dec**: "fix navy pathfinding", "settlers overseas do not leave or use ships": one sea chart and route finder for all ships. "make wagon trains faster", then "maybe just 2.5 to 4": 60% faster.
- **16 Dec**: "add in naval formations like travelling in a wedge": six formations, wedge by default.
- **16 Dec**: "for stockpiling let the player access a ledger of all producable materials and adjust stockpile sizes": the Stock ledger (Towns screen, build mode): keep an amount, stop at an amount, people and builders use or keep.
- **16 Dec**: "apply all of the recent edits and the tech tree update": 0.3.5 and the tech tree go to the server together as 0.4.0.
- **16 Dec**: "test absolutely everything", "ensure the UI is proper and doesnt clip": test run of 0.4.0; fixes listed in CHANGELOG.md.
- **16 Dec**: "octocraft tech off button should only be accessible to me as the server owner and turn it off for everybody": owner-only command and button (`server.owners`).
- **16 Dec**: "add a political part to the tech tree, IE discovery of communism and fascism and other government ideas so players can take them as laws with their own unique bonuses, also buff the national landmarks": POLITICS branch, 8 governments, 7 laws of theirs; landmarks x1.5-2. Goes live with the test run's hot fixes.
- **16 Dec**: "include democratic republic and other western government types as well and make sure it all fits with the UI": 5 more governments and Free Enterprise; the Laws screen puts long lists in two columns.
- **16 Dec**: "Cargo Transportation between towns should have a Dont send out until carriage/Train/Boat is filled with X amount of Y Item option": SupplyLine.wait, Logistics form row.
- **16 Dec**: "the flags on the ships arent dynamic, make them use the flag the player designed or selected": VehicleRenderer.flag, TrainModels.cloth.
- **16 Dec**: "the ledger button in the build menu doesnt work": TownBuildMode.keepsUnder, TopDownScreen.tick.
- **16 Dec**: "for fast travel it should be a max of 30 seconds to do it anywhere in the world": travel.maxSeconds, FastTravel.realSeconds, chunks sent for on the way.
- **16 Dec**: "i explicitly said no bombers, remove them and everything related": bomber, aerial bombs, technology, recipes, raids, ground attack, models, textures, generators. Scouts and fighters only.
- **16 Dec**: "just add gun parts to the armoury", then "just remove gun parts from the game as a item": removed.
- **16 Dec**: "players can freely take land without going to war with them" (natives): native land can only be taken in a war, by taking the village. 97 chunks already claimed stay.
- **16 Dec**: "my fleet was in the isles but our italy player saw them in sardinia": ships of a fleet that had sailed on stayed in the world as long as a player was near them.
- **16 Dec**: "remove naval mines": item, recipe, technology, minefields, the lay mines order, sweeping.
- **16 Dec**: "make a fleet designer similar to the division designer": `FleetDesignerScreen`, `war/navy/FleetDesigns`; same cost as Form fleet. Found on the way: army designs lost their quality dials on the way to the server (21 entries in a 20-entry packet).
- **16 Dec**: "some divisions cannot be raised ... even with all supply needed": refusals (beds, conscription law, people, technology) were never shown on the army screens. `ArmyService.blocked` is asked by server and screens alike; answers are shown on every screen (`UiOverlay`). Starter formations take line infantry until a nation knows sharpshooters. Also: a shot-at regiment routs outside formal battles too.
- **16 Dec**: "lets just remove the tech tree": `TechService.TREE` = false, 0.3's rules for all, nothing later shown, made or crafted; hotfixes kept.
- **16 Dec**: "remove the ww1 music just leave the classical music": Abide with Me, Keep the Home Fires Burning, Tipperary, Pack Up Your Troubles, Roses of Picardy removed.
- **16 Dec**: "game freezes when i select show native peoples on the diplo screen": the whole map's land was counted once for every people in the list, at each rebuild. Counted once per server update now (`ClientState.claimCount`).
- **16 Dec**: "improve the fleet physics and make it less brick like and more fluid": momentum, rudder, slip, wake-following formations, heel (`FleetShips.Flow`, `sail`).
- **16 Dec**: "make it so players can ride in boats and trains as passengers": `VehicleSizes.places` (tools/passenger_places.py), a helm of its own on ships (`VehicleEntity.HELM`), `board`.
- **16 Dec**: "enable flying on the server and remove gun barrels": `allow-flight=true` in the live server.properties; the item, its recipe and Krupp line removed, steel in its place.
- **16 Dec**: "artillery units spawning without guns and armies spawning from barracks in the middle of cities": `war/Grounds`, guns on parade (`DivisionVehicles.park`), "cannon" drawn as a field gun.
- **16 Dec**: "allow players to claim captured cities for themselves": `Occupation.claim`, button on the Occupied towns screen. Defaults chosen here: 10 minutes held, garrison as needed, 25 political power, not the last town.
- **16 Dec**: "one more fix, lets make armies move faster": `Field.PACE` 0.25 to 0.75 (three times, chosen here); battle pace as it was; guns and wagons keep up (`DivisionVehicles.pace`).
- **16 Dec**: "soldiers are not auto resupplying even with the supply wagon, give me a resupply order": `Order.Type.RESUPPLY`, `Logistics` (stores in reach one after another, shares by kind of ammunition, wagons, hubs); test `resupply`.
- **16 Dec**: "construction in settlements doesnt happen unless the player is present": `TownService.siteReady` loads every site for its crew; test `farbuild`.
- **16 Dec**: "make it so you can click off the army or navy screens in the N map": `ArmyMapUi.clickOff`, `hidden`; test `clickoff`.
- **16 Dec**: "add a way to disband conquered native towns", "allow the player to mark native territory for peace deals or demands": `Disband.emptyOn`, `MapMenus`, `NativeDiplomacy.cedable/landRefusal`, `TribesData.ceded`; test `nativeland`.
- **16 Dec**: "hold ownership over conquered villages with the choice of disbanding them or letting them exist with the conquered peoples culture": `Tribes.conquer/handOver/owed`, `SettlementService.alignCulture`; tests `conquest`, `nativestates`, `nativeland`.
- **16 Dec**: "if units fall behind have them teleport to the rest of the army": men at 32 blocks or after 10 s, guns and wagons at 40 or after 20 s (`SoldierEntity.CATCH_UP`, `DivisionVehicles.late`, `catchUpSpot`); test `stragglers`.
- **16 Dec**: "make it so i can fully annex natives in a war": `Op.ANNEX_NATIVES`, `NativeDiplomacy.annex`, `Tribes.annex`; test `villages`.
- **16 Dec**: "reduce the time to take it and increase the range of how close you can be" (native villages): `Tribes.OCCUPY_SECONDS` 45, `OCCUPY_RANGE` and `ALARM` 96.
- **16 Dec**: "for the army and navy screen on the N map give them a close button": x on the order panel, the division list and the navy bar (`ArmyMapUi.closePanel`, `panelClosed`, `listClosed`); test `clickoff`.
- **16 Dec**: "add a function similar to leveling terrain that breaks crops, water, or other vegetation": `Earthwork.Kind.STRIP`; test `clearland`.
- **16 Dec**: "increase naval ship speed, decrease coal use for trains, more trains per railway station": `Fleets.PACE` 1.8 (was 1), helm speed in `VehicleEntity.steer`, `logistics_carrier/train.json` 40 coal and 5 trains.
- **16 Dec**: "make luxuries consumable IE alcohol and add drunk effects": `item/LuxuryItem`, `item/Drink` (one effect, strength from the time left), `client/DrunkClient`; test `drinks`.
- **16 Dec**: "majorly fix the pathfinding": `world/LandChart` (worldmap/landchart.png, read from the map by `tools/map/terrain.py` and `landchart.py`), `March.Far` legs, `March.CROSS` rivers; tests `rivermarch`, `livechart`, `livemarch`.
- **16 Dec**: "fix the army UI": `ArmyMapUi.settings/moreRows`, full formation names in `TacticsUi.bar`, `ArmyScreen` size and columns.
- **16 Dec**: "a way to jump between regions in the build menu": `TownBuildMode.regions/openTowns/nextRegion`, `TopDownCamera.jumpTo`; test `livejump`.
- **16 Dec**: "add renaming nations": `TerritoryService.renameNation`, `StrategicMapScreen.rename`; test `rename`.
- **16 Dec**: "in the establish a state menu i cant use states outside of england": `StateScreen.candidates`, its scrolling town list; test `livestate`.
- **16 Dec**: "add a automate feature for towns", "include mines and every production facility": `town/Automation.java`, `TownState.automate`, the switch in the Jobs panel; test `automate`.
- **16 Dec**: "logistics should not be auto sending 1 coal": `LogisticsService.least`, `worth`, `fuelless`; test `worthload`.
- **16 Dec**: "make railways build faster and be cheaper": `railway.json`, `Labour.TRACK_PACE`; test `railspeed`.
- **16 Dec**: "the army shouldnt use ammo when walking": `Field` ammunition use only in combat; test `fastmarch`.

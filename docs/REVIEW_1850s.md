# 1850-1880 overhaul: review list

These are choices made during the AFK run (2026-12-09 to 12-10). Each item says what was chosen and where to change
it. Numbers are first guesses for the balancing pass. The older list in REVIEW_LIST.md covers the WW2-era systems
that still apply.

## Small arms (war/GunItem.java, tools/blender_period_guns.py)
- **Four arms per nation, no machine guns:**
  - the breech-loading rifle (Dreyse, Chassepot, Snider, Springfield trapdoor, Martini-Henry, Berdan and the
    others);
  - the cavalry carbine;
  - the muzzle-loading rifle-musket (Enfield P1853, Springfield 1861, Lorenz, Minié);
  - the sharpshooter's rifle.
- The rifle-musket reloads in 4 s, against 3.6 s for the breech-loader. Their damage is equal.
- The old `machine_gun` item is kept only so existing stacks load. It shoots as a rifle-musket and is hidden from
  creative.
- Soldiers are armed in proportion to their unit's equipment: militia carry muskets, and line companies carry rifles.
- **To check:**
  - Every rifle model is the nation's 1866-1874 pattern. Some armies had them only late in the window (the
    Austrian Werndl from 1867, the Russian Berdan from 1870).
  - The per-gun labels are in `GUNS` in the script.

## Army (war/UnitType.java, war/DivisionStats.java)
- Unit ids were kept so old saves load. Only the names and equipment changed. For example, `light_infantry` is
  the line infantry company and `cavalry` is the light cavalry squadron.
- Synergies were renamed for the period: Three arms, Guns and the charge, Spotted fire, Sappers forward, and
  Skirmish screen.
- **Supply:** wagons draw supply; trucks are gone. The `truck` equipment item is the supply wagon.

## Artillery (tools/blender_period_artillery.py, vehicle/Armour.java)
- **Field guns, one per nation, in four patterns:**
  - bronze Napoleon: American, Chinese;
  - La Hitte rifled bronze: French, Austrian, Italian, Spanish, Dutch, Japanese;
  - Armstrong: British, Indian;
  - Krupp steel: German, Russian (in bronze), Swedish, Ottoman, South American.
- Carriages are painted in each army's colour: Austrian yellow, Union olive, Prussian blue-grey and so on.
- **Ballistics** (`Armour.GUNS`):
  - muzzle velocity 300-440 m/s;
  - solid shot penetration 30-50;
  - shell burst radius 4.
- The coehorn mortar is identical for every nation.
- **Towing:** a battery's guns are pulled by a horse team (the `horse_wagon` model stands in for limber and team;
  a proper limber model is still to do). On the march a gun always limbers up. A crew used to manhandle a gun
  along with marching infantry. In a landing, the guns come off the flatboat and the crew drags them up the
  beach (`DivisionVehicles.craftStation`).
- The Japanese gun is a light mountain gun (it has the lowest numbers).

## Navy (war/navy/ShipClass.java, tools/blender_period_ships.py)
- **Four classes:**
  - clipper;
  - steam clipper;
  - man-of-war (a two-decker, with 26 broadside guns a side);
  - ironclad (a turret ship).
- **Landing craft:** the longboat (36 men) and the flatboat (horses and guns).
- Sailing ships never run out of fuel. The steam clipper bunkers 300 coal, and the ironclad bunkers 900 and burns
  60.
- **Health:** clipper 1600, man-of-war 4500, ironclad 10000.
- Each navy flies its own ensign and wears its own strake colour. British ships carry the ochre "Nelson
  chequer", American ships white, and French black.
- Old saved fleets are converted:
  - battleships and cruisers become ironclads;
  - destroyers, submarines and carriers become men-of-war;
  - landing ships become steam clippers.

## Natives (world/Tribes.java, tools/natives.py, tools/bld_native.py)
- **People and styles:**
  - 48 peoples in 17 building styles, with 96 villages at real places.
  - Edit `PEOPLES` in tools/natives.py, then run the script.
  - Some peoples could be added or split, for example more Plains nations, the Ashanti, or the Khoikhoi.
- **Village building:**
  - A village is built only when a player first comes within 160 blocks (`Tribes.FOUND_RANGE`). It is a council
    house and five dwellings in a ring of radius 24.
  - Villages that can't be placed are not retried until a restart. That happens with open sea, or within 12
    chunks of a town, which includes two villages of one people close together at the map's scale.
- **War and peace:**
  - War starts from encroachment: a foreign town within 600 blocks (`ENCROACH`), counted every 5 minutes, and
    war at 3 counts. Peace comes on its own after 30 minutes (`WAR_SECONDS`).
  - Warriors: 6 turn out at a village with an enemy within 64 blocks. Two in three carry trade muskets, the rest
    rifles. Gun models are traded (American in North America, Latin American in the south).
  - Grievances and war timers are in memory only, so they reset when the server restarts.
- **No trade with natives yet.** Their nations show in diplomacy like any other, so players can declare war or
  make peace by hand.
- Native citizen skins are three outfits per style, drawn from period photographs. Warriors use the same skins.
  - **To check:** the Arctic, Sami and Mongol outfits are the roughest.

## Town defences (tools/bld_defence.py, data/octocraft/town_building)
- **Ids kept, new works:**

  | Id | Now |
  |---|---|
  | mg_bunker | Blockhouse (4 riflemen) |
  | at_bunker | Gun Battery (mans a field gun from stock) |
  | rifle_trench | Rifle Pits |
  | mg_nest | Redan |
  | mortar_pit | Coehorn Battery |
  | dragons_teeth | Chevaux-de-frise |
  | barbed_wire | Abatis |
  | ap_minefield | Torpedo Field |

- The **AT minefield** was removed (there are no vehicles worth stopping). If an old save holds one, it stays in
  the world but has no building type.
- **Removed buildings:**
  - the **motor pool** (and the airfield and flak battery structures);
  - the `truck` carrier, which is now the **Freight Wagon Train** (640 capacity, slower than the horse wagon)
    based at the supply depot. That is one fewer building to build.
- **Naval dockyard:** the hull on the slip is now wooden, in frame, under timber gantries.

## Railways (tools/trains.py)
- **Locomotives:** each of the 15 nations has a period engine with a four-wheel tender:
  - the American 4-4-0, with a balloon stack, cowcatcher and bell;
  - the Crampton;
  - Kirtley and Prussian 0-6-0 goods engines;
  - 2-4-0s for the smaller lines.
- They are drawn by the existing parametric generator, so their detail is simpler than the ships'.
- The Beyer-Garratt and the 1930s-40s engines are gone. Wagons and coaches are unchanged.
  - **To check:** the wagons are still 20th-century types (the G10 van, tank wagons).

## Still WW2 (not yet converted)
- Several DevDriver tests still drive tanks and aircraft (`supply`, vehicle close-ups, the AT minefield part of
  `defences`). They log FAIL or skip, and `supply` throws an NPE inside the test code. They don't break the
  game.
- **Last test runs (2026-12-10):** these pass: tribes, defences, towing, beachhead, beachcliff, laws, economy,
  navy and guns. Town, styles, army, field and soldiers ran without errors.
- `ModItems` still registers WW2 items (tanks, aircraft parts, fuel) so old worlds load. They are hidden from the
  creative tab.

## Open questions for you
- Commit and push of `feature/1830s` (not done; a patch backup is in `OCTOCRAFT MAIN/backups/1830s-wip/`).
- May `run-server/world` and `world_smoketest` (about 32 GB) be deleted?

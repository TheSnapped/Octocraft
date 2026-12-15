# 1850-1880 overhaul: review list

Go down the list in game and tick each box. Each item says where to change it if you don't like it.
Numbers are first guesses for balancing. The full decision log is `docs/1830S_CONVERSION.md`.

## 1. Look at it (creative world, 10 minutes)
- [ ] **Small arms:** only two per nation: the breech-loading rifle and the muzzle-loading rifle-musket. Carbines,
  sharpshooter's rifles, machine guns (including vehicle and coaxial guns) and grenades are gone. (`war/GunItem.java`, `tools/blender_period_guns.py`)
- [ ] **Field guns:** one per nation in four patterns (Napoleon, La Hitte, Armstrong, Krupp). Mortars are gone.
  (`tools/blender_period_artillery.py`)
- [ ] **Limber:** a gun on the march is pulled by a limber with a four-horse team.
  (`tools/road_vehicles.py` `limber()`)
- [ ] **Locomotives:** one period engine per nation, such as the American 4-4-0 and the Crampton.
  (`tools/trains.py`)
- [ ] **Rolling stock:** short four-wheeled vans, open wagons, oil-tub wagons, flats and compartment coaches.
- [ ] **Ships:** clipper, steam clipper, man-of-war and ironclad, plus the longboat and flatboat.
- [ ] **UI colours:** walnut and brass instead of olive drab. (`client/Theme.java`)
- [ ] **Sounds:** black-powder reports, a ramrod on muskets, drums on the march and a bugle when attacking.
  They are synthesised; regenerate with `python tools/gen_combat_sounds.py`.

## 2. Town defences (build them in a town)
- [ ] The old ids are kept under new names:
  - Blockhouse, Gun Battery, Rifle Pits, Redan (the Coehorn Battery went with the mortars);
  - (the minefield, abatis and chevaux-de-frise were removed 2026-12-10: every work left is manned).
- [ ] **New: Martello Tower** (town tier) and **Star Fort** (city tier). Each mans a field gun from stock.
  Are two new forts too many, given "keep buildings few"? Delete either `town_building/*.json` to drop it.
- [ ] Removed: the motor pool, the airfield, the flak battery and the AT minefield. Supply lorries are now the
  Freight Wagon Train, based at the supply depot.

## 3. Army (no division designer; `war/Formations.java`)
- [ ] **Four fixed formations**, raised from the Army screen's Raise tab (the three infantry ones cheapest first; the
  Cavalry Brigade added 2026-12-13 for playtest B8/Q9):

  | Formation | Contents | Arms |
  |---|---|---|
  | Militia Regiment | 4 militia companies and a staff | rifle-muskets |
  | Line Regiment | 3 line companies, 1 rifle company, staff and commissariat | breech-loaders |
  | Brigade | 4 line companies, 1 rifle company, the nation's elite company (Highlanders, Zouaves, Cossacks...), a field battery and a cavalry squadron, with staff, commissariat and ambulance | breech-loaders |
  | Cavalry Brigade | 3 hussar squadrons (light cavalry), 2 cuirassier squadrons (heavy cavalry), 2 dragoon squadrons (mounted infantry who fight on foot), a horse artillery battery and a staff; no wagon train | carbines, sabres, field guns |

  To change what each contains, edit `Formations.slots()`. Soldiers still fight on foot when a division unpacks:
  riders on visible horses are left for later (riding AI, models).
- [ ] **Supplies** (`war/Logistics.java`): ammunition, food (any food the towns count: bread, the period dishes,
  meat, fish) and fodder (hay, wheat, oats, barley for every horse) are three separate loads. Hunger costs men and
  morale; without fodder cavalry fights at half and the division crawls.
- [ ] **Generals** (`war/General.java`, `war/Operations.java`): named, 1-2 traits, rank from battles, one per
  division, with attached divisions forming his army; Offensive / Defend / Halt / Return orders on the army map.
- [ ] **Combat rules:** (`war/Field.java` `hit()`)
  - cavalry charging a formed infantry square is badly hurt, unless guns support it;
  - cavalry charging shaken or retreating troops does big damage;
  - an infantry assault against a shaken enemy breaks its morale faster (the bayonet charge).
- [ ] Soldiers use the bayonet at under 2.6 blocks instead of firing.

## 4. Laws (`world/law/Laws.java`)
- [ ] Renamed: communist state → absolute monarchy; single party → plebiscitary empire; five-year plan →
  crown manufactories.
- [ ] **New labour law** with three levels: free labour, serfdom and slavery.
  - Serfdom and slavery give more output, but less happiness, skill and stability.
  - Once a nation abolishes them (switches to free labour), it can never bring them back.
- [ ] **Slavery in war** (`world/Bondage.java`, devtest `slavery`):
  - A nation under slavery whose division stands in an enemy town (a player's or a native village) while at war
    carries people off: 1 per 40 men every 20 s, up to one captive per man, stopped by an enemy division
    within 96 blocks.
  - The captives march with the division. In one of its own towns they become **bonded workers**: they work
    (added to the workforce) and eat, but need no housing and don't count for happiness or growth.
    The town panel shows them as "+N bonded".
  - Abolishing slavery frees them all: they become citizens where they are.
- [ ] **War on slavery** (`world/diplo/DiplomacyService.java`):
  - A nation that has abolished slavery can declare war on one that keeps it even through a non-aggression
    pact. Abolitionist allies and pact partners of the slaver stay out (subjects are still bound).
  - At war, the abolitionist can offer **Emancipation** (Diplomacy screen): if accepted, the slaver abolishes
    slavery for good, its bonded workers go free, and a truce follows.
  - The Diplomacy screen marks nations "Keeps slaves" or "Has abolished slavery".

## 5. Natives (`world/Tribes.java`, `tools/natives.py`)
Updated 2026-12-13 (decision 20 in `1830S_CONVERSION.md`): the natives are the game's barbarians.
- [ ] There are 316 peoples in 18 building styles and 464 villages at real places, 40 of the peoples in India
  (new style `native_indian`).
  - Each village is built when a player first comes within 160 blocks.
  - Add or split peoples in `PEOPLES` or `MORE`, then rerun the script.
- [ ] **Homelands:** each village holds land round it (fainter on the map). Fly over North America and India on the
  world map and check the land looks right.
- [ ] **War:** a foreign town or claims inside a homeland starts a war in about 10 minutes, a town within 600 km in
  15. Peace returns after 30 minutes. These timers now survive a restart.
- [ ] **Warriors:** 8 per village, spears and bows only. Check the fight by eye: spearmen run out at you, bowmen
  shoot arrows, and riflemen should win easily. Cavalry riding into spears should hurt.
- [ ] **Conquest:** kill a village's warriors (or march a division in), then hold it 2 minutes. Its land becomes yours,
  the council house stands empty to take over, and a slaving nation gets its people as captives. Take a people's last
  village and the people are gone.
- Natives are not traded with (decided 2026-12-10), and people were never to be traded (changed 2026-12-14: nations may trade bonded people).
- [ ] The Arctic, Sami and Mongol skins are the roughest; the Indian tribal skins are new.
- [ ] The Diplomacy screen now lists over 300 peoples.

## 6. Decided (2026-12-10)
- Slavery stays in, and abolition is permanent. Two new forts is plenty.
- **WW2 removed:**
  - **Items:** tanks, armoured cars, half-tracks, motorcycles, AA and AT guns, WW2 warships, the flamethrower,
    grenades, fuel, engines and tyres.
  - **Models:** 137 vehicle models, including all lorries, tanks, jeeps, flak and machine-gun mounts.
  - **Code:** the supply company drives a horse wagon, infantry marches, and wagons are the supply hubs.
- **New world:** `run-server/earth_1850` is a fresh copy of the Earth map, converted to 1.21.1, and the server now
  points at it (`level-name` in `server.properties`). The old `world` (16 GB) and `world_smoketest` are untouched.
  Delete them yourself when you're happy.

## Test status
Devtests run on 2026-12-10, after the last changes, with no game errors:
- **Pass:** towing (with the limber), laws, tribes, beachhead, beachcliff, economy, navy, navylooks and guns.
- **Ran clean:** these show what they should but have no pass/fail check:
  - `defences`: the Martello tower and star fort are manned, with 4 men and 12 men and their gun crews;
  - `army`: the German nation gets its Guard infantry;
  - `field` and `soldiers`;
  - `closeups`: the period models.
- **Retired:** the WW2-only tests: supply, tracerside, combat, views, sight, shells, terrain, wrecks and showcase.
- **Not checked by any test:** the new combat rules (cavalry against squares, the charge, the bayonet) only
  ran inside the field and soldiers runs. Check them by eye in a battle.

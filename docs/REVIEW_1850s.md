# 1850-1880 overhaul: review list

Go down the list in game and tick each box. Each item says where to change it if you don't like it.
Numbers are first guesses for balancing. The full decision log is `docs/1830S_CONVERSION.md`.

## 1. Look at it (creative world, 10 minutes)
- [ ] **Small arms:** each nation has a breech-loading rifle, a cavalry carbine, a rifle-musket and a
  sharpshooter's rifle. There are no machine guns or grenades. (`war/GunItem.java`, `tools/blender_period_guns.py`)
- [ ] **Field guns:** one per nation in four patterns (Napoleon, La Hitte, Armstrong, Krupp), plus the coehorn
  mortar. (`tools/blender_period_artillery.py`)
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
  - Blockhouse, Gun Battery, Rifle Pits, Redan, Coehorn Battery;
  - Chevaux-de-frise, Abatis, Torpedo Field.
- [ ] **New: Martello Tower** (town tier) and **Star Fort** (city tier). Each mans a field gun from stock.
  Are two new forts too many, given "keep buildings few"? Delete either `town_building/*.json` to drop it.
- [ ] Removed: the motor pool, the airfield, the flak battery and the AT minefield. Supply lorries are now the
  Freight Wagon Train, based at the supply depot.

## 3. Army
- [ ] **Unique units:** each culture gets one unit that only it can design, such as Highlanders, Zouaves,
  Bersaglieri, Cossacks and Gurkhas. (`war/UnitType.java` `unique(...)`)
- [ ] **Combat rules:** (`war/Field.java` `hit()`)
  - cavalry charging a formed infantry square is badly hurt, unless guns support it;
  - cavalry charging shaken or retreating troops does big damage;
  - an infantry ASSAULT against a shaken enemy breaks its morale faster (the bayonet charge).
- [ ] Soldiers use the bayonet at under 2.6 blocks instead of firing.

## 4. Laws (`world/law/Laws.java`)
- [ ] Renamed: communist state → absolute monarchy; single party → plebiscitary empire; five-year plan →
  crown manufactories.
- [ ] **New labour law** with three levels: free labour, serfdom and slavery.
  - Serfdom and slavery give more output, but less happiness, skill and stability.
  - Once a nation abolishes them (switches to free labour), it can never bring them back.
  - Is that the tone you want, or should slavery be left out?

## 5. Natives (`world/Tribes.java`, `tools/natives.py`)
- [ ] There are 48 peoples in 17 building styles and 96 villages at real places.
  - Each village is built when a player first comes within 160 blocks.
  - Add or split peoples in `PEOPLES`, then rerun the script.
- [ ] **War:** a foreign town within 600 blocks for 15 minutes starts a war, and peace returns after 30 minutes.
  At war, 6 warriors turn out when an enemy comes near.
- [ ] There is no trading with natives yet, and grievances reset when the server restarts.
- [ ] The Arctic, Sami and Mongol skins are the roughest.

## 6. Leftovers you may want to decide
- [ ] The WW2 items (tanks, aircraft, fuel) are still registered so old worlds load. They are hidden from
  creative. Should they be deleted outright, which would break old worlds?
- [ ] The WW2 vehicle models are still in the jar, though unused. Should the WW2 archive be split off?
- [ ] May `run-server/world` and `world_smoketest` (about 32 GB) be deleted? I have not deleted them.

## Test status
Devtests run on 2026-12-10, after the last changes, with no game errors:
- **Pass:** towing (with the limber), laws, tribes, beachhead, beachcliff, economy, navy, navylooks and guns.
- **Ran clean:** these show what they should but have no pass/fail check:
  - `defences`: the Martello tower and star fort are manned, with 4 men and 12 men and their gun crews;
  - `army`: the German nation gets its Guard infantry;
  - `field` and `soldiers`;
  - `closeups`: the period models.
- **Retired:** the WW2-only tests `supply` and `tracerside`.
- **Not checked by any test:** the new combat rules (cavalry against squares, the charge, the bayonet) only
  ran inside the field and soldiers runs. Check them by eye in a battle.

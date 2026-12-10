# Judgement calls to review

These are choices made while you were away. Each item says what was chosen and where to change it. Numbers are
first guesses: they're meant to be tuned in the balancing pass.

## Armies in the field (war/Field.java, war/Doctrine.java)
- **Marching pace** `Field.PACE = 0.25` (was 0.45; decided 2026-12-08: slower): blocks a second per km/h of road
  speed, so foot infantry 1 block/s and a 20 km/h motorised column 5.
- **Contact** at 48 blocks; **frontage** 40 blocks per division when several are given one destination.
- **Encirclement**: a division counts as surrounded when the widest gap between enemy bearings is under 150°.
  Surrounded and out of organisation, it surrenders; otherwise it retreats 160 blocks or to the nearest own town.
- **Supply** is drawn straight from the nearest own town's stockpile within 480 blocks (960 with a completed
  supply depot), every 10 s: ammunition, fuel and bread, up to 5 % equipment back each time, and up to 4 men
  (taken from that town's population). There is no separate supply-line model for divisions yet.
- **Default tactics**: Standard Attack and Standard Defence. Hold and Delay etc. are opt-in from the panel.
- **NATO counters** show XX (division) although our divisions are 100–200 men, nearer a battalion. Easy to change in
  `client/army/Draw.counter`.
- **Attack hotkey is T** on the map (A is used by the camera pan).
- Bombardment damage was halved after the first test (artillery shredded everything).

## Artillery (vehicle/Artillery.java)
- Maximum ranges: mortars 250 blocks, field guns 450–700 (600 default), at 45° on the top charge. Five charges
  (45 %, 60 %, 75 %, 88 %, 100 % of the top velocity).
- A fire mission's shells are physically fired wherever the target's chunks are loaded and ticking (decided
  2026-12-08; it used to need a player within 260 blocks); the field model's damage still applies everywhere.

## Hand-held weapons (war/GunItem.java, war/GunFire.java, client/gun/*)
- The issued **Rifle, Submachine Gun, Machine Gun and Flamethrower** items are now the guns themselves.
  Left mouse fires (held: automatic), right mouse aims, **R** reloads. A gun looks like its nation's culture's model
  (31 models, tools/blender_guns.py), set the first time a nation member carries it.
- Guns now **stack to 16** (were 64) so a stack in hand isn't an armoury; depots count them the same.
- One **small arms ammo** item fills one magazine of any gun; the flamethrower refills from one **fuel**.
- Stats (damage / rounds per second / magazine / range): rifle 11 / bolt every 1.1 s / 5 / 160; SMG 5 / 10 / 32 / 70;
  LMG 7 / 10 / 40 / 140; flamethrower 2.5 a tick + fire / 16 blocks. Head hits do double, damage falls to half at
  twice the range. One table, `GunItem.Spec`.
- First person: the player's own arms (skin and sleeves) hold the gun, right hand on the grip, left under the
  fore-end, reaching from fixed shoulder points (`GunRenderer.SHOULDER_*`). Third person uses the vanilla crossbow pose.
- Aiming zooms the view 30 % with a rifle, 15 % otherwise.

## Resources
- **Tungsten**: 28 real deposits (China dominant; Portugal, Spain, Burma, Korea, Bolivia, US, Australia, USSR;
  later finds marked "found 1941/43/44/54"). Tungsten Mine → wolframite; Tungsten Mill (town tier, 10 MW)
  4 wolframite + 1 coke → 2 ferro-tungsten. **Every batch of AP shells now needs 1 ferro-tungsten.** If that is too
  hard on nations without a deposit, make it a second, cheaper AP-shell line instead of a hard input. **Decided:** keep
  the hard input (trade for it).

## Territory
- Verified by the `claims` devtest: a town's land grows 25 → 49 → 121 → 225 chunks with its tier, its nation's
  territory follows, and the cap (400 + 2 per resident) holds.
- **Fixed**: a growing town used to take foreign chunks into its own land list (the nation map didn't, but the town
  did). It now stops at another nation's border.
- **Fixed**: a disconnect ("Failed to encode packet towns_sync") when a town changed while its sync packet was being
  sent.

## Navy (war/navy/*, client/army/NavyMapUi.java, tools/blender_warships.py)
- **One design per class, not per culture.** Submarine, destroyer, light cruiser, battleship, carrier and landing ship are generic WW2-style ships (Blender, `tools/blender_warships.py`). Per-culture variants are possible later with the same script.
- **Naval Dockyard** (new building, city tier, needs a shore like the port): six production lines. Build times are 4 min (landing ship) to 40 min (battleship); costs are in `town_building/naval_dockyard.json`. It has its own structure: a building slip with a grey hull on the stocks, a gantry crane over it, and a fitting-out quay with a hammerhead crane (`tools/bld_infra.py naval_dockyard`). A battleship is 400 steel, 160 armour plate, 10 engines and 20 gun barrels.
- **Ships go into the town's stock.** "Form fleet" on the navy map turns the warships at every port into a fleet; "Lay up" puts them back. They can also be launched one at a time as drivable vehicles from a port, like tanks from a depot.
- **Fleet numbers** are all in one table, `ShipClass.java`: speed, surface/torpedo/anti-submarine/AA attack, HP, armour, piercing, visibility, detection, carrier air, divisions carried and repair steel. Ship health and armour for the drivable vehicles are in `VehicleSizes.health` and `Armour.PLATES`/`GUNS`.
- **Missions:**
  - Hold, Move, Return.
  - Patrol (shift-click several points), Strike (hunts enemy fleets within 400 blocks of its points), Raid (every 30 s, chance to sink an enemy cargo ship whose route ends within 900 blocks), Escort (cuts raid chances within 400 blocks).
  - Bombard (shells enemy divisions in battle within 220 blocks), Invasion (lands embarked divisions at 35 % organisation).
- **Battles:** hostile fleets within 80 blocks fight once a second. Bigger ships draw more fire, and two or more destroyers screen the capital ships (0.6×). Submarines are hidden unless a fleet with anti-submarine ships is close, or they attack. A fleet below 35 % strength breaks off for home.
- **Repair:** in its home port, 5 % HP every 5 s, paid in steel (1-14 per step depending on class).
- **Landing ships carry 2 divisions each.** Embark needs the divisions within 120 blocks of the fleet. Embarked divisions are off the map, and they are lost if the fleet sinks.
- **Sea test:** fleets sail on the sea mask (config/octocraft/seamask.png), or else on ocean/river biomes, and steer round land. Not tested on the real Earth map yet.
- **Carrier air wings:** fighter, attack and recon wings can transfer onto a carrier fleet (Transfer with the area near her; heavy bombers can't). A carrier holds 36 planes (`Fleets.CARRIER_PLANES`). The wing then flies from wherever the fleet is. Its fuel and bombs come from the fleet's stores, which carriers fill in their home port from the town (300 fuel and 120 bombs per carrier). Laying the fleet up puts the stores back ashore. If the carrier is sunk, a wing in the air breaks off for the nearest airfield within its range (else it is lost), and a wing parked aboard goes down with her. **Tested (devtest `carrier`, 2026-12-08):** attack and fighter wings transferred aboard, bombers refused, stores filled to 300/120 in port, the parked wings rode with the fleet, stand-down at sea refused, an attack sortie took 12 fuel and 12 bombs from her stores, and after the sinking the attack wing landed at the airfield town. Fixed: parked wings used to be moved to the nearest airfield when she sank; a wing in the air now breaks off at once and checks its range; laying up a carrier fleet stands its wings down ashore first, and merging fleets moves the wings with the carrier.
- **Port blockades:** an enemy fleet at sea within 250 blocks of a port (`Fleets.BLOCKADE`) stops cargo ships of supply lines to or from it ("X is blockaded by Y's fleet"). This holds unless your own or allied fleets there are at least as strong. Ships already under way carry on. Our fleets lying in the port count against it. **Tested (devtest `blockade`, 2026-12-08):** an enemy cruiser and destroyer 150 blocks off one of two ports stopped both lines between them with the message (300 blocks off: no blockade); a stronger fleet of ours in that port lifted it and the ships sailed; with it gone the port was blockaded again but the ships under way delivered; with the enemy gone the port was open. Fixed: a fleet of ours in port didn't count; a port where no player was near read as "not by deep water" (its chunks weren't loaded), so quays now load their chunks and are cached. Also fixed: a ship's crew walking out to her from the port drowned in the water (the ship then lay "crew killed" for good); a crewman who steps into the water is now taken aboard.
- **Decided 2026-12-08:** carriers have no built-in strike. A carrier fights only through the wings aboard (attack wings on Naval Strike).
- **Not done:** mines at sea (skipped). Fuel at sea is done (see the last section).

- **Decided 2026-12-09:** per-culture warship designs go on the roadmap (each culture its own destroyer, cruiser,
  battleship look). Carrier wings and port blockades get devtests now.

## Air (war/air/*, client/army/AirMapUi.java)
- **Wings** are formed on the air map ("Form wings") from the planes in stock at each airfield town: one wing per type, at most 24 planes (`AirWar.MAX_PLANES`). Merge, split and stand down (the planes go back into stock).
- **Sorties are physical.** Each plane takes 1 fuel per sortie (bombers 3) from its airfield town's stock. Attack aircraft also take 1 bomb and bombers 2, but only on CAS, bombing and naval strikes. A wing flies to its area at cruise speed, works there for 60 s (`LOITER`), flies home and rearms for 30 s (`REARM`). With no fuel or bombs it stays grounded ("No fuel").
- **Ranges** (blocks from the airfield): fighter 1400, attack aircraft 900, bomber 2400, recon 2000. All numbers are in `AirClass.java`.
- **Verified (air test):** wings sortied and used fuel and bombs. CAS wore a front division from 60 to 20 organisation. The red interceptors were shot down, recon spotted the hidden red fleet, and Stand down returned every plane to stock. Planes and laid-up ships now always fit back into storage, so they are never lost to a full warehouse.
- **Missions:**
  - Air superiority and Intercept (intercept goes after bombers and attack aircraft first).
  - Close air support: hits enemy divisions in battle in the area; their division AA shoots back.
  - Strategic bombing: one raid every 30 s on the nearest enemy town. It knocks production lines back by 25 % (they ramp up again like retooling) and burns up to 8 % of the stockpile. I eased this from every 10 s and 15 % after the test: 12 bombers had halved a town's stockpile in 70 s. If the town's chunks are loaded, real explosions go off there; they damage entities but don't break blocks.
  - Naval strike: the ships' AA shoots back; dived submarines are hard to hit.
  - Recon: sees enemy divisions and fleets, including submarines.
  - Transfer.
- **Air superiority:** a side's fighters over an area weaken the other side's bombing and CAS there (to a floor of 20 %).
- **Seeing enemy planes:** they show on your map over your land, near your divisions or fleets, or near your own airborne wings.
- **Flak Battery** (new military building, settlement tier): four gun pits and a command post. Each battery shoots down about 0.25 planes per raid on its town.
- Wings near players are now flown as real aircraft (see Aircraft fighting as entities). Carrier planes are flown by the wings aboard (decided 2026-12-08: no built-in carrier strike).

- **Decided 2026-12-09:** bombing raids break blocks (real craters and wrecked buildings in loaded towns). **Done:** a
  raid on a loaded town drops sticks of 4.5-power bombs with block damage (the `bombCraters` switch turns it off).

## Marines
- **Marine squad** (new line unit): 6 rifles, 2 SMGs, 1 MG, 2 explosives. A division lands at 35 % organisation, rising to 85 % if all its line squads are marines.

## Soldiers near players (war/Soldiers.java, war/SoldierEntity.java)
- **Unpack and pack:** a division within 160 blocks of a player turns into real soldiers, one for every 4 men (at most 32). When no player is within 220 blocks they are packed away. The division's position and the battle maths stay authoritative.
- **Formation:** soldiers stand in the division's formation (line in two ranks, column, or wedge) and facing.
- **Weapons:** a machine gun and a sub-machine gun to every 8 men, by composition. Each army has its own uniform and helmet (`tools/gen_soldier_skins.py`).
- **Firing:** soldiers shoot real rounds (the hand-held guns' hitscan) at enemy soldiers and at players whose nation is at war with theirs. Rules of engagement apply: Return fire only shoots back at whoever hit them; Hold fire stays silent.
- **Casualties:** each soldier killed costs his division 4 men, a share of equipment and a little organisation. The field maths still runs as well, so a fight near a player counts both.
- **Kneeling:** a soldier who is firing and not moving kneels, which makes him a smaller target. There is no real cover-seeking yet (moving to walls or craters).
- **Own ranks:** soldiers' rounds pass through men of their own nation, so the back rank can fire through the front.
- **Verified:** 11 armed soldiers a side unpacked, fought (46 men down to about 20 in 30 s) and packed away at 1200 blocks. The attacking division advanced. Fights near a player are fast and very lethal: tune `MEN_PER_SOLDIER` and the 0.8 damage factor in `SoldierEntity.fire`.

- **Decided 2026-12-09:** damage stays; soldiers seek cover (walls, craters, houses) when under fire, which slows
  fights naturally. **Done:** cover-seeking was already there (a wall between him and the enemy, or a window); the search
  now reaches 8 blocks (5-11 by experience), and a man pinned in the open with no cover goes prone (a 0.6-block
  target, drawn lying flat). Not yet re-measured in the soldiers test.

## Division vehicles near players (war/DivisionVehicles.java)
- **What shows:** a division's tanks, tank destroyers, armoured cars, SPAA and towed AT, field and AA guns, at most 6 (`MAX_VEHICLES`), scaled by its equipment. Lorries, motorcycles and mortars stay notional. They are real vehicles of the culture's design with their real load and fuel.
- **Behaviour:** they keep station 14 blocks behind the soldiers' line and spread across the front. They lay their guns on the nearest enemy they can see within 110 blocks: armour-piercing at vehicles, HE plus the coaxial MG at men. Rules of engagement apply.
- **Losses:** a vehicle wrecked costs the division its share of equipment and 2 organisation. The wreck stays.
- **Taking one over:** a player of the nation can climb in and drive it, and the crew stops while he does. It vanishes when the division packs up.
- **Choice I made:** they slide along the ground to keep station rather than path-finding, so they may clip through small obstacles. Proper driving AI is a bigger job.

- **Decided 2026-12-09:** they drive with the AI driving (path-finding) instead of sliding. Already so: see "AI
  vehicles drive themselves" (this note was stale).

## Squad micro (client/army/SquadView.java)
- **Picking squads:** with one of your divisions selected and unpacked near you, each squad of 8 shows as a numbered marker on the overhead map. Click a marker to pick a squad (shift adds).
- **Orders:** right-click sends the picked squads to that point. Alt + right-click, or "Rejoin", puts them back in formation.
- **Limits:** squad orders are only positions for now, and are forgotten when the division packs.

- **Decided 2026-12-09:** all three: squads remember their orders across pack/unpack; "hold here, take cover" and
  "assault that point" orders; rules of engagement per squad. **Done:** orders live on the division (saved) and lapse
  once it has moved 150 blocks from where they were given. Right-click: hold that spot in cover; ctrl + right-click:
  assault it; F / R / H: the picked squads' own rules (fire at will, return fire, hold fire), D back to the
  division's. Not yet tested in game.

## AI gun crews (vehicle/GunCrews.java)
- **Ordering:** mark a gun target on the map ("Mark gun target"), then "Crews: fire 6 rounds" (shift: 20). Every unmanned mortar or field gun of your nation within its range of the mark (and within 720 blocks) fires at it.
- **How the crew fires:** it swings the piece onto the bearing, picks the smallest charge that reaches and lays the elevation from the range table. It fires its real HE rounds at the gun's own rate.
- **Ending:** the mission ends early if a player climbs on, or the gun runs out of rounds or its breech is knocked out.

## Trade between nations
- **Who can trade:** a supply line can deliver into an ally's or a trade partner's town, and convoys use each other's roads. War or an embargo (by the receiving nation) blocks it, and the line shows why.
- **No currency:** it is goods for goods, each side running its own lines. Tariffs and trade profit are still only labels. If you want a currency or automatic barter, that is a design decision for you.

- **Decided 2026-12-09:** goods for goods stays; the tariff and trade-profit labels are removed. **Done:** the trade
  laws lost their (inert) trade-profit and tariff modifiers and the texts no longer mention them.

## Known from tests
- The production test ran power stations down to 0 MW; that's an economy balance question, not a bug.

- **Decided 2026-12-09:** rebalance power (stations give more, buildings draw less) so towns run short less often.
  **Done:** power station 40 -> 60 MW, hydro dam 60 -> 90 MW; aluminium smelter 40 -> 30, synthetic rubber 25 -> 20,
  aircraft factory lines 20 -> 15.

## Vehicles: crew and the Archer
- **Crew hidden under armour:** players riding a tank, tank destroyer, armoured car or half-track (vehicle kind "tank" or "apc") are no longer drawn. Lorries, jeeps, motorcycles, guns, aircraft and ships still show their riders. See `OctocraftClient.hideCrew`.
- **Archer turned round:** the real Archer's 17-pounder pointed back over the engine deck, and it fought in reverse. The game drives forward and fires a casemate gun ahead, so it drove gun-last and fired out of its back. The model is now turned 180°, so the gun leads and the exhaust is under it (`ARCHER` axes in `tools/ww2_import.py`). This affects both td_north_african and td_low_countries.
- **M17 quad .50 (American and Brazilian SPAA):** the gun mount was cut down to 400 faces on import, which left four barrels and their mount as jagged shards. It is now allowed 2400 faces for the guns and 5000 for the mount (`gun_target`/`turret_target` in `tools/ww2_import.py`; `gun_target` is now settable per model). I checked previews of the other eight SPAA models and they look clean.

## Tank rounds and the world (vehicle/Ballistics.java)
- **AP:** armour-piercing shot breaks the block it hits.
- **HE:** a high-explosive shell (tank guns, field guns, mortars) blows out a small, ragged-edged hole round the burst. Its radius is 1 to 2.5 blocks, scaled from the shell's blast radius.
- **What survives:** no drops. Blocks tougher than stone (blast resistance over 6.5 for HE, over 9 for AP: obsidian, bedrock, reinforced blocks) and blocks with a block entity (chests, furnaces, town blocks) are spared. Water isn't touched.
- **Switch:** `combat.shellBlockDamage` in the server config turns it off. Bombs keep their own `bombCraters` switch.
- **Claims (decided 2026-12-08):** shells and bombs wreck anything, claimed land included.
- **Heavy shells:** artillery falling from above and naval guns make a real blast crater. Its power is the shell's blast radius × 0.6 for artillery or × 0.65 for naval guns, at most 10.5 (TNT is 4). That's about 3.6 for a 105 mm, 5 for a cruiser and 10 for a battleship. The blast only breaks blocks; people and vehicles take the shell's own splash damage. A fleet on Bombard also drops real craters round the divisions it shells, when that ground is loaded: a salvo every 5 s, sized by its heaviest gun.
- **Shell whistle:** artillery rounds fired from above play a falling whistle about 1.8 s before they land, at the spot they will hit. Big direct-fire HE (blast radius 4.5 or more, i.e. heavy naval guns) whistles once as it passes within 70 blocks of a player. Ship bombardment of the shore whistles too.

## Airborne (war/air/AirWar.java, airdrop)
- **Transport aircraft:** one per culture, built by the aircraft factory (2 airframes, 2 aero engines, 2 glass, 80 s). They form transport wings like any other aircraft. They can only transfer, stand by or carry a drop. They have no guns except the dorsal gun on the Ju 52, Li-2 and SM.82.

  | Culture | Aircraft |
  |---|---|
  | Central European | Ju 52/3m |
  | Nordic | Ju 52 "Tp 5" |
  | Mediterranean | SM.82 |
  | Anglo-American | C-47 |
  | North African | Dakota III |
  | Low Countries | C-47 |
  | South American | C-47 |
  | Eastern European | Li-2 |
  | French | Potez 650 |
  | East Asian | Ki-56 |

- **Paratrooper squad:** a new unit type (tag AIRBORNE). It has more SMGs and explosives than line infantry and no heavy weapons, and takes 120 s to train.
  - A division counts as **airborne** only if all its line units are paratroopers and its support companies have no vehicles.
  - The army map shows an **Airdrop** button when every selected division is airborne.
- **The order:**
  1. Click Airdrop, then click the drop zone.
  2. Each division boards a transport wing that is standing by at an airfield within 300 blocks of it. The wing needs at least one plane per 20 men (`MEN_PER_PLANE`), and the drop zone must be within the wing's range.
  3. The wing flies there and the division comes down around the point. It lands scattered over 60 blocks (up to 3× that with enemy fighters about) at 50 % organisation.
- **Losses:**
  - Transports shot down on the way cost the same share of the men.
  - A wing that is wiped out with troops aboard loses the division.
  - Standing a loaded wing down unloads the troops at its airfield.
  - Enemy interceptors prefer loaded transports.
- **Tested:** 54 paratroopers boarded 8 transports, flew 550 blocks and landed 25 blocks from the point. A line infantry division was refused.
- **To decide:** the numbers (20 men a plane, the scatter, the 50 % organisation), and whether drops should need a "jump school" building.

- **Decided 2026-12-09:** keep the numbers (20 men a plane, the scatter, 50 % organisation); no jump school.

## Ground vehicles and terrain (vehicle/Terrain.java)
- **Surface:** what's under a driven vehicle sets its speed, as a share of road speed (wheels / tracks), and its grip.

  | Surface | Wheels | Tracks |
  |---|---|---|
  | Road (stone, planks, path) | 100 % | 100 % |
  | Grass and dirt | 62 % | 85 % |
  | Gravel | 70 % | 85 % |
  | Sand and snow | 38 % | 70 % |
  | Mud, clay and soul sand | 18 % | 50 % |

  Ice rolls freely but barely steers or brakes. Low grip also makes the vehicle slide: it keeps going the way it was moving.
- **Slopes:**
  - A climb takes speed off, and gravity pulls along a slope.
  - Each type has a steepest climb: tanks 31°, heavy tanks 28°, jeeps 27°, armoured cars 24°, lorries 20°. Past it, the vehicle stalls and rolls back.
  - Across a slope steeper than 27° (wheels) or 33° (tracks) it slides sideways.
  - The hull pitches and leans with the ground, and other players see it too.
  - A one-block step jolts wheels (−28 % speed) more than tracks (−10 %).
- **Water:**
  - Wading slows a vehicle to 35 %.
  - Water deeper than its ford floods the engine: jeeps, motorcycles and armoured cars flood in 1 block; tanks, half-tracks and lorries in 2.
- **Crushing:**
  - Any driven vehicle flattens plants and crops and tramples farmland.
  - Tanks and other tracked or armoured vehicles also go through fences, gates, glass, leaves (hedges), doors, beds, hay and signs.
  - Anyone in the way is shoved aside and hurt by its speed and weight.
  - Switch: `combat.vehicleCrush`. Claims are not checked, the same as shells; **you decide**.
- **Falls:** driving off a bank faster than 0.75 blocks a tick of fall hurts the vehicle.
- AI division vehicles and convoys drive by the same rules (see "AI vehicles drive themselves").

- **Decided 2026-12-09:** vehicle crushing ignores claims, like shells (`combat.vehicleCrush` stays as the server switch).

## Soldier AI: the chain of command (war/Tactics.java)
- **The hidden command structure:**
  - **Battalion:** the division, which sets the mode from its field order: rest, advance, attack, defend or withdraw.
  - **Company:** lays out the squads.
  - **Platoon:** two squads under an officer.
  - **Squad:** eight men under an NCO. The NCO is a real soldier, the lowest surviving number in the squad.
- **Attack:**
  - Two squads are the base of fire. They close by bounds to 45–60 blocks and fire.
  - The rest go round a flank (alternating sides per division) by bounds. Then they assault, once the enemy is close or not pinning them, or straight away if they are veterans.
  - Bounds: one squad runs about 12 blocks and goes to ground before its partner moves.
- **Defence:**
  - Squads hold a line in cover, and a fourth squad stays back as a reserve.
  - A squad down to 45 % falls back 15 blocks.
- **Withdrawal:** by bounds, one squad covering the other.
- **Rest:** loose rings watching outward.
- **Advance:** loose wedges, with a point squad ahead.
- **Spotting:** whatever any man sees is reported, so the whole unit faces the enemy and knows where to seek cover. If nobody sees anything but the field model has the division in battle, the enemy division's position is used.
- **Suppression:**
  - Near misses (any rifle or MG round within 2.5 blocks) and shell bursts pin men.
  - A pinned man stops, kneels, shoots wide and often doesn't shoot.
  - A pinned squad won't bound.
- **Losing leaders:** when an NCO is hit, his squad holds and fires for about 4.5 s (less for veterans) while the next man takes over. Losing a platoon's officer (its first squad's NCO) shakes the other squad too.
- **Experience** (`Division.xp`, 0–1; grade in the order panel):

  | Grade | xp |
  |---|---|
  | Green | under 0.15 |
  | Trained | 0.15–0.35 |
  | Regular | 0.35–0.6 |
  | Veteran | 0.6–0.85 |
  | Elite | 0.85 and up |

  - Finishing training gives 0.2.
  - Drilling raises it to 0.45 (Regular). That needs the division idle or dug in within 250 blocks of its home town, and takes about 30 minutes.
  - Only fighting takes it higher: about +0.036 a minute in battle, slowing as it rises.
  - Effects on the soldiers: aim, how far apart they spread, how far they look for cover, how fast they react, how much fire pins them, how long they're lost without an NCO, and how long their bounds are.
  - Effects in the field model: firepower ×0.8–1.2, and casualties ×1.15–0.85.
- **To decide:** the drill cap and rates, and whether replacements should dilute experience (they don't yet).

- **Decided 2026-12-09:** replacements dilute experience in proportion to the men replaced; the drill cap and rates stay.
  **Done:** replacements arrive at 0.2 (fresh from training) and the division's experience is the men-weighted mean.

## Destroyed vehicles and wrecks (vehicle/Wrecks.java, client/rail/VehicleRenderer.java)
- **The explosion** (sized to the vehicle):
  - Armour: a fireball, then its ammunition cooking off in 4–9 bursts over a few seconds. One tank in three (picked by its id, so every player sees the same) blows its turret clear: a jet of flame from the ring, and the turret flies about 7 blocks up and lands upside down 3–6 blocks away.
  - Lorries and cars: a fireball, and half the time the fuel tank goes a moment later.
  - Aircraft: a fireball.
  - Guns: a smaller blast.
  - Ships: keep their sinking.
- **Burning:** a wreck burns with flames and a smoke column for 2 minutes, smoulders for 10, then gives off the odd wisp.
- **Wreck look:** every vehicle model has a burnt-out version, drawn from its own mesh:
  - patchy soot, scorched paint and rust, laid out differently for each wreck;
  - the hull sunk and at an angle;
  - the turret knocked askew and the gun drooping, or the turret missing (lying beside the hull) if it was blown off.
- **Persistent:** wrecks stay where they burned, through chunk unloads and restarts. That includes a division's own vehicles and shot-down aircraft (they used to vanish).
  - Bug fixed: logistics used to drop a destroyed vehicle's record within a second, as a "stranded shipment", so wrecks disappeared once their chunk unloaded.
- **Decided:** salvage. Players break wrecks up for steel (see Clearing wrecks).

## Aircraft landing gear (tools/ww2_air.py, client/rail/TrainModels.java, VehicleEntity.gear)
- **Automatic gear:**
  - Goes up once the aircraft is climbing more than 6 blocks above the ground (or above 45 blocks).
  - Comes down on the approach: below 24 blocks, descending, and slower than 70 % of top speed. Always down on the ground.
  - Each client works this out from the motion it sees, so there is no new network traffic.
- **Timing:** about 6 s for fighters and close-support aircraft, 11 s for bombers and transports.
- **Retraction movement by type:**

  | Movement | Types |
  |---|---|
  | Outward into the wing | Bf 109, Spitfire |
  | Inward | Zero, Yak-9, D.520, C.202, Hurricane, P-47 |
  | Rearward | J 22, Ba.65, and the twins into their nacelles |
  | Rearward, wheels left half out | Il-2 |
  | Forward, tyres left showing | B-17, C-47 / Dakota / Li-2 |

  Tail wheels retract rearward. Fixed-gear types (Stuka, Storch, Ju 52, Lysander...) don't change.
- **Not modelled:** the 90° wheel twist of the P-40/Corsair type, and separate gear-door panels (the doors move with the legs).
- **Fixed:** four-engined types (B-17, Lancaster) had gear legs in all four nacelles. They now have them in the inboard pair only.
- **Fixed:** parked aircraft and vehicles twitched on the ground. A parked vehicle is now pressed lightly onto the ground instead of flickering between grounded and airborne.

## City defences (tools/bld_defence.py, vehicle/Garrisons.java, MineBlock, Searchlight*)
- **Twelve works in a new "defence" build category:**
  - Heavy Flak Position and Light Flak Position;
  - Searchlight Post;
  - MG Bunker and AT Bunker;
  - Fire Trench, MG Nest and Mortar Pit;
  - Dragon's Teeth and Barbed Wire;
  - Anti-Personnel and Anti-Tank Minefields.
- **Tiers:** heavy flak, the AT bunker and the searchlight need a Town. The rest need a Settlement.
- **Garrison:** each manned work adds a job row, "Man the X", with its crew size. Workers assigned there are the garrison.
  - With a player within 160 blocks, the men stand at their posts (loopholes, fire step, around the gun) as real soldiers and fire on any enemy at war in reach.
  - A man killed is a townsman lost (population −1). His post is refilled after 60 s if workers are still assigned.
- **Guns** are real pieces that persist in the world:

  | Work | Gun | Crew | Fires with |
  |---|---|---|---|
  | Heavy flak | 8.8 cm class (every nation for now) | 6 | 4 |
  | Light flak | The nation's own 20/37/40 mm (Germans: the 20 mm Breda model as a stand-in) | 4 | 2 |
  | AT bunker | The nation's anti-tank gun, ±30° arc, armour-piercing | 4 | 2 |
  | Mortar pit | Bombs any enemy its observer can see out to 400 blocks | 3 | 2 |

  - Short-handed crews reload slower.
  - Guns are topped up from the town stockpile once a minute.
- **Flak:**
  - A predictor leads the target, and time-fuzed shells burst among the aircraft, with splinters out to 1.4× the blast radius.
  - A player firing an AA gun gets shells that burst when close to an aircraft (a well-set fuze), so player flak works too.
  - At night, fuze and aim errors triple unless a searchlight holds the target.
- **Searchlights:** a real beam, swept at night while manned. It locks onto the nearest enemy aircraft within 320 blocks.
- **Raids** (when nobody is near): flak batteries count 1 each, heavy positions 0.5, light 0.3 (scaled by crewing). At night that is multiplied by 0.35 + 0.3 per manned searchlight, up to 1.
- **Mines:**
  - AP mines are set off by players and soldiers; AT mines only by vehicles, striking through the belly and knocking out the running gear.
  - A mine checks the nation of the town whose land it lies in: that nation's people and vehicles know the lanes. On unclaimed land, mines go off for anyone.
  - Mines can be dug up by hand without going off (mine clearance).
- **Obstacles:** dragon's teeth stop tanks (too tall to climb, too close to pass between); infantry walk through. Wire slows men; vehicles crush it.
- **Test result:** 33 men at their posts and 4 gun crews; the circling enemy fighter shot down in about 15 s by 12 airbursts.
- **Bug fixed:** a gun's shell could strike its own crew standing beside the muzzle.
- **To decide:**
  - per-nation heavy AA models (3.7-inch, 90 mm M1, 85 mm 52-K, 90/53, Type 88);
  - whether demolishing a work removes its gun (now it stays);
  - whether a destroyed gun should be replaced from a gun item in stock;
  - whether garrisons should take experience from the barracks.

- **Decided 2026-12-09:** all four: per-nation heavy AA guns; demolishing a work removes its gun (back into stock); a destroyed gun is
  replaced from a gun in the town's stock; garrisons take the barracks' experience. **Done (3 of 4):** a work's piece now
  comes out of the town's stock (AA gun for both flak positions, AT gun, mortar; none in stock: the work stands empty),
  a wrecked one is cleared and replaced from stock, and pulling the work down puts its gun back (tested: defences
  devtest). Garrison men are 0.35 (Trained) where the town has barracks, else 0.2. **Done (2026-12-08):** per-nation heavy flak. The 52-K (USSR), 90/53 (Italy) and Type 88 (Japan) are
  TigerAce1945's 1:100 meshes (CC BY-NC-SA, credited); the QF 3.7-inch (Britain) is hand-built in tools/blender_kit.py
  from public-domain photographs. The Americans, Brazil, the Low Countries and the French man the 3.7-inch (no
  free model of the 90 mm M1 or the French 75 mm CA exists); Germany and the Nordic nation keep the 8.8 cm. Each has
  its own shell (Armour) and fires as heavy flak (one shell at a time, the long reach).

## Aerial bombs by size (vehicle/Bombs.java)
- **Four bombs, no incendiaries:**

  | Bomb | Item | Blast radius | Crater (TNT is 4) |
  |---|---|---|---|
  | 250 kg | the old "Aerial Bombs", renamed | 9 | 4.5 |
  | 500 kg | new | 11.3 | 5.6 |
  | 1,000 lb | new | 11 | 5.5 |
  | 2,000 lb | new | 14 | 7 |

  - The falling bomb's model scales with its weight.
- **Loading is by weight, not count:**

  | Aircraft | Lift |
  |---|---|
  | Close support (Ju 87 D, P-47 with two 1,000 lb) | 1,000 kg |
  | Medium bombers | 2,000 kg |
  | Heavy bombers | 4,000 kg |

  - Any mix that fits can be loaded by hand.
  - A depot tops up with 250 kg bombs in the room left.
  - The heaviest bomb drops first, and the pilot sees "500 kg bomb away".
- **Munitions plant recipes:**

  | Bomb | Explosives | Steel | Time |
  |---|---|---|---|
  | 500 kg | 8 | 4 | 80 s |
  | 1,000 lb | 7 | 4 | 75 s |
  | 2,000 lb | 14 | 7 | 140 s |

- **Decided (review 2026-12-08):**
  - Bombs by culture: the munitions plant only offers the sizes the nation's air force used. 1,000 and 2,000 lb for
    anglo_american, north_african (British), low_countries (Free Belgian/Dutch, RAF kit) and south_american (Brazil, US
    kit); 500 kg for everyone else. 250 kg bombs stay open to all.
  - Map bombing raids load the heaviest bombs the field has, filling each bomber's weight (the 250 kg count it stood
    for), topped up with 250s. A raid's effect scales with weight^1.15 per bomb, so a 2x 2,000 lb + 250 kg load is
    about 23 % stronger than the same weight in 250s. Carrier wings and close support still use 250s.
  - HUD keeps the bare count.

## Flight model (forces, not arcade)
- Aircraft now fly by thrust, drag, lift (from speed² and angle of attack, stall at 15°) and weight, with momentum: they bank and pull to turn, lose speed in hard turns, gain it in dives, and stall when slow. The mouse still flies: a pilot model rolls and pulls toward where you look.
- Take-off: rotation is automatic past take-off speed (look well down to hold it on the runway); climb-out holds ~10° nose-up until 18 blocks up. Tested on a flat strip: Bf 109 lifts off ~35 blocks, B-17 ~37 blocks (just airborne at the 60-block airfield end).
- Stall speeds lowered from 36% of top speed to 25–30% so the airfield runway suffices. Real ratios are similar (Bf 109 ~26%).
- Bank limits by type: fighters 85°, CAS 70°, bombers 40°, transports 35°.
- Touchdown: sink ≤ 0.3 b/t (≈6 m/s) is fine; 0.3–0.7 damages; harder, or nose-down at speed, wrecks. Tested: see
  "Landings (tested)" below.
- Bombers are not heavier when loaded with bombs or fuel (take-off run is the same full or empty).
- Riders (player and NPC crew) are no longer drawn inside aircraft.

- **Decided 2026-12-09:** aircraft stay weightless (same take-off run loaded or empty).

## Landings (tested)
- Touchdown sink of 0.3 b/t (6 m/s) or less is harmless; 0.3-0.7 damages; harder, or nose-down more than 15 deg at speed, wrecks. Tested: fighter and B-17 gentle landings undamaged; a 45-degree dive into the ground wrecked the fighter.
- Landing needs the throttle shut and a flare; with throttle on, planes float a long way in ground effect. (Settled by the landing flaps below.)

## Front lines and regions
- Front lines: drawn on the army map ("Draw front"), divisions put on them with "To line" share it in equal stretches (nearest division to nearest stretch) and DEFEND_LINE their stretch. Adding or losing one re-shares. A stretch over 3 frontages (120 blocks) is labelled "thin". Tested: 3 then 4 divisions.
- Objective lines: divisions ATTACK to their stretch, then DEFEND_LINE there. Tested: 2 panzer divisions advancing.
- Any direct order (or Stop) takes a division off its line.
- The live front (orange) is worked out on each client from visible divisions: grid cells of 24 blocks go to the nearest side; drawn as a stepped line. Only near contact (sides within 600 blocks).
- Air zones (air map "Draw zone"): pick a mission then click inside a zone. Targets inside: CAS the battle where own division has lowest organisation; bombers the enemy town nearest the zone's middle; fighters the biggest enemy wing (intercept prefers bombers); naval strike any enemy fleet. Re-planned every 5 s. Tested: a zone over a battle, an enemy town and an enemy fighter wing; CAS went to the battle, bombers to the town, fighters followed the enemy wing as it moved; each flew home to rearm and went back.
- Sea areas (navy map "Draw area"): patrol/raid/escort sail its corners; strike goes for the strongest enemy fleet inside; bombard sails to the corner nearest the worst-going land battle. Tested: patrol round 4 corners.
- Priority (high/normal/low) for wings and fleets: decides who is fuelled, armed, repaired first (processing order). It doesn't reserve stock.
- Regions can be deleted by hovering one and pressing Delete. Renaming is server-supported but has no UI yet.

- **Decided 2026-12-09:** add a rename UI for regions. **Done:** hover a region on the map and press R.

## Aircraft guns: tracers and strafing
- Aircraft guns fire 2 rounds every 3 ticks (was 6 every 14: about the same weight of fire and ammunition use), from both wings, converging 150 blocks ahead. Every round is drawn as a moving tracer (a 30-block streak at 40 b/t, about what the eye smears it into, a solid core and a glow so it shows against the sky).
- Tracer colours: Soviet green, German/Nordic yellow, Italian pale yellow, others red-orange (a simplification: practice varied by belt and year).
- Ground strikes from aircraft: a tall spout of earth and dust (stone: chips and sparks; water: a column of spray).

## Distant Horizons (bundled)
- Distant Horizons 3.4.0 (LGPL-3.0) ships unmodified inside the Octocraft jar (jar-in-jar); see docs/THIRD_PARTY.md. The jar is 31 MB, so Octocraft's jar grows by that much.
- Octocraft turns DH rendering on (its master switch and the default renderer) at every start, and on the first run sets the LOD distance to 256 chunks (~4 km) and distant generation on even over an existing DH config (marker file config/octocraft/distant_view_applied). After that it only fills in values still at DH's default, so a player's own choice stands. Change it in config/octocraft-client.toml (lod_chunks, 0 = leave DH alone).
- Not done: drawing distant aircraft/wings as DH render objects beyond entity range (possible via DH's custom render objects).

- **Decided 2026-12-09:** draw distant aircraft and wings as Distant Horizons render objects. **Done and tested
  (devtest `faraircraft`):** wings in the air 200 to 6000 blocks off show as V formations of small aircraft
  silhouettes at their height (bombers and transports larger), gliding between updates, gone when the wing lands
  (client/compat/FarAircraft.java, only with Distant Horizons loaded).

## Chunk pre-generation
- `/octocraft pregen <radius> [x z]`, `stop`, `status`: generates or loads every chunk in the square, 48 at a time on the worldgen threads (fewer when ticks run long), unloading them as they finish. Progress every 30 s to operators. Does not survive a server restart.
- Seen once in ~40 test runs: the game hung on quitting a world (black window) while Distant Horizons closed its databases. Watch for it; if players hit it, it's a DH shutdown issue to report upstream or work round.
- Tracers seen from the chase camera are short, since they run away from the eye; from the side (other players, ground troops) they show as clear streaks. The chase camera now sits higher over aircraft so the stream is seen ahead of the nose.

## AA guns: air bursts (tested)
- A player's AA rounds are time-fuzed like the real guns: each bursts in the air at the range of the enemy aircraft nearest the line of fire (within 12 deg), so a miss shows as a dark puff beside the target and can be corrected. With no aircraft near the line, the round self-destructs after ~4 s (as light-AA tracer shells did). Garrison crews already used time fuzes.
- Puffs: light AA a dark grey blot hanging a few seconds; the 88 a big black one. Seen from up to 400 blocks (was 32).
- Tested: a 25 mm gun laid 7 blocks off a fighter 50 blocks up: every round burst beside it.

## Wrecks (fixed)
- A wreck a player had driven came back as an intact vehicle after its chunk reloaded (the wrecked flag wasn't saved with it). Fixed: 10 of 10 wrecks stay.

## Ships: spawn command
- `/octocraft combat spawn <battleship|cruiser|destroyer|carrier|submarine|landing|cargoship> [culture]` puts a ship beside you (stand at the water). Before, ships only appeared from fleets or sea trade.

## Tanks through fences (re-tested)
- A tank drove the course: through a fence line (3 sections crushed in its path, the hull stayed level, at most 1.5 deg), through a hedge, up four one-block steps, and stopped at a 3-high wall. The jeep run was interrupted by the test window being used, not re-run.

## Infantry squad weapons (new)
- Every 8 soldiers: 5 riflemen, 1 sub-machine gunner, 1 machine gunner, 1 marksman. Divisions heavy in MG teams give the squads a second MG; mechanised/assault infantry a second SMG.
- Light, motorised and mechanised infantry squads are issued a marksman rifle (and light/motorised a sub-machine gun) in their equipment, so they cost one more gun to raise and refit. Decide if that's the balance you want.
- Marksman rifle: 16 damage, 5 rounds, bolt action, 320-block range, very tight aimed spread. Aimed all the way in, it shows a scope view at 4x. Soldiers with one pick off machine gunners and enemy marksmen first.
- Ten culture models: Kar98k + ZF 39, Mosin M91/30 + PU, Lee-Enfield No. 4 (T), FN M24/30, Springfield M1903A4, Carcano M91/41, Arisaka Type 99 sniper, Lebel M1886/93 + APX, Gevär m/41, Mauser M1908. Built by tools/blender_guns.py. The Mediterranean, Low Countries and South American scoped versions are plausible rather than famous issue rifles.
- Made at the Small Arms Works: 3 gun parts, 1 planks, 1 glass -> 2 marksman rifles. The inventory icon reuses the rifle's.

- **Decided 2026-12-09:** keep the marksman (and SMG) in every squad, paid for.

## Small arms remodelled from reference photos
- Guns are now traced from side-on museum photographs on Wikimedia Commons: tools/trace_gun.py cuts the gun out of the photo, levels it, scales it to the real gun's length, tells wood from steel by colour, and builds a rounded solid from the outline. tools/gun_refs.py lists each photo with any hand corrections (areas marked wood or steel, things erased, the magazine). The photos themselves stay outside the repo (`~/Desktop/octocraft_refs`, or `OCTOCRAFT_GUN_PHOTOS`); they are reference only and aren't shipped.
- Public-domain photos only (your call): every traced gun now comes from a public-domain or CC0 photo, credited as a courtesy in docs/MODEL_CREDITS.md. Traced (21): FM 24/29 (from a 1941 German recognition drawing, black and white, so the wood is marked by hand), FN FM 30 (traced from the Swedish Kg m/21, its near-identical BAR sibling: say if that's too loose), Springfield M1903A4 and Lebel sniper (Armémuseum and Smithsonian photos), Kar98k (+ ZF 39 sniper), Mosin M91/30 (+ PU), Lee-Enfield No. 4 (+ (T)), M1 Garand, Carcano M1891, Gevär m/38, Gevär m/41 sniper (own photo with its AGA scope), PPSh-41, Sten Mk II, Thompson M1A1, MAS-38, Beretta MAB 38A, Kpist m/37-39, MG 34, BAR, Kulsprutegevär m/37, Madsen.
- Back to hand-built because their only clean photos were CC BY-SA / CC BY: MAS-36, Arisaka Type 99 (+ sniper), Belgian Mauser M1889, MP 40, MP 28/II, Breda 30. Hand-built fixes: the MP 40 is now its folded length (0.63 m, stock struts under the receiver, resting bar), the Mauser M1889 has its barrel jacket and protruding magazine, the South American SMG is the Halcón M-1943 (fore grip and compensator; shape from descriptions, not photos), the flamethrower gun is rebuilt (valve body, fore grip, five-shot igniter cylinder at the nozzle), and sling swivels no longer float under the stocks. Never traced: Mauser 1909, Halcón, Type 100, DP-28, Bren, Type 99 LMG, Carcano 91/41, FN and Argentine snipers, flamethrower. The public-domain DP-27 and Bren photos on Commons are angled three-quarter shots, which can't be traced. The old CC BY-SA traces are kept outside the repo (Desktop/octocraft_refs/nonpd_traces).
- Renamed to follow the new photos: Italian rifle "Carcano M1891" (the Smithsonian's long rifle; was Moschetto 91/38), US SMG "Thompson M1A1" (the photo is an M1A1), Swedish rifle "Gevär m/38" (the short rifle; was m/96). The Swedish SMG is traced from a Finnish Suomi M/31 (the Kpist m/37-39 is the Suomi built under licence; the Swedish box magazine is modelled in place of the drum). Gevär m/41 length taken as the m/96's 1255 mm: not checked.
- Names fixed to match the guns the squads carry: Low Countries rifle "Mauser M1889" (the photo is the original M1889, not the 1889/36), US machine gun "Browning M1918A2 BAR" (the squad automatic, was M1919A4), Italian SMG "Beretta MAB 38A". Model labels fixed: Kpist m/37-39, Kulsprutegevär m/37, FN Browning FM 30, Mauser Modelo 1909. The South American SMG is named Halcón but still shaped as a Thompson until a Halcón photo is found.
- **Later (2026-12-09):** three more traced from public-domain photos: MP 40 (Glenbow Museum, CC0), Mauser M1889 (1941
  German recognition sheet) and the Type 99 LMG (US War Department). The Type 100 photo traced badly (the sling merged
  into the gun) and stays hand-built; the Bren (only a PD cutaway drawing) and the Arisaka (a long Type 99 in a glass
  case) aren't traced yet. Still no PD side view: MAS-36, MP 28/II, Breda 30, DP-27, Type 96, Mauser 1909, Halcón,
  flamethrowers.
- **Less clay-like (your feedback):** traced outlines are now straight runs between corners (not the photo's wobble),
  steel sections are flat-sided with small rounded corners and wood fuller but still flat-sided, wood/steel areas are
  cleaned of speckle; the blued and parkerised steel lost their big pale "wear" blotches and the wood grain is finer
  and gentler. Every traced gun was rebuilt.
- Simplifications: holes in barrel jackets (PPSh, Beretta, MG 34) are filled solid; the BAR is carried with its bipod folded away; the MG 34's stock and grip are bakelite brown.
- Found while testing: running tools/gen_equipment.py reset the gun items to flat icons (the guns showed as giant pixel sprites in first person). The generator now writes the 3D-model item files for the five gun items, so re-running it is safe. Retested in game: all nine test guns render in 3D, fire, reload and kill the target; the scope view is clean.

## Soldiers: 3D helmets and kit
- Your call: the soldier skins get the "3D skin" treatment. Helmets, belts, pouches, braces, packs, water
  bottles, bread bags and boots/puttees/gaiters are extra pixel-art cuboids on the player model (made by
  tools/gen_soldier_gear.py, drawn by SoldierRenderer), one set per army: Stahlhelm (Germany), m/37 (Nordic), M1
  (US), Brodie Mk II (desert British), SSh-40 (Soviet), Adrian with badge (French) and without (Low Countries),
  M33 (Italian, South American), Type 90 with star (Japanese). The painted helmets are gone from the skins.
- A first try with smooth, rounded Blender helmets was dropped at your word ("I don't want smooth round helmets").
- Refined from the reference research (octocraft_refs/soldiers/NOTES.md, not shipped):
  - helmet paint and webbing colours per army from the notes;
  - Nordic gets the real m/37 (a smooth dome with a short even flare, not a Stahlhelm copy);
  - Stahlhelm: army eagle decal on the left, vent lug high on each side;
  - M33: vent hole halfway up each side, black stencilled badge on the front;
  - Belgian Adrian (Low Countries): wider brim, badge, brown leather kit, haversack right;
  - German Y-straps meet at a ring on the back; gas-mask canister across the back; mess tin high; shovel left;
  - Soviet greatcoat roll (skatka) over the left shoulder to the right hip;
  - Japanese: no Y-straps, haversack and canteen slings crossing the chest, pack with roll;
  - bayonets on the left hip for every army but the Soviets (theirs stay fixed on the rifle);
  - South American is now Argentine: the Stahlhelm-pattern fibre helmet in olive, brown leather kit.
- Arisaka traced (2026-12-08) from a public-domain photo of the Type I, the Italian-built Type 38. The rifle is now
  named "Arisaka Type 38" and the sniper "Arisaka Type 97 sniper" (the Type 38 with its scope on the left, as the
  model already had it). Open question: the culture's ammunition is still "7.7×58mm Arisaka" (the Type 99 LMG's
  round), while the Type 38 fired 6.5×50mm. **Decided 2026-12-08:** one shared small-arms round per army stays;
  Japan's is now named "6.5 and 7.7 mm Arisaka".
- Test: `./gradlew runDevtest -Ptests=uniforms` (one soldier of each army, front, side and back shots).

## Utility item models
- 17 supply items now show as 3D models in the inventory, in hand and on the ground (tools/blender_props.py -> train_models/item_*.json, drawn by client/gun/PropRenderer.java): 20 L jerry can, .30 ammo can, 105 mm HE shell, 75 mm AP shell, shell casings, box charge, medical chest, radio set, tyres, engine, 9-cylinder radial aero engine, gun barrel, armour plate, SC 50, SC 500, AN-M65 1000 lb and AN-M66 2000 lb bombs. Tested in game (devtest "props").
- The medical chest has white panels but no red cross (the emblem is protected; say if you want it).

## Model review against reference photos
- Lorry cabs (all trucks, drivers, wagons) got door windows (glass), a window top rail and a door handle.
- Checked and left alone: tanks, TDs, APCs, jeeps, towed guns, MGs, mortars, aircraft, ships, locomotives (deliberately blocky).
- Fixed since: Ho-Ni I side shields are trapezoids (front edge raked to the front plate, rear edge cut back). The Type 98 and
  Laffly AA lorries got cab door and back windows, a split windscreen with a pillar, a roof and visor, door seams and
  handles (Type 94), seats, steering wheel and folded hood (Laffly's open cab), a sub-frame under the bed, planked sides
  with stakes, a flat wing and mud flaps over the Type 94's tandem and a tool locker. Storch (both): the cabin glazing bulges
  out past the fuselage so its frames show, the nose reaches the propeller (there was a gap), and the fuselage tapers
  sooner behind the cabin. Crusader AA: the turret keeps more faces and the twin Oerlikons and breeches are gun metal.
  The Laffly stays 4x4 with ditch wheels (the S20TL was a 6x6): decided to keep.

## Mounted infantry and the supply company's hub (new, devtest `mounted`)
- A division rides when it is MOVING, motorised (or mechanised/armour), has fuel and line-unit lorries or
  half-tracks, and no enemy division is within 77 blocks (1.6x contact). It shows one transport per squad of 8,
  at most 4, never more than its lift (line units' lorries + half-tracks, times its equipment share).
- Half-tracks are used only when the culture's APC model seats 6 or more; otherwise lorries.
- Lorries now have benches and 10 seats (driver, mate, 8 in the bed). Men on the benches of a lorry under a
  canvas tilt are not drawn (their heads stood through the canvas); the driver and mate show in the cab.
- The supply company's lorry carries the division's fuel, small arms ammunition and shells (its full load times
  its supply level) and is set up as a hub whenever it is halted. What vehicles draw from it comes off the
  division's supply when it packs up; if it is wrecked the whole load is lost to the division.
- Soldiers take the driver's and mate's seats too (the lorry has no separate AI driver). Check this reads right.

- **Decided 2026-12-09:** soldiers keep driving their own lorries; town convoys keep their road paths.

## Remote airfields and forward depots (new, devtest `remote`)
- "Remote" = an airfield or supply depot more than 192 blocks from its town's centre. Ports are not included
  yet: a far port still unloads into the town stockpile.
- Supply depots are now national (buildable anywhere in the territory). A remote one doesn't add to the town's
  storage; crates within 32 blocks of a remote site deliver into its store.
- Standing levels are fixed for now: airfield fuel 192, bombs 64, small arms 32; depot fuel 128, small arms 96,
  shells 64, AP 32, bread 64. Store capacity 1500. **Decided:** these are now the defaults; the owner sets each item's
  level per site in the building panel (STOCK LEVELS, -/+ 16, 0 to 1500).
- Lorries (or wagons) go from the town's motor pool by road, or straight across country if there is no road.
- A division uses a forward depot when it is nearer than any town that can supply it and its store isn't empty;
  it gets no recruits from a depot. Wings reach a remote airfield by a transfer order.

## Houses, windows and grenades (new, devtest `houses`)
- Men whose squad is holding or firing look for a window within 9 blocks (5-9 by experience), on any floor from
  8 below to 9 above them: indoors (no sky above), a solid sill toward the enemy, glass or an opening above it
  with a lintel, and a clear view out. They knock the pane out when they get there, stand at the sill, and duck
  below it under heavy fire. A window is given up if there's no way in.
- Doors: men open closed wooden doors on their path and leave them open. Iron doors stay shut.
- Rounds that hit glass or panes shatter them, players' shots included: town windows get shot out in battles.
- Men placed (or caught up) where a roof is are put on the floor under it instead of on the roof.
- Grenades: a new item (munitions plant: 1 explosives + 1 steel -> 6). A division carries one per two men,
  topped up 16 at a time from a supplying town or forward depot. Rifle and SMG men throw at 7-30 blocks when the
  target is hidden from them, crouched or indoors, or when assaulting; once per 15-30 s each; not where any of
  their own men are within 5 blocks of the aim point. Fuse 4 s, explosion power 2.2, no block damage. Players can
  throw them too (right click).
- The grenade item is a flat sprite (own pixel art), not a 3D model like the other equipment. One generic
  design for every culture (no stick grenade/Mills bomb variants yet).

- **Decided 2026-12-09:** per-culture 3D grenades (stick grenade, Mills bomb, F-1, Type 97 and so on). **Done:** six
  models (tools/blender_props.py): Stielhandgranate 24 (German, Nordic), Mk 2 (US, Brazil), No. 36 Mills (British,
  Low Countries), F-1 (Soviet, French), SRCM 35 (Italian), Type 97 (Japanese). In the hand, the inventory and in flight;
  a soldier's grenade is his army's, a player's his nation's.

## AI vehicles drive themselves (new, devtest `pathing`)
- A division's vehicles (not towed guns) are now driven by an AI crew through the player driving code: throttle,
  brake and steering inputs, so the terrain rules (slope limits, surface speed and grip, fords, steps) apply.
- Route finding: A* over 2-block cells; a cell is passable when nothing within 2 blocks of it stands more than a
  step above its ground (heavy vehicles count crushable blocks as ground) and water is no deeper than the vehicle
  fords; steps of more than one block between cells are not taken. Cost = distance / surface speed + climbing.
  The search swings out up to 96 blocks; budget 9000 cells. With no way found it heads for the nearest point.
- Stuck for 2 s: reverses for 1.5 s with opposite lock, then plans again. Still teleports when more than 60 blocks
  behind its station (out of a player's sight, usually).
- Turretless vehicles (tank destroyers, assault guns) halt to lay their gun.
- AI vehicles shove men aside but don't hurt them. They don't burn fuel (the division's supply covers it).
- Town convoys (lorries on supply lines) still follow their road paths, not this.

## Aircraft fighting as entities (new, devtest `dogfight`)
- Shown aircraft (up to 4 a wing) are flown by pilots: fighters (and any wing on air superiority / intercept)
  chase enemy aircraft within 420 blocks, lead them, fire when the guns bear within 5° and 180 blocks, break off
  inside 22 blocks. Attack aircraft on close support pick enemy vehicles (first) or men in the mission area, run
  in, dive, strafe and drop bombs, pull out at about 20 blocks and come round. Bombers' gunners fire at enemy
  aircraft within 200 blocks.
- Handling by class (simple model, not the player flight model): fighter 2.7 b/t, 4.5°/t; attack 2.3, 3.2°/t;
  bomber 2.0, 1.4°/t. They don't chase beyond 230 blocks from the wing's area, so the fight stays in view.
- Shown planes carry their standard load of ammunition and bombs (the wing armed at its field).
- Each shown plane shot down costs the wing one plane; shown slots are refilled from the wing while it has planes.
  The air war's abstract dogfight is skipped between two wings that are both fighting as entities.
- **Decided:** while a close-support wing's shown planes are attacking for real, its abstract damage to divisions
  (and the abstract AA damage it takes) is skipped.
- Shot-down aircraft (AI or player) keep their velocity and fall: drag, gravity, nose following the path, a spin,
  and an explosion (no block damage) where they hit.

## Clearing wrecks
- A player breaks up any wreck (not ships or trains) by hitting it: about 6 blows for a lorry, 8 an aircraft, 14
  armour (heavier hits count more; creative: one). Explosions count too, except the one that wrecked it.
  It leaves steel ingots (armour 4, others 2, guns 1). **Decided:** keep.

## Take-off and landing on the field runway
- The placeable airfield's runway is 66 blocks. Stall speeds lowered (flaps) and multi-engine thrust raised so a
  loaded bomber lifts off in about 20 blocks, a fighter about 27; closing the throttle on the ground now brakes
  hard enough to stop in 10-15 blocks. Bombers and transports climb a little faster as a result.
- Landing flaps: with the throttle shut below 15 blocks over the ground, drag rises (x3.5 of the clean value) so
  the aircraft slows to the stall and settles instead of floating the runway's length.
- Measured (devtests `flightbomber`, `landing`): bomber lifts off 34 blocks from a standstill (throttle run-up
  included), 4 blocks up at 66. From 3 blocks over the threshold: fighter down and stopped in about 65-85 blocks
  with the test's shallow flare (rollout ~19), bomber ~77 (rollout ~12). A steeper approach fits the 66-block
  runway; a shallow one may want the grass beyond it. **Decided:** the airfield structure is now 100x24 with a 96-block
  runway. Airfields already built keep their 66-block blocks in the world, but the town now counts them as 100 long
  (nothing else can be placed in the extra 34 blocks). One still under construction when the mod updates may finish
  oddly: tear it down and place it again.

## Licence note in the README
- README now says the code is GPL-3.0-or-later except the Thingiverse-derived vehicle models (CC BY-NC-SA 4.0), and
  that a build containing them can't be sold. Not legal advice: GPL code shipped in one jar with NC-SA assets is
  usually read as two separately licensed works bundled together, but if the mod is ever put on CurseForge/Modrinth
  with monetisation (CurseForge rewards points), check whether that counts as commercial use for the NC models.

## Fuel at sea: warships burn coal (new, devtest `coal`)
- Bunkers (coal) and burn per 1000 blocks: submarine 200 / 12, destroyer 300 / 30, cruiser 600 / 40, battleship
  1200 / 80, carrier 1000 / 70, landing ship 250 / 20. So a destroyer steams about 10,000 blocks on full bunkers, a
  battleship or cruiser 15,000. Landing ships also carry 1,500 spare coal each for the fleet. Are those ranges right
  for the map sizes you play on? **Decided:** keep.
- Coal is the `#minecraft:coals` tag (coal or charcoal) from the home town's stock; in port each ship takes up to 100
  every 5 s and the holds 200. A newly formed fleet coals at once from what the town has; if short it says so.
- Lying still at sea burns as if steaming at 15 % of best speed; in battle, full speed.
- A fleet turns home when its range (shortest-legged ship plus the spare coal) is under 1.3x the straight distance
  home + 150 blocks; it tells the owner, coals to 97 %, then takes up its old mission again. Damage retreats don't
  resume. A fleet with an empty bunker in any ship can't move: send landing ships with coal alongside (40 blocks);
  it lies there until each ship is over 60 %.
- The map's fleet tooltip shows coal % and range (own fleets only).
- Merging fleets now also merges their stores (it dropped them before: carrier fuel and bombs were lost).
- Not done: coaling at an allied or other friendly port (only the home port), and no separate oiler/collier class
  (landing ships double as colliers, there's no model for a collier).
- **Decided 2026-12-09:** fleets may coal at any allied or own port, paid from that town's stock; no collier class.
  **Done:** a fleet lying within 96 blocks of such a port coals there and holds until full. Not yet tested in game.

## Test pass (2026-12-08)
Everything decided in the 2026-12-09 review was run in game:
- uniforms (`uniforms`): every army's helmet and kit drawn; a man prone (`oc_uniform_prone`, head raised to look
  ahead, fixed in this pass) and each army's grenade in hand (`oc_uniform_grenades`).
- cover and prone (`soldiers`, now logging both): 7 to 10 of the 12 attacking men get behind the wall under fire;
  one or two without cover go prone when suppressed.
- squad orders (`soldiers`): squad 1 pulled back to hold with hold fire takes HOLD and moves back; men pinned in cover
  start moving some 20 s later (cover is held 10 s and suppressed men stay down), by design.
- far aircraft (`faraircraft`), raid craters (`craters`: 319 blocks broken around a munitions plant) and coaling at
  an allied port (`allycoal`: 20 % to full in 30 s from the ally's coal) all pass. Carriers and blockades: see Navy.

## Building repair (2026-12-09)
- Explosions near a town building (bombs, shells, TNT) mark it to be looked over; a slow sweep (one building every
  20 s) catches anything else, such as fire. Knocked-out blocks open a repair: the building gets a "Repair <name>" job
  for builders, and haulers bring a share of its build cost scaled by the blocks lost (cost × lost / solid blocks).
  Builders put the original blocks back one at a time, at construction speed; leftovers go back to the stockpile.
- Damaged factories run slower in proportion to the damage: output × (1 - blocks still missing / solid blocks), so a
  plant with 99 of ~1,200 blocks knocked out runs at 92 % and recovers as builders put blocks back. The repair shows in
  front of the factory's own status ("Repairing (51 of 99 blocks); Producing ... - damaged, 96% output").
- Haulers no longer pick up gatherers' piles when the stockpile is full: before, they could sit forever holding a load
  they couldn't unload, which stalled every delivery in the town.
- Test `repair`: a raid on a munitions plant knocks out ~140 blocks; all are rebuilt in about a minute. PASS.

## Per-culture warships and towed guns (2026-12-09)
- Every culture has its own battleship, cruiser, destroyer, carrier and submarine design and paint
  (tools/blender_warships.py CULTURES, textures from tools/gen_naval_textures.py). Only the look changes: a warship
  keeps its class's numbers, hitbox, crew stations and armour. A warship launched from a port takes its nation's
  culture (VehicleEntity skin, synced and saved); ships without a nation keep the generic design. Devtest `navylooks`.
- Navies that never built a class get a plausible design in their style (e.g. a Swedish coastal battleship for the
  Nordic battleship, a converted-liner carrier for Italy, an old colonial white-and-buff fleet for North Africa).
- A division's towed guns (anti-tank, field, AA) each get a prime-mover lorry when shown near a player. The lorry
  hitches its gun for any move over 16 blocks and keeps it limbered while the division moves; guns can't fire while
  limbered. Shorter shifts are manhandled by the crew at 1 block a second. A gun whose lorry is knocked out is
  manhandled only. The lorry stands for the "truck" already in the gun units' equipment (no extra cost, share 0).
- Oil was already in: oil wells (only on an oil field, output by its richness), the refinery (crude to fuel, needs
  power) and the synthetic fuel plant. New devtest `oil`: a town on the Baku field pumps crude and refines fuel. PASS.
- UI theme: every Octocraft screen now uses the town build mode's field-manual palette (client/Theme.java):
  olive-drab panels with a brass edge and corner rivets, olive plate buttons that light brass when hovered, khaki
  text. Vanilla menus are untouched. The gunsight masks keep their black.
- Currency: first dropped, then wanted after all but kept simple (your call, 2026-12-09). See "Laws live and a simple
  treasury" below; trade between nations stays goods for goods.

## Laws live, a simple treasury, landing craft and parachutes (2026-12-09)
- **Every law modifier now does something in game** (docs/LAWS.md has the table): construction speed, civilian,
  military and resource output, factory retooling, workforce share, worker skill, growth, happiness, recruitment
  cap, training speed, starting experience, division organisation, combat quality, supply use and equipment upkeep.
  Towns and divisions refresh them once a second from the nation's and its faction's laws.
- **Recruitment cap** is now a share of all the nation's people (civilians plus men under arms): 10 % disarmed up to
  65 % total mobilisation. Training refuses past it ("Conscription allows N men under arms").
- **Treasury (simple currency):** each nation has a treasury (starts at 100 coins). Taxes: 1 coin a resident a day,
  raised or lowered by the tax laws; spending: the budget laws' daily cost plus 0.5 coin a soldier a day. If it
  can't pay, stability -10 % and every town -10 happiness until it can. Shown on the Laws screen. The physical form
  is the coin item: `/treasury withdraw <n>` (leader, standing on the capital) and `/treasury deposit` (on any own
  town). No prices, markets or trade in coins: deliberately simple.
- **Landing craft (D-Day style):** an LCVP (Higgins boat, 37 men, bow ramp) and an LCT (two tanks on deck) per
  landing, modelled in tools/blender_warships.py at full scale. An invasion order sends the craft in from 40-70
  blocks off the beach; they run up onto the sand (beached), drop the ramp, the men run off and spread up the beach
  and the tanks drive off; then the craft back off and leave. Far from players it stays abstract (5 blocks/s).
  Marines lose less organisation going ashore. A beached craft refloats by going astern. Devtest `beachhead`:
  15 of 15 men and 2 light tanks ashore. PASS.
- **Parachutes:** an airdrop seen by a player now shows the stick coming down: the men appear 38-70 blocks up over
  the zone under olive canopies, come down at about 4 m/s steering toward their places, and land unhurt. Devtest
  `paradrop`: 6 transports, 38 paratroopers dropped 57 blocks from the point, 10 of 10 shown men down, none hurt.
  PASS.
- Devtest `laws`: every modifier checked against a town and a division, plus the treasury, unpaid bills and the
  coin commands. PASS.


## Balance check (2026-12-09)
- Treasury: with default laws a nation nets about +0.63 coin per resident a day even at its full recruitment cap;
  only 6 % of law combinations go broke with a full army (mass levy or total mobilisation with low taxes and top
  spending). Happiness: default laws keep a town with modest services at 50 (growing); the harshest laws stop or
  reverse growth unless services are full.
- Stability is computed and shown (Laws, Diplomacy) but no system reads it, so stability modifiers and the unpaid
  bills' -10 % are display only. **Decided 2026-12-09:** leave it as is.

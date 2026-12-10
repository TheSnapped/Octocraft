# Octocraft roadmap

Turn Minecraft into a nation builder of the age of steam and the rifle (1850-1880): found towns with a charter,
grow them from hamlets into cities with AI citizens, run an economy, and command divisions from a strategic RTS view.

> **December 2026: the 1850-1880 conversion.** The mod moved from WW2 to 1850-1880 (branch `feature/1830s`).
> Phases below were written for WW2; where they name tanks, aircraft or machine guns, read the period
> equivalent (horse-drawn wagons and limbers, field guns and coehorns, ironclads, breech-loaders and
> muzzle-loaders). The conversion plan and its decisions are in `docs/1830S_CONVERSION.md`; what to check by
> hand is in `docs/REVIEW_1850s.md`.

## Who does what
- **Mayo19x**: nations and territory, the strategic map and RTS camera, military (divisions, combat, RTS
  control), diplomacy, WW2 equipment.
- **TheSnapped**: city builder and industry (towns' growth, citizens, jobs, construction, blueprints,
  culture groups, factories).
- **Together, last**: the economy (resources, stockpiles, trade, oil, supply).

Shared contract: nations, territory claims and the town record (id, name, nation, centre, claimed
chunks, tier) live in one small data API (`dev.octocraft.world`) that both sides read. The map only
displays towns; growing them belongs to the city-builder side.

Every phase ends playable in game before the next one starts. Everything is server-authoritative
(towns, citizens, economy and armies live on the server and sync to clients), so single-player and
multiplayer work the same way.

## Status (December 2026)
Phases 1–3 are built and playable. Phase 5's diplomacy is built early. Phase 4 has its vehicles, gunnery and
supply side; its army core (enlisting, divisions, RTS orders) is next.

Design rules: everything is physical and simulated (goods move in real convoys, trains and ships, never as
number transfers); multiplayer first; no AI nations, no opinion scores, no war score. Peace is negotiated by
the players. A nation never loses land because its population falls.

## Phase 1: Nations, territory and the strategic map (Mayo19x)  ✔ done
- **Town Charter** founds a settlement: a town centre, a name, an owning nation, claimed chunks.
- **Nations**: one per player (or team), with a name and colour; towns belong to nations.
- **Territory** stored per world (SavedData), synced to clients, grows with the town's size.
- **Strategic camera** (toggle key): the view lifts off the player into a free top-down camera.
  - WASD/edge pan, scroll zoom, rotate, free mouse cursor;
  - nation borders drawn on the terrain, town labels, hover/click info on chunks and towns;
  - zoomed far out it switches to a flat map mode (terrain colours + borders), HOI4-style.
- Map modes: political (borders), terrain, later resources / supply / diplomacy.
- Done since: claim cap of 400 chunks plus 2 per resident of the nation's towns.

## Phase 2: Citizens and construction (TheSnapped)  ✔ done
- Custom citizen entity (not vanilla villagers) with needs, a home and a job.
- Jobs: builder, woodcutter, miner, farmer, hauler; resources go to the town stockpile.
- **Culture groups** = the town styles (Low Countries, French, Central European, Eastern European, Nordic,
  Mediterranean, North African, Anglo-American, South American, East Asian; all ten built): a nation's
  culture picks the blueprint set and look of its buildings. Towns always take the nation's culture.
- Hauling (goods carried by citizens between stockpile, sites, bins and gathering grounds), food and hunger
  (farms, bakery, livestock, fishery, foraging), homes and night routine.
- **Blueprints**: place a ghost building from the strategic view; builders fetch materials and build it
  block by block.
- Settlement tiers: camp → village → town → city, unlocking buildings and claim radius.

## Phase 3: Economy and industry (industry: TheSnapped; economy: together)  ✔ done (trade between nations open)
- Town stockpiles, production chains and factories (citizens work shifts).
- Custom resources: steel, coal, rubber, aluminium, chromium, tungsten and **oil**: wells on the real oil fields,
  refineries (and synthetic fuel plants) making the fuel every engine burns (devtest `oil`).
- Civilian vs military factories, construction queues, trade between towns and nations.
- Logistics: roads and rail improve supply; map mode for resources and supply. Done: roads and railways drawn
  on the world map, built by the nearest towns, bridging water (see docs/TOWN_BUILDING.md). Lorries, trains
  and cargo ships carry supply lines between a nation's towns along them.
- Done: a nation-wide **Bottlenecks** list (Towns screen) of every line held up, grouped by cause.
- Done: **trade between nations**. A supply line can deliver into an ally's or a trade partner's town, over
  each other's roads and railways; war or an embargo stops it ("At war with X", "X embargoes us"). It is goods
  for goods: each side runs its own lines. A simple currency (2026-12-09): a nation treasury fed by taxes and paying upkeep, with a coin item; trade
  between nations stays goods for goods.

## Phase 4: Military (Mayo19x)  ← current
Built:
- Drivable vehicles: lorries, cars, APCs, tanks, aircraft, cargo ships; armour, gunnery, modules knocked out,
  wrecks; passenger seats (lorries and APCs carry a squad of 8; riders on the T-34's deck).
- Fuel: every engine burns jerry cans (ships coal). Supply depots refuel and rearm ground vehicles, airfields
  refuel, rearm, repair and hangar aircraft, ports coal ships. Vehicles are taken out of and put back into
  the town stockpile there. A lorry carrying fuel and ammunition can be set up as a forward **supply hub**.
- Cargo ships hoist ground vehicles onto the deck and ashore.
- Barracks (small 32 / barracks 96 / large 192 beds) cap the army; recruits are citizens taken out of the
  training town's population. **Division designer** (Army screen): 16 line slots, 4 support companies, live
  stats, equipment cost, combination bonuses and penalties; divisions trained at a barracks town from its
  stockpile, disbanded back into it. 16 line units, 12 support companies, 11 new equipment items with recipes.

- Divisions in the field: real positions, HOI-style orders, formations, tactics, battles and fire missions.
  Near a player a division unpacks into real **soldiers** in its army's uniform with its rifles, SMGs and MGs, who
  fire real rounds; far away it's packed again. **Squad micro**: pick a squad of 8 on the map and send it.
- Hand-held weapons per culture (rifle, SMG, MG, flamethrower) with aiming, recoil and reloading.
- Indirect fire: mortars and field guns laid by players, or by **AI crews** given a fire mission from the map.
- **Navy**: submarines, destroyers, cruisers, battleships, carriers and landing ships (naval dockyard); fleets with
  patrol, strike, raid, escort, bombardment and invasion missions; naval battles; **marine** squads land better.
- **Air**: fighter, attack, bomber and recon wings at airfields flying real sorties (fuel and bombs from stock):
  air superiority, intercept, close air support, strategic bombing, naval strike, recon, transfer. Flak batteries.
- A division's **tanks and guns** unpack with it as real vehicles with AI crews; wings in the air near a player
  show as real aircraft overhead (they can be shot down).
- **Soldier AI with a hidden chain of command** (battalion → company → platoon → squad NCO → private): base of
  fire and flanking by bounds in the attack, a line in cover with a reserve in defence, bounding withdrawal,
  shared spotting, suppression, leaders lost and replaced. **Experience** (Green to Elite) from drill and from
  battle sharpens both the soldiers and the field maths.
- **Airborne**: transport aircraft for every culture, paratrooper squads, and airdrop orders from the army map: near a player the
  stick is seen coming down under parachutes.
- **Landing craft**: LCVPs and LCTs run invasions onto the beach, drop their ramps and put men and tanks ashore.
- **Laws** all live (output, workforce, recruitment, training, organisation, supply) and a simple **treasury**.
- **Terrain driving**: surface (road, field, sand, mud, ice), slopes and climb limits, wading and flooding,
  hulls that pitch and lean, tanks that crush fences and hedges, hard landings.

Next:
- Done: **houses and grenades**. Men holding ground take up windows in nearby buildings (on any floor), knock the
  glass out and fire over the sill; they open doors on their way; men placed where a roof is go under it. Rifle
  and SMG men lob **hand grenades** (munitions plant, carried as a division stock, resupplied from towns and
  forward depots) at enemies behind cover, in trenches or inside houses, and scatter from live ones. Rounds
  shatter glass.
- Done: **AI vehicles drive like players**. A division's tanks, cars, lorries and half-tracks are driven by an AI
  crew working the same throttle, brake and steering as a player, so slopes, mud, ice, fords and steps hold for
  them; they find a way round walls, buildings, trees and deep water over a 2-block grid, back off when stuck,
  crush what tanks crush, and only catch up out of sight when 60 blocks behind. Done: **towed guns** go with a
  prime-mover lorry each: limbered up and towed on the march, unhitched and manhandled into their firing place when the
  division halts (devtest `towing`).
- Done: carrier air wings (fighters, attack and recon transfer aboard; stores filled in port).
- Done: **aircraft fight for real near players**. Shown fighters chase enemy aircraft (the AI's or a player's),
  get on their tail and fire their own guns; attack aircraft on close support dive on men and vehicles, strafe,
  bomb and pull out; bombers' gunners fire back. Planes shot down fall along their path and crash; losses come
  off the wing, and the air war's sums leave a duel fought in front of a player alone. Wrecks of any vehicle can
  be broken up by players for a little steel. Every aircraft type now takes off from and lands on the 66-block
  field runway.
- Done: **mounted infantry**. A motorised or mechanised division on the march near a player rides its lorries or
  half-tracks (a squad of 8 each) in a column and gets down when an enemy division comes within 77 blocks; its
  supply company's lorry carries the division's fuel, ammunition and shells and sets up as a supply hub when halted.
- Done: **remote airfields and forward depots**. An airfield or supply depot over 192 blocks from its town keeps
  its own store, which the town's lorries keep stocked by road; vehicles, air wings (based there by a transfer)
  and divisions near a forward depot draw on that store. Supply depots can now be built anywhere in the territory.
- Done: **fuel at sea**. Every warship has coal bunkers and burns coal by the distance it steams (and a little lying
  still with steam up, full ahead in battle). Fleets coal in their home port from the town's coal; landing ships carry
  spare coal in their holds and the fleet coals from them at sea, or from a friendly fleet lying alongside. A fleet
  that can no longer reach home turns back on its own, coals, and goes back to its mission; one that runs dry lies
  stopped until a fleet with coal comes alongside. Laid-up ships put their coal ashore.
- ~~Mines at sea~~: dropped (decided 2026-12-09). Done: port blockades by enemy fleets.

## Phase 5: Diplomacy and the wider world (Mayo19x)
- ✔ Diplomacy screen: embassies, war, negotiated peace (land terms and a truce), alliances and factions,
  pacts, guarantees, military access, embargoes, subjects, ultimatums, land exchange; national and faction
  laws.
- ~~AI nations~~: dropped, the world is player nations only.
- ✔ WW2 aesthetic pass: weapons traced from period photographs, vehicles from scale-model meshes, uniforms and gear
  per culture, buildings in each culture's style, and one field-manual UI theme (olive drab, khaki, brass) across every
  Octocraft screen (client/Theme.java).

## Backlog (later, not scheduled)
- ~~Custom religions~~: dropped (decided 2026-12-08).

## Technical notes
- Minecraft 1.21.1, NeoForge 21.1, Java 21. Package `dev.octocraft`.
- Strategic camera is client-only rendering; all orders go to the server as packets and are validated.
- Data first: towns/nations/claims are plain data classes with save/load + network sync, so the UI and
  the AI read the same state.

## Queued from the review (2026-12-09)
- ✔ Per-culture warship designs: every culture's own battleship, cruiser, destroyer, carrier and submarine (after Iowa,
  Bismarck, Yamato, Richelieu, Littorio, Marat, Sverige, the Dutch 1047, an old colonial battleship and Rivadavia, and
  their cruisers and destroyers) in its navy's paint. Drawn only: the class's numbers are the same for every navy.
- ✔ Per-nation heavy AA guns for the heavy flak position (3.7-inch, 52-K, 90/53, Type 88).
- ✔ Distant aircraft and wings drawn as Distant Horizons render objects (raids seen coming from far off; devtest `faraircraft`).

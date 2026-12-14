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
- Done since: claim cap of 1200 chunks plus 6 per resident of the nation's towns (tripled in 0.3).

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
- Town stockpiles, production chains and factories (citizens work round the clock).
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
- Horse-drawn vehicles: supply wagons, and **limbers** that tow the field guns. A supply wagon halted near its
  division serves as a forward **supply hub**. Supply depots keep vehicles in their park and refill them.
- **Field guns** on their carriages, per culture: laid and fired by players, or by **AI crews** given a fire mission
  from the map. Round shot and shell, indirect fire, wrecks. Limbered up and towed on the march, unhitched and
  manhandled into their firing place when the division halts (devtest `towing`).
- Barracks (small 32 / barracks 96 / large 192 beds) cap the army; recruits are citizens taken out of the
  training town's population. **Division designer** (Army screen): line slots, support companies, live stats,
  equipment cost; divisions trained at a barracks town from its stockpile, disbanded back into it.
- Divisions in the field: real positions, HOI-style orders, battles and fire missions. Near a player a division
  unpacks into real **soldiers** in its army's uniform with **rifles and muskets** and **bayonets**; far away it's
  packed again. **Four fixed formations** for the men on the ground (with the Cavalry Brigade). **Generals** lead
  divisions and command armies on operational orders. Divisions eat **food** and their horses **fodder**. **Squad micro**: pick a squad and send it.
- **Soldier AI with a hidden chain of command**: leaders lost and replaced; **experience** (Green to Elite) from drill
  and battle. Men hold houses, fire from windows and throw grenades.
- **Navy**: the six period ships: clipper, steam clipper, man-of-war, ironclad, and the longboat and flatboat that
  put men and guns ashore. Fleets with patrol, strike, raid, escort, bombardment and invasion missions; naval
  battles; coal bunkers and coaling in port and at sea; port blockades.
- **Rail**: locomotives, wagons and coaches on railways the towns build; trains carry supply lines.
- **Town works**, each manned by a garrison: rifle pits, redan, blockhouse, gun battery, Martello tower and star fort.
- **Remote depots**: a supply depot over 192 blocks from its town keeps its own store, stocked by wagon.
- **Terrain driving**: surface (road, field, sand, mud, ice), slopes and climb limits, fords.

Next:
- Balance the field fight (musket against rifle, guns against works) from devtests and play.

## Phase 5: Diplomacy and the wider world (Mayo19x)
- ✔ Diplomacy screen: embassies, war, negotiated peace (land terms and a truce), alliances and factions,
  pacts, guarantees, military access, embargoes, subjects, ultimatums, land exchange; national and faction
  laws.
- ~~AI nations~~: dropped, the world is player nations only.
- ✔ 1850-1880 aesthetic: weapons, uniforms and gear per culture, horse-drawn vehicles and period ships, buildings in
  each culture's style, and one UI theme across every Octocraft screen (client/Theme.java).

## Backlog (later, not scheduled)
- ~~Custom religions~~: dropped (decided 2026-12-08).

## Technical notes
- Minecraft 1.21.1, NeoForge 21.1, Java 21. Package `dev.octocraft`.
- Strategic camera is client-only rendering; all orders go to the server as packets and are validated.
- Data first: towns/nations/claims are plain data classes with save/load + network sync, so the UI and
  the AI read the same state.

## Queued from the review (2026-12-09)
- ✔ WW2 content removed (aircraft, armour, motor fuel, flak, searchlights, submarines); the period ships, wagons,
  limbers, field guns and rail remain.

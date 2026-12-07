# Octocraft roadmap

Turn Minecraft into a WW2-era nation builder: found towns with a charter, grow them from hamlets into
cities with AI citizens, run an economy, and command divisions from a strategic RTS view.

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

## Phase 1: Nations, territory and the strategic map (Mayo19x)  ← current
- **Town Charter** founds a settlement: a town centre, a name, an owning nation, claimed chunks.
- **Nations**: one per player (or team), with a name and colour; towns belong to nations.
- **Territory** stored per world (SavedData), synced to clients, grows with the town's size.
- **Strategic camera** (toggle key): the view lifts off the player into a free top-down camera.
  - WASD/edge pan, scroll zoom, rotate, free mouse cursor;
  - nation borders drawn on the terrain, town labels, hover/click info on chunks and towns;
  - zoomed far out it switches to a flat map mode (terrain colours + borders), HOI4-style.
- Map modes: political (borders), terrain, later resources / supply / diplomacy.

## Phase 2: Citizens and construction (TheSnapped)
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

## Phase 3: Economy and industry (industry: TheSnapped; economy: together)
- Town stockpiles, production chains and factories (citizens work shifts).
- Custom resources: steel, coal, rubber, aluminium, chromium, tungsten, later **oil** (wells,
  refineries, fuel).
- Civilian vs military factories, construction queues, trade between towns and nations.
- Logistics: roads and rail improve supply; map mode for resources and supply. Done: roads and railways drawn
  on the world map, built by the nearest towns, bridging water (see docs/TOWN_BUILDING.md). Next: vehicles
  and trains using them.

## Phase 4: Military (Mayo19x)
- Citizens enlist; barracks train them into battalions.
- **Division designer** (HOI4-like): a template of battalion slots by type (infantry, artillery,
  armour, motorised, support companies like engineers/recon/AA). Stats come from the composition.
- Equipment is produced by military factories and consumed by divisions (rifles, MGs, artillery,
  tanks, trucks).
- RTS control from the strategic view: box-select divisions, move/attack/hold orders, front lines.
- Combat resolution between divisions, with soldiers visible in the world near the player.

## Phase 5: Diplomacy and the wider world (Mayo19x)
- Diplomacy screen in the strategic view: war, peace, alliances/factions, trade deals, borders.
- AI nations that found towns, expand and fight.
- WW2 aesthetic pass: weapons, vehicles, uniforms, buildings, UI theme.

## Backlog (later, not scheduled)
- **Custom religions** with their own map mode: player-defined faiths spreading between towns, shown on the
  strategic map like the other modes.

## Technical notes
- Minecraft 1.21.1, NeoForge 21.1, Java 21. Package `dev.octocraft`.
- Strategic camera is client-only rendering; all orders go to the server as packets and are validated.
- Data first: towns/nations/claims are plain data classes with save/load + network sync, so the UI and
  the AI read the same state.

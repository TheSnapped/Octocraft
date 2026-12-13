# Playtest change list: review and recommendations (2026-12-13)

Every item from the playtest list was checked against the code on `feature/1830s` (v0.2.9) and the decision log in
`docs/1830S_CONVERSION.md`. Nothing has been changed yet. Sizes: **S** = an hour or two, **M** = a day, **L** = several
days, **XL** = a project of its own. Owner follows `ROADMAP.md` "Who does what" (TS = TheSnapped, M19 = Mayo19x).

Paths are relative to `src/main/java/dev/octocraft/` (code) and `src/main/resources/data/octocraft/` (data).

---

## 1. Bugs: the root cause is found

These are real bugs with a known cause. Most are small fixes and should go first.

| # | Report | Root cause | Fix | Size |
|---|---|---|---|---|
| B1 | **Upgrading to metropolis crashes the game** (reported twice) | After the upgrade, the Develop panel stays open and draws "Develop to *next level*". Metropolis has no next level, so `next.displayName()` throws a null-pointer exception while the screen is drawing (`client/town/TownBuildMode.java:1362-1363`). Only the client crashes; the save is fine. | Close the panel when there is no next level, and reset it after a successful develop. | S |
| B2 | **"Air" items in the stockpile** | When a repair finishes, the leftover supplies are put back under their supply id ("wood", "stone") instead of an item id (`town/TownService.java:791`). Minecraft reads "wood" as an unknown item, which shows as air. These entries also take up storage and can't be withdrawn. | Refund them the same way as other refunds. Also clean bad keys out of existing saves when they load. | S |
| B3 | **Auto-supply switches on but not off** | The server does switch it off, but the Logistics screen never redraws after the town update (`client/ClientTowns.java:63-68` doesn't flag the change). The button keeps saying "on", and every click sends "off" again. | Flag a client refresh when town state arrives. | S |
| B4 | **Wagons don't follow roads, clip through buildings and terrain, and cross water** (four list items) | Route planning always offers wagons a straight line across country and uses the road only if the road is faster (`logistics/Network.java:142-150`). Wagons are faster off-road than on a dirt road, so the straight line nearly always wins. The visible wagons are moved along that line with no collision checks (`vehicle/Convoys.java:186-279`), so they go through trunks and buildings and drive along river beds. | Road carriers must use roads. Keep the short legs from depot to road short, or path them properly. Treat water as ground the wagon can't drive on. This one fix covers four list items. | M |
| B5 | **Too many "logistics under attack" alerts** | Convoy crew take every kind of damage: drowning and suffocating while clipping, falls, cactus, mobs. Every hit raises the alarm (`vehicle/Convoys.java:600-620`, `citizen/CitizenEntity.java:249`). A crewman who drowns also stops the convoy as if it had been attacked. | Alert only on damage caused by a player, a soldier or a vehicle. Make crew immune to drowning, suffocation and falls. | S |
| B6 | **"Fix road builder"** | Each road column is laid at its own ground height, which produces jagged staircases on slopes. Tree trunks and overhangs are left standing on the road. Bridge ends have no ramps. Roads that cross in an X don't join. Cause in `TownService.layRoadColumn` (`town/TownService.java:968-1008`). | Work out one smoothed height line along the road. Lay the full width at that height, filling below and clearing everything above, logs included. Add ramps at bridge ends and junctions where roads cross. | M |
| B7 | Horses never eat fodder (found in review) | `war/Logistics.java:36-41` counts fodder only for motor vehicles, which were removed. | Count the horses of cavalry and artillery. | S |
| B8 | Heavy cavalry can't be raised (found in review) | `heavy_cavalry` isn't in any of the three fixed formations (`war/Formations.java`). | Fold it into the cavalry decision (Q9). | S |
| B9 | The supply wagon can't be produced | Divisions need `octocraft:truck` (the Supply Wagon). No town builds it, and its crafting recipe needs a **steam engine**. | Add an Armoury line: wood + iron + a horse makes a wagon. Drop the steam engine from the recipe. | S |
| B10 | Luxuries seem never to run out | Consumption is very low (0.05 units per person per minute). There is also a bug: satisfaction rises even when the stockpile is empty, because `had` defaults to true (`town/Luxuries.java:24`). | Fix the bug and raise consumption about 5-10x (see C14). | S |
| B11 | Supplies are lost when a building is removed mid-repair (found in review) | The refund only runs for unfinished buildings (`TownService.java:471`). | Refund the repair supplies too. | S |

## 2. Clear changes: ready to do, with my recommendation

| # | Request | Today | Recommendation | Size | Owner |
|---|---|---|---|---|---|
| C1 | Boats use less coal | The logistics cargo ship burns 50 coal per 1000 blocks, about 3x the navy's steam clipper. | Set it to about 15, and add a sailing merchant that burns no coal (C2). | S | TS |
| C2 | Wind-powered merchant shipping | Logistics has a single coal-burning "Cargo Ship" carrier. | Add a `clipper` carrier: no coal, slower, built at the port. Draw the steamer with the steam clipper model. Wind direction isn't simulated (decision 2), so "wind" means no coal but slower. | S | TS |
| C3 | Depot 15,000 and warehouse 50,000 storage | A remote depot holds 1,500. A depot inside a town adds 6,000 to the town's storage. There is no warehouse building. | Change the numbers and add a Warehouse building (needs a structure). **See Q14 for what "depot" means here.** | S / M | TS |
| C4 | Choose which depot trains and wagons leave from | The first finished terminal in the town is always used. | Add an optional "from" building to each supply line. | M | TS |
| C5 | Auto-supply: domestic only or allies too | It only draws from towns of the same nation. | A three-way setting: off / domestic / domestic + allies. Taking from an ally needs that ally's consent, for example only from towns the ally marks as open. | S-M | TS |
| C6 | Convoys carry several item types, capped by total amount | Freight can already hold several items. Supply lines carry only one item each. | Let a line hold a list of item and amount pairs, filled up to the vehicle's capacity. Old single-item lines still load. | M | TS |
| C7 | Dropdowns in the supply screen; a scroll bar on the logistics tab | Every choice is a cycling button, and the list is cut off with "+N more". | Build one reusable dropdown and a scrolling list (copy the Diplomacy screen's scrolling). | M | TS |
| C8 | Name buildings | No name field exists. | Add an optional name that the UI uses in place of the building type. | S | TS |
| C9 | Delete items from the stockpile; delete items with no use | Items can only be withdrawn. | Add a "discard" action, plus a "no use" filter built from every recipe input, supply list and military equipment. Military items must count as used, or shells and rifles would be flagged. | S / M | TS |
| C10 | Expand the town claim area slightly | Claim radius is 2/3/5/7 chunks by tier. | Change to 3/4/6/8 and regrow existing towns when the server loads. Raise the minimum distance between towns to match, or borders get trimmed. | S | M19 |
| C11 | Workers move faster | Walking is 3 blocks/s, or 4.5 on roads, multiplied by a config value of 1.7. | Raise the base speeds about 1.5x. This is also the cheap first step before deciding Q6. | S | TS |
| C12 | No building on more than 50% water, except the port and fishery | There's only a minimum-water check for buildings that need water. | Reuse that same check as a maximum for every other building. | S | TS |
| C13 | Chickens on the farm (for feathers) | No poultry. The kitchen uses chicken, which nothing produces. | Add a Poultry line to the farm (chicken, feathers, eggs). | S | TS |
| C14 | Luxuries give happiness and worker bonuses, and must actually be used up | Luxuries give up to +12 happiness only. | Fix B10, raise consumption, and add a small work-speed bonus for satisfied towns. | S | TS |
| C15 | A cap on items produced | Lines run until their output bin or the stockpile is full. | Add a "stop at N in stock" setting on each production line. | S | TS |
| C16 | Nerf production slightly | There's no global multiplier. | Add a `productionRate` config value (default about 0.8), so it can be tuned without editing data. | S | TS |
| C17 | A per-day production ledger, and easier halt and resume | Production can only be idled on buildings with selectable lines. There's no ledger. | Add a pause toggle on each building, and a daily produced/used ledger per item in the Towns screen. | M | TS |
| C18 | See stockpiles and daily production on the big map, and check supplies without the build menu | The stockpile is shown only in the town view. | The client already has every town's data, so add a stock and production panel to the Towns screen and the world map. | M | TS |
| C19 | Building queue priority | Sites are built in the order they were placed. | Add High / Normal / Low priority to sites, used by both builders and haulers. | M | TS |
| C20 | A depot that holds only one resource | Remote depots already have per-item stock levels. Town depots just add to one shared stockpile. | Remote depots: an allow-list (S). Town depots: needs storage per building (L), so I'd start with remote depots only. | S / L | TS |
| C21 | Choose which item pays a generic supply (e.g. no gold for "metal") | The town pays with the highest-value items first. Note: `metal.json` has no gold in it, so check which item the player actually saw. | Add a per-town "never spend" list, toggled from the supply tooltip. | S-M | TS |
| C22 | More low-grade strategic resources across the map; mine output scales with deposit density | Output already scales with richness. The richness is just flat across the inner 70% of a deposit. | Add many large, low-richness (0.3-0.6) deposits in the data, and make richness fall off gradually from the centre. | S | Together |
| C23 | Simpler military production, using goods found in Europe; cheaper muzzle-loaders | Muskets and rifles share **one** line with the same inputs (iron, planks, brass). Cartridges need 5 different deposit goods, and saltpetre is effectively colonial. The crafting recipes don't match the town lines. | Muskets: iron + planks only. Rifles: add steel. Add saltpetre beds (nitre from manure) as a farm product anywhere. Make the crafting recipes match the town lines. Ships keep their inputs (all European) but get fewer kinds. | S-M | Together |
| C24 | Alternative recipes (iron instead of lead, steel instead of brass) | The alternative-recipe system already exists (bronze or iron cannon, cloth from cotton, wool or flax). | Add iron-ball cartridges (fewer per batch) and steel-cased cartridges to the existing munitions family. Mirror them in `tools/gen_recipes.py` so rerunning the tool keeps them. | S | TS |
| C25 | A horse resource | `cavalry_horse` exists, but it's made in the Armoury from wheat. | Add a Stud Farm line to the farm (hay + wheat makes a horse), and fix B7. | S | TS |
| C26 | Food upkeep for battalions | Divisions already draw vanilla **bread** only. Lack of food slows refilling ammo too, and there's no starvation. | Accept any food (the 24 period dishes), keep food as its own level, and apply attrition when it runs out. | M | M19 |
| C27 | Supply wagon requirement for divisions | See B9. | Make the wagon producible (B9) rather than removing the requirement. | S | M19 |
| C28 | Resettle with any number of citizens, instead of a charter | The convoy is fixed at 8 settlers, sent from the nearest qualifying town. The saved convoy already stores a count. | Add "send settlers: N from town X to here" in the Towns screen or on the map. The new town starts with N people. | M | M19 |
| C29 | Armies and settlers need ships to cross water | Armies already have this (a fleet embarks them, then makes an invasion landing). Settler convoys travel in a straight line and ignore water. | If a settler's route crosses sea, require a port and send them by sea route. | M | M19 |
| C30 | The tribute system | The UI text says "delivered by convoy once logistics exist". Logistics between nations exists now. | Store a tribute term in the subject agreement, and create a locked supply line from the subject to the overlord. That keeps "goods move physically". | M | M19 |
| C31 | Run the puppet nation test and expand it | Subjects exist (vassalise, submit, independence). There's no devtest. The map shows subjects as allies. | First add a `subjects` devtest. Then add a subject map colour, a "become our subject" peace term, and tribute (C30). | S, then M-L | M19 |
| C32 | Fix country names on the map | Labels sit at the average of all claims. For an empire with colonies, that lands in the sea. Labels are sized by east-west width, and the overlap hiding is random. | Label the largest connected piece of land, at its most interior point. Size labels by that piece, and hide overlaps smallest first. | M | M19 |
| C33 | More native areas | 48 peoples, with no one in South Asia, most of Africa, Australia, South-East Asia or Siberia. | Add peoples that reuse the existing village styles (S). Only add new styles where needed (M each). | S-M | M19 / TS |
| C34 | Allow players to ride on convoys, wagons and trains | Seats exist. Logistics convoys refuse riders ("the crew won't stop"). These vehicles aren't saved and vanish at the end of a trip. | Do this after B4. Allow boarding when there's a free seat, and set the rider down safely when the vehicle is removed. | M | TS |
| C35 | Automatic pathways between buildings in cities | Roads are manual only. | When a building finishes, queue a narrow path from its door to the nearest road. Needs pathing around buildings and an on/off setting, because it uses builders and supplies. | L | TS |
| C36 | Improve building and NPC models | Placeholders are recorded in the decision log: plantation structures, the Chinese, Indian and new-culture citizen skins, the Arctic, Sami and Mongol skins, and the barracks. | Do the recorded placeholders first. This is ongoing art work. | L+ | TS / M19 |

## 3. Questions for you: gaps, conflicts and things I'm unsure how to build

Please answer these before I start on the related items.

**Q1. The WW1 tech tree vs. the 1850-1880 era.** No research system exists today. A WW1 tree contradicts decision 13 (era
1850-1880) and decision 16 (no machine guns at all), and brings back content that was deliberately moved to `archive/ww2`.
*Recommendation:* a tech tree **inside the era** (muzzle-loader → breech-loader → rifled guns → ironclads, gating Armoury and
Dockyard lines). If WW1 is really the goal, that reopens the era decision as a whole. Size L, or XL for WW1.

**Q2. AI nations.** This reverses a core design rule. `ROADMAP.md` says "multiplayer first; no AI nations", Phase 5 says
"dropped", and `NATIONS.md` says "Multiplayer only". It would need AI for towns, the economy, armies and diplomacy (XL).
*Recommendation:* keep the rule. If single player needs opponents, start smaller: let native peoples answer diplomacy offers
and trade.

**Q3. Barbarians on every continent, and pikemen.** This conflicts with decision 18 (natives have "no armies, fleets, research
or expansion"), with "natives are flavour only", and with the era (pikemen are 300 years too early). Calling real peoples
"barbarians" also risks offending players. *Recommendation:* if you want a threat in the world, add **fictional bandit /
brigand bands** that raid convoys and outlying towns, with cheap melee and old-musket units. I'm not sure how to build the
"good vs cavalry, useless vs muskets" rule without hurting balance elsewhere: it needs a new melee tag in `Field.hit()` and a
melee-only branch for soldiers. Size XL.

**Q4. India: its own natives instead of its own culture.** Indian is one of the 15 playable cultures (decisions 4 and 15),
with its own buildings, a culture unit (Gurkhas) and a law. *Recommendation:* **keep the culture and add Indian native
peoples** (Bhil, Gond, Santal, Naga, Khasi, Pashtun), reusing the Bengal village style. Removing the culture would need a
fallback for old saves and moving the Gurkhas. Which did you mean?

**Q5. Slavery: "dev out" and make captives tradeable.** First, does "dev out" mean *develop it further* or *take it out*?
Making people tradeable goes against the guard-rail in `NATIONS.md` ("no laws for persecution, deportation or forced removal
of population groups"). The mod is meant for Modrinth and CurseForge, whose content policies should be checked before
shipping a human-trade mechanic. *Recommendation:* don't add trading. If more depth is wanted, deepen the abolition side
(emancipation movements, unrest in slave-holding nations, the economic cost of abolition) instead.

**Q6. Remove hauling (it's on the list twice).** Haulers are what limits the whole town economy's throughput today, and they
are the **only** reason roads matter inside a town. Removing them touches construction, production, gathering, earthworks,
the job list and the UI, and shifts the balance a lot (L).
*Options:*
- (a) instant transfers from the stockpile, with haulers deleted;
- (b) each building's own workers carry their own goods;
- (c) keep haulers, but make them 2x faster and carry more (S).

*Recommendation:* try (c) along with C11 in the next playtest. If it still feels bad, go to (b), which keeps roads meaningful.

**Q7. The logistics revamp: built vehicles with their own multi-stop routes.** It's a good fit for "everything physical",
but it's the largest item on the list (XL). It needs a saved vehicle record, items that create vehicles, a route editor
(stops, load and unload orders), and moving every existing fleet across. *What I'm unsure of:* whether supply lines stay
alongside it (simple automatic trade) or are replaced. *Recommendation:* keep supply lines as the simple automatic option,
and add owned vehicles with routes as the advanced option. Do it **after** B4, C4, C6 and C7, which it builds on.

**Q8. Merge happiness and QoL.** QoL is really just one part of happiness. *Recommendation:* replace both with one
"contentment" score made of named needs, each with a penalty when missing:
- food variety (needs tracking of which foods were eaten);
- healthcare (clinic);
- order (police);
- education (school);
- faith and leisure (church, pub, park).

There's no fire or emergency building, so "emergency services" would mean a new Fire Brigade building. Do you want that?
Size M-L.

**Q9. Cavalry and dragoons.** Light and heavy cavalry exist, but heavy can't be raised (B8). Mounted soldiers fight on foot
when unpacked, because there are no horse or rider models. Adding them means reopening "three fixed formations"
(`REVIEW_1850s.md`). *Recommendation:* add a 4th formation, the Cavalry Brigade (hussars, cuirassiers, dragoons as mounted
infantry, horse artillery). Leave soldiers who actually ride horses for later (XL: riding AI, models).

**Q10. Generals / NPC characters.** Nothing like this exists: the "Staff" unit is only a stat bonus. *Recommendation:* a
General record (name, traits, experience) assigned to a division, which changes its stats in battle (M). A visible mounted
officer and a portrait come later (L).

**Q11. "Roads can't be placed on rough terrain."** There's no slope check today. Roads are built on mountains, but they come
out as unusable staircases (B6). Do you want a **maximum grade** that refuses the road, or should roads **cut and fill** the
mountain (Q12)? Is there an error message you remember seeing?

**Q12. Roads and railways clear obstacles, with a Yes/No option; automatic bridges, cuttings and tunnels.** Today, bridges
appear only over water, and nothing is cut or filled. *Recommendation:* do it in two steps.
- (1) Roads clear trees and natural terrain in their path, with the Yes/No option (M, after B6).
- (2) Viaducts over dry valleys, plus cuttings and tunnels where the ground rises or falls past a set depth (L-XL: costs, a
  per-tick limit on blocks moved, chunk loading).

Only natural blocks are ever removed, so a road can't be used to grief another player's buildings.

**Q13. "Villages don't need to be joined by road to found more settlements."** Founding doesn't actually require a road. What
probably happened: the source town lacked the 12 people and 40 wood, 30 stone and 40 food. Auto-supply could only refill it
by road ("Not connected by road"). *Recommendation:* make the "no source town" message say exactly what's missing, and let
settlers draw supplies from the capital. Do you remember what message you got?

**Q14. Depot 15,000.** Do you mean the **remote** depot store (1,500 today, so 10x) or the storage a depot adds **inside a
town** (6,000 today)? And should the warehouse at 50,000 be a new building?

**Q15. Coordinating with Mayo19x.** By `ROADMAP.md`, about a third of the list is Mayo19x's area: military, diplomacy, the
map and natives (the items marked M19 above). Do you want me to do those too, or leave them for Mayo19x? Either way, they
should hear about it, because they're actively committing to `feature/1830s`.

**Q16. Found during the code scan (not on your list).**
- The **Earth map tiles (137 MB)** ship inside the jar, even though `tools/map/README.md` says their licence is unknown and
  they shouldn't be committed. That's worth settling before any public release.
- About **129 MB of unused WW2 vehicle and plane textures** are still bundled.
- Native **war and grievance timers are lost on restart** (`world/Tribes.java:87-90`).

## 4. Suggested order

1. **Bug pass** (B1-B11, about 2 days): crash, air, auto-supply, wagon routing and clipping, alerts, road builder, fodder, supply wagon, luxuries.
2. **Quick wins** (C1-C3, C8-C16, C22-C25, C27, about 2-3 days): coal, sail merchant, storage, naming, discard, claims, speed, water rule, chickens, production cap and rate, recipes, horses.
3. **Logistics and UI** (C4-C7, C17-C21, C34, about a week): depot choice, auto-supply modes, multi-item convoys, dropdowns and scrolling, ledger, map stock view, priorities, depot filters, riding.
4. **Mayo19x's area** (C26, C28-C33, Q9, Q10), as agreed with them.
5. **Big decisions**, once Q1-Q8 and Q12 are answered: tech tree, hauling, logistics revamp, contentment, terrain-cutting roads, automatic paths, models.

Testing note: this PC has no Java, so nothing can be compiled or run here until a JDK 21 is installed. Every change should
pass `gradlew build` and the matching devtest (`gradlew runDevtest -Ptests=...`) before it's pushed.

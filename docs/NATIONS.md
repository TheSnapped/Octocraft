# Nations, laws and territory (proposal)

Status: **proposal for discussion.** The founding/claiming/diplomacy basics are in the code with simple placeholder
rules (marked below as *now*); everything else is a recommendation to agree on before building.

## 1. Nations

- *Now:* any player without a nation can found one: name (3–32 characters, unique) and a map colour from a
  24-colour period-atlas palette. The founder is the leader. One nation per player.
- Recommended next:
  - **Joining:** the leader invites; a player accepts. Leaving drops you to stateless.
  - **Ranks:** Leader → Ministers (can claim, build, run diplomacy if delegated) → Citizens. Later: a government
    type decides who can do what (see Laws).
  - **Flag:** a simple flag editor (tricolour / cross / emblem on field) shown on borders, units and buildings.
  - **Capital:** set by the Town Charter. The first charter founds the capital town; losing the capital in war
    is a major blow (stability, lost production).

## 2. Territory

### How claiming works
- *Now:* the leader draws a **loop** on the strategic map with the Claim tool; every chunk inside it (and under the
  stroke) is claimed. Release works the same way on your own land. Only unclaimed overworld chunks.
- *Now:* **open sea can't be claimed** (a chunk that is ocean everywhere). Coasts, islands, lakes and rivers can.
- *Now:* territory **doesn't have to be connected**: overseas colonies and exclaves are allowed.
- *Now:* cap of **1200 chunks + 6 per resident** of the nation's towns (tripled in 0.3 from 400 + 2; on the 1:500
  map a chunk is 8 × 8 km, so 1200 chunks ≈ 77,000 km²). A loop that would go over the cap is refused whole rather
  than half-claimed. Open-sea water off the coast doesn't count.
- Recommended:
  - **Claims come from towns, not just the brush.** Each town projects a *core* radius by tier (camp 2 chunks,
    village 4, town 7, city 12). Cores are free; land outside cores costs **Administration** (a national point
    pool from towns and laws) to claim and to keep.
  - **Core vs claimed land:** core land (near your towns) is fully yours; claimed land is "controlled" and gives
    less production and recruits until a town grows into it.
  - **Claim cost scales with distance** from the nearest town and with terrain (mountains and marsh cost more).
  - **No claiming during war** next to an enemy's border (stops border gore mid-fight).
  - **Colonies:** land not connected to your home territory could cost more Administration and give less until
    it has its own town (a colonial charter).
  - **Abandonment:** unconnected or unadministered land decays to unclaimed after N days, so dead nations don't
    lock the map.

### What owning land does in game (recommended)
| Area | Rule |
|---|---|
| Building | Only members can break/place blocks in your land. Allies: configurable. Neutrals: no. |
| Entry | Anyone may walk in during peace; enemy soldiers/players can enter only at war. |
| Containers | Protected from non-members, always. |
| Resources | Chunks feed the economy (farms, forests, mines, oil later) only if inside your territory. |
| Recruitment | Manpower comes from citizens in your towns, more from core land. |
| Supply | Your divisions get full supply on your rail/road network inside your land; less elsewhere. |
| War | Enemy land you hold militarily becomes *occupied* (theirs on paper, yours in practice); peace deals transfer it. |
| PvP | Off between neutrals inside borders; on at war. |

## 3. Laws (*now*, first-pass balance)

Laws are national policies the leader sets on the **Laws** screen (strategic map → Laws). Each law has levels;
every level is a trade-off. Definitions: `src/main/java/dev/octocraft/world/law/Laws.java`.

**Rules**
- **Political Power (PP):** starts at 50, +10/day (an in-game day is 20 real minutes), changed by Government;
  capped at 500. Enacting a level costs its PP price.
- **Delay:** a new level takes effect after 1 in-game day (Government: 3 days). One pending change per law.
- **Requirements:** some levels need war support, war, peace, a government type or a culture. Locked levels
  show why on hover.
- **Policy vs budget laws:** Military Spending and Public Services are budget laws; their cost is a share of
  daily income, which the economy will charge once it exists.
- **Live now:** PP, stability, war support and recruitable population. The other modifiers (factory output,
  construction, trade profit, supply, training...) are exposed by `LawService.modifier()` for the economy,
  town and military systems to read when they're built.
- **Placeholders:** war support = 25% (+30% at war) + laws; stability = 60% + laws.

| Law | Levels |
|---|---|
| Government | Democracy · Constitutional Monarchy · **Communist State** · Single-Party State · Military Junta |
| Conscription | Disarmed · Volunteer · Limited · Extensive · Service by Requirement · Total Mobilisation |
| Military Spending (budget) | Minimal 1% · Low 3% · Standard 6% · High 10% · Wartime 15% |
| Industrial Policy | Civilian · Early Mobilisation · Partial Mobilisation · War Economy · Total War |
| Trade | Free Trade · Export Focus · Protectionism · Autarky |
| Taxation | Low · Moderate · High · Crushing |
| Military Training | Minimal · Basic · Advanced · Elite |
| Public Services (budget) | Minimal · Standard · Expanded · Universal |

**Communist State:** +15% construction, +10% resource extraction, +25% PP, −10% trade profit, −5% happiness, and
it unlocks the **Five-Year Plan** industrial policy (+10% military and civilian output, +20% construction,
−10% happiness).

**Trade never restricts players.** Trade laws only change profit, tariff income and domestic output; every
level, including Autarky, still trades freely with anyone.

### Culture-unique levels
Chosen culture (when founding a nation) unlocks one extra level, marked ★. The cultures are the city
builder's town styles (same ids; Eastern European, Nordic, North African and South American styles still to be made), so culture is also the style the nation's towns are built in.

| Culture | Unique level |
|---|---|
| Low Countries | Naval Levy (conscription, 4.5%, +organisation) |
| French | Methodical Battle School (training, +organisation, +quality, −training speed) |
| Central European | Reserve Army (conscription, 8%, +training speed) |
| Eastern European | Mass Levy (conscription, 15% with no war-support requirement, −quality) |
| Nordic | Winter Warfare School (training, +experience, +supply) |
| Mediterranean | Merchant Fleet (trade, +25% profit, +tariffs, +supply) |
| North African | Desert Corps (training, +experience, +supply) |
| Anglo-American | Expeditionary Training (training, +experience, +supply) |
| South American | Import Substitution (industry, +civilian output, +construction, −trade profit) |
| East Asian | Light Infantry School (training, +experience, +supply) |

### Factions and faction laws
A nation leader can found a **faction**, invite allied nations (select them on the map) and they accept from
the map. Members become allied with each other and can't declare war on or break alliance with a fellow member.
The faction leader sets three faction laws (paid from their PP) that apply to every member:

| Law | Levels |
|---|---|
| Command Structure | Independent Command · Joint Staff (2+ members) · Unified Command (3+) |
| Logistics | Separate Supply · Shared Depots (2+) · Pooled Logistics (3+) |
| Market | Separate Markets · Preferential Trade (2+) · Common Market (3+) |

### Later laws
Press & Speech, Labour, Citizenship/Immigration, Women in the Workforce. Guard-rail kept: no laws for persecution,
deportation or forced removal of population groups. Democracy's voting needs multi-member nations (joining
isn't built yet); for now the leader acts.

## 4. Diplomacy (*now*)

Multiplayer only: no AI nations, no opinion scores, no war score. Everything that moves goods is physical (see
"Physical deliveries" below). The one exception, since 0.3: native peoples answer offers by fixed rules (see
"Native peoples" below).

Opened from the strategic map (**Diplomacy**). Offers go to the other nation's leader, who accepts or declines
from the Diplomacy inbox or by clicking [Accept]/[Decline] in chat; a toast pops up when one arrives. An
optional message can be sent with any offer.

**Players set the terms** with sliders on the Diplomacy screen:
- **Lasts:** 1–120 in-game days or until ended, for alliances, faction memberships, non-aggression pacts,
  defensive pacts, trade agreements, military access, guarantees and embargoes.
- **Reply within:** 1 hour to 5 days of in-game time for the other side to answer.
- **Ultimatum deadline:** its own slider, 1 hour to 5 days, before war is declared.
- **Notice:** 0–30 days. Any agreement can be ended at will, with no cost; with notice it keeps binding both
  sides until the notice runs out (e.g. no war under a non-aggression pact). Every nation is told.

| Action | How it works |
|---|---|
| Open Embassies | Needed before every other agreement (except messages and ultimatums). Shows each other's government, PP, stability and war support. |
| Alliance | Offer; becomes allied. |
| Military Access | Request it (offer) or grant it (one-sided, revocable). Takes effect for divisions once they exist. |
| Non-Aggression Pact | No war either way for as long as the proposer sets; either side can break it at will (everyone is told). |
| Guarantee Independence | One-sided: you join any war declared on them. |
| Defensive Pact | Either is attacked → the other joins. |
| Call to Arms | Ask an ally / pact partner to join your war; accepting declares war on that enemy. |
| Trade Agreement | Each side's convoys may use the other's depots and markets, tariff-free. |
| Embargo | One-sided: your depots and borders refuse their convoys. Never stops anyone else trading with them. |
| Land Exchange | Mark land on the map (Mark tool); your marked chunks go to them, theirs to you. Gift = only yours, request = only theirs. |
| Ultimatum | Demand marked land; declining or ignoring it means war. |
| Subjects | Demand submission / offer submission, or the "become our subject" term of a peace offer. Overlord and subject are allied and fight each other's wars; subjects can't declare war or take subjects. The overlord may set a tribute (below). Declare Independence = war with the overlord. |
| Messages | A note on its own. |

**Who joins a war:** when a nation is attacked, its guarantors, defensive-pact partners, faction mates, overlord
and subjects join against the attacker; the attacker's subjects join it. Anyone bound to both sides stays out.
War ends every agreement between the two except embassies and embargoes.

**Peace terms:** the marked land either way (none: a white peace), a truce (non-aggression) of the chosen length,
and optionally **"they become our subject"**: on acceptance the enemy becomes the proposer's subject and the two
are allied (no truce). Only offered where it's allowed (neither is a subject, they have no subjects; not natives).

### Subjects (0.3, C31)
- **On the maps** subjects are no longer shown as allies. Political mode: the subject's land is its overlord's
  colour in diagonal stripes with a lighter shade of it. Diplomacy mode: my subjects are my colour, striped; my
  overlord and its other subjects a colour of their own (purple); anyone else's subject is coloured by my relation
  to it, striped. Labels read "X (subject of Y)" where that fits at a readable size, else just "X"; the selection
  panels and the Diplomacy screen say "Your subject", "Your overlord" or "subject of Y" (`client/SubjectLook`).
- **Tribute (C30)** is a term of the subject agreement (`Agreement.tribute`, `diplo/Tribute`), set by the
  overlord on the Diplomacy screen within bounds:
  - a **share** of 1–25% of what the subject's towns produced the day before (from the towns' ledgers; its 8
    biggest goods), or
  - **fixed goods** per day: up to 8 kinds, at most 64 per subject town in all (64–1024).
- **The goods move physically** (`diplo/TributeService`): a supply line owned by the subject, *locked* (its
  owner can't remove or change it), from the subject's best town (one with a depot, station or port; then the
  most people; then the capital) to the overlord's nearest town (with a terminal first). The subject's own
  carriers run it through the normal logistics (`LogisticsService`), so convoys can be intercepted. The line is
  made when the term is set, follows the towns if they change (checked once a minute), and is removed at
  independence, release, or a war between the two.
- **Shortfalls:** at each new day the line's due and sent amounts are settled. A short day is recorded (short
  days, goods short, total delivered) and raises the subject's **independence desire** by up to 20 points (0–100;
  a day paid in full lowers it by 5); both sides are told. This is the stand-in for "relations" (there are no
  opinion scores); it has no automatic effect yet.

### Native peoples (0.3, Q2)
Still no AI nations. As the small step the review recommends, native peoples answer offers at once, by fixed rules,
and the reason is told to the proposer and shown on the Diplomacy screen with what they'd say now
(`diplo/NativeDiplomacy`, state in `TribesData`):
- **Embassy:** accepted unless at war.
- **Peace:** accepted once the war has lasted 15 minutes, or they've lost a village to you, or your gifts during
  the war come to 10 points. Never for their land, nor as subjects. Peace halves their grievance and starts a
  truce (40 minutes, or the offer's longer one) during which grievance can't lead to war (it waits at the brink).
- **Trade agreement:** accepted if not at war, their goodwill isn't below 0, and you haven't encroached on their
  land (a town or claims in or near it) in the last 10 minutes.
- **Gifts:** money from the treasury and goods from your town nearest them (taken at once). A point per 10 money
  or 16 goods: goodwill +1, and grievance −1 per 5 points; during a war they count toward peace.
- **Anything else** (alliances, pacts, subjects, land) is refused: they don't make such agreements. A refused
  ultimatum means war, as with anyone.
- **Goodwill:** −10 for each war, drifts back toward 0 by a point a review (5 minutes).

### Physical deliveries (with the logistics system)
**Rule: every exchange of resources between nations is a real event on the map.** Nothing appears in a stockpile.
AI-driven trucks (later trains and ships) are loaded at the sender's supply depot, drive the route to the
receiving nation's depot, and can be ambushed, captured or destroyed on the way. These wait for depots and
vehicles:
- **Resource deal:** a standing order (e.g. 50 coal/day for 40 iron/day). Each delivery is a real convoy from one
  supply depot to the other and can be intercepted.
- **Lend-lease:** equipment or resources sent as convoys, free or on credit.
- **Loans:** repayments delivered by convoy.
- **Tribute from subjects:** *now* (0.3): a locked supply line from the subject to the overlord (see Subjects).
- **Lend divisions:** hand command of divisions to an ally (with the military system).
- Trade agreements and embargoes decide which convoys depots and borders accept.

## 5. Capitals and settlements (*now*)

Towns are TheSnapped's city builder (`docs/TOWN_BUILDING.md`); this is the nation layer on top of them
(`world/SettlementService.java`).

- **Towns belong to nations.** `TownRecord.nation` is the nation id. Every member of the nation can build in
  its towns; only the leader founds settlements and moves the capital.
- **Capital.** The nation's first town (Town Charter, or taking over an abandoned town centre) is its capital.
  A founded capital starts one level up, as a *Town*. **No capital, no political power.** If the capital is lost,
  everyone is told and the nation makes no political power until it has one again.
- **Moving the capital:** *Towns* screen → *Make capital*: 50 political power and 3 days. It can be cancelled
  (the political power is not refunded).
- **New settlements = settler convoys.** Using a Town Charter where you want the settlement doesn't build it at
  once. The nearest town that can spare them sends **8 settlers and 40 wood + 30 stone**; the town must keep at
  least 4 people. The convoy travels to the site (shown on the map and in the *Towns* screen) and the town hall
  goes up when it arrives. Half the load stays in the new town's stockpile. If the site has become foreign land
  or another town is now too close, the settlers turn back and everything is returned.
  *PLACEHOLDER:* the convoy moves in a straight line at 2 blocks/s. With the logistics system it becomes real
  vehicles on the roads that can be attacked.
- **Send settlers from a map.** Right-click a free spot on the world map (or the strategic map): *Send settlers here…*
  opens the form with the site filled in and your nearest town chosen. Or press *Map…* on the form and click the spot;
  a dashed line shows the distance, Esc goes back.
- **The settlers' ship.** A party crossing the sea is a real clipper wherever a player is near, with settlers on deck.
  She can be attacked: your nation is warned, anyone killed aboard doesn't arrive, and if she's sunk her supplies and
  half her people are lost. The rest return to the town they left. People being moved between nations sail the same way
  (the survivors of a sinking go free).
- **Send settlers (any number).** *Towns* screen → *Settlers* on a town: choose the source town, how many go
  (at least 4; the town keeps at least 4), the site (X/Z, or *Here*) and a name. The supplies scale with the
  party (40 wood + 30 stone + 40 food per 8). The new town starts with the settlers who came.
- **Across the sea.** If the straight way to the site crosses open sea, the source town needs a **port** by
  deep water: the settlers sail from its quay along a sea lane (6 blocks/s) to the coast nearest the site and
  go ashore there (drawn as a ship on the maps meanwhile). No port, no sea route: the request is refused and
  says why. The Town Charter picks the nearest town that can reach the site. Overland they never cross open sea.
- **Where:** own territory or unclaimed land (a colony), never the open sea or another nation's land, and at
  least `towns.minChunksBetweenTowns` from other towns and settler sites.
- **Town land is national territory.** It is added to the nation's claims when a town is founded or grows, and
  it can't be released while the town stands. A town claims a square of chunks round its centre by level:
  settlement 3, town 4, city 6, metropolis 8 chunks out (0.3; was 2/3/5/7). Towns founded before 0.3 regrow to
  the new radius when the server starts, only onto land nobody holds: never another nation's claims, another
  town's land or a native people's homeland. Towns stand at least `towns.minChunksBetweenTowns` (13) apart, so
  cities never overlap; two metropolises can meet, and the one that grows second stops at the other's border.
- **Style = culture.** A nation's towns are built in its culture's town style. Cultures without a style yet
  (Eastern European, Nordic, North African, South American) pick any style.
- **Config:** `towns.townsNeedNation` (default true). Set it to false to found towns without a nation (owned
  by the player, as before). **@TheSnapped:** the DevDriver test scenarios found towns without a nation, so they
  need this set to false.

## 6. World map (*now*)

**N**, or *World Map* on the strategic map: the whole Earth in one zoomable map, Dynmap style.

- Base layer: a tile pyramid of the Earth map (level z: 1 px = 2^z blocks; a level-0 tile is one region) with
  today's roads and borders painted out. It ships in the mod (`assets/octocraft/worldmap/`, 256 colours), made by the map pipeline
  (`export_worldmap.py`); a copy in `config/octocraft/worldmap/` overrides it. Bundled at your call (2026-12-09);
  it's derived from the Earth map, whose redistribution terms we haven't checked.
- On top:
  - territory with borders (political or diplomacy colours);
  - nation names HOI4 style: every connected piece of land big enough (colonies and native homelands too) gets
    its own name at its most interior point, sized to the piece, leaning along its length (at most 55°) with the
    letters spread out over the land; bigger pieces win where names would overlap; long names shrink, then shorten
    ("Kingdom of X" -> "X", initials, cut). The layout is cached and redone only when claims or homelands change;
  - towns: dots that grow with the level; names when zoomed in; capitals (★) always;
  - your settler convoys;
  - players: you, your nation and your allies only. Enemies never show.
- Controls: drag or WASD to pan, scroll to zoom (planet → about 4 px per block), *Find me*. Click land to select
  its nation (Laws, Towns, Diplomacy buttons).
- **Next:** live tiles. Areas players have seen are re-rendered from the real blocks (cities, rail lines,
  factories, battle damage) and kept per world, so the map shows the world as it really is now.

## 7. Infrastructure: railways, airfields, ports (*now*)

The world ships as bare Earth terrain: no pre-placed railways, roads, ports or airfields (today's roads and
borders are stripped by the map pipeline). Nations build their own infrastructure where they need it.

- Built through the town build mode, by that town's crews from its stockpile, like every other site.
- **National** sites (`"national": true` in the town_building / town_road JSON) may go anywhere in the town's
  nation's territory, not only on town land. Crews load the work site, so a line can run far from the town.
- **Railway** (`town_road/railway.json`): gravel bed 3 wide with a rail on a 4-connected centre line (rails
  join up on diagonals), segments up to 256 blocks. Own territory only.
- **Airfield** (`town_building/airfield.json`, structure `infra/airfield`): 60x5 gravel runway, apron,
  hangar, watch office. Town tier or higher.
- **Port** (`town_building/port.json`, structure `infra/port`): quay, warehouse, three piers. Needs open water
  under 35% of the site (`needs_water`): place it on the shore with the front facing the sea. Its foundation is
  open (`open_foundation` in the generator), so only the piers are filled down to the sea bed; construction
  never drains water.

## 7a. The nation's army: generals and supplies (*now*, 0.3)
- **Formations:** Militia Regiment, Line Regiment, Brigade and Cavalry Brigade (see `REVIEW_1850s.md` §3). Line
  Regiments and Brigades need supply wagons, which the Armoury makes (planks, iron, remounts).
- **Supplies** (`war/Logistics.java`): a division carries ammunition, food and fodder as three loads, refilled
  from a town of its nation within reach (480 blocks, double with a supply depot) or a forward depot.
  - Food: any item of the towns' Food supply, by its food value (bread, the period dishes, meat, fish...).
  - Fodder: hay bales (9), wheat, oats, barley, for every remount of its cavalry, gun teams, staff and wagons.
  - Out of food: 2% of the men lost every 10 s, morale drains, attack down to 75%.
  - Out of fodder: cavalry at half strength and no charge, the division at 3 km/h, ammunition refilled at half rate.
- **Generals** (`war/General.java`): raised on the Army screen's Generals tab for 150 from the treasury (12 at most),
  named by the player (a period name of the nation's culture is offered), with 1-2 traits:

  | Trait | Effect |
  |---|---|
  | Cavalry Leader | horse attacks up to +25%; uses its cavalry to flank and pursue |
  | Logistician | 30% less ammunition, food and fodder used; 25% longer supply reach; waits for less supply |
  | Defensive | +20% defence, digs in faster; wants 1.7:1 odds before attacking |
  | Aggressive | +15% attack when attacking, 10% heavier losses; attacks at 0.9:1 |
  | Inspiring | organisation recovers 30% faster, lost 20% slower |

  Rank (Brigadier General, Major General, Lieutenant General, General) grows with battles (3, 8, 15), and every
  rank adds a little attack and defence. One general leads a division; other divisions can be attached to his army.
  When his division is destroyed he is killed, captured or escapes; when it surrenders he is captured.
- **Operations** (`war/Operations.java`): on the army map a general's army takes an **Offensive** (a town, an area
  or an enemy force), **Defend**s a town or area, or **Halt**s / **Return**s home. Every 5 seconds he picks the
  enemy division nearest his army in and round the objective, attacks with the whole army when the odds are good
  enough (1.3:1, or his trait's), waits when ammunition, food or fodder is low, closes up a straggling army, sends a
  division below 25% organisation or 45% equipment home to refit, takes the objective when no enemy is left within
  its radius, and ends the offensive when the army is down to a third of its strength. He reports each decision in
  his log. A direct order to one of his divisions takes it out of his hands until it is reassigned.

## 8. Open questions for the team

1. Claims: brush only, towns only, or both (recommended: both, with towns giving free cores and the brush spending
   Administration)?
2. Should the server have a **PvE/peace-only** option where territory is permanent and war is off?
3. How big should a "minor" vs "major" nation be on the Earth map (1 block ≈ 0.93 km)? A 100-chunk start is
   about 1,400 km² — roughly Luxembourg.
4. Who owns laws code: nations side (Mayo19x) with hooks the economy reads (joint)?

# 1830s conversion: what doesn't fit (for review)

Decided 2026-12-09 (replacing the High Medieval plan the same day): Octocraft moves from WW2 to the 1830s, the
late Napoleonic / early Victorian age. Laws, diplomacy, nations, towns, the treasury, horse logistics, colonisation
and the strategic and world maps stay. The WW2 version is kept on branch `archive/ww2` and tag `ww2-final` (local jar
and modpack copies in `Desktop/OCTOCRAFT MAIN/backups`). Work happens on `feature/1830s`.

Legend: **REMOVE** goes entirely. **REPLACE** becomes an 1830s counterpart. **ADAPT** stays but is reworked.
**KEEP** fits as it is (or with new names and art only). **?** needs your call.

## 1. Air war: REMOVE
- `war/air/*` (wings, sorties, pilots, visuals), airfields, the aircraft factory, flak, searchlights, aerial bombs,
  transport aircraft, airdrops, the flight model, the Air tab, far aircraft (Distant Horizons compat), bomb craters.
- Paratroopers and parachutes go too.
- ? Observation balloons (used from the 1790s) as a later, optional extra?

## 2. Navy: ADAPT to the age of sail (with early steam)
- **KEEP the system:** fleets, missions (patrol, escort, blockade, transport, invasion, bombardment), naval gunnery
  (broadsides instead of turrets), per-culture ship looks, harbours, sea routes.
- **REPLACE the ships:**
  - ship of the line (2-3 decks of guns);
  - frigate;
  - sloop / brig (patrol, escort, anti-piracy);
  - paddle steamer (early steam: small, coal-fired, tows sailing ships, river work);
  - merchantman / East Indiaman (cargo, troops, colonists).
- **REMOVE:** carriers, submarines, battleships/cruisers/destroyers, the LCVP/LCT landing craft (replaced by flat-bottomed
  landing boats and a horse/gun flatboat, decision 10), carrier air wings.
- **Coal:** only steamers burn it; sailing ships need wind instead (? simulate wind direction, or just speed?).

## 3. Armies: ADAPT the division designer
- The designer stays, as regiments and brigades instead of WW2 divisions.
- **Unit types (replace the 30 WW2 ones):**
  - infantry: line infantry, light infantry / skirmishers, grenadiers, rifles (Baker rifle), militia;
  - cavalry: hussars (light), dragoons, lancers, cuirassiers (heavy);
  - artillery: foot artillery, horse artillery, siege guns, howitzers/mortars, Congreve rockets;
  - support: sappers & miners (engineers), commissariat (supply train), surgeons (field hospital), staff / HQ,
    pontoon train, provost (military police).
- **REMOVE:** motorised, mechanised, tanks, tank destroyers, SPAA, AT guns, radio, maintenance, AA, paratroopers.
- Formations replace WW2 tactics: line, column, square (against cavalry), skirmish order.
- Map counters: NATO symbols are anachronistic. ? Keep (readable) or swap for regimental colours / period symbols?
- ? Should colonial troops (sepoys, native levies, settler militia) be a separate type?

## 4. Soldiers and combat: ADAPT
- **KEEP:** real projectiles, volleys, morale and routing, the chain of command, rally, artillery arcs
  (`Artillery`/`Ballistics` become round shot, canister and shell), houses as strongpoints.
- **REPLACE the guns:** rifle/SMG/MG/marksman become flintlock musket (percussion caps arriving in the late 1830s),
  rifle, carbine, pistol; bayonet and sabre melee; slow reloads and volley fire; black-powder smoke.
- **REMOVE:** SMGs, machine guns, flamethrowers, hand grenades (grenadiers keep the name only), tracers, prone
  fire-and-movement, mines, suppression by automatic fire.
- **ADD:** bayonet charges, cavalry charges, forming square.
- Uniforms: steel helmets and webbing become period uniforms per culture (redcoats, blue coats, shakos, bearskins).

## 5. Vehicles: REMOVE motor vehicles, KEEP horses
- **REMOVE:** trucks, armoured cars, half-tracks, motorcycles, every tank, tank destroyers, SPAA, the motor pool,
  vehicle plant, tank works, tyres, engines, fuel, the vehicle armour model and module damage, the vehicle HUD.
- **KEEP / ADAPT:** horse-drawn wagons and carts, pack horses, limbers pulling guns (today's towing system), mounted
  troops, the AI driver for wagons. Wrecks become broken carriages.
- The CC BY-NC-SA vehicle models all go, which removes the non-commercial licence problem.

## 6. Trains: ? your call
- You said earlier to remove trains, but railways are period-accurate in the 1830s (Liverpool-Manchester opened
  1830; national lines spread through the decade).
- ? Options: remove entirely; or keep the rail system as a rare, expensive late tech (early locomotives, short
  lines between big towns).

## 7. Resources and industry: REMOVE the modern ones
- **REMOVE:** oil (seeps, wells, refinery, synthetic fuel), synthetic rubber, bauxite/alumina/aluminium, tungsten,
  the power station / hydro dam / power grid, aircraft and tank industry, explosives works (becomes powder mill),
  munitions plant, armour plate, radio sets, aero engines, airframes, shell casings.
- **KEEP:** wheat, bread, fish, livestock, leather, wood, planks, charcoal, stone, clay/bricks, glass, iron (mine and
  foundry), copper, coal and coke (the industrial revolution), steel (rare and costly: crucible steel).
- **ADAPT:** natural rubber stays as a colonial luxury (no vulcanisation until 1839-44).
- **ADD (proposed):**
  - colonial and trade goods: cotton, sugar, tobacco, tea, coffee, spices, dyes (indigo), furs, timber, ivory?;
  - textiles: cotton mill and woollen mill (the factory age), cloth;
  - military goods: gunpowder (saltpetre + sulphur + charcoal: a powder mill), muskets (arms works), cannon
    (cannon foundry), round shot, uniforms (clothing factory kept), horses (stud farm), saddles.
  - steam engines (as a factory input, not vehicles).
- ? Saltpetre as its own resource (it drove colonial trade, e.g. Bengal and Chile)?

## 8. Buildings: ADAPT
- **REMOVE:** airfield, aircraft factory, flak batteries/positions, searchlight post, tank works, vehicle plant,
  motor pool, power station, hydro dam, oil well/refinery, synthetic plants, bauxite/aluminium/tungsten buildings,
  rubber works, mg nest/bunker, AT bunker, mortar pit, dragon's teeth, minefields, barbed wire, clinic (becomes
  infirmary), police station (? keep: London's Metropolitan Police dates from 1829).
- **KEEP, renamed or restyled:** barracks set, artillery works (cannon foundry), small arms works (armoury),
  clothing factory, naval dockyard, port, supply depot (magazine), market, church, school, pub (tavern), park,
  town hall, housing, farms, mines, quarry, sawmill, brickworks, glassworks, foundry, charcoal kiln.
- **ADD:** star fort / bastion, redoubt, earthwork battery, coastal fort, powder magazine, textile mill, workhouse,
  colonial trading post, plantation, customs house, stables / stud farm, windmill and watermill.
- The 175 structure templates (per style) need Georgian/Regency/colonial versions: the biggest art job.

## 9. Cultures and town styles: ADAPT
- The 10 cultures keep their regions with period looks. Proposed:
  - British (was Anglo-American), with an American variant?;
  - French;
  - German states / Prussia (was Central European);
  - Russian (was Eastern European);
  - Mediterranean (Spain, Italy, Portugal);
  - Nordic;
  - Dutch/Low Countries;
  - East Asian (Qing China, Japan);
  - Ottoman / North African;
  - Latin American (newly independent republics).
- ? Add an Indian (Mughal / princely states) culture, given the colonisation focus?

## 10. Laws and politics: ADAPT to the 1830s
- **Government** (democracy, constitutional monarchy, communist, single party, junta) becomes: absolute monarchy,
  constitutional monarchy, parliamentary monarchy, republic, military dictatorship (caudillo / Bonapartist).
- **Suffrage (new):** none, landowners (property qualification), wealth franchise, universal male.
- **Conscription:** volunteer army, limited conscription with substitution, levée en masse, Prussian
  reserve/Landwehr system, press gangs (naval levy keeps its slot).
- **Military spending:** keep.
- **Industrial policy:** cottage industry, mercantile protection, laissez-faire industry, state factories.
- **Trade:** mercantilism, free trade (Corn Laws repeal), protectionism, chartered companies (East India Company
  style), autarky.
- **Taxation:** keep.
- **Military training:** drill-book line tactics, light infantry school (kept), rifle corps, cavalry school,
  colonial service, Prussian staff school (elite).
- **Public services:** none, poor law and workhouses, church charity, public schools.
- **Colonial policy (new):** trading posts only, chartered companies, settler colonies, direct rule.
- **Slavery (new)?** Accurate to the period (Britain abolished it in its colonies in 1834; slavery continued in the
  US, Brazil, Spanish colonies). ? Include as an abolition law with economic effects, keep it abstract, or leave
  it out entirely?
- **Faction laws:** keep (alliances and leagues, e.g. the Holy Alliance, the Zollverein as a common market).
- The modifiers themselves stay; only names, texts and numbers change.

## 11. Diplomacy: KEEP
- All nine agreements fit the period (subject becomes protectorate / dependency).
- ? Add colonial concessions / treaty ports and tribute?

## 12. Towns, settlements, colonisation: KEEP
- Town building, citizens, hauling, labour, food, construction, tiers, settler convoys, claims.
- Roads: dirt and cobbled kept, gravel kept (macadam), paved road goes.
- Citizen skins need 1830s clothing.

## 13. Logistics and supply: ADAPT
- **KEEP:** supply lines by horse wagon and ship, bottlenecks, trade, forward supply hubs (army magazines).
- **REPLACE:** fuel and ammunition become powder and shot, food and fodder.
- **REMOVE:** trucks (and trains unless kept, section 6).

## 14. UI and look: ADAPT
- The olive field-manual theme becomes a period one (? dispatch paper and ink, brass and leather).
- Army/Air/Navy tabs become Army/Navy.
- Gunsight, vehicle HUD, flight HUD go. Musket aiming stays first-person.
- Sounds: modern gunfire, engines and shells go; muskets, cannon, drums, bugles, hooves.

## 15. Map and world: KEEP
- Earth map, sea mask, world map tiles, territory, deposits (with the 1830s resource list), Distant Horizons.

## 16. Tests, tools, docs: ADAPT
- WW2 devtests (tanks, flak, flight, dogfights, landing craft, paradrop...) go with their systems; town, logistics,
  combat, navy and landing tests are adapted.
- tools/blender_warships.py becomes the sailing-ship pipeline; gun traces become musket/cannon traces.
- Docs rewritten (ROADMAP, NATIONS, LAWS, REVIEW_LIST, model credits).

## Decisions (2026-12-09)
1. **Trains: keep** as early railways (period locomotives and rolling stock).
2. **Navy:** the five ship types; **no wind simulation**.
3. **Map counters:** a simple, readable custom symbol set (not NATO).
4. **Cultures:** split East Asian into **Chinese** and **Japanese**, and add **Indian** (12 cultures). Add
   **natives as AI**: tribes run by the game (an explicit exception to the "no AI nations" rule, natives only).
5. **Slavery:** in the game, with a law to **abolish** it.
6. **Unique units per culture:** yes (e.g. sepoys, Cossacks, highlanders, samurai-era retainers).
7. **Laws:** adjust the existing ones for flavour; add very little new.
8. **Art:** as before: CC-licensed models, no game rips; no paid generation unless asked.
9. **Air: remove entirely** (no balloons).
10. **Landing ships: simple, period-accurate** (added later the same day): flat-bottomed landing boats (the kind
    rowed ashore at Aboukir Bay, 1801) carried by transports, plus a horse/gun flatboat for cavalry and artillery.
    They replace the LCVP/LCT and reuse the existing beaching, unloading and cliff rules.
11. **Ships (2026-12-09, replaces the five-type list in section 2):** four only:
    - **clipper**: all general transport (cargo, troops, colonists, supply), sail;
    - **steam clipper**: the same, faster and coal-fired;
    - **wooden man-of-war**: the sailing warship (broadsides);
    - **ironclad**: the armoured steam warship, available but **very expensive** (decided 2026-12-09).
    Models are built from period art (paintings, plans, engravings) as reference.
12. **Front lines removed (2026-12-09):** front and objective lines, the line planner, "To line" / "Off line",
    and the live front drawing are gone; armies take direct orders on the map (move, attack, defend, patrol...).
    Sea areas for fleets stay.

13. **Era widened to 1850-1880 (2026-12-09):** tech and equipment move later for flexibility: breech-loading
    rifles, Gatling guns, rifled field guns, early ironclads alongside the sailing ships; uniforms of the Crimean
    War to the Franco-Prussian War. The map and start remain the 1830s-style world.
14. **Keep it simple (2026-12-09):** few buildings to build. Production and resources fold into 11 general
    buildings with selectable products (Farm, Plantation, Mine, Camp, Fishery, Kitchen, Brewery, Mill, Works,
    Foundry, Armoury); every old design stays as a look of its building. Aesthetic structures are fine.
15. **National cultures (2026-12-09):** 15, one per major power plus Spain: British, American, French, German,
    Austro-Hungarian, Italian, Spanish, Russian, Swedish, Dutch, Ottoman, Latin American, Japanese, Chinese,
    Indian. The regional ids were renamed (low_countries -> dutch, central_european -> german, mediterranean ->
    italian, eastern_european -> russian, nordic -> swedish, north_african -> ottoman, anglo_american -> british);
    old saves map across in Culture.byId.
16. **No Gatlings (2026-12-09):** small arms are only breech-loaders and muzzle-loaders; machine guns are out
    entirely (guns stay only as artillery and siege pieces). Each nation has four: its service breech-loader
    (Martini-Henry, Chassepot, Mauser 71...), a cavalry carbine, a muzzle-loading rifle-musket (Enfield P1853,
    Springfield 1861, Lorenz...) for militia and reserves, and a sharpshooter's rifle with a telescope. The
    `machine_gun` item stays registered only so old stacks load (it works as a rifle-musket); the Gatling section,
    its recipe and models are gone.
17. **Navy built (2026-12-09):** clipper, steam clipper, man-of-war (two-decker, broadside), ironclad (turret
    ship), a landing boat and a horse/gun flatboat, in tools/blender_period_ships.py; each navy flies its
    ensign and wears its strake colour. Sailing ships burn no coal; the clippers carry troops and spare coal.
18. **Natives (2026-12-10):** 48 peoples in 17 building styles (data/octocraft/native_people, tools/natives.py),
    each an AI nation with culture `native_<style>`. A village (council house and five dwellings) is built at its
    real place the first time a player comes within 160 blocks. A foreign town within 600 blocks of a village is
    a grievance, counted every 5 minutes; at 3 the people go to war, and peace comes on its own after 30 minutes.
    At war, six warriors with trade muskets and rifles turn out at any village with an enemy within 64 blocks.
    No armies, fleets, research or expansion. Native styles are hidden from the style picker.
19. **Artillery and defences (2026-12-10):** each nation's field gun on a wooden carriage (Napoleon, La Hitte,
    Armstrong and Krupp patterns) and the coehorn mortar (tools/blender_period_artillery.py). Town works keep
    their ids but are now a blockhouse, a gun battery (it mans a field gun from stock), rifle pits, a redan, a
    coehorn battery, chevaux-de-frise, an abatis and a torpedo field. The AT minefield, motor pool, airfield and
    flak battery are gone. The truck carrier is now a freight wagon train based at the supply depot.
20. **Natives as the barbarians, native land and conquest; India native (2026-12-13, playtest Q3/Q4/Q5/C33/Q16).**
    Replaces the war and weapons parts of decision 18 and the Indian culture of decisions 4 and 15.
    - **Peoples:** 316 peoples with 464 villages in 18 styles (tools/natives.py `PEOPLES` + `MORE`): dense North
      America (Plains, Plateau, Great Basin, California, Northwest, Subarctic, Woodlands, Southeast, Southwest), Mexico
      and Central America, South America (Andes, Amazon, Gran Chaco, Pampas, Patagonia), 40 peoples of the Indian
      subcontinent, Africa, Arabia, Central Asia, Siberia, South-East Asia, Australia, New Guinea and the Pacific. They
      stay AI: no armies on the march, fleets, research or expansion; they defend their villages.
    - **Homelands:** every village holds a circle of land round it (`radius_km` per people, 25-180 km, at most 10
      chunks), on the map like a claim but drawn fainter. Stored as circles on the people's nation
      (`Nation.homeland`: centre chunk x, z, radius), never as per-chunk claims, so the synced state stays small
      (`WorldSnapshot.nativeLand()` expands them where needed; a nation's claims win over a homeland). All distances are
      in km through `world/MapScale` (the map's scale and projection in one place).
    - **Grievance:** a foreign town or claims inside a homeland is 2 points a review (every 5 minutes), a foreign town
      within 600 km of a village 1; war at 3. Settling there is allowed; it means war within about 10 minutes. Peace
      after 30 minutes of a war they started. Grievances, war timers, failed villages, taken villages and warriors left
      are saved (world/TribesData) and survive restarts.
    - **Weapons:** no firearms at all. Each village has 8 warriors, two spearmen to a bowman (a real arrow, 36-block
      range, slow), who turn out when an enemy is within 64 blocks and come back one per review. **Pike rule**
      (`Field.hit`, tag MELEE): spears and pikes do x2 against cavalry and down to x0.3 against foot with firearms, and
      riflemen firing on them do up to x1.5; in the world a spear does double harm to a mounted man.
    - **Conquest:** at war, a division or an armed player within 48 blocks of a village with no warriors left, holding
      it 2 minutes, takes it. With no player about, a division in a village fights its warriors by the numbers every 20
      seconds (it kills 2% of its men a round; it loses 0.6 men per warrior times the pike rule). The village's
      homeland becomes the conqueror's claims (conquest is not counted against the claim cap; open sea and others'
      claims are skipped); the council house stands empty for the conqueror to take over at its registry desk; a
      people whose last village falls is gone (its nation removed). A taken village is never rebuilt.
    - **Slavery:** a slave-holding conqueror carries the village's people off (all of them: a division takes them as
      captives into the existing Bondage flow, a player conqueror sends them straight to their nearest town as bonded
      workers); otherwise they scatter. No trading of people.
    - **India:** the Indian playable culture is removed (and its Gurkhas and the sepoy_drill law). Old saves: an
      Indian nation becomes British (`Culture.byId`), its towns keep their looks through the `indian` town style, now
      hidden from the style picker; old Gurkha companies count as grenadiers. India is native land now: Bhil, Gond,
      Santal, Munda, Naga, Khasi, Mizo, Pashtun and Baloch tribes and more, in the new `native_indian` style (Bengal
      mud huts under curved thatch, from bld_indian).

## Work order
1. Remove the air war entirely. **Done 2026-12-09:** air war package, air tab and air zones, airdrops, paratroopers
   and parachutes, the flight model, 50 aircraft models, 13 air items, 6 buildings (airfield, aircraft factory, flak
   battery and positions, searchlight post), far-aircraft rendering, 17 air test scenarios. Dead aircraft branches
   left inside the WW2 gunnery/supply/garrison code go with step 2. `tools/remove_content.py` removes items and
   buildings everywhere they're declared.
2. Remove motor vehicles and modern resources/buildings; keep horses, wagons, limbers, trains.
3. Laws, diplomacy texts and cultures (12 + natives) for the 1830s.
4. Armies: period unit types, culture-unique units, formations, custom counters.
5. Weapons and combat: muskets, rifles, bayonets, sabres, cannon.
6. Navy: sail and steam ships.
7. Economy: colonial goods, gunpowder, textiles, slavery and abolition. **Started 2026-12-09:**
   - removed oil, aluminium/bauxite, tungsten, synthetic fuel and rubber, processed rubber, power stations and dams,
     the three ore marker blocks; every factory's power need set to 0;
   - natural rubber cut to the 1830s wild-rubber trade (Amazon, Central America); the plantation is a tapping camp;
   - added 12 crop regions files (169 real 1830s growing regions): cotton, tobacco, opium, sugar, coffee, tea,
     spices, indigo, cocoa, silk, rice, wine;
   - added 18 buildings: 12 plantations (deposit-bound), maize, potato, flax and sheep farms, sugar mill (sugar,
     rum), textile mill (cotton, wool, flax into cloth); structures are placeholders until the building redo;
   - added 14 items with icons (tools/gen_period_items.py); rice and maize count as food;
   - new "luxuries" supply (tobacco, coffee, tea, sugar, spices, wine, rum, cocoa, silk, opium): towns consume it
     like food, satisfied towns get up to +12 happiness (town/Luxuries.java);
   - **second pass (same day, the user's pick: everything on the list but quicksilver):** 25 more region files
     (181 regions): gold, silver, tin, lead, zinc, sulphur, saltpetre, salt, china clay, olives, cattle ranges,
     jute, palm oil, cochineal, madder, logwood, cinchona, gum arabic, camphor, naval timber, tar, fur country,
     whaling grounds, guano islands, ivory country (tools/period_resources.py);
   - 48 more buildings: 9 mines and diggings, 16 plantations, groves, camps and posts, 6 farms (oats, hay,
     barley, hops, rye, hemp), 17 works: smelter (silver, gold, tin, lead, bronze, brass), mint (gold and
     silver into coin), powder mill, armoury (muskets), cannon foundry, engine works (steam engines, rails),
     brewery, distillery, ropewalk, porcelain works, glasshouse, paper mill, soap works, cigar factory,
     chocolate maker, dye works, salting house;
   - 48 more items with icons; vanilla gold, gunpowder, paper, hay and leather are used where they exist;
   - food gains rye, oats, olive oil, jerked beef, salted provisions; luxuries gain beer, spirits, cigars,
     chocolate, porcelain, glassware, furs, ivory, fine cloth, whale oil, soap;
   - devtest `economy` checks it all (97 checks).
   - **food (2026-12-09):** 24 period dishes the player eats and towns count as food (hardtack, rye bread,
     porridge, cornbread, tortillas, boiled rice, rice balls, steamed buns, curry, naan, flatbread, couscous, pasta,
     borscht, pickled herring, meat pie, stew, sausage, cheese, empanada, pemmican, salt pork, roasted maize, dried
     fish); maize, jerked beef, salted provisions and olive oil became edible; 30 player recipes (crafting,
     furnace, smoker, campfire); 4 kitchens: cookhouse, bakehouse, dairy, smokehouse (tools/period_food.py).
8. **Buildings (2026-12-09, done for production, housing and civic):** reference images from Wikimedia Commons in
   `Desktop/OCTOCRAFT MAIN/references` (tools/fetch_refs.py; sources and licences in each SOURCES.md; reference
   only, nothing copied into the mod).
   - `tools/bld_plantation.py`: 40 farm designs, one per crop (great house and quarters on cotton and sugar,
     Barbados tower windmill and boiling house, Cuban thatched tobacco barn, terraced tea, flooded rice paddies,
     indigo vats, fazenda drying floors, Bordeaux chai, Kentish oast house, fur post palisade, try-works...);
   - `tools/bld_works.py`: 38 mines and works (Cornish engine houses, horse whims, Mexican patio hacienda,
     Sicilian calcaroni, bottle kilns, glass cone, multi-storey water-powered mill, ropewalk, powder mill behind
     traverses, cannon foundry, mint...);
   - cultures: East Asian split into **Japanese** (old saves load as Japanese), **Chinese** and **Indian**
     (`bld_chinese.py`: siheyuan, Huizhou lane, shop street, yamen, teahouse, temple and pagoda; `bld_indian.py`:
     haveli with jharokhas, bazaar street, Bengal village, durbar hall, dharamshala, nagara temple); culture laws
     banner_garrisons (Chinese) and sepoy_drill (Indian); citizen skins for the two are placeholders until the
     model step;
   - 20th-century housing replaced: Amsterdam School, Haussmann, Siedlung, rationalist, Stalinist,
     constructivist, functionalist, Casablanca and Buenos Aires blocks, San Francisco Victorians and the diner
     became period rows (merchant canal houses, Restoration Paris, Biedermeier, Genoese palazzi, Russian Empire
     style, St Petersburg tenements, Gamla stan, Ottoman Algiers, Ouro Preto, New England, Federal rows) and a
     coaching inn; the clinic lost its red cross (a dispensary) and the police station its blue lamps;
   - still WW2: defences (bunkers, minefields, wire), military barracks, infra (port, dockyard, station) (go with
     step 4 / 6).
   - **consolidated (2026-12-09):** tools/consolidate_buildings.py (run after the period_*.py scripts) folds 91
     one-product buildings into 11. A product can carry its own "deposit" (works only there, output x richness;
     the product menu skips the ones not under the building) and "design" (the look it came from: a plantation
     placed on coffee shows the fazenda). The 20th-century plants (tank, vehicle, explosives, munitions, artillery
     works) are gone; the Armoury makes rifles, Gatlings, cannon and rifled guns, powder, cartridges, shells,
     uniforms, dressings and remounts.
   - **new cultures:** British (Georgian, mill-town and Regency terraces), American (New England, Federal,
     brownstone), Austro-Hungarian (Biedermeier, baroque burgher houses, Hungarian village), Spanish (Andalusian,
     Madrid corralas, Castilian plaza); German got 1870s Gruenderzeit tenements; laws volunteer_regiments,
     grenz_infantry, guerrilla_tradition. Citizen skins of the new cultures are placeholders until the model step.
8. Natives AI. **Done 2026-12-10** (decision 18).
9. Art and UI reskin; buildings; sounds. Artillery and defences **done 2026-12-10** (decision 19).
   **Also done 2026-12-10:** walnut-and-brass UI palette (client/Theme.java); synthesised black-powder reports,
   ramrod, cartridge, drums and bugle (tools/gen_combat_sounds.py); period four-wheeled rolling stock and coach;
   the gun limber with a four-horse team (prime mover for every battery); Martello tower and star fort; labour
   laws (free labour / serfdom / slavery, abolition is permanent) and period government names; 15
   culture-unique units; cavalry-vs-square, charge and bayonet rules in Field.hit(); soldiers use the bayonet at
   close quarters and no longer throw grenades; WW2-only devtests (supply, tracerside) retired.

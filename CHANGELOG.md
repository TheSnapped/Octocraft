# Changelog

## 0.3.0: the playtest update

Built from the playtest list (docs/PLAYTEST_REVIEW.md). Military and diplomacy items were left for Mayo19x.

### Bug fixes
- Upgrading a town to Metropolis no longer crashes the game.
- "Air" no longer appears in the stockpile after a repair. Old saves are cleaned when they load.
- The auto-supply button shows its new state as soon as it is clicked.
- Wagons, trains and ships keep to their roads, rails and sea lanes. They no longer cut across country, drive through buildings or cross water. Wagons that meet water stay on its surface.
- "Logistics under attack" now appears only for real attacks: by a player, a soldier, a vehicle or an explosion that someone set off. Convoy crews no longer drown, suffocate or take fall damage.
- The road builder lays each road at an even height across its width, follows the ground's profile, fills dips up to 12 blocks deep and clears trees and plants. It refuses roads that are too steep instead of building staircases.
- Building sites on rough ground are levelled to the middle height. Sites that are far too uneven are refused.
- The Supply Wagon can now be produced.
- Luxuries are actually used up.
- Supplies are no longer lost when a building is removed during a repair.

### Towns and economy
- **No more haulers.** Each building's own workers fetch what they need: builders send half the crew to fetch supplies, and workshops take inputs from the stockpile and put outputs back. Walking speed counts, and roads make it faster.
- **One happiness score** replaces happiness and quality of life. It is built from food, variety of food, healthcare, order, education, faith and leisure, and luxuries, plus or minus unemployment, overcrowding, laws and building effects.
- **Luxuries** are consumed (0.3 per person per minute) and speed up work by up to 10%.
- **Production controls:**
  - "stop at N in stock" per production line
  - pause and resume any building
  - a 5-day ledger of goods made and used
  - a production rate setting (0.8 by default)
- **Discard** any item from the stockpile, with a "no use" filter.
- **Storage:** the supply depot holds 25,000. A new **Warehouse** holds 50,000.
- **No building on ground that is more than half water**, except ports and fisheries.
- **New production:** poultry (feathers and chicken), a stud farm (horses), saltpetre beds, simpler muskets and rifles, iron-ball and steel-cased cartridges. Ships are built only in the dockyard.
- **Building names:** rename any building. The new name is used throughout the UI.
- **Build priority:** High, Normal or Low for building sites, roads and earthworks. Builders and supply runs serve high-priority sites first.
- **"Never spend" list:** stop the town paying generic supplies with chosen goods, e.g. no gold for "metal". Ctrl+click a good in the stock bar.
- **Automatic footpaths** from each finished building's door to the nearest road. This can be switched off per town.
- **Workers move 1.5x faster.**
- **Stock and today's production** can be seen from the Towns screen and the world map, without opening the build menu.
- **Bigger town claims:** radius 3/4/6/8 chunks by tier. Existing towns grow into free land when the server starts.

### Logistics
- Steamers burn 15 coal per 1000 blocks. A new coal-free **sailing clipper** is slower.
- Choose which depot, station or port a supply line leaves from.
- Auto-supply has three settings: off, domestic, or domestic + allies. Allies share only if they have chosen to share too.
- **Mixed cargo:** one supply line can carry up to 8 kinds of goods.
- Dropdown menus and scrolling lists in the Logistics screen.
- Remote depots can be set to hold only chosen goods.
- **Ride along:** right-click a passing convoy wagon, train or ship to board it. Riders are set down safely when the trip ends.
- **Send settlers:** send any number from a chosen town (at least 4). Supplies scale with the party. Settlers sail from a port when their route crosses the sea.

### Military
- **Cavalry Brigade:** a fourth formation with hussars, cuirassiers, dragoons (mounted infantry who fight on foot) and horse artillery. It marches at twice the infantry's pace but has no wagon train. Heavy cavalry can be raised at last.
- **Horses eat fodder:** every horse of the cavalry, gun teams, staff and wagons eats hay, wheat, oats or barley. Without fodder, cavalry fights at half strength and cannot charge, the division crawls at 3 km/h, and ammunition comes up at half the rate.
- **Food for the troops:** divisions eat any food the towns stock, including all the period dishes, not only bread. Food is kept apart from ammunition, so an empty larder no longer stops cartridges coming up. Hungry troops lose men every few seconds, fight worse and lose heart.
- **Supply readout:** ammunition, food and fodder are shown in the division panel, its tooltip and the Divisions tab.
- **Supply wagons:** raising a formation without its wagons says what is missing and that the Armoury makes them.
- **Generals:**
  - raise them on the Army screen's new Generals tab, for 150 from the treasury;
  - name them yourself (a period name for your culture is offered) and rename them at any time;
  - each has one or two traits: Cavalry Leader, Logistician, Defensive, Aggressive or Inspiring;
  - they gain rank with battles, from Brigadier General to General;
  - one general leads a division and makes it fight and keep supplied better;
  - a general can be killed or captured when his division is destroyed.
- **Generals' skills:**
  - every general has four skills, Attack, Defence, Logistics and Manoeuvre, from level 1 to 5; a new general starts at 1 or 2 in each, and a trait gives a head start in its skill (Aggressive: Attack, Defensive: Defence, Logistician: Logistics, Cavalry Leader: Manoeuvre);
  - each level above 1 is worth about 4%: Attack hits harder when attacking, Defence holds better and digs in faster, Logistics uses less food, fodder and ammunition and reaches supplies further, Manoeuvre marches faster and keeps the men together under fire;
  - battle teaches the skills he used: attacking teaches Attack, holding teaches Defence, falling on a flank or chasing a beaten enemy teaches Manoeuvre, and marching (above all beyond the supply lines) teaches Logistics;
  - what a battle taught is counted when it is over, and a victory teaches more than a defeat; each level needs more experience than the last;
  - the Generals tab shows each skill with its progress to the next level (the Skills button).
- **Officer schools:**
  - a new **Military Academy** (military, from town tier) trains generals; the French Ecole Polytechnique does too;
  - send a general from his Skills page to study one skill: he leaves his division and army (they keep their orders), the course costs 100 a level from the treasury and takes 2 minutes a level (to level 3: 300 and 4 minutes);
  - he comes back one level better; the academy teaches up to level 4, and only battle brings level 5;
  - one student an academy at a time; you can recall him early, but the course and the fee are lost;
  - his log records it: "Promoted Attack to 3 after the battle at X", "Returned from the academy at Y: Logistics 3".
- **Generals can advise only:** choose "Advise only (you command)" from a general's menu on the Generals tab. He keeps his skill and trait bonuses but never acts on his own: you give every order to his army. It ends his current operation; his row shows "advising", and the map strip shows a "Command" button to hand him the army back. While advising he refuses Offensive and Defend operations (Halt and Return still work). Saved with the game.
- **Armies and operations:**
  - attach more divisions to a general's army on the Divisions tab;
  - give the army an operational order on the army map: Offensive (a town, an area or an enemy force), Defend, Halt or Return;
  - the general picks the targets, attacks with the whole army at good odds, waits for food, fodder and ammunition, and sends badly hurt divisions home to refit;
  - he reports each decision ("Attacking X at 3:2 odds", "Holding: food low", "Objective taken") on the map and in his log;
  - a direct order to one of his divisions takes it out of his hands.
- **Steam frigates:** a light, cheap warship for the naval dockyard (80 timber, 30 rope, 40 sailcloth, 10 cannon and one steam engine; 7 minutes). She is the fastest warship afloat and sees furthest, so she makes a good scout, raider and escort, and she keeps sailing (more slowly) when her coal runs out. She carries fewer guns and a lighter hull than a man-of-war, and she counts for extra in a blockade and in raiding.
- **Monitors:** a cheap, low armoured turret ship (160 steel, 20 timber, one engine and 2 cannon; 20 minutes). Her armour is nearly an ironclad's and she hits hard and is hard to see, but she is slow and built for coasts and rivers. Close to land she fights better and bombards troops on the shore better than any other ship. Far out at sea she makes half speed, burns twice the coal and her guns shoot worse.
- **Ships' names:** every warship has a name in her navy's style: HMS for the British and Swedes, USS for the Americans, SMS for the Germans and Austrians, Hr.Ms. for the Dutch, and plain names for the rest. No two ships in a navy share a name. Names show in the fleet tooltip on the map, on the Navy screen and on the ship's name tag. Rename a ship from the Navy screen (a fresh name in her navy's style is filled in for you). Ships in older saves are named when the world loads.
- **Admirals:**
  - raise them on the new **Navy** screen (the Navy button on the commander's map), for 200 from the treasury, up to 8 a nation; name them yourself and rename them at any time;
  - each has one or two traits: Gunnery Expert, Blockader, Raider, Cautious, Aggressive or Inspiring;
  - four naval skills from level 1 to 5, each level worth about 4%: Gunnery (his ships shoot better), Seamanship (faster, and fewer hits), Logistics (less coal, quicker repairs) and Blockade (a tighter blockade, more prizes taken);
  - they rank from Commodore to Admiral with battles; naval battles teach Gunnery and Seamanship (a victory more), long voyages teach Seamanship and Logistics, holding a blockade teaches Blockade;
  - he hoists his flag in a fleet's biggest ship (or one you choose), and more fleets can be attached to his command from the Navy screen's Fleets tab;
  - give him an operation on the map: Hunt (an area or an enemy fleet), Blockade (an enemy port), Escort (our shipping in an area), Bombard (a shore target), Halt or Return. He engages at good odds and keeps clear of stronger squadrons, sends damaged ships home to repair and fleets low on coal back to port, and reports each decision in his log and in a strip above the fleet panel;
  - a direct order to one of his fleets takes it out of his hands;
  - when his flagship sinks he may escape and shift his flag to another ship, be captured, or be killed.
- **Naval Academy:** a new military building that trains admirals like the Military Academy trains generals (100 a level, 2 minutes a level, up to level 4, one student at a time). It only teaches in a town with a port.
- Field guns no longer appear on top of cliffs when they catch up with their division, and gun crews can't haul a gun up a cliff.
- Field guns come ashore from the flatboats again: they ride on her deck instead of going over the bow into the sea, and a gun in shallow water is waded out up the beach (but still not up a cliff).

### Nations and the map
- **Claims tripled:** 1,200 chunks plus 6 per resident.
- **Nation names drawn HOI4-style:**
  - every separate piece of land, including overseas colonies, gets its own label;
  - each label is placed inside its land and stretched along it;
  - smaller labels give way to larger ones.
- **The Diplomacy screen** can filter between Players, Natives and All, and lists nations alphabetically.

### Culture buildings and landmarks
- **One building of its own for every culture**, on top of the normal list. Only towns of that culture see it in the build menu, and the server refuses it anywhere else. Each one is a little better than the ordinary building it replaces:
  - British **Textile Mill**: cotton, wool and flax into cloth, faster and with more cloth than a mill;
  - French **Ecole Polytechnique**: a school for 300 that also makes the town happier;
  - German **Krupp Steelworks**: steel on half the coke, gun barrels and rifled field guns;
  - Dutch **Trading House**: a market for 200 that also stores 20,000 goods;
  - Italian **Opera House**: leisure for 400 and a happier town;
  - Japanese **Silk Mill**: raw silk into fine silk cloth, a luxury;
  - Russian **Cossack Stanitsa**: barracks for 64 that breed cavalry remounts;
  - Swedish **Bruk Ironworks**: iron and steel smelted with charcoal alone, no coal or coke;
  - Ottoman **Hamam**: healthcare for 200 and a happier town;
  - South American **Estancia**: more beef and hides than a farm, charqui and remounts;
  - Chinese **Jiangnan Arsenal**: more rifles, gun parts, shells and field guns than an armoury;
  - Indian **Bazaar**: a market for 200 whose weavers make calico and silk luxuries;
  - American **Grain Elevator**: stores 40,000 goods and mills wheat and maize straight into bread, no firewood needed;
  - Austrian **Kaffeehaus**: leisure and some education for 120;
  - Spanish **Tobacco Factory**: more cigars, and faster, than a mill.
- **National landmarks:** each culture has one great building, from the White House to the Taj Mahal. A nation may raise one, in its capital, once the capital is a city. It is very expensive (brick, stone, glass, metal and luxuries). When it is finished everyone hears of it, and the whole nation gets its bonus while the building stands and its town is the nation's:
  - **White House** (American): +6 happiness in every town, +15% political power;
  - **Palace of Westminster** (British): +25% order in every town, laws cost 20% less political power;
  - **Arc de Triomphe** (French): +15% organisation and +5% drill for every division;
  - **Brandenburg Gate** (German): divisions train 25% faster;
  - **Royal Palace of Amsterdam** (Dutch): +15% treasury income, +10% leisure in every town;
  - **Galleria Vittorio Emanuele II** (Italian): +20% leisure and +20% luxuries in every town;
  - **Imperial Palace** (Japanese): factory lines retool 25% faster;
  - **Winter Palace** (Russian): towns grow a quarter larger before they expect services, soldiers' pay 20% lower;
  - **Stockholm Palace** (Swedish): +20% output from mines and timber camps;
  - **Dolmabahce Palace** (Ottoman): +30% order in subjects' towns, +10% in the nation's own;
  - **Casa Rosada** (South American): +20% output from farms and estancias;
  - **Temple of Heaven** (Chinese): towns grow 25% faster;
  - **Taj Mahal** (Indian): +4 happiness and +20% faith and leisure in every town;
  - **Schonbrunn Palace** (Austrian): +10% tribute, subjects' desire for independence rises 25% slower and falls 25% faster;
  - **Royal Palace of Madrid** (Spanish): settler convoys take 25% fewer supplies and travel 25% faster.
- If the capital moves, the landmark keeps working where it stands. If its town is lost, the bonus stops until the town is retaken. If it is pulled down, the nation may build another.
- The Laws screen and the Diplomacy screen show a nation's landmark.
- The culture buildings and landmarks now have their own generated models (see "Buildings redrawn" below). docs/CULTURE_BUILDINGS.md lists where to save a hand-built one to replace any of them.

### Buildings redrawn
Every culture's buildings were redrawn to read as that culture in the 1830s-1880s: period materials, roof forms, windows and ornament. Nothing left of the old WW2-era designs (Soviet red-star towers, 1930s blocks, Maghreb medina for the Ottomans). The building rules are unchanged; only the models are new. Each entry below can be undone on its own: "Code:" names the generator and the structure files it writes (under `src/main/resources/data/octocraft/structure/`). Regenerate with `python -E tools/gen_structures.py <filter>`.

**Shared machinery (affects every culture listed below)**
- **Civic street-front centrepieces.** Schools, clinics, police stations and canteens now carry the culture's centrepiece on the front: a stepped gable (Dutch, German), a classical pediment (French, Italian, Swedish, Austrian), a steep Gothic gable with a lancet (British), a columned portico with a pediment (Russian, American), a bell gable with a hanging bell (espadana: Spanish, South American), a raised parapet with chhatris (Indian), a small front gable (Japanese). Chinese civic buildings keep their plain Qing halls.
  Code: tools/civic.py `frontispiece()`, `CIVIC_FRONT`, `detached(centre=...)`, `steep_gable_z()`; structure/<culture>/{school,clinic,police_station,canteen}.nbt.
- **Civic roof forms and colours per culture** (`CIVIC_TOP`, `CIVIC_COLOUR`, `CIVIC_FEAT`). Changes: French mansard on cut stone, German brick with round-arched windows under slate, British brick with Gothic touches under slate, Russian yellow stucco under a green iron hip roof, Swedish Gustavian pale yellow with white corners, Ottoman timber konak, American brick under slate with a white portico, Japanese hipped roof. Previously most were flat-roofed boxes.
  Code: tools/civic.py; structure/<culture>/{school,clinic,police_station,canteen,pub}.nbt.
- **Pubs per culture**: a Victorian public house with a green glazed-tile ground floor (British), a half-timbered Gasthaus (German), a brown cafe under a neck gable (Dutch), a cafe under a mansard (French), a log traktir (Russian), a falu-red krog (Swedish), a konak kahvehane (Ottoman), a clapboard saloon with a front gable (American), a whitewashed taberna (Spanish), a pulperia with a timber balcony (South American), an osteria with a vine pergola (Italian), a yellow Gasthaus with green shutters (Austrian).
  Code: tools/civic.py `PUB`, `pub()`; structure/<culture>/pub.nbt.
- **Gothic Revival churches** with a steep roof twice the old pitch, buttresses, pointed lancet heads and a stained east window: British (grey ragstone, slate spire), Dutch (brick, slate spire), French (cut stone), German (brick under slate, after Schinkel's Friedrichswerder).
  Code: tools/civic.py `church()` (`gothic=True` in `CHURCH`); structure/{british,dutch,french,german}/church.nbt.
- **Market halls per culture**: cast-iron piers with glazed gables (French, British, American), brick piers (Dutch), timber (German, Swedish), stone loggias (Italian, Spanish, Ottoman, Austrian, Russian).
  Code: tools/civic.py `MARKET`, `market()`; structure/<culture>/market.nbt.
- **Style kits re-dated** to the period: the Ottoman kit is now an Istanbul konak (stone below, painted timber above, red tile roofs), the Russian kit is Imperial Empire style under green iron roofs, the American kit loses its teal and violet planks, and the German kit gains brick.
  Code: tools/kits.py `KITS`; also a new `cumba` feature (an Ottoman bay window on brackets) in `townhouse()`.

**Per culture**
- **Dutch:** stepped centre gables on brick civic buildings, a neck-gabled brown cafe, a brick Gothic church with buttresses and a slate spire, brick-pier market. The canal-house rows are unchanged.
  Code: tools/civic.py (`CIVIC_FRONT["dutch"]`, `PUB`, `CHURCH`); structure/dutch/{school,clinic,police_station,canteen,pub,church,market}.nbt.
- **French:** housing_0 is now a row of Haussmann immeubles (1853-70): five floors of cut limestone, a rusticated shop storey, continuous iron balconies on the second and fifth floors, zinc mansards. housing_1 gains a narrow mansard house. The mairie is in cut stone under a mansard. Civic buildings are stone under a mansard with a pediment. The church is stone Gothic Revival.
  Code: tools/bld_europe.py `HOUSING["french"]`; tools/civic.py `HALL["french"]`; structure/french/{housing_0,housing_1,town_hall,school,clinic,police_station,canteen,pub,church,market}.nbt.
- **German:** civic buildings are now in the Rundbogenstil: brick, round-arched windows, sandstone bands, a stepped gable, slate roofs. The pub is a half-timbered Gasthaus with its gable to the street. The church is a brick Gothic Revival church under slate (it used to be white with a Bavarian onion). The half-timbered and Gruenderzeit housing is unchanged.
  Code: tools/civic.py (`CIVIC_FEAT`, `CIVIC_FRONT`, `PUB`, `CHURCH["german"]`), tools/kits.py (brick wall); structure/german/{school,clinic,police_station,canteen,pub,church,market}.nbt.
- **Italian:** housing_2 is now a Bologna and Padua portici street: sienna, ochre and salmon houses over a continuous stone arcade, with arched windows. It replaces the Greek island village. The pub is an osteria with a vine pergola. Civic buildings are ochre with a pediment.
  Code: tools/bld_europe.py `HOUSING["italian"][2]`; tools/civic.py; structure/italian/{housing_2,school,clinic,police_station,canteen,pub,market}.nbt.
- **British:** civic buildings are Victorian Gothic Revival brick with a steep pointed gable, a lancet, slate roofs and chimneys (they used to be flat-roofed). The pub is a public house with a green glazed-tile ground floor. The town hall's clock tower has a slate spire instead of a dome. The church is Gothic Revival. The terraces are unchanged.
  Code: tools/civic.py (`CIVIC_FRONT["british"]`, `PUB`, `TOWER_CAP`, `CHURCH`); structure/british/{town_hall,school,clinic,police_station,canteen,pub,church,market}.nbt.
- **Russian:** the Soviet red-star town hall is gone. The city duma is now an Empire-style building: yellow stucco, a white four-column portico with a pediment, a green iron roof with a belvedere, imperial black-yellow flags. Civic buildings follow the same Empire style with a portico. The pub is a log traktir with carved window frames. The kit's default roof is green-painted iron. The izbas, the merchant house and the Orthodox church are unchanged.
  Code: tools/civic.py `HALL["russian"]`, `CIVIC_*`, `PUB`; tools/kits.py; tools/bld_europe.py (`STALINKA` renamed `EMPIRE`); structure/russian/{town_hall,school,clinic,police_station,canteen,pub,market}.nbt.
- **Swedish:** civic buildings are Gustavian, in pale yellow render with white corner pilasters, hipped roofs and a small pediment. The pub is a falu-red krog. Housing is unchanged.
  Code: tools/civic.py; tools/kits.py (`gustav` wall); structure/swedish/{school,clinic,police_station,canteen,pub,market}.nbt.
- **Ottoman:** fully redrawn, from a Maghreb medina to Tanzimat-era Istanbul and Anatolia.
  - Housing: housing_0 is Istanbul wooden konaks in oxblood, ochre and cream on stone ground floors, with jettied upper floors and cumba bay windows under hipped red-tile roofs. housing_1 is Safranbolu and Bursa whitewashed timber-framed houses. housing_2 is an arasta (market street) with shops below and timber rooms above.
  - Civic buildings: timber konaks.
  - Town hall: a hukumet konagi with a cumba and a stone saat kulesi (clock tower) under a lead cap.
  - The "church" is now a proper Ottoman mosque. It has a stone prayer hall under a big lead dome on a windowed drum, corner domes, a domed portico on columns, two pencil minarets with balconies and lead cones, and a sadirvan fountain. Inside are carpets, a mihrab and a minbar.
  - Footprint change: the mosque is 21x24 (the old mosque was 13x23).
  Code: tools/bld_europe.py `HOUSING["ottoman"]`, `KONAK`, `HIMIS`; tools/civic.py `ottoman_mosque()`, `minaret()`, `round_dome()`, `HALL["ottoman"]`, `TOWER_CAP` "lead"; tools/kits.py `NORTH_AFRICAN` (the Ottoman kit); structure/ottoman/*.nbt.
- **Spanish:** civic buildings are whitewashed under low tiles with an espadana (a bell gable with its bell). The pub is a whitewashed taberna with rejas. Housing is unchanged.
  Code: tools/civic.py (`frontispiece` "espadana", `PUB`); structure/spanish/{school,clinic,police_station,canteen,pub,market}.nbt.
- **South American:** civic buildings are whitewashed colonial with an espadana and timber balconies. The pub is a pulperia. Housing and the twin-towered Baroque church are unchanged.
  Code: tools/civic.py; structure/south_american/{school,clinic,police_station,canteen,pub}.nbt.
- **Austrian:** civic buildings are Biedermeier, Schoenbrunn-yellow under hipped roofs with a pediment. The pub is a yellow Gasthaus with green shutters. Housing, the baroque town hall and the onion-domed church are unchanged.
  Code: tools/civic.py; structure/austrian/{school,clinic,police_station,canteen,pub,market}.nbt.
- **American:** civic buildings are Greek Revival brick with a white four-column portico and pediment under slate (they used to be flat-roofed). The pub is a clapboard saloon with a front gable and a canopy. Housing, the town hall and the church are unchanged.
  Code: tools/civic.py (`CIVIC_FRONT["american"]`, `CIVIC_FEAT`, `PUB`); tools/kits.py (wall colours); structure/american/{school,clinic,police_station,canteen,pub,market}.nbt.
- **Japanese:** civic buildings have hipped kawara roofs with a small front gable over the entrance, after the Meiji giyofu schools. Housing, the town hall and the temple are unchanged.
  Code: tools/civic.py (`CIVIC_TOP["japanese"]`, `CIVIC_FRONT`); structure/japanese/{school,clinic,police_station,canteen,pub}.nbt.
- **Indian:** civic buildings gain a Rajput roofline: a raised, crenellated centre parapet with a chhatri over the door and chhatris on the corners. The havelis, bazaar houses, village, temple and town hall are unchanged.
  Code: tools/civic.py (`frontispiece` "chhatri", which uses tools/bld_indian.py `chhatri()`); structure/indian/{school,clinic,police_station,canteen,pub}.nbt.
- **Chinese:** unchanged. The courtyard houses, Huizhou houses, shophouses, yamen, temple and pagoda already followed Qing models.

**Industry, infrastructure and military (shared by all cultures)**
- **Railway station**, rewritten. It now has a brick head house with stone quoins, round-arched windows and a hipped slate roof, a clock turret, and a cast-iron and glass arched train shed over the platform. Footprint change: 28x14 becomes 28x16, and the height grows from 11 to 22.
  Code: tools/bld_infra.py `railway_station()`; structure/infra/railway_station.nbt.
- **Iron foundry**, rewritten: a brick casting hall under slate, a round cupola furnace with a charging stage, and a tall chimney. Footprint change: 13x11 becomes 15x11.
  Code: tools/bld_industry.py `iron_foundry()`; structure/industry/iron_foundry.nbt.
- **Steelworks**, rewritten as a Bessemer works: a masonry blast furnace, hot-blast stoves, a converter shed and a stack.
  Code: tools/bld_resources.py `steelworks()`; structure/resources/steelworks.nbt.
- **Glassworks**: a round brick glass cone.
  Code: tools/bld_industry.py `glassworks()`; structure/industry/glassworks.nbt.
- **Supply depot**: a brick store under slate with an arched cart door and a hoist.
  Code: tools/bld_industry.py `supply_depot()`; structure/industry/supply_depot.nbt.
- **Every brick industrial hall** (warehouse, clothing factory, brickworks, sawmill and others) now has a slate roof and stone window heads.
  Code: tools/bld_industry.py `hall()`; structure/industry/*.nbt, infra/*.nbt, military/*.nbt, resources/*.nbt, food/livestock_farm.nbt.
- **Port**: a harbour office under a hipped slate roof, a timber quay crane in place of the iron one, and a warehouse hoist. The water and piers are unchanged.
  Code: tools/bld_infra.py `port()`; structure/infra/port.nbt.
- **Naval dockyard**: timber masting sheers replace the hammerhead crane, and the slip is now granite.
  Code: tools/bld_infra.py `naval_dockyard()`; structure/infra/naval_dockyard.nbt.
- **Textile mill (works)**: a stair tower with a slate pyramid roof, an engine house and a tall chimney.
  Code: tools/bld_works.py `textile_mill()`; structure/works/textile_mill.nbt.
- **Barracks**: a pedimented centre bay with a clock, a stone guardhouse, and a walled parade ground. The large barracks gets slate roofs and clock gables.
  Code: tools/bld_military.py `barracks()`, `large_barracks()`, `_frontispiece()`, `_sentry_box()`; structure/military/{barracks,large_barracks}.nbt.

**Culture buildings (each used to be a stand-in borrowed from another building)**
- British **Textile Mill**: a Lancashire cotton mill of five red-brick storeys with a stair tower, engine house, boiler house and round chimney.
  Code: tools/bld_culture.py `textile_mill()`; structure/british/textile_mill.nbt (32x22).
- French **Ecole Polytechnique**: a limestone college around a cour d'honneur, under a mansard, with a pedimented front, a clock and railings.
  Code: tools/bld_culture.py `ecole_polytechnique()`; structure/french/ecole_polytechnique.nbt (27x23).
- German **Krupp Steelworks**: a brick crucible hall with round-arched windows, a Bessemer shed, a hammer house, five chimneys, a works railway and Krupp's half-timbered Stammhaus.
  Code: tools/bld_culture.py `krupp_steelworks()`; structure/german/krupp_steelworks.nbt (32x24).
- Dutch **Trading House**: three Amsterdam warehouses with step and neck gables, loading doors, hoist beams and a quay.
  Code: tools/bld_culture.py `trading_house()`; structure/dutch/trading_house.nbt (19x16).
- Italian **Opera House**: after La Scala, with a rusticated carriage portico, a terrace, a pediment and a stage house. Inside are a horseshoe of three box tiers, a stage and stalls.
  Code: tools/bld_culture.py `opera_house()`; structure/italian/opera_house.nbt (23x26).
- Japanese **Silk Mill**: after Tomioka, a brick-in-timber-frame cocoon warehouse under kawara tiles, a reeling hall and a chimney.
  Code: tools/bld_culture.py `silk_mill()`; structure/japanese/silk_mill.nbt (32x22).
- Russian **Cossack Stanitsa**: a fenced compound with a kuren, whitewashed thatched khaty, stables, a corral and a log watchtower.
  Code: tools/bld_culture.py `cossack_stanitsa()`, `kuren()`, `khata()`; structure/russian/cossack_stanitsa.nbt (30x28).
- Swedish **Bruk Ironworks**: a stone blast furnace, a falu-red hammer forge with a waterwheel, workers' cottages, a yellow manor and a charcoal stack.
  Code: tools/bld_culture.py `bruk_ironworks()`, `falu_house()`; structure/swedish/bruk_ironworks.nbt (32x26).
- Ottoman **Hamam**: a double-domed bath in banded stone and brick. The hot-room dome is studded with glass, and the domed entrance hall has a fountain.
  Code: tools/bld_culture.py `hamam()`; structure/ottoman/hamam.nbt (21x22).
- South American **Estancia**: a whitewashed casco with a gallery under a tile roof, a mirador, a shearing shed, corrals, an ombu tree and an aljibe.
  Code: tools/bld_culture.py `estancia()`; structure/south_american/estancia.nbt (32x28).
- Chinese **Jiangnan Arsenal**: grey-brick Western-style workshop halls behind a Chinese gatehouse, with an engine house and chimney and a boundary wall.
  Code: tools/bld_culture.py `jiangnan_arsenal()`; structure/chinese/jiangnan_arsenal.nbt (32x26).
- American **Grain Elevator**: an 1870s timber elevator with a headhouse and cupola, a wagon shed and a rail siding.
  Code: tools/bld_culture.py `grain_elevator()`; structure/american/grain_elevator.nbt (22x20).
- Austrian **Kaffeehaus**: a Biedermeier block with a cafe ground floor, marble tables, bentwood chairs, a billiard table and a Schanigarten.
  Code: tools/bld_culture.py `kaffeehaus()`; structure/austrian/kaffeehaus.nbt (15x16).
- Spanish **Tobacco Factory**: after the Real Fabrica de Tabacos in Seville, a long stone block with a baroque portal, corner pavilions and arcaded patios.
  Code: tools/bld_culture.py `tobacco_factory()`; structure/spanish/tobacco_factory.nbt (32x22).
- JSON change: each of these 14 town_building JSONs (`textile_mill`, `ecole_polytechnique`, `krupp_steelworks`, `trading_house`, `opera_house`, `silk_mill`, `cossack_stanitsa`, `bruk_ironworks`, `hamam`, `estancia`, `jiangnan_arsenal`, `grain_elevator`, `kaffeehaus`, `tobacco_factory`) now points its `"structures"` entry at `octocraft:<culture>/<id>` instead of the stand-in. Footprints are larger than the stand-ins, up to 32x28.

**National landmarks (each used to be its culture's town hall, except the Taj Mahal)**
- **White House** (American): a white two-storey block with pedimented windows, a balustrade, a low hip roof, the bowed Ionic south portico and the pedimented north portico.
  Code: tools/bld_landmarks.py `white_house()`; structure/american/white_house.nbt (39x32).
- **Palace of Westminster** (British): a buff Perpendicular Gothic front with buttresses, tall pointed windows, pinnacles and a slate roof. It has the Victoria Tower with the Sovereign's Entrance, the clock tower (Big Ben) with four gilded clock faces and an iron spire, the Central Tower spire and a river terrace.
  Code: tools/bld_landmarks.py `palace_of_westminster()`; structure/british/palace_of_westminster.nbt (47x22).
- **Arc de Triomphe** (French): a walkable great arch and side arches, four sculpture groups, reliefs, a frieze and an attic storey with shields.
  Code: tools/bld_landmarks.py `arc_de_triomphe()`; structure/french/arc_de_triomphe.nbt (27x15).
- **Brandenburg Gate** (German): twelve sandstone Doric columns forming five passages (the middle one wider), a frieze, the attic, a copper quadriga and the two guardhouses.
  Code: tools/bld_landmarks.py `brandenburg_gate()`; structure/german/brandenburg_gate.nbt (39x11).
- **Royal Palace of Amsterdam** (Dutch): a four-storey sandstone block with two orders of pilasters, a projecting centre with a carved pediment, seven small doors, and a copper-domed cupola with a gilded ship weathervane.
  Code: tools/bld_landmarks.py `royal_palace_amsterdam()`; structure/dutch/royal_palace_amsterdam.nbt (41x24).
- **Galleria Vittorio Emanuele II** (Italian): a cruciform arcade with glass vaults on iron ribs, a central glass dome, shopfronts, a mosaic floor and a triumphal entrance arch.
  Code: tools/bld_landmarks.py `galleria_vittorio_emanuele()`; structure/italian/galleria_vittorio_emanuele.nbt (39x37).
- **Imperial Palace** (Japanese): the Kyoto Gosho. Its Shishinden throne hall stands on a raised floor with a veranda and stair, under a cypress-bark hip-and-gable roof. It also has a white gravel court with the cherry and mandarin trees, tiled earthen walls and the Kenreimon gate.
  Code: tools/bld_landmarks.py `imperial_palace()`; structure/japanese/imperial_palace.nbt (37x37). Its JSON description now says Kyoto, not Tokyo.
- **Winter Palace** (Russian): a sea-green baroque front with two tiers of white columns (gilded upper capitals), three gate arches, statues along the roof balustrade, and the Alexander Column beside it.
  Code: tools/bld_landmarks.py `winter_palace()`; structure/russian/winter_palace.nbt (47x27).
- **Stockholm Palace** (Swedish): Tessin's palace, four ochre wings round a court on a rusticated ground floor, with a roof balustrade, a columned south centre and the gate into the court.
  Code: tools/bld_landmarks.py `stockholm_palace()`; structure/swedish/stockholm_palace.nbt (43x37).
- **Dolmabahce Palace** (Ottoman): a long white marble waterfront, a taller Ceremonial Hall with columns and a shallow dome, a quay with an iron railing and two sea gates.
  Code: tools/bld_landmarks.py `dolmabahce_palace()`; structure/ottoman/dolmabahce_palace.nbt (49x27).
- **Casa Rosada** (South American): a pink Italianate front with an iron balcony, taller corner pavilions under slate, and the great central arch with the flag.
  Code: tools/bld_landmarks.py `casa_rosada()`; structure/south_american/casa_rosada.nbt (47x20).
- **Temple of Heaven** (Chinese): the Hall of Prayer for Good Harvests. It is a round red hall under three tiers of blue roof with a gold finial, on a three-tier white marble terrace with balustrades and stairs on all four sides.
  Code: tools/bld_landmarks.py `temple_of_heaven()`; structure/chinese/temple_of_heaven.nbt (35x35).
- **Schonbrunn Palace** (Austrian): a long Schonbrunn-yellow front with white trim and green shutters, giant columns on the centre, and the double outside stair over a carriage arch.
  Code: tools/bld_landmarks.py `schonbrunn_palace()`; structure/austrian/schonbrunn_palace.nbt (49x26).
- **Royal Palace of Madrid** (Spanish): a square palace round a court, with a grey granite base and white stone above, giant columns, a balustrade with statues of the kings, and the clock and bells over the Plaza de la Armeria.
  Code: tools/bld_landmarks.py `royal_palace_madrid()`; structure/spanish/royal_palace_madrid.nbt (43x39).
- **Taj Mahal** (Indian), redrawn: a marble plinth, a tomb with chamfered corners and a great arched pishtaq on each face, four chhatris round an onion dome on a drum, four minarets, and a charbagh garden with a water channel and cypresses. It overrides the old `tools/bld_indian.py` `taj_mahal()`, which is kept but no longer used.
  Code: tools/bld_landmarks.py `taj_mahal()`; structure/indian/taj_mahal.nbt (39x45).
- JSON change: the town_building JSONs of these 14 landmarks (all but the Taj Mahal, which already had its own) now point their `"structures"` entry at `octocraft:<culture>/<id>` instead of the culture's town hall. Footprints are much larger than a town hall (up to 49x39).
- docs/CULTURE_BUILDINGS.md: the "Stand-in" column is now "Model" and names each generator function. It also explains how to keep a hand-built replacement from being overwritten.

### Diplomacy
- **Subjects look like subjects on the map**, not allies:
  - their land is drawn in their overlord's colour, in stripes;
  - in diplomacy mode, your subjects share your colour and your overlord has its own;
  - labels read "X (subject of Y)" where there is room.
- **"Become our subject" peace term:** a peace offer can make the enemy your subject. You are allied from then on.
- **Tribute:** set your subject's tribute in the Diplomacy screen:
  - a share of its production (1–25% of the day before), or a fixed list of goods per day;
  - the goods really travel: the subject's own wagons, trains or ships carry them from its best town to your nearest;
  - the subject can't remove the tribute line. It ends with independence or release;
  - shortfalls are recorded and raise the subject's desire for independence.
- **Native peoples answer you:**
  - **Peace:** they accept after the war has gone on a while (15 minutes), after losing a village to you, or after gifts. Peace halves their grievance and starts a truce in which they won't go to war over land;
  - **Trade agreements:** they accept if they bear you no ill will and you haven't pressed on their land lately;
  - **Gifts:** send money or goods to raise goodwill and ease their grievance;
  - **Captives:** some peoples sell captives to nations that keep slaves (see Slavery below);
  - every answer comes with its reason, shown in the Diplomacy screen.

### Natives: the barbarians
- **More native peoples:** 723 peoples in 1,750 villages, across the Americas, India, Africa, the Middle East, Asia, Siberia, Australia and the Pacific. Europe has none.
- **Native states:** the Indian princely states, the Islamic emirates and sultanates, Qing provinces and Korea, the Japanese domains and the indigenous towns of Latin America now build real towns in the Indian, Ottoman, Chinese, Japanese and South American styles.
  - Villages come as hamlets, towns and cities. Towns have a market; cities also have a temple or mosque.
  - **India is crowded:** 220 villages in 50 states, from Peshawar to Ceylon and from Sindh to Assam.
  - **The Taj Mahal** stands at Agra, the Temple of Heaven at Peking and the Imperial Palace at Kyoto. Natives get no bonus from them. Conquer the town and take over its council house, and the landmark is yours (if your nation has none yet).
  - **Bazaars** stand in the great trading cities (Delhi, Lahore, Lucknow, Calcutta, Bombay, Hyderabad and others). Weavers' works stand where the cloth was made: Dacca, Surat, Ahmedabad, Benares, Murshidabad, Srinagar.
  - A conquered village keeps all its buildings.
- **Native states keep their own style:** a native state's towns (Agra, for example) are no longer rebuilt as huts in the people's tribal style; they stay in the Indian, Ottoman, Chinese, Japanese or South American style they were founded in.
- **New native architecture:** Sahel mud-brick towns with the great mud mosque; Ethiopian round houses and round churches; Persian courtyard houses with wind towers and blue-domed mosques; South-East Asian stilt houses and wats; West African compounds and shrine houses. Each has its own clothing.
- **Villages are built only when a player comes near**, one a round, so a world with 1,750 villages stays fast.
- **Spears and bows only, no firearms.**
  - Spearmen charge, and do double damage against cavalry.
  - In the army map's battles, native melee units do double damage against cavalry but only about a third against infantry with firearms.
- **Homelands:** each village holds a circle of land (25–180 km) that shows on the map. Settling or claiming there leads to war in about 10 minutes.
- **Conquest:**
  - be at war with the people;
  - kill the village's warriors;
  - hold the village for 2 minutes with a division or armed players.
  - Its land becomes yours and does not count against your claim limit.
  - A people whose last village falls is gone.
- **India** is no longer a playable culture; its peoples are natives now. Old Indian nations load as British, Gurkha companies load as grenadiers, and old Indian towns keep their buildings.
- **Slavery:** if your nation holds slaves, villagers from conquered villages become captives and bonded workers. Bonded workers work only on plantations and in mines.
- **The trade in people:** bonded workers can be bought, sold and moved, as they were in the period.
  - **Between nations:** offer bonded workers from one of your towns for money and/or goods in the Diplomacy screen. Both nations must keep the slavery law, be at peace and have an embassy; a nation that has abolished slavery never trades. At most 200 people an offer.
  - The price is paid when the buyer accepts: money from treasury to treasury, goods from the buyer's town to the seller's. The people then travel like settlers (overland, or by ship from a port) to the buyer's nearest town and work there as bonded workers.
  - **Within your nation:** "Move bonded" in the Towns screen takes bonded workers from one of your towns to another.
  - **From native peoples:** the Asante, Dahomey (Fon), Oyo (Yoruba), the Igbo, Kongo, the Wolof and Bambara states, the Ovimbundu, the Yao and the Sakalava sell captives to nations that keep slaves. 30 money a head, 5 more for every earlier purchase; goods count toward the price. Not at war with them or while they bear you ill will. Each purchase raises their goodwill a little.
  - **Abolition** frees everyone still on the way: they become free citizens in the abolishing nation's nearest town. Nothing paid is refunded.
  - A nation that has bought or sold people counts as slaveholding for the war on slavery until it abolishes. The Diplomacy screen shows each nation's trade in people.

### Resources
- **The map is redone for 1850–1880:**
  - 20th-century finds are removed (Pilbara, Kursk, Chuquicamata and others);
  - fields found between 1850 and 1900 show their year;
  - names are those of the period;
  - the period's leading fields are the richest.
- **Playable iron and coal:** nearly every populated part of Europe and North America has both within about 300 km, mostly from real small workings. Peat stands in for coal where none existed.
- **Low-grade deposits** of strategic resources are spread across every continent. A deposit's richness now fades smoothly from its centre to its edge.

### Interface
- **Drop-down lists** replace buttons that cycled through options: the map mode, road and rail types, a nation's culture, a division's general, the barracks town, the call-to-arms enemy, and a fleet's priority, rounds, spread and army group on the commander's map. Long lists have a search line: type to narrow them, then press Enter.
- **Filter, sort and search** on the long lists:
  - towns: by level or short of people; by name, people, level or distance;
  - divisions: by status, supplies, general or formation; by strength or supplies;
  - generals;
  - supply lines: by kind or not delivering; by town;
  - the Diplomacy nation list: players, natives, at war, allies or embassies; by name, war or size.
- **Right-click menus:**
  - on list rows: towns, divisions, generals, supply lines, and nations in Diplomacy;
  - on a division on the commander's map;
  - on a building in the town view: inspect, rename, pause, remove;
  - on the strategic view and the world map: the town there, the nation whose land it is (war, peace, alliance, Diplomacy, mark land for a deal), and the spot. Greyed entries say why.
- **Tooltips** on numbers and buttons: the town view's top bar, the nation panel, the treasury, political power, stability, settlers, supply line statuses and fleets.
- **Fewer clicks:**
  - Enter confirms and Esc cancels in dialogs;
  - double-click a row to open it (a town, a division on the map, a general's log, a supply line into the form);
  - screens remember their tab, filter and sort for the session.
- **"Find" in the town view** (or the F key) lists every building by name, so you can pick one to place.
- Screens narrow to fit small windows and large GUI scales.

### Seasons and weather
- **A calendar.** The game starts on 1 March 1836. A year lasts 24 days: two days a month, six days a season. The date and the season are shown on the strategic map, at the bottom of the world map and in the town view's top bar. Hover over the date to see the climate and the weather where you are.
- **Weather is now local.** It can rain in London while Paris is dry. Rain areas a few hundred blocks wide drift across the map, form and break up. How often it rains depends on the climate and the time of year:
  - Europe, North America and northern Asia have all four seasons, with snow in winter. Moscow is snowbound all winter. London only gets snow in a cold spell.
  - The Mediterranean has dry, brown summers and wet winters.
  - India and South-East Asia get the monsoon: heavy rain from June to September, then months of dry weather.
  - The savanna has a wet season and a dry season. The rainforest is wet all year. Deserts almost never see rain.
  - Africa, India's plains and the tropics never get snow. High mountains (the Alps, the Himalaya, the Andes) are cold for their latitude, and their peaks keep their snow.
  - The southern hemisphere has its summer in December and its winter in July.
  - Thunderstorms come mostly with tropical rains and continental summers.
- **Snow and ice come and go.** Snow settles and ponds freeze in winter, where the climate has a winter. They melt again in spring.
- **Autumn colours.** Leaves turn gold, orange and red in temperate woods in autumn. Grass browns in dry seasons and Mediterranean summers, and turns a lush green in the wet season. This can be switched off in the client config (`seasons.tint`).
- **/weather still works.** It sets the weather for the whole world for the command's duration. After that, the local weather returns.
- **Looks only.** Seasons don't change farming, food, armies, supply or towns.
- Config: `seasons.enabled` and `seasons.year_days` (common), `seasons.tint` (client).

### Map scale (for the 1:500 map)
- The map's scale and projection are now set in one place (`MapScale`).
- The 1:500 Earth map is measured from island centres worldwide: 73,728 blocks round the equator.
- All map tools work at 1:500.
- The 1:500 world itself is still being converted to 1.21.1; see docs/SESSION_NOTES_0.3.md.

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
- **Armies and operations:**
  - attach more divisions to a general's army on the Divisions tab;
  - give the army an operational order on the army map: Offensive (a town, an area or an enemy force), Defend, Halt or Return;
  - the general picks the targets, attacks with the whole army at good odds, waits for food, fodder and ammunition, and sends badly hurt divisions home to refit;
  - he reports each decision ("Attacking X at 3:2 odds", "Holding: food low", "Objective taken") on the map and in his log;
  - a direct order to one of his divisions takes it out of his hands.
- Field guns no longer appear on top of cliffs when they catch up with their division, and gun crews can't haul a gun up a cliff.

### Nations and the map
- **Claims tripled:** 1,200 chunks plus 6 per resident.
- **Nation names drawn HOI4-style:**
  - every separate piece of land, including overseas colonies, gets its own label;
  - each label is placed inside its land and stretched along it;
  - smaller labels give way to larger ones.
- **The Diplomacy screen** can filter between Players, Natives and All, and lists nations alphabetically.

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
  - every answer comes with its reason, shown in the Diplomacy screen.

### Natives: the barbarians
- **More native peoples:** 316 peoples in 464 villages, across the Americas, India, Africa, Asia, Siberia, Australia and the Pacific.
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
- **Slavery:** if your nation holds slaves, villagers from conquered villages become captives and bonded workers. Bonded workers work only on plantations and in mines. People are never traded.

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

### Map scale (for the 1:500 map)
- The map's scale and projection are now set in one place (`MapScale`).
- The 1:500 Earth map is measured from island centres worldwide: 73,728 blocks round the equator.
- All map tools work at 1:500.
- The 1:500 world itself is still being converted to 1.21.1; see docs/SESSION_NOTES_0.3.md.

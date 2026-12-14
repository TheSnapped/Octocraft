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
- **Naval battles (ship by ship):** when enemy fleets meet, they now fight a real-time battle in which every ship sails, turns and fires on her own. You can take command of any of your ships on the commander's map; ships you leave alone are fought by their admiral or captains. A battle starts when hostile fleets come within 80 blocks, as before, and other friendly Strike, Escort and Patrol fleets within 120 blocks join it. Ships move at 6× their map speed, so a battle takes about 2 to 5 minutes. It ends when one side has no ship left fighting (all sunk, struck, or escaped more than 170 blocks from any enemy), or after 30 s with no enemy within 120 blocks. Afterwards the beaten fleet goes home if it has a home port. The full guide is in docs/NAVAL_TACTICS.md. Code: war/navy/NavalBattle.java (the battle), NavalBattles.java (starting, joining, ending, effects, sync, orders), NavalTactics.java (every number), Fleets.java.
- **Fleet battles before and now:** before, two fleets in range traded one abstract "round" of fire a second. Each ship's gun weight (scaled by its damage) hit a random enemy ship chosen by how visible it was, armour was a simple penetration ratio, and there was no position, heading, wind, crew, morale, boarding or capture. Ships were only sunk. Now the tactical battle above replaces that completely (the old `Fleets.round/visibility/pick` are gone). Fleets still meet, see each other and choose to fight under the same rules (80 blocks, aggressive missions, sighting). Admiral bonuses still count but act per ship (see below). Ships can now also strike, be captured and change fleets, and they come out with lost crew and torn sails as well as hull damage. Code: war/navy/Fleets.java (`battles()` calls `NavalBattles.engage`), NavalBattles.java.
- **Give battle:** in the fleet menu (right-click a fleet), "Give battle…" lets you then click an enemy fleet within 160 blocks that your fleet can see, to fight it even on a peaceful mission. Right-click or Esc cancels. Code: war/navy/Fleets.java (`Op.ENGAGE`, `giveBattle`, `GIVE_BATTLE`), client/army/NavyMapUi.java.
- **Wind:** the wind blows from a direction with a strength from calm to gale, and it changes with place and time. The trade winds blow from the east near the equator, the westerlies blow in the middle latitudes, and the wind swings ±60° from these and freshens in rain and storms. Ships under sail use points of sail: no way at all within 50° of the wind (in irons), about 45% speed at 55°, 72% at 70°, 92% on a beam reach, 100% on a broad reach (125°) and 78% running dead before it. Calm halves their speed, and in a gale they reef. A sailing ship ordered upwind beats there by tacking and wearing. Each Seamanship level above 1 lets an admiral's ships point 3° higher. The wind is shown at the top right of the navy layer (an arrow, "from SW", and its force), taken from your battle or from the centre of the view. Code: war/navy/NavalWind.java (the wind field; `NavalWind.FIXED` for tests), NavalTactics.java (`IRONS`, `POINTING`, `POINTS_OF_SAIL`, `windSpeed`), client/army/NavyBattleUi.java (the compass).
- **Steam in battle:** ironclads and monitors steam, ignoring the wind. Full ahead burns coal 1.6× as fast, and half ahead gives 60% speed. Steam frigates and steam clippers carry both: by default they use whichever is faster (steam into the wind, sail on a good point of sail), or you can choose "Sail only" (saves coal) or "Steam only". Out of coal, they sail on. Keys: E cycles sail+steam, sail only and steam only; Z toggles full and half ahead. Code: war/navy/NavalBattle.java (`maxSpeed`, `sailSpeed`, `Propulsion`), NavalTactics.java (`HALF_AHEAD`, `FULL_BURN`), Fleets.java (`steam()`: a fleet in battle burns only its idle steam there).
- **Broadsides, chasers and turrets:** guns fire only into their arc. Broadsides cover 45–135° each side, bow chasers ±30° ahead and stern chasers 30° each side of dead astern. An ironclad's turrets fire 25–160° either side, and a monitor's turret everywhere but 12° fore and aft. Each battery reloads on its own: a man-of-war broadside takes 10 s, a frigate's 9 s, an ironclad's turrets 16 s, a monitor's 16 s and chasers 6–8 s. Reloads slow down as crew falls (down to 35% speed). Changing shot draws the charges and reloads the guns. A friendly ship within 4 blocks of the line of fire masks it. Shot reaches 75 blocks (round), and hit chances fall off with range, with a smaller target, with a short-handed crew and from leeward. Code: war/navy/NavalTactics.java (`Battery`, `battery()`, `inArc`, `LONG_RANGE`, `ACCURACY`, `RANGE_FALLOFF`, `CREW_RELOAD_FLOOR`), NavalBattle.java (`bears`, `masked`, `fire`, `hitShare`).
- **Raking and crossing the T:** shot fired along an enemy's length (within 25° of her bow or stern) rakes her. It does 1.5× hull, 2.5× crew and 2× gun damage, plus 1.25× more from astern, and costs her 5% morale. Raking shots show red on the map. Code: war/navy/NavalTactics.java (`RAKE_CONE`, `RAKE_*`), NavalBattle.java (`rakes`, `hit`).
- **The weather gauge:** the side to windward has its smoke blown clear: its guns hit about 20% more in a moderate wind (more in a strong one). Admirals try to win the gauge before closing. Code: war/navy/NavalTactics.java (`GAUGE`), NavalBattle.java (`windward`, `hitShare`).
- **Four kinds of shot:** set per ship with keys 1–4 or the buttons.
  - Round (1): full hull damage and the only shot that pierces armour; 75 block reach.
  - Chain (2): 1.6× sail damage, little else; 55% of the reach. Torn sails slow a sailing ship.
  - Grape (3): 2.2× crew damage; 30% of the reach (about 23 blocks). Use it before boarding.
  - Shell (4): 1.1× hull damage and often sets wooden ships on fire, but it bursts harmlessly on iron.

  Armour resists by gun piercing against armour: a wooden ship's round shot does about a quarter of its damage to an ironclad. Code: war/navy/NavalTactics.java (`Ammo`, `penetration`), NavalAi.java (`ammoFor`, `setAmmo`).
- **Damage model:** each ship now tracks the following.
  - Hull: sinks at 0.
  - Sails: slow her under sail.
  - Crew: slows reloading and boarding, and is saved with the ship.
  - Guns: per battery; the side facing the enemy loses guns.
  - Fire: starts from shell and raking hits, grows, is fought by the crew, burns hull and crew, spreads to ships within 8 blocks, and can reach the magazine (above 60% fire: 1.2% a second chance to blow up, which damages everything within 16 blocks).
  - Leaks: hull below 60% leaks, and the pumps fight it.

  Crew and sails carry over after the battle and are made good in port (+8% crew and +10% sails every 5 s). Code: war/navy/NavalBattle.java (`hit`, `damage`, `explode`), NavalTactics.java (`FIRE_*`, `MAGAZINE*`, `LEAK*`, `*_DAMAGE`), Fleet.java (`Ship.crew`, `Ship.sails`, saved only when below 1), Fleets.java (`repair`).
- **Morale and striking colours:** each ship starts at 75% morale (plus her admiral's bonus). She loses morale to casualties, hull damage, being raked, fire, and friendly ships sunk or struck nearby. She gains it when enemies go down, and slowly recovers it near the flagship. Below 25% she wavers (her own captain will try to run); below 12% she strikes her colours. Ships under an admiral or captain also run once their hull falls below 22%. A struck ship stops fighting and is not fired on. Code: war/navy/NavalTactics.java (`MORALE`, `STRIKE`, `WAVER`, other morale constants), NavalBattle.java (`damage`, `strike`).
- **Prizes, boarding and scuttling:** an enemy ship that lies within 14 blocks of a struck ship for 4 s takes possession of her. Up to 20% of her own crew goes over as a prize crew, and the prize joins the captor's side and, after the battle, the captor's fleet. Struck ships nobody took go to the side that held the sea; if neither did, they re-hoist their colours. Board (B, then click an enemy ship) lays your ship alongside, within 7 blocks: crews and marines fight it out until one side breaks. An ironclad's crew defends at 1.5× and a monitor's (battened down under her turret) at 4×. Scuttle (Delete) sinks your own ship or a prize. Code: war/navy/NavalBattle.java (`board`, `possession`, `capture`, `scuttle`), NavalBattles.java (prizes moved between fleets, `finish`), NavalTactics.java (`BOARD_*`, `TAKE`, `PRIZE_*`, `marines`, `boardDefence`).
- **Commanding ships in battle (navy layer of the commander's map):** zoom in on a battle to see every ship to scale in her nation's colours, with her heading, a hull bar, fire, a white flag when struck, a gold pennant on flagships, and the shots of the last 2 s.
  - Select a ship by clicking her (ctrl- or shift-click adds or removes), with ctrl+A for all your ships in the battle, or by clicking her card. Selected ships show their gun arcs (green when loaded), their course and their target.
  - Cards along the bottom show the name, class, hull, sails, crew and morale bars, shot, reload bars for each battery, and fire and leak marks.
  - Right-click the sea to sail there (several ships form a line ahead ending there); right-drag to also set the heading they finish on. Right-click an enemy to attack her, or one of your ships to follow her.
  - Keys: 1–4 shot; F fire at will / hold fire; L line ahead, K line abreast, J screen (the others form on the first selected); H hold (heave to); C close with, D keep off (long range), B board, T follow (each then waits for a click on a ship; right-click or Esc cancels); R run; E sail/steam; Z full/half ahead; X hand her back to the admiral or captain; Delete scuttle.

  The same orders are on two rows of buttons in the panel. Code: client/army/NavyBattleUi.java, NavyMapUi.java (hooks), ArmyMapUi.java (passes drag, release and keys to the navy layer), war/navy/NavalBattles.java (`order`, `formation`, `live`).
- **Admirals fight battles:** a fleet under an admiral (unless he is advising only) is fought as a squadron. He keeps a line ahead behind his flagship and works to windward to win the gauge when far off. He tries to cross the enemy's T, concentrates on one enemy ship, chooses the shot for the range, boards beaten or short-handed ships at good odds, takes struck ships, and sends badly damaged ships away. Without an admiral, each captain closes with the nearest enemy and fights her. His bonuses now act per ship:
  - Gunnery: faster reloads, plus 10% more for Gunnery Expert.
  - Command: accuracy.
  - Inspiring: +12% morale.
  - Seamanship: points higher and turns faster.
  - Cautious or Aggressive: the range he fights at (45 or 20 blocks against 30).
  - Cautious: runs sooner.
  - Fire and damage-taken bonuses: as before.

  Code: war/navy/NavalAi.java, Admiral.java (`reloadMul`, `accuracyMul`, `moraleBonus`, `irons`, `turnMul`, `battleRange`, `fleeSooner`), NavalBattles.java (`command`).
- **Admirals can advise only:** like generals, an admiral can be set to advise only. The button is in his strip above the fleet panel ("Advise" / "Command") and in the fleet's right-click menu. He keeps his bonuses but starts no operations (only Halt and Return), and his ships in battle are left to you and their captains. His fleets hold where they are when you switch. This is saved with the admiral; older saves command. Code: war/navy/Admiral.java (`adviseOnly`, NBT "advise"), NavalOps.java (`advise`, `operation`), Fleets.java (`Op.ADVISE`), client/army/NavyMapUi.java.
- **Naval balance:** a single ironclad beats two men-of-war almost every time. A monitor inshore outfights two frigates. Three men-of-war under an admiral beat three fought by their captains about 3 times in 4. The side with the weather gauge wins most even fights. Numbers still count: three ships under an admiral rarely beat four under captains. All tuning is in war/navy/NavalTactics.java (public static fields).
- **In the world:** a sea battle shows as gun smoke and splashes, cannon fire, and smoke from burning ships at the fleets' positions. The fleets' map position follows the centre of their ships. Battles are not saved: after a reload, fleets that are still close meet again and start a new battle. Code: war/navy/NavalBattles.java (`effects`, `follow`).
- **Naval devtests:** `navalwind` (points of sail, irons, steam and coal, tacking, the wind field), `broadside` (arcs, range, reload, raking, the four shots, armour, the gauge, the ironclad, admiral and monitor matchups) and `boarding` (striking, possession, boarding and repelling, scuttling, saving crew and sails, advise only, a prize joining the victor's fleet). Code: client/DevDriver.java.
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
- The culture buildings and landmarks use stand-in models for now: docs/CULTURE_BUILDINGS.md lists where to save the real ones.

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

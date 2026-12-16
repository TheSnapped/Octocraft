> **Out of the game since 16 December 2026**, at the server owner's request. `TechService.TREE` is false: every nation plays with what 0.3 had,
> nothing later is shown or can be made. Code, models and what nations had learned are kept.

# Tech tree, 1836 to 1918

Status: **being built** (started 15 December 2026, on top of 0.3.0). It reaches the live world as one update.

## Decided (15 December 2026)

- Late weapons are in: machine guns, grenades, mortars, tanks and aircraft, each from its own time on.
- Research comes from schools and universities.
- Every technology has a historical year. It can be researched earlier, at a higher price.
- 1836 to 1918 takes about one month of real time.
- No poison gas. (The gas mask stays as part of the 1916 look only.)
- Oil and every other resource that needs research stays hidden from a nation until it has researched it.
- Existing worlds: a nation that owns later equipment also gets the technology for it.
- Submarines, dreadnoughts and the other later ships are in: see NAVAL_TACTICS.md.
- 0.3.0 went live first, without the tree. The tree follows as one update that must fit the running world: nothing is taken away from anyone.
- It is a playtest: it can be turned off or held at an age on a running server, without harm to the world.
- New resources (oil and others) are revealed by technologies and appear on the map.
- Ways of fighting change with the age: formations in 1840, independent sections and trenches by 1915.
- Players can draw large trench lines that soldiers dig, and build great forts, once they have the technology.
- Later artillery reaches far and destroys much but is inaccurate; trenches and forts protect against it. Powerful, not broken.
- Models and skins as good as the present ones, and historical. A culture without its own weapon uses that of a major
  nation it traded with (China: British and German tanks).
- Aircraft: the WW2 version's system developed to the army system's quality; fighters and reconnaissance planes only for now.
- Tanks and planes: ready camouflage and markings, or the player's own.
- Units in the field upgrade to new equipment and looks by themselves; ships can be refitted to the next tier.
- Each naval tier has a transport, a light and a heavy ship.
- Picture sheets (PNG) of new skins and models are shown as soon as they are made.
- Uniforms and citizens' clothing change with the technologies, after the historical ones.
- A new nation starts with the equipment of 1836. A nation that already owns later equipment keeps it.

## How it works (proposed)

- **Research points.** A staffed school gives points each day by the number of people it teaches; a university (new,
  city level) gives more. The military and naval academies add points to their own branches only. An unhappy, hungry or
  occupied town gives none.
- **Slots.** A nation researches one technology at a time, two with a university and three with an industrial laboratory.
- **Ahead of time.** +15% cost for each year before its date. From its date on it costs the plain price, and 5% less
  for each later year, down to half: a nation that falls behind can catch up.
- **Known abroad.** 10% cheaper for each trade partner or ally that already has it, down to 30% cheaper.
- **What it unlocks.** Recipes, buildings, unit types, ships, vehicles or a percentage. A locked item is shown in its
  menu in grey with the name of the technology it needs.
- **Equipment must still be made.** Researching a rifle arms nobody: armouries make it and convoys carry it to the
  regiments, which re-arm from stock.
- **AI-led states** use what their overlord knows and add a share of their own schools' points to the overlord's.
- **Native peoples** are outside the tree; they get firearms by trade and capture, as now.

## Pace

Decided: 1836 to 1918 takes about one month of real time. A year becomes **26 Minecraft days** (24 today), 8 hours 40
minutes of server time: 1 March 1836 to the end of 1918 is about 718 hours, 30 days of a server that never stops.

- The date is worked out from the world's clock, so time the server is off doesn't count, and sleeping through a night or
  `/time add` moves it forward.
- Changing the length of a year on a running world would make the date jump. So the world remembers the date at which the
  length changed, and counts on from there at the new pace.
- `seasons.year_days` stays the setting. Research costs are set against it, so a longer year doesn't break the balance.

## Turning it off, or holding it at an age

It is a playtest, so an operator can change this at any time on a running server, without a restart or a new world.
Nothing is ever deleted by it.

| Command | What happens |
|---|---|
| `/octocraft tech off` | The mod plays as 0.3.0 does without the tree: everything 0.3.0 has is free to all, everything later can't be made. Research rests and is kept. |
| `/octocraft tech on` | The tree is back, each nation where it was. |
| `/octocraft tech age <age>` | Nothing past that age can be researched or made, whatever a nation knows. |
| `/octocraft tech age all` | No limit. |
| `/octocraft tech status` | The setting, and where each nation stands. |

| Age | Technologies up to |
|---|---|
| Muskets and sail | 1849 |
| Rifles and iron | 1880 |
| Steel and oil | 1913 |
| The Great War | 1918 |

- **Later things already made** when the tree is turned off or held back: a tank, a machine gun or an oil well stays, is
  saved, and is "in reserve". It can't be made, sent to a regiment, fight or produce until it is allowed again.
  Regiments fall back to the best equipment allowed.
- **No crash for old saves.** The items and buildings stay registered whatever the setting; only their use is locked.
- The setting is kept with the world and shown to every player on the tech screen.
- Every lock asks one method (`Tech.allowed(nation, thing)`), so on, off and an age limit can't disagree.
- Before a stage goes on the live server the world is backed up. The switch doesn't undo what players did with a
  weapon; only the backup does.

## Resources that come with the tree

Deposits are read from data files by longitude and latitude, not made with the world: a new one works on a running
server and on both maps. Each resource has a technology that reveals it. Until a nation knows it, the resource is
missing from its map, and its deposits can't be built on. Then the fields appear on its Resources map, with a message.

| Resource | Revealed by | Where (real fields) | Used for |
|---|---|---|---|
| Oil | Oil wells, 1870 | Pennsylvania, Baku, Galicia, Ploiesti, Texas, Sumatra, Persia | kerosene, later petrol |
| Nitrates *(have: Saltpetre, with the Atacama)* | free now; more use from Dynamite, 1867 | Atacama | explosives, fertiliser |
| Rubber *(have)* | free now; more use from Lorry, 1896 | Amazon, Congo, Malaya | tyres, cables, gas masks |
| Nickel | Nickel steel, 1889 | Sudbury, New Caledonia | armour, guns |
| Bauxite, aluminium | Electric smelting, 1886 | Provence, Arkansas, Hungary | engines, aircraft |
| Chromium, tungsten | Tool steel, 1900 | Anatolia, Rhodesia; Cornwall, Burma, Jiangxi | machine tools, armour |

- **Gaining them:** build the well or mine on a field, trade for it, take the land, or be sent it by a subject. A nation
  that can't see a resource yet can't sell the right to it unknowingly: the treaty screen says the land holds something
  that another nation can work.
- **Surface signs:** tar seeps on oil fields. Chunks visited before the update get theirs when they next load, on
  natural ground only, never on what a player built.
- Fields found later in history keep their date: a field discovered in 1908 appears in 1908. (65 real fields in `tools/tech_deposits.py`.)

## Civil branches (template, 15 December 2026)

All numbers are first
guesses for the playtest. Percentages in one column add up; they don't multiply.

### Building levels
A technology allows the level; each building is then upgraded where it stands, for materials and labour, and keeps
working at its old level until it is done. Output and workers are against level I.

| Level | Allowed by | Output | Workers | Runs on |
|---|---|---|---|---|
| I Workshop | start | 100% | 100% | hands and water |
| II Steam | Factory steam engine, 1842 | 140% | 100% | coal |
| III Electric | Electric motors, 1888 | 190% | 90% | power station |
| IV Assembly line | Assembly line, 1913 | 250% | 80% | power station, steel parts |

A building short of coal or power works at the level below.

Built 15 December 2026 (`town/Levels.java`): the builders fetch and fit the materials while the building works on at its old level.
With the tree off every building works at level I and keeps what was built. AI-led states raise theirs when nothing else is needed.

### Industry
| Year | Technology | Needs | Gives |
|---|---|---|---|
| 1836 | Workshops | | start |
| 1842 | Factory steam engine | | level II for works, mills, foundries, armouries |
| 1846 | Sewing machine | Factory steam engine | clothing and uniforms +25% |
| 1851 | Interchangeable parts | Factory steam engine | small arms and tools +20% |
| 1856 | Bessemer steel | Factory steam engine | steel +50%, less coke |
| 1865 | Open-hearth steel | Bessemer steel | steel +25%, uses scrap iron |
| 1882 | Power station | Open-hearth steel | new building; street lamps |
| 1886 | Electric smelting | Power station | aluminium; reveals bauxite |
| 1888 | Electric motors | Power station | level III |
| 1900 | Tool steel | Electric motors | all factories +10%; reveals chromium and tungsten |
| 1913 | Assembly line | Tool steel, Interchangeable parts | level IV; lorries at half the labour |

### Mining and oil
| Year | Technology | Needs | Gives |
|---|---|---|---|
| 1836 | Pick and shovel | | start |
| 1840 | Mine pumps | | mines +15%; level II for mines |
| 1849 | Rock drill | Mine pumps | mines +15% |
| 1867 | Dynamite | Rock drill | mines and quarries +25%, cheaper rail cuttings and tunnels; reveals nitrates |
| 1870 | Oil wells | Rock drill | reveals oil; well and kerosene refinery |
| 1889 | Nickel steel | Open-hearth steel | reveals nickel; tougher rails and armour |
| 1890 | Petrol refining | Oil wells | petrol |
| 1913 | Oil cracking | Petrol refining, Electric motors | petrol +60% from the same oil |

### Farming and food
| Year | Technology | Needs | Gives |
|---|---|---|---|
| 1836 | Crop rotation | | start |
| 1840 | Steel plough and reaper | | farms +15%, fewer hands |
| 1843 | Guano and superphosphate | | farms +15%, uses guano |
| 1850 | Tinned food | | food keeps; armies carry 25% more days of rations |
| 1866 | Barbed wire fencing | Steel plough and reaper | ranches +25% |
| 1877 | Refrigeration | Tinned food | meat and fish travel by rail and ship without loss |
| 1892 | Tractor | Steel plough and reaper, Petrol engine | farms +25%, uses petrol |
| 1909 | Synthetic fertiliser | Guano and superphosphate, Power station | farms +30% without guano |

### Transport and logistics
| Year | Technology | Needs | Gives |
|---|---|---|---|
| 1836 | Cart roads, sailing clippers | | start |
| 1838 | Macadam roads | | carts and marching columns +15% speed |
| 1840 | Railways | | station, track, first locomotives |
| 1845 | Steam shipping | Factory steam engine | steam clipper |
| 1855 | Supply corps | Macadam roads | supply depots reach 25% further |
| 1860 | Steel rails | Railways, Bessemer steel | trains +25% speed, longer trains |
| 1869 | Air brakes and couplings | Steel rails | trains +25% load, quicker loading |
| 1880 | Cargo cranes | Steam shipping | ports load in half the time |
| 1886 | Petrol engine | Oil wells, Interchangeable parts | engines |
| 1896 | **Lorry** | Petrol engine, Petrol refining | 3 t, twice a cart's speed; uses petrol and rubber |
| 1902 | Tarmac roads | Macadam roads, Petrol refining | lorries +30% speed |
| 1907 | Motor pool | Lorry, Supply corps | supply lines and depots use lorries by themselves |
| 1912 | Oil-fired ships | Steam shipping, Petrol refining | ships +20% speed, fewer stops |
| 1914 | Heavy lorry | Lorry, Assembly line | 5 t, tows guns, carries troops |

### Building and towns
| Year | Technology | Needs | Gives |
|---|---|---|---|
| 1836 | Timber and brick | | start |
| 1845 | Gas lighting | | happiness, longer working day |
| 1848 | Sewers and piped water | | health; larger towns |
| 1857 | Iron frames | Bessemer steel | large buildings cost 15% less |
| 1867 | Reinforced concrete | Iron frames | building +20% faster; stronger forts |
| 1885 | Steel frames and lifts | Iron frames, Power station | housing holds 40% more |
| 1890 | Electric trams | Power station | workers reach jobs further off; happiness |
| 1905 | Building machinery | Reinforced concrete, Petrol engine | building +30% faster |

### Science, health and government
| Year | Technology | Needs | Gives |
|---|---|---|---|
| 1836 | Village schools | | start |
| 1844 | Telegraph | | orders and news arrive sooner |
| 1847 | Anaesthetics and nursing | | a quarter more wounded return |
| 1850 | University | | new building; second research slot |
| 1855 | Modern banking | | taxes +10%, cheaper loans |
| 1867 | Antiseptics | Anaesthetics and nursing | health, faster growth |
| 1870 | Compulsory schooling | University | research +25% |
| 1876 | Telephone | Telegraph | political power +10% |
| 1883 | Social insurance | Modern banking | happiness; costs money |
| 1885 | Vaccination | Antiseptics | health, growth +15% |
| 1890 | Industrial laboratory | University, Power station | research +25%; third research slot |
| 1901 | Wireless | Telephone | orders at sea and in the air |

### How lorries, tractors and fertiliser work
Lorries are things a town owns: foundries build them, its stock is its fleet (up to 8 a depot), they stay on its books while they
are out, and a destroyed one is struck off. A road shipment takes the fastest carrier it has vehicles and petrol for, so carts go on
working beside them. The heavy lorry tows field guns and carries the army's supplies once the motor pool is known. A farm burns a can of
petrol in 3 minutes for +25%, and a sack of synthetic fertiliser lasts its fields 2 minutes for +30%. With the tree off no lorry is sent.

### The road to the lorry
Factory steam engine, Interchangeable parts, Mine pumps, Rock drill, Oil wells, Petrol engine, Petrol refining, Lorry. It also needs an oil field, rubber
and steel, by its own work or by trade.

## How war changes

### Ways of fighting
A nation's army fights by its **field manual**. A technology opens the next one; a regiment learns it by drill in a town
or camp (some days, less for veterans) and keeps the old one until then, so old and new armies meet on one field.

| Year | Manual | Needs | How the men fight |
|---|---|---|---|
| 1836 | Line and column | | close order, shoulder to shoulder, volleys on command, bayonet charge, square against horse |
| 1857 | Skirmish screens | Rifle-musket | riflemen ahead in pairs, the line behind them; the charge starts from further off |
| 1871 | Open order | Breech-loader | companies spread out, lie down, advance by rushes; no more squares |
| 1899 | Fire and movement | Magazine rifle, Khaki and field grey | platoons under their own officers: one fires, one moves; they dig in under fire |
| 1915 | Trench warfare | Machine gun, Field entrenchments | men live in trenches by sections, with sentries, reserves and raids; attacks follow a barrage |
| 1917 | Infiltration | Storm troops, Trench mortar | small groups pass strong points, take the rear, leave the rest to the next wave; tanks lead |

- **Independence.** In 1840 the colonel moves the regiment as one body, and it falters when he is hit. Each later manual
  hands decisions down: company, platoon, section. By 1917 a sergeant with eight men chooses his own cover, target and way.
- **What we build on.** `war/Drill` and `war/Formations` hold the close order forms. `war/Tactics` already has a chain from
  battalion to squad with cover, bounds and suppression, used for skirmishers; the later manuals widen it.
- **Formations are not forbidden later.** They are deadly: a close line before a machine gun loses as it did.

### Regiments and divisions
| Age | Largest formation | Made of |
|---|---|---|
| Muskets and sail | Brigade | line companies, a battery, a squadron |
| Rifles and iron | Brigade | adds sharpshooters, engineers, rifled guns |
| Steel and oil | Division (1890, *Permanent divisions*, needs General staff) | infantry regiments, machine gun sections, field guns, signals, lorries |
| The Great War | Division, 1916 pattern | fewer rifles, more machine guns, mortars, heavy guns; storm troops and tanks attached |

Existing formations are never broken up: they are offered the new pattern and refit from stock, as with new rifles.

### The generals
Each general plans by his nation's manual and by what he faces:
- **Before 1871:** march, deploy, find a flank, charge a shaken enemy.
- **1871 to 1913:** long firing lines, wide turning movements, no charges at unshaken riflemen.
- **1914 on:** against an open flank he still manoeuvres. Against a continuous trench line he digs in opposite, brings up guns
  and shells, then attacks one narrow stretch after a barrage, with reserves to widen a gap. His **risk** setting decides
  how long he bombards and how many losses he accepts.
- He counter-attacks lost trenches, falls back to the second line when the first is gone, and rotates tired regiments out.
- Cavalry is kept for the break-through and for open country.
- AI-led states' generals use the same rules.

## Trench lines and great forts

### Technologies
| Year | Technology | Needs | Gives |
|---|---|---|---|
| 1836 | Earthworks | | *(have)* redan, rifle pits, gun battery, star fort |
| 1864 | Field entrenchments | Rifle-musket | regiments that hold dig real rifle trenches; **trench lines** one ditch deep can be drawn |
| 1885 | Ring forts | Reinforced concrete | concrete and steel fort with turrets, casemates and barracks, placed on the map |
| 1914 | Trench systems | Field entrenchments, Barbed wire, Machine gun | fire, support and reserve trenches, dugouts, wire, machine gun posts |
| 1916 | Deep defence | Trench systems, Ring forts | concrete pillboxes, deep shelters, switch lines, light railways to the front |

### Drawing a line
1. On the strategic map, choose **Trench line**. It works like the road builder (decided 15 December): click point after point and the
   line follows, bends and joins on to lines already there, with the cost shown as you go. Pick its depth (one, two or three trenches),
   wire and posts, as far as your technologies go; all the parallel lines and the communication trenches between them are laid out from
   the one line you draw. Switch lines, second positions and links are more lines joined on, so a defence can be as wide and deep as
   a nation can man and pay for.
2. The map shows the length, earth to move, timber, wire, sandbags and concrete, the men needed and the time.
3. Armies given to it share out the line, and **their soldiers dig it**: men with spades are seen at work, engineers are faster.
   Goods come by supply line. Under fire the work slows or stops.
4. Troops hold the stretch they dug. The general sends more to a threatened stretch and asks for reserves.

- **Real ground.** Trenches are cut into the terrain in zigzags with fire steps, boards and dugouts; they follow the lie of the
  land. They can be walked, stormed, shelled in and captured: whoever holds one uses it, facing the other way.
- **The look, from photographs of 1914 to 1918** (decided 15 December; `octocraft_refs/trenches`, public domain, see SOURCES.md there):
  - *Chalk and clay walls* left raw in a new trench, ragged grass on the lip, the spoil heaped as an uneven parapet, higher in front.
  - *Sandbag walls* in staggered courses, slumping here and there (Dixmude); flooded ground is built up, not dug down.
  - *Corrugated iron* held by stakes as a lining, timber frames at the openings, iron sheets over shelters (Ploegsteert).
  - *Duckboards* down the middle of the floor, mud and water beside them.
  - *Dugouts:* a low dark timber-framed door in the side wall, steps down, two rooms below; funk holes scraped for one man.
  - *Wire* on wooden stakes and iron pickets in a belt some way in front, with gaps; a narrow sap runs out toward it.
  - *Light railway* on sleepers behind the line.
  - Nations differ: German ones deep and framed in timber and concrete, French and Belgian sandbagged, British with iron and duckboards.
- **Whose land (decided: enemy land too).** A line can be drawn and dug on your own land, unclaimed land and the land of any
  nation you are at war with, so a front can run right across a country as in France in 1914 to 1918. Also (decided) on
  the land of an ally fighting the same enemy, as the British dug in France.
- **On enemy land it is dug only where your troops stand.** The whole line can be planned at once; a stretch is dug when your
  soldiers hold the ground there, and work stops if they are driven off. Digging doesn't change whose land it is.
- **A nation under truce** (all its players offline) is left alone: digging on its land rests until they are back.
- **After the peace** no more can be dug on land that isn't yours. The trenches stay, and the owner of the land can fill them
  in, which puts the ground back as it was.
- **It never cuts through** buildings, player builds, roads, railways or rivers, on anyone's land, nor the land of any
  other nation. It leaves gaps and bridges there, and marks them as gates to guard.
- **Far from players** the line is kept as a plan with the work done on each stretch, and counts in battles. Its blocks are cut
  when the chunk is loaded, so a line of some kilometres doesn't load the server.
- **The old ground is remembered.** A line can be filled in by order, which puts the land back as it was. That also lets an
  operator clear every trench after the playtest: `/octocraft tech trenches fill`.
- **Limits** for the server: length for each nation (by population and setting), chunks cut each second.

### Great forts
Placed on the map like a town building, but outside towns on own land: a site is shown with its field of fire. Built over many
days by engineers and convoys of concrete and steel. It has a garrison, stores for a siege, heavy guns in turrets that fire by
themselves at enemies in range, and can be joined to a trench line. It falls by siege guns, hunger or storm, never by a click.

### What it needs from the AI (the main risk)
- finding the way along, into and out of trenches, and across wire and shell holes;
- a division spread over a long front, where today it stands around one point;
- attacks on a line and not a town;
- enough speed: hundreds of men in sight in trenches. Those out of sight stay simulated.

Each of these gets its own devtest, then long battles between two AI sides for every pair of ages (1840 against 1840, 1870,
1915 ...), before players see it.

### Front lines (decided 15 December: the old system comes back, as a technology)
Front lines drawn on the map were taken out on 9 December. They return with the technology **Front lines**:
- Draw a front on the map and give it divisions: they share it out in equal stretches, nearest to nearest, and close up when one is lost
  or joins. An objective line is the attack: each division goes for its stretch and digs in there. The map also shows the front as it stands.
- Before the technology a nation gives its orders to each regiment and brigade, as now.
- A front and a trench line go together: a front can be laid on a trench line, and its divisions dig and man that stretch.
- The code to start from is `war/Fronts`, `war/Region` and `client/army/RegionTools` on `archive/ww2`; today's keep only sea areas.

## Artillery: powerful, not broken

Later guns reach much further and hit much harder, but scatter: they punish an area, not a man. Trenches protect those in
them, forts resist. First numbers, to be set by test battles. Today a field gun reaches 600 blocks.

### Guns
| Year | Gun | Range (blocks) | Scatter at full range | Blast | Seconds a shot |
|---|---|---|---|---|---|
| 1836 | Bronze smoothbore | 450 | 12 | small | 30 |
| 1855 | Rifled field gun | 600 *(today)* | 12 | small | 25 |
| 1864 | Steel breech-loader | 700 | 14 | medium | 15 |
| 1897 | Quick-firing gun | 850 | 18 | medium | 5 |
| 1909 | Heavy howitzer | 1,200 | 35 | large | 40 |
| 1914 | Siege howitzer | 1,000 | 30 | very large | 120 |
| 1916 | Long-range heavy gun | 1,600 | 60 | large | 90 |

Scatter is the radius half the shells fall within. At half range it is half as wide.

### What gets through to the men
| Where they are | Share of the harm |
|---|---|
| Close order in the open | 130% |
| Spread out in the open | 60% |
| Rifle trench (1864) | 40% |
| Trench system (1914) | 25% |
| Dugout or deep shelter, under cover | 10% |
| Pillbox or ring fort | 10%; siege howitzer 30% |

### What keeps it in bounds
- **It shakes more than it kills.** Shelling alone can't take men in trenches below 60% of their strength. It breaks their
  nerve, wire, posts and supply; somebody must still go and take the trench.
- **Sheltered men come back up.** When the barrage lifts, the defenders need some seconds to man the line: attack close behind
  it or lose the advantage.
- **Shells are made and carried.** Heavy guns use many, by weight; without supply they are silent. A week's barrage should
  cost a nation's industry dearly.
- **Somebody must see.** Beyond 600 blocks a gun needs a regiment, a balloon or an aircraft near the target. Firing blind doubles the
  scatter.
- **Guns can be found and hit.** Firing shows a battery's place for a while. Heavy guns are slow to move and take time to set
  up, and are helpless against horse or infantry that reach them.
- **Ground suffers for both.** Shell holes slow the attacker and give him cover.
- **Limits:** batteries in a division, and siege guns only as a corps' own, few to a nation.

### Forts
A ring fort has strength for its walls, turrets and shelters, each apart. Field guns hardly scratch concrete. Heavy howitzers
wear down turrets over days; siege howitzers break walls. A garrison with stores repairs at night. Star forts of earth and
brick stand up to smoothbores, and fall quickly to rifled guns from 1864 on, as they did.

### Blocks
Shells break blocks as `shellDamage` allows now. Trenches cave in stretch by stretch and their holders dig them out again. For
the server's sake there is a limit to blocks broken each second, and away from players damage is kept as a number for the
stretch. Nothing of a nation under truce is hit.

### How we know it is balanced
Two AI armies of equal cost, at least twenty battles for each case, with these aims:
- guns alone against a trench line: never take it;
- infantry alone against a held trench system: win under 15%;
- guns and infantry, 2 to 1 in men: win about half;
- guns, infantry and tanks or storm troops, 2 to 1: win about two thirds;
- an army that spends more than 40% of its cost on guns loses to a mixed one.

## Aircraft

Decided: the air system of the WW2 version comes back, developed to the standard of the army system, with **fighters and
reconnaissance planes only** for now. Bombers, ground attack, transports and parachutists stay out.

### Kept from `archive/ww2` (`war/air`, about 1,500 lines)
- Wings based at an airfield, real sorties: take-off, flight to the area, work, return, rearm; fuel from the airfield's stock.
- Planes shown in the sky near players (`WingVisuals`) and pilots who really chase and shoot (`Pilots`); a plane shot down there
  is lost to the wing.
- Reconnaissance that shows enemy forces in its area; transfer between airfields; the map's air panel.

### The air tab (decided 15 December)
The map's air layer (`client/army/AirMapUi`) comes back beside Army and Navy. It isn't there at the start: a nation sees the tab once it
has researched **Observation balloon** (balloons only), and it fills out with **Aeroplane** (airfields, scouts) and **Fighter**.

### Left out
Bombing, close support, air drops, carriers, anything of 1939 in speed, range or models.

### Brought up to the army's standard
| Army has | Air gets |
|---|---|
| Regiments raised, named, re-armed from stock | Squadrons raised at an airfield from planes and pilots, 12 planes each; made up from stock |
| Experience and morale | Pilots with experience and fatigue; a pilot may survive a loss and come back if he falls over his own land; aces with names and a tally |
| Brigades and generals with traits, skill and risk | Air wings of 2 to 4 squadrons under a wing commander with traits; the same low, medium, high risk setting |
| Plans: attack, defend, operations | Standing orders: patrol an area, escort the scouts, hunt enemy scouts and balloons, defend a town, watch a front |
| Field manuals by age | 1909 lone scouts; 1915 single fighters; 1916 pairs and flights; 1917 squadron formations |
| Formations and tactics | Height, sun and numbers decide who attacks; they break off when beaten, by risk |
| Seen near players, simulated far off | The same, with one result for both |
| AI-led states' generals | Their commanders raise and use squadrons too |
| Truce for offline nations | Their planes rest and nothing flies over to harm them |

### What the planes do
- **Reconnaissance plane** (1909): shows enemy regiments, batteries and trench lines in its area on the map; from 1915 it
  **directs the guns**, which is how artillery beyond 600 blocks shoots without doubled scatter. Two seats, a gun for the rear.
- **Fighter** (1915): shoots down scouts and fighters, and guards its own. It can't attack the ground for now.
- So the air matters through the ground: who rules it sees the enemy and lays his guns, and the other shoots blind.
- **Balloons** (1870, *Observation balloon*): a tethered balloon with a battery does the same over a short distance, and is a
  fighter's prey.

### Around them
- **Airfield:** a building on town land or near the front, upgraded from a grass strip to hangars; planes stand there to be seen,
  and it can be captured.
- **Aircraft works:** makes planes from timber, cloth and wire, engines, later aluminium. Petrol by supply line.
- **Anti-aircraft guns** (1915) guard towns, batteries and fronts.
- **Weather:** rain and snow keep planes down. (No wind.)
- **Player flight:** a player can fly a plane himself, as he could in the WW2 version, once the simple flight is made right.

### First numbers (blocks)
| | Speed a second | Radius from its field | Seconds over the area | Sees |
|---|---|---|---|---|
| Reconnaissance | 14 | 2,500 | 240 | 500 around it |
| Fighter | 20 | 1,500 | 150 | 250 around it |

### Models
Biplanes of the table above for fighters. Scouts: B.E.2 and R.E.8 (British, Chinese), Breguet 14 and Salmson 2 (French,
American, Spanish, Latin American, Japanese, Russian), Rumpler C.IV (German, Ottoman, Dutch, Swedish), Hansa-Brandenburg C.I
(Austro-Hungarian), SVA 5 (Italian). To be checked against sources like the rest.

## Upgrading what is already in service

Decided: units in the field take up new equipment and looks by themselves, and ships can be refitted into later types.

- **Regiments.** When a nation has researched a newer rifle, gun or uniform, its regiments and batteries re-arm by themselves:
  supply brings the new kit, the old goes back to stock, and the soldiers change on the spot, company by company. Nothing is
  disbanded; experience, name and colours stay. It waits while a regiment is in battle or cut off from supply.
- The player can set who comes first. Guards keep parade dress only by order.
- Infantry take their later form the same way: line company, rifle company, then platoons with a machine gun section.
- Soldiers already standing in the world change in view.
- **Ships: refit.** A ship in a port with a naval dockyard of the needed level is rebuilt as **the next tier of her own kind**. She
  keeps her name, crew and experience, and is out of service meanwhile. The screen shows before and after, cost and time.

| Kind | Tier 1 to 2 | Tier 2 to 3 | Tier 3 to 4 |
|---|---|---|---|
| Transport | Clipper to steam clipper | to steel steamer | to troopship |
| Light | Frigate to steam corvette | to torpedo cruiser | to destroyer |
| Heavy | Man-of-war to ironclad | to battleship | to dreadnought |
| Share of the new ship's cost saved | 50% | 35% | 25% |

- One tier at a time. A wooden hull is worth less to a steel ship, so later refits save less than early ones.
- AI-led states refit and re-arm by the same rules. With the tree off or held at an age, later ships go in reserve.

## Uniforms and clothing

Soldiers and citizens change their look as their nation advances. Each of the 14 cultures has four looks for each.
The skins the mod has now are those of about 1850 to 1880: they become the second look. Native peoples keep their own.

### Uniforms
| Year | Technology | Needs | Look |
|---|---|---|---|
| 1836 | Line uniform | | shakos, tailcoats, crossed white belts; bright national colours |
| 1854 | Field tunic | Sewing machine | *(have)* tunics, kepis, spiked helmets, fezzes |
| 1898 | Khaki and field grey | Field tunic, Electric motors | drab service dress, puttees, cloth caps; fewer losses to fire |
| 1916 | Trench dress | Khaki and field grey | steel helmets (Brodie, Adrian, Stahlhelm), greatcoats, gas masks carried; fewer losses to shells |

- **Nations differ as they did.** France keeps its blue coat and red trousers until horizon blue in 1915; Britain goes
  to khaki first; Germany to field grey in 1910; Japan to khaki in 1904; the Ottoman army keeps its own headdress.
- **Uniforms are made and delivered.** The technology allows the pattern; textile mills make it and supply brings it. A
  regiment changes when it has been supplied, so for a while an army wears both.
- **Parade dress (decided): guards only.** A player can order a guard regiment to keep, or go back to, any earlier uniform of
  its nation. It then has none of the protection of the newer ones. Every other regiment changes with the army.
- Officers, cavalry, artillery and each culture's own units get their version of every look.
- It replaces "Field dress" and "Steel helmet and gas mask" in the infantry table.

### Clothing
| Year | Technology | Needs | Look |
|---|---|---|---|
| 1836 | Homespun | | smocks, bonnets, shawls, top hats, tailcoats |
| 1855 | Ready-made clothing | Sewing machine | *(have)* frock coats, waistcoats, wide skirts |
| 1890 | Department stores | Ready-made clothing, Electric motors | lounge suits, bowlers, flat caps, high collars, bustle gone |
| 1912 | Modern dress | Department stores | plain suits, caps, shorter skirts, wide hats; work overalls |

- Each culture keeps its own dress and changes at its own pace: kimono beside Western suits in Japan after 1870, the
  queue gone in China after 1911, fez and frock coat in Ottoman towns.
- People change over some weeks, not all at once, the capital and large towns first and villages last. The old keep their
  old clothes longest. Each look also gives a little happiness once the town has the clothes for it.
- Clothes are goods: mills make them from cotton, wool, silk and dye.

### With the switch
`tech off` shows the looks of 0.3.0 to everyone. `tech age` caps the look like everything else. A look is worked out from
what the nation may use, never stored in the soldier or citizen, so switching back and forth harms nothing.

### The work
The skins are drawn by our own scripts (`tools/gen_skins.py`, `tools/gen_soldier_skins.py`, `tools/gen_soldier_gear.py`),
so the new looks are new patterns in those, checked against period plates and photographs. No skins are taken from others.
About 180 citizen skins and 300 or fewer soldier skins for each look, with their hats and gear. Each stage of the tree
brings its own look: the 1836 one comes with stage 1.

## Whose equipment each culture uses

The 14 playable cultures. India is native peoples, not a playable culture (decided 13 and 15 December 2026).

Rule (decided): a nation has its own weapon where it historically had one. Where it had none, it gets that of a major nation
that traded with it or armed it. *Italics* = bought, licensed or given by this rule. From memory: each entry is checked
against sources before its model is made.

| Culture | Magazine rifle | Machine gun | Quick-firing gun | Tanks | Fighter |
|---|---|---|---|---|---|
| British | Lee-Enfield | Vickers | 18-pounder | Mark IV, Whippet | Sopwith Camel |
| American | Springfield 1903 | Browning 1917 | *French 75* | *Renault FT*, *Mark V* | *SPAD XIII* |
| French | Lebel | Hotchkiss | 75 mm 1897 | Schneider, Renault FT | SPAD XIII |
| German | Gewehr 98 | MG 08 | 77 mm | A7V | Fokker D.VII |
| Austro-Hungarian | Mannlicher 1895 | Schwarzlose | 8 cm M.5 | *A7V (German)* | *Albatros D.III (German, own licence)* |
| Italian | Carcano | Fiat-Revelli | *Krupp 75 mm* | Fiat 2000, *Renault FT* | *Hanriot HD.1 (French)* |
| Spanish | *Mauser 1893 (German)* | *Hotchkiss (French)* | *Schneider 75 mm (French)* | *Schneider, Renault FT (French)* | *SPAD XIII (French)* |
| Russian | Mosin-Nagant | Maxim 1910 | 76 mm 1902 | *Mark V (British), Renault FT* | *Nieuport 17 (French)* |
| Swedish | *Mauser 1896 (German)* | *Schwarzlose (Austrian)* | *Krupp 75 mm (German)* | *LK II (German)* | *Phoenix D.III (Austrian)* |
| Dutch | *Mannlicher 1895 (Austrian)* | *Schwarzlose (Austrian)* | *Krupp 75 mm (German)* | *Renault FT (French)* | *Fokker D.VII (German)* |
| Ottoman | *Mauser 1903 (German)* | *MG 08 (German)* | *Krupp 75 mm (German)* | *A7V (German)* | *Albatros D.III (German)* |
| Latin American | *Mauser 1909 (German)* | *Maxim (German)* | *Krupp 75 mm (German)* | *Renault FT (French)* | *SPAD XIII (French)* |
| Japanese | Arisaka 38 | Type 3 | *Krupp 75 mm, Type 38* | *Mark IV, Whippet (British)* | *SPAD XIII (French)* |
| Chinese | Hanyang 88 *(German pattern)* | *Maxim (German, British)* | *Krupp 75 mm (German)* | *Mark IV (British), A7V (German)* | *Sopwith Camel (British)* |

- Lorries, armoured cars, heavy guns, late ships, grenades and mortars get the same table before their stage.
- A bought vehicle wears its user's paint, markings and flag, and its user's crew in their own uniform.
- Where a culture has two tanks, the player chooses which the factory makes.
- Weapons of one kind are close in strength; what differs is small and true to them (Lebel slower to load, Mark IV slow but
  heavily armed, Renault FT light and quick to build). No culture is weak for its history.
- The nation's own factories make the foreign pattern under licence, so nobody depends on an absent player for it.

### Paint and markings for tanks and planes
Decided: a player chooses a ready paint scheme and markings for the nation's tanks and planes, or makes their own.

- **Ready schemes:** each culture starts with its historical ones (British khaki brown and the Solomon four-colour pattern,
  French green, ochre and brown with black edges, German three-colour and late-war patches, sand, winter white, plain grey).
  Every nation may use any of them.
- **Ready markings:** crosses, roundels, stars, red-white-red bars, the nation's flag, tactical signs, numbers and names.
- **Own scheme:** an editor like the flag designer: base colour, up to three more colours, a pattern (patches, stripes, splinter,
  blotches, edged), its size and turn, then markings placed on front, sides, turret and rear. The tank turns in the preview.
  Saved by name, shared as a short text code like a flag.
- **Who decides:** the leader (or a council member with the army) sets the nation's scheme; a tank regiment may have its own.
  AI-led states take their overlord's or the culture's.
- **Painted in the field:** tanks change when the regiment is at rest and supplied, not in a battle.
- **Looks only:** camouflage gives no advantage in a fight, so nobody must choose an ugly one. Wrecks keep their paint.
- **How:** a scheme is a short text, not a picture: nothing is uploaded, it costs the server almost nothing and can't carry an
  unwanted image. Each tank and plane model needs a paint mask made with it.
- **Planes** use the same editor, with their own parts (upper wing, lower wing, fuselage, tail, engine cowling) and patterns
  (lozenge cloth, clear-doped linen, olive drab, two and three colour patches, silver). Ready markings: roundels, crosses, rudder
  stripes, squadron badges and letters. A squadron may have its own scheme, and an ace his own plane's colours.
- Planes can always be told apart: the nation's marking stays on the wings whatever the scheme, at a size that can be seen.
- Armoured cars and lorries can use the same editor later.

## Quality of models and skins

The measure is what the mod has now: nothing plainer goes in, and placeholders never reach a playtest.
- **Vehicles, guns, ships, aircraft:** smooth low-poly models with real proportions, from plans and photographs, in the same
  way as the present ones: meshes whose licence allows it (credited), or our own in Blender. No rips from games or other mods.
- **Moving parts:** tracks, wheels, turrets, propellers, recoil, crews in place; wrecks; a simpler form for far away.
- **Skins:** drawn by the present skin scripts with the same shading, faces and separate hats and gear.
- **Check:** every model is set beside its references and today's models in a picture, and shown to you in sheets before its
  stage is released. What you don't like is done again.

About 4 tank hulls for stage 4's first release (Mark IV, A7V, Renault FT, Whippet) already serve every culture but a few
extras (Schneider, Mark V, Fiat 2000, LK II), which follow.

## Military branches

Years are when a technology costs its plain price. *(have)* = the mod already has the thing and it only gets a lock.
*(archive)* = code exists in `archive/ww2` and has to be brought back and changed. *(new)* = to be made.

### Infantry
| Year | Technology | Gives |
|---|---|---|
| 1836 | Smoothbore musket | start *(new weapon, a weaker musket)* |
| 1849 | Rifle-musket | Enfield, Springfield, Lorenz *(have)* |
| 1857 | Sharpshooters | telescope rifle *(have)* |
| 1866 | Breech-loader | Chassepot, Martini-Henry, Mauser 71 *(have)* |
| 1886 | Magazine rifle | Lebel, Lee-Metford, Gewehr 88: faster fire, smokeless *(new)* |
| 1889 | Machine gun | Maxim sections *(archive, new model)* |
| 1915 | Grenades | close assault *(archive)* |
| 1915 | Trench mortar | *(archive, new model)* |
| 1917 | Storm troops | assault unit *(new)* |

### Artillery and fortification
| Year | Technology | Gives |
|---|---|---|
| 1836 | Bronze cannon | start *(have)* |
| 1855 | Rifled guns | iron and rifled field guns *(have)* |
| 1864 | Steel breech-loading guns | *(have)* |
| 1874 | Barbed wire | *(new)* |
| 1897 | Quick-firing gun | the French 75 and its like *(new)* |
| 1909 | Heavy howitzer | *(new)* |
| 1914 | Siege howitzer | *(new)* |
| 1916 | Long-range heavy gun | *(new)* |
| 1915 | Anti-aircraft gun | *(archive, new model)* |

### Navy
Decided: every tier has a transport, a light and a heavy ship.

| Tier | Transport | Light | Heavy |
|---|---|---|---|
| 1 Sail (1836) | Clipper *(have)* | Frigate *(have)* | Man-of-war *(have)* |
| 2 Steam and iron | Steam clipper, 1845 *(have)* | Steam corvette, 1855 *(new)* | Ironclad, 1860 *(have)* |
| 3 Steel | Steel steamer, 1881 *(new)* | Torpedo cruiser, 1886 *(new)* | Battleship, 1892 *(new)* |
| 4 Great War | Troopship, 1912 *(new)* | Destroyer, 1907 *(new)* | Dreadnought, 1906 *(new)* |

- **Transport:** carries troops, guns, settlers and goods; hardly armed. Each tier carries more and goes faster.
- **Light:** fast and cheap; scouts, hunts transports, escorts. From tier 3 it has torpedoes, a danger to heavy ships near by;
  in tier 4 it hunts submarines.
- **Heavy:** armour and big guns, slow to build and very dear; rules the battle and shells the coast.
- **Besides the tiers:** the Monitor (1862, *have*), a coast defence ship; the submarine (1906).
- A technology for each ship. The light and heavy ship of a tier need its transport's engines first.

### Motor war
| Year | Technology | Gives | Needs |
|---|---|---|---|
| 1909 | Aeroplane | scouting aircraft *(archive, new model)* | Petrol engine |
| 1914 | Armoured car | *(new)* | Lorry |
| 1915 | Fighter | *(archive, new model)* | Aeroplane, Machine gun |
| 1916 | Tank | Mark IV, A7V *(archive, new models)* | Armoured car, Open-hearth steel |
| 1917 | Light tank | Renault FT *(new)* | Tank |

## Order of work

1. **The tree itself:** research points, screen, the off switch and age limit, locks on what the mod already has, hidden
   resources, saving, AI-led states, 1836 looks, the first two manuals. Tested by switching off, on and back an age in a
   world in use.
2. **1870 to 1913, peace:** building levels, oil and the other resources, power, lorries, farming, towns, 1890 clothing.
3. **1870 to 1913, war:** open order, fire and movement, magazine rifles, machine guns, quick-firing guns, divisions,
   field entrenchments and single trench lines, ring forts, khaki.
4. **1914 to 1918 on land:** trench systems and trench warfare, grenades, mortars, gas masks, deep defence, infiltration,
   armoured cars, tanks.
5. **Aircraft:** reconnaissance planes, fighters, balloons, airfields, anti-aircraft guns. Until then artillery is spotted by
   regiments only.

6. **The later navy:** tiers 3 and 4 (steel steamer, torpedo cruiser, battleship, troopship, destroyer, dreadnought), the steam
   corvette, refits and submarines. Submarines need new rules: diving, being unseen, torpedoes, being hunted.

Single trench lines come in stage 3 so that digging, path finding and holding a line are proved before three-deep systems.

## Open

Nothing is waiting for an answer. The numbers are first guesses, to be changed after each playtest.

## Giving technologies to existing worlds

When the tree is first turned on in a world, each nation gets every technology behind what it owns then: weapons in stock or
with its regiments, ships, railways, buildings and recipes in use, and whatever those technologies need. The rest it
researches. This is done once for each nation and written to its log.

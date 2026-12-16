# Settings and keys

Everything a player or a server owner can change without touching the code: the config files and the keys.

## The config files

- `config/octocraft-common.toml`: the game rules below (the server's copy counts in multiplayer).
- `config/octocraft-client.toml`: this computer's own view (distant land, seasonal tint).

Each option is also explained in the file itself. Every option in the code is listed here (generated from
`OctoConfig.java` and `OctoClientConfig.java`; keep the two in step when adding one).

## Game (server) options: `OctoConfig`

| Section | Option | Default | What it does |
|---|---|---|---|
| towns | `charterFoundsTowns` | true | Using a Town Charter on the ground places a new prebuilt town centre. If false, charters only take over world-generated town centres. |
| towns | `generateTownCentres` | true | Abandoned town centres generate in the world (new chunks only); take one over with a Town Charter. |
| towns | `minChunksBetweenTowns` | 13 | Minimum distance between town centres, in chunks. At 13 two cities (claim radius 6) never overlap; two metropolises (radius 8) may meet, and the town that grows second stops at the other's border. |
| towns | `growthSeconds` | 20 | Seconds between population changes. |
| towns | `citizensPerTown` | 24 | Most walking citizens shown per town (one per inhabitant up to this). 0 = none. |
| towns | `townsNeedNation` | true | Founding or taking over a town needs a nation (the first town becomes its capital). If false, players without a nation own towns personally (for testing the city builder alone). |
| towns | `citizenSpeed` | 1.7 | How fast townspeople walk (and workers carry goods to and from the stockpile), times the base pace. Crews boarding vehicles and soldiers are not affected. |
| towns | `foodConsumption` | 0.5 | How much food townspeople eat, times the old rate (0.2 units a person a minute). 0.5 halves it. Hunger, growth and the food readouts all follow it. |
| towns | `seaClaimDepth` | 3 | How many chunks out to sea a nation may claim from its own coast (for ports, docks and fisheries). Open sea further out can't be claimed. Coastal water doesn't count toward the claim cap. |
| towns | `ruralBuildRange` | 2048 | Farms, mills, works, mines and other worked sites may be built on the nation's land outside the towns; at most this many blocks from the centre of the town that works them (its workers walk there). |
| construction | `ticksPerBlock` | 4 | Game ticks per block placed at a construction site (20 ticks = 1 second). |
| construction | `requireMaterials` | true | Construction consumes the building's cost from the town stockpile. |
| construction | `roadMaxGrade` | 0.3 | The steepest a road or railway climbs, in blocks per block (0.3: 9 blocks over 20, 22 over 64, counting roadMaxBump). Steeper ground gets viaducts, cuttings and tunnels, or refuses the road with roadStructures off. |
| construction | `roadStructures` | true | Roads and railways cross steep valleys on viaducts and go through hills in cuttings and tunnels. Off: steep ground refuses the road. |
| construction | `roadMaxBump` | 3 | Height a road may always rise or fall, however short (a knoll or a dip it levels out). |
| construction | `buildingMaxRelief` | 8 | A building gets a level pad: foundations down to the ground and terrain cleared above. Sites where the ground under the footprint varies by more than this many blocks are refused as too rough. |
| production | `retoolMinutes` | 5.0 | Minutes of work a production line needs after switching products to reach full output (it starts at 25 %; a product of the same family keeps 60 % of the old efficiency). 0 = instant. |
| production | `productionRate` | 0.8 | Multiplies the output rate of every production line (farms, mines, mills, works, armouries...). 1 = the rates in the building data; the default 0.8 is a fifth slower. |
| map | `scale` | 1000 | Scale of the Earth map the world was made from (1:N; 1000 = earth_1-1000). Places the real resource deposits (data/*/resource_deposit) on the map. Server and clients must agree. |
| resources | `depositOutput` | 1.0 | Multiplies the output of every mine, well and plantation on a deposit. Deposits never run out; raise this for bigger armies on the same map. |
| resources | `depositSize` | 1.0 | Multiplies the size of every deposit (1 = real size at the map scale). Larger = more room for mines on each field. Server and clients must agree. |
| combat | `shellBlockDamage` | true | Gun rounds damage the world: armour-piercing shot breaks the block it hits, high explosive blows a small hole. |
| combat | `vehicleCrush` | true | Driven vehicles flatten what's soft in their way: plants and crops. |
| tools | `veinMiner` | true | Vein mining: break an ore or a log while sneaking and the touching blocks of the same kind come too (each one wears the tool and costs hunger; claims and protection apply to every block). |
| tools | `veinMinerMax` | 64 | Most blocks one vein-mined break takes, the first included. |
| seasons | `enabled` | true | Seasons and regional weather: a calendar from 1 March 1836, rain, snow and storms that differ by region and climate (no snow in Africa or India's plains, monsoons, dry seasons), winter snow and ice that melt in spring. Looks only: farming, food, armies and towns are not affected. False = vanilla's one weather for the whole world. |
| seasons | `year_days` | 24 | Minecraft days in a year (two months a day at 24: six days a season). Server and clients must agree. |
| travel | `enabled` | true | Fast travel: players take the train between their (and allies' / trade partners') railway stations and ships between ports, waiting out the journey on a progress screen. |
| travel | `timeScale` | 1.0 | Journey times, times this. 1 = trains at 40 blocks a second, ships at 24 (plus 4 s at each boarding); 0.5 halves every journey, 2 doubles it. |
| travel | `maxSeconds` | 30 | The longest a journey may take, in seconds, however far. 0 = no limit. |

## Client options: `OctoClientConfig`

| Section | Option | Default | What it does |
|---|---|---|---|
| distant_view | `lod_chunks` | 256 | How far Distant Horizons (bundled with Octocraft) draws the land, in chunks (256 = about 4 km, what a pilot sees at altitude). Only applied while you haven't set your own LOD distance in Distant Horizons' menu. 0 leaves it alone. |
| distant_view | `distant_generation` | true | Let Distant Horizons generate far-off land that no one has visited yet (on the Earth map the land already exists, so this mostly matters beyond its edges). |
| seasons | `tint` | true | Tint grass and leaves by season and climate: autumn golds and reds in temperate woods, browned grass in dry seasons and Mediterranean summers, lush green in the wet season. |

## Keys

Under Options, Controls:

- "Octocraft": the strategic map (M), the world map (N), eagle view (B), crew view (V), binoculars (C), reload (R).
- "Octocraft: commander's map, army": every one-key army order and drill command on the commander's map, and the
  keys help (F1).
- "Octocraft: commander's map, navy": every one-key order to ships in a sea battle.

The commander's map keys only work on the strategic map and the world map, with their layer (Army or Navy) showing
and divisions or ships selected, so the same letter can mean one thing to the army and another to the fleet, and
the in-game keys (L for advancements, Q to drop, E for the inventory...) are unaffected. The Controls screen may
still mark them red as clashing with those; they don't.

On the map, F1 (or "?", or the "?" tab beside Army / Navy / Barracks) shows the keys of the layer showing, as
currently bound. Every order button's tooltip names its key too.

### Army layer (defaults; divisions selected)

| Key | Does |
|---|---|
| H / V / T / F | Hold / Move / Attack / Fall back (then click the place) |
| B / P | Defend a line / Patrol (click its points, right-click to finish) |
| R / G / X | Redeploy / Fire mission / Stop |
| L / C / Q / K | Form line / column / square / skirmish order |
| U | Limber or unlimber the guns |
| Y / O | Fire by rank or at will / hold fire |
| I / N / J | Guard / loose order / at the double |
| E / Z | Face / charge (then click) |
| Backspace | Drop the last queued order |

### Navy layer (defaults; ships in battle selected)

| Key | Does |
|---|---|
| 1 / 2 / 3 / 4 | Round / chain / grape / shell |
| F | Fire at will or hold fire |
| L / K / J | Line ahead / line abreast / screen |
| H | Heave to |
| C / G / B / T | Close with / keep off / board / follow (then click a ship) |
| R | Break off and run |
| E / Z | Sail, steam or both / full or half ahead |
| X | Hand her back to the admiral |
| Delete | Scuttle her |

### Fixed keys (not rebindable)

| Key | Does |
|---|---|
| Ctrl+1-9 / Shift+1-9 | Make / select a control group |
| Ctrl+A | Select all your divisions (army) or ships in battle (navy) |
| Ctrl+G / Ctrl+U | Put the selection in a new army group / take it out |
| Shift | With an order or a formation: after the queued orders |
| F R H D | With squads picked: fire at will / return fire / hold fire / the division's rules |
| Esc | Cancel the order waiting for its place (then: close the map) |
| Enter | Finish a line, a patrol or an area being drawn |
| R / Delete | Over a drawn area, nothing selected: rename / remove it |
| 1-5 | Map mode (1 political, 2 terrain, 3 resources, 4 supply, 5 diplomacy; the world map has 1, 2 and 5) |
| W A S D, Q / E | Pan, turn the strategic view (a key just used for an order doesn't also pan or turn) |

Which key wins when two could apply: the keys help first, then the navy layer's battle keys (so 1-4 load shot,
not change the map mode, while ships are selected), then squads, then drawn areas, then the army's drill and
orders, then the map itself (map modes; M or N closes the map, but with divisions selected N is "loose order").

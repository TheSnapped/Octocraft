# Resources and heavy industry

Every raw material of the game comes from **real 1850-1880 workings and growing regions** on the Earth map: 41
resources, from coal, iron and copper to cotton, guano and whaling grounds. The five basic materials (timber, stone,
clay, sand, iron ore) can still be gathered anywhere (see TOWN_BUILDING.md, Jobs), so a first settlement never
needs a deposit. (The chain tables further down still describe the earlier WW2-era heavy industry.)

## Deposits

`data/octocraft/resource_deposit/<resource>.json`: name, map colour, and a list of deposits with real longitude /
latitude, `radius_km`, `richness` (roughly the field's share of 1850-1880 output; 1 = average) and optionally
`discovered`. `town/Deposits.java` projects them onto the map through `world/MapScale` (x = lon * K, z = -lat * K *
lat scale), so they follow the map scale.

### Who writes which file

| Files | Written by | Change them in |
|---|---|---|
| iron, coal, copper (the real fields) | hand | the JSON |
| gold, silver, tin, lead, zinc, sulphur, saltpetre, salt, kaolin, olives, cattle, jute, palm_oil, cochineal, madder, logwood, quinine, gum_arabic, camphor, naval_timber, tar, furs, whaling, guano, ivory | `tools/period_resources.py` | `DEPOSITS` there, then `python tools/period_resources.py --deposits` |
| cotton, tobacco, opium, sugar, coffee, tea, spices, indigo, cocoa, silk, rice, wine, rubber | `tools/period_economy.py` | `DEPOSITS` / `RUBBER` there |
| the "... (low-grade)" fields of iron, coal, copper, lead, zinc, tin, sulphur, saltpetre, naval timber | `tools/lowgrade_deposits.py` (run at the end of `period_resources.py`) | `REGIONS` there |

`period_resources.py --deposits` writes only the deposits; a full run also rewrites buildings, item models and lang
that have changed since, so use the switch. Both deposit tools are idempotent: a rerun gives the same files, and
the low-grade fields are dropped and re-added without touching the real ones.

### The 1850-1880 basis

| Resource | Real fields | Leading fields (richest) |
|---|---|---|
| Coal | 152 | Northumberland and Durham, South Wales, Pennsylvania anthracite, the Ruhr, Yorkshire, Hainaut, Pittsburgh, Lancashire, Scotland, Upper Silesia, Nord-Pas-de-Calais, Saar, Liege, the Donets, Bohemia |
| Iron ore | 116 | Cleveland, Cumberland and Furness, Scottish blackband, Lorraine minette, Bergslagen, the Middle Urals, Marquette, Bilbao, the Black Country, Siegerland, Styria, Cornwall (Pa.), Iron Mountain (Mo.), the Adirondacks |
| Copper | 51 | Chile's Norte Chico, Cornwall and Devon, Keweenaw, Rio Tinto, Moonta, Mansfeld, El Cobre, Namaqualand, Dongchuan, the Urals |
| Lead / zinc | 21 / 9 | Linares, the North Pennines, Cartagena, the Upper Mississippi, Missouri, the Harz, Sardinia, Upper Silesia; zinc in Upper Silesia, Vieille Montagne, Reocin, Franklin |
| Gold / silver | 25 / 20 | California, Victoria, the Witwatersrand (1886); the Comstock, Zacatecas, Guanajuato, Leadville |

The rules:

- **No 20th-century finds.** Fields first found after 1900 are gone (Pilbara, Kursk, Labrador, Campine, Pechora,
  the Copperbelt, Bowen Basin, Ordos, Cerrejon, ...), as are fields worked only in the 20th century (Chuquicamata,
  El Teniente, Powder River, Sishen, Mount Isa, Outokumpu, ...). Lapland's ore, known since the 1600s but railed
  out only from 1888, is kept small (0.8).
- **Found 1850-1900: kept, with the year.** `"discovered"` holds the real year, shown on the map tooltip as
  "found 1859" (Comstock 1859, Witwatersrand 1886, Mesabi 1890, Cleveland 1850, Krivoy Rog 1866, Broken Hill
  1883, ...). It is only a label: the field produces from the start, at a richness at or below the period's
  leaders.
- **Period names.** No Rhodesia, Soviet or Copperbelt names: Katanga (Garenganze), Zambezi plateau, Ostrau-Karwin,
  Mecsek (Funfkirchen), Heraclea (Zonguldak), Petroseny, Alaska (Russian America to 1867).
- **Richness.** The fields that led in 1850-1880 are the richest (2-2.6); small real workings are 0.4-1.0.
- **Low-grade fields** (richness 0.3-0.6, a few hundred km across) cover every continent's real mineral and forest
  belts, minus those known only from 20th-century finds.
- **On land.** Every centre except whaling grounds and guano islands lies on land on the 1:500 map's sea mask
  (`seamask.png`, one pixel per chunk; block x = lon * K, z = -lat * K * 1.000576, K = 73728 / 360).
- **Valid.** lon -180..180, lat -60..85, `radius_km` 15-450, richness 0.2-3, names unique within a file.

### Playability: iron and coal for every player region

So that a nation anywhere in Europe or North America can make iron, nearly every populated part of both has an
iron field and a coal field within about 300 km, using **small real workings** at richness 0.4-1.0 where the real
ones were small: bog iron (Achterhoek, Jutland, Lusatia, Masuria, Livonia, Polesie, Saint-Maurice), charcoal-iron
districts (Haute-Marne, Berry, Perigord, Juniata, Hanging Rock, the Western Highland Rim, Salisbury), the old
ironworks of Asturias, Leon, Elba, Sardinia, Calabria, Samokov, Demirkoy, Marmora, Tula and Bryansk, and small
collieries and lignite pits (Castlecomer, Arigna, Pictou, Grand Lake, the Hocking Valley, Richmond, Deep River,
Valdarno, Agnana, Senjski Rudnik, Pernik, Borovichi, Skane, Bornholm). Copper, lead, sulphur (native and
pyrites), saltpetre and naval timber have real workings on both continents.

Where no coal was worked at all, **peat** stands in, named as such (south and west Norway, Sweden, Finland,
Lithuania and White Russia, northern Russia, the Volga, the Saint Lawrence): peat was the real local fuel there.
Low-grade belts (Gulf coastal plain, Sierra Madre Oriental, southern Mexican highlands, Arizona and southern
California, the northern Rockies) fill some of the gaps that had no real workings.

Checked against 124 European and 88 North American towns of the period: a real iron field lies within 300 km of
116 and 56 of them, a real coal field within 300 km of 117 and 68. Places still more than 300 km from any field,
counting low-grade ones, had neither in the period: the lower Volga (Saratov, Samara, Astrakhan, Orenburg),
Florida and coastal Georgia, the Yucatan and Sonora, El Paso, southern California and Arizona (coal), Guadalajara
(coal), the northern plains (Omaha, Des Moines, Minneapolis, Winnipeg), Newfoundland (coal).

Deposits **never run out**: a mine produces for ever, so the limits are workers, mines and transport, never
exhaustion. Abundance knobs (common config `[resources]`): `depositOutput` multiplies every extraction building's
output, `depositSize` enlarges every field (room for more mines). Both default 1 (realistic).

### The basic materials

Timber, stone, clay, sand and iron are gathered by villagers anywhere (TOWN_BUILDING.md, Jobs), at a rate set by
the town's **real terrain** (survey of its land): forests give wood, mountains and rugged land stone and iron,
rivers and wetlands clay, coasts and deserts sand. So these are realistically placed too, and can't run out.
An **Iron Mine** on an iron ore field produces far more than gathering (8 raw iron per 20 s x richness); a
**Copper Mine** on a copper district gives raw copper, smelted in a **Copper Smelter**.

`tools/render_resource_map.py <out>` draws the whole map and close-ups of each region with every deposit.

A deposit is richest at its centre and thins out smoothly to nothing at its edge (1 - (d/r)^3: 88 % of its
richness half way out, 66 % at 70 %, 27 % at 90 %), so siting a mine near the middle pays. Besides the real
workings, every continent has large, poor fields (richness 0.3-0.6, a few hundred km across) of the strategic
resources (iron, coal, copper, lead, zinc, tin, sulphur, saltpetre, naval timber) over its real mineral and
forest belts, named "... (low-grade)" (`tools/lowgrade_deposits.py`, also run by `tools/period_resources.py`).
Extraction buildings
(`"deposit": "<resource>"` in town_building JSON) can only be placed with their centre on one, anywhere in the
nation's territory (`"national": true`), and produce at speed x richness. The world map's **Resources** button
shows every deposit (hover for name and richness).

### Seeing a deposit on the ground

`world/DepositMarks.java` paints surface signs the first time a chunk inside a deposit loads (more toward the
rich middle, fewer toward the edge; only natural ground with nothing built on it; each chunk once, remembered in
saved data `octocraft_deposit_marks`):

| Deposit | On the ground |
|---|---|
| Oil | tar seeps (**Oil Seep** block, slows you like mud) ringed with stained ground and dead bushes |
| Bauxite | patches of red **Bauxite Earth** |
| Coal | bare-rock exposures with coal ore, an outcrop standing a block or two proud of the turf |
| Natural rubber | extra jungle trees |
| Iron ore | outcrops of iron ore ringed with rust-red ground |
| Copper | outcrops of copper ore |
| Tungsten | white quartz outcrops with dark **Wolframite Ore** |

Textures: `tools/gen_block_textures.py`. Preview: `tools/preview_deposits.py <out dir>`.

## The chains

| Step | Building | Recipe per cycle | Power | Tier |
|---|---|---|---|---|
| Extract | Coal Mine | -> 6 coal (20 s, 8 workers) | | settlement |
| Extract | Iron Mine | -> 8 raw iron (20 s, 8) | | settlement |
| Extract | Copper Mine | -> 6 raw copper (20 s, 8) | | settlement |
| Copper | Copper Smelter | 3 raw copper + 1 coal/charcoal -> 3 copper | | settlement |
| Extract | Oil Well | -> 2 crude oil (20 s, 4) | | settlement |
| Extract | Bauxite Mine | -> 4 bauxite (20 s, 6) | | settlement |
| Extract | Tungsten Mine | -> 3 wolframite (20 s, 8) | | settlement |
| Tungsten | Tungsten Mill | 4 wolframite + 1 coke -> 2 ferro-tungsten (30 s) | 10 MW | town |
| Extract | Rubber Plantation | -> 3 latex (30 s, 10) | | settlement |
| Coke | Coke Ovens | 4 coal -> 3 coke | | settlement |
| Steel | Steelworks | 3 raw iron + 2 coke -> 3 steel | 5 MW | town |
| Fuel | Oil Refinery | 4 crude -> 3 fuel | 5 MW | town |
| Fuel (synthetic) | Synthetic Fuel Plant | 8 coal -> 2 fuel (30 s) | 20 MW | city |
| Aluminium | Alumina Works | 4 bauxite + 1 coal -> 2 alumina | 5 MW | town |
| Aluminium | Aluminium Smelter | 2 alumina + 1 coke -> 1 aluminium (30 s) | 40 MW | city |
| Rubber | Rubber Works | 3 latex -> 2 rubber | | settlement |
| Rubber (synthetic) | Synthetic Rubber Plant | 4 coal + 2 cobblestone (limestone) -> 1 rubber (30 s) | 25 MW | city |
| Power | Power Station | 2 coal/charcoal per 20 s -> 40 MW | | town |
| Power | Hydroelectric Plant | -> 60 MW, on a river (`needs_water`) | | town |

Coke ovens and the synthetic plants need **mined coal** (`minecraft:coal`): charcoal still fuels kilns, foundries
and power stations, but a nation without a coalfield cannot make steel or synthetics without importing coal.
Aluminium has no substitute: bauxite must be owned or traded. Neither has tungsten: every batch of
armour-piercing shells takes one ferro-tungsten (the hard core of the shot). China held most of the world's 1939
wolfram; in Europe only Portugal and Spain had much, so a European war economy has to trade or capture it.

## Power

Each town has its own power: `"power"` effects of its completed plants (a plant with a production line only while
it's fuelled and staffed). Production lines with `"power": N` take N MW in build order while they run; when the
town runs short, the later lines stop with "No power". The town view's top bar shows used/available MW.

## Items and art

New items (`registry/ModItems.java`): coke, steel ingot, crude oil (barrel), fuel (canister), bauxite, alumina,
aluminium ingot, latex, rubber. Steel and aluminium ingots count as **metal** building supply. Icons are generated
by `tools/gen_item_textures.py`; the buildings by `tools/bld_resources.py` (structures `resources/*`).
`tools/render_structures.py <out> [filter]` renders isometric previews of any generated building with the game's
textures (needs `gradlew build` first for the client resources jar).

## Not done yet

- Ammunition, tanks and aircraft production (next): these materials are their inputs.
- Moving materials between towns is by players (and later convoys); each town's industry uses its own stockpile.

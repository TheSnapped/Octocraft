# Strategic resources and heavy industry

Coal, oil, bauxite (aluminium), tungsten and natural rubber come from **real 1939 deposits** on the Earth map; steel, fuel,
aluminium and rubber are made from them by heavy industry. The five basic materials (timber, stone, clay, sand,
iron ore) can still be gathered anywhere (see TOWN_BUILDING.md, Jobs), so a first settlement never needs these.

## Deposits

`data/octocraft/resource_deposit/<resource>.json`: name, map colour, and a list of deposits with real longitude /
latitude, `radius_km` and `richness` (roughly 1939 output; 1 = average). `town/Deposits.java` projects them onto
the map with the same projection as the map pipeline (`map.scale` in the common config, default 1:1000).

| Resource | Deposits | Examples |
|---|---|---|
| Coal | 94 | Ruhr, Silesia, Donbas, Kuzbass, Shanxi, Wales, Yorkshire, Appalachia, Powder River, Bowen Basin |
| Iron ore | 47 | Lorraine minette, Kiruna, Krivoy Rog, Kursk, Magnitogorsk, Mesabi, Itabira, Singhbhum, Pilbara |
| Oil | 95 | Baku, Grozny, Ploiesti, Texas, Maracaibo, Khuzestan, Kirkuk, Burgan, Ghawar, Volga-Urals, Palembang |
| Bauxite | 41 | Provence, Bakony, Dalmatia, the Guianas, Jamaica, Guinea, Weipa, Darling Range |
| Copper | 43 | Katanga, Northern Rhodesia, Chuquicamata, El Teniente, Arizona, Butte, Sudbury, Rio Tinto, Urals |
| Tungsten | 28 | Jiangxi, Hunan, Mawchi, Tavoy, Sangdong, Panasqueira, Galicia, Quimsa Cruz, Pine Creek, King Island, Tyrnyauz |
| Natural rubber | 27 | Malaya, Sumatra, Java, Ceylon, Indochina, Liberia, Congo, Amazonia; guayule, kok-saghyz |

Deposits are **real geology**: those worked by 1939, and those found later (`"discovered": 1948`, shown on the
map as "found 1948"). Every centre is checked to lie on land in the map's sea mask. Deposits **never run out**:
a mine produces for ever, so the limits are workers, mines, power and transport, never exhaustion.

Abundance knobs (common config `[resources]`): `depositOutput` multiplies every extraction building's output,
`depositSize` enlarges every field (room for more mines). Both default 1 (realistic).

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

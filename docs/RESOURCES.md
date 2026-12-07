# Strategic resources and heavy industry

Coal, oil, bauxite (aluminium) and natural rubber come from **real 1939 deposits** on the Earth map; steel, fuel,
aluminium and rubber are made from them by heavy industry. The five basic materials (timber, stone, clay, sand,
iron ore) can still be gathered anywhere (see TOWN_BUILDING.md, Jobs), so a first settlement never needs these.

## Deposits

`data/octocraft/resource_deposit/<resource>.json`: name, map colour, and a list of deposits with real longitude /
latitude, `radius_km` and `richness` (roughly 1939 output; 1 = average). `town/Deposits.java` projects them onto
the map with the same projection as the map pipeline (`map.scale` in the common config, default 1:1000).

| Resource | Deposits | Examples |
|---|---|---|
| Coal | 40 | Ruhr, Silesia, Donbas, Kuzbass, South Wales, Yorkshire, Pennsylvania, Fushun, Kyushu, Jharia |
| Oil | 44 | Baku, Grozny, Ploiesti, East Texas, Oklahoma, California, Maracaibo, Khuzestan, Kirkuk, Palembang |
| Bauxite | 19 | Provence, Bakony, Dalmatia, Istria, Parnassus, Dutch and British Guiana, Arkansas, Tikhvin |
| Natural rubber | 14 | Malaya, Sumatra, Java, Ceylon, Indochina, Liberia, Belgian Congo, Amazonia |

A deposit gives full richness in its inner 70 %, fading to nothing at its edge. Extraction buildings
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

Textures: `tools/gen_block_textures.py`. Preview: `tools/preview_deposits.py <out dir>`.

## The chains

| Step | Building | Recipe per cycle | Power | Tier |
|---|---|---|---|---|
| Extract | Coal Mine | -> 6 coal (20 s, 8 workers) | | settlement |
| Extract | Oil Well | -> 2 crude oil (20 s, 4) | | settlement |
| Extract | Bauxite Mine | -> 4 bauxite (20 s, 6) | | settlement |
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
Aluminium has no substitute: bauxite must be owned or traded.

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

# Culture buildings and national landmarks

Every culture has one building of its own (on top of the normal build list) and one national landmark. Both are
ordinary town buildings (`data/octocraft/town_building/<id>.json`) with three extra fields:

- `"cultures": ["british"]`: only towns of these cultures may build it (the nation's culture; a town without a nation
  uses its own style). The build menu hides it from everyone else and the server refuses it.
- `"service_as": ["pub"]`: the building also counts as these building ids for the happiness needs (an Opera House
  gives leisure like a pub, a Hamam healthcare like a clinic).
- `"landmark": true`: a national landmark. One per nation, only in the capital, and only once the capital is a city.
  Its bonus is in `world/Landmarks.java` (the `TABLE` at the top: every number in one place).

Landmark rules: the bonus starts when the building is finished (everyone hears "<Nation> has completed the <Landmark>.")
and lasts while the building stands and its town belongs to the nation. If the capital moves, the landmark keeps
working where it is. If its town is captured, the bonus stops, and comes back if the town is retaken (the captor
gets nothing from it). If it is pulled down or destroyed it is gone, and the nation may raise another.

## The buildings

All of them now have a generated model (the "Model" column names the generator function; `tools/gen_structures.py`
writes it to the "Save to" path). To replace one with your own build, build it in-game and save it to the path in the
"Save to" column (the structure block's name is the same path without `data/`, `structure/` and `.nbt`), then take its
function out of `buildings()` in the named module so the next generator run doesn't overwrite your file.

### Culture buildings

| Culture | Id | What it does | Save to (structure block name) | Model |
|---|---|---|---|---|
| British | `textile_mill` | Cotton, wool and flax into cloth: 15 s cycles, 5 cloth from 3 cotton (a mill: 20 s, 4) | `data/octocraft/structure/british/textile_mill.nbt` (`octocraft:british/textile_mill`) | procedural (`tools/bld_culture.py` `textile_mill`) |
| French | `ecole_polytechnique` | Education for 300 (a school: 150), +2 happiness | `data/octocraft/structure/french/ecole_polytechnique.nbt` (`octocraft:french/ecole_polytechnique`) | procedural (`tools/bld_culture.py` `ecole_polytechnique`) |
| German | `krupp_steelworks` | Steel from 3 raw iron + 1 coke (a foundry: 2 coke); gun barrels; rifled field guns on 3 steel (an armoury: 4) | `data/octocraft/structure/german/krupp_steelworks.nbt` (`octocraft:german/krupp_steelworks`) | procedural (`tools/bld_culture.py` `krupp_steelworks`) |
| Dutch | `trading_house` | A market: faith and leisure for 200, plus 20,000 storage | `data/octocraft/structure/dutch/trading_house.nbt` (`octocraft:dutch/trading_house`) | procedural (`tools/bld_culture.py` `trading_house`) |
| Italian | `opera_house` | Faith and leisure for 400 (counts as a pub), +3 happiness | `data/octocraft/structure/italian/opera_house.nbt` (`octocraft:italian/opera_house`) | procedural (`tools/bld_culture.py` `opera_house`) |
| Japanese | `silk_mill` | Raw silk into fine cloth (a luxury): 2 raw silk -> 3 fine cloth, or silk + cloth -> 2 | `data/octocraft/structure/japanese/silk_mill.nbt` (`octocraft:japanese/silk_mill`) | procedural (`tools/bld_culture.py` `silk_mill`) |
| Russian | `cossack_stanitsa` | Houses 64 soldiers; breeds cavalry remounts in 45 s on 4 wheat (a stud farm: 60 s, 6) | `data/octocraft/structure/russian/cossack_stanitsa.nbt` (`octocraft:russian/cossack_stanitsa`) | procedural (`tools/bld_culture.py` `cossack_stanitsa`) |
| Swedish | `bruk_ironworks` | Charcoal iron (3 raw iron + 1 charcoal -> 4 iron), charcoal (4 logs -> 5), Dannemora steel on charcoal; no coal or coke | `data/octocraft/structure/swedish/bruk_ironworks.nbt` (`octocraft:swedish/bruk_ironworks`) | procedural (`tools/bld_culture.py` `bruk_ironworks`) |
| Ottoman | `hamam` | Healthcare for 200 (counts as a clinic: 150), +2 happiness | `data/octocraft/structure/ottoman/hamam.nbt` (`octocraft:ottoman/hamam`) | procedural (`tools/bld_culture.py` `hamam`) |
| South American | `estancia` | Cattle: 3 beef + 2 leather a cycle (a farm: 2 + 1); charqui (jerked beef); remounts | `data/octocraft/structure/south_american/estancia.nbt` (`octocraft:south_american/estancia`) | procedural (`tools/bld_culture.py` `estancia`) |
| Chinese | `jiangnan_arsenal` | 3 rifles a cycle (an armoury: 2), gun parts, 5 shells (an armoury: 4), field guns | `data/octocraft/structure/chinese/jiangnan_arsenal.nbt` (`octocraft:chinese/jiangnan_arsenal`) | procedural (`tools/bld_culture.py` `jiangnan_arsenal`) |
| Indian | `bazaar` | A market for 200 with 2,000 storage; its weavers make fine cloth (a luxury) from cotton or silk | `data/octocraft/structure/indian/bazaar.nbt` (`octocraft:indian/bazaar`) | procedural (`tools/bld_indian.py` `bazaar`) |
| American | `grain_elevator` | 40,000 storage; wheat -> bread (6 -> 6) and maize -> cornbread with no firewood | `data/octocraft/structure/american/grain_elevator.nbt` (`octocraft:american/grain_elevator`) | procedural (`tools/bld_culture.py` `grain_elevator`) |
| Austrian | `kaffeehaus` | Faith and leisure and education for 120 (counts as a pub and a school) | `data/octocraft/structure/austrian/kaffeehaus.nbt` (`octocraft:austrian/kaffeehaus`) | procedural (`tools/bld_culture.py` `kaffeehaus`) |
| Spanish | `tobacco_factory` | 2 tobacco -> 3 cigars in 15 s (a mill: 2 in 20 s); cigarillos from tobacco and paper | `data/octocraft/structure/spanish/tobacco_factory.nbt` (`octocraft:spanish/tobacco_factory`) | procedural (`tools/bld_culture.py` `tobacco_factory`) |

### National landmarks

All cost 2,000 brick, 1,600 stone, 500 glass, 600 wood, 200 metal and 300 luxuries, need a capital city, and add 6
jobs and +3 happiness in their own town.

| Culture | Id | Bonus for the whole nation | Save to (structure block name) | Model |
|---|---|---|---|---|
| American | `white_house` | +10 happiness in every town; +30% political power | `data/octocraft/structure/american/white_house.nbt` (`octocraft:american/white_house`) | procedural (`tools/bld_landmarks.py` `white_house`) |
| British | `palace_of_westminster` | +40% order in every town; laws cost 35% less political power | `data/octocraft/structure/british/palace_of_westminster.nbt` (`octocraft:british/palace_of_westminster`) | procedural (`tools/bld_landmarks.py` `palace_of_westminster`) |
| French | `arc_de_triomphe` | +25% organisation and +15% drill for every division | `data/octocraft/structure/french/arc_de_triomphe.nbt` (`octocraft:french/arc_de_triomphe`) | procedural (`tools/bld_landmarks.py` `arc_de_triomphe`) |
| German | `brandenburg_gate` | Divisions train 45% faster; +5% division quality | `data/octocraft/structure/german/brandenburg_gate.nbt` (`octocraft:german/brandenburg_gate`) | procedural (`tools/bld_landmarks.py` `brandenburg_gate`) |
| Dutch | `royal_palace_amsterdam` | +30% treasury income; markets busier (+20% leisure in every town) | `data/octocraft/structure/dutch/royal_palace_amsterdam.nbt` (`octocraft:dutch/royal_palace_amsterdam`) | procedural (`tools/bld_landmarks.py` `royal_palace_amsterdam`) |
| Italian | `galleria_vittorio_emanuele` | +35% leisure and +35% luxuries in every town | `data/octocraft/structure/italian/galleria_vittorio_emanuele.nbt` (`octocraft:italian/galleria_vittorio_emanuele`) | procedural (`tools/bld_landmarks.py` `galleria_vittorio_emanuele`) |
| Japanese | `imperial_palace` | Factory lines retool 50% faster; +10% military factory output | `data/octocraft/structure/japanese/imperial_palace.nbt` (`octocraft:japanese/imperial_palace`) | procedural (`tools/bld_landmarks.py` `imperial_palace`) |
| Russian | `winter_palace` | Towns grow half as large again before they expect services; soldiers' pay 35% lower | `data/octocraft/structure/russian/winter_palace.nbt` (`octocraft:russian/winter_palace`) | procedural (`tools/bld_landmarks.py` `winter_palace`) |
| Swedish | `stockholm_palace` | +40% output from mines and timber camps | `data/octocraft/structure/swedish/stockholm_palace.nbt` (`octocraft:swedish/stockholm_palace`) | procedural (`tools/bld_landmarks.py` `stockholm_palace`) |
| Ottoman | `dolmabahce_palace` | +50% order in subjects' towns, +25% in the nation's own | `data/octocraft/structure/ottoman/dolmabahce_palace.nbt` (`octocraft:ottoman/dolmabahce_palace`) | procedural (`tools/bld_landmarks.py` `dolmabahce_palace`) |
| South American | `casa_rosada` | +40% output from farms and estancias (food and remounts) | `data/octocraft/structure/south_american/casa_rosada.nbt` (`octocraft:south_american/casa_rosada`) | procedural (`tools/bld_landmarks.py` `casa_rosada`) |
| Chinese | `temple_of_heaven` | Towns grow 50% faster; +4 happiness in every town | `data/octocraft/structure/chinese/temple_of_heaven.nbt` (`octocraft:chinese/temple_of_heaven`) | procedural (`tools/bld_landmarks.py` `temple_of_heaven`) |
| Indian | `taj_mahal` | +4 happiness and +20% faith and leisure in every town | `data/octocraft/structure/indian/taj_mahal.nbt` (`octocraft:indian/taj_mahal`) | procedural (`tools/bld_landmarks.py` `taj_mahal`) |
| Austrian | `schonbrunn_palace` | +20% tribute; subjects' desire for independence rises 45% slower and falls 45% faster | `data/octocraft/structure/austrian/schonbrunn_palace.nbt` (`octocraft:austrian/schonbrunn_palace`) | procedural (`tools/bld_landmarks.py` `schonbrunn_palace`) |
| Spanish | `royal_palace_madrid` | Settler convoys take 45% fewer supplies and travel 50% faster | `data/octocraft/structure/spanish/royal_palace_madrid.nbt` (`octocraft:spanish/royal_palace_madrid`) | procedural (`tools/bld_landmarks.py` `royal_palace_madrid`) |

Note: India is not a playable nation culture at present (Indian peoples are natives), so no nation builds the Bazaar or
the Taj Mahal itself. They stand ready-built in the Indian princely states instead (docs/NATIVES.md): the Taj Mahal at
Agra, bazaars in Delhi, Lahore, Lucknow, Calcutta, Bombay, Hyderabad and the other trading cities. The Temple of Heaven
stands at Peking and the Imperial Palace at Kyoto in the same way. A native state gets no landmark bonus. A nation
that conquers the town and takes over its council house gains the landmark as its own, whatever its culture, if it
has none yet (one landmark per nation still holds; with one already, the building is kept but gives no bonus).

### Other buildings with a stand-in

Not culture buildings (every culture may build them), but they also use a stand-in model for now.

| Id | What it does | Save to (structure block name) | Stand-in |
|---|---|---|---|
| `military_academy` | Officer school: one general at a time studies a skill (war.Operations.school) | `data/octocraft/structure/military/military_academy.nbt` (`octocraft:military/military_academy`) | each culture's school (`octocraft:<culture>/school`) |
| `naval_academy` | Naval officer school: one admiral at a time studies a skill (war.navy.NavalOps.school); teaches only in a town with a port | `data/octocraft/structure/military/naval_academy.nbt` (`octocraft:military/naval_academy`) | each culture's school (`octocraft:<culture>/school`) |

Each JSON lists the stand-in for every culture under `"structures"`; once the real one is built, replace the whole
map with a single `"structure": "octocraft:military/military_academy"` (as the Barracks does).

## Swapping in your own build

1. Build it in-game, put a structure block in Save mode over it and name it as in the table, e.g.
   `octocraft:british/textile_mill`. The front door faces south (+Z), like the other town buildings.
2. Save it, then copy the file from the world's `generated/octocraft/structures/british/textile_mill.nbt` to
   `src/main/resources/data/octocraft/structure/british/textile_mill.nbt`.
3. In the building's JSON (`src/main/resources/data/octocraft/town_building/textile_mill.json`) change the one line
   under `"structures"` from the stand-in to your structure:

   ```json
   "structures": {
     "british": "octocraft:british/textile_mill"
   },
   ```

   A list gives several designs to choose from: `"british": ["octocraft:british/textile_mill", "octocraft:british/textile_mill_2"]`.
4. `/reload` (or restart) and it is in the build menu. Buildings already placed keep their old model until rebuilt.

# Native peoples and native states

Natives are the game's AI "barbarian" nations (`world/Tribes.java`): spears and bows, homelands round their villages,
conquered by holding a village. This page lists who lives where after the native-states update of 0.3.0 (2026-12-13).
There are none in Europe, in Japan (but for the Ainu in the north and the Ryukyu Kingdom on Okinawa) or in the Chinese
heartland: that land is left open for players (2026-12-14). China keeps its southern provinces (Fujian and Taiwan,
Guangdong, Guangxi, Yunnan, Guizhou), the Panthays and the Miao, and the far regions (Manchuria, Dzungaria, Kashgaria,
Tibet, Kham, the Mongol banners). Worlds that already had the retired peoples lose their nations and land when they load
(`Tribes.RETIRED`); buildings already standing stay as plain blocks.

**704 peoples, 1,646 villages** (1,182 hamlets, 353 towns, 111 cities). None stand on open sea at 1:500
(`tools/map/check_villages.py`, and `placement_check.txt` from `tools/map/render_overlays.py`).

## Where the data lives

- `tools/natives.py`: the original peoples (316 peoples, 464 villages), the styles (`STYLES`), the sizes and the
  buildings by size. Running it writes `data/octocraft/native_people/*.json`, the native town styles, the native
  entries of `town_hall` / `workers_housing` / `church`, the skins of soldiers and the lang names.
- `tools/natives_data/<region>.py`: the native states and the peoples added for the world outside Europe (format in
  its `__init__.py`). Modules can add villages to older peoples (`EXTEND`) and change their style (`RESTYLE`).
- A people's JSON: `style` (its culture is `native_<style>`), `town_style` (only for states that build in a civilised
  style), `color`, `radius_km`, `villages`. A village: `name`, `lon`, `lat`, `size` (`hamlet` if absent, `town`,
  `city`) and `buildings` (town_building ids).

## Sizes and buildings

| Size | Dwellings | Town tier | Buildings for a civilised-style state | Buildings for a Sahel, Ethiopian, Persian, SE Asian or West African people |
|---|---|---|---|---|
| hamlet | 5 | settlement | none | none |
| town | 8 | settlement | market | house of worship |
| city | 12 | town | market, church (temple, mosque) | house of worship |

A village's own `buildings` come on top (the market is left out where a bazaar or a trading house stands). When the
village is founded, all of them are built finished round the council house, the largest first and then the dwellings,
each on the gentlest ground that passes the usual placement rules (land, water, slope, overlap, roads). A building
that finds no room is left out and logged (`<village> has no room for its <building>`); the village still stands.
When the village is conquered every building stays as it stands. The nation that takes over the council house gets the
town with all its buildings. New buildings follow the new owner's culture.

## Landmarks in native towns

The Taj Mahal (Agra), the Temple of Heaven (Peking) and the Imperial Palace (Kyoto) stand ready-built. Natives get no
landmark bonus. A nation that conquers the town and takes over its council house gains the landmark as its own
(`Landmarks.acquired`), whatever its culture, if it has none yet. The one-landmark-per-nation rule holds: a nation
with a landmark already keeps the building but gains no second bonus. The usual rules then apply (the bonus works while
the nation holds the town, and comes back if the town is retaken).

## Styles

| Style | Builds as | Peoples | Villages | Where |
|---|---|---|---|---|
| princely | Indian | 49 | 217 | the Indian princely states, the Company's presidency towns, Nepal, Ceylon |
| islamic | Ottoman | 43 | 191 | the Maghreb, Egypt, the Sudan, the Levant, Mesopotamia, Arabia, the Swahili coast, the Afghan emirates |
| sinic | Chinese | 12 | 93 | the southern and frontier Qing provinces, Korea (Joseon), Vietnam's court towns |
| latin | South American | 21 | 43 | indigenous pueblos and towns of Mexico, Central America and the Andes |
| daimyo | Japanese | 0 | 0 | none since 2026-12-14 (the style stays for datapacks) |
| seasian | own (new) | 43 | 130 | Siam, Burma, Laos, Cambodia, the Malay sultanates, Java, the Philippines, Madagascar (Merina) |
| persian | own (new) | 14 | 85 | Qajar Persia, Kurdistan, Bukhara, Khiva, Kokand, Herat, Xinjiang |
| sahel | own (new) | 20 | 60 | Sokoto, Bornu, Masina, the Mossi, the Bambara, Timbuktu, Darfur, Wadai |
| westafrican | own (new) | 17 | 32 | Asante, Dahomey, Oyo and the Yoruba towns, the Igbo, Benin |
| ethiopian | own (new) | 6 | 14 | Tigray, Gondar, Gojjam, Shewa, Wollo |
| woodland, plains, desert, zulu, amazon, dayak, indian, polynesian, pueblo, mongol, northwest, arctic, mapuche, maori, southeast, sami, maasai, ainu | own (older) | 479 | 781 | as before, with more villages added outside Europe |

The new procedural styles are in `tools/bld_native_states.py` (council house with the registry, three dwellings, a
house of worship): Sahel flat-roofed mud houses, granaries and the Djenne-style mud mosque; Ethiopian tukuls in a
stone compound and the round church; Persian courtyard houses with wind towers, the iwan and the blue-domed mosque
between minarets; South-East Asian stilt houses, a raised granary and the wat with its chedi; West African red-earth
and whitewash compounds under thatch and the shrine house with its sacred tree. Each of the ten new styles has three
skins in `tools/gen_skins.py`. The Taj Mahal and the Bazaar are now procedural builds of their own (`tools/bld_indian.py`)
in place of the town hall and market stand-ins.

## Peoples and villages by region

From `tools/natives.py` (the regions of the original data, then the modules'):

| Region | Peoples | Villages |
|---|---|---|
| **Original data** | 316 | 464 |
| The first peoples (all continents) | 48 | 96 |
| North America (Plains, Great Basin, Northwest, Woodlands, Southwest, Mexico) | 79 | 112 |
| South America | 24 | 33 |
| Indian subcontinent (older peoples: hill and forest peoples, Afghans, Baluch) | 40 | 59 |
| Africa | 51 | 72 |
| Arabia, Central Asia and Siberia | 19 | 26 |
| South-East and East Asia | 20 | 26 |
| Australia, New Guinea and the Pacific | 35 | 40 |
| **India (`natives_data/india.py`)** | 50 | 220 |
| Hindustan (Delhi, the Doab, Awadh, Benares) | 5 | 20 |
| Bihar, Bengal, Orissa and Assam | 6 | 29 |
| The Punjab, Kashmir and the hills | 8 | 41 |
| Sindh, Rajputana and Central India | 15 | 50 |
| Gujarat and the Deccan | 5 | 38 |
| The South and Ceylon | 11 | 42 |
| **Africa (`natives_data/africa.py`)** | 93 | 239, plus 30 added to 15 older peoples |
| Maghreb and Egypt | 13 | 66 |
| Sahel and Sudan | 23 | 81 |
| West African forest | 11 | 13 |
| Ethiopia and the Horn | 8 | 20 |
| East Africa and Madagascar | 27 | 46 |
| Central and Southern Africa | 11 | 13 |
| **West and Central Asia (`natives_data/west_asia.py`)** | 52 | 175, plus 21 added to 6 older peoples |
| Anatolia and the Levant | 13 | 41 |
| Mesopotamia and the Gulf | 12 | 29 |
| Arabia | 10 | 29 |
| Persia | 8 | 39 |
| Afghanistan | 5 | 18 |
| Central Asian khanates | 4 | 19 |
| **East and South-East Asia (`natives_data/east_asia.py`)** | 53 | 245, plus 7 added to 3 older peoples |
| Qing China | 7 | 50 |
| Mongolia, Tibet and Xinjiang | 5 | 42 |
| Korea and Japan | 2 | 17 |
| South-East Asia: mainland kingdoms | 10 | 72 |
| South-East Asia: the Malay world and the islands | 29 | 64 |
| **Americas and Oceania (`natives_data/americas_oceania.py`)** | 140 | 181, plus 64 added to 31 older peoples |
| North America | 20 | 28 |
| Mexico and Central America | 23 | 35 |
| Andes | 7 | 20 |
| Amazonia, the Guianas and Brazil | 32 | 35 |
| Chaco and Patagonia | 6 | 7 |
| Hawaii and Polynesia | 6 | 10 |
| Melanesia and Micronesia | 18 | 18 |
| Australia | 28 | 28 |

Notable places: the Taj Mahal and a bazaar at Agra; bazaars at Delhi, Lahore, Amritsar, Multan, Peshawar, Lucknow,
Benares, Calcutta, Dacca, Jaipur, Ahmedabad, Bombay and Hyderabad; weavers' works at Dacca, Lucknow, Jaipur,
Ahmedabad, Surat, Bombay, Hyderabad, Srinagar, Cawnpore, Maheshwar and Masulipatam; silk at Benares, Murshidabad,
Conjeeveram and Mysore; the porcelain, silk and arsenals of the Chinese
heartland and Japan went with their native states.

## Performance

- **Lazy founding.** A village is built only when a player comes within `FOUND_RANGE` (160 blocks) of its place, at
  most `FOUND_PER_ROUND` (1) village a round (every 2 seconds) for the whole server. Until then a village is a line of
  data and a homeland circle. A village that fails to build is retried after `FAIL_RETRY_SECONDS` (30 minutes).
- **Spacing.** Native villages keep `NATIVE_SPACING` (9) chunks from each other and the usual 13 from player towns. The
  founding search (up to 256 blocks) moves a crowded village to the nearest free spot.
- **The round** takes the built towns once, then walks the peoples. With no player in the overworld nothing is built.
- **Homelands** are circles per village (3 ints each in the synced state). The homeland chunk map is rebuilt only when
  a circle changes. The `nativestates` and `conquest` devtests check that the synced state stays under 1 MiB.

## Coverage outside Europe

From `tools/map/native_coverage.py` (land by the 1:500 sea mask, without Europe and Antarctica):

| | 1:1000 | 1:500 |
|---|---|---|
| Land outside Europe under homelands | 13.7% | 13.0% |
| ... within 13 chunks of a village (no player town there) | 38.5% | 21.8% |
| ... free of both | 61.5% | 77.3% |
| India (60–98E, 5–37N): homelands / near a village / free | 31.3% / 84.4% / 15.6% | 29.7% / 68.2% / 31.7% |
| Africa | 22.0% / 64.4% / 35.6% | 20.2% / 36.2% / 62.8% |
| The Americas | 13.9% / 34.2% / 65.8% | 13.1% / 16.8% / 81.8% |

Homelands are capped at 10 chunks × blocks per km, so they cover about the same share at both scales; the 13-chunk
town spacing is fixed in chunks, so it covers more of the smaller 1:1000 map. India at 1:1000 is very full: a player
who wants to settle there will mostly do it by conquest.

## Pictures

`tools/map/render_overlays.py` draws the homelands on the 1:500 world map (`OVERLAYS=natives` for these only):
`natives_world.png`, `natives_india.png`, `natives_middle_east_central_asia.png`, `natives_africa.png`,
`natives_east_asia.png` and the others.

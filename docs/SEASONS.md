# Seasons and regional weather

Seasons are **cosmetic**: farming, food, armies, logistics, towns and game rules don't change. The code is in
`world/season/` (Calendar, Climate, Weather, Seasons), `client/SeasonsClient.java`, `client/SeasonTint.java`, and the
mixins `BiomeSeasonMixin`, `LevelWeatherMixin`, `ServerLevelWeatherMixin`, `LevelRendererWeatherMixin` and
`ClientLevelTintMixin`.

Config: `seasons.enabled` (common, default true; false gives back vanilla's single global weather),
`seasons.year_days` (common, default 24; server and clients must agree), and `seasons.tint` (client, default true).

## Calendar

The calendar is worked out from the overworld's day time, so nothing is stored. `/time set` and sleeping move it on.

- Day 0 is **1 March 1836**, the start of spring. A year has `year_days` Minecraft days. At 24 days that is 2 days a
  month and 6 days a season. Day 1 is 16 March, day 6 is 1 June, day 20 is 1 January 1837 and day 24 is 1 March 1837.
- The seasons are meteorological: spring is March to May, summer June to August, autumn September to November and winter
  December to February. They are reversed south of the equator. In the tropics, the season is "wet" or "dry" depending
  on the month's rain chance.
- Where it appears: the strategic map (top right), the world map (middle of the bottom bar, next to the climate and
  season under the cursor) and the town view's top bar (when there is room). Hovering over the date shows the climate
  zone, the season there, the temperature and the weather.

## Climate zones (`Climate`)

Each block's zone comes from its lon/lat (via `MapScale`) and, for highlands, its height. The first matching box wins.
If no box matches, the zone is chosen by latitude.

| Zone | Where (boxes, then rules) | Snow? |
|---|---|---|
| Polar | above 66° N or S, south of 60° S, Greenland | yes |
| Continental | E. Europe and Russia (lat 45–66, lon 16–60), Sweden, Siberia and the Kazakh steppe (lat 40–66, lon 40–180), N. China and Korea, Canada and the northern US (lat 37–66); default for lat 37–66 outside western Europe | yes |
| Temperate (oceanic) | western Europe (lon −30 to 16), Pacific north-west, Japan, western Norway; default for 23.5–37° N (humid subtropics) and 23.5–60° S | yes, in cold spells |
| Mediterranean | the Mediterranean basin (lat 30–44.5), Aegean Turkey and the Levant, California, central Chile, the Cape, SW Australia, Adelaide | never |
| Desert | Sahara, Libya and Egypt, Horn of Africa, Arabia, Syria and Iraq, Iran, Afghanistan and the Indus, Thar, Karakum, Taklamakan and Gobi, Namib and Kalahari, the Australian outback, the US south-west and Great Basin, Atacama, Patagonia | never |
| Tropical wet-dry (savanna) | default for 6–23.5° N/S; southern Africa (lat −35 to −17) | never |
| Tropical rainforest | Amazon, Congo, the Gulf of Guinea coast, Malaya, the East Indies and New Guinea; default within 6° of the equator | never |
| Monsoon | India and Bengal (lat 6–32, lon 72–92), the Gujarat coast, Burma, Siam and Indochina, southern China, the Philippines | never |
| Highland | land at y ≥ 113 (about 1500 m) inside the Alps, Pyrenees, Caucasus, Himalaya and Tibet, Andes, Ethiopian and East African highlands, Rockies, Mexican plateau and Atlas boxes; anywhere at y ≥ 153 (about 2700 m) | yes, where cold enough |

A highland keeps the temperature curve and rain of its lowland zone. Height makes it colder: 6.5 °C per 1000 m, with
`METRES_PER_BLOCK` = 30 above sea level (y 63). This is an estimate for the Earth map, whose highest peaks reach about
y 300. Ethiopian highlands at y ~140 (about 10 °C) never get snow. The peaks of Kilimanjaro, the Alps and the Himalaya
do.

### Temperature

The sea-level mean is `annual − amplitude · cos(2π(yearFraction − 0.05))`, coldest in mid-January (mid-July in the
south). A cold or warm spell is added on top: a slow noise of ±6 °C (continental, polar), ±5 °C (temperate, highland)
or ±3 °C (others). Precipitation falls as snow, and still water freezes, below **1 °C**. Laid snow and ice melt above
**2 °C**.

| Zone | Annual mean (°C, a = abs latitude) | Amplitude (°C) |
|---|---|---|
| Polar | −8 − 0.5 (a − 66) | 14 |
| Continental | 30 − 0.45 a | 0.35 a − 4 (8..22) |
| Temperate | 28 − 0.33 a | 7 |
| Mediterranean | 31 − 0.38 a | 8 |
| Desert | 27 − 0.15 a | 0.35 a |
| Savanna | 26 | 1 + 0.2 a |
| Rainforest | 27 | 1 |
| Monsoon | 27 | 1 + 0.25 a |

Some results: London is 4 °C in January and 18 °C in July, with snow only in the coldest spells. Moscow is −11 °C in
January and 20 °C in July. Sydney is 24 °C in January and 10 °C in July. Only zones with winters (polar, continental,
temperate, highland) can ever be cold enough for snow, so Cairo, Lagos, Mumbai and Delhi never get any.

### Rain chance by month (share of the time it rains or snows)

Months run from January to December in the northern hemisphere. In the south they are shifted by six months.

| Zone | J | F | M | A | M | J | J | A | S | O | N | D |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Polar | .15 | .15 | .15 | .15 | .15 | .20 | .25 | .25 | .25 | .20 | .15 | .15 |
| Continental | .30 | .25 | .25 | .25 | .30 | .35 | .35 | .35 | .30 | .30 | .30 | .30 |
| Temperate, highland | .40 | .35 | .35 | .30 | .30 | .28 | .28 | .30 | .32 | .38 | .40 | .42 |
| Mediterranean | .35 | .32 | .28 | .22 | .15 | .06 | .02 | .03 | .10 | .22 | .32 | .36 |
| Desert | .02 | .02 | .02 | .02 | .01 | .01 | .01 | .01 | .01 | .02 | .02 | .02 |
| Savanna | 0 | 0 | .03 | .12 | .28 | .45 | .55 | .55 | .45 | .22 | .04 | 0 |
| Rainforest | .50 | .50 | .55 | .55 | .50 | .45 | .45 | .45 | .50 | .55 | .55 | .50 |
| Monsoon | 0 | 0 | 0 | .03 | .08 | .55 | .75 | .72 | .50 | .12 | .02 | 0 |

The chance changes smoothly between the middles of the months.

## The weather model (`Weather`)

- **Field.** A 3D value noise (two octaves) is computed over x, z and time. Rain areas are about **640 blocks** across
  and change over about **9600 ticks** (8 minutes). The whole pattern drifts east at **0.015 blocks a tick**. At startup
  the noise's distribution is measured from 4096 samples, and the noise is then mapped through it to an even 0..1
  value `u`.
- **Rain.** It rains where `u > 1 − chance`. A zone with a 30 % chance therefore has rain over about 30 % of its area at
  any moment, in patches that come and go. The monsoon covers most of India in July (the devtest measures about 70 %)
  and none of it in January. The dry season has none, and the Sahara about 2 %.
- **Intensity** goes from light at the edge of a rain area to heavy at its heart. **Thunder** is the heart of the rain:
  the top 35 % in tropical zones, 25 % in a continental summer, 12 % in a temperate summer, 20 % in a Mediterranean
  autumn and none in polar regions.
- **Spells.** A second, slower noise (cells of 1500 blocks, 2-day periods) gives the cold snaps and warm days.
- Everything depends only on the position and the day time, with a fixed seed. Server and clients get the same answers
  without any syncing.

### How it hooks in

| Where | Mixin | What |
|---|---|---|
| `Biome.warmEnoughToRain` | BiomeSeasonMixin | Uses the zone's seasonal temperature instead of the biome's. Through it go `getPrecipitationAt` (rain or snow), `coldEnoughToSnow`, `shouldSnow` and `shouldFreeze`. It applies only on the server and client game threads, so world generation keeps vanilla's climate. Biomes without precipitation (deserts, the Nether, the End) are left alone. |
| `Level.isRainingAt` | LevelWeatherMixin | Uses the regional weather at the position, on both sides (lightning targets, wet entities, fishing, drips). |
| `Level.getRainLevel` / `getThunderLevel` (client) | LevelWeatherMixin | Use the regional weather at the camera, eased 0.01 a tick like vanilla. This drives sky darkening, fog, the rain density and the rain sound. |
| `ServerLevel.tickChunk` | ServerLevelWeatherMixin | Every chunk can roll for lightning. The strike only happens where the regional weather has a storm. |
| `ServerLevel.tickPrecipitation` | ServerLevelWeatherMixin | Snow is laid where it is snowing regionally. The thaw runs at the head of the method (see below). |
| `ServerLevel.setWeatherParameters` | ServerLevelWeatherMixin | `/weather` records a world-wide override. |
| `LevelRenderer.renderSnowAndRain` / `tickRain` | LevelRendererWeatherMixin | Rain and snow columns, splashes and the rain sound only where it is raining. |
| `ClientLevel.calculateBlockTint` | ClientLevelTintMixin | Seasonal grass and leaf tint. |

**The /weather command.** `/weather clear|rain|thunder [duration]` overrides the whole overworld for its duration:
clear everywhere, or rain (or storms) everywhere the biome allows. After that, the regional weather returns. The
override is the only stored state. It is saved in `data/octocraft_seasons.dat` and sent to clients when they log in and
whenever it changes. Vanilla's own global weather cycle keeps running untouched for anything else that reads it (for
example, sleeping during a thunderstorm).

## Snow and melt

- **Winter.** Vanilla's `tickPrecipitation` handles snow and ice. Each loaded chunk gets one random column every 16
  ticks (at the default random tick speed). It freezes still water where `shouldFreeze` is true, and lays snow up to
  the `snowAccumulationHeight` game rule where it is snowing and `shouldSnow` is true. Both now follow the seasonal
  temperature, so snow and ice only appear in zones with winters, when it is cold there.
- **Thaw.** In the same `tickPrecipitation` call, at the same pace, the column's surface is checked. If the zone has
  winters and the temperature there is above 2 °C, a snow layer on top loses one layer, and surface ice with water under
  it or beside it turns back to water. Nothing extra is scanned. Polar ice and high peaks stay frozen because they are
  never warm enough. Deserts and the tropics are never touched.
- **Limitation.** Snow and ice placed by players can't be told apart from natural ones. Inside a thawing zone, surface
  snow layers and ice next to water melt regardless of who placed them. Snow blocks, packed ice and blue ice are never
  touched.

## Seasonal tint (`SeasonTint`)

The blended biome grass and foliage colour is mixed towards a seasonal colour, based on the zone and the calendar month
(shifted six months in the south):

- **Temperate and continental:** leaves turn gold in September, orange in October and russet in November, and are
  brownish in winter. Grass is fresh green in April and May, straw-coloured in autumn and dull in winter. The effect is
  30 % stronger in continental zones.
- **Mediterranean:** grass goes straw-coloured from June to October, strongest in August, and is lush in winter.
- **Savanna and monsoon:** grass is straw-coloured in dry months (rain chance under 0.1) and lush in wet months (0.4 or
  more).
- **Rainforest:** slightly lush. **Desert and polar:** no tint.

Spruce and birch leaves keep their fixed vanilla colours.

The tinted colour is stored in vanilla's per-chunk `BlockTintCache`, so it costs nothing once a block is meshed. When
the month changes (every 2 Minecraft days at 24 days a year), or the tint setting is switched, the tint caches are
cleared once and the loaded sections around the camera are marked dirty to re-mesh. Distant Horizons' LODs keep their
own colours.

## Performance

- Zone lookup checks a table of about 50 boxes. The weather and spell noise is 16 hashes plus a binary search. No
  world scans, no per-chunk storage.
- The hot queries (`isRainingAt` for many entities, the rain renderer's 21×21 columns, `warmEnoughToRain`) are cached
  per thread, per 16-block cell and per second.
- Server cost per tick: one weather lookup per chunk precipitation tick (vanilla's 1-in-16 pace) and the thaw check in
  the same call. The lightning roll stays vanilla's 1-in-100000 per chunk; the regional storm check runs only after the
  roll succeeds.
- Client cost: one camera weather sample a tick, and a re-mesh of the loaded area once a month.

## Tests

`./gradlew runDevtest -Ptests=seasons` checks:

- the calendar maths: day 0 is 1 March 1836, 2 days a month, 6 a season, 24 a year;
- the zones of London, Moscow, Cairo, Lagos, Accra, Mumbai, Sydney, the high Alps, Rome and Kano;
- snow in a London cold spell and in Moscow's winter, but never in Cairo, Lagos, Mumbai or Delhi, and none in Moscow in
  summer;
- Sydney's reversed seasons;
- the monsoon: over 50 % rain in July and under 5 % in January;
- that the weather differs between London and Moscow at the same time, and that it comes and goes;
- the /weather override and its save/load;
- the tint.

## What to check in game

- Fly from London to the Sahara during rain. The rain should stop at a front, the sky should clear, and the rain sound
  should fade.
- In Russia or Canada in winter (days 18–23 of each year), snow should settle and lakes should freeze. They should melt
  over the spring days.
- Visit India in July (around day 8–9 of a year) and January.
- Watch the leaves of an English oak wood through September to November (days 12–17).
- Test `/weather clear 600` and `/weather thunder 600`, then check that the regional weather comes back afterwards.
- Check that the date and the hover tips appear on the strategic map, the world map and the town view.

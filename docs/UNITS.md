# Units

Every unit type a nation can put in an army design (Army screen, "Design an army…"). A design holds up to 16 line
units and 4 support companies. Figures are at the standard quality (drilled, standard issue, full strength).

- **Men**: soldiers taken from the town's people (each needs a barracks bed).
- **Cost**: coins from the treasury to raise it. **Pay**: multiplier on the daily pay of 0.5 a man.
- **Atk / Def / Shock / Morale**: attack against men, defence when attacked, weight in the attack, organisation.
- **km/h**: marching speed (a division marches at its slowest unit's pace).
- **Range** (blocks), **Reload** (seconds), **Aim** (share of aimed shots that tell), **Charge** (extra shock in the charge).

Code: stats and kit in `war/UnitType.java`; cost, pay and the battle figures in `war/UnitProfile.java`; the quality
settings in `war/ArmyQuality.java`; the sums in `war/DivisionStats.java`.

## Infantry

| Id | Unit | Men | Cost | Pay | Atk | Def | Shock | Morale | km/h | Range | Reload | Aim | Charge | Notes | Kit |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| light_infantry | Line infantry company | 8 | 12 | 1.0 | 7 | 10 | 3 | 60 | 4 | 150 | 1.5 | 50% | - | forms square | 8 rifles, 8 uniforms |
| light_company | Light infantry company | 8 | 12 | 1.0 | 6 | 8 | 3 | 58 | 5 | 150 | 1.5 | 55% | - | skirmish, scouts | 8 rifles, 8 uniforms |
| rifle_company | Rifle company | 8 | 15 | 1.0 | 8 | 9 | 3 | 65 | 4 | 200 | 1.6 | 70% | - | skirmish, scouts | 8 rifles, 8 uniforms |
| grenadiers | Grenadier company | 8 | 16 | 1.1 | 7 | 11 | 6 | 70 | 4 | 150 | 1.5 | 50% | +60% | assault | 8 rifles, 8 uniforms |
| militia | Militia company | 8 | 4 | 0.6 | 4 | 7 | 1 | 40 | 4 | 100 | 4.0 | 30% | - | no square | 8 muskets |
| dragoons | Dragoon squadron | 8 | 18 | 1.4 | 7 | 9 | 4 | 62 | 9 | 120 | 1.8 | 45% | +20% | mounted infantry | 8 rifles, 8 horses, 8 uniforms |
| mounted_rifles | Mounted rifles | 8 | 18 | 1.4 | 8 | 8 | 3 | 60 | 9 | 180 | 1.6 | 60% | - | skirmish, scouts, no square | 8 rifles, 8 horses, 8 uniforms |
| engineers | Sapper company | 8 | 16 | 1.0 | 6 | 10 | 6 | 60 | 4 | 150 | 1.5 | 50% | - | dig in x2, x1.8 vs works | 8 rifles, 4 explosives, 8 uniforms |
| marines | Marine company | 8 | 16 | 1.1 | 7 | 10 | 4 | 65 | 4 | 150 | 1.5 | 50% | - | better organised landings | 8 rifles, 8 uniforms |

## Cavalry

| Id | Unit | Men | Cost | Pay | Atk | Def | Shock | Morale | km/h | Range | Reload | Aim | Charge | Notes | Kit |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| cavalry | Hussar squadron | 8 | 18 | 1.5 | 5 | 6 | 5 | 65 | 10 | 60 | 3.0 | 35% | +80% | pursuit, scouts | 8 rifles, 8 horses, 8 uniforms |
| lancers | Lancer squadron | 8 | 20 | 1.5 | 6 | 5 | 11 | 64 | 9 | 40 | 3.0 | 30% | +150% | pursuit | 4 rifles, 8 horses, 8 uniforms |
| heavy_cavalry | Cuirassier squadron | 8 | 26 | 1.7 | 7 | 6 | 12 | 70 | 8 | 60 | 3.0 | 35% | +180% | no pursuit | 8 rifles, 8 horses, 8 uniforms |

## Guns

| Id | Unit | Men | Cost | Pay | Atk | Def | Shock | Morale | km/h | Range | Reload | Aim | Notes | Kit |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| artillery | Field battery (foot artillery) | 6 | 30 | 1.4 | 20 | 4 | 2 | 40 | 5 | 600 | 6 | 40% | x1.5 vs works | 1 field gun, 4 horses, 2 rifles, 6 uniforms |
| howitzer_battery | Howitzer battery | 6 | 36 | 1.4 | 22 | 3 | 2 | 38 | 4 | 500 | 8 | 35% | fires over cover, x2 vs works, morale x1.3 | 1 heavy gun, 4 horses, 2 rifles, 6 uniforms |
| siege_battery | Siege battery | 8 | 45 | 1.6 | 26 | 3 | 1 | 35 | 3 | 900 | 12 | 40% | x3 vs works | 2 heavy guns, 6 horses, 2 rifles, 8 uniforms |
| rocket_battery | Rocket troop | 6 | 24 | 1.4 | 16 | 2 | 3 | 40 | 6 | 700 | 5 | 15% | fires over cover, morale x2 | 6 explosives, 4 shell casings, 2 horses, 4 rifles, 6 uniforms |
| gatling_section | Machine-gun section (1860s) | 6 | 60 | 1.8 | 18 | 8 | 1 | 55 | 4 | 180 | 0.25 | 35% | morale x1.3, no square | 6 gun parts, 6 gun barrels, 2 horses, 4 rifles, 6 uniforms |

## Support companies

| Id | Unit | Men | Cost | Pay | km/h | Effect | Kit |
|---|---|---|---|---|---|---|---|
| hq | Staff | 6 | 20 | 1.5 | 10 | +10% organisation, +5% defence and shock | 4 rifles, 6 horses, 6 uniforms |
| supply_company | Commissariat train | 8 | 15 | 1.0 | 5 | fights 50% longer away from its magazines | 3 supply wagons, 6 horses, 4 rifles, 8 uniforms |
| radio_company | Field telegraph company | 6 | 15 | 1.0 | 5 | +10% attack, organisation recovers faster | 2 telegraph sets, 1 wagon, 6 uniforms |
| field_hospital | Ambulance and field hospital | 8 | 15 | 1.0 | 5 | 40% of the wounded return | 10 medical supplies, 1 wagon, 8 uniforms |
| engineer_company | Pontoon train | 10 | 18 | 1.0 | 5 | +10% defence, rivers crossed freely, dig in x1.5 | 6 explosives, 2 wagons, 8 rifles, 10 uniforms |
| recon_company | Cavalry scouts | 6 | 15 | 1.0 | 10 | wider vision | 6 rifles, 6 horses, 6 uniforms |
| artillery_company | Horse artillery battery | 10 | 40 | 1.5 | 9 | two light guns that keep up with the cavalry, range 500 | 2 field guns, 10 horses, 10 uniforms |
| military_police | Provost | 8 | 15 | 1.0 | 5 | holds captured towns, organisation loss -10% | 8 rifles, 8 uniforms |
| observers | Signallers | 4 | 15 | 1.0 | 5 | guns +15%, call on nearby batteries | 4 rifles, 4 uniforms |

## With the tech tree (1862 to 1917)

Each opens with its technology (docs/TECH_TREE.md). Ranges are in blocks.

| Unit | Year | Kit | What it does |
|---|---|---|---|
| Balloon company (support) | 1870 | observation balloon | over a resting regiment it sees enemies within 700; fighters shoot it down, another is filled in 10 minutes |
| Machine-gun company | 1889 | 2 machine guns | range 300, murder in defence |
| Divisional staff (support) | 1890 | telegraph, horses | no loss for a mixed formation, +15% organisation, +8% defence and breakthrough; the general leads up to 20 formations |
| Quick-firing battery | 1897 | 1 quick-firing gun | range 850 |
| Heavy howitzer battery | 1909 | 1 heavy howitzer | range 950, breaks works and forts |
| Siege howitzer battery | 1914 | 1 siege howitzer | range 1100, five times the effect on works |
| Armoured cars | 1914 | 2 armoured cars | fast, machine guns |
| Trench mortar company | 1915 | 2 mortars | range 230 |
| Anti-aircraft battery | 1915 | 2 guns | shoots at aeroplanes |
| Tank company | 1916 | 2 tanks | crosses trenches and wire, halves a trench's cover |
| Long-range battery | 1916 | 1 long gun | range 2000 |
| Storm troops | 1917 | magazine rifles, grenades | takes a third of a trench's cover away |
| Light tank company | 1917 | 3 light tanks | quicker and cheaper |

## Culture units

Each can be raised only by nations of its culture. Other nations don't see it in the designer, and the server refuses it.

| Culture | Id | Unit | Arm | Men | Cost | Pay | Atk | Def | Shock | Morale | km/h | Range | Reload | Aim | Charge | What sets it apart |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| British | highlanders | Highland company | infantry | 8 | 18 | 1.1 | 8 | 12 | 6 | 88 | 4 | 150 | 1.5 | 50% | +50% | the steadiest line in the game |
| American | sharpshooters | Sharpshooter company | infantry | 8 | 18 | 1.0 | 10 | 9 | 3 | 62 | 4 | 220 | 1.8 | 85% | - | target rifles: longest, truest infantry fire; skirmish |
| French | zouaves | Zouave company | infantry | 8 | 17 | 1.0 | 8 | 9 | 9 | 80 | 4.5 | 150 | 1.5 | 50% | +90% | élan in the assault; skirmish |
| German | guard_infantry | Guard company | infantry | 8 | 20 | 1.2 | 8 | 12 | 7 | 80 | 4 | 160 | 1.0 | 60% | - | needle guns: fastest infantry reload |
| Austrian | grenzer | Grenzer company | infantry | 8 | 10 | 1.0 | 7 | 10 | 3 | 62 | 4.5 | 170 | 1.6 | 60% | - | cheap born skirmishers; scouts |
| Italian | bersaglieri | Bersaglieri company | infantry | 8 | 15 | 1.0 | 8 | 8 | 5 | 68 | 6 | 150 | 1.5 | 50% | +40% | the fastest foot; skirmish |
| Spanish | cazadores | Cazadores company | infantry | 8 | 13 | 1.0 | 8 | 9 | 4 | 64 | 5 | 170 | 1.5 | 60% | - | hill light infantry; skirmish |
| Russian | cossacks | Cossack sotnia | cavalry | 8 | 10 | 0.9 | 5 | 5 | 6 | 60 | 11 | 60 | 3.0 | 40% | +100% | cheap raiders, own horses, no uniforms; pursuit, scouts |
| Swedish | fieldjagers | Fältjägare company | infantry | 8 | 15 | 1.0 | 8 | 10 | 3 | 66 | 5 | 180 | 1.6 | 65% | - | forest and winter rangers; dig in x1.3 |
| Dutch | colonial_infantry | KNIL company | infantry | 8 | 14 | 1.0 | 7 | 10 | 5 | 66 | 4.5 | 150 | 1.5 | 50% | +30% | jungle veterans; dig in x1.4 |
| Ottoman | bashi_bazouks | Bashi-bazouk horse | cavalry | 8 | 8 | 0.8 | 6 | 4 | 8 | 40 | 10 | 60 | 3.0 | 35% | +140% | very cheap, fierce, brittle |
| South American | gauchos | Gaucho lancers | cavalry | 8 | 12 | 0.9 | 6 | 5 | 10 | 62 | 11 | 60 | 3.0 | 35% | +160% | the best riders: lance charge, pursuit, scouts |
| Japanese | kiheitai | Kiheitai company | infantry | 8 | 11 | 1.0 | 8 | 9 | 6 | 70 | 4.5 | 150 | 1.4 | 55% | +50% | cheap mixed rifle militia of the Restoration |
| Chinese | ever_victorious | Ever-Victorious company | infantry | 8 | 15 | 1.0 | 8 | 10 | 6 | 68 | 4 | 160 | 1.5 | 60% | - | Western-drilled, good aim |

India is native peoples now (no playable culture), so it has no culture unit. The native peoples' Warband and
Bowmen are never raised by a nation.

## Quality settings (per design)

| Setting | Option | Cost | Pay | Training time | Effects |
|---|---|---|---|---|---|
| Training | Raw recruits | x0.6 | x0.8 | x0.5 | morale x0.7, attack x0.85, defence x0.9, reload x1.3, aim x0.8 |
| Training | Drilled | x1 | x1 | x1 | the standard |
| Training | Veteran cadre | x1.8 | x1.3 | x2 | morale x1.25, attack x1.15, defence x1.1, reload x0.85, aim x1.2, starts more experienced |
| Arms | Old smoothbores | x0.6 | - | - | rifles become muskets; attack x0.75, range x0.6, reload x2.2, speed x0.95 |
| Arms | Standard issue | x1 | - | - | the standard |
| Arms | Picked arms | x1.5 | - | - | 1 gun parts per 4 rifles; attack x1.15, range x1.15, reload x0.9, speed x1.05 |
| Strength | Understrength | x0.75 | (fewer men) | - | 6 men in 8; men, rifles, uniforms, horses, attack, defence, shock and staying power x0.75 |
| Strength | Full strength | x1 | - | - | 8 men in 8 |
| Strength | War strength | x1.25 | (more men) | - | 10 men in 8; the same, x1.25 |

Supply (ammunition, food, fodder, shells) scales with the men raised, the horses and the batteries, not with the number
of units.

## For the tactics system

`UnitType.profile()` returns a `UnitProfile` with optional figures for detailed battles: `arm`, `cost`, `upkeep`,
`fireRange`, `reload`, `accuracy`, `chargeBonus`, `morale`, `skirmish`, `square`, `pursuit`, `digIn`, `indirect`,
`shock`, `vsWorks`, `fromYear`. `DivisionStats` carries the division's `fireRange`, `reload`, `accuracy`,
`chargeBonus`, `cost`, `upkeepFactor`, `horses`, `guns` and its `quality` (`ArmyQuality`). A raised `Division` has
`quality` (the encoded `ArmyQuality`).

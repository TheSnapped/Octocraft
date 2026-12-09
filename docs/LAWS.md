# Octocraft Laws Guide

How nations are run in Octocraft: the laws a nation's leader picks, what each one does, and what it means for
the city-builder and economy side. **All numbers are first-pass balance values**; nothing is final.

> For TheSnapped: the section **[What the city builder and economy need to know](#what-the-city-builder-and-economy-need-to-know)**
> lists the modifiers your systems would read. Feedback on the numbers and the culture list is very welcome.

## Contents
1. [How laws work](#how-laws-work)
2. [What the city builder and economy need to know](#what-the-city-builder-and-economy-need-to-know)
3. [National laws](#national-laws)
4. [Cultures and their unique laws](#cultures-and-their-unique-laws)
5. [Factions and faction laws](#factions-and-faction-laws)
6. [Planned later](#planned-later)

## How laws work

- Every nation has **8 national laws**. Each has several levels; a nation always has exactly one level of each
  in force. Every level is a trade-off (more soldiers means fewer workers, more military output means less
  civilian output, and so on).
- The nation's leader changes laws on the **Laws** screen, opened from the strategic map (press **M**).
- **Political Power (PP)** pays for law changes. A nation starts with 50 PP and gains 10 per in-game day
  (1 day = 20 real minutes), changed by its Government. PP is capped at 500.
- **Changes take time:** a new level takes effect 1 in-game day after it's enacted (Government: 3 days). Only
  one change per law can be pending.
- **Requirements:** harsher levels need conditions, e.g. high war support, being at war, a certain government
  or a certain culture. The Laws screen shows on hover why a level is locked.
- **Policy laws vs budget laws:** most laws are policies. **Military Spending** and **Public Services** are
  *budget laws*: their level sets the share of the day's taxes spent on them (see Money below).
- **Trade laws never restrict players.** They change domestic output only (trade is goods for goods); any nation can
  always trade with any other.
- **War support and stability** (for now): war support = 25% (+30% while at war) + law modifiers; stability =
  60% + law modifiers. Events, war score and town happiness will feed in later.

## What the city builder and economy need to know

Laws produce **national modifiers**. Your systems ask for a nation's total and apply it; laws never touch
towns or factories directly. In code: `LawService.modifier(snapshot, nation, Mod.X)` returns the summed value
(+0.10 = +10%), including the nation's faction laws.

| Modifier | What it does in game |
|---|---|
| Recruitable population | share of all the nation's people (civilians and soldiers) that may be in uniform; training a division past it is refused |
| Workforce | share of townspeople who take a job: 90% plus the modifier (40% to 100%) |
| Military / Civilian factory output | production speed of military/defence buildings, and of every other factory |
| Factory conversion speed | how fast a production line retools to a new product |
| Construction speed | builders' speed on new buildings and repairs |
| Resource extraction | gatherers, and buildings on deposits (mines, oil wells) |
| Tax income | taxes: each resident pays 1 coin a day, times (1 + modifier) |
| Budget (share of daily income) | the share of the taxes budget laws cost each day |
| Population growth | how fast newcomers move into free housing |
| Citizen happiness | town happiness, +10 points per +10% |
| Worker skill | work speed of every job (building, gathering, production) |
| Division training speed / experience | how long a division trains; the experience it finishes with |
| Organisation / Unit quality | divisions' maximum organisation; their combat effectiveness |
| Supply | divisions' supply use (higher = less used) |
| Equipment upkeep | the equipment a division draws from stock to make good its wear (lower = cheaper) |

All modifiers are live. **Money** is kept simple: one treasury per nation. Taxes come in every day, budget laws
cost their share of them and every soldier draws half a coin a day in pay. If the treasury runs dry the bills go
unpaid: stability -10% and every town -10 happiness until it is in credit again. The treasury shows at the top
right of the law screen. Coins are the physical form: `/treasury` shows the balance, the leader draws coins with
`/treasury withdraw <n>` standing on the capital's land, and any member pays them back in with `/treasury deposit`
on any of the nation's towns. Players hand coins to each other (or to another nation) in person.

**Culture** is chosen when a nation is founded. Each culture unlocks one unique law, and the idea is that
culture is the **town style** the nation's towns are built in (same ids). Cultures: Low Countries, French,
Central European, Eastern European, Nordic, Mediterranean, North African, Anglo-American, South American,
East Asian. **@TheSnapped:** Eastern European, Nordic, North African and South American don't have town styles yet; their towns use the
default style until they do. A new town style should get a matching culture and unique law.

## National laws

Levels marked ★ are only available to one culture or government.

### Government

_Who holds power and how decisions are made. Sets your nation's character._  
Default: **Constitutional Monarchy** · takes effect 3 in-game days after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Democracy** | 150 | Stability +15%; Citizen happiness +10%; Political power gain -25%; War support -10% | – |
| **Constitutional Monarchy** | 150 | Stability +10% | – |
| **Communist State** | 150 | Construction speed +15%; Resource extraction +10%; Political power gain +25%; Citizen happiness -5% | – |
| **Single-Party State** | 150 | Political power gain +50%; War support +10%; Stability -5% | – |
| **Military Junta** | 150 | Division organisation +10%; New division experience +10%; War support +15%; Civilian factory output -10%; Stability -10% | – |

### Conscription

_How much of your population can be recruited into divisions. More soldiers means fewer workers._  
Default: **Limited Conscription** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Disarmed Nation** | 25 | Recruitable population 10%; Workforce +10%; Stability +5% | at peace |
| **Volunteer Only** | 25 | Recruitable population 20%; Workforce +5%; New division experience +10% | – |
| **Limited Conscription** | 25 | Recruitable population 35% | – |
| **Naval Levy** | 50 | Recruitable population 40%; Workforce -2%; Division organisation +5% | ★ Low Countries culture |
| **Reserve Army** | 50 | Recruitable population 45%; Workforce -5%; Division training speed +10% | ★ Central European culture |
| **Mass Levy** | 75 | Recruitable population 55%; Workforce -10%; Division quality -10% | ★ Eastern European culture |
| **Extensive Conscription** | 50 | Recruitable population 42%; Workforce -5% | 40% war support |
| **Service by Requirement** | 75 | Recruitable population 50%; Workforce -15%; Stability -5% | 60% war support |
| **Total Mobilisation** | 100 | Recruitable population 65%; Workforce -35%; Division quality -20%; Stability -10% | 80% war support, at war |

### Military Spending

_Budget law: share of daily income spent on the armed forces._  
Default: **Standard** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Minimal** | 25 | Budget (share of daily income) 1%; Division training speed -10%; Division organisation -5% | – |
| **Low** | 25 | Budget (share of daily income) 3%; Division training speed -5% | – |
| **Standard** | 25 | Budget (share of daily income) 6% | – |
| **High** | 50 | Budget (share of daily income) 10%; Division training speed +10%; Equipment upkeep -10%; Division organisation +5%; Stability -3% | – |
| **Wartime** | 75 | Budget (share of daily income) 15%; Division training speed +20%; Equipment upkeep -20%; Division organisation +10%; Supply +5%; Stability -8% | 50% war support |

### Industrial Policy

_Balance between civilian and military factory output._  
Default: **Early Mobilisation** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Civilian Economy** | 25 | Military factory output -30%; Civilian factory output +20%; Citizen happiness +5% | – |
| **Early Mobilisation** | 25 | – | – |
| **Partial Mobilisation** | 50 | Military factory output +15%; Civilian factory output -10%; Factory conversion speed +10% | 30% war support |
| **Import Substitution** | 50 | Civilian factory output +15%; Construction speed +10% | ★ South American culture |
| **Five-Year Plan** | 75 | Military factory output +10%; Civilian factory output +10%; Construction speed +20%; Citizen happiness -10% | Communist State |
| **War Economy** | 75 | Military factory output +30%; Civilian factory output -25%; Factory conversion speed +25% | 50% war support |
| **Total War** | 100 | Military factory output +50%; Civilian factory output -40%; Factory conversion speed +50%; Stability -10%; Citizen happiness -10% | at war |

### Trade

_How your nation profits from trade. Trade laws never stop you trading with anyone._  
Default: **Export Focus** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Free Trade** | 50 | Construction speed +10%; Resource extraction -5% | – |
| **Export Focus** | 25 | Construction speed +5% | – |
| **Merchant Fleet** | 50 | Supply +5% | ★ Mediterranean culture |
| **Protectionism** | 25 | Resource extraction +5% | – |
| **Autarky** | 50 | Resource extraction +15%; Construction speed -10% | – |

### Taxation

_State income against the happiness and growth of your towns._  
Default: **Moderate Taxes** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Low Taxes** | 25 | Tax income -20%; Citizen happiness +10%; Population growth +10% | – |
| **Moderate Taxes** | 25 | – | – |
| **High Taxes** | 25 | Tax income +20%; Citizen happiness -10%; Population growth -5% | – |
| **Crushing Taxes** | 50 | Tax income +35%; Citizen happiness -20%; Population growth -10%; Stability -5% | – |

### Military Training

_How long recruits train and how experienced new divisions are._  
Default: **Basic Training** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Minimal Training** | 25 | Division training speed +30%; New division experience -10% | – |
| **Basic Training** | 25 | – | – |
| **Methodical Battle School** | 50 | Organisation +10%; Division quality +5%; Division training speed -10% | ★ French culture |
| **Winter Warfare School** | 50 | New division experience +10%; Supply +10%; Division training speed -5% | ★ Nordic culture |
| **Desert Corps** | 50 | New division experience +10%; Supply +10%; Division training speed -5% | ★ North African culture |
| **Expeditionary Training** | 50 | New division experience +10%; Supply +10%; Division training speed -5% | ★ Anglo-American culture |
| **Light Infantry School** | 50 | New division experience +10%; Supply +10%; Division training speed -5% | ★ East Asian culture |
| **Advanced Training** | 50 | Division training speed -15%; New division experience +10%; Budget (share of daily income) 1% | – |
| **Elite Training** | 75 | Division training speed -30%; New division experience +25%; Division quality +5%; Budget (share of daily income) 3% | – |

### Public Services

_Budget law: healthcare and education. Growth, happiness and worker skill._  
Default: **Standard Services** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Minimal Services** | 25 | Budget (share of daily income) 1%; Population growth -10%; Citizen happiness -10% | – |
| **Standard Services** | 25 | Budget (share of daily income) 4% | – |
| **Expanded Services** | 50 | Budget (share of daily income) 8%; Population growth +10%; Citizen happiness +10%; Worker skill gain +10% | – |
| **Universal Services** | 75 | Budget (share of daily income) 12%; Population growth +20%; Citizen happiness +15%; Worker skill gain +20%; Stability +5% | – |

## Cultures and their unique laws

| Culture | Unique level | Law |
|---|---|---|
| Low Countries | Naval Levy | Conscription |
| French | Methodical Battle School | Military Training |
| Central European | Reserve Army | Conscription |
| Eastern European | Mass Levy | Conscription |
| Nordic | Winter Warfare School | Military Training |
| Mediterranean | Merchant Fleet | Trade |
| North African | Desert Corps | Military Training |
| Anglo-American | Expeditionary Training | Military Training |
| South American | Import Substitution | Industrial Policy |
| East Asian | Light Infantry School | Military Training |

The **Communist State** government also has a unique law: the **Five-Year Plan** industrial policy.

## Factions and faction laws

- A nation's leader can **found a faction** from the strategic map, then **invite allied nations** (select
  them on the map). The invited nation's leader accepts from the map.
- Members are allied with each other and can't declare war on or break an alliance with a fellow member.
- The faction's leader sets three **faction laws**, paid from their own PP. Their modifiers apply to every
  member nation. Stronger levels need more members.

### Command Structure

_How closely the faction's armies coordinate._  
Default: **Independent Command** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Independent Command** | 25 | – | – |
| **Joint Staff** | 50 | Division organisation +5% | 2+ members |
| **Unified Command** | 100 | Division organisation +10%; Supply +5%; Stability -3% | 3+ members |

### Logistics

_Shared supply between faction members._  
Default: **Separate Supply** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Separate Supply** | 25 | – | – |
| **Shared Depots** | 50 | Supply +10% | 2+ members |
| **Pooled Logistics** | 100 | Supply +20%; Budget (share of daily income) 2% | 3+ members |

### Market

_Trade terms between faction members._  
Default: **Separate Markets** · takes effect 1 in-game day after enacting

| Level | PP | Effects | Requires |
|---|---|---|---|
| **Separate Markets** | 25 | – | – |
| **Preferential Trade** | 50 | – | 2+ members |
| **Common Market** | 100 | Construction speed +5%; Resource extraction -5% | 3+ members |

## Planned later

- More laws: Press & Speech, Labour, Citizenship/Immigration, Women in the Workforce.
- Democracy's member votes on war and major laws (needs multi-member nations).
- War goals before declaring war; peace deals.
- No laws for persecution, deportation or forced removal of population groups. This is a fixed design rule.

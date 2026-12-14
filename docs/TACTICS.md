# Tactical command

Tactical command lets you fight a battle unit by unit. Lines of infantry, cavalry and guns are manoeuvred against one another, above all in player-against-player battles. The strategic layer (divisions, generals, operations) is unchanged. A division can now be split into detachments, and every unit has a drill formation, a facing, a morale state, fire control and a queue of orders.

All the tuning numbers live in one class, `war/Drill.java`, together with the pure rule functions. `war/Field.java` (the once-a-second battle model) calls them. None of the numbers are config options.

## 1. Detachments

A detachment is an ordinary `Division` whose `parent` is the id of the division it came from. Everything that works for a division works for it: orders, the map counter, soldiers in the world, supply, generals and saving.

| Split | What goes | Where it stands |
|---|---|---|
| Detach the infantry / cavalry / guns | every fighting unit of that arm | infantry 26 blocks to the left, horse 26 to the right, guns 16 behind (further for each extra detachment) |
| Detach a unit… | one battalion, squadron or battery (a slot) | by its arm |
| Split in two | the back half of the fighting units; the division keeps the larger half | by the first unit's arm |

Rules:

- **The staff rule:** HQ, the supply train and the other support companies (except field artillery and cavalry support) always stay with the division. The division keeps at least one fighting unit.
- **At most 4** detachments a division (`Drill.MAX_DETACHMENTS`). A detachment's own detachments belong to the division (`parent` is always the root).
- **Men** are shared by the units' sizes (`UnitType.men`). Men raised and grenades are shared in proportion.
- **Supplies are shared fairly:** each side keeps the same fill of ammunition, food, fodder and equipment, and the same experience, entrenchment and fatigue. Organisation keeps the same share of each side's new maximum. Doctrine, fire, guard, spacing and formation settings are copied.
- A detachment without line units (guns or horse only) has organisation **45**, not 20.
- **Rejoin:** within **64** blocks (`REJOIN_RANGE`) it merges at once; otherwise it gets a REJOIN order, marches there and merges on arrival. The units go back to their old slots (or a free one in the same section). Men, supplies, experience and organisation are averaged by men; equipment is averaged by men raised; entrenchment takes the lower. Neither side may be routing.
- **Ammunition:** a detachment within 128 blocks of its division draws 1% a second from it (`AMMO_SHARE`).
- **Generals and PvP fairness:** when a general's division is split, its detachments join his army (and are released with it). A player's own detachments have no general, so no AI ever takes them over. The only AI that commands a player's units is a general the player has given them to, when he is not in advise-only mode. A direct order releases a unit from its general.

Controls: right-click a counter (Detach the infantry/cavalry/guns, Detach a unit…, Split in two, Rejoin *division*), or **Detach ▾** and **Rejoin** on the drill bar. A detachment's counter has a dashed yellow line under it.

## 2. Formations

Each arm of a unit has its own formation: `Division.foot`, `.horse` and `.guns`. Multipliers are against Line.

| Formation | Key | Code | Speed | Fire | Melee | From fire | From guns | From a charge | Flank weakness | Turn °/s | Forms in |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Line | L | L | 1 | 1 | 1 | 1 | 1 | 1 | 1.3 | 20 | 10 s |
| Column | C | C | 1.3 | 0.45 | 1.4 | 1.1 | 1.6 | 0.9 | 1.0 | 45 | 8 s |
| Square | Q | Sq | 0 | 0.55 | 0.6 | 1.3 | 2.2 | 0.1 | none | any | 15 s |
| Skirmish | K | Sk | 1.0 | 0.6 | 0.5 | 0.5 | 0.5 | 1.6 | 0.6 | 60 | 8 s |
| Horse: line (charge) | L | L | 0.85 | 0.6 | 1.4 | 1.0 | 1.2 | 1.0 | 1.2 | 30 | 6 s |
| Horse: column | C | C | 1.0 | 0.5 | 1.0 | 1.1 | 1.3 | 1.1 | 1.0 | 45 | 5 s |
| Guns: limbered | U | Lb | 1 | 0 | 0.3 | 1.2 | 1.2 | 1.5 | 1.5 | 45 | 10 s |
| Guns: unlimbered | U | Dp | 0 | 1 | 0.5 | 1 | 1 | 1.3 | 1.5 | 8 | 15 s |

- **Forming:** while forming, an arm deals x0.5 and takes x1.3 (x1.6 from a charge, and charged horse counts it as a flank). The men move at half pace (guns and squares not at all).
- A square told to march opens into line first. A routing unit leaves its guns and breaks its square.
- **Ground:** skirmishers in woods or a town fire x1.3 and take x0.8; formed troops there fire x0.85. Horse fights x0.5 in woods and x0.6 up a slope. A horse-only force moves x0.7 through forest and mountains.
- **The AI's drill:** units under a general (not in advise-only mode, not released) form square against horse attacking them, column on a march of more than 150 blocks with no enemy near, and line otherwise. Their horse forms the charge line in battle. Guns limber to move and unlimber when halted in or near a battle or on a fire mission, unless you set the guns yourself (`gunsHeld`).
- **In the world:** soldiers stand in their formation (`Drill.place`): a line two or three ranks deep and as wide as the order's frontage, a column four files wide (horse two), a hollow square facing out, and skirmishers scattered in cover. Limbered guns stay hooked to their teams; unlimbered guns are unhitched.

## 3. Facing

`Division.facing` is a Minecraft yaw (0 = south). Blows are classed by their bearing from the target's front:

- within **60°**: front. Within **120°**: flank. Beyond: rear.
- flank: x1.5 casualties and x1.5 organisation loss, times the formation's flank weakness (a line x1.3). Rear: x2 and x2.5. The Envelopment tactic doubles the flank weakness.
- a formed square (or the Hedgehog tactic) has only a front.
- **fire arcs:** off its front, a line brings 30% of its fire to bear and other formations 60%; to its rear, 20%. A square fires every way.
- **turning:** on first contact a unit snaps to face its enemy, unless you set its facing (`faceHeld`). After that it turns at its formation's rate toward its first-met enemy.

Controls: right-drag, **E** then click (Face), or `|face=` on a queued move. The facing arrow on the counter turns blue when you have set it.

## 4. Morale

Organisation is the unit's morale.

| State | When | Shown |
|---|---|---|
| Steady | 50% or more | green dot |
| Wavering | under 50% | yellow dot |
| Routing | broke in battle | red dot, yellow top edge |
| Shattered | routed for the third time, or under a quarter of its men | grey dot |

- **Rout:** in battle at **12%** (`ROUT_AT`; 6% in guard mode; never when surrounded). It runs from the enemy at x1.2 and takes only orders to fall back. Every friend within 60 blocks loses 1.2% a second while it runs.
- **Rally:** with **35%** organisation and no enemy within **120** blocks it rallies and holds.
- **Shatter:** a third rout (`SHATTER_ROUTS`), or fewer than a quarter of its men raised, shatters it. It marches home and refits there.
- **What lowers morale:** casualties, flank and rear blows (above), artillery, volleys (by rank x1.35), routs nearby, being charged (the impact) and fatigue (up to x1.4 morale loss).
- **What steadies it:** a general within 120 blocks (x0.85 loss), a friend within 50 (x0.9), high ground (x0.9), and winning a melee (+10%).

## 5. Fire control

| Setting | Effect |
|---|---|
| Fire by rank (default) | a volley every 3 s (`RELOAD`); x1.35 organisation loss; light smoke |
| Fire at will (Y) | x1.15 casualties; heavy smoke |
| Hold fire (O) | silent and hidden until told to fire |
| Range bands | point blank ≤ 16 blocks x1.6; effective ≤ 30 x1.25; long x1 |
| Smoke | builds 4% (by rank) or 12% (at will) a second; clears 8% a second; up to -35% aim |
| Ammunition | the division's supply; at none, fire x0.15. A detachment draws from its division |
| Guns: canister | within 40 blocks; x2.5, and x1.3 more against horse |
| Guns: shell | to 400 blocks; halves the target's dig-in protection |
| Guns: round shot | beyond; heavy against columns and squares |
| Guns: Auto (default) | canister, then shell, then round shot by range |
| Gun arc | ±45° of the front; guns re-lay 8°/s |
| High ground | guns x1.25 range and x1.2 fire; woods and towns x0.6 |

## 6. Melee and charges

- **Melee** (within 12 blocks) kills x1.6 faster than fire.
- **Charge** (Z, then click an enemy): the unit runs at its target. A 25-block run-up gives cavalry **x2.5** and infantry (the bayonet charge) **x1.6** on impact. The bonus fades to nothing over **8 s**, and a shorter run-up gives less.
- **Tired horse:** after 12 s of melee, horse fights x0.6.
- **Heavy vs light:** cuirassiers against light horse x1.35 (and light against heavy the inverse).
- **Square:** a charge on a formed square does x0.1, and the square's volleys cost the horse men. Horse halts 20 blocks short of a square unless ordered to charge it.
- **Flank charge:** horse on a line's flank or rear, or on infantry changing formation, does x1.6 casualties and x2 organisation loss.
- **Pursuit:** horse against routers does x2. Cavalry ordered to attack a target that routs keeps chasing it while it is within contact.

## 7. Movement

- **Walk** or **Run** (J, a double right-click, or `|run`): x1.5 speed. A charge always runs.
- **Fatigue** (0 to 1; Fresh, Winded, Tired, Exhausted): +1.2% a second running, +0.2% marching (a column half that), +1% in melee, +0.2% firing, -1% resting. It costs up to 35% fighting power and 30% speed, and up to 40% more morale loss.
- **Guard** (I): never advances or gives chase by itself; it stands to 6% before routing.
- **Loose order** (N): x0.75 casualties from fire and guns, x0.85 fire, x0.8 melee, but x1.25 from a charge.

## 8. Orders and their queue

Each order (`war/Order.java`) can carry `run`, `width` (frontage in blocks), `face` (a yaw at arrival), `target` (a division followed until it breaks), `secs` (a timed hold) and `arg` (a formation for DRILL). New order types are CHARGE, DRILL (a formation change) and REJOIN.

- **Shift** appends an order to `order.then`; a plain order replaces the order and its queue. Queueable orders are move (with facing, frontage and formation), attack, charge, hold, defend line, formation changes, limber/unlimber and rejoin.
- **An order is done** on arrival; when its target is destroyed, routing or falling back; or when a timed hold runs out. A hold "until relieved" (no time) never finishes.
- **On the map:** the selected units' queued steps are numbered markers with the order's letter (M move, A attack, C charge, H hold, D defend, F fall back, J rejoin, or the formation code). Drag a marker to move that step. Right-click it to remove the step or clear the queue. Backspace drops the last step. The tooltip lists the queue.
- **Generals' plans:** shift on Offensive, Defend or March adds the operation to his plan (`General.queue`, up to 8 steps). The next step begins when the objective is taken, the army arrives, or a defence has been held quiet for 30 seconds (`Operations.DEFEND_DONE`). He logs each step: "Objective X taken: marching on to Y". A general in advise-only mode plans nothing. A direct order to one of his divisions releases it.

## 9. Controls on the commander's map

| Control | Does |
|---|---|
| Right-click | move (on an enemy: attack it, followed). Ctrl: attack. Alt: fall back. Shift: queue |
| Double right-click | move at the double |
| Right-drag (units selected) | destination at the drag's start, facing along the drag, frontage = its length |
| L C Q K | line, column, square, skirmish (shift: queued) |
| U | limber / unlimber |
| Y / O | fire by rank or at will / hold fire |
| I / N / J | guard / loose order / run |
| E | face: click the point |
| Z | charge: click the enemy |
| B | defend a line (was L before 0.3.0) |
| Backspace | drop the last queued order |
| Ctrl+G / Ctrl+U | group the selection / ungroup |
| Drill bar | formations, limber, shot, fire, hold fire, guard, loose, run, face, charge, detach, rejoin, form front |
| Unit cards | the selection's army or division with its detachments; click selects, ctrl/shift-click adds, right-click orders |
| Form front | with several units selected, click both ends of a front: they spread along it facing out |

## 10. Saves and sync

All new fields are optional NBT keys with defaults, so older saves load unchanged.

- Division keys: `foot`, `horse`, `guns`, `forming`, `faceHeld`, `gunsHeld`, `fire`, `ammo`, `guard`, `loose`, `fatigue`, `routing`, `shattered`, `routs`, `parent`.
- Order keys: `run`, `width`, `face`, `target`, `secs`, `arg`.
- General keys: `queue`.

An old save with no formation set faces each unit toward its next waypoint. Smoke and the charge clock are not saved.

The map is synced through the existing snapshot (`Field.live`). Everyone sees each unit's arms, formations, forming state, morale and detachment mark. The owner also gets its parent, fire, ammunition, guard, spacing, fatigue, held facing, routing state and units.

## 11. Devtests

Run them with `OCTOCRAFT_TESTS=<name>`. Each prints `ok` / `WRONG` lines and ends with `DEVTEST <name>: PASS/FAIL`.

| Test | Checks |
|---|---|
| `detach` | split by arm, by unit, in two; men and supplies shared; the staff rule; at most 4; a detachment's detachment; save round trip; rejoin refused far off, then all back; a general's detachments stay in his army, a player's have no general |
| `formations` | forming takes time and halts; a square against a charge; column, line and skirmish under the guns; limbered guns don't fire; guns told to march limber up, wait, then move |
| `facing` | front/flank/rear told apart and their multipliers; a square has no flank; a unit turns to face an enemy on its flank |
| `morale` | wavering; a rout in battle; a third rout shatters; rallying when clear; a general and friends steady it, fatigue shakes it |
| `firecontrol` | at will vs by rank; range bands; smoke; no ammunition; canister/shell/round shot by range; canister's reach |
| `charge` | the impact and its fading; a short run-up; tired horse; pursuit; heavy vs light; a live charge order going home |
| `orderqueue` | attack → move → defend queued; replace; remove and drag a step; save mid-queue; the attack done when its target dies; the move done on arrival; a general's march-then-defend plan; advise-only plans nothing; a direct order releases |

## 12. Code

- `war/Drill.java`: formations, numbers, and the rules (blow, side, morale, steadiness, fatigue, placement).
- `war/Detachments.java`: split and merge.
- `war/Field.java`: orders and their completion, facing, the AI's drill, exchange and bombardment, rout and rally, movement.
- `war/Command.java`: SPLIT, MERGE, DRILL, FACE, FIRE, AMMO, GUARD, SPACING, RUN, FRONT and UNQUEUE (ops appended to keep the network ordinals), the order options and the queue.
- `war/Order.java`, `war/Division.java`, `war/General.java`, `war/Operations.java`: state, saving, the generals' plans.
- `war/Soldiers.java`, `war/Tactics.java`, `war/DivisionVehicles.java`: the men's places and the guns' teams in the world.
- `client/army/TacticsUi.java`, `client/army/ArmyMapUi.java`, `client/army/ClientArmy.java`, `client/ArmyScreen.java`: the map and the tabs.
- `client/DevDriver.java`: the devtests.

# Naval tactics: sea battles ship by ship

When hostile fleets meet, they fight a real-time battle on the commander's map. Every ship sails, turns, reloads and
fires on her own. You can command any of your ships directly; the rest are fought by their admiral, or without one by
their captains. All the numbers below are public static fields in `war/navy/NavalTactics.java`, so they can be tuned
without touching the logic.

## Code map

| File | What it does |
|---|---|
| `war/navy/NavalBattle.java` | The battle itself, in pure Java with no world access (the devtests run it directly). It holds the ships (`Warship`), orders (`Plan`/`Order`), sailing, gunnery, damage, morale, boarding and capture. |
| `war/navy/NavalAi.java` | Admirals (squadron: line, gauge, crossing the T, focus fire, shot, boarding) and lone captains. |
| `war/navy/NavalBattles.java` | Server side. Starts and joins battles from `Fleets.battles()`, steps them every 4 ticks, refreshes the wind, land and commands once a second, turns events into messages, moves sunk and captured ships between fleets, ends battles, draws smoke, splashes and sound, syncs the ships to the client (`live`), and takes player orders (`order`). |
| `war/navy/NavalTactics.java` | Every tuning number. |
| `war/navy/NavalWind.java` | The wind field (`at(x, z, dayTime)`) and the `FIXED` override for tests. |
| `client/army/NavyBattleUi.java` | Ships on the map, arcs, shots, wind compass, ship cards, battle buttons and hotkeys. |
| `client/army/NavyMapUi.java` | Hooks NavyBattleUi into the navy layer; "Give battle…"; the admiral's Advise/Command toggle. |
| `war/navy/Fleet.java` | `Ship.crew` and `Ship.sails` (saved only when below 1, so old saves load fully manned). |
| `war/navy/Admiral.java` | `adviseOnly` and the battle modifiers derived from skills and traits. |

## Starting and ending

- Fleets meet under the old rules: hostile fleets within `Fleets.ENGAGE` (80 blocks), one side aggressive or very close, and one able to see the other. Instead of the old abstract exchange of fire, `NavalBattles.engage` starts a battle, or adds the fleet to one already under way.
- Friendly Strike, Escort and Patrol fleets within 120 blocks join it (`reinforce`).
- "Give battle…" in the fleet menu forces a fight with a visible enemy fleet within `Fleets.GIVE_BATTLE` (160 blocks).
- Each fleet joins in line ahead (12 blocks apart) astern of its map position, heading toward the enemy.
- Ships move at `PACE` (6) times their map speed. The battle steps every `STEP_TICKS` (4 ticks, 0.2 s).
- A ship more than `DISENGAGE` (170 blocks) from every enemy has escaped.
- The battle is over when one side has no ship still fighting, or when there has been no enemy within 120 blocks for `QUIET` (30 s).
- At the end, struck ships nobody took go to the side left holding the sea (or re-hoist their colours), prizes join the captor's fleet, and a beaten fleet with a home port goes home.
- Battles are not saved. After a reload, fleets still close together meet again and start a new battle.

## Sailing

- The wind is from a direction (0 = from the east, 90 = from the south, the map's angles) with a strength 0..1. The prevailing direction depends on latitude: trades near the equator, westerlies in the middle latitudes, easterlies near the poles. It swings up to ±60° from that with a slow noise field, and it is stronger in rain and storms.
- Points of sail, as a share of top speed by angle off the wind:

  | Angle off the wind | Share of top speed |
  |---|---|
  | Under 50° (`IRONS`, in irons) | 0 |
  | 55° | 0.45 |
  | 70° | 0.72 |
  | 90° | 0.92 |
  | 125° | 1.0 |
  | 150° | 0.9 |
  | 180° | 0.78 |

  Once a ship is out of irons she makes at least 0.3. Strength scales speed (`windSpeed`): calm is slow, and a gale reefs.
- Each Seamanship level above 1 lowers the in-irons angle by `POINTING` (3°).
- A sailing ship ordered upwind tacks (with hysteresis so she doesn't dither) and wears when she can't come about.
- Steamers (ironclads, monitors) ignore the wind. Full ahead burns `FULL_BURN` (1.6×) the coal; half ahead is `HALF_AHEAD` (0.6) speed. Ships with both use whichever is faster unless told "sail only" or "steam only".
- Turn rates in degrees a second: clipper 10, frigate 12, man-of-war 8, ironclad 7, monitor 6. They are faster with Seamanship.

## Gunnery

- Batteries and their reload times:

  | Ship | Each broadside | Turret | Chasers |
  |---|---|---|---|
  | Man-of-war | 16, reload 10 s | none | 2, reload 6 s |
  | Frigate | 9, reload 9 s | none | 1.5, reload 6 s |
  | Ironclad | 6, reload 10 s | 26, reload 16 s | 3, reload 8 s |
  | Monitor | none | 20, reload 16 s | none |

- Arcs: a broadside covers 45–135° off the bow on its own side, bow chasers ≤30°, stern chasers ≥150°, and turrets 25–160° either side (a monitor's ≥12°).
- A friendly ship within `MASK` (4 blocks) of the line of fire masks it.
- The share of a salvo that hits (`hitShare`) depends on:
  - accuracy 0.6, falling off with range toward the shot's reach (round shot reaches 75);
  - the target's size;
  - the firing ship's crew;
  - the admiral's accuracy;
  - inshore and open-sea factors for monitors;
  - the weather gauge (+`GAUGE` 0.2 at a moderate wind, scaled by strength).
- Reloads are slower short-handed (down to 35% speed at no crew) and faster under Gunnery. A change of shot reloads.
- Raking: a shot within `RAKE_CONE` (25°) of the target's fore-and-aft line does ×1.5 hull, ×2.5 crew and ×2 guns, ×1.25 more from astern, and costs 5% morale.

## Shot and armour

| Shot | Reach | Hull | Sails | Crew | Guns | Fire | Pierce |
|---|---|---|---|---|---|---|---|
| Round | 1.0 | 1.0 | 0.25 | 0.5 | 1.0 | 0.02 | 1.0 |
| Chain | 0.55 | 0.15 | 1.6 | 0.3 | 0.2 | 0 | 0.2 |
| Grape | 0.3 | 0.08 | 0.3 | 2.2 | 0.3 | 0 | 0.1 |
| Shell | 0.9 | 1.1 | 0.4 | 0.8 | 0.8 | 0.3 | 0.35 |

Penetration against armour is `0.1 + 0.9·r^1.5`, where r = gun piercing × shot pierce / armour, capped at 1. Unarmoured
ships always take full damage.

## Damage, fire and leaks

- Hull: the ship sinks at 0.
- Sails: slow a sailing ship.
- Crew: slows reloading and decides boarding.
- Guns: per battery; the battery facing the shot is hit.
- Fire:
  - starts from shell (and a little from round shot);
  - grows at `FIRE_GROW` and is fought by the crew at `FIRE_FIGHT`;
  - burns hull and crew and costs morale;
  - spreads to ships within 8 blocks;
  - above `MAGAZINE_AT` (0.6) it may reach the magazine (1.2% a second), and the explosion destroys the ship and damages everything within 16 blocks.
- Leaks: start when the hull is below 60%. The pumps slow them.
- Crew and sails carry over after the battle and are made good in port.

## Morale, striking, prizes, boarding

- Morale starts at 0.75 plus the admiral's bonus (+0.05, or +0.12 for Inspiring).
- It falls with casualties, hull damage, raking, fire, and friendly ships lost within 80 blocks. It rises when enemies are lost, and slowly near the flagship.
- Below `WAVER` (0.25) or 22% hull, an AI-run ship runs. Below `STRIKE` (0.12) she strikes.
- Possession: an enemy within 14 blocks of a struck ship for `TAKE` (4 s) takes her. A prize crew of up to 20% of the captor's crew goes across, and the prize changes side and fleet.
- Boarding: the attacker must be within 7 blocks.
  - Strength is crew plus marines (×3).
  - The defence is multiplied by 1.5 on an ironclad and 4 on a monitor.
  - Losses and morale fall in proportion to the strengths.
  - The defenders give up below a quarter of the attackers' strength, below 10% crew, or on striking.
  - The attackers give up below half the defenders' strength or when their morale wavers.
- Scuttle sinks your own ship or prize.

## The AI

- Captains, with no admiral or under one who advises only, close with the nearest enemy (or a struck ship) and fire grape when close.
- Admirals:
  - keep a stable leader (the flagship first), with the rest in line astern in order of position;
  - choose a focus target: the enemy nearest the middle of their line, weighted toward damaged ships;
  - under sail without the gauge and far off, beat to windward first;
  - cross the enemy's T while far and not yet across his bows, otherwise engage the focus at their range (30 normal, 45 Cautious, 20 Aggressive, 25 for ironclads);
  - let the followers keep the wake, or close on the focus in the melee;
  - pick the shot by range and target (round on iron, grape close, chain on a fleeing sailing ship, shell within reach);
  - board at 2.5:1 or against a crew below 40%;
  - send damaged or broken ships away.
- A ship you give an order to stays yours until you press X (back to the admiral or captain).

## Admirals' skills and traits in battle

- Gunnery: reload ×(1 − bonus); Gunnery Expert ×0.9 more.
- Fire bonus: multiplies the damage dealt, as before.
- Seamanship: points 3° a level higher and turns faster; fewer hits taken, as before.
- Accuracy: 1 + his command bonus.
- Inspiring: morale +0.12.
- Cautious: fights from range and runs sooner. Aggressive: fights close.
- Advise only: the bonuses stay, but the ships are fought by you and their captains.

## Controls (navy layer)

Zoom in on a battle so that fleets are drawn as ships.

| Action | Effect |
|---|---|
| Click a ship or her card | Select her |
| Ctrl- or shift-click | Add or remove a ship |
| Ctrl+A | Select all your ships in the battle |
| Right-click the sea | Sail there (several ships form a line ahead ending there) |
| Right-drag | Sail there and finish on the heading of the drag |
| Right-click an enemy | Attack her |
| Right-click your own ship | Follow her |
| 1, 2, 3, 4 | Round, chain, grape, shell |
| F | Fire at will / hold fire |
| L, K, J | Line ahead, line abreast, screen (the others form on the first selected) |
| H | Hold (heave to) |
| C, G, B, T | Close with, keep off, board, follow (each then waits for a click on a ship; right-click or Esc cancels) |
| R | Run |
| E | Sail+steam / sail only / steam only |
| Z | Full / half ahead |
| X | Back to the admiral or captain |
| Delete | Scuttle |

The one-key orders can be changed under Options, Controls ("Octocraft: commander's map, navy"); F1 on the map lists
them as bound. See [SETTINGS_AND_KEYS.md](SETTINGS_AND_KEYS.md).

## Balance (from the sim harness and the devtests, with seeded runs)

| Matchup | Result |
|---|---|
| Ironclad vs two men-of-war | Ironclad wins about 8 in 8, with ~75% hull left |
| Monitor vs two frigates, inshore | Monitor ahead after 45 s every time; wins a long fight |
| Three men-of-war under an admiral vs three under captains | Admiral wins about 6–7 in 8 |
| Even fight, captains on both sides | The side with the weather gauge wins nearly always |
| Three under an admiral vs four under captains | Admiral usually loses; even a skilled admiral wins only about 1 in 8 |

So handling beats equal numbers, but it does not yet make up for a 4:3 disadvantage.

## Devtests

These are registered before "kit" in `client/DevDriver.java`. Each check prints ok/WRONG, then `DEVTEST <name>: PASS/FAIL`.

- `navalwind`: points of sail, irons, gale and calm, Seamanship pointing, steam ignoring the wind, coal at full and half ahead, sail-or-steam frigates, tacking upwind, the wind field.
- `broadside`: arcs, range, reload (crew, admiral, change of shot), raking, the four shots, armour, the gauge, ironclad vs two men-of-war, admiral vs captains, monitor vs frigates.
- `boarding`: striking, possession and the prize crew, boarders carrying a ship, a monitor repelling them, scuttling, crew and sails saved (and old saves), advise only, and a struck ship joining the victor's fleet in a world battle.

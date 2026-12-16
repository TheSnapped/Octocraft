# Open points for review (0.3.0)

Kept while working through the list up to the tech tree (14 December 2026). Each entry says what was chosen so
that work could go on, and what could still be decided differently.

## Decisions to confirm
- **Brigades**: forming one takes a general who has no command, or raises a new one (150 from the treasury). A direct
  order to one of its divisions takes that division out of the brigadier's hands until the next operation.
- **Soldiers break** after about 35% losses (`Drill.LOSS_MORALE`); before, units seen by a player fought to the last man. A general who is
  killed is succeeded at once by a colonel with new, random traits, free of charge; the old one's record is lost.
- **Battlefield pace**: within 320 blocks of an enemy, units now move at a battle pace (foot 2.2, guns 2.4, horse 5 blocks
  a second) instead of the slower marching pace of the map. A charge: horse canter 7, gallop 10.5; foot 4.3, then 5.8.
- **Co-op**: the polls stay open a day, half the members can call them, even votes keep the leader. A rising takes a share of the
  towns (20% plus half the rebels' share of the members), the unhappiest and furthest first, never the capital. Nobody else has to agree to it.
  Disbanding, the flag, factions and drawing coins stay with the leader alone.
- **Money**: bonds up to 8 days of taxes at 15% interest over 10 days; duty 6%; the counter's margin 20% either way; prices can
  move between 0.4 and 3 times the cost of making a thing. All are constants at the top of `world/Market.java`.

## Answered on 15 December 2026
Offensives (the general's risk), land to subjects (own and unclaimed), AI-led states (no land of their own, no breaking away, annexed at
will), capitals, offline players, massacre, harsh laws (aid from the overlord), storage (160 GB: the 119 GB 1:500 world fits, with no room
for a full backup beside it). The tech tree: docs/TECH_TREE.md.

## To know
- Unclaimed land given to a subject counts against that subject's own claim limit; land in a native homeland still angers its people.
- A state's loyalty now only decides calls to arms and land swaps.
- Truce protection doesn't stop pistons and fluids from outside the border. The land of a nation that is online has no block protection.
- 0.3.0 went out after targeted tests and not a whole run of the test suite.

## Known gaps

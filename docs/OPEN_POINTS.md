# Open points for review (0.3.0)

Kept while working through the list up to the tech tree (14 December 2026). Each entry says what was chosen so
that work could go on, and what could still be decided differently.

## Decisions to confirm
- **Live server and merge**: neither is done. Both wait for a playtest of 0.3.0, as agreed. Putting the 1:500 world on the
  server replaces the world that is there now.
- **Size of the 1:500 world**: 119 GB (10,804 regions), against 17 GB for the 1:1000 world on the server now. Does the hosting plan
  have the disk space, and may that much be uploaded? If not: the open ocean could be left out and made afresh by the server.
- **Offensives at poor odds**: a general told to attack used to wait for good odds for ever. He now settles for less the longer
  he waits, down to 0.8 to 1 after a minute and a half; one with the Defensive trait still refuses.
- **Brigades**: forming one takes a general who has no command, or raises a new one (150 from the treasury). A direct
  order to one of its divisions takes that division out of the brigadier's hands until the next operation.
- **Soldiers break** after about 35% losses (`Drill.LOSS_MORALE`); before, units seen by a player fought to the last man. A general who is
  killed is succeeded at once by a colonel with new, random traits, free of charge; the old one's record is lost.
- **Battlefield pace**: within 320 blocks of an enemy, units now move at a battle pace (foot 2.2, guns 2.4, horse 5 blocks
  a second) instead of the slower marching pace of the map. A charge: horse canter 7, gallop 10.5; foot 4.3, then 5.8.
- **Land to subjects**: only the overlord's own land can be given, not unclaimed land; the capital never.
- **AI-led states**: at most 4 for each nation and 8 towns for each state. Taking one back needs loyalty 50 and 60 political power; at
  loyalty 4 it breaks away. A state founded on an empty town needs some stores to start (about 200 logs and 150 stone).
- **Occupation**: every number is a first guess (90 seconds unopposed to take a town, 45 to free it, the costs in political
  power, the unrest). The beaten nation always keeps its capital in a dictated peace. Building sites in an occupied town go on.
- **Players who are offline** can be occupied like anyone else. Should a nation be safe while nobody of it is online?
- **Massacre** is one of the occupation policies because you asked for it. It is only a number and a message, with heavy
  costs (the nation is an outcast for 20 days). Say if you want it toned down or behind a server setting.
- **Co-op**: the polls stay open a day, half the members can call them, even votes keep the leader. A rising takes a share of the
  towns (20% plus half the rebels' share of the members), the unhappiest and furthest first, never the capital. Nobody else has to agree to it.
  Disbanding, the flag, factions and drawing coins stay with the leader alone.
- **Money**: bonds up to 8 days of taxes at 15% interest over 10 days; duty 6%; the counter's margin 20% either way; prices can
  move between 0.4 and 3 times the cost of making a thing. All are constants at the top of `world/Market.java`.

## Known gaps
- Harsh laws: a chartered state starts with its overlord's laws, and a bad set keeps a new one under the
  50 happiness it needs to grow until it has built for its people. The overlord's laws are yours to choose.

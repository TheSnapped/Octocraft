# Third-party software shipped with Octocraft

## Distant Horizons

- What: far-terrain level-of-detail rendering (lets players see the land kilometres away).
- Version: 3.4.0 for Minecraft 1.21.1 (NeoForge/Fabric jar), set in `gradle.properties` (`distant_horizons_version`).
- Authors: James Seibel and the Distant Horizons team.
- Licence: GNU LGPL v3.0 only (`LICENSE.LESSER.txt` and `LICENSE.txt` inside the bundled jar).
- Source: https://gitlab.com/distant-horizons-team/distant-horizons
- How it is shipped: the official, unmodified jar from Modrinth, nested inside the Octocraft jar (NeoForge jar-in-jar,
  `META-INF/jarjar/`). Octocraft talks to it only through its public API (`client/compat/DistantView.java`).
- Replacing it: put any other Distant Horizons jar in the `mods` folder; NeoForge loads the newer of the two. Removing
  it: Octocraft runs without it (no far view).

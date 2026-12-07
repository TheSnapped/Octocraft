# Octocraft

A Minecraft mod that turns Minecraft into a WW2-era RTS and town builder. Work in progress: town building with an eagle view, six building styles (four of them European regions), 23 building types, roads, town levels, walking citizens and debug commands (see `docs/TOWN_BUILDING.md`).

- Minecraft 1.21.1, NeoForge 21.1
- License: GPL-3.0-or-later (see `LICENSE`)
- Built with AI help (Claude Code).

## Getting started

You need [Git](https://git-scm.com/) and any Java 17+ install to start Gradle. Gradle downloads Java 21 and Minecraft by itself on first run (takes a few minutes).

```
git clone https://github.com/TheSnapped/Octocraft.git
cd Octocraft
./gradlew runClient      # start Minecraft with the mod (Windows: gradlew.bat runClient)
./gradlew build          # build the mod jar into build/libs/
```

IntelliJ IDEA: File > Open > pick the folder, it imports the Gradle project. Run configurations appear after the import.

## Project layout

- `src/main/java/dev/octocraft/` - Java code (`Octocraft.java` is the entry point; package overview in `docs/TOWN_BUILDING.md`)
- `src/main/resources/data/octocraft/` - town data as JSON: buildings, building supplies, town levels, road types, styles; structures per style; world generation
- `src/main/resources/assets/octocraft/` - textures, models, translations
- `tools/` - Python generators for structures (with an automatic check for holes and floating blocks), citizen skins and textures

## Working together

1. `git pull` before you start.
2. Make a branch for bigger changes: `git switch -c my-feature`.
3. Commit, `git push`, open a pull request on GitHub, the other one reviews.

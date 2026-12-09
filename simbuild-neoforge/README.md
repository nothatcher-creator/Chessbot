# SimBuild (NeoForge 1.21.1)

This is the Minecraft 1.21.1 port of SimBuild 1.10.0. It has the same features, controls and catalog as the Forge 1.20.1 version. The full guide is in [`../simbuild-forge/README.md`](../simbuild-forge/README.md).

## Install
1. Install **NeoForge 1.21.1** (21.1.x). This port does not support Forge on 1.21.1.
2. Put `simbuild-neoforge-1.21.1-1.10.0.jar` in your `mods` folder.
3. Play in **Creative mode** and grab the **Architect's Wand** from the *Tools & Utilities* tab.

## Coming from 1.20.1
- Builds you saved to **My Builds** and share codes made in 1.20.1 still work. They are upgraded to 1.21.1 block data the first time they're loaded.
- Copy your 1.20.1 world into 1.21.1 the usual way. Minecraft upgrades the world, and the SimBuild data saved inside it comes along.
- Multiplayer: the server and every player need the 1.21.1 jar. You can't mix it with 1.20.1.

## Building from source
This project has no copy of the textures, models or catalog files. It reads them from `../simbuild-forge/src/main/resources`, so keep both folders side by side. Its own `pack.mcmeta` and `META-INF/neoforge.mods.toml` take priority over the shared ones.

```
./gradlew build      # Java 21 -> build/libs/simbuild-neoforge-1.21.1-1.10.0.jar
```

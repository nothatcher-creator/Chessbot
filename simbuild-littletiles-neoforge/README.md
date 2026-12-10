# SimBuild: Realistic (LittleTiles addon), NeoForge 1.21.1

This is the 1.21.1 port of the LittleTiles addon, version 1.10.0. It has the same features as the 1.20.1 version, plus My House, the very detailed pickup truck, random car colours and the one-house world (see [`../simbuild-neoforge/README.md`](../simbuild-neoforge/README.md)). The full guide is in [`../simbuild-littletiles/README.md`](../simbuild-littletiles/README.md).

## Requirements (NeoForge 1.21.1)
- NeoForge 21.1.x
- SimBuild for 1.21.1, version 1.15.0 or newer (`simbuild-neoforge-1.21.1-1.15.0.jar`)
- LittleTiles 1.6.0-pre244 or newer, NeoForge 1.21.1 build
- CreativeCore 2.13.57 or newer, NeoForge 1.21.1 build

LittleTiles and CreativeCore only release 1.21.1 builds for NeoForge, which is why this port uses NeoForge. Put all four jars in `mods`. Then open the catalog (**B**) → **Style** → **Build quality** → **Realistic (LittleTiles)**.

## Building from source
This project reads its resources from `../simbuild-littletiles/src/main/resources` and compiles against `../simbuild-neoforge/build/classes`. Build `simbuild-neoforge` first, then run:

```
./gradlew build      # -> build/libs/simbuild-littletiles-neoforge-1.21.1-1.10.0.jar
```

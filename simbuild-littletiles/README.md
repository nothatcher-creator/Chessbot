# SimBuild: Realistic (LittleTiles addon)

An addon for **SimBuild** that uses **LittleTiles** to build at 1/16th-block detail. It uses the same controls and catalog, but everything looks much more like a real house.

## Requirements (Forge 1.20.1)
- SimBuild 1.2.0+
- LittleTiles 1.6.0 (pre150 or newer)
- CreativeCore 2.12.30+

Put all four jars in `mods`. Then open the catalog (**B**) → **Style** → **Build quality** → **Realistic (LittleTiles)**.

## What changes in Realistic mode
| Tool | Blocky | Realistic |
|---|---|---|
| Room | full-block walls | **4px walls** on the outside edge, with corner posts, white **skirting boards** and **crown moulding** |
| Wall | full blocks | 4px wall centred in the block, with end posts |
| Roof | stairs and slabs | **smooth 3px roof shell** at a true 45 degree pitch (shed roofs are half that), half-block overhang, ridge cap and filled gable ends |
| Window | glass panes | real **window frame**, glass set in the middle of the wall, **glazing bars** between panes, a **sill** that sticks out, and thin **shutters** |
| Door | vanilla door | vanilla door with a wooden **architrave** around it. Wide arches get **rounded corners** |
| Furniture | 116 blocky pieces | 39 **detailed models**: sofas with cushions, beds with pillows and blankets, kitchen counters with sinks and taps, fridges, toilets, bathtubs, desks with computers, lamps that light up, paintings, mirrors and more |

Realistic and blocky builds mix freely. A realistic roof fits on a blocky house and the other way round.
Wall decorations (paintings, shelves, mirrors) sit flush against thin walls.
**Undo (Z)** restores LittleTiles too.
Realistic furniture can be **mirrored (M)** and windows follow the **height offset** option.
You can **save realistic builds to My Builds** too, and the LittleTiles detail is kept.
Saved LittleTiles builds place correctly in the direction you saved them. If you rotate them, the tiles inside each block don't turn with the build.
In-world ghost previews can't simulate LittleTiles, so Realistic mode shows outlines instead.

## Adding furniture
Detailed furniture is in `src/main/resources/assets/simbuild_lt/furniture/detailed.txt`.
Each line is one box: `r0 y0 f0 r1 y1 f1 block`. Coordinates are in 1/16ths of a block: r is to the right, y is up, f is away from you.
Run `../simbuild-forge/tools/validate_furniture.py` on the file to check for typos and overlapping boxes.

## Building
Build `../simbuild-forge` first, since this compiles against its classes. Then:
```
./gradlew build
```
LittleTiles and CreativeCore are downloaded from Modrinth's Maven repository.

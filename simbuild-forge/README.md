# SimBuild (Forge 1.20.1)

Build in Minecraft the way you would in The Sims. Drag out rooms, click a wall to drop on a roof that sizes itself to the building, add windows and doors, furnish from a big catalog, change what you've already built, and save your own builds to the catalog.

## Install
1. Install **Forge 1.20.1** (47.x).
2. Put `simbuild-1.20.1-1.2.0.jar` in your `mods` folder.
3. Play in **Creative mode** and grab the **Architect's Wand** (the shimmering wand with a little house on top) from the *Tools & Utilities* tab.

## Controls (while holding the wand)
| Key | What it does |
|---|---|
| **Right-click + drag** | Draw a room, wall or floor, or select a build to save |
| **Right-click** | Roof / Window / Door / Furnish / Edit |
| **B** | Open the Build Catalog |
| **Shift + mouse wheel** | Switch tools (or **V**) |
| **Z** | Undo (up to 30 steps) |
| **R** / **M** | Rotate / mirror furniture |
| **Shift** while releasing | Cancel a drag |

All keys can be rebound in Options → Controls → SimBuild.

## Previews
- **In the world**: before you click, a see-through ghost shows the exact blocks you're about to place. This works for rooms, walls, floors, roofs, windows, doors, furniture and saved builds. It turns red with a reason when something won't fit.
- **In the catalog**: a 3D model on the right spins and updates as you hover over options. For walls, roofs, windows and doors it shows a sample house in your chosen style. For furniture it shows the piece itself. Drag it to look around.
- **When saving**: you see a spinning preview of exactly what you selected.

## Tools
- **Room**: drag a rectangle to get four walls, a cleared inside and a floor.
- **Wall**: drag a straight wall.
- **Floor**: drag across the ground to re-floor it with your pattern.
- **Roof**: click any wall. The roof finds the building's outline and height and fits itself to it.
- **Window** / **Door**: click the side of a wall.
- **Furnish**: place furniture and your saved builds.
- **Edit**: right-click anything you've built to change it (see below).
- **Save**: drag a 3D box around a build, give it a name, and it's added to the catalog.

## Rooms inside rooms
Draw a room inside a building you've already made and it becomes an inner room:
- its walls match the building's height
- it shares the walls that are already there
- it never covers doors or windows
- it gets its own floor

## Customization
| Section | Options |
|---|---|
| **Style** | 8 one-click style packs; **weathering** (none to heavy) mixes in mossy, cracked and aged blocks for a lived-in look |
| **Walls** | 16 materials, 10 corner posts, height 2–12, **two-tone** lower wall, **top beam**, **foundation** row (8 materials), height matching for inner rooms |
| **Floors** | 12 materials, **8 patterns** (Solid, Checker, Big Checker, Stripes, Border, Diagonal, Speckled, Framed Checker), a **second material**, automatic floors, **ceilings** (these double as the floor of the next storey) |
| **Roofs** | Gable, Hip, Shed or Flat; 18 materials; **overhang** of 0, 1 or 2 blocks; optional **chimney** with real smoke |
| **Windows** | 8 sizes, 9 glass types, sills, shutters, **flower boxes** (random flowers), 12 woods, **height offset** |
| **Doors** | Single, Double, Doorway, Wide Arch; 12 materials; extras: **lamps**, **step**, **awning** |
| **Furniture** | 116 pieces in 11 rooms, **search**, 10 woods, 16 fabric colours, **rotate**, **mirror**, **random colour** for every placement |

## Edit tool: change what's already built
Right-click anything with the Edit tool. A menu shows a spinning preview of the piece you clicked, plus the options that make sense for it:
- **Repaint wall**, **Change trim**, **Re-floor** (uses your pattern), **Change roof** (keeps the shape, swaps the material), **Change glass**
- **Change wood** and **Change colour** for furniture
- **Rotate** furniture 90°, **Remove object**, **Remove connected**
- **Eyedropper**: "Use as my wall/floor/roof/glass/trim" copies a material into your catalog choices

Everything the Edit tool does can be undone with **Z**.

## Saving to the catalog (My Builds)
1. Pick the **Save** tool and drag a box around something, up to 48 blocks on each side.
2. Name it and press **Save to My Builds**.
3. It appears in **Furniture → My Builds** with a 3D preview. Place, rotate and mirror it like any furniture.

Saved builds are stored with the world, so everyone on a server shares them. Chest contents and other block data are kept.
Only the person who saved a build (or an operator) can delete it.

## Realistic mode (LittleTiles addon)
Install `simbuild-littletiles` (plus LittleTiles and CreativeCore) to get a **Build quality** switch in the catalog's Style tab.
See `../simbuild-littletiles/README.md`.

## Adding furniture
Furniture lives in `src/main/resources/assets/simbuild/furniture/blocks.txt`.
Check it with `python3 tools/validate_furniture.py <reports> <file>`.
The `<reports>` folder comes from Minecraft's data generator (`--reports`).
The script checks every block, property and value for every wood and colour.

## Building from source
```
./gradlew build          # jar ends up in build/libs/
./gradlew runClient      # launch a dev client with the mod
```
Requires JDK 17+ (Gradle downloads JDK 17 automatically if needed).

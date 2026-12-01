# SimBuild (Forge 1.20.1)

Build in Minecraft the way you would in The Sims. Drag out rooms, click a wall to drop on a roof that sizes itself to the building, and add windows and doors from a catalog of styles.

## Install
1. Install **Forge 1.20.1** (47.x).
2. Put `simbuild-1.20.1-1.0.0.jar` in your `mods` folder.
3. Play in **Creative mode** and grab the **Architect's Wand** from the *Tools & Utilities* tab.

## Controls (while holding the wand)
| Key | What it does |
|---|---|
| **Right-click + drag** | Draw a room, wall or floor. A ghost outline with a tile grid shows exactly what you'll get. |
| **Right-click** a wall | Roof / Window / Door modes |
| **B** | Open the Build Catalog |
| **V** | Cycle build mode |
| **Z** | Undo (up to 30 steps) |
| **Shift** while releasing | Cancel the drag |

All keys can be rebound in Options → Controls → SimBuild.

## Build modes
- **Room**: drag a rectangle to get four walls. The inside is cleared, a floor is laid, and corner trim (logs, pillars) goes on.
- **Wall**: drag a straight wall. It snaps to the axis you're dragging along.
- **Floor**: drag across the ground to re-floor an area.
- **Roof**: click any wall of a building. The mod finds the building's outline and wall height, then builds a roof with a 1-block overhang that fits it.
  Shapes: **Gable, Hip, Shed, Flat**. Gable ends are filled in with the wall's own material, and stair corners join up automatically.
- **Window**: click the side of a wall. Sizes go from 1x1 up to 5x3. You can pick the glass type, plus an optional **sill** and **shutters**.
- **Door**: click the side of a wall. The door snaps to the bottom of the wall. Types are **Single, Double, Doorway and Wide Arch**, in any wood or iron.

## Catalog
- **Themes**: one-click style packs (Cottage, Medieval, Modern, Desert, Nordic, Blossom, Manor, Cabin) that set every material at once.
- **Walls**: 16 wall materials, 10 corner trims, wall height from 2 to 12, 12 floor materials.
- **Roofs**: 4 shapes and 18 materials.
- **Windows**: 8 sizes, 9 glass types, decoration, and shutter wood.
- **Doors**: 4 types and 12 materials.

Picking an item in the catalog also switches to the matching tool.

## Building from source
```
./gradlew build          # jar ends up in build/libs/
./gradlew runClient      # launch a dev client with the mod
```
Requires JDK 17+ (Gradle downloads JDK 17 automatically if needed).

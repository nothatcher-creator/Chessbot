# Medieval Village & Castle — Minecraft Java datapack

A walled medieval village and hilltop castle, built by one command.

**Version:** Minecraft Java 1.21 or newer, checked against 26.3 (the latest release).

## How to install
1. Create a new world. **Superflat → "The Void" preset** looks best, because the map is a floating island. A normal world also works; the build flattens the area x 0–159, z 0–159.
   Turn **Allow Cheats on** and choose **Creative** mode.
2. In the "Create New World" screen open **Data Packs** and drag `medieval_village_datapack.zip` in.
   For an existing world, put the zip in `saves/<world>/datapacks/` and run `/reload`.
3. In game, run: `/function medieval:build`
4. Wait about 10–30 seconds. You'll see a progress bar, and you'll be teleported to the south gate when it finishes.

Extra commands: `/function medieval:tp_gate`, `/function medieval:tp_castle`, `/function medieval:hints`, `/function medieval:hints_more`.

## What's in the map (160 × 160 blocks)
- **Outer wall** around the whole map: walkable battlements, corner towers, and a gatehouse with a portcullis. The river runs under iron grates at both ends.
- **River** winding north to south, with a **waterfall** where it drops off the north-west highland, sandy banks, lily pads and two bridges.
- **Varied terrain:** a highland, several hills, a raised hill for the castle and a river valley.
- **Castle (north-east):** curtain walls with arrow slits, four corner towers with flags, a gatehouse and stairs up to the wall walk.
  - Courtyard: stables with horses, a well, a garden and training dummies.
  - **Keep:** a great hall with a throne, feast tables, chandeliers, banners and a fireplace. Upstairs are a royal bedroom and a library with an enchanting table. There's a cellar with a dungeon cell, and the roof has turrets.
  - Tower rooms: an armoury, a prison and a storeroom.
- **Church:** a nave with pews, a red-carpet aisle, an altar with candles, stained-glass windows and a rose window. The bell tower has a ladder up to the belfry and a real bell.
- **Blacksmith:** a forge with a lava cauldron and a smoking chimney, blast furnaces, anvils, a grindstone, a smithing table, a quench cauldron, armour displays, a storage room and the smith's bedroom.
- **Market square:** a fountain, 12 colourful stalls with goods, benches and lanterns.
- **Training grounds:** barracks with beds, weapon racks and armour stands, a sparring arena with dummies, an archery range with targets, and a balance beam.
- **Village:** 16 timber-framed houses with full interiors (beds, tables, furnaces, chests and more), farms, a well, lamp posts, trees, villagers and iron golems.

## Hidden parkour (spoilers!)
<details><summary>1. The Waterfall Cave</summary>
Swim to the north-west waterfall (around x 48, z 30) and climb into the gap <b>behind the falling water</b>.
A tunnel leads to an underground cavern with a 17-jump course: stepping stones, fence posts and amethyst.
If you fall you land in water; climb the ladder to retry. A gold alcove with treasure waits at the end.
</details>
<details><summary>2. The Sealed Tower</summary>
The castle's north-east tower has no doors. Go down to the keep's cellar. In the far corner, behind a pile of barrels, is a trapdoor (x 134, y 65, z 16).
It leads to a tunnel and a ladder up into the hollow tower. Spiral up 15 jumps, with a water pool at the bottom to catch falls, to reach the treasure platform at the top.
</details>

## Regenerating / tweaking
`generator.py` builds the whole map (Python 3 + numpy). Run `python3 generator.py out_folder` to rebuild the datapack after changing it.

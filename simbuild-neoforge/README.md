# SimBuild (NeoForge 1.21.1)

This is SimBuild 1.15.0 for Minecraft 1.21.1. It has everything the Forge 1.20.1 version has, plus the features below (1.21.1 only). The full guide is in [`../simbuild-forge/README.md`](../simbuild-forge/README.md).

## Install
1. Install **NeoForge 1.21.1** (21.1.x). This port does not support Forge on 1.21.1.
2. Put `simbuild-neoforge-1.21.1-1.15.0.jar` in your `mods` folder.
3. Play in **Creative mode** and grab the **Architect's Wand** from the *Tools & Utilities* tab.

## Save builds of any size
The 48-block limit on the **Save** tool is gone. A build can be as big as you like.
- **Drag** a box as before, as far as you can reach.
- **Too big to drag across?** Shift+right-click one corner, fly to the opposite corner (up or down too), and Shift+right-click it. The green box follows you so you can see what's selected. Right-click without Shift to clear the first corner.
- The save screen shows the size and block count, plus a simplified preview of a huge build.
- Chunks that aren't loaded are loaded while saving, so a very big build can take a few seconds to save and to place.
- While you place a huge build, it shows as an outline box instead of every block.
- The only cap is 3 million solid blocks, so the server doesn't run out of memory. Save anything bigger in parts.

### My House (LittleTiles addon 1.9.0)
The 1.21.1 LittleTiles addon now includes your house as three catalog items under **Furniture → Houses → My House**:
- **My House & Garage (whole lot)** — everything, 32 × 12 × 32 blocks: house, garage, driveway, street, spruce trees and snow.
- **My House** — just the house (11 × 11 × 19 blocks), with its 24 moving parts: doors, beds, lights, chimney smoke and the kettle's steam.
- **My Garage** — just the garage (8 × 5 × 8 blocks), with its opening garage door and loft ladder.

### Very detailed pickup truck (LittleTiles addon 1.9.1)
**Furniture → Vehicles → Pickup Truck (very detailed)** is built at 1/64th-block detail, about 6 × 2 × 2½ blocks. It has 23 parts you can open or move:
- the hood, tailgate, fuel door and rear slider window
- all four doors and their windows
- the mirrors, sun visors and running boards
- the glovebox, console lid and rear armrest
- the horn, radiator fan, push-to-start button and spare tire winch

## New in 1.15.0 (with the LittleTiles addon 1.10.0)

### Random car colours
Every time you place a car or truck it gets a random real-world colour. Most are white, black, grey and silver, with some blues, reds and other colours. The windows, tyres, lights and trim keep their own colours. The cars that change are the Hatchback, Pickup Truck, Sedan and the very detailed Pickup Truck. To keep a car's own colour, turn off **Vehicles get a random real car colour each time** at the top of the catalog's **Furniture** tab (it shows with Style set to Realistic).

### Your houses in a real town
The Real Place screen has a new **Your houses** option: **Off**, **A few**, **Some** or **All that fit**. With it on, real houses in the town are swapped for **My House**, and real garages for **My Garage**, wherever they fit on the plot. They face the street. LittleTiles builds you've imported (at least 4 × 4 blocks on the ground and 3 blocks tall) can stand in for houses too. You need **Real buildings** on, with **Buildings** set to Full.

### One-house world
On the Real Place screen, set **Make** to **One house**. Type an address, such as `12 Main Street, Perth`, and press **Find**. The world is a small area around that one building with the street and land around it. The building itself is made in LittleTiles, from everything OpenStreetMap knows about it:
- its real outline, including L-shapes and odd angles
- its height and number of storeys
- its roof shape: gabled, hipped, half-hipped, skillion, gambrel, mansard, flat, dome, onion or cone
- its wall and roof materials and colours. A mapped colour is painted exactly onto the tiles.
- its separate parts, like a church tower and nave
- the front door at the mapped entrance (or the side facing the street), with a step

Inside there are floors, a ceiling and a light on every storey, and stairs. Windows have frames, glass and sills.

If OpenStreetMap only has the outline, you get a plain shell in LittleTiles to finish yourself. If nothing is mapped at the address, you get a plain shell where it should be. You start at the front door, and a chat message says what was built and what it was based on. Without the LittleTiles addon, the same house is made from ordinary blocks.

Older worlds don't change.

### Turning builds with LittleTiles detail
Saved builds can be turned (**R**) and mirrored (**M**), and since 1.11.1 the LittleTiles tiles inside each block turn with them. Before, curved glass and other fine detail came out jagged and sheared. The Edit tool's **Rotate** and **Move** now turn LittleTiles tiles too.

Builds saved before 1.11.1 don't record which way you were facing when you saved them, so their tiles still can't turn. To fix one, place it facing the same way you saved it (it looks right then), save it again, and delete the old copy.

## Your build library: use builds in any world
Every build you save, or add with Import, is also kept on your computer in `config/simbuild/builds`, one `.simbuild` file per build.
- **Single player** (or hosting a LAN world): every build in your library is added to **My Builds** in every world you open. The first time you open an older world, the builds already saved there go into your library too.
- **Multiplayer servers:** your library isn't uploaded automatically. To add a build, use **Furniture → ＋ Import → choose a file**. The file picker opens in your library folder.
- **Deleting** a build from My Builds also removes it from your library, so it doesn't come back. Other worlds that already have it keep it.
- Very big builds are too large for the clipboard as a share code. Send the `.simbuild` file from `config/simbuild/shared` instead.

## Real Place: bridges and street details
New Real Place worlds have a **Bridges & details** switch on the Real Place screen. It's on by default.
- **Bridges:** roads, footpaths and railways that are mapped as bridges are built as bridges over rivers, roads and railways. Each has ramps up from the ground (slabs make them smooth), a stone or wooden deck, railings and support piers. Road bridges get pavements, a centre line and lamps.
- **Tunnels:** roads, railways and streams in tunnels or culverts are left out, instead of being drawn across the top of the hill or street.
- **Street lamps:** placed where they're mapped. If the town has few mapped lamps, lamps are added every 30 blocks along bigger roads.
- **Trees:** trees mapped one by one in OpenStreetMap are planted where they really stand.
- **Zebra crossings** are painted on the road, and **sports pitches** get white lines.

Worlds made before 1.12.0 don't change, so chunks you haven't explored yet still match the ones you have.

## Real Place: only real trees
The **Trees** setting on the Real Place screen has three choices:
- **None:** no trees.
- **Natural:** trees scattered through woods and parks, and the odd one in yards. This is how it worked before.
- **Only real:** a tree only where OpenStreetMap has one, and no made-up trees in parks or yards.
  - Each tree mapped on its own is planted where it stands.
  - Rows of trees get a tree every 6 blocks.
  - Mapped woods and forests are still filled with trees. Scrub becomes grass.
  - Where the map says what kind of tree it is, it's used: birch, conifers (spruce), blossom trees like cherry and apple (cherry), and other broadleaf trees (oak). The tree's mapped height makes it small, normal or tall.
  - A street tree that lands on the road is moved onto the nearest pavement or verge, up to 5 blocks away.

How good this looks depends on how well the town's trees are mapped. Some towns have every street tree mapped, and others have almost none. Only real works for new worlds only.

## Real Place: real building shapes, satellite cover, fences, and exploring further
New Real Place worlds have four more switches on the Real Place screen, all on by default:
- **Building shapes:** buildings mapped in parts in OpenStreetMap are built in their real 3D shape:
  - towers rise from lower blocks, with setbacks
  - overhangs and walkways float above open ground
  - roofs can be domes, onion domes, cones (spires), pyramids, hipped or gabled, at the height the map gives
  - plain buildings with a dome, cone, pyramid or onion roof get that shape too
- **Fences & walls:** mapped fences (wood or metal), garden and brick walls, hedges, city walls, railings, gates and bollards. Fences join up properly. Bridge railings now join up too.
- **Satellite cover:** uses ESA WorldCover satellite land cover (10 m squares, with soft edges) wherever the street map leaves the ground blank:
  - trees where the satellite sees trees, including clearings inside mapped woods
  - fields of wheat, carrots, potatoes and beetroot (with irrigation)
  - scrub, wetland with mud and pools, ponds, bare ground, snow and moss

  With **Trees: Only real**, satellite trees count as real, so towns with few mapped trees still get their real woods and tree-lined areas. Only the part of the map your town needs is downloaded, a few hundred KB. Land cover © ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA WorldCover consortium (CC BY 4.0).
- **Explore beyond:** the map doesn't stop at the edge of town. As you walk (or fly) out, the next 512-block square of the real map is downloaded and built:
  - buildings, roads, water, heights, land cover and everything else
  - the ground lines up exactly with the squares next to it
  - squares near players start downloading before anyone reaches them
  - chunks that aren't ready wait for their square, so they never turn into plain grass by mistake
  - you can travel about 33 km from the middle
  - downloaded squares are saved in the world folder (`simbuild_real/tiles`), and the town map (M) grows as you go
  - it needs an internet connection while you play
  - with Explore beyond on, the starting area is rounded out to whole 512-block squares

Worlds made before 1.14.0 don't change.

## Tutorial tips
The first time you pick up the wand, use each tool, or open the catalog, Build Mode, the town map, the Real Place screen, Import, Save or Edit, a short tip appears in the top right. Each tip disappears after about 20 seconds, or click its ✕ to close it sooner. Each one shows only once. Tips are on by default. To turn them off, or to see them all again, use **⚙ Settings** in the catalog: **Tutorial tips** and **Show tips again**.

## Coming from 1.20.1
- Builds you saved to **My Builds** and share codes made in 1.20.1 still work. They are upgraded to 1.21.1 block data the first time they're loaded.
- Copy your 1.20.1 world into 1.21.1 the usual way. Minecraft upgrades the world, and the SimBuild data saved inside it comes along.
- Multiplayer: the server and every player need the 1.21.1 jar. You can't mix it with 1.20.1.

## Building from source
This project has no copy of the textures, models or catalog files. It reads them from `../simbuild-forge/src/main/resources`, so keep both folders side by side. Its own `pack.mcmeta` and `META-INF/neoforge.mods.toml` take priority over the shared ones.

```
./gradlew build      # Java 21 -> build/libs/simbuild-neoforge-1.21.1-1.15.0.jar
```

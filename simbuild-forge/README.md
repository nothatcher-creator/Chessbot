# SimBuild (Forge 1.20.1)

> On Minecraft 1.21.1? Use the NeoForge port in [`../simbuild-neoforge`](../simbuild-neoforge/README.md).

Build in Minecraft the way you would in The Sims. Drag out rooms, click a wall to drop on a roof that sizes itself to the building, add windows and doors, furnish from a big catalog, change what you've already built, and save your own builds to the catalog.

## Install
1. Install **Forge 1.20.1** (47.x).
2. Put `simbuild-1.20.1-1.10.0.jar` in your `mods` folder.
3. Play in **Creative mode** and grab the **Architect's Wand** (the shimmering wand with a little house on top) from the *Tools & Utilities* tab.

## Build Mode (the Sims camera)
Press **G** while holding the wand. The camera lifts into an overhead view and you get a mouse cursor, just like Build/Buy mode in The Sims:

| Control | What it does |
|---|---|
| **Left-click / drag** | Use the current tool where the cursor points |
| **WASD** or arrow keys | Move the camera around |
| **Q / E** | Turn the camera |
| **Mouse wheel** | Zoom (Ctrl + wheel tilts) |
| **Right-drag** | Look around |
| **PgUp / PgDn** | Go up or down a level |
| **G** or **Esc** | Back to normal view |

A bar along the bottom has every tool, a quick strip of materials or furniture for the current tool (furniture has room arrows), plus Undo, Redo and the full Catalog.
Your character stays where you left them.

## Controls (while holding the wand)
| Key | What it does |
|---|---|
| **Right-click + drag** | Draw a room, wall or floor, or select a build to save |
| **Right-click** | Roof / Window / Door / Furnish / Edit |
| **B** | Open the Build Catalog |
| **Shift + mouse wheel** | Switch tools (or **V**) |
| **Z** / **Y** | Undo (up to 30 steps) / Redo |
| **G** | Build Mode camera |
| **R** / **M** | Rotate / mirror furniture |
| **Shift** while releasing | Cancel a drag |

All keys can be rebound in Options → Controls → SimBuild.

## The catalog (B)
It's laid out like The Sims Build/Buy mode:
- **Tools down the left.** Click one and its catalog page opens.
- **Cards with live 3D renders** in the middle:
  - every material is shown as a spinning block
  - every piece of furniture is shown as a little model
  - houses, roofs, fences, roads, landscaping and signs are shown as a mini sample built with that option
- **A big preview on the right** that follows whatever you hover. Drag it to spin it. Buttons: ★ favorite, ↻ rotate, ⇄ mirror, ▶ Place it.
- **Search** across everything, plus **★ Favorites** and **⟲ Recently used** lists. Search understands **colours** ("red", "grey"), **woods and materials** ("oak", "glass", "brick"), **sizes** ("small", "medium", "large"), **styles** ("modern", "rustic", "fancy") and rooms, and every word has to match, so "red sofa" or "small modern" narrow it down. Pieces made in your chosen fabric or wood match every colour or wood, since you can make them any.
- A smooth scrolling list with a scrollbar you can drag, and click sounds.
- **Your choices are remembered** between sessions.
- **Paper look**: the catalog, Build Mode bar, HUD, Edit, Save, Import and Real Place screens use hand-cut paper panels and chunky buttons (from the Paper UI Kit). Cards lift a little and give a soft paper tick when you point at them.
- **⚙ Settings** (top of the catalog): **Look** (Paper or Classic), **Catalog size** (draw the catalog smaller or bigger than the game's GUI scale), **Sounds**, **Animations** and **Snap pieces**. Settings are remembered.
- **Keyboard**: the **arrow keys** move between cards, **Enter** or **Space** picks one, **Tab** / **Shift+Tab** switch tools, and **Down** from the search box jumps into the results.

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
- **Stairs**: click a floor. The stairs climb to the storey above and cut a hole through the ceiling. You can pick the material, a width of 1 to 3, and whether they're solid underneath. If a wall is in the way they put in a landing and turn (an L, or a U if they need to turn twice), towards the side with more room. A railing in your fence choice goes round the hole upstairs, leaving the top of the stairs open.
- **Fence**: drag a line, or a box to fence in a whole yard. There are 19 fences, walls, railings and hedges, a height of 1 to 3, an automatic gate, and optional lanterns on the posts.
- **Road**: drag along the ground for a straight road with center and edge lines, pavements with kerbs, and street lamps. There are 10 surfaces: asphalt, dark asphalt, concrete, cobblestone, brick, stone, dirt path, gravel, desert, and a yellow brick road.
- **Landscape**: drag over the ground to **flatten** it, plant **grass & flowers**, **plant trees** (any wood), dig a **pond** (with sand edges and lily pads), **clear plants**, or lay **stepping stones**.
- **Sign**: type up to 4 lines and pick wall, post or hanging signs, any wood, any text color, and glowing text. Or choose **Big Letters**, which spells your text out of blocks on a wall or the ground (A-Z, 0-9, punctuation).
- **House**: click the ground and a whole house appears in your current style, with its front door facing you. There are 11 layouts: Tiny Home, Starter Home, Cottage, Bungalow, Family Home, Longhouse, Villa, Corner Shop, Barn, a two-storey Townhouse and a three-storey Tower, both with stairs. Pick **Furnished** or **Empty**.
- **Furnish**: place furniture and your saved builds.
- **Edit**: right-click anything you've built to change it (see below).
- **Save**: drag a 3D box around a build, give it a name, and it's added to the catalog.

## Real Place: a whole real town as a new world
When you **create a new world**, go to **More** → **World Type** and pick **Real Place**, then press **Customize**:
1. Type a town ("Perth, Ontario"), an address, or coordinates ("44.899, -76.249") and press **Find** (or Enter). It shows the town it found and how big the map will be.
2. Choose your settings, then press **Done** and **Create New World**.

Settings (hover any button for a hint):
- **Area**: **Whole town** (the town's own outline, up to 10 km across) or a 1, 2, 4 or 8 km square.
- **Buildings**: **None**, **Flat outlines** (a 1-block footprint to build on yourself), **Flat floor plans** (the whole floor filled in at ground level), **One storey**, or **Full height** (real heights and storeys from OpenStreetMap, otherwise a sensible height for the kind of building).
- **Real buildings** (new worlds; on by default): where a real building matches something in the catalog and the build fits its plot, it's swapped for that build, turned to face the nearest street. Banks, pharmacies, barbers, corner stores, diners, pizza places and gas stations (from OpenStreetMap shop and amenity tags) become the Town Pack shops. Churches, fire stations, train stations, court houses and museums become the Perth landmarks, and Perth's own landmarks are matched by name. Houses, semis, terraces, apartments, garages and sheds become Town Pack houses and City Pack garages. The builds need the LittleTiles addon. They're placed a second at a time as you walk near them, and the world remembers which are done. The same option also uses real **roof shapes** (`roof:shape`: flat, gabled or hipped), real **wall and roof colours** (`building:colour`, `roof:colour`, matched to the nearest blocks) and real **materials** (`building:material`, `roof:material`). Houses with no roof shape get a mix of gable and hip roofs. In Perth, Ontario, about 1,300 of 2,700 buildings become catalog builds.
- **Pitched roofs**, **Windows**, **Floors inside**, **Doorways**: what full-height buildings get. Houses get sloped roofs that fit any shape; big or tall buildings stay flat-topped.
- **Roads** (grey with yellow centre lines; footpaths are dirt path), **Pavements**, **Water** (rivers, lakes, ponds), **Train tracks**, **Parks & fields** (parks, woods, farmland, beaches, car parks), **Trees**.
- **Real hills**: real ground heights (downloaded too), with **Hill height** to flatten or exaggerate them. Off makes the town perfectly flat. Heights come from open-meteo, with OpenTopoData as a backup when it's busy (common on phone networks). If both are busy for about 2½ minutes, the town is made flat and the chat says so.
- **Outside town**: grass, forest or ocean past the edge of the map.
- **Ground height**: the Y level of the town's middle.

New Real Place worlds (from 1.10) also get, as you walk near:
- **Furniture inside** the ground floor of houses (a living room, kitchen, bedroom or dining room), shops, cafés, offices and halls, in a mix of woods and fabric colours. In Perth, Ontario that's about 1,300 buildings.
- **Street name signs** on posts along every named road, about every 90 blocks, alternating sides.
- **House numbers** over the front door (or on a post in front of a swapped-in catalog build), wherever OpenStreetMap has the address.

Worlds made before 1.10 don't get these, so nothing appears inside buildings you might already have changed.

**Town map (M)**: in a Real Place world, press **M** when you're not holding the wand (with the wand, M is still mirror). It shows the whole town as a paper map with every building, road, park and river, and a red dot for you. Drag to move, scroll (or + / −) to zoom, and ◎ jumps back to you. Street names appear as you zoom in. Type in **Find a street...** to search, then pick one. In creative mode you can click any spot (or a street) and press **Go there** to teleport.

The first time the world opens it downloads the town (the loading screen shows the progress, and a big town can take a few minutes). The map is saved in the world folder (`simbuild_real`), so opening it again doesn't need the internet. You start on a street near the middle.
If the download fails, the world is plain grass and the chat tells you why. Check your connection and open the world again.

## Real Town: copy a real place's floor plan
Mark out every building of a real town, village or neighbourhood, exactly where it stands in real life, ready to build up:
1. Open the catalog (**B**) → **Real Town**.
2. On the right, type a **town name** (it now prefers towns and cities over counties or regions with the same name, so "Perth, Ontario" finds the town) ("Bibury", "Hobbiton, New Zealand", "Main Street, Springfield") or **coordinates** ("51.7584, -1.8321").
3. Press **⌕ Look up**. A top-down map of the buildings and roads appears.
4. Close the catalog. Every building shows as a ghost frame where it will go. Right-click the ground for the town's center.

Options:
- **Radius**: 50, 100, 150, 250 or 400 m.
- **Draw buildings as**:
  - **Outlines** (1 block high)
  - **Low Walls** (your wall height)
  - **Real Heights**, taken from OpenStreetMap where it records building height or floors
  - **Floor Plan**, with every building's floor filled in
- **Scale**: real size (1 block = 1 m), half size or double size.
- **Roads**: big roads use your road surface and are drawn at their real widths. Small roads are gravel and footpaths are dirt path.
- Materials: the outlines use your wall material, with corner posts at each building corner.

The whole town is one step, so **Z** undoes it.
Map data © OpenStreetMap contributors (ODbL). It's looked up on OpenStreetMap's free services (Nominatim/Photon to find the place, Overpass or the main OpenStreetMap server for the map), so it needs an internet connection. In multiplayer it's the server that downloads the map.

## Drawing: build a layout you drew
Draw a floor plan from above, on paper (take a photo) or in any paint program, and SimBuild turns it into walls:
1. Open the catalog (**B**) → **Drawing**.
2. Load the picture in any of these ways:
   - press **❐ Choose a picture...** for your computer's file picker
   - **drag the picture onto the catalog window**
   - put it in `config/simbuild/drawings/` and click its name

   An example (`example_house.jpg`, below) is put there the first time.
3. The preview shows the plan it read. Close the catalog and you'll see the whole layout as a ghost. **R** turns it. Right-click the ground and it's built.

How it reads your drawing:
| You draw | It builds |
|---|---|
| dark lines (pen, pencil, marker) | walls, at your wall height and material |
| red marks on a wall | doors |
| blue marks on a wall | windows (glass, with wall above and below) |
| green areas | garden (grass and flowers) |
| yellow / brown areas | floor |
| areas closed in by walls | rooms with floors (optional) |

Options:
- **Size**: 16 to 128 blocks wide. The height follows the drawing's shape, and empty margins are trimmed.
- **Line sensitivity**: Low, Normal or High. Use High for faint pencil.
- **Colours** on/off, **Fill rooms with floor**, and **Invert** for white lines on a dark background (e.g. a chalkboard).
- Materials for walls, floors, glass and doors.

The top of the picture points away from you. It's all one step, so **Z** undoes it.

![Example drawing](docs/example_drawing.jpg)

## Rooms inside rooms
Draw a room inside a building you've already made and it becomes an inner room:
- its walls match the building's height
- it shares the walls that are already there
- it never covers doors or windows
- it gets its own floor

## Smart snapping (on by default)
- **Windows snap to sill height**: click anywhere on a wall and the window sits one block above the floor. You can still raise it.
- **Furniture turns its back to the wall** when you place it against one. Press R to choose a direction yourself.
- **Pieces snap end-to-end**: after placing a fence, pipe, road, rail, scaffolding or any other piece, the next piece of the same kind lines up with it. The status bar says "↔ Lined up with...". R turns the next piece relative to the last one. Hold **Alt** to place freely, or turn snapping off in **⚙ Settings**.

## Scatter brush (Furniture page)
For greenery and weathering pieces. Set **Scatter brush** to 3, 6, 10 or 16, then pick a **spread** (3, 6 or 10 blocks). One click drops that many pieces around the cursor, each randomly turned and flipped, on the ground and never overlapping. **Mix in other pieces from the same page and theme** adds variety (for example, every bush and flower from the same Kit Pack theme). The ghost shows exactly where they'll land, and the next click gives a new random spread. Undo removes the whole scatter in one step.

## Customization
| Section | Options |
|---|---|
| **Style** | 16 one-click style packs (Cottage, Medieval, Modern, Desert, Nordic, Blossom, Manor, Cabin, Farmhouse, Japanese, Castle, Beach Hut, Parisian, Nether Lair, End Tower, Seaside); **weathering** (none to heavy) mixes in mossy, cracked and aged blocks for a lived-in look |
| **Walls** | 46 materials (woods, stones, clays, concretes, copper, log cabin...), 10 corner posts, height 2–12, **two-tone** lower wall, **top beam**, **foundation** row (8 materials), height matching for inner rooms |
| **Floors** | 33 materials (including grass, paths, gravel and sand for gardens), **8 patterns** (Solid, Checker, Big Checker, Stripes, Border, Diagonal, Speckled, Framed Checker), a **second material**, automatic floors, **ceilings** (these double as the floor of the next storey) |
| **Roofs** | 7 shapes (Gable, Hip, Shed, Flat, Steep Gable, Barn, Mansard); 33 materials; **overhang** of 0, 1 or 2 blocks; optional **chimney** with real smoke |
| **Windows** | 13 sizes (up to 6x2 panoramas), 9 glass types, sills, shutters, **flower boxes** (random flowers), 12 woods, **height offset** |
| **Doors** | Single, Double, Doorway, Wide Arch, With Window, Grand Double, Garden Gate; 12 materials; extras: **lamps**, **step**, **awning** |
| **Furniture** | 148 pieces in 11 rooms, **search**, 10 woods, 16 fabric colours, **rotate**, **mirror**, **random colour** for every placement |

## Edit tool: change what's already built
Right-click anything with the Edit tool. A menu shows a spinning preview of the piece you clicked, plus the options that make sense for it:
- **Repaint wall**, **Change trim**, **Re-floor** (uses your pattern), **Change roof** (keeps the shape, swaps the material), **Change glass**
- **Change wood** and **Change colour** for furniture
- **Move** furniture: pick it up, see it follow the cursor, turn it with R, and click to put it down
- **Rotate** furniture 90°, **Remove object**, **Remove connected**
- **Light up room**: hang lanterns all over a room's ceiling
- **Furnish room...**: pick **Bedroom**, **Living room**, **Kitchen**, **Dining room**, **Bathroom**, **Office**, **Shop**, **Café** or **Hall / church**, and the room you clicked fills with matching furniture: the big pieces against the walls, tables and rugs in the middle. Doorways are kept clear, every piece keeps room in front of it, and it uses your wood and fabric. Each time you use it you get a different layout; Z undoes it.
- **Fit a roof**: click inside the top floor of a building (or its wall) and a roof is fitted over the whole thing, whatever its shape: L, T, U or odd angles. Hip roofs join with proper valleys and corners, and gable roofs give every wing its own gable, with the ends walled up to the roof line. It uses your roof material, style (flat, steep and the rest) and overhang.
- **Room tools** work on the closed room you clicked (inside walls, floor and ceiling):
  - **Re-floor room**: click a floor to relay the room's whole floor, under the furniture too, with your floor and pattern.
  - **Wallpaper room**: click a wall from inside to repaint every wall of that room, corners included, in your wall material. Doors, glass and corner posts are left alone. Block walls only have one material, so a wall shared with the next room changes on both sides.
  - **Carpet room**: click a floor to lay carpet in your fabric colour over every free bit of it.
  - **Move wall**: click a wall from inside, then move the cursor to push the wall out or pull it in (up to 10 blocks). A ghost shows the result and red boxes show what gets removed. Click to do it, or Shift+click to cancel. The floor, ceiling and side walls stretch to match, and windows, doors and things hung on the wall move with it. The furniture stays where it is. Pulling a wall in stops if furniture is in the way. The roof isn't changed.
- **Eyedropper**: "Use as my wall/floor/roof/glass/trim" copies a material into your catalog choices

Everything the Edit tool does can be undone with **Z** and redone with **Y**.

## Saving to the catalog (My Builds)
1. Pick the **Save** tool and drag a box around something, up to 48 blocks on each side.
2. Name it and press **Save to My Builds**.
3. It appears in **Furniture → My Builds** with a 3D preview. Place, rotate and mirror it like any furniture.

Saved builds are stored with the world, so everyone on a server shares them. Chest contents and other block data are kept.
Only the person who saved a build (or an operator) can delete it.

### Sharing builds with friends
- **Share**: select a saved build and press **⇪**. A **share code** (one line of text starting `SIMBUILD1:`) is copied to your clipboard. It's also saved as a file in `config/simbuild/shared/<name>.simbuild`. Send either one to a friend, in Discord for example.
- **Import**: in **Furniture**, press **＋ Import** (or **＋ Import code** without the LittleTiles addon). Paste the code, choose the `.simbuild` file, or drag it onto the window. You'll see a 3D preview with the build's name and author. Press **Add to catalog** and it lands in **My Builds** for everyone on the server.
- **LittleTiles imports are shared too**: when anyone on a server imports a LittleTiles creation, everyone online gets it in **Furniture → Animated** right away (the chat says who shared it), and anyone who joins later gets all of them. Each player keeps a copy in their own `config/simbuild/littletiles` folder, so the creation is in their catalog in their own worlds too. (Everyone needs the LittleTiles addon.)
- Codes keep chest contents, signs and LittleTiles tiles. Line breaks added by chat apps are ignored. A cut-off code is rejected with a message. For safety, command blocks, structure blocks, jigsaws and spawners are left out unless the importing player is an operator.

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

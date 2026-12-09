# SimBuild: Realistic (LittleTiles addon)

> On Minecraft 1.21.1? Use the NeoForge port in [`../simbuild-littletiles-neoforge`](../simbuild-littletiles-neoforge/README.md).

An addon for **SimBuild** that uses **LittleTiles** to build at 1/16th-block detail. It uses the same controls and catalog, but everything looks much more like a real house.

## Requirements (Forge 1.20.1)
- SimBuild 1.10.0+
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
Realistic walls, roofs and windows can't be simulated ahead of time, so they show outlines. Realistic furniture shows a proper see-through ghost.

### Repaint builds in your fabric colour
On the **Furniture** page, turn on **Repaint LittleTiles builds in the fabric colour**. Tinted LittleTiles builds (sofas, chairs, cars, signs...) then take the **fabric colour** you picked. The build's main colour, and every shade close to it, is swapped for the new colour, and darker and lighter shades stay darker and lighter. Wood, glass and lights keep their own colours. Works with **New colour after every placement** too. Huge builds are repainted when placed, though their catalog preview keeps the original colours so the catalog stays fast.

### Real buildings in Real Place worlds
With **Real buildings** on (the default for new Real Place worlds), real shops, houses, garages and landmarks are swapped for matching Town Pack, City Pack and Perth Pack builds where they fit. See the SimBuild README for details.

## Animated creations (Furniture → Animated)
These are real LittleTiles structures with parts that move when you right-click them:
- **Swinging Door**, **Glass Door**, **Double Doors**, **Picket Gate**
- **Wardrobe**, **Kitchen Cabinet**, **Fridge**, **Oven** (the door drops down)
- **Treasure Chest**, **Laptop**, **Grand Piano Lid**, **Cuckoo Clock**
- **Floor Hatch**, **Opening Shutters**, **Drawbridge**, **Mailbox**
- **Toilet (lid opens)**, and **Toilet Ibrahim**: your own detailed toilet, imported exactly as you exported it, with its opening lid and moving water
- **Sliding Glass Door**, **Garage Door** (rolls up), **Lift Platform** (rises 3 blocks)

They use your chosen **wood** wherever they're made of planks, and **R** turns them.

### Import LittleTiles builds in game (no size limit)
Open the catalog → **Furniture** → **＋ Import**. Then **paste** your export from the clipboard, **choose a file**, or **drag a .txt file** onto the Minecraft window. You'll see a 3D preview. Give it a name and press **Add to catalog**.
There's no character limit (the export is sent in pieces, up to 256 MB), so huge builds work. On a server the build is sent to the server and saved there too. Imports are saved to `config/simbuild/littletiles/` and load again on restart.
**Everyone on the server gets your import too**: players who are online get it straight away (the chat says who shared it), and players who join later get every import the server has. Each of them keeps a copy in their own `config/simbuild/littletiles/`, so it's in their catalog in their own worlds as well.
Very big builds (thousands of tiles) are previewed in a simplified form so the catalog stays smooth, but they're placed with every tile.

### Add your own LittleTiles creations by hand
1. In LittleTiles, export your build as text (the same kind of file as `Toilet_Ibrahim.txt`).
2. Save it as `config/simbuild/littletiles/<Any Name>.txt`.
3. Restart. It appears under **Furniture → Animated** with a 3D preview, and places with its animations intact.

On a server, the server needs the same files too.

## Nothatcher Roadside Pack
35 detailed LittleTiles builds (thanks Nothatcher!):
- **Street**: stop, yield, speed limit 50, pedestrian crossing, curve warning, no parking and one-way signs, street name signs, a **railway crossing gate that opens**, two telephone poles (glass insulators / transformer and light), a steel street light, a freeway overhead gantry and exit sign, classic and monopole billboards, manhole, storm drain and utility covers, and guard rail ends and middle sections.
- **Outdoor**: boxwood, juniper, hydrangea, rose bush, ornamental grass, ferns, wild grass and weeds, cattails, dwarf spruce, and full-size oak, maple, birch-clump and spruce trees.

## Nothatcher Interior Pack
35 detailed LittleTiles furniture builds, sorted into their rooms:
- **Living**: sofa, armchair, coffee table, TV and media console, bookshelf, brick fireplace
- **Bedroom**: double bed and nightstands, **wardrobe (doors open)**, dresser with mirror
- **Kitchen**: **kitchen counter run (4 doors open)**, **fridge (door opens)**, stove and range hood, kitchen island with stools, **drinks cooler (doors open)**, espresso counter
- **Bathroom**: toilet, **bathtub with shower screen (opens)**, bathroom vanity, washer and dryer
- **Dining**: dining table set, diner booth, bar counter and back bar
- **Office**: home office desk, reception desk, office cubicle, ATM, filing cabinets and water cooler
- **Lights**: floor lamp and side table, **ceiling fan with light** (click a ceiling to hang it)
- **Storage / Fun / Decor**: checkout counter, grocery shelf, clothing rack, upright piano, vending machine, fiddle leaf plant

## Nothatcher Kit Pack (Furniture → Kit Pieces)
720 building pieces in 20 themes. The **Kit Pieces** page has a row of theme chips: Industrial, Greenery, Roads, Urban, Construction, Water, Rural, Wilderness, Interior, Electrical, Abandoned, Medieval, Sci-Fi, Mining, Parks, Roofing, Weathering, Fencing, Lighting and Snow. Pick a theme to see its pieces, or use Search to find a piece in any theme (try "pipe", "rock" or "snow").
Ceiling pieces (ceiling fans and lights, recessed and high-bay lights, fluorescent tubes, hanging moss and foliage, stalactites, icicles) hang from the ceiling.

## Nothatcher Town Pack
61 builds for a small Canadian town:
- **Houses**: Bungalow, Two-Storey House, Duplex, Townhouse Row and Apartment Block (all furnished, doors open), plus a Garden Shed and Garage Workshop
- **Shops & Public** (new page): Bank, Barber Shop, Corner Store, Diner, Gas Station, Pharmacy, Pizza Place, Classroom, Library and Hospital Room
- **Vehicles**: Locomotive, Passenger Coach, Boxcar (sliding doors), Caboose, 16 m train track, City Bus, Snowmobile, Ice Resurfacer and Fishing Boat ("simple" versions have no sound effects)
- **Bridges & Highways**: Lift Bridge and Boat Lift (both move)
- **Fun**: playground slide, swing set, seesaw, merry-go-round, hockey rink, curling sheet, curling stones and brush, toy train table
- **Outdoor**: greenhouse, raised garden beds, BBQ patio set, hot tub, picnic table, Muskoka chairs, cottage dock, ice fishing hut
- **Street**: bus shelter, street letter box
- **Bedroom**: bunk bed, toy box, Murphy bed (folds down)
- **Animated**: attic ladder (hangs from the ceiling), casement and sash windows, skylight

## Nothatcher City Pack
59 builds spread across the catalog:
- **Vehicles** (new page): Hatchback, Pickup Truck, Sedan and Light Aircraft, each with a "simple" version
- **Bridges & Highways** (new page): Bascule Drawbridge (opens), Steel Truss Bridge, Stone Arch Bridge, Suspension Footbridge, Timber Footbridge, and highway pieces to build your own interstate: abutment, 8 m and 16 m decks, pier, pier extension, light pole, sign gantry, plus a finished viaduct example
- **Houses**: Carriage House Garage, Double Garage (up-and-over doors), Sectional Door Garage
- **Street**: city fire hydrant, manhole and drain, oil drums, tire stack, traffic cones, trash bags, mailbox (doors open), parking barrier (lifts), cobra street light
- **Outdoor**: fallen log, fern clump, hay bales, leaf pile, mossy boulder, mushroom patch, puddle and pebbles, rock cluster, shrub, tree stump, wildflower patch, rising garden bollard light
- **Lights**: architect desk lamp, ceiling fan light (hangs from the ceiling), hurricane oil lamp, lighthouse beacon lamp, OPEN sign, pull-chain table lamp, stage spotlight
- **Decor**: plantation shutters, pocket roller shade, Roman shade, Venetian blind, vertical blinds
- **Storage**: cardboard boxes, pallet and crates

## Nothatcher Door Pack (Furniture → Animated)
16 animated doors: Cottage Door, Stable Door (top and bottom open separately), Castle Gate, Barn Sliding Door, Paper Screen Doors, Shop Door, Roll-Up Shutter, Revolving Door, Secret Bookcase Door, Rotating Secret Wall, Sci-Fi Split Door, Sci-Fi Iris Door, Blast Door, Vault Door, Clockwork Gate and Ripple Door. Right-click to open them.

## Nothatcher Medieval Houses (Furniture → Houses)
10 whole medieval houses, each with doors that open: Half-Timber House, Thatched Stone Cottage, Peasant Hut, Merchant Townhouse, Blacksmith Forge, Longhouse, Coaching Inn, Tower House, Bakery and Manor House.
These are big (up to about 214,000 tiles), so the catalog shows a simplified preview and it's prepared in the background when the game starts. Placing uses every tile and can take LittleTiles a few seconds. Give them clear, flat ground.

## Nothatcher Perth Pack (Furniture → Landmarks)
20 LittleTiles builds of Perth, Ontario landmarks, on their own **Landmarks** page:
- **Buildings**: Matheson House Museum, McMartin House, Gore Street Stone Shops, Code's Mill, Bridgemaster's House, Market Pavilion (the houses, shops and mill have doors that open)
- **Bridges and canal**: Drystone Arch Footbridge, Gore Street Double Arch Bridge, **King Post Swing Bridge (swings)**, **Tay Canal Lock Gates (open)**, Canal Dock, Cedar Strip Canoe
- **Around town**: Mammoth Cheese on Cart, Horse and Rider Statue, Last Duel Heritage Plaque, Heritage Lamp Post with Banners, Park Bench and Bin, Flag Garden, Stone Garden Wall with Gate (opens), Welcome to Perth Sign

**Perth Pack 2** adds 20 more on the same page:
- **Buildings**: Inge-Va, District Court House and Gaol, Old Fire Hall, Gothic Stone Church (all with doors that open), Oldest Stone Cottage (1820), Stone Railway Station, Railway Water Tank, Sugar Shack, Park Gazebo
- **Details**: Hose Reel Cart, Fire Hydrant, Duelling Pistols Display Case (opens), Cheese Press, Milk Can Cart, Tapped Maple Tree, Maple Syrup Stand, Iron Fence with Stone Posts, Stained Glass Window, Heritage Street Clock, Canoe Rack

Tip: make a **Real Place** world of Perth, Ontario and put the landmarks where they really are.

## Detailed items
There are 73 detailed (1/16th-scale) items in total, including a whole **Street** room: stop sign, speed limit sign, street name sign, traffic light, bus stop, park bench, fire hydrant, street bin, bollard, traffic cone, modern street lamp, phone booth, road arrow, crosswalk, flag pole, town fountain, hanging shop sign and street planter.
New elsewhere: towel rail, mirror cabinet, clawfoot bathtub, microwave, kettle, fruit bowl, plates, table lamp, books, vase, beanbag, wall TV, baby crib, bird bath, garden gnome and barbecue.
LittleTiles items now show as **real 3D previews** in the catalog and as **see-through ghosts** before you place them.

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

## Generating the animated creations
`python3 tools/gen_creations.py` rebuilds the built-in creations from their designs and checks that no boxes overlap.
They use the same format as a LittleTiles export.

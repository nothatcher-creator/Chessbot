# Tiles: block building for GTA San Andreas

A small MoonLoader script that adds voxel-style building to GTA San Andreas
single player. Look at a surface, press a key, and a block snaps onto a 3D
grid. Look at the side or top of a block and the next one attaches to that
face, so you can build walls, towers, bridges and ramps.

Blocks are normal San Andreas objects (crates, hay bales, containers and so
on). Each block type uses its own model's size as its grid cell, so blocks of
the same type line up with no gaps.

## What you need

- GTA San Andreas **v1.0 US** (the version most mods target; downgrade if you
  have the Steam/Rockstar Launcher version)
- An ASI loader (Silent's ASI Loader, or the one bundled with CLEO)
- **MoonLoader** (0.26 or later)

## Install

1. Install the ASI loader and MoonLoader into your GTA SA folder.
2. Copy `tiles.lua` into `GTA San Andreas\moonloader\`.
3. Start the game. Your builds are saved to
   `moonloader\config\tiles_world.txt` and come back the next time you load.

## Controls

| Key | Action |
|-----|--------|
| `B` | Build mode on/off |
| `N` | Place a block (green outline shows where) |
| `M` | Remove the block you're looking at (red outline) |
| `[` / `]` | Previous / next block type |
| `Delete` twice | Remove every block |

You can change the keys at the top of `tiles.lua`.

## Block types

The default palette is set in `PALETTE` near the top of the script:

| Model ID | Block |
|----------|-------|
| 1271 | Wooden crate |
| 3800 | Small crate |
| 3798 | Big crate |
| 1685 | Brick pallet |
| 3374 | Hay bale |
| 2935 | Shipping container |

You can add any San Andreas object model ID. Box-shaped models look best. The
script reads each model's bounding box in game, so you don't have to enter
sizes. If a model doesn't load, it's skipped.

## Limits

- San Andreas has a small object pool, so the script stops at 250 blocks
  (`MAX_BLOCKS`). Raising it risks crashes or other objects not appearing.
- The first block you place sets the grid. Uneven ground can leave later
  blocks partly sunk into slopes.
- Blocks of different types use different grid sizes, so mixing them won't
  always line up perfectly.
- Single player only; this isn't built for SA-MP.

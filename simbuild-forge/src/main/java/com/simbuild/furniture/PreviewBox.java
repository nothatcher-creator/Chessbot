package com.simbuild.furniture;

import net.minecraft.world.level.block.state.BlockState;

/**
 * One box of a preview, in blocks, relative to the placement origin cell's corner (already turned
 * to face the right way). Used to draw sub-block (LittleTiles) items. {@code color} is ARGB, -1 for none.
 */
public record PreviewBox(float x0, float y0, float z0, float x1, float y1, float z1, BlockState state, int color) {}

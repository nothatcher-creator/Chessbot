package com.mechachameleon;

import net.minecraft.block.MapColor;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class Camouflage {
    private Camouflage() {}

    /** Colour of the first non-air block under {@code feet} (checks two blocks down), or {@code fallback}. */
    public static int sample(World world, BlockPos feet, int fallback) {
        BlockPos pos = feet.down();
        for (int i = 0; i < 2; i++) {
            MapColor color = world.getBlockState(pos).getMapColor(world, pos);
            if (color != MapColor.CLEAR) return color.color;
            pos = pos.down();
        }
        return fallback;
    }
}

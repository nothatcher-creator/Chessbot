package com.simbuild.build;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import java.util.HashMap;
import java.util.Map;

/** A tiny fake world used to build catalog previews: grass below y=0, air above. */
public class PreviewWorld implements BlockGetter {
    public final Map<BlockPos, BlockState> blocks = new HashMap<>();

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        BlockState s = blocks.get(pos);
        if (s != null) return s;
        return pos.getY() < 0 && pos.getY() >= -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return Fluids.EMPTY.defaultFluidState();
    }

    @Override
    public int getHeight() {
        return 128;
    }

    @Override
    public int getMinBuildHeight() {
        return -2;
    }

    /** Write an edit's planned changes into this world. */
    public void apply(Edit e) {
        e.changes().forEach((p, st) -> {
            if (st.isAir()) blocks.remove(p);
            else blocks.put(p, st);
        });
    }
}

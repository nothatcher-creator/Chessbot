package com.simbuild.blueprint;

import com.simbuild.build.BuildSettings;
import com.simbuild.build.Edit;
import com.simbuild.furniture.Furniture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** A saved build shown in the catalog under "My Builds" and placed like furniture. */
public class BlueprintFurniture extends Furniture {
    public final Blueprint blueprint;
    private final ItemStack icon;

    public BlueprintFurniture(Blueprint bp) {
        super(BlueprintStore.PREFIX + bp.id, bp.name, "", Category.SAVED, Mount.FLOOR);
        this.blueprint = bp;
        Map<Block, Integer> counts = new HashMap<>();
        for (Blueprint.Entry e : bp.entries) {
            include(e.r(), e.y(), e.f());
            if (e.state().getBlock().asItem() != Items.AIR) counts.merge(e.state().getBlock(), 1, Integer::sum);
        }
        Block top = counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        this.icon = top == null ? new ItemStack(Items.WRITABLE_BOOK) : new ItemStack(top);
    }

    @Override
    protected String materialText() {
        java.util.Set<net.minecraft.world.level.block.Block> seen = new java.util.HashSet<>();
        StringBuilder b = new StringBuilder("saved build ");
        for (var e : blueprint.entries)
            if (seen.add(e.state().getBlock())) b.append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(e.state().getBlock())).append(' ');
        return b.toString();
    }

    @Override
    public boolean detailed() {
        return false;
    }

    @Override
    public ItemStack icon(BuildSettings s) {
        return icon.copy();
    }

    private static BlockState orient(BlockState st, Direction facing, boolean mirror) {
        if (mirror) st = st.mirror(Mirror.FRONT_BACK); // canonical frame faces north, so r is the x axis
        return st.rotate(Blueprint.fromNorth(facing));
    }

    @Override
    public List<BlockPos> cells(BlockPos origin, Direction facing, boolean mirror) {
        List<BlockPos> out = new ArrayList<>(blueprint.entries.size());
        for (Blueprint.Entry e : blueprint.entries) out.add(local(origin, facing, mapR(e.r(), mirror), e.y(), e.f()));
        return out;
    }

    @Override
    public Map<BlockPos, BlockState> previewBlocks(BlockPos origin, Direction facing, BuildSettings s) {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (Blueprint.Entry e : blueprint.entries)
            out.put(local(origin, facing, mapR(e.r(), s.mirror), e.y(), e.f()), orient(e.state(), facing, s.mirror));
        return out;
    }

    /** Too big to show block by block while placing: shown as an outline instead. */
    public boolean big() {
        return blueprint.entries.size() > 6000;
    }

    /** Two opposite corners of where it would go. */
    public BlockPos[] corners(BlockPos origin, Direction facing, boolean mirror) {
        return new BlockPos[]{local(origin, facing, mapR(minR, mirror), minY, minF), local(origin, facing, mapR(maxR, mirror), maxY, maxF)};
    }

    public String place(Edit edit, BlockPos origin, Direction facing, boolean mirror) {
        // a saved build may be any size (the edit also remembers what was there, for undo)
        edit.maxBlocks = Math.max(edit.maxBlocks, blueprint.entries.size() * 2 + 1000);
        com.simbuild.build.Edit.Turn turn = blueprint.turnFor(facing, mirror);
        for (Blueprint.Entry e : blueprint.entries) {
            edit.setExact(local(origin, facing, mapR(e.r(), mirror), e.y(), e.f()), orient(e.state(), facing, mirror),
                    e.nbt() == null ? null : e.nbt().copy(), turn);
        }
        return null;
    }
}

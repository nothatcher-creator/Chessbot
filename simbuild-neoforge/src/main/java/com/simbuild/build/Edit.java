package com.simbuild.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * A batch of block changes that can be applied and later undone. Block entity data
 * (chest contents, LittleTiles tiles...) is snapshotted too, so undo restores it.
 *
 * <p>An edit can also be a <em>preview</em>: built against any {@link BlockGetter} (the client
 * world, or a fake one for the catalog) just to see what would be placed.</p>
 */
public class Edit {
    public static final int MAX_BLOCKS = 60000;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private record Snap(BlockState state, CompoundTag nbt) {}

    private final BlockGetter world;
    private final ServerLevel level;
    private final Map<BlockPos, Snap> before = new LinkedHashMap<>();
    private final Map<BlockPos, BlockState> after = new LinkedHashMap<>();
    private final Map<BlockPos, CompoundTag> nbtAfter = new HashMap<>();
    /** How to turn block entity contents after loading them (e.g. the tiles inside a LittleTiles block). */
    private final Map<BlockPos, Turn> turns = new HashMap<>();

    /**
     * Turn a block entity's own contents: first {@code first}, then mirrored left/right (north-facing frame) if asked,
     * then {@code then}. Only block entities that know how (with public rotate/mirror methods, like LittleTiles) change.
     */
    public record Turn(net.minecraft.world.level.block.Rotation first, boolean mirror, net.minecraft.world.level.block.Rotation then) {
        public boolean none() {
            return !mirror && first.getRotated(then) == net.minecraft.world.level.block.Rotation.NONE;
        }
    }
    private final List<Runnable> post = new ArrayList<>();
    /** 0-3, mixes weathered variants into everything placed. */
    public int weathering;

    public Edit(ServerLevel level) {
        this.world = level;
        this.level = level;
    }

    /** A preview edit: reads from {@code world}, can never be applied. */
    public Edit(BlockGetter world) {
        this.world = world;
        this.level = world instanceof ServerLevel sl ? sl : null;
    }

    /** The real server level, or null for previews. */
    public ServerLevel level() { return level; }
    /** What this edit reads from. */
    public BlockGetter world() { return world; }
    public boolean isPreview() { return level == null; }

    public int size() { return Math.max(after.size(), before.size()); }
    public boolean isEmpty() { return after.isEmpty() && post.isEmpty(); }
    /** Most blocks one edit may change (towns get more room). */
    public int maxBlocks = MAX_BLOCKS;
    public boolean tooBig() { return after.size() > maxBlocks || before.size() > maxBlocks; }
    /** Planned changes (position -> new state). */
    public Map<BlockPos, BlockState> changes() { return Collections.unmodifiableMap(after); }

    /** Remember a position's current contents so undo can restore it, without changing it. */
    public void touch(BlockPos pos) {
        if (world.isOutsideBuildHeight(pos)) return;
        pos = pos.immutable();
        if (before.containsKey(pos)) return;
        BlockEntity be = level == null ? null : level.getBlockEntity(pos);
        before.put(pos, new Snap(world.getBlockState(pos), be == null ? null : be.saveWithFullMetadata(com.simbuild.Regs.get())));
    }

    public void set(BlockPos pos, BlockState state) {
        if (world.isOutsideBuildHeight(pos) || tooBig()) return;
        pos = pos.immutable();
        touch(pos);
        after.put(pos, Blocksmith.weather(state, pos, weathering));
    }

    /** Set a block exactly (no weathering), optionally with block entity data to load afterwards. */
    public void setExact(BlockPos pos, BlockState state, CompoundTag nbt) {
        setExact(pos, state, nbt, null);
    }

    /** As {@link #setExact(BlockPos, BlockState, CompoundTag)}, turning the block entity's contents to match a turned build. */
    public void setExact(BlockPos pos, BlockState state, CompoundTag nbt, Turn turn) {
        if (world.isOutsideBuildHeight(pos) || tooBig()) return;
        pos = pos.immutable();
        touch(pos);
        after.put(pos, state);
        if (nbt != null) {
            nbtAfter.put(pos, nbt);
            if (turn != null && !turn.none()) turns.put(pos, turn);
        }
    }

    /** Only place where there is currently nothing solid (used for decorations that sit outside a wall). */
    public void setIfFree(BlockPos pos, BlockState state) {
        if (!Plans.solid(peek(pos))) set(pos, state);
    }

    /** Queue work that runs after the block changes (e.g. placing LittleTiles). Touch what it changes first. */
    public void then(Runnable action) {
        post.add(action);
    }

    /** What the world will look like once this edit is applied. */
    public BlockState peek(BlockPos pos) {
        BlockState s = after.get(pos);
        return s != null ? s : world.getBlockState(pos);
    }

    public void apply() {
        if (level == null) throw new IllegalStateException("Preview edits can't be applied");
        for (Map.Entry<BlockPos, BlockState> e : after.entrySet()) {
            // empty containers first so replacing them doesn't spill items (undo puts them back)
            if (level.getBlockEntity(e.getKey()) instanceof Clearable c) c.clearContent();
            level.setBlock(e.getKey(), e.getValue(), FLAGS);
        }
        for (Map.Entry<BlockPos, CompoundTag> e : nbtAfter.entrySet()) {
            BlockEntity be = level.getBlockEntity(e.getKey());
            if (be != null) {
                be.loadWithComponents(e.getValue(), com.simbuild.Regs.get());
                Turn t = turns.get(e.getKey());
                if (t != null) BlockEntityTurner.turn(be, t);
                be.setChanged();
                level.sendBlockUpdated(e.getKey(), be.getBlockState(), be.getBlockState(), Block.UPDATE_ALL);
            }
        }
        // Second pass: let stairs form corners, panes/bars connect, etc.
        // (without building a set of every neighbour, which for a huge build would use a lot of memory)
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (BlockPos p : new ArrayList<>(after.keySet())) {
            fixShape(p);
            for (Direction d : Direction.values()) {
                m.setWithOffset(p, d);
                if (!after.containsKey(m)) fixShape(m.immutable());
            }
        }
        for (Runnable r : post) r.run();
    }

    private void fixShape(BlockPos p) {
        BlockState cur = level.getBlockState(p);
        if (cur.isAir()) return;
        BlockState fixed = Block.updateFromNeighbourShapes(cur, level, p);
        if (fixed != cur && !fixed.isAir()) {
            touch(p);
            level.setBlock(p, fixed, FLAGS);
        }
    }

    public void undo() {
        if (level == null) return;
        for (Map.Entry<BlockPos, Snap> e : before.entrySet()) {
            BlockPos pos = e.getKey();
            Snap snap = e.getValue();
            if (level.getBlockEntity(pos) instanceof Clearable c) c.clearContent();
            level.setBlock(pos, snap.state(), FLAGS);
            if (snap.nbt() != null) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be != null) {
                    be.loadWithComponents(snap.nbt(), com.simbuild.Regs.get());
                    be.setChanged();
                    level.sendBlockUpdated(pos, snap.state(), snap.state(), Block.UPDATE_ALL);
                }
            }
        }
    }
}

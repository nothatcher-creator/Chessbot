package com.simbuild.blueprint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * A saved build. Blocks are stored in a canonical frame: r = right, y = up, f = away from
 * whoever saved it, with states rotated as if they had been facing north.
 */
public class Blueprint {
    public static final int MAX_SIZE = 48, MAX_BLOCKS = 12000;

    public record Entry(int r, int y, int f, BlockState state, CompoundTag nbt) {}

    public final String id, name, author;
    public final List<Entry> entries;

    public Blueprint(String id, String name, String author, List<Entry> entries) {
        this.id = id;
        this.name = name;
        this.author = author;
        this.entries = entries;
    }

    /** Rotation that turns a north-facing frame to face {@code d}. */
    public static Rotation fromNorth(Direction d) {
        return switch (d) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static Rotation inverse(Rotation r) {
        return switch (r) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> r;
        };
    }

    /**
     * Capture the blocks between {@code a} and {@code b}, as seen by someone facing {@code facing}.
     * @return null with {@code error[0]} set if it can't be saved.
     */
    public static Blueprint capture(ServerLevel level, BlockPos a, BlockPos b, Direction facing, String id, String name, String author, String[] error) {
        BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        BlockPos max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        if (max.getX() - min.getX() >= MAX_SIZE || max.getY() - min.getY() >= MAX_SIZE || max.getZ() - min.getZ() >= MAX_SIZE) {
            error[0] = "Selections can be at most " + MAX_SIZE + " blocks on each side.";
            return null;
        }
        Direction right = facing.getClockWise();
        Rotation toNorth = inverse(fromNorth(facing));
        List<Entry> out = new ArrayList<>();
        int minR = Integer.MAX_VALUE, minF = Integer.MAX_VALUE, minY = min.getY();
        for (BlockPos p : BlockPos.betweenClosed(min, max)) {
            BlockState st = level.getBlockState(p);
            if (st.isAir()) continue;
            if (out.size() >= MAX_BLOCKS) {
                error[0] = "That's more than " + MAX_BLOCKS + " blocks.";
                return null;
            }
            int r = p.getX() * right.getStepX() + p.getZ() * right.getStepZ();
            int f = p.getX() * facing.getStepX() + p.getZ() * facing.getStepZ();
            BlockEntity be = level.getBlockEntity(p);
            out.add(new Entry(r, p.getY() - minY, f, st.rotate(toNorth), be == null ? null : be.saveWithoutMetadata(com.simbuild.Regs.get())));
            minR = Math.min(minR, r);
            minF = Math.min(minF, f);
        }
        if (out.isEmpty()) {
            error[0] = "There's nothing in that selection.";
            return null;
        }
        List<Entry> norm = new ArrayList<>(out.size());
        for (Entry e : out) norm.add(new Entry(e.r() - minR, e.y(), e.f() - minF, e.state(), e.nbt()));
        return new Blueprint(id, name, author, norm);
    }

    /** @param withBlockEntities false for the copy sent to clients (they only need it for previews). */
    public CompoundTag save(boolean withBlockEntities) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putString("name", name);
        tag.putString("author", author);
        tag.putInt("DataVersion", CURRENT);
        Map<BlockState, Integer> palette = new LinkedHashMap<>();
        int[] pos = new int[entries.size()], idx = new int[entries.size()];
        ListTag nbts = new ListTag();
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            pos[i] = (e.r() & 0xFF) << 16 | (e.y() & 0xFF) << 8 | (e.f() & 0xFF);
            idx[i] = palette.computeIfAbsent(e.state(), k -> palette.size());
            if (withBlockEntities && e.nbt() != null) {
                CompoundTag n = e.nbt().copy();
                n.putInt("_i", i);
                nbts.add(n);
            }
        }
        ListTag pal = new ListTag();
        for (BlockState st : palette.keySet()) pal.add(NbtUtils.writeBlockState(st));
        tag.put("palette", pal);
        tag.putIntArray("pos", pos);
        tag.putIntArray("idx", idx);
        if (!nbts.isEmpty()) tag.put("be", nbts);
        return tag;
    }

    public static Blueprint load(CompoundTag tag, net.minecraft.core.HolderGetter<net.minecraft.world.level.block.Block> blocks) {
        ListTag pal = tag.getList("palette", Tag.TAG_COMPOUND);
        // builds saved or shared from Minecraft 1.20.1 (which didn't record a version) get upgraded: renamed blocks, new item format
        int version = tag.contains("DataVersion") ? tag.getInt("DataVersion") : V1_20_1;
        boolean old = version < CURRENT;
        var fixer = net.minecraft.util.datafix.DataFixers.getDataFixer();
        BlockState[] states = new BlockState[pal.size()];
        for (int i = 0; i < pal.size(); i++) {
            CompoundTag st = pal.getCompound(i);
            if (old) st = fix(fixer, net.minecraft.util.datafix.fixes.References.BLOCK_STATE, st.copy(), version);
            states[i] = NbtUtils.readBlockState(blocks, st);
        }
        int[] pos = tag.getIntArray("pos"), idx = tag.getIntArray("idx");
        Map<Integer, CompoundTag> nbt = new HashMap<>();
        for (Tag t : tag.getList("be", Tag.TAG_COMPOUND)) {
            CompoundTag c = ((CompoundTag) t).copy();
            int i = c.getInt("_i");
            c.remove("_i");
            if (old && i >= 0 && i < idx.length && idx[i] >= 0 && idx[i] < states.length) c = upgrade(fixer, c, states[idx[i]], version);
            nbt.put(i, c);
        }
        List<Entry> entries = new ArrayList<>(pos.length);
        for (int i = 0; i < pos.length && i < idx.length; i++) {
            if (idx[i] < 0 || idx[i] >= states.length) continue;
            entries.add(new Entry(pos[i] >> 16 & 0xFF, pos[i] >> 8 & 0xFF, pos[i] & 0xFF, states[idx[i]], nbt.get(i)));
        }
        return new Blueprint(tag.getString("id"), tag.getString("name"), tag.getString("author"), entries);
    }

    private static final int V1_20_1 = 3465;
    private static final int CURRENT = net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion();

    private static CompoundTag fix(com.mojang.datafixers.DataFixer fixer, com.mojang.datafixers.DSL.TypeReference type, CompoundTag tag, int version) {
        Tag out = fixer.update(type, new com.mojang.serialization.Dynamic<Tag>(net.minecraft.nbt.NbtOps.INSTANCE, tag), version, CURRENT).getValue();
        return out instanceof CompoundTag c ? c : tag;
    }

    /** Upgrade a block entity's data (chest items and so on) from an older Minecraft version. */
    private static CompoundTag upgrade(com.mojang.datafixers.DataFixer fixer, CompoundTag c, BlockState state, int version) {
        boolean addedId = false;
        if (!c.contains("id")) {
            // the fixers need to know what kind of block entity it is
            for (var type : net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE)
                if (type.isValid(state)) {
                    c.putString("id", String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type)));
                    addedId = true;
                    break;
                }
        }
        try {
            CompoundTag out = fix(fixer, net.minecraft.util.datafix.fixes.References.BLOCK_ENTITY, c, version);
            if (addedId) out.remove("id");
            return out;
        } catch (RuntimeException e) {
            if (addedId) c.remove("id");
            return c;
        }
    }

    /** Blocks are a static registry, so this works before a world is loaded too. */
    public static net.minecraft.core.HolderGetter<net.minecraft.world.level.block.Block> blockLookup() {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
    }
}

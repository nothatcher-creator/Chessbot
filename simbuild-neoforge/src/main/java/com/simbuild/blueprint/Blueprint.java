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
    /** No limit on the size of the box; this cap on solid blocks only stops a server running out of memory. */
    public static final int MAX_BLOCKS = 3_000_000;

    public record Entry(int r, int y, int f, BlockState state, CompoundTag nbt) {}

    public final String id, name, author;
    public final List<Entry> entries;
    /**
     * Which way the person saving it was facing. Block states are stored turned to face north, but block entity
     * contents (LittleTiles tiles) are stored as they were, so they need turning from here. Null for builds saved
     * before this was recorded: their block entities are placed exactly as saved.
     */
    public final Direction savedFacing;

    public Blueprint(String id, String name, String author, List<Entry> entries) {
        this(id, name, author, entries, null);
    }

    public Blueprint(String id, String name, String author, List<Entry> entries, Direction savedFacing) {
        this.id = id;
        this.name = name;
        this.author = author;
        this.entries = entries;
        this.savedFacing = savedFacing;
    }

    /** How to turn a block entity's contents for placing this build facing {@code facing}, or null to leave them. */
    public com.simbuild.build.Edit.Turn turnFor(Direction facing, boolean mirror) {
        if (savedFacing == null) return null;
        return new com.simbuild.build.Edit.Turn(inverse(fromNorth(savedFacing)), mirror, fromNorth(facing));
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
        Direction right = facing.getClockWise();
        Rotation toNorth = inverse(fromNorth(facing));
        List<Entry> out = new ArrayList<>();
        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        boolean[] full = {false};
        scan(level, min, max, (p, st) -> {
            if (out.size() >= MAX_BLOCKS) {
                full[0] = true;
                return false;
            }
            int r = p.getX() * right.getStepX() + p.getZ() * right.getStepZ();
            int f = p.getX() * facing.getStepX() + p.getZ() * facing.getStepZ();
            BlockEntity be = st.hasBlockEntity() ? level.getBlockEntity(p) : null;
            out.add(new Entry(r, p.getY(), f, st.rotate(toNorth), be == null ? null : be.saveWithoutMetadata(com.simbuild.Regs.get())));
            lo[0] = Math.min(lo[0], r);
            lo[1] = Math.min(lo[1], p.getY());
            lo[2] = Math.min(lo[2], f);
            return true;
        });
        if (full[0]) {
            error[0] = "That's more than " + String.format("%,d", MAX_BLOCKS) + " blocks - try saving it in parts.";
            return null;
        }
        if (out.isEmpty()) {
            error[0] = "There's nothing in that selection.";
            return null;
        }
        List<Entry> norm = new ArrayList<>(out.size());
        for (Entry e : out) norm.add(new Entry(e.r() - lo[0], e.y() - lo[1], e.f() - lo[2], e.state(), e.nbt()));
        return new Blueprint(id, name, author, norm, facing);
    }

    public interface Visitor {
        /** @return false to stop */
        boolean visit(BlockPos.MutableBlockPos pos, BlockState state);
    }

    /**
     * Visit every solid block in a box, a chunk section at a time so empty air is skipped quickly.
     * On a server, chunks that aren't loaded are loaded; on a client, unloaded chunks are just empty.
     */
    public static void scan(net.minecraft.world.level.Level level, BlockPos min, BlockPos max, Visitor v) {
        int y0 = Math.max(min.getY(), level.getMinBuildHeight()), y1 = Math.min(max.getY(), level.getMaxBuildHeight() - 1);
        if (y0 > y1) return;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++)
            for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
                net.minecraft.world.level.chunk.LevelChunk ch = level.getChunk(cx, cz);
                int x0 = Math.max(min.getX(), cx << 4), x1 = Math.min(max.getX(), (cx << 4) + 15);
                int z0 = Math.max(min.getZ(), cz << 4), z1 = Math.min(max.getZ(), (cz << 4) + 15);
                for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                    int si = ch.getSectionIndexFromSectionY(sy);
                    if (si < 0 || si >= ch.getSections().length) continue;
                    net.minecraft.world.level.chunk.LevelChunkSection sec = ch.getSection(si);
                    if (sec.hasOnlyAir()) continue;
                    int ya = Math.max(y0, sy << 4), yb = Math.min(y1, (sy << 4) + 15);
                    for (int y = ya; y <= yb; y++)
                        for (int z = z0; z <= z1; z++)
                            for (int x = x0; x <= x1; x++) {
                                BlockState st = sec.getBlockState(x & 15, y & 15, z & 15);
                                if (st.isAir()) continue;
                                m.set(x, y, z);
                                if (!v.visit(m, st)) return;
                            }
                }
            }
    }

    /**
     * Saved as a run-length encoded volume: the size, then pairs of (palette index + 1, or 0 for air; how many in a row),
     * walking r fastest, then f, then y. Compact for builds of any size.
     * @param withBlockEntities false for the copy sent to clients (they only need it for previews).
     */
    public CompoundTag save(boolean withBlockEntities) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putString("name", name);
        tag.putString("author", author);
        tag.putInt("DataVersion", CURRENT);
        if (savedFacing != null) tag.putString("facing", savedFacing.getSerializedName());
        int w = 1, h = 1, d = 1;
        for (Entry e : entries) {
            w = Math.max(w, e.r() + 1);
            h = Math.max(h, e.y() + 1);
            d = Math.max(d, e.f() + 1);
        }
        final long W = w, D = d;
        Integer[] order = new Integer[entries.size()];
        long[] key = new long[entries.size()];
        for (int i = 0; i < order.length; i++) {
            Entry e = entries.get(i);
            order[i] = i;
            key[i] = ((long) e.y() * D + e.f()) * W + e.r();
        }
        Arrays.sort(order, Comparator.comparingLong(i -> key[i]));
        Map<BlockState, Integer> palette = new LinkedHashMap<>();
        IntList rle = new IntList();
        ListTag nbts = new ListTag();
        long next = 0;
        int n = 0;
        for (int oi : order) {
            if (key[oi] < next) continue; // two blocks in one spot: keep the first
            Entry e = entries.get(oi);
            rle.run(0, key[oi] - next);
            rle.run(palette.computeIfAbsent(e.state(), k -> palette.size()) + 1, 1);
            next = key[oi] + 1;
            if (withBlockEntities && e.nbt() != null) {
                CompoundTag c = e.nbt().copy();
                c.putInt("_i", n);
                nbts.add(c);
            }
            n++;
        }
        ListTag pal = new ListTag();
        for (BlockState st : palette.keySet()) pal.add(NbtUtils.writeBlockState(st));
        tag.put("palette", pal);
        tag.putIntArray("size", new int[]{w, h, d});
        tag.putIntArray("rle", rle.toArray());
        if (!nbts.isEmpty()) tag.put("be", nbts);
        return tag;
    }

    /** A growable int array of run-length pairs. */
    private static final class IntList {
        int[] a = new int[256];
        int n;

        void run(int value, long count) {
            while (count > 0) {
                int c = (int) Math.min(count, Integer.MAX_VALUE);
                if (n >= 2 && a[n - 2] == value && (long) a[n - 1] + c <= Integer.MAX_VALUE) a[n - 1] += c;
                else {
                    if (n + 2 > a.length) a = Arrays.copyOf(a, a.length * 2);
                    a[n++] = value;
                    a[n++] = c;
                }
                count -= c;
            }
        }

        int[] toArray() {
            return Arrays.copyOf(a, n);
        }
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
        List<Entry> entries = new ArrayList<>();
        List<Integer> slot = new ArrayList<>(); // stored block number -> place in entries (or -1 if dropped)
        if (tag.contains("rle")) {
            int[] size = tag.getIntArray("size"), rle = tag.getIntArray("rle");
            long w = size.length == 3 ? Math.max(1, size[0]) : 1, d = size.length == 3 ? Math.max(1, size[2]) : 1;
            long at = 0;
            for (int i = 0; i + 1 < rle.length; i += 2) {
                int value = rle[i], count = Math.max(0, rle[i + 1]);
                if (value <= 0 || value > states.length) {
                    if (value > states.length) for (int k = 0; k < count; k++) slot.add(-1);
                    at += count;
                    continue;
                }
                for (int k = 0; k < count && entries.size() < MAX_BLOCKS; k++, at++) {
                    slot.add(entries.size());
                    entries.add(new Entry((int) (at % w), (int) (at / w / d), (int) (at / w % d), states[value - 1], null));
                }
            }
        } else {
            // the old format: one int per block with 8 bits for each of r, y and f
            int[] pos = tag.getIntArray("pos"), idx = tag.getIntArray("idx");
            for (int i = 0; i < pos.length && i < idx.length; i++) {
                if (idx[i] < 0 || idx[i] >= states.length) {
                    slot.add(-1);
                    continue;
                }
                slot.add(entries.size());
                entries.add(new Entry(pos[i] >> 16 & 0xFF, pos[i] >> 8 & 0xFF, pos[i] & 0xFF, states[idx[i]], null));
            }
        }
        for (Tag t : tag.getList("be", Tag.TAG_COMPOUND)) {
            CompoundTag c = ((CompoundTag) t).copy();
            int i = c.getInt("_i");
            c.remove("_i");
            if (i < 0 || i >= slot.size() || slot.get(i) < 0) continue;
            Entry e = entries.get(slot.get(i));
            if (old) c = upgrade(fixer, c, e.state(), version);
            entries.set(slot.get(i), new Entry(e.r(), e.y(), e.f(), e.state(), c));
        }
        Direction facing = Direction.byName(tag.getString("facing"));
        return new Blueprint(tag.getString("id"), tag.getString("name"), tag.getString("author"), entries,
                facing != null && facing.getAxis().isHorizontal() ? facing : null);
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

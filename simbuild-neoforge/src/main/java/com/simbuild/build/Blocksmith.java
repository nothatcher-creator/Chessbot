package com.simbuild.build;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Small block-state helpers: swapping materials while keeping shape, and weathered variants. */
public final class Blocksmith {
    private Blocksmith() {}

    /** {@code to}'s default state with every property {@code from} shares copied over (facing, half, shape...). */
    public static BlockState swap(BlockState from, Block to) {
        BlockState out = to.defaultBlockState();
        for (Property<?> p : from.getProperties()) out = copy(from, out, p);
        return out;
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> p) {
        if (!to.hasProperty(p)) return to;
        return to.setValue(p, from.getValue(p));
    }

    public static String id(Block b) {
        ResourceLocation rl = BuiltInRegistries.BLOCK.getKey(b);
        return rl == null ? "" : rl.getPath();
    }

    public static Block block(String path) {
        ResourceLocation rl = ResourceLocation.tryParse("minecraft:" + path);
        return rl != null && BuiltInRegistries.BLOCK.containsKey(rl) ? BuiltInRegistries.BLOCK.get(rl) : null;
    }

    private static final Map<Block, List<Block>> VARIANTS = new ConcurrentHashMap<>();

    /** Mossy / cracked / oxidised versions of a block that actually exist. */
    public static List<Block> variants(Block b) {
        return VARIANTS.computeIfAbsent(b, k -> {
            String id = id(k);
            List<Block> out = new ArrayList<>();
            String[] cands = {
                    "mossy_" + id, "cracked_" + id,
                    id.replace("stone_brick", "mossy_stone_brick"), id.replace("stone_brick", "cracked_stone_brick"),
                    id.replace("cobblestone", "mossy_cobblestone"),
                    id.replace("deepslate_tile", "cracked_deepslate_tile"), id.replace("deepslate_brick", "cracked_deepslate_brick"),
                    id.replace("polished_blackstone_brick", "cracked_polished_blackstone_brick"),
                    id.replace("nether_brick", "cracked_nether_brick"),
                    id.replace("waxed_cut_copper", "waxed_exposed_cut_copper"), id.replace("waxed_cut_copper", "waxed_weathered_cut_copper"),
                    id.replace("waxed_oxidized_cut_copper", "waxed_weathered_cut_copper"),
                    id.replace("smooth_sandstone", "sandstone"), id.replace("mud_brick", "packed_mud"),
            };
            for (String c : cands) {
                if (c == null || c.equals(id)) continue;
                Block v = block(c);
                if (v != null && v != k && !out.contains(v)) out.add(v);
            }
            return out;
        });
    }

    /** Swap in a weathered variant some of the time (deterministic per position so previews match). */
    public static BlockState weather(BlockState st, BlockPos pos, int level) {
        if (level <= 0 || st.isAir()) return st;
        List<Block> v = variants(st.getBlock());
        if (v.isEmpty()) return st;
        long h = pos.asLong() * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 29);
        int roll = (int) Math.floorMod(h, 100);
        if (roll >= level * 12) return st;
        return swap(st, v.get((int) Math.floorMod(h >>> 8, v.size())));
    }
}

package com.simbuild.furniture;

import com.simbuild.build.BuildSettings;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Block specs used by furniture files, e.g. {@code $wood_stairs[facing=@B,half=top]}.
 * <ul>
 *   <li>{@code $wood} wood name (oak, spruce...), {@code $log} its log/stem, {@code $stripped} the stripped log</li>
 *   <li>{@code $color} the chosen fabric colour (red, light_blue...)</li>
 *   <li>{@code @B} away from the player, {@code @F} toward the player, {@code @L}/{@code @R} left/right</li>
 *   <li>{@code @FA}/{@code @RA} the axis (x/z) running away from / across the player</li>
 * </ul>
 */
public final class Specs {
    private Specs() {}

    private static final Map<String, BlockState> CACHE = new ConcurrentHashMap<>();

    public static String expand(String spec, Direction facing, BuildSettings s) {
        return expand(spec, facing, s, false);
    }

    /** @param mirror flip left/right: swaps @L/@R, door hinges and double-chest halves. */
    public static String expand(String spec, Direction facing, BuildSettings s, boolean mirror) {
        Direction right = mirror ? facing.getCounterClockWise() : facing.getClockWise();
        String out = spec
                .replace("$stripped", "stripped_" + s.furnWood.log)
                .replace("$log", s.furnWood.log)
                .replace("$wood", s.furnWood.id)
                .replace("$color", s.fabric.dye.getName())
                .replace("@FA", facing.getAxis().getName())
                .replace("@RA", right.getAxis().getName())
                .replace("@B", facing.getSerializedName())
                .replace("@F", facing.getOpposite().getSerializedName())
                .replace("@R", right.getSerializedName())
                .replace("@L", right.getOpposite().getSerializedName());
        if (mirror) {
            out = out.replace("hinge=left", "hinge=#R").replace("hinge=right", "hinge=left").replace("hinge=#R", "hinge=right")
                    .replace("type=left", "type=#R").replace("type=right", "type=left").replace("type=#R", "type=right");
        }
        return out;
    }

    /** Parse an expanded spec into a block state, or null if the block doesn't exist. */
    public static BlockState state(String spec) {
        BlockState cached = CACHE.get(spec);
        if (cached != null) return cached;
        String id = spec, props = "";
        int i = spec.indexOf('[');
        if (i >= 0) {
            id = spec.substring(0, i);
            props = spec.substring(i + 1, spec.endsWith("]") ? spec.length() - 1 : spec.length());
        }
        ResourceLocation rl = ResourceLocation.tryParse(id.contains(":") ? id : "minecraft:" + id);
        if (rl == null || !ForgeRegistries.BLOCKS.containsKey(rl)) return null;
        Block block = ForgeRegistries.BLOCKS.getValue(rl);
        if (block == null) return null;
        BlockState st = block.defaultBlockState();
        for (String kv : props.split(",")) {
            int eq = kv.indexOf('=');
            if (eq < 0) continue;
            Property<?> prop = block.getStateDefinition().getProperty(kv.substring(0, eq).trim());
            if (prop != null) st = with(st, prop, kv.substring(eq + 1).trim());
        }
        CACHE.put(spec, st);
        return st;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState st, Property<T> prop, String value) {
        return prop.getValue(value).map(v -> st.setValue(prop, v)).orElse(st);
    }

    public static ItemStack item(String spec) {
        int i = spec.indexOf('[');
        String id = i >= 0 ? spec.substring(0, i) : spec;
        ResourceLocation rl = ResourceLocation.tryParse(id.contains(":") ? id : "minecraft:" + id);
        if (rl != null && ForgeRegistries.ITEMS.containsKey(rl)) {
            Item it = ForgeRegistries.ITEMS.getValue(rl);
            if (it != null && it != Items.AIR) return new ItemStack(it);
        }
        BlockState st = state(spec);
        if (st != null && st.getBlock().asItem() != Items.AIR) return new ItemStack(st.getBlock().asItem());
        return new ItemStack(Items.BARRIER);
    }
}

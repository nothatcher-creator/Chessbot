package com.simbuild.world;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Locale;
import java.util.Map;

/** Real building colours and materials from OpenStreetMap tags, matched to the nearest blocks. */
public final class RealStyle {
    private RealStyle() {}

    /** Wall blocks and their colour. */
    static final Block[] WALLS = {
            Blocks.WHITE_CONCRETE, Blocks.WHITE_TERRACOTTA, Blocks.QUARTZ_BLOCK, Blocks.LIGHT_GRAY_CONCRETE, Blocks.STONE_BRICKS,
            Blocks.GRAY_CONCRETE, Blocks.BLACK_CONCRETE, Blocks.BRICKS, Blocks.RED_TERRACOTTA, Blocks.RED_CONCRETE,
            Blocks.ORANGE_TERRACOTTA, Blocks.YELLOW_TERRACOTTA, Blocks.YELLOW_CONCRETE, Blocks.SMOOTH_SANDSTONE, Blocks.BROWN_TERRACOTTA,
            Blocks.BROWN_CONCRETE, Blocks.GREEN_TERRACOTTA, Blocks.LIME_TERRACOTTA, Blocks.BLUE_TERRACOTTA, Blocks.LIGHT_BLUE_CONCRETE,
            Blocks.CYAN_TERRACOTTA, Blocks.PINK_TERRACOTTA, Blocks.MUD_BRICKS, Blocks.TERRACOTTA, Blocks.BLUE_CONCRETE,
            Blocks.GREEN_CONCRETE, Blocks.PINK_CONCRETE, Blocks.LIGHT_GRAY_TERRACOTTA,
    };
    static final int[] WALL_RGB = {
            0xCFD5D6, 0xD1B2A1, 0xEBE5DE, 0x7D7D73, 0x7A797A,
            0x36393D, 0x080A0F, 0x966153, 0x8F3D2E, 0x8E2020,
            0xA15325, 0xBA8523, 0xF0AF15, 0xDFD6AA, 0x4D3323,
            0x603B1F, 0x4C532A, 0x677534, 0x4A3B5B, 0x2389C6,
            0x565B5B, 0xA14E4E, 0x89674F, 0x985E43, 0x2C2E8F,
            0x495B24, 0xD5658E, 0x876A61,
    };

    /** Roof sets (stairs, full block, slab) and their colour. */
    static final Block[][] ROOFS = {
            {Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_SLAB},
            {Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB},
            {Blocks.OAK_STAIRS, Blocks.OAK_PLANKS, Blocks.OAK_SLAB},
            {Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_TILE_SLAB},
            {Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_SLAB},
            {Blocks.ANDESITE_STAIRS, Blocks.POLISHED_ANDESITE, Blocks.ANDESITE_SLAB},
            {Blocks.BRICK_STAIRS, Blocks.BRICKS, Blocks.BRICK_SLAB},
            {Blocks.MANGROVE_STAIRS, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_SLAB},
            {Blocks.RED_NETHER_BRICK_STAIRS, Blocks.RED_NETHER_BRICKS, Blocks.RED_NETHER_BRICK_SLAB},
            {Blocks.BLACKSTONE_STAIRS, Blocks.BLACKSTONE, Blocks.BLACKSTONE_SLAB},
            {Blocks.WAXED_CUT_COPPER_STAIRS, Blocks.WAXED_CUT_COPPER, Blocks.WAXED_CUT_COPPER_SLAB},
            {Blocks.WAXED_OXIDIZED_CUT_COPPER_STAIRS, Blocks.WAXED_OXIDIZED_CUT_COPPER, Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB},
            {Blocks.PRISMARINE_BRICK_STAIRS, Blocks.PRISMARINE_BRICKS, Blocks.PRISMARINE_BRICK_SLAB},
            {Blocks.SMOOTH_SANDSTONE_STAIRS, Blocks.SMOOTH_SANDSTONE, Blocks.SMOOTH_SANDSTONE_SLAB},
            {Blocks.RED_SANDSTONE_STAIRS, Blocks.RED_SANDSTONE, Blocks.RED_SANDSTONE_SLAB},
            {Blocks.QUARTZ_STAIRS, Blocks.QUARTZ_BLOCK, Blocks.QUARTZ_SLAB},
            {Blocks.WARPED_STAIRS, Blocks.WARPED_PLANKS, Blocks.WARPED_SLAB},
            {Blocks.PURPUR_STAIRS, Blocks.PURPUR_BLOCK, Blocks.PURPUR_SLAB},
            {Blocks.COBBLED_DEEPSLATE_STAIRS, Blocks.COBBLED_DEEPSLATE, Blocks.COBBLED_DEEPSLATE_SLAB},
    };
    static final int[] ROOF_RGB = {
            0x422B14, 0x725430, 0xA2824E, 0x363637, 0x7A797A,
            0x888888, 0x966153, 0x753630, 0x450709, 0x2A2429,
            0xBF6A50, 0x52A284, 0x63AB9E, 0xD8CB9B, 0xB5611F,
            0xEBE5DE, 0x2B6863, 0xA97DA9, 0x4D4D50,
    };

    private static final Map<String, Integer> NAMES = Map.ofEntries(
            Map.entry("white", 0xF2F2F2), Map.entry("black", 0x161616), Map.entry("grey", 0x808080), Map.entry("gray", 0x808080),
            Map.entry("darkgrey", 0x505050), Map.entry("darkgray", 0x505050), Map.entry("lightgrey", 0xC0C0C0), Map.entry("lightgray", 0xC0C0C0),
            Map.entry("silver", 0xC0C0C0), Map.entry("red", 0xA03028), Map.entry("darkred", 0x701818), Map.entry("maroon", 0x701818),
            Map.entry("brown", 0x704830), Map.entry("darkbrown", 0x4A3020), Map.entry("tan", 0xD2B48C), Map.entry("beige", 0xE0D3B0),
            Map.entry("cream", 0xEEE3C4), Map.entry("ivory", 0xF0EAD6), Map.entry("yellow", 0xE8C040), Map.entry("orange", 0xD07030),
            Map.entry("pink", 0xE0A0A8), Map.entry("green", 0x4A7A3A), Map.entry("darkgreen", 0x2E4A24), Map.entry("lightgreen", 0x90C070),
            Map.entry("blue", 0x3A5A9A), Map.entry("darkblue", 0x203060), Map.entry("lightblue", 0x80B0E0), Map.entry("navy", 0x203060),
            Map.entry("teal", 0x2B7A78), Map.entry("turquoise", 0x40B0A0), Map.entry("purple", 0x704090), Map.entry("olive", 0x6B6B30),
            Map.entry("sandybrown", 0xF4A460), Map.entry("terracotta", 0xC06040), Map.entry("brick", 0x9A5040), Map.entry("copper", 0xB87333),
            Map.entry("gold", 0xD4AF37), Map.entry("khaki", 0xC3B091), Map.entry("salmon", 0xE08070), Map.entry("peach", 0xF0C0A0),
            Map.entry("slategrey", 0x708090), Map.entry("slategray", 0x708090), Map.entry("dimgrey", 0x696969), Map.entry("dimgray", 0x696969),
            Map.entry("wheat", 0xF5DEB3), Map.entry("burlywood", 0xDEB887), Map.entry("sienna", 0xA0522D), Map.entry("chocolate", 0xD2691E));

    /** "#rgb", "#rrggbb", or a colour name; -1 if unreadable. */
    static int parse(String s) {
        if (s == null) return -1;
        s = s.trim().toLowerCase(Locale.ROOT).replace(" ", "").replace("_", "");
        if (s.startsWith("#")) s = s.substring(1);
        if (s.matches("[0-9a-f]{6}")) return Integer.parseInt(s, 16);
        if (s.matches("[0-9a-f]{3}")) {
            int r = Character.digit(s.charAt(0), 16), g = Character.digit(s.charAt(1), 16), b = Character.digit(s.charAt(2), 16);
            return (r * 17) << 16 | (g * 17) << 8 | b * 17;
        }
        Integer n = NAMES.get(s);
        return n == null ? -1 : n;
    }

    private static int nearest(int rgb, int[] table) {
        int best = 0;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < table.length; i++) {
            int dr = ((rgb >> 16) & 255) - ((table[i] >> 16) & 255), dg = ((rgb >> 8) & 255) - ((table[i] >> 8) & 255), db = (rgb & 255) - (table[i] & 255);
            // weighted towards how eyes see differences
            long d = 3L * dr * dr + 4L * dg * dg + 2L * db * db;
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    /** building:colour -> wall index + 1 (0 = none). */
    static int wall(String colour) {
        int rgb = parse(colour);
        return rgb < 0 ? 0 : nearest(rgb, WALL_RGB) + 1;
    }

    /** roof:colour -> roof index + 1 (0 = none). */
    static int roof(String colour) {
        int rgb = parse(colour);
        return rgb < 0 ? 0 : nearest(rgb, ROOF_RGB) + 1;
    }

    /** roof:material (when there's no colour) -> roof index + 1. */
    static int roofMaterial(String m) {
        return switch (m == null ? "" : m.toLowerCase(Locale.ROOT)) {
            case "roof_tiles", "tile", "tiles", "clay" -> 7;
            case "slate", "asphalt", "tar_paper", "bitumen" -> 4;
            case "metal", "metal_sheet", "tin", "zinc" -> 6;
            case "copper" -> 12;
            case "concrete", "stone" -> 5;
            case "wood", "wooden", "shingle", "thatch" -> 2;
            case "glass" -> 0;
            default -> 0;
        };
    }

    /** building:material -> one of RealMap's MAT_ values, or -1. */
    static int material(String m) {
        return switch (m == null ? "" : m.toLowerCase(Locale.ROOT)) {
            case "brick", "bricks" -> RealMap.MAT_BRICK;
            case "wood", "timber_framing", "wooden", "log" -> RealMap.MAT_OAK;
            case "stone", "limestone", "granite" -> RealMap.MAT_STONE;
            case "concrete", "reinforced_concrete", "glass", "steel", "metal" -> RealMap.MAT_CONCRETE;
            case "plaster", "stucco", "render" -> RealMap.MAT_PLASTER;
            case "sandstone" -> RealMap.MAT_SANDSTONE;
            default -> -1;
        };
    }
}

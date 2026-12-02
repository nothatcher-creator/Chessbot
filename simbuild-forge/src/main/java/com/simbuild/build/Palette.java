package com.simbuild.build;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Every buildable "asset" in the catalog. Indexes of these enums are what travels over the network. */
public final class Palette {
    private Palette() {}

    public interface Option {
        String label();
        /** Icon for the catalog, or EMPTY to draw the label as text. */
        ItemStack icon();
    }

    public static <T extends Enum<T>> T get(T[] values, int index) {
        return values[Math.floorMod(index, values.length)];
    }

    public enum Mode implements Option {
        ROOM("Room", Items.OAK_DOOR),
        WALL("Wall", Items.BRICK_WALL),
        FLOOR("Floor", Items.OAK_PRESSURE_PLATE),
        ROOF("Roof", Items.BRICK_STAIRS),
        WINDOW("Window", Items.GLASS_PANE),
        DOOR("Door", Items.SPRUCE_DOOR),
        STAIRS("Stairs", Items.OAK_STAIRS),
        FENCE("Fence", Items.OAK_FENCE),
        ROAD("Road", Items.BLACK_CONCRETE),
        LAND("Landscape", Items.GRASS_BLOCK),
        HOUSE("House", Items.BRICKS),
        SIGN("Sign", Items.OAK_SIGN),
        TOWN("Real Town", Items.FILLED_MAP),
        IMAGE("Drawing", Items.PAPER),
        FURNITURE("Furnish", Items.RED_BED),
        EDIT("Edit", Items.BRUSH),
        SAVE("Save", Items.WRITABLE_BOOK);

        private final String label; private final net.minecraft.world.item.Item icon;
        Mode(String label, net.minecraft.world.item.Item icon) { this.label = label; this.icon = icon; }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(icon); }
        public boolean isDrag() { return this == ROOM || this == WALL || this == FLOOR || this == SAVE || this == FENCE || this == ROAD || this == LAND; }
    }

    public enum WallMat implements Option {
        OAK("Oak Planks", Blocks.OAK_PLANKS), SPRUCE("Spruce Planks", Blocks.SPRUCE_PLANKS),
        BIRCH("Birch Planks", Blocks.BIRCH_PLANKS), DARK_OAK("Dark Oak Planks", Blocks.DARK_OAK_PLANKS),
        PLASTER("White Plaster", Blocks.WHITE_TERRACOTTA), STONE_BRICK("Stone Bricks", Blocks.STONE_BRICKS),
        BRICK("Bricks", Blocks.BRICKS), COBBLE("Cobblestone", Blocks.COBBLESTONE),
        SANDSTONE("Smooth Sandstone", Blocks.SMOOTH_SANDSTONE), WHITE("White Concrete", Blocks.WHITE_CONCRETE),
        GRAY("Light Gray Concrete", Blocks.LIGHT_GRAY_CONCRETE), QUARTZ("Quartz", Blocks.QUARTZ_BLOCK),
        DEEPSLATE("Deepslate Tiles", Blocks.DEEPSLATE_TILES), MUD("Mud Bricks", Blocks.MUD_BRICKS),
        CALCITE("Calcite", Blocks.CALCITE), BLACKSTONE("Blackstone Bricks", Blocks.POLISHED_BLACKSTONE_BRICKS),
        JUNGLE("Jungle Planks", Blocks.JUNGLE_PLANKS), ACACIA("Acacia Planks", Blocks.ACACIA_PLANKS), CHERRY("Cherry Planks", Blocks.CHERRY_PLANKS),
        MANGROVE("Mangrove Planks", Blocks.MANGROVE_PLANKS), BAMBOO("Bamboo", Blocks.BAMBOO_PLANKS), CRIMSON("Crimson Planks", Blocks.CRIMSON_PLANKS),
        WARPED("Warped Planks", Blocks.WARPED_PLANKS), LOG_CABIN("Log Cabin", Blocks.SPRUCE_LOG), STRIPPED("Stripped Oak", Blocks.STRIPPED_OAK_LOG),
        MOSSY("Mossy Stone", Blocks.MOSSY_STONE_BRICKS), ANDESITE("Andesite", Blocks.POLISHED_ANDESITE), DIORITE("Diorite", Blocks.POLISHED_DIORITE),
        GRANITE("Granite", Blocks.POLISHED_GRANITE), RED_SANDSTONE("Red Sandstone", Blocks.SMOOTH_RED_SANDSTONE), PRISMARINE("Prismarine", Blocks.PRISMARINE_BRICKS),
        END_STONE("End Stone", Blocks.END_STONE_BRICKS), PURPUR("Purpur", Blocks.PURPUR_BLOCK), NETHER("Nether Bricks", Blocks.NETHER_BRICKS),
        COPPER("Copper", Blocks.WAXED_CUT_COPPER), TUFF("Tuff", Blocks.TUFF), PACKED_MUD("Packed Mud", Blocks.PACKED_MUD),
        ORANGE("Orange Clay", Blocks.ORANGE_TERRACOTTA), YELLOW("Yellow Clay", Blocks.YELLOW_TERRACOTTA), SKY("Sky Clay", Blocks.LIGHT_BLUE_TERRACOTTA),
        PINK("Pink Clay", Blocks.PINK_TERRACOTTA), TEAL("Teal Clay", Blocks.CYAN_TERRACOTTA), LIME("Lime Clay", Blocks.LIME_TERRACOTTA),
        BLACK("Black Concrete", Blocks.BLACK_CONCRETE), CHARCOAL("Gray Concrete", Blocks.GRAY_CONCRETE), NAVY("Blue Concrete", Blocks.BLUE_CONCRETE);

        private final String label; public final Block block;
        WallMat(String label, Block block) { this.label = label; this.block = block; }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(block); }
    }

    public enum Trim implements Option {
        NONE("No trim", null), OAK_LOG("Oak Log", Blocks.OAK_LOG), SPRUCE_LOG("Spruce Log", Blocks.SPRUCE_LOG),
        DARK_OAK_LOG("Dark Oak Log", Blocks.DARK_OAK_LOG), STRIPPED_OAK("Stripped Oak", Blocks.STRIPPED_OAK_LOG),
        BIRCH_LOG("Birch Log", Blocks.BIRCH_LOG), STONE("Stone Bricks", Blocks.STONE_BRICKS),
        DEEPSLATE("Deepslate Bricks", Blocks.DEEPSLATE_BRICKS), QUARTZ("Quartz Pillar", Blocks.QUARTZ_PILLAR),
        SMOOTH("Smooth Stone", Blocks.SMOOTH_STONE);

        private final String label; public final Block block;
        Trim(String label, Block block) { this.label = label; this.block = block; }
        public String label() { return label; }
        public ItemStack icon() { return block == null ? new ItemStack(Items.BARRIER) : new ItemStack(block); }
    }

    public enum FloorMat implements Option {
        OAK("Oak", Blocks.OAK_PLANKS), SPRUCE("Spruce", Blocks.SPRUCE_PLANKS), DARK_OAK("Dark Oak", Blocks.DARK_OAK_PLANKS),
        BIRCH("Birch", Blocks.BIRCH_PLANKS), CHERRY("Cherry", Blocks.CHERRY_PLANKS), STONE("Polished Andesite", Blocks.POLISHED_ANDESITE),
        SMOOTH("Smooth Stone", Blocks.SMOOTH_STONE), QUARTZ("Quartz Tiles", Blocks.QUARTZ_BRICKS), TERRACOTTA("Terracotta", Blocks.TERRACOTTA),
        COBBLE("Cobblestone", Blocks.COBBLESTONE), MOSS("Moss", Blocks.MOSS_BLOCK), RED_WOOL("Red Carpet", Blocks.RED_WOOL),
        ACACIA("Acacia", Blocks.ACACIA_PLANKS), JUNGLE("Jungle", Blocks.JUNGLE_PLANKS), MANGROVE("Mangrove", Blocks.MANGROVE_PLANKS),
        BAMBOO("Bamboo Mosaic", Blocks.BAMBOO_MOSAIC), CRIMSON("Crimson", Blocks.CRIMSON_PLANKS), WARPED("Warped", Blocks.WARPED_PLANKS),
        DEEPSLATE("Deepslate Tiles", Blocks.DEEPSLATE_TILES), BRICK("Brick", Blocks.BRICKS), STONE_BRICK("Stone Bricks", Blocks.STONE_BRICKS),
        SANDSTONE("Sandstone", Blocks.SMOOTH_SANDSTONE), GRANITE("Granite", Blocks.POLISHED_GRANITE), DIORITE("Diorite", Blocks.POLISHED_DIORITE),
        MUD("Mud Brick", Blocks.MUD_BRICKS), PRISMARINE("Prismarine", Blocks.PRISMARINE_BRICKS), BLUE_WOOL("Blue Carpet", Blocks.BLUE_WOOL),
        WHITE_WOOL("White Carpet", Blocks.WHITE_WOOL), BLACK_CONCRETE("Black Tile", Blocks.BLACK_CONCRETE),
        GRASS("Grass", Blocks.GRASS_BLOCK), PATH("Dirt Path", Blocks.DIRT_PATH), GRAVEL("Gravel", Blocks.GRAVEL), SAND("Sand", Blocks.SAND);

        private final String label; public final Block block;
        FloorMat(String label, Block block) { this.label = label; this.block = block; }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(block); }
    }

    public enum RoofMat implements Option {
        OAK("Oak", Blocks.OAK_STAIRS, Blocks.OAK_SLAB, Blocks.OAK_PLANKS),
        SPRUCE("Spruce", Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_PLANKS),
        DARK_OAK("Dark Oak", Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_PLANKS),
        BIRCH("Birch", Blocks.BIRCH_STAIRS, Blocks.BIRCH_SLAB, Blocks.BIRCH_PLANKS),
        ACACIA("Acacia", Blocks.ACACIA_STAIRS, Blocks.ACACIA_SLAB, Blocks.ACACIA_PLANKS),
        CHERRY("Cherry", Blocks.CHERRY_STAIRS, Blocks.CHERRY_SLAB, Blocks.CHERRY_PLANKS),
        MANGROVE("Mangrove", Blocks.MANGROVE_STAIRS, Blocks.MANGROVE_SLAB, Blocks.MANGROVE_PLANKS),
        STONE_BRICK("Stone Brick", Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICKS),
        BRICK("Brick", Blocks.BRICK_STAIRS, Blocks.BRICK_SLAB, Blocks.BRICKS),
        DEEPSLATE("Deepslate Tile", Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DEEPSLATE_TILES),
        MUD("Mud Brick", Blocks.MUD_BRICK_STAIRS, Blocks.MUD_BRICK_SLAB, Blocks.MUD_BRICKS),
        NETHER("Nether Brick", Blocks.NETHER_BRICK_STAIRS, Blocks.NETHER_BRICK_SLAB, Blocks.NETHER_BRICKS),
        RED_NETHER("Red Nether Brick", Blocks.RED_NETHER_BRICK_STAIRS, Blocks.RED_NETHER_BRICK_SLAB, Blocks.RED_NETHER_BRICKS),
        PRISMARINE("Dark Prismarine", Blocks.DARK_PRISMARINE_STAIRS, Blocks.DARK_PRISMARINE_SLAB, Blocks.DARK_PRISMARINE),
        SANDSTONE("Sandstone", Blocks.SMOOTH_SANDSTONE_STAIRS, Blocks.SMOOTH_SANDSTONE_SLAB, Blocks.SMOOTH_SANDSTONE),
        QUARTZ("Quartz", Blocks.QUARTZ_STAIRS, Blocks.QUARTZ_SLAB, Blocks.QUARTZ_BLOCK),
        COPPER("Copper", Blocks.WAXED_CUT_COPPER_STAIRS, Blocks.WAXED_CUT_COPPER_SLAB, Blocks.WAXED_CUT_COPPER),
        GREEN_COPPER("Verdigris", Blocks.WAXED_OXIDIZED_CUT_COPPER_STAIRS, Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB, Blocks.WAXED_OXIDIZED_CUT_COPPER),
        BAMBOO("Bamboo", Blocks.BAMBOO_STAIRS, Blocks.BAMBOO_SLAB, Blocks.BAMBOO_PLANKS),
        JUNGLE("Jungle", Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_SLAB, Blocks.JUNGLE_PLANKS),
        CRIMSON("Crimson", Blocks.CRIMSON_STAIRS, Blocks.CRIMSON_SLAB, Blocks.CRIMSON_PLANKS),
        WARPED("Warped", Blocks.WARPED_STAIRS, Blocks.WARPED_SLAB, Blocks.WARPED_PLANKS),
        MOSSY("Mossy Stone", Blocks.MOSSY_STONE_BRICK_STAIRS, Blocks.MOSSY_STONE_BRICK_SLAB, Blocks.MOSSY_STONE_BRICKS),
        COBBLE("Cobblestone", Blocks.COBBLESTONE_STAIRS, Blocks.COBBLESTONE_SLAB, Blocks.COBBLESTONE),
        BLACKSTONE("Blackstone", Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB, Blocks.POLISHED_BLACKSTONE_BRICKS),
        SLATE("Polished Deepslate", Blocks.POLISHED_DEEPSLATE_STAIRS, Blocks.POLISHED_DEEPSLATE_SLAB, Blocks.POLISHED_DEEPSLATE),
        END_STONE("End Stone", Blocks.END_STONE_BRICK_STAIRS, Blocks.END_STONE_BRICK_SLAB, Blocks.END_STONE_BRICKS),
        PURPUR("Purpur", Blocks.PURPUR_STAIRS, Blocks.PURPUR_SLAB, Blocks.PURPUR_BLOCK),
        GRANITE("Granite", Blocks.POLISHED_GRANITE_STAIRS, Blocks.POLISHED_GRANITE_SLAB, Blocks.POLISHED_GRANITE),
        RED_SANDSTONE("Red Sandstone", Blocks.SMOOTH_RED_SANDSTONE_STAIRS, Blocks.SMOOTH_RED_SANDSTONE_SLAB, Blocks.SMOOTH_RED_SANDSTONE),
        PRISMARINE_BRICK("Prismarine", Blocks.PRISMARINE_BRICK_STAIRS, Blocks.PRISMARINE_BRICK_SLAB, Blocks.PRISMARINE_BRICKS),
        EXPOSED_COPPER("Aged Copper", Blocks.WAXED_EXPOSED_CUT_COPPER_STAIRS, Blocks.WAXED_EXPOSED_CUT_COPPER_SLAB, Blocks.WAXED_EXPOSED_CUT_COPPER),
        WEATHERED_COPPER("Weathered Copper", Blocks.WAXED_WEATHERED_CUT_COPPER_STAIRS, Blocks.WAXED_WEATHERED_CUT_COPPER_SLAB, Blocks.WAXED_WEATHERED_CUT_COPPER);

        private final String label; public final Block stairs, slab, full;
        RoofMat(String label, Block stairs, Block slab, Block full) { this.label = label; this.stairs = stairs; this.slab = slab; this.full = full; }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(stairs); }
    }

    public enum RoofStyle implements Option {
        GABLE("Gable"), HIP("Hip"), SHED("Shed"), FLAT("Flat"), STEEP("Steep Gable"), BARN("Barn"), MANSARD("Mansard");

        /** Height of the roof {@code i} rows in from the eaves. */
        public int rise(int i) {
            return switch (this) {
                case STEEP -> 2 * i;
                case BARN, MANSARD -> i < 2 ? 2 * i : i + 2;
                default -> i;
            };
        }
        private final String label;
        RoofStyle(String label) { this.label = label; }
        public String label() { return label; }
        public ItemStack icon() { return ItemStack.EMPTY; }
    }

    public enum WindowStyle implements Option {
        SMALL("1x1", 1, 1), STANDARD("1x2", 1, 2), TALL("1x3", 1, 3), WIDE("2x2", 2, 2),
        PICTURE("3x2", 3, 2), GRAND("3x3", 3, 3), STRIP("4x1", 4, 1), WALL("5x3", 5, 3),
        TALL2("2x3", 2, 3), SLIT("1x4", 1, 4), BIG("4x3", 4, 3), CATHEDRAL("3x4", 3, 4), PANORAMA("6x2", 6, 2);
        private final String label; public final int w, h;
        WindowStyle(String label, int w, int h) { this.label = label; this.w = w; this.h = h; }
        public String label() { return label; }
        public ItemStack icon() { return ItemStack.EMPTY; }
    }

    public enum Glass implements Option {
        CLEAR("Glass Pane", Blocks.GLASS_PANE, Blocks.GLASS), WHITE("Frosted", Blocks.WHITE_STAINED_GLASS_PANE, Blocks.WHITE_STAINED_GLASS),
        BLUE("Sky Tint", Blocks.LIGHT_BLUE_STAINED_GLASS_PANE, Blocks.LIGHT_BLUE_STAINED_GLASS), GRAY("Smoked", Blocks.GRAY_STAINED_GLASS_PANE, Blocks.GRAY_STAINED_GLASS),
        BLACK("Dark", Blocks.BLACK_STAINED_GLASS_PANE, Blocks.BLACK_STAINED_GLASS), YELLOW("Warm", Blocks.YELLOW_STAINED_GLASS_PANE, Blocks.YELLOW_STAINED_GLASS),
        BARS("Iron Bars", Blocks.IRON_BARS, Blocks.GLASS), BLOCK("Glass Block", Blocks.GLASS, Blocks.GLASS), TINTED("Tinted", Blocks.TINTED_GLASS, Blocks.TINTED_GLASS);
        private final String label; public final Block block, full;
        Glass(String label, Block block, Block full) { this.label = label; this.block = block; this.full = full; }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(block); }
    }

    public enum Frame implements Option {
        NONE("Plain"), SILL("Sill"), SHUTTERS("Shutters"), BOTH("Sill+Shutters"), FLOWERS("Flower Box"), ALL("Everything");
        private final String label;
        Frame(String label) { this.label = label; }
        public String label() { return label; }
        public ItemStack icon() { return ItemStack.EMPTY; }
        public boolean sill() { return this == SILL || this == BOTH || this == FLOWERS || this == ALL; }
        public boolean shutters() { return this == SHUTTERS || this == BOTH || this == ALL; }
        public boolean flowers() { return this == FLOWERS || this == ALL; }
    }

    /** How a floor is laid out with the two floor materials. */
    public enum FloorPattern implements Option {
        SOLID("Solid"), CHECKER("Checker"), BIG_CHECKER("Big Checker"), STRIPES("Stripes"), BORDER("Border"),
        DIAGONAL("Diagonal"), SPECKLED("Speckled"), FRAMED_CHECKER("Framed Checker");
        private final String label;
        FloorPattern(String label) { this.label = label; }
        public String label() { return label; }
        public ItemStack icon() { return ItemStack.EMPTY; }

        /** True where the second material goes. (x, z) are world coords; the box is the floor area. */
        public boolean second(int x, int z, int x0, int z0, int x1, int z1) {
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
            return switch (this) {
                case SOLID -> false;
                case CHECKER -> ((x + z) & 1) == 1;
                case BIG_CHECKER -> (((x >> 1) + (z >> 1)) & 1) == 1;
                case STRIPES -> (x1 - x0 >= z1 - z0 ? (z & 1) : (x & 1)) == 1;
                case BORDER -> edge;
                case DIAGONAL -> Math.floorMod(x - z, 3) == 0;
                case SPECKLED -> Math.floorMod((x * 73856093) ^ (z * 19349663), 100) < 22;
                case FRAMED_CHECKER -> edge || ((x + z) & 1) == 1;
            };
        }
    }

    /** Row of blocks under the walls. */
    public enum Foundation implements Option {
        NONE("None", null), STONE_BRICK("Stone Bricks", Blocks.STONE_BRICKS), COBBLE("Cobblestone", Blocks.COBBLESTONE),
        MOSSY("Mossy Cobble", Blocks.MOSSY_COBBLESTONE), DEEPSLATE("Deepslate Bricks", Blocks.DEEPSLATE_BRICKS),
        ANDESITE("Polished Andesite", Blocks.POLISHED_ANDESITE), BRICK("Bricks", Blocks.BRICKS), SANDSTONE("Cut Sandstone", Blocks.CUT_SANDSTONE),
        BLACKSTONE("Blackstone", Blocks.POLISHED_BLACKSTONE);
        private final String label; public final Block block;
        Foundation(String label, Block block) { this.label = label; this.block = block; }
        public String label() { return label; }
        public ItemStack icon() { return block == null ? new ItemStack(Items.BARRIER) : new ItemStack(block); }
    }

    /** Extras added around a door. */
    public enum DoorExtra implements Option {
        NONE("Nothing"), LAMPS("Lamps"), STEP("Step"), AWNING("Awning"), ALL("Everything");
        private final String label;
        DoorExtra(String label) { this.label = label; }
        public String label() { return label; }
        public ItemStack icon() { return ItemStack.EMPTY; }
        public boolean lamps() { return this == LAMPS || this == ALL; }
        public boolean step() { return this == STEP || this == ALL; }
        public boolean awning() { return this == AWNING || this == ALL; }
    }

    public enum Wood implements Option {
        OAK("Oak", Blocks.OAK_TRAPDOOR, Blocks.OAK_SLAB, Blocks.OAK_DOOR, Blocks.OAK_PLANKS),
        SPRUCE("Spruce", Blocks.SPRUCE_TRAPDOOR, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_DOOR, Blocks.SPRUCE_PLANKS),
        BIRCH("Birch", Blocks.BIRCH_TRAPDOOR, Blocks.BIRCH_SLAB, Blocks.BIRCH_DOOR, Blocks.BIRCH_PLANKS),
        DARK_OAK("Dark Oak", Blocks.DARK_OAK_TRAPDOOR, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_DOOR, Blocks.DARK_OAK_PLANKS),
        JUNGLE("Jungle", Blocks.JUNGLE_TRAPDOOR, Blocks.JUNGLE_SLAB, Blocks.JUNGLE_DOOR, Blocks.JUNGLE_PLANKS),
        ACACIA("Acacia", Blocks.ACACIA_TRAPDOOR, Blocks.ACACIA_SLAB, Blocks.ACACIA_DOOR, Blocks.ACACIA_PLANKS),
        CHERRY("Cherry", Blocks.CHERRY_TRAPDOOR, Blocks.CHERRY_SLAB, Blocks.CHERRY_DOOR, Blocks.CHERRY_PLANKS),
        MANGROVE("Mangrove", Blocks.MANGROVE_TRAPDOOR, Blocks.MANGROVE_SLAB, Blocks.MANGROVE_DOOR, Blocks.MANGROVE_PLANKS),
        BAMBOO("Bamboo", Blocks.BAMBOO_TRAPDOOR, Blocks.BAMBOO_SLAB, Blocks.BAMBOO_DOOR, Blocks.BAMBOO_PLANKS),
        CRIMSON("Crimson", Blocks.CRIMSON_TRAPDOOR, Blocks.CRIMSON_SLAB, Blocks.CRIMSON_DOOR, Blocks.CRIMSON_PLANKS),
        WARPED("Warped", Blocks.WARPED_TRAPDOOR, Blocks.WARPED_SLAB, Blocks.WARPED_DOOR, Blocks.WARPED_PLANKS),
        IRON("Iron", Blocks.IRON_TRAPDOOR, Blocks.SMOOTH_STONE_SLAB, Blocks.IRON_DOOR, Blocks.IRON_BLOCK);
        private final String label; public final Block trapdoor, slab, door, planks;
        Wood(String label, Block trapdoor, Block slab, Block door, Block planks) { this.label = label; this.trapdoor = trapdoor; this.slab = slab; this.door = door; this.planks = planks; }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(door); }
    }

    /** Wood used by furniture; names match vanilla ids so furniture specs can use $wood / $log tokens. */
    public enum FurnWood implements Option {
        OAK("Oak", "oak", "oak_log"), SPRUCE("Spruce", "spruce", "spruce_log"), BIRCH("Birch", "birch", "birch_log"),
        JUNGLE("Jungle", "jungle", "jungle_log"), ACACIA("Acacia", "acacia", "acacia_log"), DARK_OAK("Dark Oak", "dark_oak", "dark_oak_log"),
        MANGROVE("Mangrove", "mangrove", "mangrove_log"), CHERRY("Cherry", "cherry", "cherry_log"),
        CRIMSON("Crimson", "crimson", "crimson_stem"), WARPED("Warped", "warped", "warped_stem");
        private final String label; public final String id, log;
        FurnWood(String label, String id, String log) { this.label = label; this.id = id; this.log = log; }
        public String label() { return label; }
        public ItemStack icon() {
            Block b = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation(id + "_planks"));
            return b == null ? ItemStack.EMPTY : new ItemStack(b);
        }
    }

    public enum DoorStyle implements Option {
        SINGLE("Single"), DOUBLE("Double"), OPENING("Doorway"), ARCH("Wide Arch"), TRANSOM("With Window"), DOUBLE_TRANSOM("Grand Double"), GATE("Garden Gate");
        private final String label;
        DoorStyle(String label) { this.label = label; }
        public String label() { return label; }
        public ItemStack icon() { return ItemStack.EMPTY; }
        public int width() { return this == DOUBLE || this == ARCH || this == DOUBLE_TRANSOM ? 2 : 1; }
        public int height() { return this == ARCH || this == TRANSOM || this == DOUBLE_TRANSOM ? 3 : this == GATE ? 1 : 2; }
    }

    /** Fences, railings and hedges for the Fence tool. */
    public enum FenceMat implements Option {
        OAK("Oak Fence", Blocks.OAK_FENCE, Blocks.OAK_FENCE_GATE), SPRUCE("Spruce Fence", Blocks.SPRUCE_FENCE, Blocks.SPRUCE_FENCE_GATE),
        BIRCH("Birch Fence", Blocks.BIRCH_FENCE, Blocks.BIRCH_FENCE_GATE), DARK_OAK("Dark Oak Fence", Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_FENCE_GATE),
        ACACIA("Acacia Fence", Blocks.ACACIA_FENCE, Blocks.ACACIA_FENCE_GATE), CHERRY("Cherry Fence", Blocks.CHERRY_FENCE, Blocks.CHERRY_FENCE_GATE),
        BAMBOO("Bamboo Fence", Blocks.BAMBOO_FENCE, Blocks.BAMBOO_FENCE_GATE), CRIMSON("Crimson Fence", Blocks.CRIMSON_FENCE, Blocks.CRIMSON_FENCE_GATE),
        NETHER("Nether Brick Fence", Blocks.NETHER_BRICK_FENCE, Blocks.CRIMSON_FENCE_GATE),
        STONE("Stone Wall", Blocks.STONE_BRICK_WALL, Blocks.SPRUCE_FENCE_GATE), COBBLE("Cobble Wall", Blocks.COBBLESTONE_WALL, Blocks.OAK_FENCE_GATE),
        MOSSY("Mossy Wall", Blocks.MOSSY_COBBLESTONE_WALL, Blocks.OAK_FENCE_GATE), BRICK("Brick Wall", Blocks.BRICK_WALL, Blocks.DARK_OAK_FENCE_GATE),
        SANDSTONE("Sandstone Wall", Blocks.SANDSTONE_WALL, Blocks.BIRCH_FENCE_GATE), DEEPSLATE("Deepslate Wall", Blocks.DEEPSLATE_BRICK_WALL, Blocks.DARK_OAK_FENCE_GATE),
        IRON("Iron Railing", Blocks.IRON_BARS, Blocks.DARK_OAK_FENCE_GATE), GLASS("Glass Railing", Blocks.GLASS_PANE, Blocks.BIRCH_FENCE_GATE),
        HEDGE("Hedge", Blocks.OAK_LEAVES, Blocks.OAK_FENCE_GATE), AZALEA("Flowering Hedge", Blocks.FLOWERING_AZALEA_LEAVES, Blocks.OAK_FENCE_GATE);
        private final String label; public final Block block, gate;
        FenceMat(String label, Block block, Block gate) { this.label = label; this.block = block; this.gate = gate; }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(block); }
        public BlockState state() {
            BlockState st = block.defaultBlockState();
            return st.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT)
                    ? st.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT, true) : st;
        }
    }

    /** Ready-made house layouts for the House tool. */
    public enum HouseKit implements Option {
        TINY("Tiny Home", "1 room, 5x5"), COTTAGE("Cottage", "2 rooms, 7x9"), FAMILY("Family Home", "3 rooms, 11x9"),
        LONGHOUSE("Longhouse", "3 rooms in a row, 13x7"), TOWNHOUSE("Townhouse", "2 storeys with stairs, 7x7"),
        VILLA("Villa", "4 rooms, 13x11"), BUNGALOW("Bungalow", "2 rooms side by side, 9x7"),
        SHOP("Corner Shop", "shop floor with counters, 9x7"), BARN("Barn", "big open barn, 11x9"),
        TOWER("Tower", "3 storeys with stairs, 7x7"), STARTER("Starter Home", "living room + bathroom, 7x7");
        private final String label; public final String info;
        HouseKit(String label, String info) { this.label = label; this.info = info; }
        public String label() { return label; }
        public ItemStack icon() { return ItemStack.EMPTY; }
    }

    /** Road surfaces for the Road tool. Null parts are left out. */
    public enum RoadMat implements Option {
        ASPHALT("Asphalt", Blocks.BLACK_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.SMOOTH_STONE, Blocks.SMOOTH_STONE_SLAB),
        DARK("Dark Asphalt", Blocks.POLISHED_BLACKSTONE, Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_SLAB),
        CONCRETE("Concrete", Blocks.LIGHT_GRAY_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.SMOOTH_STONE, Blocks.SMOOTH_STONE_SLAB),
        COBBLE("Cobblestone Street", Blocks.COBBLESTONE, null, null, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_SLAB),
        BRICK("Brick Road", Blocks.BRICKS, null, null, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_SLAB),
        STONE("Stone Street", Blocks.STONE_BRICKS, null, Blocks.CHISELED_STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.POLISHED_ANDESITE_SLAB),
        DIRT("Dirt Path", Blocks.DIRT_PATH, null, null, null, null),
        GRAVEL("Gravel Path", Blocks.GRAVEL, null, null, null, null),
        SAND("Desert Road", Blocks.SMOOTH_SANDSTONE, null, Blocks.CUT_SANDSTONE, Blocks.SANDSTONE, Blocks.SANDSTONE_SLAB),
        YELLOW("Yellow Brick Road", Blocks.YELLOW_TERRACOTTA, null, Blocks.ORANGE_TERRACOTTA, null, null);
        private final String label; public final Block surface, line, edge, sidewalk, curb;
        RoadMat(String label, Block surface, Block line, Block edge, Block sidewalk, Block curb) {
            this.label = label; this.surface = surface; this.line = line; this.edge = edge; this.sidewalk = sidewalk; this.curb = curb;
        }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(surface); }
    }

    /** What the Landscape tool does to the area you drag. */
    public enum LandAction implements Option {
        FLATTEN("Flatten", Items.GRASS_BLOCK), GARDEN("Grass & Flowers", Items.POPPY), TREES("Plant Trees", Items.OAK_SAPLING),
        POND("Pond", Items.WATER_BUCKET), CLEAR("Clear Plants", Items.SHEARS), PATH("Stepping Stones", Items.STONE_BUTTON);
        private final String label; private final net.minecraft.world.item.Item icon;
        LandAction(String label, net.minecraft.world.item.Item icon) { this.label = label; this.icon = icon; }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(icon); }
    }

    /** Kinds of sign. */
    public enum SignStyle implements Option {
        WALL("Wall Sign", Items.OAK_SIGN), STANDING("Post Sign", Items.OAK_SIGN), HANGING("Hanging Sign", Items.OAK_HANGING_SIGN),
        LETTERS("Big Letters", Items.WHITE_CONCRETE);
        private final String label; private final net.minecraft.world.item.Item icon;
        SignStyle(String label, net.minecraft.world.item.Item icon) { this.label = label; this.icon = icon; }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(icon); }
    }

    /** How the Real Town tool draws each building. */
    public enum TownStyle implements Option {
        OUTLINE("Outlines"), WALLS("Low Walls"), REAL("Real Heights"), PLAN("Floor Plan");
        private final String label;
        TownStyle(String label) { this.label = label; }
        public String label() { return label; }
        public ItemStack icon() { return ItemStack.EMPTY; }
    }

    /** Fabric colour for furniture ($color token). */
    public enum Fabric implements Option {
        WHITE(net.minecraft.world.item.DyeColor.WHITE), LIGHT_GRAY(net.minecraft.world.item.DyeColor.LIGHT_GRAY), GRAY(net.minecraft.world.item.DyeColor.GRAY),
        BLACK(net.minecraft.world.item.DyeColor.BLACK), BROWN(net.minecraft.world.item.DyeColor.BROWN), RED(net.minecraft.world.item.DyeColor.RED),
        ORANGE(net.minecraft.world.item.DyeColor.ORANGE), YELLOW(net.minecraft.world.item.DyeColor.YELLOW), LIME(net.minecraft.world.item.DyeColor.LIME),
        GREEN(net.minecraft.world.item.DyeColor.GREEN), CYAN(net.minecraft.world.item.DyeColor.CYAN), LIGHT_BLUE(net.minecraft.world.item.DyeColor.LIGHT_BLUE),
        BLUE(net.minecraft.world.item.DyeColor.BLUE), PURPLE(net.minecraft.world.item.DyeColor.PURPLE), MAGENTA(net.minecraft.world.item.DyeColor.MAGENTA),
        PINK(net.minecraft.world.item.DyeColor.PINK);
        public final net.minecraft.world.item.DyeColor dye;
        Fabric(net.minecraft.world.item.DyeColor dye) { this.dye = dye; }
        public String label() {
            String n = dye.getName().replace('_', ' ');
            return Character.toUpperCase(n.charAt(0)) + n.substring(1);
        }
        public ItemStack icon() {
            Block b = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation(dye.getName() + "_wool"));
            return b == null ? ItemStack.EMPTY : new ItemStack(b);
        }
    }

    /** Whole-house presets, Sims "style" packs. */
    public enum Theme implements Option {
        COTTAGE("Cottage", WallMat.PLASTER, Trim.DARK_OAK_LOG, FloorMat.SPRUCE, RoofMat.DARK_OAK, RoofStyle.GABLE, Glass.CLEAR, Frame.BOTH, Wood.SPRUCE, 4),
        MEDIEVAL("Medieval", WallMat.STONE_BRICK, Trim.OAK_LOG, FloorMat.COBBLE, RoofMat.SPRUCE, RoofStyle.GABLE, Glass.CLEAR, Frame.SHUTTERS, Wood.SPRUCE, 5),
        MODERN("Modern", WallMat.WHITE, Trim.NONE, FloorMat.QUARTZ, RoofMat.DEEPSLATE, RoofStyle.FLAT, Glass.GRAY, Frame.NONE, Wood.IRON, 4),
        DESERT("Desert", WallMat.SANDSTONE, Trim.NONE, FloorMat.TERRACOTTA, RoofMat.SANDSTONE, RoofStyle.FLAT, Glass.YELLOW, Frame.SILL, Wood.ACACIA, 4),
        NORDIC("Nordic", WallMat.SPRUCE, Trim.SPRUCE_LOG, FloorMat.DARK_OAK, RoofMat.DEEPSLATE, RoofStyle.GABLE, Glass.CLEAR, Frame.SHUTTERS, Wood.DARK_OAK, 4),
        BLOSSOM("Blossom", WallMat.BIRCH, Trim.DARK_OAK_LOG, FloorMat.CHERRY, RoofMat.CHERRY, RoofStyle.HIP, Glass.WHITE, Frame.SILL, Wood.CHERRY, 4),
        MANOR("Manor", WallMat.BRICK, Trim.QUARTZ, FloorMat.DARK_OAK, RoofMat.DEEPSLATE, RoofStyle.HIP, Glass.CLEAR, Frame.BOTH, Wood.DARK_OAK, 5),
        CABIN("Cabin", WallMat.DARK_OAK, Trim.SPRUCE_LOG, FloorMat.OAK, RoofMat.SPRUCE, RoofStyle.SHED, Glass.CLEAR, Frame.SILL, Wood.OAK, 4),
        FARMHOUSE("Farmhouse", WallMat.BIRCH, Trim.STRIPPED_OAK, FloorMat.OAK, RoofMat.EXPOSED_COPPER, RoofStyle.BARN, Glass.CLEAR, Frame.FLOWERS, Wood.SPRUCE, 4),
        JAPANESE("Japanese", WallMat.BIRCH, Trim.DARK_OAK_LOG, FloorMat.BAMBOO, RoofMat.DEEPSLATE, RoofStyle.HIP, Glass.WHITE, Frame.NONE, Wood.DARK_OAK, 4),
        CASTLE("Castle", WallMat.STONE_BRICK, Trim.STONE, FloorMat.STONE_BRICK, RoofMat.SLATE, RoofStyle.STEEP, Glass.BARS, Frame.NONE, Wood.DARK_OAK, 6),
        BEACH("Beach Hut", WallMat.SKY, Trim.BIRCH_LOG, FloorMat.SAND, RoofMat.BAMBOO, RoofStyle.GABLE, Glass.BLUE, Frame.SHUTTERS, Wood.BIRCH, 3),
        PARISIAN("Parisian", WallMat.CALCITE, Trim.QUARTZ, FloorMat.DARK_OAK, RoofMat.SLATE, RoofStyle.MANSARD, Glass.CLEAR, Frame.ALL, Wood.DARK_OAK, 5),
        NETHER("Nether Lair", WallMat.BLACKSTONE, Trim.DEEPSLATE, FloorMat.CRIMSON, RoofMat.RED_NETHER, RoofStyle.STEEP, Glass.TINTED, Frame.NONE, Wood.CRIMSON, 5),
        ENDER("End Tower", WallMat.END_STONE, Trim.NONE, FloorMat.DIORITE, RoofMat.PURPUR, RoofStyle.HIP, Glass.BLACK, Frame.NONE, Wood.WARPED, 6),
        SEASIDE("Seaside", WallMat.PRISMARINE, Trim.NONE, FloorMat.PRISMARINE, RoofMat.PRISMARINE, RoofStyle.HIP, Glass.BLUE, Frame.SILL, Wood.WARPED, 4);

        private final String label;
        public final WallMat wall; public final Trim trim; public final FloorMat floor; public final RoofMat roof;
        public final RoofStyle roofStyle; public final Glass glass; public final Frame frame; public final Wood wood; public final int height;
        Theme(String label, WallMat wall, Trim trim, FloorMat floor, RoofMat roof, RoofStyle roofStyle, Glass glass, Frame frame, Wood wood, int height) {
            this.label = label; this.wall = wall; this.trim = trim; this.floor = floor; this.roof = roof;
            this.roofStyle = roofStyle; this.glass = glass; this.frame = frame; this.wood = wood; this.height = height;
        }
        public String label() { return label; }
        public ItemStack icon() { return new ItemStack(wall.block); }
    }
}

package com.simbuild.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * The "Real Place" world: every column comes from the {@link RealMap} of the town you picked -
 * ground, roads, pavements, rivers, railways, parks, forests and buildings.
 */
public class RealChunkGenerator extends ChunkGenerator {
    public static final com.mojang.serialization.MapCodec<RealChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.biomeSource),
            RealSettings.CODEC.optionalFieldOf("settings", new RealSettings(
                    new RealSettings.Location("", 0, 0, 0, 0, 0, 0, 0), RealSettings.Options.defaults())).forGetter(g -> g.settings)
    ).apply(i, i.stable(RealChunkGenerator::new)));

    private static final int MIN_Y = -64, DEPTH = 384;

    public final RealSettings settings;
    /** Set when the server starts (see {@link RealWorld}); until then the world is plain grass. */
    volatile RealMap map;
    /** Loads more map as players explore (worlds with "Explore beyond" on), or null. */
    volatile RealExplore explore;

    public RealChunkGenerator(BiomeSource biomes, RealSettings settings) {
        super(biomes);
        this.settings = settings;
    }

    @Override
    protected com.mojang.serialization.MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    // ------------------------------------------------------------------ materials

    /** wall, roof stairs, roof block, roof slab, floor, foundation */
    private static final Block[][] MATS = {
            {Blocks.WHITE_TERRACOTTA, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_SLAB, Blocks.OAK_PLANKS, Blocks.STONE_BRICKS},
            {Blocks.BRICKS, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_TILE_SLAB, Blocks.SPRUCE_PLANKS, Blocks.STONE_BRICKS},
            {Blocks.OAK_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB, Blocks.OAK_PLANKS, Blocks.COBBLESTONE},
            {Blocks.STONE_BRICKS, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DARK_OAK_PLANKS, Blocks.COBBLESTONE},
            {Blocks.LIGHT_GRAY_CONCRETE, Blocks.ANDESITE_STAIRS, Blocks.POLISHED_ANDESITE, Blocks.ANDESITE_SLAB, Blocks.SMOOTH_STONE, Blocks.GRAY_CONCRETE},
            {Blocks.SMOOTH_SANDSTONE, Blocks.BRICK_STAIRS, Blocks.BRICKS, Blocks.BRICK_SLAB, Blocks.BIRCH_PLANKS, Blocks.SANDSTONE},
            {Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_SLAB, Blocks.SPRUCE_PLANKS, Blocks.COBBLESTONE},
            {Blocks.GRAY_TERRACOTTA, Blocks.STONE_STAIRS, Blocks.SMOOTH_STONE, Blocks.SMOOTH_STONE_SLAB, Blocks.SMOOTH_STONE, Blocks.GRAY_CONCRETE},
            {Blocks.TERRACOTTA, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_SLAB, Blocks.POLISHED_ANDESITE, Blocks.STONE_BRICKS},
            {Blocks.BIRCH_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB, Blocks.OAK_PLANKS, Blocks.COBBLESTONE},
    };
    private static final Direction[] DIRS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), STONE = Blocks.STONE.defaultBlockState(),
            DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState(), BEDROCK = Blocks.BEDROCK.defaultBlockState(),
            DIRT = Blocks.DIRT.defaultBlockState(), GRASS = Blocks.GRASS_BLOCK.defaultBlockState(), SAND = Blocks.SAND.defaultBlockState(),
            WATER = Blocks.WATER.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState(), GLASS = Blocks.GLASS.defaultBlockState(),
            ROAD = Blocks.GRAY_CONCRETE.defaultBlockState(), LINE = Blocks.YELLOW_CONCRETE.defaultBlockState(),
            SIDEWALK = Blocks.SMOOTH_STONE.defaultBlockState(), PATH = Blocks.DIRT_PATH.defaultBlockState(),
            PLAZA = Blocks.POLISHED_ANDESITE.defaultBlockState(), TALL_GRASS = Blocks.SHORT_GRASS.defaultBlockState(),
            CLAY = Blocks.CLAY.defaultBlockState();

    private static long hash(int x, int z) {
        long h = x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        return h ^ (h >>> 32);
    }

    // ------------------------------------------------------------------ the world, one column at a time

    private interface Sink {
        void set(int y, BlockState s);
    }

    private boolean outside(RealMap m, int x, int z) {
        return m == null || !m.inside(x, z);
    }

    private int ground(RealMap m, int x, int z) {
        return m == null ? settings.options().groundY() : m.terrain(x, z);
    }

    /** Is there a tree trunk at (x, z)? Returns its height, or 0. */
    private int tree(RealMap m, int x, int z) {
        RealSettings.Options o = settings.options();
        if (!o.trees()) return 0;
        int chance;
        if (outside(m, x, z)) chance = o.outside() == RealSettings.Options.OUT_FOREST ? 19 : 0;
        else if (o.landCover()) {
            // the satellite says where the trees really are
            int c = cover(m, x, z);
            if (c == LandCover.WATER || c == LandCover.CROPS && m.type(x, z) != RealMap.FOREST) return 0;
            boolean wood = woody(c);
            chance = switch (m.type(x, z)) {
                case RealMap.FOREST -> wood ? 13 : o.realTrees() ? 0 : 61;
                case RealMap.PARK -> wood ? 17 : o.realTrees() ? 0 : 71;
                case RealMap.NONE -> wood ? 13 : o.realTrees() ? 0 : 211;
                case RealMap.FIELD -> wood ? 23 : 0;
                default -> 0;
            };
        } else chance = switch (m.type(x, z)) {
            case RealMap.FOREST -> 17;
            case RealMap.PARK -> o.realTrees() ? 0 : 71;    // only real trees: no made-up ones in parks and yards,
            case RealMap.NONE -> o.realTrees() ? 0 : 211;   // just mapped trees and mapped woods
            default -> 0;
        };
        if (m != null && (o.streetDetails() || o.realTrees()) && !outside(m, x, z)) {
            int f = m.fix(x, z) & 0xFF;
            if ((f & RealMap.FIX_TREE) != 0 && !blocked(m.type(x, z))) {
                if (!o.realTrees()) return 5 + (int) Math.floorMod(hash(x, z) >>> 8, 2); // a real tree from the map
                return switch (f >>> RealMap.TREE_SIZE_SHIFT & 3) {
                    case 1 -> 3;
                    case 2 -> 7;
                    case 3 -> 8;
                    default -> 5 + (int) Math.floorMod(hash(x, z) >>> 8, 2);
                };
            }
        }
        if (chance == 0) return 0;
        long h = hash(x, z);
        if (Math.floorMod(h, chance) != 0) return 0;
        // keep trees out of buildings, roads and water next door
        if (m != null) for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                byte t = m.type(x + dx, z + dz);
                if (t >= RealMap.WATER) return 0;
            }
        return 4 + (int) Math.floorMod(h >>> 8, 3);
    }

    private static boolean woody(int c) {
        return c == LandCover.TREES || c == LandCover.MANGROVES;
    }

    /** Land cover here, read a few blocks off at random so the 10 m squares get soft, natural edges. */
    private int cover(RealMap m, int x, int z) {
        if (m == null || !settings.options().landCover()) return 0;
        long h = hash(x, z);
        return m.cover(x + (int) Math.floorMod(h >>> 40, 7) - 3, z + (int) Math.floorMod(h >>> 44, 7) - 3);
    }

    private static final BlockState[] CROPS = {Blocks.WHEAT.defaultBlockState(), Blocks.CARROTS.defaultBlockState(),
            Blocks.POTATOES.defaultBlockState(), Blocks.BEETROOTS.defaultBlockState()};

    /** Is the ground round here level (so still water can sit on it)? */
    private boolean level(RealMap m, int x, int z, int g) {
        return ground(m, x - 1, z) >= g && ground(m, x + 1, z) >= g && ground(m, x, z - 1) >= g && ground(m, x, z + 1) >= g;
    }

    /**
     * What the satellite land cover adds to open ground the street map leaves blank: crops, scrub, wetland, ponds,
     * bare ground, snow and moss. Returns true if it set the surface itself.
     */
    private boolean landCover(RealMap m, int x, int z, byte t, int g, Sink out) {
        if (t != RealMap.NONE && t != RealMap.FIELD && t != RealMap.PARK && t != RealMap.FOREST) return false;
        int c = cover(m, x, z);
        long h = hash(x, z);
        switch (c) {
            case LandCover.CROPS -> {
                if (t != RealMap.NONE && t != RealMap.FIELD) return false;
                if (Math.floorMod(x, 9) == 4 && Math.floorMod(z, 9) == 4) { out.set(g, WATER); return true; } // irrigation
                out.set(g, Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7));
                long patch = hash(x >> 5, z >> 5);
                BlockState crop = CROPS[(int) Math.floorMod(patch, CROPS.length)];
                if (crop.getBlock() instanceof net.minecraft.world.level.block.CropBlock cb) {
                    int max = cb.getMaxAge();
                    out.set(g + 1, cb.getStateForAge(max / 2 + (int) Math.floorMod(patch >>> 8, max - max / 2 + 1)));
                }
                return true;
            }
            case LandCover.SNOW -> { out.set(g, Blocks.SNOW_BLOCK.defaultBlockState()); return true; }
            case LandCover.MOSS -> {
                out.set(g, Blocks.MOSS_BLOCK.defaultBlockState());
                if ((h >>> 20 & 7) == 0) out.set(g + 1, Blocks.MOSS_CARPET.defaultBlockState());
                return true;
            }
            case LandCover.BARE -> {
                if (t != RealMap.NONE) return false;
                out.set(g, switch ((int) (h >>> 20 & 3)) {
                    case 0 -> GRAVEL;
                    case 1 -> STONE;
                    default -> Blocks.COARSE_DIRT.defaultBlockState();
                });
                return true;
            }
            case LandCover.WATER, LandCover.WETLAND -> {
                if (t != RealMap.NONE && t != RealMap.PARK) return false;
                boolean pond = c == LandCover.WATER || (h >>> 20 & 7) == 0;
                if (pond && level(m, x, z, g)) {
                    out.set(g - 2, Blocks.MUD.defaultBlockState());
                    out.set(g - 1, WATER);
                    out.set(g, WATER);
                    return true;
                }
                if (c == LandCover.WETLAND) {
                    out.set(g, (h >>> 24 & 3) == 0 ? Blocks.MUD.defaultBlockState() : GRASS);
                    if ((h >>> 26 & 3) == 0) out.set(g + 1, TALL_GRASS);
                    return true;
                }
                return false;
            }
            case LandCover.SHRUBS -> {
                if ((h >>> 20 & 7) < 2) {
                    out.set(g, GRASS);
                    out.set(g + 1, ((h >>> 23 & 1) == 0 ? Blocks.AZALEA_LEAVES : Blocks.OAK_LEAVES).defaultBlockState()
                            .setValue(LeavesBlock.PERSISTENT, true));
                    return true;
                }
                return false;
            }
            case LandCover.GRASS -> {
                if (t != RealMap.NONE || (h >>> 20 & 3) != 0) return false;
                out.set(g, GRASS);
                out.set(g + 1, TALL_GRASS);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** Somewhere a tree or lamp can't stand. */
    private static boolean blocked(byte t) {
        return t == RealMap.WALL || t == RealMap.INSIDE || t == RealMap.DOOR || t == RealMap.PLOT || t == RealMap.WATER
                || t == RealMap.ROAD || t == RealMap.LINE || t == RealMap.CROSSING || t == RealMap.RAIL;
    }

    /** Which tree this is: a mapped tree's kind when only real trees are on, else picked at random (0 birch, 1 spruce, else oak). */
    private int kind(RealMap m, int x, int z, long h) {
        if (m != null && settings.options().realTrees() && !outside(m, x, z)) {
            int f = m.fix(x, z) & 0xFF;
            if ((f & RealMap.FIX_TREE) != 0) switch (f >>> RealMap.TREE_KIND_SHIFT & 7) {
                case RealMap.TREE_OAK: return 2;
                case RealMap.TREE_BIRCH: return 0;
                case RealMap.TREE_CONIFER: return 1;
                case RealMap.TREE_BLOSSOM: return 4;
                default: break;
            }
        }
        return (int) Math.floorMod(h >>> 16, 4);
    }

    private static BlockState log(int kind) {
        if (kind == 4) return Blocks.CHERRY_LOG.defaultBlockState();
        return switch (kind) {
            case 0 -> Blocks.BIRCH_LOG.defaultBlockState();
            case 1 -> Blocks.SPRUCE_LOG.defaultBlockState();
            default -> Blocks.OAK_LOG.defaultBlockState();
        };
    }

    private static BlockState leaves(int kind) {
        Block b = kind == 4 ? Blocks.CHERRY_LEAVES : switch (kind) {
            case 0 -> Blocks.BIRCH_LEAVES;
            case 1 -> Blocks.SPRUCE_LEAVES;
            default -> Blocks.OAK_LEAVES;
        };
        return b.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
    }

    private void column(RealMap m, int x, int z, Sink out) {
        baseColumn(m, x, z, out);
        if (m != null && settings.options().streetDetails() && !outside(m, x, z)) details(m, x, z, out);
        if (m != null && settings.options().fences() && !outside(m, x, z)) fence(m, x, z, out);
    }

    /** A mapped fence, wall, hedge, gate or bollard. Their sides join up when the chunk is finished (see fillFromNoise). */
    private void fence(RealMap m, int x, int z, Sink out) {
        int f = m.fence(x, z);
        if (f == 0) return;
        int kind = f & 15, h = f >>> 4, g = ground(m, x, z);
        BlockState b = switch (kind) {
            case RealMap.FENCE_METAL -> Blocks.IRON_BARS.defaultBlockState();
            case RealMap.FENCE_STONE -> ((hash(x, z) & 7) == 0 ? Blocks.MOSSY_COBBLESTONE_WALL : Blocks.COBBLESTONE_WALL).defaultBlockState();
            case RealMap.FENCE_BRICK -> Blocks.BRICK_WALL.defaultBlockState();
            case RealMap.FENCE_HEDGE -> Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            case RealMap.FENCE_CITY -> Blocks.STONE_BRICK_WALL.defaultBlockState();
            case RealMap.FENCE_BOLLARD -> Blocks.ANDESITE_WALL.defaultBlockState();
            case RealMap.FENCE_GATE -> {
                boolean alongX = m.fence(x - 1, z) != 0 || m.fence(x + 1, z) != 0;
                yield Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceGateBlock.FACING,
                        alongX ? Direction.NORTH : Direction.EAST);
            }
            default -> Blocks.SPRUCE_FENCE.defaultBlockState();
        };
        if (kind == RealMap.FENCE_CITY && h > 1) {
            // a solid wall with a parapet on top
            for (int y = g + 1; y < g + h; y++) out.set(y, STONE_BRICKS);
            out.set(g + h, b);
            return;
        }
        for (int y = g + 1; y <= g + h; y++) out.set(y, b);
    }

    /** Blocks whose sides join their neighbours (fences, walls, bars, gates): Minecraft joins them once the chunk is done. */
    private static boolean joins(BlockState s) {
        net.minecraft.world.level.block.Block b = s.getBlock();
        return b instanceof net.minecraft.world.level.block.CrossCollisionBlock || b instanceof net.minecraft.world.level.block.WallBlock
                || b instanceof net.minecraft.world.level.block.FenceGateBlock;
    }

    private static final BlockState LANTERN = Blocks.LANTERN.defaultBlockState(), LAMP_POST = Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState(),
            BRIDGE_WALL = Blocks.STONE_BRICK_WALL.defaultBlockState(), BRIDGE_FENCE = Blocks.SPRUCE_FENCE.defaultBlockState(),
            STONE_BRICKS = Blocks.STONE_BRICKS.defaultBlockState(), PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState();

    /** Bridges and street lamps, on top of the ordinary column. */
    private void details(RealMap m, int x, int z, Sink out) {
        byte t = m.type(x, z);
        int g = ground(m, x, z);
        int deck = m.deckTop(x, z);
        byte fix = m.fix(x, z);
        if (deck == RealMap.NO_DECK) {
            if ((fix & RealMap.FIX_LAMP) != 0 && !blocked(t)) {
                for (int y = g + 1; y <= g + 3; y++) out.set(y, LAMP_POST);
                out.set(g + 4, LANTERN);
            }
            return;
        }
        boolean building = t == RealMap.WALL || t == RealMap.INSIDE || t == RealMap.DOOR || t == RealMap.PLOT;
        if (building) return;
        byte dt = m.deckType(x, z);
        boolean water = t == RealMap.WATER && settings.options().water();
        int under = water ? m.base(x, z) + 1 : g + 1; // the top of the water or ground below, in blocks
        if (deck <= 2 * under) {
            // the ends of a bridge: just the road surface on the ground
            if (water || t == RealMap.ROAD || t == RealMap.LINE || t == RealMap.SIDEWALK || t == RealMap.CROSSING
                    || t == RealMap.PATH || t == RealMap.PLAZA || t == RealMap.RAIL) return; // already paved
            out.set(g, switch (dt) {
                case RealMap.LINE -> LINE;
                case RealMap.SIDEWALK -> SIDEWALK;
                case RealMap.PATH -> PATH;
                case RealMap.PLAZA, RealMap.RAIL -> GRAVEL;
                default -> ROAD;
            });
            if (dt == RealMap.RAIL) out.set(g + 1, rail(m, x, z));
            return;
        }
        boolean slab = (deck & 1) == 1;
        int y = slab ? (deck - 1) / 2 : deck / 2 - 1; // the block the surface is on
        BlockState full = switch (dt) {
            case RealMap.LINE -> LINE;
            case RealMap.SIDEWALK -> SIDEWALK;
            case RealMap.PATH -> PLANKS;
            case RealMap.PLAZA, RealMap.RAIL -> STONE_BRICKS;
            default -> Blocks.POLISHED_ANDESITE.defaultBlockState();
        };
        BlockState half = switch (dt) {
            case RealMap.SIDEWALK -> Blocks.SMOOTH_STONE_SLAB.defaultBlockState();
            case RealMap.PATH -> Blocks.SPRUCE_SLAB.defaultBlockState();
            case RealMap.PLAZA, RealMap.RAIL -> Blocks.STONE_BRICK_SLAB.defaultBlockState();
            default -> Blocks.POLISHED_ANDESITE_SLAB.defaultBlockState();
        };
        boolean wood = dt == RealMap.PATH;
        out.set(y, slab ? half : full);
        if (y - 1 > under - 1) out.set(y - 1, wood ? PLANKS : STONE_BRICKS);
        for (int a = y + 1; a <= y + 4; a++) out.set(a, AIR);
        boolean edge = false;
        int[][] nb = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int[] o : nb) if (m.deckTop(x + o[0], z + o[1]) == RealMap.NO_DECK) edge = true;
        boolean high = deck >= 2 * under + 3;
        if (edge && high) {
            BlockState rail = wood ? BRIDGE_FENCE : BRIDGE_WALL;
            out.set(y + 1, rail);
            if ((fix & RealMap.FIX_LAMP) != 0) {
                out.set(y + 2, rail);
                out.set(y + 3, LANTERN);
            }
            boolean onRoad = t == RealMap.ROAD || t == RealMap.LINE || t == RealMap.CROSSING || t == RealMap.RAIL
                    || t == RealMap.SIDEWALK || t == RealMap.PATH;
            if ((fix & RealMap.FIX_PIER) != 0 && !onRoad) {
                // a pier down to the river bed or the ground
                int bottom = water ? m.base(x, z) - 3 : g;
                for (int a = y - 2; a >= bottom; a--) out.set(a, wood ? Blocks.SPRUCE_LOG.defaultBlockState() : STONE_BRICKS);
            }
        } else if (dt == RealMap.RAIL) {
            out.set(y + 1, rail(m, x, z));
        }
    }

    private static BlockState rail(RealMap m, int x, int z) {
        return Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, m.dir(x, z) == RealMap.E ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH);
    }

    private void baseColumn(RealMap m, int x, int z, Sink out) {
        RealSettings.Options o = settings.options();
        int g = ground(m, x, z);
        out.set(MIN_Y, BEDROCK);
        boolean out_ = outside(m, x, z);
        byte t = out_ ? RealMap.NONE : m.type(x, z);

        // ocean around the town
        if (out_ && m != null && o.outside() == RealSettings.Options.OUT_OCEAN) {
            int sea = o.groundY();
            int bed = Math.min(g, sea) - 8;
            for (int y = MIN_Y + 1; y < bed; y++) out.set(y, y < 0 ? DEEPSLATE : STONE);
            out.set(bed, SAND);
            for (int y = bed + 1; y <= sea; y++) out.set(y, WATER);
            return;
        }

        if (t == RealMap.WATER && o.water()) {
            int level = m.base(x, z), bed = level - 3;
            for (int y = MIN_Y + 1; y < bed; y++) out.set(y, y < 0 ? DEEPSLATE : STONE);
            out.set(bed, (hash(x, z) & 3) == 0 ? CLAY : SAND);
            for (int y = bed + 1; y <= level; y++) out.set(y, WATER);
            return;
        }

        // a plot for a catalog build: flat ground at the building's floor height
        if (t == RealMap.PLOT) g = m.base(x, z);
        boolean building = (t == RealMap.WALL || t == RealMap.INSIDE || t == RealMap.DOOR) && o.buildings() != RealSettings.Options.NONE;
        int base = building ? m.base(x, z) : g;
        int top = Math.max(g, base);
        for (int y = MIN_Y + 1; y <= top - 4; y++) out.set(y, y < 0 ? DEEPSLATE : STONE);
        for (int y = Math.max(MIN_Y + 1, top - 3); y < g; y++) out.set(y, DIRT);

        BlockState surface = switch (t) {
            case RealMap.ROAD -> ROAD;
            case RealMap.LINE -> LINE;
            case RealMap.SIDEWALK -> SIDEWALK;
            case RealMap.PATH -> PATH;
            case RealMap.PLAZA -> PLAZA;
            case RealMap.SAND -> SAND;
            case RealMap.RAIL -> GRAVEL;
            case RealMap.CROSSING, RealMap.PITCH_LINE -> Blocks.WHITE_CONCRETE.defaultBlockState();
            default -> GRASS;
        };
        out.set(g, surface);
        boolean covered = !out_ && m != null && o.landCover() && landCover(m, x, z, t, g, out);

        if (covered) {
            // the land cover chose the ground and plants
        } else if (t == RealMap.RAIL && o.rail()) {
            RailShape shape = m.dir(x, z) == RealMap.E ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
            out.set(g + 1, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, shape));
        } else if (!building && surface == GRASS) {
            long h = hash(x, z);
            if ((t == RealMap.PARK || t == RealMap.FIELD || t == RealMap.NONE) && Math.floorMod(h >>> 20, 9) == 0)
                out.set(g + 1, TALL_GRASS);
            if (t == RealMap.PARK && Math.floorMod(h >>> 24, 37) == 0)
                out.set(g + 1, (h & 1) == 0 ? Blocks.DANDELION.defaultBlockState() : Blocks.POPPY.defaultBlockState());
        }

        if (building) building(m, x, z, t, g, base, out);

        // trees: a trunk here, or leaves from a tree next door
        if (!building) for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                int tx = x + dx, tz = z + dz, th = tree(m, tx, tz);
                if (th == 0) continue;
                long h = hash(tx, tz);
                int ty = ground(m, tx, tz), kind = kind(m, tx, tz, h);
                if (dx == 0 && dz == 0) {
                    for (int y = ty + 1; y <= ty + th; y++) out.set(y, log(kind));
                    out.set(ty + th + 1, leaves(kind));
                    continue;
                }
                int d = Math.max(Math.abs(dx), Math.abs(dz));
                boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                for (int y = ty + th - 2; y <= ty + th + 1; y++) {
                    int layer = y - (ty + th);
                    if (layer >= 0 && d > 1) continue;
                    if (layer == 1 && (Math.abs(dx) + Math.abs(dz) > 1)) continue;
                    if (corner && ((h >>> (dx + 3 + (dz + 3) * 5)) & 1) == 0) continue;
                    if (y > top) out.set(y, leaves(kind));
                }
            }
    }

    private void building(RealMap m, int x, int z, byte t, int g, int base, Sink out) {
        RealSettings.Options o = settings.options();
        Block[] mat = MATS[Math.floorMod(m.mat(x, z), MATS.length)];
        int wc = m.wallColour(x, z), rc = m.roofColour(x, z);
        if (wc > 0 || rc > 0) {
            mat = mat.clone();
            if (wc > 0) mat[0] = RealStyle.WALLS[(wc - 1) % RealStyle.WALLS.length];
            if (rc > 0) {
                Block[] r = RealStyle.ROOFS[(rc - 1) % RealStyle.ROOFS.length];
                mat[1] = r[0]; mat[2] = r[1]; mat[3] = r[2];
            }
        }
        BlockState wall = mat[0].defaultBlockState(), floor = mat[4].defaultBlockState(), found = mat[5].defaultBlockState();
        int style = o.buildings();
        // foundation up to the floor where the ground slopes away
        for (int y = g; y < base; y++) out.set(y, found);

        if (style == RealSettings.Options.FLAT_OUTLINE) {
            if (t != RealMap.INSIDE) out.set(base, wall);
            return;
        }
        if (style == RealSettings.Options.FLAT_MAP) {
            out.set(base, t == RealMap.INSIDE ? floor : wall);
            return;
        }

        int h = m.height(x, z);
        int lift = m.lift(x, z);
        if (lift > 0 && lift < h) {
            // a part that starts up in the air (an overhang or walkway): open ground underneath
            out.set(base, SIDEWALK);
            for (int y = base + 1; y < base + lift; y++) out.set(y, AIR);
            base += lift;
            h -= lift;
            out.set(base, t == RealMap.INSIDE ? floor : found);
        } else {
            out.set(base, t == RealMap.INSIDE ? floor : found);
            // clear the ground out of the inside if the building is set into a slope
            for (int y = base + 1; y <= g; y++) out.set(y, AIR);
        }
        boolean wallCol = t == RealMap.WALL || t == RealMap.DOOR;
        for (int y = base + 1; y <= base + h; y++) {
            int level = (y - base) % 4;
            if (wallCol) {
                if (t == RealMap.DOOR && o.doors() && y <= base + 2) { out.set(y, AIR); continue; }
                boolean window = o.windows() && h >= 3 && (level == 2 || level == 3) && y < base + h
                        && Math.floorMod(x + z, 3) != 0;
                out.set(y, window ? GLASS : wall);
            } else if (o.floors() && level == 0 && y < base + h) {
                out.set(y, floor);
            } else {
                out.set(y, AIR);
            }
        }
        // ceiling / flat roof
        int roofY = base + h;
        if (style == RealSettings.Options.LOW || m.dir(x, z) == RealMap.FLAT && m.rise(x, z) == 0) {
            out.set(roofY, wallCol ? wall : mat[2].defaultBlockState());
            if (wallCol) out.set(roofY + 1, mat[3].defaultBlockState());
            return;
        }
        out.set(roofY, mat[2].defaultBlockState());
        int rise = m.rise(x, z);
        byte d = m.dir(x, z);
        boolean gableEnd = (d & RealMap.GABLE) != 0;
        d = (byte) (d & 7);
        if (gableEnd && wallCol) out.set(roofY, wall);
        for (int y = roofY + 1; y <= roofY + rise; y++) out.set(y, gableEnd && wallCol ? wall : mat[2].defaultBlockState());
        if (d == RealMap.FLAT) out.set(roofY + rise + 1, mat[3].defaultBlockState());
        else out.set(roofY + rise + 1, mat[1].defaultBlockState().setValue(StairBlock.FACING, DIRS[d]));
    }

    // ------------------------------------------------------------------ ChunkGenerator

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk) {
        RealMap m = map;
        RealExplore ex = explore;
        if (m != null && ex != null) {
            // past the edge of what's loaded: wait for that bit of map to download, then build the chunk from it
            int t = RealSettings.Options.TILE;
            int tx = Math.floorDiv(chunk.getPos().getMinBlockX(), t), tz = Math.floorDiv(chunk.getPos().getMinBlockZ(), t);
            if (!m.hasTile(tx, tz)) {
                CompletableFuture<Void> ready = ex.tile(tx, tz);
                if (!ready.isDone())
                    return ready.handle((v, err) -> null).thenApplyAsync(v -> fill(m, chunk), net.minecraft.Util.backgroundExecutor());
            }
        }
        return CompletableFuture.completedFuture(fill(m, chunk));
    }

    private ChunkAccess fill(RealMap m, ChunkAccess chunk) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int cx = chunk.getPos().getMinBlockX(), cz = chunk.getPos().getMinBlockZ();
        int lo = Math.max(MIN_Y, chunk.getMinBuildHeight()), hi = chunk.getMaxBuildHeight();
        for (int lx = 0; lx < 16; lx++)
            for (int lz = 0; lz < 16; lz++) {
                int x = cx + lx, z = cz + lz;
                column(m, x, z, (y, s) -> {
                    if (y < lo || y >= hi) return;
                    chunk.setBlockState(pos.set(x, y, z), s, false);
                    if (joins(s)) chunk.markPosForPostprocessing(pos);
                });
            }
        Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
        return chunk;
    }

    BlockState[] states(int x, int z) {
        BlockState[] col = new BlockState[DEPTH];
        Arrays.fill(col, AIR);
        column(map, x, z, (y, s) -> {
            if (y >= MIN_Y && y < MIN_Y + DEPTH) col[y - MIN_Y] = s;
        });
        return col;
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        BlockState[] col = states(x, z);
        for (int i = col.length - 1; i >= 0; i--)
            if (type.isOpaque().test(col[i])) return MIN_Y + i + 1;
        return level.getMinBuildHeight();
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        return new NoiseColumn(MIN_Y, states(x, z));
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        RealMap m = map;
        info.add("Real Place: " + (m == null ? "not loaded" : settings.location().place()));
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes, StructureManager structures,
                             ChunkAccess chunk, GenerationStep.Carving step) {
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        // no random lakes, flowers or trees on the roads - the map supplies the plants
    }

    @Override
    public void createStructures(net.minecraft.core.RegistryAccess access, net.minecraft.world.level.chunk.ChunkGeneratorStructureState state,
                                 StructureManager structures, ChunkAccess chunk,
                                 net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates) {
        // no villages or temples in the middle of town
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {
    }

    @Override
    public int getGenDepth() {
        return DEPTH;
    }

    @Override
    public int getSeaLevel() {
        return settings.options().groundY() - 1;
    }

    @Override
    public int getMinY() {
        return MIN_Y;
    }

    @Override
    public int getSpawnHeight(LevelHeightAccessor level) {
        return settings.options().groundY() + 1;
    }
}

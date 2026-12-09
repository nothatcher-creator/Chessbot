package com.simbuild.build;

import com.simbuild.api.SimBuildApi.Request;
import com.simbuild.build.Palette.*;
import com.simbuild.build.Plans.Box;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.*;

/** Roads, landscaping, signs and big block letters. */
public final class Outdoors {
    private Outdoors() {}

    private static long hash(int x, int z, int salt) {
        long h = (x * 73856093L) ^ (z * 19349663L) ^ (salt * 83492791L);
        h ^= h >>> 17;
        h *= 0x9E3779B97F4A7C15L;
        return h ^ (h >>> 29);
    }

    private static int roll(int x, int z, int salt) {
        return (int) Math.floorMod(hash(x, z, salt), 100);
    }

    // ------------------------------------------------------------------ roads

    /** A straight road along the drag, centred on it, with lines, kerbs/sidewalks and street lamps. */
    public static String road(Edit e, BlockPos a, BlockPos b, BuildSettings s) {
        b = Plans.fixDragEnd(Mode.WALL, a, b); // straight, like walls
        boolean alongX = Math.abs(b.getX() - a.getX()) >= Math.abs(b.getZ() - a.getZ());
        RoadMat m = s.road;
        int w = s.roadWidth | 1, half = w / 2;
        boolean walk = s.roadSidewalk && m.sidewalk != null;
        int y = a.getY();
        int lo = alongX ? Math.min(a.getX(), b.getX()) : Math.min(a.getZ(), b.getZ());
        int hi = alongX ? Math.max(a.getX(), b.getX()) : Math.max(a.getZ(), b.getZ());
        int across = alongX ? a.getZ() : a.getX();
        for (int t = lo; t <= hi; t++) {
            int idx = t - lo;
            for (int o = -half - (walk ? 1 : 0); o <= half + (walk ? 1 : 0); o++) {
                BlockPos p = alongX ? new BlockPos(t, y, across + o) : new BlockPos(across + o, y, t);
                boolean sidewalk = Math.abs(o) > half;
                Block top;
                if (sidewalk) top = m.sidewalk;
                else if (s.roadLines && m.line != null && o == 0 && w >= 3 && idx % 4 < 2) top = m.line;
                else if (s.roadLines && m.edge != null && Math.abs(o) == half && w >= 5) top = m.edge;
                else top = m.surface;
                e.set(p, top.defaultBlockState());
                if (!Plans.solid(e.peek(p.below()))) e.set(p.below(), Blocks.DIRT.defaultBlockState());
                // clear plants/snow above the road
                for (int h = 1; h <= 3; h++) {
                    BlockState up = e.peek(p.above(h));
                    if (!up.isAir() && (up.canBeReplaced() || !Plans.solid(up) || h == 1)) e.set(p.above(h), Blocks.AIR.defaultBlockState());
                }
                if (sidewalk && m.curb != null) {
                    e.set(p.above(), m.curb.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM));
                    if (s.roadLamps && idx % 8 == 4 && o > 0) lamp(e, p.above(), alongX, o > 0);
                }
            }
            if (!walk && s.roadLamps && idx % 8 == 4) {
                BlockPos side = alongX ? new BlockPos(t, y + 1, across + half + 1) : new BlockPos(across + half + 1, y + 1, t);
                if (e.peek(side).canBeReplaced()) lamp(e, side, alongX, true);
            }
        }
        return null;
    }

    /** A street lamp: a 4-high post with an arm reaching over the road and a hanging lantern. */
    private static void lamp(Edit e, BlockPos base, boolean alongX, boolean positiveSide) {
        BlockState post = Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState();
        for (int h = 0; h < 4; h++) e.set(base.above(h), post);
        Direction toRoad = alongX ? (positiveSide ? Direction.NORTH : Direction.SOUTH) : (positiveSide ? Direction.WEST : Direction.EAST);
        BlockPos arm = base.above(3).relative(toRoad);
        if (e.peek(arm).canBeReplaced()) {
            e.set(arm, Blocks.DARK_OAK_FENCE.defaultBlockState());
            if (e.peek(arm.below()).canBeReplaced()) e.set(arm.below(), Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
        }
    }

    // ------------------------------------------------------------------ landscaping

    private static final Block[] FLOWERS = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.OXEYE_DAISY, Blocks.ALLIUM,
            Blocks.AZURE_BLUET, Blocks.RED_TULIP, Blocks.PINK_TULIP, Blocks.WHITE_TULIP, Blocks.LILY_OF_THE_VALLEY, Blocks.BLUE_ORCHID};

    /** Highest solid block in this column near {@code y}, or null. */
    private static BlockPos surface(Edit e, int x, int y, int z) {
        for (int yy = y + 6; yy >= y - 6; yy--) {
            BlockPos p = new BlockPos(x, yy, z);
            if (Plans.solid(e.peek(p))) return p;
        }
        return null;
    }

    public static String land(Edit e, BlockPos a, BlockPos b, BuildSettings s) {
        Box box = Box.of(a, Plans.fixDragEnd(Mode.FLOOR, a, b));
        int y = a.getY();
        switch (s.land) {
            case FLATTEN -> {
                for (int x = box.x0(); x <= box.x1(); x++)
                    for (int z = box.z0(); z <= box.z1(); z++) {
                        for (int h = 1; h <= 24; h++) {
                            BlockPos p = new BlockPos(x, y + h, z);
                            if (!e.peek(p).isAir()) e.set(p, Blocks.AIR.defaultBlockState());
                        }
                        e.set(new BlockPos(x, y, z), Blocks.GRASS_BLOCK.defaultBlockState());
                        for (int h = 1; h <= 8; h++) {
                            BlockPos p = new BlockPos(x, y - h, z);
                            if (Plans.solid(e.peek(p))) break;
                            e.set(p, Blocks.DIRT.defaultBlockState());
                        }
                    }
            }
            case GARDEN, CLEAR, PATH -> {
                for (int x = box.x0(); x <= box.x1(); x++)
                    for (int z = box.z0(); z <= box.z1(); z++) {
                        BlockPos g = surface(e, x, y, z);
                        if (g == null) continue;
                        BlockPos above = g.above();
                        if (s.land == LandAction.CLEAR) {
                            for (int h = 0; h < 3; h++) {
                                BlockState st = e.peek(above.above(h));
                                if (!st.isAir() && st.canBeReplaced()) e.set(above.above(h), Blocks.AIR.defaultBlockState());
                            }
                            continue;
                        }
                        if (!e.peek(above).isAir()) continue;
                        if (s.land == LandAction.PATH) {
                            if ((x + z) % 2 == 0 && roll(x, z, 3) < 70) e.set(g, Blocks.COBBLESTONE.defaultBlockState());
                            else e.set(g, Blocks.GRASS_BLOCK.defaultBlockState());
                            continue;
                        }
                        e.set(g, Blocks.GRASS_BLOCK.defaultBlockState());
                        int r = roll(x, z, 1);
                        if (r < 14) e.set(above, FLOWERS[(int) Math.floorMod(hash(x, z, 2), FLOWERS.length)].defaultBlockState());
                        else if (r < 45) e.set(above, Blocks.SHORT_GRASS.defaultBlockState());
                        else if (r < 50) {
                            e.set(above, Blocks.TALL_GRASS.defaultBlockState());
                            e.set(above.above(), Blocks.TALL_GRASS.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,
                                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
                        }
                    }
            }
            case TREES -> {
                for (int x = box.x0(); x <= box.x1(); x++)
                    for (int z = box.z0(); z <= box.z1(); z++) {
                        if (Math.floorMod(x, 5) != 0 || Math.floorMod(z, 5) != 0) continue;
                        int jx = x + (int) Math.floorMod(hash(x, z, 4), 3) - 1, jz = z + (int) Math.floorMod(hash(x, z, 5), 3) - 1;
                        BlockPos g = surface(e, jx, y, jz);
                        if (g != null && e.peek(g.above()).isAir()) tree(e, g.above(), s.furnWood, 4 + roll(jx, jz, 6) % 3);
                    }
            }
            case POND -> {
                double cx = (box.x0() + box.x1()) / 2.0, cz = (box.z0() + box.z1()) / 2.0;
                double rx = Math.max(1, box.sx() / 2.0), rz = Math.max(1, box.sz() / 2.0);
                for (int x = box.x0(); x <= box.x1(); x++)
                    for (int z = box.z0(); z <= box.z1(); z++) {
                        double d = Math.pow((x - cx) / rx, 2) + Math.pow((z - cz) / rz, 2);
                        if (d > 1.05) continue;
                        BlockPos top = new BlockPos(x, y, z);
                        for (int h = 1; h <= 3; h++) if (!e.peek(top.above(h)).isAir()) e.set(top.above(h), Blocks.AIR.defaultBlockState());
                        if (d > 0.7) {
                            e.set(top, Blocks.SAND.defaultBlockState());
                            continue;
                        }
                        int depth = d < 0.3 ? 2 : 1;
                        for (int h = 0; h < depth; h++) e.set(top.below(h), Blocks.WATER.defaultBlockState());
                        e.set(top.below(depth), Blocks.CLAY.defaultBlockState());
                        if (roll(x, z, 7) < 10) e.set(top.above(), Blocks.LILY_PAD.defaultBlockState());
                    }
            }
        }
        return null;
    }

    /** A simple round tree (leaves are persistent so they never decay). */
    private static void tree(Edit e, BlockPos base, FurnWood wood, int height) {
        Block log = Blocksmith.block(wood.log);
        Block leaves = Blocksmith.block(wood.id + "_leaves");
        if (leaves == null) leaves = wood == FurnWood.WARPED ? Blocks.WARPED_WART_BLOCK : Blocks.NETHER_WART_BLOCK;
        if (log == null) log = Blocks.OAK_LOG;
        BlockState leaf = leaves.defaultBlockState();
        if (leaf.hasProperty(BlockStateProperties.PERSISTENT)) leaf = leaf.setValue(BlockStateProperties.PERSISTENT, true);
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int dy = -1; dy <= 2; dy++) {
                    int r = dx * dx + dz * dz + dy * dy;
                    if (r > (dy >= 1 ? 3 : 6)) continue;
                    BlockPos p = base.above(height - 1 + dy).offset(dx, 0, dz);
                    if (e.peek(p).canBeReplaced()) e.set(p, leaf);
                }
        for (int h = 0; h < height; h++) e.set(base.above(h), log.defaultBlockState());
    }

    // ------------------------------------------------------------------ signs

    private static String[] lines(String text, int max) {
        String[] raw = text.split("\\|", -1);
        String[] out = new String[max];
        for (int i = 0; i < max; i++) {
            String l = i < raw.length ? raw[i] : "";
            out[i] = l.length() > 15 ? l.substring(0, 15) : l;
        }
        return out;
    }

    /** Block entity data for a sign with this text on both sides. */
    private static CompoundTag signNbt(String text, BuildSettings s) {
        CompoundTag side = new CompoundTag();
        ListTag msgs = new ListTag();
        for (String l : lines(text, 4)) msgs.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(l), com.simbuild.Regs.get())));
        side.put("messages", msgs);
        side.putString("color", s.fabric.dye.getName());
        side.putBoolean("has_glowing_text", s.signGlow);
        CompoundTag tag = new CompoundTag();
        tag.put("front_text", side);
        tag.put("back_text", side.copy());
        tag.putBoolean("is_waxed", true);
        return tag;
    }

    private static int rotation16(Direction facesToward) {
        return switch (facesToward) {
            case SOUTH -> 0;
            case WEST -> 4;
            case NORTH -> 8;
            default -> 12;
        };
    }

    public static String sign(Edit e, Request req) {
        BuildSettings s = req.settings();
        String text = req.extra().isBlank() ? s.signText : req.extra();
        Direction side = req.side();
        Direction toward = req.facing().getAxis().isHorizontal() ? req.facing().getOpposite() : Direction.SOUTH;
        String wood = s.furnWood.id;
        switch (s.sign) {
            case WALL -> {
                if (!side.getAxis().isHorizontal()) return "Click the side of a wall for a wall sign.";
                Block b = Blocksmith.block(wood + "_wall_sign");
                BlockPos p = req.a().relative(side);
                if (b == null || !e.peek(p).canBeReplaced()) return "No room for a sign there.";
                e.setExact(p, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, side), signNbt(text, s));
            }
            case STANDING -> {
                if (side != Direction.UP) return "Click the ground for a post sign.";
                Block b = Blocksmith.block(wood + "_sign");
                BlockPos p = req.a().above();
                if (b == null || !e.peek(p).canBeReplaced()) return "No room for a sign there.";
                e.setExact(p, b.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, rotation16(toward)), signNbt(text, s));
            }
            case HANGING -> {
                if (side != Direction.DOWN) return "Click a ceiling for a hanging sign.";
                Block b = Blocksmith.block(wood + "_hanging_sign");
                BlockPos p = req.a().below();
                if (b == null || !e.peek(p).canBeReplaced()) return "No room for a sign there.";
                e.setExact(p, b.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, rotation16(toward)), signNbt(text, s));
            }
            case LETTERS -> {
                return letters(e, req.a(), side, req.facing(), text, s);
            }
        }
        return null;
    }

    /** 3x5 pixel font for the Big Letters sign. */
    private static final Map<Character, String[]> FONT = new HashMap<>();
    static {
        String[][] g = {
                {"A", "###", "#.#", "###", "#.#", "#.#"}, {"B", "##.", "#.#", "##.", "#.#", "##."}, {"C", "###", "#..", "#..", "#..", "###"},
                {"D", "##.", "#.#", "#.#", "#.#", "##."}, {"E", "###", "#..", "##.", "#..", "###"}, {"F", "###", "#..", "##.", "#..", "#.."},
                {"G", "###", "#..", "#.#", "#.#", "###"}, {"H", "#.#", "#.#", "###", "#.#", "#.#"}, {"I", "###", ".#.", ".#.", ".#.", "###"},
                {"J", "..#", "..#", "..#", "#.#", "###"}, {"K", "#.#", "#.#", "##.", "#.#", "#.#"}, {"L", "#..", "#..", "#..", "#..", "###"},
                {"M", "#.#", "###", "###", "#.#", "#.#"}, {"N", "##.", "#.#", "#.#", "#.#", "#.#"}, {"O", "###", "#.#", "#.#", "#.#", "###"},
                {"P", "###", "#.#", "###", "#..", "#.."}, {"Q", "###", "#.#", "#.#", "###", "..#"}, {"R", "###", "#.#", "##.", "#.#", "#.#"},
                {"S", "###", "#..", "###", "..#", "###"}, {"T", "###", ".#.", ".#.", ".#.", ".#."}, {"U", "#.#", "#.#", "#.#", "#.#", "###"},
                {"V", "#.#", "#.#", "#.#", "#.#", ".#."}, {"W", "#.#", "#.#", "###", "###", "#.#"}, {"X", "#.#", "#.#", ".#.", "#.#", "#.#"},
                {"Y", "#.#", "#.#", ".#.", ".#.", ".#."}, {"Z", "###", "..#", ".#.", "#..", "###"},
                {"0", "###", "#.#", "#.#", "#.#", "###"}, {"1", ".#.", "##.", ".#.", ".#.", "###"}, {"2", "###", "..#", "###", "#..", "###"},
                {"3", "###", "..#", ".##", "..#", "###"}, {"4", "#.#", "#.#", "###", "..#", "..#"}, {"5", "###", "#..", "###", "..#", "###"},
                {"6", "###", "#..", "###", "#.#", "###"}, {"7", "###", "..#", ".#.", ".#.", ".#."}, {"8", "###", "#.#", "###", "#.#", "###"},
                {"9", "###", "#.#", "###", "..#", "###"}, {"!", ".#.", ".#.", ".#.", "...", ".#."}, {"?", "###", "..#", ".##", "...", ".#."},
                {".", "...", "...", "...", "...", ".#."}, {"-", "...", "...", "###", "...", "..."}, {":", "...", ".#.", "...", ".#.", "..."},
                {"+", "...", ".#.", "###", ".#.", "..."}, {"'", ".#.", ".#.", "...", "...", "..."}, {"&", ".#.", "#.#", ".#.", "#.#", ".##"},
                {"<", "..#", ".#.", "#..", ".#.", "..#"}, {">", "#..", ".#.", "..#", ".#.", "#.."}, {"*", "#.#", ".#.", "###", ".#.", "#.#"},
                {"/", "..#", "..#", ".#.", "#..", "#.."}, {" ", "...", "...", "...", "...", "..."},
        };
        for (String[] r : g) FONT.put(r[0].charAt(0), Arrays.copyOfRange(r, 1, 6));
    }

    /** Text made of blocks: on a wall (clicked side) or lying on the ground, readable from where you stand. */
    private static String letters(Edit e, BlockPos clicked, Direction side, Direction facing, String text, BuildSettings s) {
        String t = text.replace('|', ' ').toUpperCase(Locale.ROOT);
        if (t.length() > 24) t = t.substring(0, 24);
        BlockState st = s.letters.block.defaultBlockState();
        Direction right, up;
        BlockPos start;
        int width = t.length() * 4 - 1;
        if (side.getAxis().isHorizontal()) {
            right = side.getCounterClockWise();
            up = Direction.UP;
            start = clicked.relative(side).relative(right, -width / 2).above(4);
        } else {
            Direction d = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
            right = d.getClockWise();
            up = d;
            start = clicked.relative(side).relative(right, -width / 2).relative(d, 4);
        }
        int col = 0;
        for (char c : t.toCharArray()) {
            String[] glyph = FONT.getOrDefault(c, FONT.get('?'));
            for (int row = 0; row < 5; row++)
                for (int k = 0; k < 3; k++) {
                    if (glyph[row].charAt(k) != '#') continue;
                    BlockPos p = start.relative(right, col + k).relative(up, -row);
                    if (e.peek(p).canBeReplaced()) e.set(p, st);
                }
            col += 4;
        }
        return null;
    }

    // ------------------------------------------------------------------ lights

    /** Hang lanterns from the ceiling of the room you clicked, every few blocks. */
    public static String lightRoom(Edit e, BlockPos clicked) {
        BlockPos start = Plans.solid(e.peek(clicked)) ? clicked.above() : clicked;
        if (!e.peek(start).isAir()) return "Click the floor of a room.";
        int y = start.getY();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>(List.of(start));
        seen.add(start);
        while (!q.isEmpty()) {
            BlockPos c = q.poll();
            if (seen.size() > 3000) return "That doesn't look like a closed room.";
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = c.relative(d);
                if (Math.abs(n.getX() - start.getX()) > 40 || Math.abs(n.getZ() - start.getZ()) > 40) return "That doesn't look like a closed room.";
                if (seen.contains(n) || Plans.solid(e.peek(n)) || Plans.isOpening(e.peek(n))) continue;
                seen.add(n);
                q.add(n);
            }
        }
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        for (BlockPos p : seen) { minX = Math.min(minX, p.getX()); minZ = Math.min(minZ, p.getZ()); }
        int placed = 0;
        for (BlockPos p : seen) {
            if (Math.floorMod(p.getX() - minX - 1, 4) != 0 || Math.floorMod(p.getZ() - minZ - 1, 4) != 0) continue;
            for (int h = 2; h <= 12; h++) {
                BlockPos c = p.above(h);
                if (Plans.solid(e.peek(c))) {
                    if (e.peek(c.below()).isAir()) {
                        e.set(c.below(), Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
                        placed++;
                    }
                    break;
                }
            }
        }
        return placed == 0 ? "No ceiling found to hang lights from." : null;
    }
}

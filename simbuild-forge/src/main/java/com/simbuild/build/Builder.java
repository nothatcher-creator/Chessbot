package com.simbuild.build;

import com.simbuild.api.SimBuildApi;
import com.simbuild.api.SimBuildApi.Request;
import com.simbuild.blueprint.BlueprintStore;
import com.simbuild.build.Palette.*;
import com.simbuild.build.Plans.Box;
import com.simbuild.build.Plans.Footprint;
import com.simbuild.furniture.BlockFurniture;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import com.simbuild.blueprint.BlueprintFurniture;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/** Turns a build request into blocks. Also used client-side (with a preview {@link Edit}) for ghost previews. */
public final class Builder {
    private Builder() {}

    private static final Logger LOG = LoggerFactory.getLogger("SimBuild");
    private static final int MAX_UNDO = 30;
    private static final Map<UUID, Deque<Edit>> UNDO = new HashMap<>();

    public static void handle(ServerPlayer player, Request req) {
        if (!checkPlayer(player, req.a(), req.b())) return;
        Edit edit = new Edit(player.serverLevel());
        edit.weathering = req.mode() == Mode.FURNITURE ? 0 : req.settings().weathering;
        String error = plan(edit, req, player);
        String what = req.mode() == Mode.FURNITURE && findFurniture(req.extra(), player) != null
                ? findFurniture(req.extra(), player).name : req.mode().label();
        commit(player, edit, error, what, soundBlock(req.mode(), req.settings()), req.a());
    }

    /** Shared checks for anything that changes the world. */
    public static boolean checkPlayer(ServerPlayer player, BlockPos a, BlockPos b) {
        if (!player.isCreative()) {
            fail(player, "SimBuild only works in Creative mode.");
            return false;
        }
        double max = 160 * 160;
        if (player.blockPosition().distSqr(a) > max || player.blockPosition().distSqr(b) > max) {
            fail(player, "That's too far away.");
            return false;
        }
        return true;
    }

    /** Apply an edit (or report its error), push it on the undo stack, play feedback. */
    public static void commit(ServerPlayer player, Edit edit, String error, String what, BlockState sound, BlockPos at) {
        if (error != null) {
            fail(player, error);
            return;
        }
        if (edit.tooBig()) {
            fail(player, "That build is too big.");
            return;
        }
        if (edit.isEmpty()) {
            fail(player, "Nothing to change there.");
            return;
        }
        try {
            edit.apply();
        } catch (RuntimeException e) {
            LOG.error("SimBuild build failed", e);
            fail(player, "Build failed: " + e.getMessage());
            edit.undo();
            return;
        }
        Deque<Edit> stack = UNDO.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>());
        stack.push(edit);
        while (stack.size() > MAX_UNDO) stack.removeLast();

        player.serverLevel().playSound(null, at, sound.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1f, 1f);
        // a little sparkle over what changed
        List<BlockPos> changed = new ArrayList<>(edit.changes().keySet());
        Random rnd = new Random();
        for (int i = 0; i < Math.min(40, changed.size()); i++) {
            BlockPos p = changed.get(rnd.nextInt(changed.size()));
            player.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX() + 0.5, p.getY() + 0.8, p.getZ() + 0.5, 1, 0.3, 0.3, 0.3, 0);
        }
        player.displayClientMessage(Component.literal(what + " (" + edit.size() + " blocks)").withStyle(ChatFormatting.GREEN), true);
    }

    /**
     * Plan a build into {@code edit}. {@code player} may be null for previews, in which case
     * the realistic (addon) builder isn't used.
     * @return an error for the player, or null.
     */
    public static String plan(Edit edit, Request req, ServerPlayer player) {
        Mode mode = req.mode();
        BuildSettings s = req.settings();
        BlockPos a = req.a(), b = req.b();
        SimBuildApi.DetailProvider detail = SimBuildApi.detail();
        if (mode == Mode.FURNITURE) return furniture(player, edit, req);
        if (mode == Mode.EDIT || mode == Mode.SAVE) return "Use the Edit/Save tools directly.";
        if (s.detailed && detail != null && detail.supports(mode)) {
            if (player == null) return "preview";
            return detail.build(player, edit, req);
        }
        return switch (mode) {
            case ROOM -> room(edit, a, b, s);
            case WALL -> wall(edit, a, b, s);
            case FLOOR -> floor(edit, a, b, s);
            case ROOF -> roof(edit, a, s);
            case WINDOW -> window(edit, a, req.side(), s);
            case DOOR -> door(edit, a, req.side(), s);
            default -> null;
        };
    }

    // ---------------------------------------------------------------- furniture

    /** Catalog furniture, or (server side) a saved build. */
    public static Furniture findFurniture(String id, ServerPlayer player) {
        if (player != null && id.startsWith(BlueprintStore.PREFIX)) return BlueprintStore.get(player.server).find(id);
        return FurnitureCatalog.byId(id);
    }

    /** Where furniture goes when you click a face, shared with the client preview. */
    public static BlockPos furnitureOrigin(BlockGetter level, Furniture f, BlockPos clicked, Direction side) {
        BlockPos o = clicked.relative(side);
        if (f.mount == Furniture.Mount.FLOOR && side.getAxis().isHorizontal()) {
            // clicked a wall: drop down to the floor in front of it
            for (int i = 0; i < 8 && !Plans.solid(level.getBlockState(o.below())); i++) o = o.below();
        }
        return o;
    }

    /** Null if the placement is fine, otherwise why not. */
    public static String furnitureProblem(Furniture f, Direction side) {
        return switch (f.mount) {
            case WALL -> side.getAxis().isHorizontal() ? null : "Click the side of a wall to hang this.";
            case CEILING -> side == Direction.DOWN ? null : "Click a ceiling to hang this.";
            case FLOOR -> side == Direction.DOWN ? "Click the floor to place this." : null;
        };
    }

    public static boolean blocked(BlockGetter level, List<BlockPos> cells) {
        for (BlockPos p : cells) if (!level.getBlockState(p).canBeReplaced()) return true;
        return false;
    }

    /** Which way a piece faces for this click. */
    public static Direction furnitureFacing(Furniture f, Request req) {
        Direction facing = f.mount == Furniture.Mount.WALL ? req.side().getOpposite() : req.facing();
        return facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
    }

    private static String furniture(ServerPlayer player, Edit e, Request req) {
        Furniture f = findFurniture(req.extra(), player);
        if (f == null) return "Unknown item - pick one in the catalog.";
        String problem = furnitureProblem(f, req.side());
        if (problem != null) return problem;
        Direction facing = furnitureFacing(f, req);
        boolean mirror = req.settings().mirror;
        BlockPos origin = furnitureOrigin(e.world(), f, req.a(), req.side());
        if (blocked(e.world(), f.cells(origin, facing, mirror))) return "Not enough room for the " + f.name + ".";
        if (f instanceof BlueprintFurniture bp) return bp.place(e, origin, facing, mirror);
        if (f.detailed()) {
            SimBuildApi.DetailProvider d = SimBuildApi.detail();
            if (d == null) return "This item needs the LittleTiles addon.";
            if (player == null) return "preview";
            return d.placeFurniture(player, e, f, origin, facing, req);
        }
        return ((BlockFurniture) f).place(e, origin, facing, req.settings());
    }

    // ---------------------------------------------------------------- undo

    public static void undo(ServerPlayer player) {
        Deque<Edit> stack = UNDO.get(player.getUUID());
        if (stack == null || stack.isEmpty()) {
            fail(player, "Nothing to undo.");
            return;
        }
        Edit e = stack.pop();
        if (e.level() != player.serverLevel()) {
            fail(player, "Last build was in another dimension.");
            stack.push(e);
            return;
        }
        e.undo();
        player.displayClientMessage(Component.literal("Undone (" + stack.size() + " left)").withStyle(ChatFormatting.YELLOW), true);
    }

    public static void forget(UUID id) {
        UNDO.remove(id);
    }

    public static void fail(ServerPlayer p, String msg) {
        p.displayClientMessage(Component.literal(msg).withStyle(ChatFormatting.RED), true);
    }

    public static BlockState soundBlock(Mode mode, BuildSettings s) {
        return switch (mode) {
            case ROOF -> s.roof.full.defaultBlockState();
            case WINDOW -> s.glass.block.defaultBlockState();
            case DOOR -> s.wood.door.defaultBlockState();
            case FLOOR -> s.floor.block.defaultBlockState();
            case FURNITURE, EDIT, SAVE -> Blocks.OAK_PLANKS.defaultBlockState();
            default -> s.wall.block.defaultBlockState();
        };
    }

    // ---------------------------------------------------------------- walls / rooms / floors

    /** Floor block at (x, z) for a floor covering the given area, following the chosen pattern. */
    public static BlockState floorAt(BuildSettings s, int x, int z, int x0, int z0, int x1, int z1) {
        return (s.floorPattern.second(x, z, x0, z0, x1, z1) ? s.floor2 : s.floor).block.defaultBlockState();
    }

    /**
     * The block for one wall cell. Corners get the trim, the bottom row can be a second material
     * (two-tone), and the top row can be a horizontal beam.
     * @param alongX which way this wall runs (for beam logs)
     */
    private static BlockState wallCell(BuildSettings s, boolean corner, int y, int y0, int y1, boolean alongX) {
        if (corner && s.trim.block != null) return s.trim.block.defaultBlockState();
        if (s.topBand && y == y1 && y1 > y0) {
            Block band = s.trim.block != null ? s.trim.block : s.wall2.block;
            BlockState st = band.defaultBlockState();
            if (st.hasProperty(BlockStateProperties.AXIS)) st = st.setValue(BlockStateProperties.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
            return st;
        }
        if (s.twoTone && y == y0 && y1 > y0) return s.wall2.block.defaultBlockState();
        return s.wall.block.defaultBlockState();
    }

    private static String room(Edit e, BlockPos a, BlockPos b, BuildSettings s) {
        int height = Plans.roomHeight(e.world(), a, s);
        boolean inside = Plans.insideHeight(e.world(), a) > 0;
        Box box = Plans.dragBox(Mode.ROOM, a, b, height);
        if (box.sx() < 2 || box.sz() < 2) return wall(e, a, b, s);
        for (int x = box.x0(); x <= box.x1(); x++) {
            for (int z = box.z0(); z <= box.z1(); z++) {
                boolean edgeX = x == box.x0() || x == box.x1();
                boolean edgeZ = z == box.z0() || z == box.z1();
                if (edgeX || edgeZ) {
                    for (int y = box.y0(); y <= box.y1(); y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        BlockState cur = e.peek(p);
                        // Rooms inside rooms: share the walls that are already there and never brick up doors/windows.
                        if (Plans.isOpening(cur) || (inside && Plans.solid(cur))) continue;
                        e.set(p, wallCell(s, edgeX && edgeZ, y, box.y0(), box.y1(), edgeZ));
                    }
                    if (!inside && s.foundation.block != null) e.set(new BlockPos(x, box.y0() - 1, z), s.foundation.block.defaultBlockState());
                } else {
                    // clear the inside so the room is usable, and lay the floor
                    for (int y = box.y0(); y <= box.y1(); y++) e.set(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                    if (s.autoFloor) e.set(new BlockPos(x, box.y0() - 1, z), floorAt(s, x, z, box.x0() + 1, box.z0() + 1, box.x1() - 1, box.z1() - 1));
                }
                if (s.ceiling) {
                    BlockPos c = new BlockPos(x, box.y1() + 1, z);
                    if (!(inside && Plans.solid(e.peek(c)))) e.set(c, floorAt(s, x, z, box.x0(), box.z0(), box.x1(), box.z1()));
                }
            }
        }
        return null;
    }

    private static String wall(Edit e, BlockPos a, BlockPos b, BuildSettings s) {
        boolean inside = Plans.insideHeight(e.world(), a) > 0;
        Box box = Plans.dragBox(Mode.WALL, a, b, Plans.roomHeight(e.world(), a, s));
        boolean alongX = box.sx() >= box.sz();
        for (int x = box.x0(); x <= box.x1(); x++) {
            for (int z = box.z0(); z <= box.z1(); z++) {
                boolean end = alongX ? (x == box.x0() || x == box.x1()) : (z == box.z0() || z == box.z1());
                for (int y = box.y0(); y <= box.y1(); y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState cur = e.peek(p);
                    if (Plans.isOpening(cur) || (inside && Plans.solid(cur))) continue;
                    e.set(p, wallCell(s, end, y, box.y0(), box.y1(), alongX));
                }
                if (!inside && s.foundation.block != null) e.set(new BlockPos(x, box.y0() - 1, z), s.foundation.block.defaultBlockState());
            }
        }
        return null;
    }

    private static String floor(Edit e, BlockPos a, BlockPos b, BuildSettings s) {
        Box box = Plans.dragBox(Mode.FLOOR, a, b, 1);
        for (int x = box.x0(); x <= box.x1(); x++)
            for (int z = box.z0(); z <= box.z1(); z++)
                e.set(new BlockPos(x, box.y0(), z), floorAt(s, x, z, box.x0(), box.z0(), box.x1(), box.z1()));
        return null;
    }

    // ---------------------------------------------------------------- roofs

    private static BlockState stair(RoofMat m, Direction facing) {
        return m.stairs.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                .setValue(BlockStateProperties.HALF, Half.BOTTOM);
    }

    private static BlockState slab(Block slab, SlabType type) {
        return slab.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, type);
    }

    private static String roof(Edit e, BlockPos clicked, BuildSettings s) {
        Footprint fp = Plans.detect(e.world(), clicked);
        if (fp == null) return "Click the wall of a closed building (max " + Plans.MAX_SPAN + " wide) to add a roof.";
        roofOn(e, fp, s);
        return null;
    }

    /** Build the chosen roof on a footprint (also used by the catalog preview). */
    public static void roofOn(Edit e, Footprint fp, BuildSettings s) {
        int o = s.overhang;
        int peakY = switch (s.roofStyle) {
            case GABLE -> gable(e, fp, s.roof, false, o);
            case SHED -> gable(e, fp, s.roof, true, o);
            case HIP -> hip(e, fp, s.roof, o);
            case FLAT -> flat(e, fp, s.roof, o);
        };
        if (s.chimney) chimney(e, fp, peakY);
    }

    /**
     * Gable / shed roof. Works in (u, v) space: u runs along the ridge, v across the slope.
     * The roof overhangs the walls by {@code o} blocks and the triangular gable ends are filled
     * with whatever the wall is made of, so it always closes up neatly. Returns the peak height.
     */
    private static int gable(Edit e, Footprint fp, RoofMat m, boolean shed, int o) {
        boolean ridgeAlongX = (fp.maxX() - fp.minX()) >= (fp.maxZ() - fp.minZ());
        int u0 = (ridgeAlongX ? fp.minX() : fp.minZ()) - o, u1 = (ridgeAlongX ? fp.maxX() : fp.maxZ()) + o;
        int v0 = (ridgeAlongX ? fp.minZ() : fp.minX()) - o, v1 = (ridgeAlongX ? fp.maxZ() : fp.maxX()) + o;
        int wu0 = ridgeAlongX ? fp.minX() : fp.minZ(), wu1 = ridgeAlongX ? fp.maxX() : fp.maxZ();
        int wv0 = ridgeAlongX ? fp.minZ() : fp.minX(), wv1 = ridgeAlongX ? fp.maxZ() : fp.maxX();
        Direction up = ridgeAlongX ? Direction.SOUTH : Direction.EAST;   // stairs on the v0 side climb toward +v
        Direction down = up.getOpposite();
        // eaves hang lower the further they stick out, so the roof always sits on the wall tops
        int base = fp.topY() - (o - 1);
        int peak = base;

        for (int v = v0; v <= v1; v++) {
            int rise = shed ? v - v0 : Math.min(v - v0, v1 - v);
            boolean isPeak = !shed && (v - v0) == (v1 - v);
            int y = base + rise;
            peak = Math.max(peak, y);
            BlockState st = isPeak ? slab(m.slab, SlabType.BOTTOM) : stair(m, shed || v - v0 < v1 - v ? up : down);
            for (int u = u0; u <= u1; u++) e.set(uv(ridgeAlongX, u, y, v), st);

            // gable ends: fill the triangle on the two end walls
            if (v >= wv0 && v <= wv1) {
                for (int u : new int[]{wu0, wu1}) {
                    BlockState fill = gableFill(e, uv(ridgeAlongX, u, fp.topY(), v));
                    for (int yy = fp.topY() + 1; yy < y; yy++) e.set(uv(ridgeAlongX, u, yy, v), fill);
                }
                // shed: the tall side wall needs filling up to the roof too
                if (shed && v == wv1) {
                    for (int u = wu0 + 1; u < wu1; u++) {
                        BlockState fill = gableFill(e, uv(ridgeAlongX, u, fp.topY(), v));
                        for (int yy = fp.topY() + 1; yy < y; yy++) e.set(uv(ridgeAlongX, u, yy, v), fill);
                    }
                }
            }
        }
        return peak;
    }

    private static BlockState gableFill(Edit e, BlockPos wallTop) {
        BlockState below = e.peek(wallTop);
        if (!Plans.solid(below) || below.hasProperty(BlockStateProperties.AXIS)) {
            // logs/pillars look odd stacked in a triangle; look one block along for the main wall block
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockState n = e.peek(wallTop.relative(d));
                if (Plans.solid(n) && !n.hasProperty(BlockStateProperties.AXIS) && !n.hasProperty(BlockStateProperties.HALF)) return n;
            }
            if (!Plans.solid(below)) return Blocks.OAK_PLANKS.defaultBlockState();
        }
        return below;
    }

    private static BlockPos uv(boolean alongX, int u, int y, int v) {
        return alongX ? new BlockPos(u, y, v) : new BlockPos(v, y, u);
    }

    private static int hip(Edit e, Footprint fp, RoofMat m, int o) {
        int x0 = fp.minX() - o, x1 = fp.maxX() + o, z0 = fp.minZ() - o, z1 = fp.maxZ() + o;
        int y = fp.topY() - (o - 1);
        for (; x0 <= x1 && z0 <= z1; y++, x0++, x1--, z0++, z1--) {
            if (x0 == x1 || z0 == z1) {
                for (int x = x0; x <= x1; x++)
                    for (int z = z0; z <= z1; z++) e.set(new BlockPos(x, y, z), slab(m.slab, SlabType.BOTTOM));
                return y;
            }
            for (int x = x0; x <= x1; x++) {
                e.set(new BlockPos(x, y, z0), stair(m, Direction.SOUTH));
                e.set(new BlockPos(x, y, z1), stair(m, Direction.NORTH));
            }
            for (int z = z0 + 1; z < z1; z++) {
                e.set(new BlockPos(x0, y, z), stair(m, Direction.EAST));
                e.set(new BlockPos(x1, y, z), stair(m, Direction.WEST));
            }
        }
        return y - 1;
    }

    private static int flat(Edit e, Footprint fp, RoofMat m, int o) {
        int y = fp.topY() + 1;
        for (int x = fp.minX() - o; x <= fp.maxX() + o; x++) {
            for (int z = fp.minZ() - o; z <= fp.maxZ() + o; z++) {
                boolean rim = x < fp.minX() || x > fp.maxX() || z < fp.minZ() || z > fp.maxZ();
                e.set(new BlockPos(x, y, z), rim ? slab(m.slab, SlabType.BOTTOM) : m.full.defaultBlockState());
            }
        }
        return y;
    }

    /** A brick chimney poking out of the roof near one end, with a smoking campfire on top. */
    private static void chimney(Edit e, Footprint fp, int peakY) {
        boolean alongX = (fp.maxX() - fp.minX()) >= (fp.maxZ() - fp.minZ());
        int x = alongX ? fp.maxX() - 1 : (fp.minX() + fp.maxX()) / 2 + 1;
        int z = alongX ? (fp.minZ() + fp.maxZ()) / 2 + 1 : fp.maxZ() - 1;
        int top = peakY + 2;
        for (int y = fp.topY() + 1; y <= top; y++) e.set(new BlockPos(x, y, z), Blocks.BRICKS.defaultBlockState());
        e.set(new BlockPos(x, top + 1, z), Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true)
                .setValue(BlockStateProperties.SIGNAL_FIRE, false));
    }

    // ---------------------------------------------------------------- windows & doors

    private static final Block[] POTS = {Blocks.POTTED_RED_TULIP, Blocks.POTTED_POPPY, Blocks.POTTED_BLUE_ORCHID, Blocks.POTTED_ALLIUM,
            Blocks.POTTED_AZURE_BLUET, Blocks.POTTED_OXEYE_DAISY, Blocks.POTTED_CORNFLOWER, Blocks.POTTED_LILY_OF_THE_VALLEY, Blocks.POTTED_PINK_TULIP};

    private static String window(Edit e, BlockPos wall, Direction side, BuildSettings s) {
        if (!side.getAxis().isHorizontal()) return "Click the side of a wall to place a window.";
        Box box = Plans.windowBox(wall, side, s.window.w, s.window.h, s.windowRaise);
        BlockState glass = s.glass.block.defaultBlockState();
        int placed = 0;
        for (int x = box.x0(); x <= box.x1(); x++)
            for (int y = box.y0(); y <= box.y1(); y++)
                for (int z = box.z0(); z <= box.z1(); z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (Plans.solid(e.peek(p))) { e.set(p, glass); placed++; }
                }
        if (placed == 0) return "Windows go into walls.";

        Direction along = side.getClockWise();
        BlockPos lowA = new BlockPos(box.x0(), box.y0(), box.z0()), lowB = new BlockPos(box.x1(), box.y0(), box.z1());
        // normalise so lowA is the "left" end in the along direction
        if (along.getAxisDirection() == Direction.AxisDirection.NEGATIVE) {
            BlockPos t = lowA; lowA = lowB; lowB = t;
        }
        if (s.frame.sill()) {
            BlockState sill = slab(s.wood.slab, SlabType.TOP);
            for (BlockPos p = lowA; ; p = p.relative(along)) {
                e.setIfFree(p.below().relative(side), sill);
                if (s.frame.flowers()) {
                    Block pot = POTS[(int) Math.floorMod(p.asLong() * 31 + 7, POTS.length)];
                    e.setIfFree(p.relative(side), pot.defaultBlockState());
                }
                if (p.equals(lowB)) break;
            }
        }
        if (s.frame.shutters()) {
            BlockState sh = s.wood.trapdoor.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, side)
                    .setValue(BlockStateProperties.OPEN, true)
                    .setValue(BlockStateProperties.HALF, Half.BOTTOM);
            for (int y = 0; y < s.window.h; y++) {
                e.setIfFree(lowA.relative(along.getOpposite()).relative(side).above(y), sh);
                e.setIfFree(lowB.relative(along).relative(side).above(y), sh);
            }
        }
        return null;
    }

    private static String door(Edit e, BlockPos wall, Direction side, BuildSettings s) {
        if (!side.getAxis().isHorizontal()) return "Click the side of a wall to place a door.";
        if (!Plans.solid(e.peek(wall))) return "Doors go into walls.";
        BlockPos base = Plans.doorBase(e.world(), wall);
        Direction facing = Plans.doorFacing(side);
        Direction grow = facing.getClockWise();
        DoorStyle style = s.door;

        if (style == DoorStyle.OPENING || style == DoorStyle.ARCH) {
            for (int k = 0; k < style.width(); k++)
                for (int y = 0; y < style.height(); y++)
                    e.set(base.relative(grow, k).above(y), Blocks.AIR.defaultBlockState());
        } else {
            placeDoor(e, base, facing, s.wood.door, DoorHingeSide.LEFT);
            if (style == DoorStyle.DOUBLE) placeDoor(e, base.relative(grow), facing, s.wood.door, DoorHingeSide.RIGHT);
        }
        doorExtras(e, base, side, grow, style, s);
        return null;
    }

    private static void doorExtras(Edit e, BlockPos base, Direction side, Direction grow, DoorStyle style, BuildSettings s) {
        DoorExtra x = s.doorExtra;
        int w = style.width(), h = style.height();
        if (x.lamps()) {
            BlockState torch = Blocks.WALL_TORCH.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, side);
            e.setIfFree(base.relative(grow, -1).relative(side).above(1), torch);
            e.setIfFree(base.relative(grow, w).relative(side).above(1), torch);
        }
        if (x.step()) {
            for (int k = 0; k < w; k++) e.setIfFree(base.relative(grow, k).relative(side), slab(s.wood.slab, SlabType.BOTTOM));
        }
        if (x.awning()) {
            BlockState aw = s.wood.trapdoor.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, side)
                    .setValue(BlockStateProperties.HALF, Half.TOP)
                    .setValue(BlockStateProperties.OPEN, false);
            for (int k = -1; k <= w; k++) e.setIfFree(base.relative(grow, k).relative(side).above(h), aw);
        }
    }

    private static void placeDoor(Edit e, BlockPos base, Direction facing, Block door, DoorHingeSide hinge) {
        BlockState st = door.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                .setValue(BlockStateProperties.DOOR_HINGE, hinge)
                .setValue(BlockStateProperties.OPEN, false);
        e.set(base, st.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
        e.set(base.above(), st.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        // doors need something to stand on
        if (!Plans.solid(e.peek(base.below()))) e.set(base.below(), Blocks.STONE_BRICKS.defaultBlockState());
    }

    // ---------------------------------------------------------------- catalog preview

    /** A small sample house built with these settings, for the catalog's 3D preview. */
    public static PreviewWorld sampleHouse(BuildSettings src) {
        BuildSettings s = src.copy();
        s.detailed = false;
        s.autoHeight = false;
        PreviewWorld w = new PreviewWorld();
        Edit room = new Edit(w);
        room.weathering = s.weathering;
        room(room, new BlockPos(0, 0, 0), new BlockPos(6, 0, 4), s);
        w.apply(room);
        int top = s.height - 1;
        Edit win = new Edit(w);
        win.weathering = 0;
        window(win, new BlockPos(3, Math.min(1, top), 0), Direction.NORTH, s);
        door(win, new BlockPos(3, 0, 4), Direction.SOUTH, s);
        w.apply(win);
        Edit roof = new Edit(w);
        roof.weathering = s.weathering;
        roofOn(roof, new Footprint(0, 0, 6, 4, s.ceiling ? top + 1 : top), s);
        w.apply(roof);
        return w;
    }
}

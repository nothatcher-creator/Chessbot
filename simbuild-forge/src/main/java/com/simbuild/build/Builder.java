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
    private static final Map<UUID, Deque<Edit>> REDO = new HashMap<>();

    public static void handle(ServerPlayer player, Request req) {
        if (req.mode() == Mode.TOWN) {
            Town.start(player, req);
            return;
        }
        if (!checkPlayer(player, req.a(), req.b())) return;
        Edit edit = new Edit(player.serverLevel());
        edit.weathering = switch (req.mode()) {
            case FURNITURE, ROAD, LAND, SIGN -> 0;
            default -> req.settings().weathering;
        };
        String error = plan(edit, req, player);
        String what = req.mode() == Mode.FURNITURE && findFurniture(req.extra(), player) != null
                ? findFurniture(req.extra(), player).name : req.mode().label();
        if (req.mode() == Mode.FURNITURE && req.settings().scatter > 0) what = "Scattered " + what;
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
        REDO.remove(player.getUUID());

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
            case STAIRS -> stairs(edit, req);
            case FENCE -> fence(edit, a, b, s);
            case HOUSE -> House.build(edit, req);
            case ROAD -> Outdoors.road(edit, a, b, s);
            case LAND -> Outdoors.land(edit, a, b, s);
            case SIGN -> Outdoors.sign(edit, req);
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
        // ceiling pieces taller than a block hang down from the ceiling
        if (f.mount == Furniture.Mount.CEILING && f.height() > 1) o = o.below(f.height() - 1);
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

    /**
     * Sims-style: furniture placed next to a wall turns its back to it (unless you've rotated it yourself).
     * Prefers the way you're facing, then the other directions.
     */
    public static Direction autoFace(BlockGetter world, Furniture f, BlockPos origin, Direction preferred, BuildSettings s) {
        if (!s.autoFace || s.rotation != 0 || f.mount != Furniture.Mount.FLOOR) return preferred;
        Direction[] order = {preferred, preferred.getClockWise(), preferred.getCounterClockWise(), preferred.getOpposite()};
        for (Direction d : order) {
            // the far edge of the piece has to touch the wall
            BlockPos back = Furniture.local(origin, d, 0, 0, f.depth());
            if (Plans.solid(world.getBlockState(back)) && Plans.solid(world.getBlockState(back.above()))) return d;
        }
        return preferred;
    }

    /** One piece dropped by the scatter brush. */
    public record Spot(Furniture furniture, BlockPos origin, Direction facing, boolean mirror) {}

    /** Pieces the scatter brush may mix in: same page (and theme), floor pieces not much bigger than the one picked. */
    private static List<Furniture> scatterPool(Furniture f, BuildSettings s) {
        if (!s.scatterMix || f.category == Furniture.Category.SAVED) return List.of(f);
        int max = Math.max(3, Math.max(f.width(), f.depth()));
        List<Furniture> pool = new ArrayList<>();
        for (Furniture o : FurnitureCatalog.list(f.category, f.detailed()))
            if (o.group.equals(f.group) && o.mount == Furniture.Mount.FLOOR && o.width() <= max && o.depth() <= max) pool.add(o);
        pool.sort(Comparator.comparing(o -> o.id));
        return pool.isEmpty() ? List.of(f) : pool;
    }

    /**
     * Where the scatter brush drops its pieces around a click: random spots on the ground nearby, each turned
     * (and mirrored) at random. Seeded, so the client's preview and the server's build come out the same.
     */
    public static List<Spot> scatterSpots(BlockGetter world, Furniture f, BlockPos clicked, Direction side, BuildSettings s) {
        int n = BuildSettings.SCATTER_COUNTS[s.scatter], rad = BuildSettings.SCATTER_RADII[s.scatterRadius];
        List<Furniture> pool = scatterPool(f, s);
        Random r = new Random(s.scatterSeed * 0x9E3779B97F4A7C15L ^ clicked.asLong());
        BlockPos centre = furnitureOrigin(world, f, clicked, side);
        List<Spot> out = new ArrayList<>();
        Set<BlockPos> used = new HashSet<>();
        for (int tries = 0; out.size() < n && tries < n * 10; tries++) {
            Furniture p = pool.get(r.nextInt(pool.size()));
            double ang = r.nextDouble() * Math.PI * 2, dist = Math.sqrt(r.nextDouble()) * rad;
            int x = centre.getX() + (int) Math.round(Math.cos(ang) * dist), z = centre.getZ() + (int) Math.round(Math.sin(ang) * dist);
            Direction facing = Direction.from2DDataValue(r.nextInt(4));
            boolean mirror = r.nextBoolean();
            BlockPos o = null;
            for (int y = centre.getY() + 3; y >= centre.getY() - 4; y--) {
                BlockPos c = new BlockPos(x, y, z);
                if (world.getBlockState(c).canBeReplaced() && Plans.solid(world.getBlockState(c.below()))) {
                    o = c;
                    break;
                }
            }
            if (o == null) continue;
            List<BlockPos> cells = p.cells(o, facing, mirror);
            if (blocked(world, cells) || cells.stream().anyMatch(used::contains)) continue;
            used.addAll(cells);
            out.add(new Spot(p, o, facing, mirror));
        }
        return out;
    }

    private static String scatter(ServerPlayer player, Edit e, Furniture f, Request req) {
        if (f.mount != Furniture.Mount.FLOOR) return "The scatter brush only works with pieces that stand on the floor.";
        if (req.side() == Direction.DOWN) return "Click the ground to scatter.";
        List<Spot> spots = scatterSpots(e.world(), f, req.a(), req.side(), req.settings());
        if (spots.isEmpty()) return "No room to scatter here.";
        boolean preview = false;
        for (Spot sp : spots) {
            BuildSettings cs = req.settings().copy();
            cs.mirror = sp.mirror();
            cs.scatter = 0;
            cs.autoFace = false;
            Request one = new Request(Mode.FURNITURE, sp.origin().below(), sp.origin().below(), Direction.UP, sp.facing(), req.sub(), sp.furniture().id, cs);
            String err = placeOne(player, e, sp.furniture(), sp.origin(), sp.facing(), one);
            if ("preview".equals(err)) preview = true;
            else if (err != null) return err;
        }
        return preview ? "preview" : null;
    }

    private static String placeOne(ServerPlayer player, Edit e, Furniture f, BlockPos origin, Direction facing, Request req) {
        if (f instanceof BlueprintFurniture bp) return bp.place(e, origin, facing, req.settings().mirror);
        if (f.detailed()) {
            SimBuildApi.DetailProvider d = SimBuildApi.detail();
            if (d == null) return "This item needs the LittleTiles addon.";
            if (player == null) return "preview";
            return d.placeFurniture(player, e, f, origin, facing, req);
        }
        return ((BlockFurniture) f).place(e, origin, facing, req.settings());
    }

    private static String furniture(ServerPlayer player, Edit e, Request req) {
        Furniture f = findFurniture(req.extra(), player);
        if (f == null) return "Unknown item - pick one in the catalog.";
        String problem = furnitureProblem(f, req.side());
        if (problem != null) return problem;
        if (req.settings().scatter > 0) return scatter(player, e, f, req);
        boolean mirror = req.settings().mirror;
        BlockPos origin = furnitureOrigin(e.world(), f, req.a(), req.side());
        Direction facing = autoFace(e.world(), f, origin, furnitureFacing(f, req), req.settings());
        if (blocked(e.world(), f.cells(origin, facing, mirror))) return "Not enough room for the " + f.name + ".";
        return placeOne(player, e, f, origin, facing, req);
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
        REDO.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>()).push(e);
        player.displayClientMessage(Component.literal("Undone (" + stack.size() + " left) - Y to redo").withStyle(ChatFormatting.YELLOW), true);
    }

    public static void redo(ServerPlayer player) {
        Deque<Edit> redo = REDO.get(player.getUUID());
        if (redo == null || redo.isEmpty()) {
            fail(player, "Nothing to redo.");
            return;
        }
        Edit e = redo.pop();
        if (e.level() != player.serverLevel()) {
            fail(player, "That was in another dimension.");
            return;
        }
        e.apply();
        UNDO.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>()).push(e);
        player.displayClientMessage(Component.literal("Redone").withStyle(ChatFormatting.YELLOW), true);
    }

    public static void forget(UUID id) {
        UNDO.remove(id);
        REDO.remove(id);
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

    static String room(Edit e, BlockPos a, BlockPos b, BuildSettings s) {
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

    static String wall(Edit e, BlockPos a, BlockPos b, BuildSettings s) {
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
            case GABLE, STEEP, BARN -> gable(e, fp, s.roof, false, o, s.roofStyle);
            case SHED -> gable(e, fp, s.roof, true, o, RoofStyle.GABLE);
            case HIP -> hip(e, fp, s.roof, o, false);
            case MANSARD -> hip(e, fp, s.roof, o, true);
            case FLAT -> flat(e, fp, s.roof, o);
        };
        if (s.chimney) chimney(e, fp, peakY);
    }

    /**
     * Gable / shed roof. Works in (u, v) space: u runs along the ridge, v across the slope.
     * The roof overhangs the walls by {@code o} blocks and the triangular gable ends are filled
     * with whatever the wall is made of, so it always closes up neatly. Returns the peak height.
     */
    private static int gable(Edit e, Footprint fp, RoofMat m, boolean shed, int o, RoofStyle style) {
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
            int row = shed ? v - v0 : Math.min(v - v0, v1 - v);
            int rise = style.rise(row);
            boolean steepStep = row > 0 && rise - style.rise(row - 1) >= 2;
            boolean isPeak = !shed && (v - v0) == (v1 - v);
            int y = base + rise;
            peak = Math.max(peak, y);
            BlockState st = isPeak ? slab(m.slab, SlabType.BOTTOM) : stair(m, shed || v - v0 < v1 - v ? up : down);
            for (int u = u0; u <= u1; u++) {
                e.set(uv(ridgeAlongX, u, y, v), st);
                // steep rows climb two blocks, so put a solid block under the stair
                if (steepStep) e.set(uv(ridgeAlongX, u, y - 1, v), m.full.defaultBlockState());
            }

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

    /** Hip roof (or a mansard: two steep rings, then a flat top). */
    private static int hip(Edit e, Footprint fp, RoofMat m, int o, boolean mansard) {
        int x0 = fp.minX() - o, x1 = fp.maxX() + o, z0 = fp.minZ() - o, z1 = fp.maxZ() + o;
        int base = fp.topY() - (o - 1);
        RoofStyle style = mansard ? RoofStyle.MANSARD : RoofStyle.HIP;
        for (int k = 0; x0 <= x1 && z0 <= z1; k++, x0++, x1--, z0++, z1--) {
            int y = base + style.rise(k);
            boolean steep = k > 0 && style.rise(k) - style.rise(k - 1) >= 2;
            if (mansard && k == 2) {
                // flat top, level with the tops of the last ring of stairs
                for (int x = x0; x <= x1; x++)
                    for (int z = z0; z <= z1; z++) e.set(new BlockPos(x, base + style.rise(1), z), m.full.defaultBlockState());
                return base + style.rise(1);
            }
            if (x0 == x1 || z0 == z1) {
                for (int x = x0; x <= x1; x++)
                    for (int z = z0; z <= z1; z++) {
                        e.set(new BlockPos(x, y, z), slab(m.slab, SlabType.BOTTOM));
                        if (steep) e.set(new BlockPos(x, y - 1, z), m.full.defaultBlockState());
                    }
                return y;
            }
            for (int x = x0; x <= x1; x++) {
                ring(e, new BlockPos(x, y, z0), stair(m, Direction.SOUTH), steep, m);
                ring(e, new BlockPos(x, y, z1), stair(m, Direction.NORTH), steep, m);
            }
            for (int z = z0 + 1; z < z1; z++) {
                ring(e, new BlockPos(x0, y, z), stair(m, Direction.EAST), steep, m);
                ring(e, new BlockPos(x1, y, z), stair(m, Direction.WEST), steep, m);
            }
        }
        return base;
    }

    private static void ring(Edit e, BlockPos p, BlockState st, boolean steep, RoofMat m) {
        e.set(p, st);
        if (steep) e.set(p.below(), m.full.defaultBlockState());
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

    static String window(Edit e, BlockPos wall, Direction side, BuildSettings s) {
        if (!side.getAxis().isHorizontal()) return "Click the side of a wall to place a window.";
        Box box = Plans.windowBox(e.world(), wall, side, s);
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

    static String door(Edit e, BlockPos wall, Direction side, BuildSettings s) {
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
        } else if (style == DoorStyle.GATE) {
            e.set(base, s.fence.gate.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing));
            if (Plans.solid(e.peek(base.above()))) e.set(base.above(), Blocks.AIR.defaultBlockState());
        } else {
            boolean dbl = style == DoorStyle.DOUBLE || style == DoorStyle.DOUBLE_TRANSOM;
            placeDoor(e, base, facing, s.wood.door, DoorHingeSide.LEFT);
            if (dbl) placeDoor(e, base.relative(grow), facing, s.wood.door, DoorHingeSide.RIGHT);
            if (style == DoorStyle.TRANSOM || style == DoorStyle.DOUBLE_TRANSOM) {
                // a window above the door
                for (int k = 0; k < style.width(); k++) e.set(base.relative(grow, k).above(2), s.glass.block.defaultBlockState());
            }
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

    // ---------------------------------------------------------------- stairs & fences

    private static String stairs(Edit e, Request req) {
        if (req.side() != Direction.UP) return "Click the floor where the stairs should start.";
        BuildSettings s = req.settings();
        BlockPos start = req.a().above();
        Direction d = req.facing().getAxis().isHorizontal() ? req.facing() : Direction.NORTH;
        // climb to the storey above: find the ceiling over the bottom step
        int steps = s.height, ceiling = -1;
        for (int i = 1; i <= 14; i++) {
            if (Plans.solid(e.world().getBlockState(start.above(i)))) {
                steps = i + 1;
                ceiling = start.getY() + i;
                break;
            }
        }
        int width = s.stairWidth;
        // walk the flight; when a wall is in the way, put in a landing and turn (L, then U)
        BlockPos pos = start;
        Direction dir = d, across = d.getClockWise();
        int y = start.getY(), left = steps;
        List<BlockPos> stepCells = new ArrayList<>();
        for (int flight = 0; flight < 4 && left > 0; flight++) {
            int free = freeRun(e, pos, dir, across, width, start.getY(), left + width);
            if (free >= left || flight == 3) {
                flight(e, pos, dir, across, left, y, width, s.stairMat, s.stairBase, start.getY(), stepCells);
                pos = pos.relative(dir, left);
                left = 0;
                break;
            }
            int n = free - width;
            if (n < 1) return flight == 0 ? "There's a wall too close in front - turn to face the open floor, or start further back."
                    : "Not enough room to turn the stairs here - try starting somewhere else.";
            flight(e, pos, dir, across, n, y, width, s.stairMat, s.stairBase, start.getY(), stepCells);
            // the landing: a square, as wide as the stairs, level with the top step
            BlockState landing = s.stairMat.full.defaultBlockState();
            for (int j = 0; j < width; j++)
                for (int w = 0; w < width; w++) {
                    BlockPos c = pos.relative(dir, n + j).relative(across, w).atY(y + n - 1);
                    e.set(c, landing);
                    if (s.stairBase) for (int f = start.getY(); f < c.getY(); f++) e.set(c.atY(f), landing);
                    clearHead(e, c, s.stairMat);
                }
            // turn towards whichever side has more room
            BlockPos posA = pos.relative(dir, n + width - 1).relative(across, width);
            BlockPos posB = pos.relative(dir, n).relative(across.getOpposite());
            int roomA = freeRun(e, posA, across, dir.getOpposite(), width, start.getY(), left - n + width);
            int roomB = freeRun(e, posB, across.getOpposite(), dir, width, start.getY(), left - n + width);
            if (roomA >= roomB) { pos = posA; Direction nd = across; across = dir.getOpposite(); dir = nd; }
            else { pos = posB; Direction nd = across.getOpposite(); across = dir; dir = nd; }
            y += n;
            left -= n;
        }
        // a railing round the hole upstairs, leaving the top of the stairs open
        if (ceiling >= 0) {
            Set<BlockPos> hole = new HashSet<>();
            for (Map.Entry<BlockPos, BlockState> c : e.changes().entrySet())
                if (c.getKey().getY() == ceiling && c.getValue().isAir()) hole.add(c.getKey());
            Set<BlockPos> stairsUp = new HashSet<>();
            for (BlockPos c : stepCells) stairsUp.add(c.atY(ceiling));
            Set<BlockPos> exit = new HashSet<>();
            for (int w = 0; w < width; w++) {
                BlockPos top = pos.relative(dir, -1).relative(across, w).atY(ceiling);
                exit.add(top.relative(dir));
                exit.add(top.relative(dir, 2));
            }
            BlockState rail = s.fence.state();
            for (BlockPos h : hole)
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos n = h.offset(dx, 0, dz);
                        if (hole.contains(n) || stairsUp.contains(n) || exit.contains(n)) continue;
                        if (!Plans.solid(e.peek(n)) || !e.peek(n.above()).canBeReplaced()) continue;
                        e.set(n.above(), rail);
                    }
        }
        return null;
    }

    /** How many rows of floor are free in front of {@code pos} (walls block, furniture doesn't count as floor). */
    private static int freeRun(Edit e, BlockPos pos, Direction dir, Direction across, int width, int floorY, int max) {
        for (int k = 0; k < max; k++)
            for (int w = 0; w < width; w++) {
                BlockPos c = pos.relative(dir, k).relative(across, w);
                if (Plans.solid(e.peek(c.atY(floorY))) || Plans.solid(e.peek(c.atY(floorY + 1)))) return k;
                if (!Plans.solid(e.peek(c.atY(floorY - 1)))) return k;
            }
        return max;
    }

    private static void flight(Edit e, BlockPos pos, Direction dir, Direction across, int n, int y, int width, RoofMat mat,
                               boolean solidBase, int floorY, List<BlockPos> cells) {
        BlockState step = mat.stairs.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir)
                .setValue(BlockStateProperties.HALF, Half.BOTTOM);
        for (int i = 0; i < n; i++)
            for (int w = 0; w < width; w++) {
                BlockPos p = pos.relative(dir, i).relative(across, w).atY(y + i);
                e.set(p, step);
                cells.add(p);
                if (solidBase) for (int f = floorY; f < p.getY(); f++) e.set(p.atY(f), mat.full.defaultBlockState());
                clearHead(e, p, mat);
            }
    }

    private static void clearHead(Edit e, BlockPos p, RoofMat mat) {
        for (int h = 1; h <= 3; h++) {
            BlockPos head = p.above(h);
            BlockState placed = e.changes().get(head);
            if (!e.peek(head).isAir() && (placed == null || placed.isAir())) e.set(head, Blocks.AIR.defaultBlockState());
        }
    }

    /**
     * A straight staircase going up {@code steps} blocks in direction {@code d}, {@code width} wide,
     * cutting a hole in any ceiling so you can walk up.
     */
    public static void stairRun(Edit e, BlockPos start, Direction d, int steps, int width, RoofMat mat, boolean solidBase) {
        flight(e, start, d, d.getClockWise(), steps, start.getY(), width, mat, solidBase, start.getY(), new ArrayList<>());
    }

    private static String fence(Edit e, BlockPos a, BlockPos b, BuildSettings s) {
        b = Plans.fixDragEnd(Mode.FENCE, a, b);
        Box box = Box.of(a, b);
        boolean ring = box.sx() > 1 && box.sz() > 1;
        boolean alongX = box.sx() >= box.sz();
        BlockState post = s.fence.state();
        List<BlockPos> run = new ArrayList<>();
        for (int x = box.x0(); x <= box.x1(); x++)
            for (int z = box.z0(); z <= box.z1(); z++)
                if (!ring || x == box.x0() || x == box.x1() || z == box.z0() || z == box.z1()) run.add(new BlockPos(x, a.getY(), z));
        // gate in the middle of the side you started on
        BlockPos gate = null;
        Direction gateFacing = Direction.NORTH;
        if (s.fenceGate && run.size() >= 3) {
            boolean xSide = ring ? true : alongX;
            gate = xSide ? new BlockPos((box.x0() + box.x1()) / 2, a.getY(), ring ? a.getZ() : box.z0())
                    : new BlockPos(box.x0(), a.getY(), (box.z0() + box.z1()) / 2);
            gateFacing = xSide ? Direction.NORTH : Direction.EAST;
        }
        int i = 0;
        for (BlockPos p : run) {
            boolean isGate = p.equals(gate);
            for (int y = 0; y < s.fenceHeight; y++) {
                BlockPos q = p.above(y);
                if (!e.peek(q).canBeReplaced()) continue;
                if (isGate) {
                    if (y == 0) e.set(q, s.fence.gate.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, gateFacing));
                } else {
                    e.set(q, post);
                }
            }
            boolean corner = (p.getX() == box.x0() || p.getX() == box.x1()) && (p.getZ() == box.z0() || p.getZ() == box.z1());
            if (s.fenceLamps && !isGate && (corner || i % 4 == 0)) {
                BlockPos top = p.above(s.fenceHeight);
                if (e.peek(top).canBeReplaced()) e.set(top, Blocks.LANTERN.defaultBlockState());
            }
            i++;
        }
        return null;
    }

    // ---------------------------------------------------------------- catalog preview

    /** Catalog preview for a tool: a house kit, a staircase, a fenced yard, or the sample house. */
    public static PreviewWorld samplePreview(BuildSettings src, Mode mode) {
        BuildSettings s = src.copy();
        s.detailed = false;
        s.autoHeight = false;
        PreviewWorld w = new PreviewWorld();
        Edit e = new Edit(w);
        e.weathering = s.weathering;
        switch (mode) {
            case HOUSE -> {
                House.build(e, new Request(Mode.HOUSE, new BlockPos(0, -1, 0), new BlockPos(0, -1, 0), Direction.UP, Direction.NORTH, 0, "", s));
                w.apply(e);
            }
            case STAIRS -> {
                stairRun(e, BlockPos.ZERO, Direction.NORTH, 5, s.stairWidth, s.stairMat, s.stairBase);
                w.apply(e);
            }
            case FENCE -> {
                fence(e, new BlockPos(0, 0, 0), new BlockPos(6, 0, 4), s);
                w.apply(e);
            }
            case ROAD -> {
                for (int x = -1; x <= 9; x++) for (int z = -4; z <= 4; z++) w.blocks.put(new BlockPos(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState());
                Outdoors.road(e, new BlockPos(0, -1, 0), new BlockPos(8, -1, 0), s);
                w.apply(e);
            }
            case LAND -> {
                BuildSettings g = s.copy();
                if (g.land == LandAction.FLATTEN) g.land = LandAction.GARDEN;
                Outdoors.land(e, new BlockPos(0, -1, 0), new BlockPos(6, -1, 6), g);
                w.apply(e);
            }
            case SIGN -> {
                for (int x = -6; x <= 6; x++) for (int y = 0; y < 7; y++) w.blocks.put(new BlockPos(x, y, 0), s.wall.block.defaultBlockState());
                if (s.sign == SignStyle.LETTERS) {
                    Outdoors.sign(e, new Request(Mode.SIGN, new BlockPos(0, 0, 0), BlockPos.ZERO, Direction.SOUTH, Direction.NORTH, 0,
                            s.signText.length() > 3 ? s.signText.substring(0, 3) : s.signText, s));
                } else {
                    Outdoors.sign(e, new Request(Mode.SIGN, new BlockPos(0, 2, 0), BlockPos.ZERO, Direction.SOUTH, Direction.NORTH, 0, s.signText, s));
                    if (s.sign != SignStyle.WALL) {
                        BuildSettings wsign = s.copy();
                        wsign.sign = SignStyle.WALL;
                        Outdoors.sign(e, new Request(Mode.SIGN, new BlockPos(0, 2, 0), BlockPos.ZERO, Direction.SOUTH, Direction.NORTH, 0, s.signText, wsign));
                    }
                }
                w.apply(e);
            }
            default -> {
                return sampleHouse(src);
            }
        }
        return w;
    }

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

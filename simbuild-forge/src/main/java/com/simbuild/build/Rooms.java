package com.simbuild.build;

import com.simbuild.build.Palette.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * Room tools: find the room you clicked (the enclosed space inside walls, floor and ceiling),
 * then refloor / wallpaper / carpet the whole room, or push one of its walls in or out.
 */
public final class Rooms {
    private Rooms() {}

    /** Most cells a room may hold, and how far it may reach from where you clicked. */
    private static final int MAX_CELLS = 6000, REACH = 32, HEIGHT = 12;
    /** Furthest a wall may be moved in one go. */
    public static final int MAX_MOVE = 10;

    /** The inside of a room: the air (and furniture) cells, and their bounds. */
    public record Room(Set<BlockPos> inside, int x0, int y0, int z0, int x1, int y1, int z1) {
        /** Cells on the room's lowest level (what stands on the floor). */
        public List<BlockPos> groundCells() {
            List<BlockPos> out = new ArrayList<>();
            for (BlockPos p : inside) if (p.getY() == y0) out.add(p);
            return out;
        }
    }

    /** Blocks that close a room off: walls, floors, roofs, glass, doors and other full blocks. */
    public static boolean bound(BlockGetter w, BlockPos p, BlockState st) {
        if (st.isAir()) return false;
        Block b = st.getBlock();
        if (Modify.structural(st) || b instanceof DoorBlock || b instanceof AbstractGlassBlock || b instanceof IronBarsBlock
                || b instanceof TintedGlassBlock || b instanceof FenceGateBlock || st.is(BlockTags.LEAVES)) return true;
        for (RoofMat m : RoofMat.values()) if (st.is(m.stairs) || st.is(m.slab)) return true;
        return st.getBlock() != Blocks.BOOKSHELF && !st.hasBlockEntity() && st.isCollisionShapeFullBlock(w, p);
    }

    /** The enclosed room containing {@code start}, or null if it's outdoors / too big. */
    public static Room flood(BlockGetter w, BlockPos start) {
        if (bound(w, start, w.getBlockState(start))) return null;
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        start = start.immutable();
        seen.add(start);
        q.add(start);
        int x0 = start.getX(), y0 = start.getY(), z0 = start.getZ(), x1 = x0, y1 = y0, z1 = z0;
        while (!q.isEmpty()) {
            BlockPos c = q.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = c.relative(d);
                if (seen.contains(n)) continue;
                if (Math.abs(n.getX() - start.getX()) > REACH || Math.abs(n.getZ() - start.getZ()) > REACH
                        || Math.abs(n.getY() - start.getY()) > HEIGHT || w.isOutsideBuildHeight(n)) return null; // leaks
                if (bound(w, n, w.getBlockState(n))) continue;
                seen.add(n);
                if (seen.size() > MAX_CELLS) return null;
                q.add(n);
                x0 = Math.min(x0, n.getX()); x1 = Math.max(x1, n.getX());
                y0 = Math.min(y0, n.getY()); y1 = Math.max(y1, n.getY());
                z0 = Math.min(z0, n.getZ()); z1 = Math.max(z1, n.getZ());
            }
        }
        return new Room(seen, x0, y0, z0, x1, y1, z1);
    }

    /** The room next to a clicked block: on the clicked side first, then above (floors), then any side. */
    public static Room around(BlockGetter w, BlockPos pos, Direction side) {
        List<BlockPos> tries = new ArrayList<>();
        if (side != null) tries.add(pos.relative(side));
        tries.add(pos.above());
        for (Direction d : Direction.Plane.HORIZONTAL) tries.add(pos.relative(d));
        tries.add(pos);
        for (BlockPos t : tries) {
            Room r = flood(w, t);
            if (r != null) return r;
        }
        return null;
    }

    private static final String OPEN = "That isn't inside a closed room (check for gaps, open doorways or a missing ceiling).";

    // ------------------------------------------------------------ whole-room changes

    /** Relay every floor block under the room with your floor + pattern. */
    public static String refloor(Edit e, Room r, BuildSettings s) {
        BlockGetter w = e.world();
        int n = 0;
        for (BlockPos c : r.groundCells()) {
            BlockPos f = c.below();
            BlockState st = w.getBlockState(f);
            if (!Plans.solid(st)) continue;
            e.set(f, Builder.floorAt(s, f.getX(), f.getZ(), r.x0(), r.z0(), r.x1(), r.z1()));
            n++;
        }
        return n == 0 ? "This room has no floor to relay." : null;
    }

    /** Is this block a wall we may paint? (not doors, posts, glass or the ground) */
    private static boolean paintable(BlockState st) {
        Block b = st.getBlock();
        if (!Modify.structural(st) || st.isAir() || b instanceof DoorBlock || b instanceof GrassBlock
                || st.is(BlockTags.DIRT) || st.is(BlockTags.SAND)) return false;
        for (Trim t : Trim.values()) if (t.block == b) return false;
        return true;
    }

    /** Repaint every wall around the room in your wall material. */
    public static String wallpaper(Edit e, Room r, BuildSettings s) {
        BlockGetter w = e.world();
        Set<BlockPos> done = new HashSet<>();
        for (BlockPos c : r.inside()) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos p = c.relative(d);
                if (r.inside().contains(p) || !done.add(p)) continue;
                BlockState st = w.getBlockState(p);
                if (paintable(st)) e.set(p, Blocksmith.swap(st, s.wall.block));
                // the corner block between this wall and the next one round
                Direction d2 = d.getClockWise();
                BlockPos side2 = c.relative(d2), corner = p.relative(d2);
                if (r.inside().contains(side2) || r.inside().contains(corner) || !done.add(corner)) continue;
                if (paintable(w.getBlockState(side2)) && paintable(w.getBlockState(corner)))
                    e.set(corner, Blocksmith.swap(w.getBlockState(corner), s.wall.block));
            }
        }
        return e.isEmpty() ? "No walls here that can be repainted." : null;
    }

    /** Lay carpet in your fabric colour over every free bit of floor. */
    public static String carpet(Edit e, Room r, BuildSettings s) {
        Block carpet = BuiltInRegistries.BLOCK.get(new ResourceLocation(s.fabric.dye.getName() + "_carpet"));
        BlockGetter w = e.world();
        for (BlockPos c : r.groundCells()) {
            if (!w.getBlockState(c).isAir()) continue;
            if (!w.getBlockState(c.below()).isFaceSturdy(w, c.below(), Direction.UP)) continue;
            e.set(c, carpet.defaultBlockState());
        }
        return e.isEmpty() ? "No free floor left to carpet." : null;
    }

    // ------------------------------------------------------------ moving walls

    /** Things hung on a wall that should travel with it. */
    private static boolean hung(BlockState st) {
        Block b = st.getBlock();
        return b instanceof WallTorchBlock || b instanceof WallSignBlock || b instanceof LadderBlock || b instanceof ButtonBlock
                || b instanceof WallBannerBlock || b instanceof TripWireHookBlock || b instanceof WallSkullBlock;
    }

    /** Replaceable stuff (air, grass, flowers, snow) that a growing room may build over. */
    private static boolean clear(BlockState st) {
        return st.isAir() || st.canBeReplaced();
    }

    /**
     * Move the wall at {@code wall} (clicked from the room on {@code side}) by {@code amount} blocks:
     * positive pushes it out (room gets bigger), negative pulls it in. Furniture stays where it is;
     * the floor, ceiling and side walls stretch to match. The roof isn't changed.
     */
    public static String moveWall(Edit e, BlockPos wall, Direction side, int amount) {
        if (side == null || side.getAxis().isVertical()) return "Click the side of a wall (from inside the room).";
        if (amount == 0) return "Move the cursor to push or pull the wall.";
        if (Math.abs(amount) > MAX_MOVE) return "Walls move at most " + MAX_MOVE + " blocks at a time.";
        BlockGetter w = e.world();
        Room r = flood(w, wall.relative(side));
        if (r == null) return OPEN;
        Direction out = side.getOpposite(), t = out.getClockWise();

        // the part of the room that touches this wall: its tangent and height range
        int t0 = Integer.MAX_VALUE, t1 = Integer.MIN_VALUE, y0 = Integer.MAX_VALUE, y1 = Integer.MIN_VALUE;
        for (BlockPos c : r.inside()) {
            BlockPos rel = c.subtract(wall);
            if (along(rel, out) != -1) continue;
            if (!bound(w, c.relative(out), w.getBlockState(c.relative(out)))) continue;
            int tt = along(rel, t);
            t0 = Math.min(t0, tt); t1 = Math.max(t1, tt);
            y0 = Math.min(y0, c.getY()); y1 = Math.max(y1, c.getY());
        }
        if (t0 > t1) return "That wall isn't part of this room.";
        final int T0 = t0, T1 = t1, Y0 = y0, Y1 = y1;
        java.util.function.BiFunction<Integer, Integer, java.util.function.IntFunction<BlockPos>> at =
                (k, tt) -> y -> new BlockPos(wall.getX() + out.getStepX() * k + t.getStepX() * tt, y,
                        wall.getZ() + out.getStepZ() * k + t.getStepZ() * tt);

        // what the wall, floor, ceiling and side walls look like now
        Map<Long, BlockState> plane = new HashMap<>();
        for (int tt = T0 - 1; tt <= T1 + 1; tt++)
            for (int y = Y0 - 1; y <= Y1 + 1; y++) plane.put(key(tt, y), w.getBlockState(at.apply(0, tt).apply(y)));

        if (amount > 0) {
            int d = amount;
            for (int k = 1; k <= d; k++)
                for (int tt = T0 - 1; tt <= T1 + 1; tt++)
                    for (int y = Y0; y <= Y1; y++) {
                        BlockState st = w.getBlockState(at.apply(k, tt).apply(y));
                        boolean edge = tt < T0 || tt > T1 || k == d;
                        if (!clear(st) && !(edge && Modify.structural(st))) return "Something's in the way out there.";
                    }
            // hung things move with the wall
            Map<BlockPos, BlockState> hang = new HashMap<>();
            for (int tt = T0; tt <= T1; tt++)
                for (int y = Y0; y <= Y1; y++) {
                    BlockPos p = at.apply(-1, tt).apply(y);
                    BlockState st = w.getBlockState(p);
                    if (hung(st)) {
                        hang.put(at.apply(d - 1, tt).apply(y), st);
                        e.set(p, Blocks.AIR.defaultBlockState());
                    }
                }
            for (int k = 0; k < d; k++) {
                for (int tt = T0; tt <= T1; tt++) {
                    for (int y = Y0; y <= Y1; y++) e.set(at.apply(k, tt).apply(y), Blocks.AIR.defaultBlockState());
                    e.set(at.apply(k, tt).apply(Y0 - 1), w.getBlockState(at.apply(-1, tt).apply(Y0 - 1)));
                    e.set(at.apply(k, tt).apply(Y1 + 1), w.getBlockState(at.apply(-1, tt).apply(Y1 + 1)));
                }
                for (int y = Y0 - 1; y <= Y1 + 1; y++) {
                    e.set(at.apply(k, T0 - 1).apply(y), w.getBlockState(at.apply(-1, T0 - 1).apply(y)));
                    e.set(at.apply(k, T1 + 1).apply(y), w.getBlockState(at.apply(-1, T1 + 1).apply(y)));
                }
            }
            for (int tt = T0 - 1; tt <= T1 + 1; tt++)
                for (int y = Y0 - 1; y <= Y1 + 1; y++) e.set(at.apply(d, tt).apply(y), plane.get(key(tt, y)));
            hang.forEach(e::set);
            return null;
        }

        int m = -amount;
        // the room has to stay at least one block deep
        int mid = (T0 + T1) / 2;
        if (!r.inside().contains(at.apply(-m - 1, mid).apply(Y0))) return "That would squash the room shut.";
        int pieces = 0;
        for (int k = -m; k <= -1; k++)
            for (int tt = T0; tt <= T1; tt++)
                for (int y = Y0; y <= Y1; y++) {
                    BlockState st = w.getBlockState(at.apply(k, tt).apply(y));
                    if (!st.isAir() && !(k == -1 && hung(st))) pieces++;
                }
        if (pieces > 0) return "Move the furniture out of the way first (" + pieces + " block" + (pieces == 1 ? "" : "s") + " in the way).";

        // keep side walls that another room leans on
        boolean keepLeft = flood(w, at.apply(-1, T0 - 2).apply(Y0)) != null;
        boolean keepRight = flood(w, at.apply(-1, T1 + 2).apply(Y0)) != null;
        for (int k = -m + 1; k <= 0; k++) {
            for (int tt = T0 - 1; tt <= T1 + 1; tt++) {
                if ((tt < T0 && keepLeft) || (tt > T1 && keepRight)) continue;
                for (int y = Y0; y <= Y1; y++) e.set(at.apply(k, tt).apply(y), Blocks.AIR.defaultBlockState());
                BlockPos ceil = at.apply(k, tt).apply(Y1 + 1);
                if (w.getBlockState(ceil.above()).isAir()) e.set(ceil, Blocks.AIR.defaultBlockState());
            }
        }
        for (int tt = T0 - 1; tt <= T1 + 1; tt++) {
            for (int y = Y0 - 1; y <= Y1 + 1; y++) e.set(at.apply(-m, tt).apply(y), plane.get(key(tt, y)));
            for (int y = Y0; y <= Y1; y++) {
                BlockState st = w.getBlockState(at.apply(-1, tt).apply(y));
                if (hung(st)) e.set(at.apply(-m - 1, tt).apply(y), st);
            }
        }
        return null;
    }

    private static int along(BlockPos rel, Direction d) {
        return rel.getX() * d.getStepX() + rel.getZ() * d.getStepZ();
    }

    private static long key(int a, int b) {
        return ((long) a << 32) | (b & 0xffffffffL);
    }

    /** Server side of the wall-drag tool. */
    public static void moveWall(ServerPlayer player, BlockPos wall, Direction side, int amount) {
        if (!Builder.checkPlayer(player, wall, wall)) return;
        Edit e = new Edit(player.serverLevel());
        String err = moveWall(e, wall, side, amount);
        Builder.commit(player, e, err, amount > 0 ? "Pushed wall out" : "Pulled wall in", player.serverLevel().getBlockState(wall), wall);
    }
}

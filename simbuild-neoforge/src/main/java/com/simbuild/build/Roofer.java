package com.simbuild.build;

import com.simbuild.build.Palette.RoofStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.StairsShape;

import java.util.*;

/**
 * "Fit a roof": a roof over a whole building of any shape (L, T, U, odd angles). It follows the
 * top of the walls, so hip slopes meet in proper valleys and ridges; gable roofs give every wing
 * its own gable, with the triangle at each end filled in to match the walls.
 */
public final class Roofer {
    private Roofer() {}

    private static final int REACH = 48, MAX_CELLS = 4000;
    private static final Direction[] H = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    public static String fit(Edit e, BlockPos pos, Direction side, BuildSettings s) {
        BlockGetter w = e.world();
        // the top of the walls: the ceiling over the room you clicked, or the top of the wall you clicked
        BlockPos seed = null;
        Rooms.Room room = Rooms.around(w, pos, side);
        if (room != null) {
            for (BlockPos c : room.inside())
                if (c.getY() == room.y1() && Plans.solid(w.getBlockState(c.above())) && w.getBlockState(c.above(2)).isAir()) { seed = c.above(); break; }
        }
        if (seed == null) {
            BlockPos p = pos;
            for (int i = 0; i < 24 && Plans.solid(w.getBlockState(p.above())); i++) p = p.above();
            if (Plans.solid(w.getBlockState(p)) && w.getBlockState(p.above()).isAir()) seed = p;
        }
        if (seed == null) return "Click inside the top floor of a building, or on its wall.";
        int top = seed.getY();

        // the outline: solid blocks at this height with open sky... well, air, above
        Set<Long> foot = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(seed);
        foot.add(key(seed.getX(), seed.getZ()));
        while (!q.isEmpty()) {
            BlockPos c = q.poll();
            for (Direction d : H) {
                BlockPos n = c.relative(d);
                long k = key(n.getX(), n.getZ());
                if (foot.contains(k) || Math.abs(n.getX() - seed.getX()) > REACH || Math.abs(n.getZ() - seed.getZ()) > REACH) continue;
                if (!Plans.solid(w.getBlockState(n)) || !w.getBlockState(n.above()).isAir()) continue;
                foot.add(k);
                if (foot.size() > MAX_CELLS) return "That's too big to roof in one go (over " + MAX_CELLS + " blocks across).";
                q.add(n);
            }
        }
        if (foot.size() < 4) return "There's nothing here to put a roof on.";

        // overhang: grow the outline outwards (corners too)
        Set<Long> all = new HashSet<>(foot);
        for (int i = 0; i < s.overhang; i++) {
            Set<Long> grown = new HashSet<>(all);
            for (long k : all) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                long n = key(ux(k) + dx, uz(k) + dz);
                if (!grown.contains(n) && w.getBlockState(new BlockPos(ux(n), top + 1, uz(n))).isAir()) grown.add(n);
            }
            all = grown;
        }

        RoofStyle style = s.roofStyle;
        if (style == RoofStyle.FLAT) {
            for (long k : all) place(e, new BlockPos(ux(k), top + 1, uz(k)), s.roof.slab.defaultBlockState());
            return null;
        }
        boolean gable = style == RoofStyle.GABLE || style == RoofStyle.STEEP || style == RoofStyle.BARN || style == RoofStyle.SHED;
        int scale = style == RoofStyle.STEEP ? 2 : 1;
        Map<Long, Integer> dist = gable ? gables(all) : hips(all);

        // plan the roof surface, then work out stair corners so valleys and hips join neatly
        Map<BlockPos, BlockState> plan = new HashMap<>();
        Block stairs = s.roof.stairs, full = s.roof.full, slab = s.roof.slab;
        for (long k : all) {
            int x = ux(k), z = uz(k), d = dist.get(k);
            int y = top + 1 + d * scale;
            Direction up = null;
            for (Direction dir : H) {
                Integer nd = dist.get(key(x + dir.getStepX(), z + dir.getStepZ()));
                if (nd != null && nd > d && (up == null || nd > dist.get(key(x + up.getStepX(), z + up.getStepZ())))) up = dir;
            }
            if (up == null) {
                // a hip corner: higher ground only diagonally, so face along one side of it
                for (Direction dir : H) {
                    Direction cw = dir.getClockWise();
                    Integer diag = dist.get(key(x + dir.getStepX() + cw.getStepX(), z + dir.getStepZ() + cw.getStepZ()));
                    Integer side1 = dist.get(key(x + dir.getStepX(), z + dir.getStepZ()));
                    if (diag != null && diag > d && side1 != null && side1 == d) { up = dir; break; }
                }
            }
            BlockPos at = new BlockPos(x, y, z);
            if (up == null) plan.put(at, slab.defaultBlockState());
            else plan.put(at, stairs.defaultBlockState().setValue(StairBlock.FACING, up).setValue(StairBlock.HALF, Half.BOTTOM));
            // steep roofs: fill under each step
            for (int f = y - (scale - 1); f < y; f++) plan.put(new BlockPos(x, f, z), full.defaultBlockState());
            // close the attic: the outer walls carry on up to meet the roof (gable ends, and under the eaves)
            if (foot.contains(k)) {
                boolean edge = false;
                for (Direction dir : H) if (!foot.contains(key(x + dir.getStepX(), z + dir.getStepZ()))) edge = true;
                if (edge) {
                    BlockState wall = w.getBlockState(new BlockPos(x, top - 1, z));
                    if (!Plans.solid(wall)) wall = w.getBlockState(new BlockPos(x, top, z));
                    for (int f = top + 1; f < y - (scale - 1); f++) plan.putIfAbsent(new BlockPos(x, f, z), wall);
                }
            }
        }
        for (Map.Entry<BlockPos, BlockState> en : plan.entrySet()) {
            BlockState st = en.getValue();
            if (st.getBlock() instanceof StairBlock) st = st.setValue(StairBlock.SHAPE, shape(plan, en.getKey(), st));
            place(e, en.getKey(), st);
        }
        return null;
    }

    private static void place(Edit e, BlockPos p, BlockState st) {
        if (e.peek(p).canBeReplaced()) e.set(p, st);
    }

    /** Vanilla's stair-corner rule, worked out on the planned roof. */
    static StairsShape shape(Map<BlockPos, BlockState> plan, BlockPos pos, BlockState st) {
        Direction dir = st.getValue(StairBlock.FACING);
        BlockState front = plan.get(pos.relative(dir));
        if (front != null && front.getBlock() instanceof StairBlock) {
            Direction fd = front.getValue(StairBlock.FACING);
            if (fd.getAxis() != dir.getAxis() && canTake(plan, pos, st, fd.getOpposite()))
                return fd == dir.getCounterClockWise() ? StairsShape.OUTER_LEFT : StairsShape.OUTER_RIGHT;
        }
        BlockState back = plan.get(pos.relative(dir.getOpposite()));
        if (back != null && back.getBlock() instanceof StairBlock) {
            Direction bd = back.getValue(StairBlock.FACING);
            if (bd.getAxis() != dir.getAxis() && canTake(plan, pos, st, bd))
                return bd == dir.getCounterClockWise() ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT;
        }
        return StairsShape.STRAIGHT;
    }

    private static boolean canTake(Map<BlockPos, BlockState> plan, BlockPos pos, BlockState st, Direction face) {
        BlockState n = plan.get(pos.relative(face));
        return n == null || !(n.getBlock() instanceof StairBlock) || n.getValue(StairBlock.FACING) != st.getValue(StairBlock.FACING);
    }

    /** Hip roofs: each cell's height is how far it is from the eaves, counting diagonals. */
    private static Map<Long, Integer> hips(Set<Long> all) {
        Map<Long, Integer> dist = new HashMap<>();
        ArrayDeque<Long> bq = new ArrayDeque<>();
        for (long k : all) {
            outer:
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                if (!all.contains(key(ux(k) + dx, uz(k) + dz))) { dist.put(k, 0); bq.add(k); break outer; }
        }
        while (!bq.isEmpty()) {
            long k = bq.poll();
            int d0 = dist.get(k);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                long n = key(ux(k) + dx, uz(k) + dz);
                if (all.contains(n) && !dist.containsKey(n)) { dist.put(n, d0 + 1); bq.add(n); }
            }
        }
        return dist;
    }

    /**
     * Gable roofs: split the outline into rectangles (biggest first), give each its own gable along
     * its long side, and where wings overlap the higher roof wins, which makes the valleys.
     */
    private static Map<Long, Integer> gables(Set<Long> all) {
        Map<Long, Integer> dist = new HashMap<>();
        Set<Long> left = new HashSet<>(all);
        for (int guard = 0; guard < 40 && !left.isEmpty(); guard++) {
            long start = Collections.min(left);
            int[] r = biggest(all, ux(start), uz(start));
            int x0 = r[0], z0 = r[1], x1 = r[2], z1 = r[3];
            boolean alongX = x1 - x0 >= z1 - z0;
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                long k = key(x, z);
                int h = alongX ? Math.min(z - z0, z1 - z) : Math.min(x - x0, x1 - x);
                dist.merge(k, h, Math::max);
                left.remove(k);
            }
        }
        for (long k : left) dist.put(k, 0);
        return dist;
    }

    /** The biggest rectangle inside the outline that holds (x, z): {x0, z0, x1, z1}. */
    private static int[] biggest(Set<Long> all, int x, int z) {
        int lmax = run(all, x, z, -1, 0), rmax = run(all, x, z, 1, 0);
        int[] best = {x, z, x, z};
        long bestArea = 0;
        for (int l = 0; l <= lmax; l++) {
            for (int r = 0; r <= rmax; r++) {
                int up = Integer.MAX_VALUE, down = Integer.MAX_VALUE;
                for (int c = x - l; c <= x + r; c++) {
                    up = Math.min(up, run(all, c, z, 0, -1));
                    down = Math.min(down, run(all, c, z, 0, 1));
                }
                long area = (long) (l + r + 1) * (up + down + 1);
                if (area > bestArea) { bestArea = area; best = new int[]{x - l, z - up, x + r, z + down}; }
            }
        }
        return best;
    }

    /** Cells in a row from (x, z), not counting it. */
    private static int run(Set<Long> all, int x, int z, int dx, int dz) {
        int n = 0;
        while (all.contains(key(x + dx * (n + 1), z + dz * (n + 1)))) n++;
        return n;
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private static int ux(long k) {
        return (int) (k >> 32);
    }

    private static int uz(long k) {
        return (int) k;
    }
}

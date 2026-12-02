package com.simbuild.build;

import com.simbuild.build.Palette.DoorStyle;
import com.simbuild.build.Palette.Mode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Geometry shared by the client (for the ghost preview) and the server (for actually building),
 * so what you see is exactly what you get.
 */
public final class Plans {
    private Plans() {}

    public static final int MAX_SPAN = 64;

    /** Inclusive block box. */
    public record Box(int x0, int y0, int z0, int x1, int y1, int z1) {
        public static Box of(BlockPos a, BlockPos b) {
            return new Box(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                    Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        }
        public int sx() { return x1 - x0 + 1; }
        public int sy() { return y1 - y0 + 1; }
        public int sz() { return z1 - z0 + 1; }
    }

    /** Footprint of an existing building, found from a clicked wall. */
    public record Footprint(int minX, int minZ, int maxX, int maxZ, int topY) {}

    public static boolean solid(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced();
    }

    /** Clamp the drag end so a single action can't exceed MAX_SPAN, and snap WALL mode to a straight line. */
    public static BlockPos fixDragEnd(Mode mode, BlockPos a, BlockPos b) {
        int dx = clamp(b.getX() - a.getX()), dz = clamp(b.getZ() - a.getZ());
        if (mode == Mode.WALL) {
            if (Math.abs(dx) >= Math.abs(dz)) dz = 0; else dx = 0;
        }
        return new BlockPos(a.getX() + dx, a.getY(), a.getZ() + dz);
    }

    private static int clamp(int d) {
        return Math.max(-(MAX_SPAN - 1), Math.min(MAX_SPAN - 1, d));
    }

    public static Box dragBox(Mode mode, BlockPos a, BlockPos b, int height) {
        b = fixDragEnd(mode, a, b);
        if (mode == Mode.FLOOR) return Box.of(a, b);
        return Box.of(a, b.above(height - 1));
    }

    public static Box windowBox(BlockPos wall, Direction side, int w, int h) {
        return windowBox(wall, side, w, h, 0);
    }

    /** @param raise how many blocks to move the window up from where it was clicked. */
    public static Box windowBox(BlockPos wall, Direction side, int w, int h, int raise) {
        Direction along = side.getClockWise();
        int k0 = -(w - 1) / 2, k1 = k0 + w - 1;
        int y0 = wall.getY() - (h - 1) / 2 + raise;
        BlockPos a = wall.relative(along, k0).atY(y0);
        BlockPos b = wall.relative(along, k1).atY(y0 + h - 1);
        return Box.of(a, b);
    }

    /**
     * Window box for the current settings: with snapping on, the window sits one block above the
     * bottom of the wall (a normal sill height) no matter where on the wall you click.
     */
    public static Box windowBox(BlockGetter level, BlockPos wall, Direction side, BuildSettings s) {
        if (!s.windowSnap) return windowBox(wall, side, s.window.w, s.window.h, s.windowRaise);
        BlockPos base = doorBase(level, wall);
        int centre = base.getY() + 1 + (s.window.h - 1) / 2 + s.windowRaise;
        return windowBox(wall.atY(centre), side, s.window.w, s.window.h, 0);
    }

    /** Doors snap down to the bottom of the wall they're clicked on. */
    public static BlockPos doorBase(BlockGetter level, BlockPos wall) {
        BlockState s = level.getBlockState(wall);
        BlockPos p = wall;
        for (int i = 0; i < 8 && level.getBlockState(p.below()).is(s.getBlock()); i++) p = p.below();
        return p;
    }

    /** Facing of a door placed from the {@code side} face; door columns grow to the facing's clockwise side. */
    public static Direction doorFacing(Direction side) {
        return side.getOpposite();
    }

    public static Box doorBox(BlockGetter level, BlockPos wall, Direction side, DoorStyle style) {
        BlockPos base = doorBase(level, wall);
        Direction grow = doorFacing(side).getClockWise();
        return Box.of(base, base.relative(grow, style.width() - 1).above(style.height() - 1));
    }

    /** Things a new inner wall must never cover up. */
    public static boolean isOpening(BlockState s) {
        return s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                || s.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock
                || s.getBlock() instanceof net.minecraft.world.level.block.AbstractGlassBlock
                || s.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock;
    }

    /**
     * If {@code start} is inside an existing building, return its wall height (so rooms drawn inside
     * line up with the ceiling), otherwise -1. "Inside" means walls of the same height in all four
     * directions, which is what a building looks like and hills usually don't.
     */
    public static int insideHeight(BlockGetter level, BlockPos start) {
        int[] hs = new int[4];
        int n = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = start;
            int h = -1;
            for (int i = 0; i < MAX_SPAN; i++) {
                p = p.relative(d);
                if (wallLike(level.getBlockState(p))) {
                    h = 0;
                    BlockPos q = p;
                    while (h < 24 && wallLike(level.getBlockState(q))) { h++; q = q.above(); }
                    break;
                }
            }
            if (h < 2) return -1;
            hs[n++] = h;
        }
        java.util.Arrays.sort(hs);
        // the long walls set the ceiling; gable ends may be taller. Hills rarely line up like this.
        return hs[1] - hs[0] <= 1 ? hs[0] : -1;
    }

    /** Solid wall material or a window/door, but not roof pieces (stairs/slabs). */
    private static boolean wallLike(BlockState s) {
        if (s.getBlock() instanceof net.minecraft.world.level.block.StairBlock
                || s.getBlock() instanceof net.minecraft.world.level.block.SlabBlock) return false;
        return solid(s) || isOpening(s);
    }

    /** Height to build a room/wall at {@code start} with these settings. */
    public static int roomHeight(BlockGetter level, BlockPos start, BuildSettings s) {
        if (!s.autoHeight) return s.height;
        int h = insideHeight(level, start);
        return h > 0 ? h : s.height;
    }

    /**
     * Find the building under the clicked block: climb to the top of the wall, then flood-fill
     * the solid ring at that height and take its bounding box. Returns null if nothing sensible is found.
     */
    public static Footprint detect(BlockGetter level, BlockPos clicked) {
        if (!solid(level.getBlockState(clicked))) return null;
        BlockPos p = clicked;
        for (int i = 0; i < 48 && solid(level.getBlockState(p.above())); i++) p = p.above();
        int y = p.getY();

        Set<Long> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(p);
        seen.add(p.asLong());
        int minX = p.getX(), maxX = minX, minZ = p.getZ(), maxZ = minZ;
        while (!queue.isEmpty()) {
            BlockPos c = queue.poll();
            minX = Math.min(minX, c.getX()); maxX = Math.max(maxX, c.getX());
            minZ = Math.min(minZ, c.getZ()); maxZ = Math.max(maxZ, c.getZ());
            if (seen.size() > 6000 || maxX - minX >= MAX_SPAN || maxZ - minZ >= MAX_SPAN) return null;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = c.relative(d);
                if (seen.add(n.asLong()) && solid(level.getBlockState(n))) queue.add(n);
            }
        }
        if (maxX - minX < 1 || maxZ - minZ < 1) return null;
        return new Footprint(minX, minZ, maxX, maxZ, y);
    }
}

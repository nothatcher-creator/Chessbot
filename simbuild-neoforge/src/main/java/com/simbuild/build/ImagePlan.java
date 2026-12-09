package com.simbuild.build;

import com.simbuild.furniture.Furniture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * A floor plan read from a drawing: one byte per block. The top of the picture points away from you
 * (like holding the plan in front of you), and the plan is centred on the block you click.
 */
public final class ImagePlan {
    private ImagePlan() {}

    public static final byte EMPTY = 0, WALL = 1, WINDOW = 2, DOOR = 3, GARDEN = 4, FLOOR = 5, INSIDE = 6;
    public static final int MAX_W = 128, MAX_H = 192;

    /** Fill enclosed empty areas (not reachable from the edge of the picture) as room interiors. */
    public static void markInside(byte[] g, int w, int h) {
        boolean[] out = new boolean[w * h];
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        for (int x = 0; x < w; x++) { q.add(x); q.add((h - 1) * w + x); }
        for (int y = 0; y < h; y++) { q.add(y * w); q.add(y * w + w - 1); }
        while (!q.isEmpty()) {
            int i = q.poll();
            if (i < 0 || i >= w * h || out[i]) continue;
            byte t = g[i];
            if (t != EMPTY && t != GARDEN) continue;
            out[i] = true;
            int x = i % w, y = i / w;
            if (x > 0) q.add(i - 1);
            if (x < w - 1) q.add(i + 1);
            if (y > 0) q.add(i - w);
            if (y < h - 1) q.add(i + w);
        }
        for (int i = 0; i < w * h; i++) if (g[i] == EMPTY && !out[i]) g[i] = INSIDE;
    }

    private static boolean solidAt(byte[] g, int w, int h, int x, int y) {
        if (x < 0 || y < 0 || x >= w || y >= h) return false;
        byte t = g[y * w + x];
        return t == WALL || t == WINDOW || t == DOOR;
    }

    public static BlockPos cell(BlockPos origin, Direction facing, int w, int h, int x, int y) {
        return Furniture.local(origin, facing, x - w / 2, 0, (h - 1 - y) - h / 2);
    }

    /** Build the plan around the clicked ground block {@code origin}. */
    public static String draw(Edit e, byte[] g, int w, int h, BlockPos origin, Direction facing, BuildSettings s) {
        if (g == null || w <= 0 || h <= 0 || g.length < w * h || w > MAX_W || h > MAX_H) return "Pick a drawing in the catalog first.";
        if (!facing.getAxis().isHorizontal()) facing = Direction.NORTH;
        int hgt = Math.max(2, s.height);
        BlockState wall = s.wall.block.defaultBlockState();
        BlockState glass = s.glass.block.defaultBlockState();
        Direction right = facing.getClockWise();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                byte t = g[y * w + x];
                BlockPos ground = cell(origin, facing, w, h, x, y);
                switch (t) {
                    case WALL -> {
                        for (int k = 1; k <= hgt; k++) e.set(ground.above(k), wall);
                    }
                    case WINDOW -> {
                        e.set(ground.above(1), wall);
                        for (int k = 2; k <= hgt; k++) e.set(ground.above(k), k == hgt && hgt >= 3 ? wall : glass);
                    }
                    case DOOR -> {
                        // a door turned across the wall it sits in
                        boolean wallRunsAcross = solidAt(g, w, h, x - 1, y) || solidAt(g, w, h, x + 1, y);
                        Direction doorFacing = wallRunsAcross ? facing : right;
                        BlockState d = s.wood.door.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, doorFacing)
                                .setValue(BlockStateProperties.DOOR_HINGE, DoorHingeSide.LEFT).setValue(BlockStateProperties.OPEN, false);
                        e.set(ground.above(1), d.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
                        e.set(ground.above(2), d.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
                        for (int k = 3; k <= hgt; k++) e.set(ground.above(k), wall);
                        if (s.imgFloors) e.set(ground, Builder.floorAt(s, ground.getX(), ground.getZ(), 0, 0, 0, 0));
                    }
                    case GARDEN -> {
                        e.set(ground, Blocks.GRASS_BLOCK.defaultBlockState());
                        long r = (ground.asLong() * 0x9E3779B97F4A7C15L) >>> 40;
                        if (r % 100 < 14 && e.peek(ground.above()).canBeReplaced()) e.set(ground.above(), Blocks.POPPY.defaultBlockState());
                        else if (r % 100 < 40 && e.peek(ground.above()).canBeReplaced()) e.set(ground.above(), Blocks.SHORT_GRASS.defaultBlockState());
                    }
                    case FLOOR, INSIDE -> {
                        if (t == FLOOR || s.imgFloors) e.set(ground, Builder.floorAt(s, ground.getX(), ground.getZ(), 0, 0, 0, 0));
                    }
                    default -> {}
                }
            }
        }
        return null;
    }
}

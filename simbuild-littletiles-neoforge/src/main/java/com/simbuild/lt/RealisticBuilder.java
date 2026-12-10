package com.simbuild.lt;

import com.simbuild.api.SimBuildApi;
import com.simbuild.api.SimBuildApi.Request;
import com.simbuild.build.BuildSettings;
import com.simbuild.build.Edit;
import com.simbuild.build.Palette.DoorStyle;
import com.simbuild.build.Palette.Mode;
import com.simbuild.build.Palette.RoofStyle;
import com.simbuild.build.Plans;
import com.simbuild.build.Plans.Box;
import com.simbuild.build.Plans.Footprint;
import com.simbuild.furniture.Furniture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * The "Realistic" build quality. Everything is laid out in world pixels (1/16 block):
 * walls are 4px thick, roofs are 3px shells stepping every 2px, windows get real frames.
 */
public class RealisticBuilder implements SimBuildApi.DetailProvider {
    /** Wall thickness, trim post size, roof shell thickness, roof overhang. */
    static final int WALL = 4, POST = 6, SHELL = 3, OVERHANG = 6;
    private static final BlockState SKIRTING = Blocks.SMOOTH_QUARTZ.defaultBlockState();

    @Override
    public String name() {
        return "Realistic (LittleTiles)";
    }

    @Override
    public boolean supports(Mode mode) {
        return mode == Mode.ROOM || mode == Mode.WALL || mode == Mode.ROOF || mode == Mode.WINDOW || mode == Mode.DOOR;
    }

    @Override
    public String build(ServerPlayer player, Edit edit, Request r) {
        BuildSettings s = r.settings();
        return switch (r.mode()) {
            case ROOM -> room(player, edit, r.a(), r.b(), s);
            case WALL -> wall(player, edit, r.a(), r.b(), s);
            case ROOF -> roof(player, edit, r.a(), s);
            case WINDOW -> window(player, edit, r, s);
            case DOOR -> door(player, edit, r, s);
            default -> "Not supported in realistic mode.";
        };
    }

    @Override
    public String placeFurniture(ServerPlayer player, Edit edit, Furniture furniture, BlockPos origin, Direction facing, Request r) {
        if (furniture instanceof CreationFurniture cf) return cf.place(player, edit, origin, facing, r.settings());
        if (!(furniture instanceof TileFurniture tf)) return "Not a realistic item.";
        int push = 0;
        // Clicked the face of a thin LittleTiles wall: slide the piece back so it sits flush against that face
        // instead of floating in front of the wall cell.
        if (furniture.mount != Furniture.Mount.CEILING && r.side().getAxis().isHorizontal()
                && TileBatch.isTile(edit.level().getBlockState(r.a()))) {
            boolean positive = r.side().getAxisDirection() == Direction.AxisDirection.POSITIVE;
            push = positive ? 16 - r.sub() : r.sub();
        }
        TileBatch batch = new TileBatch(false);
        for (BlockPos c : furniture.cells(origin, facing, r.settings().mirror)) batch.allowClear(c);
        tf.place(batch, origin, facing, r.settings(), push);
        batch.commit(player, edit);
        return null;
    }

    /** A whole model in pixel boxes (the one-house world), placed in 8 x 8 block pieces so no one placement gets huge. */
    @Override
    public String placeTiles(ServerPlayer player, Edit edit, java.util.List<com.simbuild.api.SimBuildApi.TileBox> boxes) {
        final int R = 8 * TileBatch.GRID;
        java.util.Map<Long, TileBatch> regions = new java.util.TreeMap<>();
        for (com.simbuild.api.SimBuildApi.TileBox b : boxes) {
            for (int rx = Math.floorDiv(b.x0(), R); rx <= Math.floorDiv(b.x1() - 1, R); rx++)
                for (int rz = Math.floorDiv(b.z0(), R); rz <= Math.floorDiv(b.z1() - 1, R); rz++) {
                    TileBatch t = regions.computeIfAbsent(((long) rx << 32) | (rz & 0xffffffffL), k -> new TileBatch(true));
                    t.box(b.state(), b.colour() < 0 ? team.creative.creativecore.common.util.mc.ColorUtils.WHITE : 0xFF000000 | b.colour(), Math.max(b.x0(), rx * R), b.y0(), Math.max(b.z0(), rz * R),
                            Math.min(b.x1(), rx * R + R), b.y1(), Math.min(b.z1(), rz * R + R));
                }
        }
        for (TileBatch t : regions.values()) t.commit(player, edit);
        return null;
    }

    // ------------------------------------------------------------------ walls

    private static BlockState wallBlock(BuildSettings s) {
        return s.wall.block.defaultBlockState();
    }

    private static BlockState trimBlock(BuildSettings s) {
        return s.trim.block == null ? null : s.trim.block.defaultBlockState();
    }

    /** True if every cell along this run at floor height already has a wall (so an inner room shares it). */
    private static boolean sideExists(Edit e, int x0, int z0, int x1, int z1, int y) {
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                BlockState st = e.peek(new BlockPos(x, y, z));
                if (!Plans.solid(st) && !Plans.isOpening(st)) return false;
            }
        return true;
    }

    private String room(ServerPlayer player, Edit e, BlockPos a, BlockPos b, BuildSettings s) {
        int height = Plans.roomHeight(e.level(), a, s);
        boolean inside = Plans.insideHeight(e.level(), a) > 0;
        Box box = Plans.dragBox(Mode.ROOM, a, b, height);
        if (box.sx() < 2 || box.sz() < 2) return wall(player, e, a, b, s);

        int X0 = box.x0() * 16, X1 = (box.x1() + 1) * 16, Z0 = box.z0() * 16, Z1 = (box.z1() + 1) * 16;
        int Y0 = box.y0() * 16, Y1 = (box.y1() + 1) * 16;
        int y = box.y0();
        boolean north = !(inside && sideExists(e, box.x0(), box.z0(), box.x1(), box.z0(), y));
        boolean south = !(inside && sideExists(e, box.x0(), box.z1(), box.x1(), box.z1(), y));
        boolean west = !(inside && sideExists(e, box.x0(), box.z0(), box.x0(), box.z1(), y));
        boolean east = !(inside && sideExists(e, box.x1(), box.z0(), box.x1(), box.z1(), y));

        // Clear the inside of the room and lay the floor first (vanilla blocks).
        for (int x = box.x0() + 1; x < box.x1(); x++)
            for (int z = box.z0() + 1; z < box.z1(); z++) {
                for (int yy = box.y0(); yy <= box.y1(); yy++) e.set(new BlockPos(x, yy, z), Blocks.AIR.defaultBlockState());
                if (s.autoFloor) e.set(new BlockPos(x, box.y0() - 1, z), s.floor.block.defaultBlockState());
            }

        TileBatch t = new TileBatch(true);
        BlockState w = wallBlock(s), trim = trimBlock(s);
        int p = trim != null ? POST : 0;
        // Walls hug the outside edge of the room so the inside stays as big as possible.
        if (north) t.box(w, X0 + p, Y0, Z0, X1 - p, Y1, Z0 + WALL);
        if (south) t.box(w, X0 + p, Y0, Z1 - WALL, X1 - p, Y1, Z1);
        int zIn0 = trim != null ? Z0 + POST : Z0 + WALL, zIn1 = trim != null ? Z1 - POST : Z1 - WALL;
        if (!north && trim == null) zIn0 = Z0;
        if (!south && trim == null) zIn1 = Z1;
        if (west) t.box(w, X0, Y0, zIn0, X0 + WALL, Y1, zIn1);
        if (east) t.box(w, X1 - WALL, Y0, zIn0, X1, Y1, zIn1);
        if (trim != null) {
            if (north || west) t.box(trim, X0, Y0, Z0, X0 + POST, Y1, Z0 + POST);
            if (north || east) t.box(trim, X1 - POST, Y0, Z0, X1, Y1, Z0 + POST);
            if (south || west) t.box(trim, X0, Y0, Z1 - POST, X0 + POST, Y1, Z1);
            if (south || east) t.box(trim, X1 - POST, Y0, Z1 - POST, X1, Y1, Z1);
        }
        // Skirting boards along the floor and a crown moulding at the ceiling, 1px proud of the wall.
        int in = WALL, xa = X0 + Math.max(in, p), xb = X1 - Math.max(in, p);
        int za = Z0 + Math.max(in, p) + (trim == null ? 1 : 0), zb = Z1 - Math.max(in, p) - (trim == null ? 1 : 0);
        for (int[] band : new int[][]{{Y0, Y0 + 3}, {Y1 - 2, Y1}}) {
            if (north) t.box(SKIRTING, xa, band[0], Z0 + WALL, xb, band[1], Z0 + WALL + 1);
            if (south) t.box(SKIRTING, xa, band[0], Z1 - WALL - 1, xb, band[1], Z1 - WALL);
            if (west) t.box(SKIRTING, X0 + WALL, band[0], za, X0 + WALL + 1, band[1], zb);
            if (east) t.box(SKIRTING, X1 - WALL - 1, band[0], za, X1 - WALL, band[1], zb);
        }
        t.commit(player, e);
        return null;
    }

    private String wall(ServerPlayer player, Edit e, BlockPos a, BlockPos b, BuildSettings s) {
        Box box = Plans.dragBox(Mode.WALL, a, b, Plans.roomHeight(e.level(), a, s));
        boolean alongX = box.sx() >= box.sz();
        int Y0 = box.y0() * 16, Y1 = (box.y1() + 1) * 16;
        TileBatch t = new TileBatch(true);
        BlockState w = wallBlock(s), trim = trimBlock(s);
        int c0 = 8 - WALL / 2, c1 = 8 + WALL / 2, pc0 = 8 - POST / 2, pc1 = 8 + POST / 2;
        if (alongX) {
            int A0 = box.x0() * 16, A1 = (box.x1() + 1) * 16, z = box.z0() * 16;
            int p = trim != null ? POST : 0;
            t.box(w, A0 + p, Y0, z + c0, A1 - p, Y1, z + c1);
            if (trim != null) {
                t.box(trim, A0, Y0, z + pc0, A0 + POST, Y1, z + pc1);
                t.box(trim, A1 - POST, Y0, z + pc0, A1, Y1, z + pc1);
            }
        } else {
            int A0 = box.z0() * 16, A1 = (box.z1() + 1) * 16, x = box.x0() * 16;
            int p = trim != null ? POST : 0;
            t.box(w, x + c0, Y0, A0 + p, x + c1, Y1, A1 - p);
            if (trim != null) {
                t.box(trim, x + pc0, Y0, A0, x + pc1, Y1, A0 + POST);
                t.box(trim, x + pc0, Y0, A1 - POST, x + pc1, Y1, A1);
            }
        }
        t.commit(player, e);
        return null;
    }

    // ------------------------------------------------------------------ roofs

    private String roof(ServerPlayer player, Edit e, BlockPos clicked, BuildSettings s) {
        Footprint fp = Plans.detect(e.level(), clicked);
        if (fp == null) return "Click the wall of a closed building (max " + Plans.MAX_SPAN + " wide) to add a roof.";
        TileBatch t = new TileBatch(true);
        BlockState roof = s.roof.full.defaultBlockState();
        BlockState fill = wallBlock(s);
        int top = (fp.topY() + 1) * 16;
        switch (s.roofStyle) {
            case GABLE -> pitched(t, fp, roof, fill, top, false);
            case SHED -> pitched(t, fp, roof, fill, top, true);
            case HIP -> hip(t, fp, roof, top);
            case FLAT -> t.box(roof, fp.minX() * 16 - OVERHANG, top, fp.minZ() * 16 - OVERHANG,
                    (fp.maxX() + 1) * 16 + OVERHANG, top + SHELL, (fp.maxZ() + 1) * 16 + OVERHANG);
        }
        t.commit(player, e);
        return null;
    }

    /**
     * Gable or shed roof: a 3px shell stepping up every 2px (45 degrees for gables, half that for sheds),
     * with the gable triangles filled in on the end walls. u runs along the ridge, v across the slope.
     */
    private static void pitched(TileBatch t, Footprint fp, BlockState roof, BlockState fill, int top, boolean shed) {
        boolean alongX = (fp.maxX() - fp.minX()) >= (fp.maxZ() - fp.minZ());
        int wu0 = (alongX ? fp.minX() : fp.minZ()) * 16, wu1 = ((alongX ? fp.maxX() : fp.maxZ()) + 1) * 16;
        int wv0 = (alongX ? fp.minZ() : fp.minX()) * 16, wv1 = ((alongX ? fp.maxZ() : fp.maxX()) + 1) * 16;
        int u0 = wu0 - OVERHANG, u1 = wu1 + OVERHANG, v0 = wv0 - OVERHANG, v1 = wv1 + OVERHANG;
        int step = 2, rise = shed ? 1 : 2;
        int base = top - OVERHANG * rise / step; // so the underside passes the wall top at the wall face
        int cols = shed ? (v1 - v0) / step : (v1 - v0) / 2 / step;

        for (int k = 0; k < cols; k++) {
            int under = base + k * rise;
            int va = v0 + k * step;
            uvBox(t, alongX, roof, u0, under, va, u1, under + SHELL, va + step);
            gableFill(t, alongX, fill, wu0, wu1, wv0, wv1, va, va + step, top, under, shed);
            if (!shed) {
                int vb = v1 - (k + 1) * step;
                uvBox(t, alongX, roof, u0, under, vb, u1, under + SHELL, vb + step);
                gableFill(t, alongX, fill, wu0, wu1, wv0, wv1, vb, vb + step, top, under, false);
            }
        }
        if (!shed) {
            // ridge cap
            int mid = (v0 + v1) / 2, y = base + (cols - 1) * rise + SHELL;
            uvBox(t, alongX, roof, u0, y, mid - 2, u1, y + 2, mid + 2);
        } else {
            // the tall side wall under a shed roof
            for (int k = 0; k < cols; k++) {
                int va = v0 + k * step, under = base + k * rise;
                int a = Math.max(va, wv1 - WALL), b = Math.min(va + step, wv1);
                if (a < b && under > top) uvBox(t, alongX, fill, wu0 + WALL, top, a, wu1 - WALL, under, b);
            }
        }
    }

    /** Fill the triangle on both end walls under one roof column. */
    private static void gableFill(TileBatch t, boolean alongX, BlockState fill, int wu0, int wu1, int wv0, int wv1,
                                  int va, int vb, int top, int under, boolean shed) {
        int a = Math.max(va, wv0), b = Math.min(vb, wv1);
        if (a >= b || under <= top) return;
        uvBox(t, alongX, fill, wu0, top, a, wu0 + WALL, under, b);
        uvBox(t, alongX, fill, wu1 - WALL, top, a, wu1, under, b);
    }

    private static void uvBox(TileBatch t, boolean alongX, BlockState st, int u0, int y0, int v0, int u1, int y1, int v1) {
        if (alongX) t.box(st, u0, y0, v0, u1, y1, v1);
        else t.box(st, v0, y0, u0, v1, y1, u1);
    }

    /** Hip roof: concentric rings stepping in 2px and up 2px until they meet. */
    private static void hip(TileBatch t, Footprint fp, BlockState roof, int top) {
        int x0 = fp.minX() * 16 - OVERHANG, x1 = (fp.maxX() + 1) * 16 + OVERHANG;
        int z0 = fp.minZ() * 16 - OVERHANG, z1 = (fp.maxZ() + 1) * 16 + OVERHANG;
        int y = top - OVERHANG;
        while (true) {
            if (x1 - x0 <= 4 || z1 - z0 <= 4) {
                t.box(roof, x0, y, z0, x1, y + SHELL, z1);
                return;
            }
            t.box(roof, x0, y, z0, x1, y + SHELL, z0 + 2);
            t.box(roof, x0, y, z1 - 2, x1, y + SHELL, z1);
            t.box(roof, x0, y, z0 + 2, x0 + 2, y + SHELL, z1 - 2);
            t.box(roof, x1 - 2, y, z0 + 2, x1, y + SHELL, z1 - 2);
            x0 += 2; x1 -= 2; z0 += 2; z1 -= 2; y += 2;
        }
    }

    // ------------------------------------------------------------------ windows & doors

    /** The wall slab under the cursor, as [min, max) pixels along the face's axis. */
    private static int[] slab(Edit e, BlockPos clicked, Direction side, int sub) {
        Direction.Axis n = side.getAxis();
        int cell = (n == Direction.Axis.X ? clicked.getX() : clicked.getZ()) * 16;
        if (!TileBatch.isTile(e.level().getBlockState(clicked))) return new int[]{cell, cell + 16};
        int face = cell + sub;
        int d0 = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? face - WALL : face;
        d0 = Math.max(cell, Math.min(cell + 16 - WALL, d0));
        return new int[]{d0, d0 + WALL};
    }

    /** Box given as (along, y, depth) ranges; along is the wall's horizontal axis. */
    private static void wallBox(TileBatch t, Direction.Axis n, BlockState st, int a0, int y0, int d0, int a1, int y1, int d1) {
        if (n == Direction.Axis.X) t.box(st, d0, y0, a0, d1, y1, a1);
        else t.box(st, a0, y0, d0, a1, y1, d1);
    }

    private String window(ServerPlayer player, Edit e, Request r, BuildSettings s) {
        Direction side = r.side();
        if (!side.getAxis().isHorizontal()) return "Click the side of a wall to place a window.";
        if (!Plans.solid(e.peek(r.a()))) return "Windows go into walls.";
        Box wb = Plans.windowBox(r.a(), side, s.window.w, s.window.h, s.windowRaise);
        Direction.Axis n = side.getAxis();
        int[] d = slab(e, r.a(), side, r.sub());
        int A0 = (n == Direction.Axis.X ? wb.z0() : wb.x0()) * 16, A1 = ((n == Direction.Axis.X ? wb.z1() : wb.x1()) + 1) * 16;
        int Y0 = wb.y0() * 16, Y1 = (wb.y1() + 1) * 16;

        TileBatch t = new TileBatch(false);
        // knock out the wall where the window goes
        for (int x = wb.x0(); x <= wb.x1(); x++)
            for (int y = wb.y0(); y <= wb.y1(); y++)
                for (int z = wb.z0(); z <= wb.z1(); z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (Plans.solid(e.peek(p))) {
                        e.set(p, Blocks.AIR.defaultBlockState());
                        t.allowClear(p);
                    }
                }

        BlockState frame = s.wood.planks.defaultBlockState(), glass = s.glass.full.defaultBlockState();
        int F = 2;
        wallBox(t, n, frame, A0, Y0, d[0], A0 + F, Y1, d[1]);
        wallBox(t, n, frame, A1 - F, Y0, d[0], A1, Y1, d[1]);
        wallBox(t, n, frame, A0 + F, Y1 - F, d[0], A1 - F, Y1, d[1]);
        wallBox(t, n, frame, A0 + F, Y0, d[0], A1 - F, Y0 + F, d[1]);

        // glass in the middle of the wall, split by 2px glazing bars at each block boundary
        int g = (d[0] + d[1]) / 2;
        int[] as = splits(A0 + F, A1 - F, A0, s.window.w), ys = splits(Y0 + F, Y1 - F, Y0, s.window.h);
        for (int i = 0; i + 1 < as.length; i += 2)
            for (int j = 0; j + 1 < ys.length; j += 2)
                wallBox(t, n, glass, as[i], ys[j], g, as[i + 1], ys[j + 1], g + 1);
        for (int i = 1; i + 1 < as.length; i += 2) wallBox(t, n, frame, as[i], Y0 + F, g - 1, as[i + 1], Y1 - F, g + 2);
        for (int j = 1; j + 1 < ys.length; j += 2)
            for (int i = 0; i + 1 < as.length; i += 2) wallBox(t, n, frame, as[i], ys[j], g - 1, as[i + 1], ys[j + 1], g + 2);

        boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        int out = positive ? d[1] : d[0];
        int o0 = positive ? out : out - 2, o1 = positive ? out + 2 : out;
        if (s.frame.sill()) wallBox(t, n, frame, A0 - 1, Y0 - 2, o0, A1 + 1, Y0, o1);
        if (s.frame.shutters()) {
            int s0 = positive ? out : out - 1, s1 = s0 + 1;
            int sw = Math.max(5, (A1 - A0) / 2 - 1);
            wallBox(t, n, frame, A0 - 1 - sw, Y0, s0, A0 - 1, Y1, s1);
            wallBox(t, n, frame, A1 + 1, Y0, s0, A1 + 1 + sw, Y1, s1);
        }
        t.commit(player, e);
        return null;
    }

    /**
     * Boundaries splitting [lo, hi) at each block edge into alternating glass panes and 2px glazing bars:
     * [b0,b1) pane, [b1,b2) bar, [b2,b3) pane, ...
     */
    private static int[] splits(int lo, int hi, int cellStart, int cells) {
        int[] b = new int[cells * 2];
        int idx = 0;
        b[idx++] = lo;
        for (int i = 1; i < cells; i++) {
            int m = cellStart + i * 16;
            b[idx++] = m - 1;
            b[idx++] = m + 1;
        }
        b[idx] = hi;
        return b;
    }

    private String door(ServerPlayer player, Edit e, Request r, BuildSettings s) {
        Direction side = r.side();
        if (!side.getAxis().isHorizontal()) return "Click the side of a wall to place a door.";
        if (!Plans.solid(e.peek(r.a()))) return "Doors go into walls.";
        DoorStyle style = s.door;
        Box db = Plans.doorBox(e.level(), r.a(), side, style);
        Direction.Axis n = side.getAxis();
        int[] d = slab(e, r.a(), side, r.sub());
        int A0 = (n == Direction.Axis.X ? db.z0() : db.x0()) * 16, A1 = ((n == Direction.Axis.X ? db.z1() : db.x1()) + 1) * 16;
        int Y0 = db.y0() * 16, Y1 = (db.y1() + 1) * 16;

        TileBatch t = new TileBatch(false);
        for (int x = db.x0(); x <= db.x1(); x++)
            for (int y = db.y0(); y <= db.y1(); y++)
                for (int z = db.z0(); z <= db.z1(); z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    e.set(p, Blocks.AIR.defaultBlockState());
                    t.allowClear(p);
                }

        BlockState casing = s.wood.planks.defaultBlockState();
        // architrave: 2px wide, 1px proud of the wall on both faces
        int c0 = d[0] - 1, c1 = d[1] + 1;
        wallBox(t, n, casing, A0 - 2, Y0, c0, A0, Y1 + 2, c1);
        wallBox(t, n, casing, A1, Y0, c0, A1 + 2, Y1 + 2, c1);
        wallBox(t, n, casing, A0, Y1, c0, A1, Y1 + 2, c1);

        if (style == DoorStyle.ARCH) {
            // round off the top corners of the archway
            BlockState w = wallBlock(s);
            wallBox(t, n, w, A0, Y1 - 2, d[0], A0 + 4, Y1, d[1]);
            wallBox(t, n, w, A0, Y1 - 4, d[0], A0 + 2, Y1 - 2, d[1]);
            wallBox(t, n, w, A1 - 4, Y1 - 2, d[0], A1, Y1, d[1]);
            wallBox(t, n, w, A1 - 2, Y1 - 4, d[0], A1, Y1 - 2, d[1]);
        }
        if (style == DoorStyle.SINGLE || style == DoorStyle.DOUBLE) {
            Direction facing = Plans.doorFacing(side);
            Direction grow = facing.getClockWise();
            BlockPos first = Plans.doorBase(e.level(), r.a());
            placeDoor(e, first, facing, s.wood.door, DoorHingeSide.LEFT);
            if (style == DoorStyle.DOUBLE) placeDoor(e, first.relative(grow), facing, s.wood.door, DoorHingeSide.RIGHT);
        }
        t.commit(player, e);
        return null;
    }

    private static void placeDoor(Edit e, BlockPos base, Direction facing, Block door, DoorHingeSide hinge) {
        BlockState st = door.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                .setValue(BlockStateProperties.DOOR_HINGE, hinge)
                .setValue(BlockStateProperties.OPEN, false);
        e.set(base, st.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
        e.set(base.above(), st.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        if (!Plans.solid(e.peek(base.below()))) e.set(base.below(), Blocks.STONE_BRICKS.defaultBlockState());
    }
}

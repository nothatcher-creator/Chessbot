package com.simbuild.lt;

import com.simbuild.build.BuildSettings;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.Specs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Furniture built from 1/16th-block boxes. Boxes are in local pixels: r to the right, y up,
 * f away from the player; local cell (0,0,0) spans [0,16) on each axis.
 */
public class TileFurniture extends Furniture {
    public record Part(int r0, int y0, int f0, int r1, int y1, int f1, String spec) {}

    public final List<Part> parts = new ArrayList<>();

    public TileFurniture(String id, String name, String icon, Category cat, Mount mount) {
        super(id, name, icon, cat, mount);
    }

    public void add(Part p) {
        parts.add(p);
        include(Math.floorDiv(p.r0(), 16), Math.floorDiv(p.y0(), 16), Math.floorDiv(p.f0(), 16));
        include(Math.floorDiv(p.r1() - 1, 16), Math.floorDiv(p.y1() - 1, 16), Math.floorDiv(p.f1() - 1, 16));
    }

    @Override
    protected String materialText() {
        StringBuilder b = new StringBuilder(iconSpec);
        for (Part p : parts) b.append(' ').append(p.spec());
        return b.toString();
    }

    @Override
    public boolean detailed() {
        return true;
    }

    /** The same boxes {@link #place} would make, in blocks relative to the origin cell's corner (for previews). */
    @Override
    public java.util.List<com.simbuild.furniture.PreviewBox> previewBoxes(Direction facing, BuildSettings s) {
        TileBatchPreview p = new TileBatchPreview();
        place(p, BlockPos.ZERO, facing, s, 0);
        return p.boxes;
    }

    /** Collects boxes instead of placing them. */
    static class TileBatchPreview extends TileBatch {
        final java.util.List<com.simbuild.furniture.PreviewBox> boxes = new java.util.ArrayList<>();

        TileBatchPreview() {
            super(false);
        }

        @Override
        public void box(BlockState state, int x0, int y0, int z0, int x1, int y1, int z1) {
            if (state == null || x0 >= x1 || y0 >= y1 || z0 >= z1) return;
            boxes.add(new com.simbuild.furniture.PreviewBox(x0 / 16f, y0 / 16f, z0 / 16f, x1 / 16f, y1 / 16f, z1 / 16f, state, -1));
        }
    }

    /**
     * Add this piece to a batch. {@code pushPx} moves everything that many pixels along {@code facing}
     * (used to sit wall items flush against a thin LittleTiles wall).
     */
    public void place(TileBatch batch, BlockPos origin, Direction facing, BuildSettings s, int pushPx) {
        Direction right = facing.getClockWise();
        int shift = shiftR() * 16;
        int bx = origin.getX() * 16, by = origin.getY() * 16, bz = origin.getZ() * 16;
        for (Part p : parts) {
            BlockState st = Specs.state(Specs.expand(p.spec(), facing, s, s.mirror));
            if (st == null) continue;
            int r0 = p.r0() + shift, r1 = p.r1() + shift;
            if (s.mirror) {
                // flip about the centre of the origin cell (same as the cell mirroring in Furniture.mapR)
                int m0 = 16 - r1, m1 = 16 - r0;
                r0 = m0;
                r1 = m1;
            }
            // rotate about the centre of the origin cell: world = 8 + (r-8)*right + (f-8)*facing
            int ax = 8 + (r0 - 8) * right.getStepX() + (p.f0() - 8) * facing.getStepX();
            int az = 8 + (r0 - 8) * right.getStepZ() + (p.f0() - 8) * facing.getStepZ();
            int bxx = 8 + (r1 - 8) * right.getStepX() + (p.f1() - 8) * facing.getStepX();
            int bzz = 8 + (r1 - 8) * right.getStepZ() + (p.f1() - 8) * facing.getStepZ();
            int px = pushPx * facing.getStepX(), pz = pushPx * facing.getStepZ();
            batch.box(st,
                    bx + Math.min(ax, bxx) + px, by + p.y0(), bz + Math.min(az, bzz) + pz,
                    bx + Math.max(ax, bxx) + px, by + p.y1(), bz + Math.max(az, bzz) + pz);
        }
    }
}

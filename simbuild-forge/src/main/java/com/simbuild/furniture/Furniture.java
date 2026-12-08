package com.simbuild.furniture;

import com.simbuild.build.BuildSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * A catalog item. Defined in local coordinates: r = to the player's right, y = up,
 * f = away from the player. Local cell (0,0,0) is where you click.
 */
public abstract class Furniture {
    public enum Category {
        LIVING("Living"), BEDROOM("Bedroom"), KITCHEN("Kitchen"), BATHROOM("Bathroom"), DINING("Dining"),
        OFFICE("Office"), LIGHTING("Lights"), DECOR("Decor"), STORAGE("Storage"), OUTDOOR("Outdoor"), FUN("Fun"),
        STREET("Street"), HOUSES("Houses"), SHOPS("Shops & Public"), VEHICLES("Vehicles"), BRIDGES("Bridges & Highways"), LANDMARKS("Landmarks"), KIT("Kit Pieces"), ANIMATED("Animated"), SAVED("My Builds");
        public final String label;
        Category(String label) { this.label = label; }
    }

    public enum Mount { FLOOR, WALL, CEILING }

    public final String id, name, iconSpec;
    public final Category category;
    public final Mount mount;
    /** A sub-group within the category (the theme of a Kit Piece), or "" for none. */
    public String group = "";
    /** Bounding box in local cells, before centring. */
    protected int minR = Integer.MAX_VALUE, maxR = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE,
            minF = Integer.MAX_VALUE, maxF = Integer.MIN_VALUE;

    protected Furniture(String id, String name, String iconSpec, Category category, Mount mount) {
        this.id = id;
        this.name = name;
        this.iconSpec = iconSpec;
        this.category = category;
        this.mount = mount;
    }

    public abstract boolean detailed();

    protected void include(int r, int y, int f) {
        minR = Math.min(minR, r); maxR = Math.max(maxR, r);
        minY = Math.min(minY, y); maxY = Math.max(maxY, y);
        minF = Math.min(minF, f); maxF = Math.max(maxF, f);
    }

    public int width() { return maxR - minR + 1; }
    public int height() { return maxY - minY + 1; }
    public int depth() { return maxF - minF + 1; }

    /** Shift applied to r so the piece is centred on the clicked cell. */
    public int shiftR() {
        return -(minR + (maxR - minR) / 2);
    }

    public static BlockPos local(BlockPos origin, Direction facing, int r, int y, int f) {
        Direction right = facing.getClockWise();
        return origin.relative(right, r).relative(facing, f).above(y);
    }

    /** Local r after centring, and mirrored (flipped left/right) if asked. */
    public int mapR(int r, boolean mirror) {
        int c = r + shiftR();
        return mirror ? -c : c;
    }

    /** Every cell this piece could occupy (used for the preview and the "is there room?" check). */
    public List<BlockPos> cells(BlockPos origin, Direction facing, boolean mirror) {
        List<BlockPos> out = new ArrayList<>();
        for (int r = minR; r <= maxR; r++)
            for (int y = minY; y <= maxY; y++)
                for (int f = minF; f <= maxF; f++) out.add(local(origin, facing, mapR(r, mirror), y, f));
        return out;
    }

    public List<BlockPos> cells(BlockPos origin, Direction facing) {
        return cells(origin, facing, false);
    }

    /**
     * Sub-block boxes to draw for previews (LittleTiles items), relative to {@code origin}'s corner.
     * Whole-block furniture returns an empty list and uses {@link #previewBlocks} instead.
     */
    public List<PreviewBox> previewBoxes(Direction facing, BuildSettings s) {
        return List.of();
    }

    /** States to draw for the catalog/ghost preview, keyed by local-to-world position. Empty if not previewable. */
    public java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> previewBlocks(BlockPos origin, Direction facing, BuildSettings s) {
        return java.util.Map.of();
    }

    public ItemStack icon(BuildSettings s) {
        return Specs.item(Specs.expand(iconSpec, Direction.NORTH, s));
    }
}

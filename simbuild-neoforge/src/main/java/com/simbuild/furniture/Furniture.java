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
    /** The build's front (door, garage door) is on its far side as you place it, so it's turned round to face a road. */
    public boolean frontAway = false;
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

    /** The blocks it's made of, as text (block ids or specs), for colour and material search. */
    protected String materialText() {
        return iconSpec;
    }

    private volatile String tags;

    private static final String[] COLOURS = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "light_gray", "gray",
            "cyan", "purple", "blue", "brown", "green", "red", "black"};
    private static final String[] WOODS = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "crimson", "warped", "bamboo"};
    private static final String[] MATERIALS = {"stone", "brick", "quartz", "glass", "iron", "gold", "copper", "concrete", "terracotta", "wool",
            "sandstone", "deepslate", "blackstone", "prismarine", "andesite", "diorite", "granite", "calcite", "mud", "lantern", "candle", "leaves", "flower"};

    /**
     * Words to search by: the name, room and theme, plus colours and materials it's made of, a rough size,
     * and a style guess (modern / rustic / fancy), so "red", "small modern" or "oak table" all work.
     */
    public String tags() {
        String t = tags;
        if (t != null) return t;
        StringBuilder b = new StringBuilder();
        b.append(name).append(' ').append(id.replace('_', ' ')).append(' ').append(category.label).append(' ').append(category.name()).append(' ').append(group).append(' ');
        String m;
        try {
            m = materialText();
        } catch (RuntimeException e) {
            m = "";
        }
        if (m.length() > 400_000) m = m.substring(0, 400_000);
        m = m.toLowerCase(java.util.Locale.ROOT);
        for (String c : COLOURS) {
            if (!m.contains(c)) continue;
            if (c.equals("gray") && !m.replace("light_gray", "").contains("gray")) continue;
            if (c.equals("blue") && !m.replace("light_blue", "").contains("blue")) continue;
            b.append(c.replace('_', ' ')).append(' ');
            if (c.contains("gray")) b.append("grey ");
        }
        // fabric and wood are your choice, so those pieces come in every colour and wood
        if (m.contains("$color") || m.contains("$colour")) {
            b.append("fabric colourful colorful ");
            for (String c : COLOURS) b.append(c.replace('_', ' ')).append(' ');
        }
        boolean wood = m.contains("$wood") || m.contains("$log") || m.contains("planks") || m.contains("_log");
        if (m.contains("$wood") || m.contains("$log") || m.contains("$stripped")) for (String w : WOODS) b.append(w.replace('_', ' ')).append(' ');
        for (String w : WOODS) if (m.contains(w + "_")) { b.append(w.replace('_', ' ')).append(' '); wood = true; }
        if (wood) b.append("wood wooden ");
        for (String x : MATERIALS) if (m.contains(x)) b.append(x).append(' ');
        // style: modern = concrete/quartz/glass/iron and few logs; rustic = logs, barrels, lanterns; fancy = gold, quartz pillars, chandeliers
        int modern = 0, rustic = 0;
        for (String x : new String[]{"concrete", "quartz", "glass", "iron", "smooth", "white", "black"}) if (m.contains(x)) modern++;
        for (String x : new String[]{"_log", "$log", "barrel", "lantern", "stripped", "hay", "cobble", "spruce", "campfire"}) if (m.contains(x)) rustic++;
        String n = (name + " " + group).toLowerCase(java.util.Locale.ROOT);
        if (n.contains("modern")) modern += 3;
        if (n.contains("rustic") || n.contains("farm") || n.contains("cabin") || n.contains("log")) rustic += 3;
        if (modern >= 2 && modern > rustic) b.append("modern contemporary ");
        if (rustic >= 2 && rustic >= modern) b.append("rustic country cosy cozy ");
        if (m.contains("gold") || n.contains("royal") || n.contains("chandelier") || n.contains("grand")) b.append("fancy luxury ");
        if (minR <= maxR) {
            int big = Math.max(width(), depth()), h = height();
            if (big <= 1 && h <= 2) b.append("small tiny ");
            else if (big >= 6 || h >= 5) b.append("large big ");
            else b.append("medium ");
        }
        b.append(switch (category) {
            case LIGHTING -> "light lamp lighting ";
            case OUTDOOR -> "garden yard outside ";
            case STREET -> "road city town ";
            case VEHICLES -> "car transport ";
            case HOUSES -> "home building ";
            case SHOPS -> "store shop public ";
            case KIT -> "kit piece wall ";
            case ANIMATED -> "littletiles creation ";
            default -> "";
        });
        b.append(mount.name()).append(' ');
        t = b.toString().toLowerCase(java.util.Locale.ROOT);
        tags = t;
        return t;
    }

    /** True if every word of the search is somewhere in the tags. */
    public boolean matches(String query) {
        String t = tags();
        for (String w : query.toLowerCase(java.util.Locale.ROOT).trim().split("\\s+")) {
            if (w.isEmpty()) continue;
            if (w.equals("grey")) w = "gray";
            if (w.equals("colour") || w.equals("color")) w = "colo";
            if (!t.contains(w)) return false;
        }
        return true;
    }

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

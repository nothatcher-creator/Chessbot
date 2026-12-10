package com.simbuild.lt;

import com.simbuild.build.BuildSettings;
import com.simbuild.build.Edit;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.PreviewBox;
import com.simbuild.furniture.Specs;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.creative.creativecore.common.util.math.base.Facing;
import team.creative.creativecore.common.util.math.transformation.Rotation;
import team.creative.littletiles.common.action.exception.LittleActionException;
import team.creative.littletiles.common.block.little.tile.group.LittleGroup;
import team.creative.littletiles.common.block.little.tile.group.LittleGroupAbsolute;
import team.creative.littletiles.common.math.vec.LittleVec;
import team.creative.littletiles.common.math.vec.LittleVecGrid;
import team.creative.littletiles.common.placement.Placement;
import team.creative.littletiles.common.placement.PlacementPreview;
import team.creative.littletiles.common.placement.mode.PlacementMode;

import java.util.*;

/**
 * A LittleTiles creation imported from LittleTiles' own text export (the SNBT you get from a blueprint),
 * placed exactly as built - including animated parts like doors and lids. The text may use
 * {@code $wood} and {@code $color} tokens so the catalog's wood/fabric choices apply.
 *
 * <p>The export is treated as facing a viewer on its south side (front towards +z); R turns it.</p>
 */
public class CreationFurniture extends Furniture {
    private static final Logger LOG = LoggerFactory.getLogger("SimBuild-LT");

    private final String snbt;
    private final ItemStack iconStack;
    /** Parsed tags and preview geometry, per expanded text. */
    private final Map<String, Parsed> cache = new HashMap<>();

    private record Box(int x0, int y0, int z0, int x1, int y1, int z1, String block, int color, int grid) {}

    record Parsed(CompoundTag tag, List<Box> boxes, int grid, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {}

    public CreationFurniture(String id, String name, String iconSpec, Category cat, String snbt) {
        this(id, name, iconSpec, cat, Mount.FLOOR, snbt);
    }

    public CreationFurniture(String id, String name, String iconSpec, Category cat, Mount mount, String snbt) {
        super(id, name, iconSpec, cat, mount);
        this.snbt = snbt;
        // the export's own header gives its size instantly; only read the whole thing if it has none
        Parsed p = header(snbt);
        if (p == null) p = parse(snbt.replace("$stripped", "stripped_oak_log").replace("$log", "oak_log").replace("$wood", "oak").replace("$color", "white"));
        if (p == null) throw new IllegalArgumentException("Couldn't read LittleTiles export for " + id);
        // cells in our local frame: r = +x, f = away from the viewer = -z
        int g = p.grid;
        int nx = Math.floorDiv(p.maxX - 1, g) - Math.floorDiv(p.minX, g) + 1;
        int ny = Math.floorDiv(p.maxY - 1, g) - Math.floorDiv(p.minY, g) + 1;
        int nz = Math.floorDiv(p.maxZ - 1, g) - Math.floorDiv(p.minZ, g) + 1;
        for (int x = 0; x < nx; x++)
            for (int y = 0; y < ny; y++)
                for (int z = 0; z < nz; z++) include(x, y, nz - 1 - z);
        this.iconStack = iconSpec.isEmpty() ? new ItemStack(net.minecraft.world.item.Items.ARMOR_STAND) : Specs.item(iconSpec);
    }

    @Override
    protected String materialText() {
        return iconSpec + " " + snbt;
    }

    @Override
    public boolean detailed() {
        return true;
    }

    @Override
    public ItemStack icon(BuildSettings s) {
        return iconStack.copy();
    }

    private String expand(BuildSettings s) {
        return snbt.replace("$stripped", "stripped_" + s.furnWood.log).replace("$log", s.furnWood.log)
                .replace("$wood", s.furnWood.id).replace("$color", s.fabric.dye.getName());
    }

    /**
     * For previews and bounds. Big creations only keep their simplified preview in memory (no tag),
     * so a catalog full of whole houses stays light; {@link #full} reads the real thing when placing.
     */
    private Parsed parsed(BuildSettings s) {
        // huge builds aren't repainted in previews (that would mean re-reading them on every colour change)
        boolean paint = painted(s) && !big();
        String key = (snbt.contains("$") ? s.furnWood.id + "|" + s.fabric.dye.getName() : "") + (paint ? "|paint:" + paintTarget(s) : "");
        synchronized (cache) {
            Parsed p = cache.get(key);
            if (p != null) return p;
        }
        Parsed p = read(s, paint);
        if (p != null && p.boxes.size() > PREVIEW_LIMIT)
            p = new Parsed(null, simplify(p), p.grid, p.minX, p.minY, p.minZ, p.maxX, p.maxY, p.maxZ);
        synchronized (cache) {
            if (cache.size() > 8) cache.clear();
            cache.put(key, p);
        }
        return p;
    }

    /**
     * Read grid, min and size from the top level of an export without parsing it (LittleTiles writes these
     * for the whole creation, moving parts included). Null if they aren't there.
     */
    static Parsed header(String t) {
        int depth = 0, grid = -1;
        int[] min = null, size = null;
        boolean quoted = false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (quoted) {
                if (c == '\\') i++;
                else if (c == '"') quoted = false;
                continue;
            }
            switch (c) {
                case '"' -> quoted = true;
                case '{', '[' -> depth++;
                case '}', ']' -> depth--;
                default -> {
                    if (depth != 1 || (i > 0 && Character.isLetterOrDigit(t.charAt(i - 1)))) continue;
                    if (t.startsWith("grid:", i)) grid = headerInt(t, i + 5);
                    else if (t.startsWith("min:[I;", i)) min = headerInts(t, i + 7);
                    else if (t.startsWith("size:[I;", i)) size = headerInts(t, i + 8);
                }
            }
            if (grid > 0 && min != null && size != null)
                return new Parsed(null, List.of(), grid, min[0], min[1], min[2], min[0] + size[0], min[1] + size[1], min[2] + size[2]);
        }
        return null;
    }

    private static int headerInt(String t, int at) {
        int e = at;
        while (e < t.length() && (Character.isDigit(t.charAt(e)) || t.charAt(e) == '-')) e++;
        try {
            return Integer.parseInt(t.substring(at, e));
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static int[] headerInts(String t, int at) {
        int e = t.indexOf(']', at);
        if (e < 0) return null;
        String[] p = t.substring(at, e).split(",");
        if (p.length != 3) return null;
        try {
            return new int[]{Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())};
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** True for exports big enough that their preview is worth preparing ahead of time. */
    boolean big() {
        return snbt.length() > 200_000;
    }

    /** Prepare the default preview now (called from a background thread at startup). */
    void warm() {
        parsed(new BuildSettings());
    }

    /** Everything, for placing. */
    private Parsed full(BuildSettings s) {
        Parsed p = parsed(s);
        if (p == null) return null;
        // a painted placement needs the painted tiles even if the preview wasn't painted
        return p.tag != null && (!painted(s) || !big()) ? p : read(s, painted(s));
    }

    /** True for road cars and trucks, which take a random real car colour (set by the "car" index flag, or a cp_car_ id). */
    public boolean car = false;
    /** The body colour to repaint (RGB), when the biggest colour isn't the body; -1 to work it out. */
    public int bodyColour = -1;

    /** Cars take a random real car colour (when that's on); anything can be repainted in the fabric colour. */
    private boolean vehicle(BuildSettings s) {
        return (car || id.startsWith("cp_car_")) && s.randomCars && s.carPaint >= 0;
    }

    private boolean painted(BuildSettings s) {
        return vehicle(s) || s.paint;
    }

    private int paintTarget(BuildSettings s) {
        return vehicle(s) ? s.carPaint & 0xFFFFFF : s.fabric.dye.getTextureDiffuseColor() & 0xFFFFFF;
    }

    /** Parse with the wood/colour choices filled in, repainted if asked. */
    private Parsed read(BuildSettings s, boolean paintIt) {
        Parsed p = parse(expand(s));
        if (p == null || !paintIt) return p;
        int target = paintTarget(s);
        Paint paint = new Paint(p, target, vehicle(s) ? bodyColour : -1);
        if (paint.main < 0) return p;
        List<Box> boxes = new ArrayList<>(p.boxes.size());
        for (Box b : p.boxes) boxes.add(new Box(b.x0, b.y0, b.z0, b.x1, b.y1, b.z1, b.block, paint.map(b.block, b.color), b.grid));
        repaint(p.tag, paint);
        return new Parsed(p.tag, boxes, p.grid, p.minX, p.minY, p.minZ, p.maxX, p.maxY, p.maxZ);
    }

    /**
     * Repainting: the build's main colour (whatever covers the most volume) and colours close to it take the new
     * colour, keeping their light and shade; everything else (glass, tyres, trim in other colours) stays as it is.
     */
    static final class Paint {
        final int main, target;

        Paint(Parsed p, int target) {
            this(p, target, -1);
        }

        Paint(Parsed p, int target, int forcedMain) {
            this.target = target;
            if (forcedMain >= 0) { this.main = forcedMain; return; }
            Map<Integer, Long> volume = new HashMap<>();
            for (Box b : p.boxes) {
                int k = key(b.block, b.color);
                if (k < 0) continue;
                long m = p.grid / Math.max(1, b.grid);
                volume.merge(k, (long) (b.x1 - b.x0) * (b.y1 - b.y0) * (b.z1 - b.z0) * m * m * m, Long::sum);
            }
            int best = -1;
            long bestV = 0;
            for (Map.Entry<Integer, Long> e : volume.entrySet()) if (e.getValue() > bestV) { bestV = e.getValue(); best = e.getKey(); }
            this.main = best;
        }

        /** The colour a tile shows as RGB, or -1 if it can't be repainted. */
        static int key(String block, int color) {
            if (block.contains("glass") || block.contains("light") || block.contains("lantern")) return -1;
            if (color != -1) return color & 0xFFFFFF;
            String b = block.startsWith("minecraft:") ? block.substring(10) : block;
            return b.startsWith("white_") || b.equals("quartz_block") || b.equals("smooth_quartz") || b.equals("snow_block") || b.equals("calcite")
                    ? 0xFFFFFF : -1;
        }

        private static double lum(int rgb) {
            return 0.299 * (rgb >> 16 & 255) + 0.587 * (rgb >> 8 & 255) + 0.114 * (rgb & 255);
        }

        int map(String block, int color) {
            int k = key(block, color);
            if (k < 0 || main < 0) return color;
            int dr = (k >> 16 & 255) - (main >> 16 & 255), dg = (k >> 8 & 255) - (main >> 8 & 255), db = (k & 255) - (main & 255);
            if (dr * dr + dg * dg + db * db > 48 * 48) return color;
            double shade = lum(k) / Math.max(1, lum(main));
            int r = Math.min(255, (int) Math.round((target >> 16 & 255) * shade)), g = Math.min(255, (int) Math.round((target >> 8 & 255) * shade)),
                    b = Math.min(255, (int) Math.round((target & 255) * shade));
            int alpha = color == -1 ? 0xFF000000 : color & 0xFF000000;
            return alpha | r << 16 | g << 8 | b;
        }
    }

    /** Apply a repaint to an export's tiles (colours are stored as one-number entries before the boxes they colour). */
    private static void repaint(CompoundTag group, Paint p) {
        CompoundTag tiles = group.getCompound("t");
        for (String block : new ArrayList<>(tiles.getAllKeys())) {
            ListTag list = tiles.getList(block, Tag.TAG_INT_ARRAY);
            if (list.isEmpty()) continue;
            ListTag out = new ListTag();
            if (list.getIntArray(0).length != 1) {
                int m = p.map(block, -1);
                if (m != -1) out.add(new net.minecraft.nbt.IntArrayTag(new int[]{m}));
            }
            for (Tag t : list) {
                int[] a = ((net.minecraft.nbt.IntArrayTag) t).getAsIntArray();
                out.add(a.length == 1 ? new net.minecraft.nbt.IntArrayTag(new int[]{p.map(block, a[0])}) : t);
            }
            tiles.put(block, out);
        }
        for (Tag c : group.getList("c", Tag.TAG_COMPOUND)) repaint((CompoundTag) c, p);
    }

    /** Read an export and collect its boxes (root and all children) for previews and bounds. */
    static Parsed parse(String text) {
        try {
            return parse(TagParser.parseTag(text.trim()));
        } catch (Exception e) {
            LOG.error("Bad LittleTiles export", e);
            return null;
        }
    }

    static Parsed parse(CompoundTag tag) {
        try {
            int rootGrid = tag.contains("grid") ? tag.getInt("grid") : 16;
            List<Box> boxes = new ArrayList<>();
            collect(tag, rootGrid, boxes);
            if (boxes.isEmpty()) return null;
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (Box b : boxes) {
                // normalise everything to the root grid
                int k = rootGrid / Math.max(1, b.grid);
                minX = Math.min(minX, b.x0 * k); minY = Math.min(minY, b.y0 * k); minZ = Math.min(minZ, b.z0 * k);
                maxX = Math.max(maxX, b.x1 * k); maxY = Math.max(maxY, b.y1 * k); maxZ = Math.max(maxZ, b.z1 * k);
            }
            return new Parsed(tag, boxes, rootGrid, minX, minY, minZ, maxX, maxY, maxZ);
        } catch (Exception e) {
            LOG.error("Bad LittleTiles export", e);
            return null;
        }
    }

    private static void collect(CompoundTag group, int parentGrid, List<Box> out) {
        int grid = group.contains("grid") ? group.getInt("grid") : parentGrid;
        CompoundTag tiles = group.getCompound("t");
        for (String block : tiles.getAllKeys()) {
            ListTag list = tiles.getList(block, Tag.TAG_INT_ARRAY);
            int color = -1;
            for (int i = 0; i < list.size(); i++) {
                int[] a = list.getIntArray(i);
                if (a.length == 1) color = a[0];
                else if (a.length >= 6) out.add(new Box(a[0], a[1], a[2], a[3], a[4], a[5], block, color, grid));
            }
        }
        for (Tag c : group.getList("c", Tag.TAG_COMPOUND)) collect((CompoundTag) c, grid, out);
    }

    private static int turns(Direction facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /** Where the item's footprint starts, relative to the origin cell, once it has been turned. */
    private BlockPos cornerOffset(Direction facing) {
        int mx = Integer.MAX_VALUE, my = Integer.MAX_VALUE, mz = Integer.MAX_VALUE;
        for (BlockPos c : cells(BlockPos.ZERO, facing)) {
            mx = Math.min(mx, c.getX()); my = Math.min(my, c.getY()); mz = Math.min(mz, c.getZ());
        }
        return new BlockPos(mx, my, mz);
    }

    @Override
    public List<PreviewBox> previewBoxes(Direction facing, BuildSettings s) {
        Parsed p = parsed(s);
        if (p == null) return List.of();
        int g = p.grid;
        int cellsX = Math.floorDiv(p.maxX - 1, g) - Math.floorDiv(p.minX, g) + 1, cellsZ = Math.floorDiv(p.maxZ - 1, g) - Math.floorDiv(p.minZ, g) + 1;
        float w = cellsX, d = cellsZ;
        // centre the export inside its cells, measured from the cell grid it sits on
        float ox = (Math.floorDiv(p.minX, g) * g) / (float) g, oz = (Math.floorDiv(p.minZ, g) * g) / (float) g, oy = (Math.floorDiv(p.minY, g) * g) / (float) g;
        int k = turns(facing);
        BlockPos corner = cornerOffset(facing);
        List<Box> boxes = p.boxes;
        List<PreviewBox> out = new ArrayList<>(boxes.size());
        for (Box b : boxes) {
            int m = g / Math.max(1, b.grid);
            float x0 = b.x0 * m / (float) g - ox, x1 = b.x1 * m / (float) g - ox;
            float z0 = b.z0 * m / (float) g - oz, z1 = b.z1 * m / (float) g - oz;
            float y0 = b.y0 * m / (float) g - oy, y1 = b.y1 * m / (float) g - oy;
            float W = w, D = d;
            for (int i = 0; i < k; i++) {
                // clockwise (north -> east) about the footprint: (x, z) -> (D - z, x)
                float nx0 = D - z1, nx1 = D - z0, nz0 = x0, nz1 = x1;
                x0 = nx0; x1 = nx1; z0 = nz0; z1 = nz1;
                float t = W; W = D; D = t;
            }
            BlockState st = previewState(b.block);
            out.add(new PreviewBox(corner.getX() + x0, corner.getY() + y0, corner.getZ() + z0,
                    corner.getX() + x1, corner.getY() + y1, corner.getZ() + z1, st, b.color));
        }
        return out;
    }

    private static final int PREVIEW_LIMIT = 3000;
    /**
     * Huge creations (whole houses, big trees) are previewed as merged half-block voxels, or whole-block
     * voxels if that's still too many, so the catalog and ghost previews stay smooth. Placing uses every tile.
     */
    private static List<Box> simplify(Parsed q) {
        int g = q.grid;
        List<Box> out = voxels(q, Math.max(1, g / 2));
        return out.size() > 4000 ? voxels(q, g) : out;
    }

    private static List<Box> voxels(Parsed q, int step) {
        int g = q.grid;
        int nx = Math.floorDiv(q.maxX - q.minX + step - 1, step) + 1, ny = Math.floorDiv(q.maxY - q.minY + step - 1, step) + 1,
                nz = Math.floorDiv(q.maxZ - q.minZ + step - 1, step) + 1;
        Box[] vox = new Box[nx * ny * nz];
        for (Box b : q.boxes) {
            int m = g / Math.max(1, b.grid);
            int x0 = b.x0 * m - q.minX, x1 = b.x1 * m - q.minX, y0 = b.y0 * m - q.minY, y1 = b.y1 * m - q.minY, z0 = b.z0 * m - q.minZ, z1 = b.z1 * m - q.minZ;
            // a voxel takes the first tile that touches it (so thin panels and wires still show)
            for (int vx = Math.max(0, x0 / step); vx < nx && vx * step < x1; vx++)
                for (int vy = Math.max(0, y0 / step); vy < ny && vy * step < y1; vy++)
                    for (int vz = Math.max(0, z0 / step); vz < nz && vz * step < z1; vz++) {
                        int i = (vy * nz + vz) * nx + vx;
                        if (vox[i] == null) vox[i] = b;
                    }
        }
        List<Box> out = new ArrayList<>();
        for (int vy = 0; vy < ny; vy++)
            for (int vz = 0; vz < nz; vz++)
                for (int vx = 0; vx < nx; vx++) {
                    Box b = vox[(vy * nz + vz) * nx + vx];
                    if (b == null) continue;
                    int end = vx;
                    // merge runs of the same block along x
                    while (end + 1 < nx) {
                        Box n = vox[(vy * nz + vz) * nx + end + 1];
                        if (n == null || !n.block.equals(b.block) || n.color != b.color) break;
                        end++;
                    }
                    out.add(new Box(q.minX + vx * step, q.minY + vy * step, q.minZ + vz * step,
                            q.minX + (end + 1) * step, q.minY + (vy + 1) * step, q.minZ + (vz + 1) * step, b.block, b.color, g));
                    vx = end;
                }
        return out;
    }

    private static BlockState previewState(String block) {
        if (block.contains("water")) return Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
        BlockState st = Specs.state(block.startsWith("minecraft:") ? block.substring(10) : block);
        return st == null || st.isAir() ? Blocks.WHITE_CONCRETE.defaultBlockState() : st;
    }

    /** Place it with LittleTiles itself, so animations and structures work. */
    public String place(ServerPlayer player, Edit edit, BlockPos origin, Direction facing, BuildSettings s) {
        Parsed p = full(s);
        if (p == null) return "This creation couldn't be read.";
        for (BlockPos c : cells(origin, facing)) edit.touch(c);
        BlockPos at = origin.offset(cornerOffset(facing));
        int k = turns(facing);
        CompoundTag tag = p.tag.copy();
        edit.then(() -> {
            try {
                LittleGroup group = LittleGroup.load(tag);
                Rotation rot = Rotation.getRotation(net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
                for (int i = 0; i < k; i++) group.transform(rot.getMatrix(), new LittleVec(0, 0, 0));
                // shift so the creation sits at the corner of its cells, keeping its offset inside the cell
                Parsed q = parse(LittleGroup.save(group));
                if (q != null) {
                    int g = q.grid;
                    int dx = -Math.floorDiv(q.minX, g) * g, dy = -Math.floorDiv(q.minY, g) * g, dz = -Math.floorDiv(q.minZ, g) * g;
                    group.move(new LittleVecGrid(new LittleVec(dx, dy, dz), group.getGrid()));
                }
                LittleGroupAbsolute abs = new LittleGroupAbsolute(at, group);
                PlacementPreview preview = PlacementPreview.absolute(edit.level(), PlacementMode.getStructureDefault(), abs);
                if (new Placement((team.creative.littletiles.common.action.source.LittleActionSource) player, preview).place() == null)
                    player.displayClientMessage(Component.literal("LittleTiles couldn't place that here").withStyle(ChatFormatting.RED), true);
            } catch (LittleActionException ex) {
                player.displayClientMessage(Component.literal("LittleTiles: " + ex.getMessage()).withStyle(ChatFormatting.RED), true);
            } catch (RuntimeException ex) {
                LOG.error("Placing creation failed", ex);
                player.displayClientMessage(Component.literal("LittleTiles placement failed, see log").withStyle(ChatFormatting.RED), true);
            }
        });
        return null;
    }
}

package com.simbuild.world;

import com.google.gson.JsonObject;
import com.simbuild.api.SimBuildApi.TileBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * One real building, modelled in 1/16-block pixels for the one-house world: walls, storeys, windows, doorways,
 * stairs and the real roof shape, in the colours and materials OpenStreetMap gives. When the map knows nothing but
 * the outline, it's a plain shell (walls, a doorway and a simple roof) to finish yourself.
 *
 * <p>Everything is in world pixels (block x = px / 16). One map metre is one block.
 */
public final class HouseModel {
    private HouseModel() {}

    public static final int PX = 16;

    /** A volume of the building: the whole outline, or one mapped building part. Heights are metres above the ground. */
    public record Vol(double[][] ring, double minH, double wallTop, String roof, double roofH, int levels,
                      Mat wall, Mat roofMat, boolean ground) {}

    /** A material: the block, an RGB tint for its tiles (-1 for none) and a friendly name for the summary. */
    public record Mat(BlockState state, int colour, String name) {
        static Mat of(BlockState s) {
            return new Mat(s, -1, BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().replace('_', ' '));
        }
    }

    /** The full block to use for a tinted box when there are no tiles (nearest wall or roof swatch). */
    public static BlockState plain(TileBox b) {
        if (b.colour() < 0) return b.state();
        Swatch[] all = new Swatch[WALLS.length + ROOFS.length];
        System.arraycopy(WALLS, 0, all, 0, WALLS.length);
        System.arraycopy(ROOFS, 0, all, WALLS.length, ROOFS.length);
        return block(nearest(all, b.colour()));
    }

    private static String material(String id) {
        return switch (id) {
            case "bricks" -> "brick";
            case "stone_bricks" -> "stone";
            case "smooth_sandstone", "sandstone" -> "sandstone";
            case "spruce_planks", "dark_oak_planks", "birch_planks", "oak_planks" -> "wood";
            case "light_gray_concrete", "gray_concrete" -> "concrete";
            case "iron_block" -> "metal";
            case "light_blue_stained_glass", "glass" -> "glass";
            case "mud_bricks" -> "mud brick";
            case "quartz_block" -> "marble";
            case "deepslate_tiles" -> "slate";
            case "red_terracotta" -> "clay tile";
            case "weathered_copper" -> "copper";
            case "hay_block" -> "thatch";
            case "moss_block" -> "green";
            case "white_concrete" -> "white";
            default -> id.replace('_', ' ');
        };
    }

    /** "dark grey" stays as written; "#a1b2c3" becomes "painted". */
    private static String colourName(String v) {
        return v.trim().startsWith("#") ? "painted" : v.trim().replace('_', ' ').toLowerCase(java.util.Locale.ROOT).replaceFirst("^(dark|light)(?=[a-z])", "$1 ");
    }

    private static final BlockState TINTABLE = Blocks.WHITE_CONCRETE.defaultBlockState();

    static Mat wallMat(JsonObject t) {
        String mat = tag(t, "building:material");
        String raw = tag(t, "building:colour");
        int c = colour(raw);
        String id = wallBlock(t);
        boolean painted = c >= 0 && (mat.isEmpty() || mat.equals("plaster") || mat.equals("wood") || mat.equals("concrete")
                || mat.equals("render") || mat.equals("stucco") || mat.equals("vinyl") || mat.equals("siding"));
        if (painted) return new Mat(TINTABLE, c, colourName(raw));
        return new Mat(block(id), -1, material(id));
    }

    static Mat roofMat(JsonObject t, boolean flat) {
        String raw = tag(t, "roof:colour");
        int c = colour(raw);
        if (c >= 0) return new Mat(TINTABLE, c, colourName(raw));
        String id = roofBlock(t, flat);
        return new Mat(block(id), -1, material(id));
    }

    /** What was built and what it was built from, for the player. */
    public record Result(List<TileBox> boxes, String summary, boolean shell, double[] door, int minX, int minZ, int maxX, int maxZ) {}

    /**
     * The building as the map gives it.
     * @param outline the outer ring in blocks (x east, z south), closed or not
     * @param parts building:part outlines with their own tags (may be empty)
     * @param entrances mapped entrance points in blocks
     * @param roadDir which way the nearest road is (0-3 = N E S W), for the doorway when no entrance is mapped
     * @param groundY the top of the ground the building stands on (the house starts one block up)
     */
    public record Spec(double[][] outline, JsonObject tags, List<double[][]> parts, List<JsonObject> partTags, List<double[]> entrances,
                       int roadDir, int groundY, boolean windows, boolean floors, boolean doors) {}

    // ------------------------------------------------------------------ tags

    private static String tag(JsonObject t, String k) {
        return t != null && t.has(k) && t.get(k).isJsonPrimitive() ? t.get(k).getAsString().trim().toLowerCase(Locale.ROOT) : "";
    }

    /** A length in metres ("12", "12 m", "40'", "12.5"), or NaN. */
    static double metres(String v) {
        if (v.isEmpty()) return Double.NaN;
        try {
            boolean feet = v.endsWith("'") || v.endsWith("ft");
            double d = Double.parseDouble(v.replaceAll("[^0-9.]", ""));
            return feet ? d * 0.3048 : d;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static double num(String v) {
        try {
            return v.isEmpty() ? Double.NaN : Double.parseDouble(v.replaceAll("[^0-9.]", ""));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** Keys that say something about how the building looks. None at all = just a shell. */
    private static final String[] INFO = {"building:levels", "height", "roof:shape", "roof:levels", "roof:height", "building:material",
            "building:colour", "roof:colour", "roof:material", "building:min_level", "min_height"};

    static int infoCount(JsonObject t) {
        int n = 0;
        for (String k : INFO) if (!tag(t, k).isEmpty()) n++;
        return n;
    }

    static boolean houseLike(String type) {
        return switch (type) {
            case "house", "detached", "bungalow", "semidetached_house", "residential", "terrace", "farm", "cabin", "garage", "shed",
                 "hut", "static_caravan", "farm_auxiliary", "barn", "church", "chapel" -> true;
            default -> false;
        };
    }

    // ------------------------------------------------------------------ materials

    private static BlockState block(String id) {
        var b = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(id));
        return b == null || b == Blocks.AIR ? Blocks.WHITE_CONCRETE.defaultBlockState() : b.defaultBlockState();
    }

    private record Swatch(String block, int rgb) {}

    private static final Swatch[] WALLS = {
            new Swatch("white_concrete", 0xCFD5D6), new Swatch("white_terracotta", 0xD1B2A1), new Swatch("light_gray_concrete", 0x7D7D73),
            new Swatch("gray_concrete", 0x36393D), new Swatch("bricks", 0x966153), new Swatch("stone_bricks", 0x7A797A),
            new Swatch("sandstone", 0xD8CB9B), new Swatch("yellow_terracotta", 0xBA8523), new Swatch("orange_terracotta", 0xA15325),
            new Swatch("red_terracotta", 0x8F3D2E), new Swatch("brown_terracotta", 0x4D3323), new Swatch("light_blue_terracotta", 0x716C89),
            new Swatch("cyan_terracotta", 0x565B5B), new Swatch("green_terracotta", 0x4C532A), new Swatch("lime_terracotta", 0x677535),
            new Swatch("pink_terracotta", 0xA14E4E), new Swatch("birch_planks", 0xC0AF79), new Swatch("spruce_planks", 0x725430),
            new Swatch("dark_oak_planks", 0x422B14), new Swatch("quartz_block", 0xEBE5DE), new Swatch("mud_bricks", 0x89674F),
            new Swatch("light_blue_concrete", 0x2489C7), new Swatch("blue_concrete", 0x2C2E8F), new Swatch("yellow_concrete", 0xF0AF15),
            new Swatch("red_concrete", 0x8E2020), new Swatch("green_concrete", 0x495B24), new Swatch("smooth_sandstone", 0xDFD6AA),
    };

    private static final Swatch[] ROOFS = {
            new Swatch("deepslate_tiles", 0x363637), new Swatch("gray_concrete", 0x36393D), new Swatch("black_concrete", 0x080A0F),
            new Swatch("red_terracotta", 0x8F3D2E), new Swatch("brown_terracotta", 0x4D3323), new Swatch("bricks", 0x966153),
            new Swatch("light_gray_concrete", 0x7D7D73), new Swatch("white_concrete", 0xCFD5D6), new Swatch("blue_terracotta", 0x4A3B5B),
            new Swatch("green_terracotta", 0x4C532A), new Swatch("weathered_copper", 0x6C996E), new Swatch("orange_terracotta", 0xA15325),
            new Swatch("dark_oak_planks", 0x422B14), new Swatch("spruce_planks", 0x725430), new Swatch("cyan_terracotta", 0x565B5B),
    };

    private static final Map<String, Integer> NAMED = Map.ofEntries(
            Map.entry("white", 0xF2F2F2), Map.entry("black", 0x151515), Map.entry("grey", 0x808080), Map.entry("gray", 0x808080),
            Map.entry("darkgrey", 0x4A4A4A), Map.entry("darkgray", 0x4A4A4A), Map.entry("lightgrey", 0xC0C0C0), Map.entry("lightgray", 0xC0C0C0),
            Map.entry("silver", 0xB8B8B8), Map.entry("red", 0xA03028), Map.entry("darkred", 0x6A1A16), Map.entry("maroon", 0x6A1A16),
            Map.entry("brown", 0x6B4A30), Map.entry("tan", 0xC8A878), Map.entry("beige", 0xDDCFA8), Map.entry("cream", 0xEFE6C8),
            Map.entry("yellow", 0xE8C840), Map.entry("orange", 0xD07830), Map.entry("pink", 0xE0A0A8), Map.entry("green", 0x4E7A3A),
            Map.entry("darkgreen", 0x2C4A2A), Map.entry("blue", 0x3A5AA0), Map.entry("lightblue", 0x90B8E0), Map.entry("navy", 0x1E2A5A),
            Map.entry("terracotta", 0xB0603A), Map.entry("sandybrown", 0xF4A460), Map.entry("ivory", 0xFFFFF0), Map.entry("khaki", 0xC3B091),
            Map.entry("olive", 0x6B6B2A), Map.entry("teal", 0x2E7A7A), Map.entry("purple", 0x6A3A8A), Map.entry("gold", 0xD4AF37));

    /** "#a1b2c3", "#abc", "red", "dark grey" -> RGB, or -1. */
    static int colour(String v) {
        if (v.isEmpty()) return -1;
        String s = v.replace(" ", "").replace("_", "").replace("-", "");
        if (s.startsWith("#")) {
            try {
                if (s.length() == 4) {
                    int r = Integer.parseInt(s.substring(1, 2), 16), g = Integer.parseInt(s.substring(2, 3), 16), b = Integer.parseInt(s.substring(3, 4), 16);
                    return r * 17 << 16 | g * 17 << 8 | b * 17;
                }
                if (s.length() >= 7) return Integer.parseInt(s.substring(1, 7), 16);
            } catch (NumberFormatException ignored) {
                return -1;
            }
            return -1;
        }
        Integer c = NAMED.get(s);
        return c == null ? -1 : c;
    }

    private static String nearest(Swatch[] list, int rgb) {
        String best = list[0].block;
        long bd = Long.MAX_VALUE;
        for (Swatch w : list) {
            int dr = (w.rgb >> 16 & 255) - (rgb >> 16 & 255), dg = (w.rgb >> 8 & 255) - (rgb >> 8 & 255), db = (w.rgb & 255) - (rgb & 255);
            long d = 3L * dr * dr + 4L * dg * dg + 2L * db * db;
            if (d < bd) { bd = d; best = w.block; }
        }
        return best;
    }

    static String wallBlock(JsonObject t) {
        String mat = tag(t, "building:material");
        int c = colour(tag(t, "building:colour"));
        String byMat = switch (mat) {
            case "brick", "bricks" -> "bricks";
            case "stone", "granite" -> "stone_bricks";
            case "sandstone" -> "sandstone";
            case "limestone" -> "smooth_sandstone";
            case "wood", "timber_framing", "timber", "log" -> "spruce_planks";
            case "concrete", "cement_block", "reinforced_concrete" -> "light_gray_concrete";
            case "metal", "steel", "aluminium" -> "iron_block";
            case "glass", "mirror" -> "light_blue_stained_glass";
            case "adobe", "mud", "clay" -> "mud_bricks";
            case "marble" -> "quartz_block";
            default -> "";
        };
        // a mapped colour wins for painted or rendered walls; a brick or stone wall keeps its material unless the colour is far off
        if (c >= 0 && (byMat.isEmpty() || mat.equals("plaster") || mat.equals("wood") || mat.equals("concrete")
                || mat.equals("render") || mat.equals("stucco") || mat.equals("vinyl") || mat.equals("siding"))) return nearest(WALLS, c);
        if (!byMat.isEmpty()) return byMat;
        return switch (mat) {
            case "plaster", "render", "stucco", "vinyl", "siding" -> "white_concrete";
            default -> "white_concrete";
        };
    }

    static String roofBlock(JsonObject t, boolean flat) {
        int c = colour(tag(t, "roof:colour"));
        if (c >= 0) return nearest(ROOFS, c);
        return switch (tag(t, "roof:material")) {
            case "roof_tiles", "tile", "tiles", "clay" -> "red_terracotta";
            case "slate", "stone" -> "deepslate_tiles";
            case "metal", "tin", "steel", "zinc" -> "light_gray_concrete";
            case "copper" -> "weathered_copper";
            case "thatch" -> "hay_block";
            case "tar_paper", "asphalt", "bitumen", "roofing_felt", "asphalt_shingle", "shingles" -> "gray_concrete";
            case "concrete", "gravel" -> "light_gray_concrete";
            case "glass" -> "glass";
            case "wood", "wood_shingles" -> "spruce_planks";
            case "grass", "plants" -> "moss_block";
            default -> flat ? "light_gray_concrete" : "deepslate_tiles";
        };
    }

    // ------------------------------------------------------------------ geometry helpers

    /** Smallest-area rectangle around a ring: centre, unit long axis, half length, half width. */
    record Box2(double cx, double cz, double ux, double uz, double hl, double hw) {
        double u(double x, double z) { return (x - cx) * ux + (z - cz) * uz; }
        double v(double x, double z) { return -(x - cx) * uz + (z - cz) * ux; }
    }

    static Box2 obb(double[][] r) {
        Box2 best = null;
        double bestA = Double.MAX_VALUE;
        int n = r.length;
        for (int i = 0; i < n; i++) {
            double[] a = r[i], b = r[(i + 1) % n];
            double dx = b[0] - a[0], dz = b[1] - a[1], len = Math.hypot(dx, dz);
            if (len < 1e-6) continue;
            double ux = dx / len, uz = dz / len;
            double u0 = Double.MAX_VALUE, u1 = -Double.MAX_VALUE, v0 = Double.MAX_VALUE, v1 = -Double.MAX_VALUE;
            for (double[] p : r) {
                double u = p[0] * ux + p[1] * uz, v = -p[0] * uz + p[1] * ux;
                u0 = Math.min(u0, u); u1 = Math.max(u1, u); v0 = Math.min(v0, v); v1 = Math.max(v1, v);
            }
            double area = (u1 - u0) * (v1 - v0);
            if (area < bestA - 1e-9) {
                bestA = area;
                double cu = (u0 + u1) / 2, cv = (v0 + v1) / 2;
                double cx = cu * ux - cv * uz, cz = cu * uz + cv * ux;
                double hl = (u1 - u0) / 2, hw = (v1 - v0) / 2;
                best = hl >= hw ? new Box2(cx, cz, ux, uz, hl, hw) : new Box2(cx, cz, -uz, ux, hw, hl);
            }
        }
        return best == null ? new Box2(0, 0, 1, 0, 1, 1) : best;
    }

    static boolean insidePoly(double[][] r, double x, double z) {
        boolean in = false;
        for (int i = 0, j = r.length - 1; i < r.length; j = i++) {
            if ((r[i][1] > z) != (r[j][1] > z) && x < (r[j][0] - r[i][0]) * (z - r[i][1]) / (r[j][1] - r[i][1]) + r[i][0]) in = !in;
        }
        return in;
    }

    /** Distance to the nearest edge and which edge it is, with how far along it. */
    private static double edgeDist(double[][] r, double x, double z, double[] out) {
        double best = Double.MAX_VALUE;
        for (int i = 0; i < r.length; i++) {
            double[] a = r[i], b = r[(i + 1) % r.length];
            double dx = b[0] - a[0], dz = b[1] - a[1], l2 = dx * dx + dz * dz;
            double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / l2));
            double px = a[0] + dx * t - x, pz = a[1] + dz * t - z, d = Math.sqrt(px * px + pz * pz);
            if (d < best) {
                best = d;
                if (out != null) { out[0] = i; out[1] = t * Math.sqrt(l2); out[2] = Math.sqrt(l2); }
            }
        }
        return best;
    }

    /** Drop the repeated closing point and points closer than a few centimetres, and make it run clockwise on screen. */
    static double[][] clean(double[][] ring) {
        List<double[]> pts = new ArrayList<>();
        for (double[] p : ring) {
            if (!pts.isEmpty() && Math.hypot(p[0] - pts.get(pts.size() - 1)[0], p[1] - pts.get(pts.size() - 1)[1]) < 0.05) continue;
            pts.add(p);
        }
        while (pts.size() > 1 && Math.hypot(pts.get(0)[0] - pts.get(pts.size() - 1)[0], pts.get(0)[1] - pts.get(pts.size() - 1)[1]) < 0.05)
            pts.remove(pts.size() - 1);
        return pts.toArray(new double[0][]);
    }

    static double area(double[][] r) {
        double a = 0;
        for (int i = 0; i < r.length; i++) {
            double[] p = r[i], q = r[(i + 1) % r.length];
            a += p[0] * q[1] - q[0] * p[1];
        }
        return Math.abs(a) / 2;
    }

    // ------------------------------------------------------------------ the model

    /** Wall thickness, foundation height, roof thickness, eaves overhang (pixels). */
    private static final int WT = 4, FOUND = 5, RT = 3, EAVES = 6;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    public static Result build(Spec spec) {
        JsonObject t = spec.tags() == null ? new JsonObject() : spec.tags();
        String type = tag(t, "building");
        boolean hasParts = !spec.parts().isEmpty();
        int info = infoCount(t);
        for (JsonObject pt : spec.partTags()) info += infoCount(pt);
        if (!spec.entrances().isEmpty()) info++;
        boolean shell = info == 0 && !hasParts;

        List<Vol> vols = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        if (hasParts) {
            for (int i = 0; i < spec.parts().size(); i++) {
                double[][] r = clean(spec.parts().get(i));
                if (r.length >= 3 && area(r) >= 1) vols.add(vol(r, spec.partTags().get(i), t, false, notes));
            }
            notes.add(spec.parts().size() + " mapped parts");
        }
        double[][] outline = clean(spec.outline());
        if (vols.isEmpty()) vols.add(vol(outline, t, t, shell, notes));

        Model m = new Model(spec, shell);
        for (Vol v : vols) m.add(v);
        m.door(outline, vols.get(0));
        m.stairs(vols.get(0));
        List<TileBox> boxes = m.boxes();

        StringBuilder sb = new StringBuilder();
        if (shell) sb.append("OpenStreetMap only has this building's outline, so it's a plain shell to finish yourself");
        else {
            Vol v = vols.get(0);
            sb.append(v.levels()).append(v.levels() == 1 ? " storey" : " storeys");
            sb.append(", ").append(v.wall().name()).append(" walls");
            if (!v.roof().equals("flat")) sb.append(", ").append(v.roofMat().name()).append(' ').append(v.roof().replace('_', ' ')).append(" roof");
            else sb.append(v.roofMat().colour() >= 0 ? ", " + v.roofMat().name() + " flat roof" : ", flat roof");
            for (String n : notes) sb.append(", ").append(n);
            if (!spec.entrances().isEmpty()) sb.append(", ").append(spec.entrances().size()).append(spec.entrances().size() == 1 ? " mapped entrance" : " mapped entrances");
        }
        return new Result(boxes, sb.toString(), shell, m.doorOut, m.minX, m.minZ, m.maxX, m.maxZ);
    }

    /** Heights, roof and materials for one volume, from its own tags (falling back to the building's). */
    private static Vol vol(double[][] ring, JsonObject t, JsonObject building, boolean shell, List<String> notes) {
        String type = tag(building, "building");
        Box2 b = obb(ring);
        double levelsTag = num(tag(t, "building:levels"));
        double minLevel = num(tag(t, "building:min_level"));
        double height = metres(tag(t, "height"));
        double minH = metres(tag(t, "min_height"));
        if (Double.isNaN(minH)) minH = Double.isNaN(minLevel) ? 0 : minLevel * 3;
        String roof = tag(t, "roof:shape");
        if (roof.isEmpty() || roof.equals("yes")) {
            // OpenStreetMap's default is flat, but unmapped houses almost always have a pitched roof
            if (houseLike(type) || type.equals("yes") && area(ring) < 250) roof = b.hl > b.hw * 1.25 ? "gabled" : "hipped";
            else roof = "flat";
        }
        roof = switch (roof) {
            case "gable" -> "gabled";
            case "hip" -> "hipped";
            case "pyramid" -> "pyramidal";
            case "side_hipped", "side_half-hipped" -> "hipped";
            case "crosspitched" -> "hipped";
            case "saltbox" -> "gabled";
            case "half_hipped" -> "half-hipped";
            default -> roof;
        };
        boolean flat = roof.equals("flat");
        double roofH = metres(tag(t, "roof:height"));
        if (Double.isNaN(roofH)) {
            double rl = num(tag(t, "roof:levels"));
            if (!Double.isNaN(rl) && rl > 0) roofH = rl * 2.6;
        }
        if (Double.isNaN(roofH)) roofH = switch (roof) {
            case "flat" -> 0;
            case "dome", "onion" -> Math.min(b.hw, 12);
            case "cone" -> Math.min(b.hw * 2.0, 15);
            case "skillion" -> Math.min(b.hw * 0.45, 3);
            default -> Math.min(b.hw * 0.7, 6); // about 35 degrees
        };
        if (flat) roofH = 0;
        int levels;
        double wallTop;
        if (!Double.isNaN(levelsTag) && levelsTag > 0) {
            levels = (int) Math.round(levelsTag);
            wallTop = !Double.isNaN(height) ? Math.max(minH + 2, height - roofH) : minH + levels * 3.0 + 0.3;
        } else if (!Double.isNaN(height)) {
            wallTop = Math.max(minH + 2, height - roofH);
            levels = Math.max(1, (int) Math.floor((wallTop - minH) / 3.0 + 0.2));
        } else {
            levels = shell || houseLike(type) ? 1 : 2;
            wallTop = minH + levels * 3.0 + 0.3;
        }
        Mat wall = shell ? Mat.of(block("white_concrete")) : wallMat(t.has("building:colour") || t.has("building:material") ? t : building);
        Mat rm = shell ? Mat.of(block(flat ? "light_gray_concrete" : "gray_concrete"))
                : roofMat(t.has("roof:colour") || t.has("roof:material") ? t : building, flat);
        return new Vol(ring, minH, wallTop, roof, roofH, levels, wall, rm, minH <= 0.01);
    }

    /** Pixel columns being painted, then turned into boxes. */
    private static final class Model {
        final Spec spec;
        final boolean shell;
        final int y0;
        /** per column (packed x,z): a list of [y0, y1, state index] layers painted in order (later wins) */
        final Map<Long, List<int[]>> cols = new HashMap<>();
        final List<Mat> states = new ArrayList<>();
        final Map<Mat, Integer> stateIdx = new HashMap<>();
        double[] doorOut;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        Vol first;
        double[][] firstRing;
        int floorTop, storey;
        final List<int[]> stairCols = new ArrayList<>();

        final BlockState found = block("stone_bricks"), floorMat = block("oak_planks"), frame = block("white_concrete"),
                glass = block("glass"), sill = block("smooth_stone"), stairMat = block("oak_planks"), light = block("glowstone"),
                ceiling = block("white_concrete"), dark = block("dark_oak_planks");

        Model(Spec spec, boolean shell) {
            this.spec = spec;
            this.shell = shell;
            this.y0 = (spec.groundY() + 1) * PX;
        }

        int idx(Mat s) {
            return stateIdx.computeIfAbsent(s, k -> { states.add(k); return states.size() - 1; });
        }

        void paint(int x, int z, int ya, int yb, BlockState s) {
            paint(x, z, ya, yb, s == null ? null : Mat.of(s));
        }

        void paint(int x, int z, int ya, int yb, Mat s) {
            if (yb <= ya) return;
            cols.computeIfAbsent(((long) x << 32) | (z & 0xffffffffL), k -> new ArrayList<>()).add(new int[]{ya, yb, s == null ? -1 : idx(s)});
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }

        void add(Vol v) {
            double[][] r = new double[v.ring().length][];
            for (int i = 0; i < r.length; i++) r[i] = new double[]{v.ring()[i][0] * PX, v.ring()[i][1] * PX};
            if (first == null) { first = v; firstRing = r; }
            Box2 b = obb(r);
            boolean flat = v.roof().equals("flat");
            int base = y0 + (int) Math.round(v.minH() * PX);
            int fTop = v.ground() ? y0 + FOUND : base;
            int top = y0 + (int) Math.round(v.wallTop() * PX);
            int levels = Math.max(1, v.levels());
            int sh = Math.max(36, (top - fTop) / levels);
            if (first == v) { floorTop = fTop; storey = sh; }
            double roofH = v.roofH() * PX;
            int margin = flat ? 2 : EAVES + 1;
            double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z0 = Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
            for (double[] p : r) { x0 = Math.min(x0, p[0]); x1 = Math.max(x1, p[0]); z0 = Math.min(z0, p[1]); z1 = Math.max(z1, p[1]); }
            // the furthest any point is inside, for hipped roofs and domes
            double dmax = 0;
            double cx = 0, cz = 0;
            int nIn = 0;
            for (int x = (int) Math.floor(x0); x <= (int) Math.ceil(x1); x += 2)
                for (int z = (int) Math.floor(z0); z <= (int) Math.ceil(z1); z += 2) {
                    if (!insidePoly(r, x + 0.5, z + 0.5)) continue;
                    dmax = Math.max(dmax, edgeDist(r, x + 0.5, z + 0.5, null));
                    cx += x + 0.5; cz += z + 0.5; nIn++;
                }
            if (nIn == 0) return;
            cx /= nIn; cz /= nIn;
            double rmax = 0;
            for (double[] p : r) rmax = Math.max(rmax, Math.hypot(p[0] - cx, p[1] - cz));
            double[] e = new double[3];
            // roof surface heights first (the gable walls rise to meet them)
            for (int x = (int) Math.floor(x0) - margin; x <= (int) Math.ceil(x1) + margin; x++)
                for (int z = (int) Math.floor(z0) - margin; z <= (int) Math.ceil(z1) + margin; z++) {
                    double px = x + 0.5, pz = z + 0.5;
                    boolean in = insidePoly(r, px, pz);
                    double d = edgeDist(r, px, pz, e);
                    double sd = in ? d : -d;
                    if (sd < -margin) continue;
                    int edge = (int) e[0];
                    double along = e[1], len = e[2];
                    if (in || sd >= -1.5) {
                        // foundation under the walls (a pixel proud of them) and the ground floor inside
                        if (v.ground()) {
                            if (sd < WT) paint(x, z, y0, fTop, found);
                            else {
                                paint(x, z, y0, fTop - 2, found);
                                paint(x, z, fTop - 2, fTop, floorMat);
                            }
                        }
                    }
                    double hr = roofHeight(v.roof(), roofH, b, px, pz, sd, dmax, cx, cz, rmax);
                    if (in && sd < WT) {
                        // the wall, up to the roof on gable ends
                        int wallEnd = top;
                        if (!flat && hr > RT) wallEnd = top + (int) Math.floor(hr) - RT + 1;
                        if (flat) wallEnd = top + 5; // parapet
                        paint(x, z, fTop, wallEnd, v.wall());
                        if (!shell && spec.windows()) windows(x, z, sd, along, len, fTop, sh, levels, top, v);
                    } else if (in) {
                        // upper floors, and a ceiling under a pitched roof
                        if (!shell && spec.floors())
                            for (int k = 1; k < levels; k++) paint(x, z, fTop + k * sh - 2, fTop + k * sh, floorMat);
                        if (flat) paint(x, z, top - RT, top, v.roofMat());
                        else if (!shell) paint(x, z, top - 2, top, ceiling);
                    }
                    // sills just outside the wall
                    if (!in && sd >= -2 && !shell && spec.windows()) sills(x, z, along, len, fTop, sh, levels, top);
                    // the roof surface
                    if (!flat && sd >= -EAVES) {
                        int s = top + (int) Math.floor(hr);
                        int low = s - RT + 1;
                        // no gaps on steep slopes: reach down to the lowest neighbour
                        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                            double n = roofHeight(v.roof(), roofH, b, px + o[0], pz + o[1],
                                    insidePoly(r, px + o[0], pz + o[1]) ? edgeDist(r, px + o[0], pz + o[1], null) : -edgeDist(r, px + o[0], pz + o[1], null),
                                    dmax, cx, cz, rmax);
                            low = Math.min(low, top + (int) Math.floor(n));
                        }
                        low = Math.max(low, s - 12);
                        if (in && sd >= WT) low = Math.max(low, top);
                        paint(x, z, low, s + 1, v.roofMat());
                    }
                }
            // a light in the middle of each storey
            if (!shell && insidePoly(r, cx, cz) && edgeDist(r, cx, cz, null) > WT + 6) {
                int lx = (int) Math.floor(cx) - 2, lz = (int) Math.floor(cz) - 2;
                for (int k = 0; k < levels; k++) {
                    int ceil = k + 1 < levels ? fTop + (k + 1) * sh - 2 : (flat ? top - RT : top - 2);
                    for (int x = lx; x < lx + 4; x++) for (int z = lz; z < lz + 4; z++) paint(x, z, ceil - 1, ceil, light);
                }
            }
        }

        /** Windows along a wall: about one a metre wide every 2.5 m on each storey, with a frame and a pane in the middle. */
        void windows(int x, int z, double sd, double along, double len, int fTop, int sh, int levels, int top, Vol v) {
            double c = slot(along, len);
            if (Double.isNaN(c)) return;
            double half = len < 40 ? 6 : 8;
            double off = Math.abs(along - c);
            if (off >= half) return;
            for (int k = 0; k < levels; k++) {
                int wb = fTop + k * sh + 14, wt = Math.min(wb + 22, fTop + (k + 1) * sh - 6);
                if (k == levels - 1) wt = Math.min(wt, top - 4);
                if (wt - wb < 8) continue;
                boolean edgeX = off >= half - 1;
                paint(x, z, wb, wt, (Mat) null);                        // the opening
                if (edgeX) paint(x, z, wb, wt, frame);           // side frames
                paint(x, z, wb, wb + 1, frame);                   // bottom
                paint(x, z, wt - 1, wt, frame);                   // top
                if (!edgeX && sd >= 1.5 && sd < 2.5) paint(x, z, wb + 1, wt - 1, glass); // the pane
            }
        }

        void sills(int x, int z, double along, double len, int fTop, int sh, int levels, int top) {
            double c = slot(along, len);
            if (Double.isNaN(c)) return;
            double half = len < 40 ? 6 : 8;
            if (Math.abs(along - c) >= half + 1) return;
            for (int k = 0; k < levels; k++) {
                int wb = fTop + k * sh + 14, wt = Math.min(wb + 22, fTop + (k + 1) * sh - 6);
                if (k == levels - 1) wt = Math.min(wt, top - 4);
                if (wt - wb < 8) continue;
                paint(x, z, wb - 2, wb, sill);
            }
        }

        /** Where the nearest window centre is along a wall this long (pixels), or NaN for no window here. */
        static double slot(double along, double len) {
            if (len < 24) return Double.NaN;
            int n = Math.max(1, (int) Math.floor((len - 8) / 40));
            double best = Double.NaN, bd = Double.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                double c = len * (i + 0.5) / n;
                if (Math.abs(along - c) < bd) { bd = Math.abs(along - c); best = c; }
            }
            if (best < 10 || best > len - 10) return Double.NaN;
            return best;
        }

        /** The doorway: at a mapped entrance, or in the middle of the longest wall facing the road. */
        void door(double[][] ringBlocks, Vol v) {
            if (firstRing == null) return;
            double[][] r = firstRing;
            List<double[]> spots = new ArrayList<>(); // x, z (pixels) on the wall
            for (double[] en : spec.entrances()) spots.add(new double[]{en[0] * PX, en[1] * PX});
            if (spots.isEmpty()) {
                double[] dir = switch (spec.roadDir()) {
                    case 0 -> new double[]{0, -1};
                    case 1 -> new double[]{1, 0};
                    case 3 -> new double[]{-1, 0};
                    default -> new double[]{0, 1};
                };
                // outward normals: the ring may wind either way
                double sign = signedArea(r) > 0 ? 1 : -1;
                double best = -Double.MAX_VALUE;
                double[] pick = null;
                for (int i = 0; i < r.length; i++) {
                    double[] a = r[i], b = r[(i + 1) % r.length];
                    double dx = b[0] - a[0], dz = b[1] - a[1], len = Math.hypot(dx, dz);
                    if (len < 20) continue;
                    double nx = -dz / len * sign, nz = dx / len * sign;
                    double score = (nx * dir[0] + nz * dir[1]) * 2 + Math.min(len, 160) / 160.0;
                    if (score > best) { best = score; pick = new double[]{(a[0] + b[0]) / 2, (a[1] + b[1]) / 2}; }
                }
                if (pick != null) spots.add(pick);
            }
            if (spots.isEmpty() || !spec.doors()) return;
            int doorH = 34, half = 8;
            for (double[] sp : spots) {
                double[] e = new double[3];
                edgeDist(r, sp[0], sp[1], e);
                int i = (int) e[0];
                double[] a = r[i], b = r[(i + 1) % r.length];
                double len = e[2];
                if (len < 18) continue;
                double along = Math.max(half + 2, Math.min(len - half - 2, e[1]));
                double ux = (b[0] - a[0]) / len, uz = (b[1] - a[1]) / len;
                double mx = a[0] + ux * along, mz = a[1] + uz * along;
                double sign = signedArea(r) > 0 ? 1 : -1;
                double nx = -uz * sign, nz = ux * sign;
                for (int x = (int) Math.floor(mx - 14); x <= (int) Math.ceil(mx + 14); x++)
                    for (int z = (int) Math.floor(mz - 14); z <= (int) Math.ceil(mz + 14); z++) {
                        double px = x + 0.5 - mx, pz = z + 0.5 - mz;
                        double t = px * ux + pz * uz, out = px * nx + pz * nz;
                        if (Math.abs(t) >= half + 1 || out > 3 || out < -WT - 1) continue;
                        if (out <= 0.5 && out > -WT - 0.5) {
                            if (Math.abs(t) < half) paint(x, z, floorTop, floorTop + doorH, (Mat) null);   // the opening
                            else paint(x, z, floorTop, floorTop + doorH + 1, dark);             // the casing
                            if (Math.abs(t) < half + 1) paint(x, z, floorTop + doorH, floorTop + doorH + 1, dark);
                        } else if (out > 0.5 && Math.abs(t) < half + 1 && floorTop > y0) {
                            // a step up to the door
                            paint(x, z, y0, floorTop, sill);
                        }
                    }
                if (doorOut == null) doorOut = new double[]{(mx + nx * 40) / PX, (mz + nz * 40) / PX};
            }
        }

        /** Stairs up through every storey, along a long inside wall, if there's room. */
        void stairs(Vol v) {
            if (shell || !spec.floors() || first == null || first.levels() < 2) return;
            double[][] r = firstRing;
            Box2 b = obb(r);
            int run = storey; // 45 degrees
            double width = 14;
            for (int side : new int[]{1, -1}) {
                double vOff = side * (b.hw - WT - width / 2 - 2);
                // the start corner in pixels: centre - u*(run/2) + n*vOff, where n = (-uz, ux)
                double sx = b.cx - b.ux * run / 2.0 - b.uz * vOff, sz = b.cz - b.uz * run / 2.0 + b.ux * vOff;
                List<int[]> cells = new ArrayList<>();
                boolean ok = true;
                int x0 = (int) Math.floor(Math.min(sx, sx + b.ux * run) - width), x1 = (int) Math.ceil(Math.max(sx, sx + b.ux * run) + width);
                int z0 = (int) Math.floor(Math.min(sz, sz + b.uz * run) - width), z1 = (int) Math.ceil(Math.max(sz, sz + b.uz * run) + width);
                for (int x = x0; x <= x1 && ok; x++)
                    for (int z = z0; z <= z1; z++) {
                        double px = x + 0.5 - sx, pz = z + 0.5 - sz;
                        double a = px * b.ux + pz * b.uz, c = -px * b.uz + pz * b.ux;
                        if (a < 0 || a >= run || Math.abs(c) >= width / 2) continue;
                        if (!insidePoly(r, x + 0.5, z + 0.5) || edgeDist(r, x + 0.5, z + 0.5, null) < WT + 1) { ok = false; break; }
                        cells.add(new int[]{x, z, (int) a});
                    }
                if (!ok || cells.isEmpty()) continue;
                for (int k = 0; k + 1 < first.levels(); k++) {
                    int fl = floorTop + k * storey;
                    for (int[] c : cells) {
                        int step = (c[2] / 4 + 1) * 4 * storey / run;
                        paint(c[0], c[1], fl, Math.min(fl + storey, fl + step), stairMat);
                        // a hole in the floor above, so you can walk up
                        if (c[2] < run - 6) paint(c[0], c[1], fl + storey - 2, fl + storey, (Mat) null);
                    }
                }
                return;
            }
        }

        static double signedArea(double[][] r) {
            double a = 0;
            for (int i = 0; i < r.length; i++) {
                double[] p = r[i], q = r[(i + 1) % r.length];
                a += p[0] * q[1] - q[0] * p[1];
            }
            return a / 2;
        }

        /** Every column's layers resolved top to bottom, then merged into boxes along x, then along z. */
        List<TileBox> boxes() {
            // column -> runs of (y0, y1, state)
            Map<Long, int[]> runs = new HashMap<>();
            int[] buf = new int[0];
            int base = Integer.MAX_VALUE, topY = Integer.MIN_VALUE;
            for (List<int[]> ls : cols.values()) for (int[] l : ls) { base = Math.min(base, l[0]); topY = Math.max(topY, l[1]); }
            if (cols.isEmpty()) return List.of();
            int h = topY - base;
            buf = new int[h];
            for (Map.Entry<Long, List<int[]>> en : cols.entrySet()) {
                Arrays.fill(buf, -1);
                for (int[] l : en.getValue()) for (int y = l[0]; y < l[1]; y++) buf[y - base] = l[2];
                List<Integer> out = new ArrayList<>();
                int y = 0;
                while (y < h) {
                    int s = buf[y];
                    int e = y + 1;
                    while (e < h && buf[e] == s) e++;
                    if (s >= 0) { out.add(y + base); out.add(e + base); out.add(s); }
                    y = e;
                }
                int[] a = new int[out.size()];
                for (int i = 0; i < a.length; i++) a[i] = out.get(i);
                runs.put(en.getKey(), a);
            }
            // rows of z: merge equal runs along x
            record Strip(int x0, int x1, int ya, int yb, int s) {}
            Map<Integer, List<Strip>> rows = new TreeMap<>();
            for (int z = minZ; z <= maxZ; z++) {
                Map<Long, int[]> open = new HashMap<>(); // key (ya,yb,s) -> [x0, lastX]
                List<Strip> row = new ArrayList<>();
                for (int x = minX; x <= maxX + 1; x++) {
                    int[] a = x <= maxX ? runs.get(((long) x << 32) | (z & 0xffffffffL)) : null;
                    Set<Long> seen = new HashSet<>();
                    if (a != null) for (int i = 0; i < a.length; i += 3) {
                        long k = ((long) (a[i] + (1 << 20)) << 42) | ((long) (a[i + 1] + (1 << 20)) << 21) | a[i + 2];
                        seen.add(k);
                        int[] o = open.get(k);
                        if (o == null) open.put(k, new int[]{x, x, a[i], a[i + 1], a[i + 2]});
                        else o[1] = x;
                    }
                    for (Iterator<Map.Entry<Long, int[]>> it = open.entrySet().iterator(); it.hasNext(); ) {
                        Map.Entry<Long, int[]> o = it.next();
                        if (seen.contains(o.getKey())) continue;
                        int[] v = o.getValue();
                        row.add(new Strip(v[0], v[1] + 1, v[2], v[3], v[4]));
                        it.remove();
                    }
                }
                if (!row.isEmpty()) rows.put(z, row);
            }
            // merge identical strips in consecutive rows
            List<TileBox> out = new ArrayList<>();
            Map<Strip, int[]> active = new HashMap<>(); // strip -> [z0, lastZ]
            int prevZ = Integer.MIN_VALUE;
            for (Map.Entry<Integer, List<Strip>> en : rows.entrySet()) {
                int z = en.getKey();
                Set<Strip> now = new HashSet<>(en.getValue());
                for (Iterator<Map.Entry<Strip, int[]>> it = active.entrySet().iterator(); it.hasNext(); ) {
                    Map.Entry<Strip, int[]> a = it.next();
                    if (z == a.getValue()[1] + 1 && now.contains(a.getKey())) continue;
                    Strip s = a.getKey();
                    out.add(new TileBox(states.get(s.s()).state(), s.x0(), s.ya(), a.getValue()[0], s.x1(), s.yb(), a.getValue()[1] + 1, states.get(s.s()).colour()));
                    it.remove();
                }
                for (Strip s : now) {
                    int[] a = active.get(s);
                    if (a != null) a[1] = z;
                    else active.put(s, new int[]{z, z});
                }
                prevZ = z;
            }
            for (Map.Entry<Strip, int[]> a : active.entrySet()) {
                Strip s = a.getKey();
                out.add(new TileBox(states.get(s.s()).state(), s.x0(), s.ya(), a.getValue()[0], s.x1(), s.yb(), a.getValue()[1] + 1, states.get(s.s()).colour()));
            }
            return out;
        }
    }

    /** Height of the roof surface above the wall top (pixels) at a point; sd = signed distance inside the outline. */
    static double roofHeight(String roof, double rh, Box2 b, double x, double z, double sd, double dmax, double cx, double cz, double rmax) {
        double hw = Math.max(1, b.hw * PX / PX); // b is already in pixels
        double v = Math.abs(b.v(x, z)), u = Math.abs(b.u(x, z));
        double slopeG = rh / Math.max(1, b.hw);
        double hip = rh * Math.min(1, sd / Math.max(1, dmax));
        double gable = rh - slopeG * v;
        double r = Math.hypot(x - cx, z - cz);
        return switch (roof) {
            case "gabled" -> gable;
            case "half-hipped" -> Math.min(gable, rh * 0.6 + slopeG * (b.hl - u));
            case "skillion" -> rh * (b.v(x, z) + b.hw) / (2 * Math.max(1, b.hw));
            case "gambrel" -> {
                double f = v / Math.max(1, b.hw);
                yield f > 0.5 ? rh * 0.7 * (1 - f) / 0.5 : rh * (0.7 + 0.3 * (0.5 - f) / 0.5);
            }
            case "mansard" -> {
                double f = 1 - Math.min(1, sd / Math.max(1, dmax));
                yield f > 0.5 ? rh * 0.7 * (1 - f) / 0.5 : rh * (0.7 + 0.3 * (0.5 - f) / 0.5);
            }
            case "round" -> rh * Math.sqrt(Math.max(0, 1 - (v / Math.max(1, b.hw)) * (v / Math.max(1, b.hw))));
            case "dome" -> {
                double q = r / Math.max(1, dmax);
                yield q >= 1 ? -1 : rh * Math.sqrt(Math.max(0, 1 - q * q));
            }
            case "onion" -> {
                double q = r / Math.max(1, dmax);
                double body = q >= 1 ? -1 : rh * 0.7 * Math.sqrt(Math.max(0, 1 - q * q));
                double tip = q < 0.25 ? rh * (1 - q / 0.25) : 0;
                yield Math.max(body, tip);
            }
            case "cone" -> rh * (1 - r / Math.max(1, rmax));
            default -> hip; // hipped, pyramidal and anything unknown
        };
    }
}

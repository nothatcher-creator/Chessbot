package com.simbuild.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.*;

/**
 * A real place turned into a block-by-block plan: what's on top of every column (road, water, park,
 * building wall...), building heights and materials, roof shapes, and the terrain height.
 * Built once from OpenStreetMap data, then read (from many threads) while chunks generate.
 * Coordinates: 1 block = 1 metre, the place's centre at x=0 z=0, north = -z.
 */
public final class RealMap {
    public static final byte NONE = 0, PARK = 1, FOREST = 2, FIELD = 3, SAND = 4, WATER = 5, SIDEWALK = 6, ROAD = 7, LINE = 8,
            PATH = 9, RAIL = 10, PLAZA = 11, WALL = 12, INSIDE = 13, DOOR = 14, PLOT = 15,
            /** A white zebra-crossing stripe on a road, and a white line on a sports pitch. */
            CROSSING = 16, PITCH_LINE = 17;
    /** Things standing on a column: a street lamp, a real (mapped) tree, a bridge pier. */
    public static final byte FIX_LAMP = 1, FIX_TREE = 2, FIX_PIER = 4;
    /** A mapped tree's kind (bits 3-5: 0 unknown, 1 oak, 2 birch, 3 conifer, 4 blossom) and size (bits 6-7: 0 usual, 1 small, 2 tall, 3 very tall). */
    public static final int TREE_KIND_SHIFT = 3, TREE_SIZE_SHIFT = 6;
    public static final int TREE_UNKNOWN = 0, TREE_OAK = 1, TREE_BIRCH = 2, TREE_CONIFER = 3, TREE_BLOSSOM = 4;
    /** Mapped barriers (low 4 bits; the top 4 bits are the height in blocks). */
    public static final int FENCE_WOOD = 1, FENCE_METAL = 2, FENCE_STONE = 3, FENCE_BRICK = 4, FENCE_HEDGE = 5, FENCE_GATE = 6,
            FENCE_BOLLARD = 7, FENCE_CITY = 8;
    /** No bridge deck over this column. */
    public static final int NO_DECK = Integer.MIN_VALUE;
    /** Added to a roof direction on gable-end walls: the wall carries on up to the roof line. */
    public static final byte GABLE = 8;
    /** Roof directions: stairs facing north/east/south/west, or a flat top. */
    public static final byte N = 0, E = 1, S = 2, W = 3, FLAT = 4;

    /** Building materials (the generator turns these into blocks). */
    public static final int MAT_PLASTER = 0, MAT_BRICK = 1, MAT_OAK = 2, MAT_STONE = 3, MAT_CONCRETE = 4, MAT_SANDSTONE = 5,
            MAT_SPRUCE = 6, MAT_INDUSTRIAL = 7, MAT_CIVIC = 8, MAT_BIRCH = 9, MAT_COUNT = 10;

    private static final class Cols {
        final byte[] type = new byte[256];
        short[] base;
        byte[] height, mat, rise, dir, wcol, rcol, lift;
        /** Bridge decks: the walking surface in half blocks (so ramps can use slabs), and what it's paved as. */
        short[] deck;
        byte[] deckType, fix, fence;

        void extras() {
            if (deck != null) return;
            deck = new short[256];
            Arrays.fill(deck, Short.MIN_VALUE);
            deckType = new byte[256];
            fix = new byte[256];
            fence = new byte[256];
        }

        void building() {
            if (base != null) return;
            base = new short[256];
            height = new byte[256];
            mat = new byte[256];
            rise = new byte[256];
            dir = new byte[256];
            wcol = new byte[256];
            rcol = new byte[256];
            lift = new byte[256];
        }
    }

    /** Terrain heights from an elevation grid (metres), or null for flat ground. */
    public record Elevation(int x0, int z0, int spacing, int nx, int nz, float[] metres) {
        double at(double x, double z) {
            double gx = Math.max(0, Math.min(nx - 1.001, (x - x0) / spacing)), gz = Math.max(0, Math.min(nz - 1.001, (z - z0) / spacing));
            int ix = (int) gx, iz = (int) gz;
            double fx = gx - ix, fz = gz - iz;
            double a = metres[iz * nx + ix], b = metres[iz * nx + ix + 1], c = metres[(iz + 1) * nx + ix], d = metres[(iz + 1) * nx + ix + 1];
            return (a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + d * fx) * fz;
        }
    }

    private final Map<Long, Cols> chunks = new java.util.concurrent.ConcurrentHashMap<>();
    /** Satellite land cover, and where the map's middle is (to turn blocks into latitude and longitude). */
    volatile LandCover.Patch cover;
    private double lat0, lon0, mPerLon = 1, mPerLat = 1;
    public final int x0, z0, x1, z1;
    public final String name;
    public final RealSettings.Options opt;
    private final Elevation elev;
    private double elevCentre;
    public int buildings, roads, waters, rails;

    /** A real building swapped for a matching catalog build: which one, where its origin goes, which way it faces (0-3 = N E S W). */
    public record Plot(String id, int x, int y, int z, int facing) {}
    /** Catalog builds to place on real plots once their chunks are loaded. */
    public List<Plot> plots = new ArrayList<>();
    /** Points of interest (shops, banks...) by cell. */
    private final Map<Long, JsonObject> pois = new HashMap<>();
    /** House numbers from address points, by cell. */
    private final Map<Long, String> addresses = new HashMap<>();
    /** A real building waiting for a catalog build: {@code candidates} tried first, then {@code fallback}. */
    private record Pending(Shape shape, Set<Long> cells, int base, List<String> candidates, List<String> fallback) {}
    /** Your own builds that can stand in for real houses (worked out once per map). */
    private List<String> mine;

    public static final int JOB_FURNISH = 0, JOB_STREET_SIGN = 1, JOB_NUMBER = 2, JOB_NUMBER_POST = 3, JOB_HOUSE = 4;
    /** The one-house world's building, ready to place (null in a town). */
    public HouseModel.Result house;
    /** What the one-house world's building was made from, for the welcome message. */
    public String houseNote;
    /**
     * Something placed once its chunk is loaded: a ground-floor interior (a = room preset), a street-name sign on a post
     * (a = sign rotation), a house number on the wall over the door (a = which way the wall faces, 0-3 = N E S W)
     * or on a post in front of a swapped-in build. {@code id} is the OSM building it belongs to.
     */
    public record Job(int kind, int x, int y, int z, int a, String text, long id) {}
    public List<Job> jobs = new ArrayList<>();
    /** A named street and a point on it (for the map and street search). */
    public record Street(String name, int x, int z) {}
    public List<Street> streets = new ArrayList<>();
    private final List<Pending> pending = new ArrayList<>();
    private final Map<Long, String> numbers = new HashMap<>();

    private RealMap(String name, int x0, int z0, int x1, int z1, RealSettings.Options opt, Elevation elev) {
        this.name = name;
        this.x0 = x0; this.z0 = z0; this.x1 = x1; this.z1 = z1;
        this.opt = opt;
        this.elev = elev;
        this.elevCentre = elev == null ? 0 : elev.at(0, 0);
    }

    // ------------------------------------------------------------------ reading

    private static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xffffffffL);
    }

    private Cols cols(int x, int z) {
        return chunks.get(key(x >> 4, z >> 4));
    }

    private static int idx(int x, int z) {
        return (z & 15) << 4 | (x & 15);
    }

    public boolean inside(int x, int z) {
        return x >= x0 && x <= x1 && z >= z0 && z <= z1 || !tiles.isEmpty() && tiles.containsKey(tileKey(x, z));
    }

    private boolean inBox(int x, int z) {
        return x >= x0 && x <= x1 && z >= z0 && z <= z1;
    }

    // ------------------------------------------------------------------ exploring: more map, a tile at a time

    /** Tiles of map loaded since the world started (exploring), by tile; each has its own heights and land cover. */
    private final Map<Long, RealMap> tiles = new java.util.concurrent.ConcurrentHashMap<>();

    public static long tileKey(int x, int z) {
        return pack(Math.floorDiv(x, RealSettings.Options.TILE), Math.floorDiv(z, RealSettings.Options.TILE));
    }

    /** Is this tile's map here (the starting town, or a tile explored since)? */
    public boolean hasTile(int tx, int tz) {
        int t = RealSettings.Options.TILE;
        return tx * t >= x0 && tx * t + t - 1 <= x1 && tz * t >= z0 && tz * t + t - 1 <= z1 || tiles.containsKey(pack(tx, tz));
    }

    /** The ground-height reference all tiles share (so heights match across tile edges). */
    double elevCentre() {
        return elevCentre;
    }

    public Elevation elevation() {
        return elev;
    }

    /** Joins a freshly loaded tile onto the map. Only what's inside the tile is kept (the rest belongs to its neighbours). */
    synchronized void addTile(int tx, int tz, RealMap t) {
        chunks.putAll(t.chunks);
        java.util.function.Predicate<int[]> in = p -> Math.floorDiv(p[0], RealSettings.Options.TILE) == tx && Math.floorDiv(p[1], RealSettings.Options.TILE) == tz;
        List<Plot> ps = new ArrayList<>();
        for (Plot p : t.plots) if (in.test(new int[]{p.x(), p.z()})) ps.add(p);
        List<Job> js = new ArrayList<>();
        for (Job j : t.jobs) if (in.test(new int[]{j.x(), j.z()})) js.add(j);
        Set<String> names = new HashSet<>();
        for (Street st : streets) names.add(st.name());
        List<Street> ss = new ArrayList<>();
        for (Street st : t.streets) if (names.add(st.name())) ss.add(st);
        plots.addAll(ps);
        jobs.addAll(js);
        if (!ss.isEmpty()) {
            streets.addAll(ss);
            streets.sort(Comparator.comparing(Street::name, String.CASE_INSENSITIVE_ORDER));
        }
        buildings += t.buildings;
        roads += t.roads;
        waters += t.waters;
        rails += t.rails;
        tiles.put(pack(tx, tz), t); // last: from now on the tile counts as inside the map
    }

    /** The box round everything loaded so far: {x0, z0, x1, z1}. */
    public int[] bounds() {
        int a = x0, b = z0, c = x1, d = z1;
        for (RealMap t : tiles.values()) { a = Math.min(a, t.x0); b = Math.min(b, t.z0); c = Math.max(c, t.x1); d = Math.max(d, t.z1); }
        return new int[]{a, b, c, d};
    }

    public int tileCount() {
        return tiles.size();
    }

    /** After building: the lists are read while chunks generate and new tiles arrive, so make them safe for that. */
    private void freeze() {
        plots = new java.util.concurrent.CopyOnWriteArrayList<>(plots);
        jobs = new java.util.concurrent.CopyOnWriteArrayList<>(jobs);
        streets = new java.util.concurrent.CopyOnWriteArrayList<>(streets);
    }

    public byte type(int x, int z) {
        Cols c = cols(x, z);
        return c == null ? NONE : c.type[idx(x, z)];
    }

    public int base(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.base == null ? terrain(x, z) : c.base[idx(x, z)];
    }

    public int height(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.height == null ? 0 : c.height[idx(x, z)] & 0xFF;
    }

    public int mat(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.mat == null ? 0 : c.mat[idx(x, z)];
    }

    public int rise(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.rise == null ? 0 : c.rise[idx(x, z)];
    }

    /** Real wall colour (index + 1 into RealStyle.WALLS), or 0. */
    public int wallColour(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.wcol == null ? 0 : c.wcol[idx(x, z)];
    }

    /** Real roof colour (index + 1 into RealStyle.ROOFS), or 0. */
    public int roofColour(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.rcol == null ? 0 : c.rcol[idx(x, z)];
    }

    /** How far above the ground a building part starts (an overhang, walkway or raised block), in blocks; 0 for most. */
    public int lift(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.lift == null ? 0 : c.lift[idx(x, z)] & 0xFF;
    }

    public byte dir(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.dir == null ? FLAT : c.dir[idx(x, z)];
    }

    /** A bridge's walking surface over this column, in half blocks (2 x Y), or {@link #NO_DECK}. */
    public int deckTop(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.deck == null || c.deck[idx(x, z)] == Short.MIN_VALUE ? NO_DECK : c.deck[idx(x, z)];
    }

    public byte deckType(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.deckType == null ? NONE : c.deckType[idx(x, z)];
    }

    public byte fix(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.fix == null ? 0 : c.fix[idx(x, z)];
    }

    /** A mapped fence, wall or hedge here: the kind (FENCE_*) in the low 4 bits, its height in blocks in the top 4; 0 for none. */
    public int fence(int x, int z) {
        Cols c = cols(x, z);
        return c == null || c.fence == null ? 0 : c.fence[idx(x, z)] & 0xFF;
    }

    /** The satellite land cover class here (LandCover.TREES...), or 0 when there's none. */
    public int cover(int x, int z) {
        if (!tiles.isEmpty() && !inBox(x, z)) {
            RealMap t = tiles.get(tileKey(x, z));
            if (t != null) return t.cover(x, z);
        }
        LandCover.Patch p = cover;
        if (p == null) return 0;
        return p.at(lat0 - z / mPerLat, lon0 + x / mPerLon);
    }

    /** Satellite land cover for a box of blocks (with a little to spare round the edge). */
    LandCover.Patch downloadCover(int bx0, int bz0, int bx1, int bz1, java.util.function.Consumer<String> log) throws Exception {
        double north = lat0 - (bz0 - 16) / mPerLat, south = lat0 - (bz1 + 16) / mPerLat;
        double west = lon0 + (bx0 - 16) / mPerLon, east = lon0 + (bx1 + 16) / mPerLon;
        return LandCover.download(south, north, west, east, log);
    }

    /** What to colour this spot on the town map: a bridge shows as its road. */
    public byte mapType(int x, int z) {
        if (deckTop(x, z) != NO_DECK && deckTop(x, z) > 2 * (terrain(x, z) + 1)) return deckType(x, z) == PLAZA ? RAIL : deckType(x, z);
        byte t = type(x, z);
        return t == CROSSING ? ROAD : t == PITCH_LINE ? PARK : t;
    }

    /** Ground height (Y of the top ground block). */
    public int terrain(int x, int z) {
        if (!tiles.isEmpty() && !inBox(x, z)) {
            RealMap t = tiles.get(tileKey(x, z));
            if (t != null) return t.terrain(x, z);
        }
        if (elev == null || !opt.realTerrain()) return opt.groundY();
        int y = opt.groundY() + (int) Math.round((elev.at(x, z) - elevCentre) * opt.hillScale());
        return Math.max(-50, Math.min(250, y));
    }

    // ------------------------------------------------------------------ writing

    private static final Cols SCRATCH = new Cols();

    /** Columns for writing; anything outside the loaded area goes to a throwaway so big relations can't use up memory. */
    private Cols colsFor(int x, int z) {
        if (!inside(x, z)) return SCRATCH;
        return chunks.computeIfAbsent(key(x >> 4, z >> 4), k -> new Cols());
    }

    private void put(int x, int z, byte t) {
        colsFor(x, z).type[idx(x, z)] = t;
    }

    private void putBuilding(int x, int z, byte t, int base, int h, int mat) {
        Cols c = colsFor(x, z);
        c.building();
        int i = idx(x, z);
        c.type[i] = t;
        c.base[i] = (short) base;
        c.height[i] = (byte) Math.min(255, h);
        c.mat[i] = (byte) mat;
        c.rise[i] = 0;
        c.dir[i] = FLAT;
        c.wcol[i] = 0;
        c.rcol[i] = 0;
        c.lift[i] = 0;
    }

    private void putFix(int x, int z, byte f) {
        if (!inside(x, z)) return;
        Cols c = colsFor(x, z);
        c.extras();
        c.fix[idx(x, z)] |= f;
    }

    private void putBase(int x, int z, int base) {
        Cols c = colsFor(x, z);
        c.building();
        c.base[idx(x, z)] = (short) base;
    }

    // ------------------------------------------------------------------ geometry helpers

    /** Bresenham line. */
    static List<int[]> line(int x0, int z0, int x1, int z1) {
        List<int[]> out = new ArrayList<>();
        int dx = Math.abs(x1 - x0), dz = -Math.abs(z1 - z0), sx = x0 < x1 ? 1 : -1, sz = z0 < z1 ? 1 : -1, err = dx + dz;
        while (true) {
            out.add(new int[]{x0, z0});
            if (x0 == x1 && z0 == z1) break;
            int e2 = 2 * err;
            if (e2 >= dz) { err += dz; x0 += sx; }
            if (e2 <= dx) { err += dx; z0 += sz; }
        }
        return out;
    }

    /** Cells inside a set of rings (even-odd over every segment, so holes and split outlines work). */
    private Set<Long> fill(List<int[][]> rings) {
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int[][] r : rings) for (int[] p : r) { minZ = Math.min(minZ, p[1]); maxZ = Math.max(maxZ, p[1]); }
        minZ = Math.max(minZ, z0 - 1); maxZ = Math.min(maxZ, z1 + 1);
        Set<Long> out = new HashSet<>();
        for (int z = minZ; z <= maxZ; z++) {
            List<Double> xs = new ArrayList<>();
            double zc = z + 0.5;
            for (int[][] r : rings)
                for (int i = 0; i + 1 < r.length; i++) {
                    double za = r[i][1], zb = r[i + 1][1];
                    if ((za <= zc && zb > zc) || (zb <= zc && za > zc)) xs.add(r[i][0] + (zc - za) / (zb - za) * (r[i + 1][0] - r[i][0]));
                }
            Collections.sort(xs);
            for (int k = 0; k + 1 < xs.size(); k += 2)
                for (int x = Math.max(x0 - 1, (int) Math.ceil(xs.get(k) - 0.5)), xe = (int) Math.min(x1 + 1, Math.floor(xs.get(k + 1) - 0.5)); x <= xe; x++) out.add(pack(x, z));
        }
        return out;
    }

    static Set<Long> outline(List<int[][]> rings) {
        Set<Long> out = new LinkedHashSet<>();
        for (int[][] r : rings)
            for (int i = 0; i + 1 < r.length; i++)
                for (int[] p : line(r[i][0], r[i][1], r[i + 1][0], r[i + 1][1])) out.add(pack(p[0], p[1]));
        return out;
    }

    static long pack(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    static int ux(long k) {
        return (int) (k >> 32);
    }

    static int uz(long k) {
        return (int) k;
    }

    private void stamp(int x, int z, int w, byte t, boolean keepBetter) {
        int lo = -(w - 1) / 2, hi = w / 2;
        for (int dx = lo; dx <= hi; dx++)
            for (int dz = lo; dz <= hi; dz++) {
                if (keepBetter && rank(type(x + dx, z + dz)) > rank(t)) continue;
                put(x + dx, z + dz, t);
            }
    }

    /** Roads don't get painted over by pavements of other roads. */
    private static int rank(byte t) {
        return switch (t) {
            case CROSSING -> 5;
            case LINE -> 4;
            case ROAD -> 3;
            case SIDEWALK, PLAZA -> 2;
            case PATH -> 1;
            default -> 0;
        };
    }

    // ------------------------------------------------------------------ building from OpenStreetMap

    private record Shape(List<int[][]> rings, JsonObject tags, long id) {}

    /** A tree every 6 blocks along a mapped row of trees. */
    private static void treeRow(List<int[][]> lines, long bits, List<long[]> out) {
        for (int[][] line : lines) {
            double carry = 0;
            for (int i = 0; i + 1 < line.length; i++) {
                double dx = line[i + 1][0] - line[i][0], dz = line[i + 1][1] - line[i][1], len = Math.sqrt(dx * dx + dz * dz);
                double d = carry;
                for (; d <= len; d += 6) {
                    double f = len == 0 ? 0 : d / len;
                    out.add(new long[]{Math.round(line[i][0] + dx * f), Math.round(line[i][1] + dz * f), bits});
                }
                carry = d - len;
            }
        }
    }

    /** Kind and size of a mapped tree from its tags (leaf_type, genus, species, height). */
    static long treeBits(JsonObject t) {
        String g = (tag(t, "genus") + " " + tag(t, "species") + " " + tag(t, "taxon") + " " + tag(t, "genus:en") + " " + tag(t, "species:en"))
                .toLowerCase(java.util.Locale.ROOT);
        String leaf = tag(t, "leaf_type");
        int kind;
        if (g.contains("betula") || g.contains("birch")) kind = TREE_BIRCH;
        else if (g.matches(".*(picea|pinus|abies|larix|thuja|taxus|cedrus|pseudotsuga|tsuga|juniperus|cupressus|sequoia|spruce|pine|fir|larch|cedar|yew|cypress|redwood).*")
                || leaf.equals("needleleaved")) kind = TREE_CONIFER;
        else if (g.matches(".*(prunus|malus|pyrus|magnolia|cercis|cherry|apple|pear|plum).*")) kind = TREE_BLOSSOM;
        else if (!g.isBlank() || leaf.equals("broadleaved")) kind = TREE_OAK;
        else kind = TREE_UNKNOWN;
        int size = 0;
        try {
            String h = tag(t, "height").replaceAll("[^0-9.]", "");
            if (!h.isEmpty()) {
                double m = Double.parseDouble(h);
                size = m < 6 ? 1 : m < 14 ? 0 : m < 22 ? 2 : 3;
            }
        } catch (NumberFormatException ignored) {}
        return ((long) kind << TREE_KIND_SHIFT) | ((long) size << TREE_SIZE_SHIFT);
    }

    private static List<int[][]> rings(JsonObject el, double lat0, double lon0) {
        double mx = 111320.0 * Math.cos(Math.toRadians(lat0)), mz = 110540.0;
        List<int[][]> out = new ArrayList<>();
        List<JsonArray> geoms = new ArrayList<>();
        if (el.has("geometry")) geoms.add(el.getAsJsonArray("geometry"));
        if (el.has("members")) for (JsonElement m : el.getAsJsonArray("members")) {
            JsonObject mo = m.getAsJsonObject();
            if (mo.has("geometry")) geoms.add(mo.getAsJsonArray("geometry"));
        }
        for (JsonArray g : geoms) {
            List<int[]> pts = new ArrayList<>();
            for (JsonElement p : g) {
                if (!p.isJsonObject()) continue;
                JsonObject po = p.getAsJsonObject();
                if (!po.has("lat")) continue;
                pts.add(new int[]{(int) Math.round((po.get("lon").getAsDouble() - lon0) * mx), (int) Math.round(-(po.get("lat").getAsDouble() - lat0) * mz)});
            }
            if (pts.size() >= 2) out.add(pts.toArray(new int[0][]));
        }
        return out;
    }

    private static String tag(JsonObject t, String k) {
        return t.has(k) ? t.get(k).getAsString() : "";
    }

    static int roadWidth(String type) {
        return switch (type) {
            case "motorway", "trunk" -> 9;
            case "primary", "secondary" -> 7;
            case "tertiary", "residential", "unclassified", "living_street", "motorway_link", "trunk_link", "primary_link",
                 "secondary_link", "tertiary_link" -> 5;
            case "service", "pedestrian" -> 3;
            case "track" -> 2;
            default -> 1;
        };
    }

    static boolean drivable(String type) {
        return switch (type) {
            case "footway", "path", "cycleway", "bridleway", "steps", "track", "pedestrian", "corridor", "elevator", "platform", "construction", "proposed" -> false;
            default -> true;
        };
    }

    static int defaultHeight(String type) {
        return switch (type) {
            case "apartments", "hotel", "dormitory" -> 12;
            case "commercial", "retail", "office", "supermarket" -> 8;
            case "industrial", "warehouse", "factory", "manufacture" -> 9;
            case "church", "cathedral", "chapel", "mosque", "temple", "synagogue" -> 12;
            case "school", "university", "college", "hospital", "public", "civic", "government", "fire_station", "train_station" -> 9;
            case "garage", "garages", "shed", "carport", "roof", "kiosk", "hut", "toilets" -> 3;
            default -> 6;
        };
    }

    private static int material(String type, long id) {
        int[] pick = switch (type) {
            case "apartments", "commercial", "retail", "office", "supermarket", "hotel" -> new int[]{MAT_CONCRETE, MAT_BRICK, MAT_PLASTER};
            case "industrial", "warehouse", "factory", "manufacture" -> new int[]{MAT_INDUSTRIAL, MAT_CONCRETE};
            case "church", "cathedral", "chapel", "mosque", "temple", "synagogue" -> new int[]{MAT_STONE, MAT_SANDSTONE};
            case "school", "university", "college", "hospital", "public", "civic", "government", "fire_station", "train_station" -> new int[]{MAT_CIVIC, MAT_BRICK, MAT_STONE};
            case "garage", "garages", "shed", "carport", "barn", "farm_auxiliary", "stable" -> new int[]{MAT_SPRUCE, MAT_OAK, MAT_INDUSTRIAL};
            default -> new int[]{MAT_PLASTER, MAT_BRICK, MAT_OAK, MAT_SPRUCE, MAT_BIRCH, MAT_SANDSTONE, MAT_BRICK};
        };
        long h = id * 0x9E3779B97F4A7C15L;
        return pick[(int) Math.floorMod(h ^ (h >>> 31), pick.length)];
    }

    private static boolean pitched(String type, int area, int h) {
        if (h > 14 || area > 900) return false;
        return switch (type) {
            case "commercial", "retail", "office", "supermarket", "industrial", "warehouse", "factory", "apartments", "hospital", "parking" -> false;
            default -> true;
        };
    }

    /** Turn OpenStreetMap elements into a plan. */
    public static RealMap build(JsonArray elements, RealSettings.Location loc, RealSettings.Options opt, Elevation elev) {
        return build(elements, loc, opt, elev, null, Double.NaN);
    }

    /** The area loaded for a place, in blocks {x0, z0, x1, z1}; snapped out to whole tiles when exploring. */
    public static int[] blockArea(RealSettings.Location loc, RealSettings.Options opt) {
        double[] a = loc.area();
        double mx = 111320.0 * Math.cos(Math.toRadians(loc.lat())), mz = 110540.0;
        int ax0 = (int) Math.floor((a[2] - loc.lon()) * mx), ax1 = (int) Math.ceil((a[3] - loc.lon()) * mx);
        int az0 = (int) Math.floor(-(a[1] - loc.lat()) * mz), az1 = (int) Math.ceil(-(a[0] - loc.lat()) * mz);
        if (opt.explore()) {
            int t = RealSettings.Options.TILE;
            ax0 = Math.floorDiv(ax0, t) * t; az0 = Math.floorDiv(az0, t) * t;
            ax1 = Math.floorDiv(ax1, t) * t + t - 1; az1 = Math.floorDiv(az1, t) * t + t - 1;
        }
        return new int[]{ax0, az0, ax1, az1};
    }

    /** South, north, west, east (degrees) of a box of blocks, a little bigger so nothing on the edge is missed. */
    public static double[] degrees(RealSettings.Location loc, int bx0, int bz0, int bx1, int bz1) {
        double mx = 111320.0 * Math.cos(Math.toRadians(loc.lat())), mz = 110540.0;
        return new double[]{loc.lat() - (bz1 + 8) / mz, loc.lat() - (bz0 - 8) / mz, loc.lon() + (bx0 - 8) / mx, loc.lon() + (bx1 + 8) / mx};
    }

    /**
     * Turn OpenStreetMap elements into a plan.
     * @param box the blocks to fill {x0, z0, x1, z1}, or null for the place's own area
     * @param centre the ground-height reference to use (an explored tile shares its town's), or NaN
     */
    public static RealMap build(JsonArray elements, RealSettings.Location loc, RealSettings.Options opt, Elevation elev, int[] box, double centre) {
        double mx = 111320.0 * Math.cos(Math.toRadians(loc.lat())), mz = 110540.0;
        int[] area = box != null ? box : blockArea(loc, opt);
        RealMap m = new RealMap(loc.place(), area[0], area[1], area[2], area[3], opt, elev);
        if (!Double.isNaN(centre)) m.elevCentre = centre;
        m.lat0 = loc.lat();
        m.lon0 = loc.lon();
        m.mPerLon = mx;
        m.mPerLat = mz;

        List<Shape> land = new ArrayList<>(), water = new ArrayList<>(), waterLines = new ArrayList<>(), roads = new ArrayList<>(),
                areas = new ArrayList<>(), rails = new ArrayList<>(), buildings = new ArrayList<>(), bridges = new ArrayList<>();
        boolean details = opt.streetDetails();
        List<long[]> lamps = new ArrayList<>(), crossings = new ArrayList<>(), trees = new ArrayList<>(), gates = new ArrayList<>();
        List<Shape> barriers = new ArrayList<>();
        // the one-house world keeps the exact outlines (to the centimetre) and the mapped entrances
        boolean one = opt.oneHouse();
        Map<Long, JsonObject> rawBuildings = new HashMap<>();
        List<JsonObject> rawParts = new ArrayList<>();
        List<double[]> entrances = new ArrayList<>();
        for (JsonElement e : elements) {
            JsonObject o = e.getAsJsonObject();
            if (!o.has("tags")) continue;
            JsonObject t = o.getAsJsonObject("tags");
            if (o.has("lat") && o.has("lon")) {
                if (one && (t.has("entrance") || t.has("door")))
                    entrances.add(new double[]{(o.get("lon").getAsDouble() - loc.lon()) * mx, -(o.get("lat").getAsDouble() - loc.lat()) * mz});
                int px = (int) Math.round((o.get("lon").getAsDouble() - loc.lon()) * mx), pz = (int) Math.round(-(o.get("lat").getAsDouble() - loc.lat()) * mz);
                if (details) {
                    String hw = tag(t, "highway"), cr = tag(t, "crossing");
                    if (hw.equals("street_lamp")) lamps.add(new long[]{px, pz});
                    else if (hw.equals("crossing") && !cr.equals("unmarked") && !cr.equals("no") && !cr.equals("informal")) crossings.add(new long[]{px, pz});
                }
                if ((details || opt.realTrees()) && "tree".equals(tag(t, "natural"))) trees.add(new long[]{px, pz, treeBits(t)});
                if (opt.fences() && t.has("barrier")) {
                    int g = switch (tag(t, "barrier")) {
                        case "gate", "swing_gate", "wicket_gate", "lift_gate", "kissing_gate", "stile", "sliding_gate" -> FENCE_GATE;
                        case "bollard" -> FENCE_BOLLARD;
                        default -> 0;
                    };
                    if (g != 0) gates.add(new long[]{px, pz, g});
                }
                boolean addressOnly = !t.has("shop") && !t.has("amenity") && !t.has("tourism") && !t.has("railway");
                if (addressOnly) { if (t.has("addr:housenumber")) m.addresses.put(pack(px, pz), tag(t, "addr:housenumber")); }
                else m.pois.put(pack(px, pz), t);
                continue;
            }
            List<int[][]> r = rings(o, loc.lat(), loc.lon());
            if (r.isEmpty()) continue;
            Shape s = new Shape(r, t, o.has("id") ? o.get("id").getAsLong() : r.hashCode());
            if ("tree_row".equals(tag(t, "natural"))) {
                if (details || opt.realTrees()) treeRow(r, treeBits(t), trees);
                continue;
            }
            if (opt.fences() && t.has("barrier") && !t.has("building") && !t.has("highway")) {
                barriers.add(s);
                continue;
            }
            if (one && t.has("building:part") && !"no".equals(tag(t, "building:part"))) {
                rawParts.add(o);
                continue;
            }
            if (opt.realShapes() && t.has("building:part") && !"no".equals(tag(t, "building:part"))) {
                m.addPart(s);
                continue;
            }
            if (t.has("building") && !"no".equals(tag(t, "building"))) {
                buildings.add(s);
                if (one) rawBuildings.put(s.id, o);
            }
            else if (t.has("highway")) {
                if ("yes".equals(tag(t, "area"))) areas.add(s);
                else if (details && tunnel(t)) continue; // underground: nothing on the surface
                else if (details && bridge(t)) bridges.add(s);
                else roads.add(s);
            } else if (t.has("railway")) {
                if (details && tunnel(t)) continue;
                if (details && bridge(t)) bridges.add(s); else rails.add(s);
            }
            else if ("water".equals(tag(t, "natural")) || "riverbank".equals(tag(t, "waterway")) || "reservoir".equals(tag(t, "landuse"))) water.add(s);
            else if (t.has("waterway")) {
                if (!(details && tunnel(t))) waterLines.add(s); // streams in culverts run under the road
            }
            else if ("parking".equals(tag(t, "amenity"))) areas.add(s);
            else if (t.has("landuse") || t.has("leisure") || t.has("natural")) land.add(s);
        }

        if (opt.parks()) for (Shape s : land) {
            String lu = tag(s.tags, "landuse"), le = tag(s.tags, "leisure"), na = tag(s.tags, "natural");
            byte ty;
            if (lu.equals("forest") || na.equals("wood")) ty = FOREST;
            else if (na.equals("scrub")) ty = opt.realTrees() ? PARK : FOREST; // bushes, not trees
            else if (lu.equals("farmland") || lu.equals("farmyard") || lu.equals("orchard") || lu.equals("allotments")) ty = FIELD;
            else if (na.equals("beach") || na.equals("sand")) ty = SAND;
            else ty = PARK;
            for (long k : m.fill(s.rings)) m.put(ux(k), uz(k), ty);
            if (details && le.equals("pitch")) for (long k : outline(s.rings)) m.put(ux(k), uz(k), PITCH_LINE);
        }
        if (opt.water()) {
            for (Shape s : water) m.water(m.fill(s.rings));
            for (Shape s : waterLines) {
                int w = switch (tag(s.tags, "waterway")) {
                    case "river" -> 8;
                    case "canal" -> 6;
                    case "stream" -> 2;
                    default -> 1;
                };
                Set<Long> cells = new HashSet<>();
                for (long k : outline(s.rings)) {
                    int lo = -(w - 1) / 2, hi = w / 2;
                    for (int dx = lo; dx <= hi; dx++) for (int dz = lo; dz <= hi; dz++) cells.add(pack(ux(k) + dx, uz(k) + dz));
                }
                m.water(cells);
            }
        }
        if (opt.roads()) {
            for (Shape s : areas) for (long k : m.fill(s.rings)) if (rank(m.type(ux(k), uz(k))) < rank(PLAZA)) m.put(ux(k), uz(k), PLAZA);
            // pavements first, then road surfaces on top, then centre lines
            if (opt.pavements()) for (Shape s : roads) {
                String ty = tag(s.tags, "highway");
                int w = roadWidth(ty);
                if (!drivable(ty) || w < 3) continue;
                for (long k : outline(s.rings)) m.stamp(ux(k), uz(k), w + 2, SIDEWALK, true);
            }
            for (Shape s : roads) {
                String ty = tag(s.tags, "highway");
                boolean drive = drivable(ty);
                int w = roadWidth(ty);
                for (long k : outline(s.rings)) m.stamp(ux(k), uz(k), w, drive ? ROAD : PATH, true);
                m.roads++;
            }
            for (Shape s : roads) {
                String ty = tag(s.tags, "highway");
                if (!drivable(ty) || roadWidth(ty) < 5) continue;
                int n = 0;
                for (int[][] r : s.rings)
                    for (int i = 0; i + 1 < r.length; i++)
                        for (int[] p : line(r[i][0], r[i][1], r[i + 1][0], r[i + 1][1]))
                            if (n++ % 8 < 4) m.put(p[0], p[1], LINE);
            }
        }
        if (opt.roads()) {
            List<Shape> named = new ArrayList<>(roads);
            for (Shape b : bridges) if (b.tags.has("highway")) named.add(b);
            m.nameStreets(named);
        }
        if (opt.rail()) for (Shape s : rails) {
            String ty = tag(s.tags, "railway");
            if (ty.equals("platform") || ty.equals("station") || ty.equals("abandoned") || ty.equals("razed")) continue;
            for (int[][] r : s.rings)
                for (int i = 0; i + 1 < r.length; i++) {
                    byte d = Math.abs(r[i + 1][0] - r[i][0]) >= Math.abs(r[i + 1][1] - r[i][1]) ? E : N;
                    for (int[] p : line(r[i][0], r[i][1], r[i + 1][0], r[i + 1][1])) {
                        m.put(p[0], p[1], RAIL);
                        Cols c = m.colsFor(p[0], p[1]);
                        c.building();
                        c.dir[idx(p[0], p[1])] = d;
                        c.base[idx(p[0], p[1])] = (short) m.terrain(p[0], p[1]);
                    }
                }
            m.rails++;
        }
        if (details) {
            for (Shape s : bridges) {
                if (s.tags.has("highway") ? !opt.roads() : !opt.rail()) continue;
                m.bridge(s);
            }
            if (opt.roads()) {
                m.crossings(crossings);
                m.lamps(lamps, roads);
            }
        }
        // mapped trees: a street tree that rounds onto the road is nudged to the nearest spot it can stand (up to 5 blocks)
        if (opt.trees()) for (long[] t : trees) {
            int tx = (int) t[0], tz = (int) t[1];
            search:
            for (int r = 0; r <= (opt.realTrees() ? 5 : 0); r++) // 1.12.0 worlds without it keep their exact trees
                for (int dx = -r; dx <= r; dx++)
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        byte ty = m.type(tx + dx, tz + dz);
                        if ((ty == NONE || ty == PARK || ty == FOREST || ty == FIELD || ty == SIDEWALK || ty == PLAZA || ty == SAND)
                                && (!opt.realTrees() || m.deckTop(tx + dx, tz + dz) == NO_DECK)) {
                            m.putFix(tx + dx, tz + dz, (byte) (FIX_TREE | t[2]));
                            break search;
                        }
                    }
        }
        if (opt.buildings() != RealSettings.Options.NONE && !one) {
            for (Shape s : buildings) m.building(s);
            m.buildParts();
        }
        m.placePlots();
        if (opt.fences()) {
            for (Shape s : barriers) m.barrier(s);
            for (long[] g : gates) m.gate((int) g[0], (int) g[1], (int) g[2]);
        }
        if (one) m.oneHouse(rawBuildings, rawParts, entrances, loc);
        m.freeze();
        return m;
    }

    static boolean bridge(JsonObject t) {
        String b = tag(t, "bridge");
        return !b.isEmpty() && !b.equals("no");
    }

    static boolean tunnel(JsonObject t) {
        String v = tag(t, "tunnel");
        return v.equals("yes") || v.equals("culvert");
    }

    /**
     * A bridge: a deck that ramps up from the ground at each end (half a block per block, so it can be walked and
     * driven up), high enough to clear the water, road or railway underneath, with a pavement on road bridges.
     */
    private void bridge(Shape s) {
        String hw = tag(s.tags, "highway");
        boolean railway = !s.tags.has("highway"), drive = !railway && drivable(hw);
        int w = railway ? 3 : drive ? Math.max(3, roadWidth(hw) + (opt.pavements() && roadWidth(hw) >= 3 ? 2 : 0)) : 3;
        if (w % 2 == 0) w++;
        int half = (w - 1) / 2;
        // every block along the bridge, with how far along it is
        List<int[]> pts = new ArrayList<>();
        List<Double> along = new ArrayList<>();
        double run = 0;
        for (int[][] r : s.rings)
            for (int i = 0; i + 1 < r.length; i++) {
                List<int[]> seg = line(r[i][0], r[i][1], r[i + 1][0], r[i + 1][1]);
                double len = Math.hypot(r[i + 1][0] - r[i][0], r[i + 1][1] - r[i][1]);
                for (int j = pts.isEmpty() ? 0 : 1; j < seg.size(); j++) {
                    pts.add(seg.get(j));
                    along.add(run + len * j / Math.max(1, seg.size() - 1));
                }
                run += len;
            }
        if (pts.size() < 2 || run < 2) return;
        double total = run;
        int[] a = pts.get(0), b = pts.get(pts.size() - 1);
        int endA = 2 * (terrain(a[0], a[1]) + 1), endB = 2 * (terrain(b[0], b[1]) + 1);
        // how high it must be over each point to clear what's below
        int[] need = new int[pts.size()];
        int peak = Integer.MIN_VALUE;
        for (int i = 0; i < pts.size(); i++) {
            int nd = Integer.MIN_VALUE;
            // near the ends, roads are the ones leading onto the bridge, not ones to clear
            boolean ends = along.get(i) < 2 * half + 3 || along.get(i) > total - 2 * half - 3;
            for (int dx = -half; dx <= half; dx++)
                for (int dz = -half; dz <= half; dz++) {
                    int x = pts.get(i)[0] + dx, z = pts.get(i)[1] + dz;
                    byte t = type(x, z);
                    if (t == WATER) nd = Math.max(nd, 2 * (base(x, z) + 1 + (railway ? 2 : drive ? 4 : 3)));
                    else if (ends) continue;
                    else if (t == ROAD || t == LINE || t == SIDEWALK || t == RAIL || t == PATH || t == PLAZA || t == CROSSING)
                        nd = Math.max(nd, 2 * (terrain(x, z) + 1 + (t == PATH || t == SIDEWALK ? 4 : 5)));
                }
            need[i] = nd;
            peak = Math.max(peak, nd);
        }
        boolean high = false;
        int[] top = new int[pts.size()];
        for (int i = 0; i < pts.size(); i++) {
            double d = along.get(i);
            int lerp = (int) Math.round(endA + (endB - endA) * d / total);
            int ramp = (int) Math.min(endA + Math.floor(d), endB + Math.floor(total - d));
            int t = Math.max(lerp, Math.min(peak, ramp));
            if (railway) t = Math.max(endA, endB); // trains can't climb steps: keep the track level with the line leading to it
            if (railway && (t & 1) == 1) t++;
            top[i] = t;
            high |= t >= 2 * (terrain(pts.get(i)[0], pts.get(i)[1]) + 1) + 3;
        }
        int lastPier = -1, lastLamp = -1, n = 0;
        for (int i = 0; i < pts.size(); i++) {
            int px = pts.get(i)[0], pz = pts.get(i)[1];
            double d = along.get(i);
            boolean pier = high && (int) (d / 10) != lastPier && d > 3 && d < total - 3;
            boolean lamp = high && drive && (int) ((d + 8) / 16) != lastLamp;
            if (pier) lastPier = (int) (d / 10);
            if (lamp) lastLamp = (int) ((d + 8) / 16);
            byte rdir = Math.abs(b[0] - a[0]) >= Math.abs(b[1] - a[1]) ? E : N;
            for (int dx = -half; dx <= half; dx++)
                for (int dz = -half; dz <= half; dz++) {
                    int x = px + dx, z = pz + dz;
                    if (!inside(x, z)) continue;
                    int ring = Math.max(Math.abs(dx), Math.abs(dz));
                    Cols c = colsFor(x, z);
                    c.extras();
                    int k = idx(x, z);
                    byte ty;
                    if (railway) ty = dx == 0 && dz == 0 ? RAIL : PLAZA;
                    else if (!drive) ty = PATH;
                    else if (ring == half && w >= 5 && opt.pavements()) ty = SIDEWALK;
                    else ty = dx == 0 && dz == 0 && roadWidth(hw) >= 5 && n % 8 < 4 ? LINE : ROAD;
                    boolean centre = dx == 0 && dz == 0;
                    if (c.deck[k] == Short.MIN_VALUE || top[i] > c.deck[k] || centre && top[i] == c.deck[k]) {
                        c.deck[k] = (short) top[i];
                        // the middle of a bridge wins over the edges of the next step along
                        if (c.deckType[k] == NONE || centre || ty != SIDEWALK) c.deckType[k] = ty;
                    }
                    if (ty == RAIL) {
                        c.building();
                        c.dir[k] = rdir;
                    }
                    if (ring == half && (pier || lamp)) c.fix[k] |= (byte) ((pier ? FIX_PIER : 0) | (lamp ? FIX_LAMP : 0));
                }
            n++;
        }
    }

    /** Zebra stripes where footpaths cross roads: white bands along the road, every other block across it. */
    private void crossings(List<long[]> nodes) {
        for (long[] p : nodes) {
            int cx = (int) p[0], cz = (int) p[1];
            if (!isRoad(type(cx, cz))) continue;
            // which way the road runs: the axis with more road along it
            int alongX = 0, alongZ = 0;
            for (int d = -8; d <= 8; d++) {
                if (isRoad(type(cx + d, cz))) alongX++;
                if (isRoad(type(cx, cz + d))) alongZ++;
            }
            boolean runsX = alongX >= alongZ;
            for (int u = -1; u <= 1; u++)
                for (int v = -7; v <= 7; v++) {
                    int x = runsX ? cx + u : cx + v, z = runsX ? cz + v : cz + u;
                    if (Math.floorMod(v, 2) == 0 && isRoad(type(x, z))) put(x, z, CROSSING);
                }
        }
    }

    private static boolean isRoad(byte t) {
        return t == ROAD || t == LINE || t == CROSSING;
    }

    /** Street lamps: the real ones where the map has them, otherwise one every 30 blocks along each street, sides taking turns. */
    private void lamps(List<long[]> real, List<Shape> roads) {
        int placed = 0;
        for (long[] p : real) {
            int x = (int) p[0], z = (int) p[1];
            // mapped on the road itself? move it to the nearest kerb
            outer:
            for (int r = 0; r <= 4; r++)
                for (int dx = -r; dx <= r; dx++)
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        if (lampSpot(type(x + dx, z + dz)) && deckTop(x + dx, z + dz) == NO_DECK) {
                            putFix(x + dx, z + dz, FIX_LAMP);
                            placed++;
                            break outer;
                        }
                    }
        }
        if (placed >= 10) return;
        for (Shape s : roads) {
            String ty = tag(s.tags, "highway");
            if (!drivable(ty) || roadWidth(ty) < 5) continue;
            double run = 0, next = 15;
            int side = 1;
            for (int[][] r : s.rings)
                for (int i = 0; i + 1 < r.length; i++) {
                    double dx = r[i + 1][0] - r[i][0], dz = r[i + 1][1] - r[i][1], len = Math.hypot(dx, dz);
                    if (len < 0.5) continue;
                    while (run + len >= next) {
                        double f = (next - run) / len;
                        double px = r[i][0] + dx * f, pz = r[i][1] + dz * f, nx = -dz / len * side, nz = dx / len * side;
                        int off = roadWidth(ty) / 2 + 1;
                        int lx = (int) Math.round(px + nx * off), lz = (int) Math.round(pz + nz * off);
                        if (lampSpot(type(lx, lz)) && deckTop(lx, lz) == NO_DECK) putFix(lx, lz, FIX_LAMP);
                        side = -side;
                        next += 30;
                    }
                    run += len;
                }
        }
    }

    private static boolean lampSpot(byte t) {
        return t == SIDEWALK || t == NONE || t == PARK || t == PLAZA || t == FIELD;
    }

    /** A line of cells where every step is to a side neighbour, so fences and walls join up on diagonals too. */
    static List<int[]> line4(int x0, int z0, int x1, int z1) {
        List<int[]> out = new ArrayList<>();
        int[] prev = null;
        for (int[] p : line(x0, z0, x1, z1)) {
            if (prev != null && prev[0] != p[0] && prev[1] != p[1]) out.add(new int[]{p[0], prev[1]});
            out.add(p);
            prev = p;
        }
        return out;
    }

    /** Somewhere a fence can stand: not across roads, paths, rails, water, buildings or bridges. */
    private boolean fenceSpot(int x, int z) {
        byte t = type(x, z);
        return (t == NONE || t == PARK || t == FOREST || t == FIELD || t == SAND || t == PLAZA || t == PITCH_LINE)
                && deckTop(x, z) == NO_DECK && inside(x, z);
    }

    /** A mapped fence, wall, hedge or railing along its line. */
    private void barrier(Shape s) {
        String b = tag(s.tags, "barrier"), ft = tag(s.tags, "fence_type"), mat = tag(s.tags, "material") + tag(s.tags, "wall");
        int kind, h;
        switch (b) {
            case "hedge", "hedge_bank" -> { kind = FENCE_HEDGE; h = 2; }
            case "wall" -> { kind = mat.contains("brick") ? FENCE_BRICK : FENCE_STONE; h = 1; }
            case "city_wall" -> { kind = FENCE_CITY; h = 4; }
            case "retaining_wall" -> { kind = FENCE_CITY; h = 1; }
            case "guard_rail", "handrail", "railing" -> { kind = FENCE_METAL; h = 1; }
            case "fence" -> {
                kind = switch (ft) {
                    case "chain_link", "metal", "railing", "wire", "electric", "barbed_wire", "metal_bars", "mesh" -> FENCE_METAL;
                    case "concrete", "stone" -> FENCE_STONE;
                    default -> FENCE_WOOD;
                };
                h = 1;
            }
            default -> { return; }
        }
        try {
            String ht = tag(s.tags, "height").replaceAll("[^0-9.]", "");
            if (!ht.isEmpty()) h = (int) Math.round(Double.parseDouble(ht));
        } catch (NumberFormatException ignored) {
            // the usual height
        }
        h = Math.max(1, Math.min(kind == FENCE_CITY ? 12 : 4, h));
        byte code = (byte) (kind | h << 4);
        for (int[][] r : s.rings)
            for (int i = 0; i + 1 < r.length; i++)
                for (int[] p : line4(r[i][0], r[i][1], r[i + 1][0], r[i + 1][1])) {
                    if (!fenceSpot(p[0], p[1])) continue;
                    Cols c = colsFor(p[0], p[1]);
                    c.extras();
                    c.fence[idx(p[0], p[1])] = code;
                }
    }

    /** A gate or bollard: on the fence it belongs to (the nearest fence cell, a block or two away), or on its own. */
    private void gate(int x, int z, int kind) {
        for (int r = 0; r <= 2; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int k = fence(x + dx, z + dz) & 15;
                    if (k != 0 && k != FENCE_GATE && k != FENCE_BOLLARD) {
                        // a gate in a wall or hedge is still a gate; a bollard in a fence is just more fence
                        if (kind == FENCE_GATE) colsFor(x + dx, z + dz).fence[idx(x + dx, z + dz)] = (byte) (FENCE_GATE | 1 << 4);
                        return;
                    }
                }
        // not on a fence: a lone bollard on a path or square (never on a road), or a gate across a footpath
        byte t = type(x, z);
        if (!inside(x, z) || deckTop(x, z) != NO_DECK || t == ROAD || t == LINE || t == CROSSING || t == RAIL || t == WATER
                || t == WALL || t == INSIDE || t == DOOR || t == PLOT) return;
        Cols c = colsFor(x, z);
        c.extras();
        c.fence[idx(x, z)] = (byte) (kind | 1 << 4);
    }

    /** Water sits level: the lowest ground around it, minus one. */
    private void water(Set<Long> cells) {
        if (cells.isEmpty()) return;
        int level = Integer.MAX_VALUE;
        for (long k : cells) level = Math.min(level, terrain(ux(k), uz(k)));
        level -= 1;
        for (long k : cells) {
            int x = ux(k), z = uz(k);
            boolean already = type(x, z) == WATER;
            put(x, z, WATER);
            int prev = already ? base(x, z) : Integer.MAX_VALUE;
            putBase(x, z, Math.min(prev, level));
        }
        waters++;
    }

    /** Street names: a list for the map, and a name sign on a post every so often along each named road. */
    private void nameStreets(List<Shape> roads) {
        Map<String, double[]> best = new LinkedHashMap<>();
        for (Shape s : roads) {
            String name = tag(s.tags, "name");
            if (name.isEmpty()) continue;
            String ty = tag(s.tags, "highway");
            double total = 0;
            int[] mid = null;
            for (int[][] r : s.rings) for (int i = 0; i + 1 < r.length; i++) total += Math.hypot(r[i + 1][0] - r[i][0], r[i + 1][1] - r[i][1]);
            double run = 0, next = 8;
            int side = 1;
            for (int[][] r : s.rings)
                for (int i = 0; i + 1 < r.length; i++) {
                    double dx = r[i + 1][0] - r[i][0], dz = r[i + 1][1] - r[i][1], len = Math.hypot(dx, dz);
                    if (len < 0.5) continue;
                    while (run + len >= next) {
                        double f = (next - run) / len;
                        int px = (int) Math.round(r[i][0] + dx * f), pz = (int) Math.round(r[i][1] + dz * f);
                        if (mid == null && next >= total / 2) mid = new int[]{px, pz};
                        if (opt.detailed() && drivable(ty) && roadWidth(ty) >= 3) {
                            // stand it just off the road, on the pavement or verge
                            double nx = -dz / len * side, nz = dx / len * side;
                            int off = roadWidth(ty) / 2 + (opt.pavements() ? 2 : 1);
                            int sx = (int) Math.round(px + nx * off), sz = (int) Math.round(pz + nz * off);
                            byte t = type(sx, sz);
                            if (t == SIDEWALK || t == NONE || t == PARK || t == PLAZA || t == FIELD) {
                                // the front faces the road
                                double th = Math.toDegrees(Math.atan2(nx, -nz));
                                int rot = Math.floorMod(Math.round((float) (th / 22.5)), 16);
                                jobs.add(new Job(JOB_STREET_SIGN, sx, terrain(sx, sz) + 1, sz, rot, name, s.id));
                            }
                            side = -side;
                        }
                        next += 90;
                    }
                    run += len;
                }
            if (mid == null && s.rings.get(0).length > 0) mid = s.rings.get(0)[s.rings.get(0).length / 2];
            double[] b = best.get(name);
            if (mid != null && (b == null || total > b[0])) best.put(name, new double[]{total, mid[0], mid[1]});
        }
        for (Map.Entry<String, double[]> en : best.entrySet())
            streets.add(new Street(en.getKey(), (int) en.getValue()[1], (int) en.getValue()[2]));
        streets.sort(Comparator.comparing(Street::name, String.CASE_INSENSITIVE_ORDER));
    }

    private void building(Shape s) {
        String type = tag(s.tags, "building");
        Set<Long> inside = fill(s.rings);
        Set<Long> edge = outline(s.rings);
        if (inside.size() + edge.size() < 3) return;
        int h = defaultHeight(type);
        try {
            if (s.tags.has("height")) h = (int) Math.round(Double.parseDouble(tag(s.tags, "height").replaceAll("[^0-9.]", "")));
            else if (s.tags.has("building:levels")) h = (int) Math.round(Double.parseDouble(tag(s.tags, "building:levels").replaceAll("[^0-9.]", "")) * 3.5) + 1;
        } catch (NumberFormatException ignored) {
            // keep the default
        }
        h = Math.max(3, Math.min(120, h));
        // mapped in parts? Then the parts give the real shape and the outline just covers any gaps, low and flat
        int partsLow = Integer.MAX_VALUE;
        if (!parts.isEmpty()) {
            for (long k : inside) for (Part p : partAt.getOrDefault(k, List.of())) partsLow = Math.min(partsLow, p.wallTop);
            for (long k : edge) for (Part p : partAt.getOrDefault(k, List.of())) partsLow = Math.min(partsLow, p.wallTop);
        }
        boolean hasParts = partsLow != Integer.MAX_VALUE;
        if (hasParts) h = Math.max(3, Math.min(h, partsLow));
        int style = opt.buildings();
        if (style == RealSettings.Options.LOW) h = Math.min(h, 3);
        // the whole building sits level on the ground at its middle
        long sx = 0, sz = 0;
        for (long k : edge) { sx += ux(k); sz += uz(k); }
        int base = terrain((int) (sx / edge.size()), (int) (sz / edge.size()));
        int mat = material(type, s.id);
        // real materials, colours and roof shapes (new worlds only, so older ones keep generating the same)
        boolean real = opt.detailed();
        int realMat = real ? RealStyle.material(tag(s.tags, "building:material")) : -1;
        if (realMat >= 0) mat = realMat;
        for (long k : inside) putBuilding(ux(k), uz(k), INSIDE, base, h, mat);
        for (long k : edge) putBuilding(ux(k), uz(k), WALL, base, h, mat);
        buildings++;
        int wc = RealStyle.wall(tag(s.tags, "building:colour"));
        int rc = RealStyle.roof(tag(s.tags, "roof:colour"));
        if (rc == 0) rc = RealStyle.roofMaterial(tag(s.tags, "roof:material"));
        if (real && (wc != 0 || rc != 0)) {
            for (long k : inside) { Cols c = colsFor(ux(k), uz(k)); c.wcol[idx(ux(k), uz(k))] = (byte) wc; c.rcol[idx(ux(k), uz(k))] = (byte) rc; }
            for (long k : edge) { Cols c = colsFor(ux(k), uz(k)); c.wcol[idx(ux(k), uz(k))] = (byte) wc; c.rcol[idx(ux(k), uz(k))] = (byte) rc; }
        }
        if (opt.detailed() && style == RealSettings.Options.FULL && !hasParts) {
            JsonObject poi = null;
            for (long k : inside) if ((poi = pois.get(k)) != null) break;
            List<String> cand = RealPlots.candidates(type, s.tags, poi);
            List<String> own = List.of();
            if (opt.myHouses() > 0 && RealPlots.mineFits(type) && RealPlots.chance(opt.myHouses(), s.id)) {
                if (mine == null) mine = RealPlots.mine();
                own = mine;
            }
            if (!cand.isEmpty() || !own.isEmpty()) {
                Set<Long> cells = new HashSet<>(inside);
                cells.addAll(edge);
                pending.add(own.isEmpty() ? new Pending(s, cells, base, cand, List.of()) : new Pending(s, cells, base, own, cand));
            }
        }

        // furniture on the ground floor (placed later, once a player is near)
        if (opt.detailed() && style == RealSettings.Options.FULL && inside.size() >= 9 && inside.size() <= 900) {
            JsonObject poi = null;
            for (long k : inside) if ((poi = pois.get(k)) != null) break;
            String shop = tag(s.tags, "shop"), amenity = tag(s.tags, "amenity");
            if (poi != null) {
                if (shop.isEmpty()) shop = tag(poi, "shop");
                if (amenity.isEmpty()) amenity = tag(poi, "amenity");
            }
            com.simbuild.build.Furnisher.Preset preset = com.simbuild.build.Furnisher.forBuilding(type, shop, amenity);
            if (preset == null && RealPlots.houseLike(type)) preset = com.simbuild.build.Furnisher.homeRoom(s.id);
            if (preset != null && h >= 3) {
                long sx2 = 0, sz2 = 0;
                for (long k : inside) { sx2 += ux(k); sz2 += uz(k); }
                int mx2 = (int) (sx2 / inside.size()), mz2 = (int) (sz2 / inside.size());
                long seed = -1;
                long bestD = Long.MAX_VALUE;
                for (long k : inside) {
                    long d = (long) (ux(k) - mx2) * (ux(k) - mx2) + (long) (uz(k) - mz2) * (uz(k) - mz2);
                    if (d < bestD || d == bestD && k < seed) { bestD = d; seed = k; }
                }
                jobs.add(new Job(JOB_FURNISH, ux(seed), base + 1, uz(seed), preset.ordinal(), "", s.id));
            }
        }
        String number = tag(s.tags, "addr:housenumber");
        if (number.isEmpty()) for (long k : inside) {
            String a = addresses.get(k);
            if (a == null && pois.get(k) != null) a = tag(pois.get(k), "addr:housenumber");
            if (a != null && !a.isEmpty()) { number = a; break; }
        }

        if (!number.isEmpty()) numbers.put(s.id, number);

        // a doorway in the middle of the longest wall
        if (opt.doors() && style == RealSettings.Options.FULL) {
            int[][] ring = s.rings.get(0);
            int best = 0;
            double bestLen = -1;
            for (int i = 0; i + 1 < ring.length; i++) {
                double len = Math.hypot(ring[i + 1][0] - ring[i][0], ring[i + 1][1] - ring[i][1]);
                if (len > bestLen) { bestLen = len; best = i; }
            }
            if (bestLen >= 3) {
                int dx = (ring[best][0] + ring[best + 1][0]) / 2, dz = (ring[best][1] + ring[best + 1][1]) / 2;
                if (type(dx, dz) == WALL) {
                    colsFor(dx, dz).type[idx(dx, dz)] = DOOR;
                    // the house number over the door, on the outside
                    if (opt.detailed() && !number.isEmpty()) {
                        int[][] nb = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
                        for (int o = 0; o < 4; o++) {
                            long n = pack(dx + nb[o][0], dz + nb[o][1]);
                            if (!inside.contains(n) && !edge.contains(n)) {
                                jobs.add(new Job(JOB_NUMBER, dx + nb[o][0], base + 3, dz + nb[o][1], o, number, s.id));
                                break;
                            }
                        }
                    }
                }
            }
        }

        // roof: distance from the outer wall, so any shape gets a neat hip roof
        if (style != RealSettings.Options.FULL || hasParts) return;
        String roofShape = real ? tag(s.tags, "roof:shape") : "";
        if (opt.realShapes() && opt.pitchedRoofs() && shaped(roofShape)) {
            Set<Long> all0 = new HashSet<>(inside);
            all0.addAll(edge);
            shapeRoof(all0, edge, roofShape, roofHeight(s.tags, roofShape, all0, Math.max(1, Math.min(7, h / 2 + 1))), h, base);
            return;
        }
        boolean pitch = opt.pitchedRoofs() && (roofShape.isEmpty() ? pitched(type, inside.size(), h) : !roofShape.equals("flat"));
        Set<Long> all = new HashSet<>(inside);
        all.addAll(edge);
        boolean gable = switch (roofShape) {
            case "gabled", "saltbox", "gambrel", "half-hipped", "round", "skillion" -> true;
            case "" -> real && RealPlots.houseLike(type) && inside.size() < 400 && (s.id & 1) == 0;
            default -> false;
        };
        if (pitch && gable) {
            gableRoof(all, edge, Math.max(1, Math.min(7, h / 2 + 1)));
            return;
        }
        Map<Long, Integer> dist = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        for (long k : edge) { dist.put(k, 0); q.add(k); }
        int[][] nb = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        while (!q.isEmpty()) {
            long k = q.poll();
            int d = dist.get(k);
            for (int[] o : nb) {
                long n = pack(ux(k) + o[0], uz(k) + o[1]);
                if (all.contains(n) && !dist.containsKey(n)) { dist.put(n, d + 1); q.add(n); }
            }
        }
        int cap = pitch ? Math.max(1, Math.min(7, h / 2 + 1)) : 0;
        for (Map.Entry<Long, Integer> en : dist.entrySet()) {
            int x = ux(en.getKey()), z = uz(en.getKey());
            Cols c = colsFor(x, z);
            c.building();
            int i = idx(x, z);
            int d = Math.min(en.getValue(), cap);
            c.rise[i] = (byte) d;
            byte dir = FLAT;
            if (pitch && en.getValue() < cap) {
                for (int o = 0; o < 4; o++) {
                    Integer nd = dist.get(pack(x + nb[o][0], z + nb[o][1]));
                    if (nd != null && nd > en.getValue()) { dir = (byte) o; break; }
                }
            }
            c.dir[i] = dir;
        }
    }

    // ------------------------------------------------------------------ building parts (real 3D shapes)

    /** A mapped building part: where it starts above the ground, where its walls stop, and its roof. Heights in blocks (metres). */
    private record Part(Shape shape, int minH, int wallTop, String roof, double roofTag) {}
    private final List<Part> parts = new ArrayList<>();
    /** Parts by the cell their middle is in (to find which outline they belong to). */
    private final Map<Long, List<Part>> partAt = new HashMap<>();

    private static double num(JsonObject t, String k) {
        try {
            String v = tag(t, k).replace(',', '.').replaceAll("[^0-9.\\-]", "");
            return v.isEmpty() ? Double.NaN : Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private void addPart(Shape s) {
        JsonObject t = s.tags;
        String roof = tag(t, "roof:shape");
        double roofTag = num(t, "roof:height");
        if (Double.isNaN(roofTag) && !Double.isNaN(num(t, "roof:levels"))) roofTag = num(t, "roof:levels") * 3;
        double height = num(t, "height"), levels = num(t, "building:levels");
        double minH = num(t, "min_height");
        if (Double.isNaN(minH)) minH = Double.isNaN(num(t, "building:min_level")) ? 0 : num(t, "building:min_level") * 3.5;
        int wallTop;
        if (!Double.isNaN(height)) wallTop = (int) Math.round(height - (Double.isNaN(roofTag) ? 0 : roofTag));
        else if (!Double.isNaN(levels)) wallTop = (int) Math.round(levels * 3.5);
        else wallTop = (int) Math.round(minH) + 4;
        int lo = (int) Math.max(0, Math.round(minH));
        wallTop = Math.max(lo + 1, Math.min(250, wallTop));
        Part p = new Part(s, Math.min(lo, 250), wallTop, roof, roofTag);
        parts.add(p);
        long sx = 0, sz = 0, n = 0;
        for (int[] q : s.rings.get(0)) { sx += q[0]; sz += q[1]; n++; }
        if (n > 0) partAt.computeIfAbsent(pack((int) (sx / n), (int) (sz / n)), k -> new ArrayList<>()).add(p);
    }

    /** Roof shapes drawn as a shape (rather than a plain hip or gable). */
    private static boolean shaped(String roof) {
        return switch (roof) {
            case "dome", "onion", "cone", "pyramidal", "hipped", "half-hipped", "mansard", "gabled", "saltbox", "gambrel", "round", "skillion" -> true;
            default -> false;
        };
    }

    /** How tall a roof is: the mapped roof height, or a sensible one for its shape and size. */
    private static int roofHeight(JsonObject t, String roof, Set<Long> cells, int fallback) {
        double tagH = num(t, "roof:height");
        if (Double.isNaN(tagH) && !Double.isNaN(num(t, "roof:levels"))) tagH = num(t, "roof:levels") * 3;
        if (!Double.isNaN(tagH)) return (int) Math.max(1, Math.min(100, Math.round(tagH)));
        double r = radius(cells);
        return (int) Math.max(1, Math.min(100, Math.round(switch (roof) {
            case "dome", "round" -> r;
            case "onion" -> r * 1.6;
            case "cone" -> r * 2.2;
            case "pyramidal" -> r * 0.9;
            default -> fallback;
        })));
    }

    /** Half the width of a footprint (how far its middle is from its edge, straight across). */
    private static double radius(Set<Long> cells) {
        int bx0 = Integer.MAX_VALUE, bx1 = Integer.MIN_VALUE, bz0 = Integer.MAX_VALUE, bz1 = Integer.MIN_VALUE;
        for (long k : cells) { bx0 = Math.min(bx0, ux(k)); bx1 = Math.max(bx1, ux(k)); bz0 = Math.min(bz0, uz(k)); bz1 = Math.max(bz1, uz(k)); }
        return Math.max(1, Math.min(bx1 - bx0 + 1, bz1 - bz0 + 1) / 2.0);
    }

    /** Raise every building part: lowest top first, so taller parts (towers, spires) end up on top of lower ones. */
    private void buildParts() {
        if (parts.isEmpty()) return;
        parts.sort(Comparator.comparingInt(Part::wallTop));
        Set<Long> covered = new HashSet<>();
        for (Part p : parts) {
            Set<Long> inside = fill(p.shape.rings), edge = outline(p.shape.rings);
            Set<Long> all = new HashSet<>(inside);
            all.addAll(edge);
            if (all.size() < 2) continue;
            // the part stands on its building's floor (or its own ground if it has no outline)
            long sx = 0, sz = 0;
            for (long k : all) { sx += ux(k); sz += uz(k); }
            int cx = (int) (sx / all.size()), cz = (int) (sz / all.size());
            byte under = type(cx, cz);
            int base = under == WALL || under == INSIDE || under == DOOR ? base(cx, cz) : terrain(cx, cz);
            String roof = opt.pitchedRoofs() ? p.roof : "flat";
            int roofH = shaped(roof) ? roofHeight(p.shape.tags, roof, all, Math.max(1, Math.min(7, (p.wallTop - p.minH) / 2 + 1))) : 0;
            int top = Math.min(p.wallTop, 318 - base - roofH - 2);
            int mat = mat(cx, cz);
            int realMat = RealStyle.material(tag(p.shape.tags, "building:material"));
            if (realMat >= 0) mat = realMat;
            int wc = RealStyle.wall(tag(p.shape.tags, "building:colour"));
            int rc = RealStyle.roof(tag(p.shape.tags, "roof:colour"));
            if (rc == 0) rc = RealStyle.roofMaterial(tag(p.shape.tags, "roof:material"));
            for (long k : all) {
                int x = ux(k), z = uz(k);
                if (!inside(x, z)) continue;
                byte was = type(x, z);
                boolean wasBuilding = was == WALL || was == INSIDE || was == DOOR;
                Cols c = colsFor(x, z);
                c.building();
                int i = idx(x, z);
                int lift = p.minH;
                if (covered.contains(k)) lift = Math.min(lift, c.lift[i] & 0xFF);
                // keep the outline's doorway; a part's own edge is wall, its middle is inside
                c.type[i] = was == DOOR && edge.contains(k) && lift == 0 ? DOOR : edge.contains(k) ? WALL : INSIDE;
                if (!wasBuilding) c.base[i] = (short) base;
                c.height[i] = (byte) Math.min(255, Math.max(1, top));
                c.lift[i] = (byte) Math.min(255, lift);
                c.mat[i] = (byte) mat;
                if (wc != 0) c.wcol[i] = (byte) wc;
                if (rc != 0) c.rcol[i] = (byte) rc;
                c.rise[i] = 0;
                c.dir[i] = FLAT;
                covered.add(k);
            }
            if (roofH > 0) shapeRoof(all, edge, roof, roofH, top, base);
        }
        parts.clear();
        partAt.clear();
    }

    /** A shaped roof over a footprint: domes, onions, cones and pyramids rise to the middle; hips and gables as usual. */
    private void shapeRoof(Set<Long> all, Set<Long> edge, String roof, int roofH, int h, int base) {
        roofH = Math.max(1, Math.min(roofH, Math.min(127, 318 - base - h - 2)));
        switch (roof) {
            case "gabled", "saltbox", "gambrel", "round", "skillion" -> {
                gableRoof(all, edge, roofH);
                return;
            }
            default -> {}
        }
        // distance in from the edge, and from the middle
        Map<Long, Integer> dist = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        for (long k : all) {
            boolean border = false;
            for (int[] o : new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) if (!all.contains(pack(ux(k) + o[0], uz(k) + o[1]))) border = true;
            if (border) { dist.put(k, 0); q.add(k); }
        }
        int maxD = 0;
        while (!q.isEmpty()) {
            long k = q.poll();
            int d = dist.get(k);
            maxD = Math.max(maxD, d);
            for (int[] o : new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
                long n = pack(ux(k) + o[0], uz(k) + o[1]);
                if (all.contains(n) && !dist.containsKey(n)) { dist.put(n, d + 1); q.add(n); }
            }
        }
        double cx = 0, cz = 0;
        for (long k : all) { cx += ux(k); cz += uz(k); }
        cx /= all.size(); cz /= all.size();
        double rmax = 0.5;
        for (long k : all) rmax = Math.max(rmax, Math.hypot(ux(k) - cx, uz(k) - cz));
        rmax += 0.5;
        Map<Long, Integer> rise = new HashMap<>();
        for (long k : all) {
            double rn = Math.min(1, Math.hypot(ux(k) - cx, uz(k) - cz) / rmax);
            int d = dist.getOrDefault(k, 0);
            double v = switch (roof) {
                case "dome" -> roofH * Math.sqrt(Math.max(0, 1 - rn * rn));
                case "onion" -> roofH * (rn < 0.15 ? 1 : Math.pow(Math.max(0, 1 - rn * rn), 0.35) * 0.75);
                case "cone" -> roofH * (1 - rn);
                case "pyramidal" -> maxD == 0 ? 0 : roofH * (double) d / maxD;
                default -> Math.min(d, roofH); // hipped and friends
            };
            rise.put(k, (int) Math.max(0, Math.min(roofH, Math.round(v))));
        }
        int[][] nb = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (long k : all) {
            int x = ux(k), z = uz(k);
            if (!inside(x, z)) continue;
            int r = rise.get(k);
            byte dir = FLAT;
            // a stair where the roof climbs one block to the next cell; steeper or level gets a slab
            for (int o = 0; o < 4; o++) {
                Integer nr = rise.get(pack(x + nb[o][0], z + nb[o][1]));
                if (nr != null && nr == r + 1) { dir = (byte) o; break; }
            }
            Cols c = colsFor(x, z);
            c.building();
            int i = idx(x, z);
            c.rise[i] = (byte) r;
            c.dir[i] = dir;
        }
    }

    /** A gable roof: slopes rise from the two long sides; the short ends are walls up to the roof line. */
    private void gableRoof(Set<Long> all, Set<Long> edge, int cap) {
        int bx0 = Integer.MAX_VALUE, bx1 = Integer.MIN_VALUE, bz0 = Integer.MAX_VALUE, bz1 = Integer.MIN_VALUE;
        for (long k : all) { bx0 = Math.min(bx0, ux(k)); bx1 = Math.max(bx1, ux(k)); bz0 = Math.min(bz0, uz(k)); bz1 = Math.max(bz1, uz(k)); }
        boolean ridgeAlongX = bx1 - bx0 >= bz1 - bz0;
        // across the ridge: north/south when the ridge runs east-west, else west/east
        int ax = ridgeAlongX ? 0 : 1, az = ridgeAlongX ? 1 : 0;
        byte lo = ridgeAlongX ? N : W, hi = ridgeAlongX ? S : E;
        for (long k : all) {
            int x = ux(k), z = uz(k);
            int a = 0, b = 0;
            while (all.contains(pack(x - ax * (a + 1), z - az * (a + 1)))) a++;
            while (all.contains(pack(x + ax * (b + 1), z + az * (b + 1)))) b++;
            int d = Math.min(a, b);
            Cols c = colsFor(x, z);
            c.building();
            int i = idx(x, z);
            c.rise[i] = (byte) Math.min(d, cap);
            byte dir = d >= cap || a == b ? FLAT : a < b ? hi : lo;
            // a wall cell that isn't on a long side is a gable end
            if (edge.contains(k) && d > 0) dir = (byte) (dir | GABLE);
            c.dir[i] = dir;
        }
    }

    /** Swap matching real buildings for catalog builds, where one fits the plot. */
    private void placePlots() {
        Set<Long> claimed = new HashSet<>();
        for (Pending p : pending) {
            int bx0 = Integer.MAX_VALUE, bx1 = Integer.MIN_VALUE, bz0 = Integer.MAX_VALUE, bz1 = Integer.MIN_VALUE;
            for (long k : p.cells) { bx0 = Math.min(bx0, ux(k)); bx1 = Math.max(bx1, ux(k)); bz0 = Math.min(bz0, uz(k)); bz1 = Math.max(bz1, uz(k)); }
            int cx = (bx0 + bx1) / 2, cz = (bz0 + bz1) / 2;
            int facingRoad = nearestRoad(cx, cz, Math.max(bx1 - bx0, bz1 - bz0) / 2 + 40);
            RealPlots.CellTest free = (x, z) -> {
                long k = pack(cx + x, cz + z);
                if (claimed.contains(k)) return false;
                if (p.cells.contains(k)) return true;
                byte t = type(cx + x, cz + z);
                return t == NONE || t == PARK || t == FIELD || t == FOREST || t == SAND || t == PLAZA;
            };
            RealPlots.Fit fit = RealPlots.fit(p.candidates, bx1 - bx0 + 1, bz1 - bz0 + 1, facingRoad, p.shape.id, free);
            if (fit == null && !p.fallback.isEmpty()) fit = RealPlots.fit(p.fallback, bx1 - bx0 + 1, bz1 - bz0 + 1, facingRoad, p.shape.id, free);
            if (fit == null) continue;
            for (long k : p.cells) putBuilding(ux(k), uz(k), PLOT, p.base, 0, 0);
            for (int x = fit.x0(); x <= fit.x1(); x++)
                for (int z = fit.z0(); z <= fit.z1(); z++) {
                    putBuilding(cx + x, cz + z, PLOT, p.base, 0, 0);
                    claimed.add(pack(cx + x, cz + z));
                }
            plots.add(new Plot(fit.id(), cx + fit.ox(), p.base + 1, cz + fit.oz(), fit.facing()));
            // the box building's interior and number go; the number moves to a post out front
            long id = p.shape.id;
            String number = numbers.getOrDefault(id, "");
            jobs.removeIf(j -> j.id() == id && (j.kind() == JOB_FURNISH || j.kind() == JOB_NUMBER));
            if (!number.isEmpty()) {
                int fx = cx + (fit.x0() + fit.x1()) / 2, fz = cz + (fit.z0() + fit.z1()) / 2;
                switch (fit.facing()) {
                    case 0 -> fz = cz + fit.z0() - 1;
                    case 1 -> fx = cx + fit.x1() + 1;
                    case 2 -> fz = cz + fit.z1() + 1;
                    default -> fx = cx + fit.x0() - 1;
                }
                // beside the path, not on it
                if (fit.facing() == 0 || fit.facing() == 2) fx += 2; else fz += 2;
                byte t = type(fx, fz);
                if (t == NONE || t == PARK || t == SIDEWALK || t == PLAZA || t == FIELD) {
                    int rot = switch (fit.facing()) { case 0 -> 8; case 1 -> 12; case 2 -> 0; default -> 4; };
                    jobs.add(new Job(JOB_NUMBER_POST, fx, terrain(fx, fz) + 1, fz, rot, number, id));
                }
            }
        }
        pending.clear();
        pois.clear();
        addresses.clear();
        numbers.clear();
    }

    /** Which way (0-3 = N E S W) the nearest road or pavement is from a point. */
    private int nearestRoad(int x, int z, int reach) {
        int[][] nb = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        int best = 2, bestD = Integer.MAX_VALUE;
        for (int o = 0; o < 4; o++)
            for (int d = 1; d < reach && d < bestD; d++) {
                byte t = type(x + nb[o][0] * d, z + nb[o][1] * d);
                if (t == ROAD || t == SIDEWALK || t == LINE || t == PATH) { bestD = d; best = o; break; }
            }
        return best;
    }

    /** A road near the middle to start on, as {x, y, z}. */
    /** Outlines in blocks, to the centimetre (the town uses whole blocks). */
    private List<double[][]> ringsD(JsonObject el) {
        List<double[][]> out = new ArrayList<>();
        List<JsonArray> geoms = new ArrayList<>();
        if (el.has("geometry")) geoms.add(el.getAsJsonArray("geometry"));
        if (el.has("members")) for (JsonElement mm : el.getAsJsonArray("members")) {
            JsonObject mo = mm.getAsJsonObject();
            if (mo.has("geometry") && !"inner".equals(mo.has("role") ? mo.get("role").getAsString() : "")) geoms.add(mo.getAsJsonArray("geometry"));
        }
        for (JsonArray g : geoms) {
            List<double[]> pts = new ArrayList<>();
            for (JsonElement p : g) {
                if (!p.isJsonObject() || !p.getAsJsonObject().has("lat")) continue;
                JsonObject po = p.getAsJsonObject();
                pts.add(new double[]{(po.get("lon").getAsDouble() - lon0) * mPerLon, -(po.get("lat").getAsDouble() - lat0) * mPerLat});
            }
            if (pts.size() >= 3) out.add(pts.toArray(new double[0][]));
        }
        return out;
    }

    private static double[][] largest(List<double[][]> rings) {
        double[][] best = null;
        double ba = -1;
        for (double[][] r : rings) {
            double a = HouseModel.area(r);
            if (a > ba) { ba = a; best = r; }
        }
        return best;
    }

    /**
     * The one-house world: find the building at the address (the one the found point is in, else the one with its house
     * number, else the nearest), clear its ground and queue it to be built in LittleTiles. Nothing mapped there at all:
     * a plain shell where the address is.
     */
    private void oneHouse(Map<Long, JsonObject> raw, List<JsonObject> rawParts, List<double[]> entrances, RealSettings.Location loc) {
        String number = "";
        java.util.regex.Matcher mt = java.util.regex.Pattern.compile("^\\s*([0-9]+[A-Za-z]?)\\b").matcher(loc.place());
        if (mt.find()) number = mt.group(1).toLowerCase(Locale.ROOT);
        JsonObject pick = null;
        double[][] ring = null;
        double bestD = Double.MAX_VALUE;
        int how = 3;
        for (JsonObject o : raw.values()) {
            double[][] r = largest(ringsD(o));
            if (r == null) continue;
            JsonObject t = o.getAsJsonObject("tags");
            int h;
            double d;
            if (HouseModel.insidePoly(r, 0, 0)) { h = 0; d = 0; }
            else {
                d = Double.MAX_VALUE;
                for (int i = 0; i < r.length; i++) {
                    double[] a = r[i], b = r[(i + 1) % r.length];
                    double dx = b[0] - a[0], dz = b[1] - a[1], l2 = dx * dx + dz * dz;
                    double f = l2 == 0 ? 0 : Math.max(0, Math.min(1, (-a[0] * dx - a[1] * dz) / l2));
                    d = Math.min(d, Math.hypot(a[0] + dx * f, a[1] + dz * f));
                }
                h = !number.isEmpty() && number.equals(tag(t, "addr:housenumber").toLowerCase(Locale.ROOT)) && d < 120 ? 1 : d < 40 ? 2 : 3;
            }
            if (h < how || h == how && d < bestD) { how = h; bestD = d; pick = o; ring = r; }
        }
        JsonObject tags;
        long id;
        if (pick == null || how == 3) {
            // nothing mapped: an 8 x 10 shell where the address is
            ring = new double[][]{{-4, -5}, {4, -5}, {4, 5}, {-4, 5}};
            tags = new JsonObject();
            id = 0;
            houseNote = "No building is mapped at this address on OpenStreetMap, so this is a plain shell where it should be";
        } else {
            tags = pick.getAsJsonObject("tags");
            id = pick.has("id") ? pick.get("id").getAsLong() : 0;
        }
        // its parts: the ones whose middle is inside it
        List<double[][]> parts = new ArrayList<>();
        List<JsonObject> partTags = new ArrayList<>();
        for (JsonObject p : rawParts) {
            double[][] r = largest(ringsD(p));
            if (r == null) continue;
            double cx = 0, cz = 0;
            for (double[] q : r) { cx += q[0]; cz += q[1]; }
            if (HouseModel.insidePoly(ring, cx / r.length, cz / r.length)) { parts.add(r); partTags.add(p.getAsJsonObject("tags")); }
        }
        // entrances on (or very near) its walls
        List<double[]> doors = new ArrayList<>();
        for (double[] en : entrances) {
            double d = Double.MAX_VALUE;
            for (int i = 0; i < ring.length; i++) {
                double[] a = ring[i], b = ring[(i + 1) % ring.length];
                double dx = b[0] - a[0], dz = b[1] - a[1], l2 = dx * dx + dz * dz;
                double f = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((en[0] - a[0]) * dx + (en[1] - a[1]) * dz) / l2));
                d = Math.min(d, Math.hypot(a[0] + dx * f - en[0], a[1] + dz * f - en[1]));
            }
            if (d < 1.5) doors.add(en);
        }
        // the ground: level at the middle, cleared under it and a couple of blocks round it
        double mx0 = Double.MAX_VALUE, mx1 = -Double.MAX_VALUE, mz0 = Double.MAX_VALUE, mz1 = -Double.MAX_VALUE;
        List<double[][]> all = new ArrayList<>(parts);
        all.add(ring);
        for (double[][] r : all) for (double[] q : r) { mx0 = Math.min(mx0, q[0]); mx1 = Math.max(mx1, q[0]); mz0 = Math.min(mz0, q[1]); mz1 = Math.max(mz1, q[1]); }
        int cx = (int) Math.floor((mx0 + mx1) / 2), cz = (int) Math.floor((mz0 + mz1) / 2);
        int base = terrain(cx, cz);
        int road = nearestRoad(cx, cz, (int) Math.max(mx1 - mx0, mz1 - mz0) / 2 + 40);
        for (int x = (int) Math.floor(mx0) - 2; x <= (int) Math.ceil(mx1) + 2; x++)
            for (int z = (int) Math.floor(mz0) - 2; z <= (int) Math.ceil(mz1) + 2; z++) {
                boolean on = false, near = false;
                for (double[][] r : all) {
                    if (HouseModel.insidePoly(r, x + 0.5, z + 0.5)) on = true;
                    for (int dx = -2; dx <= 2 && !near; dx++)
                        for (int dz = -2; dz <= 2 && !near; dz++) if (HouseModel.insidePoly(r, x + 0.5 + dx, z + 0.5 + dz)) near = true;
                }
                if (!on && !near) continue;
                byte ty = type(x, z);
                if (on || ty == NONE || ty == PARK || ty == FOREST || ty == FIELD || ty == SAND) {
                    putBuilding(x, z, PLOT, base, 0, 0);   // level ground under it and round it
                    Cols c = cols(x, z);
                    if (c != null && c.fix != null) c.fix[idx(x, z)] = 0;       // no trees in the walls or eaves
                    if (on && c != null && c.fence != null) c.fence[idx(x, z)] = 0;
                }
            }
        HouseModel.Spec spec = new HouseModel.Spec(ring, tags, parts, partTags, doors, road, base,
                opt.windows(), opt.floors(), opt.doors());
        house = HouseModel.build(spec);
        if (houseNote == null) houseNote = house.summary();
        buildings = 1;
        jobs.add(new Job(JOB_HOUSE, cx, base + 1, cz, 0, "", id));
    }

    public int[] findSpawn() {
        if (house != null && house.door() != null) {
            int x = (int) Math.floor(house.door()[0]), z = (int) Math.floor(house.door()[1]);
            return new int[]{x, terrain(x, z) + 1, z};
        }
        for (int r = 0; r < 400; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    byte t = type(dx, dz);
                    if (t == SIDEWALK || t == PATH || t == PLAZA || t == ROAD) return new int[]{dx, terrain(dx, dz) + 1, dz};
                }
        return new int[]{0, terrain(0, 0) + 1, 0};
    }

    public int chunkCount() {
        return chunks.size();
    }
}

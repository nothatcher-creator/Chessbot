package com.simbuild.world;

import com.google.gson.*;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;

/**
 * Downloads everything a Real Place world needs - buildings, roads, water, railways, parks and land use
 * from OpenStreetMap, and optionally ground heights from Open-Meteo - and caches it in the world folder
 * so it's only downloaded once. Map data © OpenStreetMap contributors (ODbL).
 */
public final class RealData {
    private RealData() {}

    private static final String UA = "SimBuild-Minecraft-Mod/1.7 (+https://www.openstreetmap.org/copyright)";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private static final String[] OVERPASS = {"https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter"};

    private static String get(String url, int timeoutSec) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeoutSec))
                .header("User-Agent", UA).header("Accept", "application/json").GET().build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode() + " from " + URI.create(url).getHost());
        return r.body();
    }

    private static String post(String url, String form, int timeoutSec) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeoutSec))
                .header("User-Agent", UA).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode() + " from " + URI.create(url).getHost());
        return r.body();
    }

    /**
     * Load the place's plan: from the world's cache if it's there, otherwise download (and cache) it.
     * @param log progress messages
     */
    /** Something the player should know about the last load (shown in chat when they join), or null. */
    public static volatile String warning;

    public static RealMap load(RealSettings s, Path cacheDir, Consumer<String> log) throws Exception {
        Files.createDirectories(cacheDir);
        warning = null;
        Path osmFile = cacheDir.resolve("osm.json"), elevFile = cacheDir.resolve("elevation.json"), keyFile = cacheDir.resolve("key.txt");
        String key = s.areaKey();
        boolean haveMap = Files.exists(osmFile) && Files.exists(keyFile) && Files.readString(keyFile).equals(key);
        JsonArray elements;
        if (haveMap) {
            log.accept("Using the map saved with this world");
            elements = JsonParser.parseString(Files.readString(osmFile)).getAsJsonArray();
        } else {
            int[] box = RealMap.blockArea(s.location(), s.options());
            elements = osm(s.options().explore() ? RealMap.degrees(s.location(), box[0], box[1], box[2], box[3]) : s.location().area(),
                    s.options().oneHouse(), log);
            Files.writeString(osmFile, elements.toString());
            Files.writeString(keyFile, key);
            Files.deleteIfExists(elevFile);
        }
        RealMap.Elevation elev = null;
        if (s.options().realTerrain()) {
            if (Files.exists(elevFile)) elev = readElevation(Files.readString(elevFile));
            else {
                try {
                    if (s.options().explore()) {
                        int[] box = RealMap.blockArea(s.location(), s.options());
                        int spacing = Math.max(40, (int) Math.ceil(Math.sqrt((double) (box[2] - box[0] + 128) * (box[3] - box[1] + 128) / 600.0)));
                        elev = elevation(s.location(), box[0] - 64, box[1] - 64, box[2] + 64, box[3] + 64, spacing, true, log);
                    } else elev = elevation(s.location(), s.location().area(), log);
                    Files.writeString(elevFile, writeElevation(elev));
                } catch (Exception e) {
                    log.accept("Couldn't get ground heights (" + e.getMessage() + ") - the ground will be flat");
                    warning = "Couldn't download ground heights (" + e.getMessage() + "), so this town is flat. "
                            + "Make a new world to try Real hills again later.";
                }
            }
        }
        log.accept("Laying out " + elements.size() + " map features...");
        RealMap m = RealMap.build(elements, s.location(), s.options(), elev);
        if (s.options().landCover()) {
            Path coverFile = cacheDir.resolve("landcover.bin");
            try {
                if (haveMap && Files.exists(coverFile)) m.cover = LandCover.load(coverFile);
                else {
                    m.cover = m.downloadCover(m.x0, m.z0, m.x1, m.z1, log);
                    LandCover.save(m.cover, coverFile);
                }
            } catch (Exception e) {
                log.accept("Couldn't get the satellite land cover (" + e.getMessage() + ")");
                warning = (warning == null ? "" : warning + " ") + "Couldn't download the satellite land cover (" + e.getMessage()
                        + "), so places the street map leaves blank are plain grass.";
            }
        }
        return m;
    }

    /**
     * One explored tile: from the world's cache if it was loaded before, otherwise downloaded (and cached).
     * It shares the starting town's height grid spacing and reference, so the ground lines up at its edges.
     */
    static RealMap loadTile(RealSettings s, Path cacheDir, RealMap town, int tx, int tz, Consumer<String> log) throws Exception {
        Path dir = cacheDir.resolve("tiles");
        Files.createDirectories(dir);
        String name = tx + "_" + tz;
        int t = RealSettings.Options.TILE;
        int bx0 = tx * t, bz0 = tz * t, bx1 = bx0 + t - 1, bz1 = bz0 + t - 1;
        Path osmFile = dir.resolve(name + ".osm.json"), elevFile = dir.resolve(name + ".elev.json"), coverFile = dir.resolve(name + ".cover.bin");
        JsonArray elements;
        if (Files.exists(osmFile)) elements = JsonParser.parseString(Files.readString(osmFile)).getAsJsonArray();
        else {
            elements = osm(RealMap.degrees(s.location(), bx0, bz0, bx1, bz1), log);
            Files.writeString(osmFile, elements.toString());
        }
        RealMap.Elevation elev = null;
        RealMap.Elevation townElev = town.elevation();
        if (s.options().realTerrain() && townElev != null) {
            if (Files.exists(elevFile)) elev = readElevation(Files.readString(elevFile));
            else {
                try {
                    elev = elevation(s.location(), bx0 - 64, bz0 - 64, bx1 + 64, bz1 + 64, townElev.spacing(), true, log);
                    Files.writeString(elevFile, writeElevation(elev));
                } catch (Exception e) {
                    log.accept("Couldn't get ground heights for tile " + name + " (" + e.getMessage() + ")");
                    elev = townElev; // the edge of the town's heights, carried on flat
                }
            }
        }
        RealMap m = RealMap.build(elements, s.location(), s.options(), elev, new int[]{bx0, bz0, bx1, bz1}, town.elevCentre());
        if (s.options().landCover()) {
            try {
                if (Files.exists(coverFile)) m.cover = LandCover.load(coverFile);
                else {
                    m.cover = m.downloadCover(bx0, bz0, bx1, bz1, log);
                    LandCover.save(m.cover, coverFile);
                }
            } catch (Exception e) {
                log.accept("Couldn't get land cover for tile " + name + " (" + e.getMessage() + ")");
            }
        }
        return m;
    }

    // ------------------------------------------------------------------ OpenStreetMap

    static String query(double[] a) {
        return query(a, false);
    }

    /** @param entrances also the mapped entrances and doors (for the one-house world) */
    static String query(double[] a, boolean entrances) {
        return String.format(Locale.ROOT, "[out:json][timeout:240][maxsize:1073741824][bbox:%.7f,%.7f,%.7f,%.7f];(" +
                "way[building];relation[building];" +
                "way[highway];" +
                "way[railway~\"^(rail|light_rail|tram|narrow_gauge|subway|preserved)$\"];" +
                "way[natural~\"^(water|wood|beach|sand|scrub|tree_row)$\"];relation[natural=water];" +
                "way[waterway~\"^(river|stream|canal|riverbank|ditch|drain)$\"];relation[waterway=riverbank];" +
                "way[landuse~\"^(grass|forest|meadow|recreation_ground|village_green|cemetery|farmland|farmyard|orchard|allotments|reservoir)$\"];" +
                "relation[landuse=forest];" +
                "way[leisure~\"^(park|garden|pitch|playground|golf_course|nature_reserve|common)$\"];relation[leisure=park];" +
                "way[amenity=parking];" +
                "node[shop];node[amenity~\"^(bank|pharmacy|fuel|restaurant|fast_food|cafe|pub|bar|place_of_worship|fire_station|courthouse|townhall|library|post_office)$\"];" +
                "node[tourism=museum];node[railway=station];node[\"addr:housenumber\"];" +
                "node[highway~\"^(street_lamp|crossing)$\"];node[natural=tree];" +
                "way[\"building:part\"];relation[\"building:part\"];" +
                "way[barrier~\"^(fence|wall|hedge|hedge_bank|retaining_wall|city_wall|guard_rail|handrail|railing)$\"];" +
                "node[barrier~\"^(gate|swing_gate|wicket_gate|lift_gate|kissing_gate|stile|sliding_gate|bollard)$\"];" +
                (entrances ? "node[entrance];node[door];" : "") +
                ");out geom tags;", a[0], a[2], a[1], a[3]);
    }

    static JsonArray osm(double[] a, Consumer<String> log) throws Exception {
        return osm(a, false, log);
    }

    static JsonArray osm(double[] a, boolean entrances, Consumer<String> log) throws Exception {
        String q = query(a, entrances);
        for (String url : OVERPASS) {
            try {
                log.accept("Downloading the town from OpenStreetMap (" + URI.create(url).getHost() + ")...");
                JsonObject o = JsonParser.parseString(post(url, "data=" + URLEncoder.encode(q, StandardCharsets.UTF_8), 300)).getAsJsonObject();
                return o.getAsJsonArray("elements");
            } catch (Exception e) {
                log.accept("  that didn't work (" + e.getMessage() + ")");
            }
        }
        return osmTiles(a, log);
    }

    /** Fallback: the main OSM API in ~1 km tiles, reassembled into the same shape as an Overpass answer. */
    static JsonArray osmTiles(double[] a, Consumer<String> log) throws Exception {
        double step = 0.01;
        int ny = (int) Math.ceil((a[1] - a[0]) / step), nx = (int) Math.ceil((a[3] - a[2]) / step);
        Map<Long, double[]> nodes = new HashMap<>();
        Map<Long, JsonObject> ways = new LinkedHashMap<>(), relations = new LinkedHashMap<>();
        JsonArray out = new JsonArray();
        int done = 0;
        for (int iy = 0; iy < ny; iy++)
            for (int ix = 0; ix < nx; ix++) {
                double s = a[0] + iy * step, w = a[2] + ix * step;
                String url = String.format(Locale.ROOT, "https://api.openstreetmap.org/api/0.6/map.json?bbox=%.7f,%.7f,%.7f,%.7f",
                        w, s, Math.min(a[3], w + step), Math.min(a[1], s + step));
                log.accept("Downloading map tile " + (++done) + " of " + nx * ny + "...");
                JsonArray els = JsonParser.parseString(get(url, 120)).getAsJsonObject().getAsJsonArray("elements");
                for (JsonElement e : els) {
                    JsonObject o = e.getAsJsonObject();
                    long id = o.get("id").getAsLong();
                    switch (o.get("type").getAsString()) {
                        case "node" -> {
                            nodes.put(id, new double[]{o.get("lat").getAsDouble(), o.get("lon").getAsDouble()});
                            if (o.has("tags")) {
                                JsonObject t = o.getAsJsonObject("tags");
                                if (t.has("shop") || t.has("amenity") || t.has("tourism") || t.has("railway") || t.has("addr:housenumber") || t.has("entrance")
                                        || t.has("highway") || t.has("barrier") || "tree".equals(t.has("natural") ? t.get("natural").getAsString() : "")) out.add(o);
                            }
                        }
                        case "way" -> ways.put(id, o);
                        case "relation" -> relations.put(id, o);
                        default -> {}
                    }
                }
            }
        Map<Long, JsonArray> geom = new HashMap<>();
        for (JsonObject w : ways.values()) {
            JsonArray g = new JsonArray();
            for (JsonElement n : w.getAsJsonArray("nodes")) {
                double[] p = nodes.get(n.getAsLong());
                if (p == null) continue;
                JsonObject pt = new JsonObject();
                pt.addProperty("lat", p[0]);
                pt.addProperty("lon", p[1]);
                g.add(pt);
            }
            geom.put(w.get("id").getAsLong(), g);
            if (!w.has("tags")) continue;
            JsonObject o = new JsonObject();
            o.addProperty("type", "way");
            o.addProperty("id", w.get("id").getAsLong());
            o.add("geometry", g);
            o.add("tags", w.get("tags"));
            out.add(o);
        }
        for (JsonObject r : relations.values()) {
            if (!r.has("tags")) continue;
            JsonArray members = new JsonArray();
            for (JsonElement m : r.getAsJsonArray("members")) {
                JsonObject mo = m.getAsJsonObject();
                if (!"way".equals(mo.get("type").getAsString())) continue;
                JsonArray g = geom.get(mo.get("ref").getAsLong());
                if (g == null) continue;
                JsonObject mm = new JsonObject();
                mm.addProperty("role", mo.has("role") ? mo.get("role").getAsString() : "");
                mm.add("geometry", g);
                members.add(mm);
            }
            if (members.isEmpty()) continue;
            JsonObject o = new JsonObject();
            o.addProperty("type", "relation");
            o.addProperty("id", r.get("id").getAsLong());
            o.add("members", members);
            o.add("tags", r.get("tags"));
            out.add(o);
        }
        return out;
    }

    // ------------------------------------------------------------------ ground heights

    /** Most time to spend waiting on busy height services before giving up and using flat ground. */
    private static final long HEIGHT_BUDGET_MS = 150_000;

    static RealMap.Elevation elevation(RealSettings.Location loc, double[] a, Consumer<String> log) throws Exception {
        double mx = 111320.0 * Math.cos(Math.toRadians(loc.lat())), mz = 110540.0;
        int x0 = (int) Math.floor((a[2] - loc.lon()) * mx) - 64, x1 = (int) Math.ceil((a[3] - loc.lon()) * mx) + 64;
        int z0 = (int) Math.floor(-(a[1] - loc.lat()) * mz) - 64, z1 = (int) Math.ceil(-(a[0] - loc.lat()) * mz) + 64;
        // about 600 points: few enough requests for the free services, smoothed between them anyway
        int spacing = Math.max(40, (int) Math.ceil(Math.sqrt((double) (x1 - x0) * (z1 - z0) / 600.0)));
        return elevation(loc, x0, z0, x1, z1, spacing, false, log);
    }

    /**
     * Ground heights on a grid over a box of blocks.
     * @param align put the grid points on multiples of the spacing, so neighbouring explored tiles sample the very same points
     */
    static RealMap.Elevation elevation(RealSettings.Location loc, int x0, int z0, int x1, int z1, int spacing, boolean align,
                                       Consumer<String> log) throws Exception {
        double mx = 111320.0 * Math.cos(Math.toRadians(loc.lat())), mz = 110540.0;
        if (align) {
            x0 = Math.floorDiv(x0, spacing) * spacing;
            z0 = Math.floorDiv(z0, spacing) * spacing;
        }
        int nx = (x1 - x0) / spacing + 2, nz = (z1 - z0) / spacing + 2;
        float[] v = new float[nx * nz];
        int total = nx * nz;
        long deadline = System.currentTimeMillis() + HEIGHT_BUDGET_MS;
        boolean useBackup = false;
        for (int start = 0; start < total; start += 100) {
            int end = Math.min(total, start + 100);
            double[] lats = new double[end - start], lons = new double[end - start];
            for (int i = start; i < end; i++) {
                int gx = i % nx, gz = i / nx;
                lats[i - start] = loc.lat() - (z0 + gz * spacing) / mz;
                lons[i - start] = loc.lon() + (x0 + gx * spacing) / mx;
            }
            log.accept("Downloading ground heights " + start * 100 / total + "%...");
            float[] got = null;
            for (int attempt = 0; got == null; attempt++) {
                try {
                    got = useBackup ? openTopoData(lats, lons) : openMeteo(lats, lons);
                } catch (Exception busy) {
                    long left = deadline - System.currentTimeMillis();
                    if (!useBackup && (attempt >= 1 || left <= 0)) {
                        // the main service is busy (common on phone networks, which share one address): try the other one
                        log.accept("  ground height service is busy (" + busy.getMessage() + "), trying another one...");
                        useBackup = true;
                        attempt = -1;
                        continue;
                    }
                    if (left <= 0 || attempt >= 3) throw new IllegalStateException("height services are busy right now");
                    long wait = Math.min(left, 5_000L << attempt);
                    log.accept("  ground height service is busy, waiting " + wait / 1000 + "s...");
                    Thread.sleep(wait);
                }
            }
            System.arraycopy(got, 0, v, start, got.length);
            Thread.sleep(useBackup ? 1100 : 400);
        }
        return new RealMap.Elevation(x0, z0, spacing, nx, nz, v);
    }

    private static String coords(double[] lats, double[] lons, String sep, String pairSep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lats.length; i++) {
            if (i > 0) sb.append(pairSep);
            sb.append(String.format(Locale.ROOT, "%.5f%s%.5f", lats[i], sep, lons[i]));
        }
        return sb.toString();
    }

    private static float[] openMeteo(double[] lats, double[] lons) throws Exception {
        StringBuilder la = new StringBuilder(), lo = new StringBuilder();
        for (int i = 0; i < lats.length; i++) {
            if (i > 0) { la.append(','); lo.append(','); }
            la.append(String.format(Locale.ROOT, "%.5f", lats[i]));
            lo.append(String.format(Locale.ROOT, "%.5f", lons[i]));
        }
        JsonArray e = JsonParser.parseString(get("https://api.open-meteo.com/v1/elevation?latitude=" + la + "&longitude=" + lo, 30))
                .getAsJsonObject().getAsJsonArray("elevation");
        float[] out = new float[lats.length];
        for (int i = 0; i < out.length; i++) out[i] = e.get(i).isJsonNull() ? 0 : e.get(i).getAsFloat();
        return out;
    }

    /** Backup: OpenTopoData's free SRTM heights (100 points a request, one request a second). */
    private static float[] openTopoData(double[] lats, double[] lons) throws Exception {
        JsonArray r = JsonParser.parseString(get("https://api.opentopodata.org/v1/srtm90m?locations="
                + URLEncoder.encode(coords(lats, lons, ",", "|"), StandardCharsets.UTF_8), 30)).getAsJsonObject().getAsJsonArray("results");
        float[] out = new float[lats.length];
        for (int i = 0; i < out.length; i++) {
            JsonElement el = r.get(i).getAsJsonObject().get("elevation");
            out[i] = el == null || el.isJsonNull() ? 0 : el.getAsFloat();
        }
        return out;
    }

    static String writeElevation(RealMap.Elevation e) {
        JsonObject o = new JsonObject();
        o.addProperty("x0", e.x0());
        o.addProperty("z0", e.z0());
        o.addProperty("spacing", e.spacing());
        o.addProperty("nx", e.nx());
        o.addProperty("nz", e.nz());
        JsonArray v = new JsonArray();
        for (float f : e.metres()) v.add(f);
        o.add("metres", v);
        return o.toString();
    }

    static RealMap.Elevation readElevation(String s) {
        JsonObject o = JsonParser.parseString(s).getAsJsonObject();
        JsonArray v = o.getAsJsonArray("metres");
        float[] m = new float[v.size()];
        for (int i = 0; i < m.length; i++) m[i] = v.get(i).getAsFloat();
        return new RealMap.Elevation(o.get("x0").getAsInt(), o.get("z0").getAsInt(), o.get("spacing").getAsInt(), o.get("nx").getAsInt(), o.get("nz").getAsInt(), m);
    }
}

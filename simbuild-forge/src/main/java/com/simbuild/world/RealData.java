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
    public static RealMap load(RealSettings s, Path cacheDir, Consumer<String> log) throws Exception {
        Files.createDirectories(cacheDir);
        Path osmFile = cacheDir.resolve("osm.json"), elevFile = cacheDir.resolve("elevation.json"), keyFile = cacheDir.resolve("key.txt");
        String key = s.areaKey();
        boolean haveMap = Files.exists(osmFile) && Files.exists(keyFile) && Files.readString(keyFile).equals(key);
        JsonArray elements;
        if (haveMap) {
            log.accept("Using the map saved with this world");
            elements = JsonParser.parseString(Files.readString(osmFile)).getAsJsonArray();
        } else {
            elements = osm(s.location().area(), log);
            Files.writeString(osmFile, elements.toString());
            Files.writeString(keyFile, key);
            Files.deleteIfExists(elevFile);
        }
        RealMap.Elevation elev = null;
        if (s.options().realTerrain()) {
            if (Files.exists(elevFile)) elev = readElevation(Files.readString(elevFile));
            else {
                try {
                    elev = elevation(s.location(), s.location().area(), log);
                    Files.writeString(elevFile, writeElevation(elev));
                } catch (Exception e) {
                    log.accept("Couldn't get ground heights (" + e.getMessage() + ") - the ground will be flat");
                }
            }
        }
        log.accept("Laying out " + elements.size() + " map features...");
        return RealMap.build(elements, s.location(), s.options(), elev);
    }

    // ------------------------------------------------------------------ OpenStreetMap

    static String query(double[] a) {
        return String.format(Locale.ROOT, "[out:json][timeout:240][maxsize:1073741824][bbox:%.7f,%.7f,%.7f,%.7f];(" +
                "way[building];relation[building];" +
                "way[highway];" +
                "way[railway~\"^(rail|light_rail|tram|narrow_gauge|subway|preserved)$\"];" +
                "way[natural~\"^(water|wood|beach|sand|scrub)$\"];relation[natural=water];" +
                "way[waterway~\"^(river|stream|canal|riverbank|ditch|drain)$\"];relation[waterway=riverbank];" +
                "way[landuse~\"^(grass|forest|meadow|recreation_ground|village_green|cemetery|farmland|farmyard|orchard|allotments|reservoir)$\"];" +
                "relation[landuse=forest];" +
                "way[leisure~\"^(park|garden|pitch|playground|golf_course|nature_reserve|common)$\"];relation[leisure=park];" +
                "way[amenity=parking];" +
                "node[shop];node[amenity~\"^(bank|pharmacy|fuel|restaurant|fast_food|cafe|pub|bar|place_of_worship|fire_station|courthouse|townhall|library|post_office)$\"];" +
                "node[tourism=museum];node[railway=station];" +
                ");out geom tags;", a[0], a[2], a[1], a[3]);
    }

    static JsonArray osm(double[] a, Consumer<String> log) throws Exception {
        String q = query(a);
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
                                if (t.has("shop") || t.has("amenity") || t.has("tourism") || t.has("railway")) out.add(o);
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

    static RealMap.Elevation elevation(RealSettings.Location loc, double[] a, Consumer<String> log) throws Exception {
        double mx = 111320.0 * Math.cos(Math.toRadians(loc.lat())), mz = 110540.0;
        int x0 = (int) Math.floor((a[2] - loc.lon()) * mx) - 64, x1 = (int) Math.ceil((a[3] - loc.lon()) * mx) + 64;
        int z0 = (int) Math.floor(-(a[1] - loc.lat()) * mz) - 64, z1 = (int) Math.ceil(-(a[0] - loc.lat()) * mz) + 64;
        int spacing = Math.max(30, (int) Math.ceil(Math.sqrt((double) (x1 - x0) * (z1 - z0) / 1200.0)));
        int nx = (x1 - x0) / spacing + 2, nz = (z1 - z0) / spacing + 2;
        float[] v = new float[nx * nz];
        int total = nx * nz;
        for (int start = 0; start < total; start += 100) {
            StringBuilder lats = new StringBuilder(), lons = new StringBuilder();
            int end = Math.min(total, start + 100);
            for (int i = start; i < end; i++) {
                int gx = i % nx, gz = i / nx;
                double lat = loc.lat() - (z0 + gz * spacing) / mz, lon = loc.lon() + (x0 + gx * spacing) / mx;
                if (i > start) { lats.append(','); lons.append(','); }
                lats.append(String.format(Locale.ROOT, "%.5f", lat));
                lons.append(String.format(Locale.ROOT, "%.5f", lon));
            }
            if (start % 1000 == 0) log.accept("Downloading ground heights " + start * 100 / total + "%...");
            String url = "https://api.open-meteo.com/v1/elevation?latitude=" + lats + "&longitude=" + lons;
            JsonArray e = null;
            for (int attempt = 0; e == null; attempt++) {
                try {
                    e = JsonParser.parseString(get(url, 60)).getAsJsonObject().getAsJsonArray("elevation");
                } catch (IllegalStateException busy) {
                    // free service: back off when it says "too many requests"
                    if (attempt >= 5 || !busy.getMessage().contains("429")) throw busy;
                    log.accept("  ground height service is busy, waiting " + (10 << attempt) + "s...");
                    Thread.sleep(10_000L << attempt);
                }
            }
            for (int i = start; i < end; i++) v[i] = e.get(i - start).getAsFloat();
            Thread.sleep(1200);
        }
        return new RealMap.Elevation(x0, z0, spacing, nx, nz, v);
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

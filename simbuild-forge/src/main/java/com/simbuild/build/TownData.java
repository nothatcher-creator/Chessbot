package com.simbuild.build;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Downloads a real town's building footprints and roads from OpenStreetMap and turns them into
 * block coordinates (1 block = 1 metre at scale 1, north = -z), centred on the town.
 *
 * <p>Data © OpenStreetMap contributors (ODbL). Uses Nominatim/Photon to find places, and the Overpass
 * API (falling back to the main OSM API) for map data. Requests are small and identify the mod.</p>
 */
public final class TownData {
    private TownData() {}

    private static final String UA = "SimBuild-Minecraft-Mod/1.5 (+https://www.openstreetmap.org/copyright)";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private static final String[] OVERPASS = {"https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter"};

    /** A building outline (closed) or a road centre line, in blocks relative to the town centre. */
    public record Shape(int[] xs, int[] zs, boolean road, int width, int height, String kind) {
        public int minX() { return Arrays.stream(xs).min().orElse(0); }
        public int maxX() { return Arrays.stream(xs).max().orElse(0); }
        public int minZ() { return Arrays.stream(zs).min().orElse(0); }
        public int maxZ() { return Arrays.stream(zs).max().orElse(0); }
    }

    public record Result(String name, double lat, double lon, List<Shape> buildings, List<Shape> roads, String source) {}

    // ------------------------------------------------------------------ public entry point

    /**
     * @param query a place name ("Bibury", "Paris, France") or coordinates ("51.759, -1.833")
     * @param radius metres around the centre
     * @param scale blocks per metre (1 = real size)
     */
    public static Result fetch(String query, int radius, double scale) throws Exception {
        double[] ll = parseCoords(query);
        String name;
        if (ll != null) {
            name = String.format(Locale.ROOT, "%.5f, %.5f", ll[0], ll[1]);
        } else {
            Object[] g = geocode(query);
            ll = new double[]{(double) g[0], (double) g[1]};
            name = (String) g[2];
        }
        double lat = ll[0], lon = ll[1];
        JsonArray elements;
        String source;
        try {
            elements = overpass(lat, lon, radius);
            source = "Overpass";
        } catch (Exception e) {
            elements = osmApi(lat, lon, radius);
            source = "OpenStreetMap API";
        }
        return convert(elements, name, lat, lon, radius, scale, source);
    }

    // ------------------------------------------------------------------ finding the place

    private static final Pattern COORDS = Pattern.compile("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*[, ]\\s*(-?\\d+(?:\\.\\d+)?)\\s*$");

    static double[] parseCoords(String q) {
        Matcher m = COORDS.matcher(q);
        if (!m.matches()) return null;
        double lat = Double.parseDouble(m.group(1)), lon = Double.parseDouble(m.group(2));
        if (Math.abs(lat) > 90 || Math.abs(lon) > 180) return null;
        return new double[]{lat, lon};
    }

    private static String get(String url, int timeoutSec) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeoutSec))
                .header("User-Agent", UA).header("Accept", "application/json").GET().build();
        HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode() + " from " + URI.create(url).getHost());
        return r.body();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** {lat, lon, display name}. Tries Nominatim, then Photon. */
    static Object[] geocode(String q) throws Exception {
        try {
            JsonArray a = JsonParser.parseString(get("https://nominatim.openstreetmap.org/search?format=json&limit=1&q=" + enc(q), 20)).getAsJsonArray();
            if (!a.isEmpty()) {
                JsonObject o = a.get(0).getAsJsonObject();
                String n = o.has("display_name") ? o.get("display_name").getAsString() : q;
                return new Object[]{o.get("lat").getAsDouble(), o.get("lon").getAsDouble(), shorten(n)};
            }
        } catch (Exception ignored) {
            // fall through to Photon
        }
        JsonObject p = JsonParser.parseString(get("https://photon.komoot.io/api/?limit=1&q=" + enc(q), 20)).getAsJsonObject();
        JsonArray f = p.getAsJsonArray("features");
        if (f == null || f.isEmpty()) throw new IllegalArgumentException("Couldn't find a place called \"" + q + "\"");
        JsonObject feat = f.get(0).getAsJsonObject();
        JsonArray c = feat.getAsJsonObject("geometry").getAsJsonArray("coordinates");
        JsonObject props = feat.getAsJsonObject("properties");
        String n = props.has("name") ? props.get("name").getAsString() : q;
        if (props.has("country")) n += ", " + props.get("country").getAsString();
        return new Object[]{c.get(1).getAsDouble(), c.get(0).getAsDouble(), n};
    }

    private static String shorten(String displayName) {
        String[] parts = displayName.split(",");
        return parts.length <= 2 ? displayName : parts[0].trim() + "," + parts[parts.length - 1];
    }

    // ------------------------------------------------------------------ map data

    private static JsonArray overpass(double lat, double lon, int radius) throws Exception {
        String q = String.format(Locale.ROOT, "[out:json][timeout:25];(way[\"building\"](around:%d,%.7f,%.7f);way[\"highway\"](around:%d,%.7f,%.7f););out geom tags;",
                radius, lat, lon, radius, lat, lon);
        Exception last = null;
        for (String url : OVERPASS) {
            try {
                JsonObject o = JsonParser.parseString(get(url + "?data=" + enc(q), 25)).getAsJsonObject();
                return o.getAsJsonArray("elements");
            } catch (Exception e) {
                last = e;
            }
        }
        throw last;
    }

    /** Fallback: the main OSM API map call (nodes + ways in a bounding box), turned into the same shape as Overpass' "out geom". */
    private static JsonArray osmApi(double lat, double lon, int radius) throws Exception {
        double dLat = radius / 110540.0, dLon = radius / (111320.0 * Math.cos(Math.toRadians(lat)));
        String url = String.format(Locale.ROOT, "https://api.openstreetmap.org/api/0.6/map.json?bbox=%.7f,%.7f,%.7f,%.7f",
                lon - dLon, lat - dLat, lon + dLon, lat + dLat);
        JsonArray els = JsonParser.parseString(get(url, 60)).getAsJsonObject().getAsJsonArray("elements");
        Map<Long, double[]> nodes = new HashMap<>();
        for (JsonElement e : els) {
            JsonObject o = e.getAsJsonObject();
            if ("node".equals(o.get("type").getAsString())) nodes.put(o.get("id").getAsLong(), new double[]{o.get("lat").getAsDouble(), o.get("lon").getAsDouble()});
        }
        JsonArray out = new JsonArray();
        for (JsonElement e : els) {
            JsonObject o = e.getAsJsonObject();
            if (!"way".equals(o.get("type").getAsString()) || !o.has("nodes")) continue;
            JsonArray geom = new JsonArray();
            for (JsonElement id : o.getAsJsonArray("nodes")) {
                double[] n = nodes.get(id.getAsLong());
                if (n == null) continue;
                JsonObject pt = new JsonObject();
                pt.addProperty("lat", n[0]);
                pt.addProperty("lon", n[1]);
                geom.add(pt);
            }
            JsonObject w = new JsonObject();
            w.addProperty("type", "way");
            w.add("geometry", geom);
            if (o.has("tags")) w.add("tags", o.get("tags"));
            out.add(w);
        }
        return out;
    }

    // ------------------------------------------------------------------ conversion

    static int roadWidth(String type) {
        return switch (type) {
            case "motorway", "trunk", "primary" -> 7;
            case "secondary", "tertiary" -> 5;
            case "residential", "unclassified", "living_street", "motorway_link", "trunk_link", "primary_link", "secondary_link" -> 3;
            case "service" -> 2;
            default -> 1; // footway, path, cycleway, track, steps...
        };
    }

    /** Height in blocks from OSM tags (metres or storeys), or 0 if unknown. */
    static int height(JsonObject tags, double scale) {
        try {
            if (tags.has("height")) return (int) Math.round(Double.parseDouble(tags.get("height").getAsString().replaceAll("[^0-9.]", "")) * scale);
            if (tags.has("building:levels")) return (int) Math.round(Double.parseDouble(tags.get("building:levels").getAsString().replaceAll("[^0-9.]", "")) * 3 * scale) + 1;
        } catch (NumberFormatException ignored) {
            // odd tag values just mean "unknown"
        }
        return 0;
    }

    static Result convert(JsonArray elements, String name, double lat0, double lon0, int radius, double scale, String source) {
        double mx = 111320.0 * Math.cos(Math.toRadians(lat0)) * scale, mz = 110540.0 * scale;
        double limit = radius * scale * 1.05;
        List<Shape> buildings = new ArrayList<>(), roads = new ArrayList<>();
        for (JsonElement e : elements) {
            JsonObject o = e.getAsJsonObject();
            if (!o.has("geometry") || !o.has("tags")) continue;
            JsonObject tags = o.getAsJsonObject("tags");
            JsonArray g = o.getAsJsonArray("geometry");
            if (g.size() < 2) continue;
            int[] xs = new int[g.size()], zs = new int[g.size()];
            boolean inside = false;
            for (int i = 0; i < g.size(); i++) {
                JsonObject p = g.get(i).getAsJsonObject();
                double x = (p.get("lon").getAsDouble() - lon0) * mx, z = -(p.get("lat").getAsDouble() - lat0) * mz;
                xs[i] = (int) Math.round(x);
                zs[i] = (int) Math.round(z);
                if (Math.abs(x) <= limit && Math.abs(z) <= limit) inside = true;
            }
            if (!inside) continue;
            if (tags.has("building")) {
                if (g.size() >= 3) buildings.add(new Shape(xs, zs, false, 1, height(tags, scale), tags.get("building").getAsString()));
            } else if (tags.has("highway") && !tags.has("area")) {
                String type = tags.get("highway").getAsString();
                roads.add(new Shape(xs, zs, true, Math.max(1, (int) Math.round(roadWidth(type) * Math.min(1, scale))), 0, type));
            }
        }
        return new Result(name, lat0, lon0, buildings, roads, source);
    }

    // ------------------------------------------------------------------ rasterising

    /** Every block on the straight line between two points (inclusive). */
    public static List<int[]> line(int x0, int z0, int x1, int z1) {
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

    /** Blocks on a shape's outline. */
    public static Set<Long> outline(Shape s) {
        Set<Long> out = new LinkedHashSet<>();
        int n = s.xs().length;
        for (int i = 0; i + 1 < n; i++)
            for (int[] p : line(s.xs()[i], s.zs()[i], s.xs()[i + 1], s.zs()[i + 1])) out.add(key(p[0], p[1]));
        return out;
    }

    /** Blocks inside a closed outline (even-odd scanline fill, sampling block centres). */
    public static Set<Long> fill(Shape s) {
        Set<Long> out = new LinkedHashSet<>();
        int n = s.xs().length;
        for (int z = s.minZ(); z <= s.maxZ(); z++) {
            List<Double> cross = new ArrayList<>();
            double zc = z + 0.5;
            for (int i = 0; i + 1 < n; i++) {
                double z0 = s.zs()[i], z1 = s.zs()[i + 1], x0 = s.xs()[i], x1 = s.xs()[i + 1];
                if ((z0 <= zc && z1 > zc) || (z1 <= zc && z0 > zc)) cross.add(x0 + (zc - z0) / (z1 - z0) * (x1 - x0));
            }
            Collections.sort(cross);
            for (int k = 0; k + 1 < cross.size(); k += 2)
                for (int x = (int) Math.ceil(cross.get(k) - 0.5); x <= Math.floor(cross.get(k + 1) - 0.5); x++) out.add(key(x, z));
        }
        return out;
    }

    public static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    public static int kx(long k) {
        return (int) (k >> 32);
    }

    public static int kz(long k) {
        return (int) k;
    }
}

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

    /** A place found by name: its centre and outline box (south, north, west, east), and what kind of place it is. */
    public record Place(String name, double lat, double lon, double south, double north, double west, double east, String kind) {
        /** Size of the place's box in metres (east-west, north-south). */
        public double widthMetres() { return (east - west) * 111320.0 * Math.cos(Math.toRadians(lat)); }
        public double heightMetres() { return (north - south) * 110540.0; }
    }

    private static final java.util.Set<String> SETTLEMENTS = java.util.Set.of("city", "town", "village", "hamlet", "suburb",
            "neighbourhood", "quarter", "borough", "municipality", "locality", "isolated_dwelling", "city_district", "township", "island");
    private static final java.util.Set<String> REGIONS = java.util.Set.of("county", "state", "country", "region", "province",
            "state_district", "district", "continent", "administrative");

    /**
     * How good a match a search result is. Settlements beat regions with the same name, so
     * "Perth, Ontario" finds the town of Perth rather than Perth County - unless you type "county".
     */
    static double score(String kind, double importance, String query) {
        String q = query.toLowerCase(Locale.ROOT);
        double sc = importance;
        if (SETTLEMENTS.contains(kind)) sc += 1.0;
        if (REGIONS.contains(kind) && !q.contains(kind)) sc -= 1.0;
        return sc;
    }

    /** Find a place by name. Tries Nominatim, then Photon. */
    public static Place findPlace(String q) throws Exception {
        return findPlace(q, false);
    }

    private static final java.util.Set<String> HOUSES = java.util.Set.of("house", "building", "residential", "apartments", "detached",
            "address", "place", "commercial", "retail", "yes", "semidetached_house", "terrace", "bungalow", "farm", "office");

    /**
     * Find a place by name. {@code house}: an address for the one-house world, so buildings and addresses
     * beat the towns and streets that share the words, and the name keeps the house number.
     */
    public static Place findPlace(String q, boolean house) throws Exception {
        double[] ll = parseCoords(q);
        if (ll != null) {
            double d = 0.01;
            return new Place(String.format(Locale.ROOT, "%.5f, %.5f", ll[0], ll[1]), ll[0], ll[1], ll[0] - d, ll[0] + d, ll[1] - d, ll[1] + d, "point");
        }
        try {
            JsonArray a = JsonParser.parseString(get("https://nominatim.openstreetmap.org/search?format=json&limit=10&q=" + enc(q), 20)).getAsJsonArray();
            Place best = null;
            double bestScore = -99;
            for (JsonElement e : a) {
                JsonObject o = e.getAsJsonObject();
                String kind = o.has("addresstype") ? o.get("addresstype").getAsString() : o.get("type").getAsString();
                double imp = o.has("importance") ? o.get("importance").getAsDouble() : 0;
                double sc = score(kind, imp, q);
                if (house) {
                    String cls = o.has("class") ? o.get("class").getAsString() : "";
                    if (HOUSES.contains(kind) || cls.equals("building")) sc += 3;
                    else if (SETTLEMENTS.contains(kind) || REGIONS.contains(kind)) sc -= 2;
                }
                if (sc <= bestScore) continue;
                double lat = o.get("lat").getAsDouble(), lon = o.get("lon").getAsDouble();
                double s = lat - 0.01, n = lat + 0.01, w = lon - 0.01, ea = lon + 0.01;
                if (o.has("boundingbox")) {
                    JsonArray bb = o.getAsJsonArray("boundingbox");
                    s = bb.get(0).getAsDouble(); n = bb.get(1).getAsDouble(); w = bb.get(2).getAsDouble(); ea = bb.get(3).getAsDouble();
                }
                String name = o.has("display_name") ? (house ? shortenAddress(o.get("display_name").getAsString())
                        : shorten(o.get("display_name").getAsString())) : q;
                best = new Place(name, lat, lon, s, n, w, ea, kind);
                bestScore = sc;
            }
            if (best != null) return best;
        } catch (Exception ignored) {
            // fall through to Photon
        }
        JsonObject p = JsonParser.parseString(get("https://photon.komoot.io/api/?limit=10&q=" + enc(q), 20)).getAsJsonObject();
        JsonArray f = p.getAsJsonArray("features");
        if (f == null || f.isEmpty()) throw new IllegalArgumentException("Couldn't find a place called \"" + q + "\"");
        Place best = null;
        double bestScore = -99;
        for (int i = 0; i < f.size(); i++) {
            JsonObject feat = f.get(i).getAsJsonObject();
            JsonObject props = feat.getAsJsonObject("properties");
            String kind = props.has("osm_value") ? props.get("osm_value").getAsString() : "";
            if (props.has("type") && REGIONS.contains(props.get("type").getAsString())) kind = props.get("type").getAsString();
            double sc = score(kind, 0.5 - i * 0.01, q);
            if (house && (HOUSES.contains(kind) || props.has("housenumber"))) sc += 3;
            if (sc <= bestScore) continue;
            JsonArray c = feat.getAsJsonObject("geometry").getAsJsonArray("coordinates");
            double lat = c.get(1).getAsDouble(), lon = c.get(0).getAsDouble();
            double s = lat - 0.01, n = lat + 0.01, w = lon - 0.01, ea = lon + 0.01;
            if (props.has("extent")) {
                JsonArray ex = props.getAsJsonArray("extent"); // [west, north, east, south]
                w = ex.get(0).getAsDouble(); n = ex.get(1).getAsDouble(); ea = ex.get(2).getAsDouble(); s = ex.get(3).getAsDouble();
            }
            String name = props.has("name") ? props.get("name").getAsString() : q;
            if (house && props.has("housenumber") && props.has("street"))
                name = props.get("housenumber").getAsString() + " " + props.get("street").getAsString()
                        + (props.has("city") ? ", " + props.get("city").getAsString() : "");
            if (props.has("state")) name += ", " + props.get("state").getAsString();
            if (props.has("country")) name += ", " + props.get("country").getAsString();
            best = new Place(name, lat, lon, s, n, w, ea, kind);
            bestScore = sc;
        }
        return best;
    }

    /** {lat, lon, display name} - kept for the Real Town tool. */
    static Object[] geocode(String q) throws Exception {
        Place p = findPlace(q);
        return new Object[]{p.lat(), p.lon(), p.name()};
    }

    /** "12, Main Street, Perth, ..., Canada" -> "12 Main Street, Perth". */
    static String shortenAddress(String displayName) {
        String[] parts = displayName.split(",");
        for (int i = 0; i < parts.length; i++) parts[i] = parts[i].trim();
        if (parts.length >= 3 && parts[0].matches("[0-9][0-9A-Za-z/-]*")) return parts[0] + " " + parts[1] + ", " + parts[2];
        if (parts.length >= 3) return parts[0] + ", " + parts[1] + ", " + parts[2];
        return displayName;
    }

    private static String shorten(String displayName) {
        String[] parts = displayName.split(",");
        if (parts.length <= 3) return displayName;
        return parts[0].trim() + "," + parts[parts.length - 2] + "," + parts[parts.length - 1];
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

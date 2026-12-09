package com.simbuild.world;

import java.io.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.Inflater;

/**
 * Satellite land cover from ESA WorldCover 2021 (10 m, © ESA WorldCover project / Contains modified Copernicus Sentinel
 * data (2021) processed by ESA WorldCover consortium, CC BY 4.0). The map is a set of 3x3 degree cloud-optimised
 * GeoTIFFs on AWS Open Data; only the 1024x1024-pixel tiles an area needs are read, with HTTP range requests.
 *
 * <p>Classes: 10 trees, 20 shrubs, 30 grass, 40 crops, 50 built-up, 60 bare, 70 snow and ice, 80 water,
 * 90 wetland, 95 mangroves, 100 moss and lichen, 0 no data.
 */
public final class LandCover {
    public static final int TREES = 10, SHRUBS = 20, GRASS = 30, CROPS = 40, BUILT = 50, BARE = 60, SNOW = 70, WATER = 80,
            WETLAND = 90, MANGROVES = 95, MOSS = 100;
    /** Pixels per degree. */
    static final int PPD = 12000;

    /** A patch of the map: the top-left pixel (counted from 180 W, 90 N), its size, and one class per pixel. */
    public record Patch(int gx, int gy, int w, int h, byte[] cls) {
        public int at(double lat, double lon) {
            int x = (int) Math.floor((lon + 180) * PPD) - gx, y = (int) Math.floor((90 - lat) * PPD) - gy;
            if (x < 0 || y < 0 || x >= w || y >= h) return 0;
            return cls[y * w + x] & 0xFF;
        }
    }

    private LandCover() {}

    private static final String BASE = "https://esa-worldcover.s3.eu-central-1.amazonaws.com/v200/2021/map/ESA_WorldCover_10m_2021_v200_";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private static final String UA = "SimBuild-Minecraft-Mod";

    /** One GeoTIFF's layout: its size, tile size and where each tile's bytes are (null when the file doesn't exist, e.g. open sea). */
    private record Layout(int w, int h, int tw, int th, long[] offsets, long[] counts, int predictor) {}
    private static final Map<String, Optional<Layout>> LAYOUTS = new HashMap<>();
    /** Recently read tiles (a 512-block explore tile usually needs the same one as its neighbours). */
    private static final Map<String, byte[]> TILES = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) {
            return size() > 12;
        }
    };

    /** The land cover for an area (south, north, west, east in degrees). */
    public static Patch download(double s, double n, double w, double e, Consumer<String> log) throws Exception {
        int gx0 = (int) Math.floor((w + 180) * PPD), gx1 = (int) Math.ceil((e + 180) * PPD);
        int gy0 = (int) Math.floor((90 - n) * PPD), gy1 = (int) Math.ceil((90 - s) * PPD);
        int pw = Math.max(1, gx1 - gx0), ph = Math.max(1, gy1 - gy0);
        if ((long) pw * ph > 40_000_000L) throw new IllegalArgumentException("area too big for land cover");
        byte[] out = new byte[pw * ph];
        // which 3x3 degree files the area touches (each named after its south-west corner)
        for (int latSW = (int) Math.floor(s / 3) * 3; latSW < n; latSW += 3)
            for (int lonSW = (int) Math.floor(w / 3) * 3; lonSW < e; lonSW += 3) {
                String name = String.format(Locale.ROOT, "%s%02d%s%03d", latSW < 0 ? "S" : "N", Math.abs(latSW), lonSW < 0 ? "W" : "E", Math.abs(lonSW));
                Layout L = layout(name, log);
                if (L == null) continue;
                int fx0 = (lonSW + 180) * PPD, fy0 = (90 - (latSW + 3)) * PPD;
                int ax0 = Math.max(gx0, fx0), ax1 = Math.min(gx0 + pw, fx0 + L.w), ay0 = Math.max(gy0, fy0), ay1 = Math.min(gy0 + ph, fy0 + L.h);
                if (ax0 >= ax1 || ay0 >= ay1) continue;
                int across = (L.w + L.tw - 1) / L.tw;
                for (int ty = (ay0 - fy0) / L.th; ty <= (ay1 - 1 - fy0) / L.th; ty++)
                    for (int tx = (ax0 - fx0) / L.tw; tx <= (ax1 - 1 - fx0) / L.tw; tx++) {
                        byte[] tile = tile(name, L, ty * across + tx, log);
                        if (tile == null) continue;
                        int tileX = fx0 + tx * L.tw, tileY = fy0 + ty * L.th;
                        for (int y = Math.max(ay0, tileY); y < Math.min(ay1, tileY + L.th); y++) {
                            int x0 = Math.max(ax0, tileX), x1 = Math.min(ax1, tileX + L.tw);
                            System.arraycopy(tile, (y - tileY) * L.tw + (x0 - tileX), out, (y - gy0) * pw + (x0 - gx0), x1 - x0);
                        }
                    }
            }
        return new Patch(gx0, gy0, pw, ph, out);
    }

    private static byte[] range(String url, long from, long to) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                .header("User-Agent", UA).header("Range", "bytes=" + from + "-" + to).GET().build();
        HttpResponse<byte[]> r = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() == 403 || r.statusCode() == 404) return null;
        if (r.statusCode() != 206 && r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode() + " from the land cover map");
        return r.body();
    }

    private static synchronized Layout layout(String name, Consumer<String> log) throws Exception {
        Optional<Layout> known = LAYOUTS.get(name);
        if (known != null) return known.orElse(null);
        log.accept("Reading satellite land cover (" + name + ")...");
        String url = BASE + name + "_Map.tif";
        byte[] head = range(url, 0, 65535);
        if (head == null) {
            LAYOUTS.put(name, Optional.empty());
            return null;
        }
        Layout L = parse(url, head);
        LAYOUTS.put(name, Optional.of(L));
        return L;
    }

    /** Reads the first image (full resolution) of a classic little- or big-endian TIFF. */
    static Layout parse(String url, byte[] head) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(head);
        b.order(head[0] == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        if (b.getShort(2) != 42) throw new IOException("land cover map isn't a classic TIFF");
        int ifd = b.getInt(4);
        int n = b.getShort(ifd) & 0xFFFF;
        int w = 0, h = 0, tw = 0, th = 0, compression = 1, predictor = 1, count = 0;
        long offAt = -1, cntAt = -1;
        int offType = 4, cntType = 4;
        for (int i = 0; i < n; i++) {
            int p = ifd + 2 + i * 12;
            int tag = b.getShort(p) & 0xFFFF, type = b.getShort(p + 2) & 0xFFFF, c = b.getInt(p + 4);
            long v = type == 3 && c == 1 ? b.getShort(p + 8) & 0xFFFF : b.getInt(p + 8) & 0xFFFFFFFFL;
            switch (tag) {
                case 256 -> w = (int) v;
                case 257 -> h = (int) v;
                case 259 -> compression = (int) v;
                case 317 -> predictor = (int) v;
                case 322 -> tw = (int) v;
                case 323 -> th = (int) v;
                case 324 -> { offAt = c == 1 ? p + 8 : v; count = c; offType = type; }
                case 325 -> { cntAt = c == 1 ? p + 8 : v; cntType = type; }
                default -> {}
            }
        }
        if (compression != 8 && compression != 32946) throw new IOException("unexpected land cover compression " + compression);
        if (tw == 0 || offAt < 0 || cntAt < 0) throw new IOException("land cover map isn't tiled");
        long[] offs = longs(url, head, b.order(), offAt, count, offType), cnts = longs(url, head, b.order(), cntAt, count, cntType);
        return new Layout(w, h, tw, th, offs, cnts, predictor);
    }

    private static long[] longs(String url, byte[] head, ByteOrder order, long at, int count, int type) throws Exception {
        int size = type == 16 ? 8 : type == 3 ? 2 : 4;
        byte[] src = head;
        long base = 0;
        if (at + (long) count * size > head.length) {
            src = range(url, at, at + (long) count * size - 1);
            if (src == null) throw new IOException("land cover map is cut short");
            base = at;
        }
        ByteBuffer b = ByteBuffer.wrap(src).order(order);
        long[] out = new long[count];
        for (int i = 0; i < count; i++) {
            int p = (int) (at - base) + i * size;
            out[i] = size == 8 ? b.getLong(p) : size == 2 ? b.getShort(p) & 0xFFFF : b.getInt(p) & 0xFFFFFFFFL;
        }
        return out;
    }

    private static byte[] tile(String name, Layout L, int index, Consumer<String> log) throws Exception {
        String key = name + "#" + index;
        synchronized (TILES) {
            byte[] have = TILES.get(key);
            if (have != null) return have;
        }
        if (index < 0 || index >= L.offsets.length || L.counts[index] == 0) return null;
        byte[] packed = range(BASE + name + "_Map.tif", L.offsets[index], L.offsets[index] + L.counts[index] - 1);
        if (packed == null) return null;
        byte[] px = new byte[L.tw * L.th];
        Inflater inf = new Inflater();
        try {
            inf.setInput(packed);
            int got = 0;
            while (got < px.length && !inf.finished()) {
                int k = inf.inflate(px, got, px.length - got);
                if (k == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                got += k;
            }
        } finally {
            inf.end();
        }
        if (L.predictor == 2) // horizontal differencing
            for (int y = 0; y < L.th; y++)
                for (int x = 1; x < L.tw; x++) px[y * L.tw + x] += px[y * L.tw + x - 1];
        synchronized (TILES) {
            TILES.put(key, px);
        }
        return px;
    }

    // ------------------------------------------------------------------ saving with the world

    static void save(Patch p, Path file) throws IOException {
        try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
            o.writeInt(1);
            o.writeInt(p.gx);
            o.writeInt(p.gy);
            o.writeInt(p.w);
            o.writeInt(p.h);
            o.write(p.cls);
        }
    }

    static Patch load(Path file) throws IOException {
        try (DataInputStream i = new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
            if (i.readInt() != 1) throw new IOException("unknown land cover file");
            int gx = i.readInt(), gy = i.readInt(), w = i.readInt(), h = i.readInt();
            byte[] cls = new byte[w * h];
            i.readFully(cls);
            return new Patch(gx, gy, w, h, cls);
        }
    }
}

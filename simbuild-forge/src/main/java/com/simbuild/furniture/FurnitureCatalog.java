package com.simbuild.furniture;

import com.simbuild.furniture.Furniture.Category;
import com.simbuild.furniture.Furniture.Mount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * All furniture, loaded from text files so the catalog is easy to grow.
 *
 * <pre>
 * &#64;LIVING                                  category for the following items
 * &gt; sofa | Sofa | $wood_stairs | floor        id | name | icon | floor/wall/ceiling
 * 0 0 0 $wood_stairs[facing=@B]           block furniture: r y f spec
 * 0 0 0 16 8 16 $wood_planks              detailed furniture: r0 y0 f0 r1 y1 f1 spec (1/16 block units)
 * </pre>
 */
public final class FurnitureCatalog {
    private FurnitureCatalog() {}

    private static final Logger LOG = LoggerFactory.getLogger("SimBuild");
    private static final List<Furniture> ALL = new ArrayList<>();
    private static final Map<String, Furniture> BY_ID = new HashMap<>();
    private static boolean loaded;

    /** Builds a furniture entry from a parsed header plus its body lines. */
    public interface Factory {
        Furniture create(String id, String name, String icon, Category cat, Mount mount, List<String[]> lines);
    }

    public static synchronized void register(Furniture f) {
        if (BY_ID.containsKey(f.id)) ALL.remove(BY_ID.get(f.id));
        ALL.add(f);
        BY_ID.put(f.id, f);
    }

    public static synchronized void unregister(String id) {
        Furniture f = BY_ID.remove(id);
        if (f != null) ALL.remove(f);
    }

    public static synchronized void clearCategory(Category cat) {
        ALL.removeIf(f -> {
            if (f.category != cat) return false;
            BY_ID.remove(f.id);
            return true;
        });
    }

    private static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        load(FurnitureCatalog.class.getResourceAsStream("/assets/simbuild/furniture/blocks.txt"), (id, name, icon, cat, mount, lines) -> {
            BlockFurniture f = new BlockFurniture(id, name, icon, cat, mount);
            for (String[] t : lines) {
                if (t.length < 4) continue;
                f.add(new BlockFurniture.Piece(Integer.parseInt(t[0]), Integer.parseInt(t[1]), Integer.parseInt(t[2]), t[3]));
            }
            return f.pieces.isEmpty() ? null : f;
        });
    }

    /** Parse a furniture file. Addons call this with their own factory. */
    public static void load(InputStream in, Factory factory) {
        if (in == null) {
            LOG.error("Furniture file missing");
            return;
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            Category cat = Category.DECOR;
            String[] header = null;
            List<String[]> body = new ArrayList<>();
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (line.startsWith("@") || line.startsWith(">")) {
                    flush(header, cat, body, factory);
                    header = null;
                    body = new ArrayList<>();
                    if (line.startsWith("@")) {
                        cat = Category.valueOf(line.substring(1).trim().toUpperCase(Locale.ROOT));
                    } else {
                        header = line.substring(1).split("\\|");
                    }
                } else if (header != null) {
                    body.add(line.split("\\s+"));
                }
            }
            flush(header, cat, body, factory);
        } catch (Exception e) {
            LOG.error("Failed to load furniture", e);
        }
    }

    private static void flush(String[] h, Category cat, List<String[]> body, Factory factory) {
        if (h == null || h.length < 3) return;
        Mount mount = h.length > 3 ? Mount.valueOf(h[3].trim().toUpperCase(Locale.ROOT)) : Mount.FLOOR;
        try {
            Furniture f = factory.create(h[0].trim(), h[1].trim(), h[2].trim(), cat, mount, body);
            if (f != null) register(f);
        } catch (Exception e) {
            LOG.error("Bad furniture entry {}", h[0], e);
        }
    }

    public static Furniture byId(String id) {
        ensureLoaded();
        return BY_ID.get(id);
    }

    public static List<Furniture> list(Category cat, boolean detailed) {
        ensureLoaded();
        List<Furniture> out = new ArrayList<>();
        for (Furniture f : ALL) if (f.category == cat && (f.detailed() == detailed || always(cat))) out.add(f);
        return out;
    }

    /** Every item whose name contains {@code query} (case-insensitive), across all rooms. */
    public static List<Furniture> search(String query, boolean detailed) {
        ensureLoaded();
        String q = query.toLowerCase(Locale.ROOT);
        List<Furniture> out = new ArrayList<>();
        if (q.isBlank()) return out;
        List<Furniture> rest = new ArrayList<>();
        for (Furniture f : ALL) {
            if (!(f.detailed() == detailed || always(f.category))) continue;
            // name matches first, then tag matches (colours, materials, sizes, styles)
            if (f.name.toLowerCase(Locale.ROOT).contains(q.trim())) out.add(f);
            else if (f.matches(q)) rest.add(f);
        }
        out.addAll(rest);
        return out;
    }

    /** Rooms shown in both qualities (saved builds and animated LittleTiles creations). */
    private static boolean always(Category c) {
        return c == Category.SAVED || c == Category.ANIMATED;
    }

    /** Look an item up by id. */
    public static List<Furniture> all() {
        ensureLoaded();
        return new ArrayList<>(ALL);
    }

    public static int count(boolean detailed) {
        ensureLoaded();
        int n = 0;
        for (Furniture f : ALL) if (f.detailed() == detailed) n++;
        return n;
    }
}

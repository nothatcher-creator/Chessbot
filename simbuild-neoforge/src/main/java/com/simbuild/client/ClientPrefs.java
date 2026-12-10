package com.simbuild.client;

import com.simbuild.build.BuildSettings;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Favourites, recently used items and your last catalog choices, kept between sessions. */
public final class ClientPrefs {
    private ClientPrefs() {}

    public static final Set<String> FAVORITES = new LinkedHashSet<>();
    public static final Deque<String> RECENT = new ArrayDeque<>();
    /** The paper look (true) or the original dark look. */
    public static boolean paperUi = true;
    /** Interface sounds (clicks, and a soft tick when you point at something). */
    public static boolean sounds = true;
    /** Buttons and cards lift a little when you point at them. */
    public static boolean animations = true;
    /** New pieces line up with a matching piece you just placed. */
    public static boolean snap = true;
    /** The catalog's own size: 0 = the game's GUI scale, otherwise that scale while the catalog is open. */
    public static int catalogScale = 0;
    /** Tutorial tips the first time you use each tool or screen (on by default). */
    public static boolean tips = true;
    /** Tips already shown. */
    public static final Set<String> SEEN_TIPS = new HashSet<>();
    private static boolean loaded;

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("simbuild").resolve("client.txt");
    }

    public static void load() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                String k = line.substring(0, eq), v = line.substring(eq + 1);
                switch (k) {
                    case "fav" -> FAVORITES.add(v);
                    case "recent" -> RECENT.addLast(v);
                    case "settings" -> {
                        int[] a = Arrays.stream(v.split(",")).filter(x -> !x.isBlank()).mapToInt(Integer::parseInt).toArray();
                        BuildSettings s = BuildSettings.fromArray(a);
                        BuildSettings cur = ClientBuild.SETTINGS;
                        if (a.length >= 61) copyInto(s, cur);
                    }
                    case "furniture" -> ClientBuild.SETTINGS.furniture = v;
                    case "sign" -> ClientBuild.SETTINGS.signText = v;
                    case "town" -> ClientBuild.SETTINGS.townQuery = v;
                    case "drawing" -> ImageDrawing.lastFile = v;
                    case "ui" -> paperUi = !"classic".equals(v);
                    case "sounds" -> sounds = !"off".equals(v);
                    case "animations" -> animations = !"off".equals(v);
                    case "snap" -> snap = !"off".equals(v);
                    case "tips" -> tips = !"off".equals(v);
                    case "seen" -> SEEN_TIPS.add(v);
                    case "scale" -> catalogScale = Math.max(0, Math.min(4, Integer.parseInt(v.trim())));
                    default -> {}
                }
            }
        } catch (Exception ignored) {
            // a broken prefs file just means starting fresh
        }
    }

    private static void copyInto(BuildSettings from, BuildSettings to) {
        BuildSettings c = BuildSettings.fromArray(from.toArray());
        // copy every field by round-tripping through the array
        int[] a = c.toArray();
        BuildSettings r = BuildSettings.fromArray(a);
        to.mode = r.mode; to.wall = r.wall; to.trim = r.trim; to.floor = r.floor; to.autoFloor = r.autoFloor; to.height = r.height;
        to.roof = r.roof; to.roofStyle = r.roofStyle; to.window = r.window; to.glass = r.glass; to.frame = r.frame; to.wood = r.wood;
        to.door = r.door; to.autoHeight = r.autoHeight; to.detailed = r.detailed; to.furnWood = r.furnWood; to.fabric = r.fabric;
        to.rotation = r.rotation; to.twoTone = r.twoTone; to.wall2 = r.wall2; to.topBand = r.topBand; to.foundation = r.foundation;
        to.weathering = r.weathering; to.floor2 = r.floor2; to.floorPattern = r.floorPattern; to.ceiling = r.ceiling; to.overhang = r.overhang;
        to.chimney = r.chimney; to.windowRaise = r.windowRaise; to.doorExtra = r.doorExtra; to.mirror = r.mirror; to.randomColor = r.randomColor;
        to.autoFace = r.autoFace; to.windowSnap = r.windowSnap; to.fence = r.fence; to.fenceHeight = r.fenceHeight; to.fenceLamps = r.fenceLamps;
        to.fenceGate = r.fenceGate; to.stairMat = r.stairMat; to.stairWidth = r.stairWidth; to.stairBase = r.stairBase; to.kit = r.kit;
        to.furnished = r.furnished; to.road = r.road; to.roadWidth = r.roadWidth; to.roadLines = r.roadLines; to.roadSidewalk = r.roadSidewalk;
        to.roadLamps = r.roadLamps; to.land = r.land; to.sign = r.sign; to.signGlow = r.signGlow; to.letters = r.letters;
        to.imgWidth = r.imgWidth; to.imgSense = r.imgSense; to.imgFloors = r.imgFloors; to.imgColors = r.imgColors; to.imgInvert = r.imgInvert;
        to.townRadius = r.townRadius; to.townStyle = r.townStyle; to.townRoads = r.townRoads; to.townScale = r.townScale;
        to.paint = r.paint; to.scatter = r.scatter; to.scatterRadius = r.scatterRadius; to.scatterMix = r.scatterMix; to.scatterSeed = r.scatterSeed;
        to.randomCars = r.randomCars;
    }

    public static void save() {
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            List<String> out = new ArrayList<>();
            BuildSettings s = ClientBuild.SETTINGS;
            out.add("settings=" + String.join(",", Arrays.stream(s.toArray()).mapToObj(String::valueOf).toList()));
            out.add("furniture=" + s.furniture);
            out.add("sign=" + s.signText);
            out.add("town=" + s.townQuery);
            out.add("ui=" + (paperUi ? "paper" : "classic"));
            out.add("sounds=" + (sounds ? "on" : "off"));
            out.add("animations=" + (animations ? "on" : "off"));
            out.add("snap=" + (snap ? "on" : "off"));
            out.add("scale=" + catalogScale);
            out.add("tips=" + (tips ? "on" : "off"));
            for (String t : SEEN_TIPS) out.add("seen=" + t);
            if (ImageDrawing.file != null) out.add("drawing=" + ImageDrawing.file);
            for (String fav : FAVORITES) out.add("fav=" + fav);
            for (String r : RECENT) out.add("recent=" + r);
            Files.write(f, out, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // not being able to save preferences shouldn't break building
        }
    }

    public static boolean toggleFavorite(String id) {
        boolean now = !FAVORITES.remove(id);
        if (now) FAVORITES.add(id);
        save();
        return now;
    }

    public static void used(String id) {
        RECENT.remove(id);
        RECENT.addFirst(id);
        while (RECENT.size() > 24) RECENT.removeLast();
    }
}

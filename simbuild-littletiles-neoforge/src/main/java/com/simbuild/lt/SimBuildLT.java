package com.simbuild.lt;

import com.simbuild.api.SimBuildApi;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;

@Mod(SimBuildLT.MODID)
public class SimBuildLT {
    public static final String MODID = "simbuild_lt";
    private static final Logger LOG = LoggerFactory.getLogger("SimBuild-LT");

    public SimBuildLT() {
        SimBuildApi.setDetailProvider(new RealisticBuilder());
        FurnitureCatalog.load(SimBuildLT.class.getResourceAsStream("/assets/simbuild_lt/furniture/detailed.txt"),
                (id, name, icon, cat, mount, lines) -> {
                    TileFurniture f = new TileFurniture(id, name, icon, cat, mount);
                    for (String[] t : lines) {
                        if (t.length < 7) continue;
                        f.add(new TileFurniture.Part(Integer.parseInt(t[0]), Integer.parseInt(t[1]), Integer.parseInt(t[2]),
                                Integer.parseInt(t[3]), Integer.parseInt(t[4]), Integer.parseInt(t[5]), t[6]));
                    }
                    return f.parts.isEmpty() ? null : f;
                });
        loadBuiltInCreations("index.txt");
        // creations only in the 1.21.1 addon (the shared index above is used by 1.20.1 too)
        loadBuiltInCreations("index_neoforge.txt");
        loadUserCreations();
        warmPreviews();
        // the in-game importer (Furniture -> Import LittleTiles) has no size limit
        SimBuildApi.setImporter(new SimBuildApi.LittleImporter() {
            @Override
            public Furniture create(String id, String name, String text) {
                return new CreationFurniture(id, name, "", Furniture.Category.ANIMATED, text);
            }

            @Override
            public Path folder() {
                return FMLPaths.CONFIGDIR.get().resolve("simbuild").resolve("littletiles");
            }
        });
    }

    private static final java.util.List<CreationFurniture> BIG = new java.util.ArrayList<>();

    /** Whole houses take a moment to simplify for their preview, so do it in the background. */
    private static void warmPreviews() {
        if (BIG.isEmpty() || !net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) return;
        Thread t = new Thread(() -> {
            for (CreationFurniture c : BIG) {
                try {
                    c.warm();
                } catch (Exception e) {
                    LOG.warn("Couldn't prepare preview for {}", c.id, e);
                }
            }
            LOG.info("Prepared {} large LittleTiles previews", BIG.size());
        }, "SimBuild-LT previews");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** Built-in LittleTiles creations: {@code creations/index.txt} lists id | name | room | icon | file [| floor/wall/ceiling [| group [| flags]]]. */
    private static void loadBuiltInCreations(String indexFile) {
        InputStream index = SimBuildLT.class.getResourceAsStream("/assets/simbuild_lt/creations/" + indexFile);
        if (index == null) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(index, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split("\\|");
                if (p.length < 5) continue;
                try (InputStream in = SimBuildLT.class.getResourceAsStream("/assets/simbuild_lt/creations/" + p[4].trim())) {
                    if (in == null) continue;
                    String snbt = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    Furniture.Mount mount = p.length > 5 ? Furniture.Mount.valueOf(p[5].trim().toUpperCase(Locale.ROOT)) : Furniture.Mount.FLOOR;
                    CreationFurniture c = new CreationFurniture(p[0].trim(), p[1].trim(), p[3].trim(),
                            Furniture.Category.valueOf(p[2].trim().toUpperCase(Locale.ROOT)), mount, snbt);
                    if (p.length > 6) c.group = p[6].trim();
                    // flags: "front-far" = its front (door, garage door) is on the far side as you place it
                    // "car" = takes random car colours; "body=RRGGBB" = the body colour to repaint
                    if (p.length > 7) {
                        c.frontAway = p[7].contains("front-far");
                        for (String f : p[7].trim().split("\\s+")) {
                            if (f.equals("car")) c.car = true;
                            if (f.startsWith("body=")) c.bodyColour = Integer.parseInt(f.substring(5), 16);
                        }
                    }
                    FurnitureCatalog.register(c);
                    if (c.big()) BIG.add(c);
                } catch (Exception e) {
                    LOG.error("Couldn't load creation {}", p[0], e);
                }
            }
        } catch (IOException e) {
            LOG.error("Couldn't read creations index", e);
        }
    }

    /**
     * Your own LittleTiles exports: put the text you get from LittleTiles' export into
     * {@code config/simbuild/littletiles/<name>.txt} and it appears under Furniture -> Animated.
     * (On a server, the server needs the same files.)
     */
    private static void loadUserCreations() {
        Path dir = FMLPaths.CONFIGDIR.get().resolve("simbuild").resolve("littletiles");
        try {
            Files.createDirectories(dir);
            try (Stream<Path> files = Files.list(dir)) {
                files.filter(f -> f.toString().endsWith(".txt") || f.toString().endsWith(".snbt")).sorted().forEach(f -> {
                    String file = f.getFileName().toString();
                    String base = file.substring(0, file.lastIndexOf('.'));
                    try {
                        String snbt = Files.readString(f, StandardCharsets.UTF_8);
                        String name = base.replace('_', ' ').replace('-', ' ');
                        FurnitureCatalog.register(new CreationFurniture("user_" + base.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_"),
                                name, "", Furniture.Category.ANIMATED, snbt));
                        LOG.info("Loaded LittleTiles creation {}", file);
                    } catch (Exception e) {
                        LOG.error("Couldn't load {}", file, e);
                    }
                });
            }
        } catch (IOException e) {
            LOG.error("Couldn't read {}", dir, e);
        }
    }
}

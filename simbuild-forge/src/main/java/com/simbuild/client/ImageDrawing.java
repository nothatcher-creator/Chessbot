package com.simbuild.client;

import com.simbuild.build.BuildSettings;
import com.simbuild.build.ImageAnalyzer;
import net.minecraftforge.fml.loading.FMLPaths;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** The drawing you've loaded for the Drawing tool, and the floor plan read from it. */
public final class ImageDrawing {
    private ImageDrawing() {}

    static volatile String file;
    /** Remembered from last session, loaded lazily. */
    static String lastFile;
    private static int[] pixels;
    private static int iw, ih;
    static volatile ImageAnalyzer.Plan plan;
    private static volatile String planKey = "";
    static volatile String status = "Choose a picture of your layout, or drag one onto the catalog.";
    private static volatile boolean busy;

    public static Path folder() {
        Path dir = FMLPaths.CONFIGDIR.get().resolve("simbuild").resolve("drawings");
        try {
            boolean fresh = !Files.exists(dir);
            Files.createDirectories(dir);
            // first time: drop in an example so there's something to try straight away
            if (fresh) {
                try (var in = ImageDrawing.class.getResourceAsStream("/assets/simbuild/drawings/example_house.jpg")) {
                    if (in != null) Files.copy(in, dir.resolve("example_house.jpg"));
                }
            }
        } catch (Exception ignored) {
            // the folder is just a convenience
        }
        return dir;
    }

    /** Pictures in config/simbuild/drawings. */
    public static List<Path> folderImages() {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(folder())) {
            s.filter(ImageDrawing::isImage).sorted().forEach(out::add);
        } catch (Exception ignored) {
            // empty list
        }
        return out;
    }

    public static boolean isImage(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".bmp") || n.endsWith(".gif");
    }

    /** Open the computer's own file picker. */
    public static void choose() {
        String picked;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer filters = stack.mallocPointer(5);
            for (String f : new String[]{"*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif"}) filters.put(stack.UTF8(f));
            filters.flip();
            picked = TinyFileDialogs.tinyfd_openFileDialog("Choose a drawing of your layout", folder().toString() + "/", filters, "Pictures", false);
        } catch (Throwable t) {
            status = "§cCouldn't open a file picker - put pictures in config/simbuild/drawings instead.";
            return;
        }
        if (picked != null) load(Path.of(picked));
    }

    public static void load(Path p) {
        if (busy) return;
        busy = true;
        status = "Reading " + p.getFileName() + "...";
        CompletableFuture.runAsync(() -> {
            try {
                BufferedImage img = ImageIO.read(p.toFile());
                if (img == null) throw new IllegalArgumentException("not a picture I can read");
                int w = img.getWidth(), h = img.getHeight();
                int[] px = img.getRGB(0, 0, w, h, null, 0, w);
                // very large photos are shrunk first (plain averaging; no desktop graphics needed)
                int step = (int) Math.ceil(Math.max(w, h) / 2000.0);
                if (step > 1) {
                    int nw = w / step, nh = h / step;
                    int[] small = new int[nw * nh];
                    for (int y = 0; y < nh; y++)
                        for (int x = 0; x < nw; x++) {
                            long a = 0, r = 0, gg = 0, b = 0;
                            for (int dy = 0; dy < step; dy++)
                                for (int dx = 0; dx < step; dx++) {
                                    int c = px[(y * step + dy) * w + x * step + dx];
                                    a += c >>> 24; r += (c >> 16) & 0xFF; gg += (c >> 8) & 0xFF; b += c & 0xFF;
                                }
                            int n = step * step;
                            small[y * nw + x] = (int) (a / n) << 24 | (int) (r / n) << 16 | (int) (gg / n) << 8 | (int) (b / n);
                        }
                    px = small;
                    w = nw;
                    h = nh;
                }
                pixels = px;
                iw = w;
                ih = h;
                file = p.toString();
                planKey = "";
                plan = null;
                status = "Loaded " + p.getFileName();
            } catch (Exception e) {
                status = "§cCouldn't read that picture: " + e.getMessage();
            } finally {
                busy = false;
            }
        });
    }

    static String keyOf(BuildSettings s) {
        return file + "|" + s.imgWidth + "|" + s.imgSense + "|" + s.imgColors + "|" + s.imgInvert;
    }

    /** The plan for the current settings, re-reading the picture in the background when they change. */
    public static ImageAnalyzer.Plan plan(BuildSettings s) {
        if (pixels == null) {
            if (file == null && lastFile != null && Files.exists(Path.of(lastFile))) {
                String f = lastFile;
                lastFile = null;
                load(Path.of(f));
            }
            return null;
        }
        String k = keyOf(s);
        if (!k.equals(planKey) && !busy) {
            busy = true;
            planKey = k;
            int[] px = pixels;
            int w = iw, h = ih;
            CompletableFuture.runAsync(() -> {
                try {
                    ImageAnalyzer.Plan p = ImageAnalyzer.analyze(px, w, h, BuildSettings.IMG_WIDTHS[s.imgWidth],
                            BuildSettings.IMG_THRESHOLDS[s.imgSense], s.imgColors, s.imgInvert);
                    plan = p;
                    status = p.w() == 0 ? "§cNo lines found - try higher sensitivity or Invert."
                            : p.w() + " x " + p.h() + " blocks · " + p.rooms() + " rooms found";
                    ClientBuild.invalidatePreview();
                } finally {
                    busy = false;
                }
            });
        }
        return plan != null && plan.w() > 0 ? plan : null;
    }

    public static String name() {
        return file == null ? "No drawing" : Path.of(file).getFileName().toString();
    }
}

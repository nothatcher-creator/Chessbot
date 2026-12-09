package com.simbuild.blueprint;

import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * The player's own build library: every build they save (or import) is kept as a share-code file in
 * {@code config/simbuild/builds}, named {@code <name>-<id>.simbuild}, so it can be placed in any of their worlds.
 */
public final class Library {
    private Library() {}

    public static Path folder() {
        return FMLPaths.GAMEDIR.get().resolve("config/simbuild/builds");
    }

    public static List<Path> files() {
        Path dir = folder();
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> p.getFileName().toString().endsWith(".simbuild")).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** The build id in a library file's name, or null for a file named some other way. */
    public static String idOf(Path file) {
        String n = file.getFileName().toString();
        n = n.substring(0, n.length() - ".simbuild".length());
        int dash = n.lastIndexOf('-');
        return dash < 0 ? null : n.substring(dash + 1);
    }

    private static Path fileFor(String name, String id) {
        String base = ShareCode.fileName(name);
        return folder().resolve(base.substring(0, base.length() - ".simbuild".length()) + "-" + id + ".simbuild");
    }

    /** Keep a build (gzipped NBT, as in a share code), replacing any older copy with the same id. */
    public static Path write(String name, String id, byte[] gz) throws IOException {
        Files.createDirectories(folder());
        forget(id);
        Path f = fileFor(name, id);
        Files.writeString(f, ShareCode.encode(gz) + System.lineSeparator());
        return f;
    }

    public static void write(Blueprint bp) {
        try {
            write(bp.name, bp.id, ShareCode.pack(bp.save(true)));
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger("SimBuild").warn("Couldn't copy {} to the build library", bp.name, e);
        }
    }

    public static boolean forget(String id) {
        boolean any = false;
        for (Path f : files())
            if (id.equals(idOf(f))) {
                try {
                    any |= Files.deleteIfExists(f);
                } catch (IOException ignored) {
                }
            }
        return any;
    }
}

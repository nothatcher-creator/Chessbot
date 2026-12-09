package com.simbuild.world;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Loads more of the real map as players head out of town, a {@link RealSettings.Options#TILE}-block tile at a time.
 * Tiles download one after another on their own thread (the map services ask for that), are cached in the world
 * folder, and join the town's map when ready. Chunks in a tile that isn't here yet wait for it rather than turning
 * into plain grass.
 */
public final class RealExplore {
    private static final Logger LOG = LoggerFactory.getLogger("SimBuild-Real");
    /** How far out tiles are loaded, in tiles from the middle (64 tiles = about 33 km). */
    static final int MAX_TILES = 64;

    private final RealSettings settings;
    private final Path cache;
    private final RealMap town;
    private final Map<Long, CompletableFuture<Void>> work = new ConcurrentHashMap<>();
    private final ExecutorService thread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "SimBuild map tiles");
        t.setDaemon(true);
        return t;
    });
    /** Called (from the download thread) after a tile joins the map, and when one can't be loaded (with the message). */
    private final Runnable onTile;
    private final Consumer<String> onProblem;
    /** What's downloading now, for players to see; null when idle. */
    public volatile String status;

    RealExplore(RealSettings settings, Path cache, RealMap town, Runnable onTile, Consumer<String> onProblem) {
        this.settings = settings;
        this.cache = cache;
        this.town = town;
        this.onTile = onTile;
        this.onProblem = onProblem;
    }

    /** The tile is part of the map (now, or soon): returns when it's ready (or couldn't be loaded, then it stays plain land). */
    public CompletableFuture<Void> tile(int tx, int tz) {
        if (town.hasTile(tx, tz)) return CompletableFuture.completedFuture(null);
        int t = RealSettings.Options.TILE;
        int mid = Math.floorDiv((town.x0 + town.x1) / 2, t), midZ = Math.floorDiv((town.z0 + town.z1) / 2, t);
        if (Math.abs(tx - mid) > MAX_TILES || Math.abs(tz - midZ) > MAX_TILES) return CompletableFuture.completedFuture(null);
        return work.computeIfAbsent(RealMap.pack(tx, tz), k -> CompletableFuture.runAsync(() -> load(tx, tz), thread));
    }

    /** Start loading the tiles round a player, so they're usually ready before anyone gets there. */
    public void around(double x, double z) {
        int t = RealSettings.Options.TILE;
        int tx = Math.floorDiv((int) Math.floor(x), t), tz = Math.floorDiv((int) Math.floor(z), t);
        // the player's own tile first, then the ones beside it
        tile(tx, tz);
        for (int r = 1; r <= 1; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) tile(tx + dx, tz + dz);
    }

    /** Tiles waiting to download (including the one downloading now). */
    public int waiting() {
        int n = 0;
        for (CompletableFuture<Void> f : work.values()) if (!f.isDone()) n++;
        return n;
    }

    private void load(int tx, int tz) {
        if (town.hasTile(tx, tz)) return;
        long t0 = System.currentTimeMillis();
        try {
            status = "Loading more map...";
            RealMap m = RealData.loadTile(settings, cache, town, tx, tz, msg -> {
                status = msg;
                LOG.debug(msg);
            });
            town.addTile(tx, tz, m);
            LOG.info("Explored map tile {},{}: {} buildings, {} roads in {} ms", tx, tz, m.buildings, m.roads, System.currentTimeMillis() - t0);
            onTile.run();
        } catch (Exception e) {
            LOG.warn("Couldn't load map tile {},{}", tx, tz, e);
            onProblem.accept("Couldn't download the map past here (" + e.getMessage() + "), so it's plain land. "
                    + "Reopen the world to try again for places you haven't been yet.");
        } finally {
            status = null;
        }
    }

    public void shutdown() {
        thread.shutdownNow();
    }
}

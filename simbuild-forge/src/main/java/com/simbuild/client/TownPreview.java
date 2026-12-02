package com.simbuild.client;

import com.simbuild.build.BuildSettings;
import com.simbuild.build.TownData;

import java.util.concurrent.CompletableFuture;

/** Looks a town up on the client so the catalog can show a map and the world can show a ghost before you place it. */
public final class TownPreview {
    private TownPreview() {}

    static volatile TownData.Result result;
    static volatile String status = "Type a town name or coordinates, then press Look up.";
    static volatile boolean loading;
    private static volatile String key = "";

    static String keyOf(BuildSettings s) {
        return s.townQuery.strip() + "|" + s.townRadius + "|" + s.townScale;
    }

    /** True if the last lookup is for exactly these settings. */
    public static boolean matches(BuildSettings s) {
        return result != null && key.equals(keyOf(s));
    }

    public static void lookup(BuildSettings s) {
        String q = s.townQuery.strip();
        if (loading || q.isEmpty()) return;
        loading = true;
        status = "Looking up \"" + q + "\"...";
        String k = keyOf(s);
        int radius = BuildSettings.TOWN_RADII[s.townRadius];
        double scale = BuildSettings.TOWN_SCALES[s.townScale];
        CompletableFuture.supplyAsync(() -> {
            try {
                return TownData.fetch(q, radius, scale);
            } catch (Exception e) {
                throw new RuntimeException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
            }
        }).whenComplete((r, e) -> {
            if (e != null) {
                Throwable c = e.getCause() != null ? e.getCause() : e;
                status = "§cCouldn't get it: " + c.getMessage();
            } else {
                result = r;
                key = k;
                status = r.buildings().size() + " buildings, " + r.roads().size() + " roads · via " + r.source();
            }
            loading = false;
        });
    }
}

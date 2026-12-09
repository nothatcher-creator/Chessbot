package com.simbuild.build;

import com.simbuild.api.SimBuildApi.Request;
import com.simbuild.build.Palette.TownStyle;
import com.simbuild.build.TownData.Shape;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * The Real Town tool: download a real place from OpenStreetMap and mark out every building
 * (and optionally the roads) around where you clicked, ready to build up.
 */
public final class Town {
    private Town() {}

    private static final Logger LOG = LoggerFactory.getLogger("SimBuild");
    private static final Map<UUID, Long> COOLDOWN = new HashMap<>();
    private static final int MAX_TOWN_BLOCKS = 400_000;

    public static void start(ServerPlayer player, Request req) {
        if (!Builder.checkPlayer(player, req.a(), req.b())) return;
        String query = req.extra().strip();
        if (query.isEmpty()) {
            Builder.fail(player, "Type a town name or coordinates in the catalog first.");
            return;
        }
        if (req.side() != net.minecraft.core.Direction.UP) {
            Builder.fail(player, "Click the ground where the middle of the town should go.");
            return;
        }
        long now = System.currentTimeMillis();
        Long last = COOLDOWN.get(player.getUUID());
        if (last != null && now - last < 10_000) {
            Builder.fail(player, "One town at a time - try again in a few seconds.");
            return;
        }
        COOLDOWN.put(player.getUUID(), now);
        BuildSettings s = req.settings();
        int radius = BuildSettings.TOWN_RADII[s.townRadius];
        double scale = BuildSettings.TOWN_SCALES[s.townScale];
        BlockPos origin = req.a();
        player.displayClientMessage(Component.literal("Looking up \"" + query + "\" on OpenStreetMap...").withStyle(ChatFormatting.AQUA), true);

        CompletableFuture.supplyAsync(() -> {
            try {
                return TownData.fetch(query, radius, scale);
            } catch (Exception e) {
                throw new RuntimeException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
            }
        }).whenComplete((result, err) -> player.server.execute(() -> {
            if (err != null) {
                LOG.warn("Town lookup failed", err);
                Throwable c = err.getCause() != null ? err.getCause() : err;
                Builder.fail(player, "Couldn't get that town: " + c.getMessage());
                return;
            }
            if (result.buildings().isEmpty() && result.roads().isEmpty()) {
                Builder.fail(player, "OpenStreetMap has no buildings mapped there.");
                return;
            }
            Edit e = new Edit(player.serverLevel());
            e.maxBlocks = MAX_TOWN_BLOCKS;
            draw(e, result, origin, s);
            String what = result.buildings().size() + " buildings" + (s.townRoads ? ", " + result.roads().size() + " roads" : "")
                    + " of " + result.name() + " (© OpenStreetMap)";
            Builder.commit(player, e, e.tooBig() ? "That's too much - pick a smaller radius." : null, what,
                    s.wall.block.defaultBlockState(), origin);
        }));
    }

    /** Mark out a town around {@code origin} (the clicked ground block). Also used for previews. */
    public static void draw(Edit e, TownData.Result r, BlockPos origin, BuildSettings s) {
        int y = origin.getY();
        if (s.townRoads) {
            for (Shape road : r.roads()) {
                BlockState surface = road.width() <= 1 ? Blocks.DIRT_PATH.defaultBlockState()
                        : road.width() == 2 ? Blocks.GRAVEL.defaultBlockState() : s.road.surface.defaultBlockState();
                int half = (road.width() - 1) / 2, extra = road.width() % 2 == 0 ? 1 : 0;
                for (int i = 0; i + 1 < road.xs().length; i++)
                    for (int[] p : TownData.line(road.xs()[i], road.zs()[i], road.xs()[i + 1], road.zs()[i + 1]))
                        for (int dx = -half; dx <= half + extra; dx++)
                            for (int dz = -half; dz <= half + extra; dz++)
                                e.set(origin.offset(p[0] + dx, 0, p[1] + dz).atY(y), surface);
            }
        }
        BlockState wall = s.wall.block.defaultBlockState();
        BlockState corner = s.trim.block != null ? s.trim.block.defaultBlockState() : wall;
        for (Shape b : r.buildings()) {
            int h = switch (s.townStyle) {
                case OUTLINE, PLAN -> 1;
                case WALLS -> s.height;
                case REAL -> b.height() > 0 ? Math.min(64, b.height()) : s.height;
            };
            if (s.townStyle == TownStyle.PLAN) {
                for (long k : TownData.fill(b)) e.set(origin.offset(TownData.kx(k), 0, TownData.kz(k)).atY(y), s.floor.block.defaultBlockState());
            }
            Set<Long> edge = TownData.outline(b);
            Set<Long> corners = new HashSet<>();
            for (int i = 0; i < b.xs().length; i++) corners.add(TownData.key(b.xs()[i], b.zs()[i]));
            for (long k : edge) {
                BlockPos base = origin.offset(TownData.kx(k), 0, TownData.kz(k)).atY(y + 1);
                BlockState st = corners.contains(k) ? corner : wall;
                for (int i = 0; i < h; i++) e.set(base.above(i), st);
            }
        }
    }
}

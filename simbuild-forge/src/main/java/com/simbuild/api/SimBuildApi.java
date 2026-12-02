package com.simbuild.api;

import com.simbuild.build.BuildSettings;
import com.simbuild.build.Edit;
import com.simbuild.build.Palette.Mode;
import com.simbuild.furniture.Furniture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;

/**
 * Extension point for addons (e.g. the LittleTiles "realistic" builder).
 * An addon sets {@link #detail} from its mod constructor, on both client and server.
 */
public final class SimBuildApi {
    private SimBuildApi() {}

    /** A build request as received from the client. */
    public record Request(Mode mode, BlockPos a, BlockPos b, Direction side, Direction facing, int sub, String extra, BuildSettings settings) {}

    public interface DetailProvider {
        /** Shown in the catalog, e.g. "Realistic (LittleTiles)". */
        String name();

        /** Whether this provider has its own version of a build mode. */
        boolean supports(Mode mode);

        /**
         * Queue the build into {@code edit} (block changes and/or {@link Edit#then} actions).
         * @return an error message for the player, or null on success.
         */
        String build(ServerPlayer player, Edit edit, Request request);

        /**
         * Place one of this provider's own furniture pieces at {@code origin} facing {@code facing}.
         * {@code request} carries the clicked face and sub-block hit position.
         */
        String placeFurniture(ServerPlayer player, Edit edit, Furniture furniture, BlockPos origin, Direction facing, Request request);
    }

    private static DetailProvider detail;

    public static void setDetailProvider(DetailProvider provider) {
        detail = provider;
    }

    public static DetailProvider detail() {
        return detail;
    }

    public static boolean hasDetail() {
        return detail != null;
    }
}

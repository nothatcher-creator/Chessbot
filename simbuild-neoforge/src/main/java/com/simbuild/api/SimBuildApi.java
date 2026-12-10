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

    /** A box of one block in world pixels (1/16 block): [x0, x1) etc. */
    /** A box of tiles in world pixels (16 per block), [x0,x1) etc. colour is an RGB tint for the tiles, or -1 for none. */
    public record TileBox(net.minecraft.world.level.block.state.BlockState state, int x0, int y0, int z0, int x1, int y1, int z1, int colour) {
        public TileBox(net.minecraft.world.level.block.state.BlockState state, int x0, int y0, int z0, int x1, int y1, int z1) {
            this(state, x0, y0, z0, x1, y1, z1, -1);
        }
    }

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

        /**
         * Place a model made of pixel boxes as LittleTiles tiles (the one-house world). Blocks in the way are replaced.
         * @return an error, or null on success. Older addons don't have it.
         */
        default String placeTiles(ServerPlayer player, Edit edit, java.util.List<TileBox> boxes) {
            return "This LittleTiles addon is too old to build tiles";
        }
    }

    /** Turns LittleTiles export text into catalog items (provided by the LittleTiles addon). */
    public interface LittleImporter {
        /** Build a catalog item from export text; throws if the text isn't a LittleTiles export. */
        Furniture create(String id, String name, String text) throws Exception;

        /** Where imported creations are stored (they load again on restart). */
        java.nio.file.Path folder();
    }

    private static LittleImporter importer;

    public static void setImporter(LittleImporter i) {
        importer = i;
    }

    public static LittleImporter importer() {
        return importer;
    }

    /** A safe file/id name for an imported creation. */
    public static String slug(String name) {
        String s = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (s.isEmpty()) s = "creation";
        return s.length() > 48 ? s.substring(0, 48) : s;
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

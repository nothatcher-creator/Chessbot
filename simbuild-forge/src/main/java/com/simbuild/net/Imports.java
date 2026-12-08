package com.simbuild.net;

import com.simbuild.api.SimBuildApi;
import com.simbuild.build.Builder;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Receives LittleTiles imports sent in many small pieces, so there's no size limit on what you can import
 * (only a very generous safety cap so a broken client can't fill the server's memory).
 */
public final class Imports {
    private Imports() {}

    public static final int CHUNK = 30_000;
    private static final long MAX_BYTES = 256L * 1024 * 1024;

    private record Upload(String name, int total, ByteArrayOutputStream data, int[] next) {}

    private static final Map<UUID, Upload> UPLOADS = new HashMap<>();

    static void receive(ServerPlayer player, String name, int index, int total, byte[] part) {
        SimBuildApi.LittleImporter imp = SimBuildApi.importer();
        if (!player.isCreative()) return;
        Upload u = UPLOADS.get(player.getUUID());
        if (index == 0 || u == null) {
            u = new Upload(name, total, new ByteArrayOutputStream(), new int[]{0});
            UPLOADS.put(player.getUUID(), u);
        }
        if (index != u.next()[0] || total != u.total()) {
            UPLOADS.remove(player.getUUID());
            Builder.fail(player, "Import got mixed up - please try again.");
            return;
        }
        if (u.data().size() + part.length > MAX_BYTES) {
            UPLOADS.remove(player.getUUID());
            Builder.fail(player, "That import is over 256 MB.");
            return;
        }
        u.data().write(part, 0, part.length);
        u.next()[0]++;
        if (u.next()[0] < total) return;
        UPLOADS.remove(player.getUUID());
        String text = u.data().toString(StandardCharsets.UTF_8);
        if (com.simbuild.blueprint.ShareCode.looksLikeCode(text)) {
            com.simbuild.blueprint.BlueprintStore.importShared(player, u.name(), text);
            return;
        }
        if (imp == null) {
            Builder.fail(player, "LittleTiles imports need the SimBuild LittleTiles addon on the server.");
            return;
        }
        String slug = SimBuildApi.slug(u.name());
        try {
            Furniture f = imp.create("user_" + slug, u.name(), text);
            FurnitureCatalog.register(f);
            Files.createDirectories(imp.folder());
            Files.writeString(imp.folder().resolve(slug + ".txt"), text, StandardCharsets.UTF_8);
            player.displayClientMessage(Component.literal("Imported \"" + u.name() + "\" (" + text.length() + " characters) - it's in Furniture \u2192 Animated")
                    .withStyle(ChatFormatting.GREEN), false);
        } catch (Exception e) {
            Builder.fail(player, "That isn't a LittleTiles export: " + e.getMessage());
        }
    }

    public static void forget(UUID player) {
        UPLOADS.remove(player);
    }
}

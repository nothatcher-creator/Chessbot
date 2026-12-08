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
            // everyone on the server gets it too (and keeps a copy for their own worlds)
            send(net.minecraftforge.network.PacketDistributor.ALL.noArg(), "user_" + slug, u.name(), text, "live:" + player.getGameProfile().getName());
        } catch (Exception e) {
            Builder.fail(player, "That isn't a LittleTiles export: " + e.getMessage());
        }
    }

    private static final int PART = 900_000;

    /** Send a creation to clients, gzipped and in parts small enough for one packet each. */
    static void send(net.minecraftforge.network.PacketDistributor.PacketTarget target, String id, String name, String text, String how) {
        byte[] gz;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (java.util.zip.GZIPOutputStream z = new java.util.zip.GZIPOutputStream(out)) {
                z.write(text.getBytes(StandardCharsets.UTF_8));
            }
            gz = out.toByteArray();
        } catch (java.io.IOException e) {
            return;
        }
        int parts = Math.max(1, (gz.length + PART - 1) / PART);
        for (int i = 0; i < parts; i++) {
            byte[] chunk = java.util.Arrays.copyOfRange(gz, i * PART, Math.min(gz.length, (i + 1) * PART));
            Network.CHANNEL.send(target, new Network.ImportedPacket(id, name, how, i, parts, chunk));
        }
    }

    /** When someone joins, send them every creation imported on this server so they can place them too. */
    public static void syncTo(ServerPlayer player) {
        SimBuildApi.LittleImporter imp = SimBuildApi.importer();
        if (imp == null || !Files.isDirectory(imp.folder())) return;
        // the person playing single-player already has them
        if (player.server.isSingleplayerOwner(player.getGameProfile())) return;
        var target = net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player);
        try (java.util.stream.Stream<java.nio.file.Path> files = Files.list(imp.folder())) {
            for (java.nio.file.Path f : files.sorted().toList()) {
                String file = f.getFileName().toString();
                if (!(file.endsWith(".txt") || file.endsWith(".snbt")) || Files.size(f) > 64L * 1024 * 1024) continue;
                String base = file.substring(0, file.lastIndexOf('.'));
                String id = "user_" + base.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
                send(target, id, base.replace('_', ' ').replace('-', ' '), Files.readString(f, StandardCharsets.UTF_8), "sync");
            }
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger("SimBuild").warn("Couldn't send imported creations to {}", player.getGameProfile().getName(), e);
        }
    }

    public static void forget(UUID player) {
        UPLOADS.remove(player);
    }
}

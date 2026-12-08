package com.simbuild.client;

import com.simbuild.blueprint.Blueprint;
import com.simbuild.blueprint.BlueprintFurniture;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import com.simbuild.net.Network.BlueprintPacket;
import net.minecraft.client.Minecraft;

/** Client-side handling of server -> client packets (kept apart so dedicated servers never load it). */
public final class ClientPackets {
    private ClientPackets() {}

    public static void blueprint(BlueprintPacket p) {
        switch (p.op()) {
            case BlueprintPacket.CLEAR -> FurnitureCatalog.clearCategory(Furniture.Category.SAVED);
            case BlueprintPacket.REMOVE -> FurnitureCatalog.unregister(p.id());
            case BlueprintPacket.ADD -> {
                if (p.data() == null) return; // blocks are a static registry, so no world is needed to read it
                Blueprint bp = Blueprint.load(p.data(), Blueprint.blockLookup());
                FurnitureCatalog.register(new BlueprintFurniture(bp));
            }
            default -> {}
        }
        ClientBuild.invalidatePreview();
    }

    /** A saved build arrived in full: turn it into a share code on the clipboard and a .simbuild file. */
    public static void share(com.simbuild.net.Network.ShareDataPacket p) {
        Minecraft mc = Minecraft.getInstance();
        String code = com.simbuild.blueprint.ShareCode.encode(p.data());
        mc.keyboardHandler.setClipboard(code);
        String where = "";
        try {
            java.nio.file.Path dir = mc.gameDirectory.toPath().resolve("config/simbuild/shared");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Path file = dir.resolve(com.simbuild.blueprint.ShareCode.fileName(p.name()));
            java.nio.file.Files.writeString(file, code + System.lineSeparator());
            where = " and saved to config/simbuild/shared/" + file.getFileName();
        } catch (Exception e) {
            where = " (couldn't save the file: " + e.getMessage() + ")";
        }
        if (mc.player != null)
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("Share code for \"" + p.name() + "\" copied to the clipboard ("
                    + String.format("%,d", code.length()) + " characters)" + where + ". Friends add it with Import in the catalog.")
                    .withStyle(net.minecraft.ChatFormatting.GREEN), false);
    }

    public static void map(com.simbuild.net.Network.MapPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null || mc.screen instanceof MapScreen) mc.setScreen(new MapScreen(p));
    }

    private static final java.util.Map<String, java.io.ByteArrayOutputStream> INCOMING = new java.util.HashMap<>();

    /** A creation imported on the server: add it to my catalog, and keep a copy for my own worlds. */
    public static void imported(com.simbuild.net.Network.ImportedPacket p) {
        java.io.ByteArrayOutputStream buf = p.part() == 0 ? new java.io.ByteArrayOutputStream() : INCOMING.get(p.id());
        if (buf == null) return;
        buf.write(p.data(), 0, p.data().length);
        if (p.part() + 1 < p.parts()) {
            INCOMING.put(p.id(), buf);
            return;
        }
        INCOMING.remove(p.id());
        com.simbuild.api.SimBuildApi.LittleImporter imp = com.simbuild.api.SimBuildApi.importer();
        Minecraft mc = Minecraft.getInstance();
        boolean known = FurnitureCatalog.byId(p.id()) != null;
        if (imp == null || known && !p.category().startsWith("live")) return;
        try {
            String text;
            try (java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(buf.toByteArray()))) {
                text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
            if (!known) FurnitureCatalog.register(imp.create(p.id(), p.name(), text));
            java.nio.file.Path file = imp.folder().resolve(p.id().substring(Math.min(5, p.id().length())) + ".txt");
            if (!java.nio.file.Files.exists(file)) {
                java.nio.file.Files.createDirectories(imp.folder());
                java.nio.file.Files.writeString(file, text, java.nio.charset.StandardCharsets.UTF_8);
            }
            ClientBuild.invalidatePreview();
            if (p.category().startsWith("live:") && mc.player != null && !known)
                mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(p.category().substring(5) + " shared \"" + p.name()
                        + "\" - it's in Furniture \u2192 Animated").withStyle(net.minecraft.ChatFormatting.GREEN), false);
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger("SimBuild").warn("Couldn't add shared creation {}", p.id(), e);
        }
    }
}

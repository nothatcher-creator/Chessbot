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
}

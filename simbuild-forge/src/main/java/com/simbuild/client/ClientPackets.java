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
                if (Minecraft.getInstance().level == null || p.data() == null) return;
                Blueprint bp = Blueprint.load(p.data(), Blueprint.blockLookup());
                FurnitureCatalog.register(new BlueprintFurniture(bp));
            }
            default -> {}
        }
        ClientBuild.invalidatePreview();
    }
}

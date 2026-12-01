package com.mechachameleon.client;

import com.mechachameleon.MechaChameleonMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.entity.model.EntityModelLayer;

public class MechaChameleonClient implements ClientModInitializer {
    public static final EntityModelLayer MODEL_LAYER =
            new EntityModelLayer(MechaChameleonMod.id("mecha_chameleon"), "main");

    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(MODEL_LAYER, MechaChameleonModel::getTexturedModelData);
        EntityRendererRegistry.register(MechaChameleonMod.MECHA_CHAMELEON, MechaChameleonRenderer::new);
    }
}

package com.mechachameleon.client;

import com.mechachameleon.MechaChameleonMod;
import com.mechachameleon.morph.ChameleonData;
import com.mechachameleon.morph.ChameleonMorph;
import com.mechachameleon.network.SyncPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

public class MechaChameleonClient implements ClientModInitializer {
    public static final EntityModelLayer MODEL_LAYER =
            new EntityModelLayer(MechaChameleonMod.id("mecha_chameleon"), "main");

    public static final KeyBinding PAINT_KEY = new KeyBinding("key.mechachameleon.paint",
            InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_P, "category.mechachameleon");

    /** Sync packets can arrive just before the player entity they describe; park them until it loads. */
    private static final Map<Integer, ChameleonData> PENDING = new HashMap<>();

    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(MODEL_LAYER, MechaChameleonModel::getTexturedModelData);
        EntityRendererRegistry.register(MechaChameleonMod.MECHA_CHAMELEON, MechaChameleonRenderer::new);
        KeyBindingHelper.registerKeyBinding(PAINT_KEY);

        ClientPlayNetworking.registerGlobalReceiver(SyncPayload.ID, (payload, context) -> {
            Entity entity = context.client().world == null ? null : context.client().world.getEntityById(payload.entityId());
            if (entity != null) entity.setAttached(ChameleonMorph.DATA, payload.data());
            else PENDING.put(payload.entityId(), payload.data());
        });
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            ChameleonData data = PENDING.remove(entity.getId());
            if (data != null) entity.setAttached(ChameleonMorph.DATA, data);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PENDING.clear());

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world != null) ChameleonClientState.tick(client.world);
            while (PAINT_KEY.wasPressed()) {
                if (client.player != null && client.currentScreen == null && ChameleonMorph.isMorphed(client.player)) {
                    client.setScreen(new PaintScreen());
                }
            }
        });

        HudRenderCallback.EVENT.register(ChameleonHud::render);
    }
}

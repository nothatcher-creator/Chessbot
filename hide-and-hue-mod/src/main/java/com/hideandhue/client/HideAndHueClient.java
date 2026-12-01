package com.hideandhue.client;

import com.hideandhue.HideAndHue;
import com.hideandhue.item.PaintBrushItem;
import com.hideandhue.network.Payloads;
import com.hideandhue.paint.DummyData;
import com.hideandhue.paint.DummyManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

public class HideAndHueClient implements ClientModInitializer {
    public static final KeyBinding PAINT_KEY = new KeyBinding("key.hideandhue.paint",
            InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_P, "category.hideandhue");
    public static final KeyBinding POSE_KEY = new KeyBinding("key.hideandhue.pose",
            InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_O, "category.hideandhue");

    /** Sync packets can arrive just before the player entity they describe; hold them until it loads. */
    private static final Map<Integer, DummyData> PENDING = new HashMap<>();

    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(PAINT_KEY);
        KeyBindingHelper.registerKeyBinding(POSE_KEY);
        PaintBrushItem.openPaintScreen = () -> MinecraftClient.getInstance().setScreen(new PaintScreen());

        ClientPlayNetworking.registerGlobalReceiver(Payloads.Sync.ID, (payload, context) -> {
            Entity entity = context.client().world == null ? null : context.client().world.getEntityById(payload.entityId());
            if (entity != null) entity.setAttached(DummyManager.DATA, payload.data());
            else PENDING.put(payload.entityId(), payload.data());
        });
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            DummyData data = PENDING.remove(entity.getId());
            if (data != null) entity.setAttached(DummyManager.DATA, data);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PENDING.clear());

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (PAINT_KEY.wasPressed()) {
                if (client.player != null && client.currentScreen == null && DummyManager.isActive(client.player)) {
                    client.setScreen(new PaintScreen());
                }
            }
            while (POSE_KEY.wasPressed()) {
                if (client.player != null && DummyManager.isActive(client.player)) {
                    ClientPlayNetworking.send(new Payloads.SetPose(DummyManager.get(client.player).poseEnum().next().ordinal()));
                }
            }
        });

        HudRenderCallback.EVENT.register(FigureHud::render);

        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public Identifier getFabricId() {
                return HideAndHue.id("block_sprites");
            }

            @Override
            public void reload(ResourceManager manager) {
                BlockSprites.clear();
            }
        });
    }
}

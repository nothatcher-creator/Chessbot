package com.simbuild.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.simbuild.SimBuild;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

@net.neoforged.fml.common.EventBusSubscriber(modid = SimBuild.MODID, bus = net.neoforged.fml.common.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientModEvents {
    private ClientModEvents() {}

    private static final String CATEGORY = "key.categories.simbuild";
    public static final KeyMapping CATALOG = new KeyMapping("key.simbuild.catalog", InputConstants.KEY_B, CATEGORY);
    public static final KeyMapping MODE = new KeyMapping("key.simbuild.mode", InputConstants.KEY_V, CATEGORY);
    public static final KeyMapping UNDO = new KeyMapping("key.simbuild.undo", InputConstants.KEY_Z, CATEGORY);
    public static final KeyMapping ROTATE = new KeyMapping("key.simbuild.rotate", InputConstants.KEY_R, CATEGORY);
    public static final KeyMapping REDO = new KeyMapping("key.simbuild.redo", InputConstants.KEY_Y, CATEGORY);
    public static final KeyMapping BUILD_VIEW = new KeyMapping("key.simbuild.view", InputConstants.KEY_G, CATEGORY);
    public static final KeyMapping MIRROR = new KeyMapping("key.simbuild.mirror", InputConstants.KEY_M, CATEGORY);
    /** The town map: also M, but only when you're not holding the wand (then M is mirror). */
    public static final KeyMapping MAP = new KeyMapping("key.simbuild.map", net.neoforged.neoforge.client.settings.KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, InputConstants.KEY_M, CATEGORY);

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(CATALOG);
        event.register(MODE);
        event.register(UNDO);
        event.register(ROTATE);
        event.register(MIRROR);
        event.register(REDO);
        event.register(BUILD_VIEW);
        event.register(MAP);
    }

    @SubscribeEvent
    public static void registerPresetEditors(net.neoforged.neoforge.client.event.RegisterPresetEditorsEvent event) {
        event.register(RealWorldScreen.PRESET, RealWorldScreen::new);
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiLayersEvent event) {
        event.registerAboveAll(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(SimBuild.MODID, "hud"), BuildHud::render);
    }
}

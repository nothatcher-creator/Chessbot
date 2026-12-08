package com.simbuild.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.simbuild.SimBuild;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SimBuild.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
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
    public static final KeyMapping MAP = new KeyMapping("key.simbuild.map", net.minecraftforge.client.settings.KeyConflictContext.IN_GAME,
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
    public static void registerPresetEditors(net.minecraftforge.client.event.RegisterPresetEditorsEvent event) {
        event.register(RealWorldScreen.PRESET, RealWorldScreen::new);
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("simbuild_hud", BuildHud::render);
    }
}

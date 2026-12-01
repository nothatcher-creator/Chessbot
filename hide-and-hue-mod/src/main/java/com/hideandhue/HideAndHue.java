package com.hideandhue;

import com.hideandhue.game.GameCommands;
import com.hideandhue.game.HideGame;
import com.hideandhue.item.PaintBrushItem;
import com.hideandhue.item.SeekerLensItem;
import com.hideandhue.paint.DummyManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public class HideAndHue implements ModInitializer {
    public static final String MOD_ID = "hideandhue";

    public static final Item PAINT_BRUSH = Registry.register(Registries.ITEM, id("paint_brush"),
            new PaintBrushItem(new Item.Settings().maxCount(1)));
    public static final Item SEEKER_LENS = Registry.register(Registries.ITEM, id("seeker_lens"),
            new SeekerLensItem(new Item.Settings().maxCount(1)));

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        DummyManager.init();
        HideGame.init();
        GameCommands.init();
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(e -> {
            e.add(PAINT_BRUSH);
            e.add(SEEKER_LENS);
        });
    }
}

package com.simbuild;

import com.simbuild.build.Builder;
import com.simbuild.net.Network;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(SimBuild.MODID)
public class SimBuild {
    public static final String MODID = "simbuild";

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final net.neoforged.neoforge.registries.DeferredItem<Item> WAND = ITEMS.register("architect_wand",
            () -> new WandItem(new Item.Properties().stacksTo(1)));

    public SimBuild(IEventBus bus) {
        ITEMS.register(bus);
        com.simbuild.world.RealWorld.init(bus);
        bus.addListener(this::commonSetup);
        bus.addListener(Network::registerPayloads);
        bus.addListener(this::addToTabs);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> Builder.forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> com.simbuild.net.Imports.forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) {
                com.simbuild.blueprint.BlueprintStore.syncTo(sp);
                com.simbuild.net.Imports.syncTo(sp);
            }
        });
    }

    private void commonSetup(FMLCommonSetupEvent event) {}

    private void addToTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(WAND);
        }
    }
}

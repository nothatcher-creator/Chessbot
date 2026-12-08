package com.simbuild;

import com.simbuild.build.Builder;
import com.simbuild.net.Network;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(SimBuild.MODID)
public class SimBuild {
    public static final String MODID = "simbuild";

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final RegistryObject<Item> WAND = ITEMS.register("architect_wand",
            () -> new WandItem(new Item.Properties().stacksTo(1)));

    @SuppressWarnings("removal")
    public SimBuild() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        com.simbuild.world.RealWorld.init(bus);
        bus.addListener(this::commonSetup);
        bus.addListener(this::addToTabs);
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> Builder.forget(e.getEntity().getUUID()));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> com.simbuild.net.Imports.forget(e.getEntity().getUUID()));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) {
                com.simbuild.blueprint.BlueprintStore.syncTo(sp);
                com.simbuild.net.Imports.syncTo(sp);
            }
        });
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        Network.register();
    }

    private void addToTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(WAND);
        }
    }
}

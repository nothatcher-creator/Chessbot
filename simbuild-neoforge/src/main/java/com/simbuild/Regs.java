package com.simbuild;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;

/** The registries that 1.21 needs for saving and loading block data, wherever we are. */
public final class Regs {
    private Regs() {}

    private static HolderLookup.Provider fallback;

    public static HolderLookup.Provider get() {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) return server.registryAccess();
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
            HolderLookup.Provider p = ClientRegs.get();
            if (p != null) return p;
        }
        if (fallback == null) fallback = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        return fallback;
    }

    /** Kept apart so a dedicated server never loads client classes. */
    private static final class ClientRegs {
        static HolderLookup.Provider get() {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            return level == null ? null : level.registryAccess();
        }
    }
}

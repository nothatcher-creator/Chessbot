package com.simbuild.world;

import com.mojang.serialization.Codec;
import com.simbuild.SimBuild;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;

/** Registers the "Real Place" world type and loads the town's map when such a world starts. */
public final class RealWorld {
    private RealWorld() {}

    private static final Logger LOG = LoggerFactory.getLogger("SimBuild-Real");
    public static final DeferredRegister<Codec<? extends ChunkGenerator>> GENERATORS = DeferredRegister.create(Registries.CHUNK_GENERATOR, SimBuild.MODID);

    static {
        GENERATORS.register("real", () -> RealChunkGenerator.CODEC);
    }

    /** What the world is busy with right now (shown on the loading screen), or null. */
    public static volatile String status;
    private static volatile String problem;

    public static void init(IEventBus modBus) {
        GENERATORS.register(modBus);
        MinecraftForge.EVENT_BUS.addListener(RealWorld::aboutToStart);
        MinecraftForge.EVENT_BUS.addListener(RealWorld::started);
        MinecraftForge.EVENT_BUS.addListener(RealWorld::login);
    }

    private static RealChunkGenerator generator(MinecraftServer server) {
        LevelStem stem = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);
        return stem != null && stem.generator() instanceof RealChunkGenerator g ? g : null;
    }

    private static Path cache(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("simbuild_real");
    }

    private static void aboutToStart(ServerAboutToStartEvent e) {
        RealChunkGenerator g = generator(e.getServer());
        if (g == null) return;
        problem = null;
        if (!g.settings.location().isSet()) {
            problem = "No place was picked for this Real Place world - use the Customize button when creating the world.";
            LOG.warn(problem);
            return;
        }
        try {
            long t0 = System.currentTimeMillis();
            g.map = RealData.load(g.settings, cache(e.getServer()), msg -> {
                status = msg;
                LOG.info(msg);
            });
            LOG.info("{}: {} buildings, {} roads, {} water, {} railways in {}s", g.settings.location().place(), g.map.buildings,
                    g.map.roads, g.map.waters, g.map.rails, (System.currentTimeMillis() - t0) / 1000);
        } catch (Exception ex) {
            problem = "Couldn't load " + g.settings.location().place() + ": " + ex.getMessage()
                    + ". Check your internet connection and open the world again.";
            LOG.error("Real Place world failed to load", ex);
        } finally {
            status = null;
        }
    }

    private static void started(ServerStartedEvent e) {
        RealChunkGenerator g = generator(e.getServer());
        if (g == null || g.map == null) return;
        Path flag = cache(e.getServer()).resolve("spawn_set");
        if (Files.exists(flag)) return;
        int[] sp = g.map.findSpawn();
        ServerLevel level = e.getServer().overworld();
        level.setDefaultSpawnPos(new BlockPos(sp[0], sp[1], sp[2]), 0);
        try {
            Files.writeString(flag, sp[0] + " " + sp[1] + " " + sp[2]);
        } catch (Exception ignored) {
            // the spawn is set anyway
        }
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        RealChunkGenerator g = generator(p.server);
        if (g == null) return;
        if (problem != null) {
            p.sendSystemMessage(Component.literal(problem).withStyle(ChatFormatting.RED));
            return;
        }
        if (g.map == null) return;
        p.sendSystemMessage(Component.literal("Welcome to " + g.settings.location().place() + "! ")
                .withStyle(ChatFormatting.GOLD)
                .append(Component.literal(g.map.buildings + " buildings, " + g.map.roads + " roads. ").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("Map data © OpenStreetMap contributors").withStyle(ChatFormatting.GRAY)));
    }
}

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
        MinecraftForge.EVENT_BUS.addListener(RealWorld::tick);
    }

    // ------------------------------------------------------------------ catalog builds on real plots

    private static final java.util.Set<String> plotsDone = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static int tickCount;

    private static String plotKey(RealMap.Plot p) {
        return p.x() + "," + p.y() + "," + p.z();
    }

    /** Every second, place one waiting catalog build whose plot is loaded and has a player near it. */
    private static void tick(net.minecraftforge.event.TickEvent.ServerTickEvent e) {
        if (e.phase != net.minecraftforge.event.TickEvent.Phase.END || ++tickCount % 20 != 0) return;
        MinecraftServer server = e.getServer();
        RealChunkGenerator g = generator(server);
        if (g == null || g.map == null || g.map.plots.isEmpty()) return;
        ServerLevel level = server.overworld();
        if (level.players().isEmpty()) return;
        for (RealMap.Plot p : g.map.plots) {
            if (plotsDone.contains(plotKey(p))) continue;
            BlockPos at = new BlockPos(p.x(), p.y(), p.z());
            boolean near = false;
            for (ServerPlayer pl : level.players())
                if (Math.abs(pl.getX() - at.getX()) < 96 && Math.abs(pl.getZ() - at.getZ()) < 96) { near = true; break; }
            if (!near) continue;
            com.simbuild.furniture.Furniture f = com.simbuild.furniture.FurnitureCatalog.byId(p.id());
            if (f == null) { done(server, p); continue; }
            net.minecraft.core.Direction facing = net.minecraft.core.Direction.from2DDataValue(switch (p.facing()) {
                case 0 -> 2; case 1 -> 3; case 2 -> 0; default -> 1;
            });
            java.util.List<BlockPos> cells = f.cells(at, facing);
            boolean loaded = true;
            for (BlockPos c : cells) if (!level.hasChunkAt(c)) { loaded = false; break; }
            if (!loaded) continue;
            placePlot(level, f, at, facing);
            done(server, p);
            return; // one per second keeps it smooth
        }
    }

    private static void placePlot(ServerLevel level, com.simbuild.furniture.Furniture f, BlockPos at, net.minecraft.core.Direction facing) {
        com.simbuild.build.Edit e = new com.simbuild.build.Edit(level);
        e.maxBlocks = 400_000;
        com.simbuild.build.BuildSettings s = new com.simbuild.build.BuildSettings();
        String err;
        try {
            if (f instanceof com.simbuild.blueprint.BlueprintFurniture bp) err = bp.place(e, at, facing, false);
            else if (f.detailed()) {
                com.simbuild.api.SimBuildApi.DetailProvider d = com.simbuild.api.SimBuildApi.detail();
                if (d == null) return;
                net.minecraftforge.common.util.FakePlayer fake = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(level);
                fake.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                err = d.placeFurniture(fake, e, f, at, facing, new com.simbuild.api.SimBuildApi.Request(com.simbuild.build.Palette.Mode.FURNITURE,
                        at.below(), at.below(), net.minecraft.core.Direction.UP, facing, 0, f.id, s));
            } else err = ((com.simbuild.furniture.BlockFurniture) f).place(e, at, facing, s);
            if (err == null && !e.tooBig()) e.apply();
            else LOG.info("Skipped {} at {}: {}", f.id, at, err);
        } catch (RuntimeException ex) {
            LOG.warn("Couldn't place {} at {}", f.id, at, ex);
        }
    }

    private static void done(MinecraftServer server, RealMap.Plot p) {
        plotsDone.add(plotKey(p));
        try {
            Files.writeString(cache(server).resolve("plots_done.txt"), String.join("\n", plotsDone));
        } catch (Exception ex) {
            LOG.warn("Couldn't save placed plots", ex);
        }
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
            LOG.info("{}: {} buildings ({} as catalog builds), {} roads, {} water, {} railways in {}s", g.settings.location().place(), g.map.buildings,
                    g.map.plots.size(), g.map.roads, g.map.waters, g.map.rails, (System.currentTimeMillis() - t0) / 1000);
            plotsDone.clear();
            Path doneFile = cache(e.getServer()).resolve("plots_done.txt");
            if (Files.exists(doneFile))
                for (String line : Files.readAllLines(doneFile)) if (!line.isBlank()) plotsDone.add(line.trim());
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
        if (RealData.warning != null) p.sendSystemMessage(Component.literal(RealData.warning).withStyle(ChatFormatting.YELLOW));
        p.sendSystemMessage(Component.literal("Welcome to " + g.settings.location().place() + "! ")
                .withStyle(ChatFormatting.GOLD)
                .append(Component.literal(g.map.buildings + " buildings, " + g.map.roads + " roads. ").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("Map data © OpenStreetMap contributors").withStyle(ChatFormatting.GRAY)));
    }
}

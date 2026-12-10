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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;

/** Registers the "Real Place" world type and loads the town's map when such a world starts. */
public final class RealWorld {
    private RealWorld() {}

    private static final Logger LOG = LoggerFactory.getLogger("SimBuild-Real");
    public static final DeferredRegister<com.mojang.serialization.MapCodec<? extends ChunkGenerator>> GENERATORS = DeferredRegister.create(Registries.CHUNK_GENERATOR, SimBuild.MODID);

    static {
        GENERATORS.register("real", () -> RealChunkGenerator.CODEC);
    }

    /** What the world is busy with right now (shown on the loading screen), or null. */
    public static volatile String status;
    private static volatile String problem;

    public static void init(IEventBus modBus) {
        GENERATORS.register(modBus);
        NeoForge.EVENT_BUS.addListener(RealWorld::aboutToStart);
        NeoForge.EVENT_BUS.addListener(RealWorld::started);
        NeoForge.EVENT_BUS.addListener(RealWorld::login);
        NeoForge.EVENT_BUS.addListener(RealWorld::tick);
        NeoForge.EVENT_BUS.addListener(RealWorld::stopped);
    }

    private static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent e) {
        RealChunkGenerator g = generator(e.getServer());
        if (g != null && g.explore != null) {
            g.explore.shutdown();
            g.explore = null;
        }
    }

    /** Problems loading explored tiles, to pass on to players (from the download thread), at most one a minute. */
    private static final java.util.Queue<String> tileProblems = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static volatile long lastTileProblem;

    private static void tileProblem(String msg) {
        long now = System.currentTimeMillis();
        if (now - lastTileProblem < 60_000) return;
        lastTileProblem = now;
        tileProblems.add(msg);
    }

    // ------------------------------------------------------------------ catalog builds on real plots

    private static final java.util.Set<String> plotsDone = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static int tickCount;

    private static String plotKey(RealMap.Plot p) {
        return p.x() + "," + p.y() + "," + p.z();
    }

    /** Every second, place one waiting catalog build whose plot is loaded and has a player near it. */
    private static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        if (++tickCount % 20 != 0) return;
        MinecraftServer server = e.getServer();
        RealChunkGenerator g = generator(server);
        if (g == null || g.map == null) return;
        ServerLevel level = server.overworld();
        if (level.players().isEmpty()) return;
        RealExplore ex = g.explore;
        if (ex != null) {
            for (ServerPlayer pl : level.players()) ex.around(pl.getX(), pl.getZ());
            String bad = tileProblems.poll();
            if (bad != null) for (ServerPlayer pl : level.players())
                pl.displayClientMessage(Component.literal(bad).withStyle(ChatFormatting.YELLOW), false);
            String st = ex.status;
            if (st != null) for (ServerPlayer pl : level.players())
                if (!g.map.inside((int) pl.getX(), (int) pl.getZ()) || nearEdge(g.map, pl))
                    pl.displayClientMessage(Component.literal(st).withStyle(ChatFormatting.GRAY), true);
        }
        runJobs(server, level, g.map);
        if (jobsDirty && tickCount % 200 == 0) saveJobs(server);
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

    /** Is the player near unloaded map (so a "loading more map" note is worth showing)? */
    private static boolean nearEdge(RealMap m, ServerPlayer p) {
        int x = (int) p.getX(), z = (int) p.getZ();
        for (int dx = -192; dx <= 192; dx += 96)
            for (int dz = -192; dz <= 192; dz += 96) if (!m.inside(x + dx, z + dz)) return true;
        return false;
    }

    // ------------------------------------------------------------------ interiors, street signs and house numbers

    private static volatile boolean interiors, signs, jobsDirty;
    private static final java.util.Set<String> jobsDone = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static String jobKey(RealMap.Job j) {
        return j.kind() + ":" + j.x() + "," + j.y() + "," + j.z();
    }

    private static void runJobs(MinecraftServer server, ServerLevel level, RealMap map) {
        if (map.house != null) houseJob(level, map);
        if (!interiors && !signs) return;
        int budget = 6;
        for (RealMap.Job j : map.jobs) {
            if (j.kind() == RealMap.JOB_HOUSE) continue;
            boolean furnish = j.kind() == RealMap.JOB_FURNISH;
            if (furnish ? !interiors : !signs) continue;
            boolean near = false;
            for (ServerPlayer pl : level.players())
                if (Math.abs(pl.getX() - j.x()) < 80 && Math.abs(pl.getZ() - j.z()) < 80) { near = true; break; }
            if (!near) continue;
            if (!level.hasChunkAt(new BlockPos(j.x(), 0, j.z()))) continue;
            String k = jobKey(j);
            if (jobsDone.contains(k)) continue;
            try {
                if (furnish && !furnishJob(level, map, j)) continue;
                if (!furnish) signJob(level, j);
            } catch (RuntimeException ex) {
                LOG.warn("Couldn't place {} at {} {} {}", j.kind(), j.x(), j.y(), j.z(), ex);
            }
            jobsDone.add(k);
            jobsDirty = true;
            budget -= furnish ? 6 : 1;
            if (budget <= 0) return;
        }
    }

    /** The one-house world's building: placed once its ground is loaded and a player is close. */
    private static void houseJob(ServerLevel level, RealMap map) {
        RealMap.Job j = null;
        for (RealMap.Job k : map.jobs) if (k.kind() == RealMap.JOB_HOUSE) { j = k; break; }
        if (j == null || jobsDone.contains(jobKey(j))) return;
        HouseModel.Result h = map.house;
        int bx0 = Math.floorDiv(h.minX(), 16) - 1, bx1 = Math.floorDiv(h.maxX(), 16) + 1;
        int bz0 = Math.floorDiv(h.minZ(), 16) - 1, bz1 = Math.floorDiv(h.maxZ(), 16) + 1;
        boolean near = false;
        for (ServerPlayer pl : level.players())
            if (pl.getX() > bx0 - 96 && pl.getX() < bx1 + 96 && pl.getZ() > bz0 - 96 && pl.getZ() < bz1 + 96) { near = true; break; }
        if (!near) return;
        for (int x = bx0; x <= bx1; x += 8)
            for (int z = bz0; z <= bz1; z += 8) if (!level.hasChunkAt(new BlockPos(Math.min(x, bx1), 0, Math.min(z, bz1)))) return;
        if (!level.hasChunkAt(new BlockPos(bx1, 0, bz1))) return;
        jobsDone.add(jobKey(j));
        jobsDirty = true;
        long t0 = System.currentTimeMillis();
        String err = null;
        try {
            com.simbuild.build.Edit e = new com.simbuild.build.Edit(level);
            e.maxBlocks = 4_000_000;
            com.simbuild.api.SimBuildApi.DetailProvider d = com.simbuild.api.SimBuildApi.detail();
            if (d != null) {
                net.neoforged.neoforge.common.util.FakePlayer fake = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
                fake.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                err = d.placeTiles(fake, e, h.boxes());
            } else blocks(e, h.boxes());
            if (err == null) e.apply();
        } catch (RuntimeException ex) {
            LOG.warn("Couldn't build the house", ex);
            err = ex.getMessage();
        }
        LOG.info("Built the house from {} boxes in {} ms", h.boxes().size(), System.currentTimeMillis() - t0);
        String msg = err != null ? "Couldn't build the house: " + err
                : com.simbuild.api.SimBuildApi.hasDetail() ? "Your house is built in LittleTiles: " + map.houseNote + "."
                : "Your house is built in plain blocks (install the SimBuild LittleTiles addon for 1/16 detail): " + map.houseNote + ".";
        for (ServerPlayer pl : level.players())
            pl.displayClientMessage(Component.literal(msg).withStyle(err != null ? ChatFormatting.RED : ChatFormatting.GREEN), false);
    }

    /** Without LittleTiles: a block is filled with whatever fills most of it, when a good part of it is filled (thin walls count). Glass wins, so windows stay. */
    static void blocks(com.simbuild.build.Edit e, java.util.List<com.simbuild.api.SimBuildApi.TileBox> boxes) {
        java.util.Map<BlockPos, java.util.Map<net.minecraft.world.level.block.state.BlockState, Integer>> vol = new java.util.HashMap<>();
        for (com.simbuild.api.SimBuildApi.TileBox b : boxes)
            for (int x = Math.floorDiv(b.x0(), 16); x <= Math.floorDiv(b.x1() - 1, 16); x++)
                for (int y = Math.floorDiv(b.y0(), 16); y <= Math.floorDiv(b.y1() - 1, 16); y++)
                    for (int z = Math.floorDiv(b.z0(), 16); z <= Math.floorDiv(b.z1() - 1, 16); z++) {
                        int v = (Math.min(b.x1(), x * 16 + 16) - Math.max(b.x0(), x * 16)) * (Math.min(b.y1(), y * 16 + 16) - Math.max(b.y0(), y * 16))
                                * (Math.min(b.z1(), z * 16 + 16) - Math.max(b.z0(), z * 16));
                        vol.computeIfAbsent(new BlockPos(x, y, z), k -> new java.util.HashMap<>()).merge(HouseModel.plain(b), v, Integer::sum);
                    }
        for (var en : vol.entrySet()) {
            int total = 0, best = 0;
            net.minecraft.world.level.block.state.BlockState pick = null, glass = null;
            for (var v : en.getValue().entrySet()) {
                total += v.getValue();
                if (v.getValue() > best) { best = v.getValue(); pick = v.getKey(); }
                if (v.getValue() >= 192 && v.getKey().getBlock() instanceof net.minecraft.world.level.block.TransparentBlock) glass = v.getKey();
            }
            if (glass != null) pick = glass;
            if (total >= 480 && pick != null) e.set(en.getKey(), pick);
        }
    }

    private static void saveJobs(MinecraftServer server) {
        jobsDirty = false;
        try {
            Files.writeString(cache(server).resolve("jobs_done.txt"), String.join("\n", jobsDone));
        } catch (Exception ex) {
            LOG.warn("Couldn't save placed interiors", ex);
        }
    }

    /** Furniture for a real building's ground floor, if its insides are all loaded and still empty. */
    private static boolean furnishJob(ServerLevel level, RealMap map, RealMap.Job j) {
        java.util.Set<Long> cols = new java.util.HashSet<>();
        java.util.ArrayDeque<long[]> q = new java.util.ArrayDeque<>();
        q.add(new long[]{j.x(), j.z()});
        cols.add(BlockPos.asLong(j.x(), 0, j.z()));
        while (!q.isEmpty()) {
            long[] c = q.poll();
            for (int[] o : new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
                int x = (int) c[0] + o[0], z = (int) c[1] + o[1];
                long key = BlockPos.asLong(x, 0, z);
                if (cols.contains(key) || map.type(x, z) != RealMap.INSIDE) continue;
                if (cols.size() > 1200) return true;
                cols.add(key);
                q.add(new long[]{x, z});
            }
        }
        java.util.Set<BlockPos> inside = new java.util.HashSet<>();
        for (long key : cols) {
            int x = BlockPos.getX(key), z = BlockPos.getZ(key);
            if (!level.hasChunkAt(new BlockPos(x, 0, z))) return false;
            for (int y = j.y(); y < j.y() + 3; y++) {
                BlockPos p = new BlockPos(x, y, z);
                if (level.getBlockState(p).isAir()) inside.add(p);
            }
        }
        com.simbuild.build.Edit e = new com.simbuild.build.Edit(level);
        e.maxBlocks = 4000;
        com.simbuild.build.BuildSettings s = new com.simbuild.build.BuildSettings();
        long seed = j.id();
        s.furnWood = com.simbuild.build.Palette.FurnWood.values()[(int) Math.floorMod(seed, com.simbuild.build.Palette.FurnWood.values().length)];
        s.fabric = com.simbuild.build.Palette.Fabric.values()[(int) Math.floorMod(seed >> 3, com.simbuild.build.Palette.Fabric.values().length)];
        com.simbuild.build.Furnisher.Preset preset = com.simbuild.build.Furnisher.Preset.values()[j.a()];
        int passes = Math.max(1, Math.min(4, cols.size() / 90));
        for (int i = 0; i < passes; i++) com.simbuild.build.Furnisher.furnish(e, inside, j.y(), preset, s, seed + i);
        if (!e.tooBig()) e.apply();
        return true;
    }

    private static void signJob(ServerLevel level, RealMap.Job j) {
        BlockPos p = new BlockPos(j.x(), j.y(), j.z());
        net.minecraft.world.level.block.state.BlockState st;
        if (j.kind() == RealMap.JOB_NUMBER) {
            // on the wall over the door
            net.minecraft.core.Direction face = net.minecraft.core.Direction.from2DDataValue(switch (j.a()) {
                case 0 -> 2; case 1 -> 3; case 2 -> 0; default -> 1;
            });
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.relative(face.getOpposite())).isSolid()) return;
            st = net.minecraft.world.level.block.Blocks.SPRUCE_WALL_SIGN.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.WallSignBlock.FACING, face);
        } else {
            // on a post: find the ground (the map's height may be a block off where the land was smoothed)
            for (int i = 0; i < 4 && !level.getBlockState(p).isAir(); i++) p = p.above();
            for (int i = 0; i < 4 && level.getBlockState(p.below()).isAir(); i++) p = p.below();
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir() || !level.getBlockState(p.below()).isSolid()) return;
            level.setBlock(p, (j.kind() == RealMap.JOB_STREET_SIGN ? net.minecraft.world.level.block.Blocks.DARK_OAK_FENCE
                    : net.minecraft.world.level.block.Blocks.SPRUCE_FENCE).defaultBlockState(), 3);
            p = p.above();
            st = (j.kind() == RealMap.JOB_STREET_SIGN ? net.minecraft.world.level.block.Blocks.DARK_OAK_SIGN : net.minecraft.world.level.block.Blocks.SPRUCE_SIGN)
                    .defaultBlockState().setValue(net.minecraft.world.level.block.StandingSignBlock.ROTATION, j.a());
        }
        level.setBlock(p, st, 3);
        if (level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
            net.minecraft.world.level.block.entity.SignText text = new net.minecraft.world.level.block.entity.SignText();
            String[] lines = signLines(j.text(), j.kind() == RealMap.JOB_STREET_SIGN);
            for (int i = 0; i < lines.length && i < 4; i++)
                text = text.setMessage(i, Component.literal(lines[i]).withStyle(j.kind() == RealMap.JOB_STREET_SIGN ? ChatFormatting.WHITE : ChatFormatting.BLACK));
            if (j.kind() == RealMap.JOB_STREET_SIGN) text = text.setHasGlowingText(true).setColor(net.minecraft.world.item.DyeColor.WHITE);
            sign.setText(text, true);
            if (j.kind() == RealMap.JOB_STREET_SIGN) sign.setText(text, false);
            sign.setWaxed(true);
            sign.setChanged();
            level.sendBlockUpdated(p, st, st, 3);
        }
    }

    /** Wrap a name onto up to four sign lines (about 15 letters each), centred on the sign. */
    static String[] signLines(String s, boolean street) {
        if (!street) return new String[]{"", s.length() > 15 ? s.substring(0, 15) : s, "", ""};
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String w : s.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + w.length() > 15) { out.add(line.toString()); line.setLength(0); }
            if (line.length() > 0) line.append(' ');
            line.append(w.length() > 15 ? w.substring(0, 15) : w);
        }
        if (line.length() > 0) out.add(line.toString());
        while (out.size() > 4) out.remove(out.size() - 1);
        if (out.size() <= 2) out.add(0, "");
        while (out.size() < 4) out.add("");
        return out.toArray(new String[0]);
    }

    // ------------------------------------------------------------------ town map

    private static volatile com.simbuild.net.Network.MapPacket mapImage;
    private static volatile boolean mapBusy;

    /** Send the town map, drawing it the first time (off the main thread: it reads the whole town). */
    public static void sendMap(ServerPlayer player) {
        RealChunkGenerator g = generator(player.server);
        if (g == null || g.map == null) {
            player.displayClientMessage(Component.literal("The map is for Real Place worlds.").withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        boolean tp = canTeleport(player);
        com.simbuild.net.Network.MapPacket m = mapImage;
        if (m != null) {
            send(player, m, tp);
            return;
        }
        player.displayClientMessage(Component.literal("Drawing the map...").withStyle(ChatFormatting.GRAY), true);
        if (mapBusy) return;
        mapBusy = true;
        MinecraftServer server = player.server;
        java.util.UUID who = player.getUUID();
        java.util.concurrent.CompletableFuture.supplyAsync(() -> drawMap(g.map)).whenComplete((pkt, ex) -> server.execute(() -> {
            mapBusy = false;
            if (ex != null) { LOG.warn("Couldn't draw the map", ex); return; }
            mapImage = pkt;
            ServerPlayer pl = server.getPlayerList().getPlayer(who);
            if (pl != null) send(pl, pkt, canTeleport(pl));
        }));
    }

    private static void send(ServerPlayer p, com.simbuild.net.Network.MapPacket m, boolean tp) {
        com.simbuild.net.Network.CHANNEL.send(com.simbuild.net.Channel.Target.PLAYER.with(() -> p),
                new com.simbuild.net.Network.MapPacket(m.name(), m.x0(), m.z0(), m.scale(), m.w(), m.h(), m.pixels(), m.streets(), m.points(), tp));
    }

    private static boolean canTeleport(ServerPlayer p) {
        return p.isCreative() || p.isSpectator() || p.hasPermissions(2);
    }

    static com.simbuild.net.Network.MapPacket drawMap(RealMap m) {
        int[] bb = m.bounds();
        int mx0 = bb[0], mz0 = bb[1];
        int bw = bb[2] - bb[0] + 1, bh = bb[3] - bb[1] + 1;
        int scale = Math.max(1, (Math.max(bw, bh) + 767) / 768);
        int w = (bw + scale - 1) / scale, h = (bh + scale - 1) / scale;
        byte[] px = new byte[w * h];
        int[] count = new int[16];
        for (int pz = 0; pz < h; pz++)
            for (int pxi = 0; pxi < w; pxi++) {
                java.util.Arrays.fill(count, 0);
                for (int dz = 0; dz < scale; dz++)
                    for (int dx = 0; dx < scale; dx++) count[m.mapType(mx0 + pxi * scale + dx, mz0 + pz * scale + dz) & 15]++;
                int n = scale * scale;
                int roads = count[RealMap.ROAD] + count[RealMap.LINE];
                int built = count[RealMap.WALL] + count[RealMap.INSIDE] + count[RealMap.DOOR] + count[RealMap.PLOT];
                byte t;
                if (roads * 5 >= n && roads > 0) t = RealMap.ROAD;
                else if (built * 3 >= n && built > 0) t = count[RealMap.PLOT] > count[RealMap.INSIDE] ? RealMap.PLOT : RealMap.INSIDE;
                else if (count[RealMap.RAIL] * 6 >= n && count[RealMap.RAIL] > 0) t = RealMap.RAIL;
                else if ((count[RealMap.PATH] + count[RealMap.SIDEWALK]) * 4 >= n && count[RealMap.PATH] + count[RealMap.SIDEWALK] > 0)
                    t = count[RealMap.PATH] > count[RealMap.SIDEWALK] ? RealMap.PATH : RealMap.SIDEWALK;
                else {
                    int best = 0;
                    for (int i = 1; i < 16; i++) if (count[i] > count[best]) best = i;
                    t = (byte) best;
                }
                px[pz * w + pxi] = t;
            }
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream gz = new java.util.zip.GZIPOutputStream(bytes)) {
            gz.write(px);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<RealMap.Street> streets = m.streets.size() > 2000 ? m.streets.subList(0, 2000) : m.streets;
        int[] pts = new int[streets.size() * 2];
        for (int i = 0; i < streets.size(); i++) {
            names.add(streets.get(i).name());
            pts[i * 2] = streets.get(i).x();
            pts[i * 2 + 1] = streets.get(i).z();
        }
        return new com.simbuild.net.Network.MapPacket(m.name, mx0, mz0, scale, w, h, bytes.toByteArray(), names, pts, false);
    }

    /** Teleport from the map: creative players (or ops) only, onto the ground at that spot. */
    public static void teleport(ServerPlayer player, int x, int z) {
        RealChunkGenerator g = generator(player.server);
        if (g == null || g.map == null) return;
        if (!canTeleport(player)) {
            player.displayClientMessage(Component.literal("Teleporting from the map needs creative mode.").withStyle(ChatFormatting.RED), true);
            return;
        }
        int[] bb = g.map.bounds();
        x = Math.max(bb[0] - 64, Math.min(bb[2] + 64, x));
        z = Math.max(bb[1] - 64, Math.min(bb[3] + 64, z));
        ServerLevel level = player.serverLevel();
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        player.teleportTo(level, x + 0.5, y + 0.1, z + 0.5, player.getYRot(), player.getXRot());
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
                net.neoforged.neoforge.common.util.FakePlayer fake = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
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
            // worlds made before 1.10 don't get interiors and signs added round their (maybe changed) buildings
            Path feat = cache(e.getServer()).resolve("features.txt");
            if (!Files.exists(feat)) {
                boolean old = Files.exists(cache(e.getServer()).resolve("osm.json"));
                Files.createDirectories(feat.getParent());
                Files.writeString(feat, old ? "" : "interiors signs");
            }
            String features = Files.readString(feat);
            interiors = features.contains("interiors");
            signs = features.contains("signs");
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
            jobsDone.clear();
            Path jobsFile = cache(e.getServer()).resolve("jobs_done.txt");
            if (Files.exists(jobsFile))
                for (String line : Files.readAllLines(jobsFile)) if (!line.isBlank()) jobsDone.add(line.trim());
            mapImage = null;
            if (g.explore != null) g.explore.shutdown();
            g.explore = g.settings.options().explore()
                    ? new RealExplore(g.settings, cache(e.getServer()), g.map, () -> mapImage = null, RealWorld::tileProblem) : null;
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
                .append(Component.literal(g.map.houseNote != null ? g.map.houseNote + ". "
                        : g.map.buildings + " buildings, " + g.map.roads + " roads. ").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("Map data © OpenStreetMap contributors" + (g.settings.options().landCover()
                        ? "; land cover © ESA WorldCover (CC BY 4.0)" : "")).withStyle(ChatFormatting.GRAY)));
    }
}

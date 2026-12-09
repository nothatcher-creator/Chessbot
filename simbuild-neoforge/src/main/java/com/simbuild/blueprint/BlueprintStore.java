package com.simbuild.blueprint;

import com.simbuild.build.Builder;
import com.simbuild.net.Network;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import com.simbuild.net.Channel.Target;

import java.util.*;

/** Saved builds for this world, stored with the world save and shared by everyone on the server. */
public class BlueprintStore extends SavedData {
    public static final String PREFIX = "bp:";
    private static final int MAX_BLUEPRINTS = 300;

    private final Map<String, BlueprintFurniture> byId = new LinkedHashMap<>();
    private final MinecraftServer server;

    private BlueprintStore(MinecraftServer server) {
        this.server = server;
    }

    public static BlueprintStore get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(
                () -> new BlueprintStore(server), (tag, reg) -> load(server, tag), null), "simbuild_blueprints");
    }

    private static BlueprintStore load(MinecraftServer server, CompoundTag tag) {
        BlueprintStore s = new BlueprintStore(server);
        for (Tag t : tag.getList("blueprints", Tag.TAG_COMPOUND)) {
            Blueprint bp = Blueprint.load((CompoundTag) t, Blueprint.blockLookup());
            if (!bp.entries.isEmpty()) s.byId.put(PREFIX + bp.id, new BlueprintFurniture(bp));
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (BlueprintFurniture f : byId.values()) list.add(f.blueprint.save(true));
        tag.put("blueprints", list);
        return tag;
    }

    public BlueprintFurniture find(String id) {
        return byId.get(id);
    }

    public Collection<BlueprintFurniture> all() {
        return byId.values();
    }

    // ------------------------------------------------------------ actions from players

    public static void save(ServerPlayer player, BlockPos a, BlockPos b, String rawName) {
        if (!Builder.checkPlayer(player, a, b)) return;
        BlueprintStore store = get(player.server);
        if (store.byId.size() >= MAX_BLUEPRINTS) {
            Builder.fail(player, "This world already has " + MAX_BLUEPRINTS + " saved builds. Delete some first.");
            return;
        }
        String name = rawName.strip();
        if (name.isEmpty()) name = "My Build " + (store.byId.size() + 1);
        if (name.length() > 32) name = name.substring(0, 32);
        String id = UUID.randomUUID().toString().substring(0, 8);
        String[] err = new String[1];
        Blueprint bp = Blueprint.capture(player.serverLevel(), a, b, player.getDirection(), id, name, player.getGameProfile().getName(), err);
        if (bp == null) {
            Builder.fail(player, err[0]);
            return;
        }
        store.byId.put(PREFIX + id, new BlueprintFurniture(bp));
        store.setDirty();
        Network.CHANNEL.send(Target.ALL.noArg(), Network.BlueprintPacket.add(bp));
        player.displayClientMessage(Component.literal("Saved \"" + name + "\" to My Builds (" + bp.entries.size() + " blocks)")
                .withStyle(ChatFormatting.GREEN), true);
    }

    public static void delete(ServerPlayer player, String id) {
        BlueprintStore store = get(player.server);
        BlueprintFurniture f = store.byId.get(id);
        if (f == null) return;
        if (!f.blueprint.author.equals(player.getGameProfile().getName()) && !player.hasPermissions(2)) {
            Builder.fail(player, "Only " + f.blueprint.author + " or an operator can delete that.");
            return;
        }
        store.byId.remove(id);
        store.setDirty();
        Network.CHANNEL.send(Target.ALL.noArg(), Network.BlueprintPacket.remove(id));
        player.displayClientMessage(Component.literal("Deleted \"" + f.name + "\"").withStyle(ChatFormatting.YELLOW), true);
    }

    /** Send a saved build in full to the player, to turn into a share code. */
    public static void share(ServerPlayer player, String id) {
        BlueprintFurniture f = get(player.server).byId.get(id);
        if (f == null) {
            Builder.fail(player, "That saved build is gone.");
            return;
        }
        try {
            byte[] gz = ShareCode.pack(f.blueprint.save(true));
            if (gz.length > Network.ShareDataPacket.MAX) {
                Builder.fail(player, "That build is too big to share as a code.");
                return;
            }
            Network.CHANNEL.send(Target.PLAYER.with(() -> player), new Network.ShareDataPacket(f.name, gz));
        } catch (java.io.IOException e) {
            Builder.fail(player, "Couldn't make a share code: " + e.getMessage());
        }
    }

    /** Blocks only operators may bring in through a share code (they could carry commands or spawn anything). */
    private static boolean restricted(net.minecraft.world.level.block.state.BlockState st) {
        net.minecraft.world.level.block.Block b = st.getBlock();
        return b instanceof net.minecraft.world.level.block.CommandBlock || b instanceof net.minecraft.world.level.block.StructureBlock
                || b instanceof net.minecraft.world.level.block.JigsawBlock || b instanceof net.minecraft.world.level.block.SpawnerBlock;
    }

    /** Add a build from a share code to this world's saved builds. */
    public static void importShared(ServerPlayer player, String rawName, String code) {
        if (!player.isCreative()) return;
        BlueprintStore store = get(player.server);
        if (store.byId.size() >= MAX_BLUEPRINTS) {
            Builder.fail(player, "This world already has " + MAX_BLUEPRINTS + " saved builds. Delete some first.");
            return;
        }
        Blueprint in;
        try {
            in = Blueprint.load(ShareCode.decode(code), Blueprint.blockLookup());
        } catch (Exception e) {
            Builder.fail(player, "That share code didn't work: " + e.getMessage());
            return;
        }
        boolean op = player.hasPermissions(2);
        List<Blueprint.Entry> entries = new ArrayList<>();
        int dropped = 0;
        for (Blueprint.Entry e : in.entries) {
            if (e.r() >= Blueprint.MAX_SIZE || e.y() >= Blueprint.MAX_SIZE || e.f() >= Blueprint.MAX_SIZE) { dropped++; continue; }
            if (!op && restricted(e.state())) { dropped++; continue; }
            entries.add(e);
            if (entries.size() >= Blueprint.MAX_BLOCKS) break;
        }
        if (entries.isEmpty()) {
            Builder.fail(player, "That share code has no blocks in it.");
            return;
        }
        String name = rawName == null || rawName.isBlank() ? in.name : rawName.strip();
        if (name.isBlank()) name = "Shared build";
        if (name.length() > 32) name = name.substring(0, 32);
        String id = UUID.randomUUID().toString().substring(0, 8);
        String author = in.author.isBlank() ? player.getGameProfile().getName() : in.author;
        Blueprint bp = new Blueprint(id, name, author, entries);
        store.byId.put(PREFIX + id, new BlueprintFurniture(bp));
        store.setDirty();
        Network.CHANNEL.send(Target.ALL.noArg(), Network.BlueprintPacket.add(bp));
        player.displayClientMessage(Component.literal("Added \"" + name + "\" to My Builds (" + entries.size() + " blocks"
                + (dropped > 0 ? ", " + dropped + " left out" : "") + ")").withStyle(ChatFormatting.GREEN), false);
    }

    /** Send the whole list to someone who just joined. */
    public static void syncTo(ServerPlayer player) {
        Network.CHANNEL.send(Target.PLAYER.with(() -> player), Network.BlueprintPacket.clear());
        for (BlueprintFurniture f : get(player.server).all()) {
            Network.CHANNEL.send(Target.PLAYER.with(() -> player), Network.BlueprintPacket.add(f.blueprint));
        }
    }
}

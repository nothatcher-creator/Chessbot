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
    /** Whether this world's builds (from before the build library existed) have been copied into the owner's library. */
    private boolean exported;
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
        s.exported = tag.getBoolean("exported");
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
        tag.putBoolean("exported", exported);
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
        // no distance or size limit: big builds can be selected corner by corner
        if (!player.isCreative()) {
            Builder.fail(player, "SimBuild only works in Creative mode.");
            return;
        }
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
        broadcast(bp);
        toLibrary(player, bp);
        player.displayClientMessage(Component.literal("Saved \"" + name + "\" to My Builds (" + String.format("%,d", bp.entries.size())
                + " blocks). It's in your build library too, so you can place it in your other worlds.").withStyle(ChatFormatting.GREEN), false);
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
        // take it out of the deleter's build library too, or it would come back in their worlds
        Network.CHANNEL.send(Target.PLAYER.with(() -> player), new Network.ShareDataPacket(f.blueprint.id, Network.ShareDataPacket.FORGET, 0, 1, new byte[0]));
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
            for (Network.ShareDataPacket p : Network.ShareDataPacket.of(f.name, Network.ShareDataPacket.SHARE, gz))
                Network.CHANNEL.send(Target.PLAYER.with(() -> player), p);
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
        Blueprint in;
        try {
            in = Blueprint.load(ShareCode.decode(code), Blueprint.blockLookup());
        } catch (Exception e) {
            Builder.fail(player, "That share code didn't work: " + e.getMessage());
            return;
        }
        Blueprint bp = add(player.server, in, rawName, player.getGameProfile().getName(), player.hasPermissions(2), new int[1], player);
        if (bp != null) toLibrary(player, bp);
    }

    /**
     * Add a build to this world, keeping its id when that's free (so the same build is never added twice from the library).
     * @return the build added, or null (with a message to {@code player} if there is one).
     */
    private static Blueprint add(MinecraftServer server, Blueprint in, String rawName, String who, boolean op, int[] dropped, ServerPlayer player) {
        BlueprintStore store = get(server);
        if (store.byId.size() >= MAX_BLUEPRINTS) {
            if (player != null) Builder.fail(player, "This world already has " + MAX_BLUEPRINTS + " saved builds. Delete some first.");
            return null;
        }
        List<Blueprint.Entry> entries = new ArrayList<>();
        for (Blueprint.Entry e : in.entries) {
            if (!op && restricted(e.state())) { dropped[0]++; continue; }
            entries.add(e);
        }
        if (entries.isEmpty()) {
            if (player != null) Builder.fail(player, "That share code has no blocks in it.");
            return null;
        }
        String name = rawName == null || rawName.isBlank() ? in.name : rawName.strip();
        if (name.isBlank()) name = "Shared build";
        if (name.length() > 32) name = name.substring(0, 32);
        String id = in.id.matches("[A-Za-z0-9_-]{1,40}") && !store.byId.containsKey(PREFIX + in.id) ? in.id
                : UUID.randomUUID().toString().substring(0, 8);
        String author = in.author.isBlank() ? who : in.author;
        Blueprint bp = new Blueprint(id, name, author, entries, in.savedFacing);
        store.byId.put(PREFIX + id, new BlueprintFurniture(bp));
        store.setDirty();
        broadcast(bp);
        if (player != null)
            player.displayClientMessage(Component.literal("Added \"" + name + "\" to My Builds (" + String.format("%,d", entries.size()) + " blocks"
                    + (dropped[0] > 0 ? ", " + dropped[0] + " left out" : "") + ")").withStyle(ChatFormatting.GREEN), false);
        return bp;
    }

    private static void broadcast(Blueprint bp) {
        for (Network.BlueprintPacket p : Network.BlueprintPacket.add(bp)) Network.CHANNEL.send(Target.ALL.noArg(), p);
    }

    // ------------------------------------------------------------ the player's own build library (config/simbuild/builds)

    /** Send the player a full copy of a build for their own library, so it's there in all their worlds. */
    private static void toLibrary(ServerPlayer player, Blueprint bp) {
        try {
            byte[] gz = ShareCode.pack(bp.save(true));
            for (Network.ShareDataPacket p : Network.ShareDataPacket.of(bp.name, Network.ShareDataPacket.LIBRARY, gz))
                Network.CHANNEL.send(Target.PLAYER.with(() -> player), p);
        } catch (java.io.IOException e) {
            org.slf4j.LoggerFactory.getLogger("SimBuild").warn("Couldn't copy {} to the build library", bp.name, e);
        }
    }

    /**
     * Single player (and the host of a LAN world): every build in the player's library is added to this world,
     * and the first time, builds already saved in this world go into the library. Both live on this computer.
     */
    private static void syncLibrary(ServerPlayer player) {
        if (!player.server.isSingleplayerOwner(player.getGameProfile())) return;
        BlueprintStore store = get(player.server);
        if (!store.exported) {
            for (BlueprintFurniture f : store.all()) Library.write(f.blueprint);
            store.exported = true;
            store.setDirty();
        }
        int added = 0;
        for (java.nio.file.Path file : Library.files()) {
            String id = Library.idOf(file);
            if (id != null && store.byId.containsKey(PREFIX + id)) continue;
            try {
                Blueprint in = Blueprint.load(ShareCode.decode(java.nio.file.Files.readString(file)), Blueprint.blockLookup());
                if (store.byId.containsKey(PREFIX + in.id)) continue;
                if (add(player.server, in, null, player.getGameProfile().getName(), true, new int[1], null) != null) added++;
            } catch (Exception e) {
                org.slf4j.LoggerFactory.getLogger("SimBuild").warn("Couldn't read {} from the build library", file, e);
            }
        }
        if (added > 0)
            player.displayClientMessage(Component.literal("Added " + added + " build" + (added == 1 ? "" : "s")
                    + " from your build library to My Builds").withStyle(ChatFormatting.GREEN), false);
    }

    /** Send the whole list to someone who just joined. */
    public static void syncTo(ServerPlayer player) {
        syncLibrary(player);
        Network.CHANNEL.send(Target.PLAYER.with(() -> player), Network.BlueprintPacket.clear());
        for (BlueprintFurniture f : get(player.server).all())
            for (Network.BlueprintPacket p : Network.BlueprintPacket.add(f.blueprint))
                Network.CHANNEL.send(Target.PLAYER.with(() -> player), p);
    }
}

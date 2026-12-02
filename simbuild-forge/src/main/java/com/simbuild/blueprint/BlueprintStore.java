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
import net.minecraftforge.network.PacketDistributor;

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
        return server.overworld().getDataStorage().computeIfAbsent(
                tag -> load(server, tag), () -> new BlueprintStore(server), "simbuild_blueprints");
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
    public CompoundTag save(CompoundTag tag) {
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
        Network.CHANNEL.send(PacketDistributor.ALL.noArg(), Network.BlueprintPacket.add(bp));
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
        Network.CHANNEL.send(PacketDistributor.ALL.noArg(), Network.BlueprintPacket.remove(id));
        player.displayClientMessage(Component.literal("Deleted \"" + f.name + "\"").withStyle(ChatFormatting.YELLOW), true);
    }

    /** Send the whole list to someone who just joined. */
    public static void syncTo(ServerPlayer player) {
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), Network.BlueprintPacket.clear());
        for (BlueprintFurniture f : get(player.server).all()) {
            Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), Network.BlueprintPacket.add(f.blueprint));
        }
    }
}

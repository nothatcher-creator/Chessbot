package com.simbuild.net;

import com.simbuild.SimBuild;
import com.simbuild.api.SimBuildApi;
import com.simbuild.blueprint.Blueprint;
import com.simbuild.blueprint.BlueprintStore;
import com.simbuild.build.Modify;
import net.minecraft.nbt.CompoundTag;
import com.simbuild.build.BuildSettings;
import com.simbuild.build.Builder;
import com.simbuild.build.Palette;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Network {
    private Network() {}

    private static final String PROTOCOL = "9";
    public static final Channel CHANNEL = new Channel();

    public static void registerPayloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) {
        register();
        CHANNEL.registerPayloads(e, PROTOCOL);
    }

    public static void register() {
        CHANNEL.register(0, BuildPacket.class, BuildPacket::encode, BuildPacket::new, BuildPacket::handle);
        CHANNEL.register(1, UndoPacket.class, UndoPacket::encode, UndoPacket::new, UndoPacket::handle);
        CHANNEL.register(2, SavePacket.class, SavePacket::encode, SavePacket::new, SavePacket::handle);
        CHANNEL.register(3, DeletePacket.class, DeletePacket::encode, DeletePacket::new, DeletePacket::handle);
        CHANNEL.register(4, EditPacket.class, EditPacket::encode, EditPacket::new, EditPacket::handle);
        CHANNEL.register(6, RedoPacket.class, RedoPacket::encode, RedoPacket::new, RedoPacket::handle);
        CHANNEL.register(7, MovePacket.class, MovePacket::encode, MovePacket::new, MovePacket::handle);
        CHANNEL.register(9, ImportPacket.class, ImportPacket::encode, ImportPacket::new, ImportPacket::handle);
        CHANNEL.register(8, DrawingPacket.class, DrawingPacket::encode, DrawingPacket::new, DrawingPacket::handle);
        CHANNEL.register(10, MoveWallPacket.class, MoveWallPacket::encode, MoveWallPacket::new, MoveWallPacket::handle);
        CHANNEL.register(11, SharePacket.class, SharePacket::encode, SharePacket::new, SharePacket::handle);
        CHANNEL.register(12, ShareDataPacket.class, ShareDataPacket::encode, ShareDataPacket::new, ShareDataPacket::handle);
        CHANNEL.register(13, MapRequestPacket.class, MapRequestPacket::encode, MapRequestPacket::new, MapRequestPacket::handle);
        CHANNEL.register(14, MapPacket.class, MapPacket::encode, MapPacket::new, MapPacket::handle);
        CHANNEL.register(15, TeleportPacket.class, TeleportPacket::encode, TeleportPacket::new, TeleportPacket::handle);
        CHANNEL.register(16, ImportedPacket.class, ImportedPacket::encode, ImportedPacket::new, ImportedPacket::handle);
        CHANNEL.register(5, BlueprintPacket.class, BlueprintPacket::encode, BlueprintPacket::new, BlueprintPacket::handle);
    }

    /** Client -> server: "build this". */
    public record BuildPacket(int mode, BlockPos a, BlockPos b, Direction side, Direction facing, int sub, String extra, int[] settings) {
        public BuildPacket(FriendlyByteBuf buf) {
            this(buf.readVarInt(), buf.readBlockPos(), buf.readBlockPos(), buf.readEnum(Direction.class), buf.readEnum(Direction.class),
                    buf.readVarInt(), buf.readUtf(256), buf.readVarIntArray(128));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(mode);
            buf.writeBlockPos(a);
            buf.writeBlockPos(b);
            buf.writeEnum(side);
            buf.writeEnum(facing);
            buf.writeVarInt(sub);
            buf.writeUtf(extra, 256);
            buf.writeVarIntArray(settings);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) {
                BuildSettings s = BuildSettings.fromArray(settings);
                Builder.handle(player, new SimBuildApi.Request(Palette.get(Palette.Mode.values(), mode), a, b, side, facing,
                        Math.max(0, Math.min(16, sub)), extra, s));
            }
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: undo my last build. */
    public record UndoPacket() {
        public UndoPacket(FriendlyByteBuf buf) {
            this();
        }

        public void encode(FriendlyByteBuf buf) {}

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) Builder.undo(player);
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: save the blocks between a and b to the catalog. */
    public record SavePacket(BlockPos a, BlockPos b, String name) {
        public SavePacket(FriendlyByteBuf buf) {
            this(buf.readBlockPos(), buf.readBlockPos(), buf.readUtf(256));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeBlockPos(a);
            buf.writeBlockPos(b);
            buf.writeUtf(name, 256);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) BlueprintStore.save(player, a, b, name);
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: delete a saved build. */
    public record DeletePacket(String id) {
        public DeletePacket(FriendlyByteBuf buf) {
            this(buf.readUtf(256));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeUtf(id, 256);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null && player.isCreative()) BlueprintStore.delete(player, id);
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: "give me a share code for this saved build". */
    public record SharePacket(String id) {
        public SharePacket(FriendlyByteBuf buf) {
            this(buf.readUtf(256));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeUtf(id, 256);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) BlueprintStore.share(player, id);
            ctx.get().setPacketHandled(true);
        }
    }

    /** Server -> client: a saved build in full (block entities too), gzipped, to turn into a share code. */
    /**
     * Server -> client: a saved build in full, in pieces. {@code kind} SHARE makes a share code for the clipboard;
     * LIBRARY keeps a copy in the player's own build library so they can use it in their other worlds.
     */
    public record ShareDataPacket(String name, int kind, int part, int parts, byte[] data) {
        public static final int SHARE = 0, LIBRARY = 1, FORGET = 2;

        public static List<ShareDataPacket> of(String name, int kind, byte[] gz) {
            int size = BlueprintPacket.PART, parts = Math.max(1, (gz.length + size - 1) / size);
            List<ShareDataPacket> out = new ArrayList<>(parts);
            for (int i = 0; i < parts; i++)
                out.add(new ShareDataPacket(name, kind, i, parts, Arrays.copyOfRange(gz, i * size, Math.min(gz.length, (i + 1) * size))));
            return out;
        }

        public ShareDataPacket(FriendlyByteBuf buf) {
            this(buf.readUtf(256), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(BlueprintPacket.PART + 16));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeUtf(name, 256);
            buf.writeVarInt(kind);
            buf.writeVarInt(part);
            buf.writeVarInt(parts);
            buf.writeByteArray(data);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ctx.get().enqueueWork(() -> { if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) com.simbuild.client.ClientPackets.share(this); });
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: "show me the town map". */
    public record MapRequestPacket() {
        public MapRequestPacket(FriendlyByteBuf buf) {
            this();
        }

        public void encode(FriendlyByteBuf buf) {}

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) com.simbuild.world.RealWorld.sendMap(player);
            ctx.get().setPacketHandled(true);
        }
    }

    /**
     * Server -> client: the town map. {@code pixels} is a gzipped w x h grid of map cell types, each pixel
     * {@code scale} blocks across, starting at (x0, z0). Streets are names with a point on each.
     */
    public record MapPacket(String name, int x0, int z0, int scale, int w, int h, byte[] pixels, java.util.List<String> streets,
                            int[] points, boolean canTeleport) {
        public MapPacket(FriendlyByteBuf buf) {
            this(buf.readUtf(256), buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readByteArray(4_000_000), buf.readList(b -> b.readUtf(256)), buf.readVarIntArray(20_000), buf.readBoolean());
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeUtf(name, 256);
            buf.writeInt(x0);
            buf.writeInt(z0);
            buf.writeVarInt(scale);
            buf.writeVarInt(w);
            buf.writeVarInt(h);
            buf.writeByteArray(pixels);
            buf.writeCollection(streets, (b, s) -> b.writeUtf(s, 256));
            buf.writeVarIntArray(points);
            buf.writeBoolean(canTeleport);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ctx.get().enqueueWork(() -> { if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) com.simbuild.client.ClientPackets.map(this); });
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: take me to this spot on the town map. */
    public record TeleportPacket(int x, int z) {
        public TeleportPacket(FriendlyByteBuf buf) {
            this(buf.readInt(), buf.readInt());
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeInt(x);
            buf.writeInt(z);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) com.simbuild.world.RealWorld.teleport(player, x, z);
            ctx.get().setPacketHandled(true);
        }
    }

    /** Server -> client: a creation someone imported, so everyone on the server can place it (part {@code part} of {@code parts}). */
    public record ImportedPacket(String id, String name, String category, int part, int parts, byte[] data) {
        public ImportedPacket(FriendlyByteBuf buf) {
            this(buf.readUtf(256), buf.readUtf(256), buf.readUtf(64), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(1_000_000));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeUtf(id, 256);
            buf.writeUtf(name, 256);
            buf.writeUtf(category, 64);
            buf.writeVarInt(part);
            buf.writeVarInt(parts);
            buf.writeByteArray(data);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ctx.get().enqueueWork(() -> { if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) com.simbuild.client.ClientPackets.imported(this); });
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: modify something that's already built. */
    public record EditPacket(int action, BlockPos pos, Direction side, int[] settings) {
        public EditPacket(FriendlyByteBuf buf) {
            this(buf.readVarInt(), buf.readBlockPos(), buf.readEnum(Direction.class), buf.readVarIntArray(128));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(action);
            buf.writeBlockPos(pos);
            buf.writeEnum(side);
            buf.writeVarIntArray(settings);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) Modify.handle(player, Palette.get(Modify.Action.values(), action), pos, side, BuildSettings.fromArray(settings));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Server -> client: saved builds list changes. */
    public record BlueprintPacket(int op, String id, int part, int parts, byte[] data) {
        public static final int CLEAR = 0, ADD = 1, REMOVE = 2;
        /** Pieces small enough for one packet, so builds of any size get through. */
        public static final int PART = 900_000;

        /** A saved build (gzipped NBT), split into as many packets as it needs. */
        public static List<BlueprintPacket> add(Blueprint bp) {
            byte[] gz;
            try {
                gz = com.simbuild.blueprint.ShareCode.pack(bp.save(false));
            } catch (java.io.IOException e) {
                return List.of();
            }
            int parts = Math.max(1, (gz.length + PART - 1) / PART);
            List<BlueprintPacket> out = new ArrayList<>(parts);
            for (int i = 0; i < parts; i++)
                out.add(new BlueprintPacket(ADD, bp.id, i, parts, Arrays.copyOfRange(gz, i * PART, Math.min(gz.length, (i + 1) * PART))));
            return out;
        }

        public static BlueprintPacket remove(String id) {
            return new BlueprintPacket(REMOVE, id, 0, 1, new byte[0]);
        }

        public static BlueprintPacket clear() {
            return new BlueprintPacket(CLEAR, "", 0, 1, new byte[0]);
        }

        public BlueprintPacket(FriendlyByteBuf buf) {
            this(buf.readVarInt(), buf.readUtf(256), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(PART + 16));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(op);
            buf.writeUtf(id, 256);
            buf.writeVarInt(part);
            buf.writeVarInt(parts);
            buf.writeByteArray(data);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ctx.get().enqueueWork(() -> { if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) com.simbuild.client.ClientPackets.blueprint(this); });
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: redo the last undone build. */
    public record RedoPacket() {
        public RedoPacket(FriendlyByteBuf buf) {
            this();
        }

        public void encode(FriendlyByteBuf buf) {}

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) Builder.redo(player);
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: move a piece of furniture. */
    public record MovePacket(BlockPos src, BlockPos dest, int turns) {
        public MovePacket(FriendlyByteBuf buf) {
            this(buf.readBlockPos(), buf.readBlockPos(), buf.readVarInt());
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeBlockPos(src);
            buf.writeBlockPos(dest);
            buf.writeVarInt(turns);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) Modify.move(player, src, dest, Math.floorMod(turns, 4));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: push a room's wall out (amount > 0) or pull it in. */
    public record MoveWallPacket(BlockPos wall, Direction side, int amount) {
        public MoveWallPacket(FriendlyByteBuf buf) {
            this(buf.readBlockPos(), buf.readEnum(Direction.class), buf.readVarInt());
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeBlockPos(wall);
            buf.writeEnum(side);
            buf.writeVarInt(amount);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) com.simbuild.build.Rooms.moveWall(player, wall, side, amount);
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: build a floor plan read from a drawing. */
    public record DrawingPacket(BlockPos origin, Direction facing, int w, int h, byte[] grid, int[] settings) {
        public DrawingPacket(FriendlyByteBuf buf) {
            this(buf.readBlockPos(), buf.readEnum(Direction.class), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(30000), buf.readVarIntArray(128));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeBlockPos(origin);
            buf.writeEnum(facing);
            buf.writeVarInt(w);
            buf.writeVarInt(h);
            buf.writeByteArray(grid);
            buf.writeVarIntArray(settings);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null && Builder.checkPlayer(player, origin, origin)) {
                BuildSettings s = BuildSettings.fromArray(settings);
                com.simbuild.build.Edit e = new com.simbuild.build.Edit(player.serverLevel());
                e.maxBlocks = 200_000;
                String err = com.simbuild.build.ImagePlan.draw(e, grid, w, h, origin, facing, s);
                Builder.commit(player, e, err, "Drawing built", s.wall.block.defaultBlockState(), origin);
            }
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: one piece of a LittleTiles import (big imports are split into many pieces). */
    public record ImportPacket(String name, int index, int total, byte[] data) {
        public ImportPacket(FriendlyByteBuf buf) {
            this(buf.readUtf(256), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(Imports.CHUNK + 16));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeUtf(name, 256);
            buf.writeVarInt(index);
            buf.writeVarInt(total);
            buf.writeByteArray(data);
        }

        public void handle(Supplier<Channel.Ctx> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) Imports.receive(player, name, index, total, data);
            ctx.get().setPacketHandled(true);
        }

        /** Send a whole export, however big, as pieces. */
        public static void send(String name, String text) {
            byte[] all = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            int total = Math.max(1, (all.length + Imports.CHUNK - 1) / Imports.CHUNK);
            for (int i = 0; i < total; i++) {
                int from = i * Imports.CHUNK, to = Math.min(all.length, from + Imports.CHUNK);
                CHANNEL.sendToServer(new ImportPacket(name, i, total, java.util.Arrays.copyOfRange(all, from, to)));
            }
        }
    }
}

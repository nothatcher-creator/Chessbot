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
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

public final class Network {
    private Network() {}

    private static final String PROTOCOL = "8";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(SimBuild.MODID, "main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public static void register() {
        CHANNEL.messageBuilder(BuildPacket.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(BuildPacket::encode).decoder(BuildPacket::new).consumerMainThread(BuildPacket::handle).add();
        CHANNEL.messageBuilder(UndoPacket.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(UndoPacket::encode).decoder(UndoPacket::new).consumerMainThread(UndoPacket::handle).add();
        CHANNEL.messageBuilder(SavePacket.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SavePacket::encode).decoder(SavePacket::new).consumerMainThread(SavePacket::handle).add();
        CHANNEL.messageBuilder(DeletePacket.class, 3, NetworkDirection.PLAY_TO_SERVER)
                .encoder(DeletePacket::encode).decoder(DeletePacket::new).consumerMainThread(DeletePacket::handle).add();
        CHANNEL.messageBuilder(EditPacket.class, 4, NetworkDirection.PLAY_TO_SERVER)
                .encoder(EditPacket::encode).decoder(EditPacket::new).consumerMainThread(EditPacket::handle).add();
        CHANNEL.messageBuilder(RedoPacket.class, 6, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RedoPacket::encode).decoder(RedoPacket::new).consumerMainThread(RedoPacket::handle).add();
        CHANNEL.messageBuilder(MovePacket.class, 7, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MovePacket::encode).decoder(MovePacket::new).consumerMainThread(MovePacket::handle).add();
        CHANNEL.messageBuilder(ImportPacket.class, 9, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ImportPacket::encode).decoder(ImportPacket::new).consumerMainThread(ImportPacket::handle).add();
        CHANNEL.messageBuilder(DrawingPacket.class, 8, NetworkDirection.PLAY_TO_SERVER)
                .encoder(DrawingPacket::encode).decoder(DrawingPacket::new).consumerMainThread(DrawingPacket::handle).add();
        CHANNEL.messageBuilder(MoveWallPacket.class, 10, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MoveWallPacket::encode).decoder(MoveWallPacket::new).consumerMainThread(MoveWallPacket::handle).add();
        CHANNEL.messageBuilder(SharePacket.class, 11, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SharePacket::encode).decoder(SharePacket::new).consumerMainThread(SharePacket::handle).add();
        CHANNEL.messageBuilder(ShareDataPacket.class, 12, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ShareDataPacket::encode).decoder(ShareDataPacket::new).consumerMainThread(ShareDataPacket::handle).add();
        CHANNEL.messageBuilder(MapRequestPacket.class, 13, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MapRequestPacket::encode).decoder(MapRequestPacket::new).consumerMainThread(MapRequestPacket::handle).add();
        CHANNEL.messageBuilder(MapPacket.class, 14, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MapPacket::encode).decoder(MapPacket::new).consumerMainThread(MapPacket::handle).add();
        CHANNEL.messageBuilder(TeleportPacket.class, 15, NetworkDirection.PLAY_TO_SERVER)
                .encoder(TeleportPacket::encode).decoder(TeleportPacket::new).consumerMainThread(TeleportPacket::handle).add();
        CHANNEL.messageBuilder(ImportedPacket.class, 16, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ImportedPacket::encode).decoder(ImportedPacket::new).consumerMainThread(ImportedPacket::handle).add();
        CHANNEL.messageBuilder(BlueprintPacket.class, 5, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BlueprintPacket::encode).decoder(BlueprintPacket::new).consumerMainThread(BlueprintPacket::handle).add();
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) BlueprintStore.share(player, id);
            ctx.get().setPacketHandled(true);
        }
    }

    /** Server -> client: a saved build in full (block entities too), gzipped, to turn into a share code. */
    public record ShareDataPacket(String name, byte[] data) {
        public static final int MAX = 1_000_000;

        public ShareDataPacket(FriendlyByteBuf buf) {
            this(buf.readUtf(256), buf.readByteArray(MAX));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeUtf(name, 256);
            buf.writeByteArray(data);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.simbuild.client.ClientPackets.share(this)));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: "show me the town map". */
    public record MapRequestPacket() {
        public MapRequestPacket(FriendlyByteBuf buf) {
            this();
        }

        public void encode(FriendlyByteBuf buf) {}

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.simbuild.client.ClientPackets.map(this)));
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.simbuild.client.ClientPackets.imported(this)));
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) Modify.handle(player, Palette.get(Modify.Action.values(), action), pos, side, BuildSettings.fromArray(settings));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Server -> client: saved builds list changes. */
    public record BlueprintPacket(int op, String id, CompoundTag data) {
        public static final int CLEAR = 0, ADD = 1, REMOVE = 2;

        public static BlueprintPacket add(Blueprint bp) {
            return new BlueprintPacket(ADD, bp.id, bp.save(false));
        }

        public static BlueprintPacket remove(String id) {
            return new BlueprintPacket(REMOVE, id, new CompoundTag());
        }

        public static BlueprintPacket clear() {
            return new BlueprintPacket(CLEAR, "", new CompoundTag());
        }

        public BlueprintPacket(FriendlyByteBuf buf) {
            this(buf.readVarInt(), buf.readUtf(256), buf.readNbt());
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(op);
            buf.writeUtf(id, 256);
            buf.writeNbt(data);
        }

        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.simbuild.client.ClientPackets.blueprint(this)));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Client -> server: redo the last undone build. */
    public record RedoPacket() {
        public RedoPacket(FriendlyByteBuf buf) {
            this();
        }

        public void encode(FriendlyByteBuf buf) {}

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

        public void handle(Supplier<NetworkEvent.Context> ctx) {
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

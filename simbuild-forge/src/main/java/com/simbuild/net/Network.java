package com.simbuild.net;

import com.simbuild.SimBuild;
import com.simbuild.api.SimBuildApi;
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

    private static final String PROTOCOL = "2";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(SimBuild.MODID, "main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public static void register() {
        CHANNEL.messageBuilder(BuildPacket.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(BuildPacket::encode).decoder(BuildPacket::new).consumerMainThread(BuildPacket::handle).add();
        CHANNEL.messageBuilder(UndoPacket.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(UndoPacket::encode).decoder(UndoPacket::new).consumerMainThread(UndoPacket::handle).add();
    }

    /** Client -> server: "build this". */
    public record BuildPacket(int mode, BlockPos a, BlockPos b, Direction side, Direction facing, int sub, String extra, int[] settings) {
        public BuildPacket(FriendlyByteBuf buf) {
            this(buf.readVarInt(), buf.readBlockPos(), buf.readBlockPos(), buf.readEnum(Direction.class), buf.readEnum(Direction.class),
                    buf.readVarInt(), buf.readUtf(64), buf.readVarIntArray(64));
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(mode);
            buf.writeBlockPos(a);
            buf.writeBlockPos(b);
            buf.writeEnum(side);
            buf.writeEnum(facing);
            buf.writeVarInt(sub);
            buf.writeUtf(extra, 64);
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
}

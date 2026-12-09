package com.simbuild.net;

import com.simbuild.SimBuild;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * SimBuild's packets on NeoForge: every message travels inside one payload, tagged with its number,
 * so the message classes stay simple records with encode / decode / handle.
 */
public final class Channel {
    /** What a handler gets: who sent it (null on the client). Handlers already run on the main thread. */
    public static final class Ctx {
        private final ServerPlayer sender;

        Ctx(ServerPlayer sender) {
            this.sender = sender;
        }

        public ServerPlayer getSender() {
            return sender;
        }

        public void enqueueWork(Runnable r) {
            r.run();
        }

        public void setPacketHandled(boolean handled) {}
    }

    private record Kind<T>(int id, Class<T> type, BiConsumer<T, FriendlyByteBuf> encode, Function<FriendlyByteBuf, T> decode,
                           BiConsumer<T, Supplier<Ctx>> handle) {}

    private final Map<Integer, Kind<?>> byId = new HashMap<>();
    private final Map<Class<?>, Kind<?>> byType = new HashMap<>();
    private final List<Kind<?>> kinds = new ArrayList<>();

    record Wrapped(Object message) implements CustomPacketPayload {
        static final Type<Wrapped> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SimBuild.MODID, "main"));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public <T> void register(int id, Class<T> type, BiConsumer<T, FriendlyByteBuf> encode, Function<FriendlyByteBuf, T> decode,
                             BiConsumer<T, Supplier<Ctx>> handle) {
        Kind<T> k = new Kind<>(id, type, encode, decode, handle);
        byId.put(id, k);
        byType.put(type, k);
        kinds.add(k);
    }

    @SuppressWarnings("unchecked")
    private <T> void write(RegistryFriendlyByteBuf buf, Wrapped w) {
        Kind<T> k = (Kind<T>) byType.get(w.message().getClass());
        buf.writeVarInt(k.id());
        k.encode().accept((T) w.message(), buf);
    }

    private Wrapped read(RegistryFriendlyByteBuf buf) {
        Kind<?> k = byId.get(buf.readVarInt());
        if (k == null) throw new IllegalArgumentException("Unknown SimBuild packet");
        return new Wrapped(k.decode().apply(buf));
    }

    @SuppressWarnings("unchecked")
    private <T> void handle(Wrapped w, IPayloadContext ctx) {
        Kind<T> k = (Kind<T>) byType.get(w.message().getClass());
        Ctx c = new Ctx(ctx.player() instanceof ServerPlayer sp ? sp : null);
        k.handle().accept((T) w.message(), () -> c);
    }

    /** Hook up to NeoForge (on the mod event bus). */
    public void registerPayloads(RegisterPayloadHandlersEvent event, String protocol) {
        PayloadRegistrar r = event.registrar(SimBuild.MODID).versioned(protocol);
        StreamCodec<RegistryFriendlyByteBuf, Wrapped> codec = StreamCodec.of(this::write, this::read);
        r.playBidirectional(Wrapped.TYPE, codec, this::handle);
    }

    public void sendToServer(Object message) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new Wrapped(message));
    }

    public void send(Target target, Object message) {
        target.send.accept(new Wrapped(message));
    }

    /** Who to send to, Forge-style: {@code Target.PLAYER.with(() -> p)} or {@code Target.ALL.noArg()}. */
    public static final class Target {
        final Consumer<CustomPacketPayload> send;

        private Target(Consumer<CustomPacketPayload> send) {
            this.send = send;
        }

        public static final class Player {
            public Target with(Supplier<ServerPlayer> p) {
                return new Target(m -> net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p.get(), m));
            }
        }

        public static final class All {
            public Target noArg() {
                return new Target(m -> net.neoforged.neoforge.network.PacketDistributor.sendToAllPlayers(m));
            }
        }

        public static final Player PLAYER = new Player();
        public static final All ALL = new All();
    }
}

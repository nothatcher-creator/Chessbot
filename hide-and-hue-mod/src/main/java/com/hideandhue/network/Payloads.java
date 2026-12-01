package com.hideandhue.network;

import com.hideandhue.HideAndHue;
import com.hideandhue.paint.DummyData;
import com.hideandhue.paint.PartPaint;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

public final class Payloads {
    private Payloads() {}

    /** Client → server: paint the parts in {@code mask}. */
    public record Paint(int mask, PartPaint paint) implements CustomPayload {
        public static final Id<Paint> ID = new Id<>(HideAndHue.id("paint"));
        public static final PacketCodec<RegistryByteBuf, Paint> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, Paint::mask, PartPaint.PACKET_CODEC, Paint::paint, Paint::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    /** Client → server: which parts the brush should paint. */
    public record Select(int mask) implements CustomPayload {
        public static final Id<Select> ID = new Id<>(HideAndHue.id("select"));
        public static final PacketCodec<RegistryByteBuf, Select> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, Select::mask, Select::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    /** Client → server: change pose. */
    public record SetPose(int pose) implements CustomPayload {
        public static final Id<SetPose> ID = new Id<>(HideAndHue.id("pose"));
        public static final PacketCodec<RegistryByteBuf, SetPose> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, SetPose::pose, SetPose::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    /** Server → client: a player's figure state. */
    public record Sync(int entityId, DummyData data) implements CustomPayload {
        public static final Id<Sync> ID = new Id<>(HideAndHue.id("sync"));
        public static final PacketCodec<RegistryByteBuf, Sync> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, Sync::entityId, DummyData.PACKET_CODEC, Sync::data, Sync::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }
}

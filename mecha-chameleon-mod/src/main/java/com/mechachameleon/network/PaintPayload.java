package com.mechachameleon.network;

import com.mechachameleon.MechaChameleonMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Client → server: "paint me this colour". */
public record PaintPayload(int color, boolean autoCamo) implements CustomPayload {
    public static final Id<PaintPayload> ID = new Id<>(MechaChameleonMod.id("paint"));
    public static final PacketCodec<RegistryByteBuf, PaintPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.INTEGER, PaintPayload::color,
            PacketCodecs.BOOL, PaintPayload::autoCamo,
            PaintPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() { return ID; }
}

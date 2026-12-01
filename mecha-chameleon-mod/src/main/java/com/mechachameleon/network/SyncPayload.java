package com.mechachameleon.network;

import com.mechachameleon.MechaChameleonMod;
import com.mechachameleon.morph.ChameleonData;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** Server → client: a player's mecha state. */
public record SyncPayload(int entityId, ChameleonData data) implements CustomPayload {
    public static final Id<SyncPayload> ID = new Id<>(MechaChameleonMod.id("sync"));
    public static final PacketCodec<RegistryByteBuf, SyncPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, SyncPayload::entityId,
            ChameleonData.PACKET_CODEC, SyncPayload::data,
            SyncPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() { return ID; }
}

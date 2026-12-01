package com.mechachameleon.morph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;

/** Per-player mecha state: whether they're transformed, their paint colour, and auto-camo mode. */
public record ChameleonData(boolean morphed, int color, boolean autoCamo) {
    public static final int DEFAULT_PAINT = 0x3FBF6A;
    public static final ChameleonData DEFAULT = new ChameleonData(false, DEFAULT_PAINT, false);

    public static final Codec<ChameleonData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("morphed").forGetter(ChameleonData::morphed),
            Codec.INT.fieldOf("color").forGetter(ChameleonData::color),
            Codec.BOOL.fieldOf("auto_camo").forGetter(ChameleonData::autoCamo)
    ).apply(i, ChameleonData::new));

    public static final PacketCodec<RegistryByteBuf, ChameleonData> PACKET_CODEC = PacketCodec.tuple(
            PacketCodecs.BOOL, ChameleonData::morphed,
            PacketCodecs.INTEGER, ChameleonData::color,
            PacketCodecs.BOOL, ChameleonData::autoCamo,
            ChameleonData::new);

    public ChameleonData withMorphed(boolean value) { return new ChameleonData(value, color, autoCamo); }
    public ChameleonData withPaint(int rgb, boolean auto) { return new ChameleonData(morphed, rgb & 0xFFFFFF, auto); }
}

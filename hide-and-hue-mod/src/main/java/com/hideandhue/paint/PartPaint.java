package com.hideandhue.paint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.util.Identifier;

import java.util.Optional;

/** What one body part is painted with: a flat colour, or a block's texture (tinted like the block). */
public record PartPaint(int color, Optional<Identifier> block) {
    public static final PartPaint BLANK = new PartPaint(0xFFFFFF, Optional.empty());

    public static final Codec<PartPaint> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("color", 0xFFFFFF).forGetter(PartPaint::color),
            Identifier.CODEC.optionalFieldOf("block").forGetter(PartPaint::block)
    ).apply(i, PartPaint::new));

    public static final PacketCodec<ByteBuf, PartPaint> PACKET_CODEC = PacketCodec.tuple(
            PacketCodecs.INTEGER, PartPaint::color,
            PacketCodecs.optional(Identifier.PACKET_CODEC), PartPaint::block,
            PartPaint::new);

    public static PartPaint ofColor(int rgb) {
        return new PartPaint(rgb & 0xFFFFFF, Optional.empty());
    }

    public static PartPaint ofBlock(Identifier id) {
        return new PartPaint(0xFFFFFF, Optional.of(id));
    }
}

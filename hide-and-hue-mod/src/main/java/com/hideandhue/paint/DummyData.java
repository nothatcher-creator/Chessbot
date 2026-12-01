package com.hideandhue.paint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A player's figure state: whether they are a paintable figure, the paint on each of the
 * six body parts, their pose, and which parts the brush currently paints.
 */
public record DummyData(boolean active, List<PartPaint> parts, int pose, int selection) {
    public static final DummyData DEFAULT = new DummyData(false,
            Collections.nCopies(BodyPart.values().length, PartPaint.BLANK), 0, BodyPart.ALL_MASK);

    public static final Codec<DummyData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("active").forGetter(DummyData::active),
            PartPaint.CODEC.listOf().fieldOf("parts").forGetter(DummyData::parts),
            Codec.INT.fieldOf("pose").forGetter(DummyData::pose),
            Codec.INT.fieldOf("selection").forGetter(DummyData::selection)
    ).apply(i, DummyData::new));

    public static final PacketCodec<RegistryByteBuf, DummyData> PACKET_CODEC = PacketCodec.tuple(
            PacketCodecs.BOOL, DummyData::active,
            PartPaint.PACKET_CODEC.collect(PacketCodecs.toList()), DummyData::parts,
            PacketCodecs.VAR_INT, DummyData::pose,
            PacketCodecs.VAR_INT, DummyData::selection,
            DummyData::new);

    public PartPaint part(BodyPart part) {
        int i = part.ordinal();
        return i < parts.size() ? parts.get(i) : PartPaint.BLANK;
    }

    public Pose poseEnum() {
        return Pose.byIndex(pose);
    }

    public DummyData withActive(boolean value) {
        return new DummyData(value, parts, pose, selection);
    }

    public DummyData withPose(Pose value) {
        return new DummyData(active, parts, value.ordinal(), selection);
    }

    public DummyData withSelection(int mask) {
        return new DummyData(active, parts, pose, mask & BodyPart.ALL_MASK);
    }

    /** Applies {@code paint} to every part whose bit is set in {@code mask}. */
    public DummyData withPaint(int mask, PartPaint paint) {
        List<PartPaint> list = new ArrayList<>(BodyPart.values().length);
        for (BodyPart p : BodyPart.values()) {
            list.add((mask & p.bit()) != 0 ? paint : part(p));
        }
        return new DummyData(active, List.copyOf(list), pose, selection);
    }
}

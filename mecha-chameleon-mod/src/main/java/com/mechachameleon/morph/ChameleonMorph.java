package com.mechachameleon.morph;

import com.mechachameleon.MechaChameleonMod;
import com.mechachameleon.network.PaintPayload;
import com.mechachameleon.network.SyncPayload;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** Server-side logic for players transformed into a Mecha Chameleon. */
public final class ChameleonMorph {
    /** Player height 1.8 × 0.55 ≈ one block. */
    public static final double SCALE = 0.55;
    private static final Identifier SCALE_MODIFIER = MechaChameleonMod.id("chameleon_scale");

    @SuppressWarnings("UnstableApiUsage")
    public static final AttachmentType<ChameleonData> DATA = AttachmentRegistry.<ChameleonData>builder()
            .persistent(ChameleonData.CODEC)
            .copyOnDeath()
            .initializer(() -> ChameleonData.DEFAULT)
            .buildAndRegister(MechaChameleonMod.id("chameleon"));

    private ChameleonMorph() {}

    public static ChameleonData get(Entity entity) {
        return entity.getAttachedOrElse(DATA, ChameleonData.DEFAULT);
    }

    public static boolean isMorphed(Entity entity) {
        return get(entity).morphed();
    }

    public static void setMorphed(ServerPlayerEntity player, boolean morphed) {
        update(player, get(player).withMorphed(morphed));
    }

    private static void update(ServerPlayerEntity player, ChameleonData data) {
        player.setAttached(DATA, data);
        applyScale(player, data.morphed());
        sync(player);
    }

    private static void applyScale(ServerPlayerEntity player, boolean morphed) {
        EntityAttributeInstance scale = player.getAttributeInstance(EntityAttributes.GENERIC_SCALE);
        if (scale == null) return;
        scale.removeModifier(SCALE_MODIFIER);
        if (morphed) {
            scale.addPersistentModifier(new EntityAttributeModifier(SCALE_MODIFIER, SCALE - 1.0,
                    EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void sync(ServerPlayerEntity player) {
        SyncPayload payload = new SyncPayload(player.getId(), get(player));
        ServerPlayNetworking.send(player, payload);
        for (ServerPlayerEntity other : PlayerLookup.tracking(player)) {
            if (other != player) ServerPlayNetworking.send(other, payload);
        }
    }

    public static void init() {
        PayloadTypeRegistry.playC2S().register(PaintPayload.ID, PaintPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SyncPayload.ID, SyncPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(PaintPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            if (!isMorphed(player)) return;
            update(player, get(player).withPaint(payload.color(), payload.autoCamo()));
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            applyScale(handler.player, isMorphed(handler.player));
            sync(handler.player);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            applyScale(newPlayer, isMorphed(newPlayer));
            sync(newPlayer);
        });
        EntityTrackingEvents.START_TRACKING.register((tracked, viewer) -> {
            if (tracked instanceof ServerPlayerEntity p && p.hasAttached(DATA)) {
                ServerPlayNetworking.send(viewer, new SyncPayload(p.getId(), get(p)));
            }
        });
    }
}

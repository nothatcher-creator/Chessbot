package com.hideandhue.paint;

import com.hideandhue.HideAndHue;
import com.hideandhue.game.HideGame;
import com.hideandhue.network.Payloads;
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
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** Server-side state for players who are paintable figures. */
public final class DummyManager {
    /** Player height 1.8 × 0.58 ≈ one block. */
    public static final double SCALE = 0.58;
    private static final Identifier SCALE_MODIFIER = HideAndHue.id("figure_scale");

    @SuppressWarnings("UnstableApiUsage")
    public static final AttachmentType<DummyData> DATA = AttachmentRegistry.<DummyData>builder()
            .persistent(DummyData.CODEC)
            .copyOnDeath()
            .initializer(() -> DummyData.DEFAULT)
            .buildAndRegister(HideAndHue.id("figure"));

    private DummyManager() {}

    public static DummyData get(Entity entity) {
        return entity.getAttachedOrElse(DATA, DummyData.DEFAULT);
    }

    public static boolean isActive(Entity entity) {
        return get(entity).active();
    }

    public static void setActive(ServerPlayerEntity player, boolean active) {
        update(player, get(player).withActive(active));
    }

    public static void paint(ServerPlayerEntity player, int mask, PartPaint paint) {
        update(player, get(player).withPaint(mask, paint));
    }

    public static void update(ServerPlayerEntity player, DummyData data) {
        player.setAttached(DATA, data);
        applyScale(player, data.active());
        sync(player);
    }

    private static void applyScale(ServerPlayerEntity player, boolean active) {
        EntityAttributeInstance scale = player.getAttributeInstance(EntityAttributes.GENERIC_SCALE);
        if (scale == null) return;
        scale.removeModifier(SCALE_MODIFIER);
        if (active) {
            scale.addPersistentModifier(new EntityAttributeModifier(SCALE_MODIFIER, SCALE - 1.0,
                    EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void sync(ServerPlayerEntity player) {
        Payloads.Sync payload = new Payloads.Sync(player.getId(), get(player));
        ServerPlayNetworking.send(player, payload);
        for (ServerPlayerEntity other : PlayerLookup.tracking(player)) {
            if (other != player) ServerPlayNetworking.send(other, payload);
        }
    }

    public static void init() {
        PayloadTypeRegistry.playC2S().register(Payloads.Paint.ID, Payloads.Paint.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.Select.ID, Payloads.Select.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.SetPose.ID, Payloads.SetPose.CODEC);
        PayloadTypeRegistry.playS2C().register(Payloads.Sync.ID, Payloads.Sync.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(Payloads.Paint.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            if (!isActive(player) || !HideGame.canCustomize(player)) return;
            PartPaint paint = payload.paint();
            if (paint.block().isPresent() && !Registries.BLOCK.containsId(paint.block().get())) return;
            paint(player, payload.mask() & BodyPart.ALL_MASK, paint);
        });
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Select.ID, (payload, context) ->
                update(context.player(), get(context.player()).withSelection(payload.mask())));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.SetPose.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            if (!isActive(player) || !HideGame.canCustomize(player)) return;
            update(player, get(player).withPose(Pose.byIndex(payload.pose())));
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            applyScale(handler.player, isActive(handler.player));
            sync(handler.player);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            applyScale(newPlayer, isActive(newPlayer));
            sync(newPlayer);
        });
        EntityTrackingEvents.START_TRACKING.register((tracked, viewer) -> {
            if (tracked instanceof ServerPlayerEntity p && p.hasAttached(DATA)) {
                ServerPlayNetworking.send(viewer, new Payloads.Sync(p.getId(), get(p)));
            }
        });
    }
}

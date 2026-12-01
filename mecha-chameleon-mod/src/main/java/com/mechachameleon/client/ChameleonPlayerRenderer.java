package com.mechachameleon.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/** Draws a transformed player as a Mecha Chameleon instead of the usual player model. */
public final class ChameleonPlayerRenderer {
    private static MechaChameleonModel<PlayerEntity> model;

    private ChameleonPlayerRenderer() {}

    private static MechaChameleonModel<PlayerEntity> model() {
        if (model == null) {
            model = new MechaChameleonModel<>(MinecraftClient.getInstance().getEntityModelLoader()
                    .getModelPart(MechaChameleonClient.MODEL_LAYER));
        }
        return model;
    }

    public static void render(AbstractClientPlayerEntity player, float tickDelta, MatrixStack matrices,
                              VertexConsumerProvider vertexConsumers, int light) {
        MechaChameleonModel<PlayerEntity> m = model();
        float bodyYaw = MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw);
        float headYaw = MathHelper.lerpAngleDegrees(tickDelta, player.prevHeadYaw, player.headYaw) - bodyYaw;
        float pitch = MathHelper.lerp(tickDelta, player.prevPitch, player.getPitch());
        float limbSpeed = Math.min(1f, player.limbAnimator.getSpeed(tickDelta));
        float limbPos = player.limbAnimator.getPos(tickDelta);
        float age = player.age + tickDelta;

        float alpha = ChameleonClientState.alpha(player, tickDelta);
        if (player == MinecraftClient.getInstance().player) alpha = Math.max(alpha, 0.4f);

        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180f - bodyYaw));
        matrices.scale(-1f, -1f, 1f);
        matrices.translate(0f, -1.501f, 0f);

        m.animateModel(player, limbPos, limbSpeed, tickDelta);
        m.setAngles(player, limbPos, limbSpeed, age, MathHelper.wrapDegrees(headYaw), pitch);
        m.setTint(((int) (alpha * 255f) << 24) | ChameleonClientState.color(player, tickDelta));
        m.render(matrices, vertexConsumers.getBuffer(RenderLayer.getEntityTranslucent(MechaChameleonRenderer.TEXTURE)),
                light, LivingEntityRenderer.getOverlay(player, 0f), -1);

        float brightness = 0.25f + 0.75f * alpha;
        int c = (int) (0x30 * brightness) << 16 | (int) (0xFF * brightness) << 8 | (int) (0xE0 * brightness);
        MechaChameleonRenderer.renderGlow(m, matrices, vertexConsumers, 0xFF000000 | c);
        matrices.pop();
    }
}

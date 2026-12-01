package com.mechachameleon.mixin.client;

import com.mechachameleon.client.ChameleonPlayerRenderer;
import com.mechachameleon.morph.ChameleonMorph;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
    @Inject(method = "render(Lnet/minecraft/client/network/AbstractClientPlayerEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"), cancellable = true)
    private void mechachameleon$renderAsChameleon(AbstractClientPlayerEntity player, float yaw, float tickDelta,
                                                  MatrixStack matrices, VertexConsumerProvider vertexConsumers,
                                                  int light, CallbackInfo ci) {
        if (ChameleonMorph.isMorphed(player)) {
            ChameleonPlayerRenderer.render(player, tickDelta, matrices, vertexConsumers, light);
            ci.cancel();
        }
    }

    // Hide the human arm in first person while transformed.
    @Inject(method = "renderRightArm", at = @At("HEAD"), cancellable = true)
    private void mechachameleon$hideRightArm(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                                             AbstractClientPlayerEntity player, CallbackInfo ci) {
        if (ChameleonMorph.isMorphed(player)) ci.cancel();
    }

    @Inject(method = "renderLeftArm", at = @At("HEAD"), cancellable = true)
    private void mechachameleon$hideLeftArm(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                                            AbstractClientPlayerEntity player, CallbackInfo ci) {
        if (ChameleonMorph.isMorphed(player)) ci.cancel();
    }
}

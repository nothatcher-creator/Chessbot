package com.hideandhue.mixin.client;

import com.hideandhue.client.FigureRenderer;
import com.hideandhue.paint.DummyManager;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Players who are paintable figures are drawn as the figure instead (no name tag, no held items). */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
    @Inject(method = "render(Lnet/minecraft/client/network/AbstractClientPlayerEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"), cancellable = true)
    private void hideandhue$renderFigure(AbstractClientPlayerEntity player, float yaw, float tickDelta,
                                         MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                                         CallbackInfo ci) {
        if (DummyManager.isActive(player)) {
            FigureRenderer.render(player, tickDelta, matrices, vertexConsumers, light);
            ci.cancel();
        }
    }

    @Inject(method = "renderRightArm", at = @At("HEAD"), cancellable = true)
    private void hideandhue$hideRightArm(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                                         AbstractClientPlayerEntity player, CallbackInfo ci) {
        if (DummyManager.isActive(player)) ci.cancel();
    }

    @Inject(method = "renderLeftArm", at = @At("HEAD"), cancellable = true)
    private void hideandhue$hideLeftArm(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                                        AbstractClientPlayerEntity player, CallbackInfo ci) {
        if (DummyManager.isActive(player)) ci.cancel();
    }
}

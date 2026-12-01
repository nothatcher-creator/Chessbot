package com.mechachameleon.mixin;

import com.mechachameleon.morph.ChameleonMorph;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Transformed players can scale walls like the real thing. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "isClimbing", at = @At("HEAD"), cancellable = true)
    private void mechachameleon$wallClimb(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof PlayerEntity player && !player.isSpectator()
                && player.horizontalCollision && ChameleonMorph.isMorphed(player)) {
            cir.setReturnValue(true);
        }
    }
}

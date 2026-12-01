package com.mechachameleon.item;

import com.mechachameleon.morph.ChameleonMorph;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

import java.util.List;

/** Right-click to transform into (or out of) a one-block-tall Mecha Chameleon. */
public class ChassisItem extends Item {
    public ChassisItem(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user instanceof ServerPlayerEntity player && world instanceof ServerWorld serverWorld) {
            boolean morph = !ChameleonMorph.isMorphed(player);
            ChameleonMorph.setMorphed(player, morph);
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    morph ? SoundEvents.BLOCK_PISTON_CONTRACT : SoundEvents.BLOCK_PISTON_EXTEND,
                    SoundCategory.PLAYERS, 0.8f, morph ? 1.4f : 0.9f);
            world.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BLOCK_BEACON_POWER_SELECT, SoundCategory.PLAYERS, 0.5f, 1.6f);
            serverWorld.spawnParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 0.6, player.getZ(),
                    30, 0.4, 0.5, 0.4, 0.15);
            player.sendMessage(Text.translatable(morph ? "message.mechachameleon.morph_on" : "message.mechachameleon.morph_off")
                    .formatted(Formatting.AQUA), true);
        }
        user.getItemCooldownManager().set(this, 20);
        return TypedActionResult.success(stack, world.isClient());
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.mechachameleon.chameleon_chassis.tooltip").formatted(Formatting.DARK_AQUA));
    }
}

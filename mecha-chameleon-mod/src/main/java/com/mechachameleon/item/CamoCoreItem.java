package com.mechachameleon.item;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

import java.util.List;

/** Salvaged from a Mecha Chameleon: briefly bends light around the user. */
public class CamoCoreItem extends Item {
    private static final int CLOAK_TICKS = 20 * 20;
    private static final int COOLDOWN_TICKS = 20 * 45;

    public CamoCoreItem(Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        world.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 0.6f, 1.8f);
        if (!world.isClient) {
            user.addStatusEffect(new StatusEffectInstance(StatusEffects.INVISIBILITY, CLOAK_TICKS, 0, false, false, true));
            user.getItemCooldownManager().set(this, COOLDOWN_TICKS);
            stack.damage(1, user, LivingEntity.getSlotForHand(hand));
        }
        return TypedActionResult.success(stack, world.isClient());
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.mechachameleon.camo_core.tooltip").formatted(Formatting.DARK_AQUA));
    }
}

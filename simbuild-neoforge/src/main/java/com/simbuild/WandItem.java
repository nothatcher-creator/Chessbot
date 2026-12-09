package com.simbuild;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Architect's Wand. All building is driven client-side (click/drag + preview)
 * and sent to the server as packets, so the item itself only swallows the right-click.
 */
public class WandItem extends Item {
    public WandItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        return InteractionResult.CONSUME;
    }

    /** A bit of shimmer so it stands out in the hotbar. */
    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Build like the Sims:").withStyle(ChatFormatting.GOLD));
        tip.add(Component.literal(" Drag out rooms, click walls for roofs,").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal(" windows and doors, furnish, edit, save").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("B catalog \u00b7 Shift+scroll tools \u00b7 Z undo").withStyle(ChatFormatting.DARK_AQUA));
    }
}

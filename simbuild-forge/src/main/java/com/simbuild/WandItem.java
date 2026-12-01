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

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Right-click & drag: build rooms/walls/floors").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Right-click a wall: roof / window / door").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("B: catalog   V: mode   Z: undo").withStyle(ChatFormatting.DARK_AQUA));
    }
}

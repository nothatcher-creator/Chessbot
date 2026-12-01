package com.hideandhue.item;

import com.hideandhue.game.HideGame;
import com.hideandhue.paint.BodyPart;
import com.hideandhue.paint.DummyData;
import com.hideandhue.paint.DummyManager;
import com.hideandhue.paint.PartPaint;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

import java.util.List;

/**
 * Right-click a block to copy its texture onto your selected body parts; sneak-right-click to copy
 * just its colour. Right-click the air to open the paint screen.
 */
public class PaintBrushItem extends Item {
    /** Set by the client entrypoint; opens the paint screen. */
    public static Runnable openPaintScreen = () -> {};

    public PaintBrushItem(Settings settings) {
        super(settings);
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        PlayerEntity player = context.getPlayer();
        if (player == null || !DummyManager.isActive(player)) return ActionResult.PASS;
        World world = context.getWorld();
        if (world.isClient) return ActionResult.SUCCESS;
        ServerPlayerEntity sp = (ServerPlayerEntity) player;
        if (!HideGame.canCustomize(sp)) {
            sp.sendMessage(Text.translatable("item.hideandhue.paint_brush.locked").formatted(Formatting.RED), true);
            return ActionResult.FAIL;
        }
        BlockState state = world.getBlockState(context.getBlockPos());
        DummyData data = DummyManager.get(sp);
        PartPaint paint;
        Text what;
        if (player.isSneaking()) {
            int rgb = state.getMapColor(world, context.getBlockPos()).color;
            paint = PartPaint.ofColor(rgb);
            what = Text.literal(String.format("#%06X", rgb));
        } else {
            paint = PartPaint.ofBlock(Registries.BLOCK.getId(state.getBlock()));
            what = state.getBlock().getName();
        }
        DummyManager.paint(sp, data.selection(), paint);
        world.playSound(null, sp.getBlockPos(), SoundEvents.ITEM_DYE_USE, SoundCategory.PLAYERS, 1f, 1.1f);
        sp.sendMessage(Text.translatable("item.hideandhue.paint_brush.painted", partsText(data.selection()), what)
                .formatted(Formatting.AQUA), true);
        return ActionResult.CONSUME;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        if (world.isClient && DummyManager.isActive(user)) openPaintScreen.run();
        return TypedActionResult.success(user.getStackInHand(hand), world.isClient());
    }

    public static Text partsText(int mask) {
        if ((mask & BodyPart.ALL_MASK) == BodyPart.ALL_MASK) return Text.translatable("part.hideandhue.all");
        if (mask == 0) return Text.translatable("part.hideandhue.none");
        MutableText out = Text.empty();
        boolean first = true;
        for (BodyPart p : BodyPart.values()) {
            if ((mask & p.bit()) == 0) continue;
            if (!first) out.append(", ");
            out.append(Text.translatable(p.translationKey()));
            first = false;
        }
        return out;
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.hideandhue.paint_brush.tip1").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.hideandhue.paint_brush.tip2").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.hideandhue.paint_brush.tip3").formatted(Formatting.GRAY));
    }
}

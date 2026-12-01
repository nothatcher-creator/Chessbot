package com.hideandhue.client;

import com.hideandhue.item.PaintBrushItem;
import com.hideandhue.paint.DummyData;
import com.hideandhue.paint.DummyManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;

/** Small status card in the top-left while you are a paintable figure. */
public final class FigureHud {
    private FigureHud() {}

    public static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity player = mc.player;
        if (player == null || mc.options.hudHidden || mc.currentScreen != null || !DummyManager.isActive(player)) return;
        DummyData data = DummyManager.get(player);
        TextRenderer font = mc.textRenderer;

        Text pose = Text.translatable("hud.hideandhue.pose", Text.translatable(data.poseEnum().translationKey()));
        Text parts = Text.translatable("hud.hideandhue.brush", PaintBrushItem.partsText(data.selection()));
        Text keys = Text.translatable("hud.hideandhue.keys",
                HideAndHueClient.PAINT_KEY.getBoundKeyLocalizedText(), HideAndHueClient.POSE_KEY.getBoundKeyLocalizedText());
        int w = Math.max(font.getWidth(pose), Math.max(font.getWidth(parts), font.getWidth(keys))) + 26;
        int x = 6, y = 6, h = 38;

        ctx.fill(x, y, x + w, y + h, 0xC0F3EEE4);
        ctx.fill(x, y, x + 3, y + h, 0xFF2B2B2B);
        // Six tiny chips showing each part's paint colour (block-painted parts shown hatched)
        for (int i = 0; i < 6; i++) {
            var paint = data.parts().size() > i ? data.parts().get(i) : null;
            int cy = y + 4 + i * 5;
            int col = paint == null ? 0xFFFFFFFF : 0xFF000000 | paint.color();
            ctx.fill(x + 7, cy, x + 15, cy + 4, col);
            if (paint != null && paint.block().isPresent()) {
                ctx.fill(x + 7, cy, x + 11, cy + 2, 0xFF7F7F7F);
                ctx.fill(x + 11, cy + 2, x + 15, cy + 4, 0xFF7F7F7F);
            }
        }
        ctx.drawText(font, pose, x + 20, y + 4, 0x2B2B2B, false);
        ctx.drawText(font, parts, x + 20, y + 15, 0x2B6FA8, false);
        ctx.drawText(font, keys, x + 20, y + 26, 0x6B665C, false);
    }
}

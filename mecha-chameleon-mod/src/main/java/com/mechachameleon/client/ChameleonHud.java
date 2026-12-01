package com.mechachameleon.client;

import com.mechachameleon.morph.ChameleonData;
import com.mechachameleon.morph.ChameleonMorph;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;

/** Status panel shown in the top-left corner while transformed. */
public final class ChameleonHud {
    private static final int W = 132, H = 56;

    private ChameleonHud() {}

    public static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity player = mc.player;
        if (player == null || mc.options.hudHidden || !ChameleonMorph.isMorphed(player)) return;
        ChameleonData data = ChameleonMorph.get(player);
        TextRenderer font = mc.textRenderer;
        float tickDelta = tickCounter.getTickDelta(true);
        int hull = ChameleonClientState.color(player, tickDelta);

        int x = 6, y = 6;
        // Panel with a notched corner and a hull-coloured edge
        ctx.fill(x, y, x + W, y + H, 0xB00A1216);
        ctx.fill(x, y, x + W, y + 1, 0xFF000000 | hull);
        ctx.fill(x, y + H - 1, x + W, y + H, 0xFF000000 | hull);
        ctx.fill(x, y, x + 1, y + H, 0xFF000000 | hull);
        ctx.fill(x + W - 1, y, x + W, y + H, 0xFF000000 | hull);
        ctx.fill(x + W - 10, y + H - 1, x + W, y + H, 0x00000000);

        boolean blink = (player.age / 10) % 2 == 0;
        ctx.drawText(font, Text.translatable("hud.mechachameleon.title"), x + 5, y + 4, 0x30FFE0, false);
        ctx.fill(x + W - 9, y + 5, x + W - 5, y + 9, blink ? 0xFF30FFE0 : 0xFF0E5A50);

        // Hull swatch + hex + mode
        ctx.fill(x + 5, y + 15, x + 19, y + 29, 0xFF202A30);
        ctx.fill(x + 6, y + 16, x + 18, y + 28, 0xFF000000 | hull);
        ctx.drawText(font, String.format("#%06X", hull), x + 24, y + 15, 0xE0E0E0, false);
        ctx.drawText(font, Text.translatable(data.autoCamo() ? "hud.mechachameleon.mode_auto" : "hud.mechachameleon.mode_paint"),
                x + 24, y + 24, data.autoCamo() ? 0x7CFF7C : 0xFFC860, false);

        // Cloak meter: 12 segments
        float charge = ChameleonClientState.cloakCharge(player);
        ctx.drawText(font, Text.translatable("hud.mechachameleon.cloak"), x + 5, y + 34, 0x9FB3BF, false);
        int segs = 12, filled = Math.round(charge * segs);
        for (int i = 0; i < segs; i++) {
            int sx = x + 40 + i * 7;
            int col = i < filled ? (charge >= 1f ? 0xFF30FFE0 : 0xFF2F8F86) : 0xFF26323A;
            ctx.fill(sx, y + 35, sx + 5, y + 41, col);
        }

        Text hint = Text.translatable("hud.mechachameleon.hint", MechaChameleonClient.PAINT_KEY.getBoundKeyLocalizedText());
        ctx.drawText(font, hint, x + 5, y + 45, 0x6F8590, false);
    }
}

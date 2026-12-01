package com.mechachameleon.client;

import com.mechachameleon.Camouflage;
import com.mechachameleon.morph.ChameleonData;
import com.mechachameleon.morph.ChameleonMorph;
import com.mechachameleon.network.PaintPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.Locale;

/** Pick any colour for your hull: HSV picker, hex entry, swatches, auto-camo toggle and a live preview. */
public class PaintScreen extends Screen {
    private static final int PANEL_W = 262, PANEL_H = 176;
    private static final int SV_SIZE = 100, HUE_W = 10;
    private static final int[] SWATCHES = {
            0x3FBF6A, 0x8EE04A, 0x1E7F4F, 0x2FD6C2,
            0x3FA9F5, 0x23307F, 0x7A3FD6, 0xD63FB8,
            0xF58FB0, 0xD63131, 0xF5821F, 0xE0B53A,
            0xF5EE5B, 0xF0F0F0, 0x8A9299, 0x26292C,
    };

    private float hue, sat, val;
    private boolean autoCamo;
    private int dragging; // 0 none, 1 SV square, 2 hue bar
    private boolean updatingField;

    private int px, py;
    private TextFieldWidget hexField;
    private ButtonWidget autoButton;

    public PaintScreen() {
        super(Text.translatable("screen.mechachameleon.paint"));
    }

    @Override
    protected void init() {
        px = (this.width - PANEL_W) / 2;
        py = (this.height - PANEL_H) / 2;

        if (hexField == null && this.client != null && this.client.player != null) {
            ChameleonData data = ChameleonMorph.get(this.client.player);
            setFromRgb(data.color());
            autoCamo = data.autoCamo();
        }

        hexField = new TextFieldWidget(this.textRenderer, px + 10, py + 132, 64, 16, Text.literal("hex"));
        hexField.setMaxLength(7);
        hexField.setChangedListener(this::onHexTyped);
        addDrawableChild(hexField);
        refreshHexField();

        autoButton = addDrawableChild(ButtonWidget.builder(autoLabel(), b -> {
            autoCamo = !autoCamo;
            b.setMessage(autoLabel());
        }).dimensions(px + 80, py + 132, 56, 16).build());

        addDrawableChild(ButtonWidget.builder(Text.translatable("screen.mechachameleon.apply"), b -> apply())
                .dimensions(px + 142, py + 150, 54, 18).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.cancel"), b -> close())
                .dimensions(px + 200, py + 150, 52, 18).build());
    }

    private Text autoLabel() {
        return Text.translatable(autoCamo ? "screen.mechachameleon.auto_on" : "screen.mechachameleon.auto_off");
    }

    private int rgb() {
        return MathHelper.hsvToRgb(hue, sat, val) & 0xFFFFFF;
    }

    private void setFromRgb(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        val = max;
        sat = max == 0 ? 0 : d / max;
        if (d == 0) {
            hue = this.hue; // keep current hue for greys
        } else if (max == r) {
            hue = ((g - b) / d) / 6f;
        } else if (max == g) {
            hue = ((b - r) / d + 2f) / 6f;
        } else {
            hue = ((r - g) / d + 4f) / 6f;
        }
        if (hue < 0) hue += 1f;
    }

    private void refreshHexField() {
        if (hexField == null) return;
        updatingField = true;
        hexField.setText(String.format(Locale.ROOT, "#%06X", rgb()));
        updatingField = false;
    }

    private void onHexTyped(String text) {
        if (updatingField) return;
        String s = text.startsWith("#") ? text.substring(1) : text;
        if (s.matches("[0-9a-fA-F]{6}")) {
            setFromRgb(Integer.parseInt(s, 16));
            autoCamo = false;
            autoButton.setMessage(autoLabel());
        }
    }

    private void apply() {
        ClientPlayNetworking.send(new PaintPayload(rgb(), autoCamo));
        if (this.client != null && this.client.player != null) {
            this.client.player.playSound(SoundEvents.BLOCK_BEACON_POWER_SELECT, 0.6f, 1.8f);
        }
        close();
    }

    @Override
    public void tick() {
        if (this.client == null || this.client.player == null || !ChameleonMorph.isMorphed(this.client.player)) {
            close();
            return;
        }
        ChameleonClientState.previewColor = autoCamo
                ? Camouflage.sample(this.client.player.getWorld(), this.client.player.getBlockPos(), rgb())
                : rgb();
    }

    @Override
    public void removed() {
        ChameleonClientState.previewColor = null;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    // ------------------------------------------------------------------ input

    private boolean inSv(double mx, double my) {
        int x = px + 10, y = py + 24;
        return mx >= x && mx < x + SV_SIZE && my >= y && my < y + SV_SIZE;
    }

    private boolean inHue(double mx, double my) {
        int x = px + 16 + SV_SIZE, y = py + 24;
        return mx >= x && mx < x + HUE_W && my >= y && my < y + SV_SIZE;
    }

    private void drag(double mx, double my) {
        if (dragging == 1) {
            sat = MathHelper.clamp((float) (mx - (px + 10)) / SV_SIZE, 0f, 1f);
            val = 1f - MathHelper.clamp((float) (my - (py + 24)) / SV_SIZE, 0f, 1f);
        } else if (dragging == 2) {
            hue = MathHelper.clamp((float) (my - (py + 24)) / SV_SIZE, 0f, 0.999f);
        } else {
            return;
        }
        autoCamo = false;
        autoButton.setMessage(autoLabel());
        refreshHexField();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (inSv(mx, my)) { dragging = 1; drag(mx, my); return true; }
            if (inHue(mx, my)) { dragging = 2; drag(mx, my); return true; }
            for (int i = 0; i < SWATCHES.length; i++) {
                int sx = px + 142 + (i % 4) * 16, sy = py + 24 + (i / 4) * 16;
                if (mx >= sx && mx < sx + 14 && my >= sy && my < sy + 14) {
                    setFromRgb(SWATCHES[i]);
                    autoCamo = false;
                    autoButton.setMessage(autoLabel());
                    refreshHexField();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging != 0) { drag(mx, my); return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = 0;
        return super.mouseReleased(mx, my, button);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.renderBackground(ctx, mouseX, mouseY, delta);
        int current = rgb();

        // Panel: dark slate with a hull-coloured frame
        ctx.fill(px, py, px + PANEL_W, py + PANEL_H, 0xF00B1318);
        frame(ctx, px, py, PANEL_W, PANEL_H, 0xFF000000 | current);
        ctx.fill(px + 1, py + 1, px + PANEL_W - 1, py + 16, 0xFF132028);
        ctx.drawText(this.textRenderer, this.title, px + 8, py + 4, 0x30FFE0, false);
        ctx.drawText(this.textRenderer, Text.translatable("screen.mechachameleon.presets"), px + 142, py + 18 - 1 - 0, 0x6F8590, false);

        // Saturation/value square, drawn as vertical gradient strips
        int sx = px + 10, sy = py + 24;
        for (int i = 0; i < SV_SIZE; i += 2) {
            int top = 0xFF000000 | MathHelper.hsvToRgb(hue, i / (float) SV_SIZE, 1f);
            ctx.fillGradient(sx + i, sy, sx + i + 2, sy + SV_SIZE, top, 0xFF000000);
        }
        frame(ctx, sx - 1, sy - 1, SV_SIZE + 2, SV_SIZE + 2, 0xFF3A4A54);
        int cx = sx + Math.round(sat * (SV_SIZE - 1)), cy = sy + Math.round((1f - val) * (SV_SIZE - 1));
        frame(ctx, cx - 3, cy - 3, 7, 7, val > 0.5f ? 0xFF000000 : 0xFFFFFFFF);

        // Hue bar
        int hx = px + 16 + SV_SIZE;
        for (int j = 0; j < SV_SIZE; j += 2) {
            ctx.fill(hx, sy + j, hx + HUE_W, sy + j + 2, 0xFF000000 | MathHelper.hsvToRgb(j / (float) SV_SIZE, 1f, 1f));
        }
        frame(ctx, hx - 1, sy - 1, HUE_W + 2, SV_SIZE + 2, 0xFF3A4A54);
        int hy = sy + Math.round(hue * (SV_SIZE - 1));
        ctx.fill(hx - 2, hy - 1, hx + HUE_W + 2, hy + 1, 0xFFFFFFFF);

        // Preset swatches
        for (int i = 0; i < SWATCHES.length; i++) {
            int wx = px + 142 + (i % 4) * 16, wy = py + 24 + (i / 4) * 16;
            boolean selected = SWATCHES[i] == current && !autoCamo;
            ctx.fill(wx - 1, wy - 1, wx + 15, wy + 15, selected ? 0xFF30FFE0 : 0xFF26323A);
            ctx.fill(wx, wy, wx + 14, wy + 14, 0xFF000000 | SWATCHES[i]);
        }

        // Live preview of you, already painted
        int ex = px + 210, ey = py + 24;
        ctx.fill(ex, ey, ex + 44, ey + 62, 0xFF101A20);
        frame(ctx, ex, ey, 44, 62, 0xFF26323A);
        ctx.drawText(this.textRenderer, Text.translatable("screen.mechachameleon.hull"), px + 142, py + 92, 0x6F8590, false);
        ctx.fill(px + 142, py + 102, px + 254, py + 116, 0xFF000000 | (ChameleonClientState.previewColor != null ? ChameleonClientState.previewColor : current));
        frame(ctx, px + 142, py + 102, 112, 14, 0xFF3A4A54);
        ctx.drawText(this.textRenderer, Text.translatable("screen.mechachameleon.hint"), px + 10, py + 156, 0x56707C, false);

        if (this.client != null && this.client.player != null) {
            InventoryScreen.drawEntity(ctx, ex + 1, ey + 1, ex + 43, ey + 61, 22, 0.0625f, mouseX, mouseY, this.client.player);
        }
    }

    private static void frame(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y, x + 1, y + h, color);
        ctx.fill(x + w - 1, y, x + w, y + h, color);
    }
}

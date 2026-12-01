package com.hideandhue.client;

import com.hideandhue.network.Payloads;
import com.hideandhue.paint.BodyPart;
import com.hideandhue.paint.DummyData;
import com.hideandhue.paint.DummyManager;
import com.hideandhue.paint.PartPaint;
import com.hideandhue.paint.Pose;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The paint screen: choose which body parts to paint, pick any colour (HSV square, hue bar,
 * hex code or swatches), choose a pose, and preview yourself live.
 */
public class PaintScreen extends Screen {
    private static final int W = 304, H = 198;
    private static final int SV = 92, HUE_W = 10;
    private static final int[] SWATCHES = {
            0xFFFFFF, 0xC8C8C8, 0x7F7F7F, 0x3C3C3C, 0x1A1A1A, 0x8B5A2B, 0xB8945F, 0x5E7C2F,
            0x3FBF4A, 0x2E8B57, 0x3FA9F5, 0x23307F, 0x7A3FD6, 0xD63FB8, 0xD63131, 0xF5C23A,
    };

    private float hue, sat, val = 1f;
    private int selection;
    private boolean colorTouched;
    private int dragging; // 0 none, 1 square, 2 hue
    private boolean updatingField;

    private int px, py;
    private TextFieldWidget hexField;
    private ButtonWidget poseButton;
    private final List<ButtonWidget> partButtons = new ArrayList<>();

    public PaintScreen() {
        super(Text.translatable("screen.hideandhue.title"));
    }

    private DummyData data() {
        return this.client != null && this.client.player != null ? DummyManager.get(this.client.player) : DummyData.DEFAULT;
    }

    @Override
    protected void init() {
        px = (this.width - W) / 2;
        py = (this.height - H) / 2;
        partButtons.clear();
        if (hexField == null) {
            selection = data().selection();
            // Start the picker on the first selected part's colour.
            for (BodyPart p : BodyPart.values()) {
                if ((selection & p.bit()) != 0) {
                    PartPaint paint = data().part(p);
                    if (paint.block().isEmpty()) setFromRgb(paint.color());
                    break;
                }
            }
        }

        // Part toggles
        BodyPart[] parts = BodyPart.values();
        for (int i = 0; i < parts.length; i++) {
            BodyPart part = parts[i];
            ButtonWidget b = ButtonWidget.builder(Text.empty(), btn -> {
                selection ^= part.bit();
                selectionChanged();
            }).dimensions(px + 8, py + 22 + i * 19, 70, 17).build();
            partButtons.add(addDrawableChild(b));
        }
        addDrawableChild(ButtonWidget.builder(Text.translatable("screen.hideandhue.all"), b -> {
            selection = selection == BodyPart.ALL_MASK ? 0 : BodyPart.ALL_MASK;
            selectionChanged();
        }).dimensions(px + 8, py + 22 + parts.length * 19, 70, 17).build());
        refreshPartLabels();

        hexField = new TextFieldWidget(this.textRenderer, px + 86, py + 122, 58, 16, Text.literal("hex"));
        hexField.setMaxLength(7);
        hexField.setChangedListener(this::onHexTyped);
        addDrawableChild(hexField);
        refreshHex();

        poseButton = addDrawableChild(ButtonWidget.builder(poseLabel(data().poseEnum()), b -> {
            Pose next = data().poseEnum().next();
            ClientPlayNetworking.send(new Payloads.SetPose(next.ordinal()));
            b.setMessage(poseLabel(next));
        }).dimensions(px + 208, py + 122, 88, 17).build());

        addDrawableChild(ButtonWidget.builder(Text.translatable("screen.hideandhue.paint"), b -> applyPaint(PartPaint.ofColor(rgb())))
                .dimensions(px + 208, py + 143, 88, 17).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("screen.hideandhue.wipe"), b -> applyPaint(PartPaint.BLANK))
                .dimensions(px + 208, py + 164, 42, 17).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> close())
                .dimensions(px + 254, py + 164, 42, 17).build());
    }

    private Text poseLabel(Pose pose) {
        return Text.translatable("screen.hideandhue.pose", Text.translatable(pose.translationKey()));
    }

    private void selectionChanged() {
        ClientPlayNetworking.send(new Payloads.Select(selection));
        refreshPartLabels();
    }

    private void refreshPartLabels() {
        BodyPart[] parts = BodyPart.values();
        for (int i = 0; i < partButtons.size(); i++) {
            boolean on = (selection & parts[i].bit()) != 0;
            partButtons.get(i).setMessage(Text.literal(on ? "■ " : "□ ")
                    .append(Text.translatable(parts[i].translationKey()))
                    .formatted(on ? Formatting.AQUA : Formatting.GRAY));
        }
    }

    private void applyPaint(PartPaint paint) {
        if (selection == 0) return;
        ClientPlayNetworking.send(new Payloads.Paint(selection, paint));
        colorTouched = false;
        ClientPreview.clear();
        if (this.client != null && this.client.player != null) {
            this.client.player.playSound(SoundEvents.ITEM_DYE_USE, 1f, 1.1f);
        }
    }

    // ------------------------------------------------------------------ colour maths

    private int rgb() {
        return MathHelper.hsvToRgb(hue, sat, val) & 0xFFFFFF;
    }

    private void setFromRgb(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        val = max;
        sat = max == 0 ? 0 : d / max;
        if (d > 0) {
            float h;
            if (max == r) h = ((g - b) / d) / 6f;
            else if (max == g) h = ((b - r) / d + 2f) / 6f;
            else h = ((r - g) / d + 4f) / 6f;
            hue = h < 0 ? h + 1f : h;
        }
    }

    private void colorChanged() {
        colorTouched = true;
        refreshHex();
    }

    private void refreshHex() {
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
            colorTouched = true;
        }
    }

    @Override
    public void tick() {
        if (this.client == null || this.client.player == null || !DummyManager.isActive(this.client.player)) {
            close();
            return;
        }
        if (colorTouched) ClientPreview.set(selection, PartPaint.ofColor(rgb()));
        else ClientPreview.clear();
    }

    @Override
    public void removed() {
        ClientPreview.clear();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    // ------------------------------------------------------------------ input

    private int sqX() { return px + 86; }
    private int sqY() { return py + 24; }
    private int hueX() { return sqX() + SV + 6; }

    private void drag(double mx, double my) {
        if (dragging == 1) {
            sat = MathHelper.clamp((float) (mx - sqX()) / SV, 0f, 1f);
            val = 1f - MathHelper.clamp((float) (my - sqY()) / SV, 0f, 1f);
        } else if (dragging == 2) {
            hue = MathHelper.clamp((float) (my - sqY()) / SV, 0f, 0.999f);
        } else {
            return;
        }
        colorChanged();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (mx >= sqX() && mx < sqX() + SV && my >= sqY() && my < sqY() + SV) {
                dragging = 1; drag(mx, my); return true;
            }
            if (mx >= hueX() && mx < hueX() + HUE_W && my >= sqY() && my < sqY() + SV) {
                dragging = 2; drag(mx, my); return true;
            }
            for (int i = 0; i < SWATCHES.length; i++) {
                int sx = sqX() + (i % 8) * 14, sy = py + 146 + (i / 8) * 14;
                if (mx >= sx && mx < sx + 12 && my >= sy && my < sy + 12) {
                    setFromRgb(SWATCHES[i]);
                    if (SWATCHES[i] == 0xFFFFFF || sat == 0f) sat = 0f;
                    colorChanged();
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

        // Panel: warm paper with an ink border and a paint-stripe header
        ctx.fill(px, py, px + W, py + H, 0xF2F3EEE4);
        frame(ctx, px, py, W, H, 0xFF2B2B2B);
        ctx.fill(px + 1, py + 1, px + W - 1, py + 16, 0xFF2B2B2B);
        int[] stripe = {0xFFD63131, 0xFFF5C23A, 0xFF3FBF4A, 0xFF3FA9F5, 0xFF7A3FD6};
        for (int i = 0; i < stripe.length; i++) {
            ctx.fill(px + W - 8 - (stripe.length - i) * 8, py + 5, px + W - 8 - (stripe.length - i) * 8 + 6, py + 11, stripe[i]);
        }
        ctx.drawText(this.textRenderer, this.title, px + 8, py + 4, 0xFFFFFF, false);

        // Saturation / brightness square
        for (int i = 0; i < SV; i += 2) {
            int top = 0xFF000000 | MathHelper.hsvToRgb(hue, i / (float) SV, 1f);
            ctx.fillGradient(sqX() + i, sqY(), sqX() + i + 2, sqY() + SV, top, 0xFF000000);
        }
        frame(ctx, sqX() - 1, sqY() - 1, SV + 2, SV + 2, 0xFF2B2B2B);
        int cx = sqX() + Math.round(sat * (SV - 1)), cy = sqY() + Math.round((1f - val) * (SV - 1));
        frame(ctx, cx - 3, cy - 3, 7, 7, val > 0.5f && sat < 0.5f ? 0xFF000000 : 0xFFFFFFFF);

        // Hue bar
        for (int j = 0; j < SV; j += 2) {
            ctx.fill(hueX(), sqY() + j, hueX() + HUE_W, sqY() + j + 2, 0xFF000000 | MathHelper.hsvToRgb(j / (float) SV, 1f, 1f));
        }
        frame(ctx, hueX() - 1, sqY() - 1, HUE_W + 2, SV + 2, 0xFF2B2B2B);
        int hy = sqY() + Math.round(hue * (SV - 1));
        ctx.fill(hueX() - 2, hy - 1, hueX() + HUE_W + 2, hy + 1, 0xFF2B2B2B);

        // Current colour chip next to the hex field
        ctx.fill(px + 150, py + 122, px + 196, py + 138, 0xFF000000 | current);
        frame(ctx, px + 150, py + 122, 46, 16, 0xFF2B2B2B);

        // Swatches
        for (int i = 0; i < SWATCHES.length; i++) {
            int sx = sqX() + (i % 8) * 14, sy = py + 146 + (i / 8) * 14;
            ctx.fill(sx - 1, sy - 1, sx + 13, sy + 13, SWATCHES[i] == current ? 0xFF2B2B2B : 0xFFB9B4A8);
            ctx.fill(sx, sy, sx + 12, sy + 12, 0xFF000000 | SWATCHES[i]);
        }

        // Preview box
        int bx = px + 208, by = py + 22;
        ctx.fill(bx, by, bx + 88, by + 94, 0xFFDCD8CC);
        frame(ctx, bx, by, 88, 94, 0xFF2B2B2B);
        if (this.client != null && this.client.player != null) {
            InventoryScreen.drawEntity(ctx, bx + 1, by + 1, bx + 87, by + 93, 34, 0.0625f, mouseX, mouseY, this.client.player);
        }

        ctx.drawText(this.textRenderer, Text.translatable("screen.hideandhue.hint"), px + 8, py + 184, 0x6B665C, false);
    }

    private static void frame(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y, x + 1, y + h, color);
        ctx.fill(x + w - 1, y, x + w, y + h, color);
    }
}

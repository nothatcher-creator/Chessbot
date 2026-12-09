package com.simbuild.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws SimBuild's interface in one of two looks: "paper" (hand-cut paper sheets and chunky buttons, from the
 * Paper UI Kit) or "classic" (the original dark panels). Every screen draws through here, so the look can be
 * switched in the catalog.
 */
public final class Ui {
    private Ui() {}

    public static boolean paper() {
        ClientPrefs.load();
        return ClientPrefs.paperUi;
    }

    // ------------------------------------------------------------------ textures

    /** A nine-slice texture: size in pixels and how far in its fixed borders go (left, top, right, bottom). */
    private record Tex(ResourceLocation loc, int w, int h, int l, int t, int r, int b) {
        Tex(String name, int w, int h, int l, int t, int r, int b) {
            this(ResourceLocation.fromNamespaceAndPath("simbuild", "textures/gui/paper/" + name + ".png"), w, h, l, t, r, b);
        }
    }

    /** Screen pixels per texture pixel (the textures are drawn at a quarter size, so they stay crisp at any GUI scale). */
    private static final float K = 0.25f;

    private static final Tex PANEL = new Tex("panel", 443, 420, 40, 40, 40, 40);
    private static final Tex SHEET = new Tex("sheet", 400, 200, 30, 30, 30, 30);
    private static final Tex INSET = new Tex("inset", 330, 137, 20, 20, 20, 20);
    private static final Tex TAB = new Tex("tab", 123, 65, 20, 16, 20, 16), TAB_ON = new Tex("tab_on", 123, 65, 20, 16, 20, 16);
    private static final Tex CARD = new Tex("card", 89, 74, 18, 16, 18, 16), CARD_ON = new Tex("card_on", 107, 91, 22, 16, 22, 24);
    private static final Tex RIBBON = new Tex("ribbon", 248, 89, 30, 20, 30, 20), RIBBON_RED = new Tex("ribbon_red", 248, 89, 30, 20, 30, 20);
    private static final Tex FIELD = new Tex("field", 539, 76, 16, 14, 16, 14), FIELD_ON = new Tex("field_on", 539, 76, 16, 14, 16, 14);
    private static final Tex BAR = new Tex("bar", 568, 38, 12, 10, 12, 10), BAR_FILL = new Tex("bar_fill", 568, 38, 12, 10, 12, 10);
    private static final Tex STAR = new Tex("star", 98, 94, 0, 0, 0, 0), STAR_ON = new Tex("star_on", 98, 94, 0, 0, 0, 0);
    private static final Tex CLOSE = new Tex("close", 70, 61, 0, 0, 0, 0), CLOSE_ON = new Tex("close_on", 70, 61, 0, 0, 0, 0);

    public enum Color {
        WHITE, BLUE, GREEN, RED;
        final Tex tex, pressed;

        Color() {
            String n = name().toLowerCase(java.util.Locale.ROOT);
            tex = new Tex("btn_" + n, 204, 79, 24, 16, 24, 22);
            pressed = new Tex("btn_" + n + "_on", 204, 79, 24, 16, 24, 22);
        }
    }

    /** Stretch a texture over a box, keeping its borders the same size. */
    private static void nine(GuiGraphics g, Tex t, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        RenderSystem.enableBlend();
        int l = Math.min(Math.round(t.l * K), w / 2), r = Math.min(Math.round(t.r * K), w / 2);
        int tp = Math.min(Math.round(t.t * K), h / 2), b = Math.min(Math.round(t.b * K), h / 2);
        int[] xs = {x, x + l, x + w - r, x + w};
        int[] ys = {y, y + tp, y + h - b, y + h};
        int[] us = {0, t.l, t.w - t.r, t.w};
        int[] vs = {0, t.t, t.h - t.b, t.h};
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++) {
                int dw = xs[i + 1] - xs[i], dh = ys[j + 1] - ys[j], uw = us[i + 1] - us[i], vh = vs[j + 1] - vs[j];
                if (dw <= 0 || dh <= 0 || uw <= 0 || vh <= 0) continue;
                g.blit(t.loc, xs[i], ys[j], dw, dh, us[i], vs[j], uw, vh, t.w, t.h);
            }
        RenderSystem.disableBlend();
    }

    private static void whole(GuiGraphics g, Tex t, int x, int y, int w, int h) {
        RenderSystem.enableBlend();
        g.blit(t.loc, x, y, w, h, 0, 0, t.w, t.h, t.w, t.h);
        RenderSystem.disableBlend();
    }

    // ------------------------------------------------------------------ colours

    /** Main text. */
    public static int text() { return paper() ? 0xFF4A3426 : 0xFFFFFFFF; }

    /** Secondary text. */
    public static int muted() { return paper() ? 0xFF8B7262 : 0xFF8A9BB0; }

    /** Section headings. */
    public static int heading() { return paper() ? 0xFF6B4A30 : 0xFFC8D6E5; }

    /** Selected text (on a selected chip or tool). */
    public static int selected() { return paper() ? 0xFFFFFFFF : 0xFFFFD34D; }

    /** Good news. */
    public static int good() { return paper() ? 0xFF3C7A1E : 0xFF55FF55; }

    /** Text in our colours: paper text has no shadow, classic text does. */
    public static void text(GuiGraphics g, Font font, String s, int x, int y, int color) {
        g.drawString(font, s, x, y, color, !paper());
    }

    public static void centred(GuiGraphics g, Font font, String s, int cx, int y, int color) {
        text(g, font, s, cx - font.width(s) / 2, y, color);
    }

    /** Dark grey/§7 notes are hard to read on paper; make them brown. */
    public static String fix(String s) {
        if (!paper() || s == null) return s;
        return s.replace("§7", "§8").replace("§f", "§0");
    }

    // ------------------------------------------------------------------ pieces

    /** A whole window. */
    public static void window(GuiGraphics g, int x, int y, int w, int h) {
        if (paper()) {
            g.fill(x + 6, y + 6, x + w - 6, y + h - 6, 0xFFEED9C4);
            nine(g, PANEL, x - 4, y - 4, w + 8, h + 8);
        } else {
            g.fill(x, y, x + w, y + h, 0xF00E1420);
            g.renderOutline(x, y, w, h, 0xFF4FA3E0);
        }
    }

    /** The title strip along the top of a window. */
    public static void titleBar(GuiGraphics g, int x, int y, int w, int h) {
        if (paper()) nine(g, RIBBON, x - 2, y - 1, w + 4, h + 3);
        else g.fill(x, y, x + w, y + h, 0xFF12304E);
    }

    /** Title text for a title bar. */
    public static int titleText() { return paper() ? 0xFFFFFFFF : 0xFF9FD4FF; }

    /** A sunken area (previews, maps, lists). */
    public static void inset(GuiGraphics g, int x, int y, int w, int h) {
        if (paper()) {
            g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0x40806050);
            nine(g, INSET, x, y, w, h);
        } else {
            g.fill(x, y, x + w, y + h, 0xC0162030);
            g.renderOutline(x, y, w, h, 0xFF2A3A50);
        }
    }

    /** A plain paper sheet (smaller panels and popups). */
    public static void sheet(GuiGraphics g, int x, int y, int w, int h) {
        if (paper()) nine(g, SHEET, x, y, w, h);
        else {
            g.fill(x, y, x + w, y + h, 0xE0101820);
            g.renderOutline(x, y, w, h, 0xFF3A4452);
        }
    }

    /** A push button. Returns the colour its label should be. */
    public static int button(GuiGraphics g, int x, int y, int w, int h, Color c, boolean hover, boolean pressed, boolean active) {
        if (paper()) {
            nine(g, pressed ? c.pressed : c.tex, x - 1, y - 1, w + 2, h + 3);
            if (hover && !pressed) g.fill(x + 3, y + 2, x + w - 3, y + h - 3, 0x30FFFFFF);
            if (!active) g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x60EED9C4);
            return c == Color.WHITE ? (active ? 0xFF4A3426 : 0xFF9A8878) : 0xFFFFFFFF;
        }
        int fill = switch (c) {
            case BLUE -> pressed ? 0xD0305A80 : hover ? 0xC0305070 : 0xA0203040;
            case GREEN -> pressed ? 0xD0284A2C : hover ? 0xC0306038 : 0xA0204028;
            case RED -> hover ? 0xC0703030 : 0xA0502020;
            default -> hover ? 0xC0305070 : 0xA0203040;
        };
        g.fill(x, y, x + w, y + h, fill);
        g.renderOutline(x, y, w, h, hover ? 0xFFFFFFFF : pressed ? 0xFFFFD34D : 0xFF3A4452);
        return active ? pressed ? 0xFFFFD34D : 0xFFFFFFFF : 0xFF808080;
    }

    /** A labelled button in one call. */
    public static void button(GuiGraphics g, Font font, int x, int y, int w, int h, String label, Color c, boolean hover, boolean pressed, boolean active) {
        int col = button(g, x, y, w, h, c, hover, pressed, active);
        String s = font.plainSubstrByWidth(label, w - 4);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2 - (paper() ? 1 : 0), col, !paper() || c != Color.WHITE);
    }

    /**
     * Draw paper buttons over a screen's vanilla buttons. Call after {@code super.render}; tooltips are drawn
     * after the screen, so they stay on top. Buttons whose label is in {@code primary} are green, "Cancel"/"Back"
     * stay white, and on/off switches that are on are blue.
     */
    public static void skin(GuiGraphics g, Font font, java.util.List<? extends net.minecraft.client.gui.components.events.GuiEventListener> widgets, String... primary) {
        if (!paper()) return;
        java.util.Set<String> green = java.util.Set.of(primary);
        for (var e : widgets) {
            if (!(e instanceof net.minecraft.client.gui.components.AbstractButton b) || !b.visible) continue;
            String label = b.getMessage().getString();
            Color c = green.contains(label) ? Color.GREEN : label.endsWith(": ON") ? Color.BLUE : Color.WHITE;
            button(g, font, b.getX(), b.getY(), b.getWidth(), b.getHeight(), label, c, b.isHoveredOrFocused() && b.active, false, b.active);
        }
    }

    /** Text-box backgrounds for every box in a screen; call before {@code super.render}. */
    public static void fields(GuiGraphics g, java.util.List<? extends net.minecraft.client.gui.components.events.GuiEventListener> widgets) {
        for (var e : widgets) if (e instanceof EditBox box) field(g, box);
    }

    /** A row in a list of tools or pages. */
    public static void tab(GuiGraphics g, int x, int y, int w, int h, boolean selected, boolean hover) {
        if (paper()) {
            nine(g, selected ? TAB_ON : TAB, x, y, w, h);
            if (hover && !selected) g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0x20FFFFFF);
        } else {
            g.fill(x, y, x + w, y + h, selected ? 0xE0305A80 : hover ? 0x80304050 : 0x50000000);
            if (selected) g.fill(x, y, x + 2, y + h, 0xFFFFD34D);
        }
    }

    /** Text colour on a tab. */
    public static int tabText(boolean selected) {
        return paper() ? selected ? 0xFF3A2414 : 0xFF5A4636 : selected ? 0xFFFFD34D : 0xFFFFFFFF;
    }

    /** A catalog card behind a 3D render. */
    public static void card(GuiGraphics g, int x, int y, int w, int h, boolean selected, boolean hover) {
        if (paper()) {
            nine(g, selected ? CARD_ON : CARD, x - 1, y - 1, w + 2, h + 2);
            if (hover) g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0x28FFFFFF);
        } else {
            g.fill(x, y, x + w, y + h, selected ? 0xD0284A2C : hover ? 0xC0263A52 : 0xB0000000);
            g.renderOutline(x, y, w, h, selected ? 0xFFFFD34D : hover ? 0xFFFFFFFF : 0xFF2E3846);
        }
    }

    /** A text chip (pills, toggles, page chips). Returns the label colour. */
    public static int chip(GuiGraphics g, int x, int y, int w, int h, boolean selected, boolean hover) {
        if (paper()) return button(g, x, y, w, h, selected ? Color.BLUE : Color.WHITE, hover, false, true);
        g.fill(x, y, x + w, y + h, selected ? 0xD0284A2C : hover ? 0xC0263A52 : 0xB0000000);
        g.renderOutline(x, y, w, h, selected ? 0xFFFFD34D : hover ? 0xFFFFFFFF : 0xFF2E3846);
        return selected ? 0xFFFFD34D : 0xFFFFFFFF;
    }

    /** The background of a text box; call before the box draws itself (see {@link #styleField}). */
    public static void field(GuiGraphics g, EditBox box) {
        if (!box.isVisible()) return;
        // paper boxes sit 3 lower (see styleField), so the text is centred in the slot
        if (paper()) nine(g, box.isFocused() ? FIELD_ON : FIELD, box.getX() - 4, box.getY() - 6, box.getWidth() + 8, box.getHeight() + 4);
    }

    /** Make a text box fit the current look (paper boxes draw their own background). */
    public static EditBox styleField(EditBox box) {
        if (paper()) {
            box.setBordered(false);
            box.setY(box.getY() + 3);
            box.setTextColor(0xFF3A2414);
            box.setTextColorUneditable(0xFF8B7262);
        } else {
            box.setBordered(true);
            box.setTextColor(0xE0E0E0);
            box.setTextColorUneditable(0x707070);
        }
        return box;
    }

    /** A progress bar from 0 to 1. */
    public static void progress(GuiGraphics g, int x, int y, int w, int h, float f) {
        f = Math.max(0, Math.min(1, f));
        if (paper()) {
            nine(g, BAR, x, y, w, h);
            int fw = Math.round(w * f);
            if (fw > 6) nine(g, BAR_FILL, x, y, fw, h);
        } else {
            g.fill(x, y, x + w, y + h, 0xFF202830);
            g.fill(x + 1, y + 1, x + 1 + Math.round((w - 2) * f), y + h - 1, 0xFF4FA3E0);
        }
    }

    /** A favourite star. */
    public static void star(GuiGraphics g, Font font, int x, int y, int size, boolean on) {
        if (paper()) whole(g, on ? STAR_ON : STAR, x, y, size, size * 94 / 98);
        else g.drawString(font, on ? "★" : "☆", x + (size - font.width("★")) / 2, y + (size - 8) / 2, on ? 0xFFFFD34D : 0xFFFFFFFF);
    }

    /** A close (X) button. */
    public static void close(GuiGraphics g, Font font, int x, int y, int size, boolean hover) {
        if (paper()) whole(g, hover ? CLOSE_ON : CLOSE, x, y, size, size * 61 / 70);
        else {
            g.fill(x, y, x + size, y + size, hover ? 0xC0703030 : 0xA0502020);
            g.drawCenteredString(font, "✖", x + size / 2, y + (size - 8) / 2, 0xFFFFFFFF);
        }
    }

    /** A red ribbon (warnings, dangerous actions). */
    public static void ribbonRed(GuiGraphics g, int x, int y, int w, int h) {
        if (paper()) nine(g, RIBBON_RED, x, y, w, h);
        else g.fill(x, y, x + w, y + h, 0xC0602020);
    }

    /** A scrollbar. */
    public static void scrollbar(GuiGraphics g, int x, int y, int h, int barY, int barH, boolean dragging) {
        if (paper()) {
            g.fill(x, y, x + 4, y + h, 0x40806050);
            g.fill(x, barY, x + 4, barY + barH, dragging ? 0xFF6B4A30 : 0xFF9A7A5E);
        } else {
            g.fill(x, y, x + 4, y + h, 0x40FFFFFF);
            g.fill(x, barY, x + 4, barY + barH, dragging ? 0xFFFFFFFF : 0xC0FFFFFF);
        }
    }

    /** The footer strip of a window. */
    public static void footer(GuiGraphics g, int x, int y, int w, int h) {
        if (paper()) g.fill(x + 6, y, x + w - 6, y + h - 3, 0x18603820);
        else g.fill(x, y, x + w, y + h, 0x80000000);
    }
}

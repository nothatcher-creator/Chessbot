package com.simbuild.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/** SimBuild's own settings: the look, catalog size, sounds, animations and snapping. */
public class SettingsScreen extends Screen {
    @Override
    public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {}

    private final Screen parent;
    private int left, top, w = 280, h;

    private record Row(String label, String help, java.util.function.Supplier<String> value, Runnable next) {}
    private final List<Row> rows = new ArrayList<>();

    public SettingsScreen(Screen parent) {
        super(Component.literal("SimBuild Settings"));
        this.parent = parent;
    }

    private static final String[] SCALES = {"Same as game", "Small", "Medium", "Large", "Huge"};

    @Override
    protected void init() {
        rows.clear();
        rows.add(new Row("Look", "Paper: hand-cut paper sheets. Classic: the original dark panels.",
                () -> ClientPrefs.paperUi ? "Paper" : "Classic", () -> ClientPrefs.paperUi = !ClientPrefs.paperUi));
        rows.add(new Row("Catalog size", "How big the catalog is drawn, separate from the game's GUI scale.",
                () -> SCALES[ClientPrefs.catalogScale], () -> ClientPrefs.catalogScale = (ClientPrefs.catalogScale + 1) % SCALES.length));
        rows.add(new Row("Sounds", "Clicks, and a soft tick when you point at something in the catalog.",
                () -> ClientPrefs.sounds ? "On" : "Off", () -> ClientPrefs.sounds = !ClientPrefs.sounds));
        rows.add(new Row("Animations", "Cards lift up and spin when you point at them.",
                () -> ClientPrefs.animations ? "On" : "Off", () -> ClientPrefs.animations = !ClientPrefs.animations));
        rows.add(new Row("Snap pieces", "Fences, pipes, roads and rail line up end-to-end with the piece you just placed (hold Alt to skip).",
                () -> ClientPrefs.snap ? "On" : "Off", () -> ClientPrefs.snap = !ClientPrefs.snap));
        rows.add(new Row("Tutorial tips", "A short tip the first time you pick up the wand, use each tool or open each screen.",
                () -> ClientPrefs.tips ? "On" : "Off", () -> {
                    ClientPrefs.tips = !ClientPrefs.tips;
                    if (!ClientPrefs.tips) Tips.dismiss();
                }));
        rows.add(new Row("Show tips again", "Forget which tips you've seen, so each one shows again next time.",
                () -> ClientPrefs.SEEN_TIPS.isEmpty() ? "All fresh" : "Reset (" + ClientPrefs.SEEN_TIPS.size() + " seen)", () -> {
                    Tips.reset();
                    ClientPrefs.tips = true;
                }));
        h = 46 + rows.size() * 24 + 26;
        left = (width - w) / 2;
        top = (height - h) / 2;
    }

    private int rowY(int i) {
        return top + 28 + i * 24;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        Ui.window(g, left, top, w, h);
        Ui.titleBar(g, left + 4, top + 3, w - 8, 16);
        Ui.centred(g, font, "§lSettings", left + w / 2, top + 7, Ui.titleText());
        String tip = null;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int y = rowY(i);
            Ui.text(g, font, r.label, left + 14, y + 5, Ui.text());
            int bx = left + w - 120, bw = 106;
            boolean over = mx >= bx && mx < bx + bw && my >= y && my < y + 18;
            Ui.button(g, font, bx, y, bw, 18, r.value.get(), Ui.Color.WHITE, over, false, true);
            if (over || (mx >= left && mx < bx && my >= y && my < y + 18)) tip = r.help;
        }
        int dy = top + h - 26, dx = left + (w - 80) / 2;
        Ui.button(g, font, dx, dy, 80, 18, "Done", Ui.Color.GREEN, mx >= dx && mx < dx + 80 && my >= dy && my < dy + 18, false, true);
        super.render(g, mx, my, pt);
        if (tip != null) g.renderTooltip(font, font.split(Component.literal(tip), 220), mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = 0; i < rows.size(); i++) {
            int y = rowY(i), bx = left + w - 120;
            if (mx >= bx && mx < bx + 106 && my >= y && my < y + 18) {
                rows.get(i).next.run();
                ClientPrefs.save();
                click();
                return true;
            }
        }
        int dy = top + h - 26, dx = left + (w - 80) / 2;
        if (mx >= dx && mx < dx + 80 && my >= dy && my < dy + 18) {
            click();
            onClose();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private void click() {
        if (ClientPrefs.sounds)
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.2f, 0.35f));
    }

    @Override
    public void onClose() {
        ClientPrefs.save();
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

package com.simbuild.client;

import com.simbuild.build.BuildSettings;
import com.simbuild.build.Palette;
import com.simbuild.build.Palette.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The Sims-style "Build Mode" catalog: pick a tool, then pick assets from tiles. */
public class BuildScreen extends Screen {
    enum Tab {
        THEMES("Themes"), WALLS("Walls"), ROOFS("Roofs"), WINDOWS("Windows"), DOORS("Doors");
        final String label;
        Tab(String label) { this.label = label; }
    }

    private static Tab tab = Tab.THEMES;
    private static final int PANEL_W = 360, PAD = 10, TILE = 20, GAP = 2;

    private record Tile(int x, int y, int w, ItemStack icon, String text, String tooltip, boolean selected, Runnable click) {}
    private record Header(int x, int y, String text) {}

    private final List<Tile> tiles = new ArrayList<>();
    private final List<Header> headers = new ArrayList<>();
    private int left, top, panelH;
    private String flash = "";

    private final BuildSettings s = ClientBuild.SETTINGS;

    public BuildScreen() {
        super(Component.literal("SimBuild Catalog"));
    }

    @Override
    protected void init() {
        tiles.clear();
        headers.clear();
        left = (width - PANEL_W) / 2;

        // Lay tiles out relative to y=0, then centre the whole panel vertically.
        int contentTop = 64;
        int y = layout(contentTop);
        panelH = y + 18;
        top = Math.max(2, (height - panelH) / 2);
        List<Tile> moved = new ArrayList<>();
        for (Tile t : tiles) moved.add(new Tile(t.x, t.y + top, t.w, t.icon, t.text, t.tooltip, t.selected, t.click));
        tiles.clear();
        tiles.addAll(moved);
        List<Header> movedH = new ArrayList<>();
        for (Header h : headers) movedH.add(new Header(h.x, h.y + top, h.text));
        headers.clear();
        headers.addAll(movedH);

        // Tool (mode) buttons
        Mode[] modes = Mode.values();
        int bw = (PANEL_W - 2 * PAD - (modes.length - 1) * 2) / modes.length;
        for (int i = 0; i < modes.length; i++) {
            Mode m = modes[i];
            Button b = Button.builder(Component.literal(m.label()), btn -> {
                s.mode = m;
                tab = tabFor(m);
                rebuildWidgets();
            }).bounds(left + PAD + i * (bw + 2), top + 18, bw, 18).build();
            b.active = s.mode != m;
            addRenderableWidget(b);
        }
        // Catalog tabs
        Tab[] tabs = Tab.values();
        int tw = (PANEL_W - 2 * PAD - (tabs.length - 1) * 2) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            Button b = Button.builder(Component.literal(t.label), btn -> {
                tab = t;
                rebuildWidgets();
            }).bounds(left + PAD + i * (tw + 2), top + 40, tw, 16).build();
            b.active = tab != t;
            addRenderableWidget(b);
        }
    }

    private static Tab tabFor(Mode m) {
        return switch (m) {
            case ROOM, WALL, FLOOR -> Tab.WALLS;
            case ROOF -> Tab.ROOFS;
            case WINDOW -> Tab.WINDOWS;
            case DOOR -> Tab.DOORS;
        };
    }

    /** Picking an asset also switches to the matching tool, like in the Sims. */
    private void useTool(Mode m) {
        if (tabFor(s.mode) != tabFor(m)) s.mode = m;
    }

    private int layout(int y) {
        switch (tab) {
            case THEMES -> {
                y = header(y, "Style packs - sets every material at once");
                y = flow(y, Theme.values(), () -> null, t -> {
                    s.applyTheme(t);
                    flash = "Applied " + t.label() + " style";
                }, true);
            }
            case WALLS -> {
                y = section(y, "Wall material", WallMat.values(), () -> s.wall, v -> s.wall = v, Mode.ROOM);
                y = section(y, "Corner trim", Trim.values(), () -> s.trim, v -> s.trim = v, Mode.ROOM);
                y = header(y, "Wall height");
                int x = left + PAD;
                for (int h = BuildSettings.MIN_HEIGHT; h <= BuildSettings.MAX_HEIGHT; h++) {
                    final int hh = h;
                    x = addTile(x, y, ItemStack.EMPTY, String.valueOf(h), h + " blocks high", s.height == h, () -> s.height = hh);
                }
                y += TILE + 6;
                y = section(y, "Floor material", FloorMat.values(), () -> s.floor, v -> s.floor = v, null);
                y = header(y, "Rooms get a floor automatically");
                int x2 = left + PAD;
                x2 = addTile(x2, y, ItemStack.EMPTY, "On", "Lay the floor when drawing rooms", s.autoFloor, () -> s.autoFloor = true);
                addTile(x2, y, ItemStack.EMPTY, "Off", "Only build walls", !s.autoFloor, () -> s.autoFloor = false);
                y += TILE + 6;
            }
            case ROOFS -> {
                y = section(y, "Roof shape", RoofStyle.values(), () -> s.roofStyle, v -> s.roofStyle = v, Mode.ROOF);
                y = section(y, "Roof material", RoofMat.values(), () -> s.roof, v -> s.roof = v, Mode.ROOF);
            }
            case WINDOWS -> {
                y = section(y, "Window size (wide x tall)", WindowStyle.values(), () -> s.window, v -> s.window = v, Mode.WINDOW);
                y = section(y, "Glass", Glass.values(), () -> s.glass, v -> s.glass = v, Mode.WINDOW);
                y = section(y, "Decoration", Frame.values(), () -> s.frame, v -> s.frame = v, Mode.WINDOW);
                y = section(y, "Shutter & sill wood", Wood.values(), () -> s.wood, v -> s.wood = v, Mode.WINDOW);
            }
            case DOORS -> {
                y = section(y, "Door type", DoorStyle.values(), () -> s.door, v -> s.door = v, Mode.DOOR);
                y = section(y, "Door material", Wood.values(), () -> s.wood, v -> s.wood = v, Mode.DOOR);
            }
        }
        return y;
    }

    private int header(int y, String text) {
        headers.add(new Header(left + PAD, y, text));
        return y + 11;
    }

    private <T extends Enum<T> & Palette.Option> int section(int y, String title, T[] values, Supplier<T> get, Consumer<T> set, Mode tool) {
        y = header(y, title);
        return flow(y, values, get, v -> {
            set.accept(v);
            if (tool != null) useTool(tool);
        }, false);
    }

    private <T extends Enum<T> & Palette.Option> int flow(int y, T[] values, Supplier<T> get, Consumer<T> click, boolean labelled) {
        int x = left + PAD;
        for (T v : values) {
            int w = tileWidth(v.icon(), labelled ? v.label() : null, v.label());
            if (x + w > left + PANEL_W - PAD) {
                x = left + PAD;
                y += TILE + GAP;
            }
            x = addTile(x, y, v.icon(), labelled ? v.label() : (v.icon().isEmpty() ? v.label() : null), v.label(), get.get() == v, () -> click.accept(v));
        }
        return y + TILE + 6;
    }

    private int tileWidth(ItemStack icon, String forcedText, String label) {
        if (forcedText != null) return (icon.isEmpty() ? 0 : 18) + font.width(forcedText) + 10;
        return icon.isEmpty() ? font.width(label) + 10 : TILE;
    }

    private int addTile(int x, int y, ItemStack icon, String text, String tooltip, boolean selected, Runnable click) {
        int w = text == null ? TILE : (icon.isEmpty() ? 0 : 18) + font.width(text) + 10;
        tiles.add(new Tile(x, y, w, icon, text, tooltip, selected, click));
        return x + w + GAP;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        g.fill(left, top, left + PANEL_W, top + panelH, 0xE0141820);
        g.renderOutline(left, top, PANEL_W, panelH, 0xFF3A6EA5);
        g.drawCenteredString(font, "§b§lSimBuild§r  Build Catalog", left + PANEL_W / 2, top + 5, 0xFFFFFF);

        for (Header h : headers) g.drawString(font, h.text, h.x, h.y, 0xFFC8D6E5);

        Tile hovered = null;
        for (Tile t : tiles) {
            boolean hover = mouseX >= t.x && mouseX < t.x + t.w && mouseY >= t.y && mouseY < t.y + TILE;
            if (hover) hovered = t;
            g.fill(t.x, t.y, t.x + t.w, t.y + TILE, t.selected ? 0xC0305A30 : 0xA0000000);
            g.renderOutline(t.x, t.y, t.w, TILE, t.selected ? 0xFFFFD34D : hover ? 0xFFFFFFFF : 0xFF4A4F58);
            int tx = t.x + 5;
            if (!t.icon.isEmpty()) {
                g.renderItem(t.icon, t.text == null ? t.x + 2 : t.x + 3, t.y + 2);
                tx = t.x + 21;
            }
            if (t.text != null) g.drawString(font, t.text, tx, t.y + 6, t.selected ? 0xFFFFD34D : 0xFFFFFFFF);
        }

        g.drawString(font, "§7Tool: §f" + s.mode.label() + (flash.isEmpty() ? "" : "   §a" + flash),
                left + PAD, top + panelH - 13, 0xFFFFFF);

        super.render(g, mouseX, mouseY, partialTick);
        if (hovered != null && hovered.tooltip != null) g.renderTooltip(font, Component.literal(hovered.tooltip), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        for (Tile t : tiles) {
            if (mx >= t.x && mx < t.x + t.w && my >= t.y && my < t.y + TILE) {
                t.click.run();
                rebuildWidgets();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientModEvents.CATALOG.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

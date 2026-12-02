package com.simbuild.client;

import com.simbuild.api.SimBuildApi;
import com.simbuild.build.BuildSettings;
import com.simbuild.build.Palette;
import com.simbuild.build.Palette.*;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.Furniture.Category;
import com.simbuild.furniture.FurnitureCatalog;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The Sims-style "Build/Buy" catalog: pick a tool, then pick assets from tiles. */
public class BuildScreen extends Screen {
    enum Tab {
        THEMES("Themes"), WALLS("Walls"), ROOFS("Roofs"), WINDOWS("Windows"), DOORS("Doors"), FURNITURE("Furniture");
        final String label;
        Tab(String label) { this.label = label; }
    }

    private static Tab tab = Tab.THEMES;
    private static Category category = Category.LIVING;
    private static final int PAD = 10, TILE = 20, GAP = 2, CONTENT_TOP = 62;

    private record Tile(int x, int y, int w, ItemStack icon, String text, String tooltip, boolean selected, Runnable click) {}
    private record Header(int x, int y, String text) {}

    private final List<Tile> tiles = new ArrayList<>();
    private final List<Header> headers = new ArrayList<>();
    private int left, top, panelW, panelH, contentH, viewH, scroll;
    private String flash = "";

    private final BuildSettings s = ClientBuild.SETTINGS;

    public BuildScreen() {
        super(Component.literal("SimBuild Catalog"));
    }

    @Override
    protected void init() {
        tiles.clear();
        headers.clear();
        panelW = Math.min(width - 8, 440);
        left = (width - panelW) / 2;

        // Lay the content out from y=0, then fit the panel to the screen (scrolling if needed).
        contentH = layout(0);
        panelH = Math.min(height - 4, CONTENT_TOP + contentH + 18);
        top = Math.max(2, (height - panelH) / 2);
        viewH = panelH - CONTENT_TOP - 18;
        scroll = Math.max(0, Math.min(scroll, contentH - viewH));

        // Tool (mode) buttons
        Mode[] modes = Mode.values();
        int bw = (panelW - 2 * PAD - (modes.length - 1) * 2) / modes.length;
        for (int i = 0; i < modes.length; i++) {
            Mode m = modes[i];
            Button b = Button.builder(Component.literal(m.label()), btn -> {
                s.mode = m;
                tab = tabFor(m);
                scroll = 0;
                rebuildWidgets();
            }).bounds(left + PAD + i * (bw + 2), top + 16, bw, 18).build();
            b.active = s.mode != m;
            addRenderableWidget(b);
        }
        // Catalog tabs
        Tab[] tabs = Tab.values();
        int tw = (panelW - 2 * PAD - (tabs.length - 1) * 2) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            Tab t = tabs[i];
            Button b = Button.builder(Component.literal(t.label), btn -> {
                tab = t;
                scroll = 0;
                rebuildWidgets();
            }).bounds(left + PAD + i * (tw + 2), top + 38, tw, 16).build();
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
            case FURNITURE -> Tab.FURNITURE;
        };
    }

    /** Picking an asset also switches to the matching tool, like in the Sims. */
    private void useTool(Mode m) {
        if (tabFor(s.mode) != tabFor(m)) s.mode = m;
    }

    private boolean realistic() {
        return s.detailed && SimBuildApi.hasDetail();
    }

    private int layout(int y) {
        switch (tab) {
            case THEMES -> {
                if (SimBuildApi.hasDetail()) {
                    y = header(y, "Build quality");
                    int x = left + PAD;
                    x = addTile(x, y, ItemStack.EMPTY, "Blocky", "Classic full-block building", !s.detailed, () -> s.detailed = false);
                    addTile(x, y, ItemStack.EMPTY, SimBuildApi.detail().name(), "Thin walls, real window frames, smooth roofs and detailed furniture",
                            s.detailed, () -> s.detailed = true);
                    y += TILE + 6;
                }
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
                y = toggle(y, "Rooms drawn inside a building match its height", "Match", "Use wall height", () -> s.autoHeight, v -> s.autoHeight = v);
                y = section(y, "Floor material", FloorMat.values(), () -> s.floor, v -> s.floor = v, null);
                y = toggle(y, "Rooms get a floor automatically", "On", "Off", () -> s.autoFloor, v -> s.autoFloor = v);
            }
            case ROOFS -> {
                y = section(y, "Roof shape", RoofStyle.values(), () -> s.roofStyle, v -> s.roofStyle = v, Mode.ROOF);
                y = section(y, "Roof material", RoofMat.values(), () -> s.roof, v -> s.roof = v, Mode.ROOF);
            }
            case WINDOWS -> {
                y = section(y, "Window size (wide x tall)", WindowStyle.values(), () -> s.window, v -> s.window = v, Mode.WINDOW);
                y = section(y, "Glass", Glass.values(), () -> s.glass, v -> s.glass = v, Mode.WINDOW);
                y = section(y, "Decoration", Frame.values(), () -> s.frame, v -> s.frame = v, Mode.WINDOW);
                y = section(y, "Frame, shutter & sill wood", Wood.values(), () -> s.wood, v -> s.wood = v, Mode.WINDOW);
            }
            case DOORS -> {
                y = section(y, "Door type", DoorStyle.values(), () -> s.door, v -> s.door = v, Mode.DOOR);
                y = section(y, "Door material", Wood.values(), () -> s.wood, v -> s.wood = v, Mode.DOOR);
            }
            case FURNITURE -> {
                y = header(y, "Room");
                int x = left + PAD;
                for (Category c : Category.values()) {
                    int w = font.width(c.label) + 10;
                    if (x + w > left + panelW - PAD) { x = left + PAD; y += TILE + GAP; }
                    x = addTile(x, y, ItemStack.EMPTY, c.label, null, category == c, () -> { category = c; scroll = 0; });
                }
                y += TILE + 6;
                List<Furniture> items = FurnitureCatalog.list(category, realistic());
                y = header(y, category.label + " - " + items.size() + " items" + (realistic() ? " (realistic)" : "") + "   R rotates");
                if (items.isEmpty()) {
                    y = header(y, "§7Nothing here yet in this quality - try Blocky.");
                } else {
                    x = left + PAD;
                    for (Furniture f : items) {
                        if (x + TILE > left + panelW - PAD) { x = left + PAD; y += TILE + GAP; }
                        String tip = f.name + "  (" + f.width() + "x" + f.depth() + ", " + f.mount.name().toLowerCase() + ")";
                        x = addTile(x, y, f.icon(s), null, tip, f.id.equals(s.furniture), () -> {
                            s.furniture = f.id;
                            s.mode = Mode.FURNITURE;
                            flash = "Selected " + f.name;
                        });
                    }
                    y += TILE + 6;
                }
                y = section(y, "Wood", FurnWood.values(), () -> s.furnWood, v -> s.furnWood = v, Mode.FURNITURE);
                y = section(y, "Fabric colour", Fabric.values(), () -> s.fabric, v -> s.fabric = v, Mode.FURNITURE);
            }
        }
        return y;
    }

    private int toggle(int y, String title, String on, String off, Supplier<Boolean> get, Consumer<Boolean> set) {
        y = header(y, title);
        int x = left + PAD;
        x = addTile(x, y, ItemStack.EMPTY, on, null, get.get(), () -> set.accept(true));
        addTile(x, y, ItemStack.EMPTY, off, null, !get.get(), () -> set.accept(false));
        return y + TILE + 6;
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
            ItemStack icon = v.icon();
            String text = labelled ? v.label() : (icon.isEmpty() ? v.label() : null);
            int w = tileWidth(icon, text);
            if (x + w > left + panelW - PAD) {
                x = left + PAD;
                y += TILE + GAP;
            }
            x = addTile(x, y, icon, text, v.label(), get.get() == v, () -> click.accept(v));
        }
        return y + TILE + 6;
    }

    private int tileWidth(ItemStack icon, String text) {
        return text == null ? TILE : (icon.isEmpty() ? 0 : 18) + font.width(text) + 10;
    }

    private int addTile(int x, int y, ItemStack icon, String text, String tooltip, boolean selected, Runnable click) {
        int w = tileWidth(icon, text);
        tiles.add(new Tile(x, y, w, icon, text, tooltip, selected, click));
        return x + w + GAP;
    }

    private int contentY() {
        return top + CONTENT_TOP - scroll;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        g.fill(left, top, left + panelW, top + panelH, 0xE0141820);
        g.renderOutline(left, top, panelW, panelH, 0xFF3A6EA5);
        g.drawCenteredString(font, "§b§lSimBuild§r  Build Catalog" + (realistic() ? "  §d[Realistic]" : ""),
                left + panelW / 2, top + 4, 0xFFFFFF);

        int viewTop = top + CONTENT_TOP, viewBottom = viewTop + viewH;
        g.enableScissor(left, viewTop - 2, left + panelW, viewBottom);
        int oy = contentY();
        for (Header h : headers) g.drawString(font, h.text, h.x, h.y + oy, 0xFFC8D6E5);

        Tile hovered = null;
        for (Tile t : tiles) {
            int ty = t.y + oy;
            if (ty + TILE < viewTop - 2 || ty > viewBottom) continue;
            boolean hover = mouseY >= viewTop && mouseY < viewBottom && mouseX >= t.x && mouseX < t.x + t.w && mouseY >= ty && mouseY < ty + TILE;
            if (hover) hovered = t;
            g.fill(t.x, ty, t.x + t.w, ty + TILE, t.selected ? 0xC0305A30 : 0xA0000000);
            g.renderOutline(t.x, ty, t.w, TILE, t.selected ? 0xFFFFD34D : hover ? 0xFFFFFFFF : 0xFF4A4F58);
            int tx = t.x + 5;
            if (!t.icon.isEmpty()) {
                g.renderItem(t.icon, t.text == null ? t.x + 2 : t.x + 3, ty + 2);
                tx = t.x + 21;
            }
            if (t.text != null) g.drawString(font, t.text, tx, ty + 6, t.selected ? 0xFFFFD34D : 0xFFFFFFFF);
        }
        g.disableScissor();

        if (contentH > viewH) {
            int barH = Math.max(12, viewH * viewH / contentH);
            int barY = viewTop + (viewH - barH) * scroll / Math.max(1, contentH - viewH);
            g.fill(left + panelW - 5, viewTop, left + panelW - 3, viewBottom, 0x40FFFFFF);
            g.fill(left + panelW - 5, barY, left + panelW - 3, barY + barH, 0xC0FFFFFF);
        }

        g.drawString(font, "§7Tool: §f" + s.mode.label() + (flash.isEmpty() ? "" : "   §a" + flash),
                left + PAD, top + panelH - 13, 0xFFFFFF);

        super.render(g, mouseX, mouseY, partialTick);
        if (hovered != null && hovered.tooltip != null) g.renderTooltip(font, Component.literal(hovered.tooltip), mouseX, mouseY);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (contentH <= viewH) return false;
        scroll = Math.max(0, Math.min(contentH - viewH, scroll - (int) (delta * 16)));
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        int viewTop = top + CONTENT_TOP;
        if (my < viewTop || my >= viewTop + viewH) return false;
        int oy = contentY();
        for (Tile t : tiles) {
            if (mx >= t.x && mx < t.x + t.w && my >= t.y + oy && my < t.y + oy + TILE) {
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

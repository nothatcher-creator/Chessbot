package com.simbuild.client;

import com.simbuild.api.SimBuildApi;
import com.simbuild.blueprint.BlueprintFurniture;
import com.simbuild.build.Builder;
import com.simbuild.build.BuildSettings;
import com.simbuild.build.Palette;
import com.simbuild.build.Palette.*;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.Furniture.Category;
import com.simbuild.furniture.FurnitureCatalog;
import com.simbuild.net.Network;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The Sims-style "Build/Buy" catalog. Tools down the left, catalog tabs across the top,
 * a live 3D preview on the right that follows whatever you hover.
 */
public class BuildScreen extends Screen {
    enum Tab {
        STYLE("Style"), WALLS("Walls"), FLOORS("Floors"), ROOFS("Roofs"), WINDOWS("Windows"), DOORS("Doors"), FURNITURE("Furniture");
        final String label;
        Tab(String label) { this.label = label; }
    }

    private static Tab tab = Tab.STYLE;
    private static Category category = Category.LIVING;
    private static String query = "";
    private static final int PAD = 6, TILE = 20, GAP = 2, TOOL_W = 84, PREVIEW_W = 150, HEADER = 20;

    // colours
    private static final int BG = 0xF0101620, PANEL = 0xC0182230, ACCENT = 0xFF4FA3E0, GOLD = 0xFFFFD34D, MUTED = 0xFF8A9BB0;

    /** A clickable tile. {@code apply} changes settings (and is also run on a copy to preview on hover). */
    private record Tile(int x, int y, int w, ItemStack icon, String text, String tooltip, boolean selected,
                        Consumer<BuildSettings> apply, Furniture furniture, boolean preview) {}
    private record Header(int x, int y, String text) {}

    private final List<Tile> tiles = new ArrayList<>();
    private final List<Header> headers = new ArrayList<>();
    private int left, top, W, H, contentX, contentW, contentTop, contentH, viewH, scroll;
    private int previewX, previewY, previewH;
    private EditBox search;
    private String flash = "";
    private float yaw = 35, pitch = 25;
    private boolean draggingPreview;

    private final BuildSettings s = ClientBuild.SETTINGS;
    /** Cache of built previews keyed by settings. */
    private static final Map<String, Map<BlockPos, BlockState>> PREVIEWS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Map<BlockPos, BlockState>> e) {
            return size() > 40;
        }
    };

    public BuildScreen() {
        super(Component.literal("SimBuild Catalog"));
    }

    @Override
    protected void init() {
        W = Math.min(width - 8, 620);
        H = Math.min(height - 8, 380);
        left = (width - W) / 2;
        top = (height - H) / 2;
        contentX = left + PAD + TOOL_W + PAD;
        previewX = left + W - PAD - PREVIEW_W;
        contentW = previewX - PAD - contentX;
        contentTop = top + HEADER + 22;
        previewY = top + HEADER + 4;
        previewH = Math.min(170, H - HEADER - 90);

        if (tab == Tab.FURNITURE) {
            search = new EditBox(font, contentX, contentTop, contentW, 14, Component.literal("Search"));
            search.setHint(Component.literal("⌕ Search furniture...").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            search.setValue(query);
            search.setResponder(v -> {
                query = v;
                scroll = 0;
                layout();
            });
            addRenderableWidget(search);
            contentTop += 18;
        } else {
            search = null;
        }
        viewH = top + H - 16 - contentTop;
        layout();
    }

    private void layout() {
        tiles.clear();
        headers.clear();
        contentH = build(0);
        scroll = Math.max(0, Math.min(scroll, contentH - viewH));
    }

    private boolean realistic() {
        return s.detailed && SimBuildApi.hasDetail();
    }

    // ------------------------------------------------------------------ content

    private int build(int y) {
        switch (tab) {
            case STYLE -> {
                if (SimBuildApi.hasDetail()) {
                    y = header(y, "Build quality");
                    int x = contentX;
                    x = text(x, y, "Blocky", "Classic full-block building", !s.detailed, c -> c.detailed = false);
                    text(x, y, SimBuildApi.detail().name(), "Thin walls, real window frames, smooth roofs, detailed furniture", s.detailed, c -> c.detailed = true);
                    y += TILE + 6;
                }
                y = header(y, "Style packs - one click sets everything");
                y = flow(y, Theme.values(), c -> null, (c, t) -> c.applyTheme(t), true);
                y = header(y, "Weathering - mix in mossy, cracked and aged blocks");
                int x = contentX;
                String[] names = {"None", "Light", "Medium", "Heavy"};
                for (int i = 0; i < 4; i++) {
                    final int v = i;
                    x = text(x, y, names[i], null, s.weathering == i, c -> c.weathering = v);
                }
                y += TILE + 6;
            }
            case WALLS -> {
                y = section(y, "Wall material", WallMat.values(), c -> c.wall, (c, v) -> c.wall = v, Mode.ROOM);
                y = section(y, "Corner posts", Trim.values(), c -> c.trim, (c, v) -> c.trim = v, Mode.ROOM);
                y = header(y, "Wall height");
                int x = contentX;
                for (int h = BuildSettings.MIN_HEIGHT; h <= BuildSettings.MAX_HEIGHT; h++) {
                    final int hh = h;
                    if (x + 22 > contentX + contentW) { x = contentX; y += TILE + GAP; }
                    x = text(x, y, String.valueOf(h), h + " blocks high", s.height == h, c -> c.height = hh);
                }
                y += TILE + 6;
                y = toggle(y, "Two-tone: bottom row in a second material", c -> c.twoTone, (c, v) -> c.twoTone = v);
                if (s.twoTone) y = section(y, "Lower wall material", WallMat.values(), c -> c.wall2, (c, v) -> c.wall2 = v, Mode.ROOM);
                y = toggle(y, "Beam along the top of the wall", c -> c.topBand, (c, v) -> c.topBand = v);
                y = section(y, "Foundation", Foundation.values(), c -> c.foundation, (c, v) -> c.foundation = v, Mode.ROOM);
                y = toggle(y, "Rooms inside a building match its height", c -> c.autoHeight, (c, v) -> c.autoHeight = v);
            }
            case FLOORS -> {
                y = section(y, "Floor material", FloorMat.values(), c -> c.floor, (c, v) -> c.floor = v, null);
                y = section(y, "Pattern", FloorPattern.values(), c -> c.floorPattern, (c, v) -> c.floorPattern = v, null);
                if (s.floorPattern != FloorPattern.SOLID)
                    y = section(y, "Second material", FloorMat.values(), c -> c.floor2, (c, v) -> c.floor2 = v, null);
                y = toggle(y, "Rooms get a floor automatically", c -> c.autoFloor, (c, v) -> c.autoFloor = v);
                y = toggle(y, "Rooms get a ceiling (the floor of the next storey)", c -> c.ceiling, (c, v) -> c.ceiling = v);
            }
            case ROOFS -> {
                y = section(y, "Roof shape", RoofStyle.values(), c -> c.roofStyle, (c, v) -> c.roofStyle = v, Mode.ROOF);
                y = section(y, "Roof material", RoofMat.values(), c -> c.roof, (c, v) -> c.roof = v, Mode.ROOF);
                y = header(y, "Overhang");
                int x = contentX;
                String[] names = {"None", "1 block", "2 blocks"};
                for (int i = 0; i < 3; i++) {
                    final int v = i;
                    x = text(x, y, names[i], null, s.overhang == i, c -> { c.overhang = v; c.mode = Mode.ROOF; });
                }
                y += TILE + 6;
                y = toggle(y, "Chimney", c -> c.chimney, (c, v) -> c.chimney = v);
            }
            case WINDOWS -> {
                y = section(y, "Size (wide x tall)", WindowStyle.values(), c -> c.window, (c, v) -> c.window = v, Mode.WINDOW);
                y = section(y, "Glass", Glass.values(), c -> c.glass, (c, v) -> c.glass = v, Mode.WINDOW);
                y = section(y, "Decoration", Frame.values(), c -> c.frame, (c, v) -> c.frame = v, Mode.WINDOW);
                y = section(y, "Frame, shutter & sill wood", Wood.values(), c -> c.wood, (c, v) -> c.wood = v, Mode.WINDOW);
                y = header(y, "Height from where you click");
                int x = contentX;
                for (int i = -1; i <= 2; i++) {
                    final int v = i;
                    x = text(x, y, (i > 0 ? "+" : "") + i, null, s.windowRaise == i, c -> { c.windowRaise = v; c.mode = Mode.WINDOW; });
                }
                y += TILE + 6;
            }
            case DOORS -> {
                y = section(y, "Door type", DoorStyle.values(), c -> c.door, (c, v) -> c.door = v, Mode.DOOR);
                y = section(y, "Material", Wood.values(), c -> c.wood, (c, v) -> c.wood = v, Mode.DOOR);
                y = section(y, "Extras", DoorExtra.values(), c -> c.doorExtra, (c, v) -> c.doorExtra = v, Mode.DOOR);
            }
            case FURNITURE -> y = furniture(y);
        }
        return y;
    }

    private int furniture(int y) {
        List<Furniture> items;
        if (!query.isBlank()) {
            items = FurnitureCatalog.search(query, realistic());
            y = header(y, items.size() + " results for \"" + query + "\"");
        } else {
            int x = contentX;
            for (Category c : Category.values()) {
                int w = font.width(c.label) + 10;
                if (x + w > contentX + contentW) { x = contentX; y += TILE + GAP; }
                Category cc = c;
                tiles.add(new Tile(x, y, w, ItemStack.EMPTY, c.label, null, category == c, st -> {
                    category = cc;
                    scroll = 0;
                }, null, false));
                x += w + GAP;
            }
            y += TILE + 6;
            items = FurnitureCatalog.list(category, realistic());
            y = header(y, category.label + " · " + items.size() + " items" + (realistic() ? " (realistic)" : ""));
        }
        if (items.isEmpty()) {
            y = header(y, category == Category.SAVED && query.isBlank()
                    ? "§7Nothing saved yet - use the Save tool to drag a box around a build."
                    : "§7Nothing here" + (realistic() ? " in Realistic - try Blocky" : "") + ".");
        } else {
            int x = contentX;
            for (Furniture f : items) {
                if (x + TILE > contentX + contentW) { x = contentX; y += TILE + GAP; }
                String tip = f.name + "  §7" + f.width() + "x" + f.depth() + "x" + f.height()
                        + (f.mount == Furniture.Mount.FLOOR ? "" : ", " + f.mount.name().toLowerCase());
                tiles.add(new Tile(x, y, TILE, f.icon(s), null, tip, f.id.equals(s.furniture), c -> {
                    c.furniture = f.id;
                    c.mode = Mode.FURNITURE;
                }, f, true));
                x += TILE + GAP;
            }
            y += TILE + 6;
        }
        y = section(y, "Wood", FurnWood.values(), c -> c.furnWood, (c, v) -> c.furnWood = v, Mode.FURNITURE);
        y = section(y, "Fabric colour", Fabric.values(), c -> c.fabric, (c, v) -> c.fabric = v, Mode.FURNITURE);
        y = header(y, "Variation");
        int x = contentX;
        x = text(x, y, "↻ Turn " + s.rotation * 90 + "°", "Rotate (R)", false, c -> c.rotation = (c.rotation + 1) % 4);
        x = text(x, y, "Mirror", "Flip left/right (M)", s.mirror, c -> c.mirror = !c.mirror);
        text(x, y, "Random colour", "New fabric colour after every placement", s.randomColor, c -> c.randomColor = !c.randomColor);
        return y + TILE + 6;
    }

    // ------------------------------------------------------------------ tile helpers

    private int header(int y, String text) {
        headers.add(new Header(contentX, y, text));
        return y + 11;
    }

    private int text(int x, int y, String text, String tip, boolean selected, Consumer<BuildSettings> apply) {
        int w = font.width(text) + 10;
        tiles.add(new Tile(x, y, w, ItemStack.EMPTY, text, tip, selected, apply, null, true));
        return x + w + GAP;
    }

    private interface Setter<T> { void set(BuildSettings s, T v); }

    private int toggle(int y, String title, Function<BuildSettings, Boolean> get, Setter<Boolean> set) {
        y = header(y, title);
        int x = contentX;
        x = text(x, y, "On", null, get.apply(s), c -> set.set(c, true));
        text(x, y, "Off", null, !get.apply(s), c -> set.set(c, false));
        return y + TILE + 6;
    }

    private <T extends Enum<T> & Palette.Option> int section(int y, String title, T[] values, Function<BuildSettings, T> get, Setter<T> set, Mode tool) {
        y = header(y, title);
        return flow(y, values, get, (c, v) -> {
            set.set(c, v);
            if (tool != null && tabFor(c.mode) != tabFor(tool)) c.mode = tool;
        }, false);
    }

    private <T extends Enum<T> & Palette.Option> int flow(int y, T[] values, Function<BuildSettings, T> get, Setter<T> set, boolean labelled) {
        int x = contentX;
        T current = get.apply(s);
        for (T v : values) {
            ItemStack icon = v.icon();
            String text = labelled ? v.label() : (icon.isEmpty() ? v.label() : null);
            int w = text == null ? TILE : (icon.isEmpty() ? 0 : 18) + font.width(text) + 10;
            if (x + w > contentX + contentW) { x = contentX; y += TILE + GAP; }
            tiles.add(new Tile(x, y, w, icon, text, v.label(), current == v, c -> set.set(c, v), null, true));
            x += w + GAP;
        }
        return y + TILE + 6;
    }

    private static Tab tabFor(Mode m) {
        return switch (m) {
            case ROOM, WALL -> Tab.WALLS;
            case FLOOR -> Tab.FLOORS;
            case ROOF -> Tab.ROOFS;
            case WINDOW -> Tab.WINDOWS;
            case DOOR -> Tab.DOORS;
            case FURNITURE, SAVE -> Tab.FURNITURE;
            case EDIT -> tab;
        };
    }

    private static String toolHelp(Mode m) {
        return switch (m) {
            case ROOM -> "Hold right-click and drag out a room. Draw inside a house for inner rooms.";
            case WALL -> "Hold right-click and drag a straight wall.";
            case FLOOR -> "Drag across the ground to re-floor it with your pattern.";
            case ROOF -> "Right-click any wall of a building - the roof sizes itself.";
            case WINDOW -> "Right-click the side of a wall.";
            case DOOR -> "Right-click the side of a wall. Doors snap to the floor.";
            case FURNITURE -> "Right-click the floor, a wall or a ceiling. R rotates, M mirrors.";
            case EDIT -> "Right-click anything you've built to repaint, re-floor, rotate or remove it.";
            case SAVE -> "Drag a box around a build to save it to My Builds.";
        };
    }

    // ------------------------------------------------------------------ preview

    private Map<BlockPos, BlockState> previewFor(BuildSettings c, Furniture f) {
        String key = f != null ? "f|" + f.id + "|" + c.furnWood + "|" + c.fabric + "|" + c.mirror
                : "h|" + Arrays.toString(c.toArray());
        return PREVIEWS.computeIfAbsent(key, k -> {
            if (f != null) return f.previewBlocks(BlockPos.ZERO, Direction.SOUTH, c);
            try {
                return new LinkedHashMap<>(Builder.sampleHouse(c).blocks);
            } catch (RuntimeException e) {
                return Map.of();
            }
        });
    }

    private void drawPreview(GuiGraphics g, Tile hovered, float pt) {
        g.fill(previewX, previewY, previewX + PREVIEW_W, previewY + previewH, PANEL);
        g.renderOutline(previewX, previewY, PREVIEW_W, previewH, 0xFF2A3A50);
        BuildSettings c = s;
        Furniture f = null;
        if (hovered != null && hovered.preview) {
            c = s.copy();
            hovered.apply.accept(c);
            f = hovered.furniture;
        }
        boolean furnitureView = tab == Tab.FURNITURE || c.mode == Mode.FURNITURE;
        if (furnitureView && f == null) f = FurnitureCatalog.byId(c.furniture);
        if (!draggingPreview) yaw += pt * 0.6f;

        String title, sub;
        if (furnitureView && f != null) {
            Map<BlockPos, BlockState> blocks = previewFor(c, f);
            if (blocks.isEmpty()) {
                // realistic (LittleTiles) items: show a big icon instead
                g.pose().pushPose();
                g.pose().translate(previewX + PREVIEW_W / 2f - 24, previewY + previewH / 2f - 24, 0);
                g.pose().scale(3, 3, 1);
                g.renderItem(f.icon(c), 0, 0);
                g.pose().popPose();
            } else {
                MiniRender.draw(g, blocks, previewX, previewY, PREVIEW_W, previewH, yaw, pitch, 1f);
            }
            title = f.name;
            sub = f.width() + " x " + f.depth() + " x " + f.height() + (f instanceof BlueprintFurniture bp ? "  by " + bp.blueprint.author : "");
        } else {
            MiniRender.draw(g, previewFor(c, null), previewX, previewY, PREVIEW_W, previewH, yaw, pitch, 1f);
            title = c.wall.label() + " house";
            sub = c.roofStyle.label() + " " + c.roof.label() + " roof";
        }
        int ty = previewY + previewH + 4;
        g.drawString(font, title, previewX + 2, ty, 0xFFFFFFFF);
        g.drawString(font, sub, previewX + 2, ty + 10, MUTED);
        if (realistic() && !furnitureView) g.drawString(font, "§dRealistic builds look finer", previewX + 2, ty + 20, 0xFFFFFFFF);
        g.drawString(font, "§8drag to spin", previewX + PREVIEW_W - font.width("drag to spin") - 2, previewY + previewH - 10, 0xFFFFFFFF);

        // delete button for saved builds
        if (f instanceof BlueprintFurniture && f.id.equals(s.furniture) && hovered == null) {
            int by = ty + 34;
            g.fill(previewX, by, previewX + 70, by + 16, 0xC0802020);
            g.drawString(font, "Delete build", previewX + 5, by + 4, 0xFFFFFFFF);
        }
    }

    private boolean overDelete(double mx, double my) {
        Furniture f = FurnitureCatalog.byId(s.furniture);
        int by = previewY + previewH + 4 + 34;
        return f instanceof BlueprintFurniture && mx >= previewX && mx < previewX + 70 && my >= by && my < by + 16;
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(left, top, left + W, top + H, BG);
        g.renderOutline(left, top, W, H, ACCENT);
        g.fill(left, top, left + W, top + HEADER, 0xFF14304C);
        g.drawString(font, "§lSimBuild", left + 8, top + 6, 0xFF9FD4FF);
        g.drawString(font, "Build Catalog" + (realistic() ? "  §d✦ Realistic" : ""), left + 62, top + 6, 0xFFFFFFFF);
        String keys = "B close · Z undo";
        g.drawString(font, keys, left + W - font.width(keys) - 8, top + 6, MUTED);

        // tools
        int ty = top + HEADER + 4;
        String toolHover = null;
        for (Mode m : Mode.values()) {
            boolean sel = s.mode == m, over = mx >= left + PAD && mx < left + PAD + TOOL_W && my >= ty && my < ty + 20;
            g.fill(left + PAD, ty, left + PAD + TOOL_W, ty + 20, sel ? 0xE0305A80 : over ? 0x80304050 : 0x60000000);
            if (sel) g.fill(left + PAD, ty, left + PAD + 2, ty + 20, GOLD);
            g.renderItem(m.icon(), left + PAD + 4, ty + 2);
            g.drawString(font, m.label(), left + PAD + 24, ty + 6, sel ? GOLD : 0xFFFFFFFF);
            if (over) toolHover = toolHelp(m);
            ty += 22;
        }

        // tabs
        int tx = contentX, tw = (contentW - (Tab.values().length - 1) * 2) / Tab.values().length;
        for (Tab t : Tab.values()) {
            boolean sel = tab == t, over = mx >= tx && mx < tx + tw && my >= top + HEADER + 4 && my < top + HEADER + 20;
            g.fill(tx, top + HEADER + 4, tx + tw, top + HEADER + 20, sel ? ACCENT : over ? 0xA0304A66 : 0x80203040);
            g.drawCenteredString(font, t.label, tx + tw / 2, top + HEADER + 8, sel ? 0xFF0B1A2A : 0xFFFFFFFF);
            tx += tw + 2;
        }

        // content
        int viewTop = contentTop;
        g.enableScissor(contentX - 1, viewTop - 1, contentX + contentW + 1, viewTop + viewH);
        int oy = viewTop - scroll;
        for (Header h : headers) g.drawString(font, h.text, h.x, h.y + oy, 0xFFC8D6E5);
        Tile hovered = null;
        for (Tile t : tiles) {
            int y = t.y + oy;
            if (y + TILE < viewTop || y > viewTop + viewH) continue;
            boolean over = my >= viewTop && my < viewTop + viewH && mx >= t.x && mx < t.x + t.w && my >= y && my < y + TILE;
            if (over) hovered = t;
            g.fill(t.x, y, t.x + t.w, y + TILE, t.selected ? 0xD0284A2C : over ? 0xC0263A52 : 0xA0000000);
            g.renderOutline(t.x, y, t.w, TILE, t.selected ? GOLD : over ? 0xFFFFFFFF : 0xFF3A4452);
            int textX = t.x + 5;
            if (!t.icon.isEmpty()) {
                g.renderItem(t.icon, t.text == null ? t.x + 2 : t.x + 3, y + 2);
                textX = t.x + 21;
            }
            if (t.text != null) g.drawString(font, t.text, textX, y + 6, t.selected ? GOLD : 0xFFFFFFFF);
        }
        g.disableScissor();
        if (contentH > viewH) {
            int barH = Math.max(12, viewH * viewH / contentH);
            int barY = viewTop + (viewH - barH) * scroll / Math.max(1, contentH - viewH);
            g.fill(contentX + contentW + 2, viewTop, contentX + contentW + 4, viewTop + viewH, 0x40FFFFFF);
            g.fill(contentX + contentW + 2, barY, contentX + contentW + 4, barY + barH, 0xC0FFFFFF);
        }

        drawPreview(g, hovered, pt);

        // footer
        String foot = toolHover != null ? toolHover : flash.isEmpty() ? toolHelp(s.mode) : "§a" + flash;
        g.fill(left, top + H - 14, left + W, top + H, 0x80000000);
        g.drawString(font, foot, left + 8, top + H - 11, MUTED);

        super.render(g, mx, my, pt);
        if (hovered != null && hovered.tooltip != null) g.renderTooltip(font, Component.literal(hovered.tooltip), mx, my);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        // tools
        int ty = top + HEADER + 4;
        for (Mode m : Mode.values()) {
            if (mx >= left + PAD && mx < left + PAD + TOOL_W && my >= ty && my < ty + 20) {
                s.mode = m;
                if (m != Mode.EDIT) setTab(tabFor(m));
                flash = "";
                return true;
            }
            ty += 22;
        }
        // tabs
        int tx = contentX, tw = (contentW - (Tab.values().length - 1) * 2) / Tab.values().length;
        for (Tab t : Tab.values()) {
            if (mx >= tx && mx < tx + tw && my >= top + HEADER + 4 && my < top + HEADER + 20) {
                setTab(t);
                return true;
            }
            tx += tw + 2;
        }
        if (overDelete(mx, my)) {
            Network.CHANNEL.sendToServer(new Network.DeletePacket(s.furniture));
            flash = "Deleting...";
            return true;
        }
        if (mx >= previewX && mx < previewX + PREVIEW_W && my >= previewY && my < previewY + previewH) {
            draggingPreview = true;
            return true;
        }
        if (my < contentTop || my >= contentTop + viewH) return false;
        int oy = contentTop - scroll;
        for (Tile t : tiles) {
            if (mx >= t.x && mx < t.x + t.w && my >= t.y + oy && my < t.y + oy + TILE) {
                t.apply.accept(s);
                flash = t.furniture != null ? "Selected " + t.furniture.name + " - right-click to place" : "";
                layout();
                return true;
            }
        }
        return false;
    }

    private void setTab(Tab t) {
        if (tab != t) {
            tab = t;
            scroll = 0;
            rebuildWidgets();
        }
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingPreview) {
            yaw += (float) dx * 2;
            pitch = Math.max(-10, Math.min(80, pitch + (float) dy));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        draggingPreview = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (contentH <= viewH) return false;
        scroll = Math.max(0, Math.min(contentH - viewH, scroll - (int) (delta * 18)));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (search != null && search.isFocused()) {
            if (key == 256) { onClose(); return true; }
            return search.keyPressed(key, scan, mods) || search.canConsumeInput() || super.keyPressed(key, scan, mods);
        }
        if (ClientModEvents.CATALOG.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void tick() {
        // saved builds can arrive while the screen is open
        if (tab == Tab.FURNITURE && category == Category.SAVED && minecraft != null && minecraft.level != null
                && minecraft.level.getGameTime() % 10 == 0) layout();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

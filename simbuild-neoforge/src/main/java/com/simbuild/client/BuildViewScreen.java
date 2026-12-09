package com.simbuild.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.simbuild.build.BuildSettings;
import com.simbuild.build.Palette;
import com.simbuild.build.Palette.*;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.Furniture.Category;
import com.simbuild.furniture.FurnitureCatalog;
import com.simbuild.net.Network;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Build Mode overlay: the world stays visible, the mouse builds, and a Sims-style bar along the
 * bottom has the tools, a quick strip of materials/items for the current tool, and Undo/Redo/Catalog.
 */
public class BuildViewScreen extends Screen {
    @Override
    public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {}

    private static final int BAR_H = 56, TOOL = 20, ITEM = 22;
    private static int stripScroll;
    private static Category stripCategory = Category.LIVING;
    private long lastNanos = System.nanoTime();

    private record Btn(int x, int y, int w, int h, ItemStack icon, String text, String tip, boolean selected, Runnable run, Furniture furniture) {
        Btn(int x, int y, int w, int h, ItemStack icon, String text, String tip, boolean selected, Runnable run) {
            this(x, y, w, h, icon, text, tip, selected, run, null);
        }
    }
    private final List<Btn> buttons = new ArrayList<>();
    private int barTop, stripX, stripW;

    private final BuildSettings s = ClientBuild.SETTINGS;

    public BuildViewScreen() {
        super(Component.literal("Build Mode"));
    }

    @Override
    protected void init() {
        BuildView.leftDown = false;
    }

    @Override
    public void removed() {
        BuildView.leftDown = false;
    }

    @Override
    public void onClose() {
        BuildView.exit();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ bar layout

    private void layoutBar() {
        buttons.clear();
        barTop = height - BAR_H;
        // tools, two rows
        Mode[] modes = Mode.values();
        int perRow = (modes.length + 1) / 2;
        for (int i = 0; i < modes.length; i++) {
            Mode m = modes[i];
            int x = 6 + (i % perRow) * (TOOL + 2), y = barTop + 6 + (i / perRow) * (TOOL + 2);
            buttons.add(new Btn(x, y, TOOL, TOOL, m.icon(), null, m.label(), s.mode == m, () -> {
                s.mode = m;
                stripScroll = 0;
            }));
        }
        int toolsW = 6 + perRow * (TOOL + 2) + 6;

        // right-hand buttons
        int rx = width - 6;
        rx -= TOOL;
        buttons.add(new Btn(rx, barTop + 6, TOOL, TOOL, new ItemStack(Items.BARRIER), null, "Leave Build Mode (G / Esc)", false, BuildView::exit));
        rx -= TOOL + 2;
        buttons.add(new Btn(rx, barTop + 6, TOOL, TOOL, new ItemStack(Items.BOOK), null, "Full catalog (B)", false,
                () -> minecraft.setScreen(new BuildScreen())));
        int rx2 = width - 6 - TOOL;
        buttons.add(new Btn(rx2, barTop + 6 + TOOL + 2, TOOL, TOOL, new ItemStack(Items.CLOCK), null, "Redo (Y)", false,
                () -> Network.CHANNEL.sendToServer(new Network.RedoPacket())));
        rx2 -= TOOL + 2;
        buttons.add(new Btn(rx2, barTop + 6 + TOOL + 2, TOOL, TOOL, new ItemStack(Items.RECOVERY_COMPASS), null, "Undo (Z)", false,
                () -> Network.CHANNEL.sendToServer(new Network.UndoPacket())));
        int rightW = 2 * (TOOL + 2) + 8;

        // quick strip for the current tool
        stripX = toolsW + 14;
        stripW = width - rightW - 14 - stripX;
        List<Btn> items = stripItems();
        int perPage = Math.max(1, stripW / (ITEM + 2));
        stripScroll = Math.max(0, Math.min(stripScroll, Math.max(0, items.size() - perPage)));
        int x = stripX;
        for (int i = stripScroll; i < items.size() && i < stripScroll + perPage; i++) {
            Btn b = items.get(i);
            int w = b.text != null ? Math.max(ITEM, font.width(b.text) + 8) : ITEM;
            if (x + w > stripX + stripW) break;
            buttons.add(new Btn(x, barTop + 22, w, ITEM, b.icon, b.text, b.tip, b.selected, b.run, b.furniture));
            x += w + 2;
        }
        if (stripScroll > 0) buttons.add(new Btn(stripX - 12, barTop + 22, 10, ITEM, ItemStack.EMPTY, "<", "More", false, () -> stripScroll -= perPage));
        if (stripScroll + perPage < items.size())
            buttons.add(new Btn(stripX + stripW + 2, barTop + 22, 10, ITEM, ItemStack.EMPTY, ">", "More", false, () -> stripScroll += perPage));
        if (s.mode == Mode.FURNITURE) {
            buttons.add(new Btn(stripX, barTop + 6, 12, 12, ItemStack.EMPTY, "<", "Previous room", false, () -> cycleCategory(-1)));
            buttons.add(new Btn(stripX + 14 + font.width(stripCategory.label) + 8, barTop + 6, 12, 12, ItemStack.EMPTY, ">", "Next room", false,
                    () -> cycleCategory(1)));
        }
    }

    private void cycleCategory(int dir) {
        stripCategory = Palette.get(Category.values(), stripCategory.ordinal() + dir);
        stripScroll = 0;
    }

    private <T extends Enum<T> & Palette.Option> void options(List<Btn> out, T[] values, T current, java.util.function.Consumer<T> set) {
        for (T v : values) {
            ItemStack icon = v.icon();
            out.add(new Btn(0, 0, 0, 0, icon, icon.isEmpty() ? v.label() : null, v.label(), v == current, () -> set.accept(v)));
        }
    }

    private List<Btn> stripItems() {
        List<Btn> out = new ArrayList<>();
        switch (s.mode) {
            case ROOM, WALL -> options(out, WallMat.values(), s.wall, v -> s.wall = v);
            case FLOOR -> options(out, FloorMat.values(), s.floor, v -> s.floor = v);
            case ROOF -> {
                options(out, RoofStyle.values(), s.roofStyle, v -> s.roofStyle = v);
                options(out, RoofMat.values(), s.roof, v -> s.roof = v);
            }
            case WINDOW -> {
                options(out, WindowStyle.values(), s.window, v -> s.window = v);
                options(out, Glass.values(), s.glass, v -> s.glass = v);
            }
            case DOOR -> {
                options(out, DoorStyle.values(), s.door, v -> s.door = v);
                options(out, Wood.values(), s.wood, v -> s.wood = v);
            }
            case STAIRS -> options(out, RoofMat.values(), s.stairMat, v -> s.stairMat = v);
            case FENCE -> options(out, FenceMat.values(), s.fence, v -> s.fence = v);
            case ROAD -> options(out, RoadMat.values(), s.road, v -> s.road = v);
            case TOWN -> options(out, TownStyle.values(), s.townStyle, v -> s.townStyle = v);
            case IMAGE -> options(out, WallMat.values(), s.wall, v -> s.wall = v);
            case LAND -> options(out, LandAction.values(), s.land, v -> s.land = v);
            case SIGN -> {
                options(out, SignStyle.values(), s.sign, v -> s.sign = v);
                options(out, Fabric.values(), s.fabric, v -> s.fabric = v);
            }
            case HOUSE -> {
                options(out, HouseKit.values(), s.kit, v -> s.kit = v);
                options(out, Theme.values(), null, s::applyTheme);
            }
            case FURNITURE -> {
                for (Furniture f : FurnitureCatalog.list(stripCategory, s.detailed && com.simbuild.api.SimBuildApi.hasDetail())) {
                    out.add(new Btn(0, 0, 0, 0, f.icon(s), null, f.name, f.id.equals(s.furniture), () -> s.furniture = f.id, f));
                }
            }
            default -> {}
        }
        return out;
    }

    // ------------------------------------------------------------------ camera movement

    private void moveCamera() {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - lastNanos) / 1e9);
        lastNanos = now;
        long win = minecraft.getWindow().getWindow();
        double speed = (6 + BuildView.dist * 0.8) * dt;
        double ahead = 0, right = 0;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_W) || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_UP)) ahead += speed;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_S) || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_DOWN)) ahead -= speed;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_D) || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT)) right += speed;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_A) || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT)) right -= speed;
        if (ahead != 0 || right != 0) BuildView.pan(right, ahead);
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_Q)) BuildView.yaw -= (float) (90 * dt);
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_E)) BuildView.yaw += (float) (90 * dt);
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        moveCamera();
        BuildView.mouseX = mx;
        BuildView.mouseY = my;
        layoutBar();

        // top: status + controls
        String status = ClientBuild.status;
        String hint = "B catalog \u00b7 WASD move · Q/E turn · scroll zoom · right-drag look · PgUp/PgDn level · R rotate · G exit";
        int tw = Math.max(font.width(hint), font.width(status)) + 16;
        boolean paper = Ui.paper();
        if (paper) {
            Ui.sheet(g, width / 2 - tw / 2, 3, tw, status.isEmpty() ? 17 : 28);
            Ui.centred(g, font, hint, width / 2, 8, Ui.muted());
            if (!status.isEmpty()) Ui.centred(g, font, status, width / 2, 19, ClientBuild.statusBad ? 0xFFB02020 : 0xFF8A5A00);
        } else {
            g.fill(width / 2 - tw / 2, 4, width / 2 + tw / 2, status.isEmpty() ? 18 : 29, 0xA0101620);
            g.drawCenteredString(font, "§7" + hint, width / 2, 8, 0xFFFFFFFF);
            if (!status.isEmpty()) g.drawCenteredString(font, status, width / 2, 19, ClientBuild.statusBad ? 0xFFFF6060 : 0xFFFFD34D);
        }

        // bottom bar
        if (paper) {
            Ui.window(g, 2, barTop + 2, width - 4, height - barTop + 8);
        } else {
            g.fill(0, barTop, width, height, 0xE0101620);
            g.fill(0, barTop, width, barTop + 1, 0xFF4FA3E0);
        }
        String title = s.mode == Mode.FURNITURE ? stripCategory.label : s.mode.label();
        int titleX = s.mode == Mode.FURNITURE ? stripX + 14 : stripX;
        String note = s.mode == Mode.EDIT ? "  click something you built" : s.mode == Mode.SAVE ? "  drag a box around a build" : "";
        if (paper) {
            Ui.text(g, font, "§l" + title, titleX, barTop + 8, Ui.heading());
            Ui.text(g, font, note, titleX + font.width("§l" + title), barTop + 8, Ui.muted());
        } else g.drawString(font, "§l" + title + (note.isEmpty() ? "" : "§r§7" + note), titleX, barTop + 8, 0xFF9FD4FF);

        Btn hover = null;
        for (Btn b : buttons) {
            boolean over = mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h;
            if (over) hover = b;
            int tc = b.selected ? 0xFFFFD34D : 0xFFFFFFFF;
            if (paper && b.text != null && b.furniture == null && b.icon.isEmpty()) tc = Ui.chip(g, b.x, b.y, b.w, b.h, b.selected, over);
            else if (paper) Ui.card(g, b.x, b.y, b.w, b.h, b.selected, over);
            else {
                g.fill(b.x, b.y, b.x + b.w, b.y + b.h, b.selected ? 0xD0305A80 : over ? 0xC0263A52 : 0xA0000000);
                g.renderOutline(b.x, b.y, b.w, b.h, b.selected ? 0xFFFFD34D : over ? 0xFFFFFFFF : 0xFF3A4452);
            }
            if (b.furniture != null) MiniRender.draw(g, b.furniture, s, b.x + 1, b.y + 1, b.w - 2, b.h - 2, over ? (System.currentTimeMillis() % 3600) / 10f : 30, 25, 1f);
            else if (!b.icon.isEmpty()) g.renderItem(b.icon, b.x + (b.w - 16) / 2, b.y + (b.h - 16) / 2);
            else if (b.text != null) Ui.centred(g, font, b.text, b.x + b.w / 2, b.y + (b.h - 8) / 2 - (paper ? 1 : 0), tc);
        }
        super.render(g, mx, my, pt);
        if (hover != null && hover.tip != null) g.renderTooltip(font, Component.literal(hover.tip), mx, my);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (my >= barTop) {
            if (button == 0) {
                for (Btn b : buttons) {
                    if (mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h) {
                        b.run.run();
                        return true;
                    }
                }
            }
            return true;
        }
        if (button == 0) BuildView.leftDown = true;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0) BuildView.leftDown = false;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 1 || button == 2) {
            BuildView.yaw += (float) dx * 0.6f;
            BuildView.pitch = (float) Math.max(15, Math.min(89, BuildView.pitch + dy * 0.4));
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double delta) {
        if (my >= barTop) {
            stripScroll = Math.max(0, stripScroll - (int) Math.signum(delta) * 3);
            return true;
        }
        if (hasControlDown()) BuildView.pitch = (float) Math.max(15, Math.min(89, BuildView.pitch - delta * 4));
        else BuildView.dist = Math.max(4, Math.min(80, BuildView.dist * (delta > 0 ? 0.88 : 1.14)));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE || ClientModEvents.BUILD_VIEW.matches(key, scan)) {
            BuildView.exit();
            return true;
        }
        if (key == GLFW.GLFW_KEY_PAGE_UP) { BuildView.fy += 1; return true; }
        if (key == GLFW.GLFW_KEY_PAGE_DOWN) { BuildView.fy -= 1; return true; }
        if (ClientModEvents.CATALOG.matches(key, scan)) { minecraft.setScreen(new BuildScreen()); return true; }
        if (ClientModEvents.UNDO.matches(key, scan)) { Network.CHANNEL.sendToServer(new Network.UndoPacket()); return true; }
        if (ClientModEvents.REDO.matches(key, scan)) { Network.CHANNEL.sendToServer(new Network.RedoPacket()); return true; }
        if (ClientModEvents.ROTATE.matches(key, scan)) { ClientBuild.rotate(); return true; }
        if (ClientModEvents.MIRROR.matches(key, scan)) { s.mirror = !s.mirror; return true; }
        if (ClientModEvents.MODE.matches(key, scan)) { s.mode = Palette.get(Mode.values(), s.mode.ordinal() + 1); return true; }
        return super.keyPressed(key, scan, mods);
    }
}

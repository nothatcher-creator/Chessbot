package com.simbuild.client;

import com.simbuild.api.SimBuildApi;
import com.simbuild.build.BuildSettings;
import com.simbuild.build.Palette.Mode;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/** Panel shown while holding the wand: current tool, what's selected, a tool strip and hints. */
public final class BuildHud {
    private BuildHud() {}

    public static void render(GuiGraphics g, net.minecraft.client.DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        int width = g.guiWidth(), height = g.guiHeight();
        float partialTick = delta.getGameTimeDeltaPartialTick(false);
        if (mc.options.hideGui || mc.screen != null) return;
        if (!ClientBuild.holdingWand(mc.player)) {
            Tips.render(g, width, -1, -1);
            return;
        }
        BuildSettings s = ClientBuild.SETTINGS;
        Mode mode = s.mode;
        // tutorial tips: a welcome the first time, then one for each tool as you first use it
        if (!Tips.showing()) {
            if (!ClientPrefs.SEEN_TIPS.contains("welcome")) Tips.show("welcome");
            else Tips.show("mode." + mode.name());
        }

        // what the tool will use
        ItemStack sel;
        String selName;
        switch (mode) {
            case ROOM, WALL -> { sel = new ItemStack(s.wall.block); selName = s.wall.label() + (s.trim.block != null ? " + " + s.trim.label() : ""); }
            case FLOOR -> { sel = new ItemStack(s.floor.block); selName = s.floor.label() + (s.floorPattern.ordinal() > 0 ? ", " + s.floorPattern.label() : ""); }
            case ROOF -> { sel = new ItemStack(s.roof.stairs); selName = s.roofStyle.label() + " " + s.roof.label(); }
            case WINDOW -> { sel = new ItemStack(s.glass.block); selName = s.window.label() + " " + s.glass.label(); }
            case DOOR -> { sel = new ItemStack(s.wood.door); selName = s.wood.label() + " " + s.door.label(); }
            case FURNITURE -> {
                Furniture f = FurnitureCatalog.byId(s.furniture);
                sel = f == null ? ItemStack.EMPTY : f.icon(s);
                selName = f == null ? "Nothing selected" : f.name + (s.mirror ? " (mirrored)" : "");
            }
            case STAIRS -> { sel = new ItemStack(s.stairMat.stairs); selName = s.stairMat.label() + " stairs, " + s.stairWidth + " wide"; }
            case FENCE -> { sel = new ItemStack(s.fence.block); selName = s.fence.label() + (s.fenceGate ? " with gate" : ""); }
            case HOUSE -> { sel = new ItemStack(s.wall.block); selName = s.kit.label() + (s.furnished ? ", furnished" : ", empty"); }
            case IMAGE -> { sel = new ItemStack(net.minecraft.world.item.Items.PAPER); selName = ImageDrawing.name(); }
            case TOWN -> { sel = new ItemStack(net.minecraft.world.item.Items.FILLED_MAP); selName = s.townQuery.isBlank() ? "No town chosen (B)" : s.townQuery + " \u00b7 " + s.townStyle.label(); }
            case ROAD -> { sel = s.road.icon(); selName = s.road.label() + ", " + s.roadWidth + " wide"; }
            case LAND -> { sel = s.land.icon(); selName = s.land.label(); }
            case SIGN -> { sel = s.sign.icon(); selName = s.sign.label() + ": \"" + s.signText.replace("|", " / ") + "\""; }
            case EDIT -> { sel = ItemStack.EMPTY; selName = ClientBuild.moving != null ? "Moving - click to drop, R turns" : "Right-click something you built"; }
            case SAVE -> { sel = ItemStack.EMPTY; selName = "Drag a box around a build"; }
            default -> { sel = ItemStack.EMPTY; selName = ""; }
        }

        String title = "§l" + mode.label() + (s.detailed && SimBuildApi.hasDetail() ? "  §d✦ Realistic" : "");
        String status = ClientBuild.status;
        int w = Math.max(150, Math.max(mc.font.width(selName) + 30, Math.max(mc.font.width(title) + 30, mc.font.width(status) + 12)));
        int h = 48 + (status.isEmpty() ? 0 : 11);
        int x = 4, y = 4;
        boolean paper = Ui.paper();
        if (paper) Ui.sheet(g, x, y, w, h);
        else {
            g.fill(x, y, x + w, y + h, 0xA0101620);
            g.fill(x, y, x + 2, y + h, 0xFF4FA3E0);
        }
        g.renderItem(mode.icon(), x + 6, y + 4);
        Ui.text(g, mc.font, paper ? title.replace("§d", "§5") : title, x + 26, y + 8, paper ? Ui.heading() : 0xFF9FD4FF);
        if (!sel.isEmpty()) g.renderItem(sel, x + 6, y + 22);
        Ui.text(g, mc.font, selName, x + (sel.isEmpty() ? 8 : 26), y + 26, Ui.text());
        int ly = y + 40;
        if (!status.isEmpty()) {
            Ui.text(g, mc.font, status, x + 8, ly, ClientBuild.statusBad ? paper ? 0xFFB02020 : 0xFFFF6060 : paper ? 0xFF8A5A00 : 0xFFFFD34D);
            ly += 11;
        }

        // tool strip (shift + scroll to switch)
        Mode[] modes = Mode.values();
        int sx = x, sy = y + h + 3;
        for (Mode m : modes) {
            boolean cur = m == mode;
            if (paper) Ui.card(g, sx, sy, 18, 18, cur, false);
            else {
                g.fill(sx, sy, sx + 18, sy + 18, cur ? 0xE0305A80 : 0x80101620);
                if (cur) g.renderOutline(sx, sy, 18, 18, 0xFFFFD34D);
            }
            g.renderItem(m.icon(), sx + 1, sy + 1);
            sx += 19;
        }
        g.drawString(mc.font, "§8B catalog · Shift+scroll tools · Z undo" + (mode == Mode.FURNITURE ? " · R/M" : ""),
                x, sy + 21, 0xFFFFFFFF);
        Tips.render(g, width, -1, -1);
    }
}

package com.simbuild.client;

import com.simbuild.build.Palette.Mode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;

/** Small top-left panel shown while holding the wand. */
public final class BuildHud {
    private BuildHud() {}

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || !ClientBuild.holdingWand(mc.player) || mc.screen != null) return;
        Mode mode = ClientBuild.SETTINGS.mode;
        String hint = switch (mode) {
            case ROOM -> "Hold right-click and drag to draw a room";
            case WALL -> "Hold right-click and drag to draw a wall";
            case FLOOR -> "Hold right-click and drag across the ground";
            case ROOF -> "Right-click any wall of a building";
            case WINDOW, DOOR -> "Right-click the side of a wall";
            case FURNITURE -> "Right-click the floor, a wall or the ceiling";
        };
        String[] lines = {
                "§b§lSimBuild§7 - " + "§f" + mode.label() + (ClientBuild.SETTINGS.detailed && com.simbuild.api.SimBuildApi.hasDetail() ? " §d(Realistic)" : ""),
                "§7" + hint,
                ClientBuild.status.isEmpty() ? null : "§e" + ClientBuild.status,
                "§8B catalog · V mode · Z undo" + (mode.isDrag() ? " · Shift+release cancels" : mode == Mode.FURNITURE ? " · R rotate" : "")
        };
        int w = 0, n = 0;
        for (String l : lines) if (l != null) { w = Math.max(w, mc.font.width(l)); n++; }
        g.fill(4, 4, 12 + w, 8 + n * 11, 0x90000000);
        int y = 7;
        for (String l : lines) {
            if (l == null) continue;
            g.drawString(mc.font, l, 8, y, 0xFFFFFF);
            y += 11;
        }
    }
}

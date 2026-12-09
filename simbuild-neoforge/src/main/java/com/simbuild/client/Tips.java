package com.simbuild.client;

import com.simbuild.build.Palette.Mode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.*;

/**
 * Tutorial tips: a short note the first time you pick up the wand, use each tool or open each screen.
 * On by default; each tip shows once, and they can be turned off (or shown again) in SimBuild's Settings.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = com.simbuild.SimBuild.MODID, value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class Tips {
    private Tips() {}

    /** Which tip goes with which screen (shown the first time it opens). */
    private static String screenTip(net.minecraft.client.gui.screens.Screen s) {
        if (s instanceof BuildScreen) return "catalog";
        if (s instanceof BuildViewScreen) return "buildview";
        if (s instanceof MapScreen) return "map";
        if (s instanceof RealWorldScreen) return "realworld";
        if (s instanceof ImportScreen) return "import";
        if (s instanceof SaveScreen) return "save_screen";
        if (s instanceof EditScreen) return "edit_screen";
        return null;
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void opened(net.neoforged.neoforge.client.event.ScreenEvent.Init.Post e) {
        String id = screenTip(e.getScreen());
        if (id != null) show(id);
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void drawn(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post e) {
        if (screenTip(e.getScreen()) != null) render(e.getGuiGraphics(), e.getScreen().width, e.getMouseX(), e.getMouseY());
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void clicked(net.neoforged.neoforge.client.event.ScreenEvent.MouseButtonPressed.Pre e) {
        if (screenTip(e.getScreen()) != null && click(e.getMouseX(), e.getMouseY(), e.getScreen().width)) e.setCanceled(true);
    }

    private record Tip(String title, String text) {}

    private static final Map<String, Tip> ALL = new HashMap<>();

    private static void tip(String id, String title, String text) {
        ALL.put(id, new Tip(title, text));
    }

    static {
        tip("welcome", "Welcome to SimBuild!",
                "Right-click (or drag) to use the tool shown top-left. Shift + scroll (or V) switches tools, B opens the catalog "
                        + "of materials and furniture, and Z / Y undo and redo. Press G for the overhead Build Mode camera.");
        tip("catalog", "The Build Catalog",
                "Tools are down the left. Click a card to choose it; the preview on the right follows what you point at, and you "
                        + "can drag it to spin it. Search finds colours, woods and sizes too (\"red\", \"oak\", \"small\"). ★ keeps favourites. "
                        + "⚙ has the settings, including these tips.");
        tip("buildview", "Build Mode camera",
                "WASD moves, Q / E turn, the mouse wheel zooms (Ctrl + wheel tilts) and PgUp / PgDn change level. Click to build. "
                        + "The bar along the bottom has every tool. G or Esc goes back.");
        tip("map", "The town map",
                "Every building, road, park and river of your Real Place town. Type in the box to find a street. In creative, "
                        + "click anywhere to go there. With Explore beyond on, the map grows as you travel.");
        tip("realworld", "Real Place",
                "Type a town, address or coordinates and press Find. Hover any button to see what it does. The town is downloaded "
                        + "when the world is first opened, which can take a few minutes for a big town.");
        tip("import", "Import",
                "Add a build from a share code or a .simbuild file. The file picker opens in your build library, which holds every "
                        + "build you've saved, in any world.");
        tip("save_screen", "Saving a build",
                "Name it and press Save: it joins the catalog's My Builds and your library, so you can place it in any world. "
                        + "Big builds can take a few seconds.");
        tip("edit_screen", "Edit menu",
                "These options change the thing you clicked: repaint, swap materials, move, turn, furnish a room, fit a roof and more. "
                        + "Z undoes any of them.");
        mode(Mode.ROOM, "Right-click and drag a rectangle on the ground: four walls, a cleared inside and a floor. Draw one inside "
                + "a building for an inner room. Shift as you let go cancels.");
        mode(Mode.WALL, "Right-click and drag a straight line for a wall, in the wall material and height from the catalog (B).");
        mode(Mode.FLOOR, "Right-click and drag over the ground to lay floor in your material and pattern.");
        mode(Mode.ROOF, "Right-click any wall: the roof finds the building's outline and height and fits itself. Shape, material "
                + "and overhang are in the catalog (B).");
        mode(Mode.WINDOW, "Right-click the side of a wall. Windows snap to sill height; the catalog has sizes, glass, shutters and flower boxes.");
        mode(Mode.DOOR, "Right-click the side of a wall for a door; the catalog has double doors, arches, garden gates and extras like lamps.");
        mode(Mode.STAIRS, "Right-click a floor: the stairs climb to the next storey and cut a hole through the ceiling.");
        mode(Mode.FENCE, "Drag a line, or a box to fence in a whole yard. A gate goes in automatically; lanterns on the posts are optional.");
        mode(Mode.ROAD, "Drag along the ground for a road with lines, pavements and street lamps. The next piece lines up with the last one.");
        mode(Mode.LAND, "Drag over the ground to flatten it, plant grass, flowers or trees, dig a pond or lay stepping stones. Pick which in the catalog.");
        mode(Mode.HOUSE, "Right-click the ground and a whole house appears in your style, front door facing you. Choose the layout in the catalog.");
        mode(Mode.SIGN, "Type your text in the catalog (B), then right-click a wall or the ground. Big Letters spell it out in blocks.");
        mode(Mode.TOWN, "Look up a real town in the catalog (B) to see its buildings as ghost outlines, then right-click the ground for its centre.");
        mode(Mode.IMAGE, "Load a floor plan you drew in the catalog (B): dark lines become walls, red doors, blue windows. R turns it; right-click to build.");
        mode(Mode.FURNITURE, "Pick furniture (or one of your saved builds) in the catalog, then right-click to place it. R turns it, M mirrors it.");
        mode(Mode.EDIT, "Right-click anything you've built to change it: repaint, move, turn, furnish a room, fit a roof...");
        mode(Mode.SAVE, "Drag a box around a build to save it. Too big to drag? Shift + right-click one corner, fly to the other, and "
                + "Shift + right-click again.");
    }

    private static void mode(Mode m, String text) {
        tip("mode." + m.name(), m.label() + " tool", text);
    }

    private static Tip current;
    private static long shownAt;
    private static final long SHOW_MS = 22_000;

    /** Show a tip, the first time only (and only with tips on). */
    public static void show(String id) {
        ClientPrefs.load();
        if (!ClientPrefs.tips || ClientPrefs.SEEN_TIPS.contains(id)) return;
        Tip t = ALL.get(id);
        if (t == null) return;
        ClientPrefs.SEEN_TIPS.add(id);
        ClientPrefs.save();
        current = t;
        shownAt = System.currentTimeMillis();
    }

    /** Tips were turned off, or the tip has been up long enough. */
    private static boolean expired() {
        if (current == null) return true;
        if (!ClientPrefs.tips || System.currentTimeMillis() - shownAt > SHOW_MS) {
            current = null;
            return true;
        }
        return false;
    }

    /** Where the tip card is: {x, y, w, h}, top right. */
    private static int[] box(Font font, int screenW) {
        int w = Math.min(220, screenW / 2 - 8);
        List<FormattedCharSequence> lines = font.split(Component.literal(current.text), w - 14);
        int h = 26 + lines.size() * 10 + 12;
        return new int[]{screenW - w - 4, 4, w, h};
    }

    /** Draws the tip, if one is up (on the game screen and over SimBuild's screens). */
    public static void render(GuiGraphics g, int screenW, int mx, int my) {
        if (expired()) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int[] b = box(font, screenW);
        int x = b[0], y = b[1], w = b[2], h = b[3];
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        boolean paper = Ui.paper();
        if (paper) Ui.sheet(g, x, y, w, h);
        else {
            g.fill(x, y, x + w, y + h, 0xE0101620);
            g.renderOutline(x, y, w, h, 0xFFFFD34D);
        }
        Ui.text(g, font, "§l✦ " + current.title, x + 7, y + 7, paper ? Ui.heading() : 0xFFFFD34D);
        boolean overX = mx >= x + w - 14 && mx < x + w - 2 && my >= y + 3 && my < y + 15;
        g.drawString(font, "✕", x + w - 11, y + 5, overX ? 0xFFB02020 : paper ? 0xFF6B5340 : 0xFFAAAAAA, false);
        int ly = y + 21;
        for (FormattedCharSequence line : font.split(Component.literal(current.text), w - 14)) {
            g.drawString(font, line, x + 7, ly, Ui.text(), false);
            ly += 10;
        }
        g.drawString(font, "Tips: SimBuild ⚙ Settings", x + 7, ly + 1, paper ? 0xFF9A8670 : 0xFF808080, false);
        // a bar that runs down while the tip is up
        long left = SHOW_MS - (System.currentTimeMillis() - shownAt);
        g.fill(x + 6, y + h - 4, x + 6 + (int) ((w - 12) * Math.max(0, left) / (double) SHOW_MS), y + h - 3, paper ? 0x80A08060 : 0x80FFD34D);
        g.pose().popPose();
    }

    /** A click on the tip's ✕ closes it. */
    public static boolean click(double mx, double my, int screenW) {
        if (expired()) return false;
        int[] b = box(Minecraft.getInstance().font, screenW);
        if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
            current = null;
            return true;
        }
        return false;
    }

    /** Close the tip that's up now (e.g. with the keyboard). */
    public static void dismiss() {
        current = null;
    }

    public static boolean showing() {
        return !expired();
    }

    /** Show every tip again, from the start. */
    public static void reset() {
        ClientPrefs.SEEN_TIPS.clear();
        ClientPrefs.save();
    }
}

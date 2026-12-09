package com.simbuild.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.simbuild.net.Network;
import com.simbuild.world.RealMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/** The town map (M): where you are, every street by name, and (in creative) click or search to go there. */
public class MapScreen extends Screen {
    @Override
    public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {}

    private static DynamicTexture texture;
    private static ResourceLocation textureId;
    private static Network.MapPacket shown;

    private final Network.MapPacket map;
    private EditBox search;
    private final List<Integer> matches = new ArrayList<>();
    /** Map view: block coordinate at the centre and blocks per screen pixel. */
    private double cx, cz, zoom;
    private double dragX, dragY;
    private boolean dragged;
    private int left, top, w, h;
    private Integer markX, markZ;
    private String markName;

    public MapScreen(Network.MapPacket map) {
        super(Component.literal("Map"));
        this.map = map;
    }

    @Override
    protected void init() {
        left = 8;
        top = 26;
        w = width - 16;
        h = height - 26 - 30;
        if (shown != map) {
            upload();
            shown = map;
            var p = minecraft.player;
            cx = p != null ? p.getX() : 0;
            cz = p != null ? p.getZ() : 0;
            // start zoomed so the whole town fits, then a bit closer round you
            zoom = Math.max((double) map.w() * map.scale() / w, (double) map.h() * map.scale() / h) / 3;
        }
        search = Ui.styleField(new EditBox(font, left + 4, 5, Math.min(180, w / 2), 16, Component.literal("Street")));
        search.setHint(Component.literal("Find a street..."));
        search.setResponder(s -> filter());
        addRenderableWidget(search);
    }

    private void upload() {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(map.pixels()))) {
            byte[] px = in.readAllBytes();
            NativeImage img = new NativeImage(map.w(), map.h(), false);
            for (int z = 0; z < map.h(); z++)
                for (int x = 0; x < map.w(); x++) {
                    int i = z * map.w() + x;
                    img.setPixelRGBA(x, z, abgr(colour(i < px.length ? px[i] : 0)));
                }
            if (textureId != null) minecraft.getTextureManager().release(textureId);
            texture = new DynamicTexture(img);
            textureId = minecraft.getTextureManager().register("simbuild_map", texture);
        } catch (Exception e) {
            texture = null;
            textureId = null;
        }
    }

    /** Paper-map colours, as 0xRRGGBB. */
    private static int colour(byte t) {
        return switch (t) {
            case RealMap.PARK -> 0xB9D98F;
            case RealMap.FOREST -> 0x8DB86B;
            case RealMap.FIELD -> 0xE3DCA0;
            case RealMap.SAND -> 0xF0E1AE;
            case RealMap.WATER -> 0x8CB8E0;
            case RealMap.SIDEWALK, RealMap.PLAZA -> 0xE6E0D4;
            case RealMap.ROAD, RealMap.LINE -> 0xFFFFFF;
            case RealMap.PATH -> 0xD9B98C;
            case RealMap.RAIL -> 0x8A7A70;
            case RealMap.WALL, RealMap.INSIDE, RealMap.DOOR -> 0xC9A48A;
            case RealMap.PLOT -> 0xD98F7A;
            default -> 0xE6DFC8;
        };
    }

    private static int abgr(int rgb) {
        return 0xFF000000 | (rgb & 0xFF) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 0xFF);
    }

    private void filter() {
        matches.clear();
        String q = search.getValue().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return;
        for (int i = 0; i < map.streets().size() && matches.size() < 8; i++)
            if (map.streets().get(i).toLowerCase(Locale.ROOT).contains(q)) matches.add(i);
    }

    private int sx(double x) {
        return (int) Math.round(left + w / 2.0 + (x - cx) / zoom);
    }

    private int sy(double z) {
        return (int) Math.round(top + h / 2.0 + (z - cz) / zoom);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        Ui.window(g, 2, 2, width - 4, height - 4);
        Ui.inset(g, left - 2, top - 2, w + 4, h + 4);
        g.fill(left, top, left + w, top + h, 0xFFF2ECD9);
        g.enableScissor(left, top, left + w, top + h);
        if (textureId != null) {
            // the map's top-left corner and size on screen
            double size = map.scale() / zoom;
            int x0 = sx(map.x0()), y0 = sy(map.z0());
            int dw = (int) Math.round(map.w() * size), dh = (int) Math.round(map.h() * size);
            g.blit(textureId, x0, y0, dw, dh, 0f, 0f, map.w(), map.h(), map.w(), map.h());
        }
        // street names once you're close enough to read them
        if (zoom < 3.5) {
            int[] pts = map.points();
            for (int i = 0; i < map.streets().size(); i++) {
                int x = sx(pts[i * 2]), y = sy(pts[i * 2 + 1]);
                if (x < left - 60 || x > left + w + 60 || y < top || y > top + h) continue;
                String n = map.streets().get(i);
                g.drawString(font, n, x - font.width(n) / 2, y - 4, 0xFF5A4636, false);
            }
        }
        if (markX != null) {
            int x = sx(markX), y = sy(markZ);
            g.fill(x - 3, y - 3, x + 4, y + 4, 0xFF2D6CC0);
            g.fill(x - 1, y - 1, x + 2, y + 2, 0xFFFFFFFF);
        }
        var p = minecraft.player;
        if (p != null) {
            int x = sx(p.getX()), y = sy(p.getZ());
            g.fill(x - 3, y - 3, x + 4, y + 4, 0xFF000000);
            g.fill(x - 2, y - 2, x + 3, y + 3, 0xFFE03A2F);
            // which way you're facing
            double yaw = Math.toRadians(p.getYRot());
            int fx = (int) Math.round(x - Math.sin(yaw) * 8), fy = (int) Math.round(y + Math.cos(yaw) * 8);
            g.fill(fx - 1, fy - 1, fx + 2, fy + 2, 0xFFE03A2F);
        }
        g.disableScissor();

        Ui.text(g, font, "§l" + map.name(), left + Math.min(180, w / 2) + 12, 9, Ui.heading());
        String help = map.canTeleport() ? "Drag to move, scroll to zoom, click a spot then Go" : "Drag to move, scroll to zoom";
        Ui.text(g, font, help, left + 4, height - 24, Ui.muted());
        int bx = width - 8 - 3 * 26;
        button(g, bx, height - 28, 22, "+", mx, my);
        button(g, bx + 26, height - 28, 22, "-", mx, my);
        button(g, bx + 52, height - 28, 22, "◎", mx, my);
        if (markX != null && map.canTeleport()) button(g, bx - 70, height - 28, 64, "Go there", mx, my);
        if (markName != null) Ui.text(g, font, markName, left + 4, height - 13, Ui.text());

        super.render(g, mx, my, pt);
        // street matches drop down under the search box
        int y = 23;
        for (int i : matches) {
            boolean over = mx >= left + 4 && mx < left + 4 + 200 && my >= y && my < y + 14;
            g.fill(left + 4, y, left + 204, y + 14, over ? 0xFFFFE9B0 : 0xFFFFFBEF);
            g.drawString(font, map.streets().get(i), left + 8, y + 3, 0xFF4A3426, false);
            y += 14;
        }
    }

    private void button(GuiGraphics g, int x, int y, int bw, String label, int mx, int my) {
        boolean over = mx >= x && mx < x + bw && my >= y && my < y + 20;
        Ui.button(g, font, x, y, bw, 20, label, Ui.Color.WHITE, over, false, true);
    }

    private boolean in(double mx, double my, int x, int y, int bw, int bh) {
        return mx >= x && mx < x + bw && my >= y && my < y + bh;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int y = 23;
        for (int i : matches) {
            if (in(mx, my, left + 4, y, 200, 14)) {
                markX = map.points()[i * 2];
                markZ = map.points()[i * 2 + 1];
                markName = map.streets().get(i);
                cx = markX;
                cz = markZ;
                zoom = Math.min(zoom, 1.5);
                matches.clear();
                search.setValue("");
                return true;
            }
            y += 14;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        int bx = width - 8 - 3 * 26;
        if (in(mx, my, bx, height - 28, 22, 20)) { zoom = Math.max(0.25, zoom / 1.6); return true; }
        if (in(mx, my, bx + 26, height - 28, 22, 20)) { zoom = Math.min(64, zoom * 1.6); return true; }
        if (in(mx, my, bx + 52, height - 28, 22, 20) && minecraft.player != null) {
            cx = minecraft.player.getX();
            cz = minecraft.player.getZ();
            return true;
        }
        if (markX != null && map.canTeleport() && in(mx, my, bx - 70, height - 28, 64, 20)) {
            Network.CHANNEL.sendToServer(new Network.TeleportPacket(markX, markZ));
            onClose();
            return true;
        }
        if (in(mx, my, left, top, w, h)) {
            dragX = mx;
            dragY = my;
            dragged = false;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!in(dragX, dragY, left, top, w, h)) return super.mouseDragged(mx, my, button, dx, dy);
        if (Math.abs(mx - dragX) + Math.abs(my - dragY) > 3) dragged = true;
        cx -= dx * zoom;
        cz -= dy * zoom;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (in(dragX, dragY, left, top, w, h) && !dragged && in(mx, my, left, top, w, h)) {
            markX = (int) Math.floor(cx + (mx - left - w / 2.0) * zoom);
            markZ = (int) Math.floor(cz + (my - top - h / 2.0) * zoom);
            markName = nearestStreet(markX, markZ);
        }
        dragX = dragY = -1;
        return super.mouseReleased(mx, my, button);
    }

    private String nearestStreet(int x, int z) {
        int[] pts = map.points();
        String best = null;
        long bestD = 60L * 60;
        for (int i = 0; i < map.streets().size(); i++) {
            long dx = pts[i * 2] - x, dz = pts[i * 2 + 1] - z;
            if (dx * dx + dz * dz < bestD) { bestD = dx * dx + dz * dz; best = map.streets().get(i); }
        }
        return best == null ? x + ", " + z : "Near " + best + " (" + x + ", " + z + ")";
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double delta) {
        if (!in(mx, my, left, top, w, h)) return super.mouseScrolled(mx, my, scrollX, delta);
        // zoom round the point under the cursor
        double bx = cx + (mx - left - w / 2.0) * zoom, bz = cz + (my - top - h / 2.0) * zoom;
        zoom = Math.max(0.25, Math.min(64, zoom * (delta > 0 ? 1 / 1.25 : 1.25)));
        cx = bx - (mx - left - w / 2.0) * zoom;
        cz = bz - (my - top - h / 2.0) * zoom;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!search.isFocused() && ClientModEvents.MAP.matches(key, scan)) {
            onClose();
            return true;
        }
        if (search.isFocused() && key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER && !matches.isEmpty()) {
            int i = matches.get(0);
            markX = map.points()[i * 2];
            markZ = map.points()[i * 2 + 1];
            markName = map.streets().get(i);
            cx = markX;
            cz = markZ;
            zoom = Math.min(zoom, 1.5);
            matches.clear();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

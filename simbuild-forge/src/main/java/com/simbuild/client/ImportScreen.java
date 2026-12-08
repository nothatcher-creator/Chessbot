package com.simbuild.client;

import com.simbuild.api.SimBuildApi;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import com.simbuild.net.Network;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Import a LittleTiles build from its export text - pasted, picked from a file or dropped on the window.
 * There's no length limit: big builds are read in the background and sent to the server in pieces.
 */
public class ImportScreen extends Screen {
    private final Screen parent;
    private EditBox name;
    private volatile String text;
    private volatile Furniture preview;
    private volatile String status = "Paste a LittleTiles export, choose a file, or drag one onto this window.";
    private volatile boolean busy;
    private float yaw = 30;

    public ImportScreen(Screen parent) {
        super(Component.literal("Import LittleTiles Build"));
        this.parent = parent;
    }

    public ImportScreen(Screen parent, Path file) {
        this(parent);
        loadFile(file);
    }

    @Override
    protected void init() {
        int cx = width / 2, top = height / 2 - 120;
        addRenderableWidget(Button.builder(Component.literal("Paste from clipboard"), b -> setText(minecraft.keyboardHandler.getClipboard(), null))
                .bounds(cx - 150, top + 22, 140, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Choose a file..."), b -> choose()).bounds(cx + 10, top + 22, 140, 20).build());
        name = new EditBox(font, cx - 150, top + 190, 300, 18, Component.literal("Name"));
        name.setMaxLength(48);
        name.setHint(Component.literal("Name it...").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        addRenderableWidget(Ui.styleField(name));
        addRenderableWidget(Button.builder(Component.literal("Add to catalog"), b -> add()).bounds(cx - 150, top + 214, 190, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose()).bounds(cx + 50, top + 214, 100, 20).build());
    }

    private void choose() {
        String picked;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer filters = stack.mallocPointer(3);
            for (String f : new String[]{"*.txt", "*.snbt", "*.nbt.txt"}) filters.put(stack.UTF8(f));
            filters.flip();
            picked = TinyFileDialogs.tinyfd_openFileDialog("Choose a LittleTiles export", null, filters, "LittleTiles export text", false);
        } catch (Throwable t) {
            status = "§cCouldn't open a file picker - paste the text or drag the file here instead.";
            return;
        }
        if (picked != null) loadFile(Path.of(picked));
    }

    private void loadFile(Path p) {
        busy = true;
        status = "Reading " + p.getFileName() + "...";
        CompletableFuture.runAsync(() -> {
            try {
                String t = Files.readString(p, StandardCharsets.UTF_8);
                String base = p.getFileName().toString().replaceAll("\\.(txt|snbt)$", "").replace('_', ' ');
                busy = false;
                setText(t, base);
            } catch (Exception e) {
                status = "§cCouldn't read that file: " + e.getMessage();
                busy = false;
            }
        });
    }

    /** Read the text in the background (huge builds can take a moment) and show a preview. */
    private void setText(String t, String suggestedName) {
        SimBuildApi.LittleImporter imp = SimBuildApi.importer();
        if (imp == null || t == null || t.isBlank()) {
            status = "§cNothing to import.";
            return;
        }
        busy = true;
        status = "Reading " + t.length() + " characters...";
        CompletableFuture.runAsync(() -> {
            try {
                Furniture f = imp.create("preview_import", "Preview", t.trim());
                text = t.trim();
                preview = f;
                status = String.format("%,d characters · %d x %d x %d blocks", text.length(), f.width(), f.height(), f.depth());
                if (suggestedName != null && minecraft != null) minecraft.execute(() -> { if (name.getValue().isBlank()) name.setValue(suggestedName); });
            } catch (Exception e) {
                status = "§cThat isn't a LittleTiles export: " + e.getMessage();
                preview = null;
                text = null;
            } finally {
                busy = false;
            }
        });
    }

    private void add() {
        if (text == null || busy) return;
        String n = name.getValue().isBlank() ? "Imported build" : name.getValue().strip();
        SimBuildApi.LittleImporter imp = SimBuildApi.importer();
        try {
            // show it in this player's catalog straight away; the server keeps its own copy
            Furniture f = imp.create("user_" + SimBuildApi.slug(n), n, text);
            FurnitureCatalog.register(f);
            ClientBuild.SETTINGS.furniture = f.id;
            ClientBuild.SETTINGS.mode = com.simbuild.build.Palette.Mode.FURNITURE;
        } catch (Exception e) {
            status = "§c" + e.getMessage();
            return;
        }
        Network.ImportPacket.send(n, text);
        onClose();
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (!paths.isEmpty()) loadFile(paths.get(0));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        int cx = width / 2, top = height / 2 - 120;
        Ui.window(g, cx - 160, top, 320, 242);
        Ui.titleBar(g, cx - 156, top + 3, 312, 15);
        Ui.centred(g, font, "§lImport LittleTiles Build", cx, top + 7, Ui.titleText());
        Ui.inset(g, cx - 150, top + 48, 300, 120);
        yaw += pt * 0.8f;
        Furniture f = preview;
        if (f != null) MiniRender.draw(g, f, ClientBuild.SETTINGS, cx - 150, top + 48, 300, 120, yaw, 25, 1f);
        else Ui.centred(g, font, busy ? "Working..." : "No build yet", cx, top + 104, Ui.muted());
        String st = font.plainSubstrByWidth(status, 300);
        Ui.centred(g, font, Ui.paper() ? st.replace("§c", "§4") : st, cx, top + 174, Ui.paper() ? Ui.text() : 0xFFC8D6E5);
        Ui.fields(g, children());
        super.render(g, mx, my, pt);
        Ui.skin(g, font, children(), "Add to catalog");
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

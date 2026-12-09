package com.simbuild.client;

import com.simbuild.build.Palette.Mode;
import com.simbuild.net.Network;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;

/** Name a selection and save it to "My Builds". Shows a spinning preview of what's selected. */
public class SaveScreen extends Screen {
    @Override
    public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {}

    private final BlockPos a, b;
    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private EditBox name;
    private float yaw = 30;

    public SaveScreen(BlockPos a, BlockPos b) {
        super(Component.literal("Save to Catalog"));
        this.a = a;
        this.b = b;
    }

    @Override
    protected void init() {
        blocks.clear();
        if (minecraft != null && minecraft.level != null) {
            for (BlockPos p : BlockPos.betweenClosed(a, b)) {
                BlockState st = minecraft.level.getBlockState(p);
                if (!st.isAir()) blocks.put(p.immutable(), st);
            }
        }
        int cx = width / 2;
        name = new EditBox(font, cx - 100, height / 2 + 66, 200, 18, Component.literal("Name"));
        name.setMaxLength(32);
        name.setHint(Component.literal("Name your build...").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        addRenderableWidget(Ui.styleField(name));
        setInitialFocus(name);
        addRenderableWidget(Button.builder(Component.literal("Save to My Builds"), btn -> save())
                .bounds(cx - 100, height / 2 + 90, 130, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(cx + 34, height / 2 + 90, 66, 20).build());
    }

    private void save() {
        Network.CHANNEL.sendToServer(new Network.SavePacket(a, b, name.getValue()));
        // jump straight to placing it once it arrives
        ClientBuild.SETTINGS.mode = Mode.FURNITURE;
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 257 || key == 335) { // enter
            save();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        int cx = width / 2, top = height / 2 - 110;
        Ui.window(g, cx - 120, top, 240, height / 2 + 118 - top);
        Ui.titleBar(g, cx - 116, top + 3, 232, 14);
        Ui.centred(g, font, "§lSave to Catalog", cx, top + 6, Ui.titleText());
        yaw += pt * 0.8f;
        Ui.inset(g, cx - 110, top + 20, 220, 130);
        MiniRender.draw(g, blocks, cx - 110, top + 20, 220, 130, yaw, 25, 1f);
        int sx = Math.abs(a.getX() - b.getX()) + 1, sy = Math.abs(a.getY() - b.getY()) + 1, sz = Math.abs(a.getZ() - b.getZ()) + 1;
        Ui.centred(g, font, sx + " x " + sy + " x " + sz + "  ·  " + blocks.size() + " blocks", cx, top + 153, Ui.text());
        Ui.centred(g, font, "Saved builds go in Furniture → My Builds", cx, top + 164, Ui.muted());
        Ui.fields(g, children());
        super.render(g, mx, my, pt);
        Ui.skin(g, font, children(), "Save to My Builds");
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

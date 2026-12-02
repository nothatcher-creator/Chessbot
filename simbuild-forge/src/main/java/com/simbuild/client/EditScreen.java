package com.simbuild.client;

import com.simbuild.build.BuildSettings;
import com.simbuild.build.Blocksmith;
import com.simbuild.build.Modify;
import com.simbuild.build.Modify.Action;
import com.simbuild.build.Palette.*;
import com.simbuild.build.Plans;
import com.simbuild.net.Network;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.*;

/** Right-click menu of the Edit tool: what you can do to the thing you clicked. */
public class EditScreen extends Screen {
    private final BlockPos pos;
    private BlockState state;
    private final Map<BlockPos, BlockState> object = new LinkedHashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private float yaw = 30;
    private int left, top, w = 300, h;

    private record Row(String label, String help, ItemStack target, Runnable run) {}

    public EditScreen(BlockPos pos) {
        super(Component.literal("Edit"));
        this.pos = pos;
    }

    private final BuildSettings s = ClientBuild.SETTINGS;

    @Override
    protected void init() {
        rows.clear();
        object.clear();
        state = minecraft.level.getBlockState(pos);
        for (BlockPos p : Modify.object(minecraft.level, pos)) object.put(p, minecraft.level.getBlockState(p));
        if (object.isEmpty()) object.put(pos, state);
        Block b = state.getBlock();
        String id = Blocksmith.id(b);

        boolean solid = Plans.solid(state);
        boolean glass = b instanceof AbstractGlassBlock || b instanceof IronBarsBlock || b instanceof TintedGlassBlock;
        boolean roof = Arrays.stream(RoofMat.values()).anyMatch(m -> state.is(m.stairs) || state.is(m.slab));
        boolean pillar = state.hasProperty(BlockStateProperties.AXIS);
        boolean wood = Arrays.stream(FurnWood.values()).anyMatch(f -> id.contains(f.id));
        boolean colored = Arrays.stream(DyeColor.values()).anyMatch(c -> id.startsWith(c.getName() + "_"));

        if (solid && !glass && !roof) {
            add(Action.PAINT_WALL, new ItemStack(s.wall.block));
            add(Action.REFLOOR, new ItemStack(s.floor.block));
        }
        if (pillar && s.trim.block != null) add(Action.PAINT_TRIM, new ItemStack(s.trim.block));
        if (roof) add(Action.REROOF, new ItemStack(s.roof.stairs));
        if (glass) add(Action.REGLASS, new ItemStack(s.glass.block));
        if (wood) add(Action.REWOOD, s.furnWood.icon());
        if (colored) add(Action.RECOLOR, s.fabric.icon());
        if (!Modify.structural(state)) {
            rows.add(new Row("Move", "Pick it up and put it somewhere else (R turns it)", new ItemStack(Items.LEAD), () -> {
                ClientBuild.startMove(pos);
                onClose();
            }));
            add(Action.ROTATE, new ItemStack(Items.COMPASS));
            add(Action.REMOVE_OBJECT, new ItemStack(Items.BARRIER));
        }
        add(Action.LIGHT_ROOM, new ItemStack(Items.LANTERN));
        add(Action.REMOVE_SAME, new ItemStack(Items.TNT));

        // eyedropper
        for (WallMat m : WallMat.values()) if (m.block == b) rows.add(new Row("Use as my wall", "Pick this material for new walls", new ItemStack(b), () -> s.wall = m));
        for (FloorMat m : FloorMat.values()) if (m.block == b) rows.add(new Row("Use as my floor", "Pick this material for new floors", new ItemStack(b), () -> s.floor = m));
        for (RoofMat m : RoofMat.values()) if (state.is(m.stairs) || state.is(m.slab)) rows.add(new Row("Use as my roof", "Pick this roof material", new ItemStack(b), () -> s.roof = m));
        for (Glass m : Glass.values()) if (m.block == b) rows.add(new Row("Use as my glass", "Pick this glass for new windows", new ItemStack(b), () -> s.glass = m));
        for (Trim m : Trim.values()) if (m.block == b && m.block != null) rows.add(new Row("Use as my trim", "Pick this for corner posts", new ItemStack(b), () -> s.trim = m));
        rows.add(new Row("Change choices...", "Open the catalog to pick what things change into", new ItemStack(Items.BOOK),
                () -> minecraft.setScreen(new BuildScreen())));

        h = 150 + rows.size() * 18;
        left = (width - w) / 2;
        top = Math.max(4, (height - h) / 2);
    }

    private void add(Action a, ItemStack target) {
        rows.add(new Row(a.label, a.help, target, () -> {
            Network.CHANNEL.sendToServer(new Network.EditPacket(a.ordinal(), pos, s.toArray()));
            onClose();
        }));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(left, top, left + w, top + h, 0xE0141820);
        g.renderOutline(left, top, w, h, 0xFF3A6EA5);
        g.drawCenteredString(font, "§b§lEdit: §f" + state.getBlock().getName().getString(), left + w / 2, top + 6, 0xFFFFFF);
        yaw += pt * 0.8f;
        g.fill(left + 8, top + 20, left + w - 8, top + 136, 0x60000000);
        MiniRender.draw(g, object, left + 8, top + 20, w - 16, 116, yaw, 25, 1f);
        String hover = null;
        int y = top + 142;
        for (Row r : rows) {
            boolean over = mx >= left + 8 && mx < left + w - 8 && my >= y && my < y + 16;
            g.fill(left + 8, y, left + w - 8, y + 16, over ? 0xA0305A80 : 0x80000000);
            g.renderItem(r.target, left + 10, y);
            g.drawString(font, r.label, left + 30, y + 4, over ? 0xFFFFD34D : 0xFFFFFFFF);
            if (over) hover = r.help;
            y += 18;
        }
        super.render(g, mx, my, pt);
        if (hover != null) g.renderTooltip(font, Component.literal(hover), mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int y = top + 142;
        for (Row r : rows) {
            if (mx >= left + 8 && mx < left + w - 8 && my >= y && my < y + 16) {
                r.run.run();
                if (minecraft.screen == this) onClose();
                return true;
            }
            y += 18;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

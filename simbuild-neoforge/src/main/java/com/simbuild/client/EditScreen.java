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
    @Override
    public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {}

    private final BlockPos pos;
    private final net.minecraft.core.Direction side;
    private BlockState state;
    private final Map<BlockPos, BlockState> object = new LinkedHashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private float yaw = 30;
    private int left, top, w = 300, h;

    private record Row(String label, String help, ItemStack target, Runnable run) {}

    public EditScreen(BlockPos pos, net.minecraft.core.Direction side) {
        super(Component.literal("Edit"));
        this.pos = pos;
        this.side = side;
    }

    private final BuildSettings s = ClientBuild.SETTINGS;
    private boolean pickingRoom;

    @Override
    protected void init() {
        rows.clear();
        if (pickingRoom) {
            object.clear();
            state = minecraft.level.getBlockState(pos);
            object.put(pos, state);
            for (com.simbuild.build.Furnisher.Preset p : com.simbuild.build.Furnisher.Preset.values())
                rows.add(new Row(p.label, "Furnish this room as a " + p.label.toLowerCase(Locale.ROOT), new ItemStack(Items.CRAFTING_TABLE), () -> {
                    s.furnish = p.ordinal();
                    Network.CHANNEL.sendToServer(new Network.EditPacket(Action.FURNISH_ROOM.ordinal(), pos, side, s.toArray()));
                    onClose();
                }));
            rows.add(new Row("< Back", "Back to the edit menu", new ItemStack(Items.ARROW), () -> { pickingRoom = false; init(minecraft, width, height); }));
            h = 150 + rows.size() * 18;
            left = (width - w) / 2;
            top = Math.max(4, (height - h) / 2);
            return;
        }
        object.clear();
        state = minecraft.level.getBlockState(pos);
        for (BlockPos p : Modify.object(minecraft.level, pos)) object.put(p, minecraft.level.getBlockState(p));
        if (object.isEmpty()) object.put(pos, state);
        Block b = state.getBlock();
        String id = Blocksmith.id(b);

        boolean solid = Plans.solid(state);
        boolean glass = b instanceof TransparentBlock || b instanceof IronBarsBlock || b instanceof TintedGlassBlock;
        boolean roof = Arrays.stream(RoofMat.values()).anyMatch(m -> state.is(m.stairs) || state.is(m.slab));
        boolean pillar = state.hasProperty(BlockStateProperties.AXIS);
        boolean wood = Arrays.stream(FurnWood.values()).anyMatch(f -> id.contains(f.id));
        boolean colored = Arrays.stream(DyeColor.values()).anyMatch(c -> id.startsWith(c.getName() + "_"));

        if (solid && !glass && !roof) {
            add(Action.PAINT_WALL, new ItemStack(s.wall.block));
            add(Action.REFLOOR, new ItemStack(s.floor.block));
        }
        if (solid && !roof && side.getAxis().isHorizontal()) {
            add(Action.WALLPAPER_ROOM, new ItemStack(s.wall.block));
            rows.add(new Row("Move wall", "Push this wall out or pull it in - the room's furniture stays put", new ItemStack(Items.PISTON), () -> {
                ClientBuild.startWallMove(pos, side);
                onClose();
            }));
        }
        if (solid && !glass && !roof && side == net.minecraft.core.Direction.UP)
            add(Action.CARPET_ROOM, new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                    net.minecraft.resources.ResourceLocation.parse(s.fabric.dye.getName() + "_carpet"))));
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
        rows.add(new Row("Furnish room...", "Fill this room with furniture: pick bedroom, kitchen, shop...", new ItemStack(Items.CRAFTING_TABLE), () -> {
            pickingRoom = true;
            init(minecraft, width, height);
        }));
        if (solid && !roof) add(Action.FIT_ROOF, new ItemStack(s.roof.stairs));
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
            Network.CHANNEL.sendToServer(new Network.EditPacket(a.ordinal(), pos, side, s.toArray()));
            onClose();
        }));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        Ui.window(g, left, top, w, h);
        Ui.titleBar(g, left + 4, top + 3, w - 8, 14);
        Ui.centred(g, font, "§lEdit: §r" + state.getBlock().getName().getString(), left + w / 2, top + 6, Ui.titleText());
        yaw += pt * 0.8f;
        Ui.inset(g, left + 8, top + 20, w - 16, 116);
        MiniRender.draw(g, object, left + 8, top + 20, w - 16, 116, yaw, 25, 1f);
        String hover = null;
        int y = top + 142;
        for (Row r : rows) {
            boolean over = mx >= left + 8 && mx < left + w - 8 && my >= y && my < y + 16;
            Ui.tab(g, left + 8, y, w - 16, 16, false, over);
            g.renderItem(r.target, left + 10, y);
            Ui.text(g, font, r.label, left + 30, y + 4, Ui.paper() ? Ui.tabText(over) : over ? 0xFFFFD34D : 0xFFFFFFFF);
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
                boolean wasPicking = pickingRoom;
                r.run.run();
                if (minecraft.screen == this && wasPicking == pickingRoom) onClose();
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

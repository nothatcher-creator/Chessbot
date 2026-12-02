package com.simbuild.client;

import com.simbuild.SimBuild;
import com.simbuild.api.SimBuildApi;
import com.simbuild.build.BuildSettings;
import com.simbuild.build.Builder;
import com.simbuild.build.Edit;
import com.simbuild.build.Modify;
import com.simbuild.build.Palette;
import com.simbuild.build.Palette.Mode;
import com.simbuild.build.Plans;
import com.simbuild.build.Plans.Box;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import com.simbuild.net.Network;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

/** Client-side input (click & drag) and working out what the ghost preview should show. */
@Mod.EventBusSubscriber(modid = SimBuild.MODID, value = Dist.CLIENT)
public final class ClientBuild {
    private ClientBuild() {}

    public static final double REACH = 64;
    public static final BuildSettings SETTINGS = new BuildSettings();
    /** Ghost previews larger than this only show an outline. */
    private static final int MAX_GHOST = 6000;

    /** Where the current drag started, or null when not dragging. */
    static BlockPos dragStart;
    private static boolean prevUseDown;

    /** Outline/filled boxes to draw this frame. */
    record Preview(Box box, float r, float g, float b, boolean filled) {}
    static final List<Preview> PREVIEW = new ArrayList<>();
    /** Exact blocks the current action would place, drawn see-through. */
    static Map<BlockPos, BlockState> ghost = Map.of();
    private static String ghostKey = "";
    private static String ghostError;
    static String status = "";
    static boolean statusBad;

    public static boolean holdingWand(LocalPlayer p) {
        return p != null && p.getMainHandItem().is(SimBuild.WAND.get());
    }

    /** Forget the cached ghost (e.g. saved builds changed). */
    public static void invalidatePreview() {
        ghostKey = "";
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        PREVIEW.clear();
        status = "";
        statusBad = false;
        if (p == null || mc.level == null) {
            dragStart = null;
            ghost = Map.of();
            return;
        }
        boolean holding = holdingWand(p);

        while (ClientModEvents.CATALOG.consumeClick()) if (holding) mc.setScreen(new BuildScreen());
        while (ClientModEvents.MODE.consumeClick()) if (holding) cycleMode(p, 1);
        while (ClientModEvents.ROTATE.consumeClick()) {
            if (!holding) continue;
            SETTINGS.rotation = (SETTINGS.rotation + 1) % 4;
            p.displayClientMessage(Component.literal("Rotated " + SETTINGS.rotation * 90 + "°").withStyle(ChatFormatting.AQUA), true);
        }
        while (ClientModEvents.MIRROR.consumeClick()) {
            if (!holding) continue;
            SETTINGS.mirror = !SETTINGS.mirror;
            p.displayClientMessage(Component.literal("Mirror " + (SETTINGS.mirror ? "on" : "off")).withStyle(ChatFormatting.AQUA), true);
        }
        while (ClientModEvents.UNDO.consumeClick()) if (holding) Network.CHANNEL.sendToServer(new Network.UndoPacket());

        boolean useDown = mc.options.keyUse.isDown() && mc.screen == null;
        if (!holding) {
            dragStart = null;
            ghost = Map.of();
            prevUseDown = useDown;
            return;
        }

        Mode mode = SETTINGS.mode;
        BlockHitResult hit = pick(p);
        boolean pressed = useDown && !prevUseDown;

        if (mode.isDrag()) {
            if (pressed && dragStart == null && hit != null) {
                dragStart = dragAnchor(mode, hit);
            } else if (!useDown && dragStart != null) {
                BlockPos end = dragEnd(p, mode, dragStart, hit);
                if (p.isShiftKeyDown()) {
                    p.displayClientMessage(Component.literal("Cancelled").withStyle(ChatFormatting.GRAY), true);
                } else if (mode == Mode.SAVE) {
                    mc.setScreen(new SaveScreen(dragStart, end));
                } else {
                    send(mode, dragStart, end, Direction.UP, 0);
                }
                dragStart = null;
            }
            if (dragStart != null) {
                BlockPos end = dragEnd(p, mode, dragStart, hit);
                if (mode == Mode.SAVE) {
                    Box box = Box.of(dragStart, end);
                    PREVIEW.add(new Preview(box, 0.4f, 1f, 0.5f, true));
                    status = box.sx() + " x " + box.sy() + " x " + box.sz() + " - let go to save";
                    ghost = Map.of();
                } else {
                    int h = Plans.roomHeight(mc.level, dragStart, SETTINGS);
                    Box box = Plans.dragBox(mode, dragStart, end, h);
                    PREVIEW.add(new Preview(box, 0.3f, 0.9f, 1f, false));
                    boolean inside = SETTINGS.autoHeight && Plans.insideHeight(mc.level, dragStart) > 0;
                    status = mode == Mode.FLOOR ? box.sx() + " x " + box.sz()
                            : box.sx() + " x " + box.sz() + "  (" + h + " high" + (inside ? ", inner room" : "") + ")";
                    updateGhost(mc, mode, dragStart, end, Direction.UP, 0);
                }
            } else {
                ghost = Map.of();
                if (hit != null) {
                    BlockPos a = dragAnchor(mode, hit);
                    PREVIEW.add(new Preview(Box.of(a, a), 1f, 1f, 1f, false));
                }
            }
        } else if (mode == Mode.EDIT) {
            dragStart = null;
            ghost = Map.of();
            if (hit != null) {
                BlockPos pos = hit.getBlockPos();
                Set<BlockPos> obj = Modify.object(mc.level, pos);
                if (obj.size() > 1 && obj.size() < 200) for (BlockPos c : obj) PREVIEW.add(new Preview(Box.of(c, c), 1f, 0.8f, 0.3f, true));
                PREVIEW.add(new Preview(Box.of(pos, pos), 1f, 1f, 1f, false));
                status = mc.level.getBlockState(pos).getBlock().getName().getString() + " - right-click for options";
                if (pressed) mc.setScreen(new EditScreen(pos));
            }
        } else {
            dragStart = null;
            if (hit == null) {
                ghost = Map.of();
            } else {
                Direction side = hit.getDirection();
                updateGhost(mc, mode, hit.getBlockPos(), hit.getBlockPos(), side, subPixel(hit));
                if (ghostError != null) {
                    PREVIEW.add(new Preview(Box.of(hit.getBlockPos(), hit.getBlockPos()), 1f, 0.3f, 0.3f, true));
                    status = ghostError;
                    statusBad = true;
                } else {
                    status = describe(mode);
                    outlineGhost(mode, hit);
                }
                if (pressed) send(mode, hit.getBlockPos(), hit.getBlockPos(), side, subPixel(hit));
            }
        }
        prevUseDown = useDown;
    }

    private static void cycleMode(LocalPlayer p, int dir) {
        SETTINGS.mode = Palette.get(Mode.values(), SETTINGS.mode.ordinal() + dir);
        dragStart = null;
        p.displayClientMessage(Component.literal("Tool: " + SETTINGS.mode.label()).withStyle(ChatFormatting.AQUA), true);
    }

    /** Shift + mouse wheel switches tools while holding the wand. */
    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || !holdingWand(mc.player) || !mc.player.isShiftKeyDown()) return;
        cycleMode(mc.player, event.getScrollDelta() > 0 ? -1 : 1);
        event.setCanceled(true);
    }

    private static String describe(Mode mode) {
        return switch (mode) {
            case ROOF -> SETTINGS.roofStyle.label() + " " + SETTINGS.roof.label() + " roof";
            case WINDOW -> SETTINGS.window.label() + " " + SETTINGS.glass.label() + " window";
            case DOOR -> SETTINGS.wood.label() + " " + SETTINGS.door.label();
            case FURNITURE -> {
                Furniture f = FurnitureCatalog.byId(SETTINGS.furniture);
                yield (f == null ? "?" : f.name) + "  (R rotate, M mirror)";
            }
            default -> "";
        };
    }

    /** Outline what's being placed when there are no ghost blocks (realistic mode can't be simulated, or huge builds). */
    private static void outlineGhost(Mode mode, BlockHitResult hit) {
        if (!ghost.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        BlockPos pos = hit.getBlockPos();
        Direction side = hit.getDirection();
        switch (mode) {
            case FURNITURE -> {
                Furniture f = FurnitureCatalog.byId(SETTINGS.furniture);
                if (f == null) return;
                Direction facing = f.mount == Furniture.Mount.WALL ? side.getOpposite() : furnitureFacing(mc.player);
                BlockPos origin = Builder.furnitureOrigin(mc.level, f, pos, side);
                for (BlockPos c : f.cells(origin, facing, SETTINGS.mirror)) PREVIEW.add(new Preview(Box.of(c, c), 1f, 0.85f, 0.4f, true));
            }
            case WINDOW -> {
                if (side.getAxis().isHorizontal())
                    PREVIEW.add(new Preview(Plans.windowBox(pos, side, SETTINGS.window.w, SETTINGS.window.h, SETTINGS.windowRaise), 0.4f, 0.8f, 1f, true));
            }
            case DOOR -> {
                if (side.getAxis().isHorizontal()) PREVIEW.add(new Preview(Plans.doorBox(mc.level, pos, side, SETTINGS.door), 0.6f, 1f, 0.4f, true));
            }
            case ROOF -> {
                Plans.Footprint fp = Plans.detect(mc.level, pos);
                if (fp != null) {
                    int o = SETTINGS.overhang;
                    PREVIEW.add(new Preview(new Box(fp.minX() - o, fp.topY(), fp.minZ() - o, fp.maxX() + o, fp.topY() + 2, fp.maxZ() + o), 1f, 0.75f, 0.2f, true));
                }
            }
            default -> {}
        }
    }

    /** Re-plan the ghost if anything relevant changed. */
    private static void updateGhost(Minecraft mc, Mode mode, BlockPos a, BlockPos b, Direction side, int sub) {
        Direction facing = mode == Mode.FURNITURE ? furnitureFacing(mc.player) : Direction.NORTH;
        String extra = mode == Mode.FURNITURE ? SETTINGS.furniture : "";
        String key = mode + "|" + a + "|" + b + "|" + side + "|" + facing + "|" + sub + "|" + extra + "|"
                + Arrays.toString(SETTINGS.toArray()) + "|" + mc.level.getGameTime() / 10;
        if (key.equals(ghostKey)) return;
        ghostKey = key;
        Edit e = new Edit(mc.level);
        e.weathering = mode == Mode.FURNITURE ? 0 : SETTINGS.weathering;
        String err;
        try {
            err = Builder.plan(e, new SimBuildApi.Request(mode, a, b, side, facing, sub, extra, SETTINGS), null);
        } catch (RuntimeException ex) {
            err = null;
        }
        if ("preview".equals(err)) {
            // realistic mode: can't simulate LittleTiles here
            ghostError = null;
            ghost = Map.of();
            return;
        }
        ghostError = err;
        if (err != null || e.changes().size() > MAX_GHOST) {
            ghost = Map.of();
            return;
        }
        Map<BlockPos, BlockState> g = new HashMap<>();
        e.changes().forEach((p, st) -> { if (!st.isAir()) g.put(p, st); });
        ghost = g;
    }

    /** Furniture faces away from you, turned by the R key. */
    public static Direction furnitureFacing(LocalPlayer p) {
        Direction d = p.getDirection();
        for (int i = 0; i < SETTINGS.rotation; i++) d = d.getClockWise();
        return d;
    }

    /** How far into the clicked block the hit was (in 1/16ths) along the face's axis; LittleTiles walls need this. */
    private static int subPixel(BlockHitResult hit) {
        Direction side = hit.getDirection();
        double v = hit.getLocation().get(side.getAxis()) - hit.getBlockPos().get(side.getAxis());
        return (int) Math.round(Math.max(0, Math.min(1, v)) * 16);
    }

    private static void send(Mode mode, BlockPos a, BlockPos b, Direction side, int sub) {
        Direction facing = mode == Mode.FURNITURE ? furnitureFacing(Minecraft.getInstance().player) : Direction.NORTH;
        String extra = mode == Mode.FURNITURE ? SETTINGS.furniture : "";
        Network.CHANNEL.sendToServer(new Network.BuildPacket(mode.ordinal(), a, b, side, facing, sub, extra, SETTINGS.toArray()));
        if (mode == Mode.FURNITURE && SETTINGS.randomColor) {
            Palette.Fabric[] all = Palette.Fabric.values();
            SETTINGS.fabric = all[new Random().nextInt(all.length)];
        }
        invalidatePreview();
    }

    static BlockHitResult pick(LocalPlayer p) {
        HitResult hr = p.pick(REACH, 1f, false);
        if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK) return bhr;
        return null;
    }

    /** Rooms/walls sit on top of what you click; floors and selections start at the clicked block. */
    private static BlockPos dragAnchor(Mode mode, BlockHitResult hit) {
        return mode == Mode.FLOOR || mode == Mode.SAVE ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
    }

    /**
     * Sims-style dragging: intersect the look ray with the horizontal plane the drag started on,
     * so you can drag out over empty air or hills without the box jumping around.
     * Selections (Save tool) use the block you're looking at, so they can be 3D.
     */
    private static BlockPos dragEnd(LocalPlayer p, Mode mode, BlockPos start, BlockHitResult hit) {
        if (mode == Mode.SAVE && hit != null) {
            BlockPos h = hit.getBlockPos();
            int m = com.simbuild.blueprint.Blueprint.MAX_SIZE - 1;
            return new BlockPos(clampTo(h.getX(), start.getX(), m), clampTo(h.getY(), start.getY(), m), clampTo(h.getZ(), start.getZ(), m));
        }
        double planeY = mode == Mode.FLOOR || mode == Mode.SAVE ? start.getY() + 1 : start.getY();
        Vec3 eye = p.getEyePosition(1f), look = p.getViewVector(1f);
        BlockPos end = null;
        if (Math.abs(look.y) > 1e-4) {
            double t = (planeY - eye.y) / look.y;
            if (t > 0 && t < REACH * 1.5) {
                Vec3 at = eye.add(look.scale(t));
                end = BlockPos.containing(at.x, start.getY(), at.z);
            }
        }
        if (end == null) end = hit != null ? hit.getBlockPos().atY(start.getY()) : start;
        return mode == Mode.SAVE ? end : Plans.fixDragEnd(mode, start, end);
    }

    private static int clampTo(int v, int from, int max) {
        return Math.max(from - max, Math.min(from + max, v));
    }
}

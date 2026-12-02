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
    /** Sub-block ghost (LittleTiles furniture), relative to {@link #ghostBoxOrigin}. */
    static List<com.simbuild.furniture.PreviewBox> ghostBoxes = List.of();
    static BlockPos ghostBoxOrigin;
    private static String ghostKey = "";
    private static String ghostError;
    static String status = "";

    /** A piece of furniture being moved (Edit tool -> Move): blocks relative to where it was picked up. */
    record Moving(BlockPos src, Map<BlockPos, BlockState> rel, int minY) {}
    static Moving moving;
    static int moveTurns;

    /** Pick up the furniture at {@code src} so it follows the cursor until you click. */
    public static void startMove(BlockPos src) {
        Minecraft mc = Minecraft.getInstance();
        Map<BlockPos, BlockState> rel = new LinkedHashMap<>();
        int minY = 0;
        for (BlockPos p : Modify.object(mc.level, src)) {
            BlockPos r = p.subtract(src);
            rel.put(r, mc.level.getBlockState(p));
            minY = Math.min(minY, r.getY());
        }
        if (rel.isEmpty()) return;
        moving = new Moving(src, rel, minY);
        moveTurns = 0;
        SETTINGS.mode = Mode.EDIT;
    }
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
        if (p != null) ClientPrefs.load();
        if (p == null || mc.level == null) {
            dragStart = null;
            ghost = Map.of();
            return;
        }
        boolean holding = holdingWand(p);

        while (ClientModEvents.CATALOG.consumeClick()) if (holding) mc.setScreen(new BuildScreen());
        while (ClientModEvents.MODE.consumeClick()) if (holding) cycleMode(p, 1);
        while (ClientModEvents.ROTATE.consumeClick()) if (holding) rotate();
        while (ClientModEvents.BUILD_VIEW.consumeClick()) if (holding) BuildView.toggle();
        while (ClientModEvents.MIRROR.consumeClick()) {
            if (!holding) continue;
            SETTINGS.mirror = !SETTINGS.mirror;
            p.displayClientMessage(Component.literal("Mirror " + (SETTINGS.mirror ? "on" : "off")).withStyle(ChatFormatting.AQUA), true);
        }
        while (ClientModEvents.UNDO.consumeClick()) if (holding) Network.CHANNEL.sendToServer(new Network.UndoPacket());
        while (ClientModEvents.REDO.consumeClick()) if (holding) Network.CHANNEL.sendToServer(new Network.RedoPacket());

        boolean useDown = BuildView.active()
                ? BuildView.leftDown && mc.screen instanceof BuildViewScreen
                : mc.options.keyUse.isDown() && mc.screen == null;
        if (!holding) {
            dragStart = null;
            ghost = Map.of();
            prevUseDown = useDown;
            return;
        }

        Mode mode = SETTINGS.mode;
        if (mode != Mode.EDIT) moving = null;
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
        } else if (mode == Mode.IMAGE) {
            dragStart = null;
            com.simbuild.build.ImageAnalyzer.Plan plan = ImageDrawing.plan(SETTINGS);
            if (hit == null || plan == null) {
                ghost = Map.of();
                if (plan == null) status = ImageDrawing.status;
            } else {
                BlockPos o = hit.getBlockPos();
                Direction facing = furnitureFacing(p);
                String key = "img|" + o + "|" + facing + "|" + ImageDrawing.keyOf(SETTINGS) + "|" + Arrays.toString(SETTINGS.toArray());
                if (!key.equals(ghostKey)) {
                    ghostKey = key;
                    Edit e = new Edit(mc.level);
                    com.simbuild.build.ImagePlan.draw(e, plan.grid(), plan.w(), plan.h(), o, facing, SETTINGS);
                    Map<BlockPos, BlockState> g = new HashMap<>();
                    if (e.changes().size() <= MAX_GHOST) e.changes().forEach((q, st) -> { if (!st.isAir()) g.put(q, st); });
                    ghost = g;
                }
                if (ghost.isEmpty()) {
                    BlockPos a = com.simbuild.build.ImagePlan.cell(o, facing, plan.w(), plan.h(), 0, 0);
                    BlockPos b = com.simbuild.build.ImagePlan.cell(o, facing, plan.w(), plan.h(), plan.w() - 1, plan.h() - 1);
                    PREVIEW.add(new Preview(Box.of(a.above(), b.above(SETTINGS.height)), 0.4f, 0.8f, 1f, false));
                }
                status = ImageDrawing.name() + " \u00b7 " + plan.w() + "x" + plan.h() + " \u00b7 R turns it \u00b7 click to build";
                if (pressed) {
                    if (hit.getDirection() != Direction.UP) {
                        status = "Click the ground";
                        statusBad = true;
                    } else {
                        Network.CHANNEL.sendToServer(new Network.DrawingPacket(o, facing, plan.w(), plan.h(), plan.grid(), SETTINGS.toArray()));
                    }
                }
            }
        } else if (mode == Mode.TOWN) {
            dragStart = null;
            ghost = Map.of();
            if (hit != null) {
                BlockPos o = hit.getBlockPos();
                int r = (int) (BuildSettings.TOWN_RADII[SETTINGS.townRadius] * BuildSettings.TOWN_SCALES[SETTINGS.townScale]);
                PREVIEW.add(new Preview(new Box(o.getX() - r, o.getY() + 1, o.getZ() - r, o.getX() + r, o.getY() + 1, o.getZ() + r), 0.4f, 0.8f, 1f, false));
                if (TownPreview.matches(SETTINGS)) {
                    int n = 0;
                    for (com.simbuild.build.TownData.Shape b : TownPreview.result.buildings()) {
                        if (n++ > 800) break;
                        PREVIEW.add(new Preview(new Box(o.getX() + b.minX(), o.getY() + 1, o.getZ() + b.minZ(),
                                o.getX() + b.maxX(), o.getY() + 1, o.getZ() + b.maxZ()), 1f, 0.75f, 0.3f, true));
                    }
                    status = TownPreview.result.name() + " \u00b7 " + TownPreview.result.buildings().size() + " buildings \u00b7 click to mark it out";
                } else {
                    status = SETTINGS.townQuery.isBlank() ? "Type a town in the catalog (B)" : "\"" + SETTINGS.townQuery + "\" \u00b7 click to mark it out";
                }
                if (pressed) send(mode, o, o, hit.getDirection(), 0);
            }
        } else if (mode == Mode.EDIT && moving != null) {
            dragStart = null;
            ghost = Map.of();
            if (hit != null) {
                BlockPos dest = hit.getBlockPos().relative(hit.getDirection()).above(-moving.minY());
                Map<BlockPos, BlockState> g = new HashMap<>();
                boolean blocked = false;
                for (Map.Entry<BlockPos, BlockState> e : moving.rel().entrySet()) {
                    BlockPos to = dest.offset(Modify.moved(e.getKey(), moveTurns));
                    g.put(to, Modify.turned(e.getValue(), moveTurns));
                    boolean ownCell = moving.rel().containsKey(to.subtract(moving.src()));
                    if (!ownCell && !mc.level.getBlockState(to).canBeReplaced()) blocked = true;
                }
                ghost = g;
                if (blocked) for (BlockPos c : g.keySet()) PREVIEW.add(new Preview(Box.of(c, c), 1f, 0.3f, 0.3f, true));
                status = blocked ? "Not enough room here" : "Click to put it down \u00b7 R turns \u00b7 Shift+click cancels";
                statusBad = blocked;
                if (pressed) {
                    if (p.isShiftKeyDown()) {
                        moving = null;
                    } else if (!blocked) {
                        Network.CHANNEL.sendToServer(new Network.MovePacket(moving.src(), dest, moveTurns));
                        moving = null;
                    }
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

    /** R: turn the piece being moved, or whatever you're placing. */
    public static void rotate() {
        if (moving != null) {
            moveTurns = (moveTurns + 1) % 4;
            return;
        }
        SETTINGS.rotation = (SETTINGS.rotation + 1) % 4;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) p.displayClientMessage(Component.literal("Rotated " + SETTINGS.rotation * 90 + "\u00b0").withStyle(ChatFormatting.AQUA), true);
    }

    private static void cycleMode(LocalPlayer p, int dir) {
        moving = null;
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
            case STAIRS -> SETTINGS.stairMat.label() + " stairs  (R to turn)";
            case HOUSE -> SETTINGS.kit.label() + (SETTINGS.furnished ? ", furnished" : "") + "  (R to turn)";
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
                    PREVIEW.add(new Preview(Plans.windowBox(mc.level, pos, side, SETTINGS), 0.4f, 0.8f, 1f, true));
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
        Direction facing = turns(mode) ? furnitureFacing(mc.player) : Direction.NORTH;
        String extra = mode == Mode.FURNITURE ? SETTINGS.furniture : mode == Mode.SIGN ? SETTINGS.signText : mode == Mode.TOWN ? SETTINGS.townQuery : "";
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
        ghostBoxes = List.of();
        if ("preview".equals(err)) {
            // realistic mode: can't simulate LittleTiles rooms here, but LittleTiles furniture can be drawn box by box
            ghostError = null;
            ghost = Map.of();
            Furniture f = mode == Mode.FURNITURE ? FurnitureCatalog.byId(SETTINGS.furniture) : null;
            if (f != null) {
                BlockPos origin = Builder.furnitureOrigin(mc.level, f, a, side);
                Direction fc = f.mount == Furniture.Mount.WALL ? side.getOpposite()
                        : Builder.autoFace(mc.level, f, origin, facing, SETTINGS);
                ghostBoxes = f.previewBoxes(fc, SETTINGS);
                ghostBoxOrigin = origin;
            }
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

    /** Tools whose result faces a direction you can turn with R. */
    static boolean turns(Mode mode) {
        return mode == Mode.FURNITURE || mode == Mode.STAIRS || mode == Mode.HOUSE || mode == Mode.SIGN;
    }

    /** Furniture faces away from you, turned by the R key. */
    public static Direction furnitureFacing(LocalPlayer p) {
        Direction d = BuildView.active() ? Direction.fromYRot(BuildView.yaw) : p.getDirection();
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
        Direction facing = turns(mode) ? furnitureFacing(Minecraft.getInstance().player) : Direction.NORTH;
        String extra = mode == Mode.FURNITURE ? SETTINGS.furniture : mode == Mode.SIGN ? SETTINGS.signText : mode == Mode.TOWN ? SETTINGS.townQuery : "";
        Network.CHANNEL.sendToServer(new Network.BuildPacket(mode.ordinal(), a, b, side, facing, sub, extra, SETTINGS.toArray()));
        if (mode == Mode.FURNITURE) ClientPrefs.used(SETTINGS.furniture);
        if (mode == Mode.FURNITURE && SETTINGS.randomColor) {
            Palette.Fabric[] all = Palette.Fabric.values();
            SETTINGS.fabric = all[new Random().nextInt(all.length)];
        }
        invalidatePreview();
    }

    static BlockHitResult pick(LocalPlayer p) {
        if (BuildView.active()) return BuildView.pick();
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
        Vec3 eye = BuildView.active() ? BuildView.cameraPos() : p.getEyePosition(1f);
        Vec3 look = BuildView.active() ? BuildView.cursorDir() : p.getViewVector(1f);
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

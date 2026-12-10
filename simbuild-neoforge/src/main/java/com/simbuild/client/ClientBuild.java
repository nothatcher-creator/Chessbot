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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

import java.util.*;
import net.minecraft.util.Mth;

/** Client-side input (click & drag) and working out what the ghost preview should show. */
@net.neoforged.fml.common.EventBusSubscriber(modid = SimBuild.MODID, value = Dist.CLIENT)
public final class ClientBuild {
    private ClientBuild() {}

    public static final double REACH = 64;
    public static final BuildSettings SETTINGS = new BuildSettings();

    static {
        SETTINGS.carPaint = com.simbuild.build.CarPaint.random(new java.util.Random());
    }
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
    /** First corner of a Save selection made corner by corner (Shift+right-click), or null. */
    static BlockPos corner;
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

    /** A wall being dragged (Edit tool -> Move wall): the clicked wall block and the room side it was clicked from. */
    record WallMove(BlockPos wall, Direction side, double planeY) {}
    static WallMove wallMove;

    public static void startWallMove(BlockPos wall, Direction side) {
        moving = null;
        // drag along the room's floor, so the cursor can go past the wall itself
        Minecraft mc = Minecraft.getInstance();
        BlockPos c = wall.relative(side);
        for (int i = 0; i < 8 && mc.level.getBlockState(c.below()).isAir(); i++) c = c.below();
        wallMove = new WallMove(wall, side, c.getY());
        SETTINGS.mode = Mode.EDIT;
    }

    public static boolean holdingWand(LocalPlayer p) {
        return p != null && p.getMainHandItem().is(SimBuild.WAND.get());
    }

    /** Forget the cached ghost (e.g. saved builds changed). */
    public static void invalidatePreview() {
        ghostKey = "";
    }

    @SubscribeEvent
    public static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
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
        while (ClientModEvents.MAP.consumeClick()) if (!holding) Network.CHANNEL.sendToServer(new Network.MapRequestPacket());
        while (ClientModEvents.UNDO.consumeClick()) if (holding) {
            Network.CHANNEL.sendToServer(new Network.UndoPacket());
            forgetLast();
        }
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
        if (mode != Mode.EDIT) { moving = null; wallMove = null; }
        BlockHitResult hit = pick(p);
        boolean pressed = useDown && !prevUseDown;

        if (mode != Mode.SAVE) corner = null;
        if (mode == Mode.SAVE && (corner != null || pressed && p.isShiftKeyDown() && dragStart == null)) {
            // corner by corner, for builds too big to drag across: Shift+right-click one corner, fly over, Shift+right-click the other
            dragStart = null;
            ghost = Map.of();
            if (pressed && hit != null) {
                BlockPos at = hit.getBlockPos();
                if (corner == null) {
                    corner = at;
                } else if (!p.isShiftKeyDown() || at.equals(corner)) {
                    if (at.equals(corner)) p.displayClientMessage(Component.literal("Corner cleared").withStyle(ChatFormatting.GRAY), true);
                    corner = null;
                } else {
                    mc.setScreen(new SaveScreen(corner, at));
                    corner = null;
                }
            }
            if (corner != null) {
                BlockPos to = hit != null ? hit.getBlockPos() : corner;
                Box box = Box.of(corner, to);
                PREVIEW.add(new Preview(box, 0.4f, 1f, 0.5f, true));
                status = String.format("%,d x %,d x %,d", box.sx(), box.sy(), box.sz())
                        + " - Shift+right-click the opposite corner (right-click clears)";
            }
            prevUseDown = useDown;
            return;
        }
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
                    status = box.sx() + " x " + box.sy() + " x " + box.sz() + " - let go to save (too big to drag? Shift+right-click each corner)";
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
        } else if (mode == Mode.EDIT && wallMove != null) {
            dragStart = null;
            ghost = Map.of();
            Direction out = wallMove.side().getOpposite();
            BlockPos w = wallMove.wall();
            // how far the cursor is from the wall, measured along the wall's facing
            Vec3 look = hit != null ? hit.getLocation() : mc.player.getEyePosition();
            Vec3 eye = BuildView.active() ? BuildView.cameraPos() : p.getEyePosition(1f);
            Vec3 dir = BuildView.active() ? BuildView.cursorDir() : p.getViewVector(1f);
            if (Math.abs(dir.y) > 1e-4) {
                double tt = (wallMove.planeY() - eye.y) / dir.y;
                if (tt > 0 && tt < REACH * 1.5) look = eye.add(dir.scale(tt));
            }
            double off = (look.x - (w.getX() + 0.5)) * out.getStepX() + (look.z - (w.getZ() + 0.5)) * out.getStepZ();
            int amount = Mth.clamp((int) Math.round(off), -com.simbuild.build.Rooms.MAX_MOVE, com.simbuild.build.Rooms.MAX_MOVE);
            Edit e = new Edit(mc.level);
            String err = com.simbuild.build.Rooms.moveWall(e, w, wallMove.side(), amount);
            Map<BlockPos, BlockState> g = new HashMap<>();
            if (err == null) {
                for (Map.Entry<BlockPos, BlockState> c : e.changes().entrySet()) {
                    if (c.getValue().isAir()) {
                        if (!mc.level.getBlockState(c.getKey()).isAir())
                            PREVIEW.add(new Preview(Box.of(c.getKey(), c.getKey()), 1f, 0.35f, 0.3f, true));
                    } else if (!c.getValue().equals(mc.level.getBlockState(c.getKey()))) g.put(c.getKey(), c.getValue());
                }
            }
            ghost = g;
            PREVIEW.add(new Preview(Box.of(w, w), 1f, 1f, 1f, false));
            status = err != null ? err : (amount > 0 ? "Push out " + amount : "Pull in " + -amount)
                    + " block" + (Math.abs(amount) == 1 ? "" : "s") + " \u00b7 click to move the wall \u00b7 Shift+click cancels";
            statusBad = err != null && amount != 0;
            if (pressed) {
                if (p.isShiftKeyDown()) wallMove = null;
                else if (err == null) {
                    Network.CHANNEL.sendToServer(new Network.MoveWallPacket(w, wallMove.side(), amount));
                    wallMove = null;
                }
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
                if (pressed) mc.setScreen(new EditScreen(pos, hit.getDirection()));
            }
        } else {
            dragStart = null;
            if (hit == null) {
                ghost = Map.of();
                snap = null;
            } else {
                snap = mode == Mode.FURNITURE ? findSnap(mc, hit) : null;
                BlockPos at = snap != null ? snap.clicked() : hit.getBlockPos();
                Direction side = snap != null ? snap.side() : hit.getDirection();
                updateGhost(mc, mode, at, at, side, subPixel(hit));
                if (ghostError != null) {
                    PREVIEW.add(new Preview(Box.of(hit.getBlockPos(), hit.getBlockPos()), 1f, 0.3f, 0.3f, true));
                    status = ghostError;
                    statusBad = true;
                } else {
                    status = describe(mode);
                    if (snap != null) status = "\u2194 Lined up with " + snap.with() + " \u00b7 hold Alt to place freely";
                    else if (mode == Mode.FURNITURE && SETTINGS.scatter > 0)
                        status = "Scatter brush: " + BuildSettings.SCATTER_COUNTS[SETTINGS.scatter] + " pieces \u00b7 click to drop them";
                    outlineGhost(mode, at, side);
                }
                if (pressed) send(mode, at, at, side, subPixel(hit));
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
        wallMove = null;
        SETTINGS.mode = Palette.get(Mode.values(), SETTINGS.mode.ordinal() + dir);
        dragStart = null;
        p.displayClientMessage(Component.literal("Tool: " + SETTINGS.mode.label()).withStyle(ChatFormatting.AQUA), true);
    }

    /** Shift + mouse wheel switches tools while holding the wand. */
    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || !holdingWand(mc.player) || !mc.player.isShiftKeyDown()) return;
        cycleMode(mc.player, event.getScrollDeltaY() > 0 ? -1 : 1);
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
    private static void outlineGhost(Mode mode, BlockPos pos, Direction side) {
        if (!ghost.isEmpty() || !ghostBoxes.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        switch (mode) {
            case FURNITURE -> {
                Furniture f = FurnitureCatalog.byId(SETTINGS.furniture);
                if (f == null) return;
                if (SETTINGS.scatter > 0) {
                    for (Builder.Spot sp : Builder.scatterSpots(mc.level, f, pos, side, SETTINGS))
                        for (BlockPos c : sp.furniture().cells(sp.origin(), sp.facing(), sp.mirror())) PREVIEW.add(new Preview(Box.of(c, c), 1f, 0.85f, 0.4f, true));
                    return;
                }
                Direction facing = f.mount == Furniture.Mount.WALL ? side.getOpposite() : snap != null ? snap.facing() : furnitureFacing(mc.player);
                BlockPos origin = Builder.furnitureOrigin(mc.level, f, pos, side);
                if (f instanceof com.simbuild.blueprint.BlueprintFurniture bf && bf.big()) {
                    BlockPos[] c = bf.corners(origin, facing, SETTINGS.mirror);
                    PREVIEW.add(new Preview(Box.of(c[0], c[1]), 1f, 0.85f, 0.4f, true));
                    status = String.format("%s \u00b7 %,d x %,d x %,d \u00b7 click to place", f.name, f.width(), f.height(), f.depth());
                    return;
                }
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
    /** The facing a build action uses: a snapped piece keeps its neighbour's direction. */
    private static Direction actionFacing(Minecraft mc, Mode mode) {
        if (mode == Mode.FURNITURE && snap != null) return snap.facing();
        return turns(mode) ? furnitureFacing(mc.player) : Direction.NORTH;
    }

    /** Settings sent with a build action (a snapped piece mustn't turn itself to face a wall). */
    private static BuildSettings actionSettings(Mode mode) {
        if (mode != Mode.FURNITURE || snap == null) return SETTINGS;
        BuildSettings c = SETTINGS.copy();
        c.autoFace = false;
        return c;
    }

    private static void updateGhost(Minecraft mc, Mode mode, BlockPos a, BlockPos b, Direction side, int sub) {
        Direction facing = actionFacing(mc, mode);
        BuildSettings settings = actionSettings(mode);
        String extra = mode == Mode.FURNITURE ? SETTINGS.furniture : mode == Mode.SIGN ? SETTINGS.signText : mode == Mode.TOWN ? SETTINGS.townQuery : "";
        String key = mode + "|" + a + "|" + b + "|" + side + "|" + facing + "|" + sub + "|" + extra + "|"
                + Arrays.toString(settings.toArray()) + "|" + mc.level.getGameTime() / 10;
        if (key.equals(ghostKey)) return;
        ghostKey = key;
        if (mode == Mode.FURNITURE && settings.scatter == 0 && FurnitureCatalog.byId(SETTINGS.furniture) instanceof com.simbuild.blueprint.BlueprintFurniture bf && bf.big()) {
            // a huge saved build: just its outline (see outlineGhost), working it all out here would freeze the game
            ghost = Map.of();
            ghostBoxes = List.of();
            ghostError = null;
            return;
        }
        Edit e = new Edit(mc.level);
        e.weathering = mode == Mode.FURNITURE ? 0 : SETTINGS.weathering;
        String err;
        try {
            err = Builder.plan(e, new SimBuildApi.Request(mode, a, b, side, facing, sub, extra, settings), null);
        } catch (RuntimeException ex) {
            err = null;
        }
        ghostBoxes = List.of();
        if ("preview".equals(err)) {
            // realistic mode: can't simulate LittleTiles rooms here, but LittleTiles furniture can be drawn box by box
            ghostError = null;
            ghost = Map.of();
            Furniture f = mode == Mode.FURNITURE ? FurnitureCatalog.byId(SETTINGS.furniture) : null;
            if (f != null && settings.scatter > 0) {
                // every scattered piece, shifted to sit relative to the first one
                List<Builder.Spot> spots = Builder.scatterSpots(mc.level, f, a, side, settings);
                List<com.simbuild.furniture.PreviewBox> all = new ArrayList<>();
                BlockPos first = spots.isEmpty() ? a : spots.get(0).origin();
                for (Builder.Spot sp : spots) {
                    BuildSettings cs = settings.copy();
                    cs.mirror = sp.mirror();
                    BlockPos d = sp.origin().subtract(first);
                    for (com.simbuild.furniture.PreviewBox pb : sp.furniture().previewBoxes(sp.facing(), cs))
                        all.add(new com.simbuild.furniture.PreviewBox(pb.x0() + d.getX(), pb.y0() + d.getY(), pb.z0() + d.getZ(),
                                pb.x1() + d.getX(), pb.y1() + d.getY(), pb.z1() + d.getZ(), pb.state(), pb.color()));
                }
                ghostBoxes = all;
                ghostBoxOrigin = first;
            } else if (f != null) {
                BlockPos origin = Builder.furnitureOrigin(mc.level, f, a, side);
                Direction fc = f.mount == Furniture.Mount.WALL ? side.getOpposite()
                        : Builder.autoFace(mc.level, f, origin, facing, settings);
                ghostBoxes = f.previewBoxes(fc, settings);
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

    // ------------------------------------------------------------------ snapping pieces end to end

    /** A piece placed recently (its footprint, in world blocks), so the next matching one can line up with it. */
    record Placed(String id, String family, BlockPos origin, Direction facing, int minX, int minZ, int maxX, int maxZ, String name) {}
    private static final Deque<Placed> PLACED = new ArrayDeque<>();
    private static Object placedLevel;

    /** Where a snapped piece goes: the click and face to send, the way it faces, and what it lines up with. */
    record Snap(BlockPos clicked, Direction side, Direction facing, String with) {}
    static Snap snap;

    /** Pieces that join up: the same piece, or pieces on the same page whose names start the same ("Pipe ..."). */
    private static String family(Furniture f) {
        String first = f.name.split("[ (]")[0].toLowerCase(Locale.ROOT);
        return f.category + ":" + f.group + ":" + first;
    }

    private static void remember(Furniture f, BlockPos origin, Direction facing, boolean mirror) {
        Minecraft mc = Minecraft.getInstance();
        if (placedLevel != mc.level) {
            PLACED.clear();
            placedLevel = mc.level;
        }
        int[] b = footprint(f.cells(origin, facing, mirror));
        PLACED.addFirst(new Placed(f.id, family(f), origin, facing, b[0], b[1], b[2], b[3], f.name));
        while (PLACED.size() > 48) PLACED.removeLast();
    }

    /** Forget the newest placement (it was undone). */
    static void forgetLast() {
        if (!PLACED.isEmpty()) PLACED.removeFirst();
    }

    private static int[] footprint(List<BlockPos> cells) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos c : cells) {
            x0 = Math.min(x0, c.getX()); x1 = Math.max(x1, c.getX());
            z0 = Math.min(z0, c.getZ()); z1 = Math.max(z1, c.getZ());
        }
        return new int[]{x0, z0, x1, z1};
    }

    private static boolean altDown() {
        long w = Minecraft.getInstance().getWindow().getWindow();
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(w, org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT)
                || com.mojang.blaze3d.platform.InputConstants.isKeyDown(w, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT);
    }

    /**
     * Snap to the end of a matching piece placed nearby: the new piece goes right next to it on whichever side
     * is closest to where you're pointing, facing the same way (R still turns it), centred on the old one.
     */
    private static Snap findSnap(Minecraft mc, BlockHitResult hit) {
        if (!ClientPrefs.snap || SETTINGS.scatter > 0 || PLACED.isEmpty() || placedLevel != mc.level || altDown()) return null;
        Furniture f = FurnitureCatalog.byId(SETTINGS.furniture);
        Direction side = hit.getDirection();
        if (f == null || f.mount != Furniture.Mount.FLOOR || side == Direction.DOWN) return null;
        BlockPos o = Builder.furnitureOrigin(mc.level, f, hit.getBlockPos(), side);
        int[] h = footprint(f.cells(o, furnitureFacing(mc.player), SETTINGS.mirror));
        double hx = (h[0] + h[2] + 1) / 2.0, hz = (h[1] + h[3] + 1) / 2.0;
        String fam = family(f);
        Snap best = null;
        double bestD = Double.MAX_VALUE;
        for (Placed r : PLACED) {
            if (!r.id().equals(f.id) && !r.family().equals(fam)) continue;
            if (Math.abs(r.origin().getY() - o.getY()) > Math.max(2, f.height())) continue;
            Direction fc = r.facing();
            for (int i = 0; i < SETTINGS.rotation; i++) fc = fc.getClockWise();
            int[] n = footprint(f.cells(BlockPos.ZERO, fc, SETTINGS.mirror));
            int nx = n[2] - n[0] + 1, nz = n[3] - n[1] + 1, rx = r.maxX() - r.minX() + 1, rz = r.maxZ() - r.minZ() + 1;
            int[][] cands = {
                    {r.maxX() + 1, r.minZ() + (rz - nz) / 2}, {r.minX() - nx, r.minZ() + (rz - nz) / 2},
                    {r.minX() + (rx - nx) / 2, r.maxZ() + 1}, {r.minX() + (rx - nx) / 2, r.minZ() - nz}};
            for (int[] c : cands) {
                double cx = c[0] + nx / 2.0, cz = c[1] + nz / 2.0, d = Math.hypot(cx - hx, cz - hz);
                if (d > Math.max(nx, nz) / 2.0 + 1.5 || d >= bestD) continue;
                BlockPos origin = new BlockPos(c[0] - n[0], r.origin().getY(), c[1] - n[1]);
                if (Builder.blocked(mc.level, f.cells(origin, fc, SETTINGS.mirror))) continue;
                bestD = d;
                best = new Snap(origin.below(), Direction.UP, fc, r.name());
            }
        }
        return best;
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
        Minecraft mc = Minecraft.getInstance();
        Direction facing = actionFacing(mc, mode);
        BuildSettings settings = actionSettings(mode);
        String extra = mode == Mode.FURNITURE ? SETTINGS.furniture : mode == Mode.SIGN ? SETTINGS.signText : mode == Mode.TOWN ? SETTINGS.townQuery : "";
        Network.CHANNEL.sendToServer(new Network.BuildPacket(mode.ordinal(), a, b, side, facing, sub, extra, settings.toArray()));
        if (mode == Mode.FURNITURE) {
            ClientPrefs.used(SETTINGS.furniture);
            Furniture f = FurnitureCatalog.byId(SETTINGS.furniture);
            if (SETTINGS.scatter > 0) SETTINGS.scatterSeed = new Random().nextInt();
            else if (f != null && f.mount == Furniture.Mount.FLOOR && side != Direction.DOWN) {
                BlockPos origin = Builder.furnitureOrigin(mc.level, f, a, side);
                Direction fc = Builder.autoFace(mc.level, f, origin, facing, settings);
                remember(f, origin, fc, SETTINGS.mirror);
            }
        }
        // the next car, van or truck gets a different paint job
        if (mode == Mode.FURNITURE && SETTINGS.randomCars) SETTINGS.carPaint = com.simbuild.build.CarPaint.random(new Random());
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
        if (mode == Mode.SAVE && hit != null) return hit.getBlockPos();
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

}

package com.simbuild.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simbuild.SimBuild;
import com.simbuild.build.BuildSettings;
import com.simbuild.build.Palette;
import com.simbuild.build.Palette.Mode;
import com.simbuild.build.Plans;
import com.simbuild.build.Plans.Box;
import com.simbuild.net.Network;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/** Client-side input handling (click & drag) and the ghost preview. */
@Mod.EventBusSubscriber(modid = SimBuild.MODID, value = Dist.CLIENT)
public final class ClientBuild {
    private ClientBuild() {}

    public static final double REACH = 64;
    public static final BuildSettings SETTINGS = new BuildSettings();

    /** Where the current drag started, or null when not dragging. */
    static BlockPos dragStart;
    private static boolean prevUseDown;

    /** Preview to draw this frame. */
    record Preview(Box box, float r, float g, float b) {}
    static final List<Preview> PREVIEW = new ArrayList<>();
    static String status = "";

    public static boolean holdingWand(LocalPlayer p) {
        return p != null && p.getMainHandItem().is(SimBuild.WAND.get());
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        PREVIEW.clear();
        status = "";
        if (p == null || mc.level == null) {
            dragStart = null;
            return;
        }
        boolean holding = holdingWand(p);

        while (ClientModEvents.CATALOG.consumeClick()) {
            if (holding) mc.setScreen(new BuildScreen());
        }
        while (ClientModEvents.MODE.consumeClick()) {
            if (!holding) continue;
            SETTINGS.mode = Palette.get(Mode.values(), SETTINGS.mode.ordinal() + 1);
            dragStart = null;
            p.displayClientMessage(Component.literal("Build mode: " + SETTINGS.mode.label()).withStyle(ChatFormatting.AQUA), true);
        }
        while (ClientModEvents.UNDO.consumeClick()) {
            if (holding) Network.CHANNEL.sendToServer(new Network.UndoPacket());
        }

        boolean useDown = mc.options.keyUse.isDown() && mc.screen == null;
        if (!holding) {
            dragStart = null;
            prevUseDown = useDown;
            return;
        }

        Mode mode = SETTINGS.mode;
        BlockHitResult hit = pick(p);

        if (mode.isDrag()) {
            if (useDown && !prevUseDown && dragStart == null && hit != null) {
                dragStart = dragAnchor(mode, hit);
            } else if (!useDown && dragStart != null) {
                if (p.isShiftKeyDown()) {
                    p.displayClientMessage(Component.literal("Cancelled").withStyle(ChatFormatting.GRAY), true);
                } else {
                    send(mode, dragStart, dragEnd(p, mode, dragStart, hit), Direction.UP);
                }
                dragStart = null;
            }
            // preview
            if (dragStart != null) {
                BlockPos end = dragEnd(p, mode, dragStart, hit);
                Box box = Plans.dragBox(mode, dragStart, end, SETTINGS.height);
                PREVIEW.add(new Preview(box, 0.3f, 0.9f, 1f));
                status = mode == Mode.FLOOR ? box.sx() + " x " + box.sz()
                        : box.sx() + " x " + box.sz() + "  (" + SETTINGS.height + " high)";
            } else if (hit != null) {
                BlockPos a = dragAnchor(mode, hit);
                PREVIEW.add(new Preview(Plans.Box.of(a, a), 1f, 1f, 1f));
            }
        } else {
            dragStart = null;
            if (hit != null) {
                previewClick(mc, mode, hit);
                if (useDown && !prevUseDown) send(mode, hit.getBlockPos(), hit.getBlockPos(), hit.getDirection());
            }
        }
        prevUseDown = useDown;
    }

    private static void previewClick(Minecraft mc, Mode mode, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        Direction side = hit.getDirection();
        boolean horizontal = side.getAxis().isHorizontal();
        switch (mode) {
            case ROOF -> {
                Plans.Footprint fp = Plans.detect(mc.level, pos);
                if (fp == null) {
                    PREVIEW.add(new Preview(Box.of(pos, pos), 1f, 0.3f, 0.3f));
                    status = "No building found here";
                } else {
                    int sx = fp.maxX() - fp.minX() + 3, sz = fp.maxZ() - fp.minZ() + 3;
                    int rise = switch (SETTINGS.roofStyle) {
                        case GABLE, HIP -> (Math.min(sx, sz) + 1) / 2;
                        case SHED -> Math.min(sx, sz);
                        case FLAT -> 1;
                    };
                    int y0 = SETTINGS.roofStyle == Palette.RoofStyle.FLAT ? fp.topY() + 1 : fp.topY();
                    PREVIEW.add(new Preview(new Box(fp.minX() - 1, y0, fp.minZ() - 1, fp.maxX() + 1, y0 + rise - 1, fp.maxZ() + 1), 1f, 0.75f, 0.2f));
                    status = SETTINGS.roofStyle.label() + " roof, " + sx + " x " + sz;
                }
            }
            case WINDOW -> {
                if (!horizontal) { PREVIEW.add(new Preview(Box.of(pos, pos), 1f, 0.3f, 0.3f)); status = "Aim at the side of a wall"; return; }
                PREVIEW.add(new Preview(Plans.windowBox(pos, side, SETTINGS.window.w, SETTINGS.window.h), 0.4f, 0.8f, 1f));
                status = SETTINGS.window.label() + " " + SETTINGS.glass.label();
            }
            case DOOR -> {
                if (!horizontal) { PREVIEW.add(new Preview(Box.of(pos, pos), 1f, 0.3f, 0.3f)); status = "Aim at the side of a wall"; return; }
                PREVIEW.add(new Preview(Plans.doorBox(mc.level, pos, side, SETTINGS.door), 0.6f, 1f, 0.4f));
                status = SETTINGS.wood.label() + " " + SETTINGS.door.label();
            }
            default -> {}
        }
    }

    private static void send(Mode mode, BlockPos a, BlockPos b, Direction side) {
        Network.CHANNEL.sendToServer(new Network.BuildPacket(mode.ordinal(), a, b, side, SETTINGS.toArray()));
    }

    private static BlockHitResult pick(LocalPlayer p) {
        HitResult hr = p.pick(REACH, 1f, false);
        if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK) return bhr;
        return null;
    }

    /** Rooms/walls sit on top of what you click; floors replace what you click. */
    private static BlockPos dragAnchor(Mode mode, BlockHitResult hit) {
        return mode == Mode.FLOOR ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
    }

    /**
     * Sims-style dragging: intersect the look ray with the horizontal plane the drag started on,
     * so you can drag out over empty air or hills without the box jumping around.
     */
    private static BlockPos dragEnd(LocalPlayer p, Mode mode, BlockPos start, BlockHitResult hit) {
        double planeY = mode == Mode.FLOOR ? start.getY() + 1 : start.getY();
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
        return Plans.fixDragEnd(mode, start, end);
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || PREVIEW.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!holdingWand(mc.player)) return;

        PoseStack ps = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        for (Preview pv : PREVIEW) {
            Box b = pv.box();
            AABB aabb = new AABB(b.x0(), b.y0(), b.z0(), b.x1() + 1, b.y1() + 1, b.z1() + 1).inflate(0.005);
            LevelRenderer.renderLineBox(ps, lines, aabb, pv.r(), pv.g(), pv.b(), 1f);
            // faint grid on the base so it reads like Sims tiles
            if (b.sx() > 1 || b.sz() > 1) {
                for (int x = b.x0() + 1; x <= b.x1(); x++)
                    LevelRenderer.renderLineBox(ps, lines, new AABB(x, b.y0() + 0.01, b.z0(), x, b.y0() + 0.01, b.z1() + 1), pv.r(), pv.g(), pv.b(), 0.35f);
                for (int z = b.z0() + 1; z <= b.z1(); z++)
                    LevelRenderer.renderLineBox(ps, lines, new AABB(b.x0(), b.y0() + 0.01, z, b.x1() + 1, b.y0() + 0.01, z), pv.r(), pv.g(), pv.b(), 0.35f);
            }
        }
        ps.popPose();
        buffers.endBatch(RenderType.lines());
    }
}

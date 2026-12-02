package com.simbuild.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/** Draws a little 3D model of some blocks inside a GUI rectangle (catalog and save previews). */
public final class MiniRender {
    private MiniRender() {}

    private static final int MAX_BLOCKS = 4000;

    /** Draw a piece of furniture: its blocks, or its LittleTiles boxes. */
    public static void draw(GuiGraphics g, com.simbuild.furniture.Furniture f, com.simbuild.build.BuildSettings s,
                            int x, int y, int w, int h, float yaw, float pitch, float zoom) {
        java.util.List<com.simbuild.furniture.PreviewBox> boxes = f.previewBoxes(net.minecraft.core.Direction.SOUTH, s);
        if (!boxes.isEmpty()) drawBoxes(g, boxes, x, y, w, h, yaw, pitch, zoom);
        else draw(g, f.previewBlocks(BlockPos.ZERO, net.minecraft.core.Direction.SOUTH, s), x, y, w, h, yaw, pitch, zoom);
    }

    /** Draw sub-block boxes, each as a stretched block model with its tint. */
    public static void drawBoxes(GuiGraphics g, java.util.List<com.simbuild.furniture.PreviewBox> boxes, int x, int y, int w, int h,
                                 float yaw, float pitch, float zoom) {
        if (boxes.isEmpty()) return;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (com.simbuild.furniture.PreviewBox b : boxes) {
            minX = Math.min(minX, b.x0()); maxX = Math.max(maxX, b.x1());
            minY = Math.min(minY, b.y0()); maxY = Math.max(maxY, b.y1());
            minZ = Math.min(minZ, b.z0()); maxZ = Math.max(maxZ, b.z1());
        }
        float sx = maxX - minX, sy = maxY - minY, sz = maxZ - minZ;
        float diag = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        float scale = Math.min(w, h) / Math.max(0.8f, diag) * 0.95f * zoom;
        Minecraft mc = Minecraft.getInstance();
        g.flush();
        g.enableScissor(x, y, x + w, y + h);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x + w / 2f, y + h / 2f, 400);
        ps.scale(scale, -scale, scale);
        ps.mulPose(Axis.XP.rotationDegrees(pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.translate(-(minX + sx / 2f), -(minY + sy / 2f), -(minZ + sz / 2f));
        RenderSystem.enableDepthTest();
        Lighting.setupFor3DItems();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        renderBoxes(ps, buf, boxes, 1f);
        buf.endBatch();
        ps.popPose();
        g.disableScissor();
    }

    /** Render boxes into a buffer at the current pose (also used for in-world ghosts). */
    public static void renderBoxes(PoseStack ps, MultiBufferSource buf, java.util.List<com.simbuild.furniture.PreviewBox> boxes, float alpha) {
        BlockRenderDispatcher br = Minecraft.getInstance().getBlockRenderer();
        int n = 0;
        for (com.simbuild.furniture.PreviewBox b : boxes) {
            if (n++ > MAX_BLOCKS) break;
            ps.pushPose();
            ps.translate(b.x0(), b.y0(), b.z0());
            ps.scale(Math.max(0.001f, b.x1() - b.x0()), Math.max(0.001f, b.y1() - b.y0()), Math.max(0.001f, b.z1() - b.z0()));
            try {
                br.renderSingleBlock(b.state(), ps, Tinted.wrap(buf, b.color(), alpha), 0xF000F0, OverlayTexture.NO_OVERLAY);
            } catch (RuntimeException ignored) {
                // skip anything that can't render outside a world
            }
            ps.popPose();
        }
    }

    public static void draw(GuiGraphics g, Map<BlockPos, BlockState> blocks, int x, int y, int w, int h, float yaw, float pitch, float zoom) {
        if (blocks.isEmpty()) return;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : blocks.keySet()) {
            minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
            minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
            minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
        }
        float sx = maxX - minX + 1, sy = maxY - minY + 1, sz = maxZ - minZ + 1;
        float diag = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        float scale = Math.min(w, h) / Math.max(1.5f, diag) * 0.95f * zoom;

        Minecraft mc = Minecraft.getInstance();
        g.flush();
        g.enableScissor(x, y, x + w, y + h);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x + w / 2f, y + h / 2f, 400);
        ps.scale(scale, -scale, scale);
        ps.mulPose(Axis.XP.rotationDegrees(pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.translate(-(minX + sx / 2f), -(minY + sy / 2f), -(minZ + sz / 2f));

        RenderSystem.enableDepthTest();
        Lighting.setupFor3DItems();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        BlockRenderDispatcher br = mc.getBlockRenderer();
        int n = 0;
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            if (n++ > MAX_BLOCKS) break;
            BlockPos p = e.getKey();
            ps.pushPose();
            ps.translate(p.getX(), p.getY(), p.getZ());
            try {
                br.renderSingleBlock(e.getValue(), ps, buf, 0xF000F0, OverlayTexture.NO_OVERLAY);
            } catch (RuntimeException ignored) {
                // skip blocks that can't render without a world
            }
            ps.popPose();
        }
        buf.endBatch();
        ps.popPose();
        g.disableScissor();
    }
}

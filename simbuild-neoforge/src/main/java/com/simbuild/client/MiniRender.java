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
        if (f instanceof com.simbuild.blueprint.BlueprintFurniture bp && bp.blueprint.entries.size() > MAX_BLOCKS) {
            // big saved builds: work out a simplified model once, in the background, not every frame
            java.util.concurrent.CompletableFuture<Map<BlockPos, BlockState>> m = BIG.computeIfAbsent(bp.blueprint,
                    k -> java.util.concurrent.CompletableFuture.supplyAsync(() -> reduce(f.previewBlocks(BlockPos.ZERO,
                            net.minecraft.core.Direction.SOUTH, new com.simbuild.build.BuildSettings()))));
            if (m.isDone() && !m.isCompletedExceptionally()) draw(g, m.join(), x, y, w, h, yaw, pitch, zoom);
            else g.drawCenteredString(Minecraft.getInstance().font, "...", x + w / 2, y + h / 2 - 4, 0xFFFFFFFF);
            return;
        }
        java.util.List<com.simbuild.furniture.PreviewBox> boxes = f.previewBoxes(net.minecraft.core.Direction.SOUTH, s);
        if (!boxes.isEmpty()) drawBoxes(g, boxes, x, y, w, h, yaw, pitch, zoom);
        else draw(g, f.previewBlocks(BlockPos.ZERO, net.minecraft.core.Direction.SOUTH, s), x, y, w, h, yaw, pitch, zoom);
    }

    private static final Map<Object, java.util.concurrent.CompletableFuture<Map<BlockPos, BlockState>>> BIG = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * A version of a big build that's quick to draw: only blocks you can see from outside, and if that's still
     * too many, one block for every 2x2x2 (or 3x3x3...) - the picture just gets drawn at a smaller scale.
     */
    public static Map<BlockPos, BlockState> reduce(Map<BlockPos, BlockState> blocks) {
        if (blocks.size() <= MAX_BLOCKS) return blocks;
        Map<BlockPos, BlockState> cur = outside(blocks);
        for (int k = 2; cur.size() > MAX_BLOCKS && k < 4096; k++) {
            Map<BlockPos, BlockState> coarse = new java.util.HashMap<>();
            Map<BlockPos, Integer> topY = new java.util.HashMap<>();
            for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
                BlockPos p = e.getKey();
                BlockPos c = new BlockPos(Math.floorDiv(p.getX(), k), Math.floorDiv(p.getY(), k), Math.floorDiv(p.getZ(), k));
                Integer y = topY.get(c);
                if (y == null || p.getY() > y) { // the top block of each group shows best from above
                    topY.put(c, p.getY());
                    coarse.put(c, e.getValue());
                }
            }
            cur = outside(coarse);
        }
        return cur;
    }

    /** Just the blocks with at least one side open to the air. */
    private static Map<BlockPos, BlockState> outside(Map<BlockPos, BlockState> blocks) {
        Map<BlockPos, BlockState> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values())
                if (!blocks.containsKey(p.relative(d))) {
                    out.put(p, e.getValue());
                    break;
                }
        }
        return out;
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

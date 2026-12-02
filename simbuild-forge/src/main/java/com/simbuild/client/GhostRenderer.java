package com.simbuild.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simbuild.SimBuild;
import com.simbuild.build.Plans.Box;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;

/** Draws the see-through "ghost" of what you're about to build, plus outlines. */
@Mod.EventBusSubscriber(modid = SimBuild.MODID, value = Dist.CLIENT)
public final class GhostRenderer {
    private GhostRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (!ClientBuild.holdingWand(mc.player)) return;
        if (ClientBuild.PREVIEW.isEmpty() && ClientBuild.ghost.isEmpty() && ClientBuild.ghostBoxes.isEmpty()) return;

        PoseStack ps = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float pulse = 0.45f + 0.15f * (float) Math.sin((mc.level.getGameTime() + event.getPartialTick()) * 0.25);

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);

        // ghost blocks, drawn translucent
        if (!ClientBuild.ghost.isEmpty()) {
            BlockRenderDispatcher br = mc.getBlockRenderer();
            MultiBufferSource ghostBuf = ghostBuffers(buffers, pulse);
            for (Map.Entry<BlockPos, BlockState> e : ClientBuild.ghost.entrySet()) {
                BlockPos p = e.getKey();
                ps.pushPose();
                ps.translate(p.getX() + 0.01, p.getY() + 0.01, p.getZ() + 0.01);
                ps.scale(0.98f, 0.98f, 0.98f);
                try {
                    br.renderSingleBlock(e.getValue(), ps, ghostBuf, 0xF000F0, OverlayTexture.NO_OVERLAY);
                } catch (RuntimeException ignored) {
                    // some modded blocks can't render outside a world; skip them in the preview
                }
                ps.popPose();
            }
            buffers.endBatch(RenderType.translucent());
            buffers.endBatch();
        }

        // sub-block (LittleTiles) ghosts
        if (!ClientBuild.ghostBoxes.isEmpty() && ClientBuild.ghostBoxOrigin != null) {
            BlockPos o = ClientBuild.ghostBoxOrigin;
            ps.pushPose();
            ps.translate(o.getX(), o.getY(), o.getZ());
            MiniRender.renderBoxes(ps, buffers, ClientBuild.ghostBoxes, pulse + 0.1f);
            ps.popPose();
            buffers.endBatch(RenderType.translucent());
            buffers.endBatch();
        }

        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        for (ClientBuild.Preview pv : ClientBuild.PREVIEW) {
            if (!pv.filled()) continue;
            Box b = pv.box();
            LevelRenderer.addChainedFilledBoxVertices(ps, fill, b.x0(), b.y0(), b.z0(), b.x1() + 1, b.y1() + 1, b.z1() + 1,
                    pv.r(), pv.g(), pv.b(), 0.18f);
        }
        buffers.endBatch(RenderType.debugFilledBox());

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        for (ClientBuild.Preview pv : ClientBuild.PREVIEW) {
            Box b = pv.box();
            AABB aabb = new AABB(b.x0(), b.y0(), b.z0(), b.x1() + 1, b.y1() + 1, b.z1() + 1).inflate(0.005);
            LevelRenderer.renderLineBox(ps, lines, aabb, pv.r(), pv.g(), pv.b(), 1f);
            // faint grid on the base so it reads like Sims tiles
            if (!pv.filled() && (b.sx() > 2 || b.sz() > 2)) {
                for (int x = b.x0() + 1; x <= b.x1(); x++)
                    LevelRenderer.renderLineBox(ps, lines, new AABB(x, b.y0() + 0.01, b.z0(), x, b.y0() + 0.01, b.z1() + 1), pv.r(), pv.g(), pv.b(), 0.35f);
                for (int z = b.z0() + 1; z <= b.z1(); z++)
                    LevelRenderer.renderLineBox(ps, lines, new AABB(b.x0(), b.y0() + 0.01, z, b.x1() + 1, b.y0() + 0.01, z), pv.r(), pv.g(), pv.b(), 0.35f);
            }
        }
        buffers.endBatch(RenderType.lines());
        ps.popPose();
    }

    /**
     * Routes normal block layers into the translucent layer with reduced alpha, so ghosts are see-through.
     * Anything else (block-entity items like chests and beds) renders normally.
     */
    private static MultiBufferSource ghostBuffers(MultiBufferSource.BufferSource real, float alpha) {
        return type -> {
            if (type == RenderType.solid() || type == RenderType.cutout() || type == RenderType.cutoutMipped() || type == RenderType.translucent()) {
                return new Fade(real.getBuffer(RenderType.translucent()), alpha);
            }
            return real.getBuffer(type);
        };
    }

    /** Multiplies vertex alpha. */
    private record Fade(VertexConsumer d, float alpha) implements VertexConsumer {
        @Override public VertexConsumer vertex(double x, double y, double z) { return d.vertex(x, y, z); }
        @Override public VertexConsumer color(int r, int g, int b, int a) { return d.color(r, g, b, (int) (a * alpha)); }
        @Override public VertexConsumer uv(float u, float v) { return d.uv(u, v); }
        @Override public VertexConsumer overlayCoords(int u, int v) { return d.overlayCoords(u, v); }
        @Override public VertexConsumer uv2(int u, int v) { return d.uv2(u, v); }
        @Override public VertexConsumer normal(float x, float y, float z) { return d.normal(x, y, z); }
        @Override public void endVertex() { d.endVertex(); }
        @Override public void defaultColor(int r, int g, int b, int a) { d.defaultColor(r, g, b, (int) (a * alpha)); }
        @Override public void unsetDefaultColor() { d.unsetDefaultColor(); }

        @Override
        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay, int light,
                           float nx, float ny, float nz) {
            d.vertex(x, y, z, r, g, b, a * alpha, u, v, overlay, light, nx, ny, nz);
        }
    }
}

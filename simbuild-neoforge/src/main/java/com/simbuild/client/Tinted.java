package com.simbuild.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/** Buffer wrappers that tint (LittleTiles colours) and/or fade (ghosts) whatever is drawn through them. */
public final class Tinted {
    private Tinted() {}

    /**
     * @param argb tint colour, or -1 for none
     * @param alpha 1 for solid; less than 1 routes block layers into the translucent layer
     */
    public static MultiBufferSource wrap(MultiBufferSource real, int argb, float alpha) {
        float r = argb == -1 ? 1 : ((argb >> 16) & 0xFF) / 255f;
        float g = argb == -1 ? 1 : ((argb >> 8) & 0xFF) / 255f;
        float b = argb == -1 ? 1 : (argb & 0xFF) / 255f;
        float a = (argb == -1 ? 1 : ((argb >>> 24) & 0xFF) / 255f) * alpha;
        boolean fade = a < 0.999f;
        return type -> {
            boolean blockLayer = type == RenderType.solid() || type == RenderType.cutout() || type == RenderType.cutoutMipped() || type == RenderType.translucent();
            if (!blockLayer) return real.getBuffer(type);
            VertexConsumer vc = real.getBuffer(fade ? RenderType.translucent() : type);
            return new Mul(vc, r, g, b, a);
        };
    }

    private record Mul(VertexConsumer d, float r, float g, float b, float a) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return d.addVertex(x, y, z); }
        @Override public VertexConsumer setColor(int cr, int cg, int cb, int ca) { return d.setColor((int) (cr * r), (int) (cg * g), (int) (cb * b), (int) (ca * a)); }
        @Override public VertexConsumer setUv(float u, float v) { return d.setUv(u, v); }
        @Override public VertexConsumer setUv1(int u, int v) { return d.setUv1(u, v); }
        @Override public VertexConsumer setUv2(int u, int v) { return d.setUv2(u, v); }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return d.setNormal(x, y, z); }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            int ca = color >>> 24, cr = color >> 16 & 0xFF, cg = color >> 8 & 0xFF, cb = color & 0xFF;
            d.addVertex(x, y, z, (int) (ca * a) << 24 | (int) (cr * r) << 16 | (int) (cg * g) << 8 | (int) (cb * b), u, v, overlay, light, nx, ny, nz);
        }
    }
}

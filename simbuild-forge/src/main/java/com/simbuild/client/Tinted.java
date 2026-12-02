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
        @Override public VertexConsumer vertex(double x, double y, double z) { return d.vertex(x, y, z); }
        @Override public VertexConsumer color(int cr, int cg, int cb, int ca) { return d.color((int) (cr * r), (int) (cg * g), (int) (cb * b), (int) (ca * a)); }
        @Override public VertexConsumer uv(float u, float v) { return d.uv(u, v); }
        @Override public VertexConsumer overlayCoords(int u, int v) { return d.overlayCoords(u, v); }
        @Override public VertexConsumer uv2(int u, int v) { return d.uv2(u, v); }
        @Override public VertexConsumer normal(float x, float y, float z) { return d.normal(x, y, z); }
        @Override public void endVertex() { d.endVertex(); }
        @Override public void defaultColor(int cr, int cg, int cb, int ca) { d.defaultColor((int) (cr * r), (int) (cg * g), (int) (cb * b), (int) (ca * a)); }
        @Override public void unsetDefaultColor() { d.unsetDefaultColor(); }

        @Override
        public void vertex(float x, float y, float z, float cr, float cg, float cb, float ca, float u, float v, int overlay, int light,
                           float nx, float ny, float nz) {
            d.vertex(x, y, z, cr * r, cg * g, cb * b, ca * a, u, v, overlay, light, nx, ny, nz);
        }
    }
}

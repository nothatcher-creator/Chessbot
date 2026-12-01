package com.mechachameleon.client;

import com.mechachameleon.MechaChameleonMod;
import com.mechachameleon.entity.MechaChameleonEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

public class MechaChameleonRenderer extends MobEntityRenderer<MechaChameleonEntity, MechaChameleonModel<MechaChameleonEntity>> {
    static final Identifier TEXTURE = MechaChameleonMod.id("textures/entity/mecha_chameleon.png");
    static final Identifier GLOW_TEXTURE = MechaChameleonMod.id("textures/entity/mecha_chameleon_glow.png");
    private static final float SHADOW = 0.6f;

    public MechaChameleonRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new MechaChameleonModel<>(ctx.getPart(MechaChameleonClient.MODEL_LAYER)), SHADOW);
        this.addFeature(new GlowFeature(this));
    }

    @Override
    public void render(MechaChameleonEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        float alpha = visibleAlpha(entity, tickDelta);
        this.shadowRadius = SHADOW * alpha;
        this.model.setTint(((int) (alpha * 255f) << 24) | entity.getCamoColor(tickDelta));
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }

    /** Owners always see a faint outline of their own chameleon so they don't lose it. */
    static float visibleAlpha(MechaChameleonEntity entity, float tickDelta) {
        float alpha = entity.getCloakAlpha(tickDelta);
        var player = MinecraftClient.getInstance().player;
        if (player != null && entity.isTamed() && entity.isOwner(player)) {
            alpha = Math.max(alpha, 0.4f);
        }
        return alpha;
    }

    @Nullable
    @Override
    protected RenderLayer getRenderLayer(MechaChameleonEntity entity, boolean showBody, boolean translucent,
                                         boolean showOutline) {
        if (!showBody && !translucent && !showOutline) return null;
        if (showOutline && !showBody) return RenderLayer.getOutline(TEXTURE);
        return RenderLayer.getEntityTranslucent(TEXTURE);
    }

    @Override
    public Identifier getTexture(MechaChameleonEntity entity) {
        return TEXTURE;
    }

    /** Emissive eye lenses and power conduits. Cyan when tamed, amber when wild, red when hunting. */
    private static class GlowFeature extends FeatureRenderer<MechaChameleonEntity, MechaChameleonModel<MechaChameleonEntity>> {
        GlowFeature(FeatureRendererContext<MechaChameleonEntity, MechaChameleonModel<MechaChameleonEntity>> context) {
            super(context);
        }

        @Override
        public void render(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                           MechaChameleonEntity entity, float limbAngle, float limbDistance, float tickDelta,
                           float animationProgress, float headYaw, float headPitch) {
            int rgb;
            if (entity.getTarget() != null || entity.isAttacking()) rgb = 0xFF3030;
            else if (entity.isTamed()) rgb = 0x30FFE0;
            else rgb = 0xFFB020;

            // Fade conduits while cloaked, but keep a faint glint in the eyes.
            float brightness = 0.25f + 0.75f * visibleAlpha(entity, tickDelta);
            int r = (int) (((rgb >> 16) & 0xFF) * brightness);
            int g = (int) (((rgb >> 8) & 0xFF) * brightness);
            int b = (int) ((rgb & 0xFF) * brightness);

            renderGlow(this.getContextModel(), matrices, vertexConsumers, 0xFF000000 | (r << 16) | (g << 8) | b);
        }
    }

    static void renderGlow(MechaChameleonModel<?> model, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int argb) {
        VertexConsumer consumer = vertexConsumers.getBuffer(RenderLayer.getEyes(GLOW_TEXTURE));
        model.setTintEnabled(false);
        model.render(matrices, consumer, 0xF000F0, OverlayTexture.DEFAULT_UV, argb);
        model.setTintEnabled(true);
    }
}

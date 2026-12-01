package com.mechachameleon.client;

import com.mechachameleon.entity.MechaChameleonEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.client.model.*;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;

/**
 * Hand-built model. Texture is 64x64; the hull is painted light grey so it can be
 * tinted at render time with the camouflage colour.
 */
public class MechaChameleonModel<T extends LivingEntity> extends EntityModel<T> {
    private final ModelPart root;
    private final ModelPart body;
    private final ModelPart head;
    private final ModelPart leftEye;
    private final ModelPart rightEye;
    private final ModelPart tongue;
    private final ModelPart tail1;
    private final ModelPart tail2;
    private final ModelPart tail3;
    private final ModelPart frontLeftLeg;
    private final ModelPart frontRightLeg;
    private final ModelPart backLeftLeg;
    private final ModelPart backRightLeg;

    /** ARGB multiplier applied to the hull; set by the renderer each frame. */
    private int tint = -1;
    private boolean tintEnabled = true;

    public MechaChameleonModel(ModelPart root) {
        this.root = root;
        this.body = root.getChild("body");
        this.head = body.getChild("head");
        this.leftEye = head.getChild("left_eye");
        this.rightEye = head.getChild("right_eye");
        this.tongue = head.getChild("tongue");
        this.tail1 = body.getChild("tail1");
        this.tail2 = tail1.getChild("tail2");
        this.tail3 = tail2.getChild("tail3");
        this.frontLeftLeg = root.getChild("front_left_leg");
        this.frontRightLeg = root.getChild("front_right_leg");
        this.backLeftLeg = root.getChild("back_left_leg");
        this.backRightLeg = root.getChild("back_right_leg");
    }

    public static TexturedModelData getTexturedModelData() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();

        ModelPartData body = root.addChild("body",
                ModelPartBuilder.create().uv(0, 0).cuboid(-4f, -3f, -7f, 8f, 7f, 14f),
                ModelTransform.pivot(0f, 14f, 0f));
        // Dorsal armour crest
        body.addChild("crest",
                ModelPartBuilder.create().uv(0, 35).cuboid(-1f, -6f, -6f, 2f, 3f, 12f),
                ModelTransform.NONE);
        // Twin exhaust stacks
        body.addChild("left_exhaust",
                ModelPartBuilder.create().uv(0, 50).cuboid(-1f, -1f, 0f, 2f, 2f, 3f),
                ModelTransform.of(2.5f, -3.5f, 4f, -0.6f, 0f, 0f));
        body.addChild("right_exhaust",
                ModelPartBuilder.create().uv(0, 50).mirrored().cuboid(-1f, -1f, 0f, 2f, 2f, 3f),
                ModelTransform.of(-2.5f, -3.5f, 4f, -0.6f, 0f, 0f));

        ModelPartData head = body.addChild("head",
                ModelPartBuilder.create().uv(0, 21).cuboid(-3.5f, -3.5f, -7f, 7f, 7f, 7f),
                ModelTransform.pivot(0f, -0.5f, -7f));
        // Chameleon casque (helmet ridge)
        head.addChild("casque",
                ModelPartBuilder.create().uv(28, 21).cuboid(-1.5f, -3f, -3f, 3f, 3f, 6f),
                ModelTransform.of(0f, -3f, -2f, 0.35f, 0f, 0f));
        // Independently-swivelling turret eyes
        head.addChild("left_eye",
                ModelPartBuilder.create().uv(44, 0).cuboid(0f, -1.5f, -1.5f, 2f, 3f, 3f),
                ModelTransform.pivot(3f, -1f, -4f));
        head.addChild("right_eye",
                ModelPartBuilder.create().uv(44, 0).mirrored().cuboid(-2f, -1.5f, -1.5f, 2f, 3f, 3f),
                ModelTransform.pivot(-3f, -1f, -4f));
        // Grapple tongue: 8px (half a block) long, stretched along Z at render time.
        head.addChild("tongue",
                ModelPartBuilder.create().uv(28, 45).cuboid(-0.5f, -0.5f, -8f, 1f, 1f, 8f),
                ModelTransform.pivot(0f, 1.5f, -6.5f));

        ModelPartData tail1 = body.addChild("tail1",
                ModelPartBuilder.create().uv(40, 35).cuboid(-2f, -2f, 0f, 4f, 4f, 6f),
                ModelTransform.pivot(0f, -0.5f, 6.5f));
        ModelPartData tail2 = tail1.addChild("tail2",
                ModelPartBuilder.create().uv(46, 21).cuboid(-1.5f, -1.5f, 0f, 3f, 3f, 5f),
                ModelTransform.pivot(0f, 0f, 5.5f));
        tail2.addChild("tail3",
                ModelPartBuilder.create().uv(44, 6).cuboid(-1f, -1f, 0f, 2f, 2f, 4f),
                ModelTransform.pivot(0f, 0f, 4.5f));

        ModelPartBuilder leg = ModelPartBuilder.create().uv(28, 35).cuboid(-1.5f, 0f, -1.5f, 3f, 7f, 3f);
        ModelPartBuilder legMirrored = ModelPartBuilder.create().uv(28, 35).mirrored().cuboid(-1.5f, 0f, -1.5f, 3f, 7f, 3f);
        root.addChild("front_left_leg", leg, ModelTransform.pivot(4.5f, 17f, -4.5f));
        root.addChild("front_right_leg", legMirrored, ModelTransform.pivot(-4.5f, 17f, -4.5f));
        root.addChild("back_left_leg", leg, ModelTransform.pivot(4.5f, 17f, 4.5f));
        root.addChild("back_right_leg", legMirrored, ModelTransform.pivot(-4.5f, 17f, 4.5f));

        return TexturedModelData.of(data, 64, 64);
    }

    public void setTint(int argb) {
        this.tint = argb;
    }

    public void setTintEnabled(boolean enabled) {
        this.tintEnabled = enabled;
    }

    @Override
    public void animateModel(T entity, float limbAngle, float limbDistance, float tickDelta) {
        float tongueLength = entity instanceof MechaChameleonEntity c ? c.getTongueLength(tickDelta) : 0f;
        tongue.visible = tongueLength > 0.05f;
        tongue.zScale = tongueLength / 0.5f;
    }

    @Override
    public void setAngles(T entity, float limbAngle, float limbDistance, float age,
                          float headYaw, float headPitch) {
        head.yaw = headYaw * MathHelper.RADIANS_PER_DEGREE;
        head.pitch = headPitch * MathHelper.RADIANS_PER_DEGREE;

        // Each eye wanders on its own schedule, like a real chameleon.
        leftEye.yaw = 0.5f * MathHelper.sin(age * 0.045f);
        leftEye.pitch = 0.35f * MathHelper.sin(age * 0.031f + 1.3f);
        rightEye.yaw = 0.5f * MathHelper.sin(age * 0.037f + 2.1f);
        rightEye.pitch = 0.35f * MathHelper.sin(age * 0.052f + 0.4f);
        if (tongue.visible) { // lock on
            leftEye.yaw = -0.6f;
            rightEye.yaw = 0.6f;
            leftEye.pitch = rightEye.pitch = 0f;
        }

        // Tail curls tightly when idle and loosens as it walks.
        float curl = 1f - MathHelper.clamp(limbDistance * 1.5f, 0f, 0.6f);
        tail1.pitch = -0.15f + 0.05f * MathHelper.sin(age * 0.08f);
        tail2.pitch = (0.55f + 0.12f * MathHelper.sin(age * 0.08f + 0.8f)) * curl;
        tail3.pitch = (1.15f + 0.2f * MathHelper.sin(age * 0.08f + 1.6f)) * curl;
        tail1.yaw = 0.15f * MathHelper.cos(limbAngle * 0.6662f) * limbDistance;

        boolean sitting = entity instanceof MechaChameleonEntity c ? c.isInSittingPose() : entity.isInSneakingPose();
        if (sitting) {
            body.pivotY = 18f;
            float legY = 21f;
            frontLeftLeg.pivotY = frontRightLeg.pivotY = backLeftLeg.pivotY = backRightLeg.pivotY = legY;
            frontLeftLeg.pitch = frontRightLeg.pitch = -1.4f;
            backLeftLeg.pitch = backRightLeg.pitch = 1.4f;
            frontLeftLeg.roll = backLeftLeg.roll = -0.2f;
            frontRightLeg.roll = backRightLeg.roll = 0.2f;
        } else {
            body.pivotY = 14f + 0.3f * MathHelper.sin(age * 0.1f) * (1f - limbDistance);
            frontLeftLeg.pivotY = frontRightLeg.pivotY = backLeftLeg.pivotY = backRightLeg.pivotY = 17f;
            float swing = MathHelper.cos(limbAngle * 0.6662f) * 1.2f * limbDistance;
            // Diagonal gait: front-left with back-right
            frontLeftLeg.pitch = swing;
            backRightLeg.pitch = swing;
            frontRightLeg.pitch = -swing;
            backLeftLeg.pitch = -swing;
            frontLeftLeg.roll = backLeftLeg.roll = -0.12f;
            frontRightLeg.roll = backRightLeg.roll = 0.12f;
        }
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumer vertices, int light, int overlay, int color) {
        root.render(matrices, vertices, light, overlay, tintEnabled ? multiply(color, tint) : color);
    }

    private static int multiply(int a, int b) {
        int alpha = ((a >>> 24) * (b >>> 24)) / 255;
        int r = (((a >> 16) & 0xFF) * ((b >> 16) & 0xFF)) / 255;
        int g = (((a >> 8) & 0xFF) * ((b >> 8) & 0xFF)) / 255;
        int bl = ((a & 0xFF) * (b & 0xFF)) / 255;
        return (alpha << 24) | (r << 16) | (g << 8) | bl;
    }
}

package com.hideandhue.client;

import com.hideandhue.paint.BodyPart;
import com.hideandhue.paint.DummyData;
import com.hideandhue.paint.DummyManager;
import com.hideandhue.paint.PartPaint;
import com.hideandhue.paint.Pose;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.world.World;

/**
 * Draws a player as a small blocky figure. Dimensions are in pixels (1/16 block) so that block
 * textures painted onto it line up texel-for-texel with real blocks. Local space: +Y up, -Z is the
 * figure's front, -X is its left.
 */
public final class FigureRenderer {
    private static final float HALF_PI = MathHelper.HALF_PI;

    private FigureRenderer() {}

    private record Ctx(MatrixStack matrices, VertexConsumer consumer, DummyData data, World world, BlockPos pos,
                       int light) {}

    public static void render(AbstractClientPlayerEntity player, float tickDelta, MatrixStack matrices,
                              VertexConsumerProvider vertexConsumers, int light) {
        DummyData data = ClientPreview.apply(player, DummyManager.get(player));
        Pose pose = data.poseEnum();

        float bodyYaw = MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw);
        float headYaw = MathHelper.wrapDegrees(MathHelper.lerpAngleDegrees(tickDelta, player.prevHeadYaw, player.headYaw) - bodyYaw);
        float pitch = MathHelper.lerp(tickDelta, player.prevPitch, player.getPitch());
        float limbSpeed = Math.min(1f, player.limbAnimator.getSpeed(tickDelta));
        float limbPos = player.limbAnimator.getPos(tickDelta);
        float swing = MathHelper.cos(limbPos * 0.6662f) * limbSpeed;

        VertexConsumer consumer = vertexConsumers.getBuffer(
                RenderLayer.getEntityCutoutNoCull(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE));
        Ctx c = new Ctx(matrices, consumer, data, player.getWorld(), player.getBlockPos(), light);

        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180f - bodyYaw));
        matrices.scale(1 / 16f, 1 / 16f, 1 / 16f);

        // Whole-figure placement per pose
        float bodyPitch = 0f;
        float[] armPitch = {0f, 0f}, armRoll = {0f, 0f}, legPitch = {0f, 0f};
        switch (pose) {
            case STAND -> {
                armPitch[0] = -swing * 0.9f;
                armPitch[1] = swing * 0.9f;
                legPitch[0] = swing * 1.1f;
                legPitch[1] = -swing * 1.1f;
                if (player.isInSneakingPose()) {
                    matrices.translate(0f, -1f, 0f);
                    bodyPitch = -0.35f;
                }
            }
            case ARMS_UP -> armPitch[0] = armPitch[1] = MathHelper.PI;
            case T_POSE -> {
                armRoll[0] = -HALF_PI;
                armRoll[1] = HALF_PI;
            }
            case SIT -> {
                matrices.translate(0f, -5f, 0f);
                legPitch[0] = legPitch[1] = HALF_PI;
                armPitch[0] = armPitch[1] = 0.5f;
            }
            case CROUCH -> {
                matrices.translate(0f, -3.5f, 0f);
                bodyPitch = -0.6f;
                legPitch[0] = legPitch[1] = 1.2f;
                armPitch[0] = armPitch[1] = 1.4f;
            }
            case LIE_DOWN -> {
                matrices.translate(0f, 1.5f, -8.5f);
                matrices.multiply(RotationAxis.POSITIVE_X.rotation(HALF_PI));
                headYaw *= 0.3f;
                pitch = 0f;
            }
        }

        // Legs
        part(c, BodyPart.LEFT_LEG, -1.5f, 6f, 0f, legPitch[0], 0f, 0f, -2.75f, 0f, -1f, -0.25f, 6f, 1f);
        part(c, BodyPart.RIGHT_LEG, 1.5f, 6f, 0f, legPitch[1], 0f, 0f, 0.25f, 0f, -1f, 2.75f, 6f, 1f);

        // Upper body pivots at the hips
        matrices.push();
        rotateAbout(matrices, 0f, 6f, 0f, bodyPitch, 0f, 0f);
        part(c, BodyPart.BODY, 0f, 6f, 0f, 0f, 0f, 0f, -3f, 6f, -1.5f, 3f, 12f, 1.5f);
        part(c, BodyPart.LEFT_ARM, -4f, 11.5f, 0f, armPitch[0], 0f, armRoll[0], -5f, 6.5f, -1f, -3f, 12f, 1f);
        part(c, BodyPart.RIGHT_ARM, 4f, 11.5f, 0f, armPitch[1], 0f, armRoll[1], 3f, 6.5f, -1f, 5f, 12f, 1f);
        part(c, BodyPart.HEAD, 0f, 12f, 0f,
                -pitch * MathHelper.RADIANS_PER_DEGREE - bodyPitch,
                -headYaw * MathHelper.RADIANS_PER_DEGREE, 0f,
                -2.5f, 12f, -2.5f, 2.5f, 17f, 2.5f);
        matrices.pop();

        matrices.pop();
    }

    private static void rotateAbout(MatrixStack m, float px, float py, float pz, float pitch, float yaw, float roll) {
        m.translate(px, py, pz);
        if (roll != 0f) m.multiply(RotationAxis.POSITIVE_Z.rotation(roll));
        if (yaw != 0f) m.multiply(RotationAxis.POSITIVE_Y.rotation(yaw));
        if (pitch != 0f) m.multiply(RotationAxis.POSITIVE_X.rotation(pitch));
        m.translate(-px, -py, -pz);
    }

    private static void part(Ctx c, BodyPart part, float px, float py, float pz, float pitch, float yaw, float roll,
                             float x0, float y0, float z0, float x1, float y1, float z1) {
        c.matrices().push();
        rotateAbout(c.matrices(), px, py, pz, pitch, yaw, roll);
        box(c, c.data().part(part), x0, y0, z0, x1, y1, z1);
        c.matrices().pop();
    }

    private static void box(Ctx c, PartPaint paint, float x0, float y0, float z0, float x1, float y1, float z1) {
        MatrixStack.Entry e = c.matrices().peek();
        float w = x1 - x0, h = y1 - y0, d = z1 - z0;
        // Each face: 4 corners (top-left, bottom-left, bottom-right, top-right), normal, face size in px
        face(c, e, paint, Direction.UP, 0, 1, 0, w, d,
                x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        face(c, e, paint, Direction.DOWN, 0, -1, 0, w, d,
                x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
        face(c, e, paint, Direction.NORTH, 0, 0, -1, w, h,
                x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0);
        face(c, e, paint, Direction.SOUTH, 0, 0, 1, w, h,
                x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1);
        face(c, e, paint, Direction.WEST, -1, 0, 0, d, h,
                x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1);
        face(c, e, paint, Direction.EAST, 1, 0, 0, d, h,
                x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0);
    }

    private static void face(Ctx c, MatrixStack.Entry e, PartPaint paint, Direction dir, float nx, float ny, float nz,
                             float fw, float fh, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        Sprite sprite;
        int rgb;
        if (paint.block().isPresent()) {
            Identifier id = paint.block().get();
            BlockSprites.Face f = BlockSprites.face(id, dir);
            sprite = f.sprite();
            rgb = BlockSprites.tint(id, f.tintIndex(), c.world(), c.pos());
        } else {
            sprite = BlockSprites.blank();
            rgb = paint.color();
        }
        int color = 0xFF000000 | rgb;
        // Show a centred fw×fh window of the 16×16 texture so texels match real blocks.
        float uSpan = sprite.getMaxU() - sprite.getMinU(), vSpan = sprite.getMaxV() - sprite.getMinV();
        float u0 = sprite.getMinU() + uSpan * (16f - Math.min(fw, 16f)) / 32f;
        float u1 = u0 + uSpan * Math.min(fw, 16f) / 16f;
        float v0 = sprite.getMinV() + vSpan * (16f - Math.min(fh, 16f)) / 32f;
        float v1 = v0 + vSpan * Math.min(fh, 16f) / 16f;
        int overlay = OverlayTexture.DEFAULT_UV;
        VertexConsumer vc = c.consumer();
        vc.vertex(e, ax, ay, az).color(color).texture(u0, v0).overlay(overlay).light(c.light()).normal(e, nx, ny, nz);
        vc.vertex(e, bx, by, bz).color(color).texture(u0, v1).overlay(overlay).light(c.light()).normal(e, nx, ny, nz);
        vc.vertex(e, cx, cy, cz).color(color).texture(u1, v1).overlay(overlay).light(c.light()).normal(e, nx, ny, nz);
        vc.vertex(e, dx, dy, dz).color(color).texture(u1, v0).overlay(overlay).light(c.light()).normal(e, nx, ny, nz);
    }
}

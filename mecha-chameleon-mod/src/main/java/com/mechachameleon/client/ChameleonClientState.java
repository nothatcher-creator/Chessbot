package com.mechachameleon.client;

import com.mechachameleon.Camouflage;
import com.mechachameleon.morph.ChameleonData;
import com.mechachameleon.morph.ChameleonMorph;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Client-only smoothed visuals (colour blending, cloak fade) for transformed players. */
public final class ChameleonClientState {
    public static final int TICKS_TO_CLOAK = 40;

    /** While the paint screen is open, your own hull shows this colour. */
    @Nullable
    public static Integer previewColor;

    private static final Map<UUID, Visual> VISUALS = new HashMap<>();

    private ChameleonClientState() {}

    static final class Visual {
        float r, g, b, pr, pg, pb;
        float alpha = 1f, prevAlpha = 1f;
        int stillTicks;
        Vec3d lastPos = Vec3d.ZERO;

        Visual(int rgb) {
            r = pr = ((rgb >> 16) & 0xFF) / 255f;
            g = pg = ((rgb >> 8) & 0xFF) / 255f;
            b = pb = (rgb & 0xFF) / 255f;
        }
    }

    public static int targetColor(PlayerEntity player, ChameleonData data) {
        if (previewColor != null && player == MinecraftClient.getInstance().player) return previewColor;
        return data.autoCamo() ? Camouflage.sample(player.getWorld(), player.getBlockPos(), data.color()) : data.color();
    }

    static void tick(ClientWorld world) {
        VISUALS.keySet().removeIf(id -> {
            PlayerEntity p = world.getPlayerByUuid(id);
            return p == null || !ChameleonMorph.isMorphed(p);
        });
        for (PlayerEntity player : world.getPlayers()) {
            ChameleonData data = ChameleonMorph.get(player);
            if (!data.morphed()) continue;
            int target = targetColor(player, data);
            Visual v = VISUALS.computeIfAbsent(player.getUuid(), id -> new Visual(target));
            v.pr = v.r; v.pg = v.g; v.pb = v.b;
            v.r += (((target >> 16) & 0xFF) / 255f - v.r) * 0.12f;
            v.g += (((target >> 8) & 0xFF) / 255f - v.g) * 0.12f;
            v.b += ((target & 0xFF) / 255f - v.b) * 0.12f;

            Vec3d pos = player.getPos();
            boolean still = pos.squaredDistanceTo(v.lastPos) < 1.0E-4 && !player.handSwinging;
            v.lastPos = pos;
            v.stillTicks = still ? v.stillTicks + 1 : 0;
            boolean cloaked = v.stillTicks > TICKS_TO_CLOAK && previewColor == null;
            v.prevAlpha = v.alpha;
            v.alpha += ((cloaked ? 0.12f : 1f) - v.alpha) * (cloaked ? 0.06f : 0.3f);
        }
    }

    public static int color(PlayerEntity player, float tickDelta) {
        if (previewColor != null && player == MinecraftClient.getInstance().player) return previewColor;
        Visual v = VISUALS.get(player.getUuid());
        if (v == null) return targetColor(player, ChameleonMorph.get(player));
        int r = (int) (MathHelper.lerp(tickDelta, v.pr, v.r) * 255f);
        int g = (int) (MathHelper.lerp(tickDelta, v.pg, v.g) * 255f);
        int b = (int) (MathHelper.lerp(tickDelta, v.pb, v.b) * 255f);
        return (MathHelper.clamp(r, 0, 255) << 16) | (MathHelper.clamp(g, 0, 255) << 8) | MathHelper.clamp(b, 0, 255);
    }

    public static float alpha(PlayerEntity player, float tickDelta) {
        Visual v = VISUALS.get(player.getUuid());
        return v == null ? 1f : MathHelper.lerp(tickDelta, v.prevAlpha, v.alpha);
    }

    /** 0..1 progress towards cloaking (for the HUD meter); 1 = fully cloaked. */
    public static float cloakCharge(PlayerEntity player) {
        Visual v = VISUALS.get(player.getUuid());
        return v == null ? 0f : Math.min(1f, v.stillTicks / (float) TICKS_TO_CLOAK);
    }
}

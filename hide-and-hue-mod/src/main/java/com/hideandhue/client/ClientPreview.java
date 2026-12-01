package com.hideandhue.client;

import com.hideandhue.paint.DummyData;
import com.hideandhue.paint.PartPaint;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import org.jetbrains.annotations.Nullable;

/** While the paint screen is open, your own figure previews the colour you're picking. */
public final class ClientPreview {
    @Nullable private static PartPaint paint;
    private static int mask;

    private ClientPreview() {}

    public static void set(int partMask, @Nullable PartPaint value) {
        mask = partMask;
        paint = value;
    }

    public static void clear() {
        paint = null;
    }

    public static DummyData apply(PlayerEntity player, DummyData data) {
        if (paint == null || player != MinecraftClient.getInstance().player) return data;
        return data.withPaint(mask, paint);
    }
}

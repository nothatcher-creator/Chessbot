package com.hideandhue.paint;

public enum Pose {
    STAND, ARMS_UP, T_POSE, SIT, CROUCH, LIE_DOWN;

    public static Pose byIndex(int i) {
        Pose[] v = values();
        return v[Math.floorMod(i, v.length)];
    }

    public Pose next() {
        return byIndex(ordinal() + 1);
    }

    public String translationKey() {
        return "pose.hideandhue." + name().toLowerCase(java.util.Locale.ROOT);
    }
}

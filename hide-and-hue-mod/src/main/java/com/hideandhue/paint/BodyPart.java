package com.hideandhue.paint;

public enum BodyPart {
    HEAD, BODY, LEFT_ARM, RIGHT_ARM, LEFT_LEG, RIGHT_LEG;

    public static final int ALL_MASK = (1 << values().length) - 1;

    public int bit() {
        return 1 << ordinal();
    }

    public String translationKey() {
        return "part.hideandhue." + name().toLowerCase(java.util.Locale.ROOT);
    }
}

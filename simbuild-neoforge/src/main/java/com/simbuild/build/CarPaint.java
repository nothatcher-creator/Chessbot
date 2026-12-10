package com.simbuild.build;

import java.util.Random;

/** Paint colours real cars come in, about as often as you see them on the road. */
public final class CarPaint {
    private CarPaint() {}

    /** RGB, weight (out of 100). */
    private static final int[][] COLOURS = {
            {0xF0F0EC, 22}, // white
            {0xE6E4DC, 4},  // pearl
            {0x1A1B1E, 19}, // black
            {0x55595E, 12}, // grey
            {0x2F3237, 4},  // charcoal
            {0xA9AEB3, 12}, // silver
            {0x1E3264, 5},  // dark blue
            {0x2F5DA8, 4},  // blue
            {0x9E1B1E, 6},  // red
            {0x5E1218, 2},  // dark red
            {0x2C4A34, 2},  // green
            {0x5A4232, 2},  // brown
            {0xB9A27C, 2},  // beige
            {0xD2691E, 2},  // orange
            {0xE0B21E, 1},  // yellow
            {0x2E8C9A, 1},  // teal
    };

    public static int random(Random r) {
        int total = 0;
        for (int[] c : COLOURS) total += c[1];
        int n = r.nextInt(total);
        for (int[] c : COLOURS) if ((n -= c[1]) < 0) return c[0];
        return COLOURS[0][0];
    }
}

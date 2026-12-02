package com.simbuild.build;

/**
 * Reads a top-down drawing of a layout into a block grid ({@link ImagePlan} cell types).
 * Dark ink becomes walls; with colours on, blue = windows, red = doors, green = garden,
 * yellow/brown = floor. Empty margins are trimmed, and areas enclosed by walls become rooms.
 */
public final class ImageAnalyzer {
    private ImageAnalyzer() {}

    public record Plan(int w, int h, byte[] grid, int walls, int rooms) {}

    /** Pixel classes before they become cells. */
    private static final byte INK = 1, BLUE = 2, RED = 3, GREEN = 4, BROWN = 5, PAPER = 0;

    private static byte classify(int argb, int threshold, boolean colors, boolean invert) {
        int a = (argb >>> 24) & 0xFF;
        if (a < 128) return PAPER; // transparent background
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        int lum = (r * 299 + g * 587 + b * 114) / 1000;
        if (colors && max - min > 60 && max > 70) {
            if (b > r + 30 && b > g + 10) return BLUE;
            if (r > g + 50 && r > b + 50 && !(g > b + 40 && r - g < 90)) return RED;
            if (g > r + 20 && g > b + 10) return GREEN;
            if (r > b + 40 && g > b + 20) return BROWN; // yellow / orange / brown
        }
        boolean ink = invert ? lum > 255 - threshold : lum < threshold;
        return ink ? INK : PAPER;
    }

    /**
     * @param argb image pixels, row by row
     * @param widthBlocks how many blocks wide the plan should be (height follows the drawing's shape)
     */
    public static Plan analyze(int[] argb, int iw, int ih, int widthBlocks, int threshold, boolean colors, boolean invert) {
        byte[] px = new byte[iw * ih];
        int minX = iw, minY = ih, maxX = -1, maxY = -1;
        for (int y = 0; y < ih; y++)
            for (int x = 0; x < iw; x++) {
                byte c = classify(argb[y * iw + x], threshold, colors, invert);
                px[y * iw + x] = c;
                if (c != PAPER) {
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                }
            }
        if (maxX < 0) return new Plan(0, 0, new byte[0], 0, 0);
        int cw = maxX - minX + 1, ch = maxY - minY + 1;
        int w = Math.max(4, Math.min(ImagePlan.MAX_W, widthBlocks));
        int h = Math.max(1, Math.min(ImagePlan.MAX_H, Math.round(w * (float) ch / cw)));
        double sx = cw / (double) w, sy = ch / (double) h;
        byte[] grid = new byte[w * h];
        int walls = 0;
        for (int gy = 0; gy < h; gy++) {
            for (int gx = 0; gx < w; gx++) {
                int x0 = minX + (int) Math.floor(gx * sx), x1 = Math.max(x0 + 1, minX + (int) Math.floor((gx + 1) * sx));
                int y0 = minY + (int) Math.floor(gy * sy), y1 = Math.max(y0 + 1, minY + (int) Math.floor((gy + 1) * sy));
                int[] count = new int[6];
                int total = 0;
                for (int y = y0; y < y1 && y < ih; y++)
                    for (int x = x0; x < x1 && x < iw; x++) {
                        count[px[y * iw + x]]++;
                        total++;
                    }
                // thin pen lines only cover a little of each cell, so a small share is enough
                int need = Math.max(1, (int) (total * 0.12));
                byte t = ImagePlan.EMPTY;
                if (count[RED] >= need) t = ImagePlan.DOOR;
                else if (count[BLUE] >= need) t = ImagePlan.WINDOW;
                else if (count[INK] >= need) t = ImagePlan.WALL;
                else if (count[GREEN] >= Math.max(1, total / 3)) t = ImagePlan.GARDEN;
                else if (count[BROWN] >= Math.max(1, total / 3)) t = ImagePlan.FLOOR;
                grid[gy * w + gx] = t;
                if (t == ImagePlan.WALL) walls++;
            }
        }
        ImagePlan.markInside(grid, w, h);
        int rooms = countRooms(grid, w, h);
        return new Plan(w, h, grid, walls, rooms);
    }

    /** Number of separate enclosed areas. */
    private static int countRooms(byte[] g, int w, int h) {
        boolean[] seen = new boolean[w * h];
        int rooms = 0;
        for (int i = 0; i < w * h; i++) {
            if (seen[i] || (g[i] != ImagePlan.INSIDE && g[i] != ImagePlan.FLOOR)) continue;
            rooms++;
            java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
            q.add(i);
            seen[i] = true;
            while (!q.isEmpty()) {
                int c = q.poll(), x = c % w, y = c / w;
                int[] n = {x > 0 ? c - 1 : -1, x < w - 1 ? c + 1 : -1, y > 0 ? c - w : -1, y < h - 1 ? c + w : -1};
                for (int k : n) {
                    if (k < 0 || seen[k] || (g[k] != ImagePlan.INSIDE && g[k] != ImagePlan.FLOOR)) continue;
                    seen[k] = true;
                    q.add(k);
                }
            }
        }
        return rooms;
    }
}

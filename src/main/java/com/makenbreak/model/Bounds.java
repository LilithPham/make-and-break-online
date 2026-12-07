package com.makenbreak.model;

import java.util.List;

/** Bounding box of a building: left/right column and height above the table. */
public record Bounds(int minX, int maxX, int width, int height) {

    public static Bounds of(List<Block> blocks) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = 0;
        for (Block b : blocks) {
            for (int[] c : b.cells()) {
                minX = Math.min(minX, c[0]);
                maxX = Math.max(maxX, c[0]);
                maxY = Math.max(maxY, c[1] + 1);
            }
        }
        return new Bounds(minX, maxX, maxX - minX + 1, maxY);
    }
}

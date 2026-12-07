package com.makenbreak.model;

/**
 * How a 1 x 1 x 3 wooden bar is turned, seen from the front.
 * Every constant knows its own width and height on the grid.
 */
public enum Orientation {
    /** lying flat: 3 wide, 1 high */
    H(3, 1),
    /** standing upright: 1 wide, 3 high */
    V(1, 3),
    /** end-on, pointing at the viewer: 1 x 1 */
    E(1, 1);

    private final int width;
    private final int height;

    Orientation(int width, int height) {
        this.width = width;
        this.height = height;
    }

    public int width() { return width; }

    public int height() { return height; }

    /** Parses "H", "V" or "E"; throws IllegalArgumentException for anything else. */
    public static Orientation parse(String code) {
        if (code == null) throw new IllegalArgumentException("orientation missing");
        return Orientation.valueOf(code.trim().toUpperCase());
    }
}

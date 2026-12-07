package com.makenbreak.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One wooden bar on the grid. Immutable: moving a block creates a new Block.
 *
 * @param id          0–9 for a physical block on the table, -1 for a block drawn on a card
 * @param orientation lying, standing or end-on
 * @param x           left-most cell (x grows to the right)
 * @param y           lowest cell (y = 0 is the table, y grows upwards)
 * @param color       colour of the block (GREY on grey cards)
 */
public record Block(int id, Orientation orientation, int x, int y, BlockColor color) {

    public Block {
        if (orientation == null || color == null) throw new IllegalArgumentException("block needs orientation and colour");
    }

    public int width() { return orientation.width(); }

    public int height() { return orientation.height(); }

    public Block atY(int newY) { return new Block(id, orientation, x, newY, color); }

    public Block atX(int newX) { return new Block(id, orientation, newX, y, color); }

    /** All grid cells this block fills, as {x, y} pairs. */
    public List<int[]> cells() {
        List<int[]> out = new ArrayList<>(3);
        for (int i = 0; i < width(); i++) {
            for (int j = 0; j < height(); j++) out.add(new int[]{x + i, y + j});
        }
        return out;
    }

    /** JSON shape shared with the browser: {id, o, x, y, c}. */
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("o", orientation.name());
        m.put("x", x);
        m.put("y", y);
        m.put("c", color.code());
        return m;
    }
}

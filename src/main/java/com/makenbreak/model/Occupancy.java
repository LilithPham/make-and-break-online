package com.makenbreak.model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Which block (by its index in a list) fills each grid cell. */
public final class Occupancy {

    private final Map<Long, Integer> cells = new HashMap<>();

    public Occupancy(List<Block> blocks) {
        for (int i = 0; i < blocks.size(); i++) {
            for (int[] c : blocks.get(i).cells()) cells.put(key(c[0], c[1]), i);
        }
    }

    private static long key(int x, int y) { return ((long) x << 32) ^ (y & 0xffffffffL); }

    public boolean has(int x, int y) { return cells.containsKey(key(x, y)); }

    /** Index of the block in that cell, or -1 if the cell is empty. */
    public int indexAt(int x, int y) {
        Integer i = cells.get(key(x, y));
        return i == null ? -1 : i;
    }
}

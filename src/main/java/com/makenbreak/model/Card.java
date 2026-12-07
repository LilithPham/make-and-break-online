package com.makenbreak.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A building card: the structure to rebuild, its printed points and its deck colour.
 * Grey cards only check the arrangement; colour cards check every block's colour too.
 */
public final class Card {

    private final int id;
    private final boolean colored;
    private final int points;
    private final CardLevel level;
    private final List<Block> blocks;

    public Card(int id, boolean colored, int points, CardLevel level, List<Block> blocks) {
        this.id = id;
        this.colored = colored;
        this.points = points;
        this.level = level;
        this.blocks = List.copyOf(blocks);
    }

    public int id() { return id; }

    public boolean colored() { return colored; }

    public int points() { return points; }

    public CardLevel level() { return level; }

    /** Number of blocks drawn on the card (3–10). */
    public int size() { return blocks.size(); }

    public List<Block> blocks() { return blocks; }

    /** Does this building on the table match the card exactly? */
    public boolean isMatchedBy(List<Block> built) {
        return built.size() == blocks.size()
                && Physics.signature(built, colored).equals(Physics.signature(blocks, colored));
    }

    /** Printed points: 3–4 blocks = 1, 5–6 = 2, 7–8 = 3, 9–10 = 4. */
    public static int pointsFor(int blockCount) {
        if (blockCount <= 4) return 1;
        if (blockCount <= 6) return 2;
        if (blockCount <= 8) return 3;
        return 4;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("n", blocks.size());
        m.put("colored", colored);
        m.put("points", points);
        m.put("level", level.code());
        m.put("blocks", blocks.stream().map(b -> {
            Map<String, Object> j = new LinkedHashMap<>();
            j.put("o", b.orientation().name());
            j.put("x", b.x());
            j.put("y", b.y());
            j.put("c", b.color().code());
            return j;
        }).toList());
        return m;
    }

    @Override
    public boolean equals(Object o) { return o instanceof Card c && c.id == id; }

    @Override
    public int hashCode() { return Integer.hashCode(id); }

    @Override
    public String toString() { return "Card#" + id + "(" + blocks.size() + " blocks, " + points + " pt)"; }
}

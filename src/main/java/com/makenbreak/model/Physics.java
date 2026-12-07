package com.makenbreak.model;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The balance rule – the "Break" in Make 'N' Break. Pure functions, shared by the
 * build table ({@link Board}) and the card generator.
 * <ul>
 *   <li>an upright or end-on bar needs something directly under it;</li>
 *   <li>a lying bar needs support under its middle cell, or under BOTH end cells (a bridge).</li>
 * </ul>
 * Anything that loses its support tumbles down.
 */
public final class Physics {

    private Physics() { }

    /** True if every cell of the block is inside a W x H grid and empty. */
    public static boolean fits(Block b, Occupancy occ, int width, int height) {
        for (int[] c : b.cells()) {
            if (c[0] < 0 || c[1] < 0 || c[0] >= width || c[1] >= height) return false;
            if (occ.has(c[0], c[1])) return false;
        }
        return true;
    }

    /** True if any cell directly under the block is filled (or the block stands on the table). */
    public static boolean touchesBelow(Block b, Occupancy occ) {
        if (b.y() == 0) return true;
        for (int i = 0; i < b.width(); i++) if (occ.has(b.x() + i, b.y() - 1)) return true;
        return false;
    }

    /** The balance rule described above. */
    public static boolean isSupported(Block b, Occupancy occ) {
        if (b.y() == 0) return true;
        int below = b.y() - 1;
        if (b.orientation() != Orientation.H) return occ.has(b.x(), below);
        return occ.has(b.x() + 1, below) || (occ.has(b.x(), below) && occ.has(b.x() + 2, below));
    }

    /** Lets a block fall straight down until it rests on something. */
    public static Block drop(Block b, Occupancy occ) {
        Block c = b;
        while (c.y() > 0 && !touchesBelow(c, occ)) c = c.atY(c.y() - 1);
        return c;
    }

    /** True if the block touches another block on any side. */
    public static boolean touchesAny(Block b, Occupancy occ) {
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] c : b.cells()) {
            for (int[] d : dirs) if (occ.has(c[0] + d[0], c[1] + d[1])) return true;
        }
        return false;
    }

    /**
     * Where would a block land if the player lets go of it with its centre at cell (cx, cy)?
     * If it overlaps something it is lifted until free, then it drops.
     */
    public static Placement resolvePlacement(int id, Orientation o, BlockColor color, int cx, int cy,
                                             List<Block> blocks, int width, int height) {
        Occupancy occ = new Occupancy(blocks);
        int x = Math.max(0, Math.min(width - o.width(), cx - o.width() / 2));
        int y = Math.max(0, Math.min(height - o.height(), cy - o.height() / 2));
        Block b = new Block(id, o, x, y, color);
        while (b.y() + o.height() <= height && !fits(b, occ, width, height)) b = b.atY(b.y() + 1);
        if (b.y() + o.height() > height) return new Placement(b, false, false);
        Block landed = drop(b, occ);
        return new Placement(landed, true, isSupported(landed, occ));
    }

    /** Result of {@link #settle}: the blocks that still stand and the ones that fell. */
    public record Settled(List<Block> kept, List<Block> fallen) { }

    /** Removes every block that has lost its balance, again and again until nothing moves. */
    public static Settled settle(List<Block> blocks) {
        List<Block> kept = new ArrayList<>(blocks);
        List<Block> fallen = new ArrayList<>();
        while (true) {
            Occupancy occ = new Occupancy(kept);
            List<Block> bad = kept.stream().filter(b -> !isSupported(b, occ)).toList();
            if (bad.isEmpty()) break;
            fallen.addAll(bad);
            kept.removeAll(bad);
        }
        return new Settled(kept, fallen);
    }

    /** Canonical description of a building; its position along the table does not matter. */
    public static String signature(List<Block> blocks, boolean withColor) {
        if (blocks.isEmpty()) return "";
        int minX = blocks.stream().mapToInt(Block::x).min().orElse(0);
        return blocks.stream()
                .map(b -> b.orientation().name() + (b.x() - minX) + "." + b.y() + (withColor ? ":" + b.color().code() : ""))
                .sorted()
                .collect(Collectors.joining("|"));
    }

    /** Number of separate pieces (blocks connected by touching sides). */
    public static int components(List<Block> blocks) {
        Occupancy occ = new Occupancy(blocks);
        boolean[] seen = new boolean[blocks.size()];
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int count = 0;
        for (int start = 0; start < blocks.size(); start++) {
            if (seen[start]) continue;
            count++;
            List<Integer> stack = new ArrayList<>(List.of(start));
            seen[start] = true;
            while (!stack.isEmpty()) {
                int i = stack.remove(stack.size() - 1);
                for (int[] c : blocks.get(i).cells()) {
                    for (int[] d : dirs) {
                        int j = occ.indexAt(c[0] + d[0], c[1] + d[1]);
                        if (j >= 0 && !seen[j]) { seen[j] = true; stack.add(j); }
                    }
                }
            }
        }
        return count;
    }
}

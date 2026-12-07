package com.makenbreak.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;

/**
 * Generates the 80 building cards of the box: many random buildings are tried and the
 * most "architectural" one (arches, broad base, balanced silhouette) is kept.
 * Line by line the same algorithm as core.js in the browser, so both produce the same deck.
 */
public final class CardGenerator {

    /** How many cards of each size: {blocks, cards}. 80 cards in total, like the box. */
    private static final int[][] DECK_PLAN = {{3, 8}, {4, 12}, {5, 16}, {6, 12}, {7, 10}, {8, 10}, {9, 6}, {10, 6}};
    public static final long DEFAULT_SEED = 2004;
    private static final int MAX_HEIGHT = 10;

    private final DoubleSupplier rand;

    public CardGenerator(long seed) { this.rand = new ParkMillerRandom(seed); }

    /** The standard deck, generated once and shared (cards are immutable). */
    private static List<Card> standard;

    public static synchronized List<Card> standardDeck() {
        if (standard == null) standard = List.copyOf(new CardGenerator(DEFAULT_SEED).generate());
        return standard;
    }

    public List<Card> generate() {
        List<Card> cards = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int id = 1;
        for (int[] plan : DECK_PLAN) {
            int n = plan[0], count = plan[1];
            int made = 0, tries = 0;
            int maxW = n <= 4 ? 5 : n <= 6 ? 7 : 8;
            while (made < count && tries++ < 4000) {
                // Step 1: build 60 random candidates and keep the most beautiful one
                List<Block> best = null;
                double bestScore = Double.NEGATIVE_INFINITY;
                for (int k = 0; k < 60; k++) {
                    List<Block> s = buildRandom(n, maxW);
                    if (s == null) continue;
                    double sc = beauty(s);
                    if (sc > bestScore) { bestScore = sc; best = s; }
                }
                if (best == null) continue;
                // Step 2: skip duplicates (a mirrored building counts as the same card)
                String sig = Physics.signature(best, false);
                if (seen.contains(sig)) continue;
                seen.add(sig);
                seen.add(Physics.signature(mirror(best), false));
                // Step 3: about 38 % of the cards are colour cards
                boolean colored = rand.getAsDouble() < 0.38;
                List<BlockColor> pool = ParkMillerRandom.shuffle(new ArrayList<>(BlockColor.PHYSICAL), rand);
                int minX = Bounds.of(best).minX();
                List<Block> blocks = new ArrayList<>();
                for (int i = 0; i < best.size(); i++) {
                    Block b = best.get(i);
                    blocks.add(new Block(-1, b.orientation(), b.x() - minX, b.y(), colored ? pool.get(i) : BlockColor.GREY));
                }
                cards.add(new Card(id++, colored, Card.pointsFor(n), n <= 5 ? CardLevel.EASY : CardLevel.HARD, blocks));
                made++;
            }
        }
        return cards;
    }

    /** Builds n blocks one after another, each dropped from above and balanced. */
    private List<Block> buildRandom(int n, int maxW) {
        List<Block> blocks = new ArrayList<>();
        Orientation[] orients = Orientation.values();
        for (int i = 0; i < n; i++) {
            Occupancy occ = new Occupancy(blocks);
            List<Block> cands = new ArrayList<>();
            List<Double> weights = new ArrayList<>();
            double total = 0;
            for (Orientation o : orients) {
                for (int x = 0; x <= maxW - o.width(); x++) {
                    Block b = Physics.drop(new Block(-1, o, x, MAX_HEIGHT + 2, BlockColor.GREY), occ);
                    if (b.y() + o.height() > MAX_HEIGHT || !Physics.isSupported(b, occ)) continue;
                    double wgt = o == Orientation.H ? 1 : o == Orientation.V ? 0.9 : 0.4;
                    if (!blocks.isEmpty() && !Physics.touchesAny(b, occ)) wgt *= 0.06;
                    wgt *= 1 + b.y() * 0.12;
                    cands.add(b);
                    weights.add(wgt);
                    total += wgt;
                }
            }
            if (cands.isEmpty()) return null;
            double r = rand.getAsDouble() * total;
            Block pick = cands.get(cands.size() - 1);
            for (int k = 0; k < cands.size(); k++) {
                if ((r -= weights.get(k)) <= 0) { pick = cands.get(k); break; }
            }
            blocks.add(pick);
        }
        return blocks;
    }

    /** How "architectural" a building looks. Higher is better. */
    private double beauty(List<Block> blocks) {
        Occupancy occ = new Occupancy(blocks);
        Bounds bb = Bounds.of(blocks);
        int holes = 0, ground = 0;
        for (int x = bb.minX(); x <= bb.maxX(); x++) {
            int top = -1;
            for (int y = bb.height() - 1; y >= 0; y--) if (occ.has(x, y)) { top = y; break; }
            for (int y = 0; y < top; y++) if (!occ.has(x, y)) holes++;
            if (occ.has(x, 0)) ground++;
        }
        // left/right mirror symmetry of the silhouette
        int same = 0, total = 0;
        for (int y = 0; y < bb.height(); y++) {
            for (int x = bb.minX(); x <= bb.maxX(); x++) {
                boolean a = occ.has(x, y), b = occ.has(bb.minX() + bb.maxX() - x, y);
                if (a || b) { total++; if (a == b) same++; }
            }
        }
        double sym = total > 0 ? (double) same / total : 0;
        long kinds = blocks.stream().map(Block::orientation).distinct().count();
        long ends = blocks.stream().filter(b -> b.orientation() == Orientation.E).count();
        double aspect = (double) bb.height() / bb.width();
        double s = Math.min(bb.height(), 7) + Math.min(bb.width(), 7) * 1.1 + Math.min(holes, 8) * 1.2
                + kinds * 2 + Math.min(ground, 4) * 0.8 + (sym > 0.85 ? 5 : sym * 2) + rand.getAsDouble() * 3;
        if (aspect > 2.1) s -= (aspect - 2.1) * 5;
        s -= Math.max(0, ends - 3) * 1.5;
        s -= (Physics.components(blocks) - 1) * 8;
        if (blocks.size() >= 5 && bb.height() <= 2) s -= 6;
        return s;
    }

    private static List<Block> mirror(List<Block> blocks) {
        Bounds bb = Bounds.of(blocks);
        return blocks.stream().map(b -> b.atX(bb.maxX() - (b.x() + b.width() - 1))).toList();
    }
}

package com.makenbreak.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * The build table of one turn: a 14 x 12 grid holding up to 10 blocks (ids 0–9).
 * All changes go through {@link #place} / {@link #lift} / {@link #clear}, so the
 * balance rule can never be broken (encapsulation).
 */
public final class Board {

    public static final int WIDTH = 14;
    public static final int HEIGHT = 12;
    public static final int BLOCK_COUNT = 10;

    private final List<Block> blocks = new ArrayList<>();

    /** Result of placing a block: where it landed, or that it toppled and came back. */
    public record PlaceResult(Placement placement, boolean placed) { }

    public List<Block> blocks() { return Collections.unmodifiableList(blocks); }

    public boolean isOnBoard(int id) { return blocks.stream().anyMatch(b -> b.id() == id); }

    public Optional<Block> find(int id) { return blocks.stream().filter(b -> b.id() == id).findFirst(); }

    /**
     * Drops block {@code id} with its centre at (cx, cy).
     *
     * @throws IllegalArgumentException for an unknown id, a block already on the table or a cell off the grid
     */
    public PlaceResult place(int id, Orientation o, int cx, int cy) {
        if (id < 0 || id >= BLOCK_COUNT) throw new IllegalArgumentException("unknown block " + id);
        if (isOnBoard(id)) throw new IllegalArgumentException("block " + id + " is already on the table");
        if (cx < 0 || cx >= WIDTH || cy < 0 || cy >= HEIGHT) throw new IllegalArgumentException("cell outside the table");
        Placement p = Physics.resolvePlacement(id, o, BlockColor.PHYSICAL.get(id), cx, cy, blocks, WIDTH, HEIGHT);
        if (!p.ok() || !p.stable()) return new PlaceResult(p, false);   // no room, or it tips over
        blocks.add(p.block());
        return new PlaceResult(p, true);
    }

    /**
     * Lifts block {@code id} off the table. Blocks that lose their balance fall too
     * and go back to the tray.
     *
     * @return the blocks that fell because of it (not including the lifted one)
     */
    public List<Block> lift(int id) {
        Block b = find(id).orElseThrow(() -> new IllegalArgumentException("block " + id + " is not on the table"));
        blocks.remove(b);
        Physics.Settled s = Physics.settle(blocks);
        blocks.clear();
        blocks.addAll(s.kept());
        return s.fallen();
    }

    public void clear() { blocks.clear(); }

    public boolean matches(Card card) { return card != null && card.isMatchedBy(blocks); }

    public List<Object> toJson() { return new ArrayList<>(blocks.stream().map(Block::toJson).toList()); }
}

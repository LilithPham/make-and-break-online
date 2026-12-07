package com.makenbreak.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/** A face-down draw pile plus its discard pile. Reshuffles the discards when it runs low. */
public final class Deck {

    private final Deque<Card> draw = new ArrayDeque<>();
    private final List<Card> discard = new ArrayList<>();
    private final Random random;

    public Deck(List<Card> cards, Random random) {
        this.random = random;
        List<Card> shuffled = new ArrayList<>(cards);
        java.util.Collections.shuffle(shuffled, random);
        draw.addAll(shuffled);
    }

    public int drawSize() { return draw.size(); }

    public int discardSize() { return discard.size(); }

    /** Draws the top card. If the pile is empty the discards are shuffled first. */
    public Card draw() {
        if (draw.isEmpty()) reshuffle();
        if (draw.isEmpty()) throw new IllegalStateException("no cards left");
        return draw.pop();
    }

    public void discard(Card c) { discard.add(c); }

    /**
     * "If the deck runs low before a builder starts": shuffle the discards under the pile.
     *
     * @return true if cards were reshuffled
     */
    public boolean topUp(int minimum) {
        if (draw.size() >= minimum || discard.isEmpty()) return false;
        List<Card> mixed = new ArrayList<>(discard);
        discard.clear();
        java.util.Collections.shuffle(mixed, random);
        mixed.forEach(draw::addLast);
        return true;
    }

    private void reshuffle() {
        List<Card> mixed = new ArrayList<>(discard);
        discard.clear();
        java.util.Collections.shuffle(mixed, random);
        draw.addAll(mixed);
    }
}

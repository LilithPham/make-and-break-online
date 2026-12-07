package com.makenbreak.game;

import com.makenbreak.model.Card;

/**
 * Strategy for how many points a completed card is worth.
 * The game asks this interface and never needs to know which variant is played (polymorphism).
 */
public interface ScoringRule {

    int valueOf(Card card);

    /** Standard rules: the number printed in the card's corners. */
    final class PrintedPoints implements ScoringRule {
        @Override
        public int valueOf(Card card) { return card.points(); }
    }

    /** "Little builders" variant: every card is worth one point. */
    final class OnePointEach implements ScoringRule {
        @Override
        public int valueOf(Card card) { return 1; }
    }
}

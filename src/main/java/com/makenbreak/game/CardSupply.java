package com.makenbreak.game;

import com.makenbreak.model.Card;
import com.makenbreak.model.CardLevel;
import com.makenbreak.model.Deck;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Where the cards come from. Subclasses decide which deck a player draws from;
 * the shared drawing / discarding logic lives here once (inheritance).
 */
public abstract class CardSupply {

    /** The deck this player draws from. */
    protected abstract Deck deckFor(GamePlayer player);

    /** The deck a card goes back to when it is discarded. */
    protected abstract Deck deckOf(Card card);

    /** Number of face-down cards per deck, for display ("all", or "easy" and "hard"). */
    public abstract Map<String, Integer> counts();

    public Card draw(GamePlayer player) { return deckFor(player).draw(); }

    public void discard(Card card) { deckOf(card).discard(card); }

    /** Tops up the player's deck before a turn. Returns true if the discards were reshuffled. */
    public boolean topUp(GamePlayer player, int minimum) { return deckFor(player).topUp(minimum); }

    /** Factory: picks the right subclass for the chosen variant. */
    public static CardSupply create(boolean kidsVariant, List<Card> cards, Random random) {
        return kidsVariant ? new Levelled(cards, random) : new Shared(cards, random);
    }

    /** Standard rules: one deck of all 80 cards for everybody. */
    static final class Shared extends CardSupply {
        private final Deck all;

        Shared(List<Card> cards, Random random) { this.all = new Deck(cards, random); }

        @Override
        protected Deck deckFor(GamePlayer player) { return all; }

        @Override
        protected Deck deckOf(Card card) { return all; }

        @Override
        public Map<String, Integer> counts() { return Map.of("all", all.drawSize()); }
    }

    /** "Little builders": a blue deck (easy) and a red deck (hard); each player uses their own level. */
    static final class Levelled extends CardSupply {
        private final Deck easy;
        private final Deck hard;

        Levelled(List<Card> cards, Random random) {
            this.easy = new Deck(cards.stream().filter(c -> c.level() == CardLevel.EASY).toList(), random);
            this.hard = new Deck(cards.stream().filter(c -> c.level() == CardLevel.HARD).toList(), random);
        }

        @Override
        protected Deck deckFor(GamePlayer player) { return player.level() == PlayerLevel.JUNIOR ? easy : hard; }

        @Override
        protected Deck deckOf(Card card) { return card.level() == CardLevel.EASY ? easy : hard; }

        @Override
        public Map<String, Integer> counts() {
            Map<String, Integer> m = new LinkedHashMap<>();
            m.put("easy", easy.drawSize());
            m.put("hard", hard.drawSize());
            return m;
        }
    }
}

package com.makenbreak.game;

import com.makenbreak.model.Board;
import com.makenbreak.model.Card;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One builder's turn: the die, the clock, the current card and the cards completed so far. */
public final class Turn {

    private final int builderIndex;
    private final Board board = new Board();
    private final List<Card> completed = new ArrayList<>();
    private int roll;            // 0 = not rolled yet
    private int seconds;
    private long endsAt;         // epoch millis, 0 = clock not started
    private Card card;
    private String from;         // name of the player who rejected the current card, or null

    Turn(int builderIndex) { this.builderIndex = builderIndex; }

    public int builderIndex() { return builderIndex; }

    public Board board() { return board; }

    public List<Card> completed() { return completed; }

    public int roll() { return roll; }

    public int seconds() { return seconds; }

    public long endsAt() { return endsAt; }

    public Card card() { return card; }

    public String from() { return from; }

    public boolean isRolled() { return roll > 0; }

    void setRoll(int roll, int seconds) {
        this.roll = roll;
        this.seconds = seconds;
    }

    void startClock(long now) { this.endsAt = now + seconds * 1000L; }

    void showCard(Card card, String from) {
        this.card = card;
        this.from = from;
        board.clear();
    }

    void complete() { completed.add(card); }

    public Map<String, Object> toJson(ScoringRule scoring) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("roll", roll);
        m.put("dur", seconds);
        m.put("endsAt", endsAt);
        m.put("card", card == null ? null : card.toJson());
        m.put("from", from);
        m.put("completed", completed.stream().map(Card::toJson).toList());
        m.put("sum", completed.stream().mapToInt(scoring::valueOf).sum());
        return m;
    }
}

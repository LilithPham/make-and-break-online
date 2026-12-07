package com.makenbreak.game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One seat at the table during a game: who sits there and what they have scored. */
public final class GamePlayer {

    private final String userId;
    private final String name;
    private final PlayerLevel level;
    private final String color;
    private int score;
    private int cardsBuilt;
    private int bestTurn;
    private boolean left;
    private final List<PendingCard> pending = new ArrayList<>();

    public GamePlayer(String userId, String name, PlayerLevel level, String color) {
        this.userId = userId;
        this.name = name;
        this.level = level;
        this.color = color;
    }

    public String userId() { return userId; }

    public String name() { return name; }

    public PlayerLevel level() { return level; }

    public String color() { return color; }

    public int score() { return score; }

    public int cardsBuilt() { return cardsBuilt; }

    public int bestTurn() { return bestTurn; }

    public boolean hasLeft() { return left; }

    public List<PendingCard> pending() { return pending; }

    void addChip(int points) { score += points; }

    void recordTurn(int points, int cards) {
        score += points;
        cardsBuilt += cards;
        bestTurn = Math.max(bestTurn, points);
    }

    void markLeft() { left = true; }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userId", userId);
        m.put("name", name);
        m.put("level", level.code());
        m.put("color", color);
        m.put("score", score);
        m.put("cards", cardsBuilt);
        m.put("best", bestTurn);
        m.put("left", left);
        m.put("pending", pending.stream().map(PendingCard::toJson).toList());
        return m;
    }
}

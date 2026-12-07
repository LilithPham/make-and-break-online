package com.makenbreak.game;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The options chosen in the lobby. Immutable; values are clamped to sensible ranges.
 *
 * @param rounds    how often every player is the builder (the rules say 4)
 * @param durations seconds for die faces 1, 2 and 3
 * @param reject    "crafty builders" variant: cards may be rejected
 * @param kids      "little builders" variant: blue and red decks, one point per card
 * @param training  solo practice: one player, one turn
 */
public record GameSettings(int rounds, List<Integer> durations, boolean reject, boolean kids, boolean training) {

    public static final int MAX_ROUNDS = 4;

    public GameSettings {
        rounds = training ? 1 : Math.max(1, Math.min(MAX_ROUNDS, rounds));
        if (durations == null || durations.size() != 3) durations = List.of(60, 80, 100);
        durations = durations.stream().map(d -> Math.max(15, Math.min(300, d == null ? 60 : d))).toList();
        if (training) { reject = false; kids = false; }
    }

    public static GameSettings standard() { return new GameSettings(MAX_ROUNDS, List.of(60, 80, 100), false, false, false); }

    public static GameSettings trainingRun() { return new GameSettings(1, List.of(60, 80, 100), false, false, true); }

    /** Seconds on the timer for a die value 1, 2 or 3. */
    public int secondsFor(int dieValue) { return durations.get(dieValue - 1); }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rounds", rounds);
        m.put("durations", durations);
        m.put("reject", reject);
        m.put("kids", kids);
        m.put("training", training);
        return m;
    }
}

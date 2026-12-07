package com.makenbreak.match;

import com.makenbreak.persistence.Identifiable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A finished game, kept for the match history.
 *
 * @param mode    "multi" or "training"
 * @param results one line per player, best first
 */
public record MatchRecord(String id, String roomCode, String mode, long startedAt, long endedAt,
                          Map<String, Object> settings, List<Result> results) implements Identifiable {

    /** One player's line in a finished game. */
    public record Result(String userId, String name, int rank, int score, int cards, int bestTurn,
                         boolean winner, boolean left) {

        public Map<String, Object> toJson() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("userId", userId);
            m.put("name", name);
            m.put("rank", rank);
            m.put("score", score);
            m.put("cards", cards);
            m.put("bestTurn", bestTurn);
            m.put("winner", winner);
            m.put("left", left);
            return m;
        }
    }

    public boolean involves(String userId) { return results.stream().anyMatch(r -> r.userId().equals(userId)); }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("roomCode", roomCode);
        m.put("mode", mode);
        m.put("startedAt", startedAt);
        m.put("endedAt", endedAt);
        m.put("settings", settings);
        m.put("results", results.stream().map(Result::toJson).toList());
        return m;
    }
}

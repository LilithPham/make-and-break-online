package com.makenbreak.game;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Something noteworthy that happened in a game, for sounds and short messages in the browser.
 * A sealed interface: the compiler knows every kind of event (records below).
 */
public sealed interface GameEvent {

    /** Short type name used by the browser ("placed", "toppled", …). */
    String type();

    /** Extra fields for the browser. */
    default Map<String, Object> details() { return Map.of(); }

    default Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type());
        m.putAll(details());
        return m;
    }

    record Rolled(int value, int seconds) implements GameEvent {
        public String type() { return "rolled"; }
        public Map<String, Object> details() { return Map.of("value", value, "seconds", seconds); }
    }

    record TimerStarted() implements GameEvent {
        public String type() { return "start"; }
    }

    record Placed(int blockId) implements GameEvent {
        public String type() { return "placed"; }
        public Map<String, Object> details() { return Map.of("id", blockId); }
    }

    record Toppled(int blockId) implements GameEvent {
        public String type() { return "toppled"; }
        public Map<String, Object> details() { return Map.of("id", blockId); }
    }

    record Lifted(int blockId, int fallen) implements GameEvent {
        public String type() { return "lifted"; }
        public Map<String, Object> details() { return Map.of("id", blockId, "fallen", fallen); }
    }

    record Cleared() implements GameEvent {
        public String type() { return "cleared"; }
    }

    record CardCompleted(int points) implements GameEvent {
        public String type() { return "cardDone"; }
        public Map<String, Object> details() { return Map.of("points", points); }
    }

    record CardRejected(String from, String to, boolean free) implements GameEvent {
        public String type() { return "rejected"; }
        public Map<String, Object> details() { return Map.of("from", from, "to", to, "free", free); }
    }

    record Reshuffled() implements GameEvent {
        public String type() { return "reshuffle"; }
    }

    record TimeUp(String name, int points) implements GameEvent {
        public String type() { return "timeUp"; }
        public Map<String, Object> details() { return Map.of("name", name, "points", points); }
    }

    record GameOver() implements GameEvent {
        public String type() { return "over"; }
    }
}

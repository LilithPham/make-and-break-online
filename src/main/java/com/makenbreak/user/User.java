package com.makenbreak.user;

import com.makenbreak.persistence.Identifiable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A registered player. The password is never stored, only its salted PBKDF2 hash.
 * Statistics are updated by the server after every finished game.
 */
public final class User implements Identifiable {

    private final String id;
    private final String username;       // unique, lower case, used to log in
    private String displayName;
    private String passwordHash;
    private Role role;
    private boolean banned;
    private final long createdAt;
    private long lastSeenAt;

    private int gamesPlayed;
    private int wins;
    private int totalPoints;
    private int cardsBuilt;
    private int bestTurn;
    private int trainingBest;
    private int trainingRuns;

    public User(String id, String username, String displayName, String passwordHash, Role role, long createdAt) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.role = role;
        this.createdAt = createdAt;
        this.lastSeenAt = createdAt;
    }

    @Override
    public String id() { return id; }

    public String username() { return username; }

    public String displayName() { return displayName; }

    public String passwordHash() { return passwordHash; }

    public Role role() { return role; }

    public boolean isAdmin() { return role == Role.ADMIN; }

    public boolean isBanned() { return banned; }

    public long createdAt() { return createdAt; }

    public long lastSeenAt() { return lastSeenAt; }

    public int gamesPlayed() { return gamesPlayed; }

    public int wins() { return wins; }

    public int totalPoints() { return totalPoints; }

    public int cardsBuilt() { return cardsBuilt; }

    public int bestTurn() { return bestTurn; }

    public int trainingBest() { return trainingBest; }

    public int trainingRuns() { return trainingRuns; }

    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public void setRole(Role role) { this.role = role; }

    public void setBanned(boolean banned) { this.banned = banned; }

    public void touch(long now) { this.lastSeenAt = now; }

    /** Adds the result of a finished multiplayer game. */
    public void recordGame(int points, int cards, int bestTurnOfGame, boolean won) {
        gamesPlayed++;
        if (won) wins++;
        totalPoints += points;
        cardsBuilt += cards;
        bestTurn = Math.max(bestTurn, bestTurnOfGame);
    }

    /** Adds the result of a solo training run. Returns true if it is a new personal record. */
    public boolean recordTraining(int points, int cards) {
        trainingRuns++;
        cardsBuilt += cards;
        boolean record = points > trainingBest;
        trainingBest = Math.max(trainingBest, points);
        return record;
    }

    /** Public profile: safe to show to other players. */
    public Map<String, Object> toPublicJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("username", username);
        m.put("displayName", displayName);
        m.put("role", role.code());
        m.put("createdAt", createdAt);
        m.put("stats", statsJson());
        return m;
    }

    /** What an admin sees (adds account status, never the hash). */
    public Map<String, Object> toAdminJson() {
        Map<String, Object> m = toPublicJson();
        m.put("banned", banned);
        m.put("lastSeenAt", lastSeenAt);
        return m;
    }

    public Map<String, Object> statsJson() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("games", gamesPlayed);
        s.put("wins", wins);
        s.put("points", totalPoints);
        s.put("cards", cardsBuilt);
        s.put("bestTurn", bestTurn);
        s.put("trainingBest", trainingBest);
        s.put("trainingRuns", trainingRuns);
        return s;
    }

    /** Restores the statistics from storage (used by the repository only). */
    void restoreStats(int games, int wins, int points, int cards, int bestTurn, int trainingBest, int trainingRuns,
                      boolean banned, long lastSeenAt) {
        this.gamesPlayed = games;
        this.wins = wins;
        this.totalPoints = points;
        this.cardsBuilt = cards;
        this.bestTurn = bestTurn;
        this.trainingBest = trainingBest;
        this.trainingRuns = trainingRuns;
        this.banned = banned;
        this.lastSeenAt = lastSeenAt;
    }
}

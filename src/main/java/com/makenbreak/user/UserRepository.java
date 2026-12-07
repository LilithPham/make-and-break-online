package com.makenbreak.user;

import com.makenbreak.json.JsonObject;
import com.makenbreak.persistence.JsonFileRepository;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Stores the accounts in {@code users.json}. */
public final class UserRepository extends JsonFileRepository<User> {

    public UserRepository(Path file) { super(file); }

    public Optional<User> findByUsername(String username) {
        String key = username == null ? "" : username.trim().toLowerCase();
        return findWhere(u -> u.username().equals(key)).stream().findFirst();
    }

    @Override
    protected Map<String, Object> toJson(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.id());
        m.put("username", u.username());
        m.put("displayName", u.displayName());
        m.put("passwordHash", u.passwordHash());
        m.put("role", u.role().code());
        m.put("banned", u.isBanned());
        m.put("createdAt", u.createdAt());
        m.put("lastSeenAt", u.lastSeenAt());
        m.put("stats", u.statsJson());
        return m;
    }

    @Override
    protected User fromJson(JsonObject j) {
        User u = new User(j.str("id"), j.str("username"), j.str("displayName"), j.str("passwordHash"),
                Role.parse(j.str("role", "player")), j.longValue("createdAt", 0));
        JsonObject s = j.obj("stats");
        u.restoreStats(s.integer("games", 0), s.integer("wins", 0), s.integer("points", 0), s.integer("cards", 0),
                s.integer("bestTurn", 0), s.integer("trainingBest", 0), s.integer("trainingRuns", 0),
                j.bool("banned", false), j.longValue("lastSeenAt", 0));
        return u;
    }
}

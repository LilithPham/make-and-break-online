package com.makenbreak.match;

import com.makenbreak.json.JsonObject;
import com.makenbreak.persistence.JsonFileRepository;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Stores finished games in {@code matches.json}; keeps the newest {@value #MAX_KEPT}. */
public final class MatchRepository extends JsonFileRepository<MatchRecord> {

    public static final int MAX_KEPT = 5000;

    public MatchRepository(Path file) { super(file); }

    /** Newest first. */
    public List<MatchRecord> recent(int limit) {
        return findAll().stream().sorted(Comparator.comparingLong(MatchRecord::endedAt).reversed()).limit(limit).toList();
    }

    public List<MatchRecord> forUser(String userId, int limit) {
        return findWhere(m -> m.involves(userId)).stream()
                .sorted(Comparator.comparingLong(MatchRecord::endedAt).reversed()).limit(limit).toList();
    }

    public long countSince(long since) { return findWhere(m -> m.endedAt() >= since).size(); }

    @Override
    public MatchRecord save(MatchRecord m) {
        MatchRecord saved = super.save(m);
        if (count() > MAX_KEPT) {
            long cutoff = recent(MAX_KEPT).get(MAX_KEPT - 1).endedAt();
            deleteWhere(r -> r.endedAt() < cutoff);
        }
        return saved;
    }

    @Override
    protected Map<String, Object> toJson(MatchRecord m) { return m.toJson(); }

    @Override
    protected MatchRecord fromJson(JsonObject j) {
        List<MatchRecord.Result> results = j.list("results").stream().map(o -> {
            @SuppressWarnings("unchecked")
            JsonObject r = new JsonObject((Map<String, Object>) o);
            return new MatchRecord.Result(r.str("userId", ""), r.str("name", "?"), r.integer("rank", 0),
                    r.integer("score", 0), r.integer("cards", 0), r.integer("bestTurn", 0),
                    r.bool("winner", false), r.bool("left", false));
        }).toList();
        return new MatchRecord(j.str("id"), j.str("roomCode", ""), j.str("mode", "multi"),
                j.longValue("startedAt", 0), j.longValue("endedAt", 0), j.obj("settings").raw(), results);
    }
}

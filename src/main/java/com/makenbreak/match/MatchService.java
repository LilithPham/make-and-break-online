package com.makenbreak.match;

import com.makenbreak.game.Game;
import com.makenbreak.game.GamePlayer;
import com.makenbreak.room.Room;
import com.makenbreak.room.RoomObserver;
import com.makenbreak.user.UserService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Listens for finished games: saves them to the match history and updates every player's statistics.
 * The scores come from the server's own {@link Game}, so the leaderboard cannot be faked from a browser.
 */
public final class MatchService implements RoomObserver {

    private final MatchRepository matches;
    private final UserService users;
    private final LongSupplier clock;

    public MatchService(MatchRepository matches, UserService users, LongSupplier clock) {
        this.matches = matches;
        this.users = users;
        this.clock = clock;
    }

    @Override
    public Map<String, Object> gameFinished(Room room, Game game) {
        List<GamePlayer> ranking = game.ranking();
        List<GamePlayer> winners = game.winners();
        boolean training = game.settings().training();
        // a game where everybody but one person left counts, but not if nobody really played
        boolean anyPoints = ranking.stream().anyMatch(p -> p.score() > 0 || p.cardsBuilt() > 0);
        if (!training && !anyPoints) return Map.of();

        List<MatchRecord.Result> results = new ArrayList<>();
        int rank = 0, lastScore = Integer.MIN_VALUE, shown = 0;
        for (GamePlayer p : ranking) {
            shown++;
            if (p.score() != lastScore) { rank = shown; lastScore = p.score(); }
            results.add(new MatchRecord.Result(p.userId(), p.name(), rank, p.score(), p.cardsBuilt(), p.bestTurn(),
                    !training && winners.contains(p), p.hasLeft()));
        }
        matches.save(new MatchRecord(UUID.randomUUID().toString(), room.code(), training ? "training" : "multi",
                game.startedAt(), clock.getAsLong(), game.settings().toJson(), results));

        Map<String, Object> info = new LinkedHashMap<>();
        if (training) {
            GamePlayer p = ranking.get(0);
            boolean record = users.recordTraining(p.userId(), p.score(), p.cardsBuilt());
            info.put("trainingRecord", record && p.score() > 0);
        } else {
            for (GamePlayer p : ranking) users.recordGame(p.userId(), p.score(), p.cardsBuilt(), p.bestTurn(), winners.contains(p));
        }
        return info;
    }

    public List<MatchRecord> recent(int limit) { return matches.recent(limit); }

    public List<MatchRecord> forUser(String userId, int limit) { return matches.forUser(userId, limit); }

    public int count() { return matches.count(); }

    public long countSince(long since) { return matches.countSince(since); }
}

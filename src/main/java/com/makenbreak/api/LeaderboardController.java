package com.makenbreak.api;

import com.makenbreak.http.Request;
import com.makenbreak.http.Response;
import com.makenbreak.http.Router;
import com.makenbreak.match.MatchService;
import com.makenbreak.room.RoomManager;
import com.makenbreak.user.User;
import com.makenbreak.user.UserService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Public numbers: the leaderboard and a few site statistics. */
public final class LeaderboardController extends Controller {

    private static final Set<String> BOARDS = Set.of("wins", "points", "training");

    private final UserService users;
    private final MatchService matches;
    private final RoomManager rooms;

    public LeaderboardController(UserService users, MatchService matches, RoomManager rooms) {
        this.users = users;
        this.matches = matches;
        this.rooms = rooms;
    }

    @Override
    public void register(Router r) {
        r.get("/api/leaderboard", this::leaderboard);
        r.get("/api/stats", this::stats);
        r.get("/api/health", req -> Response.ok(Map.of("ok", true)));
    }

    private Response leaderboard(Request req) {
        String by = req.query("by", "wins");
        if (!BOARDS.contains(by)) by = "wins";
        List<Object> rows = new ArrayList<>();
        int rank = 0;
        for (User u : users.leaderboard(by, limit(req, 50, 100))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("rank", ++rank);
            row.put("id", u.id());
            row.put("displayName", u.displayName());
            row.put("stats", u.statsJson());
            rows.add(row);
        }
        return Response.ok(Map.of("by", by, "rows", rows));
    }

    private Response stats(Request req) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("players", users.count());
        m.put("games", matches.count());
        m.put("online", rooms.onlineConnections());
        m.put("openRooms", rooms.listed().size());
        return Response.ok(m);
    }
}

package com.makenbreak.api;

import com.makenbreak.http.Request;
import com.makenbreak.http.Response;
import com.makenbreak.http.Router;
import com.makenbreak.match.MatchRecord;
import com.makenbreak.match.MatchService;
import com.makenbreak.room.Room;
import com.makenbreak.room.RoomManager;
import com.makenbreak.user.Role;
import com.makenbreak.user.User;
import com.makenbreak.user.UserService;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/** The admin dashboard: site numbers, accounts (ban, promote, delete), rooms and games. */
public final class AdminController extends Controller {

    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private final UserService users;
    private final RoomManager rooms;
    private final MatchService matches;
    private final LongSupplier clock;
    private final long startedAt;

    public AdminController(UserService users, RoomManager rooms, MatchService matches, LongSupplier clock) {
        this.users = users;
        this.rooms = rooms;
        this.matches = matches;
        this.clock = clock;
        this.startedAt = clock.getAsLong();
    }

    @Override
    public void register(Router r) {
        r.get("/api/admin/overview", this::overview);
        r.get("/api/admin/users", this::listUsers);
        r.post("/api/admin/users/{id}/ban", this::ban);
        r.post("/api/admin/users/{id}/role", this::role);
        r.post("/api/admin/users/{id}/delete", this::delete);
        r.post("/api/admin/rooms/{code}/close", this::closeRoom);
    }

    private Response overview(Request req) {
        requireAdmin(req);
        long now = clock.getAsLong();
        List<User> all = users.all();
        Map<String, Object> numbers = new LinkedHashMap<>();
        numbers.put("users", all.size());
        numbers.put("newUsers7d", all.stream().filter(u -> u.createdAt() > now - 7 * DAY_MS).count());
        numbers.put("activeUsers24h", all.stream().filter(u -> u.lastSeenAt() > now - DAY_MS).count());
        numbers.put("games", matches.count());
        numbers.put("games24h", matches.countSince(now - DAY_MS));
        numbers.put("rooms", rooms.all().size());
        numbers.put("connections", rooms.onlineConnections());
        numbers.put("sessions", users.sessions().activeCount());
        numbers.put("uptimeMs", now - startedAt);
        numbers.put("memoryMb", (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024));

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("numbers", numbers);
        m.put("rooms", rooms.all().stream().map(Room::summary).toList());
        m.put("matches", matches.recent(25).stream().map(MatchRecord::toJson).toList());
        m.put("gamesPerDay", gamesPerDay(now));
        return Response.ok(m);
    }

    /** Finished games for each of the last 14 days, oldest first. */
    private List<Long> gamesPerDay(long now) {
        List<MatchRecord> recent = matches.recent(5000);
        long todayStart = now - now % DAY_MS;
        return java.util.stream.LongStream.rangeClosed(0, 13).map(i -> 13 - i).mapToObj(back -> {
            long from = todayStart - back * DAY_MS, to = from + DAY_MS;
            return recent.stream().filter(x -> x.endedAt() >= from && x.endedAt() < to).count();
        }).toList();
    }

    private Response listUsers(Request req) {
        requireAdmin(req);
        String q = req.query("q", "").trim().toLowerCase();
        List<Object> list = users.all().stream()
                .filter(u -> q.isEmpty() || u.username().contains(q) || u.displayName().toLowerCase().contains(q))
                .sorted(Comparator.comparingLong(User::createdAt).reversed())
                .limit(limit(req, 200, 1000))
                .map(u -> (Object) u.toAdminJson())
                .toList();
        return Response.ok(Map.of("users", list));
    }

    private Response ban(Request req) {
        User admin = requireAdmin(req);
        return Response.ok(users.setBanned(req.param("id"), req.json().bool("banned", true), admin).toAdminJson());
    }

    private Response role(Request req) {
        User admin = requireAdmin(req);
        return Response.ok(users.setRole(req.param("id"), Role.parse(req.json().str("role", "player")), admin).toAdminJson());
    }

    private Response delete(Request req) {
        User admin = requireAdmin(req);
        users.delete(req.param("id"), admin);
        return Response.ok(Map.of("ok", true));
    }

    private Response closeRoom(Request req) {
        requireAdmin(req);
        rooms.close(req.param("code"));
        return Response.ok(Map.of("ok", true));
    }
}

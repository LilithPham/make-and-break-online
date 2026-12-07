package com.makenbreak.api;

import com.makenbreak.http.Cookies;
import com.makenbreak.http.Request;
import com.makenbreak.http.Response;
import com.makenbreak.http.Router;
import com.makenbreak.json.JsonObject;
import com.makenbreak.room.Room;
import com.makenbreak.room.RoomManager;
import com.makenbreak.user.SessionManager;
import com.makenbreak.user.User;
import com.makenbreak.user.UserService;

import java.util.LinkedHashMap;
import java.util.Map;

/** Register, log in, log out and "who am I". */
public final class AuthController extends Controller {

    private final UserService users;
    private final RoomManager rooms;

    public AuthController(UserService users, RoomManager rooms) {
        this.users = users;
        this.rooms = rooms;
    }

    @Override
    public void register(Router r) {
        r.post("/api/auth/register", this::registerUser);
        r.post("/api/auth/login", this::login);
        r.post("/api/auth/logout", this::logout);
        r.get("/api/me", this::me);
    }

    private Response registerUser(Request req) {
        JsonObject j = req.json();
        User u = users.register(j.str("username", ""), j.str("displayName", ""), j.str("password", ""), req.clientKey());
        String token = users.login(u.username(), j.str("password", ""), req.clientKey());
        return withSession(Response.json(201, meJson(u)), token, req);
    }

    private Response login(Request req) {
        JsonObject j = req.json();
        String token = users.login(j.str("username", ""), j.str("password", ""), req.clientKey());
        User u = users.userForToken(token).orElseThrow();
        return withSession(Response.ok(meJson(u)), token, req);
    }

    private Response logout(Request req) {
        users.logout(req.sessionToken());
        return Response.ok(Map.of("ok", true)).withHeader("Set-Cookie", Cookies.clearSession(req.isSecure()));
    }

    private Response me(Request req) {
        return Response.ok(Map.of("user", req.user().map(this::meJson).orElse(Map.of())));
    }

    private Map<String, Object> meJson(User u) {
        Map<String, Object> m = new LinkedHashMap<>(u.toPublicJson());
        m.put("room", rooms.roomOf(u.id()).map(Room::code).orElse(null));
        return m;
    }

    private static Response withSession(Response res, String token, Request req) {
        return res.withHeader("Set-Cookie", Cookies.session(token, req.isSecure(), SessionManager.SESSION_TTL_MS / 1000));
    }
}

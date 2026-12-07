package com.makenbreak.api;

import com.makenbreak.http.Cookies;
import com.makenbreak.http.HttpException;
import com.makenbreak.http.Request;
import com.makenbreak.http.Response;
import com.makenbreak.http.Router;
import com.makenbreak.json.JsonObject;
import com.makenbreak.match.MatchRecord;
import com.makenbreak.match.MatchService;
import com.makenbreak.user.User;
import com.makenbreak.user.UserService;

import java.util.LinkedHashMap;
import java.util.Map;

/** Player profiles, match history and account settings. */
public final class ProfileController extends Controller {

    private final UserService users;
    private final MatchService matches;

    public ProfileController(UserService users, MatchService matches) {
        this.users = users;
        this.matches = matches;
    }

    @Override
    public void register(Router r) {
        r.get("/api/users/{id}", this::profile);
        r.post("/api/me/profile", this::updateProfile);
        r.post("/api/me/password", this::changePassword);
    }

    private Response profile(Request req) {
        requireUser(req);
        User u = users.findById(req.param("id")).filter(x -> !x.isBanned())
                .orElseThrow(() -> new HttpException.NotFound("noUser"));
        Map<String, Object> m = new LinkedHashMap<>(u.toPublicJson());
        m.put("matches", matches.forUser(u.id(), limit(req, 20, 100)).stream().map(MatchRecord::toJson).toList());
        return Response.ok(m);
    }

    private Response updateProfile(Request req) {
        User u = requireUser(req);
        return Response.ok(users.updateProfile(u, req.json().str("displayName", "")).toPublicJson());
    }

    /** Changing the password logs out every session, including this one. */
    private Response changePassword(Request req) {
        User u = requireUser(req);
        JsonObject j = req.json();
        users.changePassword(u, j.str("oldPassword", ""), j.str("newPassword", ""));
        return Response.ok(Map.of("ok", true, "loggedOut", true))
                .withHeader("Set-Cookie", Cookies.clearSession(req.isSecure()));
    }
}

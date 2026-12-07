package com.makenbreak.api;

import com.makenbreak.http.HttpException;
import com.makenbreak.http.Request;
import com.makenbreak.http.Router;
import com.makenbreak.user.User;

/**
 * Base class of all API controllers. Each controller registers its own routes and
 * shares the login checks defined here (inheritance + abstract method).
 */
public abstract class Controller {

    /** Adds this controller's routes to the router. */
    public abstract void register(Router router);

    /** The logged-in user, or 401. */
    protected User requireUser(Request req) {
        return req.user().orElseThrow(HttpException.Unauthorized::new);
    }

    /** The logged-in admin, or 401 / 403. */
    protected User requireAdmin(Request req) {
        User u = requireUser(req);
        if (!u.isAdmin()) throw new HttpException.Forbidden("adminOnly");
        return u;
    }

    /** Clamps a "limit" query parameter. */
    protected static int limit(Request req, int fallback, int max) {
        try {
            return Math.max(1, Math.min(max, Integer.parseInt(req.query("limit", String.valueOf(fallback)))));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}

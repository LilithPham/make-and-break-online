package com.makenbreak.http;

/**
 * An error that becomes an HTTP response: status code plus a short error code
 * (a translation key the browser turns into English or German text).
 * The subclasses name the common cases, so the code reads like the rule it enforces.
 */
public class HttpException extends RuntimeException {

    private final int status;
    private final String code;

    public HttpException(int status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }

    public int status() { return status; }

    public String code() { return code; }

    /** 400 – the request itself is wrong (missing field, invalid value). */
    public static class BadRequest extends HttpException {
        public BadRequest(String code) { super(400, code); }
    }

    /** 401 – you must log in first. */
    public static class Unauthorized extends HttpException {
        public Unauthorized() { super(401, "loginRequired"); }
        public Unauthorized(String code) { super(401, code); }
    }

    /** 403 – logged in, but not allowed (not an admin, banned, not in this room). */
    public static class Forbidden extends HttpException {
        public Forbidden(String code) { super(403, code); }
    }

    /** 404 – no such user, room or page. */
    public static class NotFound extends HttpException {
        public NotFound(String code) { super(404, code); }
    }

    /** 409 – conflicts with the current state (name taken, room full, game already started). */
    public static class Conflict extends HttpException {
        public Conflict(String code) { super(409, code); }
    }

    /** 429 – too many attempts, try again later. */
    public static class TooManyRequests extends HttpException {
        public TooManyRequests() { super(429, "tooManyAttempts"); }
    }
}

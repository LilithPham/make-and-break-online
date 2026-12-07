package com.makenbreak.user;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Login sessions: a long random token (kept in an HttpOnly cookie) → user id.
 * Sessions live in memory, so a server restart logs everybody out (accounts stay).
 */
public final class SessionManager {

    public static final long SESSION_TTL_MS = 30L * 24 * 60 * 60 * 1000;   // 30 days

    private record Session(String userId, long expiresAt) { }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final LongSupplier clock;

    public SessionManager(LongSupplier clock) { this.clock = clock; }

    public String create(String userId) {
        byte[] b = new byte[32];
        random.nextBytes(b);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        sessions.put(token, new Session(userId, clock.getAsLong() + SESSION_TTL_MS));
        return token;
    }

    /** The user id behind a token, if the session exists and has not expired. */
    public Optional<String> resolve(String token) {
        if (token == null) return Optional.empty();
        Session s = sessions.get(token);
        if (s == null) return Optional.empty();
        if (s.expiresAt() < clock.getAsLong()) {
            sessions.remove(token);
            return Optional.empty();
        }
        return Optional.of(s.userId());
    }

    public void destroy(String token) { if (token != null) sessions.remove(token); }

    /** Logs a user out everywhere (after a ban or a password change). */
    public void destroyAllFor(String userId) { sessions.values().removeIf(s -> s.userId().equals(userId)); }

    public void purgeExpired() {
        long now = clock.getAsLong();
        sessions.values().removeIf(s -> s.expiresAt() < now);
    }

    public int activeCount() { return sessions.size(); }
}

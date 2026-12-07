package com.makenbreak.user;

import com.makenbreak.http.HttpException;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** Business rules for accounts: registration, login, profile changes, statistics, admin actions. */
public final class UserService {

    private static final Pattern USERNAME = Pattern.compile("[a-z0-9_]{3,20}");
    private static final int MIN_PASSWORD = 8;
    private static final int MAX_PASSWORD = 200;
    private static final int MAX_FAILED_LOGINS = 8;
    private static final long LOCK_WINDOW_MS = 10 * 60 * 1000;

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final SessionManager sessions;
    private final LongSupplier clock;
    private static final int MAX_SIGNUPS_PER_HOUR = 10;
    private final Map<String, long[]> failedLogins = new ConcurrentHashMap<>();   // key → {count, firstAt}
    private final Map<String, long[]> signups = new ConcurrentHashMap<>();        // address → {count, firstAt}

    public UserService(UserRepository users, PasswordHasher hasher, SessionManager sessions, LongSupplier clock) {
        this.users = users;
        this.hasher = hasher;
        this.sessions = sessions;
        this.clock = clock;
    }

    public SessionManager sessions() { return sessions; }

    /* ============================ accounts ============================ */

    /** Registration from a browser: at most {@value #MAX_SIGNUPS_PER_HOUR} new accounts per address and hour. */
    public User register(String username, String displayName, String password, String clientKey) {
        long now = clock.getAsLong();
        long[] s = signups.compute(clientKey, (k, old) -> old == null || now - old[1] > 3_600_000 ? new long[]{0, now} : old);
        if (s[0] >= MAX_SIGNUPS_PER_HOUR) throw new HttpException.TooManyRequests();
        User u = register(username, displayName, password);
        s[0]++;
        return u;
    }

    public User register(String username, String displayName, String password) {
        String name = normaliseUsername(username);
        if (!USERNAME.matcher(name).matches()) throw new HttpException.BadRequest("badUsername");
        checkPassword(password);
        String shown = cleanDisplayName(displayName == null || displayName.isBlank() ? username.trim() : displayName);
        synchronized (this) {
            if (users.findByUsername(name).isPresent()) throw new HttpException.Conflict("usernameTaken");
            Role role = users.count() == 0 ? Role.ADMIN : Role.PLAYER;   // the very first account runs the site
            User u = new User(UUID.randomUUID().toString(), name, shown, hasher.hash(password), role, clock.getAsLong());
            return users.save(u);
        }
    }

    /** Checks the password and returns a new session token. */
    public String login(String username, String password, String clientKey) {
        String name = normaliseUsername(username);
        String key = clientKey + "|" + name;
        long[] f = failedLogins.get(key);
        long now = clock.getAsLong();
        if (f != null && now - f[1] < LOCK_WINDOW_MS && f[0] >= MAX_FAILED_LOGINS) throw new HttpException.TooManyRequests();
        Optional<User> found = users.findByUsername(name);
        if (found.isEmpty() || !hasher.verify(password, found.get().passwordHash())) {
            failedLogins.merge(key, new long[]{1, now}, (old, x) -> now - old[1] > LOCK_WINDOW_MS ? x : new long[]{old[0] + 1, old[1]});
            throw new HttpException.Unauthorized("wrongLogin");
        }
        User u = found.get();
        if (u.isBanned()) throw new HttpException.Forbidden("banned");
        failedLogins.remove(key);
        u.touch(now);
        users.save(u);
        return sessions.create(u.id());
    }

    public void logout(String token) { sessions.destroy(token); }

    /** The logged-in user behind a session token (banned users are logged out). */
    public Optional<User> userForToken(String token) {
        return sessions.resolve(token).flatMap(users::findById).filter(u -> !u.isBanned());
    }

    public Optional<User> findById(String id) { return users.findById(id); }

    public User updateProfile(User u, String displayName) {
        u.setDisplayName(cleanDisplayName(displayName));
        return users.save(u);
    }

    public void changePassword(User u, String oldPassword, String newPassword) {
        if (!hasher.verify(oldPassword, u.passwordHash())) throw new HttpException.BadRequest("wrongPassword");
        checkPassword(newPassword);
        u.setPasswordHash(hasher.hash(newPassword));
        users.save(u);
        sessions.destroyAllFor(u.id());
    }

    /** Creates the admin account from environment variables if it does not exist yet. */
    public void ensureAdmin(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) return;
        Optional<User> existing = users.findByUsername(username);
        if (existing.isPresent()) {
            if (!existing.get().isAdmin()) { existing.get().setRole(Role.ADMIN); users.save(existing.get()); }
            return;
        }
        User u = register(username, username, password);
        u.setRole(Role.ADMIN);
        users.save(u);
    }

    /* ============================ statistics ============================ */

    public synchronized void recordGame(String userId, int points, int cards, int bestTurn, boolean won) {
        users.findById(userId).ifPresent(u -> { u.recordGame(points, cards, bestTurn, won); users.save(u); });
    }

    public synchronized boolean recordTraining(String userId, int points, int cards) {
        Optional<User> u = users.findById(userId);
        if (u.isEmpty()) return false;
        boolean record = u.get().recordTraining(points, cards);
        users.save(u.get());
        return record;
    }

    /** Leaderboard by one statistic: "wins", "points" or "training". */
    public List<User> leaderboard(String by, int limit) {
        Function<User, Integer> key = switch (by) {
            case "points" -> User::totalPoints;
            case "training" -> User::trainingBest;
            default -> User::wins;
        };
        return users.findAll().stream()
                .filter(u -> !u.isBanned() && (by.equals("training") ? u.trainingRuns() > 0 : u.gamesPlayed() > 0))
                .sorted(Comparator.comparing(key).reversed()
                        .thenComparing(Comparator.comparingInt(User::totalPoints).reversed())
                        .thenComparing(User::createdAt))
                .limit(limit)
                .toList();
    }

    /* ============================ admin ============================ */

    public List<User> all() { return users.findAll(); }

    public User setBanned(String id, boolean banned, User actor) {
        User u = users.findById(id).orElseThrow(() -> new HttpException.NotFound("noUser"));
        if (u.id().equals(actor.id())) throw new HttpException.BadRequest("notYourself");
        u.setBanned(banned);
        users.save(u);
        if (banned) sessions.destroyAllFor(u.id());
        return u;
    }

    public User setRole(String id, Role role, User actor) {
        User u = users.findById(id).orElseThrow(() -> new HttpException.NotFound("noUser"));
        if (u.id().equals(actor.id())) throw new HttpException.BadRequest("notYourself");
        u.setRole(role);
        return users.save(u);
    }

    public void delete(String id, User actor) {
        if (id.equals(actor.id())) throw new HttpException.BadRequest("notYourself");
        if (!users.delete(id)) throw new HttpException.NotFound("noUser");
        sessions.destroyAllFor(id);
    }

    public int count() { return users.count(); }

    /* ============================ helpers ============================ */

    private static String normaliseUsername(String s) { return s == null ? "" : s.trim().toLowerCase(); }

    private static void checkPassword(String p) {
        if (p == null || p.length() < MIN_PASSWORD || p.length() > MAX_PASSWORD) throw new HttpException.BadRequest("badPassword");
    }

    /** Display names: 2–20 visible characters, no control characters, spaces collapsed. */
    static String cleanDisplayName(String s) {
        String t = s == null ? "" : s.replaceAll("\\p{C}", "").replaceAll("\\s+", " ").trim();
        if (t.codePointCount(0, t.length()) < 2 || t.codePointCount(0, t.length()) > 20) throw new HttpException.BadRequest("badDisplayName");
        return t;
    }
}

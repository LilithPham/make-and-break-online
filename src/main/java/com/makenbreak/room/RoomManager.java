package com.makenbreak.room;

import com.makenbreak.http.HttpException;
import com.makenbreak.user.User;

import java.security.SecureRandom;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Creates, finds and cleans up rooms, and drives their clocks.
 * A user sits in at most one room: joining another room leaves the old one.
 */
public final class RoomManager {

    private static final String CODE_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ";   // no I and O: easy to read aloud
    private static final int CODE_LENGTH = 4;
    private static final long IDLE_CLOSE_MS = 30 * 60 * 1000;            // nobody connected for 30 minutes
    private static final int MAX_ROOMS = 2000;

    private final Map<String, Room> rooms = new ConcurrentHashMap<>();
    private final Map<String, String> roomOfUser = new ConcurrentHashMap<>();
    private final LongSupplier clock;
    private final Random random;
    private final SecureRandom codeRandom = new SecureRandom();
    private final RoomObserver observer;
    private ScheduledExecutorService ticker;

    public RoomManager(LongSupplier clock, Random random, RoomObserver observer) {
        this.clock = clock;
        this.random = random;
        this.observer = observer;
    }

    public Room create(User host, boolean training) {
        if (rooms.size() >= MAX_ROOMS) throw new HttpException.Conflict("serverBusy");
        leaveCurrent(host.id());
        String code;
        do { code = newCode(); } while (rooms.containsKey(code));
        Room r = new Room(code, host, training, clock, random, observer);
        rooms.put(code, r);
        roomOfUser.put(host.id(), code);
        if (training) r.start(host.id());
        return r;
    }

    public Room join(String code, User u) {
        Room r = find(code).orElseThrow(() -> new HttpException.NotFound("noRoom"));
        if (!r.hasMember(u.id())) leaveCurrent(u.id());
        r.join(u);
        roomOfUser.put(u.id(), r.code());
        return r;
    }

    public void leave(String code, String userId) {
        find(code).ifPresent(r -> r.leave(userId));
        roomOfUser.remove(userId, normalise(code));
        dropIfClosed(normalise(code));
    }

    /** The room a user is currently sitting in, if any (to offer "back to your game"). */
    public Optional<Room> roomOf(String userId) {
        String code = roomOfUser.get(userId);
        if (code == null) return Optional.empty();
        Optional<Room> r = find(code).filter(x -> x.hasMember(userId) && x.status() != RoomStatus.CLOSED);
        if (r.isEmpty()) roomOfUser.remove(userId);
        return r;
    }

    public Optional<Room> find(String code) { return Optional.ofNullable(rooms.get(normalise(code))); }

    public Room require(String code) { return find(code).orElseThrow(() -> new HttpException.NotFound("noRoom")); }

    /** Lobbies that their host made visible to everyone. */
    public List<Room> listed() {
        return rooms.values().stream().filter(Room::isListed).sorted(Comparator.comparingLong(Room::createdAt).reversed()).limit(30).toList();
    }

    public List<Room> all() {
        return rooms.values().stream().filter(r -> r.status() != RoomStatus.CLOSED)
                .sorted(Comparator.comparingLong(Room::createdAt).reversed()).toList();
    }

    public void close(String code) {
        Room r = require(code);
        r.close();
        dropIfClosed(r.code());
    }

    public int onlineConnections() { return rooms.values().stream().mapToInt(Room::connectionCount).sum(); }

    /* ============================ clock ============================ */

    /** Starts the background clock: game timers 5x per second, clean-up every 30 seconds. */
    public void startTicking() {
        ticker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "room-ticker");
            t.setDaemon(true);
            return t;
        });
        ticker.scheduleAtFixedRate(this::tickAll, 200, 200, TimeUnit.MILLISECONDS);
        ticker.scheduleAtFixedRate(this::cleanUp, 30, 30, TimeUnit.SECONDS);
    }

    public void stop() { if (ticker != null) ticker.shutdownNow(); }

    void tickAll() {
        for (Room r : rooms.values()) {
            try {
                r.tick();
            } catch (RuntimeException e) {
                System.err.println("room " + r.code() + " tick failed: " + e);
            }
            dropIfClosed(r.code());
        }
    }

    void cleanUp() {
        long now = clock.getAsLong();
        for (Room r : rooms.values()) {
            if (r.connectionCount() == 0 && now - r.lastActivity() > IDLE_CLOSE_MS) r.close();
            dropIfClosed(r.code());
        }
        roomOfUser.entrySet().removeIf(e -> !rooms.containsKey(e.getValue()));
    }

    /* ============================ helpers ============================ */

    private void leaveCurrent(String userId) {
        String old = roomOfUser.remove(userId);
        if (old != null) {
            find(old).ifPresent(r -> r.leave(userId));
            dropIfClosed(old);
        }
    }

    private void dropIfClosed(String code) {
        Room r = rooms.get(code);
        if (r != null && r.status() == RoomStatus.CLOSED) rooms.remove(code);
    }

    private String newCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) sb.append(CODE_LETTERS.charAt(codeRandom.nextInt(CODE_LETTERS.length())));
        return sb.toString();
    }

    private static String normalise(String code) { return code == null ? "" : code.trim().toUpperCase(); }
}

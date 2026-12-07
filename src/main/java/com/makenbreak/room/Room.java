package com.makenbreak.room;

import com.makenbreak.game.Game;
import com.makenbreak.game.GameEvent;
import com.makenbreak.game.GameException;
import com.makenbreak.game.GamePlayer;
import com.makenbreak.game.GameSettings;
import com.makenbreak.game.PlayerLevel;
import com.makenbreak.http.HttpException;
import com.makenbreak.json.Json;
import com.makenbreak.json.JsonObject;
import com.makenbreak.model.CardGenerator;
import com.makenbreak.model.Orientation;
import com.makenbreak.user.User;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * A table where up to four players meet, chat and play. Every method is {@code synchronized}:
 * one room handles one request at a time, so the game state can never be half-updated.
 * After every change all connected browsers get the new state (Observer pattern via {@link EventSink}).
 */
public final class Room {

    public static final int MAX_PLAYERS = 4;
    private static final String[] SEAT_COLORS = {"#e2402e", "#0f9d9a", "#e0920a", "#7a4fd0"};
    private static final int CHAT_KEPT = 40;
    private static final int CHAT_MAX_LENGTH = 200;
    private static final long CHAT_GAP_MS = 600;
    static final long LOBBY_GRACE_MS = 45_000;       // offline this long in the lobby → removed
    static final long GAME_GRACE_MS = 180_000;       // offline this long during a game → gives up

    private final String code;
    private final boolean training;
    private final LongSupplier clock;
    private final Random random;
    private final RoomObserver observer;
    private final long createdAt;

    private String hostId;
    private RoomStatus status = RoomStatus.LOBBY;
    private GameSettings settings;
    private boolean listed;
    private final List<Member> members = new ArrayList<>();
    private final Map<EventSink, String> sinks = new ConcurrentHashMap<>();
    private final Deque<Map<String, Object>> chat = new ArrayDeque<>();
    private final Map<String, Long> lastChat = new LinkedHashMap<>();
    private final List<Map<String, Object>> pendingEvents = new ArrayList<>();
    private Game game;
    private Map<String, Object> finishInfo = Map.of();
    private long lastActivity;

    Room(String code, User host, boolean training, LongSupplier clock, Random random, RoomObserver observer) {
        this.code = code;
        this.training = training;
        this.clock = clock;
        this.random = random;
        this.observer = observer;
        this.createdAt = clock.getAsLong();
        this.lastActivity = createdAt;
        this.hostId = host.id();
        this.settings = training ? GameSettings.trainingRun() : GameSettings.standard();
        members.add(new Member(host.id(), host.displayName(), createdAt));
    }

    /* ============================ queries ============================ */

    public String code() { return code; }

    public boolean isTraining() { return training; }

    public synchronized RoomStatus status() { return status; }

    public synchronized boolean isListed() { return listed && status == RoomStatus.LOBBY && !training && members.size() < MAX_PLAYERS; }

    public synchronized boolean hasMember(String userId) { return findMember(userId).isPresent(); }

    public synchronized int memberCount() { return members.size(); }

    public synchronized long lastActivity() { return lastActivity; }

    public long createdAt() { return createdAt; }

    public synchronized Game game() { return game; }

    public synchronized String hostName() { return findMember(hostId).map(m -> m.name).orElse("?"); }

    public int connectionCount() { return sinks.size(); }

    private Optional<Member> findMember(String userId) { return members.stream().filter(m -> m.userId.equals(userId)).findFirst(); }

    private boolean isOnline(String userId) { return sinks.entrySet().stream().anyMatch(e -> e.getValue().equals(userId) && e.getKey().isOpen()); }

    /* ============================ people ============================ */

    public synchronized void join(User u) {
        requireOpen();
        Optional<Member> m = findMember(u.id());
        if (m.isPresent()) { m.get().lastSeen = clock.getAsLong(); return; }       // already here (e.g. page reload)
        if (training) throw new HttpException.Forbidden("privateRoom");
        if (status != RoomStatus.LOBBY) throw new HttpException.Conflict("gameRunning");
        if (members.size() >= MAX_PLAYERS) throw new HttpException.Conflict("roomFull");
        members.add(new Member(u.id(), u.displayName(), clock.getAsLong()));
        systemChat("joined", u.displayName());
        changed();
    }

    public synchronized void leave(String userId) {
        Optional<Member> m = findMember(userId);
        if (m.isEmpty()) return;
        members.remove(m.get());
        if (game != null && status == RoomStatus.PLAYING) game.playerLeft(userId);
        sinks.entrySet().removeIf(e -> { if (e.getValue().equals(userId)) { e.getKey().close(); return true; } return false; });
        if (members.isEmpty()) { close(); return; }
        if (userId.equals(hostId)) hostId = members.get(0).userId;
        systemChat("left", m.get().name);
        afterGameStep();
        changed();
    }

    public synchronized void kick(String hostUserId, String targetId) {
        requireHost(hostUserId);
        if (status != RoomStatus.LOBBY) throw new HttpException.Conflict("gameRunning");
        if (targetId.equals(hostUserId)) throw new HttpException.BadRequest("notYourself");
        Member m = findMember(targetId).orElseThrow(() -> new HttpException.NotFound("noUser"));
        broadcastNotice("kicked", m.userId);     // before leave(), which closes their connection
        leave(m.userId);
    }

    /** Opens a live connection for one browser tab and sends it the current state at once. */
    public synchronized void subscribe(EventSink sink, String userId) {
        sinks.put(sink, userId);
        findMember(userId).ifPresent(m -> m.lastSeen = clock.getAsLong());
        sink.send("state", Json.write(snapshot(List.of())));
        changed();                       // others see this player come online
    }

    public synchronized void unsubscribe(EventSink sink) {
        String userId = sinks.remove(sink);
        if (userId != null) {
            findMember(userId).ifPresent(m -> m.lastSeen = clock.getAsLong());
            if (status != RoomStatus.CLOSED) changed();
        }
    }

    /* ============================ lobby ============================ */

    public synchronized void updateSettings(String userId, JsonObject j) {
        requireHost(userId);
        if (status != RoomStatus.LOBBY) throw new HttpException.Conflict("gameRunning");
        if (training) throw new HttpException.Forbidden("privateRoom");
        List<Integer> durs = new ArrayList<>(settings.durations());
        List<Object> given = j.list("durations");
        for (int i = 0; i < Math.min(3, given.size()); i++) {
            if (given.get(i) instanceof Number n) durs.set(i, n.intValue());
        }
        settings = new GameSettings(j.integer("rounds", settings.rounds()), durs,
                j.bool("reject", settings.reject()), j.bool("kids", settings.kids()), false);
        listed = j.bool("listed", listed);
        changed();
    }

    public synchronized void setLevel(String userId, PlayerLevel level) {
        Member m = findMember(userId).orElseThrow(() -> new HttpException.Forbidden("notInRoom"));
        if (status != RoomStatus.LOBBY) throw new HttpException.Conflict("gameRunning");
        m.level = level;
        changed();
    }

    public synchronized void start(String userId) {
        requireHost(userId);
        if (status == RoomStatus.PLAYING) throw new HttpException.Conflict("gameRunning");
        if (!training && members.size() < 2) throw new HttpException.Conflict("minPlayers");
        // Seats stay clockwise in joining order; the start player is drawn at random.
        int first = training ? 0 : random.nextInt(members.size());
        List<GamePlayer> players = new ArrayList<>();
        for (int k = 0; k < members.size(); k++) {
            Member m = members.get((first + k) % members.size());
            players.add(new GamePlayer(m.userId, m.name, m.level, SEAT_COLORS[members.indexOf(m)]));
        }
        game = new Game(players, settings, CardGenerator.standardDeck(), clock, random);
        game.addListener(this::onGameEvent);
        status = RoomStatus.PLAYING;
        finishInfo = Map.of();
        changed();
    }

    /** After a finished game the host brings everybody back to the lobby for a rematch. */
    public synchronized void backToLobby(String userId) {
        requireHost(userId);
        if (status != RoomStatus.FINISHED) throw new HttpException.Conflict("wrongPhase");
        status = RoomStatus.LOBBY;
        game = null;
        changed();
    }

    /* ============================ playing ============================ */

    /** One move by a player: roll, start, place, lift, clear, reject or next. */
    public synchronized void act(String userId, JsonObject a) {
        if (status != RoomStatus.PLAYING || game == null) throw new GameException("wrongPhase");
        if (findMember(userId).isEmpty()) throw new HttpException.Forbidden("notInRoom");
        String type = a.str("type", "");
        try {
            switch (type) {
                case "roll" -> game.roll(userId);
                case "start" -> game.startTimer(userId);
                case "place" -> game.place(userId, a.integer("id"), Orientation.parse(a.str("o", "H")), a.integer("cx"), a.integer("cy"));
                case "lift" -> game.lift(userId, a.integer("id"));
                case "clear" -> game.clearBoard(userId);
                case "reject" -> game.reject(userId);
                case "next" -> game.next(userId);
                default -> throw new HttpException.BadRequest("unknownAction");
            }
        } catch (IllegalArgumentException e) {
            throw new GameException("invalidMove");
        } finally {
            afterGameStep();
            changed();      // also after a refused move, so the builder's screen snaps back to the truth
        }
    }

    public synchronized void say(String userId, String text) {
        Member m = findMember(userId).orElseThrow(() -> new HttpException.Forbidden("notInRoom"));
        String t = text == null ? "" : text.replaceAll("\\p{C}", " ").trim();
        if (t.isEmpty()) return;
        if (t.length() > CHAT_MAX_LENGTH) t = t.substring(0, CHAT_MAX_LENGTH);
        long now = clock.getAsLong();
        Long last = lastChat.get(userId);
        if (last != null && now - last < CHAT_GAP_MS) throw new HttpException.TooManyRequests();
        lastChat.put(userId, now);
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("userId", m.userId);
        msg.put("name", m.name);
        msg.put("text", t);
        msg.put("at", now);
        addChat(msg);
        changed();
    }

    /** Called a few times per second by the {@link RoomManager}. */
    public synchronized void tick() {
        long now = clock.getAsLong();
        boolean dirty = false;
        if (status == RoomStatus.PLAYING && game != null) {
            dirty = game.tick();
            afterGameStep();
        }
        // people whose browser has been gone too long leave the table
        long grace = status == RoomStatus.PLAYING ? GAME_GRACE_MS : LOBBY_GRACE_MS;
        for (Member m : new ArrayList<>(members)) {
            if (isOnline(m.userId)) m.lastSeen = now;
            else if (now - m.lastSeen > grace) { leave(m.userId); dirty = false; }
        }
        if (dirty && status != RoomStatus.CLOSED) changed();
    }

    /** Admin or clean-up: closes the room and tells everybody. */
    public synchronized void close() {
        if (status == RoomStatus.CLOSED) return;
        status = RoomStatus.CLOSED;
        broadcastNotice("closed", null);
        sinks.keySet().forEach(EventSink::close);
        sinks.clear();
    }

    /* ============================ internals ============================ */

    private void onGameEvent(Game g, GameEvent e) { pendingEvents.add(e.toJson()); }

    /** Saves the result once, as soon as the game is over. */
    private void afterGameStep() {
        if (game != null && game.isOver() && status == RoomStatus.PLAYING) {
            status = RoomStatus.FINISHED;
            finishInfo = observer == null ? Map.of() : observer.gameFinished(this, game);
        }
    }

    private void requireHost(String userId) {
        requireOpen();
        if (!hostId.equals(userId)) throw new HttpException.Forbidden("hostOnly");
    }

    private void requireOpen() {
        if (status == RoomStatus.CLOSED) throw new HttpException.NotFound("noRoom");
    }

    private void systemChat(String key, String name) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("system", key);
        msg.put("name", name);
        msg.put("at", clock.getAsLong());
        addChat(msg);
    }

    private void addChat(Map<String, Object> msg) {
        chat.addLast(msg);
        while (chat.size() > CHAT_KEPT) chat.removeFirst();
    }

    /** Sends the new state (and the events since the last one) to every open connection. */
    private void changed() {
        lastActivity = clock.getAsLong();
        List<Map<String, Object>> events = new ArrayList<>(pendingEvents);
        pendingEvents.clear();
        String data = Json.write(snapshot(events));
        sinks.entrySet().removeIf(e -> !e.getKey().send("state", data));
    }

    private void broadcastNotice(String type, String userId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("userId", userId);
        String data = Json.write(m);
        sinks.keySet().forEach(s -> s.send("notice", data));
    }

    public synchronized Map<String, Object> snapshot(List<Map<String, Object>> events) {
        Map<String, Object> room = new LinkedHashMap<>();
        room.put("code", code);
        room.put("status", status.code());
        room.put("training", training);
        room.put("hostId", hostId);
        room.put("listed", listed);
        room.put("settings", settings.toJson());
        room.put("members", members.stream().map(m -> {
            Map<String, Object> j = new LinkedHashMap<>();
            j.put("userId", m.userId);
            j.put("name", m.name);
            j.put("level", m.level.code());
            j.put("color", SEAT_COLORS[members.indexOf(m)]);
            j.put("online", isOnline(m.userId));
            return j;
        }).toList());
        room.put("chat", new ArrayList<>(chat));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("room", room);
        out.put("game", game == null ? null : game.toJson());
        out.put("finish", finishInfo);
        out.put("events", events);
        out.put("serverNow", clock.getAsLong());
        return out;
    }

    /** Short summary for lists (open rooms, admin dashboard). */
    public synchronized Map<String, Object> summary() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("status", status.code());
        m.put("training", training);
        m.put("host", hostName());
        m.put("players", members.size());
        m.put("names", members.stream().map(x -> x.name).toList());
        m.put("online", sinks.size());
        m.put("round", game == null ? 0 : game.round());
        m.put("rounds", settings.rounds());
        m.put("createdAt", createdAt);
        return m;
    }
}

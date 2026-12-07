package com.makenbreak.api;

import com.makenbreak.game.PlayerLevel;
import com.makenbreak.http.HttpException;
import com.makenbreak.http.Request;
import com.makenbreak.http.Response;
import com.makenbreak.http.Router;
import com.makenbreak.http.SseStream;
import com.makenbreak.room.Room;
import com.makenbreak.room.RoomManager;
import com.makenbreak.user.User;

import java.util.List;
import java.util.Map;

/** Rooms: create, join, lobby settings, the live event stream and the moves of a game. */
public final class RoomController extends Controller {

    private final RoomManager rooms;

    public RoomController(RoomManager rooms) { this.rooms = rooms; }

    @Override
    public void register(Router r) {
        r.get("/api/rooms", this::listOpen);
        r.post("/api/rooms", this::create);
        r.get("/api/rooms/{code}", this::show);
        r.get("/api/rooms/{code}/events", this::events);
        r.post("/api/rooms/{code}/join", this::join);
        r.post("/api/rooms/{code}/leave", this::leave);
        r.post("/api/rooms/{code}/settings", this::settings);
        r.post("/api/rooms/{code}/level", this::level);
        r.post("/api/rooms/{code}/start", this::start);
        r.post("/api/rooms/{code}/lobby", this::backToLobby);
        r.post("/api/rooms/{code}/kick", this::kick);
        r.post("/api/rooms/{code}/chat", this::chat);
        r.post("/api/rooms/{code}/action", this::action);
    }

    private Response listOpen(Request req) {
        requireUser(req);
        List<Object> list = rooms.listed().stream().map(r -> (Object) r.summary()).toList();
        return Response.ok(Map.of("rooms", list));
    }

    private Response create(Request req) {
        User u = requireUser(req);
        Room room = rooms.create(u, req.json().bool("training", false));
        return Response.json(201, room.snapshot(List.of()));
    }

    private Response show(Request req) {
        User u = requireUser(req);
        Room room = rooms.require(req.param("code"));
        if (!room.hasMember(u.id()) && !u.isAdmin()) throw new HttpException.Forbidden("notInRoom");
        return Response.ok(room.snapshot(List.of()));
    }

    /** Live updates (Server-Sent Events). Members only; admins may watch any room. */
    private Response events(Request req) throws Exception {
        User u = requireUser(req);
        Room room = rooms.require(req.param("code"));
        if (!room.hasMember(u.id()) && !u.isAdmin()) throw new HttpException.Forbidden("notInRoom");
        SseStream stream = new SseStream(req.exchange());
        stream.begin();
        room.subscribe(stream, u.id());
        try {
            stream.pump();               // blocks this (virtual) thread until the browser disconnects
        } finally {
            room.unsubscribe(stream);
        }
        return Response.HANDLED;
    }

    private Response join(Request req) {
        User u = requireUser(req);
        Room room = rooms.join(req.param("code"), u);
        return Response.ok(room.snapshot(List.of()));
    }

    private Response leave(Request req) {
        User u = requireUser(req);
        rooms.leave(req.param("code"), u.id());
        return Response.ok(Map.of("ok", true));
    }

    private Response settings(Request req) {
        User u = requireUser(req);
        rooms.require(req.param("code")).updateSettings(u.id(), req.json());
        return Response.ok(Map.of("ok", true));
    }

    private Response level(Request req) {
        User u = requireUser(req);
        rooms.require(req.param("code")).setLevel(u.id(), PlayerLevel.parse(req.json().str("level", "pro")));
        return Response.ok(Map.of("ok", true));
    }

    private Response start(Request req) {
        User u = requireUser(req);
        rooms.require(req.param("code")).start(u.id());
        return Response.ok(Map.of("ok", true));
    }

    private Response backToLobby(Request req) {
        User u = requireUser(req);
        rooms.require(req.param("code")).backToLobby(u.id());
        return Response.ok(Map.of("ok", true));
    }

    private Response kick(Request req) {
        User u = requireUser(req);
        rooms.require(req.param("code")).kick(u.id(), req.json().str("userId", ""));
        return Response.ok(Map.of("ok", true));
    }

    private Response chat(Request req) {
        User u = requireUser(req);
        rooms.require(req.param("code")).say(u.id(), req.json().str("text", ""));
        return Response.ok(Map.of("ok", true));
    }

    /** A move in the running game. The new state arrives through the event stream. */
    private Response action(Request req) {
        User u = requireUser(req);
        rooms.require(req.param("code")).act(u.id(), req.json());
        return Response.ok(Map.of("ok", true));
    }
}

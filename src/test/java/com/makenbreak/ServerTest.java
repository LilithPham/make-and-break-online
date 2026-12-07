package com.makenbreak;

import com.makenbreak.TestRunner.Test;
import com.makenbreak.json.Json;
import com.makenbreak.json.JsonObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import static com.makenbreak.TestRunner.check;
import static com.makenbreak.TestRunner.equal;

/** Starts the real server on a free port and talks to it over HTTP, like a browser would. */
public class ServerTest {

    /** A browser: keeps its own cookies (the session). */
    private static final class Client {
        final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).connectTimeout(Duration.ofSeconds(5)).build();
        final String base;

        Client(String base) { this.base = base; }

        HttpResponse<String> get(String path) throws Exception {
            return http.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> post(String path, Object body) throws Exception {
            return http.send(HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(Json.write(body))).build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private static JsonObject json(HttpResponse<String> r) { return JsonObject.parse(r.body()); }

    @Test
    public void fullHttpFlow() throws Exception {
        Path data = Files.createTempDirectory("mnb-server");
        App app = new App(0, data, Path.of("src/main/resources/public"), "", "", 1000);
        app.start();
        try {
            String base = "http://127.0.0.1:" + app.port();   // (Java's cookie store mishandles the name "localhost")
            Client ann = new Client(base), ben = new Client(base);

            // the web page and its security headers
            HttpResponse<String> page = ann.get("/");
            equal(200, page.statusCode(), "index.html");
            check(page.body().contains("Make <i>'N'</i> Break"), "it is our page");
            check(page.headers().firstValue("Content-Security-Policy").isPresent(), "CSP header");
            equal(400, ann.get("/css/..%2F..%2F..%2Fbuild.sh").statusCode(), "no path traversal");

            // accounts
            equal(401, ann.post("/api/rooms", Map.of()).statusCode(), "rooms need a login");
            equal(201, ann.post("/api/auth/register", Map.of("username", "ann", "password", "password1")).statusCode(), "register ann");
            equal(201, ben.post("/api/auth/register", Map.of("username", "ben", "password", "password1")).statusCode(), "register ben");
            HttpResponse<String> me = ann.get("/api/me");
            equal("ann", json(me).obj("user").str("username"), "me");

            // CSRF: a form post (not JSON) is refused
            HttpResponse<String> form = ann.http.send(HttpRequest.newBuilder(URI.create(base + "/api/rooms"))
                    .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString("training=false")).build(),
                    HttpResponse.BodyHandlers.ofString());
            equal(400, form.statusCode(), "form posts are refused");

            // a room with two players
            String code = json(ann.post("/api/rooms", Map.of())).obj("room").str("code");
            equal(4, code.length(), "4-letter code");
            equal(200, ben.post("/api/rooms/" + code + "/join", Map.of()).statusCode(), "ben joins");
            equal(403, ben.post("/api/rooms/" + code + "/start", Map.of()).statusCode(), "only the host starts");
            equal(200, ann.post("/api/rooms/" + code + "/start", Map.of()).statusCode(), "ann starts");

            // the live stream sends the state at once
            HttpResponse<InputStream> sse = ben.http.send(HttpRequest.newBuilder(URI.create(base + "/api/rooms/" + code + "/events")).GET().build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            equal("text/event-stream; charset=utf-8", sse.headers().firstValue("Content-Type").orElse(""), "event stream");
            try (BufferedReader r = new BufferedReader(new InputStreamReader(sse.body(), StandardCharsets.UTF_8))) {
                String line;
                String data2 = null;
                while ((line = r.readLine()) != null) {
                    if (line.startsWith("data: ")) { data2 = line.substring(6); break; }
                }
                check(data2 != null, "got a state message");
                equal("intro", JsonObject.parse(data2).obj("game").str("phase"), "the game waits for the die");
            }

            // a move by the wrong player is refused with a translation key
            JsonObject state = json(ann.get("/api/rooms/" + code));
            String builderId = String.valueOf(((Map<?, ?>) state.obj("game").list("players").get(0)).get("userId"));
            Client builder = builderId.equals(json(ann.get("/api/me")).obj("user").str("id")) ? ann : ben;
            Client other = builder == ann ? ben : ann;
            builder.post("/api/rooms/" + code + "/action", Map.of("type", "roll"));
            builder.post("/api/rooms/" + code + "/action", Map.of("type", "start"));
            HttpResponse<String> wrong = other.post("/api/rooms/" + code + "/action", Map.of("type", "place", "id", 0, "o", "H", "cx", 5, "cy", 0));
            equal(409, wrong.statusCode(), "not your turn");
            equal("notYourTurn", json(wrong).str("error"), "error code");
            equal(200, builder.post("/api/rooms/" + code + "/action", Map.of("type", "place", "id", 0, "o", "H", "cx", 5, "cy", 0)).statusCode(), "builder places");
            equal(1, json(ann.get("/api/rooms/" + code)).obj("game").list("board").size(), "the block is on the server's table");

            // admin pages are for admins only (ann registered first → admin)
            equal(200, ann.get("/api/admin/overview").statusCode(), "admin overview");
            equal(403, ben.get("/api/admin/overview").statusCode(), "not for players");
            equal(200, ann.get("/api/leaderboard?by=points").statusCode(), "leaderboard");
        } finally {
            app.stop();
        }
    }
}

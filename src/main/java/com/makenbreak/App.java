package com.makenbreak;

import com.makenbreak.api.AdminController;
import com.makenbreak.api.AuthController;
import com.makenbreak.api.Controller;
import com.makenbreak.api.LeaderboardController;
import com.makenbreak.api.ProfileController;
import com.makenbreak.api.RoomController;
import com.makenbreak.http.Router;
import com.makenbreak.http.StaticFiles;
import com.makenbreak.match.MatchRepository;
import com.makenbreak.match.MatchService;
import com.makenbreak.model.CardGenerator;
import com.makenbreak.room.RoomManager;
import com.makenbreak.user.PasswordHasher;
import com.makenbreak.user.SessionManager;
import com.makenbreak.user.UserRepository;
import com.makenbreak.user.UserService;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.LongSupplier;

/**
 * Starts the Make 'N' Break server: builds every object once and connects them
 * (manual dependency injection), then serves HTTP on {@code PORT}.
 *
 * <p>Environment variables: PORT (8080), DATA_DIR (./data), ADMIN_USER, ADMIN_PASSWORD,
 * STATIC_DIR (serve the web files from a folder instead of the jar, for development).
 */
public final class App {

    private final HttpServer server;
    private final RoomManager rooms;
    private final int port;

    public App(int port, Path dataDir, Path staticDir, String adminUser, String adminPassword, int hashIterations) throws IOException {
        LongSupplier clock = System::currentTimeMillis;
        Files.createDirectories(dataDir);

        // Step 1: storage and services
        UserService users = new UserService(new UserRepository(dataDir.resolve("users.json")),
                new PasswordHasher(hashIterations), new SessionManager(clock), clock);
        users.ensureAdmin(adminUser, adminPassword);
        MatchService matches = new MatchService(new MatchRepository(dataDir.resolve("matches.json")), users, clock);
        this.rooms = new RoomManager(clock, new SecureRandom(), matches);
        CardGenerator.standardDeck();                  // generate the 80 cards once, at start-up

        // Step 2: HTTP routes
        Router router = new Router(users::userForToken, new StaticFiles(staticDir));
        List<Controller> controllers = List.of(
                new AuthController(users, rooms),
                new ProfileController(users, matches),
                new RoomController(rooms),
                new LeaderboardController(users, matches, rooms),
                new AdminController(users, rooms, matches, clock));
        controllers.forEach(c -> c.register(router));

        // Step 3: the server; one cheap virtual thread per request, so live connections are fine
        this.server = HttpServer.create(new InetSocketAddress(port), 128);
        server.createContext("/", router);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        this.port = port;
    }

    public void start() {
        rooms.startTicking();
        server.start();
    }

    public void stop() {
        rooms.stop();
        server.stop(0);
    }

    public int port() { return server.getAddress().getPort(); }

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(env("PORT", "8080"));
        Path data = Path.of(env("DATA_DIR", "data"));
        String staticDir = env("STATIC_DIR", "");
        App app = new App(port, data, staticDir.isBlank() ? null : Path.of(staticDir),
                env("ADMIN_USER", ""), env("ADMIN_PASSWORD", ""), 120_000);
        Runtime.getRuntime().addShutdownHook(new Thread(app::stop));
        app.start();
        System.out.println("Make 'N' Break is running on http://localhost:" + app.port() + "  (data in " + data.toAbsolutePath() + ")");
    }

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? fallback : v;
    }
}

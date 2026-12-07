package com.makenbreak.http;

import com.makenbreak.game.GameException;
import com.makenbreak.json.JsonException;
import com.makenbreak.user.User;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

/**
 * Sends each request to the matching handler. API routes look like {@code /api/rooms/{code}/join};
 * everything else is served by the {@link StaticFiles} handler. Errors become JSON answers
 * ({"error": "code"}) with the right status, and every answer gets the security headers.
 */
public final class Router implements HttpHandler {

    private record Route(String method, Pattern pattern, List<String> names, Handler handler) { }

    private static final String CSP = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
            "font-src 'self' https://fonts.gstatic.com",
            "img-src 'self' data: blob:",
            "connect-src 'self'",
            "frame-ancestors 'none'",
            "base-uri 'self'",
            "form-action 'self'");

    private final List<Route> routes = new ArrayList<>();
    private final Function<String, Optional<User>> sessionLookup;
    private final StaticFiles staticFiles;

    public Router(Function<String, Optional<User>> sessionLookup, StaticFiles staticFiles) {
        this.sessionLookup = sessionLookup;
        this.staticFiles = staticFiles;
    }

    public Router get(String path, Handler h) { return add("GET", path, h); }

    public Router post(String path, Handler h) { return add("POST", path, h); }

    /** Registers a route; {name} segments become path parameters. */
    public Router add(String method, String path, Handler h) {
        List<String> names = new ArrayList<>();
        Matcher m = Pattern.compile("\\{(\\w+)}").matcher(path);
        StringBuilder regex = new StringBuilder();
        int last = 0;
        while (m.find()) {
            regex.append(Pattern.quote(path.substring(last, m.start()))).append("([^/]+)");
            names.add(m.group(1));
            last = m.end();
        }
        regex.append(Pattern.quote(path.substring(last)));
        routes.add(new Route(method, Pattern.compile(regex.toString()), names, h));
        return this;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        Response res;
        try {
            res = dispatch(ex);
        } catch (HttpException e) {
            res = Response.error(e.status(), e.code());
        } catch (GameException e) {
            res = Response.error(409, e.code());
        } catch (JsonException | IllegalArgumentException e) {
            res = Response.error(400, "badRequest");
        } catch (Exception e) {
            System.err.println("ERROR " + ex.getRequestMethod() + " " + ex.getRequestURI() + ": " + e);
            e.printStackTrace();
            res = Response.error(500, "serverError");
        }
        if (res != Response.HANDLED) send(ex, res);
    }

    private Response dispatch(HttpExchange ex) throws Exception {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        if (!path.startsWith("/api/")) {
            if (!method.equals("GET") && !method.equals("HEAD")) return Response.error(405, "methodNotAllowed");
            return staticFiles.serve(path, ex.getRequestHeaders().getFirst("If-None-Match"));
        }
        boolean pathMatched = false;
        for (Route r : routes) {
            Matcher m = r.pattern().matcher(path);
            if (!m.matches()) continue;
            pathMatched = true;
            if (!r.method().equals(method)) continue;
            if (!method.equals("GET")) checkCsrf(ex);
            Map<String, String> params = new HashMap<>();
            for (int i = 0; i < r.names().size(); i++) params.put(r.names().get(i), m.group(i + 1));
            String token = Request.parseCookies(ex.getRequestHeaders().getFirst("Cookie")).get(Cookies.SESSION);
            Optional<User> user = token == null ? Optional.empty() : sessionLookup.apply(token);
            return r.handler().handle(new Request(ex, params, user, token));
        }
        return pathMatched ? Response.error(405, "methodNotAllowed") : Response.error(404, "notFound");
    }

    /**
     * Blocks cross-site form posts: state-changing API calls must be JSON, and if the
     * browser sends an Origin it must be this site. Together with SameSite cookies this stops CSRF.
     */
    private static void checkCsrf(HttpExchange ex) {
        String type = ex.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !type.toLowerCase().startsWith("application/json")) throw new HttpException.BadRequest("jsonRequired");
        String origin = ex.getRequestHeaders().getFirst("Origin");
        String host = ex.getRequestHeaders().getFirst("Host");
        if (origin != null && host != null && !origin.equals("null")) {
            String originHost = URI.create(origin).getAuthority();
            if (originHost != null && !originHost.equalsIgnoreCase(host)) throw new HttpException.Forbidden("badOrigin");
        }
    }

    private static void send(HttpExchange ex, Response res) throws IOException {
        var h = ex.getResponseHeaders();
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "same-origin");
        h.set("X-Frame-Options", "DENY");
        h.set("Content-Security-Policy", CSP);
        if (!h.containsKey("Cache-Control")) h.set("Cache-Control", "no-store");
        res.headers().forEach(h::set);
        byte[] body = res.body();
        if (res.contentType() != null) h.set("Content-Type", res.contentType());
        String enc = ex.getRequestHeaders().getFirst("Accept-Encoding");
        if (body.length > 1024 && enc != null && enc.contains("gzip") && isText(res.contentType())) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(bos)) { gz.write(body); }
            body = bos.toByteArray();
            h.set("Content-Encoding", "gzip");
            h.set("Vary", "Accept-Encoding");
        }
        boolean noBody = res.status() == 204 || res.status() == 304 || ex.getRequestMethod().equals("HEAD");
        ex.sendResponseHeaders(res.status(), noBody ? -1 : body.length);
        if (!noBody) {
            try (OutputStream os = ex.getResponseBody()) { os.write(body); }
        }
        ex.close();
    }

    private static boolean isText(String type) {
        return type != null && (type.startsWith("text/") || type.contains("json") || type.contains("javascript") || type.contains("svg"));
    }
}

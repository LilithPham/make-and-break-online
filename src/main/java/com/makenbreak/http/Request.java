package com.makenbreak.http;

import com.makenbreak.json.JsonObject;
import com.makenbreak.user.User;
import com.sun.net.httpserver.HttpExchange;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** One incoming HTTP request, with easy access to path parameters, query, cookies, body and the user. */
public final class Request {

    public static final int MAX_BODY_BYTES = 64 * 1024;

    private final HttpExchange exchange;
    private final Map<String, String> pathParams;
    private final Map<String, String> query;
    private final Map<String, String> cookies;
    private final Optional<User> user;
    private final String sessionToken;
    private String body;

    Request(HttpExchange exchange, Map<String, String> pathParams, Optional<User> user, String sessionToken) {
        this.exchange = exchange;
        this.pathParams = pathParams;
        this.query = parseQuery(exchange.getRequestURI().getRawQuery());
        this.cookies = parseCookies(exchange.getRequestHeaders().getFirst("Cookie"));
        this.user = user;
        this.sessionToken = sessionToken;
    }

    public HttpExchange exchange() { return exchange; }

    public String method() { return exchange.getRequestMethod(); }

    public String path() { return exchange.getRequestURI().getPath(); }

    public String param(String name) { return pathParams.get(name); }

    public String query(String name, String fallback) { return query.getOrDefault(name, fallback); }

    public String header(String name) { return exchange.getRequestHeaders().getFirst(name); }

    public String cookie(String name) { return cookies.get(name); }

    public Optional<User> user() { return user; }

    public String sessionToken() { return sessionToken; }

    /** Behind a proxy (Render, Railway, …) the original scheme is in X-Forwarded-Proto. */
    public boolean isSecure() { return "https".equalsIgnoreCase(header("X-Forwarded-Proto")); }

    /** Client address for rate limiting (first X-Forwarded-For entry behind a proxy). */
    public String clientKey() {
        String fwd = header("X-Forwarded-For");
        if (fwd != null && !fwd.isBlank()) return fwd.split(",")[0].trim();
        return exchange.getRemoteAddress().getAddress().getHostAddress();
    }

    public String body() {
        if (body != null) return body;
        try (InputStream in = exchange.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BODY_BYTES) throw new HttpException(413, "tooLarge");
            }
            body = out.toString(StandardCharsets.UTF_8);
            return body;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public JsonObject json() { return JsonObject.parse(body()); }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null || raw.isEmpty()) return m;
        for (String part : raw.split("&")) {
            int eq = part.indexOf('=');
            String k = eq < 0 ? part : part.substring(0, eq);
            String v = eq < 0 ? "" : part.substring(eq + 1);
            m.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
        }
        return m;
    }

    static Map<String, String> parseCookies(String header) {
        Map<String, String> m = new HashMap<>();
        if (header == null) return m;
        for (String part : header.split("[;,]")) {          // some clients separate with commas (RFC 2965)
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String v = part.substring(eq + 1).trim();
            if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) v = v.substring(1, v.length() - 1);
            m.putIfAbsent(part.substring(0, eq).trim(), v);
        }
        return m;
    }
}

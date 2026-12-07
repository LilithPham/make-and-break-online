package com.makenbreak.http;

import com.makenbreak.json.Json;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** What a handler answers: status, content type, body and extra headers. Immutable. */
public final class Response {

    /** Marker for handlers that wrote to the connection themselves (live event streams). */
    public static final Response HANDLED = new Response(0, null, new byte[0], Map.of());

    private final int status;
    private final String contentType;
    private final byte[] body;
    private final Map<String, String> headers;

    private Response(int status, String contentType, byte[] body, Map<String, String> headers) {
        this.status = status;
        this.contentType = contentType;
        this.body = body;
        this.headers = headers;
    }

    public static Response json(int status, Object value) {
        return new Response(status, "application/json; charset=utf-8", Json.write(value).getBytes(StandardCharsets.UTF_8), Map.of());
    }

    public static Response ok(Object value) { return json(200, value); }

    public static Response noContent() { return new Response(204, null, new byte[0], Map.of()); }

    public static Response bytes(int status, String contentType, byte[] body) { return new Response(status, contentType, body, Map.of()); }

    public static Response error(int status, String code) { return json(status, Map.of("error", code)); }

    /** A copy of this response with one more header. */
    public Response withHeader(String name, String value) {
        Map<String, String> h = new LinkedHashMap<>(headers);
        h.put(name, value);
        return new Response(status, contentType, body, h);
    }

    public int status() { return status; }

    public String contentType() { return contentType; }

    public byte[] body() { return body; }

    public Map<String, String> headers() { return headers; }
}

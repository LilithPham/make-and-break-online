package com.makenbreak.json;

import java.util.List;
import java.util.Map;

/**
 * Typed, null-safe reading of a parsed JSON object, e.g. a request body.
 * Wraps a {@code Map<String,Object>} so controllers don't have to cast.
 */
public final class JsonObject {

    private final Map<String, Object> map;

    public JsonObject(Map<String, Object> map) { this.map = map == null ? Map.of() : map; }

    public static JsonObject parse(String text) {
        if (text == null || text.isBlank()) return new JsonObject(Map.of());
        return new JsonObject(Json.parseObject(text));
    }

    public boolean has(String key) { return map.get(key) != null; }

    public String str(String key, String fallback) {
        Object v = map.get(key);
        return v == null ? fallback : String.valueOf(v);
    }

    /** Required string; throws JsonException if missing. */
    public String str(String key) {
        Object v = map.get(key);
        if (!(v instanceof String s)) throw new JsonException("'" + key + "' must be a string");
        return s;
    }

    public int integer(String key, int fallback) {
        Object v = map.get(key);
        if (v instanceof Number n) return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, n.longValue()));
        if (v instanceof String s) {
            try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return fallback; }
        }
        return fallback;
    }

    /** Required integer; throws JsonException if missing. */
    public int integer(String key) {
        Object v = map.get(key);
        if (!(v instanceof Number n)) throw new JsonException("'" + key + "' must be a number");
        return (int) n.longValue();
    }

    public long longValue(String key, long fallback) {
        Object v = map.get(key);
        return v instanceof Number n ? n.longValue() : fallback;
    }

    public boolean bool(String key, boolean fallback) {
        Object v = map.get(key);
        return v instanceof Boolean b ? b : fallback;
    }

    @SuppressWarnings("unchecked")
    public JsonObject obj(String key) {
        Object v = map.get(key);
        return new JsonObject(v instanceof Map ? (Map<String, Object>) v : Map.of());
    }

    @SuppressWarnings("unchecked")
    public List<Object> list(String key) {
        Object v = map.get(key);
        return v instanceof List ? (List<Object>) v : List.of();
    }

    public Map<String, Object> raw() { return map; }
}

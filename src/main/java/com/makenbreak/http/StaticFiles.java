package com.makenbreak.http;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Serves the browser app (HTML, CSS, JS) from the jar, or from a folder during development.
 * Files get an ETag so browsers re-download them only after they change.
 * Paths without a file extension get index.html, so links like /room/ABCD work.
 */
public final class StaticFiles {

    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8",
            "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8",
            "json", "application/json; charset=utf-8",
            "svg", "image/svg+xml",
            "png", "image/png",
            "ico", "image/x-icon",
            "webp", "image/webp",
            "txt", "text/plain; charset=utf-8");

    private record Asset(byte[] bytes, String etag) { }

    private final Path folder;                 // null = read from the classpath (inside the jar)
    private final Map<String, Asset> cache = new ConcurrentHashMap<>();

    /** @param folder a folder to serve from (development), or null to use the files packed in the jar */
    public StaticFiles(Path folder) { this.folder = folder; }

    public Response serve(String rawPath, String ifNoneMatch) {
        String path = rawPath == null || rawPath.equals("/") ? "/index.html" : rawPath;
        if (path.contains("..") || path.contains("\\") || path.contains("\0")) return Response.error(400, "badPath");
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (!name.contains(".")) path = "/index.html";                     // app routes
        String ext = path.substring(path.lastIndexOf('.') + 1).toLowerCase();
        String type = TYPES.get(ext);
        if (type == null) return Response.error(404, "notFound");
        Asset a = load(path);
        if (a == null) return Response.error(404, "notFound");
        if (a.etag().equals(ifNoneMatch)) return Response.bytes(304, null, new byte[0]).withHeader("ETag", a.etag());
        return Response.bytes(200, type, a.bytes())
                .withHeader("ETag", a.etag())
                .withHeader("Cache-Control", "no-cache");
    }

    private Asset load(String path) {
        if (folder == null) {
            Asset cached = cache.get(path);
            if (cached != null) return cached;
        }
        byte[] bytes = read(path);
        if (bytes == null) return null;
        Asset a = new Asset(bytes, etag(bytes));
        if (folder == null) cache.put(path, a);
        return a;
    }

    private byte[] read(String path) {
        try {
            if (folder != null) {
                Path p = folder.resolve(path.substring(1)).normalize();
                if (!p.startsWith(folder.normalize()) || !Files.isRegularFile(p)) return null;
                return Files.readAllBytes(p);
            }
            try (InputStream in = StaticFiles.class.getResourceAsStream("/public" + path)) {
                return in == null ? null : in.readAllBytes();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private static String etag(byte[] bytes) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(bytes);
            return "\"" + HexFormat.of().formatHex(d, 0, 12) + "\"";
        } catch (NoSuchAlgorithmException e) {
            return "\"" + bytes.length + "\"";
        }
    }
}

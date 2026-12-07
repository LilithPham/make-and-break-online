package com.makenbreak.http;

import com.makenbreak.room.EventSink;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * A Server-Sent Events connection: the browser keeps one HTTP request open and the server
 * writes messages into it whenever the room changes. Rooms call {@link #send}, which only
 * queues the message; the request's own (virtual) thread writes it out in {@link #pump()}.
 * A comment line every 15 s keeps proxies from closing a quiet connection.
 */
public final class SseStream implements EventSink {

    private static final int MAX_QUEUED = 200;
    private static final long HEARTBEAT_MS = 15_000;
    private static final String CLOSE = "\u0000close";

    private final HttpExchange exchange;
    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>();
    private volatile boolean open = true;

    public SseStream(HttpExchange exchange) { this.exchange = exchange; }

    /** Sends the response headers. Call once, before {@link #pump()}. */
    public void begin() throws IOException {
        var h = exchange.getResponseHeaders();
        h.set("Content-Type", "text/event-stream; charset=utf-8");
        h.set("Cache-Control", "no-cache, no-transform");
        h.set("X-Accel-Buffering", "no");          // tell proxies not to buffer
        h.set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(200, 0);       // 0 = chunked, open-ended body
    }

    @Override
    public boolean send(String event, String data) {
        if (!open) return false;
        if (queue.size() > MAX_QUEUED) { close(); return false; }   // the client is not reading
        StringBuilder sb = new StringBuilder("event: ").append(event).append('\n');
        for (String line : data.split("\n", -1)) sb.append("data: ").append(line).append('\n');
        queue.offer(sb.append('\n').toString());
        return true;
    }

    @Override
    public boolean isOpen() { return open; }

    @Override
    public void close() {
        if (!open) return;
        open = false;
        queue.offer(CLOSE);
    }

    /** Writes queued messages until the connection closes. Blocks the calling thread. */
    public void pump() {
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(": connected\n\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            while (true) {
                String msg = queue.poll(HEARTBEAT_MS, TimeUnit.MILLISECONDS);
                if (CLOSE.equals(msg)) break;
                out.write((msg == null ? ": ping\n\n" : msg).getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (IOException | InterruptedException e) {
            // the browser went away; nothing to do
        } finally {
            open = false;
            exchange.close();
        }
    }
}

package com.makenbreak.room;

/**
 * Something that can receive live messages for one browser tab (a Server-Sent Events stream).
 * The room only knows this interface, not the HTTP details.
 */
public interface EventSink {

    /** Queues a message; must not block. Returns false if the connection is gone. */
    boolean send(String event, String data);

    boolean isOpen();

    void close();
}

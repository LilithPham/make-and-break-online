package com.makenbreak.game;

/**
 * A move that the rules do not allow (not your turn, time is up, …).
 * The code is a translation key, so the browser can show it in English or German.
 */
public class GameException extends RuntimeException {

    private final String code;

    public GameException(String code) {
        super(code);
        this.code = code;
    }

    public String code() { return code; }
}

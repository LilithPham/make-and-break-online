package com.makenbreak.http;

/** Builds the session cookie: HttpOnly (no JavaScript access), SameSite=Lax, Secure on HTTPS. */
public final class Cookies {

    public static final String SESSION = "mnb_session";

    private Cookies() { }

    public static String session(String token, boolean secure, long maxAgeSeconds) {
        return SESSION + "=" + token + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=" + maxAgeSeconds + (secure ? "; Secure" : "");
    }

    public static String clearSession(boolean secure) {
        return SESSION + "=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0" + (secure ? "; Secure" : "");
    }
}

package com.makenbreak.user;

/** What an account may do. Admins also see the admin dashboard. */
public enum Role {
    PLAYER, ADMIN;

    public String code() { return name().toLowerCase(); }

    public static Role parse(String s) { return "admin".equalsIgnoreCase(s) ? ADMIN : PLAYER; }
}

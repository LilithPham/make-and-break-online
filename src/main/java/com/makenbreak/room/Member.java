package com.makenbreak.room;

import com.makenbreak.game.PlayerLevel;

/** A person sitting in a room (before and during the game). */
final class Member {

    final String userId;
    String name;
    PlayerLevel level = PlayerLevel.PRO;
    long lastSeen;          // last time a live connection was open, for removing people who left

    Member(String userId, String name, long now) {
        this.userId = userId;
        this.name = name;
        this.lastSeen = now;
    }
}

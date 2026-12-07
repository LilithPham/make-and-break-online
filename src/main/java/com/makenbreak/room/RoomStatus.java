package com.makenbreak.room;

/** Life cycle of a room. */
public enum RoomStatus {
    /** waiting for players, host can change the settings */
    LOBBY,
    /** a game is running */
    PLAYING,
    /** the game is over; the host can go back to the lobby for a rematch */
    FINISHED,
    /** closed by the host leaving, an admin or the clean-up */
    CLOSED;

    public String code() { return name().toLowerCase(); }
}

package com.makenbreak.game;

/** The steps of a turn and of the whole game. */
public enum Phase {
    /** the timer keeper rolls the die and sets the timer */
    INTRO,
    /** the builder builds against the clock */
    BUILD,
    /** time is up: the turn is scored */
    SCORE,
    /** every player has been the builder often enough */
    OVER;

    public String code() { return name().toLowerCase(); }
}

package com.makenbreak.model;

/** Blue number (easy, for young or new builders) or red number (hard, for the "pros"). */
public enum CardLevel {
    EASY, HARD;

    public String code() { return name().toLowerCase(); }
}

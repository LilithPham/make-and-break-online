package com.makenbreak.game;

import com.makenbreak.model.CardLevel;

/** In the "little builders" variant every player draws from the blue (junior) or red (pro) deck. */
public enum PlayerLevel {
    JUNIOR(CardLevel.EASY), PRO(CardLevel.HARD);

    private final CardLevel deck;

    PlayerLevel(CardLevel deck) { this.deck = deck; }

    public CardLevel deck() { return deck; }

    public String code() { return name().toLowerCase(); }

    public static PlayerLevel parse(String s) { return "junior".equalsIgnoreCase(s) ? JUNIOR : PRO; }
}

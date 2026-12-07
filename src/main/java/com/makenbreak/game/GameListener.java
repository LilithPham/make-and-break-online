package com.makenbreak.game;

/** Observer of a {@link Game}: the room listens and forwards events to the browsers. */
@FunctionalInterface
public interface GameListener {
    void onEvent(Game game, GameEvent event);
}

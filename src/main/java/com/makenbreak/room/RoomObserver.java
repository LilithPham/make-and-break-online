package com.makenbreak.room;

import com.makenbreak.game.Game;

import java.util.Map;

/** Told when a game in a room has finished (used to save the match and update statistics). */
@FunctionalInterface
public interface RoomObserver {

    /**
     * @return extra information for the players, e.g. {"trainingRecord": true}
     */
    Map<String, Object> gameFinished(Room room, Game game);
}

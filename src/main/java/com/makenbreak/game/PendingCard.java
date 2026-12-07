package com.makenbreak.game;

import com.makenbreak.model.Card;

import java.util.LinkedHashMap;
import java.util.Map;

/** A card that another builder rejected and passed on; it must be built first. */
public record PendingCard(Card card, String fromName) {

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("card", card.toJson());
        m.put("from", fromName);
        return m;
    }
}

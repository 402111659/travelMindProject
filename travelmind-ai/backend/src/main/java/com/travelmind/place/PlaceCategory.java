package com.travelmind.place;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

public enum PlaceCategory {
    ATTRACTION, CULTURE, NATURE, BEACH, RESTAURANT, NIGHTLIFE, SHOPPING, ADVENTURE, ACCOMMODATION;

    public boolean isFood() {
        return this == RESTAURANT;
    }

    /** Maps a traveller's interest (as typed in the trip form) to place categories. */
    public static Set<PlaceCategory> forInterest(String interest) {
        return switch (interest.trim().toLowerCase(Locale.ROOT)) {
            case "culture", "history", "museums", "art" -> EnumSet.of(CULTURE);
            case "sightseeing", "views", "landmarks" -> EnumSet.of(ATTRACTION, CULTURE);
            case "nature", "hiking", "parks" -> EnumSet.of(NATURE);
            case "beaches", "beach" -> EnumSet.of(BEACH);
            case "food", "restaurants" -> EnumSet.of(RESTAURANT);
            case "nightlife" -> EnumSet.of(NIGHTLIFE);
            case "shopping", "markets" -> EnumSet.of(SHOPPING);
            case "adventure", "family", "kids" -> EnumSet.of(ADVENTURE);
            default -> EnumSet.noneOf(PlaceCategory.class);
        };
    }
}

package com.travelmind.trip;

public enum Transport {
    DRIVING, WALKING, PUBLIC;

    /** Routing profile. Public transport is approximated with driving routes. */
    public String routingProfile() {
        return this == WALKING ? "walking" : "driving";
    }
}

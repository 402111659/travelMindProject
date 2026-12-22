package com.travelmind.geo;

import java.util.List;

/**
 * Turn-by-turn directions between two points. geometry is a list of [lon, lat] pairs. source is "osrm" for
 * real road directions or "estimate" when no routing server answered and only a straight line is known.
 */
public record Directions(double distanceMeters, double durationSeconds, List<double[]> geometry, List<Step> steps,
                         String source) {

    /**
     * One instruction. type and modifier come from OSRM (for example "turn" and "left"), so the app can pick an
     * arrow. location is the [lon, lat] where the manoeuvre happens.
     */
    public record Step(String instruction, String type, String modifier, String road, double distanceMeters,
                       double durationSeconds, double[] location) {}
}

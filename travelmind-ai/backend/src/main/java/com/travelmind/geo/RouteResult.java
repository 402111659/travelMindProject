package com.travelmind.geo;

import java.util.List;

/**
 * A route through stops. geometry is a list of [lon, lat] pairs. source is "osrm" for road routing
 * or "estimate" when the routing service was unavailable and straight-line distances were used.
 */
public record RouteResult(double distanceMeters, double durationSeconds, List<double[]> geometry,
                          List<Leg> legs, String source) {

    public record Leg(double distanceMeters, double durationSeconds) {}
}

package com.travelmind.geo;

import com.travelmind.common.ApiException;
import com.travelmind.common.CurrentUser;
import com.travelmind.common.RateLimiter;
import java.time.Clock;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Turn-by-turn directions for the in-app navigation, from the user's position or a stop to the next stop. */
@RestController
public class DirectionsController {

    /** Longest leg we route, so a wrong GPS fix can't ask the free servers for a cross-continent route. */
    static final double MAX_DISTANCE_M = 300_000;

    private final RoutingClient routing;
    private final RateLimiter limiter = new RateLimiter(240, 3_600_000L, Clock.systemUTC());

    public DirectionsController(RoutingClient routing) {
        this.routing = routing;
    }

    @GetMapping("/api/directions")
    public Directions directions(@RequestParam double fromLat, @RequestParam double fromLon,
                                 @RequestParam double toLat, @RequestParam double toLon,
                                 @RequestParam(defaultValue = "driving") String mode) {
        GeoPoint from = valid(fromLat, fromLon);
        GeoPoint to = valid(toLat, toLon);
        if (from.distanceMetersTo(to) > MAX_DISTANCE_M) {
            throw ApiException.badRequest("You're too far from this stop for directions. Pick a stop closer to you.");
        }
        limiter.check("dir:" + CurrentUser.id(), "Too many direction requests. Please wait a few minutes.");
        String profile = "walking".equalsIgnoreCase(mode) ? "walking" : "driving";
        return routing.directions(round(from), round(to), profile);
    }

    private static GeoPoint valid(double lat, double lon) {
        if (!Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) {
            throw ApiException.badRequest("Invalid coordinates");
        }
        return new GeoPoint(lat, lon);
    }

    /** About 1 m precision, so nearby GPS fixes share the route cache. */
    private static GeoPoint round(GeoPoint p) {
        return new GeoPoint(Math.round(p.lat() * 1e5) / 1e5, Math.round(p.lon() * 1e5) / 1e5);
    }
}

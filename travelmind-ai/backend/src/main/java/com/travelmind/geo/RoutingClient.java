package com.travelmind.geo;

import com.travelmind.config.AppProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/** Road routing through OSRM, with a straight-line estimate when the service is unavailable. */
@Component
public class RoutingClient {

    private static final Logger log = LoggerFactory.getLogger(RoutingClient.class);
    /** Rough city driving speed for estimates, about 35 km/h, and a factor for winding roads. */
    static final double FALLBACK_SPEED_MPS = 35_000 / 3600.0;
    static final double ROAD_FACTOR = 1.3;

    private final RestClient http;
    private final AppProperties props;

    public RoutingClient(@Qualifier("quickRestClient") RestClient http, AppProperties props) {
        this.http = http;
        this.props = props;
    }

    /** Servers to try for a profile, in order. The FOSSGIS servers have real walking routes. */
    List<String> servers(String profile) {
        boolean walking = "walking".equalsIgnoreCase(profile);
        List<String> out = new ArrayList<>();
        String primary = props.geo().osrmUrl();
        String foot = props.geo().osrmFootUrl();
        String car = props.geo().osrmCarMirrorUrl();
        if (walking && foot != null && !foot.isBlank()) out.add(foot);
        if (primary != null && !primary.isBlank()) out.add(primary);
        if (!walking && car != null && !car.isBlank()) out.add(car);
        return out;
    }

    @Cacheable(cacheNames = "routes", key = "#profile + ':' + T(com.travelmind.geo.RoutingClient).key(#points)")
    public RouteResult route(List<GeoPoint> points, String profile) {
        if (points.size() < 2) {
            return new RouteResult(0, 0, points.stream().map(p -> new double[] {p.lon(), p.lat()}).toList(), List.of(), "none");
        }
        String coords = key(points);
        String osrmProfile = "walking".equalsIgnoreCase(profile) ? "foot" : "driving";
        for (String base : servers(profile)) {
            // FOSSGIS servers pick the profile by path and always expect "driving" here.
            String p = base.contains("routing.openstreetmap.de") ? "driving" : osrmProfile;
            String url = base + "/route/v1/" + p + "/" + coords + "?overview=full&geometries=geojson&steps=false";
            try {
                JsonNode body = http.get().uri(url).retrieve().body(JsonNode.class);
                if (body == null || !"Ok".equals(body.path("code").asString(""))) continue;
                JsonNode r = body.path("routes").path(0);
                List<double[]> geometry = new ArrayList<>();
                for (JsonNode c : r.path("geometry").path("coordinates")) {
                    geometry.add(new double[] {c.path(0).asDouble(), c.path(1).asDouble()});
                }
                List<RouteResult.Leg> legs = new ArrayList<>();
                for (JsonNode leg : r.path("legs")) {
                    legs.add(new RouteResult.Leg(leg.path("distance").asDouble(), leg.path("duration").asDouble()));
                }
                return new RouteResult(r.path("distance").asDouble(), r.path("duration").asDouble(), geometry, legs, "osrm");
            } catch (RestClientException e) {
                log.warn("Routing server {} failed: {}", base, e.getMessage());
            }
        }
        log.warn("All routing servers failed, using a straight-line estimate");
        return estimate(points, profile);
    }

    public static String key(List<GeoPoint> points) {
        return points.stream()
                .map(p -> String.format(Locale.ROOT, "%.5f,%.5f", p.lon(), p.lat()))
                .collect(Collectors.joining(";"));
    }

    static RouteResult estimate(List<GeoPoint> points, String profile) {
        double speed = "walking".equalsIgnoreCase(profile) ? 1.3 : FALLBACK_SPEED_MPS;
        List<RouteResult.Leg> legs = new ArrayList<>();
        double total = 0;
        double time = 0;
        for (int i = 1; i < points.size(); i++) {
            double d = points.get(i - 1).distanceMetersTo(points.get(i)) * ROAD_FACTOR;
            double t = d / speed;
            legs.add(new RouteResult.Leg(d, t));
            total += d;
            time += t;
        }
        List<double[]> geometry = points.stream().map(p -> new double[] {p.lon(), p.lat()}).toList();
        return new RouteResult(total, time, geometry, legs, "estimate");
    }
}

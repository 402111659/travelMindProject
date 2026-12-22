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

    /**
     * Turn-by-turn directions from one point to another, for the in-app navigation. Falls back to a straight
     * line with a single "head towards" step when no routing server answers.
     */
    @Cacheable(cacheNames = "directions", key = "#profile + ':' + T(com.travelmind.geo.RoutingClient).key(T(java.util.List).of(#from, #to))")
    public Directions directions(GeoPoint from, GeoPoint to, String profile) {
        String coords = key(List.of(from, to));
        String osrmProfile = "walking".equalsIgnoreCase(profile) ? "foot" : "driving";
        for (String base : servers(profile)) {
            String p = base.contains("routing.openstreetmap.de") ? "driving" : osrmProfile;
            String url = base + "/route/v1/" + p + "/" + coords + "?overview=full&geometries=geojson&steps=true";
            try {
                JsonNode body = http.get().uri(url).retrieve().body(JsonNode.class);
                if (body == null || !"Ok".equals(body.path("code").asString(""))) continue;
                Directions d = parseDirections(body.path("routes").path(0));
                if (d != null) return d;
            } catch (RestClientException e) {
                log.warn("Routing server {} failed for directions: {}", base, e.getMessage());
            }
        }
        log.warn("All routing servers failed, using straight-line directions");
        return straightLine(from, to, profile);
    }

    static Directions parseDirections(JsonNode r) {
        if (r.isMissingNode()) return null;
        List<double[]> geometry = new ArrayList<>();
        for (JsonNode c : r.path("geometry").path("coordinates")) {
            geometry.add(new double[] {c.path(0).asDouble(), c.path(1).asDouble()});
        }
        List<Directions.Step> steps = new ArrayList<>();
        for (JsonNode leg : r.path("legs")) {
            for (JsonNode st : leg.path("steps")) {
                JsonNode m = st.path("maneuver");
                String type = m.path("type").asString("");
                String modifier = m.path("modifier").asString("");
                String road = st.path("name").asString("");
                if (road.isBlank()) road = st.path("ref").asString("");
                int exit = m.path("exit").asInt(0);
                double[] loc = {m.path("location").path(0).asDouble(), m.path("location").path(1).asDouble()};
                steps.add(new Directions.Step(instruction(type, modifier, road, exit), type, modifier, road,
                        st.path("distance").asDouble(), st.path("duration").asDouble(), loc));
            }
        }
        return new Directions(r.path("distance").asDouble(), r.path("duration").asDouble(), geometry, steps, "osrm");
    }

    /** Plain-English text for an OSRM manoeuvre, e.g. "Turn left onto Long Street". */
    static String instruction(String type, String modifier, String road, int exit) {
        String onto = road == null || road.isBlank() ? "" : " onto " + road;
        String dir = switch (modifier == null ? "" : modifier) {
            case "left" -> "left";
            case "right" -> "right";
            case "slight left" -> "slightly left";
            case "slight right" -> "slightly right";
            case "sharp left" -> "sharp left";
            case "sharp right" -> "sharp right";
            case "uturn" -> "around";
            default -> "";
        };
        return switch (type == null ? "" : type) {
            case "depart" -> "Head off" + (road == null || road.isBlank() ? "" : " on " + road);
            case "arrive" -> "You have arrived" + (dir.isEmpty() || dir.equals("around") ? "" : ", it's on your " + (dir.contains("left") ? "left" : "right"));
            case "roundabout", "rotary" -> exit > 0
                    ? "At the roundabout, take exit " + exit + onto
                    : "Go through the roundabout" + onto;
            case "exit roundabout", "exit rotary" -> "Leave the roundabout" + onto;
            case "merge" -> "Merge" + (dir.isEmpty() ? "" : " " + dir) + onto;
            case "on ramp" -> "Take the ramp" + (dir.isEmpty() ? "" : " on the " + (dir.contains("left") ? "left" : "right")) + onto;
            case "off ramp" -> "Take the exit" + (dir.isEmpty() ? "" : " on the " + (dir.contains("left") ? "left" : "right")) + onto;
            case "fork" -> "Keep " + (dir.contains("left") ? "left" : dir.contains("right") ? "right" : "straight") + " at the fork" + onto;
            case "end of road" -> dir.isEmpty() ? "At the end of the road, continue" + onto : "At the end of the road, turn " + dir + onto;
            case "continue", "new name" -> dir.equals("around") ? "Make a U-turn" + onto
                    : dir.isEmpty() || modifier.equals("straight") ? "Continue" + (onto.isEmpty() ? " straight" : onto)
                    : "Keep " + dir + onto;
            default -> dir.equals("around") ? "Make a U-turn" + onto
                    : dir.isEmpty() || "straight".equals(modifier) ? "Continue straight" + onto
                    : "Turn " + dir + onto;
        };
    }

    static Directions straightLine(GeoPoint from, GeoPoint to, String profile) {
        double speed = "walking".equalsIgnoreCase(profile) ? 1.3 : FALLBACK_SPEED_MPS;
        double d = from.distanceMetersTo(to) * ROAD_FACTOR;
        double t = d / speed;
        List<double[]> geometry = List.of(new double[] {from.lon(), from.lat()}, new double[] {to.lon(), to.lat()});
        String heading = compass(from, to);
        List<Directions.Step> steps = List.of(
                new Directions.Step("Head " + heading + " towards your next stop", "depart", "", "", d, t,
                        new double[] {from.lon(), from.lat()}),
                new Directions.Step("You have arrived", "arrive", "", "", 0, 0, new double[] {to.lon(), to.lat()}));
        return new Directions(d, t, geometry, steps, "estimate");
    }

    static String compass(GeoPoint from, GeoPoint to) {
        double y = Math.sin(Math.toRadians(to.lon() - from.lon())) * Math.cos(Math.toRadians(to.lat()));
        double x = Math.cos(Math.toRadians(from.lat())) * Math.sin(Math.toRadians(to.lat()))
                - Math.sin(Math.toRadians(from.lat())) * Math.cos(Math.toRadians(to.lat())) * Math.cos(Math.toRadians(to.lon() - from.lon()));
        double bearing = (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
        String[] names = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        return names[(int) Math.round(bearing / 45) % 8];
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

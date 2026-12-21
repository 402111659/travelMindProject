package com.travelmind.geo;

import com.travelmind.common.ApiException;
import com.travelmind.config.AppProperties;
import com.travelmind.place.PlaceCategory;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Finds named places by category around a point using the Overpass API (OpenStreetMap data). */
@Component
public class OverpassClient {

    private static final Logger log = LoggerFactory.getLogger(OverpassClient.class);

    private static final Map<PlaceCategory, List<String>> FILTERS = Map.of(
            PlaceCategory.ATTRACTION, List.of("[\"tourism\"~\"^(attraction|viewpoint|wine_cellar)$\"]"),
            PlaceCategory.CULTURE, List.of("[\"tourism\"~\"^(museum|gallery)$\"]",
                    "[\"historic\"~\"^(monument|castle|fort|memorial|ruins|building)$\"]",
                    "[\"amenity\"~\"^(theatre|arts_centre)$\"]"),
            PlaceCategory.NATURE, List.of("[\"leisure\"~\"^(park|nature_reserve|garden)$\"]",
                    "[\"natural\"~\"^(peak|waterfall)$\"]"),
            PlaceCategory.BEACH, List.of("[\"natural\"=\"beach\"]"),
            PlaceCategory.RESTAURANT, List.of("[\"amenity\"~\"^(restaurant|cafe)$\"]"),
            PlaceCategory.NIGHTLIFE, List.of("[\"amenity\"~\"^(bar|pub|nightclub)$\"]"),
            PlaceCategory.SHOPPING, List.of("[\"shop\"~\"^(mall|department_store)$\"]", "[\"amenity\"=\"marketplace\"]"),
            PlaceCategory.ADVENTURE, List.of("[\"tourism\"~\"^(zoo|aquarium|theme_park)$\"]", "[\"leisure\"=\"water_park\"]"),
            PlaceCategory.ACCOMMODATION, List.of("[\"tourism\"~\"^(hotel|guest_house|hostel)$\"]"));

    private final RestClient http;
    private final ObjectMapper json = JsonMapper.builder().build();
    private final List<String> endpoints;
    /** Index of the server that answered last, so the next search starts with one that works. */
    private final AtomicInteger preferred = new AtomicInteger();

    public OverpassClient(@Qualifier("overpassRestClient") RestClient http, AppProperties props) {
        this.http = http;
        this.endpoints = props.geo().overpassEndpoints();
    }

    /** Live searches are capped at this radius. Bigger boxes are what makes public servers time out. */
    public static final int MAX_LIVE_RADIUS_M = 8_000;
    /** Give up on live data after this long in total, across all servers. */
    private static final long DEADLINE_MS = 40_000;

    /**
     * Builds the Overpass query. It uses a bounding box instead of "around": a box is answered straight
     * from the server's index, while "around" has to measure the distance to every way, which is what
     * made big-city searches run past the server's time limit on every mirror.
     */
    static String buildQuery(double lat, double lon, int radiusMeters, Set<PlaceCategory> categories, int limit) {
        int r = Math.min(radiusMeters, MAX_LIVE_RADIUS_M);
        double dLat = r / 111_320.0;
        double dLon = r / (111_320.0 * Math.max(0.05, Math.cos(Math.toRadians(lat))));
        StringBuilder q = new StringBuilder(String.format(Locale.ROOT, "[out:json][timeout:25][bbox:%.5f,%.5f,%.5f,%.5f];(",
                lat - dLat, lon - dLon, lat + dLat, lon + dLon));
        for (PlaceCategory c : categories) {
            for (String f : FILTERS.get(c)) {
                q.append("nwr").append(f).append("[\"name\"];");
            }
        }
        q.append(");out center tags qt ").append(limit).append(';');
        return q.toString();
    }

    /**
     * Runs the search on the first Overpass server that answers, starting with the one that worked last.
     * Everything is bounded by a 40 second deadline, so a user is never left waiting on dead servers.
     */
    @Cacheable(cacheNames = "overpass")
    public List<OsmPlace> findPlaces(double lat, double lon, int radiusMeters, Set<PlaceCategory> categories, int limit) {
        Set<PlaceCategory> cats = categories.isEmpty() ? EnumSet.allOf(PlaceCategory.class) : categories;
        String query = buildQuery(lat, lon, radiusMeters, cats, limit);
        if (endpoints.isEmpty()) throw busy();
        long deadline = System.currentTimeMillis() + DEADLINE_MS;
        int start = Math.floorMod(preferred.get(), endpoints.size());
        for (int i = 0; i < endpoints.size(); i++) {
            int idx = (start + i) % endpoints.size();
            String url = endpoints.get(idx);
            // A server that says "too many requests" or refuses the connection gets one more quick try.
            // A server that timed out or failed with 5xx is skipped straight away: trying again only adds delay.
            for (int attempt = 1; attempt <= 2; attempt++) {
                if (System.currentTimeMillis() > deadline) {
                    log.warn("Overpass: no answer within {} s, giving up for now", DEADLINE_MS / 1000);
                    throw busy();
                }
                try {
                    JsonNode body = post(url, query);
                    String remark = body == null ? null : body.path("remark").asString(null);
                    if (remark != null && remark.contains("error") && body.path("elements").isEmpty()) {
                        throw new IllegalStateException("server error: " + remark);
                    }
                    preferred.set(idx);
                    return parse(body, cats);
                } catch (HttpStatusCodeException e) {
                    log.warn("Overpass server {} answered HTTP {} (try {}): {}", url, e.getStatusCode().value(), attempt,
                            abbreviate(e.getResponseBodyAsString()));
                    if (e.getStatusCode().value() != 429 || attempt == 2) break;
                    pause(1_000);
                } catch (ResourceAccessException e) {
                    boolean timeout = e.getMessage() != null && e.getMessage().toLowerCase(Locale.ROOT).contains("timed out");
                    log.warn("Overpass server {} {} (try {}): {}", url, timeout ? "timed out" : "unreachable", attempt, e.getMessage());
                    if (timeout || attempt == 2) break;
                    pause(500);
                } catch (RestClientException | IllegalStateException e) {
                    log.warn("Overpass server {} failed: {}", url, e.getMessage());
                    break;
                }
            }
        }
        throw busy();
    }

    private static String abbreviate(String s) {
        if (s == null) return "";
        s = s.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        return s.length() > 200 ? s.substring(0, 200) + "..." : s;
    }

    private JsonNode post(String url, String query) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("data", query);
        // Read as text first: a broken Overpass server often answers "200 OK" with an HTML error page,
        // and we want its message in the log instead of a vague "no converter" error.
        String text = http.post().uri(url)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON, MediaType.ALL)
                .body(form)
                .retrieve().body(String.class);
        if (text == null || text.isBlank()) throw new IllegalStateException("empty answer");
        String t = text.stripLeading();
        if (!t.startsWith("{")) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("Error</strong>:?\\s*([^<]+)").matcher(t);
            throw new IllegalStateException("answered with an error page"
                    + (m.find() ? ": " + m.group(1).trim() : ": " + abbreviate(t)));
        }
        return json.readTree(t);
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static ApiException busy() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "The OpenStreetMap place servers are all busy right now. Please try again in a minute.");
    }

    static List<OsmPlace> parse(JsonNode body, Set<PlaceCategory> wanted) {
        List<OsmPlace> out = new ArrayList<>();
        if (body == null) return out;
        for (JsonNode el : body.path("elements")) {
            Map<String, String> tags = new HashMap<>();
            el.path("tags").properties().forEach(e -> tags.put(e.getKey(), e.getValue().asString()));
            String name = tags.get("name:en") != null ? tags.get("name:en") : tags.get("name");
            if (name == null || name.isBlank()) continue;
            PlaceCategory cat = OsmTagMapper.categorize(tags);
            if (cat == null || !wanted.contains(cat)) continue;
            double lat = el.has("lat") ? el.path("lat").asDouble() : el.path("center").path("lat").asDouble(Double.NaN);
            double lon = el.has("lon") ? el.path("lon").asDouble() : el.path("center").path("lon").asDouble(Double.NaN);
            if (Double.isNaN(lat) || Double.isNaN(lon)) continue;
            out.add(new OsmPlace(el.path("type").asString() + "/" + el.path("id").asLong(), name, cat, lat, lon, tags));
        }
        return out;
    }
}

package com.travelmind.geo;

import com.travelmind.common.ApiException;
import com.travelmind.config.AppProperties;
import com.travelmind.place.PlaceCategory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Reads named places straight out of OpenFreeMap's vector tiles, the same tiles the map draws. They are
 * served from a CDN, so this works anywhere in the world even when every Overpass server is busy. The
 * tile features carry real OpenStreetMap ids, so these places match what Overpass returns later.
 */
@Component
public class TilePlaceClient {

    private static final Logger log = LoggerFactory.getLogger(TilePlaceClient.class);
    private static final int ZOOM = 14;
    /** Tile searches are capped at this radius (about 7 x 7 tiles). */
    public static final int MAX_RADIUS_M = 6_000;
    private static final Set<String> LAYERS = Set.of("poi");

    /** OpenMapTiles poi subclass (or class) to the OSM tags it stands for. */
    private static final Map<String, Map<String, String>> TAGS = new HashMap<>();

    static {
        put("restaurant", "amenity", "restaurant");
        put("cafe", "amenity", "cafe");
        put("museum", "tourism", "museum");
        put("gallery", "tourism", "gallery");
        put("theatre", "amenity", "theatre");
        put("arts_centre", "amenity", "arts_centre");
        put("monument", "historic", "monument");
        put("memorial", "historic", "memorial");
        put("castle", "historic", "castle");
        put("fort", "historic", "fort");
        put("attraction", "tourism", "attraction");
        put("viewpoint", "tourism", "viewpoint");
        put("wine_cellar", "tourism", "wine_cellar");
        put("park", "leisure", "park");
        put("garden", "leisure", "garden");
        put("nature_reserve", "leisure", "nature_reserve");
        put("bar", "amenity", "bar");
        put("pub", "amenity", "pub");
        put("nightclub", "amenity", "nightclub");
        put("mall", "shop", "mall");
        put("department_store", "shop", "department_store");
        put("marketplace", "amenity", "marketplace");
        put("zoo", "tourism", "zoo");
        put("aquarium", "tourism", "aquarium");
        put("theme_park", "tourism", "theme_park");
        put("water_park", "leisure", "water_park");
        put("hotel", "tourism", "hotel");
        put("guest_house", "tourism", "guest_house");
        put("hostel", "tourism", "hostel");
        put("beach", "natural", "beach");
        put("waterfall", "natural", "waterfall");
    }

    private static void put(String key, String tag, String value) {
        TAGS.put(key, Map.of(tag, value));
    }

    private final RestClient http;
    private final String tileJsonUrl;
    private final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
    private volatile String template;
    private volatile Instant templateAt = Instant.EPOCH;

    public TilePlaceClient(@Qualifier("quickRestClient") RestClient http, AppProperties props) {
        this.http = http;
        this.tileJsonUrl = props.geo().tilesUrl();
    }

    public List<OsmPlace> findPlaces(double lat, double lon, int radiusMeters, Set<PlaceCategory> categories) {
        int r = Math.min(radiusMeters, MAX_RADIUS_M);
        String url = template();
        double dLat = r / 111_320.0;
        double dLon = r / (111_320.0 * Math.max(0.05, Math.cos(Math.toRadians(lat))));
        int x0 = tileX(lon - dLon), x1 = tileX(lon + dLon), y0 = tileY(lat + dLat), y1 = tileY(lat - dLat);

        List<Future<List<OsmPlace>>> jobs = new ArrayList<>();
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                int tx = x, ty = y;
                jobs.add(pool.submit(() -> readTile(url, tx, ty)));
            }
        }
        Map<String, OsmPlace> out = new LinkedHashMap<>();
        int failed = 0;
        GeoPoint centre = new GeoPoint(lat, lon);
        for (Future<List<OsmPlace>> job : jobs) {
            try {
                for (OsmPlace p : job.get(15, TimeUnit.SECONDS)) {
                    if (!categories.contains(p.category())) continue;
                    if (centre.distanceMetersTo(new GeoPoint(p.lat(), p.lon())) > r) continue;
                    out.putIfAbsent(p.providerId(), p);
                }
            } catch (Exception e) {
                failed++;
                log.warn("Map tile could not be read: {}", e.getMessage());
            }
        }
        if (failed == jobs.size()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The map data service can't be reached right now.");
        }
        return new ArrayList<>(out.values());
    }

    private List<OsmPlace> readTile(String template, int x, int y) throws IOException {
        byte[] body = http.get().uri(template.replace("{z}", String.valueOf(ZOOM))
                        .replace("{x}", String.valueOf(x)).replace("{y}", String.valueOf(y)))
                .retrieve().body(byte[].class);
        if (body == null || body.length == 0) return List.of();
        if (body.length > 2 && (body[0] & 0xff) == 0x1f && (body[1] & 0xff) == 0x8b) {
            try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(body))) {
                body = in.readAllBytes();
            }
        }
        List<OsmPlace> places = new ArrayList<>();
        for (MvtReader.Feature f : MvtReader.points(body, LAYERS)) {
            OsmPlace p = toPlace(f, x, y);
            if (p != null) places.add(p);
        }
        return places;
    }

    static OsmPlace toPlace(MvtReader.Feature f, int tx, int ty) {
        Object nameValue = f.props().getOrDefault("name:en", f.props().get("name"));
        String name = nameValue == null ? null : nameValue.toString().trim();
        if (name == null || name.length() < 3) return null;
        String sub = String.valueOf(f.props().get("subclass"));
        String cls = String.valueOf(f.props().get("class"));
        Map<String, String> base = TAGS.containsKey(sub) ? TAGS.get(sub) : "park".equals(cls) ? null : TAGS.get(cls);
        if (base == null) return null;
        if ("park".equals(sub) && !"park".equals(cls)) return null;
        Map<String, String> tags = new HashMap<>(base);
        if (Boolean.TRUE.equals(f.props().get("indoor")) || "yes".equals(f.props().get("indoor"))) tags.put("indoor", "yes");
        PlaceCategory cat = OsmTagMapper.categorize(tags);
        if (cat == null) return null;
        String kind = switch ((int) (f.id() % 10)) {
            case 1 -> "node";
            case 2 -> "way";
            case 3 -> "relation";
            default -> null;
        };
        if (kind == null || f.id() < 10) return null;
        double n = 1 << ZOOM;
        double gx = (tx + f.x() / f.extent()) / n;
        double gy = (ty + f.y() / f.extent()) / n;
        double lon = gx * 360 - 180;
        double lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * gy))));
        return new OsmPlace(kind + "/" + (f.id() / 10), name, cat, lat, lon, tags);
    }

    private String template() {
        if (template != null && templateAt.isAfter(Instant.now().minus(Duration.ofHours(6)))) return template;
        try {
            JsonNode tj = http.get().uri(tileJsonUrl).retrieve().body(JsonNode.class);
            String t = tj == null ? null : tj.path("tiles").path(0).asString(null);
            if (t != null) {
                template = t;
                templateAt = Instant.now();
            }
        } catch (RuntimeException e) {
            log.warn("Could not read the tile list from {}: {}", tileJsonUrl, e.getMessage());
        }
        if (template == null) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The map data service can't be reached right now.");
        return template;
    }

    static int tileX(double lon) {
        return (int) Math.floor((lon + 180) / 360 * (1 << ZOOM));
    }

    static int tileY(double lat) {
        double r = Math.toRadians(lat);
        return (int) Math.floor((1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << ZOOM));
    }
}

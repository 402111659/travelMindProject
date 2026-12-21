package com.travelmind.place;

import com.travelmind.common.ApiException;
import com.travelmind.config.AppProperties;
import com.travelmind.geo.OsmPlace;
import com.travelmind.geo.OsmTagMapper;
import com.travelmind.geo.GeoPoint;
import com.travelmind.geo.OverpassClient;
import com.travelmind.geo.TilePlaceClient;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlaceService {

    private static final Logger log = LoggerFactory.getLogger(PlaceService.class);

    private final PlaceRepository places;
    private final PlaceAreaFetchRepository areaFetches;
    private final OverpassClient overpass;
    private final TilePlaceClient tiles;
    private final AppProperties props;
    private final PlaceSeeder seeder;
    /** Background refreshes run one at a time, so we never flood the public servers. */
    private final ExecutorService topUps = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("place-refresh").factory());
    private final Map<String, Instant> recentTopUps = new ConcurrentHashMap<>();

    public PlaceService(PlaceRepository places, PlaceAreaFetchRepository areaFetches, OverpassClient overpass,
                        TilePlaceClient tiles, AppProperties props, PlaceSeeder seeder) {
        this.tiles = tiles;
        this.places = places;
        this.areaFetches = areaFetches;
        this.overpass = overpass;
        this.props = props;
        this.seeder = seeder;
    }

    @PreDestroy
    void stop() {
        topUps.shutdownNow();
    }

    /**
     * Real places from OpenStreetMap around a point. Nobody ever waits on a public Overpass server:
     *
     * <ol>
     *   <li>Areas already known (the bundled Western Cape, or searched in the last few days) come straight
     *       from the database.</li>
     *   <li>Anywhere else, places are read live from OpenFreeMap's vector tiles, a fast CDN that serves the
     *       same map the user sees.</li>
     *   <li>Overpass, which adds websites and opening hours, runs in the background and updates the same
     *       rows. It is only asked directly if the tiles can't be reached at all.</li>
     * </ol>
     */
    public List<Place> fetchAround(double lat, double lon, Double radiusKm, Set<PlaceCategory> categories, int limit) {
        double km = radiusKm == null ? props.geo().searchRadiusKm() : Math.max(0.5, Math.min(30, radiusKm));
        int radiusM = (int) (km * 1000);
        Set<PlaceCategory> cats = categories.isEmpty() ? EnumSet.allOf(PlaceCategory.class) : EnumSet.copyOf(categories);
        GeoPoint centre = new GeoPoint(lat, lon);

        boolean covered = isCovered(centre, radiusM, cats);
        boolean seeded = seeder.regionAt(lat, lon) != null;
        if (covered || seeded) {
            List<Place> local = localPlaces(centre, radiusM, cats, limit);
            if (!covered) topUpLater(lat, lon, radiusM, cats, limit);
            // A seeded area with nothing stored nearby (open country) still gets a live look below.
            if (!local.isEmpty() || covered) return local;
        }
        try {
            List<OsmPlace> found = tiles.findPlaces(lat, lon, radiusM, cats);
            upsertAll(found);
            areaFetches.save(new PlaceAreaFetch(lat, lon, Math.min(radiusM, TilePlaceClient.MAX_RADIUS_M), key(cats), found.size()));
            topUpLater(lat, lon, radiusM, cats, limit);
            return localPlaces(centre, radiusM, cats, limit);
        } catch (RuntimeException tileError) {
            log.warn("Map tiles unavailable ({}), asking Overpass directly", tileError.getMessage());
        }
        try {
            fetchLive(lat, lon, radiusM, cats, limit);
            return localPlaces(centre, radiusM, cats, limit);
        } catch (ApiException e) {
            List<Place> local = localPlaces(centre, radiusM, cats, limit);
            if (local.isEmpty()) throw e;
            log.info("Overpass unavailable, answering from {} stored places", local.size());
            return local;
        }
    }

    private List<Place> fetchLive(double lat, double lon, int radiusM, Set<PlaceCategory> cats, int limit) {
        List<OsmPlace> found = overpass.findPlaces(lat, lon, radiusM, cats, limit);
        List<Place> saved = upsertAll(found);
        // Overpass searches are capped, so only claim the area we actually asked for.
        areaFetches.save(new PlaceAreaFetch(lat, lon, Math.min(radiusM, OverpassClient.MAX_LIVE_RADIUS_M), key(cats), saved.size()));
        return saved;
    }

    /** Background refresh for seeded cities. One at a time, and a failed area is left alone for a while. */
    private void topUpLater(double lat, double lon, int radiusM, Set<PlaceCategory> cats, int limit) {
        if (!props.geo().topUpEnabled()) return;
        // Snap to a ~5 km grid so nearby searches share one refresh.
        String area = Math.round(lat * 20) + ":" + Math.round(lon * 20) + ":" + key(cats);
        Instant blockedUntil = recentTopUps.get(area);
        if (blockedUntil != null && blockedUntil.isAfter(Instant.now())) return;
        recentTopUps.put(area, Instant.now().plus(Duration.ofMinutes(30)));
        topUps.execute(() -> {
            try {
                List<Place> saved = fetchLive(lat, lon, radiusM, cats, Math.max(limit, 300));
                log.info("Background refresh added or updated {} places near {}, {}", saved.size(), lat, lon);
            } catch (RuntimeException e) {
                log.info("Background refresh skipped, Overpass not available: {}", e.getMessage());
            }
        });
    }

    /** True when an earlier search, recent enough, covered this whole circle and all these categories. */
    private boolean isCovered(GeoPoint centre, int radiusM, Set<PlaceCategory> cats) {
        int days = props.geo().cacheDays();
        if (days == 0) return false;
        double margin = 0.3; // degrees, about 30 km: the largest radius we ever search
        Instant since = Instant.now().minus(Duration.ofDays(days));
        for (PlaceAreaFetch f : areaFetches.findNear(centre.lat() - margin, centre.lat() + margin,
                centre.lon() - margin, centre.lon() + margin, since)) {
            if (f.getPlaceCount() == 0) continue;
            double d = centre.distanceMetersTo(new GeoPoint(f.getLat(), f.getLon()));
            // Live searches never go wider than the Overpass cap, so a capped search counts as covering it.
            if (d + Math.min(radiusM, TilePlaceClient.MAX_RADIUS_M) <= f.getRadiusM() * 1.05 && Set.of(f.getCategories().split(",")).containsAll(
                    cats.stream().map(Enum::name).toList())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stored places in the circle, nearest first, mixed across categories so a city with hundreds of
     * restaurants still offers its beaches and museums.
     */
    private List<Place> localPlaces(GeoPoint centre, int radiusM, Set<PlaceCategory> cats, int limit) {
        double dLat = radiusM / 111_320.0;
        double dLon = radiusM / (111_320.0 * Math.max(0.05, Math.cos(Math.toRadians(centre.lat()))));
        Map<PlaceCategory, Deque<Place>> byCat = new EnumMap<>(PlaceCategory.class);
        places.findInBox(centre.lat() - dLat, centre.lat() + dLat, centre.lon() - dLon, centre.lon() + dLon, cats)
                .stream()
                .map(p -> Map.entry(p, centre.distanceMetersTo(new GeoPoint(p.getLat(), p.getLon()))))
                .filter(e -> e.getValue() <= radiusM)
                .sorted(Map.Entry.comparingByValue())
                .forEach(e -> byCat.computeIfAbsent(e.getKey().getCategory(), c -> new ArrayDeque<>()).add(e.getKey()));
        List<Place> out = new ArrayList<>();
        while (out.size() < limit && !byCat.isEmpty()) {
            Iterator<Deque<Place>> it = byCat.values().iterator();
            while (it.hasNext() && out.size() < limit) {
                Deque<Place> q = it.next();
                out.add(q.poll());
                if (q.isEmpty()) it.remove();
            }
        }
        out.sort(Comparator.comparingDouble(p -> centre.distanceMetersTo(new GeoPoint(p.getLat(), p.getLon()))));
        return out;
    }

    private static String key(Set<PlaceCategory> cats) {
        return cats.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
    }

    /**
     * Saves places from Overpass. A place that matches a bundled one (same name and category, within
     * 250 m) updates that row instead of adding a duplicate, so trips that use it keep working.
     */
    @Transactional
    public List<Place> upsertAll(List<OsmPlace> found) {
        if (found.isEmpty()) return List.of();
        Map<String, OsmPlace> unique = found.stream()
                .collect(Collectors.toMap(OsmPlace::providerId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<String, Place> existing = places.findByProviderAndProviderIdIn("osm", unique.keySet()).stream()
                .collect(Collectors.toMap(Place::getProviderId, Function.identity()));
        Map<String, List<Place>> seeded = seededNear(unique.values());
        List<Place> out = new ArrayList<>();
        for (OsmPlace src : unique.values()) {
            Place p = existing.get(src.providerId());
            if (p == null) p = takeSeedMatch(seeded, src);
            if (p == null) p = new Place();
            OsmTagMapper.apply(src, p);
            out.add(p);
        }
        return places.saveAll(out);
    }

    private Map<String, List<Place>> seededNear(Collection<OsmPlace> found) {
        double minLat = found.stream().mapToDouble(OsmPlace::lat).min().orElse(0) - 0.01;
        double maxLat = found.stream().mapToDouble(OsmPlace::lat).max().orElse(0) + 0.01;
        double minLon = found.stream().mapToDouble(OsmPlace::lon).min().orElse(0) - 0.01;
        double maxLon = found.stream().mapToDouble(OsmPlace::lon).max().orElse(0) + 0.01;
        Set<PlaceCategory> cats = found.stream().map(OsmPlace::category).collect(Collectors.toCollection(() -> EnumSet.noneOf(PlaceCategory.class)));
        return places.findInBox(minLat, maxLat, minLon, maxLon, cats).stream()
                .filter(p -> PlaceSeeder.PROVIDER.equals(p.getProvider()))
                .collect(Collectors.groupingBy(p -> normalise(p.getName()) + "|" + p.getCategory()));
    }

    private static Place takeSeedMatch(Map<String, List<Place>> seeded, OsmPlace src) {
        List<Place> candidates = seeded.get(normalise(src.name()) + "|" + src.category());
        if (candidates == null) return null;
        GeoPoint at = new GeoPoint(src.lat(), src.lon());
        for (Iterator<Place> it = candidates.iterator(); it.hasNext(); ) {
            Place p = it.next();
            if (at.distanceMetersTo(new GeoPoint(p.getLat(), p.getLon())) <= 250) {
                it.remove();
                return p;
            }
        }
        return null;
    }

    private static String normalise(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    @Transactional(readOnly = true)
    public Place get(long id) {
        return places.findById(id).orElseThrow(() -> ApiException.notFound("Place"));
    }
}

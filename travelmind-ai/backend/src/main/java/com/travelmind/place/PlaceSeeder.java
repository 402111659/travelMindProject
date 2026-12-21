package com.travelmind.place;

import com.travelmind.config.AppProperties;
import com.travelmind.geo.OsmPlace;
import com.travelmind.geo.OsmTagMapper;
import java.io.InputStream;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Loads the bundled places for the whole Western Cape into the database on first start. It is real
 * OpenStreetMap data with real OpenStreetMap ids, so live data fetched later updates the same rows.
 * Trips anywhere in the province can always be planned, even with every public map server down.
 */
@Component
public class PlaceSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlaceSeeder.class);
    /** Provider of the few hand-placed entries that have no OpenStreetMap id. */
    static final String PROVIDER = "seed";
    private static final List<String> FILES = List.of("seed/western-cape-places.json.gz");

    /** The area a bundled file covers. Searches centred inside it are answered from the database. */
    public record Region(String name, double[][] polygon) {
        public boolean contains(double lat, double lon) {
            boolean in = false;
            for (int i = 0, j = polygon.length - 1; i < polygon.length; j = i++) {
                double xi = polygon[i][0], yi = polygon[i][1], xj = polygon[j][0], yj = polygon[j][1];
                if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) in = !in;
            }
            return in;
        }
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final AppProperties props;
    private final List<Region> regions = new ArrayList<>();

    public PlaceSeeder(JdbcTemplate jdbc, TransactionTemplate tx, ObjectMapper json, AppProperties props) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.json = json;
        this.props = props;
    }

    /** The seeded region that contains this point, if any. */
    public Region regionAt(double lat, double lon) {
        synchronized (regions) {
            return regions.stream().filter(r -> r.contains(lat, lon)).findFirst().orElse(null);
        }
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!props.geo().seedEnabled()) return;
        for (String file : FILES) {
            try {
                load(file);
            } catch (Exception e) {
                log.warn("Could not load bundled places from {}: {}", file, e.getMessage());
            }
        }
    }

    void load(String file) throws Exception {
        JsonNode root;
        try (InputStream in = new GZIPInputStream(new ClassPathResource(file).getInputStream())) {
            root = json.readTree(in);
        }
        JsonNode a = root.path("area");
        List<double[]> poly = new ArrayList<>();
        for (JsonNode pt : a.path("polygon")) poly.add(new double[] {pt.path(0).asDouble(), pt.path(1).asDouble()});
        Region region = new Region(a.path("name").asString(), poly.toArray(double[][]::new));
        synchronized (regions) {
            regions.add(region);
        }

        Integer done = jdbc.queryForObject("select count(*) from place_seed_loads where name = ?", Integer.class, file);
        if (done != null && done > 0) {
            log.info("Bundled places for {} already loaded", region.name());
            return;
        }

        List<Object[]> rows = new ArrayList<>();
        Timestamp now = Timestamp.from(Instant.now());
        for (JsonNode p : root.path("places")) {
            Map<String, String> tags = new HashMap<>();
            p.path("tags").properties().forEach(e -> tags.put(e.getKey(), e.getValue().asString()));
            if (p.hasNonNull("description")) tags.put("description", p.path("description").asString());
            String id = p.path("id").asString();
            PlaceCategory cat = PlaceCategory.valueOf(p.path("category").asString());
            Place place = new Place();
            OsmTagMapper.apply(new OsmPlace(id, p.path("name").asString(), cat, p.path("lat").asDouble(), p.path("lon").asDouble(), tags), place);
            String provider = id.startsWith("seed/") ? PROVIDER : "osm";
            rows.add(new Object[] {provider, id, place.getName(), cat.name(), place.getLat(), place.getLon(), place.getAddress(),
                    place.getWebsite(), place.getPhone(), place.getOpeningHours(), place.getFee(), place.getCuisine(),
                    place.getWikidata(), place.getImageUrl(), place.getDescription(), place.isIndoor(), now});
        }

        tx.executeWithoutResult(s -> {
            // Skip places that are already stored (from an earlier live search), keep everything else.
            List<Object[]> fresh = new ArrayList<>();
            for (int i = 0; i < rows.size(); i += 500) {
                List<Object[]> chunk = rows.subList(i, Math.min(rows.size(), i + 500));
                String in = String.join(",", java.util.Collections.nCopies(chunk.size(), "?"));
                List<String> have = jdbc.queryForList("select provider_id from places where provider_id in (" + in + ")",
                        String.class, chunk.stream().map(r -> r[1]).toArray());
                java.util.Set<String> existing = new java.util.HashSet<>(have);
                chunk.stream().filter(r -> !existing.contains((String) r[1])).forEach(fresh::add);
            }
            jdbc.batchUpdate("""
                    insert into places (provider, provider_id, name, category, lat, lon, address, website, phone,
                                        opening_hours, fee, cuisine, wikidata, image_url, description, indoor, fetched_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", fresh);
            jdbc.update("insert into place_seed_loads (name, loaded_at) values (?, ?)", file, now);
            log.info("Loaded {} bundled places for {}", fresh.size(), region.name());
        });
    }
}

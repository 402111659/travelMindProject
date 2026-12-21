package com.travelmind.geo;

import com.travelmind.common.ApiException;
import com.travelmind.config.AppProperties;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/** Geocoding through Nominatim. Its policy allows at most one request per second, so results are cached. */
@Component
public class NominatimClient {

    private static final Logger log = LoggerFactory.getLogger(NominatimClient.class);

    private final RestClient http;
    private final AppProperties props;
    private final Object throttleLock = new Object();
    private long lastCall;

    public NominatimClient(RestClient externalRestClient, AppProperties props) {
        this.http = externalRestClient;
        this.props = props;
    }

    @Cacheable(cacheNames = "geocode", key = "#query.toLowerCase().trim()")
    public List<GeocodeResult> search(String query) {
        throttle();
        String uri = UriComponentsBuilder.fromUriString(props.geo().nominatimUrl() + "/search")
                .queryParam("q", query)
                .queryParam("format", "jsonv2")
                .queryParam("limit", 5)
                .queryParam("addressdetails", 1)
                .build().toUriString();
        try {
            JsonNode arr = http.get().uri(uri).retrieve().body(JsonNode.class);
            List<GeocodeResult> out = new ArrayList<>();
            if (arr != null) {
                for (JsonNode n : arr) {
                    String name = n.path("name").asString("");
                    String display = n.path("display_name").asString("");
                    out.add(new GeocodeResult(name.isBlank() ? display.split(",")[0] : name, display,
                            n.path("lat").asDouble(), n.path("lon").asDouble(),
                            n.path("address").path("country").asString(null)));
                }
            }
            return out;
        } catch (RestClientException e) {
            log.warn("Nominatim lookup failed: {}", e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The place search service is not responding. Please try again shortly.");
        }
    }

    private void throttle() {
        synchronized (throttleLock) {
            long wait = 1100 - (System.currentTimeMillis() - lastCall);
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            lastCall = System.currentTimeMillis();
        }
    }
}

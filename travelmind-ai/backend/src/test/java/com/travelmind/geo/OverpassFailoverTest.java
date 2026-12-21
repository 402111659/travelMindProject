package com.travelmind.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.travelmind.common.ApiException;
import com.travelmind.config.AppProperties;
import com.travelmind.place.PlaceCategory;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class OverpassFailoverTest {

    private static final String OK_BODY = """
            {"elements":[{"type":"node","id":1,"lat":-33.9,"lon":18.4,
              "tags":{"name":"Test Museum","tourism":"museum"}}]}""";

    private HttpServer server;
    private final AtomicInteger busyHits = new AtomicInteger();
    private final AtomicInteger goodHits = new AtomicInteger();
    private final AtomicInteger overloadedHits = new AtomicInteger();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/busy", ex -> {
            busyHits.incrementAndGet();
            ex.sendResponseHeaders(429, -1);
            ex.close();
        });
        server.createContext("/overloaded", ex -> {
            overloadedHits.incrementAndGet();
            ex.sendResponseHeaders(504, -1);
            ex.close();
        });
        server.createContext("/good", ex -> {
            goodHits.incrementAndGet();
            byte[] b = OK_BODY.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private OverpassClient client(String primary, String... mirrors) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        AppProperties props = new AppProperties(null, null, null, null, "test", null,
                new AppProperties.Geo(null, base + primary, List.of(mirrors).stream().map(m -> base + m).toList(),
                        null, null, null, null, 12, 14, false, false, null));
        return new OverpassClient(RestClient.create(), props);
    }

    @Test
    void movesOnToTheMirrorWhenTheMainServerIsBusy() {
        OverpassClient c = client("/busy", "/good");
        List<OsmPlace> found = c.findPlaces(-33.9, 18.4, 1000, Set.of(PlaceCategory.CULTURE), 10);
        assertThat(found).extracting(OsmPlace::name).containsExactly("Test Museum");
        assertThat(busyHits.get()).isEqualTo(2); // one retry, then the mirror

        // The next search starts with the server that worked.
        c.findPlaces(-33.9, 18.4, 1000, Set.of(PlaceCategory.CULTURE), 10);
        assertThat(busyHits.get()).isEqualTo(2);
        assertThat(goodHits.get()).isEqualTo(2);
    }

    @Test
    void doesNotRetryAnOverloadedServer() {
        OverpassClient c = client("/overloaded", "/good");
        assertThat(c.findPlaces(-33.9, 18.4, 1000, Set.of(PlaceCategory.CULTURE), 10)).hasSize(1);
        assertThat(overloadedHits.get()).isEqualTo(1);
    }

    @Test
    void reportsBusyOnlyWhenEveryServerFails() {
        OverpassClient c = client("/busy", "/busy");
        assertThatThrownBy(() -> c.findPlaces(-33.9, 18.4, 1000, Set.of(PlaceCategory.CULTURE), 10))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("busy");
    }
}

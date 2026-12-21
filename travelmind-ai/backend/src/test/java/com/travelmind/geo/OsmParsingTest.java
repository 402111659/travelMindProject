package com.travelmind.geo;

import static org.assertj.core.api.Assertions.assertThat;

import com.travelmind.place.Place;
import com.travelmind.place.PlaceCategory;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OsmParsingTest {

    @Test
    void parsesNodesAndWaysAndSkipsUnnamedOrUnwanted() {
        String json = """
                {"elements":[
                  {"type":"node","id":1,"lat":-33.9,"lon":18.4,"tags":{"name":"Iziko Museum","tourism":"museum"}},
                  {"type":"way","id":2,"center":{"lat":-33.95,"lon":18.37},"tags":{"name":"Camps Bay","natural":"beach","fee":"no"}},
                  {"type":"node","id":3,"lat":-33.9,"lon":18.4,"tags":{"tourism":"museum"}},
                  {"type":"node","id":4,"lat":-33.9,"lon":18.4,"tags":{"name":"Shop","shop":"bakery"}}
                ]}""";
        List<OsmPlace> out = OverpassClient.parse(JsonMapper.builder().build().readTree(json),
                EnumSet.of(PlaceCategory.CULTURE, PlaceCategory.BEACH));
        assertThat(out).extracting(OsmPlace::providerId).containsExactly("node/1", "way/2");
        assertThat(out.get(1).lat()).isEqualTo(-33.95);
    }

    @Test
    void mapsTagsToPlaceFields() {
        OsmPlace src = new OsmPlace("node/9", "Zeitz MOCAA", PlaceCategory.CULTURE, -33.9, 18.42,
                Map.of("tourism", "museum", "wikimedia_commons", "File:Zeitz MOCAA.jpg", "addr:street", "Silo Square",
                        "addr:housenumber", "1", "website", "https://zeitzmocaa.museum"));
        Place p = new Place();
        OsmTagMapper.apply(src, p);
        assertThat(p.getImageUrl()).startsWith("https://commons.wikimedia.org/wiki/Special:FilePath/Zeitz%20MOCAA.jpg");
        assertThat(p.getAddress()).isEqualTo("1 Silo Square");
        assertThat(p.isIndoor()).isTrue();
    }

    @Test
    void overpassQueryContainsEachCategoryFilter() {
        String q = OverpassClient.buildQuery(-33.9, 18.4, 5000, EnumSet.of(PlaceCategory.BEACH), 100);
        assertThat(q).contains("natural\"=\"beach").contains("[bbox:-33.94492,18.34589,-33.85508,18.45411]").doesNotContain("around").endsWith("out center tags qt 100;");
    }

    @Test
    void routingFallbackEstimatesLegs() {
        RouteResult r = RoutingClient.estimate(List.of(new GeoPoint(0, 0), new GeoPoint(0, 0.01), new GeoPoint(0, 0.02)), "driving");
        assertThat(r.legs()).hasSize(2);
        assertThat(r.source()).isEqualTo("estimate");
        assertThat(r.distanceMeters()).isGreaterThan(2000);
    }
}

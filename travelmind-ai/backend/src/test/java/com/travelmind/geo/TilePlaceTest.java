package com.travelmind.geo;

import static org.assertj.core.api.Assertions.assertThat;

import com.travelmind.place.PlaceCategory;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Reads places from a real OpenFreeMap tile (Gansbaai, zoom 14). */
class TilePlaceTest {

    private static byte[] tile() throws Exception {
        try (InputStream in = TilePlaceTest.class.getResourceAsStream("/tiles/14_9072_9871.pbf")) {
            return Objects.requireNonNull(in).readAllBytes();
        }
    }

    @Test
    void readsPointsWithTheirOpenStreetMapIds() throws Exception {
        List<MvtReader.Feature> points = MvtReader.points(tile(), Set.of("poi"));
        assertThat(points).hasSizeGreaterThan(20);

        List<OsmPlace> places = points.stream().map(f -> TilePlaceClient.toPlace(f, 9072, 9871)).filter(Objects::nonNull).toList();
        OsmPlace kitchen = places.stream().filter(p -> p.name().equals("Rosemary's Country Kitchen")).findFirst().orElseThrow();
        assertThat(kitchen.providerId()).isEqualTo("node/912134470");
        assertThat(kitchen.category()).isEqualTo(PlaceCategory.RESTAURANT);
        assertThat(kitchen.lat()).isCloseTo(-34.5797, org.assertj.core.data.Offset.offset(0.001));
        assertThat(kitchen.lon()).isCloseTo(19.3519, org.assertj.core.data.Offset.offset(0.001));

        // Schools, clinics and shops are not travel stops.
        assertThat(places).extracting(OsmPlace::name).doesNotContain("Gansbaai Clinic", "Laerskool Gansbaai");
        assertThat(places).extracting(OsmPlace::category).contains(PlaceCategory.ACCOMMODATION, PlaceCategory.NIGHTLIFE);
    }

    @Test
    void tileNumbersMatchTheMap() {
        assertThat(TilePlaceClient.tileX(19.3519)).isEqualTo(9072);
        assertThat(TilePlaceClient.tileY(-34.5797)).isEqualTo(9871);
    }
}

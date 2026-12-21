package com.travelmind.place;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.travelmind.common.ApiException;
import com.travelmind.geo.OsmPlace;
import com.travelmind.geo.OverpassClient;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** The bundled Western Cape places make planning work with every public map server down. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:seedtest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "travelmind.geo.seed-places=true",
        "travelmind.geo.live-top-up=false"})
@ActiveProfiles("test")
class PlaceSeedingTest {

    @Autowired PlaceService placeService;
    @Autowired PlaceRepository places;
    @MockitoBean OverpassClient overpass;
    @MockitoBean com.travelmind.geo.TilePlaceClient tiles;

    @Test
    void capeTownIsPlannedFromBundledDataWithoutCallingOverpass() {
        when(overpass.findPlaces(anyDouble(), anyDouble(), anyInt(), any(), anyInt()))
                .thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "busy"));

        List<Place> found = placeService.fetchAround(-33.92, 18.42, null, Set.of(), 400);

        assertThat(found).hasSizeGreaterThan(300);
        // Categories are mixed, so restaurants don't crowd out everything else.
        assertThat(found).extracting(Place::getCategory).contains(PlaceCategory.CULTURE, PlaceCategory.NATURE,
                PlaceCategory.BEACH, PlaceCategory.ATTRACTION, PlaceCategory.ADVENTURE, PlaceCategory.ACCOMMODATION);
        assertThat(found).extracting(Place::getName).contains("Two Oceans Aquarium", "Castle of Good Hope", "Camps Bay Beach");
        verify(overpass, never()).findPlaces(anyDouble(), anyDouble(), anyInt(), any(), anyInt());
        verify(tiles, never()).findPlaces(anyDouble(), anyDouble(), anyInt(), any());
    }

    @Test
    void smallTownsAcrossTheProvinceAreCovered() {
        // Gansbaai and Franschhoek, far from Cape Town
        assertThat(placeService.fetchAround(-34.582, 19.351, 5.0, Set.of(), 100)).extracting(Place::getCategory)
                .contains(PlaceCategory.RESTAURANT, PlaceCategory.ACCOMMODATION, PlaceCategory.ATTRACTION);
        assertThat(placeService.fetchAround(-33.912, 19.121, 5.0, Set.of(PlaceCategory.ATTRACTION), 100)).hasSizeGreaterThan(10);
        verify(tiles, never()).findPlaces(anyDouble(), anyDouble(), anyInt(), any());
    }

    @Test
    void liveDataUpdatesTheBundledPlaceInsteadOfDuplicatingIt() {
        Place seeded = places.findInBox(-33.91, -33.90, 18.41, 18.42, EnumSet.of(PlaceCategory.ADVENTURE)).stream()
                .filter(p -> p.getName().equals("Two Oceans Aquarium")).findFirst().orElseThrow();
        assertThat(seeded.getProviderId()).isEqualTo("way/36852807"); // a real OpenStreetMap id

        List<Place> saved = placeService.upsertAll(List.of(new OsmPlace("way/36852807", "Two Oceans Aquarium",
                PlaceCategory.ADVENTURE, -33.9081, 18.4176, Map.of("tourism", "aquarium", "website", "https://www.aquarium.co.za"))));

        assertThat(saved).singleElement().satisfies(p -> {
            assertThat(p.getId()).isEqualTo(seeded.getId());
            assertThat(p.getProvider()).isEqualTo("osm");
            assertThat(p.getWebsite()).isEqualTo("https://www.aquarium.co.za");
        });
    }
}

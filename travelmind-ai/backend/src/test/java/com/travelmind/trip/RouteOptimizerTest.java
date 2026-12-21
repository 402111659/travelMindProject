package com.travelmind.trip;

import static org.assertj.core.api.Assertions.assertThat;

import com.travelmind.geo.GeoPoint;
import java.util.List;
import org.junit.jupiter.api.Test;

class RouteOptimizerTest {

    @Test
    void visitsPointsOnALineInOrder() {
        List<GeoPoint> pts = List.of(new GeoPoint(0, 0.03), new GeoPoint(0, 0.01), new GeoPoint(0, 0.04), new GeoPoint(0, 0.02));
        List<Integer> order = RouteOptimizer.order(new GeoPoint(0, 0), pts);
        assertThat(order).containsExactly(1, 3, 0, 2);
    }

    @Test
    void neverMakesTheRouteLonger() {
        List<GeoPoint> pts = List.of(new GeoPoint(-33.90, 18.42), new GeoPoint(-34.19, 18.45), new GeoPoint(-33.93, 18.41),
                new GeoPoint(-33.98, 18.43), new GeoPoint(-33.95, 18.37), new GeoPoint(-34.10, 18.47));
        List<Integer> given = List.of(0, 1, 2, 3, 4, 5);
        List<Integer> optimised = RouteOptimizer.order(null, pts);
        assertThat(optimised).containsExactlyInAnyOrder(0, 1, 2, 3, 4, 5);
        assertThat(RouteOptimizer.pathLength(null, pts, optimised)).isLessThanOrEqualTo(RouteOptimizer.pathLength(null, pts, given));
    }

    @Test
    void handlesEmptyInput() {
        assertThat(RouteOptimizer.order(null, List.of())).isEmpty();
    }
}

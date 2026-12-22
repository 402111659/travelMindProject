package com.travelmind.geo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class DirectionsTest {

    private static final String OSRM_ROUTE = """
        {"distance": 1200, "duration": 180,
         "geometry": {"type": "LineString", "coordinates": [[18.42, -33.92], [18.425, -33.925], [18.43, -33.93]]},
         "legs": [{"steps": [
           {"name": "Long Street", "distance": 400, "duration": 60,
            "maneuver": {"type": "depart", "location": [18.42, -33.92]}},
           {"name": "Wale Street", "distance": 500, "duration": 80,
            "maneuver": {"type": "turn", "modifier": "left", "location": [18.425, -33.925]}},
           {"name": "", "ref": "M3", "distance": 300, "duration": 40,
            "maneuver": {"type": "roundabout", "modifier": "right", "exit": 2, "location": [18.428, -33.928]}},
           {"name": "", "distance": 0, "duration": 0,
            "maneuver": {"type": "arrive", "modifier": "right", "location": [18.43, -33.93]}}
         ]}]}
        """;

    @Test
    void readsOsrmStepsIntoPlainInstructions() {
        JsonNode node = JsonMapper.builder().build().readTree(OSRM_ROUTE);
        Directions d = RoutingClient.parseDirections(node);
        assertThat(d.source()).isEqualTo("osrm");
        assertThat(d.geometry()).hasSize(3);
        assertThat(d.steps()).extracting(Directions.Step::instruction).containsExactly(
                "Head off on Long Street",
                "Turn left onto Wale Street",
                "At the roundabout, take exit 2 onto M3",
                "You have arrived, it's on your right");
        assertThat(d.steps().get(1).location()).containsExactly(18.425, -33.925);
    }

    @Test
    void instructionWording() {
        assertThat(RoutingClient.instruction("turn", "slight right", "Main Road", 0)).isEqualTo("Turn slightly right onto Main Road");
        assertThat(RoutingClient.instruction("continue", "uturn", "", 0)).isEqualTo("Make a U-turn");
        assertThat(RoutingClient.instruction("new name", "straight", "N2", 0)).isEqualTo("Continue onto N2");
        assertThat(RoutingClient.instruction("fork", "slight left", "", 0)).isEqualTo("Keep left at the fork");
        assertThat(RoutingClient.instruction("end of road", "right", "Beach Road", 0)).isEqualTo("At the end of the road, turn right onto Beach Road");
    }

    @Test
    void straightLineFallbackPointsTheWay() {
        Directions d = RoutingClient.straightLine(new GeoPoint(-33.92, 18.42), new GeoPoint(-33.90, 18.42), "walking");
        assertThat(d.source()).isEqualTo("estimate");
        assertThat(d.steps()).hasSize(2);
        assertThat(d.steps().get(0).instruction()).isEqualTo("Head north towards your next stop");
        assertThat(d.distanceMeters()).isGreaterThan(2000);
    }
}

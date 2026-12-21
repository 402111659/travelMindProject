package com.travelmind;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.travelmind.geo.GeoPoint;
import com.travelmind.geo.OsmPlace;
import com.travelmind.geo.OverpassClient;
import com.travelmind.geo.RouteResult;
import com.travelmind.geo.RoutingClient;
import com.travelmind.place.PlaceCategory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean OverpassClient overpass;
    @MockitoBean RoutingClient routing;
    @MockitoBean com.travelmind.geo.TilePlaceClient tiles;
    @Autowired com.travelmind.place.PlaceService placeService;

    static int counter = 0;

    @BeforeEach
    void stubs() {
        List<OsmPlace> places = List.of(
                osm("node/1", "City Museum", PlaceCategory.CULTURE, -33.925, 18.42, Map.of("tourism", "museum")),
                osm("node/2", "Old Fort", PlaceCategory.CULTURE, -33.926, 18.427, Map.of("historic", "castle")),
                osm("way/3", "Big Park", PlaceCategory.NATURE, -33.93, 18.41, Map.of("leisure", "park", "fee", "no")),
                osm("way/4", "Sunny Beach", PlaceCategory.BEACH, -33.95, 18.38, Map.of("natural", "beach")),
                osm("node/5", "Lookout", PlaceCategory.ATTRACTION, -33.91, 18.40, Map.of("tourism", "viewpoint")),
                osm("node/6", "Aquarium", PlaceCategory.ADVENTURE, -33.908, 18.417, Map.of("tourism", "aquarium")),
                osm("node/10", "Corner Cafe", PlaceCategory.RESTAURANT, -33.927, 18.418, Map.of("amenity", "cafe")),
                osm("node/11", "Fish Grill", PlaceCategory.RESTAURANT, -33.94, 18.39, Map.of("amenity", "restaurant")),
                osm("node/12", "Pizza Place", PlaceCategory.RESTAURANT, -33.92, 18.41, Map.of("amenity", "restaurant")),
                osm("node/13", "Noodle Bar", PlaceCategory.RESTAURANT, -33.915, 18.405, Map.of("amenity", "restaurant")),
                osm("node/20", "Harbour Hotel", PlaceCategory.ACCOMMODATION, -33.92, 18.42, Map.of("tourism", "hotel")));
        when(tiles.findPlaces(anyDouble(), anyDouble(), anyInt(), any()))
                .thenThrow(new com.travelmind.common.ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "no tiles"));
        when(overpass.findPlaces(anyDouble(), anyDouble(), anyInt(), any(), anyInt())).thenReturn(places);
        when(routing.route(any(), anyString())).thenAnswer(inv -> {
            List<GeoPoint> pts = inv.getArgument(0);
            List<RouteResult.Leg> legs = new ArrayList<>();
            for (int i = 1; i < pts.size(); i++) legs.add(new RouteResult.Leg(1000, 300));
            return new RouteResult(1000.0 * legs.size(), 300.0 * legs.size(),
                    pts.stream().map(p -> new double[] {p.lon(), p.lat()}).toList(), legs, "osrm");
        });
    }

    private static OsmPlace osm(String id, String name, PlaceCategory c, double lat, double lon, Map<String, String> tags) {
        return new OsmPlace(id, name, c, lat, lon, tags);
    }

    private String register(String name) throws Exception {
        String email = name.toLowerCase() + (counter++) + "@test.dev";
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"email\":\"" + email + "\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("token").asString();
    }

    private JsonNode call(org.springframework.test.web.servlet.RequestBuilder req) throws Exception {
        return json.readTree(mvc.perform(req).andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString());
    }

    private long createTrip(String token, String budget) throws Exception {
        JsonNode trip = call(post("/api/trips").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"destination":"Cape Town","lat":-33.92,"lon":18.42,"durationDays":2,"totalBudget":%s,
                         "currency":"ZAR","interests":["culture","nature"],"groupSize":2,"transport":"WALKING"}
                        """.formatted(budget)));
        return trip.path("id").asLong();
    }

    @Test
    void placeSearchesAreServedFromTheDatabaseAndSurviveBusyServers() {
        java.util.Set<PlaceCategory> cats = java.util.Set.of(PlaceCategory.CULTURE);
        when(overpass.findPlaces(org.mockito.ArgumentMatchers.eq(10.0), anyDouble(), anyInt(), any(), anyInt()))
                .thenReturn(List.of(osm("node/900", "Far Museum", PlaceCategory.CULTURE, 10.001, 10.001, Map.of("tourism", "museum"))));

        assertThat(placeService.fetchAround(10.0, 10.0, 5.0, cats, 50)).extracting("name").containsExactly("Far Museum");
        // A smaller search inside the same area does not call Overpass again.
        assertThat(placeService.fetchAround(10.0005, 10.0, 2.0, cats, 50)).extracting("name").containsExactly("Far Museum");
        org.mockito.Mockito.verify(overpass, org.mockito.Mockito.times(1))
                .findPlaces(anyDouble(), anyDouble(), anyInt(), any(), anyInt());

        // A wider search needs Overpass; when every server is busy we still answer with what we have.
        when(overpass.findPlaces(anyDouble(), anyDouble(), anyInt(), any(), anyInt()))
                .thenThrow(new com.travelmind.common.ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "busy"));
        assertThat(placeService.fetchAround(10.0, 10.0, 9.0, cats, 50)).extracting("name").containsExactly("Far Museum");
    }

    @Test
    void protectedEndpointsNeedAToken() throws Exception {
        mvc.perform(get("/api/trips")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void loginRejectsWrongPassword() throws Exception {
        register("Carol");
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"carol" + (counter - 1) + "@test.dev\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registrationValidatesInput() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"email\":\"not-an-email\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.email").exists())
                .andExpect(jsonPath("$.fields.password").exists());
    }

    @Test
    void profileAndPictureUpload() throws Exception {
        String token = register("Dana");
        JsonNode me = call(put("/api/me").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Dana K\",\"bio\":\"Hiker\",\"homeCity\":\"Durban\",\"preferredCurrency\":\"ZAR\",\"favouriteInterests\":[\"nature\"]}"));
        assertThat(me.path("bio").asString()).isEqualTo("Hiker");

        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
        JsonNode withAvatar = call(multipart("/api/me/avatar").file(new MockMultipartFile("file", "me.png", "image/png", png))
                .header("Authorization", "Bearer " + token));
        String url = withAvatar.path("avatarUrl").asString();
        assertThat(url).startsWith("/api/users/");
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType("image/png"));

        mvc.perform(multipart("/api/me/avatar").file(new MockMultipartFile("file", "evil.png", "image/png", "<svg/>".getBytes()))
                .header("Authorization", "Bearer " + token)).andExpect(status().isBadRequest());
    }

    @Test
    void generateEditAndShareATrip() throws Exception {
        String token = register("Eve");
        String auth = "Bearer " + token;
        long tripId = createTrip(token, "20000");

        JsonNode result = call(post("/api/trips/" + tripId + "/generate").header("Authorization", auth));
        JsonNode trip = result.path("trip");
        assertThat(trip.path("status").asString()).isEqualTo("PLANNED");
        assertThat(trip.path("days").size()).isEqualTo(2);
        JsonNode day1 = trip.path("days").path(0);
        assertThat(day1.path("stops").size()).isGreaterThan(1);
        assertThat(day1.path("route").path("source").asString()).isEqualTo("osrm");
        double plannedBefore = trip.path("budget").path("planned").asDouble();

        // Reorder: reverse day 1.
        List<Long> ids = new ArrayList<>();
        day1.path("stops").forEach(s -> ids.add(0, s.path("id").asLong()));
        JsonNode reordered = call(put("/api/trips/" + tripId + "/days/" + day1.path("id").asLong() + "/order")
                .header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"stopIds\":" + ids + "}"));
        assertThat(reordered.path("days").path(0).path("stops").path(0).path("id").asLong()).isEqualTo(ids.get(0));

        // Remove a paid stop: the backend total goes down.
        long paidStop = -1;
        for (JsonNode d : reordered.path("days")) for (JsonNode s : d.path("stops"))
            if (s.path("cost").path("amountPerPerson").asDouble() > 0) paidStop = s.path("id").asLong();
        assertThat(paidStop).isPositive();
        JsonNode removed = call(delete("/api/trips/" + tripId + "/stops/" + paidStop).header("Authorization", auth));
        assertThat(removed.path("budget").path("planned").asDouble()).isLessThan(plannedBefore);

        // A user-entered price is kept and labelled as the user's.
        long anyStop = removed.path("days").path(0).path("stops").path(0).path("id").asLong();
        JsonNode priced = call(patch("/api/trips/" + tripId + "/stops/" + anyStop).header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"userCostPerPerson\":99}"));
        assertThat(priced.path("days").path(0).path("stops").path(0).path("cost").path("source").asString()).isEqualTo("USER");

        call(post("/api/trips/" + tripId + "/optimise").header("Authorization", auth));

        // Another user can't see the trip.
        String other = register("Mallory");
        mvc.perform(get("/api/trips/" + tripId).header("Authorization", "Bearer " + other)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/trips/" + tripId).header("Authorization", "Bearer " + other)).andExpect(status().isNotFound());

        // Share link works without signing in and hides the trip id.
        JsonNode share = call(post("/api/trips/" + tripId + "/share").header("Authorization", auth));
        JsonNode shared = call(get("/api/shared/" + share.path("token").asString()));
        assertThat(shared.path("title").asString()).isNotBlank();
        assertThat(shared.path("id").isNull()).isTrue();
        mvc.perform(delete("/api/trips/" + tripId + "/share").header("Authorization", auth)).andExpect(status().isNoContent());
        mvc.perform(get("/api/shared/" + share.path("token").asString())).andExpect(status().isNotFound());
    }

    @Test
    void tightBudgetIsFittedWithCheaperStops() throws Exception {
        String token = register("Finn");
        long tripId = createTrip(token, "1500");
        JsonNode trip = call(post("/api/trips/" + tripId + "/generate").header("Authorization", "Bearer " + token)).path("trip");
        assertThat(trip.path("budget").path("overBudget").asBoolean()).isFalse();
    }

    @Test
    void assistantSuggestsActionsWithoutAnAiKey() throws Exception {
        String token = register("Gus");
        long tripId = createTrip(token, "20000");
        call(post("/api/trips/" + tripId + "/generate").header("Authorization", "Bearer " + token));
        JsonNode reply = call(post("/api/assistant/chat").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\":" + tripId + ",\"message\":\"Can you optimise the route?\"}"));
        assertThat(reply.path("actions").path(0).path("type").asString()).isEqualTo("OPTIMISE");
    }

    @Test
    void adminEndpointsNeedTheAdminRole() throws Exception {
        String user = register("Hana");
        mvc.perform(get("/api/admin/stats").header("Authorization", "Bearer " + user)).andExpect(status().isForbidden());

        String admin = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Root\",\"email\":\"admin@test.dev\",\"password\":\"password123\"}"))
                .andReturn().getResponse().getContentAsString();
        String adminToken = json.readTree(admin).path("token").asString();
        mvc.perform(get("/api/admin/stats").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.users").isNumber());
    }
}

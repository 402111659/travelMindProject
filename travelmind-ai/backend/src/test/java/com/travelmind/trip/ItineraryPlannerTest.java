package com.travelmind.trip;

import static com.travelmind.TestPlaces.place;
import static org.assertj.core.api.Assertions.assertThat;

import com.travelmind.geo.GeoPoint;
import com.travelmind.place.Place;
import com.travelmind.place.PlaceCategory;
import com.travelmind.trip.ItineraryPlanner.*;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ItineraryPlannerTest {

    final List<Place> candidates = List.of(
            place(1, "Museum A", PlaceCategory.CULTURE, -33.92, 18.42),
            place(2, "Museum B", PlaceCategory.CULTURE, -33.93, 18.41),
            place(3, "Park", PlaceCategory.NATURE, -33.98, 18.43),
            place(4, "Beach", PlaceCategory.BEACH, -33.95, 18.37),
            place(5, "Viewpoint", PlaceCategory.ATTRACTION, -33.91, 18.40),
            place(6, "Garden", PlaceCategory.NATURE, -33.99, 18.44),
            place(10, "Cafe", PlaceCategory.RESTAURANT, -33.925, 18.415),
            place(11, "Grill", PlaceCategory.RESTAURANT, -33.96, 18.38),
            place(12, "Bistro", PlaceCategory.RESTAURANT, -33.985, 18.435),
            place(20, "Hotel", PlaceCategory.ACCOMMODATION, -33.92, 18.42));
    final GeoPoint center = new GeoPoint(-33.93, 18.42);

    @Test
    void heuristicFillsEveryDayWithoutRepeats() {
        List<DayPlan> plan = ItineraryPlanner.heuristic(candidates, EnumSet.of(PlaceCategory.CULTURE, PlaceCategory.NATURE),
                2, Pace.BALANCED, false, center, Set.of());
        assertThat(plan).hasSize(2);
        List<Long> ids = plan.stream().flatMap(d -> d.stops().stream()).map(s -> s.place().getId()).toList();
        assertThat(ids).doesNotHaveDuplicates();
        assertThat(ids).doesNotContain(20L);
        plan.forEach(d -> assertThat(d.stops()).anyMatch(s -> s.place().getCategory() == PlaceCategory.RESTAURANT));
    }

    @Test
    void aiProposalCannotAddUnknownOrRepeatedPlaces() {
        Proposal proposal = new Proposal("summary", List.of(
                new ProposedDay("Day one", List.of(new ProposedStop(1, "great", 90), new ProposedStop(999, "invented", 60),
                        new ProposedStop(1, "again", 60), new ProposedStop(20, "hotel", 60))),
                new ProposedDay("Day two", List.of())));
        List<DayPlan> plan = ItineraryPlanner.fromProposal(proposal, candidates, EnumSet.of(PlaceCategory.CULTURE), 2,
                Pace.BALANCED, false, center);
        assertThat(plan).hasSize(2);
        assertThat(plan.get(0).stops()).extracting(s -> s.place().getId()).containsExactly(1L);
        assertThat(plan.get(0).theme()).isEqualTo("Day one");
        // The empty second day is filled by the built-in planner, without reusing day one's place.
        assertThat(plan.get(1).stops()).isNotEmpty().noneMatch(s -> s.place().getId() == 1L);
    }

    @Test
    void proposalWithNoValidPlacesIsRejected() {
        Proposal proposal = new Proposal("x", List.of(new ProposedDay("d", List.of(new ProposedStop(42, "no", 60)))));
        assertThat(ItineraryPlanner.fromProposal(proposal, candidates, Set.of(), 1, Pace.BALANCED, false, center)).isNull();
    }

    @Test
    void visitMinutesAreClamped() {
        Proposal proposal = new Proposal("x", List.of(new ProposedDay("d", List.of(new ProposedStop(3, "r", 5000)))));
        List<DayPlan> plan = ItineraryPlanner.fromProposal(proposal, candidates, Set.of(), 1, Pace.BALANCED, false, center);
        assertThat(plan.get(0).stops().get(0).visitMinutes()).isEqualTo(480);
    }
}

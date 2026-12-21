package com.travelmind.trip;

import com.travelmind.budget.BudgetCalculator;
import com.travelmind.budget.CostEstimate;
import com.travelmind.budget.CostEstimator;
import com.travelmind.budget.CostSource;
import com.travelmind.place.PlaceDto;
import com.travelmind.trip.TripDtos.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Component
public class TripMapper {

    static final LocalTime DAY_START = LocalTime.of(9, 0);
    static final LocalTime LUNCH = LocalTime.of(12, 0);
    static final LocalTime DINNER = LocalTime.of(18, 0);

    private final BudgetCalculator budget;
    private final CostEstimator costs;
    private final ObjectMapper json;

    public TripMapper(BudgetCalculator budget, CostEstimator costs, ObjectMapper json) {
        this.budget = budget;
        this.costs = costs;
        this.json = json;
    }

    public TripDto toDto(Trip t, boolean includeOwner) {
        List<DayDto> days = new ArrayList<>();
        for (ItineraryDay d : t.getDays()) {
            days.add(toDayDto(t, d));
        }
        double[] center = t.getDestLat() == null ? null : new double[] {t.getDestLon(), t.getDestLat()};
        PlaceDto stay = t.getAccommodation() == null ? null
                : PlaceDto.of(t.getAccommodation(), costs.estimate(t.getAccommodation(), t.getTravelStyle(), t.getCurrency()), null);
        return new TripDto(t.getId(), t.getTitle(), t.getDestination(), center, t.getStartDate(), endDate(t),
                t.getDurationDays(), t.getTotalBudget(), t.getCurrency(), t.getStatus().name(), t.interestList(),
                t.getTravelStyle().name(), t.getTransport().name(), t.getPace().name(), t.getGroupSize(),
                t.isIncludeAccommodation(), stay, t.getAiSummary(), t.getGeneratedBy(), days, budget.summarize(t),
                includeOwner ? t.getUser().getName() : null, t.getUpdatedAt());
    }

    public TripSummaryDto toSummary(Trip t) {
        int stops = t.getDays().stream().mapToInt(d -> d.getStops().size()).sum();
        String cover = t.getDays().stream().flatMap(d -> d.getStops().stream())
                .map(s -> s.getPlace().getImageUrl()).filter(u -> u != null).findFirst().orElse(null);
        boolean upcoming = t.getStartDate() != null && !t.getStartDate().isBefore(LocalDate.now());
        return new TripSummaryDto(t.getId(), t.getTitle(), t.getDestination(), t.getStartDate(), endDate(t),
                t.getDurationDays(), t.getTotalBudget(), t.getCurrency(), t.getStatus().name(), stops, cover,
                t.getCreatedAt(), upcoming);
    }

    private DayDto toDayDto(Trip t, ItineraryDay d) {
        RouteDto route = null;
        if (d.getRouteDistanceM() != null) {
            List<double[]> geometry = d.getRouteGeometry() == null ? List.of()
                    : json.readValue(d.getRouteGeometry(), new TypeReference<List<double[]>>() {});
            route = new RouteDto(round1(d.getRouteDistanceM() / 1000.0), Math.round(d.getRouteDurationS() / 60.0),
                    geometry, d.getRouteSource());
        }
        List<StopDto> stops = new ArrayList<>();
        LocalTime clock = DAY_START;
        BigDecimal group = BigDecimal.valueOf(t.getGroupSize());
        List<ItineraryStop> dayStops = d.getStops();
        for (int i = 0; i < dayStops.size(); i++) {
            ItineraryStop s = dayStops.get(i);
            LegDto leg = null;
            if (s.getDurationSFromPrev() != null) {
                leg = new LegDto(round1(s.getDistanceMFromPrev() / 1000.0), Math.round(s.getDurationSFromPrev() / 60.0));
                clock = clock.plusMinutes(Math.round(s.getDurationSFromPrev() / 60.0));
            }
            if (s.getPlace().getCategory().isFood() && i > 0) {
                // Meals wait for a sensible time: dinner if it ends the day, otherwise lunch.
                LocalTime mealTime = i == dayStops.size() - 1 && dayStops.size() > 2 ? DINNER : LUNCH;
                if (clock.isBefore(mealTime)) clock = mealTime;
            }
            LocalTime arrival = clock;
            clock = clock.plusMinutes(s.getVisitMinutes());
            CostEstimate est = new CostEstimate(s.getEstimatedCost(), t.getCurrency(), s.getCostSource(), label(s.getCostSource()));
            CostDto cost = new CostDto(s.getEstimatedCost(), s.getEstimatedCost() == null ? null : s.getEstimatedCost().multiply(group),
                    t.getCurrency(), s.getCostSource().name(), label(s.getCostSource()));
            stops.add(new StopDto(s.getId(), s.getPosition(), PlaceDto.of(s.getPlace(), est, null), cost, s.getVisitMinutes(),
                    s.getReason(), s.getNotes(), leg, arrival.toString(), clock.toString()));
        }
        return new DayDto(d.getId(), d.getDayNumber(), d.getDate(), d.getTheme(), d.getNotes(), route, stops);
    }

    static String label(CostSource s) {
        return switch (s) {
            case FREE -> "Free entry";
            case LISTED -> "Listed price on OpenStreetMap";
            case ESTIMATE -> "Typical price (estimate)";
            case USER -> "Your price";
        };
    }

    static LocalDate endDate(Trip t) {
        return t.getStartDate() == null ? null : t.getStartDate().plusDays(t.getDurationDays() - 1L);
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    public String geometryJson(List<double[]> geometry) {
        // Round to 5 decimals (about 1 m) to keep the stored route small.
        List<double[]> rounded = geometry.stream()
                .map(c -> Arrays.stream(c).map(v -> Math.round(v * 1e5) / 1e5).toArray())
                .toList();
        return json.writeValueAsString(rounded);
    }
}

package com.travelmind.budget;

import static com.travelmind.TestPlaces.place;
import static org.assertj.core.api.Assertions.assertThat;

import com.travelmind.place.PlaceCategory;
import com.travelmind.trip.ItineraryDay;
import com.travelmind.trip.ItineraryStop;
import com.travelmind.trip.Transport;
import com.travelmind.trip.Trip;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class BudgetCalculatorTest {

    final BudgetCalculator calculator = new BudgetCalculator(new CostEstimator());

    private Trip trip(String budget) {
        Trip t = new Trip();
        t.setDurationDays(2);
        t.setGroupSize(2);
        t.setCurrency("ZAR");
        t.setTotalBudget(new BigDecimal(budget));
        t.setTravelStyle(TravelStyle.MODERATE);
        t.setTransport(Transport.WALKING);
        return t;
    }

    private void addStop(Trip t, ItineraryDay day, PlaceCategory c, String cost) {
        ItineraryStop s = new ItineraryStop(day, place(day.getStops().size() + 1, "p", c, 0, 0));
        s.setEstimatedCost(new BigDecimal(cost));
        s.setCostSource(CostSource.ESTIMATE);
        s.setVisitMinutes(60);
        day.getStops().add(s);
    }

    @Test
    void totalsAddUpPerCategoryAndGroup() {
        Trip t = trip("5000");
        ItineraryDay day = new ItineraryDay(t, 1);
        t.getDays().add(day);
        addStop(t, day, PlaceCategory.CULTURE, "150");
        addStop(t, day, PlaceCategory.RESTAURANT, "250");

        BudgetSummary s = calculator.summarize(t);
        // Activities: 150 x 2 people. Food: base meals 150 x 2 people x 2 days + 250 x 2.
        assertThat(s.activities()).isEqualByComparingTo("300");
        assertThat(s.food()).isEqualByComparingTo("1100");
        assertThat(s.transport()).isEqualByComparingTo("0");
        assertThat(s.planned()).isEqualByComparingTo("1400");
        assertThat(s.remaining()).isEqualByComparingTo("3600");
        assertThat(s.overBudget()).isFalse();
        assertThat(s.estimatedItems()).isEqualTo(2);
    }

    @Test
    void warnsWhenOverBudget() {
        Trip t = trip("500");
        t.setIncludeAccommodation(true);
        BudgetSummary s = calculator.summarize(t);
        assertThat(s.overBudget()).isTrue();
        assertThat(s.warnings()).anyMatch(w -> w.contains("over budget"));
    }

    @Test
    void removingAStopLowersTheTotal() {
        Trip t = trip("5000");
        ItineraryDay day = new ItineraryDay(t, 1);
        t.getDays().add(day);
        addStop(t, day, PlaceCategory.ADVENTURE, "350");
        BigDecimal before = calculator.summarize(t).planned();
        day.getStops().clear();
        assertThat(calculator.summarize(t).planned()).isEqualByComparingTo(before.subtract(new BigDecimal("700")));
    }
}

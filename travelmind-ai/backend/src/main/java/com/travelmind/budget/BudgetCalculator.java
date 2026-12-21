package com.travelmind.budget;

import com.travelmind.trip.ItineraryDay;
import com.travelmind.trip.ItineraryStop;
import com.travelmind.trip.Transport;
import com.travelmind.trip.Trip;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class BudgetCalculator {

    private final CostEstimator estimator;

    public BudgetCalculator(CostEstimator estimator) {
        this.estimator = estimator;
    }

    public BudgetSummary summarize(Trip trip) {
        String cur = trip.getCurrency();
        BigDecimal group = BigDecimal.valueOf(trip.getGroupSize());
        int days = trip.getDurationDays();

        BigDecimal accommodation = BigDecimal.ZERO;
        if (trip.isIncludeAccommodation()) {
            int nights = Math.max(1, days - 1);
            int rooms = (trip.getGroupSize() + 1) / 2;
            accommodation = estimator.accommodationPerRoomNight(trip.getTravelStyle(), cur)
                    .multiply(BigDecimal.valueOf((long) nights * rooms));
        }

        BigDecimal food = estimator.baseMealsPerPersonDay(trip.getTravelStyle(), cur).multiply(group).multiply(BigDecimal.valueOf(days));
        BigDecimal activities = BigDecimal.ZERO;
        int estimated = 0;
        double totalKm = 0;
        for (ItineraryDay day : trip.getDays()) {
            if (day.getRouteDistanceM() != null) {
                totalKm += day.getRouteDistanceM() / 1000.0;
            }
            for (ItineraryStop s : day.getStops()) {
                BigDecimal cost = s.getEstimatedCost() == null ? BigDecimal.ZERO : s.getEstimatedCost().multiply(group);
                if (s.getCostSource() == CostSource.ESTIMATE && s.getEstimatedCost() != null && s.getEstimatedCost().signum() > 0) {
                    estimated++;
                }
                if (s.getPlace().getCategory().isFood()) {
                    food = food.add(cost);
                } else {
                    activities = activities.add(cost);
                }
            }
        }

        BigDecimal transport = transportCost(trip, totalKm);
        BigDecimal planned = accommodation.add(food).add(activities).add(transport).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = trip.getTotalBudget().setScale(2, RoundingMode.HALF_UP);
        BigDecimal remaining = total.subtract(planned);

        List<String> warnings = new ArrayList<>();
        if (remaining.signum() < 0) {
            warnings.add("The plan is " + Currencies.format(remaining.negate(), cur)
                    + " over budget. Try cheaper alternatives or fewer paid activities.");
        } else if (total.signum() > 0 && remaining.compareTo(total.multiply(new BigDecimal("0.05"))) < 0) {
            warnings.add("Less than 5% of the budget is left for surprises.");
        }
        if (estimated > 0) {
            warnings.add(estimated + " cost" + (estimated == 1 ? " is an estimate" : "s are estimates") + ". Check prices before you go.");
        }
        return new BudgetSummary(cur, total, scale(accommodation), scale(food), scale(activities), scale(transport),
                planned, remaining, remaining.signum() < 0, estimated, warnings);
    }

    /** Fixed costs that do not depend on which places are chosen; used to work out the activity allowance. */
    public BigDecimal fixedCosts(Trip trip, double expectedKm) {
        BudgetSummary s = summarizeWithoutStops(trip, expectedKm);
        return s.accommodation().add(s.food()).add(s.transport());
    }

    private BudgetSummary summarizeWithoutStops(Trip trip, double km) {
        String cur = trip.getCurrency();
        int days = trip.getDurationDays();
        BigDecimal accommodation = BigDecimal.ZERO;
        if (trip.isIncludeAccommodation()) {
            accommodation = estimator.accommodationPerRoomNight(trip.getTravelStyle(), cur)
                    .multiply(BigDecimal.valueOf((long) Math.max(1, days - 1) * ((trip.getGroupSize() + 1) / 2)));
        }
        BigDecimal food = estimator.baseMealsPerPersonDay(trip.getTravelStyle(), cur)
                .multiply(BigDecimal.valueOf((long) trip.getGroupSize() * days));
        BigDecimal transport = transportCost(trip, km);
        return new BudgetSummary(cur, trip.getTotalBudget(), accommodation, food, BigDecimal.ZERO, transport,
                BigDecimal.ZERO, BigDecimal.ZERO, false, 0, List.of());
    }

    private BigDecimal transportCost(Trip trip, double totalKm) {
        String cur = trip.getCurrency();
        int days = trip.getDurationDays();
        Transport t = trip.getTransport();
        return switch (t) {
            case DRIVING -> {
                int vehicles = (trip.getGroupSize() + 3) / 4;
                BigDecimal hire = estimator.carHirePerDay(trip.getTravelStyle(), cur).multiply(BigDecimal.valueOf((long) days * vehicles));
                BigDecimal fuel = estimator.fuelPerKm(cur).multiply(BigDecimal.valueOf(totalKm * vehicles));
                yield hire.add(fuel);
            }
            case PUBLIC -> estimator.publicTransportPerPersonDay(cur).multiply(BigDecimal.valueOf((long) days * trip.getGroupSize()));
            case WALKING -> BigDecimal.ZERO;
        };
    }

    private static BigDecimal scale(BigDecimal b) {
        return b.setScale(2, RoundingMode.HALF_UP);
    }
}

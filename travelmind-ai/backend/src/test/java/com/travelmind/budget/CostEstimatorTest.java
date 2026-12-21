package com.travelmind.budget;

import static com.travelmind.TestPlaces.place;
import static org.assertj.core.api.Assertions.assertThat;

import com.travelmind.place.Place;
import com.travelmind.place.PlaceCategory;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class CostEstimatorTest {

    final CostEstimator estimator = new CostEstimator();

    @Test
    void feeNoMeansFree() {
        Place p = place(1, "Park", PlaceCategory.NATURE, 0, 0);
        p.setFee("no");
        CostEstimate c = estimator.estimate(p, TravelStyle.MODERATE, "ZAR");
        assertThat(c.source()).isEqualTo(CostSource.FREE);
        assertThat(c.amount()).isEqualByComparingTo("0");
    }

    @Test
    void listedChargeIsUsedAndLabelled() {
        Place p = place(1, "Museum", PlaceCategory.CULTURE, 0, 0);
        p.setCharge("R 120");
        CostEstimate c = estimator.estimate(p, TravelStyle.MODERATE, "ZAR");
        assertThat(c.source()).isEqualTo(CostSource.LISTED);
        assertThat(c.amount()).isEqualByComparingTo("120");
    }

    @Test
    void estimatesAreLabelledAndScaleWithStyle() {
        Place p = place(1, "Bistro", PlaceCategory.RESTAURANT, 0, 0);
        CostEstimate budget = estimator.estimate(p, TravelStyle.BUDGET, "ZAR");
        CostEstimate luxury = estimator.estimate(p, TravelStyle.LUXURY, "ZAR");
        assertThat(budget.source()).isEqualTo(CostSource.ESTIMATE);
        assertThat(luxury.amount()).isGreaterThan(budget.amount());
    }

    @Test
    void convertsToTripCurrency() {
        Place p = place(1, "Museum", PlaceCategory.CULTURE, 0, 0);
        CostEstimate c = estimator.estimate(p, TravelStyle.MODERATE, "USD");
        assertThat(c.currency()).isEqualTo("USD");
        assertThat(c.amount()).isEqualByComparingTo(Currencies.fromZar(new BigDecimal("150"), "USD"));
    }

    @Test
    void parsesChargeFormats() {
        assertThat(CostEstimator.parseCharge("120 ZAR", "ZAR")).isEqualByComparingTo("120");
        assertThat(CostEstimator.parseCharge("ZAR 85.50", "ZAR")).isEqualByComparingTo("85.50");
        assertThat(CostEstimator.parseCharge("donation", "ZAR")).isNull();
        assertThat(CostEstimator.parseCharge("15", "ZAR")).isNull();
    }
}

package com.travelmind.budget;

import com.travelmind.place.Place;
import com.travelmind.place.PlaceCategory;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Typical prices in ZAR, used when OpenStreetMap has no price. They are labelled as estimates everywhere
 * they are shown. Edit these numbers to tune the app for another city.
 */
@Component
public class CostEstimator {

    private static final Map<PlaceCategory, Integer> ENTRY_ZAR = new EnumMap<>(PlaceCategory.class);
    private static final Pattern CHARGE = Pattern.compile("(?i)(ZAR|R|USD|\\$|EUR|€|GBP|£)?\\s*([0-9]+(?:[.,][0-9]{1,2})?)\\s*(ZAR|USD|EUR|GBP)?");

    static {
        ENTRY_ZAR.put(PlaceCategory.ATTRACTION, 120);
        ENTRY_ZAR.put(PlaceCategory.CULTURE, 150);
        ENTRY_ZAR.put(PlaceCategory.NATURE, 0);
        ENTRY_ZAR.put(PlaceCategory.BEACH, 0);
        ENTRY_ZAR.put(PlaceCategory.RESTAURANT, 250);
        ENTRY_ZAR.put(PlaceCategory.NIGHTLIFE, 220);
        ENTRY_ZAR.put(PlaceCategory.SHOPPING, 0);
        ENTRY_ZAR.put(PlaceCategory.ADVENTURE, 350);
        ENTRY_ZAR.put(PlaceCategory.ACCOMMODATION, 0);
    }

    /** Per person, per visit. */
    public CostEstimate estimate(Place place, TravelStyle style, String currency) {
        String fee = place.getFee() == null ? "" : place.getFee().toLowerCase(Locale.ROOT);
        if (fee.equals("no")) {
            return new CostEstimate(BigDecimal.ZERO.setScale(2), currency, CostSource.FREE, "Free entry");
        }
        BigDecimal listed = parseCharge(place.getCharge(), currency);
        if (listed != null) {
            return new CostEstimate(listed, currency, CostSource.LISTED, "Listed price on OpenStreetMap");
        }
        int base = ENTRY_ZAR.get(place.getCategory());
        if (base == 0 && fee.equals("yes")) {
            base = 80;
        }
        if (base == 0) {
            return new CostEstimate(BigDecimal.ZERO.setScale(2), currency, CostSource.ESTIMATE, "Usually free");
        }
        double factor = switch (place.getCategory()) {
            case RESTAURANT, NIGHTLIFE -> styleFactor(style);
            default -> 1.0;
        };
        BigDecimal zar = BigDecimal.valueOf(Math.round(base * factor));
        return new CostEstimate(Currencies.fromZar(zar, currency), currency, CostSource.ESTIMATE, "Typical price (estimate)");
    }

    public BigDecimal accommodationPerRoomNight(TravelStyle style, String currency) {
        int zar = switch (style) {
            case BUDGET -> 700;
            case MODERATE -> 1400;
            case LUXURY -> 3500;
        };
        return Currencies.fromZar(BigDecimal.valueOf(zar), currency);
    }

    /** Meals that are not part of the itinerary (breakfast, snacks), per person per day. */
    public BigDecimal baseMealsPerPersonDay(TravelStyle style, String currency) {
        int zar = switch (style) {
            case BUDGET -> 80;
            case MODERATE -> 150;
            case LUXURY -> 300;
        };
        return Currencies.fromZar(BigDecimal.valueOf(zar), currency);
    }

    /** Car hire share per vehicle per day, for driving trips. */
    public BigDecimal carHirePerDay(TravelStyle style, String currency) {
        int zar = switch (style) {
            case BUDGET -> 450;
            case MODERATE -> 650;
            case LUXURY -> 1200;
        };
        return Currencies.fromZar(BigDecimal.valueOf(zar), currency);
    }

    public BigDecimal fuelPerKm(String currency) {
        return Currencies.fromZar(new BigDecimal("2.20"), currency);
    }

    public BigDecimal publicTransportPerPersonDay(String currency) {
        return Currencies.fromZar(BigDecimal.valueOf(90), currency);
    }

    private static double styleFactor(TravelStyle style) {
        return switch (style) {
            case BUDGET -> 0.55;
            case MODERATE -> 1.0;
            case LUXURY -> 2.2;
        };
    }

    static BigDecimal parseCharge(String charge, String currency) {
        if (charge == null || charge.isBlank()) return null;
        Matcher m = CHARGE.matcher(charge.trim());
        if (!m.find() || m.group(2) == null) return null;
        String cur = m.group(1) != null ? m.group(1) : m.group(3);
        if (cur == null) return null;
        String code = switch (cur.toUpperCase(Locale.ROOT)) {
            case "R", "ZAR" -> "ZAR";
            case "$", "USD" -> "USD";
            case "€", "EUR" -> "EUR";
            case "£", "GBP" -> "GBP";
            default -> null;
        };
        if (code == null) return null;
        BigDecimal amount = new BigDecimal(m.group(2).replace(',', '.'));
        if (code.equals(currency)) return amount.setScale(2);
        return Currencies.fromZar(Currencies.toZar(amount, code), currency);
    }
}

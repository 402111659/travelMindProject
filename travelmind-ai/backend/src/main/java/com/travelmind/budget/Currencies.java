package com.travelmind.budget;

import com.travelmind.common.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Approximate exchange rates to ZAR. Estimates are built in ZAR (the demo currency) and converted, so a
 * converted amount is always an estimate. Rates are rounded and only meant for rough planning.
 */
public final class Currencies {
    private Currencies() {}

    public static final Map<String, BigDecimal> ZAR_PER_UNIT = new LinkedHashMap<>();

    static {
        ZAR_PER_UNIT.put("ZAR", new BigDecimal("1"));
        ZAR_PER_UNIT.put("USD", new BigDecimal("18"));
        ZAR_PER_UNIT.put("EUR", new BigDecimal("19.5"));
        ZAR_PER_UNIT.put("GBP", new BigDecimal("23"));
        ZAR_PER_UNIT.put("AUD", new BigDecimal("11.8"));
        ZAR_PER_UNIT.put("CAD", new BigDecimal("13"));
        ZAR_PER_UNIT.put("NAD", new BigDecimal("1"));
        ZAR_PER_UNIT.put("BWP", new BigDecimal("1.35"));
        ZAR_PER_UNIT.put("KES", new BigDecimal("0.14"));
        ZAR_PER_UNIT.put("NGN", new BigDecimal("0.012"));
        ZAR_PER_UNIT.put("AED", new BigDecimal("4.9"));
    }

    private static final Map<String, String> SYMBOLS = Map.of(
            "ZAR", "R ", "USD", "$", "EUR", "€", "GBP", "£", "NAD", "N$ ", "BWP", "P ", "KES", "KSh ", "NGN", "₦", "AED", "AED ");

    /** "R 1,250" for rand, "$12.50" for dollars: whole numbers from 100 up, cents below that. */
    public static String format(BigDecimal amount, String currency) {
        if (amount == null) return "unknown";
        BigDecimal abs = amount.abs();
        boolean whole = abs.compareTo(new BigDecimal("100")) >= 0 || abs.stripTrailingZeros().scale() <= 0;
        String num = String.format(java.util.Locale.ROOT, whole ? "%,.0f" : "%,.2f", abs);
        String sym = SYMBOLS.getOrDefault(currency, currency + " ");
        return (amount.signum() < 0 ? "-" : "") + sym + num;
    }

    public static void requireSupported(String code) {
        if (!ZAR_PER_UNIT.containsKey(code)) {
            throw ApiException.badRequest("Currency " + code + " is not supported yet");
        }
    }

    public static BigDecimal fromZar(BigDecimal zar, String currency) {
        BigDecimal rate = ZAR_PER_UNIT.getOrDefault(currency, BigDecimal.ONE);
        return zar.divide(rate, 2, RoundingMode.HALF_UP);
    }

    public static BigDecimal toZar(BigDecimal amount, String currency) {
        BigDecimal rate = ZAR_PER_UNIT.getOrDefault(currency, BigDecimal.ONE);
        return amount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }
}

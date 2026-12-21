package com.travelmind.budget;

import java.math.BigDecimal;

/** Cost per person, in the trip currency. */
public record CostEstimate(BigDecimal amount, String currency, CostSource source, String label) {}

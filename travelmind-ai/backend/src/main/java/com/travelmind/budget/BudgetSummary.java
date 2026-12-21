package com.travelmind.budget;

import java.math.BigDecimal;
import java.util.List;

/** Authoritative trip totals, always computed by the backend. */
public record BudgetSummary(String currency, BigDecimal totalBudget, BigDecimal accommodation, BigDecimal food,
                            BigDecimal activities, BigDecimal transport, BigDecimal planned, BigDecimal remaining,
                            boolean overBudget, int estimatedItems, List<String> warnings) {}

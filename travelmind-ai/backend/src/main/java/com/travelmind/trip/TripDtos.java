package com.travelmind.trip;

import com.travelmind.budget.BudgetSummary;
import com.travelmind.budget.TravelStyle;
import com.travelmind.place.PlaceDto;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class TripDtos {
    private TripDtos() {}

    public record CreateTripRequest(
            @Size(max = 200) String title,
            @NotBlank @Size(max = 200) String destination,
            @DecimalMin("-90") @DecimalMax("90") Double lat,
            @DecimalMin("-180") @DecimalMax("180") Double lon,
            LocalDate startDate,
            @NotNull @Min(1) @Max(14) Integer durationDays,
            @NotNull @DecimalMin(value = "0", inclusive = false) @DecimalMax("100000000") BigDecimal totalBudget,
            @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
            @Size(max = 10) List<@Size(max = 30) String> interests,
            TravelStyle travelStyle,
            Transport transport,
            Pace pace,
            @Min(1) @Max(20) Integer groupSize,
            Boolean includeAccommodation) {}

    public record UpdatePreferencesRequest(
            @Size(max = 200) String title,
            LocalDate startDate,
            @Min(1) @Max(14) Integer durationDays,
            @DecimalMin(value = "0", inclusive = false) @DecimalMax("100000000") BigDecimal totalBudget,
            @Pattern(regexp = "^[A-Z]{3}$") String currency,
            @Size(max = 10) List<@Size(max = 30) String> interests,
            TravelStyle travelStyle,
            Transport transport,
            Pace pace,
            @Min(1) @Max(20) Integer groupSize,
            Boolean includeAccommodation) {}

    public record TripSummaryDto(Long id, String title, String destination, LocalDate startDate, LocalDate endDate,
                                 int durationDays, BigDecimal totalBudget, String currency, String status,
                                 int stopCount, String coverImage, Instant createdAt, boolean upcoming) {}

    public record RouteDto(double distanceKm, double durationMinutes, List<double[]> geometry, String source) {}

    public record CostDto(BigDecimal amountPerPerson, BigDecimal amountTotal, String currency, String source, String label) {}

    public record LegDto(double distanceKm, double durationMinutes) {}

    public record StopDto(Long id, int position, PlaceDto place, CostDto cost, int visitMinutes, String reason,
                          String notes, LegDto travelFromPrevious, String arrival, String departure) {}

    public record DayDto(Long id, int dayNumber, LocalDate date, String theme, String notes, RouteDto route,
                         List<StopDto> stops) {}

    public record TripDto(Long id, String title, String destination, double[] center, LocalDate startDate,
                          LocalDate endDate, int durationDays, BigDecimal totalBudget, String currency, String status,
                          List<String> interests, String travelStyle, String transport, String pace, int groupSize,
                          boolean includeAccommodation, PlaceDto accommodation, String aiSummary, String generatedBy,
                          List<DayDto> days, BudgetSummary budget, String ownerName, Instant updatedAt) {}

    public record AddStopRequest(@NotNull Long placeId, Integer position) {}

    public record ReorderRequest(@NotNull @Size(max = 30) List<Long> stopIds) {}

    public record MoveStopRequest(@NotNull Long toDayId, @NotNull @Min(0) Integer position) {}

    public record UpdateStopRequest(@Min(10) @Max(600) Integer visitMinutes, @Size(max = 1000) String notes,
                                    @DecimalMin("0") @DecimalMax("10000000") BigDecimal userCostPerPerson,
                                    Boolean clearUserCost) {}

    public record ReplaceStopRequest(@NotNull Long placeId) {}

    public record ActionResult(TripDto trip, String message) {}

    public record DayWeatherDto(int dayNumber, LocalDate date, String summary, Double tempMaxC, Double tempMinC,
                                Integer precipitationProbability, boolean wet, List<String> advice) {}

    public record WeatherDto(boolean available, String coverage, List<DayWeatherDto> days) {}
}

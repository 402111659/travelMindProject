package com.travelmind.trip;

import com.travelmind.budget.TravelStyle;
import com.travelmind.place.Place;
import com.travelmind.user.User;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Entity
@Table(name = "trips")
public class Trip {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String destination;

    @Column(name = "dest_lat")
    private Double destLat;

    @Column(name = "dest_lon")
    private Double destLon;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "duration_days", nullable = false)
    private int durationDays;

    @Column(name = "total_budget", nullable = false)
    private BigDecimal totalBudget;

    @Column(nullable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TripStatus status = TripStatus.DRAFT;

    private String interests;

    @Enumerated(EnumType.STRING)
    @Column(name = "travel_style", nullable = false)
    private TravelStyle travelStyle = TravelStyle.MODERATE;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Transport transport = Transport.DRIVING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Pace pace = Pace.BALANCED;

    @Column(name = "group_size", nullable = false)
    private int groupSize = 1;

    @Column(name = "include_accommodation", nullable = false)
    private boolean includeAccommodation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "accommodation_place_id")
    private Place accommodation;

    @Column(name = "ai_summary")
    private String aiSummary;

    @Column(name = "generated_by")
    private String generatedBy;

    @OneToMany(mappedBy = "trip", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("dayNumber ASC")
    private List<ItineraryDay> days = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public List<String> interestList() {
        return interests == null || interests.isBlank() ? List.of()
                : Arrays.stream(interests.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public Double getDestLat() { return destLat; }
    public void setDestLat(Double destLat) { this.destLat = destLat; }
    public Double getDestLon() { return destLon; }
    public void setDestLon(Double destLon) { this.destLon = destLon; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public int getDurationDays() { return durationDays; }
    public void setDurationDays(int durationDays) { this.durationDays = durationDays; }
    public BigDecimal getTotalBudget() { return totalBudget; }
    public void setTotalBudget(BigDecimal totalBudget) { this.totalBudget = totalBudget; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public TripStatus getStatus() { return status; }
    public void setStatus(TripStatus status) { this.status = status; }
    public String getInterests() { return interests; }
    public void setInterests(String interests) { this.interests = interests; }
    public TravelStyle getTravelStyle() { return travelStyle; }
    public void setTravelStyle(TravelStyle travelStyle) { this.travelStyle = travelStyle; }
    public Transport getTransport() { return transport; }
    public void setTransport(Transport transport) { this.transport = transport; }
    public Pace getPace() { return pace; }
    public void setPace(Pace pace) { this.pace = pace; }
    public int getGroupSize() { return groupSize; }
    public void setGroupSize(int groupSize) { this.groupSize = groupSize; }
    public boolean isIncludeAccommodation() { return includeAccommodation; }
    public void setIncludeAccommodation(boolean includeAccommodation) { this.includeAccommodation = includeAccommodation; }
    public Place getAccommodation() { return accommodation; }
    public void setAccommodation(Place accommodation) { this.accommodation = accommodation; }
    public String getAiSummary() { return aiSummary; }
    public void setAiSummary(String aiSummary) { this.aiSummary = aiSummary; }
    public String getGeneratedBy() { return generatedBy; }
    public void setGeneratedBy(String generatedBy) { this.generatedBy = generatedBy; }
    public List<ItineraryDay> getDays() { return days; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}

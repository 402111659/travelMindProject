package com.travelmind.trip;

import com.travelmind.budget.CostSource;
import com.travelmind.place.Place;
import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "itinerary_stops")
public class ItineraryStop {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "day_id")
    private ItineraryDay day;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "place_id")
    private Place place;

    @Column(nullable = false)
    private int position;

    /** Per person, in the trip currency. */
    @Column(name = "estimated_cost")
    private BigDecimal estimatedCost;

    @Enumerated(EnumType.STRING)
    @Column(name = "cost_source", nullable = false)
    private CostSource costSource;

    @Column(name = "visit_minutes", nullable = false)
    private int visitMinutes;

    private String reason;
    private String notes;

    @Column(name = "distance_m_from_prev")
    private Double distanceMFromPrev;

    @Column(name = "duration_s_from_prev")
    private Double durationSFromPrev;

    protected ItineraryStop() {}

    public ItineraryStop(ItineraryDay day, Place place) {
        this.day = day;
        this.place = place;
    }

    public Long getId() { return id; }
    public ItineraryDay getDay() { return day; }
    public void setDay(ItineraryDay day) { this.day = day; }
    public Place getPlace() { return place; }
    public void setPlace(Place place) { this.place = place; }
    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }
    public BigDecimal getEstimatedCost() { return estimatedCost; }
    public void setEstimatedCost(BigDecimal estimatedCost) { this.estimatedCost = estimatedCost; }
    public CostSource getCostSource() { return costSource; }
    public void setCostSource(CostSource costSource) { this.costSource = costSource; }
    public int getVisitMinutes() { return visitMinutes; }
    public void setVisitMinutes(int visitMinutes) { this.visitMinutes = visitMinutes; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Double getDistanceMFromPrev() { return distanceMFromPrev; }
    public void setDistanceMFromPrev(Double distanceMFromPrev) { this.distanceMFromPrev = distanceMFromPrev; }
    public Double getDurationSFromPrev() { return durationSFromPrev; }
    public void setDurationSFromPrev(Double durationSFromPrev) { this.durationSFromPrev = durationSFromPrev; }
}

package com.travelmind.trip;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "itinerary_days")
public class ItineraryDay {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trip_id")
    private Trip trip;

    @Column(name = "day_number", nullable = false)
    private int dayNumber;

    @Column(name = "day_date")
    private LocalDate date;

    private String theme;
    private String notes;

    @Column(name = "route_distance_m")
    private Double routeDistanceM;

    @Column(name = "route_duration_s")
    private Double routeDurationS;

    @Column(name = "route_geometry", columnDefinition = "TEXT")
    private String routeGeometry;

    @Column(name = "route_source")
    private String routeSource;

    @OneToMany(mappedBy = "day", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<ItineraryStop> stops = new ArrayList<>();

    protected ItineraryDay() {}

    public ItineraryDay(Trip trip, int dayNumber) {
        this.trip = trip;
        this.dayNumber = dayNumber;
    }

    public void renumber() {
        for (int i = 0; i < stops.size(); i++) {
            stops.get(i).setPosition(i);
        }
    }

    public Long getId() { return id; }
    public Trip getTrip() { return trip; }
    public int getDayNumber() { return dayNumber; }
    public void setDayNumber(int dayNumber) { this.dayNumber = dayNumber; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public String getTheme() { return theme; }
    public void setTheme(String theme) { this.theme = theme; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Double getRouteDistanceM() { return routeDistanceM; }
    public void setRouteDistanceM(Double routeDistanceM) { this.routeDistanceM = routeDistanceM; }
    public Double getRouteDurationS() { return routeDurationS; }
    public void setRouteDurationS(Double routeDurationS) { this.routeDurationS = routeDurationS; }
    public String getRouteGeometry() { return routeGeometry; }
    public void setRouteGeometry(String routeGeometry) { this.routeGeometry = routeGeometry; }
    public String getRouteSource() { return routeSource; }
    public void setRouteSource(String routeSource) { this.routeSource = routeSource; }
    public List<ItineraryStop> getStops() { return stops; }
}

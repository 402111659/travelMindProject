package com.travelmind.place;

import jakarta.persistence.*;
import java.time.Instant;

/** One successful Overpass search: the circle it covered and the categories it asked for. */
@Entity
@Table(name = "place_area_fetches")
public class PlaceAreaFetch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private double lat;
    private double lon;

    @Column(name = "radius_m", nullable = false)
    private int radiusM;

    @Column(nullable = false)
    private String categories;

    @Column(name = "place_count", nullable = false)
    private int placeCount;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt = Instant.now();

    protected PlaceAreaFetch() {}

    public PlaceAreaFetch(double lat, double lon, int radiusM, String categories, int placeCount) {
        this.lat = lat;
        this.lon = lon;
        this.radiusM = radiusM;
        this.categories = categories;
        this.placeCount = placeCount;
    }

    public double getLat() { return lat; }
    public double getLon() { return lon; }
    public int getRadiusM() { return radiusM; }
    public String getCategories() { return categories; }
    public int getPlaceCount() { return placeCount; }
    public Instant getFetchedAt() { return fetchedAt; }
}

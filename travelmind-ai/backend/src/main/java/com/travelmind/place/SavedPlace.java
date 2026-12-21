package com.travelmind.place;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "saved_places")
public class SavedPlace {

    @Embeddable
    public static class Id implements Serializable {
        @Column(name = "user_id")
        private Long userId;
        @Column(name = "place_id")
        private Long placeId;

        protected Id() {}

        public Id(Long userId, Long placeId) {
            this.userId = userId;
            this.placeId = placeId;
        }

        public Long getUserId() { return userId; }
        public Long getPlaceId() { return placeId; }

        @Override
        public boolean equals(Object o) {
            return o instanceof Id other && Objects.equals(userId, other.userId) && Objects.equals(placeId, other.placeId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, placeId);
        }
    }

    @EmbeddedId
    private Id id;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("placeId")
    @JoinColumn(name = "place_id")
    private Place place;

    @Column(name = "saved_at", nullable = false)
    private Instant savedAt = Instant.now();

    protected SavedPlace() {}

    public SavedPlace(Long userId, Place place) {
        this.id = new Id(userId, place.getId());
        this.place = place;
    }

    public Id getId() { return id; }
    public Place getPlace() { return place; }
    public Instant getSavedAt() { return savedAt; }
}

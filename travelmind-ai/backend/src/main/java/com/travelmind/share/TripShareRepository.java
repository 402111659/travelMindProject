package com.travelmind.share;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TripShareRepository extends JpaRepository<TripShare, Long> {
    Optional<TripShare> findByToken(String token);

    Optional<TripShare> findByTripId(Long tripId);
}

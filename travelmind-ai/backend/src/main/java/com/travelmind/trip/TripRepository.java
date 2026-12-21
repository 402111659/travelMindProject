package com.travelmind.trip;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TripRepository extends JpaRepository<Trip, Long> {
    Optional<Trip> findByIdAndUserId(Long id, Long userId);

    List<Trip> findByUserIdOrderByCreatedAtDesc(Long userId);

    long countByUserId(Long userId);

    long countByUserIdAndStartDateAfter(Long userId, LocalDate date);

    long countByCreatedAtAfter(Instant since);

    @Query("select count(distinct lower(t.destination)) from Trip t where t.user.id = :userId")
    long countDistinctDestinations(Long userId);

    @Query("select t.destination as destination, count(t) as trips from Trip t group by t.destination order by count(t) desc")
    List<DestinationCount> popularDestinations(Pageable page);

    interface DestinationCount {
        String getDestination();

        long getTrips();
    }
}

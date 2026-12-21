package com.travelmind.place;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlaceAreaFetchRepository extends JpaRepository<PlaceAreaFetch, Long> {

    @Query("""
            select f from PlaceAreaFetch f
            where f.lat between :minLat and :maxLat and f.lon between :minLon and :maxLon
              and f.fetchedAt >= :since
            order by f.fetchedAt desc""")
    List<PlaceAreaFetch> findNear(@Param("minLat") double minLat, @Param("maxLat") double maxLat,
                                  @Param("minLon") double minLon, @Param("maxLon") double maxLon,
                                  @Param("since") Instant since);
}

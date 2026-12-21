package com.travelmind.place;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlaceRepository extends JpaRepository<Place, Long> {
    Optional<Place> findByProviderAndProviderId(String provider, String providerId);

    List<Place> findByProviderAndProviderIdIn(String provider, Collection<String> providerIds);

    @Query("""
            select p from Place p
            where p.lat between :minLat and :maxLat and p.lon between :minLon and :maxLon
              and p.category in :categories""")
    List<Place> findInBox(@Param("minLat") double minLat, @Param("maxLat") double maxLat,
                          @Param("minLon") double minLon, @Param("maxLon") double maxLon,
                          @Param("categories") Collection<PlaceCategory> categories);
}

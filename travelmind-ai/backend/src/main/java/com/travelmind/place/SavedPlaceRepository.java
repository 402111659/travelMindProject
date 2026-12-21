package com.travelmind.place;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SavedPlaceRepository extends JpaRepository<SavedPlace, SavedPlace.Id> {
    @Query("select s from SavedPlace s join fetch s.place where s.id.userId = :userId order by s.savedAt desc")
    List<SavedPlace> findForUser(Long userId);

    long countByIdUserId(Long userId);
}

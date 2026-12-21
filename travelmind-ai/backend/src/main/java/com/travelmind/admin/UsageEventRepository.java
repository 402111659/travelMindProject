package com.travelmind.admin;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UsageEventRepository extends JpaRepository<UsageEvent, Long> {

    @Query("select e.kind as kind, e.provider as provider, e.success as success, count(e) as total "
            + "from UsageEvent e where e.createdAt > :since group by e.kind, e.provider, e.success")
    List<UsageCount> countSince(Instant since);

    List<UsageEvent> findBySuccessFalseOrderByCreatedAtDesc(Pageable page);

    interface UsageCount {
        String getKind();

        String getProvider();

        boolean getSuccess();

        long getTotal();
    }
}

package com.travelmind.share;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContentReportRepository extends JpaRepository<ContentReport, Long> {
    List<ContentReport> findTop50ByOrderByCreatedAtDesc();

    long countByStatus(ContentReport.Status status);
}

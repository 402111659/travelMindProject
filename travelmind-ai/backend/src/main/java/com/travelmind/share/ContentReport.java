package com.travelmind.share;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "content_reports")
public class ContentReport {
    public enum Status { OPEN, RESOLVED, DISMISSED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reporter_id")
    private Long reporterId;

    @Column(name = "share_token", nullable = false)
    private String shareToken;

    @Column(nullable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.OPEN;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ContentReport() {}

    public ContentReport(Long reporterId, String shareToken, String reason) {
        this.reporterId = reporterId;
        this.shareToken = shareToken;
        this.reason = reason;
    }

    public Long getId() { return id; }
    public Long getReporterId() { return reporterId; }
    public String getShareToken() { return shareToken; }
    public String getReason() { return reason; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
}

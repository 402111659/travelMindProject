package com.travelmind.admin;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "usage_events")
public class UsageEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false)
    private String kind;

    private String provider;

    @Column(nullable = false)
    private boolean success;

    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected UsageEvent() {}

    public UsageEvent(Long userId, String kind, String provider, boolean success, String detail) {
        this.userId = userId;
        this.kind = kind;
        this.provider = provider;
        this.success = success;
        this.detail = detail == null ? null : (detail.length() > 490 ? detail.substring(0, 490) : detail);
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getKind() { return kind; }
    public String getProvider() { return provider; }
    public boolean isSuccess() { return success; }
    public String getDetail() { return detail; }
    public Instant getCreatedAt() { return createdAt; }
}

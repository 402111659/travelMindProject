package com.travelmind.admin;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Records AI calls and outside-service errors for the admin dashboard. */
@Service
public class UsageService {
    private final UsageEventRepository repo;

    public UsageService(UsageEventRepository repo) {
        this.repo = repo;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long userId, String kind, String provider, boolean success, String detail) {
        repo.save(new UsageEvent(userId, kind, provider, success, detail));
    }
}

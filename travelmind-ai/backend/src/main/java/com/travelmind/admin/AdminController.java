package com.travelmind.admin;

import com.travelmind.ai.LlmService;
import com.travelmind.common.ApiException;
import com.travelmind.common.CurrentUser;
import com.travelmind.share.ContentReport;
import com.travelmind.share.ContentReportRepository;
import com.travelmind.share.TripShareRepository;
import com.travelmind.trip.TripRepository;
import com.travelmind.user.Role;
import com.travelmind.user.User;
import com.travelmind.user.UserRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    public record UsageRow(String kind, String provider, boolean success, long total) {}

    public record ErrorRow(Instant at, String kind, String provider, String detail) {}

    public record DestinationRow(String destination, long trips) {}

    public record Stats(long users, long admins, long trips, long tripsLast7Days, String aiProvider,
                        List<UsageRow> usageLast24h, List<ErrorRow> recentErrors, List<DestinationRow> popularDestinations,
                        long openReports) {}

    public record AdminUser(Long id, String name, String email, String role, boolean enabled, Instant createdAt, long trips) {}

    public record UpdateUserRequest(Role role, Boolean enabled) {}

    public record ReportRow(Long id, String shareToken, String reason, String status, Instant createdAt) {}

    public record UpdateReportRequest(ContentReport.Status status, Boolean removeShare) {}

    private final UserRepository users;
    private final TripRepository trips;
    private final UsageEventRepository usage;
    private final ContentReportRepository reports;
    private final TripShareRepository shares;
    private final LlmService llm;

    public AdminController(UserRepository users, TripRepository trips, UsageEventRepository usage,
                           ContentReportRepository reports, TripShareRepository shares, LlmService llm) {
        this.users = users;
        this.trips = trips;
        this.usage = usage;
        this.reports = reports;
        this.shares = shares;
        this.llm = llm;
    }

    @GetMapping("/stats")
    @Transactional(readOnly = true)
    public Stats stats() {
        Instant now = Instant.now();
        List<UsageRow> usageRows = usage.countSince(now.minus(1, ChronoUnit.DAYS)).stream()
                .map(u -> new UsageRow(u.getKind(), u.getProvider(), u.getSuccess(), u.getTotal())).toList();
        List<ErrorRow> errors = usage.findBySuccessFalseOrderByCreatedAtDesc(PageRequest.of(0, 10)).stream()
                .map(e -> new ErrorRow(e.getCreatedAt(), e.getKind(), e.getProvider(), e.getDetail())).toList();
        List<DestinationRow> popular = trips.popularDestinations(PageRequest.of(0, 10)).stream()
                .map(d -> new DestinationRow(d.getDestination(), d.getTrips())).toList();
        return new Stats(users.count(), users.countByRole(Role.ADMIN), trips.count(),
                trips.countByCreatedAtAfter(now.minus(7, ChronoUnit.DAYS)), llm.providerName(), usageRows, errors,
                popular, reports.countByStatus(ContentReport.Status.OPEN));
    }

    @GetMapping("/users")
    @Transactional(readOnly = true)
    public List<AdminUser> users(@RequestParam(defaultValue = "0") int page) {
        return users.findAll(PageRequest.of(Math.max(0, page), 50, Sort.by(Sort.Direction.DESC, "createdAt"))).stream()
                .map(this::toAdminUser).toList();
    }

    @PatchMapping("/users/{id}")
    @Transactional
    public AdminUser updateUser(@PathVariable long id, @RequestBody UpdateUserRequest req) {
        if (id == CurrentUser.id()) throw ApiException.badRequest("You can't change your own role or status");
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
        if (req.role() != null) u.setRole(req.role());
        if (req.enabled() != null) u.setEnabled(req.enabled());
        return toAdminUser(u);
    }

    @GetMapping("/reports")
    @Transactional(readOnly = true)
    public List<ReportRow> reports() {
        return reports.findTop50ByOrderByCreatedAtDesc().stream()
                .map(r -> new ReportRow(r.getId(), r.getShareToken(), r.getReason(), r.getStatus().name(), r.getCreatedAt())).toList();
    }

    @PatchMapping("/reports/{id}")
    @Transactional
    public ReportRow updateReport(@PathVariable long id, @RequestBody UpdateReportRequest req) {
        ContentReport r = reports.findById(id).orElseThrow(() -> ApiException.notFound("Report"));
        if (req.status() != null) r.setStatus(req.status());
        if (Boolean.TRUE.equals(req.removeShare())) {
            shares.findByToken(r.getShareToken()).ifPresent(shares::delete);
        }
        return new ReportRow(r.getId(), r.getShareToken(), r.getReason(), r.getStatus().name(), r.getCreatedAt());
    }

    private AdminUser toAdminUser(User u) {
        return new AdminUser(u.getId(), u.getName(), u.getEmail(), u.getRole().name(), u.isEnabled(), u.getCreatedAt(),
                trips.countByUserId(u.getId()));
    }
}

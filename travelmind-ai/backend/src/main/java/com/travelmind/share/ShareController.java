package com.travelmind.share;

import com.travelmind.common.ApiException;
import com.travelmind.common.CurrentUser;
import com.travelmind.common.RateLimiter;
import com.travelmind.config.AppProperties;
import com.travelmind.trip.Trip;
import com.travelmind.trip.TripDtos.TripDto;
import com.travelmind.trip.TripMapper;
import com.travelmind.trip.TripService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
public class ShareController {

    public record ShareResponse(String token, String url, Instant expiresAt) {}

    public record ShareRequest(Integer expiresInDays) {}

    public record ReportRequest(@NotBlank @Size(max = 500) String reason) {}

    private final TripShareRepository shares;
    private final ContentReportRepository reports;
    private final TripService trips;
    private final TripMapper mapper;
    private final AppProperties props;
    private final SecureRandom random = new SecureRandom();
    private final RateLimiter reportLimiter = new RateLimiter(10, 3_600_000L, Clock.systemUTC());

    public ShareController(TripShareRepository shares, ContentReportRepository reports, TripService trips,
                           TripMapper mapper, AppProperties props) {
        this.shares = shares;
        this.reports = reports;
        this.trips = trips;
        this.mapper = mapper;
        this.props = props;
    }

    @PostMapping("/api/trips/{tripId}/share")
    @Transactional
    public ShareResponse share(@PathVariable long tripId, @RequestBody(required = false) ShareRequest req) {
        Trip trip = trips.load(CurrentUser.id(), tripId);
        TripShare share = shares.findByTripId(trip.getId()).filter(s -> !s.isExpired()).orElse(null);
        if (share == null) {
            shares.findByTripId(trip.getId()).ifPresent(old -> {
                shares.delete(old);
                shares.flush();
            });
            byte[] b = new byte[24];
            random.nextBytes(b);
            Integer days = req == null ? null : req.expiresInDays();
            Instant expires = days == null || days <= 0 ? null : Instant.now().plus(Math.min(days, 365), ChronoUnit.DAYS);
            share = shares.save(new TripShare(trip, Base64.getUrlEncoder().withoutPadding().encodeToString(b), expires));
        }
        return new ShareResponse(share.getToken(), props.frontendUrl() + "/shared/" + share.getToken(), share.getExpiresAt());
    }

    @GetMapping("/api/trips/{tripId}/share")
    @Transactional(readOnly = true)
    public ShareResponse current(@PathVariable long tripId) {
        Trip trip = trips.load(CurrentUser.id(), tripId);
        TripShare s = shares.findByTripId(trip.getId()).filter(x -> !x.isExpired())
                .orElseThrow(() -> ApiException.notFound("Share link"));
        return new ShareResponse(s.getToken(), props.frontendUrl() + "/shared/" + s.getToken(), s.getExpiresAt());
    }

    @DeleteMapping("/api/trips/{tripId}/share")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void unshare(@PathVariable long tripId) {
        Trip trip = trips.load(CurrentUser.id(), tripId);
        shares.findByTripId(trip.getId()).ifPresent(shares::delete);
    }

    /** Public, read-only view of a shared trip. Shows the owner's first name only. */
    @GetMapping("/api/shared/{token}")
    @Transactional(readOnly = true)
    public TripDto shared(@PathVariable String token) {
        TripShare s = shares.findByToken(token).filter(x -> !x.isExpired())
                .orElseThrow(() -> ApiException.notFound("Shared trip"));
        TripDto dto = mapper.toDto(s.getTrip(), true);
        String first = dto.ownerName() == null ? null : dto.ownerName().split(" ")[0];
        return new TripDto(null, dto.title(), dto.destination(), dto.center(), dto.startDate(), dto.endDate(),
                dto.durationDays(), dto.totalBudget(), dto.currency(), dto.status(), dto.interests(), dto.travelStyle(),
                dto.transport(), dto.pace(), dto.groupSize(), dto.includeAccommodation(), dto.accommodation(),
                dto.aiSummary(), dto.generatedBy(), dto.days(), dto.budget(), first, dto.updatedAt());
    }

    @PostMapping("/api/shared/{token}/report")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Transactional
    public void report(@PathVariable String token, @Valid @RequestBody ReportRequest req, HttpServletRequest http) {
        reportLimiter.check("report:" + http.getRemoteAddr(), "Too many reports. Try again later.");
        shares.findByToken(token).orElseThrow(() -> ApiException.notFound("Shared trip"));
        Long reporter = null;
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof Jwt jwt) {
            reporter = Long.parseLong(jwt.getSubject());
        }
        reports.save(new ContentReport(reporter, token, req.reason().trim()));
    }
}

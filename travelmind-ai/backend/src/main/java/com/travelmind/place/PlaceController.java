package com.travelmind.place;

import com.travelmind.budget.CostEstimate;
import com.travelmind.budget.CostEstimator;
import com.travelmind.budget.TravelStyle;
import com.travelmind.common.ApiException;
import com.travelmind.common.CurrentUser;
import com.travelmind.geo.GeoPoint;
import com.travelmind.geo.GeocodeResult;
import com.travelmind.geo.NominatimClient;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
public class PlaceController {

    private final PlaceService placeService;
    private final NominatimClient nominatim;
    private final CostEstimator costs;
    private final SavedPlaceRepository saved;

    public PlaceController(PlaceService placeService, NominatimClient nominatim, CostEstimator costs, SavedPlaceRepository saved) {
        this.placeService = placeService;
        this.nominatim = nominatim;
        this.costs = costs;
        this.saved = saved;
    }

    @GetMapping("/api/geocode")
    public List<GeocodeResult> geocode(@RequestParam String q) {
        if (q.isBlank() || q.length() > 200) throw ApiException.badRequest("Enter a place name");
        return nominatim.search(q.trim());
    }

    /**
     * Finds places near a point. Filters: categories, radius, a name query, the most a place may cost per person
     * and free-only.
     */
    @GetMapping("/api/places/search")
    public List<PlaceDto> search(@RequestParam double lat, @RequestParam double lon,
                                 @RequestParam(required = false) List<String> categories,
                                 @RequestParam(required = false) Double radiusKm,
                                 @RequestParam(required = false) String q,
                                 @RequestParam(required = false) BigDecimal maxPrice,
                                 @RequestParam(defaultValue = "ZAR") String currency,
                                 @RequestParam(defaultValue = "MODERATE") TravelStyle style,
                                 @RequestParam(defaultValue = "60") int limit) {
        Set<PlaceCategory> cats = EnumSet.noneOf(PlaceCategory.class);
        if (categories != null) {
            for (String c : categories) {
                try {
                    cats.add(PlaceCategory.valueOf(c.trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    throw ApiException.badRequest("Unknown category " + c);
                }
            }
        }
        GeoPoint center = new GeoPoint(lat, lon);
        List<Place> found = placeService.fetchAround(lat, lon, radiusKm, cats, 300);
        String needle = q == null ? null : q.trim().toLowerCase(Locale.ROOT);
        return found.stream()
                .filter(p -> needle == null || needle.isEmpty() || p.getName().toLowerCase(Locale.ROOT).contains(needle))
                .map(p -> {
                    CostEstimate cost = costs.estimate(p, style, currency);
                    double km = center.distanceMetersTo(new GeoPoint(p.getLat(), p.getLon())) / 1000.0;
                    return PlaceDto.of(p, cost, Math.round(km * 10) / 10.0);
                })
                .filter(p -> maxPrice == null || p.estimatedCost().amount().compareTo(maxPrice) <= 0)
                .sorted(Comparator.comparing(PlaceDto::distanceKm))
                .limit(Math.max(1, Math.min(200, limit)))
                .toList();
    }

    @GetMapping("/api/places/{id}")
    public PlaceDto get(@PathVariable long id, @RequestParam(defaultValue = "ZAR") String currency,
                        @RequestParam(defaultValue = "MODERATE") TravelStyle style) {
        Place p = placeService.get(id);
        return PlaceDto.of(p, costs.estimate(p, style, currency), null);
    }

    @GetMapping("/api/me/saved-places")
    @Transactional(readOnly = true)
    public List<PlaceDto> savedPlaces() {
        return saved.findForUser(CurrentUser.id()).stream()
                .map(s -> PlaceDto.of(s.getPlace(), costs.estimate(s.getPlace(), TravelStyle.MODERATE, "ZAR"), null))
                .toList();
    }

    @PostMapping("/api/me/saved-places/{placeId}")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public void savePlace(@PathVariable long placeId) {
        long userId = CurrentUser.id();
        Place p = placeService.get(placeId);
        if (!saved.existsById(new SavedPlace.Id(userId, placeId))) {
            saved.save(new SavedPlace(userId, p));
        }
    }

    @DeleteMapping("/api/me/saved-places/{placeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void unsavePlace(@PathVariable long placeId) {
        saved.deleteById(new SavedPlace.Id(CurrentUser.id(), placeId));
    }
}

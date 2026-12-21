package com.travelmind.trip;

import com.travelmind.ai.ItineraryAi;
import com.travelmind.ai.LlmService;
import com.travelmind.budget.*;
import com.travelmind.common.ApiException;
import com.travelmind.geo.*;
import com.travelmind.place.Place;
import com.travelmind.place.PlaceCategory;
import com.travelmind.place.PlaceDto;
import com.travelmind.place.PlaceService;
import com.travelmind.trip.ItineraryPlanner.DayPlan;
import com.travelmind.trip.ItineraryPlanner.Proposal;
import com.travelmind.trip.ItineraryPlanner.StopPlan;
import com.travelmind.trip.TripDtos.*;
import com.travelmind.user.User;
import com.travelmind.user.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TripService {

    static final int MAX_AI_ACTIVITY_CANDIDATES = 45;
    static final int MAX_AI_FOOD_CANDIDATES = 20;

    private final TripRepository trips;
    private final UserRepository users;
    private final PlaceService places;
    private final NominatimClient nominatim;
    private final RoutingClient routing;
    private final WeatherClient weather;
    private final CostEstimator costs;
    private final BudgetCalculator budget;
    private final ItineraryAi itineraryAi;
    private final LlmService llm;
    private final TripMapper mapper;

    public TripService(TripRepository trips, UserRepository users, PlaceService places, NominatimClient nominatim,
                       RoutingClient routing, WeatherClient weather, CostEstimator costs, BudgetCalculator budget,
                       ItineraryAi itineraryAi, LlmService llm, TripMapper mapper) {
        this.trips = trips;
        this.users = users;
        this.places = places;
        this.nominatim = nominatim;
        this.routing = routing;
        this.weather = weather;
        this.costs = costs;
        this.budget = budget;
        this.itineraryAi = itineraryAi;
        this.llm = llm;
        this.mapper = mapper;
    }

    // ---------------------------------------------------------------- basic CRUD

    @Transactional(readOnly = true)
    public List<TripSummaryDto> list(long userId) {
        return trips.findByUserIdOrderByCreatedAtDesc(userId).stream().map(mapper::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public TripDto get(long userId, long tripId) {
        return mapper.toDto(load(userId, tripId), false);
    }

    @Transactional
    public TripDto create(long userId, CreateTripRequest req) {
        Currencies.requireSupported(req.currency());
        User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        Trip t = new Trip();
        t.setUser(user);
        t.setDestination(req.destination().trim());
        if (req.lat() != null && req.lon() != null) {
            t.setDestLat(req.lat());
            t.setDestLon(req.lon());
        } else {
            GeocodeResult g = nominatim.search(req.destination()).stream().findFirst()
                    .orElseThrow(() -> ApiException.badRequest("We couldn't find \"" + req.destination() + "\" on the map"));
            t.setDestLat(g.lat());
            t.setDestLon(g.lon());
        }
        t.setTitle(req.title() == null || req.title().isBlank()
                ? req.durationDays() + (req.durationDays() == 1 ? " day in " : " days in ") + t.getDestination().split(",")[0] : req.title().trim());
        t.setStartDate(req.startDate());
        t.setDurationDays(req.durationDays());
        t.setTotalBudget(req.totalBudget());
        t.setCurrency(req.currency());
        t.setInterests(joinInterests(req.interests()));
        if (req.travelStyle() != null) t.setTravelStyle(req.travelStyle());
        if (req.transport() != null) t.setTransport(req.transport());
        if (req.pace() != null) t.setPace(req.pace());
        t.setGroupSize(req.groupSize() == null ? 1 : req.groupSize());
        t.setIncludeAccommodation(Boolean.TRUE.equals(req.includeAccommodation()));
        trips.save(t);
        return dto(t);
    }

    @Transactional
    public void delete(long userId, long tripId) {
        trips.delete(load(userId, tripId));
    }

    @Transactional
    public TripDto updatePreferences(long userId, long tripId, UpdatePreferencesRequest req) {
        Trip t = load(userId, tripId);
        boolean reroute = false;
        if (req.title() != null && !req.title().isBlank()) t.setTitle(req.title().trim());
        if (req.startDate() != null) t.setStartDate(req.startDate());
        if (req.totalBudget() != null) t.setTotalBudget(req.totalBudget());
        if (req.currency() != null) {
            Currencies.requireSupported(req.currency());
            convertUserCosts(t, req.currency());
            t.setCurrency(req.currency());
        }
        if (req.interests() != null) t.setInterests(joinInterests(req.interests()));
        if (req.travelStyle() != null) t.setTravelStyle(req.travelStyle());
        if (req.transport() != null && req.transport() != t.getTransport()) {
            t.setTransport(req.transport());
            reroute = true;
        }
        if (req.pace() != null) t.setPace(req.pace());
        if (req.groupSize() != null) t.setGroupSize(req.groupSize());
        if (req.includeAccommodation() != null) {
            t.setIncludeAccommodation(req.includeAccommodation());
            if (!req.includeAccommodation() && t.getAccommodation() != null) {
                t.setAccommodation(null);
                reroute = true;
            }
        }
        if (req.durationDays() != null && req.durationDays() != t.getDurationDays()) {
            resizeDays(t, req.durationDays());
            reroute = true;
        }
        assignDates(t);
        refreshCosts(t);
        if (reroute) recalcRoutes(t);
        return dto(t);
    }

    // ---------------------------------------------------------------- generation

    @Transactional
    public ActionResult generate(long userId, long tripId) {
        Trip t = load(userId, tripId);
        List<Place> candidates = candidates(t);
        Set<PlaceCategory> wanted = wantedCategories(t);
        GeoPoint center = center(t);
        int days = t.getDurationDays();

        List<DayPlan> plan = null;
        String summary = null;
        String generatedBy = "built-in planner";
        List<Place> shortlist = shortlist(candidates, wanted, center);
        BigDecimal allowance = t.getTotalBudget().subtract(budget.fixedCosts(t, days * 25.0));
        List<String> costLabels = shortlist.stream().map(p -> describeCost(t, p)).toList();
        Optional<Proposal> proposal = itineraryAi.propose(userId, t, shortlist, allowance, costLabels, days);
        if (proposal.isPresent()) {
            plan = ItineraryPlanner.fromProposal(proposal.get(), shortlist, wanted, days, t.getPace(),
                    t.getTravelStyle() == TravelStyle.BUDGET, center);
            if (plan != null) {
                summary = proposal.get().summary();
                generatedBy = llm.providerName();
            }
        }
        if (plan == null) {
            plan = ItineraryPlanner.heuristic(candidates, wanted, days, t.getPace(),
                    t.getTravelStyle() == TravelStyle.BUDGET, center, Set.of());
            summary = defaultSummary(t, plan);
        }

        rebuildDays(t, plan);
        chooseAccommodation(t, candidates);
        recalcRoutes(t);
        int swaps = fitToBudget(t, candidates);
        if (swaps > 0 && "built-in planner".equals(generatedBy)) {
            t.getDays().forEach(d -> d.setTheme(ItineraryPlanner.themeFor(
                    d.getStops().stream().map(ItineraryStop::getPlace).filter(p -> !p.getCategory().isFood()).toList())));
        }
        t.setAiSummary(summary);
        t.setGeneratedBy(generatedBy);
        t.setStatus(TripStatus.PLANNED);
        String msg = "Itinerary ready (" + generatedBy + ")."
                + (swaps > 0 ? " " + swaps + " stop" + (swaps == 1 ? " was" : "s were") + " swapped for cheaper options to fit the budget." : "");
        return new ActionResult(dto(t), msg);
    }

    @Transactional
    public ActionResult regenerateDay(long userId, long tripId, int dayNumber) {
        Trip t = load(userId, tripId);
        ItineraryDay day = dayByNumber(t, dayNumber);
        List<Place> candidates = candidates(t);
        Set<Long> usedElsewhere = t.getDays().stream().filter(d -> d != day)
                .flatMap(d -> d.getStops().stream()).map(s -> s.getPlace().getId()).collect(Collectors.toSet());
        // Also avoid repeating the stops this day had, so the traveller sees a fresh option.
        Set<Long> exclude = new HashSet<>(usedElsewhere);
        day.getStops().forEach(s -> exclude.add(s.getPlace().getId()));
        List<Place> pool = candidates.stream().filter(p -> !usedElsewhere.contains(p.getId())).toList();
        DayPlan plan = ItineraryPlanner.heuristic(pool, wantedCategories(t), 1, t.getPace(),
                t.getTravelStyle() == TravelStyle.BUDGET, center(t), exclude).get(0);
        if (plan.stops().isEmpty()) {
            plan = ItineraryPlanner.heuristic(pool, wantedCategories(t), 1, t.getPace(),
                    t.getTravelStyle() == TravelStyle.BUDGET, center(t), usedElsewhere).get(0);
        }
        day.getStops().clear();
        day.setTheme(plan.theme());
        plan.stops().forEach(sp -> day.getStops().add(newStop(t, day, sp)));
        day.renumber();
        optimiseDay(t, day);
        recalcRoutes(t);
        return new ActionResult(dto(t), "Day " + dayNumber + " has a new plan.");
    }

    /** Swaps outdoor stops on a day for nearby indoor ones. */
    @Transactional
    public ActionResult rainPlan(long userId, long tripId, int dayNumber) {
        Trip t = load(userId, tripId);
        ItineraryDay day = dayByNumber(t, dayNumber);
        List<Place> candidates = candidates(t);
        Set<Long> used = usedPlaceIds(t);
        int swapped = 0;
        for (ItineraryStop s : day.getStops()) {
            Place p = s.getPlace();
            if (p.isIndoor() || p.getCategory().isFood()) continue;
            GeoPoint at = new GeoPoint(p.getLat(), p.getLon());
            Optional<Place> indoor = candidates.stream()
                    .filter(c -> c.isIndoor() && !c.getCategory().isFood() && c.getCategory() != PlaceCategory.ACCOMMODATION)
                    .filter(c -> !used.contains(c.getId()))
                    .min(Comparator.comparingDouble(c -> at.distanceMetersTo(new GeoPoint(c.getLat(), c.getLon()))));
            if (indoor.isPresent()) {
                used.add(indoor.get().getId());
                s.setPlace(indoor.get());
                s.setReason("Indoor alternative in case of rain");
                s.setVisitMinutes(ItineraryPlanner.defaultMinutes(indoor.get().getCategory()));
                s.setCostSource(CostSource.ESTIMATE);
                applyCost(t, s);
                swapped++;
            }
        }
        optimiseDay(t, day);
        recalcRoutes(t);
        String msg = swapped == 0 ? "No indoor alternatives were needed or found for day " + dayNumber + "."
                : swapped + " outdoor stop" + (swapped == 1 ? " was" : "s were") + " swapped for indoor places.";
        return new ActionResult(dto(t), msg);
    }

    @Transactional
    public ActionResult optimise(long userId, long tripId, Integer dayNumber) {
        Trip t = load(userId, tripId);
        double before = t.getDays().stream().mapToDouble(d -> d.getRouteDurationS() == null ? 0 : d.getRouteDurationS()).sum();
        for (ItineraryDay d : t.getDays()) {
            if (dayNumber == null || d.getDayNumber() == dayNumber) optimiseDay(t, d);
        }
        recalcRoutes(t);
        double after = t.getDays().stream().mapToDouble(d -> d.getRouteDurationS() == null ? 0 : d.getRouteDurationS()).sum();
        long saved = Math.round((before - after) / 60);
        String msg = saved > 0 ? "Route optimised: about " + saved + " minutes less travel." : "The route was already efficient.";
        return new ActionResult(dto(t), msg);
    }

    /** Replaces the single most expensive stop with a cheaper one nearby. */
    @Transactional
    public ActionResult cheapen(long userId, long tripId) {
        Trip t = load(userId, tripId);
        List<Place> candidates = candidates(t);
        Optional<String> change = swapMostExpensive(t, candidates);
        recalcRoutes(t);
        return new ActionResult(dto(t), change.orElse("No cheaper alternatives were found."));
    }

    @Transactional
    public ActionResult fitBudget(long userId, long tripId) {
        Trip t = load(userId, tripId);
        int swaps = fitToBudget(t, candidates(t));
        BudgetSummary s = budget.summarize(t);
        if (swaps == 0 && s.overBudget()) {
            return new ActionResult(dto(t), "The stay, everyday meals and transport already cost more than the budget, "
                    + "so swapping stops won't fix it. Raise the budget, shorten the trip or change the travel style.");
        }
        String msg = swaps == 0 && !s.overBudget() ? "The plan already fits the budget."
                : swaps + " change" + (swaps == 1 ? "" : "s") + " made." + (s.overBudget()
                ? " It is still over budget: the fixed costs (stay, meals, transport) are higher than the budget." : " The plan now fits.");
        return new ActionResult(dto(t), msg);
    }

    // ---------------------------------------------------------------- editing stops

    @Transactional
    public TripDto addStop(long userId, long tripId, long dayId, AddStopRequest req) {
        Trip t = load(userId, tripId);
        ItineraryDay day = dayById(t, dayId);
        if (day.getStops().size() >= 15) throw ApiException.badRequest("A day can have at most 15 stops");
        Place p = places.get(req.placeId());
        if (p.getCategory() == PlaceCategory.ACCOMMODATION) {
            t.setAccommodation(p);
            t.setIncludeAccommodation(true);
        } else {
            ItineraryStop s = newStop(t, day, new StopPlan(p, "Added by you", ItineraryPlanner.defaultMinutes(p.getCategory())));
            int pos = req.position() == null ? day.getStops().size() : Math.max(0, Math.min(day.getStops().size(), req.position()));
            day.getStops().add(pos, s);
            day.renumber();
        }
        recalcRoutes(t);
        return dto(t);
    }

    @Transactional
    public TripDto removeStop(long userId, long tripId, long stopId) {
        Trip t = load(userId, tripId);
        ItineraryStop s = stopById(t, stopId);
        ItineraryDay day = s.getDay();
        day.getStops().remove(s);
        day.renumber();
        recalcRoutes(t);
        return dto(t);
    }

    @Transactional
    public TripDto reorder(long userId, long tripId, long dayId, ReorderRequest req) {
        Trip t = load(userId, tripId);
        ItineraryDay day = dayById(t, dayId);
        Map<Long, ItineraryStop> byId = day.getStops().stream().collect(Collectors.toMap(ItineraryStop::getId, s -> s));
        if (req.stopIds().size() != byId.size() || !byId.keySet().containsAll(req.stopIds())) {
            throw ApiException.badRequest("The new order must list every stop of the day exactly once");
        }
        List<ItineraryStop> ordered = req.stopIds().stream().map(byId::get).toList();
        day.getStops().clear();
        day.getStops().addAll(ordered);
        day.renumber();
        recalcRoutes(t);
        return dto(t);
    }

    @Transactional
    public TripDto moveStop(long userId, long tripId, long stopId, MoveStopRequest req) {
        Trip t = load(userId, tripId);
        ItineraryStop s = stopById(t, stopId);
        ItineraryDay to = dayById(t, req.toDayId());
        ItineraryDay from = s.getDay();
        if (from == to) {
            from.getStops().remove(s);
        } else {
            // Recreate the stop on the target day: orphan removal deletes the old row.
            from.getStops().remove(s);
            ItineraryStop copy = new ItineraryStop(to, s.getPlace());
            copy.setEstimatedCost(s.getEstimatedCost());
            copy.setCostSource(s.getCostSource());
            copy.setVisitMinutes(s.getVisitMinutes());
            copy.setReason(s.getReason());
            copy.setNotes(s.getNotes());
            s = copy;
        }
        int pos = Math.max(0, Math.min(to.getStops().size(), req.position()));
        to.getStops().add(pos, s);
        from.renumber();
        to.renumber();
        recalcRoutes(t);
        return dto(t);
    }

    @Transactional
    public TripDto updateStop(long userId, long tripId, long stopId, UpdateStopRequest req) {
        Trip t = load(userId, tripId);
        ItineraryStop s = stopById(t, stopId);
        if (req.visitMinutes() != null) s.setVisitMinutes(req.visitMinutes());
        if (req.notes() != null) s.setNotes(req.notes().isBlank() ? null : req.notes().trim());
        if (Boolean.TRUE.equals(req.clearUserCost())) {
            s.setCostSource(CostSource.ESTIMATE);
            applyCost(t, s);
        } else if (req.userCostPerPerson() != null) {
            s.setEstimatedCost(req.userCostPerPerson().setScale(2, java.math.RoundingMode.HALF_UP));
            s.setCostSource(CostSource.USER);
        }
        return dto(t);
    }

    @Transactional
    public TripDto replaceStop(long userId, long tripId, long stopId, ReplaceStopRequest req) {
        Trip t = load(userId, tripId);
        ItineraryStop s = stopById(t, stopId);
        Place p = places.get(req.placeId());
        if (p.getCategory() == PlaceCategory.ACCOMMODATION) throw ApiException.badRequest("Pick an activity or restaurant");
        s.setPlace(p);
        s.setReason("Swapped in by you");
        s.setVisitMinutes(ItineraryPlanner.defaultMinutes(p.getCategory()));
        s.setCostSource(CostSource.ESTIMATE);
        applyCost(t, s);
        recalcRoutes(t);
        return dto(t);
    }

    /** Nearby options for a stop: same kind of place first, cheapest first. */
    @Transactional
    public List<PlaceDto> alternatives(long userId, long tripId, long stopId, boolean cheaperOnly) {
        Trip t = load(userId, tripId);
        ItineraryStop s = stopById(t, stopId);
        Place current = s.getPlace();
        Set<PlaceCategory> cats = current.getCategory().isFood() ? EnumSet.of(PlaceCategory.RESTAURANT)
                : EnumSet.of(current.getCategory(), PlaceCategory.ATTRACTION, PlaceCategory.CULTURE, PlaceCategory.NATURE, PlaceCategory.BEACH);
        GeoPoint at = new GeoPoint(current.getLat(), current.getLon());
        List<Place> nearby = places.fetchAround(at.lat(), at.lon(), 4.0, cats, 150);
        Set<Long> used = usedPlaceIds(t);
        BigDecimal currentCost = s.getEstimatedCost() == null ? BigDecimal.ZERO : s.getEstimatedCost();
        return nearby.stream()
                .filter(p -> !used.contains(p.getId()))
                .map(p -> PlaceDto.of(p, costs.estimate(p, t.getTravelStyle(), t.getCurrency()),
                        Math.round(at.distanceMetersTo(new GeoPoint(p.getLat(), p.getLon())) / 100.0) / 10.0))
                .filter(p -> !cheaperOnly || p.estimatedCost().amount().compareTo(currentCost) < 0)
                .sorted(Comparator.comparing((PlaceDto p) -> !p.category().equals(current.getCategory().name()))
                        .thenComparing(p -> p.estimatedCost().amount())
                        .thenComparing(PlaceDto::distanceKm))
                .limit(12)
                .toList();
    }

    @Transactional
    public TripDto setAccommodation(long userId, long tripId, Long placeId) {
        Trip t = load(userId, tripId);
        if (placeId == null) {
            t.setAccommodation(null);
        } else {
            Place p = places.get(placeId);
            if (p.getCategory() != PlaceCategory.ACCOMMODATION) throw ApiException.badRequest("That place is not accommodation");
            t.setAccommodation(p);
            t.setIncludeAccommodation(true);
        }
        recalcRoutes(t);
        return dto(t);
    }

    @Transactional(readOnly = true)
    public WeatherDto weather(long userId, long tripId) {
        Trip t = load(userId, tripId);
        if (t.getStartDate() == null) {
            return new WeatherDto(false, "Add travel dates to see a forecast.", List.of());
        }
        List<WeatherClient.DailyForecast> forecast = weather.forecast(t.getDestLat(), t.getDestLon());
        if (forecast.isEmpty()) {
            return new WeatherDto(false, "The weather service is not available right now.", List.of());
        }
        Map<LocalDate, WeatherClient.DailyForecast> byDate = forecast.stream()
                .collect(Collectors.toMap(WeatherClient.DailyForecast::date, f -> f, (a, b) -> a));
        LocalDate first = forecast.get(0).date();
        LocalDate last = forecast.get(forecast.size() - 1).date();
        List<DayWeatherDto> days = new ArrayList<>();
        for (ItineraryDay d : t.getDays()) {
            LocalDate date = t.getStartDate().plusDays(d.getDayNumber() - 1L);
            WeatherClient.DailyForecast f = byDate.get(date);
            if (f == null) {
                days.add(new DayWeatherDto(d.getDayNumber(), date, "No forecast yet", null, null, null, false, List.of()));
                continue;
            }
            List<String> advice = new ArrayList<>();
            List<String> outdoor = d.getStops().stream().filter(s -> !s.getPlace().isIndoor() && !s.getPlace().getCategory().isFood())
                    .map(s -> s.getPlace().getName()).toList();
            if (f.wet() && !outdoor.isEmpty()) {
                advice.add("Rain is likely. Outdoor stops: " + String.join(", ", outdoor) + ". Try the rain plan for indoor options.");
            }
            if (f.tempMaxC() >= 32) advice.add("Hot day: plan outdoor stops for the morning and carry water.");
            if (f.tempMaxC() <= 10) advice.add("Cold day: pack warm layers.");
            days.add(new DayWeatherDto(d.getDayNumber(), date, f.summary(), f.tempMaxC(), f.tempMinC(),
                    f.precipitationProbability(), f.wet(), advice));
        }
        String coverage = "Open-Meteo forecast, available for " + first + " to " + last
                + ". Days outside that range have no forecast yet.";
        return new WeatherDto(true, coverage, days);
    }

    // ---------------------------------------------------------------- shared with other services

    @Transactional(readOnly = true)
    public Trip loadForAssistant(long userId, long tripId) {
        Trip t = load(userId, tripId);
        t.getDays().forEach(d -> d.getStops().size());
        return t;
    }

    public Trip load(long userId, long tripId) {
        return trips.findByIdAndUserId(tripId, userId).orElseThrow(() -> ApiException.notFound("Trip"));
    }

    // ---------------------------------------------------------------- internals

    /** Flushes first so new days and stops have ids in the response. */
    private TripDto dto(Trip t) {
        trips.saveAndFlush(t);
        return mapper.toDto(t, false);
    }

    List<Place> candidates(Trip t) {
        if (t.getDestLat() == null) throw ApiException.badRequest("This trip has no map location");
        Set<PlaceCategory> cats = EnumSet.copyOf(wantedCategories(t));
        cats.add(PlaceCategory.RESTAURANT);
        cats.add(PlaceCategory.ATTRACTION);
        cats.add(PlaceCategory.CULTURE);
        if (t.isIncludeAccommodation()) cats.add(PlaceCategory.ACCOMMODATION);
        List<Place> found = places.fetchAround(t.getDestLat(), t.getDestLon(), null, cats, 400);
        if (found.stream().noneMatch(p -> !p.getCategory().isFood() && p.getCategory() != PlaceCategory.ACCOMMODATION)) {
            throw ApiException.badRequest("OpenStreetMap has too few places around " + t.getDestination()
                    + " to plan a trip. Try a larger town or city nearby.");
        }
        return found;
    }

    static Set<PlaceCategory> wantedCategories(Trip t) {
        Set<PlaceCategory> wanted = EnumSet.noneOf(PlaceCategory.class);
        t.interestList().forEach(i -> wanted.addAll(PlaceCategory.forInterest(i)));
        if (wanted.isEmpty()) wanted.addAll(EnumSet.of(PlaceCategory.ATTRACTION, PlaceCategory.CULTURE, PlaceCategory.NATURE));
        return wanted;
    }

    private List<Place> shortlist(List<Place> candidates, Set<PlaceCategory> wanted, GeoPoint center) {
        List<Place> activities = candidates.stream()
                .filter(p -> !p.getCategory().isFood() && p.getCategory() != PlaceCategory.ACCOMMODATION)
                .sorted(Comparator.comparingDouble(p -> -ItineraryPlanner.score(p, wanted, center)))
                .limit(MAX_AI_ACTIVITY_CANDIDATES).toList();
        List<Place> food = candidates.stream().filter(p -> p.getCategory().isFood())
                .sorted(Comparator.comparingDouble(p -> -ItineraryPlanner.score(p, Set.of(PlaceCategory.RESTAURANT), center)))
                .limit(MAX_AI_FOOD_CANDIDATES).toList();
        List<Place> out = new ArrayList<>(activities);
        out.addAll(food);
        return out;
    }

    private String describeCost(Trip t, Place p) {
        CostEstimate c = costs.estimate(p, t.getTravelStyle(), t.getCurrency());
        return switch (c.source()) {
            case FREE -> "free";
            case LISTED -> Currencies.format(c.amount(), t.getCurrency()) + " (listed)";
            default -> c.amount().signum() == 0 ? "usually free" : "about " + Currencies.format(c.amount(), t.getCurrency());
        };
    }

    private void rebuildDays(Trip t, List<DayPlan> plan) {
        t.getDays().clear();
        trips.flush();
        for (int i = 0; i < plan.size(); i++) {
            ItineraryDay day = new ItineraryDay(t, i + 1);
            day.setTheme(plan.get(i).theme());
            for (StopPlan sp : plan.get(i).stops()) {
                day.getStops().add(newStop(t, day, sp));
            }
            day.renumber();
            t.getDays().add(day);
            optimiseDay(t, day);
        }
        assignDates(t);
    }

    private ItineraryStop newStop(Trip t, ItineraryDay day, StopPlan sp) {
        ItineraryStop s = new ItineraryStop(day, sp.place());
        s.setReason(sp.reason());
        s.setVisitMinutes(sp.visitMinutes() <= 0 ? ItineraryPlanner.defaultMinutes(sp.place().getCategory()) : sp.visitMinutes());
        s.setCostSource(CostSource.ESTIMATE);
        applyCost(t, s);
        return s;
    }

    private void applyCost(Trip t, ItineraryStop s) {
        if (s.getCostSource() == CostSource.USER) return;
        CostEstimate c = costs.estimate(s.getPlace(), t.getTravelStyle(), t.getCurrency());
        s.setEstimatedCost(c.amount());
        s.setCostSource(c.source());
    }

    private void refreshCosts(Trip t) {
        t.getDays().forEach(d -> d.getStops().forEach(s -> applyCost(t, s)));
    }

    private void convertUserCosts(Trip t, String newCurrency) {
        for (ItineraryDay d : t.getDays()) {
            for (ItineraryStop s : d.getStops()) {
                if (s.getCostSource() == CostSource.USER && s.getEstimatedCost() != null) {
                    s.setEstimatedCost(Currencies.fromZar(Currencies.toZar(s.getEstimatedCost(), t.getCurrency()), newCurrency));
                }
            }
        }
    }

    private void assignDates(Trip t) {
        for (ItineraryDay d : t.getDays()) {
            d.setDate(t.getStartDate() == null ? null : t.getStartDate().plusDays(d.getDayNumber() - 1L));
        }
    }

    private void resizeDays(Trip t, int newCount) {
        t.setDurationDays(newCount);
        if (t.getDays().isEmpty()) return;
        while (t.getDays().size() > newCount) {
            t.getDays().remove(t.getDays().size() - 1);
        }
        while (t.getDays().size() < newCount) {
            ItineraryDay d = new ItineraryDay(t, t.getDays().size() + 1);
            d.setTheme("Free day");
            t.getDays().add(d);
        }
    }

    private void chooseAccommodation(Trip t, List<Place> candidates) {
        if (!t.isIncludeAccommodation()) {
            t.setAccommodation(null);
            return;
        }
        List<Place> stops = t.getDays().stream().flatMap(d -> d.getStops().stream()).map(ItineraryStop::getPlace).toList();
        GeoPoint mid = ItineraryPlanner.centroid(stops, center(t));
        candidates.stream().filter(p -> p.getCategory() == PlaceCategory.ACCOMMODATION)
                .min(Comparator.comparingDouble(p -> mid.distanceMetersTo(new GeoPoint(p.getLat(), p.getLon()))))
                .ifPresent(t::setAccommodation);
    }

    /**
     * Orders a day's activities to cut travel, then places meals at meal times: lunch in the middle of the day
     * and dinner at the end.
     */
    private void optimiseDay(Trip t, ItineraryDay day) {
        if (day.getStops().size() < 2) return;
        List<ItineraryStop> activities = day.getStops().stream().filter(s -> !s.getPlace().getCategory().isFood()).toList();
        List<ItineraryStop> meals = new ArrayList<>(day.getStops().stream().filter(s -> s.getPlace().getCategory().isFood()).toList());
        GeoPoint start = t.getAccommodation() == null ? null
                : new GeoPoint(t.getAccommodation().getLat(), t.getAccommodation().getLon());
        List<GeoPoint> pts = activities.stream().map(s -> point(s.getPlace())).toList();
        List<ItineraryStop> ordered = new ArrayList<>(RouteOptimizer.order(start, pts).stream().map(activities::get).toList());
        if (!meals.isEmpty()) {
            int lunchAt = (ordered.size() + 1) / 2;
            GeoPoint near = ordered.isEmpty() ? null : point(ordered.get(Math.max(0, lunchAt - 1)).getPlace());
            ItineraryStop lunch = near == null ? meals.get(0)
                    : meals.stream().min(Comparator.comparingDouble(m -> near.distanceMetersTo(point(m.getPlace())))).orElseThrow();
            meals.remove(lunch);
            ordered.add(lunchAt, lunch);
            ordered.addAll(meals);
        }
        day.getStops().clear();
        day.getStops().addAll(ordered);
        day.renumber();
    }

    private static GeoPoint point(Place p) {
        return new GeoPoint(p.getLat(), p.getLon());
    }

    /** Fetches road routes for every day and stores the distance and time of each leg. */
    void recalcRoutes(Trip t) {
        String profile = t.getTransport().routingProfile();
        Place stay = t.getAccommodation();
        for (ItineraryDay day : t.getDays()) {
            List<GeoPoint> pts = new ArrayList<>();
            if (stay != null) pts.add(new GeoPoint(stay.getLat(), stay.getLon()));
            day.getStops().forEach(s -> pts.add(new GeoPoint(s.getPlace().getLat(), s.getPlace().getLon())));
            day.getStops().forEach(s -> {
                s.setDistanceMFromPrev(null);
                s.setDurationSFromPrev(null);
            });
            if (pts.size() < 2) {
                day.setRouteDistanceM(pts.isEmpty() ? null : 0.0);
                day.setRouteDurationS(pts.isEmpty() ? null : 0.0);
                day.setRouteGeometry(null);
                day.setRouteSource(null);
                continue;
            }
            RouteResult r = routing.route(pts, profile);
            day.setRouteDistanceM(r.distanceMeters());
            day.setRouteDurationS(r.durationSeconds());
            day.setRouteGeometry(mapper.geometryJson(r.geometry()));
            day.setRouteSource(r.source());
            int offset = stay != null ? 0 : 1;
            for (int i = 0; i < r.legs().size(); i++) {
                int stopIndex = i + offset;
                if (stopIndex < day.getStops().size()) {
                    day.getStops().get(stopIndex).setDistanceMFromPrev(r.legs().get(i).distanceMeters());
                    day.getStops().get(stopIndex).setDurationSFromPrev(r.legs().get(i).durationSeconds());
                }
            }
        }
    }

    /** Swaps expensive stops for cheaper nearby ones until the plan fits, or nothing more can be done. */
    int fitToBudget(Trip t, List<Place> candidates) {
        // If the stay, base meals and transport alone are over budget, swapping stops cannot fix it.
        if (budget.fixedCosts(t, totalRouteKm(t)).compareTo(t.getTotalBudget()) >= 0) return 0;
        int swaps = 0;
        for (int i = 0; i < 25 && budget.summarize(t).overBudget(); i++) {
            if (swapMostExpensive(t, candidates).isEmpty()) break;
            swaps++;
        }
        if (swaps > 0) recalcRoutes(t);
        return swaps;
    }

    private Optional<String> swapMostExpensive(Trip t, List<Place> candidates) {
        Set<Long> used = usedPlaceIds(t);
        List<ItineraryStop> byCost = t.getDays().stream().flatMap(d -> d.getStops().stream())
                .filter(s -> s.getCostSource() != CostSource.USER && s.getEstimatedCost() != null && s.getEstimatedCost().signum() > 0)
                .sorted(Comparator.comparing(ItineraryStop::getEstimatedCost).reversed())
                .toList();
        for (ItineraryStop s : byCost) {
            Place cur = s.getPlace();
            GeoPoint at = new GeoPoint(cur.getLat(), cur.getLon());
            BigDecimal curCost = s.getEstimatedCost();
            Optional<Place> cheaper = candidates.stream()
                    .filter(p -> !used.contains(p.getId()) && p.getCategory() != PlaceCategory.ACCOMMODATION)
                    .filter(p -> p.getCategory().isFood() == cur.getCategory().isFood())
                    .filter(p -> costs.estimate(p, t.getTravelStyle(), t.getCurrency()).amount().compareTo(curCost) < 0)
                    .min(Comparator.comparingDouble((Place p) -> p.getCategory() == cur.getCategory() ? 0 : 1)
                            .thenComparingDouble(p -> at.distanceMetersTo(new GeoPoint(p.getLat(), p.getLon()))));
            if (cheaper.isPresent()) {
                Place p = cheaper.get();
                String oldName = cur.getName();
                s.setPlace(p);
                s.setReason("Cheaper alternative to " + oldName);
                s.setVisitMinutes(ItineraryPlanner.defaultMinutes(p.getCategory()));
                s.setCostSource(CostSource.ESTIMATE);
                applyCost(t, s);
                return Optional.of("Swapped " + oldName + " for " + p.getName() + ", which is cheaper.");
            }
        }
        // Nothing cheaper to swap in: drop the most expensive paid activity instead.
        // Paid activities go first; restaurant meals only as a last resort (everyday meals are already budgeted).
        Optional<ItineraryStop> drop = byCost.stream().filter(s -> !s.getPlace().getCategory().isFood()).findFirst()
                .or(() -> byCost.stream().findFirst());
        if (drop.isPresent()) {
            ItineraryStop s = drop.get();
            s.getDay().getStops().remove(s);
            s.getDay().renumber();
            return Optional.of("Removed " + s.getPlace().getName() + " to save money.");
        }
        return Optional.empty();
    }

    private static double totalRouteKm(Trip t) {
        return t.getDays().stream().mapToDouble(d -> d.getRouteDistanceM() == null ? 0 : d.getRouteDistanceM()).sum() / 1000.0;
    }

    private Set<Long> usedPlaceIds(Trip t) {
        return t.getDays().stream().flatMap(d -> d.getStops().stream()).map(s -> s.getPlace().getId())
                .collect(Collectors.toCollection(HashSet::new));
    }

    private ItineraryDay dayByNumber(Trip t, int n) {
        return t.getDays().stream().filter(d -> d.getDayNumber() == n).findFirst()
                .orElseThrow(() -> ApiException.notFound("Day " + n));
    }

    private ItineraryDay dayById(Trip t, long id) {
        return t.getDays().stream().filter(d -> d.getId().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Day"));
    }

    private ItineraryStop stopById(Trip t, long id) {
        return t.getDays().stream().flatMap(d -> d.getStops().stream()).filter(s -> s.getId().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Stop"));
    }

    private static GeoPoint center(Trip t) {
        return t.getDestLat() == null ? null : new GeoPoint(t.getDestLat(), t.getDestLon());
    }

    private static String joinInterests(List<String> interests) {
        if (interests == null) return null;
        return interests.stream().map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).distinct()
                .collect(Collectors.joining(","));
    }

    private static String defaultSummary(Trip t, List<DayPlan> plan) {
        long stops = plan.stream().mapToLong(d -> d.stops().size()).sum();
        return "A " + t.getDurationDays() + "-day plan for " + t.getDestination().split(",")[0] + " with " + stops
                + " stops chosen from OpenStreetMap places that match your interests ("
                + (t.interestList().isEmpty() ? "general sightseeing" : String.join(", ", t.interestList()))
                + "). Each day stays in one area to keep travel short, and costs are checked against your budget.";
    }
}

package com.travelmind.trip;

import com.travelmind.geo.GeoPoint;
import com.travelmind.place.Place;
import com.travelmind.place.PlaceCategory;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Builds a day-by-day plan from real candidate places. It is used on its own when no AI is available, and to
 * check and complete what the AI proposes: the AI may only pick from candidates, never invent places.
 */
public final class ItineraryPlanner {
    private ItineraryPlanner() {}

    public record StopPlan(Place place, String reason, int visitMinutes) {}

    public record DayPlan(String theme, List<StopPlan> stops) {}

    /** What the AI proposed, by candidate id. */
    public record Proposal(String summary, List<ProposedDay> days) {}

    public record ProposedDay(String theme, List<ProposedStop> stops) {}

    public record ProposedStop(long placeId, String reason, Integer visitMinutes) {}

    public static int defaultMinutes(PlaceCategory c) {
        return switch (c) {
            case ATTRACTION -> 60;
            case CULTURE -> 90;
            case NATURE, BEACH -> 120;
            case RESTAURANT -> 75;
            case NIGHTLIFE -> 90;
            case SHOPPING -> 75;
            case ADVENTURE -> 150;
            case ACCOMMODATION -> 0;
        };
    }

    public static double score(Place p, Set<PlaceCategory> wanted, GeoPoint center) {
        double s = wanted.contains(p.getCategory()) ? 3 : 0;
        if (p.getWikidata() != null) s += 1.5;
        if (p.getImageUrl() != null) s += 1;
        if (p.getWebsite() != null) s += 0.5;
        if (p.getDescription() != null) s += 1.0;
        if (p.getOpeningHours() != null) s += 0.3;
        if (center != null) s -= 0.08 * center.distanceMetersTo(new GeoPoint(p.getLat(), p.getLon())) / 1000.0;
        return s;
    }

    /** Heuristic plan: best-scoring activities, grouped into days by area, plus meals near each day's stops. */
    public static List<DayPlan> heuristic(List<Place> candidates, Set<PlaceCategory> wanted, int days, Pace pace,
                                          boolean budgetStyle, GeoPoint center, Set<Long> exclude) {
        List<Place> ranked = candidates.stream()
                .filter(p -> !p.getCategory().isFood() && p.getCategory() != PlaceCategory.ACCOMMODATION)
                .filter(p -> !exclude.contains(p.getId()))
                .sorted(Comparator.comparingDouble((Place p) -> -score(p, wanted, center)))
                .toList();
        List<Place> activities = pickVaried(ranked, wanted, days * pace.activitiesPerDay());
        List<List<Place>> groups = groupByArea(activities, days, center);

        Set<Long> used = new HashSet<>(exclude);
        activities.forEach(p -> used.add(p.getId()));
        List<Place> restaurants = candidates.stream().filter(p -> p.getCategory().isFood()).toList();
        int mealsPerDay = budgetStyle ? 1 : 2;

        List<DayPlan> out = new ArrayList<>();
        for (List<Place> group : groups) {
            List<StopPlan> stops = new ArrayList<>();
            group.forEach(p -> stops.add(new StopPlan(p, reasonFor(p, wanted), defaultMinutes(p.getCategory()))));
            GeoPoint dayCenter = centroid(group, center);
            for (int m = 0; m < mealsPerDay; m++) {
                Place meal = nearestUnused(restaurants, dayCenter, used);
                if (meal == null) break;
                used.add(meal.getId());
                stops.add(new StopPlan(meal, "A meal stop close to the day's route",
                        defaultMinutes(PlaceCategory.RESTAURANT)));
            }
            out.add(new DayPlan(themeFor(group), stops));
        }
        while (out.size() < days) {
            out.add(new DayPlan("Free day", new ArrayList<>()));
        }
        return out;
    }

    /**
     * Checks an AI proposal: drops unknown or repeated places, caps stops per day, and fills empty days with the
     * heuristic plan. Returns null if nothing usable is left, so the caller can fall back entirely.
     */
    public static List<DayPlan> fromProposal(Proposal proposal, List<Place> candidates, Set<PlaceCategory> wanted,
                                             int days, Pace pace, boolean budgetStyle, GeoPoint center) {
        if (proposal == null || proposal.days() == null) return null;
        Map<Long, Place> byId = candidates.stream().collect(Collectors.toMap(Place::getId, Function.identity(), (a, b) -> a));
        Set<Long> used = new HashSet<>();
        int maxStops = pace.activitiesPerDay() + 3;
        List<DayPlan> out = new ArrayList<>();
        int valid = 0;
        for (int d = 0; d < Math.min(days, proposal.days().size()); d++) {
            ProposedDay pd = proposal.days().get(d);
            List<StopPlan> stops = new ArrayList<>();
            if (pd != null && pd.stops() != null) {
                for (ProposedStop ps : pd.stops()) {
                    Place p = byId.get(ps.placeId());
                    if (p == null || p.getCategory() == PlaceCategory.ACCOMMODATION || !used.add(p.getId())) continue;
                    if (stops.size() >= maxStops) break;
                    int minutes = ps.visitMinutes() == null ? defaultMinutes(p.getCategory())
                            : Math.max(15, Math.min(480, ps.visitMinutes()));
                    stops.add(new StopPlan(p, truncate(ps.reason(), 480), minutes));
                    valid++;
                }
            }
            String theme = pd == null || pd.theme() == null || pd.theme().isBlank() ? themeFor(stops.stream().map(StopPlan::place).toList())
                    : truncate(pd.theme(), 190);
            out.add(new DayPlan(theme, stops));
        }
        if (valid == 0) return null;
        while (out.size() < days) {
            out.add(new DayPlan("Free day", new ArrayList<>()));
        }
        for (int d = 0; d < out.size(); d++) {
            if (out.get(d).stops().isEmpty()) {
                List<DayPlan> fill = heuristic(candidates, wanted, 1, pace, budgetStyle, center, used);
                fill.get(0).stops().forEach(s -> used.add(s.place().getId()));
                out.set(d, fill.get(0));
            }
        }
        return out;
    }

    /**
     * Takes the best place of each wanted category in turn, so "nature and beaches" really gets a beach
     * even in a city centre full of museums, then fills any spare slots with the best of the rest.
     */
    static List<Place> pickVaried(List<Place> ranked, Set<PlaceCategory> wanted, int count) {
        Map<PlaceCategory, Deque<Place>> byCat = new LinkedHashMap<>();
        for (Place p : ranked) {
            if (wanted.contains(p.getCategory())) byCat.computeIfAbsent(p.getCategory(), c -> new ArrayDeque<>()).add(p);
        }
        List<Place> out = new ArrayList<>();
        Set<Long> taken = new HashSet<>();
        while (out.size() < count && !byCat.isEmpty()) {
            Iterator<Deque<Place>> it = byCat.values().iterator();
            while (it.hasNext() && out.size() < count) {
                Deque<Place> q = it.next();
                Place p = q.poll();
                if (taken.add(p.getId())) out.add(p);
                if (q.isEmpty()) it.remove();
            }
        }
        for (Place p : ranked) {
            if (out.size() >= count) break;
            if (taken.add(p.getId())) out.add(p);
        }
        return out;
    }

    /** Splits places into k groups by direction from the centre, so each day stays in one area. */
    static List<List<Place>> groupByArea(List<Place> places, int k, GeoPoint center) {
        GeoPoint c = center != null ? center : centroid(places, new GeoPoint(0, 0));
        List<Place> sorted = new ArrayList<>(places);
        sorted.sort(Comparator.comparingDouble(p -> Math.atan2(p.getLat() - c.lat(), p.getLon() - c.lon())));
        List<List<Place>> groups = new ArrayList<>();
        int size = (int) Math.ceil(sorted.size() / (double) Math.max(1, k));
        for (int i = 0; i < k; i++) {
            int from = Math.min(sorted.size(), i * size);
            int to = Math.min(sorted.size(), from + size);
            groups.add(new ArrayList<>(sorted.subList(from, to)));
        }
        return groups;
    }

    public static GeoPoint centroid(List<Place> places, GeoPoint fallback) {
        if (places.isEmpty()) return fallback;
        double lat = places.stream().mapToDouble(Place::getLat).average().orElse(0);
        double lon = places.stream().mapToDouble(Place::getLon).average().orElse(0);
        return new GeoPoint(lat, lon);
    }

    static Place nearestUnused(List<Place> pool, GeoPoint from, Set<Long> used) {
        Place best = null;
        double bestD = Double.MAX_VALUE;
        for (Place p : pool) {
            if (used.contains(p.getId())) continue;
            double d = from == null ? 0 : from.distanceMetersTo(new GeoPoint(p.getLat(), p.getLon()));
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    public static String themeFor(List<Place> places) {
        if (places.isEmpty()) return "Free day";
        Map<PlaceCategory, Long> counts = places.stream().collect(Collectors.groupingBy(Place::getCategory, Collectors.counting()));
        PlaceCategory top = Collections.max(counts.entrySet(), Map.Entry.comparingByValue()).getKey();
        return switch (top) {
            case CULTURE -> "Museums and history";
            case NATURE -> "Parks and nature";
            case BEACH -> "Beach day";
            case ADVENTURE -> "Adventure and fun";
            case SHOPPING -> "Markets and shopping";
            case NIGHTLIFE -> "Evening out";
            default -> "Sights and highlights";
        };
    }

    static String reasonFor(Place p, Set<PlaceCategory> wanted) {
        String base = wanted.contains(p.getCategory()) ? "Matches your interest in " + p.getCategory().name().toLowerCase(Locale.ROOT)
                : "A popular stop in the area";
        return p.getWikidata() != null ? base + "; a well-known local landmark" : base;
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }
}

package com.travelmind.ai;

import com.travelmind.place.Place;
import com.travelmind.trip.ItineraryPlanner.Proposal;
import com.travelmind.trip.ItineraryPlanner.ProposedDay;
import com.travelmind.trip.ItineraryPlanner.ProposedStop;
import com.travelmind.trip.Trip;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Asks the model to choose and arrange places from a list of real candidates, and reads its JSON answer. */
@Component
public class ItineraryAi {

    private static final Logger log = LoggerFactory.getLogger(ItineraryAi.class);

    static final String SYSTEM = """
            You are TravelMind, a careful travel planner. You build day-by-day itineraries ONLY from the candidate
            places you are given, referring to them by their numeric id. Never invent places, prices, opening hours
            or bookings. Group each day's stops so they are close together, include a lunch and (unless the style is
            BUDGET) a dinner from the RESTAURANT candidates, respect the number of activities per day, and favour free
            or cheaper places when the activity allowance is tight. Reply with JSON only, in exactly this shape:
            {"summary": "2-3 sentences explaining the plan and why it fits the traveller",
             "days": [{"day": 1, "theme": "short theme",
                       "stops": [{"id": 123, "reason": "one short sentence", "minutes": 90}]}]}
            """;

    private final LlmService llm;
    private final ObjectMapper json;

    public ItineraryAi(LlmService llm, ObjectMapper json) {
        this.llm = llm;
        this.json = json;
    }

    public Optional<Proposal> propose(Long userId, Trip trip, List<Place> candidates, BigDecimal activityAllowance,
                                      List<String> perPlaceCosts, int dayCount) {
        if (!llm.isAvailable()) return Optional.empty();
        String prompt = buildPrompt(trip, candidates, activityAllowance, perPlaceCosts, dayCount);
        return llm.complete(userId, "ITINERARY", SYSTEM, prompt, true).flatMap(this::parse);
    }

    static String buildPrompt(Trip trip, List<Place> candidates, BigDecimal allowance, List<String> costs, int dayCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("Destination: ").append(trip.getDestination()).append('\n');
        sb.append("Days to plan: ").append(dayCount).append('\n');
        if (trip.getStartDate() != null) sb.append("Start date: ").append(trip.getStartDate()).append('\n');
        sb.append("Group size: ").append(trip.getGroupSize()).append('\n');
        sb.append("Travel style: ").append(trip.getTravelStyle()).append('\n');
        sb.append("Pace: ").append(trip.getPace()).append(" (").append(trip.getPace().activitiesPerDay())
                .append(" activities per day, plus meals)\n");
        sb.append("Getting around: ").append(trip.getTransport().name().toLowerCase(Locale.ROOT)).append('\n');
        sb.append("Interests: ").append(String.join(", ", trip.interestList())).append('\n');
        sb.append("Allowance for activities and restaurant meals, whole group: ").append(trip.getCurrency()).append(' ')
                .append(allowance.max(BigDecimal.ZERO).toPlainString()).append('\n');
        sb.append("\nCandidates (id | name | category | cost per person | details):\n");
        for (int i = 0; i < candidates.size(); i++) {
            Place p = candidates.get(i);
            sb.append(p.getId()).append(" | ").append(p.getName()).append(" | ").append(p.getCategory())
                    .append(" | ").append(costs.get(i));
            if (p.getCuisine() != null) sb.append(" | cuisine ").append(p.getCuisine());
            if (p.isIndoor()) sb.append(" | indoor");
            if (p.getDescription() != null) {
                String d = p.getDescription();
                sb.append(" | ").append(d.length() > 120 ? d.substring(0, 120) : d);
            }
            sb.append(String.format(Locale.ROOT, " | at %.4f,%.4f%n", p.getLat(), p.getLon()));
        }
        return sb.toString();
    }

    Optional<Proposal> parse(String text) {
        try {
            String cleaned = text.trim();
            int start = cleaned.indexOf('{');
            int end = cleaned.lastIndexOf('}');
            if (start < 0 || end <= start) return Optional.empty();
            JsonNode root = json.readTree(cleaned.substring(start, end + 1));
            List<ProposedDay> days = new ArrayList<>();
            for (JsonNode d : root.path("days")) {
                List<ProposedStop> stops = new ArrayList<>();
                for (JsonNode s : d.path("stops")) {
                    if (!s.path("id").canConvertToLong()) continue;
                    Integer minutes = s.path("minutes").isNumber() ? s.path("minutes").asInt() : null;
                    stops.add(new ProposedStop(s.path("id").asLong(), s.path("reason").asString(null), minutes));
                }
                days.add(new ProposedDay(d.path("theme").asString(null), stops));
            }
            String summary = root.path("summary").asString(null);
            if (summary != null && summary.length() > 3900) summary = summary.substring(0, 3900);
            return Optional.of(new Proposal(summary, days));
        } catch (RuntimeException e) {
            log.warn("Could not read the AI itinerary: {}", e.getMessage());
            return Optional.empty();
        }
    }
}

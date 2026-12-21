package com.travelmind.ai;

import com.travelmind.budget.Currencies;

import com.travelmind.ai.AssistantDtos.*;
import com.travelmind.budget.BudgetCalculator;
import com.travelmind.budget.BudgetSummary;
import com.travelmind.budget.CostSource;
import com.travelmind.trip.ItineraryDay;
import com.travelmind.trip.ItineraryStop;
import com.travelmind.trip.Trip;
import com.travelmind.trip.TripService;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Answers questions about a saved trip, using only the trip's own data. */
@Service
public class AssistantService {

    static final Pattern AMOUNT = Pattern.compile("(?i)(?:R|ZAR|\\$|USD|EUR|€|GBP|£)?\\s*([0-9][0-9 ,]{2,})(?:\\s*(?:rand|zar))?");
    static final Set<String> ACTION_TYPES = Set.of("OPTIMISE", "CHEAPEN", "FIT_BUDGET", "SET_BUDGET", "RAIN_PLAN", "REGENERATE_DAY");

    static final String SYSTEM = """
            You are the TravelMind assistant. Answer questions about the traveller's trip using ONLY the trip data
            provided. Be concise and friendly (at most 120 words). Never invent prices, opening hours or bookings;
            say when something is an estimate or unknown. Write money the way the trip data does (for example R 1,250).
            When a change would help, suggest one action from this list
            instead of claiming you made it: OPTIMISE (reorder stops to cut travel), CHEAPEN (swap the most expensive
            stop for a cheaper one), FIT_BUDGET (swap until the plan fits), SET_BUDGET (needs "amount"),
            RAIN_PLAN (needs "dayNumber"), REGENERATE_DAY (needs "dayNumber").
            Reply with JSON only: {"reply": "...", "actions": [{"type": "...", "label": "button text", "amount": 5000, "dayNumber": 2}]}
            """;

    private final TripService trips;
    private final BudgetCalculator budget;
    private final LlmService llm;
    private final ObjectMapper json;

    public AssistantService(TripService trips, BudgetCalculator budget, LlmService llm, ObjectMapper json) {
        this.trips = trips;
        this.budget = budget;
        this.llm = llm;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public ChatResponse chat(long userId, ChatRequest req) {
        Trip trip = trips.loadForAssistant(userId, req.tripId());
        BudgetSummary b = budget.summarize(trip);
        String context = context(trip, b);
        if (llm.isAvailable()) {
            StringBuilder user = new StringBuilder("TRIP DATA\n").append(context).append("\nCONVERSATION\n");
            if (req.history() != null) {
                for (ChatMessage m : req.history()) {
                    user.append(m.role().equals("assistant") ? "Assistant: " : "Traveller: ").append(m.content()).append('\n');
                }
            }
            user.append("Traveller: ").append(req.message());
            Optional<ChatResponse> ai = llm.complete(userId, "ASSISTANT", SYSTEM, user.toString(), true).flatMap(this::parse);
            if (ai.isPresent()) return ai.get();
        }
        return ruleBased(trip, b, req.message());
    }

    Optional<ChatResponse> parse(String text) {
        try {
            int s = text.indexOf('{');
            int e = text.lastIndexOf('}');
            if (s < 0 || e <= s) return Optional.of(new ChatResponse(text.trim(), List.of(), llm.providerName()));
            JsonNode root = json.readTree(text.substring(s, e + 1));
            String reply = root.path("reply").asString("").trim();
            if (reply.isEmpty()) return Optional.empty();
            List<SuggestedAction> actions = new ArrayList<>();
            for (JsonNode a : root.path("actions")) {
                String type = a.path("type").asString("").toUpperCase(Locale.ROOT);
                if (!ACTION_TYPES.contains(type)) continue;
                BigDecimal amount = a.path("amount").isNumber() ? a.path("amount").decimalValue() : null;
                Integer day = a.path("dayNumber").isNumber() ? a.path("dayNumber").asInt() : null;
                if (type.equals("SET_BUDGET") && (amount == null || amount.signum() <= 0)) continue;
                if ((type.equals("RAIN_PLAN") || type.equals("REGENERATE_DAY")) && day == null) continue;
                actions.add(new SuggestedAction(type, a.path("label").asString(defaultLabel(type, amount, day)), amount, day));
            }
            return Optional.of(new ChatResponse(reply, actions.stream().limit(3).toList(), llm.providerName()));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    /** Simple answers for common questions, used when no AI model is configured or it is unavailable. */
    ChatResponse ruleBased(Trip trip, BudgetSummary b, String message) {
        String m = message.toLowerCase(Locale.ROOT);
        String cur = trip.getCurrency();
        List<SuggestedAction> actions = new ArrayList<>();
        String reply;
        Matcher amount = AMOUNT.matcher(message);
        if ((m.contains("budget") || m.contains("spend")) && amount.find() && (m.contains("change") || m.contains("set")
                || m.contains("adjust") || m.contains("only have") || m.contains("new budget") || m.contains(" to "))) {
            BigDecimal value = new BigDecimal(amount.group(1).replaceAll("[ ,]", ""));
            reply = "I can set the budget to " + Currencies.format(value, cur) + " and then swap stops until the plan fits.";
            actions.add(new SuggestedAction("SET_BUDGET", "Set budget to " + Currencies.format(value, cur), value, null));
        } else if (m.contains("cheap") || m.contains("expensive") || m.contains("save") || m.contains("afford") || m.contains("over budget")) {
            Optional<ItineraryStop> priciest = trip.getDays().stream().flatMap(d -> d.getStops().stream())
                    .filter(s -> s.getEstimatedCost() != null)
                    .max(Comparator.comparing(ItineraryStop::getEstimatedCost));
            reply = "You have planned " + Currencies.format(b.planned(), cur) + " of your "
                    + Currencies.format(b.totalBudget(), cur) + " budget"
                    + (b.overBudget() ? ", which is over by " + Currencies.format(b.remaining().negate(), cur) + "." : ", leaving " + Currencies.format(b.remaining(), cur) + ".")
                    + priciest.map(s -> " The priciest stop is " + s.getPlace().getName() + " (about "
                    + Currencies.format(s.getEstimatedCost(), cur) + " per person).").orElse("");
            actions.add(new SuggestedAction("CHEAPEN", "Swap the priciest stop", null, null));
            if (b.overBudget()) actions.add(new SuggestedAction("FIT_BUDGET", "Fit the plan to my budget", null, null));
        } else if (m.contains("rain") || m.contains("weather") || m.contains("indoor")) {
            int day = dayMentioned(m, trip.getDurationDays());
            reply = "The weather panel shows the forecast for your dates. If it looks wet, I can swap outdoor stops on day "
                    + day + " for indoor places nearby.";
            actions.add(new SuggestedAction("RAIN_PLAN", "Rain plan for day " + day, null, day));
        } else if (m.contains("optim") || m.contains("travel time") || m.contains("reorder") || m.contains("route") || m.contains("faster")) {
            double minutes = trip.getDays().stream().mapToDouble(d -> d.getRouteDurationS() == null ? 0 : d.getRouteDurationS()).sum() / 60;
            reply = "Your plan currently has about " + Math.round(minutes) + " minutes of travel in total. I can reorder the stops to cut that down.";
            actions.add(new SuggestedAction("OPTIMISE", "Optimise my route", null, null));
        } else if (m.contains("restaurant") || m.contains("eat") || m.contains("food") || m.contains("lunch") || m.contains("dinner")) {
            List<String> food = trip.getDays().stream().flatMap(d -> d.getStops().stream())
                    .filter(s -> s.getPlace().getCategory().isFood())
                    .map(s -> s.getPlace().getName() + " (day " + s.getDay().getDayNumber() + ")").limit(6).toList();
            reply = food.isEmpty() ? "There are no restaurants in the plan yet. Use the search on the map and filter by Restaurant to add one."
                    : "Meals in your plan: " + String.join(", ", food) + ". To find a cheaper one near a stop, open the stop and choose \"Cheaper options\".";
        } else if (m.contains("new") || m.contains("different") || m.contains("regenerate") || m.contains("change day")) {
            int day = dayMentioned(m, trip.getDurationDays());
            reply = "I can build a fresh plan for day " + day + " while keeping the other days as they are.";
            actions.add(new SuggestedAction("REGENERATE_DAY", "New plan for day " + day, null, day));
        } else {
            StringBuilder sb = new StringBuilder("Here's your trip at a glance: ");
            for (ItineraryDay d : trip.getDays()) {
                sb.append("Day ").append(d.getDayNumber()).append(" (").append(d.getTheme() == null ? "plan" : d.getTheme()).append("): ")
                        .append(d.getStops().size()).append(" stops. ");
            }
            sb.append("Planned spend is ").append(Currencies.format(b.planned(), cur)).append(" of ")
                    .append(Currencies.format(b.totalBudget(), cur))
                    .append(". Ask me about cheaper options, the route, restaurants or the weather.");
            reply = sb.toString();
        }
        return new ChatResponse(reply, actions, "built-in assistant");
    }

    static int dayMentioned(String m, int maxDay) {
        Matcher d = Pattern.compile("day\\s*(\\d+)").matcher(m);
        if (d.find()) {
            int n = Integer.parseInt(d.group(1));
            if (n >= 1 && n <= maxDay) return n;
        }
        return 1;
    }

    static String context(Trip trip, BudgetSummary b) {
        StringBuilder sb = new StringBuilder();
        sb.append("Destination: ").append(trip.getDestination()).append('\n')
                .append("Days: ").append(trip.getDurationDays()).append(", group of ").append(trip.getGroupSize())
                .append(", style ").append(trip.getTravelStyle()).append(", transport ").append(trip.getTransport()).append('\n');
        if (trip.getStartDate() != null) sb.append("Starts: ").append(trip.getStartDate()).append('\n');
        sb.append("Interests: ").append(String.join(", ", trip.interestList())).append('\n');
        if (trip.getAccommodation() != null) sb.append("Staying at: ").append(trip.getAccommodation().getName()).append('\n');
        String cur = trip.getCurrency();
        sb.append("Budget: ").append(Currencies.format(b.totalBudget(), cur)).append("; planned ").append(Currencies.format(b.planned(), cur))
                .append(" (stay ").append(Currencies.format(b.accommodation(), cur)).append(", food ").append(Currencies.format(b.food(), cur))
                .append(", activities ").append(Currencies.format(b.activities(), cur)).append(", transport ")
                .append(Currencies.format(b.transport(), cur)).append("); remaining ").append(Currencies.format(b.remaining(), cur))
                .append(b.overBudget() ? " OVER BUDGET" : "").append('\n');
        for (ItineraryDay d : trip.getDays()) {
            sb.append("Day ").append(d.getDayNumber());
            if (d.getDate() != null) sb.append(" (").append(d.getDate()).append(')');
            sb.append(" - ").append(d.getTheme() == null ? "" : d.getTheme());
            if (d.getRouteDurationS() != null) sb.append(", travel ").append(Math.round(d.getRouteDurationS() / 60)).append(" min");
            sb.append('\n');
            for (ItineraryStop s : d.getStops()) {
                sb.append("  - ").append(s.getPlace().getName()).append(" [").append(s.getPlace().getCategory()).append(", ")
                        .append(s.getPlace().isIndoor() ? "indoor" : "outdoor").append("] ")
                        .append(s.getEstimatedCost() == null ? "cost unknown" : Currencies.format(s.getEstimatedCost(), cur) + " pp")
                        .append(s.getCostSource() == CostSource.ESTIMATE ? " (estimate)" : "")
                        .append(s.getPlace().getOpeningHours() != null ? ", hours " + s.getPlace().getOpeningHours() : "")
                        .append('\n');
            }
        }
        return sb.toString();
    }

    private static String defaultLabel(String type, BigDecimal amount, Integer day) {
        return switch (type) {
            case "OPTIMISE" -> "Optimise my route";
            case "CHEAPEN" -> "Swap the priciest stop";
            case "FIT_BUDGET" -> "Fit the plan to my budget";
            case "SET_BUDGET" -> "Set budget to " + amount;
            case "RAIN_PLAN" -> "Rain plan for day " + day;
            default -> "New plan for day " + day;
        };
    }
}

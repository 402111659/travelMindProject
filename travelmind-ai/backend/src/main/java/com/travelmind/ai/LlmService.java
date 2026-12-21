package com.travelmind.ai;

import com.travelmind.admin.UsageService;
import com.travelmind.common.RateLimiter;
import com.travelmind.config.AppProperties;
import java.time.Clock;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Picks the configured model, enforces per-user limits and records usage. When no model is configured or the
 * call fails, callers get an empty result and use the built-in planner instead, so the app always works.
 */
@Service
public class LlmService {

    private static final Logger log = LoggerFactory.getLogger(LlmService.class);

    private final LlmClient client;
    private final UsageService usage;
    private final RateLimiter limiter;

    public LlmService(AppProperties props, GeminiClient gemini, OpenAiCompatibleClient openAi, UsageService usage) {
        String provider = props.ai().provider() == null ? "none" : props.ai().provider().trim().toLowerCase();
        this.client = switch (provider) {
            case "gemini" -> gemini.isConfigured() ? gemini : null;
            case "openai-compatible", "groq", "ollama" -> openAi.isConfigured() ? openAi : null;
            default -> null;
        };
        this.usage = usage;
        this.limiter = new RateLimiter(Math.max(1, props.ai().maxRequestsPerUserPerHour()), 3_600_000L, Clock.systemUTC());
        log.info("AI provider: {}", client == null ? "none (built-in planner only)" : client.name());
    }

    public boolean isAvailable() {
        return client != null;
    }

    public String providerName() {
        return client == null ? "built-in planner" : client.name();
    }

    public Optional<String> complete(Long userId, String kind, String system, String user, boolean json) {
        if (client == null) {
            return Optional.empty();
        }
        limiter.check("ai:" + userId, "You've reached the hourly AI limit. Try again later.");
        try {
            String text = client.complete(system, user, json);
            usage.record(userId, kind, client.name(), true, null);
            return Optional.of(text);
        } catch (RuntimeException e) {
            log.warn("AI call failed ({}): {}", client.name(), e.getMessage());
            usage.record(userId, kind, client.name(), false, e.getMessage());
            return Optional.empty();
        }
    }
}

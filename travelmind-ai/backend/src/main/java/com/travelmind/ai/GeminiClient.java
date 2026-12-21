package com.travelmind.ai;

import com.travelmind.config.AppProperties;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Google Gemini API (free tier). Get a key at https://aistudio.google.com/apikey */
@Component
public class GeminiClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);

    private final RestClient http;
    private final AppProperties.Gemini cfg;

    public GeminiClient(@Qualifier("aiRestClient") RestClient http, AppProperties props) {
        this.http = http;
        this.cfg = props.ai().gemini();
    }

    @Override
    public String name() {
        return "gemini:" + (lastModel != null ? lastModel : cfg.model());
    }

    /** The model that answered last, shown in logs and on the admin page. */
    private volatile String lastModel;

    @Override
    public boolean isConfigured() {
        return cfg.apiKey() != null && !cfg.apiKey().isBlank();
    }

    @Override
    public String complete(String system, String user, boolean json) {
        Map<String, Object> generation = json
                ? Map.of("temperature", 0.6, "responseMimeType", "application/json")
                : Map.of("temperature", 0.7);
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", user)))),
                "generationConfig", generation);
        // Google often answers 503 "high demand" or 429 on the free tier. An overloaded model hands over to the
        // next one in the list straight away; other errors get one more try first. So the user still gets an AI answer.
        List<String> models = cfg.models();
        RuntimeException last = null;
        JsonNode res = null;
        outer:
        for (String model : models) {
            for (int attempt = 1; attempt <= 2; attempt++) {
                try {
                    res = http.post()
                            .uri(cfg.baseUrl() + "/models/" + model + ":generateContent")
                            .header("x-goog-api-key", cfg.apiKey())
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(body)
                            .retrieve()
                            .body(JsonNode.class);
                    lastModel = model;
                    break outer;
                } catch (HttpStatusCodeException e) {
                    int status = e.getStatusCode().value();
                    last = new IllegalStateException("Gemini " + model + " answered HTTP " + status + ": " + message(e), e);
                    log.warn("{}", last.getMessage());
                    if (status == 400 || status == 401 || status == 403) throw last; // bad key or request: no point retrying
                    // 404: model not available for this key. 503: model overloaded, a lighter one usually answers at once.
                    // 429: this model's free quota is used up (Gemini counts it per model), so the next model may still have quota.
                    if (status == 404 || status == 503 || status == 429) break;
                    if (attempt == 1) pause(800);
                } catch (ResourceAccessException e) {
                    last = new IllegalStateException("Gemini " + model + " could not be reached: " + e.getMessage(), e);
                    log.warn("{}", last.getMessage());
                    break;
                }
            }
        }
        if (res == null) throw last != null ? last : new IllegalStateException("No Gemini model configured");
        StringBuilder text = new StringBuilder();
        if (res != null) {
            for (JsonNode part : res.path("candidates").path(0).path("content").path("parts")) {
                text.append(part.path("text").asString(""));
            }
        }
        if (text.isEmpty()) {
            throw new IllegalStateException("Gemini returned no text");
        }
        return text.toString();
    }

    private static String message(HttpStatusCodeException e) {
        String body = e.getResponseBodyAsString();
        int i = body.indexOf("\"message\"");
        if (i < 0) return body.length() > 200 ? body.substring(0, 200) : body;
        int start = body.indexOf('"', body.indexOf(':', i) + 1) + 1;
        int end = body.indexOf('"', start);
        return start > 0 && end > start ? body.substring(start, end) : body;
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

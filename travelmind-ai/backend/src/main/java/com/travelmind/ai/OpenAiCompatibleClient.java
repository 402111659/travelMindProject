package com.travelmind.ai;

import com.travelmind.config.AppProperties;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Any OpenAI-style chat completions API. Works with Groq's free tier and with a local Ollama model,
 * both of which cost nothing.
 */
@Component
public class OpenAiCompatibleClient implements LlmClient {

    private final RestClient http;
    private final AppProperties.OpenAiCompatible cfg;

    public OpenAiCompatibleClient(RestClient externalRestClient, AppProperties props) {
        this.http = externalRestClient;
        this.cfg = props.ai().openaiCompatible();
    }

    @Override
    public String name() {
        return "openai-compatible:" + cfg.model();
    }

    @Override
    public boolean isConfigured() {
        return cfg.baseUrl() != null && !cfg.baseUrl().isBlank();
    }

    @Override
    public String complete(String system, String user, boolean json) {
        Map<String, Object> body = new HashMap<>();
        body.put("model", cfg.model());
        body.put("temperature", 0.6);
        body.put("messages", List.of(Map.of("role", "system", "content", system), Map.of("role", "user", "content", user)));
        if (json) {
            body.put("response_format", Map.of("type", "json_object"));
        }
        RestClient.RequestBodySpec req = http.post()
                .uri(cfg.baseUrl() + "/chat/completions")
                .contentType(MediaType.APPLICATION_JSON);
        if (cfg.apiKey() != null && !cfg.apiKey().isBlank()) {
            req = req.header("Authorization", "Bearer " + cfg.apiKey());
        }
        JsonNode res = req.body(body).retrieve().body(JsonNode.class);
        String text = res == null ? "" : res.path("choices").path(0).path("message").path("content").asString("");
        if (text.isBlank()) {
            throw new IllegalStateException("The model returned no text");
        }
        return text;
    }
}

package com.travelmind.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "travelmind")
public record AppProperties(
        String frontendUrl,
        String corsOrigins,
        Jwt jwt,
        String adminEmail,
        String userAgent,
        Ai ai,
        Geo geo) {

    public record Jwt(String secret, int ttlHours) {}

    public record Ai(String provider, Gemini gemini, OpenAiCompatible openaiCompatible, int maxRequestsPerUserPerHour) {}

    public record Gemini(String apiKey, String model, String baseUrl, java.util.List<String> fallbackModels) {

        /** The main model first, then the backups, without repeats. */
        public java.util.List<String> models() {
            java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
            if (model != null && !model.isBlank()) all.add(model.trim());
            if (fallbackModels != null) fallbackModels.stream().map(String::trim).filter(m -> !m.isEmpty()).forEach(all::add);
            return java.util.List.copyOf(all);
        }
    }

    public record OpenAiCompatible(String baseUrl, String apiKey, String model) {}

    public record Geo(String nominatimUrl, String overpassUrl, java.util.List<String> overpassMirrors, String osrmUrl,
                      String osrmFootUrl, String osrmCarMirrorUrl, String openMeteoUrl, double searchRadiusKm, Integer placeCacheDays,
                      Boolean seedPlaces, Boolean liveTopUp, String tilesUrl) {

        public java.util.List<String> overpassEndpoints() {
            java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
            if (overpassUrl != null && !overpassUrl.isBlank()) all.add(overpassUrl.trim());
            if (overpassMirrors != null) overpassMirrors.stream().map(String::trim).filter(u -> !u.isEmpty()).forEach(all::add);
            return java.util.List.copyOf(all);
        }

        public boolean seedEnabled() { return seedPlaces == null || seedPlaces; }

        public boolean topUpEnabled() { return liveTopUp == null || liveTopUp; }

        public int cacheDays() { return placeCacheDays == null ? 14 : Math.max(0, placeCacheDays); }
    }
}

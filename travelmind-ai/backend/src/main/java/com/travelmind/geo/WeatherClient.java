package com.travelmind.geo;

import com.travelmind.config.AppProperties;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/** Daily forecasts from Open-Meteo (free, no key). Forecasts only reach about 16 days ahead. */
@Component
public class WeatherClient {

    private static final Logger log = LoggerFactory.getLogger(WeatherClient.class);

    public record DailyForecast(LocalDate date, double tempMaxC, double tempMinC, double precipitationMm,
                                int precipitationProbability, int weatherCode, String summary, boolean wet) {}

    private final RestClient http;
    private final AppProperties props;

    public WeatherClient(RestClient externalRestClient, AppProperties props) {
        this.http = externalRestClient;
        this.props = props;
    }

    @Cacheable(cacheNames = "weather")
    public List<DailyForecast> forecast(double lat, double lon) {
        String uri = UriComponentsBuilder.fromUriString(props.geo().openMeteoUrl())
                .queryParam("latitude", lat)
                .queryParam("longitude", lon)
                .queryParam("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max")
                .queryParam("timezone", "auto")
                .queryParam("forecast_days", 16)
                .build().toUriString();
        try {
            JsonNode d = http.get().uri(uri).retrieve().body(JsonNode.class).path("daily");
            List<DailyForecast> out = new ArrayList<>();
            for (int i = 0; i < d.path("time").size(); i++) {
                int code = d.path("weather_code").path(i).asInt();
                int prob = d.path("precipitation_probability_max").path(i).asInt(0);
                double rain = d.path("precipitation_sum").path(i).asDouble(0);
                out.add(new DailyForecast(LocalDate.parse(d.path("time").path(i).asString()),
                        d.path("temperature_2m_max").path(i).asDouble(), d.path("temperature_2m_min").path(i).asDouble(),
                        rain, prob, code, describe(code), isWet(code, prob, rain)));
            }
            return out;
        } catch (RestClientException | NullPointerException e) {
            log.warn("Weather lookup failed: {}", e.getMessage());
            return List.of();
        }
    }

    static boolean isWet(int code, int probability, double rainMm) {
        return (code >= 51 && code <= 99) || probability >= 60 || rainMm >= 5;
    }

    static String describe(int code) {
        if (code == 0) return "Clear sky";
        if (code <= 3) return "Partly cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Rain showers";
        if (code >= 85 && code <= 86) return "Snow showers";
        if (code >= 95) return "Thunderstorm";
        return "Mixed";
    }
}

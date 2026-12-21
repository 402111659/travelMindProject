package com.travelmind.config;

import com.travelmind.ai.LlmService;
import com.travelmind.budget.Currencies;
import com.travelmind.place.PlaceCategory;
import java.util.Arrays;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MetaController {

    public record Meta(List<String> currencies, List<String> interests, List<String> categories, String aiProvider,
                       boolean aiAvailable) {}

    private final LlmService llm;

    public MetaController(LlmService llm) {
        this.llm = llm;
    }

    @GetMapping("/api/meta")
    public Meta meta() {
        return new Meta(List.copyOf(Currencies.ZAR_PER_UNIT.keySet()),
                List.of("sightseeing", "culture", "nature", "beaches", "food", "nightlife", "shopping", "adventure", "family"),
                Arrays.stream(PlaceCategory.values()).map(Enum::name).toList(),
                llm.providerName(), llm.isAvailable());
    }
}

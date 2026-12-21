package com.travelmind.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public final class AssistantDtos {
    private AssistantDtos() {}

    public record ChatMessage(@NotBlank String role, @NotBlank @Size(max = 2000) String content) {}

    public record ChatRequest(@NotNull Long tripId, @NotBlank @Size(max = 1000) String message,
                              @Size(max = 12) List<@Valid ChatMessage> history) {}

    /** An action the traveller can apply with one click. The assistant never changes a trip on its own. */
    public record SuggestedAction(String type, String label, BigDecimal amount, Integer dayNumber) {}

    public record ChatResponse(String reply, List<SuggestedAction> actions, String answeredBy) {}
}

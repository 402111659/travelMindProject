package com.travelmind.ai;

import com.travelmind.ai.AssistantDtos.ChatRequest;
import com.travelmind.ai.AssistantDtos.ChatResponse;
import com.travelmind.common.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AssistantController {
    private final AssistantService assistant;

    public AssistantController(AssistantService assistant) {
        this.assistant = assistant;
    }

    @PostMapping("/api/assistant/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest req) {
        return assistant.chat(CurrentUser.id(), req);
    }
}

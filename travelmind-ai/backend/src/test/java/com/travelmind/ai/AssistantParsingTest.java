package com.travelmind.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.travelmind.ai.AssistantDtos.ChatResponse;
import com.travelmind.trip.ItineraryPlanner.Proposal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AssistantParsingTest {

    final JsonMapper json = JsonMapper.builder().build();

    @Test
    void keepsOnlyKnownActionsWithTheirRequiredFields() {
        LlmService llm = mock(LlmService.class);
        when(llm.providerName()).thenReturn("test");
        AssistantService service = new AssistantService(null, null, llm, json);
        Optional<ChatResponse> r = service.parse("""
                Sure! {"reply":"Try this.","actions":[
                  {"type":"OPTIMISE","label":"Go"},
                  {"type":"DELETE_EVERYTHING"},
                  {"type":"SET_BUDGET"},
                  {"type":"SET_BUDGET","amount":5000},
                  {"type":"RAIN_PLAN"}]}""");
        assertThat(r).isPresent();
        assertThat(r.get().actions()).extracting(AssistantDtos.SuggestedAction::type).containsExactly("OPTIMISE", "SET_BUDGET");
    }

    @Test
    void readsAnItineraryProposal() {
        ItineraryAi ai = new ItineraryAi(mock(LlmService.class), json);
        Optional<Proposal> p = ai.parse("""
                ```json
                {"summary":"Nice","days":[{"day":1,"theme":"Art","stops":[{"id":5,"reason":"r","minutes":60},{"id":"x"}]}]}
                ```""");
        assertThat(p).isPresent();
        assertThat(p.get().days().get(0).stops()).hasSize(1);
        assertThat(p.get().days().get(0).stops().get(0).placeId()).isEqualTo(5);
    }

    @Test
    void badJsonIsIgnored() {
        ItineraryAi ai = new ItineraryAi(mock(LlmService.class), json);
        assertThat(ai.parse("not json at all")).isEmpty();
    }

}

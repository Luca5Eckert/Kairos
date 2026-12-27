package com.kairos.module.context_engine.infrastructure.extraction;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.PromptTemplate;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.List;
import com.kairos.module.context_engine.domain.model.Triple;
import com.kairos.module.context_engine.infrastructure.ai.gemini.dto.ExtractedTriple;
import com.kairos.module.context_engine.infrastructure.ai.gemini.dto.TripleExtractionResult;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

class GeminiTripleExtractorAdapterTest {

    @Test
    void prompt_shouldRenderWithTextParameter() throws Exception {
        Field promptField = GeminiTripleExtractorAdapter.class.getDeclaredField("PROMPT");
        promptField.setAccessible(true);

        String prompt = (String) promptField.get(null);
        String renderedPrompt = new PromptTemplate(prompt).render(Map.of("text", "Spring AI renders templates."));

        assertThat(renderedPrompt).contains("Spring AI renders templates.");
    }

    @Test
    void keepsTheLanguageAndTheSpellingOfTheText() {
        TripleExtractionResult portuguese = new TripleExtractionResult(List.of(new ExtractedTriple(
                " outbox", "GARANTE", "entrega  de eventos", 0.9, "outbox", "entrega de eventos")));
        TripleExtractionResult english = new TripleExtractionResult(List.of(new ExtractedTriple(
                "Kafka", "DEPENDS_ON", "partition", 0.8, "Kafka", "partitions")));

        assertThat(GeminiTripleExtractorAdapter.toTriples(portuguese)).containsExactly(
                new Triple("outbox", "garante", "entrega de eventos", 0.9, "outbox", "entrega de eventos"));
        assertThat(GeminiTripleExtractorAdapter.toTriples(english)).containsExactly(
                new Triple("Kafka", "depends on", "partition", 0.8, "Kafka", "partitions"));
        assertThat(GeminiTripleExtractorAdapter.toTriples(null)).isEmpty();
    }

    @Test
    void readsTheMentionsReturnedByTheModel() throws Exception {
        TripleExtractionResult result = new ObjectMapper().readValue("""
                {"triples": [{"subject": "evento duplicado", "predicate": "causa", "object": "cobrança dupla",
                              "weight": 0.9, "subjectMention": "evento duplicado", "objectMention": ""}]}
                """, TripleExtractionResult.class);

        assertThat(GeminiTripleExtractorAdapter.toTriples(result)).containsExactly(
                new Triple("evento duplicado", "causa", "cobrança dupla", 0.9, "evento duplicado", ""));
    }
}

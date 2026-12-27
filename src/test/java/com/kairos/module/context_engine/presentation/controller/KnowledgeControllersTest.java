package com.kairos.module.context_engine.presentation.controller;

import com.kairos.module.context_engine.application.use_case.GetConceptGraphUseCase;
import com.kairos.module.context_engine.application.use_case.GetConceptUseCase;
import com.kairos.module.context_engine.application.use_case.GetSuggestionsUseCase;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptCitation;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptDetails;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptGraph;
import com.kairos.module.context_engine.domain.model.knowledge.graph.GraphFilter;
import com.kairos.module.context_engine.domain.model.suggestion.Suggestions;
import com.kairos.share.exception.GlobalHandlerException;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

@ExtendWith(MockitoExtension.class)
class KnowledgeControllersTest {

    @Mock private GetConceptGraphUseCase getConceptGraphUseCase;
    @Mock private GetConceptUseCase getConceptUseCase;
    @Mock private GetSuggestionsUseCase getSuggestionsUseCase;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = standaloneSetup(
                new GraphController(getConceptGraphUseCase),
                new ConceptController(getConceptUseCase),
                new SuggestionController(getSuggestionsUseCase)
        ).setControllerAdvice(new GlobalHandlerException()).build();
    }

    @Test
    void returnsTheFilteredGraph() throws Exception {
        UUID sourceId = UUID.randomUUID();
        when(getConceptGraphUseCase.execute(GraphFilter.of(2, "kafka", 3, sourceId, 1))).thenReturn(new ConceptGraph(
                List.of(new ConceptGraph.Node("kafka", 3, 2)),
                List.of(new ConceptGraph.Edge("kafka", "USES", "partition", 1)),
                4
        ));

        mockMvc.perform(get("/graph").param("minDegree", "2").param("concept", "kafka").param("depth", "3")
                        .param("sourceId", sourceId.toString()).param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodes[0].concept").value("kafka"))
                .andExpect(jsonPath("$.nodes[0].degree").value(3))
                .andExpect(jsonPath("$.nodes[0].sourceCount").value(2))
                .andExpect(jsonPath("$.edges[0].object").value("partition"))
                .andExpect(jsonPath("$.totalConcepts").value(4))
                .andExpect(jsonPath("$.truncated").value(true));
    }

    @Test
    void rejectsAnInvalidGraphFilter() throws Exception {
        mockMvc.perform(get("/graph").param("depth", "9")).andExpect(status().isBadRequest());

        verifyNoInteractions(getConceptGraphUseCase);
    }

    @Test
    void returnsAConceptWithTheCitationOfEachRelation() throws Exception {
        UUID chunkId = UUID.randomUUID();
        when(getConceptUseCase.execute("tcp/ip")).thenReturn(ConceptDetails.from("tcp/ip", List.of(new ConceptCitation(
                "tcp/ip", "USES", "packet", chunkId, "TCP/IP uses packets.", UUID.randomUUID(), "Networks"))));

        mockMvc.perform(get("/concepts").param("name", "tcp/ip"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outgoing[0].concept").value("packet"))
                .andExpect(jsonPath("$.outgoing[0].citation.chunkId").value(chunkId.toString()))
                .andExpect(jsonPath("$.outgoing[0].citation.sourceTitle").value("Networks"))
                .andExpect(jsonPath("$.incoming.length()").value(0));
    }

    @Test
    void returnsNotFoundForAnUnknownConcept() throws Exception {
        when(getConceptUseCase.execute("unknown")).thenThrow(new EntityNotFoundException("Concept not found"));

        mockMvc.perform(get("/concepts").param("name", "unknown")).andExpect(status().isNotFound());
        mockMvc.perform(get("/concepts")).andExpect(status().isBadRequest());
    }

    @Test
    void returnsSuggestionsOfEachType() throws Exception {
        UUID questionId = UUID.randomUUID();
        when(getSuggestionsUseCase.execute("ka")).thenReturn(new Suggestions(
                List.of(new Suggestions.QuestionSuggestion(questionId, "What is Kafka?")),
                List.of(new Suggestions.ConceptSuggestion("kafka", 2)),
                List.of(new Suggestions.SourceSuggestion(UUID.randomUUID(), "Kafka notes"))
        ));

        mockMvc.perform(get("/suggestions").param("q", "ka"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions[0].questionId").value(questionId.toString()))
                .andExpect(jsonPath("$.concepts[0].sourceCount").value(2))
                .andExpect(jsonPath("$.sources[0].title").value("Kafka notes"));
    }
}

package com.kairos.module.context_engine.presentation.controller;

import com.kairos.module.context_engine.application.use_case.SearchSourceUseCase;
import com.kairos.module.context_engine.application.use_case.GetAllSourceProgressUploadUseCase;
import com.kairos.module.context_engine.application.use_case.UploadSourceUseCase;
import com.kairos.module.context_engine.application.use_case.RetrySourceContextUseCase;
import com.kairos.module.context_engine.domain.model.SearchResult;
import com.kairos.module.context_engine.domain.exception.SourceRetryConflictException;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.progress.SourceProgressUpload;
import com.kairos.module.context_engine.presentation.controller.SourceController;
import com.kairos.module.context_engine.presentation.dto.response.ContextResponse;
import com.kairos.module.context_engine.presentation.mapper.SourceMapper;
import com.kairos.share.exception.GlobalHandlerException;
import com.kairos.module.context_engine.application.use_case.GetSourceUseCase;
import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.ChunkProcessingStatus;
import com.kairos.module.context_engine.domain.model.content.reading.ChunkRelation;
import com.kairos.module.context_engine.domain.model.content.reading.RelatedSource;
import com.kairos.module.context_engine.domain.model.content.reading.SourceDetails;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalMode;
import com.kairos.module.context_engine.domain.model.content.reading.ChunkMention;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;
import java.time.Instant;
import jakarta.persistence.EntityNotFoundException;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

@ExtendWith(MockitoExtension.class)
class SourceControllerTest {

    @Mock
    private UploadSourceUseCase uploadSourceUseCase;

    @Mock
    private SearchSourceUseCase searchSourceUseCase;

    @Mock
    private GetAllSourceProgressUploadUseCase getAllSourceProgressUploadUseCase;

    @Mock
    private RetrySourceContextUseCase retrySourceContextUseCase;

    @Mock
    private GetSourceUseCase getSourceUseCase;

    @Mock
    private SourceMapper mapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = standaloneSetup(new SourceController(
                uploadSourceUseCase,
                searchSourceUseCase,
                getAllSourceProgressUploadUseCase,
                retrySourceContextUseCase,
                getSourceUseCase,
                mapper
        ))
                .setControllerAdvice(new GlobalHandlerException())
                .build();
    }

    @Test
    void uploadSource_postsSourceAndReturnsCreated() throws Exception {
        UUID sourceId = UUID.randomUUID();
        when(uploadSourceUseCase.execute(any())).thenReturn(sourceId);

        mockMvc.perform(post("/sources")
                        .contentType("application/json")
                        .content("""
                                {
                                  "title": "RAG notes",
                                  "content": "Knowledge graphs improve retrieval."
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/sources/" + sourceId))
                .andExpect(jsonPath("$.sourceId").value(sourceId.toString()));

        verify(uploadSourceUseCase).execute(argThat(command ->
                command.title().equals("RAG notes")
                        && command.content().equals("Knowledge graphs improve retrieval.")
        ));
    }

    @Test
    void uploadSource_doesNotMapAuthorIdSentInRequestBody() throws Exception {
        UUID requestAuthorId = UUID.randomUUID();

        mockMvc.perform(post("/sources")
                        .contentType("application/json")
                        .content("""
                                {
                                  "title": "RAG notes",
                                  "content": "Knowledge graphs improve retrieval.",
                                  "authorId": "%s"
                                }
                                """.formatted(requestAuthorId)))
                .andExpect(status().isCreated());

        verify(uploadSourceUseCase).execute(argThat(command ->
                command.title().equals("RAG notes")
                        && command.content().equals("Knowledge graphs improve retrieval.")
        ));
    }

    @Test
    void uploadSource_missingRequiredFields_returnsValidationError() throws Exception {
        mockMvc.perform(post("/sources")
                        .contentType("application/json")
                        .content("""
                                {
                                  "title": "",
                                  "content": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Validation error"))
                .andExpect(jsonPath("$.description").value("One or more fields are invalid"))
                .andExpect(jsonPath("$.path").value("/sources"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));

        verifyNoInteractions(uploadSourceUseCase);
    }

    @Test
    void uploadSource_malformedJson_returnsErrorResponse() throws Exception {
        mockMvc.perform(post("/sources")
                        .contentType("application/json")
                        .content("""
                                {
                                  "title": "RAG notes",
                                  "content":
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Malformed JSON request"))
                .andExpect(jsonPath("$.path").value("/sources"));

        verifyNoInteractions(uploadSourceUseCase);
    }

    @Test
    void searchSourceContext_usesPostSearchEndpoint() throws Exception {
        SearchResult result = SearchResult.empty();
        ContextResponse response = new ContextResponse(List.of(), List.of(), UUID.randomUUID(), UUID.randomUUID(), List.of(),
                RetrievalMode.GRAPH_UNAVAILABLE);

        when(searchSourceUseCase.execute(argThat(query ->
                query.searchTerm().equals("How does graph retrieval work?")
        ))).thenReturn(result);
        when(mapper.toContextResponse(result)).thenReturn(response);

        mockMvc.perform(post("/sources/search")
                        .contentType("application/json")
                        .content("""
                                {
                                  "termQuery": "How does graph retrieval work?"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.knowledgeGraph.length()").value(0))
                .andExpect(jsonPath("$.chunkContexts.length()").value(0))
                .andExpect(jsonPath("$.questionId").value(response.questionId().toString()))
                .andExpect(jsonPath("$.answerId").value(response.answerId().toString()))
                .andExpect(jsonPath("$.retrievalMode").value("GRAPH_UNAVAILABLE"));

        verify(mapper).toContextResponse(result);
    }

    @Test
    void searchSourceContext_blankTermQuery_returnsValidationError() throws Exception {
        mockMvc.perform(post("/sources/search")
                        .contentType("application/json")
                        .content("""
                                {
                                  "termQuery": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Validation error"))
                .andExpect(jsonPath("$.path").value("/sources/search"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("termQuery"));

        verifyNoInteractions(searchSourceUseCase, mapper);
    }

    @Test
    void searchSourceContext_doesNotExposeGetWithRequestBody() throws Exception {
        mockMvc.perform(get("/sources")
                        .contentType("application/json")
                        .content("""
                                {
                                  "termQuery": "How does graph retrieval work?"
                                }
                                """))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(405))
                .andExpect(jsonPath("$.message").value("Method not allowed"))
                .andExpect(jsonPath("$.path").value("/sources"));

        verifyNoInteractions(searchSourceUseCase, mapper);
    }

    @Test
    void getAllSourceProgressUpload_returnsMappedProgressForAuthenticatedUser() throws Exception {
        Source source = new Source(UUID.fromString("a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d"), "RAG notes", "content");
        List<SourceProgressUpload> progress = List.of(new SourceProgressUpload(source, 5, 3));
        var response = com.kairos.module.context_engine.presentation.dto.response.ProgressUploadResponse.of(progress);
        when(getAllSourceProgressUploadUseCase.execute()).thenReturn(progress);
        when(mapper.toProgressUploadResponse(progress)).thenReturn(response);

        mockMvc.perform(get("/sources/progress"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceProgressUploads.length()").value(1))
                .andExpect(jsonPath("$.sourceProgressUploads[0].sourceId").value(source.getId().toString()))
                .andExpect(jsonPath("$.sourceProgressUploads[0].sourceTitle").value("RAG notes"))
                .andExpect(jsonPath("$.sourceProgressUploads[0].totalChunks").value(5))
                .andExpect(jsonPath("$.sourceProgressUploads[0].status").value("PENDING"))
                .andExpect(jsonPath("$.sourceProgressUploads[0].pendingChunks").value(2))
                .andExpect(jsonPath("$.sourceProgressUploads[0].processingChunks").value(0))
                .andExpect(jsonPath("$.sourceProgressUploads[0].completedChunks").value(3))
                .andExpect(jsonPath("$.sourceProgressUploads[0].failedChunks").value(0));

        verify(getAllSourceProgressUploadUseCase).execute();
        verify(mapper).toProgressUploadResponse(progress);
    }

    @Test
    void getSource_returnsChunksWithTheirTriplesAndRelatedSources() throws Exception {
        Source source = new Source(UUID.randomUUID(), "RAG notes", "First. Second.", UUID.randomUUID(),
                Instant.parse("2026-01-01T00:00:00Z"));
        Chunk second = new Chunk(UUID.randomUUID(), source, "Second.", 1, ChunkProcessingStatus.PROCESSING, null);
        Chunk first = new Chunk(UUID.randomUUID(), source, "First.", 0, ChunkProcessingStatus.COMPLETED, null);
        when(getSourceUseCase.execute(source.getId())).thenReturn(SourceDetails.from(
                source,
                List.of(second, first),
                List.of(new ChunkRelation(first.getId(), "rag", "USES", "graph")),
                List.of(new ChunkMention(first.getId(), "rag", 0, 5)),
                List.of(new RelatedSource(UUID.randomUUID(), "Graphs", List.of("graph")))
        ));

        mockMvc.perform(get("/sources/{sourceId}", source.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("RAG notes"))
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.chunks[0].content").value("First."))
                .andExpect(jsonPath("$.chunks[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.chunks[0].triples[0].object").value("graph"))
                .andExpect(jsonPath("$.chunks[0].mentions[0].concept").value("rag"))
                .andExpect(jsonPath("$.chunks[0].mentions[0].endOffset").value(5))
                .andExpect(jsonPath("$.chunks[1].triples.length()").value(0))
                .andExpect(jsonPath("$.chunks[1].mentions.length()").value(0))
                .andExpect(jsonPath("$.relatedSources[0].sharedConcepts[0]").value("graph"));
    }

    @Test
    void getSource_ofAnotherUserReturnsNotFound() throws Exception {
        UUID sourceId = UUID.randomUUID();
        when(getSourceUseCase.execute(sourceId)).thenThrow(new EntityNotFoundException("Source not found"));

        mockMvc.perform(get("/sources/{sourceId}", sourceId)).andExpect(status().isNotFound());
    }

    @Test
    void retrySourceContext_returnsAccepted() throws Exception {
        UUID sourceId = UUID.randomUUID();

        mockMvc.perform(post("/sources/{sourceId}/retry", sourceId))
                .andExpect(status().isAccepted());

        verify(retrySourceContextUseCase).execute(sourceId);
    }

    @Test
    void retrySourceContext_withoutEligibleFailuresReturnsConflict() throws Exception {
        UUID sourceId = UUID.randomUUID();
        doThrow(new SourceRetryConflictException("Source has no failed chunks to retry"))
                .when(retrySourceContextUseCase).execute(sourceId);

        mockMvc.perform(post("/sources/{sourceId}/retry", sourceId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("Source retry conflict"));
    }
    @Test
    void searchSourceContext_passesExistingQuestionId() throws Exception {
        UUID questionId = UUID.randomUUID();
        SearchResult result = SearchResult.empty();
        ContextResponse response = new ContextResponse(List.of(), List.of(), UUID.randomUUID(), UUID.randomUUID(), List.of(),
                RetrievalMode.GRAPH_UNAVAILABLE);
        when(searchSourceUseCase.execute(argThat(query ->
                query.searchTerm().equals("Repeat this question") && questionId.equals(query.questionId())
        ))).thenReturn(result);
        when(mapper.toContextResponse(result)).thenReturn(response);

        mockMvc.perform(post("/sources/search")
                        .contentType("application/json")
                        .content("""
                                {
                                  "termQuery": "Repeat this question",
                                  "questionId": "%s"
                                }
                                """.formatted(questionId)))
                .andExpect(status().isOk());

        verify(searchSourceUseCase).execute(argThat(query -> questionId.equals(query.questionId())));
    }
}
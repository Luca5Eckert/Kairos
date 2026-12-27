package com.kairos.module.context_engine.use_case;

import com.kairos.module.context_engine.application.query.SearchSourceQuery;
import com.kairos.module.context_engine.application.use_case.SearchSourceUseCase;
import com.kairos.module.context_engine.domain.model.SearchResult;
import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.knowledge.KnowledgeTriple;
import com.kairos.module.context_engine.domain.model.knowledge.Passage;
import com.kairos.module.context_engine.domain.model.retrieval.candidate.PassageCandidate;
import com.kairos.module.context_engine.domain.model.retrieval.candidate.TripleCandidate;
import com.kairos.module.context_engine.domain.model.retrieval.graph.GraphSearchRequest;
import com.kairos.module.context_engine.domain.model.retrieval.graph.GraphSearchResult;
import com.kairos.module.context_engine.domain.model.retrieval.ranking.RankedChunk;
import com.kairos.module.context_engine.domain.model.retrieval.ranking.ScoredPassage;
import com.kairos.module.context_engine.domain.model.retrieval.seed.ConceptSeedTarget;
import com.kairos.module.context_engine.domain.model.retrieval.seed.GraphSeed;
import com.kairos.module.context_engine.domain.model.retrieval.seed.PassageSeedTarget;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalSource;
import com.kairos.module.context_engine.domain.port.embedding.EmbeddingProvider;
import com.kairos.module.context_engine.domain.port.graph.KnowledgeGraphSearch;
import com.kairos.module.context_engine.domain.port.repository.HistoryRepository;
import com.kairos.module.context_engine.domain.port.recognition.RecognitionMemory;
import com.kairos.module.context_engine.domain.port.semantic.SemanticSearch;
import com.kairos.module.context_engine.infrastructure.config.RetrievalProperties;
import com.kairos.share.security.context.RequestContext;
import com.kairos.share.security.context.RequestContextProvider;
import com.kairos.module.context_engine.domain.model.history.Question;
import com.kairos.module.context_engine.domain.model.history.Answer;
import com.kairos.module.context_engine.domain.model.history.AnswerSnapshot;
import com.kairos.share.limits.LimitExceededException;
import com.kairos.module.context_engine.domain.model.retrieval.source.RetrievalMode;
import com.kairos.module.context_engine.domain.port.graph.KnowledgeGraphUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.UUID;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;
import static org.assertj.core.api.Assertions.tuple;

@ExtendWith(MockitoExtension.class)
@DisplayName("SearchSourceUseCase")
class SearchSourceUseCaseTest {

    private static final float[] QUERY_VECTOR = new float[]{0.1f, 0.2f, 0.3f};
    private static final String SEARCH_TERM = "What is the philosophy of mind?";

    @Mock
    private EmbeddingProvider embeddingPort;

    @Mock
    private KnowledgeGraphSearch knowledgeGraphSearch;

    @Mock
    private SemanticSearch semanticSearch;

    @Mock
    private RecognitionMemory recognitionMemory;

    @Mock
    private RequestContextProvider requestContextProvider;

    @Mock
    private HistoryRepository historyRepository;

    @Spy
    private RetrievalProperties retrievalProperties = new RetrievalProperties(10, 20, 30, 10, 0.45, 0.85);

    @InjectMocks
    private SearchSourceUseCase useCase;

    private Source source;
    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        source = new Source(UUID.randomUUID(), "Philosophy of Mind", "Source content", userId);
        lenient().when(requestContextProvider.getRequestContext())
                .thenReturn(new RequestContext(userId, "lucas@example.com", List.of()));
        lenient().when(historyRepository.saveQuestion(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static void assertEmpty(SearchResult result) {
        assertThat(result.chunks()).isEmpty();
        assertThat(result.knowledgeTriples()).isEmpty();
        assertThat(result.path()).isEmpty();
    }

    @Test
    @DisplayName("returns the stored question and answer ids and the path saved with the answer")
    void returnsHistoryIdsAndPath() {
        UUID chunkId = UUID.randomUUID();
        Question stored = Question.create(userId, "Spring");
        KnowledgeTriple triple = KnowledgeTriple.create(
                "spring", "USES", "postgres", Passage.fromChunkId(chunkId), 0.8);
        List<ScoredPassage> passages = List.of(new ScoredPassage(chunkId, 0.9));
        List<GraphSeed> seeds = List.of(GraphSeed.concept("spring", 0.9), GraphSeed.concept("postgres", 0.5));
        TripleCandidate candidate = new TripleCandidate("key", "spring", "USES", "postgres", chunkId, 0.9);
        when(historyRepository.saveQuestion(any())).thenReturn(stored);
        when(embeddingPort.embed("spring?")).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of());
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of(candidate));
        when(recognitionMemory.recognize("spring?", List.of(candidate), 10)).thenReturn(seeds);
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class)))
                .thenReturn(new GraphSearchResult(passages, List.of(triple)));
        when(semanticSearch.hydrateAndRankChunks(passages, userId))
                .thenReturn(List.of(rankedChunk(chunkId, 1, 0.9)));

        SearchResult result = useCase.execute(new SearchSourceQuery("spring?"));

        ArgumentCaptor<Answer> answer = ArgumentCaptor.forClass(Answer.class);
        verify(historyRepository).saveAnswer(answer.capture());
        assertThat(result.questionId()).isEqualTo(stored.id());
        assertThat(result.answerId()).isEqualTo(answer.getValue().id());
        assertThat(answer.getValue().questionId()).isEqualTo(stored.id());
        assertThat(result.path()).hasSize(1);
        assertThat(answer.getValue().snapshot().seeds())
                .extracting(AnswerSnapshot.GraphSeedSnapshot::concept)
                .containsExactly("spring");
        assertThat(answer.getValue().snapshot().path()).hasSize(1);
    }

    @Test
    @DisplayName("adds the answer to the informed question when the text is the same")
    void addsTheAnswerToTheInformedQuestion() {
        Question stored = Question.create(userId, SEARCH_TERM);
        when(historyRepository.findQuestionByIdAndUserId(stored.id(), userId)).thenReturn(Optional.of(stored));
        when(historyRepository.findQuestionByTextAndUserId(SEARCH_TERM, userId)).thenReturn(Optional.of(stored));
        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM, stored.id()));

        assertThat(result.questionId()).isEqualTo(stored.id());
        verify(historyRepository, never()).saveQuestion(any());
    }

    @Test
    @DisplayName("rejects a text that is not the one of the informed question")
    void rejectsATextThatDoesNotMatchTheInformedQuestion() {
        Question stored = Question.create(userId, "Another question");
        when(historyRepository.findQuestionByIdAndUserId(stored.id(), userId)).thenReturn(Optional.of(stored));
        when(historyRepository.findQuestionByTextAndUserId(SEARCH_TERM, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(new SearchSourceQuery(SEARCH_TERM, stored.id())))
                .isInstanceOf(IllegalArgumentException.class);

        verify(historyRepository, never()).saveAnswer(any());
        verifyNoInteractions(embeddingPort);
    }

    @Test
    @DisplayName("rejects a long question before storing it or calling any provider")
    void rejectsALongQuestion() {
        String question = "q".repeat(1_001);

        assertThatThrownBy(() -> useCase.execute(new SearchSourceQuery(question)))
                .isInstanceOf(LimitExceededException.class);

        verifyNoInteractions(historyRepository, embeddingPort, recognitionMemory);
    }

    @Test
    @DisplayName("builds a graph request only from strong passage candidates")
    void buildsGraphRequestFromStrongPassageCandidates() {
        UUID strongId = UUID.randomUUID();
        UUID relatedId = UUID.randomUUID();
        UUID ignoredId = UUID.randomUUID();
        UUID weakId = UUID.randomUUID();
        List<PassageCandidate> candidates = List.of(
                new PassageCandidate(strongId, 0.91),
                new PassageCandidate(relatedId, 0.82),
                new PassageCandidate(ignoredId, 0.0),
                new PassageCandidate(weakId, 0.22)
        );

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(candidates);
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class))).thenReturn(GraphSearchResult.empty());

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        ArgumentCaptor<GraphSearchRequest> requestCaptor = ArgumentCaptor.forClass(GraphSearchRequest.class);
        verify(semanticSearch).findPassageCandidate(QUERY_VECTOR, userId, 10);
        verify(semanticSearch).findTripleCandidates(QUERY_VECTOR, userId, 30);
        verifyNoInteractions(recognitionMemory);
        verify(knowledgeGraphSearch).expandKnowledge(requestCaptor.capture());

        GraphSearchRequest request = requestCaptor.getValue();
        assertThat(request.userId()).isEqualTo(userId);
        assertThat(request.limit()).isEqualTo(20);
        assertThat(request.seeds()).hasSize(2);
        assertThat(request.seeds())
                .extracting(seed -> ((PassageSeedTarget) seed.target()).chunkId())
                .containsExactly(strongId, relatedId);
        assertThat(request.seeds())
                .extracting(seed -> seed.weight())
                .containsExactly(0.91, 0.82);
        assertEmpty(result);
    }

    @Test
    @DisplayName("discards passage candidates below the absolute seed threshold")
    void discardsPassageCandidatesBelowAbsoluteThreshold() {
        UUID strongId = UUID.randomUUID();
        UUID belowAbsoluteThresholdId = UUID.randomUUID();

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of(
                new PassageCandidate(strongId, 0.50),
                new PassageCandidate(belowAbsoluteThresholdId, 0.44)
        ));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class))).thenReturn(GraphSearchResult.empty());

        useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        ArgumentCaptor<GraphSearchRequest> requestCaptor = ArgumentCaptor.forClass(GraphSearchRequest.class);
        verify(knowledgeGraphSearch).expandKnowledge(requestCaptor.capture());

        assertThat(requestCaptor.getValue().seeds()).singleElement()
                .satisfies(seed -> {
                    assertThat(((PassageSeedTarget) seed.target()).chunkId()).isEqualTo(strongId);
                    assertThat(seed.weight()).isEqualTo(0.50);
                });
    }

    @Test
    @DisplayName("discards passage candidates below the relative seed threshold")
    void discardsPassageCandidatesBelowRelativeThreshold() {
        UUID bestId = UUID.randomUUID();
        UUID keptId = UUID.randomUUID();
        UUID belowRelativeThresholdId = UUID.randomUUID();

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of(
                new PassageCandidate(bestId, 0.90),
                new PassageCandidate(keptId, 0.77),
                new PassageCandidate(belowRelativeThresholdId, 0.764)
        ));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class))).thenReturn(GraphSearchResult.empty());

        useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        ArgumentCaptor<GraphSearchRequest> requestCaptor = ArgumentCaptor.forClass(GraphSearchRequest.class);
        verify(knowledgeGraphSearch).expandKnowledge(requestCaptor.capture());

        assertThat(requestCaptor.getValue().seeds())
                .extracting(seed -> ((PassageSeedTarget) seed.target()).chunkId())
                .containsExactly(bestId, keptId);
    }

    @Test
    @DisplayName("uses recognition memory to transform triple candidates into concept seeds")
    void usesRecognitionMemoryToBuildConceptSeeds() {
        TripleCandidate tripleCandidate = new TripleCandidate(
                "spring-IMPLEMENTS-repository pattern",
                "spring",
                "IMPLEMENTS",
                "repository pattern",
                UUID.randomUUID(),
                0.88
        );

        when(embeddingPort.embed("Spring")).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of());
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of(tripleCandidate));
        when(recognitionMemory.recognize("Spring", List.of(tripleCandidate), 10))
                .thenReturn(List.of(GraphSeed.concept("spring", 0.88)));
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class))).thenReturn(GraphSearchResult.empty());

        SearchResult result = useCase.execute(new SearchSourceQuery("Spring"));

        ArgumentCaptor<GraphSearchRequest> requestCaptor = ArgumentCaptor.forClass(GraphSearchRequest.class);
        verify(knowledgeGraphSearch).expandKnowledge(requestCaptor.capture());

        GraphSearchRequest request = requestCaptor.getValue();
        assertThat(request.seeds()).singleElement()
                .satisfies(seed -> {
                    assertThat(((ConceptSeedTarget) seed.target()).concept().name()).isEqualTo("spring");
                    assertThat(seed.weight()).isEqualTo(0.88);
                });
        assertEmpty(result);
    }

    @Test
    @DisplayName("filters weak concept seeds returned by recognition memory before graph expansion")
    void filtersWeakRecognizedConceptSeedsBeforeGraphExpansion() {
        TripleCandidate tripleCandidate = new TripleCandidate(
                "spring-IMPLEMENTS-repository pattern",
                "spring",
                "IMPLEMENTS",
                "repository pattern",
                UUID.randomUUID(),
                0.88
        );

        when(embeddingPort.embed("Spring")).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of());
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of(tripleCandidate));
        when(recognitionMemory.recognize("Spring", List.of(tripleCandidate), 10))
                .thenReturn(List.of(
                        GraphSeed.concept("spring", 0.88),
                        GraphSeed.concept("repository pattern", 0.39)
                ));
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class))).thenReturn(GraphSearchResult.empty());

        useCase.execute(new SearchSourceQuery("Spring"));

        ArgumentCaptor<GraphSearchRequest> requestCaptor = ArgumentCaptor.forClass(GraphSearchRequest.class);
        verify(knowledgeGraphSearch).expandKnowledge(requestCaptor.capture());

        GraphSearchRequest request = requestCaptor.getValue();
        assertThat(request.seeds()).singleElement()
                .satisfies(seed -> {
                    assertThat(((ConceptSeedTarget) seed.target()).concept().name()).isEqualTo("spring");
                    assertThat(seed.weight()).isEqualTo(0.88);
                });
    }

    @Test
    @DisplayName("discards concept seeds below absolute and relative thresholds")
    void discardsConceptSeedsBelowAbsoluteAndRelativeThresholds() {
        TripleCandidate tripleCandidate = new TripleCandidate(
                "spring-IMPLEMENTS-repository pattern",
                "spring",
                "IMPLEMENTS",
                "repository pattern",
                UUID.randomUUID(),
                0.91
        );

        when(embeddingPort.embed("Spring")).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of());
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of(tripleCandidate));
        when(recognitionMemory.recognize("Spring", List.of(tripleCandidate), 10))
                .thenReturn(List.of(
                        GraphSeed.concept("spring", 0.90),
                        GraphSeed.concept("repository pattern", 0.77),
                        GraphSeed.concept("jpa", 0.764),
                        GraphSeed.concept("transaction", 0.44)
                ));
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class))).thenReturn(GraphSearchResult.empty());

        useCase.execute(new SearchSourceQuery("Spring"));

        ArgumentCaptor<GraphSearchRequest> requestCaptor = ArgumentCaptor.forClass(GraphSearchRequest.class);
        verify(knowledgeGraphSearch).expandKnowledge(requestCaptor.capture());

        assertThat(requestCaptor.getValue().seeds())
                .extracting(seed -> ((ConceptSeedTarget) seed.target()).concept().name())
                .containsExactly("spring", "repository pattern");
    }

    @Test
    @DisplayName("keeps passage seeds and appends concept seeds recognized from triples")
    void keepsPassageSeedsAndAppendsRecognizedConceptSeeds() {
        UUID passageId = UUID.randomUUID();
        TripleCandidate tripleCandidate = new TripleCandidate(
                "mind-RELATES_TO-consciousness",
                "mind",
                "RELATES_TO",
                "consciousness",
                UUID.randomUUID(),
                0.91
        );

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10))
                .thenReturn(List.of(new PassageCandidate(passageId, 0.9)));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of(tripleCandidate));
        when(recognitionMemory.recognize(SEARCH_TERM, List.of(tripleCandidate), 10))
                .thenReturn(List.of(GraphSeed.concept("consciousness", 0.82)));
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class))).thenReturn(GraphSearchResult.empty());

        useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        ArgumentCaptor<GraphSearchRequest> requestCaptor = ArgumentCaptor.forClass(GraphSearchRequest.class);
        verify(knowledgeGraphSearch).expandKnowledge(requestCaptor.capture());

        GraphSearchRequest request = requestCaptor.getValue();
        assertThat(request.seeds()).hasSize(2);
        assertThat(((PassageSeedTarget) request.seeds().get(0).target()).chunkId()).isEqualTo(passageId);
        assertThat(((ConceptSeedTarget) request.seeds().get(1).target()).concept().name()).isEqualTo("consciousness");
    }

    @Test
    @DisplayName("returns empty result without graph or hydration when no candidates exist")
    void returnsEmptyWhenNoCandidatesExist() {
        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of());
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        assertEmpty(result);
        verifyNoInteractions(knowledgeGraphSearch);
        verifyNoInteractions(recognitionMemory);
        verify(semanticSearch, never()).hydrateAndRankChunks(any(), any(UUID.class));
    }

    @Test
    @DisplayName("returns empty result when recognition memory returns no concept seeds")
    void returnsEmptyWhenRecognitionMemoryReturnsNoConceptSeeds() {
        TripleCandidate tripleCandidate = new TripleCandidate(
                "mind-RELATES_TO-consciousness",
                "mind",
                "RELATES_TO",
                "consciousness",
                UUID.randomUUID(),
                0.91
        );

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of());
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of(tripleCandidate));
        when(recognitionMemory.recognize(SEARCH_TERM, List.of(tripleCandidate), 10)).thenReturn(List.of());

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        assertEmpty(result);
        verifyNoInteractions(knowledgeGraphSearch);
        verify(semanticSearch, never()).hydrateAndRankChunks(any(), any(UUID.class));
    }

    @Test
    @DisplayName("returns empty result when recognition memory returns null")
    void returnsEmptyWhenRecognitionMemoryReturnsNull() {
        TripleCandidate tripleCandidate = new TripleCandidate(
                "mind-RELATES_TO-consciousness",
                "mind",
                "RELATES_TO",
                "consciousness",
                UUID.randomUUID(),
                0.91
        );

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of());
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of(tripleCandidate));
        when(recognitionMemory.recognize(SEARCH_TERM, List.of(tripleCandidate), 10)).thenReturn(null);

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        assertEmpty(result);
        verifyNoInteractions(knowledgeGraphSearch);
        verify(semanticSearch, never()).hydrateAndRankChunks(any(), any(UUID.class));
    }

    @Test
    @DisplayName("returns empty result without graph or hydration when all candidate scores are non-positive")
    void returnsEmptyWhenNoPositiveCandidateExists() {
        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of(
                new PassageCandidate(UUID.randomUUID(), 0.0),
                new PassageCandidate(UUID.randomUUID(), -0.15)
        ));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        assertEmpty(result);
        verifyNoInteractions(knowledgeGraphSearch);
        verify(semanticSearch, never()).hydrateAndRankChunks(any(), any(UUID.class));
    }

    @Test
    @DisplayName("returns activated triples and ranked chunks in graph score order")
    void returnsActivatedTriplesAndRankedChunks() {
        UUID topId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        List<ScoredPassage> scoredPassages = List.of(
                new ScoredPassage(topId, 0.82),
                new ScoredPassage(secondId, 0.41)
        );
        KnowledgeTriple triple = triple(topId);
        List<RankedChunk> rankedChunks = List.of(
                rankedChunk(topId, 1, 0.82),
                rankedChunk(secondId, 2, 0.41)
        );

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10))
                .thenReturn(List.of(new PassageCandidate(topId, 0.9)));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class)))
                .thenReturn(new GraphSearchResult(scoredPassages, List.of(triple)));
        when(semanticSearch.hydrateAndRankChunks(scoredPassages, userId)).thenReturn(rankedChunks);

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        verify(semanticSearch).hydrateAndRankChunks(scoredPassages, userId);
        assertThat(result.knowledgeTriples()).containsExactly(triple);
        assertThat(result.chunks()).containsExactlyElementsOf(rankedChunks);
        assertThat(result.chunks())
                .extracting(RankedChunk::rank)
                .containsExactly(1, 2);
    }

    @ParameterizedTest
    @EnumSource(value = RetrievalMode.class, names = {"GRAPH_EMPTY", "GRAPH_UNAVAILABLE"})
    @DisplayName("ranks by similarity when the graph is empty or unavailable")
    void ranksBySimilarityWithoutTheGraph(RetrievalMode mode) {
        UUID bestId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        List<ScoredPassage> passages = List.of(new ScoredPassage(bestId, 0.9), new ScoredPassage(secondId, 0.8));
        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10)).thenReturn(List.of(
                new PassageCandidate(secondId, 0.8), new PassageCandidate(bestId, 0.9),
                new PassageCandidate(UUID.randomUUID(), 0.2)));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        if (mode == RetrievalMode.GRAPH_EMPTY) {
            when(knowledgeGraphSearch.expandKnowledge(any())).thenReturn(GraphSearchResult.empty());
        } else {
            when(knowledgeGraphSearch.expandKnowledge(any()))
                    .thenThrow(new KnowledgeGraphUnavailableException("down", null));
        }
        when(semanticSearch.hydrateAndRankChunks(passages, userId))
                .thenReturn(List.of(rankedChunk(bestId, 1, 0.9), rankedChunk(secondId, 2, 0.8)));

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        ArgumentCaptor<Answer> answer = ArgumentCaptor.forClass(Answer.class);
        verify(historyRepository).saveAnswer(answer.capture());
        AnswerSnapshot snapshot = answer.getValue().snapshot();
        assertThat(result.mode()).isEqualTo(mode);
        assertThat(result.knowledgeTriples()).isEmpty();
        assertThat(result.chunks()).extracting(RankedChunk::source)
                .containsExactly(RetrievalSource.DENSE_FALLBACK, RetrievalSource.DENSE_FALLBACK);
        assertThat(snapshot.retrievalMode()).isEqualTo(mode.name());
        assertThat(snapshot.seeds()).hasSize(2);
        assertThat(snapshot.rankedPassages())
                .extracting(AnswerSnapshot.RankedPassageSnapshot::retrievalSource,
                        AnswerSnapshot.RankedPassageSnapshot::denseScore,
                        AnswerSnapshot.RankedPassageSnapshot::graphScore)
                .containsExactly(tuple("DENSE_FALLBACK", 0.9, 0.0), tuple("DENSE_FALLBACK", 0.8, 0.0));
    }

    @Test
    @DisplayName("returns no activated triples when hydration returns no ranked chunks")
    void returnsNoActivatedTriplesWhenHydrationReturnsNoRankedChunks() {
        UUID chunkId = UUID.randomUUID();
        List<ScoredPassage> scoredPassages = List.of(new ScoredPassage(chunkId, 0.82));
        KnowledgeTriple activatedTriple = triple(chunkId);

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10))
                .thenReturn(List.of(new PassageCandidate(chunkId, 0.9)));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class)))
                .thenReturn(new GraphSearchResult(scoredPassages, List.of(activatedTriple)));
        when(semanticSearch.hydrateAndRankChunks(scoredPassages, userId)).thenReturn(List.of());

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        assertThat(result.chunks()).isEmpty();
        assertThat(result.knowledgeTriples()).isEmpty();
    }

    @Test
    @DisplayName("filters activated triples to deduplicated ranked chunks")
    void filtersActivatedTriplesToRankedChunks() {
        UUID keptId = UUID.randomUUID();
        UUID duplicateContentId = UUID.randomUUID();
        UUID outsideId = UUID.randomUUID();
        List<ScoredPassage> scoredPassages = List.of(
                new ScoredPassage(keptId, 0.91),
                new ScoredPassage(duplicateContentId, 0.82)
        );
        KnowledgeTriple keptTriple = triple(keptId);
        KnowledgeTriple duplicateTriple = KnowledgeTriple.create(
                keptTriple.subject().name(),
                keptTriple.predicate(),
                keptTriple.object().name(),
                Passage.fromChunkId(duplicateContentId),
                1.0
        );
        KnowledgeTriple outsideTriple = triple(outsideId);
        List<RankedChunk> rankedChunks = List.of(rankedChunk(keptId, 1, 0.91));

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10))
                .thenReturn(List.of(new PassageCandidate(keptId, 0.9)));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class)))
                .thenReturn(new GraphSearchResult(scoredPassages, List.of(keptTriple, duplicateTriple, outsideTriple)));
        when(semanticSearch.hydrateAndRankChunks(scoredPassages, userId)).thenReturn(rankedChunks);

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        assertThat(result.chunks()).containsExactlyElementsOf(rankedChunks);
        assertThat(result.knowledgeTriples()).containsExactly(keptTriple);
    }

    @Test
    @DisplayName("deduplicates activated triples by subject predicate and object while preserving the first")
    void deduplicatesActivatedTriplesAndKeepsFirstOccurrence() {
        UUID firstChunkId = UUID.randomUUID();
        UUID secondChunkId = UUID.randomUUID();
        List<ScoredPassage> scoredPassages = List.of(
                new ScoredPassage(firstChunkId, 0.91),
                new ScoredPassage(secondChunkId, 0.88)
        );
        KnowledgeTriple firstTriple = triple(firstChunkId);
        KnowledgeTriple duplicateTriple = KnowledgeTriple.create(
                firstTriple.subject().name(),
                firstTriple.predicate(),
                firstTriple.object().name(),
                Passage.fromChunkId(secondChunkId),
                0.5
        );
        List<RankedChunk> rankedChunks = List.of(
                rankedChunk(firstChunkId, 1, 0.91),
                rankedChunk(secondChunkId, 2, 0.88)
        );

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10))
                .thenReturn(List.of(new PassageCandidate(firstChunkId, 0.9)));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class)))
                .thenReturn(new GraphSearchResult(scoredPassages, List.of(firstTriple, duplicateTriple)));
        when(semanticSearch.hydrateAndRankChunks(scoredPassages, userId)).thenReturn(rankedChunks);

        SearchResult result = useCase.execute(new SearchSourceQuery(SEARCH_TERM));

        assertThat(result.chunks()).containsExactlyElementsOf(rankedChunks);
        assertThat(result.knowledgeTriples()).containsExactly(firstTriple);
    }

    @Test
    @DisplayName("propagates embedding failures")
    void propagatesEmbeddingFailures() {
        when(embeddingPort.embed(SEARCH_TERM)).thenThrow(new RuntimeException("Embedding unavailable"));

        assertThatThrownBy(() -> useCase.execute(new SearchSourceQuery(SEARCH_TERM)))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Embedding unavailable");
    }

    @Test
    @DisplayName("propagates graph expansion failures")
    void propagatesGraphFailures() {
        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10))
                .thenReturn(List.of(new PassageCandidate(UUID.randomUUID(), 0.9)));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class)))
                .thenThrow(new RuntimeException("Neo4j connection refused"));

        assertThatThrownBy(() -> useCase.execute(new SearchSourceQuery(SEARCH_TERM)))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Neo4j connection refused");
    }

    @Test
    @DisplayName("propagates hydration failures")
    void propagatesHydrationFailures() {
        UUID chunkId = UUID.randomUUID();
        List<ScoredPassage> scoredPassages = List.of(new ScoredPassage(chunkId, 0.72));

        when(embeddingPort.embed(SEARCH_TERM)).thenReturn(QUERY_VECTOR);
        when(semanticSearch.findPassageCandidate(QUERY_VECTOR, userId, 10))
                .thenReturn(List.of(new PassageCandidate(chunkId, 0.9)));
        when(semanticSearch.findTripleCandidates(QUERY_VECTOR, userId, 30)).thenReturn(List.of());
        when(knowledgeGraphSearch.expandKnowledge(any(GraphSearchRequest.class)))
                .thenReturn(new GraphSearchResult(scoredPassages, List.of()));
        when(semanticSearch.hydrateAndRankChunks(scoredPassages, userId))
                .thenThrow(new RuntimeException("Hydration timeout"));

        assertThatThrownBy(() -> useCase.execute(new SearchSourceQuery(SEARCH_TERM)))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Hydration timeout");
    }

    private KnowledgeTriple triple(UUID chunkId) {
        return KnowledgeTriple.create("Consciousness", "relates_to", "Mind", Passage.fromChunkId(chunkId), 1.0);
    }

    private RankedChunk rankedChunk(UUID chunkId, int rank, double score) {
        return new RankedChunk(
                new Chunk(chunkId, source, "Chunk " + rank, rank - 1, true, QUERY_VECTOR),
                rank,
                score,
                RetrievalSource.GRAPH
        );
    }
}

package com.kairos.module.context_engine.integration;

import com.kairos.module.context_engine.domain.model.content.Chunk;
import com.kairos.module.context_engine.domain.model.content.Source;
import com.kairos.module.context_engine.domain.model.content.TripleExtracted;
import com.kairos.module.context_engine.domain.model.content.reading.RelatedSource;
import com.kairos.module.context_engine.domain.model.history.Question;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptCitation;
import com.kairos.module.context_engine.domain.model.knowledge.graph.ConceptLink;
import com.kairos.module.context_engine.domain.model.suggestion.Suggestions;
import com.kairos.module.context_engine.domain.port.repository.HistoryRepository;
import com.kairos.module.context_engine.domain.port.repository.KnowledgeReadRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.chunk.SpringChunkRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.history.SpringHistoryRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.knowledge.SpringKnowledgeReadRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.source.SpringSourceRepositoryAdapter;
import com.kairos.module.context_engine.infrastructure.relational.repository.triple.SpringTripleRepositoryAdapter;
import com.kairos.module.context_engine.domain.model.content.mention.ConceptMention;
import com.kairos.module.context_engine.domain.model.content.reading.ChunkMention;
import com.kairos.module.context_engine.domain.port.repository.ConceptMentionRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.mention.SpringConceptMentionRepositoryAdapter;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** Two users share the concept "kafka". Nothing from one of them can reach the other. */
@SpringBootTest(classes = KnowledgeReadIntegrationTest.IntegrationApplication.class,
        properties = "spring.jpa.hibernate.ddl-auto=validate")
@Import({
        SpringSourceRepositoryAdapter.class,
        SpringChunkRepositoryAdapter.class,
        SpringTripleRepositoryAdapter.class,
        SpringHistoryRepositoryAdapter.class,
        SpringKnowledgeReadRepositoryAdapter.class,
        SpringConceptMentionRepositoryAdapter.class
})
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class KnowledgeReadIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("pgvector/pgvector:pg16")
            .withDatabaseName("kairos")
            .withUsername("kairos")
            .withPassword("kairos");

    @Autowired private SpringSourceRepositoryAdapter sourceRepository;
    @Autowired private SpringChunkRepositoryAdapter chunkRepository;
    @Autowired private SpringTripleRepositoryAdapter tripleRepository;
    @Autowired private HistoryRepository historyRepository;
    @Autowired private ConceptMentionRepository conceptMentionRepository;
    @Autowired private KnowledgeReadRepository knowledgeReadRepository;
    @Autowired private EntityManager entityManager;

    private final UUID userId = UUID.randomUUID();
    private final UUID otherUserId = UUID.randomUUID();
    private Source kafkaNotes;
    private Source outboxNotes;
    private Source foreignNotes;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @BeforeEach
    void setUp() {
        kafkaNotes = store(userId, "Kafka na prática", "2026-01-01T00:00:00Z", "Kafka", "USES", "partição");
        outboxNotes = store(userId, "Outbox", "2026-01-02T00:00:00Z", "outbox", "FEEDS", "kafka");
        foreignNotes = store(otherUserId, "Kafka secret", "2026-01-03T00:00:00Z", "kafka", "HIDES", "partição");
        historyRepository.saveQuestion(Question.create(userId, "O que é uma partição?"));
        historyRepository.saveQuestion(Question.create(otherUserId, "Qual partição é secreta?"));
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void readsOnlyTheLinksOfTheUser() {
        assertThat(knowledgeReadRepository.findConceptLinks(userId)).containsExactlyInAnyOrder(
                new ConceptLink("Kafka", "USES", "partição", kafkaNotes.getId()),
                new ConceptLink("outbox", "FEEDS", "Kafka", outboxNotes.getId())
        );
    }

    @Test
    void readsTheCitationsOfASharedConceptOnlyFromTheUser() {
        assertThat(knowledgeReadRepository.findConceptCitations(userId, "KAFKA"))
                .extracting(ConceptCitation::predicate, ConceptCitation::content, ConceptCitation::sourceTitle)
                .containsExactly(
                        tuple("USES", "Kafka USES partição", "Kafka na prática"),
                        tuple("FEEDS", "outbox FEEDS kafka", "Outbox")
                );
        assertThat(knowledgeReadRepository.findConceptCitations(otherUserId, "outbox")).isEmpty();
    }

    @Test
    void readsASourceAndTheOthersThatCiteTheSameConcepts() {
        assertThat(sourceRepository.findByIdAndAuthorId(kafkaNotes.getId(), userId)).isPresent();
        assertThat(sourceRepository.findByIdAndAuthorId(foreignNotes.getId(), userId)).isEmpty();
        assertThat(knowledgeReadRepository.findRelationsBySourceId(userId, kafkaNotes.getId())).hasSize(1);
        assertThat(knowledgeReadRepository.findRelationsBySourceId(userId, foreignNotes.getId())).isEmpty();
        assertThat(knowledgeReadRepository.findRelatedSources(userId, kafkaNotes.getId(), 10))
                .containsExactly(new RelatedSource(outboxNotes.getId(), "Outbox", List.of("Kafka")));
    }

    @Test
    void suggestsOnlyItemsOfTheUserIgnoringCaseAndAccents() {
        Suggestions byConcept = knowledgeReadRepository.findSuggestions(userId, "PARTICAO", 5);
        Suggestions byTitle = knowledgeReadRepository.findSuggestions(userId, "kafka", 5);

        assertThat(byConcept.questions()).extracting(Suggestions.QuestionSuggestion::text)
                .containsExactly("O que é uma partição?");
        assertThat(byConcept.concepts()).containsExactly(new Suggestions.ConceptSuggestion("partição", 1));
        assertThat(byTitle.concepts()).containsExactly(new Suggestions.ConceptSuggestion("Kafka", 2));
        assertThat(byTitle.sources()).extracting(Suggestions.SourceSuggestion::sourceId)
                .containsExactly(kafkaNotes.getId());
        assertThat(knowledgeReadRepository.findSuggestions(userId, "%", 5)).isEqualTo(Suggestions.empty());
    }

    @Test
    void showsTheSpellingMostUsedByEachUser() {
        store(userId, "More", "2026-01-04T00:00:00Z", "kafka", "HAS", "broker");
        store(userId, "Even more", "2026-01-05T00:00:00Z", "kafka", "HAS", "log");
        entityManager.flush();

        assertThat(knowledgeReadRepository.findConceptLinks(userId))
                .extracting(ConceptLink::subject).contains("kafka").doesNotContain("Kafka");
    }

    @Test
    void replacesTheMentionsOfAChunkAndReadsOnlyTheOnesOfTheUser() {
        UUID chunkId = chunkRepository.findAllBySourceId(kafkaNotes.getId()).getFirst().getId();
        conceptMentionRepository.replaceAll(chunkId, List.of(new ConceptMention("kafka", 1, 3)));
        conceptMentionRepository.replaceAll(chunkId, List.of(
                new ConceptMention("kafka", 0, 5), new ConceptMention("partição", 11, 19)));
        entityManager.flush();

        assertThat(knowledgeReadRepository.findMentionsBySourceId(userId, kafkaNotes.getId())).containsExactly(
                new ChunkMention(chunkId, "Kafka", 0, 5), new ChunkMention(chunkId, "partição", 11, 19));
        assertThat(knowledgeReadRepository.findMentionsBySourceId(otherUserId, kafkaNotes.getId())).isEmpty();
    }

    @Test
    void listsTheProgressFromTheNewestSource() {
        assertThat(sourceRepository.findAllSourcesProgressByAuthorId(userId))
                .extracting(progress -> progress.source().getId(), progress -> progress.source().getCreatedAt())
                .containsExactly(
                        tuple(outboxNotes.getId(), outboxNotes.getCreatedAt()),
                        tuple(kafkaNotes.getId(), kafkaNotes.getCreatedAt())
                );
    }

    private Source store(UUID authorId, String title, String createdAt, String subject, String predicate, String object) {
        Source source = new Source(UUID.randomUUID(), title, "content", authorId, Instant.parse(createdAt));
        sourceRepository.save(source);
        Chunk chunk = Chunk.create(source, subject + " " + predicate + " " + object, 0);
        chunkRepository.save(chunk);
        TripleExtracted triple = TripleExtracted.create(subject, predicate, object, chunk);
        triple.addEmbedding(new float[384]);
        tripleRepository.saveAll(List.of(triple));
        return source;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackages = "com.kairos.module.context_engine.infrastructure.relational.entity")
    @EnableJpaRepositories(basePackages = "com.kairos.module.context_engine.infrastructure.relational.repository")
    static class IntegrationApplication {
    }
}

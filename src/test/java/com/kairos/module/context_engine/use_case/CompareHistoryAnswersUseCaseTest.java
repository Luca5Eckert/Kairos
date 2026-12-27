package com.kairos.module.context_engine.use_case;

import com.kairos.module.context_engine.application.use_case.CompareHistoryAnswersUseCase;
import com.kairos.module.context_engine.domain.model.history.Answer;
import com.kairos.module.context_engine.domain.model.history.AnswerComparison;
import com.kairos.module.context_engine.domain.model.history.AnswerSnapshot;
import com.kairos.module.context_engine.domain.model.history.AnswerSnapshot.RankedPassageSnapshot;
import com.kairos.module.context_engine.domain.port.repository.HistoryRepository;
import com.kairos.share.security.context.RequestContext;
import com.kairos.share.security.context.RequestContextProvider;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CompareHistoryAnswersUseCaseTest {

    @Mock private HistoryRepository historyRepository;
    @Mock private RequestContextProvider requestContextProvider;

    private final UUID userId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();
    private CompareHistoryAnswersUseCase useCase;

    @BeforeEach
    void setUp() {
        when(requestContextProvider.getRequestContext()).thenReturn(new RequestContext(userId, "a@example.com", List.of()));
        useCase = new CompareHistoryAnswersUseCase(historyRepository, requestContextProvider);
    }

    @Test
    void showsWhatEnteredAndLeftFromTheOldestToTheNewestAnswer() {
        UUID questionId = UUID.randomUUID();
        Answer oldest = stored(questionId, 1, "kept", "removed");
        Answer newest = stored(questionId, 2, "added", "kept");

        AnswerComparison comparison = useCase.execute(newest.id(), oldest.id());

        assertThat(comparison.previous()).isEqualTo(oldest);
        assertThat(comparison.added()).extracting(RankedPassageSnapshot::content).containsExactly("added");
        assertThat(comparison.removed()).extracting(RankedPassageSnapshot::content).containsExactly("removed");
        assertThat(comparison.kept()).hasSize(1);
        assertThat(comparison.kept().getFirst().passage().rank()).isEqualTo(2);
        assertThat(comparison.kept().getFirst().previousRank()).isEqualTo(1);
    }

    @Test
    void rejectsAnswersOfDifferentQuestionsAndOfOtherUsers() {
        Answer first = stored(UUID.randomUUID(), 1, "a");
        Answer other = stored(UUID.randomUUID(), 2, "a");
        UUID foreign = UUID.randomUUID();
        when(historyRepository.findAnswerByIdAndUserId(foreign, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(first.id(), other.id())).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> useCase.execute(first.id(), foreign)).isInstanceOf(EntityNotFoundException.class);
    }

    private Answer stored(UUID questionId, long createdAt, String... contents) {
        List<RankedPassageSnapshot> passages = IntStream.range(0, contents.length)
                .mapToObj(index -> new RankedPassageSnapshot(UUID.randomUUID(), sourceId, contents[index], index + 1,
                        0.9, null, 0.9, "GRAPH", "Title", index))
                .toList();
        AnswerSnapshot snapshot = new AnswerSnapshot("hipporag-2",
                new AnswerSnapshot.RetrievalParameters(10, 30, 10, 20, 0.45, 0.85),
                List.of(), passages, List.of(), List.of(), "GRAPH");
        Answer answer = new Answer(UUID.randomUUID(), questionId, 2, snapshot, Instant.ofEpochSecond(createdAt));
        when(historyRepository.findAnswerByIdAndUserId(answer.id(), userId)).thenReturn(Optional.of(answer));
        return answer;
    }
}

package com.kairos.module.context_engine.infrastructure.relational.repository.history;

import com.kairos.module.context_engine.domain.model.history.Answer;
import com.kairos.module.context_engine.domain.model.history.HistoryPage;
import com.kairos.module.context_engine.domain.model.history.HistoryPageRequest;
import com.kairos.module.context_engine.domain.model.history.Question;
import com.kairos.module.context_engine.domain.model.history.QuestionHistory;
import com.kairos.module.context_engine.domain.port.repository.HistoryRepository;
import com.kairos.module.context_engine.infrastructure.relational.entity.AnswerEntity;
import com.kairos.module.context_engine.infrastructure.relational.entity.QuestionEntity;
import com.kairos.module.context_engine.infrastructure.relational.projection.QuestionHistoryProjection;
import com.kairos.module.context_engine.infrastructure.relational.projection.LatestAnswerProjection;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Map;
import java.util.stream.Collectors;

@Repository
public class SpringHistoryRepositoryAdapter implements HistoryRepository {
    private final JpaQuestionRepository questions;
    private final JpaAnswerRepository answers;

    public SpringHistoryRepositoryAdapter(JpaQuestionRepository questions, JpaAnswerRepository answers) {
        this.questions = questions;
        this.answers = answers;
    }

    @Transactional
    public Question saveQuestion(Question question) {
        questions.insertIfAbsent(question.id(), question.userId(), question.text(), question.createdAt());
        return findQuestionByTextAndUserId(question.text(), question.userId())
                .orElseThrow(() -> new IllegalStateException("Question was not stored"));
    }

    public Optional<Question> findQuestionByTextAndUserId(String text, UUID userId) {
        return questions.findSameQuestion(userId, text).map(QuestionEntity::toDomain);
    }


    public void saveAnswer(Answer answer) { answers.save(AnswerEntity.of(answer)); }

    public Optional<Question> findQuestionByIdAndUserId(UUID questionId, UUID userId) {
        return questions.findByIdAndUserId(questionId, userId).map(QuestionEntity::toDomain);
    }

    public Optional<Answer> findAnswerByIdAndUserId(UUID answerId, UUID userId) {
        return answers.findByIdAndUserId(answerId, userId).map(AnswerEntity::toDomain);
    }

    public List<Answer> findAnswersByQuestionIdAndUserId(UUID questionId, UUID userId) {
        return answers.findAllByQuestionIdAndUserId(questionId, userId).stream()
                .map(AnswerEntity::toDomain)
                .toList();
    }

    public HistoryPage<QuestionHistory> findQuestionsByUserId(UUID userId, HistoryPageRequest pageRequest) {
        var page = questions.findHistoryByUserId(userId, PageRequest.of(pageRequest.page(), pageRequest.size()));
        Map<UUID, Boolean> answered = answered(page.getContent());
        return new HistoryPage<>(page.getContent().stream().map(question -> toQuestionHistory(question, answered)).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements());
    }

    public Optional<QuestionHistory> findQuestionHistoryByIdAndUserId(UUID questionId, UUID userId) {
        return questions.findHistoryByIdAndUserId(questionId, userId)
                .map(question -> toQuestionHistory(question, answered(List.of(question))));
    }

    public HistoryPage<Answer> findAnswersByQuestionIdAndUserId(UUID questionId, UUID userId,
                                                                  HistoryPageRequest pageRequest) {
        var page = answers.findPageByQuestionIdAndUserId(questionId, userId,
                PageRequest.of(pageRequest.page(), pageRequest.size()));
        return new HistoryPage<>(page.getContent().stream().map(AnswerEntity::toDomain).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements());
    }

    private Map<UUID, Boolean> answered(List<QuestionHistoryProjection> projections) {
        if (projections.isEmpty()) {
            return Map.of();
        }
        List<UUID> questionIds = projections.stream().map(QuestionHistoryProjection::getId).toList();
        return answers.findLatestByQuestionIds(questionIds).stream()
                .filter(answer -> answer.getAnswered() != null)
                .collect(Collectors.toMap(LatestAnswerProjection::getQuestionId, LatestAnswerProjection::getAnswered));
    }

    private QuestionHistory toQuestionHistory(QuestionHistoryProjection projection, Map<UUID, Boolean> answered) {
        return new QuestionHistory(projection.getId(), projection.getUserId(), projection.getText(),
                projection.getCreatedAt(), projection.getAnswerCount(), projection.getLatestAnswerAt(),
                answered.get(projection.getId()));
    }
}

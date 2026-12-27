package com.kairos.module.context_engine.infrastructure.relational.repository.history;

import com.kairos.module.context_engine.infrastructure.relational.entity.AnswerEntity;
import com.kairos.module.context_engine.infrastructure.relational.projection.LatestAnswerProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Collection;

public interface JpaAnswerRepository extends JpaRepository<AnswerEntity, UUID> {
    @Query("select a from AnswerEntity a, QuestionEntity q where a.questionId = q.id and a.id = :answerId and q.userId = :userId")
    Optional<AnswerEntity> findByIdAndUserId(UUID answerId, UUID userId);

    @Query("select a from AnswerEntity a, QuestionEntity q where a.questionId = q.id and a.questionId = :questionId and q.userId = :userId order by a.createdAt")
    List<AnswerEntity> findAllByQuestionIdAndUserId(UUID questionId, UUID userId);

    @Query(value = """
            select a from AnswerEntity a, QuestionEntity q
            where a.questionId = q.id and a.questionId = :questionId and q.userId = :userId
            order by a.createdAt desc, a.id desc
            """,
            countQuery = """
            select count(a) from AnswerEntity a, QuestionEntity q
            where a.questionId = q.id and a.questionId = :questionId and q.userId = :userId
            """)
    Page<AnswerEntity> findPageByQuestionIdAndUserId(UUID questionId, UUID userId, Pageable pageable);

    /**
     * Tells, for each question, whether its latest answer has any passage. Returns null when it has none because
     * the graph was unavailable, since that does not mean the sources have no answer.
     */
    @Query(value = """
            select distinct on (a.question_id)
                   a.question_id as questionId,
                   case
                       when jsonb_array_length(a.snapshot -> 'rankedPassages') > 0 then true
                       when a.snapshot ->> 'retrievalMode' = 'GRAPH_UNAVAILABLE' then null
                       else false
                   end as answered
            from answers a
            where a.question_id in (:questionIds)
            order by a.question_id, a.created_at desc, a.id desc
            """, nativeQuery = true)
    List<LatestAnswerProjection> findLatestByQuestionIds(Collection<UUID> questionIds);
}

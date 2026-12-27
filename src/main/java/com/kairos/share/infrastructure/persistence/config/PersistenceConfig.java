package com.kairos.share.infrastructure.persistence.config;

import com.kairos.module.context_engine.infrastructure.graph.repository.Neo4jPassageNodeRepository;
import com.kairos.module.context_engine.infrastructure.graph.repository.Neo4jPhraseNodeRepository;
import com.kairos.module.context_engine.infrastructure.relational.entity.AnswerEntity;
import com.kairos.module.context_engine.infrastructure.relational.entity.ChunkEntity;
import com.kairos.module.context_engine.infrastructure.relational.entity.QuestionEntity;
import com.kairos.module.context_engine.infrastructure.relational.entity.SourceEntity;
import com.kairos.module.context_engine.infrastructure.relational.entity.TripleEntity;
import com.kairos.module.context_engine.infrastructure.relational.repository.chunk.JpaChunkRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.history.JpaAnswerRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.history.JpaQuestionRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.source.JpaSourceRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.triple.JpaTripleRepository;
import com.kairos.module.user.infrastructure.persistence.entity.UserEntity;
import com.kairos.module.user.infrastructure.persistence.repository.UserEntityJpaRepository;
import com.kairos.module.context_engine.infrastructure.relational.repository.knowledge.JpaKnowledgeReadRepository;
import com.kairos.module.context_engine.infrastructure.relational.entity.ConceptMentionEntity;
import com.kairos.module.context_engine.infrastructure.relational.repository.mention.JpaConceptMentionRepository;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.neo4j.repository.config.EnableNeo4jRepositories;

@Configuration(proxyBeanMethods = false)
@EnableJpaRepositories(
        basePackageClasses = {
                UserEntityJpaRepository.class,
                JpaChunkRepository.class,
                JpaSourceRepository.class,
                JpaTripleRepository.class,
                JpaQuestionRepository.class,
                JpaAnswerRepository.class,
                JpaKnowledgeReadRepository.class,
                JpaConceptMentionRepository.class
        }
)
@EntityScan(
        basePackageClasses = {
                UserEntity.class,
                ChunkEntity.class,
                SourceEntity.class,
                TripleEntity.class,
                QuestionEntity.class,
                AnswerEntity.class,
                ConceptMentionEntity.class
        }
)
@EnableNeo4jRepositories(
        basePackageClasses = {
                Neo4jPhraseNodeRepository.class,
                Neo4jPassageNodeRepository.class
        }
)
public class PersistenceConfig {
}

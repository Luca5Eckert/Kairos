package com.kairos.module.context_engine.infrastructure.config;

import com.kairos.module.context_engine.application.use_case.RebuildGraphProjectionUseCase;
import com.kairos.module.context_engine.domain.port.graph.GraphProjectionStore;
import com.kairos.module.context_engine.domain.port.repository.ProjectionSourceRepository;
import com.kairos.module.context_engine.infrastructure.graph.projection.Neo4jGraphProjectionStore;
import com.kairos.module.context_engine.infrastructure.relational.repository.projection.JdbcProjectionSourceRepository;
import org.neo4j.driver.Driver;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.neo4j.autoconfigure.Neo4jAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

/**
 * The whole application of the graph rebuild command: the two databases and nothing else. It does not start the HTTP
 * server, the scheduled jobs, the embedding model, or Gemini.
 *
 * <p>It has no {@code @Configuration} so that the component scan of the main application does not load it.
 */
@ImportAutoConfiguration({DataSourceAutoConfiguration.class, Neo4jAutoConfiguration.class})
public class GraphRebuildConfiguration {

    @Bean
    ProjectionSourceRepository projectionSourceRepository(DataSource dataSource) {
        return new JdbcProjectionSourceRepository(new NamedParameterJdbcTemplate(dataSource));
    }

    @Bean
    GraphProjectionStore graphProjectionStore(Driver neo4jDriver) {
        return new Neo4jGraphProjectionStore(neo4jDriver);
    }

    @Bean
    RebuildGraphProjectionUseCase rebuildGraphProjectionUseCase(
            ProjectionSourceRepository sourceRepository,
            GraphProjectionStore graphStore,
            DataSource dataSource
    ) {
        return new RebuildGraphProjectionUseCase(sourceRepository, graphStore,
                new TransactionTemplate(new DataSourceTransactionManager(dataSource)));
    }
}

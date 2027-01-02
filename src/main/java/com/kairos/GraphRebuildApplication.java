package com.kairos;

import com.kairos.module.context_engine.application.command.RebuildGraphProjectionCommand;
import com.kairos.module.context_engine.application.use_case.RebuildGraphProjectionUseCase;
import com.kairos.module.context_engine.infrastructure.config.GraphRebuildConfiguration;
import com.kairos.module.context_engine.presentation.cli.GraphRebuildArguments;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * Entry point of the administrative command that rebuilds the Neo4j projection from PostgreSQL. Like
 * {@link KairosApplication}, it only puts the layers together.
 */
@Slf4j
public final class GraphRebuildApplication {

    static final String NAME = "graph-rebuild";

    /** The whole scope was reconciled. */
    public static final int COMPLETE = 0;
    /** Something was skipped or failed. */
    public static final int INCOMPLETE = 1;
    public static final int INVALID_ARGUMENTS = 2;

    private GraphRebuildApplication() {
    }

    /**
     * @param springArguments configuration that overrides the environment, such as {@code --spring.datasource.url=...}
     * @return the exit code of the process
     */
    public static int run(String[] args, String... springArguments) {
        RebuildGraphProjectionCommand command;
        try {
            command = GraphRebuildArguments.parse(args);
        } catch (IllegalArgumentException exception) {
            System.err.println(exception.getMessage());
            System.err.println(GraphRebuildArguments.USAGE);
            return INVALID_ARGUMENTS;
        }

        try (var context = new SpringApplicationBuilder(GraphRebuildConfiguration.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .run(springArguments)) {
            return context.getBean(RebuildGraphProjectionUseCase.class).execute(command).isComplete()
                    ? COMPLETE
                    : INCOMPLETE;
        } catch (RuntimeException exception) {
            log.error("The graph rebuild could not run", exception);
            return INCOMPLETE;
        }
    }
}

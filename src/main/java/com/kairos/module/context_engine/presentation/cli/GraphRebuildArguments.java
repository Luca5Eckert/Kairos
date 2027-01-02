package com.kairos.module.context_engine.presentation.cli;

import com.kairos.module.context_engine.application.command.RebuildGraphProjectionCommand;
import com.kairos.module.context_engine.domain.model.projection.RebuildScope;

import java.util.UUID;

/** Reads the arguments of the command line. */
public final class GraphRebuildArguments {

    public static final String USAGE = """
            Usage: graph-rebuild (--source=<id> | --user=<id> | --all) [options]

              --source=<id>        reconcile one source
              --user=<id>          reconcile the sources of one user and remove obsolete data of that user
              --all                reconcile every source and remove all obsolete data
              --dry-run            only report the differences, without changing the graph
              --batch-size=<n>     chunks in each Neo4j transaction (default 100)
              --resume-after=<id>  continue after this source, as reported by a run that stopped
            """;

    private static final int DEFAULT_BATCH_SIZE = 100;

    private GraphRebuildArguments() {
    }

    /** @throws IllegalArgumentException when the arguments are not valid */
    public static RebuildGraphProjectionCommand parse(String... args) {
        RebuildScope scope = null;
        boolean dryRun = false;
        int batchSize = DEFAULT_BATCH_SIZE;
        UUID resumeAfter = null;

        for (String arg : args) {
            String[] parts = arg.split("=", 2);
            String value = parts.length == 2 ? parts[1] : null;
            switch (parts[0]) {
                case "--source" -> scope = single(scope, new RebuildScope.OneSource(id(arg, value)));
                case "--user" -> scope = single(scope, new RebuildScope.OneUser(id(arg, value)));
                case "--all" -> {
                    requireNoValue(arg, value);
                    scope = single(scope, new RebuildScope.Everything());
                }
                case "--dry-run" -> {
                    requireNoValue(arg, value);
                    dryRun = true;
                }
                case "--batch-size" -> batchSize = size(arg, value);
                case "--resume-after" -> resumeAfter = id(arg, value);
                default -> throw new IllegalArgumentException("Unknown argument: " + arg);
            }
        }

        if (scope == null) {
            throw new IllegalArgumentException("Choose --source, --user, or --all");
        }
        if (resumeAfter != null && scope instanceof RebuildScope.OneSource) {
            throw new IllegalArgumentException("--resume-after cannot be used with --source");
        }
        return new RebuildGraphProjectionCommand(scope, dryRun, batchSize, resumeAfter);
    }

    private static RebuildScope single(RebuildScope current, RebuildScope chosen) {
        if (current != null) {
            throw new IllegalArgumentException("Choose only one of --source, --user, and --all");
        }
        return chosen;
    }

    private static UUID id(String arg, String value) {
        try {
            return UUID.fromString(value == null ? "" : value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Expected an id: " + arg);
        }
    }

    private static int size(String arg, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Expected a number: " + arg);
        }
    }

    /** Refuses --dry-run=false, which would otherwise be read as a dry run. */
    private static void requireNoValue(String arg, String value) {
        if (value != null) {
            throw new IllegalArgumentException("Unexpected value: " + arg);
        }
    }
}

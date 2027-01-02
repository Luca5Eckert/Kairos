package com.kairos.module.context_engine.presentation.cli;

import com.kairos.GraphRebuildApplication;
import com.kairos.module.context_engine.application.command.RebuildGraphProjectionCommand;
import com.kairos.module.context_engine.domain.model.projection.RebuildScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GraphRebuildArgumentsTest {

    private static final UUID ID = UUID.fromString("0b6f2f5e-4a55-4a53-9c3f-3f4b0f1f7c11");

    @Test
    void readsEachScope() {
        assertThat(GraphRebuildArguments.parse("--source=" + ID))
                .isEqualTo(new RebuildGraphProjectionCommand(new RebuildScope.OneSource(ID), false, 100, null));
        assertThat(GraphRebuildArguments.parse("--user=" + ID).scope()).isEqualTo(new RebuildScope.OneUser(ID));
        assertThat(GraphRebuildArguments.parse("--all", "--dry-run", "--batch-size=5", "--resume-after=" + ID))
                .isEqualTo(new RebuildGraphProjectionCommand(new RebuildScope.Everything(), true, 5, ID));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "--dry-run",
            "--source",
            "--source=abc",
            "--all=true",
            "--all --dry-run=false",
            "--all --batch-size",
            "--all --batch-size=0",
            "--all --batch-size=x",
            "--all --dryrun",
            "--all --user=0b6f2f5e-4a55-4a53-9c3f-3f4b0f1f7c11",
            "--source=0b6f2f5e-4a55-4a53-9c3f-3f4b0f1f7c11 --resume-after=0b6f2f5e-4a55-4a53-9c3f-3f4b0f1f7c11"
    })
    void rejectsInvalidArguments(String line) {
        String[] args = line.isEmpty() ? new String[0] : line.split(" ");

        assertThatThrownBy(() -> GraphRebuildArguments.parse(args)).isInstanceOf(IllegalArgumentException.class);
        assertThat(GraphRebuildApplication.run(args)).isEqualTo(GraphRebuildApplication.INVALID_ARGUMENTS);
    }
}

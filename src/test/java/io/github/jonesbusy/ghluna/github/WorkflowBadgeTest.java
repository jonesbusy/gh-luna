package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WorkflowBadgeTest {

    @Test
    void aBadgeNamesItsWorkflowByFile() {
        assertEquals(
                Optional.of(new WorkflowBadge(
                        new RepoRef("o", "r"), "build.yml", false, Optional.empty(), Optional.empty())),
                WorkflowBadge.parse("https://github.com/o/r/actions/workflows/build.yml/badge.svg"));
    }

    @Test
    void anOlderBadgeNamesItsWorkflowByName() {
        assertEquals(
                Optional.of(new WorkflowBadge(
                        new RepoRef("o", "r"), "Quarkus CI", true, Optional.empty(), Optional.empty())),
                WorkflowBadge.parse("https://github.com/o/r/workflows/Quarkus%20CI/badge.svg"));
    }

    @Test
    void aBadgeKeepsItsBranchAndEvent() {
        WorkflowBadge badge = WorkflowBadge.parse(
                        "https://github.com/o/r/actions/workflows/ci.yml/badge.svg?branch=release%2F1.x&event=push")
                .orElseThrow();

        assertEquals(Optional.of("release/1.x"), badge.branch());
        assertEquals(Optional.of("push"), badge.event());
    }

    @Test
    void anyOtherImageIsNoWorkflowBadge() {
        assertEquals(Optional.empty(), WorkflowBadge.parse("https://img.shields.io/badge/a-b-c"));
        assertEquals(Optional.empty(), WorkflowBadge.parse("https://codecov.io/gh/o/r/branch/main/graph/badge.svg"));
        assertEquals(Optional.empty(), WorkflowBadge.parse("https://github.com/o/r/blob/main/badge.svg"));
    }
}

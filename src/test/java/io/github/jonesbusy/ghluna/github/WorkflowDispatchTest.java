package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WorkflowDispatchTest {

    private static final Workflow CI = new Workflow(7, "CI", ".github/workflows/ci.yml", "active", "");

    @Test
    void theInputsOfTheTriggerAreReadInTheOrderOfTheFile() {
        Optional<WorkflowDispatch> form = WorkflowDispatch.parse(CI, """
                name: CI
                on:
                  push:
                  workflow_dispatch:
                    inputs:
                      version:
                        description: The version to release
                        required: true
                      level:
                        type: choice
                        options: [patch, minor, major]
                        default: minor
                      dry-run:
                        type: boolean
                        default: true
                      retries:
                        type: number
                jobs: {}
                """);

        List<WorkflowDispatch.Input> inputs = form.orElseThrow().inputs();
        assertEquals(
                List.of("version", "level", "dry-run", "retries"),
                inputs.stream().map(WorkflowDispatch.Input::name).toList());
        WorkflowDispatch.Input version = inputs.getFirst();
        assertEquals(WorkflowDispatch.Type.STRING, version.type());
        assertTrue(version.required());
        assertEquals("The version to release", version.description());
        assertFalse(version.choice());
        WorkflowDispatch.Input level = inputs.get(1);
        assertEquals(List.of("patch", "minor", "major"), level.options());
        assertEquals("minor", level.value());
        WorkflowDispatch.Input dryRun = inputs.get(2);
        assertEquals(List.of("true", "false"), dryRun.options());
        assertEquals("true", dryRun.value());
        assertEquals(WorkflowDispatch.Type.NUMBER, inputs.get(3).type());
    }

    @Test
    void aTriggerWithoutInputsIsFoundInEveryFormOfOn() {
        assertTrue(WorkflowDispatch.parse(CI, "on: workflow_dispatch\n")
                .orElseThrow()
                .inputs()
                .isEmpty());
        assertTrue(WorkflowDispatch.parse(CI, "on: [push, workflow_dispatch]\n").isPresent());
        assertTrue(WorkflowDispatch.parse(CI, "on:\n  workflow_dispatch:\n").isPresent());
    }

    @Test
    void aWorkflowWithoutTheTriggerCannotRunByHand() {
        assertTrue(WorkflowDispatch.parse(CI, "on: [push, pull_request]\n").isEmpty());
        assertTrue(WorkflowDispatch.parse(CI, "on:\n  push:\n    branches: [main]\n")
                .isEmpty());
        assertTrue(WorkflowDispatch.parse(CI, "not: [yaml").isEmpty());
        assertTrue(WorkflowDispatch.parse(CI, "").isEmpty());
    }

    @Test
    void inputsWrittenOnceAndNamedAgainAreRead() {
        WorkflowDispatch form = WorkflowDispatch.parse(CI, """
                on:
                  workflow_call:
                    inputs: &inputs
                      version:
                        required: true
                        type: string
                        default: 1.10
                  workflow_dispatch:
                    inputs: *inputs
                """).orElseThrow();

        assertEquals(
                List.of(new WorkflowDispatch.Input(
                        "version", "", WorkflowDispatch.Type.STRING, true, "1.10", List.of())),
                form.inputs());
    }
}

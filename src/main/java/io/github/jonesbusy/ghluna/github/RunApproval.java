package io.github.jonesbusy.ghluna.github;

import java.util.List;
import java.util.Optional;

/**
 * Workflow runs GitHub holds until a maintainer approves them, with what the confirmation must say before it: who
 * wrote the code, where it comes from, and whether the pull request changes the workflows themselves.
 *
 * @param runs the runs to approve, never empty
 * @param pull the pull request the runs test, when it could be found
 * @param workflowFiles the files of the pull request under {@code .github/}; empty when its files could not be read
 * @param allFilesRead whether every file of the pull request was looked at: GitHub lists only its first 3000, so a
 *     larger one may change more under {@code .github/} than {@code workflowFiles} names
 */
public record RunApproval(
        List<WorkflowRun> runs, Optional<Integer> pull, Optional<List<String>> workflowFiles, boolean allFilesRead) {

    /** Where workflows, composite actions and their settings live: a change there runs as the workflow itself. */
    public static final String WORKFLOW_FOLDER = ".github/";

    public RunApproval {
        runs = List.copyOf(runs);
        if (runs.isEmpty()) {
            throw new IllegalArgumentException("No run to approve");
        }
        workflowFiles = workflowFiles.map(List::copyOf);
    }

    /** Runs whose pull request's files were all looked at, or could not be read at all. */
    public RunApproval(List<WorkflowRun> runs, Optional<Integer> pull, Optional<List<String>> workflowFiles) {
        this(runs, pull, workflowFiles, true);
    }

    /**
     * Who wrote the code, empty when unknown. The actor of a fork's run is its author, but the actor of a run held in
     * the repository itself is the user who asked Copilot for the change.
     */
    public String author() {
        WorkflowRun run = runs.getFirst();
        return switch (run.origin()) {
            case FORK -> run.actor();
            case REPOSITORY -> "";
            case COPILOT -> "Copilot";
        };
    }

    /** Whether the code comes from another repository: its runs then get no secret and a read-only token. */
    public boolean fromFork() {
        return runs.getFirst().fromFork();
    }

    /** The repository the code comes from, {@code owner/name}; empty when GitHub did not say. */
    public String source() {
        return runs.getFirst().headRepo();
    }

    /** Whether the pull request changes a file under {@code .github/}: unknown counts as no, and says so elsewhere. */
    public boolean changesWorkflows() {
        return workflowFiles.map(files -> !files.isEmpty()).orElse(false);
    }
}

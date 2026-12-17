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
 */
public record RunApproval(List<WorkflowRun> runs, Optional<Integer> pull, Optional<List<String>> workflowFiles) {

    /** Where workflows, composite actions and their settings live: a change there runs as the workflow itself. */
    public static final String WORKFLOW_FOLDER = ".github/";

    public RunApproval {
        runs = List.copyOf(runs);
        if (runs.isEmpty()) {
            throw new IllegalArgumentException("No run to approve");
        }
        workflowFiles = workflowFiles.map(List::copyOf);
    }

    /** Who started the runs: the author of the pull request, for a run held for approval. */
    public String author() {
        return runs.getFirst().actor();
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

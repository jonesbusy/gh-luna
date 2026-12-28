package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.RunApproval;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import java.util.ArrayList;
import java.util.List;

/**
 * What the confirmation says before workflow runs held for a maintainer are approved, on the pull request screen and on
 * the actions tab alike: the runs, the author and where the code comes from, then why to look before approving.
 */
final class RunApprovalText {

    /** Files under {@code .github/} named in the warning before the rest are counted. */
    private static final int FILES_NAMED = 3;

    enum Level {
        /** The pull request changes what the workflow itself does. */
        DANGER,
        WARNING,
        /** Reassurance, still worth reading: nothing under {@code .github/} changes. */
        FINE
    }

    /** One line under the question, with the symbol it starts with so it reads without colour. */
    record Caution(Level level, String text) {

        String symbol() {
            return switch (level) {
                case DANGER -> "✗";
                case WARNING -> "!";
                case FINE -> "✓";
            };
        }
    }

    private RunApprovalText() {}

    static String question(RunApproval approval) {
        List<WorkflowRun> runs = approval.runs();
        String what = runs.size() == 1
                ? "the workflow run “" + runs.getFirst().workflow() + "”"
                : runs.size() + " workflow runs ("
                        + String.join(
                                ", ",
                                runs.stream()
                                        .map(WorkflowRun::workflow)
                                        .distinct()
                                        .toList())
                        + ")";
        String of = approval.pull()
                .map(number -> " of #" + number)
                .orElse(" of " + runs.getFirst().branch());
        String from = !approval.fromFork()
                ? " from this repository"
                : approval.source().isBlank() ? "" : " from " + approval.source();
        String by = approval.author().isBlank() ? "" : " by " + approval.author();
        return "Approve " + what + of + from + by + "?";
    }

    /**
     * Why to look first, most serious first. {@code diffKey} says the pull request screen is behind, where {@code v}
     * shows the diff.
     */
    static List<Caution> cautions(RunApproval approval, boolean diffKey) {
        List<Caution> cautions = new ArrayList<>();
        if (approval.changesWorkflows()) {
            List<String> files = approval.workflowFiles().orElseThrow();
            String named = String.join(", ", files.subList(0, Math.min(FILES_NAMED, files.size())));
            int more = files.size() - FILES_NAMED;
            cautions.add(new Caution(
                    Level.DANGER,
                    "It changes " + RunApproval.WORKFLOW_FOLDER + ": " + named
                            + (more > 0 ? " and " + more + " more" : "")
                            + ". The run follows these files as the pull request wrote them."
                            + (approval.allFilesRead()
                                    ? ""
                                    : " GitHub lists only the first 3000 files of #"
                                            + approval.pull().orElseThrow() + ": check the others on GitHub.")));
        }
        String who = approval.author().isBlank() ? "the author" : approval.author();
        cautions.add(new Caution(
                Level.WARNING,
                "Approving runs code written by " + who + " on this repository's runners. Read "
                        + (diffKey ? "the diff (v)" : "the pull request's diff") + " first."));
        if (!approval.fromFork()) {
            cautions.add(new Caution(
                    Level.WARNING,
                    "Its branch is in this repository, not in a fork: the run may read the secrets and get write"
                            + " access."));
        }
        if (approval.pull().isEmpty()) {
            cautions.add(new Caution(
                    Level.WARNING,
                    "No open pull request found for "
                            + approval.runs().getFirst().branch() + ": check its files under "
                            + RunApproval.WORKFLOW_FOLDER + " on GitHub."));
        } else if (approval.workflowFiles().isEmpty()) {
            cautions.add(new Caution(
                    Level.WARNING,
                    "Could not read every file of #" + approval.pull().get() + ": check " + RunApproval.WORKFLOW_FOLDER
                            + " on GitHub."));
        } else if (!approval.changesWorkflows()) {
            cautions.add(new Caution(Level.FINE, "It changes nothing under " + RunApproval.WORKFLOW_FOLDER + "."));
        }
        return cautions;
    }
}

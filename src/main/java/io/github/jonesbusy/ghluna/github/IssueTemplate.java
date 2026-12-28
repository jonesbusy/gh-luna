package io.github.jonesbusy.ghluna.github;

import java.util.List;
import java.util.Optional;

/**
 * One issue template of a repository, an issue form or a Markdown template, as the new issue popup offers it.
 *
 * @param file the template's file name in {@code .github/ISSUE_TEMPLATE}, which orders the templates as GitHub does
 * @param about the template's description, empty when it has none
 * @param title the title a new issue starts with
 * @param body the description a new issue starts with: an issue form becomes the Markdown GitHub writes from it
 * @param labels the labels a new issue gets; GitHub drops them when the user cannot push to the repository
 * @param assignees the users a new issue is assigned to, dropped as the labels are
 * @param type the issue type a new issue gets, when the template names one
 */
public record IssueTemplate(
        String file,
        String name,
        String about,
        String title,
        String body,
        List<String> labels,
        List<String> assignees,
        Optional<String> type) {

    public IssueTemplate {
        labels = List.copyOf(labels);
        assignees = assignees.stream()
                .filter(login -> !CopilotTarget.isAgent(login))
                .toList();
    }

    /** The blank issue: no title, no description, nothing set. */
    public static IssueTemplate blank() {
        return new IssueTemplate("", "Blank issue", "", "", "", List.of(), List.of(), Optional.empty());
    }

    public boolean isBlank() {
        return file.isEmpty();
    }
}

package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One pull request as GitHub reports it. {@code mergeable} is empty while GitHub is still computing it, and {@code
 * mergeState} is GitHub's word for the merge: clean, blocked, behind, dirty, unstable, draft, has_hooks or unknown.
 * {@code body} is the description, in Markdown, empty when there is none. {@code labelColors} holds GitHub's colour of
 * each label, as {@code 0xRRGGBB}. {@code autoMerge} is the method GitHub will merge with once the requirements pass,
 * empty when auto-merge is off; {@code settings} is what the repository allows. {@code adminAccess} says the user may
 * merge past branch protection: an admin of the repository, or a bypass actor of its rulesets.
 */
public record PullRequest(
        RepoRef repo,
        int number,
        String title,
        String author,
        WorkItem.State state,
        boolean draft,
        String base,
        String head,
        String headSha,
        Optional<Boolean> mergeable,
        String mergeState,
        boolean adminAccess,
        String url,
        List<String> assignees,
        List<String> labels,
        String body,
        Map<String, Integer> labelColors,
        Optional<MergeMethod> autoMerge,
        MergeSettings settings) {

    public PullRequest {
        labelColors = Map.copyOf(labelColors);
        assignees = List.copyOf(assignees);
        labels = List.copyOf(labels);
        body = body == null ? "" : body;
    }

    /** A pull request without auto-merge, whose repository's merge settings are not known. */
    public PullRequest(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            boolean draft,
            String base,
            String head,
            String headSha,
            Optional<Boolean> mergeable,
            String mergeState,
            boolean adminAccess,
            String url,
            List<String> assignees,
            List<String> labels,
            String body,
            Map<String, Integer> labelColors) {
        this(
                repo,
                number,
                title,
                author,
                state,
                draft,
                base,
                head,
                headSha,
                mergeable,
                mergeState,
                adminAccess,
                url,
                assignees,
                labels,
                body,
                labelColors,
                Optional.empty(),
                MergeSettings.UNKNOWN);
    }

    /** The same pull request, with whether the user may merge it past branch protection. */
    public PullRequest withAdminAccess(boolean value) {
        return new PullRequest(
                repo,
                number,
                title,
                author,
                state,
                draft,
                base,
                head,
                headSha,
                mergeable,
                mergeState,
                value,
                url,
                assignees,
                labels,
                body,
                labelColors,
                autoMerge,
                settings);
    }

    /** The same pull request, with what its repository allows when it merges. */
    public PullRequest withSettings(MergeSettings value) {
        return new PullRequest(
                repo,
                number,
                title,
                author,
                state,
                draft,
                base,
                head,
                headSha,
                mergeable,
                mergeState,
                adminAccess,
                url,
                assignees,
                labels,
                body,
                labelColors,
                autoMerge,
                value);
    }

    /** A pull request whose labels come without GitHub's colours. */
    public PullRequest(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            boolean draft,
            String base,
            String head,
            String headSha,
            Optional<Boolean> mergeable,
            String mergeState,
            boolean adminAccess,
            String url,
            List<String> assignees,
            List<String> labels,
            String body) {
        this(
                repo,
                number,
                title,
                author,
                state,
                draft,
                base,
                head,
                headSha,
                mergeable,
                mergeState,
                adminAccess,
                url,
                assignees,
                labels,
                body,
                Map.of());
    }

    /** A pull request without a description. */
    public PullRequest(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            boolean draft,
            String base,
            String head,
            String headSha,
            Optional<Boolean> mergeable,
            String mergeState,
            boolean adminAccess,
            String url,
            List<String> assignees,
            List<String> labels) {
        this(
                repo,
                number,
                title,
                author,
                state,
                draft,
                base,
                head,
                headSha,
                mergeable,
                mergeState,
                adminAccess,
                url,
                assignees,
                labels,
                "");
    }

    /** A pull request with no labels. */
    public PullRequest(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            boolean draft,
            String base,
            String head,
            String headSha,
            Optional<Boolean> mergeable,
            String mergeState,
            boolean adminAccess,
            String url,
            List<String> assignees) {
        this(
                repo,
                number,
                title,
                author,
                state,
                draft,
                base,
                head,
                headSha,
                mergeable,
                mergeState,
                adminAccess,
                url,
                assignees,
                List.of());
    }

    /** A pull request nobody is assigned to. */
    public PullRequest(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            boolean draft,
            String base,
            String head,
            String headSha,
            Optional<Boolean> mergeable,
            String mergeState,
            boolean adminAccess,
            String url) {
        this(
                repo,
                number,
                title,
                author,
                state,
                draft,
                base,
                head,
                headSha,
                mergeable,
                mergeState,
                adminAccess,
                url,
                List.of(),
                List.of());
    }

    /** Whether {@code login} is among the assignees. GitHub logins ignore case. */
    public boolean assigned(String login) {
        return assignees.stream().anyMatch(login::equalsIgnoreCase);
    }
}

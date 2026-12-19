package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One issue as GitHub reports it. {@code stateReason} is GitHub's word for why it closed: completed, not_planned or
 * duplicate, empty while it is open or when GitHub does not say. {@code body} is the description, in Markdown.
 * {@code labelColors} holds GitHub's colour of each label, as {@code 0xRRGGBB}. {@code reactions} are the reactions on
 * the description. {@code pinned} says whether it is pinned to its repository, empty when GitHub did not say.
 * {@code lock} says whether its conversation is locked, and why. {@code subscription} says whether the user is
 * subscribed to it, empty when GitHub did not say.
 */
public record Issue(
        RepoRef repo,
        int number,
        String title,
        String author,
        WorkItem.State state,
        String stateReason,
        Instant createdAt,
        String url,
        List<String> assignees,
        List<String> labels,
        String body,
        Map<String, Integer> labelColors,
        ReactionTally reactions,
        Optional<Boolean> pinned,
        Lock lock,
        Optional<Subscription> subscription) {

    public Issue {
        lock = lock == null ? Lock.UNLOCKED : lock;
        subscription = subscription == null ? Optional.empty() : subscription;
        pinned = pinned == null ? Optional.empty() : pinned;
        reactions = reactions == null ? ReactionTally.NONE : reactions;
        labelColors = Map.copyOf(labelColors);
        assignees = List.copyOf(assignees);
        labels = List.copyOf(labels);
        stateReason = stateReason == null ? "" : stateReason;
        body = body == null ? "" : body;
    }

    /** An issue whose subscription is not known. */
    public Issue(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            String stateReason,
            Instant createdAt,
            String url,
            List<String> assignees,
            List<String> labels,
            String body,
            Map<String, Integer> labelColors,
            ReactionTally reactions,
            Optional<Boolean> pinned,
            Lock lock) {
        this(
                repo,
                number,
                title,
                author,
                state,
                stateReason,
                createdAt,
                url,
                assignees,
                labels,
                body,
                labelColors,
                reactions,
                pinned,
                lock,
                Optional.empty());
    }

    /** An issue whose conversation is not locked. */
    public Issue(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            String stateReason,
            Instant createdAt,
            String url,
            List<String> assignees,
            List<String> labels,
            String body,
            Map<String, Integer> labelColors,
            ReactionTally reactions,
            Optional<Boolean> pinned) {
        this(
                repo,
                number,
                title,
                author,
                state,
                stateReason,
                createdAt,
                url,
                assignees,
                labels,
                body,
                labelColors,
                reactions,
                pinned,
                Lock.UNLOCKED);
    }

    /** An issue whose pinned state is not known. */
    public Issue(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            String stateReason,
            Instant createdAt,
            String url,
            List<String> assignees,
            List<String> labels,
            String body,
            Map<String, Integer> labelColors,
            ReactionTally reactions) {
        this(
                repo,
                number,
                title,
                author,
                state,
                stateReason,
                createdAt,
                url,
                assignees,
                labels,
                body,
                labelColors,
                reactions,
                Optional.empty());
    }

    /** An issue without reactions on its description. */
    public Issue(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            String stateReason,
            Instant createdAt,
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
                stateReason,
                createdAt,
                url,
                assignees,
                labels,
                body,
                labelColors,
                ReactionTally.NONE);
    }

    /** The same issue, with {@code value} as the reactions on its description. */
    public Issue withReactions(ReactionTally value) {
        return new Issue(
                repo,
                number,
                title,
                author,
                state,
                stateReason,
                createdAt,
                url,
                assignees,
                labels,
                body,
                labelColors,
                value,
                pinned,
                lock,
                subscription);
    }

    /** The same issue, pinned to its repository or not. */
    public Issue withPinned(boolean value) {
        return new Issue(
                repo,
                number,
                title,
                author,
                state,
                stateReason,
                createdAt,
                url,
                assignees,
                labels,
                body,
                labelColors,
                reactions,
                Optional.of(value),
                lock,
                subscription);
    }

    /** The same issue, with its conversation locked or not. */
    public Issue withLock(Lock value) {
        return new Issue(
                repo,
                number,
                title,
                author,
                state,
                stateReason,
                createdAt,
                url,
                assignees,
                labels,
                body,
                labelColors,
                reactions,
                pinned,
                value,
                subscription);
    }

    /** An issue whose labels come without GitHub's colours. */
    public Issue(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            String stateReason,
            Instant createdAt,
            String url,
            List<String> assignees,
            List<String> labels,
            String body) {
        this(repo, number, title, author, state, stateReason, createdAt, url, assignees, labels, body, Map.of());
    }

    /** Whether {@code login} is among the assignees. GitHub logins ignore case. */
    public boolean assigned(String login) {
        return assignees.stream().anyMatch(login::equalsIgnoreCase);
    }

    /** The same issue, with whether the user is subscribed to it. */
    public Issue withSubscription(Subscription value) {
        return new Issue(
                repo,
                number,
                title,
                author,
                state,
                stateReason,
                createdAt,
                url,
                assignees,
                labels,
                body,
                labelColors,
                reactions,
                pinned,
                lock,
                Optional.of(value));
    }
}

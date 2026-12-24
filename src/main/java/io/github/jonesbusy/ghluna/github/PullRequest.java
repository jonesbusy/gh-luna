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
 * merge past branch protection: an admin of the repository, or a bypass actor of its rulesets. {@code reactions} are
 * the reactions on the description. {@code headBranch} is the head branch as GitHub has it now, read for a merged pull
 * request only. {@code lock} says whether its conversation is locked, and why. {@code subscription} says whether the
 * user is subscribed to it, empty when GitHub did not say. {@code association} is its author's relationship with the
 * repository. {@code reviewRequests} are the users and teams asked to review it who have not reviewed since: logins,
 * then teams as {@code org/slug} (see {@link Reviewers}). {@code headRepo} is the repository of the head branch: a fork
 * for a pull request from one, empty when that fork is deleted. {@code stack} is its place in a stack of pull requests,
 * empty when it is in none.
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
        MergeSettings settings,
        ReactionTally reactions,
        HeadBranch headBranch,
        Lock lock,
        Optional<Subscription> subscription,
        Association association,
        List<String> reviewRequests,
        Optional<RepoRef> headRepo,
        Optional<StackPlace> stack) {

    public PullRequest {
        stack = stack == null ? Optional.empty() : stack;
        headRepo = headRepo == null ? Optional.empty() : headRepo;
        reviewRequests = reviewRequests == null ? List.of() : List.copyOf(reviewRequests);
        association = association == null ? Association.NONE : association;
        lock = lock == null ? Lock.UNLOCKED : lock;
        subscription = subscription == null ? Optional.empty() : subscription;
        reactions = reactions == null ? ReactionTally.NONE : reactions;
        headBranch = headBranch == null ? HeadBranch.UNKNOWN : headBranch;
        labelColors = Map.copyOf(labelColors);
        assignees = List.copyOf(assignees);
        labels = List.copyOf(labels);
        body = body == null ? "" : body;
    }

    /** A pull request in no stack. */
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
            Map<String, Integer> labelColors,
            Optional<MergeMethod> autoMerge,
            MergeSettings settings,
            ReactionTally reactions,
            HeadBranch headBranch,
            Lock lock,
            Optional<Subscription> subscription,
            Association association,
            List<String> reviewRequests,
            Optional<RepoRef> headRepo) {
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
                autoMerge,
                settings,
                reactions,
                headBranch,
                lock,
                subscription,
                association,
                reviewRequests,
                headRepo,
                Optional.empty());
    }

    /** A pull request nobody is asked to review. */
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
            Map<String, Integer> labelColors,
            Optional<MergeMethod> autoMerge,
            MergeSettings settings,
            ReactionTally reactions,
            HeadBranch headBranch,
            Lock lock,
            Optional<Subscription> subscription,
            Association association) {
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
                autoMerge,
                settings,
                reactions,
                headBranch,
                lock,
                subscription,
                association,
                List.of(),
                Optional.empty());
    }

    /** A pull request whose author's association with the repository is not known. */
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
            Map<String, Integer> labelColors,
            Optional<MergeMethod> autoMerge,
            MergeSettings settings,
            ReactionTally reactions,
            HeadBranch headBranch,
            Lock lock,
            Optional<Subscription> subscription) {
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
                autoMerge,
                settings,
                reactions,
                headBranch,
                lock,
                subscription,
                Association.NONE);
    }

    /** A pull request whose subscription is not known. */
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
            Map<String, Integer> labelColors,
            Optional<MergeMethod> autoMerge,
            MergeSettings settings,
            ReactionTally reactions,
            HeadBranch headBranch,
            Lock lock) {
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
                autoMerge,
                settings,
                reactions,
                headBranch,
                lock,
                Optional.empty());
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

    /** A pull request without reactions on its description. */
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
            Map<String, Integer> labelColors,
            Optional<MergeMethod> autoMerge,
            MergeSettings settings) {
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
                autoMerge,
                settings,
                ReactionTally.NONE);
    }

    /** A pull request whose head branch is not read. */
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
            Map<String, Integer> labelColors,
            Optional<MergeMethod> autoMerge,
            MergeSettings settings,
            ReactionTally reactions) {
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
                autoMerge,
                settings,
                reactions,
                HeadBranch.UNKNOWN);
    }

    /** A pull request whose conversation is not locked. */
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
            Map<String, Integer> labelColors,
            Optional<MergeMethod> autoMerge,
            MergeSettings settings,
            ReactionTally reactions,
            HeadBranch headBranch) {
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
                autoMerge,
                settings,
                reactions,
                headBranch,
                Lock.UNLOCKED);
    }

    /** The same pull request, with its conversation locked or not. */
    public PullRequest withLock(Lock value) {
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
                settings,
                reactions,
                headBranch,
                value,
                subscription,
                association,
                reviewRequests,
                headRepo,
                stack);
    }

    /** The same pull request, with its head branch as GitHub has it now. */
    public PullRequest withHeadBranch(HeadBranch value) {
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
                settings,
                reactions,
                value,
                lock,
                subscription,
                association,
                reviewRequests,
                headRepo,
                stack);
    }

    /** The same pull request, with {@code value} as the reactions on its description. */
    public PullRequest withReactions(ReactionTally value) {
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
                settings,
                value,
                headBranch,
                lock,
                subscription,
                association,
                reviewRequests,
                headRepo,
                stack);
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
                settings,
                reactions,
                headBranch,
                lock,
                subscription,
                association,
                reviewRequests,
                headRepo,
                stack);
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
                value,
                reactions,
                headBranch,
                lock,
                subscription,
                association,
                reviewRequests,
                headRepo,
                stack);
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

    /** The same pull request, with its author's association with the repository. */
    public PullRequest withAssociation(Association value) {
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
                settings,
                reactions,
                headBranch,
                lock,
                subscription,
                value,
                reviewRequests,
                headRepo,
                stack);
    }

    /** Whether {@code login} is among the assignees. GitHub logins ignore case. */
    public boolean assigned(String login) {
        return assignees.stream().anyMatch(login::equalsIgnoreCase);
    }

    /** The same pull request, with whether the user is subscribed to it. */
    public PullRequest withSubscription(Subscription value) {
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
                settings,
                reactions,
                headBranch,
                lock,
                Optional.of(value),
                association,
                reviewRequests,
                headRepo,
                stack);
    }

    /** The same pull request, with the users and teams asked to review it. */
    public PullRequest withReviewRequests(List<String> value) {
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
                settings,
                reactions,
                headBranch,
                lock,
                subscription,
                association,
                value,
                headRepo,
                stack);
    }

    /** The same pull request, with the repository its head branch is in. */
    public PullRequest withHeadRepo(Optional<RepoRef> value) {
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
                settings,
                reactions,
                headBranch,
                lock,
                subscription,
                association,
                reviewRequests,
                value,
                stack);
    }

    /** The same pull request, with its place in a stack, or none. */
    public PullRequest withStack(Optional<StackPlace> value) {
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
                settings,
                reactions,
                headBranch,
                lock,
                subscription,
                association,
                reviewRequests,
                headRepo,
                value);
    }
}

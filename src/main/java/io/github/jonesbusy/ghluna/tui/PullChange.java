package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.BranchSource;
import io.github.jonesbusy.ghluna.github.CopilotEffort;
import io.github.jonesbusy.ghluna.github.HideReason;
import io.github.jonesbusy.ghluna.github.IssueClient.TransferTarget;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.LinkedBranch;
import io.github.jonesbusy.ghluna.github.LockReason;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.Reaction;
import io.github.jonesbusy.ghluna.github.RunApproval;
import io.github.jonesbusy.ghluna.github.UpdateMethod;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.List;
import java.util.Optional;

/**
 * What a rename, a label change, a comment or a merge will write, fixed when it is proposed so the confirmation names
 * it exactly.
 */
public sealed interface PullChange {

    record Transfer(TransferTarget target) implements PullChange {}

    record Title(String title) implements PullChange {}

    /** The whole description, as typed: GitHub keeps it as Markdown. */
    record Body(String body) implements PullChange {}

    /**
     * A new comment in the conversation, as typed.
     *
     * @param replyTo the author of the comment it quotes, when it is a reply
     */
    record Comment(String body, Optional<String> replyTo, boolean followUp) implements PullChange {
        Comment(String body, Optional<String> replyTo) {
            this(body, replyTo, false);
        }
    }

    /**
     * The new text of one of the user's own comments, by its REST id: in the conversation, or on the diff when {@code
     * inline}.
     */
    record EditComment(long id, boolean inline, String author, String body) implements PullChange {}

    /**
     * The comment the comment popup hides, unhides or deletes, by its ids.
     *
     * @param reason why it is hidden: set for a hide only
     */
    record Moderation(
            PullOperation operation, long id, String nodeId, boolean inline, String author, Optional<HideReason> reason)
            implements PullChange {}

    /**
     * The user's reactions the reaction popup adds and removes, on the description or one comment.
     *
     * @param target what they are on, as the confirmation names it: "the description" or "alice's comment"
     */
    record Reactions(String subjectId, String target, List<Reaction> added, List<Reaction> removed)
            implements PullChange {

        public Reactions {
            added = List.copyOf(added);
            removed = List.copyOf(removed);
        }
    }

    /**
     * A Copilot review at the effort chosen in the Copilot popup.
     *
     * @param earlier how many reviews Copilot has already left, which the confirmation names
     */
    record CopilotReview(CopilotEffort effort, int earlier) implements PullChange {}

    /** The workflow runs the checks popup listed as held for a maintainer, as they were when proposed. */
    record ApproveRuns(RunApproval approval) implements PullChange {}

    /**
     * The check the checks popup re-runs, as it was when proposed: a GitHub Actions job runs again, any other check run
     * is asked again of the app that created it.
     */
    record RerunCheck(String name, Optional<Long> jobId, long checkRunId) implements PullChange {}

    /** The reason the lock popup locks the conversation with, or none. */
    record Lock(Optional<LockReason> reason) implements PullChange {}

    /** How the update popup brings the base branch into the pull request's branch. */
    record UpdateBranch(UpdateMethod method) implements PullChange {}

    /** The base branch the base popup moves the pull request onto, from the one GitHub had when it was proposed. */
    record Base(String from, String to) implements PullChange {}

    /**
     * A relationship the relationships popup adds or removes: {@code other} and how it relates to the issue on screen.
     *
     * @param repo the repository of the issue on screen, which the references are written from
     * @param replacing the parent a new parent takes the place of
     */
    record Relate(RepoRef repo, boolean add, Linked other, Optional<Linked> replacing) implements PullChange {}

    /**
     * The branch the branch popup creates for the issue.
     *
     * @param source where it can go, as GitHub answered: a fork is made first when the user has no repository to push to
     */
    record LinkBranch(BranchSource source, String name, String base) implements PullChange {

        /** The repository that gets the branch: a fork still to be made is named as GitHub will name it. */
        RepoRef target() {
            return source.target()
                    .orElseGet(() -> new RepoRef(source.login(), source.repo().name()));
        }
    }

    /** The linked branch the clone switches to. */
    record SwitchBranch(LinkedBranch branch) implements PullChange {}

    /** The merge method chosen in the merge popup, for a merge or for auto-merge. */
    record Merge(MergeMethod method) implements PullChange {}

    /** Only the labels the user changed: the others stay as GitHub has them. */
    record Labels(List<String> added, List<String> removed) implements PullChange {

        public Labels {
            added = List.copyOf(added);
            removed = List.copyOf(removed);
        }
    }

    /**
     * Only the review requests the user changed: logins, and teams as {@code org/slug}. The others stay as GitHub has
     * them.
     */
    record Reviewers(List<String> added, List<String> removed) implements PullChange {

        public Reviewers {
            added = List.copyOf(added);
            removed = List.copyOf(removed);
        }
    }

    /** Only the assignees the user changed: the others stay as GitHub has them. */
    record Assignees(List<String> added, List<String> removed) implements PullChange {

        public Assignees {
            added = List.copyOf(added);
            removed = List.copyOf(removed);
        }
    }
}

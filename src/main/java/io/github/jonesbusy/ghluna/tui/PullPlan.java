package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.HeadBranch;
import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.Reaction;
import io.github.jonesbusy.ghluna.github.Review;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.github.UpdateMethod;
import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a pull request screen can do now, and why it cannot do the rest. Pure: the view shows it and the model enforces
 * it, so a key is never offered that would be refused.
 */
public final class PullPlan {

    /** The colour family of a status. Every status also carries a symbol, so it reads without colour. */
    public enum Tone {
        SUCCESS,
        WARNING,
        ERROR,
        MERGED,
        MUTED
    }

    public record Status(String symbol, String text, Tone tone) {}

    private PullPlan() {}

    /** The merge status in one line, for the status tile. */
    public static Status status(PullDetail detail) {
        PullRequest pull = detail.pull();
        if (pull.state() == WorkItem.State.MERGED) {
            return new Status("◆", "Merged", Tone.MERGED);
        }
        if (pull.state() == WorkItem.State.CLOSED) {
            return new Status("✗", "Closed without merging", Tone.ERROR);
        }
        if (conflicts(pull)) {
            return pull.draft()
                    ? new Status("✗", "Draft that conflicts with the base branch", Tone.ERROR)
                    : new Status("✗", "Conflicts with the base branch", Tone.ERROR);
        }
        if (pull.draft()) {
            return new Status("◌", "Draft: mark it ready for review to merge", Tone.MUTED);
        }
        if (pull.autoMerge().isPresent()) {
            return new Status(
                    "⋯",
                    "Auto-merge on: " + lower(pull.autoMerge().get().label()) + " once the requirements pass",
                    Tone.MERGED);
        }
        return switch (pull.mergeState()) {
            case "clean", "has_hooks" -> new Status("✓", "Ready to merge", Tone.SUCCESS);
            case "unstable" -> new Status("!", "Mergeable, but some checks are failing", Tone.WARNING);
            case "behind" -> new Status("!", "Behind the base branch: update the branch", Tone.WARNING);
            case "blocked" -> blocked(pull);
            default -> new Status("⋯", "GitHub is still checking whether it can merge", Tone.MUTED);
        };
    }

    private static Status blocked(PullRequest pull) {
        return pull.adminAccess()
                ? new Status("!", "Blocked by branch protection: you can admin merge", Tone.WARNING)
                : new Status("✗", "Blocked by branch protection", Tone.ERROR);
    }

    /**
     * The rows of the merge popup: auto-merge off first when it is on, then each merge the pull request accepts now,
     * with every method the repository allows. Auto-merge comes before an admin merge, so the safer row is nearer the
     * cursor. Empty when {@code m} has nothing to offer: {@link #mergeRefusal} says why.
     */
    public static List<MergeChoice> mergeChoices(PullDetail detail) {
        Optional<PullDetail> known = Optional.of(detail);
        List<MergeChoice> choices = new ArrayList<>();
        if (refusal(known, PullOperation.DISABLE_AUTO_MERGE).isEmpty()) {
            choices.add(MergeChoice.disableAutoMerge());
        }
        List<MergeMethod> methods = detail.pull().settings().methods();
        for (PullOperation operation :
                List.of(PullOperation.MERGE, PullOperation.AUTO_MERGE, PullOperation.ADMIN_MERGE)) {
            if (refusal(known, operation).isEmpty()) {
                methods.forEach(method -> choices.add(MergeChoice.of(operation, method)));
            }
        }
        return choices;
    }

    /** Empty when the merge popup has something to offer, otherwise why the pull request cannot merge now. */
    public static Optional<String> mergeRefusal(Optional<PullDetail> detail) {
        if (detail.isPresent() && !mergeChoices(detail.get()).isEmpty()) {
            return Optional.empty();
        }
        return refusal(detail, PullOperation.MERGE);
    }

    /** The first row of the merge popup, which names the key in the status bar; a stack merges as a whole. */
    public static Optional<PullOperation> mergeOffer(Optional<PullDetail> detail) {
        if (detail.filter(value -> value.pull().stack().isPresent()).isPresent()) {
            return stackMergeRefusal(detail).isEmpty() ? Optional.of(PullOperation.MERGE) : Optional.empty();
        }
        return detail.flatMap(value -> mergeChoices(value).stream().findFirst()).map(MergeChoice::operation);
    }

    /**
     * Empty when a stacked pull request may be merged with the asynchronous API: open and not a draft. GitHub checks the
     * rest (branch protection, rules) when the merge runs, and reports a refusal as a failure.
     */
    public static Optional<String> stackMergeRefusal(Optional<PullDetail> detail) {
        if (detail.isEmpty()) {
            return Optional.of("Still loading the pull request");
        }
        PullRequest pull = detail.get().pull();
        String name = "#" + pull.number();
        if (pull.stack().isEmpty()) {
            return Optional.of(name + " is in no stack");
        }
        if (pull.state() != WorkItem.State.OPEN) {
            return Optional.of(
                    pull.state() == WorkItem.State.MERGED
                            ? name + " is already merged"
                            : name + " is closed: reopen it with x first");
        }
        if (pull.draft()) {
            return Optional.of("A draft cannot be merged: mark it ready for review first");
        }
        return Optional.empty();
    }

    /** What t proposes: a draft is marked ready for review, any other pull request becomes a draft. */
    public static PullOperation draftToggle(Optional<PullDetail> detail) {
        return detail.filter(value -> value.pull().draft()).isPresent()
                ? PullOperation.MARK_READY
                : PullOperation.CONVERT_TO_DRAFT;
    }

    /** Whether the reviews read show the user's approval or change request standing, for the status bar to offer A. */
    public static boolean decidedBy(Optional<PullDetail> detail, Optional<String> login) {
        return login.isPresent()
                && detail.filter(value -> value.pull().state() == WorkItem.State.OPEN)
                        .map(value -> decision(value, login.get()).isPresent())
                        .orElse(false);
    }

    /** The user's standing decision on the pull request: APPROVED, CHANGES_REQUESTED, or empty when they have none. */
    static Optional<String> decision(PullDetail detail, String login) {
        PullDetail.ReviewSummary summary = detail.reviewSummary();
        if (summary.approvedBy().stream().anyMatch(login::equalsIgnoreCase)) {
            return Optional.of("APPROVED");
        }
        if (summary.changesRequestedBy().stream().anyMatch(login::equalsIgnoreCase)) {
            return Optional.of("CHANGES_REQUESTED");
        }
        return Optional.empty();
    }

    /** Empty when the operation may be proposed now, otherwise the reason in words. */
    public static Optional<String> refusal(Optional<PullDetail> detail, PullOperation operation) {
        return refusal(detail, operation, Optional.empty());
    }

    /**
     * Same as {@link #refusal(Optional, PullOperation)}. With the signed-in {@code login} known, assign is refused when
     * the user is already assigned, unassign when they are not, and approve on their own pull request; without it, all
     * three are offered.
     */
    public static Optional<String> refusal(
            Optional<PullDetail> detail, PullOperation operation, Optional<String> login) {
        if (detail.isEmpty()) {
            return Optional.of("Still loading the pull request");
        }
        if (operation == PullOperation.CLOSE_NOT_PLANNED) {
            return Optional.of("A pull request closes without a reason: not planned is for issues");
        }
        if (operation == PullOperation.TRANSFER) {
            return Optional.of("Only an issue can be transferred");
        }
        if (operation.pins()) {
            return Optional.of("Only an issue can be pinned");
        }
        PullRequest pull = detail.get().pull();
        String name = "#" + pull.number();
        if (operation.locks()) {
            return lockRefusal(name, pull.lock(), operation);
        }
        if (operation.subscribes()) {
            return subscriptionRefusal(name, pull.subscription(), operation);
        }
        if (operation == PullOperation.COPILOT_REVIEW && pull.state() != WorkItem.State.OPEN) {
            return Optional.of("Copilot reviews open pull requests only: " + name + " is "
                    + (pull.state() == WorkItem.State.MERGED ? "merged" : "closed"));
        }
        if (operation == PullOperation.UPDATE_BRANCH) {
            return updateRefusal(pull, name);
        }
        if (operation == PullOperation.CHANGE_BASE) {
            return changeBaseRefusal(pull, name);
        }
        // Whatever its state: what may refuse it is the clone, which RepoPlan.checkOutRefusal reads
        if (operation == PullOperation.CHECK_OUT) {
            return Optional.empty();
        }
        if (operation == PullOperation.DELETE_BRANCH) {
            return deleteBranchRefusal(pull, name);
        }
        if (operation == PullOperation.REOPEN) {
            return reopenRefusal(name, pull.state());
        }
        if (operation == PullOperation.REVERT) {
            return revertRefusal(name, pull.state());
        }
        if (operation == PullOperation.REQUEST_REVIEWS && pull.state() != WorkItem.State.OPEN) {
            return Optional.of("GitHub asks for reviews on open pull requests only: " + name + " is "
                    + (pull.state() == WorkItem.State.MERGED ? "merged" : "closed"));
        }
        // GitHub lets a closed or merged pull request be renamed, relabelled, commented on and assigned
        if (operation.edit()) {
            return Optional.empty();
        }
        if (operation == PullOperation.ASSIGN || operation == PullOperation.UNASSIGN) {
            boolean assign = operation == PullOperation.ASSIGN;
            return login.filter(user -> pull.assigned(user) == assign)
                    .map(_ -> assign ? "You are already assigned to " + name : "You are not assigned to " + name);
        }
        if (pull.state() != WorkItem.State.OPEN) {
            return Optional.of(
                    pull.state() == WorkItem.State.MERGED
                            ? name + " is already merged"
                            : name + " is closed: reopen it with x first");
        }
        if (operation == PullOperation.APPROVE
                && login.filter(pull.author()::equalsIgnoreCase).isPresent()) {
            return Optional.of("GitHub does not let you approve your own pull request");
        }
        if (operation == PullOperation.WITHDRAW_REVIEW) {
            // Reviews still loading, or no login yet: GitHub says whether there is a review to withdraw
            boolean decided =
                    login.map(user -> decision(detail.get(), user).isPresent()).orElse(true);
            return decided || detail.get().reviews().isEmpty()
                    ? Optional.empty()
                    : Optional.of("You have no approval or change request on " + name);
        }
        if (operation == PullOperation.APPROVE || operation == PullOperation.CLOSE) {
            return Optional.empty();
        }
        if (operation == PullOperation.MARK_READY) {
            return pull.draft() ? Optional.empty() : Optional.of(name + " is not a draft");
        }
        if (operation == PullOperation.CONVERT_TO_DRAFT) {
            return pull.draft() ? Optional.of(name + " is already a draft") : Optional.empty();
        }
        if (operation == PullOperation.DISABLE_AUTO_MERGE) {
            return pull.autoMerge().isPresent() ? Optional.empty() : Optional.of("Auto-merge is not on for " + name);
        }
        // A stacked pull request merges with the asynchronous API only, never with the call these operations make
        if (operation.merges() && pull.stack().isPresent()) {
            return Optional.of(
                    operation == PullOperation.MERGE
                            ? name + " is in stack #" + pull.stack().get().stack()
                                    + ": merge it from its screen with m, which takes the pull requests below it along"
                            : "GitHub supports neither admin merge nor auto-merge for a stack");
        }
        if (pull.draft()) {
            return Optional.of("A draft cannot be merged: mark it ready for review first");
        }
        if (operation == PullOperation.AUTO_MERGE) {
            return autoMergeRefusal(pull, name);
        }
        if (pull.mergeable().isEmpty() && !conflicts(pull)) {
            return Optional.of("GitHub is still checking whether " + name + " can merge: press r");
        }
        if (conflicts(pull)) {
            return Optional.of(name + " conflicts with its base branch: resolve the conflicts first");
        }
        if ("behind".equals(pull.mergeState())) {
            return Optional.of(name + " is behind its base branch: update the branch first");
        }
        if (operation == PullOperation.ADMIN_MERGE && !pull.adminAccess()) {
            return Optional.of("Only an admin or a bypass actor can merge past branch protection");
        }
        if (operation == PullOperation.ADMIN_MERGE && !"blocked".equals(pull.mergeState())) {
            return Optional.of("Branch protection does not block " + name + ": merge it without admin rights");
        }
        if (operation == PullOperation.MERGE && "blocked".equals(pull.mergeState())) {
            return Optional.of("Blocked by branch protection: a required review or check is missing");
        }
        return Optional.empty();
    }

    /**
     * GitHub moves an open pull request only. A stacked one keeps the base its stack gives it: each pull request is based
     * on the one below it, and the stack's own tools move them together.
     */
    static Optional<String> changeBaseRefusal(PullRequest pull, String name) {
        if (pull.state() != WorkItem.State.OPEN) {
            return Optional.of("GitHub changes the base of open pull requests only: " + name + " is "
                    + (pull.state() == WorkItem.State.MERGED ? "merged" : "closed"));
        }
        return pull.stack()
                .map(place -> name + " is in stack #" + place.stack()
                        + ", which sets its base: change it with gh stack or on GitHub");
    }

    /** Why {@code base} cannot be the new base of {@code pull}: it has it already, or it is its own head branch. */
    public static Optional<String> baseRefusal(PullRequest pull, String base) {
        if (base.equals(pull.base())) {
            return Optional.of("#" + pull.number() + " is already based on " + base);
        }
        boolean ownHead = base.equals(pull.head())
                && pull.headRepo().map(pull.repo()::equals).orElse(false);
        return ownHead
                ? Optional.of(base + " is the head branch of #" + pull.number() + ": choose another base")
                : Optional.empty();
    }

    /**
     * Lock needs a conversation that is not locked yet, unlock one that is. Whether the user may lock it is GitHub's to
     * say: its reason is shown when it refuses.
     */
    static Optional<String> lockRefusal(String name, Lock lock, PullOperation operation) {
        if (operation == PullOperation.LOCK && lock.locked()) {
            return Optional.of("The conversation of " + name + " is already " + lock.words() + ": z unlocks it");
        }
        if (operation == PullOperation.UNLOCK && !lock.locked()) {
            return Optional.of("The conversation of " + name + " is not locked");
        }
        return Optional.empty();
    }

    /** Lock when the conversation is open to everyone, unlock when it is locked. */
    public static PullOperation lockToggle(Lock lock) {
        return lock.locked() ? PullOperation.UNLOCK : PullOperation.LOCK;
    }

    static String unlockQuestion(int number) {
        return "Unlock the conversation of #" + number + "? Anyone may comment and react again.";
    }

    /**
     * Subscribe needs a thread the user is not subscribed to, unsubscribe one they are. Empty means GitHub did not say,
     * or does not let the user subscribe.
     */
    static Optional<String> subscriptionRefusal(
            String name, Optional<Subscription> subscription, PullOperation operation) {
        if (subscription.isEmpty()) {
            return Optional.of("GitHub did not say whether you can subscribe to " + name + ": refresh with r");
        }
        boolean subscribed = subscription.get() == Subscription.SUBSCRIBED;
        if (operation == PullOperation.SUBSCRIBE && subscribed) {
            return Optional.of("You are already subscribed to " + name + ": W unsubscribes");
        }
        if (operation == PullOperation.UNSUBSCRIBE && !subscribed) {
            return Optional.of("You are not subscribed to " + name);
        }
        return Optional.empty();
    }

    /** Unsubscribe when the user is subscribed, subscribe otherwise: an ignored thread is subscribed again. */
    public static PullOperation subscriptionToggle(Subscription subscription) {
        return subscription == Subscription.SUBSCRIBED ? PullOperation.UNSUBSCRIBE : PullOperation.SUBSCRIBE;
    }

    static String subscriptionQuestion(int number, PullOperation operation) {
        return operation == PullOperation.SUBSCRIBE
                ? "Subscribe to #" + number + "? GitHub notifies you of all its activity."
                : "Unsubscribe from #" + number + "? GitHub notifies you only when you take part or are mentioned.";
    }

    /** Only a closed pull request that was not merged can open again: a merged one stays merged. */
    static Optional<String> reopenRefusal(String name, WorkItem.State state) {
        return switch (state) {
            case OPEN -> Optional.of(name + " is already open");
            case MERGED -> Optional.of(name + " is merged: a merged pull request cannot be reopened");
            case CLOSED -> Optional.empty();
        };
    }

    /**
     * Only a merged pull request has changes on its base branch to revert. Whether the user may push there is GitHub's
     * to say: its reason is shown when it refuses.
     */
    static Optional<String> revertRefusal(String name, WorkItem.State state) {
        return switch (state) {
            case MERGED -> Optional.empty();
            case OPEN -> Optional.of(name + " is not merged: there is nothing to revert");
            case CLOSED -> Optional.of(name + " was closed without merging: there is nothing to revert");
        };
    }

    /**
     * The branch of an open pull request can take its base branch, unless they conflict. Whether it is behind is not
     * always known, as GitHub says "behind" only where branch protection asks for an up-to-date branch: GitHub
     * answers the rest.
     */
    private static Optional<String> updateRefusal(PullRequest pull, String name) {
        if (pull.state() != WorkItem.State.OPEN) {
            return Optional.of(
                    pull.state() == WorkItem.State.MERGED
                            ? name + " is already merged"
                            : name + " is closed: reopen it with x first");
        }
        if (conflicts(pull)) {
            return Optional.of(name + " conflicts with " + pull.base() + ": resolve the conflicts first");
        }
        return Optional.empty();
    }

    /**
     * The head branch of a merged pull request may go once nothing still needs it: never the default branch, a
     * protected one, one another open pull request uses, or one with commits pushed after the pull request was read.
     */
    private static Optional<String> deleteBranchRefusal(PullRequest pull, String name) {
        if (pull.state() != WorkItem.State.MERGED) {
            return Optional.of(
                    pull.state() == WorkItem.State.OPEN
                            ? name + " is not merged yet: b updates its branch"
                            : name + " was closed without merging: its branch stays");
        }
        return switch (pull.headBranch()) {
            case HeadBranch.Unknown _ -> Optional.of("Could not read the branch " + pull.head() + ": press r");
            case HeadBranch.Gone _ -> Optional.of("The branch " + pull.head() + " is already deleted");
            case HeadBranch.Present branch -> presentRefusal(pull, branch);
        };
    }

    private static Optional<String> presentRefusal(PullRequest pull, HeadBranch.Present branch) {
        if (branch.defaultBranch()) {
            return Optional.of(
                    branch.name() + " is the default branch of " + branch.repo().fullName());
        }
        if (branch.protectedBranch()) {
            return Optional.of(branch.name() + " is protected: it cannot be deleted");
        }
        if (branch.openPulls() > 0) {
            return Optional.of(branch.name() + " is still used by " + branch.openPulls() + " open pull request"
                    + (branch.openPulls() == 1 ? "" : "s"));
        }
        if (!branch.deletable()) {
            return Optional.of("You cannot push to " + branch.repo().fullName());
        }
        if (!branch.sha().equals(pull.headSha())) {
            return Optional.of(branch.name() + " has commits pushed after #" + pull.number() + ": press r");
        }
        return Optional.empty();
    }

    /** Whether the status bar offers b to delete the branch of a merged pull request. */
    public static boolean deleteBranchOffer(Optional<PullDetail> detail) {
        return detail.filter(value -> value.pull().state() == WorkItem.State.MERGED)
                        .isPresent()
                && refusal(detail, PullOperation.DELETE_BRANCH).isEmpty();
    }

    /** Whether the status bar offers b: GitHub says the pull request must take its base branch before it merges. */
    public static boolean updateOffer(Optional<PullDetail> detail) {
        return detail.filter(value -> "behind".equals(value.pull().mergeState()))
                        .isPresent()
                && refusal(detail, PullOperation.UPDATE_BRANCH).isEmpty();
    }

    /** Auto-merge waits on a requirement: offered only where one is missing and the repository allows it. */
    private static Optional<String> autoMergeRefusal(PullRequest pull, String name) {
        if (pull.autoMerge().isPresent()) {
            return Optional.of("Auto-merge is already on for " + name);
        }
        if (!pull.settings().autoMerge()) {
            return Optional.of("The repository does not allow auto-merge");
        }
        if (conflicts(pull)) {
            return Optional.of(name + " conflicts with its base branch: resolve the conflicts first");
        }
        if (pull.mergeable().isEmpty()) {
            return Optional.of("GitHub is still checking whether " + name + " can merge: press r");
        }
        if (!"blocked".equals(pull.mergeState()) && !"behind".equals(pull.mergeState())) {
            return Optional.of(name + " can merge now: auto-merge waits for a missing review or check");
        }
        return Optional.empty();
    }

    /** The question for a row of the merge popup, naming the method. */
    public static String question(PullDetail detail, MergeChoice choice) {
        PullRequest pull = detail.pull();
        String into = "#" + pull.number() + " into " + pull.base();
        return switch (choice.operation()) {
            case MERGE -> "Merge " + into + " " + choice.method().orElseThrow().words() + "?";
            case ADMIN_MERGE ->
                "Admin merge " + into + " " + choice.method().orElseThrow().words() + ", bypassing branch protection?";
            case AUTO_MERGE ->
                "Merge " + into + " " + choice.method().orElseThrow().words()
                        + " once the required reviews and checks pass?";
            default -> "Turn off auto-merge for #" + pull.number() + "?";
        };
    }

    /** The branch b deletes, with its repository when that is a fork. */
    static String branchName(PullRequest pull) {
        return pull.headBranch() instanceof HeadBranch.Present present
                ? present.name()
                        + (present.repo().equals(pull.repo())
                                ? ""
                                : " of " + present.repo().fullName())
                : pull.head();
    }

    private static String deleteBranchQuestion(PullRequest pull) {
        return "Delete the branch " + branchName(pull) + " of #" + pull.number()
                + "? GitHub can restore it from the pull request.";
    }

    /** The question the confirmation asks, naming the exact change. */
    public static String question(PullDetail detail, PullOperation operation) {
        PullRequest pull = detail.pull();
        return switch (operation) {
            case APPROVE -> "Approve #" + pull.number() + " as your review?";
            case WITHDRAW_REVIEW ->
                "Withdraw your review of #" + pull.number() + "? GitHub dismisses your approval or change request and"
                        + " shows it on the pull request; a withdrawn approval asks for your review again.";
            case MERGE -> "Merge #" + pull.number() + " into " + pull.base() + " with a merge commit?";
            case ADMIN_MERGE ->
                "Admin merge #" + pull.number() + " into " + pull.base() + ", bypassing branch protection?";
            case AUTO_MERGE -> "Merge #" + pull.number() + " once the required reviews and checks pass?";
            case DISABLE_AUTO_MERGE -> "Turn off auto-merge for #" + pull.number() + "?";
            case UPDATE_BRANCH -> "Update #" + pull.number() + " with " + pull.base() + "?";
            case CHANGE_BASE -> "Change the base branch of #" + pull.number() + " from " + pull.base() + "?";
            case CHECK_OUT -> "Check out #" + pull.number() + " in the clone?";
            case DELETE_BRANCH -> deleteBranchQuestion(pull);
            case REVERT ->
                "Open a pull request that reverts #" + pull.number() + " on " + pull.base()
                        + "? GitHub makes the branch and the revert commit; #" + pull.number() + " stays merged.";
            case MARK_READY -> "Mark #" + pull.number() + " ready for review?";
            case CONVERT_TO_DRAFT ->
                "Convert #" + pull.number() + " to a draft? It cannot merge until it is marked ready again.";
            case CLOSE, CLOSE_NOT_PLANNED -> "Close #" + pull.number() + " without merging it?";
            case REOPEN -> "Reopen #" + pull.number() + "?";
            case ASSIGN -> "Assign #" + pull.number() + " to you?";
            case UNASSIGN -> "Remove you from the assignees of #" + pull.number() + "?";
            case RENAME -> "Rename #" + pull.number() + "?";
            case RELABEL -> "Change the labels of #" + pull.number() + "?";
            case REASSIGN -> "Change the assignees of #" + pull.number() + "?";
            case REQUEST_REVIEWS -> "Change who is asked to review #" + pull.number() + "?";
            case EDIT_BODY -> "Change the description of #" + pull.number() + "?";
            case EDIT_COMMENT -> "Edit your comment on #" + pull.number() + "?";
            case COMMENT -> "Post a comment on #" + pull.number() + "?";
            case HIDE_COMMENT -> "Hide a comment on #" + pull.number() + "?";
            case UNHIDE_COMMENT -> "Unhide a comment on #" + pull.number() + "?";
            case DELETE_COMMENT -> "Delete a comment on #" + pull.number() + "?";
            case REACT -> "Change your reactions on #" + pull.number() + "?";
            case COPILOT_REVIEW -> "Ask Copilot to review #" + pull.number() + "? It uses Copilot credits.";
            case APPROVE_RUNS -> "Approve the workflow runs waiting on #" + pull.number() + "?";
            case RERUN_CHECK -> "Re-run a check of #" + pull.number() + "?";
            case RELATE -> "Change the issues #" + pull.number() + " closes?";
            case TRANSFER, PIN, UNPIN, LINK_BRANCH, SWITCH_BRANCH -> operation.label() + " #" + pull.number() + "?";
            case LOCK -> "Lock the conversation of #" + pull.number() + "?";
            case UNLOCK -> unlockQuestion(pull.number());
            case SUBSCRIBE, UNSUBSCRIBE -> subscriptionQuestion(pull.number(), operation);
        };
    }

    /** The question for a rename or a label change, naming what it writes. */
    public static String question(PullDetail detail, PullChange change) {
        if (change instanceof PullChange.UpdateBranch update) {
            return updateQuestion(detail.pull(), update.method());
        }
        return question(detail.pull().number(), change);
    }

    /** Names every write: the fork when one is made, then the branch, where it goes and what it starts from. */
    private static String branchQuestion(int number, PullChange.LinkBranch change) {
        String target = change.target().fullName();
        String branch = "reate the branch " + change.name() + " in " + target + " from " + change.base()
                + ", linked to #" + number + "?";
        return change.source().needsFork()
                ? "Fork " + change.source().repo().fullName() + " into " + target + ", then c" + branch
                : "C" + branch;
    }

    /** Names both branches, and what follows the base: the diff, the commits and the checks. */
    static String baseQuestion(int number, PullChange.Base base) {
        return "Change the base of #" + number + " from " + base.from() + " to " + base.to() + "? Its diff, commits"
                + " and checks are then compared with " + base.to() + ".";
    }

    /** A rebase rewrites the pull request's commits: the question says so, as a local copy then needs a reset. */
    private static String updateQuestion(PullRequest pull, UpdateMethod method) {
        String ask = "Update #" + pull.number() + " with " + pull.base() + " " + method.words() + "?";
        return method == UpdateMethod.REBASE
                ? ask + " Its commits get new shas: reset any local copy of " + pull.head() + " afterwards."
                : ask;
    }

    /** The question for a rename or a label change of #{@code number}, pull request or issue. */
    public static String question(int number, PullChange change) {
        return switch (change) {
            case PullChange.Title title -> "Rename #" + number + " to \"" + title.title() + "\"?";
            case PullChange.Body body ->
                body.body().isBlank()
                        ? "Remove the description of #" + number + "?"
                        : "Replace the description of #" + number + " (" + lines(body.body()) + ")?";
            case PullChange.Comment comment ->
                comment.replyTo().map(author -> "Post your reply to " + author).orElse("Post your comment") + " on #"
                        + number + " (" + lines(comment.body()) + ")?";
            case PullChange.Labels labels -> {
                List<String> parts = new ArrayList<>();
                if (!labels.added().isEmpty()) {
                    parts.add("add " + String.join(", ", labels.added()));
                }
                if (!labels.removed().isEmpty()) {
                    parts.add("remove " + String.join(", ", labels.removed()));
                }
                yield "On #" + number + ", " + String.join(" and ", parts) + "?";
            }
            case PullChange.Assignees assignees -> {
                List<String> parts = new ArrayList<>();
                if (!assignees.added().isEmpty()) {
                    parts.add("assign " + String.join(", ", assignees.added()));
                }
                if (!assignees.removed().isEmpty()) {
                    parts.add("unassign " + String.join(", ", assignees.removed()));
                }
                yield "On #" + number + ", " + String.join(" and ", parts) + "?";
            }
            case PullChange.Reviewers reviewers -> {
                List<String> parts = new ArrayList<>();
                if (!reviewers.added().isEmpty()) {
                    parts.add("ask " + String.join(", ", reviewers.added()) + " to review");
                }
                if (!reviewers.removed().isEmpty()) {
                    parts.add("withdraw the request to " + String.join(", ", reviewers.removed()));
                }
                yield "On #" + number + ", " + String.join(" and ", parts) + "?";
            }
            case PullChange.Moderation moderation -> moderationQuestion(number, moderation);
            case PullChange.EditComment comment ->
                "Replace the text of your " + (comment.inline() ? "diff comment" : "comment") + " on #" + number + " ("
                        + lines(comment.body()) + ")?";
            case PullChange.Reactions reactions -> reactionQuestion(number, reactions);
            case PullChange.Merge merge ->
                "Merge #" + number + " " + merge.method().words() + "?";
            case PullChange.CopilotReview review -> copilotQuestion(number, review);
            case PullChange.UpdateBranch update ->
                "Update #" + number + " " + update.method().words() + "?";
            case PullChange.Transfer move ->
                "Transfer #" + number + " to " + move.target().repo() + "?";
            case PullChange.LinkBranch branch -> branchQuestion(number, branch);
            case PullChange.SwitchBranch onto ->
                "Switch the clone to " + onto.branch().name() + ", linked to #" + number + "?";
            case PullChange.Base base -> baseQuestion(number, base);
            case PullChange.ApproveRuns runs -> RunApprovalText.question(runs.approval());
            case PullChange.RerunCheck check ->
                "Re-run the check \u201c" + check.name() + "\u201d of #" + number + " on the same commit?";
            case PullChange.Relate relate -> RelationText.question(number, relate);
            case PullChange.Lock lock ->
                "Lock the conversation of #" + number
                        + lock.reason()
                                .map(reason -> " as " + reason.apiValue())
                                .orElse("")
                        + "? Only collaborators may comment and react then.";
        };
    }

    /** A review uses Copilot credits: the question says so, and says when Copilot has reviewed before. */
    private static String copilotQuestion(int number, PullChange.CopilotReview review) {
        String ask = review.earlier() == 0
                ? "Ask Copilot to review #" + number
                : "Ask Copilot for another review of #" + number;
        String before = switch (review.earlier()) {
            case 0 -> "";
            case 1 -> " It has reviewed it once already.";
            default -> " It has reviewed it " + review.earlier() + " times already.";
        };
        return ask + " with " + review.effort().words() + "?" + before + " It uses Copilot credits.";
    }

    /** Copilot's reviews of the pull request, oldest first, among the latest reviews read. */
    public static List<Review> copilotReviews(PullDetail detail) {
        return detail.reviews().stream().filter(Review::copilot).toList();
    }

    /** "On alice's comment on #12, add 👍 thumbs up and remove 🎉 hooray?" */
    static String reactionQuestion(int number, PullChange.Reactions reactions) {
        List<String> parts = new ArrayList<>();
        if (!reactions.added().isEmpty()) {
            parts.add("add " + named(reactions.added()));
        }
        if (!reactions.removed().isEmpty()) {
            parts.add("remove " + named(reactions.removed()));
        }
        return "On " + reactions.target() + " on #" + number + ", " + String.join(" and ", parts) + "?";
    }

    private static String named(List<Reaction> reactions) {
        return String.join(
                ", ",
                reactions.stream()
                        .map(reaction -> reaction.emoji() + " " + reaction.words())
                        .toList());
    }

    private static String moderationQuestion(int number, PullChange.Moderation moderation) {
        String whose =
                moderation.author() + "'s " + (moderation.inline() ? "diff comment" : "comment") + " on #" + number;
        return switch (moderation.operation()) {
            case HIDE_COMMENT ->
                "Hide " + whose + " as " + moderation.reason().orElseThrow().words() + "?";
            case UNHIDE_COMMENT -> "Unhide " + whose + "?";
            default -> "Delete " + whose + " for good? GitHub cannot bring it back.";
        };
    }

    private static String lines(String text) {
        long count = text.lines().count();
        return count == 1 ? "1 line" : count + " lines";
    }

    static String lower(String text) {
        return Character.toLowerCase(text.charAt(0)) + text.substring(1);
    }

    /** Whether GitHub says the pull request conflicts with its base branch. */
    static boolean conflicts(PullRequest pull) {
        return pull.mergeable().map(mergeable -> !mergeable).orElse(false) || "dirty".equals(pull.mergeState());
    }
}
